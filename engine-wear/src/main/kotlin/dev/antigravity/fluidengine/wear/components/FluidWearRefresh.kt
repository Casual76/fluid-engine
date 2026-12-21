package dev.antigravity.fluidengine.wear.components

import android.view.ViewConfiguration
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.rotary.onPreRotaryScrollEvent
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.wear.theme.FluidWearDimens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private val RefreshDistance = 48.dp
private const val BezelSteps = 3
private const val RotaryReleaseMillis = 220L
private const val RefreshHandOffTimeoutMillis = 1_000L

@Composable
internal fun rememberWearRefresh(
  state: TransformingLazyColumnState,
  onRefresh: () -> Unit,
  refreshing: Boolean,
  refreshFromBezel: Boolean,
): WearRefresh {
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  // Compose moltiplica AXIS_SCROLL per questo fattore. Anche senza la caratteristica lowres,
  // un evento intero della ghiera del Watch 7 (SCROLL = 1) vale uno scatto.
  val stepPx = remember(context) {
    if (hasLowResRotary(context)) 0f else ViewConfiguration.get(context).scaledVerticalScrollFactor
  }
  val threshold = with(LocalDensity.current) { RefreshDistance.toPx() }
  val strings = LocalFluidWearRefreshStrings.current
  val callback by rememberUpdatedState(onRefresh)
  val haptics by rememberUpdatedState(LocalFluidHaptics.current)
  // Sopravvive al cambio `refreshing: false -> true` (e al `DisposableEffect(pull)` che ripulisce l'istanza vecchia)
  // così il passaggio dal gesto manuale alla fase di caricamento resta diretto senza dissolvenza intermedia.
  // Se `onRefresh` ignora la richiesta (`refreshing` resta `false`), il testimone scade a tempo con `delay`
  // senza richiedere fotogrammi.
  val handOff = remember(state, scope) { WearRefreshHandOff() }
  val pull = remember(state, scope, threshold, stepPx, strings, refreshing, refreshFromBezel, handOff) {
    WearRefresh(state, scope, threshold, stepPx, strings, refreshing, refreshFromBezel, handOff) {
      haptics.play(FluidHapticEvent.Threshold)
      callback()
    }
  }
  if (refreshFromBezel && !refreshing) {
    LaunchedEffect(pull) {
      // Chi apre l'elenco già in cima può girare subito. Dopo una risalita si aspetta
      // invece che la lista sia ferma e che la ghiera abbia smesso di inviare scatti.
      snapshotFlow { !state.canScrollBackward && !state.isScrollInProgress }.drop(1).collect { atRest ->
        if (atRest) pull.waitForPause()
      }
    }
  }
  DisposableEffect(handOff) { onDispose { handOff.clear() } }
  DisposableEffect(pull) { onDispose { pull.cancel() } }
  return pull
}

/**
 * Passaggio di testimone fra gesto manuale (dito o ghiera) e `refreshing = true`. Vive fuori dalle chiavi di
 * `refreshing` così `DisposableEffect(pull).onDispose { pull.cancel() }` non lo azzera prima del `LaunchedEffect`
 * di `Indicator()`, e scade a tempo ([RefreshHandOffTimeoutMillis], tramite `delay` e zero richieste di fotogrammi)
 * così regge conferme asincrone (1 fotogramma, 100 ms, 500 ms) e tace se `onRefresh` ignora la richiesta.
 */
internal class WearRefreshHandOff {
  var armed: Boolean = false
    private set
  private var expire: Job? = null

  fun arm(scope: CoroutineScope) {
    armed = true
    expire?.cancel()
    expire = scope.launch {
      delay(RefreshHandOffTimeoutMillis)
      armed = false
      expire = null
    }
  }

  fun consume(): Boolean {
    val was = armed
    clear()
    return was
  }

  fun clear() {
    armed = false
    expire?.cancel()
    expire = null
  }
}

/** Il polso ha un solo gesto alla volta. La lista conserva il fuoco e lo scorrimento normale. */
internal class WearRefresh(
  private val state: TransformingLazyColumnState,
  private val scope: CoroutineScope,
  private val threshold: Float,
  private val stepPx: Float,
  private val strings: FluidWearRefreshStrings,
  private val refreshing: Boolean,
  private val refreshFromBezel: Boolean,
  private val handOff: WearRefreshHandOff,
  private val request: () -> Unit,
) : NestedScrollConnection {
  private var distance by mutableFloatStateOf(0f)
  private var rotaryLevel by mutableFloatStateOf(0f)
  private var rotaryRelease: Job? = null
  private var pause: Job? = null
  private var turning = false
  private var disarmed = false
  private var releasedNormally = false

  val modifier = if (refreshing) Modifier else Modifier
    .nestedScroll(this)
    .onPreRotaryScrollEvent {
      // Se il dito ha già tirato l’arco, solo il rilascio del dito conclude il gesto.
      if (distance > 0f) true else {
        turning = true
        refreshFromBezel && turn(it.verticalScrollPixels)
      }
    }
    .then(WearRefreshGestureElement(this))
    .semantics {
      customActions = listOf(CustomAccessibilityAction(strings.refresh) {
        cancel()
        request()
        true
      })
    }

  override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
    // Anche lo scorrimento della ghiera può arrivare come UserInput dalla lista.
    if (turning || disarmed || source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
    // Solo il dito oltre la cima. Invertendo il gesto si restituisce subito alla lista il tratto in più.
    if (state.canScrollBackward || (distance == 0f && available.y < 0f)) return Offset.Zero
    val consumed = available.y.coerceAtLeast(-distance)
    distance += consumed
    return Offset(0f, consumed)
  }

  override suspend fun onPreFling(available: Velocity): Velocity {
    if (!releasedNormally || disarmed || distance == 0f) {
      distance = 0f
      return Velocity.Zero
    }
    val armed = distance >= threshold && !state.canScrollBackward
    distance = 0f
    releasedNormally = false
    if (armed) {
      handOff.arm(scope)
      request()
    }
    return Velocity(0f, available.y.coerceAtLeast(0f))
  }

  internal fun onGestureStart() {
    turning = false
    disarmed = false
    releasedNormally = false
    handOff.clear()
    cancel()
  }

  internal fun onGestureRelease() {
    releasedNormally = true
  }

  internal fun disarm() {
    disarmed = true
    releasedNormally = false
    handOff.clear()
    cancel()
  }

  fun waitForPause() {
    pause?.cancel()
    pause = scope.launch {
      delay(RotaryReleaseMillis)
      pause = null
    }
  }

  private fun turn(pixels: Float): Boolean {
    if (!pixels.isFinite() || pixels == 0f) return false
    if (state.canScrollBackward || pixels > 0f) {
      cancel()
      waitForPause()
      return false
    }
    if (state.isScrollInProgress || pause != null) {
      waitForPause()
      return true
    }
    rotaryRelease?.cancel()
    val step = 1f / BezelSteps
    val increment = if (-pixels >= stepPx) step else minOf(step, -pixels / threshold)
    rotaryLevel = (rotaryLevel + increment).coerceAtMost(1f)
    rotaryRelease = scope.launch {
      delay(RotaryReleaseMillis)
      val armed = rotaryLevel >= 1f && !state.canScrollBackward
      rotaryLevel = 0f
      rotaryRelease = null
      if (armed) {
        handOff.arm(scope)
        request()
      }
    }
    return true
  }

  fun cancel() {
    pause?.cancel()
    pause = null
    rotaryRelease?.cancel()
    rotaryRelease = null
    rotaryLevel = 0f
    distance = 0f
  }

  @Composable
  fun Indicator() {
    val reduced = LocalFluidMotionPolicy.current.reducedMotion
    // La molla segue solo la ghiera, anche nel rientro. Il dito comanda direttamente il livello.
    // Sotto `refreshing = true` (anche con conferma asincrona) si azzera subito senza lasciare awaiter né
    // bloccare `immediate = true` su un'uscita rapida.
    val bezel = remember { Animatable(if (refreshing) 0f else rotaryLevel) }
    LaunchedEffect(rotaryLevel, reduced, refreshing) {
      val target = if (refreshing) 0f else rotaryLevel
      if (reduced || refreshing) {
        if (bezel.value != target || bezel.isRunning) bezel.snapTo(target)
      } else if (bezel.value != target || bezel.isRunning) {
        bezel.animateTo(target, FluidMotion.snappy())
      }
    }
    // R40-B1 · n. 13: il `refreshing` cambiato da codice entra ed esce dolcemente con `crossFade`,
    // rispettando movimento ridotto e `durationScale == 0f` e restando spento a riposo (0 fotogrammi).
    val presence = remember { Animatable(if (refreshing) 1f else 0f) }
    LaunchedEffect(refreshing, reduced) {
      val target = if (refreshing) 1f else 0f
      val fromGesture = refreshing && handOff.consume()
      if (!refreshing) handOff.clear()
      if (reduced || fromGesture) {
        presence.snapTo(target)
      } else if (presence.value != target) {
        presence.animateTo(target, FluidMotion.crossFade())
      }
    }
    val visible by remember(presence) { derivedStateOf { presence.value > 0f } }
    val gestureLevel = if (distance > 0f) (distance / threshold).coerceAtMost(1f) else if (refreshing) 0f else bezel.value
    if (!refreshing && !visible && gestureLevel <= 0f) return
    val level = if (refreshing || visible) maxOf(gestureLevel, 1f) else gestureLevel
    val semantics = if (refreshing) Modifier.semantics {
      liveRegion = LiveRegionMode.Polite
      stateDescription = strings.refreshing
      progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    } else Modifier
    val immediate = gestureLevel > 0f || (refreshing && (reduced || handOff.armed))
    FluidEdgeLevelArc(
      level = level,
      modifier = semantics.graphicsLayer {
        alpha = if (immediate) 1f else presence.value
      },
      startAngle = -120f,
      sweepAngle = 60f,
      glow = if (reduced) 0.dp else FluidWearDimens.EdgeRingGlow,
    )
  }
}

/**
 * R40 · FW-30 · Osserva i puntatori in modo sincrono sul passaggio [PointerEventPass.Initial] e in
 * [PointerInputModifierNode.onCancelPointerInput]: l'annullamento (`ACTION_CANCEL`) e l'arrivo di un secondo dito
 * disarmano subito [WearRefresh] prima che la lista possa invocare `onPreFling`.
 */
private data class WearRefreshGestureElement(
  val refresh: WearRefresh,
) : ModifierNodeElement<WearRefreshGestureNode>() {
  override fun create(): WearRefreshGestureNode = WearRefreshGestureNode(refresh)

  override fun update(node: WearRefreshGestureNode) {
    node.refresh = refresh
  }

  override fun InspectorInfo.inspectableProperties() {
    name = "wearRefreshGesture"
  }
}

private class WearRefreshGestureNode(
  var refresh: WearRefresh,
) : Modifier.Node(), PointerInputModifierNode {
  private var primaryId: PointerId? = null

  override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
    if (pass != PointerEventPass.Initial) return
    val pressed = pointerEvent.changes.filter { it.pressed }
    if (pressed.isEmpty()) {
      if (primaryId != null) {
        primaryId = null
        refresh.onGestureRelease()
      }
      return
    }
    if (primaryId == null) {
      primaryId = pressed.first().id
      refresh.onGestureStart()
    }
    if (pressed.size > 1 || pressed.any { it.id != primaryId }) {
      refresh.disarm()
    }
  }

  override fun onCancelPointerInput() {
    primaryId = null
    refresh.disarm()
  }
}

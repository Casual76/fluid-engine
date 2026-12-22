package dev.antigravity.fluidengine.wear.components

import android.view.ViewConfiguration
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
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
import dev.antigravity.fluidengine.wear.ambient.LocalFluidWearAmbient
import dev.antigravity.fluidengine.wear.theme.FluidWearDimens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private val RefreshDistance = 48.dp
private const val BezelSteps = 3
private const val RotaryReleaseMillis = 220L
private const val RefreshConfirmationTimeoutMillis = 1_000L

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
  // Vive fuori dalle chiavi di `refreshing`: l'istanza del gesto si rifa' alla conferma, l'attesa no.
  val wait = remember(state, scope) { WearRefreshWait(scope) }
  val pull = remember(state, scope, threshold, stepPx, strings, refreshing, refreshFromBezel, wait) {
    WearRefresh(state, scope, threshold, stepPx, strings, refreshing, refreshFromBezel, wait) {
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
  DisposableEffect(wait) { onDispose { wait.end() } }
  DisposableEffect(pull) { onDispose { pull.cancel() } }
  return pull
}

/**
 * L'attesa fra la richiesta e la conferma dell'app (`refreshing = true`): l'arco resta pieno, fermo. E' anche la porta
 * unica di dito, ghiera e accessibilita': finche' una richiesta aspetta, [start] rende falso e non se ne fa un'altra. Se l'app non conferma finisce a tempo ([RefreshConfirmationTimeoutMillis], un
 * `delay` che non chiede fotogrammi) e l'arco sfuma.
 */
internal class WearRefreshWait(private val scope: CoroutineScope) {
  var active by mutableStateOf(false)
    private set
  private var expire: Job? = null

  fun start(): Boolean {
    if (active) return false
    active = true
    expire = scope.launch {
      delay(RefreshConfirmationTimeoutMillis)
      active = false
    }
    return true
  }

  fun end() {
    active = false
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
  private val wait: WearRefreshWait,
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
        ask()
        true
      })
    }

  override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
    // Anche lo scorrimento della ghiera può arrivare come UserInput dalla lista.
    if (wait.active || turning || disarmed || source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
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
    if (armed) ask()
    return Velocity(0f, available.y.coerceAtLeast(0f))
  }

  /** Ogni strada che chiede un aggiornamento passa di qui. */
  private fun ask() {
    if (wait.start()) request()
  }

  internal fun onGestureStart() {
    turning = false
    disarmed = false
    releasedNormally = false
    cancel()
  }

  internal fun onGestureRelease() {
    releasedNormally = true
  }

  internal fun disarm() {
    disarmed = true
    releasedNormally = false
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
    if (wait.active || !pixels.isFinite() || pixels == 0f) return false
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
      if (armed) ask()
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
    // In ambiente lo schermo si ridisegna circa una volta al minuto: una dissolvenza resterebbe a meta'.
    val still = reduced || LocalFluidWearAmbient.current.isAmbient
    val waiting = wait.active
    val working = refreshing || waiting
    // La molla segue solo la ghiera, anche nel rientro. Il dito comanda direttamente il livello. Col lavoro in corso
    // l'arco e' gia' pieno: la molla si azzera senza muoversi, e non resta indietro per l'uscita.
    val bezel = remember { Animatable(if (working) 0f else rotaryLevel) }
    LaunchedEffect(rotaryLevel, still, working) {
      val target = if (working) 0f else rotaryLevel
      if (still || working) bezel.snapTo(target)
      else if (bezel.value != target || bezel.isRunning) bezel.animateTo(target, FluidMotion.snappy())
    }
    // Il livello lo legge solo il disegno: qui si ricompone quando l'arco del gesto compare o sparisce.
    val gestureLevel = { if (distance > 0f) (distance / threshold).coerceAtMost(1f) else bezel.value }
    val pulling by remember(this, threshold) { derivedStateOf { distance > 0f || bezel.value > 0f } }
    // Se il lavoro comincia mentre un gesto mostra gia' l'arco, l'arco resta opaco: niente dissolvenza dal vuoto. Il
    // gesto di prima va ricordato, perche' `refreshing` rifa' questa istanza con la distanza a zero.
    val pulledBefore = remember { booleanArrayOf(false) }
    val takesOver = remember(working) { working && pulledBefore[0] }
    SideEffect { pulledBefore[0] = pulling && !working }
    // R40-B1 · n. 13: chiesto da codice o dall'accessibilita' entra ed esce con `crossFade`.
    val presence = remember { Animatable(if (working) 1f else 0f) }
    LaunchedEffect(refreshing, working, still) {
      val target = if (working) 1f else 0f
      if (still || takesOver) presence.snapTo(target)
      else if (presence.value != target) presence.animateTo(target, FluidMotion.crossFade())
      if (refreshing) wait.end()
    }
    val fading by remember(presence) { derivedStateOf { presence.value > 0f } }
    val shown = working || (fading && !still)
    if (!shown && !pulling) return
    val semantics = if (refreshing) Modifier.semantics {
      liveRegion = LiveRegionMode.Polite
      stateDescription = strings.refreshing
      progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    } else Modifier
    val opaque = takesOver || still || (pulling && !working)
    FluidEdgeLevelArc(
      level = if (shown) FullLevel else gestureLevel,
      modifier = semantics.graphicsLayer {
        alpha = if (opaque) 1f else presence.value
      },
      startAngle = -120f,
      sweepAngle = 60f,
      glow = if (reduced) 0.dp else FluidWearDimens.EdgeRingGlow,
    )
  }
}

private val FullLevel: () -> Float = { 1f }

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

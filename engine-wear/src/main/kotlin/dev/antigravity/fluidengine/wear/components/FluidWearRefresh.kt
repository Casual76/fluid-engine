package dev.antigravity.fluidengine.wear.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.rotary.onPreRotaryScrollEvent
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
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.wear.theme.FluidWearDimens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val RefreshDistance = 48.dp
private const val BezelSteps = 3
private const val RotaryReleaseMillis = 220L

@Composable
internal fun rememberWearRefresh(
  state: TransformingLazyColumnState,
  onRefresh: () -> Unit,
  refreshing: Boolean,
): WearRefresh {
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  val lowRes = remember(context) { hasLowResRotary(context) }
  val threshold = with(LocalDensity.current) { RefreshDistance.toPx() }
  val strings = LocalFluidWearRefreshStrings.current
  val callback by rememberUpdatedState(onRefresh)
  val haptics by rememberUpdatedState(LocalFluidHaptics.current)
  val pull = remember(state, scope, threshold, lowRes, strings, refreshing) {
    WearRefresh(state, scope, threshold, lowRes, strings, refreshing) {
      haptics.play(FluidHapticEvent.Threshold)
      callback()
    }
  }
  DisposableEffect(pull) { onDispose { pull.cancel() } }
  return pull
}

/** Il polso ha un solo gesto alla volta. La lista conserva il fuoco e lo scorrimento normale. */
internal class WearRefresh(
  private val state: TransformingLazyColumnState,
  private val scope: CoroutineScope,
  private val threshold: Float,
  private val lowRes: Boolean,
  private val strings: FluidWearRefreshStrings,
  private val refreshing: Boolean,
  private val request: () -> Unit,
) : NestedScrollConnection {
  private var distance by mutableFloatStateOf(0f)
  private var rotaryRelease: Job? = null

  val modifier = if (refreshing) Modifier else Modifier
    .nestedScroll(this)
    .onPreRotaryScrollEvent { turn(it.verticalScrollPixels) }
    .semantics {
      customActions = listOf(CustomAccessibilityAction(strings.refresh) {
        cancel()
        request()
        true
      })
    }

  override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
    if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
    if (rotaryRelease != null) cancel()
    // Solo il dito oltre la cima. Invertendo il gesto si restituisce subito alla lista il tratto in più.
    if (state.canScrollBackward || (distance == 0f && available.y < 0f)) return Offset.Zero
    val consumed = available.y.coerceAtLeast(-distance)
    distance += consumed
    return Offset(0f, consumed)
  }

  override suspend fun onPreFling(available: Velocity): Velocity {
    if (rotaryRelease != null || distance == 0f) return Velocity.Zero
    release()
    return Velocity(0f, available.y.coerceAtLeast(0f))
  }

  private fun turn(pixels: Float): Boolean {
    if (!pixels.isFinite() || pixels == 0f) return false
    if (state.canScrollBackward || pixels > 0f) {
      cancel()
      return false
    }
    // La ghiera non manda un "dito alzato". Il silenzio dopo l'ultimo scatto chiude il gesto.
    if (rotaryRelease == null) distance = 0f
    rotaryRelease?.cancel()
    distance += if (lowRes) threshold / BezelSteps else -pixels
    rotaryRelease = scope.launch {
      delay(RotaryReleaseMillis)
      release()
    }
    return true
  }

  fun cancel() {
    rotaryRelease?.cancel()
    rotaryRelease = null
    distance = 0f
  }

  private fun release() {
    val armed = distance >= threshold && !state.canScrollBackward
    cancel()
    if (armed) request()
  }

  @Composable
  fun Indicator() {
    if (!refreshing && distance <= 0f) return
    // Arco fra le undici e l'una, lontano dall'indicatore laterale. Segue il dito senza inerzia.
    // In attesa della ricevuta resta pieno e fermo, senza un orologio di animazione.
    val semantics = if (refreshing) Modifier.semantics {
      liveRegion = LiveRegionMode.Polite
      stateDescription = strings.refreshing
      progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    } else Modifier
    FluidEdgeLevelArc(
      level = if (refreshing) 1f else (distance / threshold).coerceIn(0f, 1f),
      modifier = semantics,
      startAngle = -120f,
      sweepAngle = 60f,
      glow = if (LocalFluidMotionPolicy.current.reducedMotion) 0.dp else FluidWearDimens.EdgeRingGlow,
    )
  }
}

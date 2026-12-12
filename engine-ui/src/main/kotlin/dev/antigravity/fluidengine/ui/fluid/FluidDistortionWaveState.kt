package dev.antigravity.fluidengine.ui.fluid

import android.os.SystemClock
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import kotlin.math.abs

/** Controllo di una sola [FluidDistortionWave]. I comandi si danno sul filo della UI, anche dall'overlay. */
@Stable
class FluidDistortionWaveState internal constructor(initiallyRevealed: Boolean) {
  var progress: Float by mutableFloatStateOf(if (initiallyRevealed) 1f else 0f)
    private set
  internal class Run(val forward: Boolean)
  internal var run by mutableStateOf<Run?>(null)
    private set
  internal var settled by mutableStateOf<Run?>(null)
    private set
  val isRunning: Boolean get() = run != null
  val targetRevealed: Boolean get() = run?.forward ?: (progress >= 0.5f)

  /** Va alla seconda vista dalla posizione corrente. */
  fun reveal() = move(true)

  /** Rientra nella sorgente, anche nel mezzo dell'andata. */
  fun reverse() = move(false)

  fun toggle() = move(!targetRevealed)

  /** Riparte da zero, anche con una vista sola. */
  fun play() {
    reset()
    reveal()
  }

  /** Ferma l'orologio sul fotogramma indicato. Nessuna notifica, nemmeno agli estremi. */
  fun seekTo(progress: Float) {
    if (!progress.isFinite()) return
    run = null
    settled = null
    this.progress = progress.coerceIn(0f, 1f)
  }

  /** Interrompe senza notificare e mostra una sola vista. */
  fun reset(revealed: Boolean = false) = seekTo(if (revealed) 1f else 0f)

  private fun move(forward: Boolean) {
    if (run?.forward == forward) return
    if (progress == (if (forward) 1f else 0f)) {
      if (run != null) reset(forward)
      return
    }
    settled = null
    // Un comando dato dalla tastiera non deve recuperare il punto di un tocco lontano.
    // Invertire a metà strada mantiene la stessa inclinazione, anche se il secondo tocco è altrove.
    if (progress == 0f || progress == 1f) {
      val recent = pendingTouch?.takeIf { SystemClock.uptimeMillis() - touchedAt <= 2_000 }
      if (forward || recent != null) touch = recent
    }
    pendingTouch = null
    run = Run(forward)
  }

  internal suspend fun animate(command: Run, style: FluidDistortionWaveStyle, fade: Boolean, scale: Float) {
    val from = progress
    val to = if (command.forward) 1f else 0f
    val length = when {
      fade -> FluidMotion.DistortionWaveFadeMillis * abs(to - from)
      command.forward -> style.durationMillis.toFloat()
      else -> style.durationMillis / style.returnSpeed
    }
    val duration = length * scale * 1_000_000.0
    val start = withFrameNanos { it }
    while (run === command) {
      val elapsed = withFrameNanos { it } - start
      if (run !== command) return
      if (elapsed >= duration) {
        progress = to
        run = null
        settled = command
        return
      }
      val time = (elapsed / duration).toFloat()
      val t = if (!fade && !command.forward) waveCurve(time) else time
      progress = from + (to - from) * t
    }
  }

  internal fun deliver(command: Run, callback: (Boolean) -> Unit) {
    if (settled === command) {
      settled = null
      callback(command.forward)
    }
  }

  internal var host: LayoutCoordinates? = null
  internal var control: LayoutCoordinates? = null
  internal var source by mutableStateOf<Rect?>(null)
  internal var touch by mutableStateOf<Offset?>(null)
  private var pendingTouch: Offset? = null
  private var touchedAt = 0L

  internal fun locate() {
    val parent = host?.takeIf { it.isAttached } ?: return
    val child = control?.takeIf { it.isAttached } ?: return
    val rect = parent.localBoundingBoxOf(child, clipBounds = false)
    if (!rect.isEmpty && rect.isFinite) source = rect
  }

  internal fun contact(point: Offset) {
    val child = control?.takeIf { it.isAttached } ?: return
    if (child.size.width > 0 && child.size.height > 0) {
      touchedAt = SystemClock.uptimeMillis()
      pendingTouch = Offset(point.x / child.size.width, point.y / child.size.height)
    }
  }

  internal fun detach() {
    if (run != null) reset(targetRevealed)
    settled = null
    control = null
    host = null
    source = null
    touch = null
    pendingTouch = null
  }

  internal fun focus(bounds: Rect?): Offset? = bounds?.let {
    touch?.let { point -> Offset(bounds.left + bounds.width * point.x, bounds.top + bounds.height * point.y) }
  }
}

@Composable
fun rememberFluidDistortionWaveState(initiallyRevealed: Boolean = false): FluidDistortionWaveState =
  remember { FluidDistortionWaveState(initiallyRevealed) }

/**
 * Sul controllo che avvia l'onda. Legge il tocco prima del gesto senza consumarlo. Il rettangolo è nel
 * sistema locale del contenitore, anche dentro un elenco che scorre o con un antenato traslato.
 */
fun Modifier.fluidDistortionWaveSource(state: FluidDistortionWaveState): Modifier = composed {
  val slot = remember(state) { arrayOfNulls<LayoutCoordinates>(1) }
  DisposableEffect(state) {
    onDispose {
      if (state.control === slot[0]) {
        state.control = null
        if (!state.isRunning && state.progress == 0f) state.source = null
      }
    }
  }
  Modifier.onGloballyPositioned {
    slot[0] = it
    state.control = it
    state.locate()
  }.pointerInput(state) {
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      state.contact(down.position)
    }
  }
}

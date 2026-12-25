package dev.antigravity.fluidglass.engine

import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.runtime.Immutable
import kotlin.math.ceil

/** Un fotogramma come lo racconta Android: quanto e' durato, e la scadenza che aveva (da Android 12). */
@Immutable
internal data class FrameSample(val totalNanos: Long, val deadlineNanos: Long? = null)

/** La misura finita, in millisecondi. */
@Immutable
internal data class FrameReport(
  val frames: List<Float>,
  val median: Float,
  val p95: Float,
  val late: Int,
  /** La scadenza: quella di Android, o un periodo dello schermo dove Android non la dice. */
  val deadline: Float,
  val refreshHz: Int,
)

/** Nullo se non e' arrivato nessun fotogramma: da ferma l'app non disegna, ed e' una risposta anche quella. */
internal fun summarize(samples: List<FrameSample>, refreshHz: Float): FrameReport? {
  if (samples.isEmpty()) return null
  val period = 1000f / refreshHz.coerceAtLeast(1f)
  val ms = samples.map { it.totalNanos / 1e6f }
  val sorted = ms.sorted()
  fun at(share: Float) = sorted[(ceil(sorted.size * share).toInt() - 1).coerceIn(0, sorted.lastIndex)]
  val deadlines = samples.mapNotNull { it.deadlineNanos }.filter { it > 0 }.map { it / 1e6f }.sorted()
  val deadline = deadlines.getOrNull(deadlines.size / 2) ?: period
  // La regola di Android: la scadenza e' rispettata solo se la durata totale le resta sotto (documentazione di FrameMetrics.DEADLINE).
  val late = samples.count { s -> s.totalNanos / 1e6f >= (s.deadlineNanos?.takeIf { it > 0 }?.let { it / 1e6f } ?: period) }
  return FrameReport(ms, at(.5f), at(.95f), late, deadline, Math.round(refreshHz))
}

/** Da dove arrivano i fotogrammi. [watch] comincia ad ascoltare e rende come si smette. */
internal fun interface FrameSource {
  fun watch(on: (FrameSample) -> Unit): () -> Unit
}

/**
 * Ascolta i fotogrammi della finestra con `FrameMetrics`, su un filo suo: chi misura non deve pesare su quello che misura. Il primo disegno
 * di una finestra non conta.
 */
internal class WindowFrames(private val window: Window) : FrameSource {
  override fun watch(on: (FrameSample) -> Unit): () -> Unit {
    val thread = HandlerThread("misura").apply { start() }
    val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
      if (metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) != 1L) {
        val deadline = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) metrics.getMetric(FrameMetrics.DEADLINE) else null
        on(FrameSample(metrics.getMetric(FrameMetrics.TOTAL_DURATION), deadline))
      }
    }
    window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper))
    return {
      runCatching { window.removeOnFrameMetricsAvailableListener(listener) }
      thread.quitSafely()
    }
  }
}

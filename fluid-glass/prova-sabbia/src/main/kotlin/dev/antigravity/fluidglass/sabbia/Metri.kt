package dev.antigravity.fluidglass.sabbia

import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
import java.util.Locale

/** Un fotogramma come lo racconta Android, in millisecondi. [vsync] e' in nanosecondi, sull'orologio di `System.nanoTime`. */
class Fotogramma(val vsync: Long, val gpu: Float, val principale: Float, val resa: Float, val totale: Float)

/** Raccoglie `FrameMetrics` su un filo suo, cosi' la misura non pesa sul filo che disegna. */
class Metri(private val window: Window) : Window.OnFrameMetricsAvailableListener {
  private val filo = HandlerThread("metri").apply { start() }
  private val lista = ArrayList<Fotogramma>(4096)
  private var persiDaAndroid = 0

  fun parti() = window.addOnFrameMetricsAvailableListener(this, Handler(filo.looper))
  fun chiudi() { runCatching { window.removeOnFrameMetricsAvailableListener(this) }; filo.quitSafely() }

  override fun onFrameMetricsAvailable(w: Window, m: FrameMetrics, persi: Int) {
    fun ms(k: Int) = m.getMetric(k) / 1e6f
    val gpu = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ms(FrameMetrics.GPU_DURATION) else -1f
    val f = Fotogramma(
      m.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP), gpu,
      ms(FrameMetrics.INPUT_HANDLING_DURATION) + ms(FrameMetrics.ANIMATION_DURATION) + ms(FrameMetrics.LAYOUT_MEASURE_DURATION) + ms(FrameMetrics.DRAW_DURATION),
      ms(FrameMetrics.SYNC_DURATION) + ms(FrameMetrics.COMMAND_ISSUE_DURATION) + ms(FrameMetrics.SWAP_BUFFERS_DURATION),
      ms(FrameMetrics.TOTAL_DURATION),
    )
    synchronized(lista) { lista.add(f); persiDaAndroid += persi }
  }

  fun fra(da: Long, a: Long): List<Fotogramma> = synchronized(lista) { lista.filter { it.vsync in da until a } }
  /** Butta quello che c'e' prima: cinque minuti a 120 al secondo sono 36 000 righe. */
  fun dimentica(prima: Long) = synchronized(lista) { lista.removeAll { it.vsync < prima }; Unit }
  /** Fotogrammi che Android non ha fatto in tempo a raccontare. */
  val nonRaccontati: Int get() = synchronized(lista) { persiDaAndroid }
}

/** Mediana, 95%, massimo e quanti stanno sopra una soglia. */
class Riassunto(valori: List<Float>) {
  private val v = valori.sorted()
  val quanti = v.size
  val mediana = quota(.5f); val p95 = quota(.95f); val massimo = v.lastOrNull() ?: 0f
  fun oltre(soglia: Float) = v.count { it > soglia }
  /** Il valore sotto cui sta quella parte dei fotogrammi: sempre uno misurato, mai una media fra due. */
  private fun quota(q: Float) = if (v.isEmpty()) 0f else v[(kotlin.math.ceil(q * v.size).toInt() - 1).coerceIn(0, v.size - 1)]
}

/** Frequenza vera dello schermo mentre si muove, e quanti fotogrammi sono mancati. */
class Ritmo(vsync: List<Long>, periodo: Float) {
  private val passi = vsync.sorted().zipWithNext { a, b -> (b - a) / 1e6f }
  val hz = Riassunto(passi).mediana.let { if (it > 0f) 1000f / it else 0f }
  val saltati = passi.sumOf { ((it / periodo) + .5f).toInt().minus(1).coerceAtLeast(0) }
}

fun Float.testo(cifre: Int = 2): String = String.format(Locale.ROOT, "%.${cifre}f", this)

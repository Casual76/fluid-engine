package dev.antigravity.fluidglass.guide

import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Chi si tiene ancora per mano, e quanto. Il ponte fra due gocce lo disegna l'engine, che pero' non dice ne' quanto e' largo ne' quando si rompe:
 * qui c'e' la **stessa legge** del suo raccordo (`physicsNeckPairBlend`) e della sua sagoma (`GlassFieldKernelPairs`), sugli stessi pezzi. Serve a due
 * cose: la sabbia sotto il vetro ha la stessa sagoma del vetro ([GuideMotion.stones]), e nel passo 4 tatto e «fatto» cadono nel fotogramma in cui il
 * ponte si vede sparire. Una prova confronta i raccordi e la sagoma numero per numero: se l'engine cambia la sua, cade. L'ha scritta OP2.
 *
 * **Ogni coppia ha il suo ponte**, quello che avrebbe da sola: l'ordine dei pezzi non conta, e una terza goccia non toglie un ponte che c'e'.
 *
 * Niente oggetti: si chiama a ogni movimento.
 */
internal class Bridges {
  private val x = FloatArray(Max); private val y = FloatArray(Max); private val w = FloatArray(Max); private val h = FloatArray(Max); private val r = FloatArray(Max)
  private val pairs = FloatArray(Max * (Max - 1) / 2)
  private var widest = 0f
  private var count = 0
  // Gli appoggi di [field], uno per pezzo.
  private val far = FloatArray(Max); private val share = FloatArray(Max); private val pull = FloatArray(Max)

  /** I pezzi di adesso. [blend] e' il raggio del ponte in pixel; zero dove il vetro non sa fare ponti: li' ci si tiene solo toccandosi. */
  fun read(pieces: List<FluidForm.Slab>, blend: Float) {
    count = min(pieces.size, Max)
    for (i in 0 until count) {
      val f = pieces[i].frame
      x[i] = f.center.x; y[i] = f.center.y; w[i] = f.width / 2f; h[i] = f.height / 2f; r[i] = min(pieces[i].cornerRadii.topLeft, min(w[i], h[i]))
    }
    widest = 0f
    for (i in 1 until count) for (j in 0 until i) pair(axisGap(i, j), r[i] + r[j], blend).let { pairs[index(i, j)] = it; widest = max(widest, it) }
  }

  /** Il raccordo fra due pezzi, in pixel. Zero: non si uniscono. */
  fun between(a: Int, b: Int): Float = if (a == b) 0f else pairs[index(max(a, b), min(a, b))]

  /** Vero se nessun ponte arriva al pezzo [piece]. Con [slack] serve un ponte largo almeno cosi' perche' conti: chi e' libero non si riattacca per un filo. */
  fun isAlone(piece: Int, slack: Float = 0f): Boolean {
    for (j in 0 until count) if (j != piece && joined(piece, j, slack)) return false
    return true
  }

  /** Quanta sabbia c'e' fra due pezzi, sulla linea dei centri: negativo se si toccano. */
  fun gap(a: Int, b: Int): Float = hypot(x[a] - x[b], y[a] - y[b]) - min(w[a], h[a]) - min(w[b], h[b])

  /** Vetro ininterrotto da un centro all'altro. */
  private fun joined(a: Int, b: Int, slack: Float): Boolean {
    for (s in 1 until Samples) { val t = s / Samples.toFloat(); if (field(x[a] + (x[b] - x[a]) * t, y[a] + (y[b] - y[a]) * t) > -slack) return false }
    return true
  }

  /**
   * La distanza dal bordo del vetro fuso, negativa dentro: `GlassFieldKernelPairs` dell'engine, che spiega la formula. La stessa sta nella sabbia
   * (`unione` in `SandCommonAgsl`).
   */
  fun field(px: Float, py: Float): Float {
    var d = Float.MAX_VALUE; var next = d
    for (i in 0 until count) { far[i] = slab(i, px, py); next = min(next, max(far[i], d)); d = min(d, far[i]) }
    if (next - d >= widest) return d
    for (i in 0 until count) share[i] = if (far[i] <= d) Seed else 0f
    var best = d; var digging = 0; var span = 0f
    for (i in 1 until count) for (j in 0 until i) {
      val k = pairs[index(i, j)]; if (k <= 0f) continue
      val apart = far[i] - far[j]; val near = max(1f - abs(apart) / k, 0f); val dip = max(.25f * k * near * near - min(far[i], far[j]) + d, 0f)
      val part = dip * dip; val m = .5f + .5f * (apart / k).coerceIn(-1f, 1f)
      share[j] += part * m; share[i] += part * (1f - m); span += part * k; best = min(best, d - dip); if (dip > 0f) digging++
    }
    var total = 0f; for (i in 0 until count) total += share[i]
    // Dove si incontrano due ponti i pesi fanno un passo verso il minimo: senza, nell'angolo il contorno avrebbe una piega.
    if (digging > 1) {
      for (i in 0 until count) {
        pull[i] = far[i] - d
        for (j in 0 until i) { val k = pairs[index(i, j)]; pull[i] -= k * share[j] / total; pull[j] -= k * share[i] / total }
      }
      var mean = 0f; for (i in 0 until count) mean += share[i] / total * pull[i]
      val pace = Pace * max(span / total, .001f * widest); total = 0f
      for (i in 0 until count) { share[i] *= exp(((mean - pull[i]) / pace).coerceIn(-8f, 8f)); total += share[i] }
    }
    var value = d
    for (i in 0 until count) {
      value += share[i] / total * (far[i] - d)
      for (j in 0 until i) value -= pairs[index(i, j)] * (share[i] / total) * (share[j] / total)
    }
    return min(best, value)
  }

  private fun slab(i: Int, px: Float, py: Float): Float {
    val qx = abs(px - x[i]) - w[i] + r[i]; val qy = abs(py - y[i]) - h[i] + r[i]
    return hypot(max(qx, 0f), max(qy, 0f)) + min(max(qx, qy), 0f) - r[i]
  }

  private fun axisGap(i: Int, j: Int) = max(abs(x[i] - x[j]) - w[i] - w[j], abs(y[i] - y[j]) - h[i] - h[j])

  private companion object {
    const val Max = FluidForm.Group.MaxPieces
    const val Samples = 24
    /** Il peso di partenza del pezzo piu' vicino: serve a dividere dove nessun ponte arriva, e non si vede. */
    const val Seed = 1e-12f
    /** `GlassPairStep` dell'engine. */
    const val Pace = .4f

    /** Il posto della coppia in [pairs], con `j < i`: lo stesso dell'engine e della sabbia. */
    fun index(i: Int, j: Int) = i * (i - 1) / 2 + j

    /** Fin dove arriva la mano: 1 entro un raggio di ponte, 0 (si rompe) a uno e mezzo, -1 da due in poi. */
    fun reach(gap: Float, blend: Float): Float {
      val t = ((gap - blend) / blend).coerceIn(0f, 1f); return 1f - 2f * t * t * (3f - 2f * t)
    }

    /** Il raccordo piu' grande che sta nel filo di due capi tondi, ogni decimo di distanza fra i centri: la tabella dell'engine. */
    private val At = floatArrayOf(0f, .1f, .2f, .3f, .4f, .5f, .6f, .7f, .8f, .9f, 1f, 1.1f, 1.2f, 1.3f, 1.4f, 1.5f, 1.6f, 1.8f, 2f)
    private val Full = floatArrayOf(0f, .0279f, .0871f, .1835f, .308f, .4519f, .6099f, .7781f, .9536f, 1.1347f, 1.3199f, 1.5082f, 1.699f, 1.8917f, 2.0859f, 2.2815f, 2.4779f, 2.8733f, 3.2709f)

    private fun fullest(c: Float): Float {
      if (c <= 0f) return 0f
      var i = 1; while (i < At.size - 1 && At[i] < c) i++
      return Full[i - 1] + (Full[i] - Full[i - 1]) * (c - At[i - 1]) / (At[i] - At[i - 1])
    }

    fun pair(gap: Float, ends: Float, blend: Float): Float {
      if (blend <= 0f || ends <= 0f) return 0f
      val r = ends / 2f; val c = max(ends + gap, 0f) / 2f; val full = fullest(c / r) * r
      if (gap <= 0f) return full
      val alive = reach(gap, blend)
      if (alive <= -1f) return 0f
      val held = if (full >= 2f * gap) 1f else ((full / (2f * gap) - .75f) / .25f).coerceIn(0f, 1f)
      val bridge = min(2f * gap, full) * held
      val k = when {
        alive < 0f -> bridge * (1f + alive)
        full > 2f * gap -> { val waist = alive * max((r + full / 4f) * (r + full / 4f) - c * c, 0f); 4f * (sqrt(c * c + waist) - r) }
        else -> bridge
      }
      return max(k, 0f)
    }
  }
}

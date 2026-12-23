package dev.antigravity.fluidglass.guide

import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Chi si tiene ancora per mano, e quanto. Il ponte fra due gocce lo disegna l'engine, che pero' non dice ne' quanto e' largo ne' quando si rompe:
 * qui c'e' la **stessa legge** del suo raccordo (`physicsNeckPairBlend`), sugli stessi pezzi. Serve a due cose: la sabbia sotto il vetro ha la stessa
 * sagoma del vetro ([GuideMotion.stones]), e nel passo 4 tatto e «fatto» cadono nel fotogramma in cui il ponte si vede sparire. Una prova confronta i
 * due raccordi numero per numero: se l'engine cambia la sua, cade. L'ha scritta OP2.
 *
 * Niente oggetti: si chiama a ogni movimento.
 */
internal class Bridges {
  private val x = FloatArray(Max); private val y = FloatArray(Max); private val w = FloatArray(Max); private val h = FloatArray(Max); private val r = FloatArray(Max)
  /** Il raccordo di ogni pezzo con quelli che lo precedono, in pixel. */
  val blends = FloatArray(Max)
  private var count = 0

  /** I pezzi di adesso. [blend] e' il raggio del ponte in pixel; zero dove il vetro non sa fare ponti: li' ci si tiene solo toccandosi. */
  fun read(pieces: List<FluidForm.Slab>, blend: Float) {
    count = min(pieces.size, Max)
    for (i in 0 until count) {
      val f = pieces[i].frame
      x[i] = f.center.x; y[i] = f.center.y; w[i] = f.width / 2f; h[i] = f.height / 2f; r[i] = min(pieces[i].cornerRadii.topLeft, min(w[i], h[i]))
    }
    var nearest = Float.MAX_VALUE
    for (i in 1 until count) for (j in 0 until i) nearest = min(nearest, axisGap(i, j))
    val neck = reach(nearest, blend)
    blends[0] = 0f
    for (i in 1 until count) {
      var gap = Float.MAX_VALUE; var ends = 0f
      for (j in 0 until i) { val g = axisGap(i, j); if (g < gap) { gap = g; ends = r[i] + r[j] } }
      blends[i] = pair(gap, ends, blend, neck)
    }
  }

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

  /** La distanza dal bordo del vetro fuso, negativa dentro: `glassField` dell'engine. */
  fun field(px: Float, py: Float): Float {
    var d = slab(0, px, py)
    for (i in 1 until count) {
      val a = slab(i, px, py); val k = max(blends[i], 1e-4f); val m = (.5f + .5f * (a - d) / k).coerceIn(0f, 1f)
      d = a + (d - a) * m - k * m * (1f - m)
    }
    return d
  }

  private fun slab(i: Int, px: Float, py: Float): Float {
    val qx = abs(px - x[i]) - w[i] + r[i]; val qy = abs(py - y[i]) - h[i] + r[i]
    return hypot(max(qx, 0f), max(qy, 0f)) + min(max(qx, qy), 0f) - r[i]
  }

  private fun axisGap(i: Int, j: Int) = max(abs(x[i] - x[j]) - w[i] - w[j], abs(y[i] - y[j]) - h[i] - h[j])

  private companion object {
    const val Max = FluidForm.Group.MaxPieces
    const val Samples = 24

    /** Fin dove arriva la mano: 1 entro un raggio di ponte, 0 (si rompe) a uno e mezzo, -1 da due in poi. */
    fun reach(gap: Float, blend: Float): Float {
      if (blend <= 0f) return -1f
      val t = ((gap - blend) / blend).coerceIn(0f, 1f); return 1f - 2f * t * t * (3f - 2f * t)
    }

    /** Il raccordo piu' grande che sta nel filo di due capi tondi, ogni decimo di distanza fra i centri: la tabella dell'engine. */
    private val At = floatArrayOf(0f, .1f, .2f, .3f, .4f, .5f, .6f, .7f, .8f, .9f, 1f, 1.1f, 1.2f, 1.3f, 1.4f, 1.5f, 1.6f, 1.8f, 2f)
    private val Full = floatArrayOf(0f, .0279f, .0871f, .1835f, .308f, .4519f, .6099f, .7781f, .9536f, 1.1347f, 1.3199f, 1.5082f, 1.699f, 1.8917f, 2.0859f, 2.2815f, 2.4779f, 2.8733f, 3.2709f)
    private const val Touch = (1f + 1.3199f / 4f) * (1f + 1.3199f / 4f) - 1f

    private fun widest(c: Float): Float {
      if (c <= 0f) return 0f
      var i = 1; while (i < At.size - 1 && At[i] < c) i++
      return Full[i - 1] + (Full[i] - Full[i - 1]) * (c - At[i - 1]) / (At[i] - At[i - 1])
    }

    fun pair(gap: Float, ends: Float, blend: Float, neck: Float): Float {
      if (blend <= 0f || ends <= 0f) return 0f
      val r = ends / 2f; val c = max(ends + gap, 0f) / 2f; val full = widest(c / r) * r
      if (gap <= 0f) return if (neck <= 0f) 0f else (sqrt(1f + Touch * neck) - 1f) / (sqrt(1f + Touch) - 1f) * full
      val alive = min(neck, reach(gap, blend))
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

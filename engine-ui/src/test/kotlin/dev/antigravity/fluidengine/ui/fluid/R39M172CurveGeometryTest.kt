package dev.antigravity.fluidengine.ui.fluid

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · M-172 (Pampa Mail, F8.6) · «La curva morbida di `FluidLineChart` scende e risale fra giorni a 0 e a 1, andando sotto
 * zero o sopra il dato.»
 *
 * **Sola geometria, senza finestra.** Si costruiscono le cubiche come le costruisce `lineArt` (il punto di controllo a un
 * terzo del passo, con la tangente di [fluidMonotoneTangents]) e si campionano: fra due punti la curva non deve uscire dai
 * loro due valori. Le serie sono quelle della richiesta (`0, 1, 0, 0, 1, 1, 0`), con passi uguali e con passi diversi
 * sull'asse x, in pixel come le vede il disegno (y in basso, scalata sull'altezza dell'area).
 */
class R39M172CurveGeometryTest {

  /** Un campione della curva: dove (quale tratto, a che punto) e quanto vale, con i due valori fra cui deve stare. */
  private class Sample(val segment: Int, val u: Double, val y: Double, val low: Double, val high: Double)

  /** Le cubiche di una serie, come in `lineArt`: P1 = P0 + (dx/3, t0·dx/3), P2 = P3 − (dx/3, t1·dx/3). */
  private fun sampled(xs: FloatArray, ys: FloatArray, steps: Int = 64): List<Sample> {
    val t = fluidMonotoneTangents(xs, ys)
    val out = mutableListOf<Sample>()
    for (i in 0 until xs.size - 1) {
      val dx = xs[i + 1] - xs[i]
      val y0 = ys[i].toDouble()
      val y1 = (ys[i] + t[i] * dx / 3f).toDouble()
      val y2 = (ys[i + 1] - t[i + 1] * dx / 3f).toDouble()
      val y3 = ys[i + 1].toDouble()
      for (k in 0..steps) {
        val u = k.toDouble() / steps
        val m = 1 - u
        val y = m * m * m * y0 + 3 * m * m * u * y1 + 3 * m * u * u * y2 + u * u * u * y3
        out += Sample(i, u, y, min(y0, y3), max(y0, y3))
      }
    }
    return out
  }

  /** Di quanto, al peggio, la curva esce dai due valori del suo tratto (in pixel; 0 se non esce). */
  private fun worstOvershoot(xs: FloatArray, ys: FloatArray): Double =
    sampled(xs, ys).maxOf { max(it.low - it.y, it.y - it.high).coerceAtLeast(0.0) }

  private fun pixels(values: List<Float>, xs: FloatArray, height: Float = 180f, top: Float = 12f): FloatArray {
    val hi = max(values.max(), 1f)
    return FloatArray(values.size) { top + height - values[it] / hi * height }
  }

  private val uniform = FloatArray(7) { 36f + it * 48f }
  private val uneven = floatArrayOf(36f, 60f, 190f, 214f, 310f, 330f, 480f)

  private val requested = listOf(
    listOf(0f, 1f, 0f, 0f, 1f, 1f, 0f),
    listOf(1f, 0f, 1f, 0f, 0f, 1f, 1f),
    listOf(0f, 0f, 0f, 1f, 0f, 0f, 0f),
    listOf(1f, 1f, 0f, 0f, 1f, 0f, 1f),
    listOf(0f, 1f),
    listOf(0f, 0f, 1f, 1f, 0f, 0f),
  )

  @Test
  fun `una serie di giorni a 0 e a 1 non esce mai dai due valori del suo tratto`() {
    for (values in requested) {
      val xs = if (values.size == uniform.size) uniform else FloatArray(values.size) { 36f + it * 48f }
      val ys = pixels(values, xs)
      assertEquals("passi uguali, $values", 0.0, worstOvershoot(xs, ys), 1e-3)
    }
  }

  @Test
  fun `la stessa serie con passi diversi sull'asse x non esce dai due valori`() {
    for (values in requested.filter { it.size == uneven.size }) {
      val ys = pixels(values, uneven)
      assertEquals("passi diversi, $values", 0.0, worstOvershoot(uneven, ys), 1e-3)
    }
    // Passi molto diversi fra loro (un mese corto accanto a uno lungo), con le stesse serie.
    val wild = floatArrayOf(10f, 14f, 80f, 82f, 300f, 420f, 424f)
    for (values in requested.filter { it.size == wild.size }) {
      assertEquals("passi molto diversi, $values", 0.0, worstOvershoot(wild, pixels(values, wild)), 1e-3)
    }
  }

  @Test
  fun `una curva fra due giorni uguali resta piatta e un giorno a 0 non scende sotto lo zero`() {
    val values = listOf(0f, 1f, 0f, 0f, 1f, 1f, 0f)
    val ys = pixels(values, uniform)
    val baseline = ys.max() // lo zero, in pixel: il fondo dell'area (y cresce verso il basso)
    val top = ys.min() // l'uno
    val samples = sampled(uniform, ys)
    assertTrue("sotto lo zero di ${samples.maxOf { it.y } - baseline} px", samples.all { it.y <= baseline + 1e-3 })
    assertTrue("sopra l'uno di ${top - samples.minOf { it.y }} px", samples.all { it.y >= top - 1e-3 })
    // Fra due giorni a 0 (e fra due a 1) la curva e' una retta: nessuna onda.
    for ((a, b) in listOf(2 to 3, 4 to 5)) {
      samples.filter { it.segment == a }.forEach { assertEquals(ys[a].toDouble(), it.y, 1e-3) }
      assertEquals(ys[a], ys[b])
    }
  }

  @Test
  fun `la curva e' monotona dentro ogni tratto, non solo dentro i suoi due valori`() {
    // Monotona vuol dire: mai su e poi giu' fra due punti. Si controlla il verso di ogni passo del campione.
    for (values in requested) {
      val xs = FloatArray(values.size) { 36f + it * 48f }
      val ys = pixels(values, xs)
      sampled(xs, ys).groupBy { it.segment }.forEach { (segment, run) ->
        val rising = ys[segment + 1] < ys[segment] // in pixel «su» e' y che scende
        run.zipWithNext().forEach { (a, b) ->
          val step = b.y - a.y
          if (ys[segment + 1] == ys[segment]) {
            assertEquals("tratto $segment di $values", 0.0, step, 1e-3)
          } else if (rising) {
            assertTrue("tratto $segment di $values scende e risale", step <= 1e-3)
          } else {
            assertTrue("tratto $segment di $values sale e riscende", step >= -1e-3)
          }
        }
      }
    }
  }

  @Test
  fun `a caso, con passi e valori qualunque, la curva non esce mai dai due valori`() {
    val random = Random(172)
    repeat(4_000) { round ->
      val n = random.nextInt(2, 12)
      val xs = FloatArray(n)
      var x = 20f
      for (i in 0 until n) {
        xs[i] = x
        x += listOf(4f, 11f, 11f, 24f, 48f, 160f).random(random)
      }
      val values = List(n) { listOf(0f, 1f, 0f, 1f, 0.5f, 2f, 3f).random(random) }
      val ys = pixels(values, xs)
      val worst = worstOvershoot(xs, ys)
      assertTrue("giro $round, $values su ${xs.toList()}: esce di $worst px", worst <= 1e-3)
    }
  }

  @Test
  fun `i due bordi di una fascia stanno ciascuno fra i valori del proprio tratto`() {
    // La fascia (R36, FW-08) usa le stesse tangenti per il bordo alto e per il basso: ognuno non inventa picchi.
    val lower = listOf(0f, 0f, 1f, 0f, 0f, 1f, 0f)
    val upper = listOf(1f, 1f, 1f, 1f, 1f, 1f, 1f)
    for (edge in listOf(lower, upper)) {
      assertEquals(0.0, worstOvershoot(uniform, pixels(edge, uniform)), 1e-3)
      assertEquals(0.0, worstOvershoot(uneven, pixels(edge, uneven)), 1e-3)
    }
  }

  @Test
  fun `le tangenti valgono zero dove la serie cambia verso o resta ferma`() {
    val ys = pixels(listOf(0f, 1f, 0f, 0f, 1f, 1f, 0f), uniform)
    val t = fluidMonotoneTangents(uniform, ys)
    // Un massimo o un minimo locale (indici 1, 2/3, 4/5) non ha pendenza: la curva li tocca senza superarli.
    for (i in 1..5) assertEquals("tangente $i", 0f, abs(t[i]), 1e-4f)
  }
}

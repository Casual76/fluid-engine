package dev.antigravity.fluidengine.ui.fluid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * F8.27 · La corsa del foglio pagina del visore ([fluidPageSheetTravel]) sulla molla con cui l'host porta in scena i fogli
 * (`FluidMotion.PopoverOpenY`, smorzamento 0,74 e rigidezza 260): il foglio arriva in cima fermo, mai oltre, e con i tempi
 * di prima (Apple: 95% a 200 ms, WWDC25 219).
 */
class F8p27PageSheetTest {
  private fun spring(ms: Int): Float {
    val z = 0.74
    val w = sqrt(260.0)
    val t = ms / 1000.0
    val wd = w * sqrt(1 - z * z)
    return (1 - exp(-z * w * t) * (cos(wd * t) + z * w / wd * sin(wd * t))).toFloat()
  }

  @Test fun `arriva in cima e non la supera mai, neanche con la molla oltre`() {
    val course = (0..600 step 4).map { fluidPageSheetTravel(spring(it)) }
    assertTrue("mai oltre la cima: ${course.max()}", course.all { it <= 1f })
    // A 600 ms la molla è un millesimo sotto 1 (il secondo mezzo giro): meno di 0,05 px su 1700.
    assertEquals(1f, course.last(), 3e-5f)
    // Monotona finché la molla sale; quando la molla rientra da oltre 1 il foglio resta in cima.
    val rise = course.takeWhile { it < 1f }
    assertTrue(rise.zipWithNext().all { (a, b) -> b >= a })
    // Dopo l'arrivo resta fermo: la molla scende sotto 1 di un millesimo a ≈580 ms, che qui è meno di 0,05 px su 1700.
    assertTrue("dopo l'arrivo resta fermo", course.dropWhile { it < 1f }.all { it >= 0.99997f })
  }

  @Test fun `l'arrivo e' morbido, i tempi sono quelli di prima`() {
    assertEquals(0.5f, fluidPageSheetTravel(0.5f), 0f)
    assertEquals(0.8f, fluidPageSheetTravel(0.8f), 1e-6f)
    assertTrue("al 99% a 198 ms: ${fluidPageSheetTravel(spring(198))}", fluidPageSheetTravel(spring(198)) >= 0.985f)
    assertTrue("oltre il 95% a 191 ms", fluidPageSheetTravel(spring(191)) >= 0.95f)
    // La pendenza all'arrivo tende a zero: l'ultimo passo di 8 ms è molto più corto di quello che taglia la molla.
    val soft = fluidPageSheetTravel(spring(222)) - fluidPageSheetTravel(spring(214))
    val cut = spring(222).coerceAtMost(1f) - spring(214)
    assertTrue("l'ultimo passo $soft contro $cut", soft < cut / 4f)
    // Continua all'ingresso dell'arrivo (nessun gradino di velocità).
    val before = fluidPageSheetTravel(0.8f) - fluidPageSheetTravel(0.79f)
    val after = fluidPageSheetTravel(0.81f) - fluidPageSheetTravel(0.8f)
    assertEquals(before, after, 0.0005f)
  }

  /** Una molla critica di rigidezza [k] da [x0] a 0 con velocità iniziale [v0], al tempo [t] in secondi. */
  private fun critical(k: Double, t: Double, x0: Double, v0: Double): Double {
    val w = sqrt(k)
    return (x0 + (v0 + w * x0) * t) * exp(-w * t)
  }

  @Test fun `lasciato col dito esce da dove e' arrivato, alla velocita' del dito e senza salti`() {
    val height = 1740f
    val release = 328f
    val finger = 1090.0 // px/s verso il basso, il dito della prova dei fotogrammi
    val k = FluidPageSheetFlingStiffness.toDouble()
    val w = sqrt(k)
    // L'uscita dell'host (PopoverExit, critica a 420) dal foglio in scena a zero; il dito che decade (bersaglio a v/ω).
    fun course(t: Double) = fluidPageSheetTravel(critical(420.0, t, 1.0, 0.0).toFloat())
    fun sink(t: Double) = (release + finger / w * (1 - exp(-w * t))).toFloat()
    val frames = (0..14).map { it / 30.0 }
    val path = frames.map { fluidPageSheetTranslation(sink(it), height, course(it)) }
    assertEquals("parte da dove l'ha lasciato il dito", release, path.first(), 0.01f)
    assertTrue("scende soltanto: $path", path.zipWithNext().all { (a, b) -> b >= a })
    // Al rilascio la velocità è quella del dito (la corsa dell'host parte da ferma).
    val start = (fluidPageSheetTranslation(sink(0.001), height, course(0.001)) - release) / 0.001f
    assertEquals("alla velocità del dito: $start px/s", finger.toFloat(), start, 60f)
    val steps = path.zipWithNext { a, b -> b - a }
    assertTrue("niente salti: il passo più lungo ${steps.max()} px su $height", steps.max() < 0.3f * height)
    assertTrue("a 100 ms è ancora in scena: ${path[3]}", path[3] < 0.8f * height)
    assertTrue("a 400 ms è uscito: ${path[12]}", path[12] > 0.98f * height)
    // Prima (la prova rossa): la corsa intera dell'host sommata a una molla del dito verso un bersaglio lontano (290, a
    // un'altezza di finestra). Il foglio usciva in tre fotogrammi.
    val window = 1800.0
    val before = frames.map {
      height * (1f - course(it)) + (release + window - critical(290.0, it, window, -finger)).toFloat()
    }
    val jump = before.zipWithNext { a, b -> b - a }.max()
    assertTrue("prima il passo più lungo era $jump px", jump > 0.4f * height)
  }

  @Test fun `col dito fermo o col foglio in scena la traslazione e' quella di sempre`() {
    assertEquals(0f, fluidPageSheetTranslation(0f, 1740f, 1f), 0f)
    assertEquals(870f, fluidPageSheetTranslation(0f, 1740f, 0.5f), 0f)
    assertEquals(300f, fluidPageSheetTranslation(300f, 1740f, 1f), 0f)
    assertEquals(1740f, fluidPageSheetTranslation(300f, 1740f, 0f), 0f)
  }

  @Test fun `fuori dai limiti e non finito`() {
    assertEquals(0f, fluidPageSheetTravel(-0.2f), 0f)
    assertEquals(1f, fluidPageSheetTravel(1.4f), 0f)
    assertEquals(1f, fluidPageSheetTravel(Float.NaN), 0f)
  }
}

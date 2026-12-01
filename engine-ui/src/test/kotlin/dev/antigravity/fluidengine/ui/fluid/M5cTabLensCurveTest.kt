package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M5c · La lente della bolla al tocco di una scheda, col tempo di Apple Music su iOS 26 (la ripresa di MacStories a 60 Hz,
 * `tab_switch`, fotogrammi 620–637; tempo zero sull'ultimo riposo, f620).
 *
 * Su iOS la lente si gonfia in 50–67 ms (f621–f624), viaggia fino alla scheda nuova (f627, 117 ms), **resta piena** fino a
 * ~180 ms (f628–f630) e si sgonfia insieme alla dissolvenza della pagina: a 200 ms (f632) è ancora una lente, a 217 ms (f633)
 * un velo, a ~250 ms (f635) è a riposo. Alessio sul Tab S9 (R13): «l'animazione è sempre così veloce». Fino a M5c la lente era
 * piena solo fra 100 e 133 ms e cominciava a sgonfiarsi a 133: a 150 ms era già al 74%, a 200 ms all'8%.
 */
internal class M5cTabLensCurveTest {
  private fun pressure(ms: Double, from: Float = 0f): Float =
    tabBarTapLensPressure(from).vectorize(Float.VectorConverter)
      .getValueFromNanos((ms.coerceAtLeast(0.0) * 1_000_000).toLong(),
        AnimationVector1D(from), AnimationVector1D(0f), AnimationVector1D(0f)).value

  @Test fun `la lente del tocco si gonfia in 67 ms e resta piena fino a 180, come Apple Music`() {
    val held = listOf(67.0, 100.0, 133.0, 150.0, 167.0, 175.0).associateWith { pressure(it) }
    assertTrue("la lente è piena da 67 a 175 ms (Apple f624–f630): $held", held.values.all { it >= 0.9f })
    assertTrue("a 33 ms la lente è già a metà strada (Apple f622): ${pressure(33.0)}", pressure(33.0) >= 0.5f)
  }

  @Test fun `la lente si sgonfia fra 180 e 250 ms, insieme alla pagina che si dissolve`() {
    val falling = listOf(200.0, 217.0, 233.0).map { pressure(it) }
    assertTrue("a 200 ms è ancora una lente (Apple f632): ${falling[0]}", falling[0] in 0.35f..0.8f)
    assertTrue("a 217 ms è un velo (Apple f633): ${falling[1]}", falling[1] in 0.08f..0.4f)
    assertTrue("a 233 ms quasi a riposo (Apple f634): ${falling[2]}", falling[2] <= 0.12f)
    assertEquals("a 250 ms a riposo (Apple f635)", 0f, pressure(250.0), 0f)
    assertTrue("scende sempre", falling.zipWithNext().all { (a, b) -> b < a })
  }

  @Test fun `un tocco mentre la lente e' gia' gonfia non la sgonfia prima del tempo`() {
    assertEquals(0.7f, pressure(17.0, from = 0.7f), 0.001f)
    assertTrue(pressure(150.0, from = 0.55f) >= 0.9f)
    assertEquals(0f, pressure(250.0, from = 0.55f), 0f)
  }
}

package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.99 · La scala «manifesto» (FY-12): sopra `displayLarge`, da 40 a 72 sp, taglio Display e Bold, la curva di tracking
 * dell'engine che continua oltre i 34 sp, tracking e interlinea in `em`; la regola delle parole intere. E i colori dati
 * dello sfondo vivo (FY-11): lo stesso conto del tono del tema, e un passaggio che non salta.
 */
class F8p99ManifestoAndLiveColorsTest {

  @Test
  fun `la scala manifesto sta sopra displayLarge e cresce`() {
    val scale = listOf(
      FluidTextStyles.manifestoSmall,
      FluidTextStyles.manifesto,
      FluidTextStyles.manifestoLarge,
      FluidTextStyles.manifestoNumeric,
    )
    assertEquals(listOf(40f, 52f, 64f, 72f), scale.map { it.fontSize.value })
    val display = fluidTypography().displayLarge
    assertTrue(scale.all { it.fontSize.value > display.fontSize.value })
    for (style in scale) {
      assertEquals(FluidDisplayFontFamily, style.fontFamily)
      assertEquals(FontWeight.Bold, style.fontWeight)
      assertEquals("tracking in em", TextUnitType.Em, style.letterSpacing.type)
      assertEquals("interlinea in em", TextUnitType.Em, style.lineHeight.type)
      // Il tracking è la curva dell'engine a quella misura, diviso la misura.
      val expected = fluidTracking(style.fontSize.value).value / style.fontSize.value
      assertEquals(expected, style.letterSpacing.value, 1e-6f)
      assertTrue("stretto come il taglio Display: ${style.letterSpacing}", style.letterSpacing.value in -0.0225f..-0.0205f)
    }
    assertEquals("tnum", FluidTextStyles.manifestoNumeric.fontFeatureSettings)
  }

  @Test
  fun `la curva sotto i 34 sp non cambia, sopra continua`() {
    assertEquals(-0.70f, fluidTracking(34f).value, 1e-6f)
    assertEquals(-0.55f, fluidTracking(28f).value, 1e-6f)
    assertEquals(0f, fluidTracking(13f).value, 1e-6f)
    assertEquals(-1.55f, fluidTracking(72f).value, 1e-6f)
    assertEquals(-1.55f, fluidTracking(96f).value, 1e-6f)
    var previous = fluidTracking(34f).value
    for (size in 35..72) {
      val now = fluidTracking(size.toFloat()).value
      assertTrue("la curva scende piano: $size", now <= previous)
      previous = now
    }
    // Gli stili di prima restano quelli.
    assertEquals(-0.70f, fluidTypography().displayLarge.letterSpacing.value, 1e-6f)
    assertEquals(34.sp, FluidTextStyles.largeNumeric.fontSize)
  }

  @Test
  fun `si va a capo solo fra le parole`() {
    assertTrue(fluidIsWordBreak(' ', 'c'))
    assertTrue(fluidIsWordBreak('a', ' '))
    assertTrue(fluidIsWordBreak('-', 'b'))
    assertTrue(fluidIsWordBreak('/', 'b'))
    assertFalse("dentro un numero", fluidIsWordBreak('4', '.'))
    assertFalse("dentro un numero", fluidIsWordBreak('.', '5'))
    assertFalse("dentro una parola", fluidIsWordBreak('n', 'z'))
  }

  @Test
  fun `i colori dati fanno lo stesso conto del tono del tema`() {
    val scheme = lightColorScheme()
    val theme = liveColors(scheme, FluidHeroTone.Primary, 0.7f)
    val hero = fluidHeroColors(scheme, FluidHeroTone.Primary, urgent = false)
    assertEquals(theme, liveColors(scheme.background, hero.accent, 0.7f))
    val story = liveColors(Color(0xFF0B1E3F), Color(0xFFA1A2F7), 1f)
    assertEquals(Color(0xFF0B1E3F), story.base)
    assertEquals(Color(0xFFA1A2F7), story.a)
    assertEquals("un fondo scuro è il lato scuro", 1f, story.dark, 0f)
    assertEquals("un fondo trasparente diventa opaco", 1f, liveColors(Color(0x800B1E3F), Color.Red, 1f).base.alpha, 0f)
  }

  @Test
  fun `il passaggio fra due colori non salta`() {
    val dark = liveColors(Color(0xFF0B1E3F), Color(0xFFA1A2F7), 1f)
    val light = liveColors(Color(0xFFFFD6E3), Color(0xFFD81B60), 1f)
    assertEquals(dark, lerpLiveColors(dark, light, 0f))
    assertEquals(light, lerpLiveColors(dark, light, 1f))
    val half = lerpLiveColors(dark, light, 0.5f)
    assertNotEquals(dark.base, half.base)
    assertNotEquals(light.base, half.base)
    assertEquals("anche il peso dello scuro passa piano", 0.5f, half.dark, 1e-6f)
    // A passi piccoli il fondo cambia a passi piccoli: niente salti.
    var before = dark.base
    for (step in 1..20) {
      val now = lerpLiveColors(dark, light, step / 20f).base
      assertTrue("passo $step", abs(now.red - before.red) < 0.08f && abs(now.green - before.green) < 0.08f && abs(now.blue - before.blue) < 0.08f)
      before = now
    }
  }

  private fun abs(value: Float) = kotlin.math.abs(value)
}

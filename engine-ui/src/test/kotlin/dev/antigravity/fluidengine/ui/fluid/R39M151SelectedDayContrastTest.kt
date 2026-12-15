package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.theme.fluidAccentPresets
import dev.antigravity.fluidengine.ui.theme.resolveFluidColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · M-151 (Pampa Mail, F5.6). Il giorno scelto del calendario nel foglio data/ora si distingueva poco nel tema scuro:
 * il cerchio era l'accento al 12% sul fondo (1,2:1). Dal 2026 il segno del giorno scelto, sul tema scuro e in AMOLED, sta
 * ad almeno 3:1 sul fondo (soglia dei segni di stato) e il numero ad almeno 4,5:1 sul suo cerchio (soglia dei testi).
 * Sul chiaro non cambia niente: resta il cerchio al 12%, come `DatePicker` di iOS.
 */
class R39M151SelectedDayContrastTest {
  private fun ratio(a: Color, b: Color): Float {
    val high = maxOf(a.luminance(), b.luminance())
    val low = minOf(a.luminance(), b.luminance())
    return (high + 0.05f) / (low + 0.05f)
  }

  /** I fondi su cui sta un calendario: la pagina, la scheda e le superfici del tema, dalla piu' bassa alla piu' alta. */
  private fun grounds(scheme: ColorScheme): Map<String, Color> = mapOf(
    "background" to scheme.background,
    "surface" to scheme.surface,
    "surfaceContainerLowest" to scheme.surfaceContainerLowest,
    "surfaceContainerLow" to scheme.surfaceContainerLow,
    "surfaceContainer" to scheme.surfaceContainer,
    "surfaceContainerHigh" to scheme.surfaceContainerHigh,
    "surfaceContainerHighest" to scheme.surfaceContainerHighest,
  )

  private fun darkSchemes(): Map<String, ColorScheme> = buildMap {
    for ((mode, name) in listOf(ThemeMode.DARK to "scuro", ThemeMode.AMOLED to "AMOLED")) {
      put("$name/di serie", resolveFluidColorScheme(EngineSettings(themeMode = mode), isDark = true))
      for (preset in fluidAccentPresets) {
        val settings = EngineSettings(themeMode = mode, accentMode = AccentMode.CUSTOM_PRESET, customAccentName = preset.name)
        put("$name/${preset.name}", resolveFluidColorScheme(settings, isDark = true))
      }
    }
  }

  @Test
  fun `sul tema scuro e in AMOLED il segno del giorno scelto sta ad almeno 3 a 1 sul fondo`() {
    val failures = mutableListOf<String>()
    for ((name, scheme) in darkSchemes()) {
      val look = fluidCalendarSelectedLook(scheme, isToday = false, dark = true)
      for ((groundName, ground) in grounds(scheme)) {
        val mark = look.fill.compositeOver(ground)
        val r = ratio(mark, ground)
        if (r < 3f) failures += "$name su $groundName: segno ${"%.2f".format(r)}:1"
      }
    }
    assertTrue("segni sotto 3:1: $failures", failures.isEmpty())
  }

  @Test
  fun `sul tema scuro e in AMOLED il numero del giorno scelto sta ad almeno 4,5 a 1 sul cerchio`() {
    val failures = mutableListOf<String>()
    for ((name, scheme) in darkSchemes()) {
      val look = fluidCalendarSelectedLook(scheme, isToday = false, dark = true)
      for ((groundName, ground) in grounds(scheme)) {
        val circle = look.fill.compositeOver(ground)
        val r = ratio(look.ink, circle)
        if (r < 4.5f) failures += "$name su $groundName: numero ${"%.2f".format(r)}:1"
      }
    }
    assertTrue("numeri sotto 4,5:1: $failures", failures.isEmpty())
  }

  @Test
  fun `il giorno scelto di oggi resta pieno nell'accento, al buio e alla luce`() {
    for (dark in listOf(false, true)) {
      val scheme = resolveFluidColorScheme(EngineSettings(), isDark = dark)
      val look = fluidCalendarSelectedLook(scheme, isToday = true, dark = dark)
      assertTrue(look.solid)
      assertEquals(scheme.primary, look.fill)
      assertEquals(scheme.onPrimary, look.ink)
    }
  }

  @Test
  fun `sul chiaro il giorno scelto resta il cerchio al 12 per cento col numero nell'accento`() {
    val scheme = resolveFluidColorScheme(EngineSettings(), isDark = false)
    val look = fluidCalendarSelectedLook(scheme, isToday = false, dark = false)
    assertFalse(look.solid)
    assertEquals(scheme.primary.copy(alpha = FluidCalendarDefaults.SelectedTintAlpha), look.fill)
    assertEquals(scheme.primary, look.ink)
  }
}

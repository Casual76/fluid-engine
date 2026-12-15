package dev.antigravity.fluidengine.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · M-157. I colori dei toni sono pubblici (`fluidToneColorsFor`, `fluidToneColors()`): per ogni tono il colore
 * (segno, barra, icona, titolo), il suo «sopra» (testo e icone sopra un riempimento pieno), il contenitore tenue e il testo
 * che sta sul contenitore. Qui il contrasto, nel tema chiaro, nello scuro e in AMOLED, con ogni accento dell'engine: il
 * testo sopra fa almeno 4,5:1, i segni almeno 3:1. E i colori di prima non si spostano di un bit: il tono `Danger`, `Info`,
 * `Success` e `Warning` di oggi sono quelli di ieri, letti da un posto solo.
 */
class R39M157ToneColorsTest {
  private class Theme(val name: String, val scheme: ColorScheme, val dark: Boolean)

  private fun themes(brand: AccentPreset = FluidDefaultBrand): List<Theme> {
    fun settings(mode: ThemeMode) = EngineSettings(themeMode = mode, dynamicColorEnabled = false)
    return listOf(
      Theme("chiaro", resolveFluidColorScheme(settings(ThemeMode.LIGHT), isDark = false, brand = brand), dark = false),
      Theme("scuro", resolveFluidColorScheme(settings(ThemeMode.DARK), isDark = true, brand = brand), dark = true),
      Theme("AMOLED", resolveFluidColorScheme(settings(ThemeMode.AMOLED), isDark = true, brand = brand), dark = true),
    )
  }

  /** I quattro accenti dell'engine e uno quasi nero, il caso peggiore per le superfici (che prendono un filo di accento). */
  private fun brands(): List<AccentPreset> =
    fluidAccentPresets + AccentPreset("notte", "Notte", Color(0xFF1C1C1E), Color(0xFF8E8E93))

  private fun surfaces(scheme: ColorScheme): Map<String, Color> = mapOf(
    "fondo" to scheme.background,
    "superficie" to scheme.surface,
    "gruppo" to scheme.surfaceContainerLowest,
    "surfaceContainerLow" to scheme.surfaceContainerLow,
    "surfaceContainer" to scheme.surfaceContainer,
    "card in evidenza" to scheme.surfaceContainerHigh,
    "surfaceContainerHighest" to scheme.surfaceContainerHighest,
  )

  private fun contrast(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
  }

  private val allTones = FluidTone.values().toList()
  private val fourTones = listOf(FluidTone.Info, FluidTone.Warning, FluidTone.Danger, FluidTone.Success)

  @Test
  fun `i colori dei toni si leggono da una funzione pubblica, per ogni tono`() {
    for (theme in themes()) {
      val colors = fluidToneColorsFor(theme.scheme, theme.dark)
      for (tone in allTones) {
        val one = colors[tone]
        assertEquals("${theme.name}/$tone", one, fluidToneColorFor(tone, theme.scheme, theme.dark))
      }
      assertEquals(colors.warning, colors[FluidTone.Warning])
      assertEquals(colors.danger, colors[FluidTone.Danger])
      assertEquals(colors.success, colors[FluidTone.Success])
      assertEquals(colors.info, colors[FluidTone.Info])
    }
  }

  @Test
  fun `il testo sopra il colore pieno fa almeno 4,5 a 1 in chiaro, in scuro e in AMOLED`() {
    val seen = mutableListOf<String>()
    for (brand in brands()) for (theme in themes(brand)) {
      val colors = fluidToneColorsFor(theme.scheme, theme.dark)
      for (tone in allTones) {
        val pair = colors[tone]
        val ratio = contrast(pair.onColor, pair.color)
        seen += "${brand.name}/${theme.name}/$tone ${"%.2f".format(ratio)}"
        assertTrue("${brand.name}/${theme.name}: il sopra di $tone fa ${"%.2f".format(ratio)}:1", ratio >= 4.5f)
      }
    }
    println("R39 M-157, testo sopra il colore pieno: ${seen.take(18).joinToString("; ")} …")
  }

  @Test
  fun `i segni dei toni fanno almeno 3 a 1 su ogni superficie, in chiaro, in scuro e in AMOLED`() {
    val worst = mutableMapOf<String, Float>()
    for (brand in brands()) for (theme in themes(brand)) {
      val colors = fluidToneColorsFor(theme.scheme, theme.dark)
      for (tone in allTones) for ((name, ground) in surfaces(theme.scheme)) {
        val ratio = contrast(colors[tone].color, ground)
        val key = "${theme.name}/$tone"
        worst[key] = minOf(worst[key] ?: Float.MAX_VALUE, ratio)
        assertTrue("${brand.name}/${theme.name}: il segno di $tone su $name fa ${"%.2f".format(ratio)}:1", ratio >= 3f)
      }
    }
    println("R39 M-157, il segno peggiore per tema e tono: ${worst.entries.joinToString("; ") { "${it.key} ${"%.2f".format(it.value)}" }}")
  }

  @Test
  fun `il testo sul contenitore del tono fa almeno 4,5 a 1 sul contenitore e sulle superfici che lo portano`() {
    val seen = mutableListOf<String>()
    for (brand in brands()) for (theme in themes(brand)) {
      val colors = fluidToneColorsFor(theme.scheme, theme.dark)
      val card = theme.scheme.surfaceContainerHigh
      for (tone in allTones) {
        val pair = colors[tone]
        val grounds = mapOf(
          "contenitore" to pair.container,
          "card in evidenza" to card,
          "superficie" to theme.scheme.surface,
          "fondo" to theme.scheme.background,
        )
        for ((name, ground) in grounds) {
          val ratio = contrast(pair.onContainer, ground)
          seen += "${theme.name}/$tone/$name ${"%.2f".format(ratio)}"
          assertTrue(
            "${brand.name}/${theme.name}: il testo di $tone (onContainer) su $name fa ${"%.2f".format(ratio)}:1",
            ratio >= 4.5f,
          )
        }
      }
    }
    println("R39 M-157, testo sul contenitore: ${seen.take(12).joinToString("; ")} …")
  }

  @Test
  fun `l'icona di serie di un messaggio si legge sulla sua piastrella, a 3 a 1`() {
    for (brand in brands()) for (theme in themes(brand)) {
      val colors = fluidToneColorsFor(theme.scheme, theme.dark)
      // La piastrella è il colore al 16% sulla card in evidenza: il velo che sta dietro all'icona.
      val card = theme.scheme.surfaceContainerHigh
      for (tone in fourTones) {
        val color = colors[tone].color
        val tile = color.copy(alpha = FluidToneTileVeilAlpha).compositeOver(card)
        val ratio = contrast(color, tile)
        assertTrue("${brand.name}/${theme.name}: l'icona di $tone sulla piastrella fa ${"%.2f".format(ratio)}:1", ratio >= 3f)
      }
    }
  }

  @Test
  fun `i colori di prima restano quelli di prima`() {
    val light = themes()[0]
    val dark = themes()[1]
    val amoled = themes()[2]
    val l = fluidToneColorsFor(light.scheme, light.dark)
    assertEquals(Color(0xFFE8F5E9), l.success.container)
    assertEquals(Color(0xFF1B5E20), l.success.color)
    assertEquals(Color(0xFFFFF3E0), l.warning.container)
    assertEquals(Color(0xFFB64000), l.warning.color)
    for (theme in listOf(dark, amoled)) {
      val d = fluidToneColorsFor(theme.scheme, theme.dark)
      assertEquals(Color(0xFF0F2D1D), d.success.container)
      assertEquals(Color(0xFF81C784), d.success.color)
      assertEquals(Color(0xFF332000), d.warning.container)
      assertEquals(Color(0xFFFFB74D), d.warning.color)
    }
    for (theme in listOf(light, dark, amoled)) {
      val c = fluidToneColorsFor(theme.scheme, theme.dark)
      val s = theme.scheme
      assertEquals(s.errorContainer, c.danger.container)
      assertEquals(s.error, c.danger.color)
      assertEquals(s.secondaryContainer, c.info.container)
      assertEquals(s.onSecondaryContainer, c.info.color)
      assertEquals(s.primaryContainer, c.primary.container)
      assertEquals(s.onPrimaryContainer, c.primary.color)
      assertEquals(s.surfaceContainerHigh, c.neutral.container)
      assertEquals(s.onSurfaceVariant, c.neutral.color)
    }
  }

  @Test
  fun `il testo sul contenitore e il colore stesso, tranne dove il colore non arriva a 4,5`() {
    for (theme in themes()) {
      val colors = fluidToneColorsFor(theme.scheme, theme.dark)
      for (tone in allTones) {
        val pair = colors[tone]
        if (contrast(pair.color, pair.container) >= 4.5f && contrast(pair.color, theme.scheme.surfaceContainerHigh) >= 4.5f) {
          assertEquals("${theme.name}/$tone", pair.color, pair.onContainer)
        }
      }
      // Il rosso di `error` fa meno di 4,5:1 sul suo contenitore: il colore resta quello di prima, il testo ne prende uno
      // appena piu' scuro (chiaro) o piu' chiaro (scuro).
      val danger = colors.danger
      assertEquals(theme.scheme.error, danger.color)
      if (contrast(danger.color, danger.container) < 4.5f) {
        assertTrue("${theme.name}: onContainer di Danger dev'essere diverso dal colore", danger.onContainer != danger.color)
      }
    }
  }
}

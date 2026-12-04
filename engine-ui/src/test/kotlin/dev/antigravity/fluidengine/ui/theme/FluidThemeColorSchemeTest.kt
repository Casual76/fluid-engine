package dev.antigravity.fluidengine.ui.theme

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppThemeColorSchemeTest {
  @Test
  fun pampaDefaultAndFallbackUseIndigoWithReadableAmethystAndPink() {
    val missing = EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "missing")
    for (dark in listOf(false, true)) {
      val scheme = fluidColorScheme(EngineSettings(), isDark = dark)
      val fallback = fluidColorScheme(missing, isDark = dark)
      val indigo = if (dark) Color(0xFF8A89E2) else Color(0xFF504CC7)
      val amethyst = if (dark) Color(0xFFB18AF0) else Color(0xFF8242D4)
      val pink = if (dark) Color(0xFFEF66BE) else Color(0xFFBE237C)
      assertEquals(indigo, scheme.primary)
      assertEquals(androidx.compose.ui.graphics.lerp(indigo, amethyst, 0.55f), scheme.secondary)
      assertEquals(androidx.compose.ui.graphics.lerp(indigo, pink, 0.50f), scheme.tertiary)
      assertEquals(scheme.primary, fallback.primary)
      assertEquals(scheme.secondary, fallback.secondary)
      assertEquals(scheme.tertiary, fallback.tertiary)
      assertTrue(channelDistance(scheme.primary, scheme.secondary) >= 0.12f)
      assertTrue(channelDistance(scheme.secondary, scheme.tertiary) >= 0.20f)
      val ratios = listOf(
        contrastRatio(scheme.onPrimary, scheme.primary),
        contrastRatio(scheme.primary, scheme.background),
        contrastRatio(scheme.primary, scheme.surface),
        contrastRatio(scheme.onSecondary, scheme.secondary),
        contrastRatio(scheme.secondary, scheme.background),
        contrastRatio(scheme.secondary, scheme.surface),
        contrastRatio(scheme.onTertiary, scheme.tertiary),
        contrastRatio(scheme.tertiary, scheme.background),
        contrastRatio(scheme.tertiary, scheme.surface),
        contrastRatio(scheme.onPrimaryContainer, scheme.primaryContainer),
        contrastRatio(scheme.onSecondaryContainer, scheme.secondaryContainer),
        contrastRatio(scheme.onTertiaryContainer, scheme.tertiaryContainer),
      )
      assertTrue("Dark=$dark: $ratios", ratios.all { it >= 4.5f })
      println("F8.91 dark=$dark contrast=$ratios")
    }
  }

  @Test
  fun savedPresetsAndSharedHexKeepTheirColorsAndAnAppKeepsItsBrand() {
    val saved = EngineSettings(accentMode = AccentMode.CUSTOM_PRESET)
    val own = AccentPreset("own", "Own", Color(0xFF8E44AD), Color(0xFFA569BD))
    val colors = listOf(
      Triple("fluid", Color(0xFF007AFF), Color(0xFF0A84FF)),
      Triple("jade", Color(0xFF34C759), Color(0xFF30D158)),
      Triple("ocean", Color(0xFF504CC7), Color(0xFF8A89E2)),
      Triple("#5856D6", Color(0xFF504CC7), Color(0xFF8A89E2)),
      Triple("#ff9f0a", Color(0xFFFF9500), Color(0xFFFF9F0A)),
      Triple("#00ff00", Color(0xFF34C759), Color(0xFF30D158)),
    )
    for ((name, light, dark) in colors) {
      val settings = saved.copy(customAccentName = name)
      assertEquals(name, light, fluidColorScheme(settings, isDark = false, brand = own).primary)
      assertEquals(name, dark, fluidColorScheme(settings, isDark = true, brand = own).primary)
    }
    assertEquals(own.light, fluidColorScheme(EngineSettings(), isDark = false, brand = own).primary)
    assertEquals(own.dark, fluidColorScheme(saved.copy(customAccentName = "missing"), isDark = true, brand = own).primary)
  }


  @Test
  fun mailKeepsSavedIrisWhenItAdoptsTheFamilyBrand() {
    val oldBrand = AccentPreset("iris", "Iris", Color(0xFF5A4FCF), Color(0xFF9C98EB))
    val savedChoices = listOf(
      EngineSettings(accentMode = AccentMode.BRAND),
      EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "iris"),
    )
    for (saved in savedChoices) {
      for (dark in listOf(false, true)) {
        assertEquals(oldBrand.resolve(dark), fluidColorScheme(saved, isDark = dark, brand = oldBrand).primary)
        val family = if (dark) Color(0xFF8A89E2) else Color(0xFF504CC7)
        assertEquals("scelta salvata $saved, scuro=$dark", family, fluidColorScheme(saved, isDark = dark).primary)
      }
    }
  }

  @Test
  fun dynamicMode_preservesEverySystemAccentPair() {
    val system = lightColorScheme(
      primary = Color(0xFF102030),
      onPrimary = Color(0xFFF0F1F2),
      primaryContainer = Color(0xFF203040),
      onPrimaryContainer = Color(0xFFE0E1E2),
      secondary = Color(0xFF304050),
      onSecondary = Color(0xFFD0D1D2),
      secondaryContainer = Color(0xFF405060),
      onSecondaryContainer = Color(0xFFC0C1C2),
      tertiary = Color(0xFF506070),
      onTertiary = Color(0xFFB0B1B2),
      tertiaryContainer = Color(0xFF607080),
      onTertiaryContainer = Color(0xFFA0A1A2),
      surface = Color(0xFFFF00FF),
    )

    val resolved = resolveFluidColorScheme(
      settings = EngineSettings(accentMode = AccentMode.DYNAMIC, dynamicColorEnabled = true),
      isDark = false,
      dynamicScheme = system,
    )

    assertEquals(system.primary, resolved.primary)
    assertEquals(system.onPrimary, resolved.onPrimary)
    assertEquals(system.primaryContainer, resolved.primaryContainer)
    assertEquals(system.onPrimaryContainer, resolved.onPrimaryContainer)
    assertEquals(system.secondary, resolved.secondary)
    assertEquals(system.onSecondary, resolved.onSecondary)
    assertEquals(system.secondaryContainer, resolved.secondaryContainer)
    assertEquals(system.onSecondaryContainer, resolved.onSecondaryContainer)
    assertEquals(system.tertiary, resolved.tertiary)
    assertEquals(system.onTertiary, resolved.onTertiary)
    assertEquals(system.tertiaryContainer, resolved.tertiaryContainer)
    assertEquals(system.onTertiaryContainer, resolved.onTertiaryContainer)
    assertNotEquals(system.surface, resolved.surface)
  }

  @Test
  fun fixedPalettes_tintContainerSurfacesAndKeepReadableContentPairs() {
    val brand = resolveFluidColorScheme(
      settings = EngineSettings(accentMode = AccentMode.BRAND),
      isDark = false,
    )
    val orange = resolveFluidColorScheme(
      settings = EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "ember"),
      isDark = false,
    )

    assertNotEquals(brand.surfaceContainer, orange.surfaceContainer)
    assertNotEquals(brand.surfaceContainerHigh, orange.surfaceContainerHigh)
    assertNotEquals(brand.primary, brand.secondary)
    assertNotEquals(brand.primary, brand.tertiary)
    assertNotEquals(brand.secondary, brand.tertiary)
    listOf(
      brand.onPrimary to brand.primary,
      brand.onPrimaryContainer to brand.primaryContainer,
      brand.onSecondaryContainer to brand.secondaryContainer,
      brand.onTertiaryContainer to brand.tertiaryContainer,
      orange.onPrimary to orange.primary,
      orange.onPrimaryContainer to orange.primaryContainer,
      orange.onSecondaryContainer to orange.secondaryContainer,
      orange.onTertiaryContainer to orange.tertiaryContainer,
    ).forEach { (foreground, background) ->
      assertTrue(
        "Expected at least 4.5:1, got ${contrastRatio(foreground, background)}",
        contrastRatio(foreground, background) >= 4.5f,
      )
    }
  }

  @Test
  fun disabledDynamicMode_fallsBackToBrandInsteadOfUsingSystemRoles() {
    val system = lightColorScheme(primary = Color.Magenta)
    val resolved = resolveFluidColorScheme(
      settings = EngineSettings(accentMode = AccentMode.DYNAMIC, dynamicColorEnabled = false),
      isDark = false,
      dynamicScheme = system,
    )

    assertEquals(fluidBrandAccent(isDark = false), resolved.primary)
    assertNotEquals(system.primary, resolved.primary)
  }

  @Test
  fun presetWithoutPoles_keepsTheHistoricDerivationExactly() {
    val accent = Color(0xFF1F9E6E)
    val resolved = resolveFluidColorScheme(
      settings = EngineSettings(accentMode = AccentMode.BRAND),
      isDark = false,
      brand = AccentPreset("test", "Test", accent, accent),
    )

    // The historic anchors, verbatim: a preset that says nothing about poles must keep producing
    // bit-identical roles, or every app that never asked for poles changes colour on update.
    assertEquals(
      androidx.compose.ui.graphics.lerp(accent, Color(0xFF5856D6), 0.26f),
      resolved.secondary,
    )
    assertEquals(
      androidx.compose.ui.graphics.lerp(accent, Color(0xFFFF9500), 0.22f),
      resolved.tertiary,
    )
  }

  @Test
  fun violetBrandWithPoles_keepsTheAccentFamiliesApart() {
    val violet = AccentPreset(
      name = "amethyst",
      label = "Ametista",
      light = Color(0xFF9966CC),
      dark = Color(0xFFB88CE8),
      poles = AccentPoles(
        secondaryLight = Color(0xFF007AFF),
        secondaryDark = Color(0xFF0A84FF),
        tertiaryLight = Color(0xFFFF2D55),
        tertiaryDark = Color(0xFFFF375F),
        secondaryBlend = 0.45f,
        tertiaryBlend = 0.40f,
      ),
    )

    listOf(false, true).forEach { isDark ->
      val resolved = resolveFluidColorScheme(
        settings = EngineSettings(accentMode = AccentMode.BRAND),
        isDark = isDark,
        brand = violet,
      )
      // Exact inequality is not enough — that is what the ring collapse slipped past. The three
      // families must stay visibly apart, measured as summed per-channel distance.
      listOf(
        Triple("primary/secondary", resolved.primary, resolved.secondary),
        Triple("primary/tertiary", resolved.primary, resolved.tertiary),
        Triple("secondary/tertiary", resolved.secondary, resolved.tertiary),
      ).forEach { (pair, first, second) ->
        val distance = channelDistance(first, second)
        assertTrue(
          "$pair too close (isDark=$isDark): distance $distance",
          distance >= 0.20f,
        )
      }
    }
  }

  @Test
  fun customPresetName_resolvesAgainstTheInjectedList() {
    val appPresets = listOf(
      AccentPreset("expressive", "Blu", Color(0xFF007AFF), Color(0xFF0A84FF)),
      AccentPreset("rose", "Rosa", Color(0xFFFF2D55), Color(0xFFFF375F)),
    )
    val resolved = resolveFluidColorScheme(
      settings = EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "rose"),
      isDark = false,
      presets = appPresets,
    )

    assertEquals(Color(0xFFFF2D55), resolved.primary)
  }

  @Test
  fun amoledMode_keepsTheBackgroundTrulyBlack() {
    val resolved = resolveFluidColorScheme(
      settings = EngineSettings(themeMode = ThemeMode.AMOLED, accentMode = AccentMode.BRAND),
      isDark = true,
    )

    assertEquals(Color.Black, resolved.background)
  }

  private fun contrastRatio(foreground: Color, background: Color): Float {
    val high = maxOf(foreground.luminance(), background.luminance())
    val low = minOf(foreground.luminance(), background.luminance())
    return (high + 0.05f) / (low + 0.05f)
  }

  private fun channelDistance(first: Color, second: Color): Float =
    kotlin.math.abs(first.red - second.red) +
      kotlin.math.abs(first.green - second.green) +
      kotlin.math.abs(first.blue - second.blue)
}

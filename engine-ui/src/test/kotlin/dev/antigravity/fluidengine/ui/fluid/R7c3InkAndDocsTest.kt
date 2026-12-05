package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.glass.field.glassPuckFilm
import dev.antigravity.fluidengine.ui.theme.FluidDefaultBrand
import dev.antigravity.fluidengine.ui.theme.fluidAccentPresets
import dev.antigravity.fluidengine.ui.theme.resolveFluidColorScheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R7-C3 (review R7) · L'inchiostro della scritta scelta della pillola (W3 difetto 2) e due schede della skill che dicevano
 * una cosa diversa dal codice: il ripiego dell'accento (W3 difetto 3) e `railInset` con la barra laterale (W2 difetto 3).
 */
class R7c3InkAndDocsTest {

  // Le due pellicole della barra a contrasto standard (`GlassDefaults.floatingTint()`), come in `FluidPuckInkTest`.
  private val lightFilm = Color(0xFFFAFAFA).copy(alpha = 0.52f)
  private val darkFilm = Color(0xFF4A4A4E).copy(alpha = 0.48f)

  private fun accents(dark: Boolean): List<Color> =
    listOf(null, "fluid", "ember", "iris", "jade", "ocean").map { name ->
      val settings = if (name == null) EngineSettings(accentMode = AccentMode.BRAND)
      else EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = name)
      resolveFluidColorScheme(settings = settings, isDark = dark).primary
    }

  /**
   * W3 difetto 2. A contrasto standard la scritta della scheda scelta prendeva l'inchiostro del glifo ([puckRestInk], 3:1
   * sulla bolla): Verde, Arancio e Blu in chiaro a 3,0:1, il Blu in scuro a 3,8:1. La scritta è testo (11 sp): 4,5:1 sulla
   * bolla sopra la pagina del lato ([puckRestPage]), e mai meno contrasto dell'inchiostro del glifo.
   */
  @Test fun `a contrasto standard la scritta scelta fa 4,5 a 1 sulla bolla`() {
    for (dark in listOf(false, true)) {
      val film = if (dark) darkFilm else lightFilm
      val reference = glassPuckFilm(film, dark).compositeOver(puckRestPage(dark))
      for (accent in accents(dark)) {
        val label = puckLabelInk(accent, Color.Unspecified, film, dark)
        val glyph = puckRestInk(accent, film, dark)
        assertTrue("accento $accent, dark=$dark: scritta $label a ${inkContrast(label, reference)}",
          inkContrast(label, reference) >= PuckLabelMinContrast - 0.01f)
        assertTrue("accento $accent, dark=$dark: la scritta non contrasta meno del glifo",
          inkContrast(label, reference) >= inkContrast(glyph, reference) - 0.01f)
      }
    }
  }

  private fun references(): File =
    listOf(File("../skill/fluid-engine/references"), File("skill/fluid-engine/references")).first { it.isDirectory }

  private fun read(name: String): String = File(references(), name).readText().replace("\r\n", "\n")

  /**
   * W3 difetto 3. Un nome salvato che non c'è più (un preset ritirato) porta al **marchio**: il tema lo disegna e
   * `accentChoice` accende il suo pallino. Le schede dicevano «il primo preset». E `presetName` torna il nome interno del
   * marchio, `fluid`, che è anche il nome del Blu storico: un selettore suo che lo confronta coi nomi accende il Blu.
   */
  @Test fun `la scheda dell'accento dice il ripiego del codice, il marchio`() {
    val retired = EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "nome-ritirato")
    assertEquals(FluidAccentChoice.Brand, FluidAppearance.accentChoice(retired, dynamicSupported = false))
    assertEquals(FluidDefaultBrand.resolve(false), resolveFluidColorScheme(retired, isDark = false).primary)
    assertEquals(FluidDefaultBrand.name, FluidAppearance.presetName("nome-ritirato"))
    assertTrue("il nome del marchio è anche quello del Blu", fluidAccentPresets.any { it.name == FluidDefaultBrand.name })

    val theme = read("componenti/tema.md")
    assertFalse("tema.md dice ancora che il tema usa il primo preset", theme.contains("il tema usa il **primo** preset"))
    val trap = theme.lines().first { it.contains("Preset con nomi che cambiano") }
    val bullet = theme.substring(theme.indexOf(trap)).substringBefore("\n- ")
    assertTrue("la trappola dice il marchio: $bullet", bullet.contains("marchio"))
    assertTrue("la trappola indica accentChoice: $bullet", bullet.contains("accentChoice"))

    val settings = read("componenti/impostazioni.md")
    val row = settings.lines().first { it.startsWith("| `presetName(") }
    assertFalse("impostazioni.md: presetName «altrimenti il primo»: $row", row.contains("altrimenti il primo"))
    assertTrue("impostazioni.md: presetName dice il marchio: $row", row.contains("marchio"))
    assertTrue("impostazioni.md: presetName avvisa del nome `fluid` del Blu: $row", row.contains("`fluid`"))
  }

  /**
   * W2 difetto 3. Con la barra laterale delle sezioni (F8.81) `railInset` vale 112 dp, la colonna ripiegata, anche
   * quando la barra è aperta accanto alla pagina (304 dp). La scheda del pannello la metteva fra i casi a 0 dp.
   */
  @Test fun `la scheda del pannello dice i 112 dp della barra laterale con le sezioni`() {
    val sections = FluidAdaptiveNavigationOptions(sidebar = FluidNavigationSidebar())
    assertEquals(112.dp, sections.railInset(1300.dp))
    assertEquals(112.dp, sections.railInset(700.dp))
    assertEquals(0.dp, FluidAdaptiveNavigationOptions().railInset(1300.dp))
    assertEquals(112.dp, FluidAdaptiveNavigationOptions().railInset(700.dp))

    val drawer = read("componenti/menu-modali.md")
    val line = drawer.lines().first { it.contains("`FluidAdaptiveNavigationOptions.railInset(windowWidth)`") }
    assertFalse("menu-modali.md mette la barra laterale fra i casi a 0 dp: $line",
      line.contains("0 altrove: pillola, tab bar in alto, barra laterale)"))
    assertTrue("menu-modali.md dice la barra laterale con le sezioni: $line", line.contains("sezioni"))
    assertTrue("menu-modali.md dice la colonna ripiegata: $line", line.contains("ripiegata"))
  }
}

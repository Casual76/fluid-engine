package dev.antigravity.fluidengine.ui.theme

import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.fluid.FluidAppearance
import org.junit.Assert.assertEquals
import org.junit.Test

/** F10.8 · L'accento dell'aspetto comune viaggia come colore `#rrggbb`: il tema lo porta su un preset suo. */
class FluidAccentHexTest {

  @Test
  fun `il nome resta il primo modo, maiuscole comprese`() {
    assertEquals("ember", fluidAccentPresetFor("Ember", fluidAccentPresets).name)
    assertEquals(FluidDefaultBrand, fluidAccentPresetFor("OCEAN", fluidAccentPresets))
    assertEquals(Color(0xFF007AFF), fluidAccentPresetFor("fluid", fluidAccentPresets).light)
    assertEquals(FluidDefaultBrand, fluidAccentPresetFor("sconosciuto", fluidAccentPresets))
  }

  @Test
  fun `un colore di un preset, in chiaro o in scuro, da' quel preset`() {
    assertEquals("ember", fluidAccentPresetFor("#FF9500", fluidAccentPresets).name)
    assertEquals("ember", fluidAccentPresetFor("#ff9f0a", fluidAccentPresets).name)
    assertEquals("jade", FluidAppearance.presetName("#34C759"))
    val irisName = FluidAppearance.presetName("ocean")
    assertEquals("iris", irisName)
    assertEquals(FluidDefaultBrand, fluidAccentPresetFor(irisName, fluidAccentPresets))
  }

  @Test
  fun `entrambi gli indaco Pampa dello Store scelgono il marchio`() {
    val matches = listOf("#504CC7", "#8a89e2").map { fluidAccentPresetFor(it, fluidAccentPresets) }
    assertEquals(listOf(FluidDefaultBrand, FluidDefaultBrand), matches)
  }

  @Test
  fun `il marchio Pampa partecipa anche alla ricerca del colore piu vicino`() {
    assertEquals(FluidDefaultBrand, fluidAccentPresetFor("#514DC8", fluidAccentPresets))
  }

  @Test
  fun `un'app col suo marchio cerca il proprio colore insieme ai preset`() {
    val brand = AccentPreset("iris", "Iris", Color(0xFF5A4FCF), Color(0xFF9C98EB))
    val matches = listOf("#5A4FCF", "#9C98EB", "#5B50D0").map { fluidAccentPresetFor(it, fluidAccentPresets, brand) }
    assertEquals(listOf(brand, brand, brand), matches)
    for (name in listOf("#5856D6", "#7D7AFF", "#504CC7", "#8A89E2", "ocean")) {
      assertEquals(name, brand, fluidAccentPresetFor(name, fluidAccentPresets, brand))
    }
  }

  @Test
  fun `un colore che nessuno ha da' il piu vicino, anche fra i preset di un'app`() {
    assertEquals("jade", fluidAccentPresetFor("#00ff00", fluidAccentPresets).name)
    assertEquals("ember", fluidAccentPresetFor("#ff8000", fluidAccentPresets).name)
    val own = listOf(AccentPreset("viola", "Viola", Color(0xFF8E44AD), Color(0xFFA569BD)), AccentPreset("rosso", "Rosso", Color(0xFFE74C3C), Color(0xFFEC7063)))
    assertEquals("rosso", fluidAccentPresetFor("#ff9500", own).name)
    assertEquals(FluidDefaultBrand, fluidAccentPresetFor("#zzzzzz", own))
    assertEquals(FluidDefaultBrand, fluidAccentPresetFor("#+00000", own))
  }

  @Test
  fun indacoSalvatoEdEsadecimaliDelloStoreDiventanoIris() {
    val expected = listOf("ocean", "indigo", "Indaco", "#5856D6", "#7d7aff", "#504CC7", "#8A89E2", "#336BEF")
    assertEquals(
      expected.associateWith { FluidDefaultBrand },
      expected.associateWith { fluidAccentPresetFor(it, fluidAccentPresets) },
    )
  }
}

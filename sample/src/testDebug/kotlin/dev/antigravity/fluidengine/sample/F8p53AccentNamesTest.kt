package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.storage.EngineAppearanceLayer
import dev.antigravity.fluidengine.ui.fluid.FluidAccentPicker
import dev.antigravity.fluidengine.ui.fluid.fluidAppearanceSection
import dev.antigravity.fluidengine.ui.theme.AccentPreset
import dev.antigravity.fluidengine.ui.theme.FluidDefaultBrand
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.fluidAccentPresets
import dev.antigravity.fluidengine.ui.theme.fluidAccentPresetsOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.53 e F8.91d · Le etichette dei preset seguono la lingua. Il nome salvato si ritrova in ogni lingua.
 * Iris resta il primo pallino nelle app con il marchio di famiglia e sostituisce le vecchie scelte Indaco.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class F8p53AccentNamesTest {
  @get:Rule val compose = createComposeRule()

  private var settings by mutableStateOf(EngineSettings())

  @Composable
  private fun Picker(presets: List<AccentPreset>? = null) {
    FluidTheme(settings = settings, systemBars = false) {
      if (presets == null) {
        FluidAccentPicker(settings = settings, onSettingsChange = { settings = it }, dynamicColor = null)
      } else {
        FluidAccentPicker(settings = settings, onSettingsChange = { settings = it }, presets = presets, dynamicColor = null)
      }
    }
  }

  private fun dots(vararg labels: String) = labels.forEach { label ->
    assertEquals("pallino «$label»", 1, compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().size)
  }

  private fun noDots(vararg labels: String) = labels.forEach { label ->
    assertEquals("pallino «$label»", 0, compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().size)
  }

  @Test
  @Config(qualifiers = "it-rIT-w400dp-h900dp-xhdpi")
  fun `un nome scaduto accende Iris e il Blu rimane selezionabile`() {
    settings = EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "sparito")
    compose.setContent { Picker() }
    compose.onNodeWithContentDescription("Iris").assertIsSelected()
    assertEquals("sparito", settings.customAccentName)
    compose.onNodeWithContentDescription("Blu").performClick()
    compose.onNodeWithContentDescription("Blu").assertIsSelected()
    assertEquals("fluid", settings.customAccentName)
  }

  @Test
  @Config(qualifiers = "fr-rFR-w400dp-h900dp-xhdpi")
  fun `telefono in francese - pallini in inglese, il nome salvato non cambia`() {
    compose.setContent { Picker() }
    dots("Iris", "Blue", "Orange", "Green")
    noDots("Blu", "Arancio", "Indaco", "Indigo", "Verde")

    compose.onNodeWithContentDescription("Green").performClick()
    compose.waitForIdle()
    assertEquals(AccentMode.CUSTOM_PRESET, settings.accentMode)
    assertEquals("jade", settings.customAccentName)
    compose.onNodeWithContentDescription("Green").assertIsSelected()

    // Fuori da una composizione: la lista di serie segue la lingua del processo, con gli stessi nomi.
    assertEquals(listOf("Blue", "Orange", "Green"), fluidAccentPresets.map { it.label })
    assertEquals(listOf("fluid", "ember", "jade"), fluidAccentPresets.map { it.name })
  }

  @Test
  @Config(qualifiers = "it-rIT-w400dp-h900dp-xhdpi")
  fun `telefono in italiano - pallini in italiano come prima`() {
    compose.setContent { Picker() }
    dots("Iris", "Blu", "Arancio", "Verde")
    noDots("Blue", "Orange", "Indigo", "Indaco", "Green")

    compose.onNodeWithContentDescription("Verde").performClick()
    compose.waitForIdle()
    assertEquals("jade", settings.customAccentName)
    compose.onNodeWithContentDescription("Verde").assertIsSelected()

    assertEquals(listOf("Blu", "Arancio", "Verde"), fluidAccentPresets.map { it.label })
    assertEquals(listOf("fluid", "ember", "jade"), fluidAccentPresets.map { it.name })
    // Stessi nomi e stessi colori nelle due lingue: cambia solo l'etichetta.
    val english = fluidAccentPresetsOf(FluidLanguage.English)
    assertEquals(fluidAccentPresets.map { it.copy(label = "") }, english.map { it.copy(label = "") })
  }

  @Test
  @Config(qualifiers = "fr-rFR-w400dp-h900dp-xhdpi")
  fun `telefono in francese - il vecchio Indaco salvato si vede come Iris`() {
    // L'accento scelto quando il telefono era in italiano: si salva il nome, non l'etichetta.
    settings = EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "ocean")
    compose.setContent {
      FluidTheme(settings = settings, systemBars = false) {
        LazyColumn {
          fluidAppearanceSection(settings = settings, onSettingsChange = { settings = it }, dynamicAccent = false)
        }
      }
    }
    compose.onNodeWithContentDescription("Iris").assertIsSelected()
    // Il nome del colore scelto, nella riga sopra i pallini.
    assertTrue(compose.onAllNodesWithText("Iris").fetchSemanticsNodes().isNotEmpty())
    assertTrue(compose.onAllNodesWithText("Indaco").fetchSemanticsNodes().isEmpty())
  }

  @Test
  @Config(qualifiers = "fr-rFR-w400dp-h900dp-xhdpi")
  fun `telefono in francese - i preset dati dall'app vincono`() {
    compose.setContent { Picker(presets = fluidAccentPresetsOf(FluidLanguage.Italian)) }
    dots("Iris", "Blu", "Arancio", "Verde")
    noDots("Blue", "Orange", "Indigo", "Indaco", "Green")
  }

  private fun dotLabels(): List<String> =
    compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
      .fetchSemanticsNodes()
      .flatMap { it.config[SemanticsProperties.ContentDescription] }

  @Test
  @Config(qualifiers = "it-rIT-w400dp-h900dp-xhdpi")
  fun irisVienePrimaInItaliano() {
    compose.setContent { Picker() }
    assertEquals(listOf("Iris", "Blu", "Arancio", "Verde"), dotLabels())
    compose.onNodeWithContentDescription("Iris").assertIsSelected()
  }

  @Test
  @Config(qualifiers = "en-rUS-w400dp-h900dp-xhdpi")
  fun irisVienePrimaInInglese() {
    compose.setContent { Picker() }
    assertEquals(listOf("Iris", "Blue", "Orange", "Green"), dotLabels())
    compose.onNodeWithContentDescription("Iris").assertIsSelected()
  }

  @Test
  @Config(qualifiers = "it-rIT-w400dp-h900dp-xhdpi")
  fun ilMarchioVicinoRimaneLUnicoIrisAncheConUnPresetDoppio() {
    val brand = AccentPreset("mail", "Iris", Color(0xFF5A4FCF), Color(0xFF9C98EB))
    val presets = fluidAccentPresets + FluidDefaultBrand.copy(name = "iris")
    val own = EngineSettings()
    var shown by mutableStateOf(own)
    var primary = Color.Unspecified
    compose.setContent {
      FluidTheme(shown, brand = brand, presets = presets, systemBars = false) {
        primary = MaterialTheme.colorScheme.primary
        FluidAccentPicker(shown, {}, brand = brand, presets = presets, dynamicColor = null)
      }
    }
    fun verify() {
      assertEquals(listOf("Iris", "Blu", "Arancio", "Verde"), dotLabels())
      compose.onNodeWithContentDescription("Iris").assertIsSelected()
      assertEquals(brand.light, primary)
    }
    verify()
    // D-78 vince su una scelta locale blu e riporta il marchio della stessa app.
    shown = EngineAppearanceLayer(accent = EngineAppearanceLayer.ACCENT_APP)
      .applyTo(own.copy(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "fluid"))
    verify()
  }

  @Test
  @Config(qualifiers = "en-rUS-w400dp-h900dp-xhdpi")
  fun unMarchioDistintoHaUnaSolaSceltaIris() {
    val brand = AccentPreset("own", "Own", Color(0xFFB32A58), Color(0xFFED91AF))
    val settings = EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "Indigo")
    compose.setContent {
      FluidTheme(settings, brand = brand, systemBars = false) {
        FluidAccentPicker(settings, {}, brand = brand, dynamicColor = null)
      }
    }
    assertEquals(listOf("Own", "Blue", "Orange", "Green", "Iris"), dotLabels())
    compose.onNodeWithContentDescription("Iris").assertIsSelected()
  }
}

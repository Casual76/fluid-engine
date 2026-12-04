package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.fluid.FluidAccentPicker
import dev.antigravity.fluidengine.ui.fluid.fluidAppearanceSection
import dev.antigravity.fluidengine.ui.theme.AccentPreset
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
 * F8.53 · K-09.2 della Fluid Keyboard: i nomi degli accenti dei preset dell'engine («Blu», «Arancio», «Indaco», «Verde»)
 * erano italiani in ogni lingua, sotto il selettore e per TalkBack sui pallini. Ora seguono la lingua del telefono; il
 * nome che le impostazioni salvano (`fluid`, `ember`, `ocean`, `jade`) resta lo stesso, quindi una scelta fatta in una
 * lingua si ritrova nell'altra.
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
  fun `un nome scaduto accende Pampa e il Blu rimane selezionabile`() {
    settings = EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "sparito")
    compose.setContent { Picker() }
    compose.onNodeWithContentDescription("Pampa").assertIsSelected()
    assertEquals("sparito", settings.customAccentName)
    compose.onNodeWithContentDescription("Blu").performClick()
    compose.onNodeWithContentDescription("Blu").assertIsSelected()
    assertEquals("fluid", settings.customAccentName)
  }

  @Test
  @Config(qualifiers = "fr-rFR-w400dp-h900dp-xhdpi")
  fun `telefono in francese - pallini in inglese, il nome salvato non cambia`() {
    compose.setContent { Picker() }
    dots("Blue", "Orange", "Indigo", "Green")
    noDots("Blu", "Arancio", "Indaco", "Verde")

    compose.onNodeWithContentDescription("Green").performClick()
    compose.waitForIdle()
    assertEquals(AccentMode.CUSTOM_PRESET, settings.accentMode)
    assertEquals("jade", settings.customAccentName)
    compose.onNodeWithContentDescription("Green").assertIsSelected()

    // Fuori da una composizione: la lista di serie segue la lingua del processo, con gli stessi nomi.
    assertEquals(listOf("Blue", "Orange", "Indigo", "Green"), fluidAccentPresets.map { it.label })
    assertEquals(listOf("fluid", "ember", "ocean", "jade"), fluidAccentPresets.map { it.name })
  }

  @Test
  @Config(qualifiers = "it-rIT-w400dp-h900dp-xhdpi")
  fun `telefono in italiano - pallini in italiano come prima`() {
    compose.setContent { Picker() }
    dots("Blu", "Arancio", "Indaco", "Verde")
    noDots("Blue", "Orange", "Indigo", "Green")

    compose.onNodeWithContentDescription("Verde").performClick()
    compose.waitForIdle()
    assertEquals("jade", settings.customAccentName)
    compose.onNodeWithContentDescription("Verde").assertIsSelected()

    assertEquals(listOf("Blu", "Arancio", "Indaco", "Verde"), fluidAccentPresets.map { it.label })
    assertEquals(listOf("fluid", "ember", "ocean", "jade"), fluidAccentPresets.map { it.name })
    // Stessi nomi e stessi colori nelle due lingue: cambia solo l'etichetta.
    val english = fluidAccentPresetsOf(FluidLanguage.English)
    assertEquals(fluidAccentPresets.map { it.copy(label = "") }, english.map { it.copy(label = "") })
  }

  @Test
  @Config(qualifiers = "fr-rFR-w400dp-h900dp-xhdpi")
  fun `telefono in francese - una scelta salvata in italiano si ritrova, col nome inglese`() {
    // L'accento scelto quando il telefono era in italiano: si salva il nome, non l'etichetta.
    settings = EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "ocean")
    compose.setContent {
      FluidTheme(settings = settings, systemBars = false) {
        LazyColumn {
          fluidAppearanceSection(settings = settings, onSettingsChange = { settings = it }, dynamicAccent = false)
        }
      }
    }
    compose.onNodeWithContentDescription("Indigo").assertIsSelected()
    // Il nome del colore scelto, nella riga sopra i pallini.
    assertTrue(compose.onAllNodesWithText("Indigo").fetchSemanticsNodes().isNotEmpty())
    assertTrue(compose.onAllNodesWithText("Indaco").fetchSemanticsNodes().isEmpty())
  }

  @Test
  @Config(qualifiers = "fr-rFR-w400dp-h900dp-xhdpi")
  fun `telefono in francese - i preset dati dall'app vincono`() {
    compose.setContent { Picker(presets = fluidAccentPresetsOf(FluidLanguage.Italian)) }
    dots("Blu", "Arancio", "Indaco", "Verde")
    noDots("Blue", "Orange", "Indigo", "Green")
  }
}

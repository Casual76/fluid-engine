package dev.antigravity.fluidengine.sample

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem
import dev.antigravity.fluidengine.foundation.EngineAppearanceOrigin
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAccentChoice
import dev.antigravity.fluidengine.ui.fluid.FluidAccentPicker
import dev.antigravity.fluidengine.ui.fluid.FluidAppearanceStrings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPreference
import dev.antigravity.fluidengine.ui.fluid.fluidAppearanceSection
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** La galleria fa da app: solo il suo APK di debug aggiunge le risorse francesi. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class F8p117AppearanceLanguagesTest {
  @get:Rule val compose = createComposeRule()

  private val settings = EngineSettings()
  private val shared = EngineAppearanceOrigin(
    shared = setOf(EngineAppearanceItem.Theme),
    local = setOf(EngineAppearanceItem.Accent),
  )

  @Composable
  private fun Section(strings: FluidAppearanceStrings? = null) {
    FluidTheme(settings = settings, systemBars = false) {
      LazyColumn {
        if (strings == null) {
          fluidAppearanceSection(
            settings, {},
            glassEnabled = true, onGlassEnabledChange = {},
            dynamicAccent = false,
            glassPreference = FluidGlassPreference.Default, onGlassPreferenceChange = {},
            glassMotionLight = true, onGlassMotionLightChange = {},
            shared = shared, onFollowShared = {},
          )
        } else {
          fluidAppearanceSection(settings, {}, strings = strings, dynamicAccent = false)
        }
      }
    }
  }

  private fun assertWords(vararg texts: String) {
    for (text in texts) {
      val state = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)
      val words = hasText(text, substring = true) or hasContentDescription(text, substring = true) or state
      compose.onAllNodes(words, useUnmergedTree = true).onFirst().assertIsDisplayed()
    }
  }

  @Test
  @Config(qualifiers = "fr-w420dp-h2400dp-xhdpi")
  fun `la sezione usa le risorse francesi dell'app e ripiega sulle singole voci mancanti`() {
    assertEquals("Système", RuntimeEnvironment.getApplication().getString(R.string.fluid_appearance_theme_system))
    compose.setContent { Section() }
    assertWords(
      "APPARENCE", "Système", "Clair", "Sombre", "Noir absolu", "Accentuation",
      "Vibrations", "Verre", "Aspect du verre", "Par défaut", "Lumière en mouvement",
      "De Pampa Store", "Uniquement dans cette application", "Suivre à nouveau Pampa Store",
      "Glass surfaces where the screen has them.",
    )
  }

  @Test
  @Config(qualifiers = "de-w420dp-h2400dp-xhdpi")
  fun `in tedesco senza risorse le parole sono inglesi`() {
    compose.setContent { Section() }
    assertWords("APPEARANCE", "System", "Light", "Dark", "Accent", "Haptics", "Glass", "Default")
  }

  @Test
  @Config(qualifiers = "en-w420dp-h2400dp-xhdpi")
  fun `le parole inglesi di serie restano uguali`() {
    compose.setContent { Section() }
    assertWords("APPEARANCE", "System", "Light", "Dark", "Pure black", "Glass appearance", "Follow Pampa Store again")
  }

  @Test
  @Config(qualifiers = "it-w420dp-h2400dp-xhdpi")
  fun `le parole italiane di serie restano uguali`() {
    compose.setContent { Section() }
    assertWords("ASPETTO", "Sistema", "Chiaro", "Scuro", "Nero assoluto", "Aspetto del vetro", "Torna a seguire Pampa Store")
  }

  @Test
  @Config(qualifiers = "fr-w420dp-h2400dp-xhdpi")
  fun `le parole passate dall'app vincono anche dove esiste una traduzione`() {
    compose.setContent {
      Section(FluidAppearanceStrings.english().copy(title = "Display settings", themeSystem = "Device"))
    }
    assertWords("DISPLAY SETTINGS", "Device", "Light", "Dark")
    compose.onNodeWithText("Clair").assertDoesNotExist()
  }

  @Test
  @Config(qualifiers = "fr-w420dp-h2400dp-xhdpi")
  fun `i due selettori dell'accento da soli usano la traduzione e rispettano un nome esplicito`() {
    compose.setContent {
      FluidTheme(settings = settings, systemBars = false) {
        Column {
          FluidAccentPicker(FluidAccentChoice.Dynamic, {}, dynamicColor = Color.Blue)
          FluidAccentPicker(settings, {}, dynamicColor = Color.Blue)
          FluidAccentPicker(settings, {}, dynamicColor = Color.Blue, dynamicLabel = "Couleur de la marque")
        }
      }
    }
    compose.onAllNodes(hasContentDescription("Couleurs du système")).assertCountEquals(2)
    compose.onAllNodes(hasContentDescription("Couleur de la marque")).assertCountEquals(1)
  }

  @Test
  @Config(qualifiers = "en-w420dp-h2400dp-xhdpi")
  fun `la sezione segue la lingua del contesto anche mentre la lista e aperta`() {
    val language = mutableStateOf("en")
    compose.setContent {
      val config = Configuration(LocalConfiguration.current).apply {
        setLocale(Locale.forLanguageTag(language.value))
      }
      val context = LocalContext.current.createConfigurationContext(config)
      CompositionLocalProvider(LocalContext provides context, LocalConfiguration provides config) {
        Section()
      }
    }
    assertWords("System")
    compose.runOnIdle { language.value = "fr" }
    assertWords("Système")
    compose.onNodeWithText("System").assertDoesNotExist()
  }
}

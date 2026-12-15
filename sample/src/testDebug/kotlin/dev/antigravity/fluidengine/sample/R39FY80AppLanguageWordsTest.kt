package dev.antigravity.fluidengine.sample

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.fluid.FluidDisclosureGroup
import dev.antigravity.fluidengine.ui.fluid.FluidDisclosureLabels
import dev.antigravity.fluidengine.ui.fluid.FluidContentStateStrings
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLanguage
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionButton
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionLabels
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionPreset
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.LocalFluidActionLabels
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · FY-80 parte 1 (decisione D-2 = A: solo italiano e inglese). Le parole di serie dei componenti seguono la **lingua
 * dell'app** (quella delle risorse del `Context`), non la lingua del sistema (`Locale.getDefault()`):
 * - app in italiano su un sistema in inglese → parole italiane;
 * - app in inglese su un sistema in italiano → parole inglesi;
 * - un'app con più lingue sue dà la lingua una volta alla radice (`LocalFluidLanguage provides …`) o le parole una per una
 *   (`LocalFluidActionLabels provides …`), e i componenti le seguono senza altro.
 *
 * Sta in `sample` perché serve il merge delle risorse Android (`fluid_language`, `fluid_labels.xml`), che i test di
 * `engine-ui` non hanno. «Lingua del sistema» qui è `Locale.setDefault(...)` fatto **dopo** l'avvio, il caso di un telefono
 * con una lingua e un'app con un'altra.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class R39FY80AppLanguageWordsTest {
  @get:Rule val compose = createComposeRule()

  private lateinit var savedDefault: Locale

  @Before fun saveLocale() {
    savedDefault = Locale.getDefault()
  }

  @After fun restoreLocale() {
    Locale.setDefault(savedDefault)
  }

  /** Le parole che un componente di serie legge, raccolte dentro una composizione. */
  private data class Seen(
    val language: FluidLanguage,
    val send: String,
    val noResults: String,
    val fastScroll: String,
    val collapsed: String,
  )

  private fun readWords(wrap: @androidx.compose.runtime.Composable (@androidx.compose.runtime.Composable () -> Unit) -> Unit = { it() }): Seen {
    var seen: Seen? = null
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        wrap {
          seen = Seen(
            language = fluidLanguage(),
            send = LocalFluidActionLabels.current.send.idle,
            noResults = LocalFluidLabels.current.contentStates.noResults,
            fastScroll = LocalFluidLabels.current.fastScroll,
            collapsed = FluidDisclosureLabels.of(fluidLanguage()).collapsed,
          )
        }
      }
    }
    compose.waitForIdle()
    return checkNotNull(seen) { "la composizione non ha letto le parole" }
  }

  @Test fun `app italiana su un sistema inglese - le parole di serie sono italiane`() {
    Locale.setDefault(Locale.ENGLISH)
    val seen = readWords()
    assertEquals(FluidLanguage.Italian, seen.language)
    assertEquals("Invia", seen.send)
    assertEquals("Nessun risultato", seen.noResults)
    assertEquals(FluidContentStateStrings().noResults, seen.noResults)
    assertEquals("Compresso", seen.collapsed)
    assertEquals("Scorrimento rapido", seen.fastScroll)
  }

  @Test
  @Config(sdk = [35], qualifiers = "en-w400dp-h900dp-xhdpi")
  fun `app inglese su un sistema italiano - le parole di serie sono inglesi`() {
    Locale.setDefault(Locale.ITALIAN)
    val seen = readWords()
    assertEquals(FluidLanguage.English, seen.language)
    assertEquals("Send", seen.send)
    assertEquals(FluidContentStateStrings.english().noResults, seen.noResults)
    assertEquals("Collapsed", seen.collapsed)
  }

  @Test fun `un'app con piu' lingue sue da la lingua alla radice e i componenti la seguono`() {
    Locale.setDefault(Locale.ITALIAN)
    val seen = readWords { content ->
      CompositionLocalProvider(LocalFluidLanguage provides FluidLanguage.English) { content() }
    }
    assertEquals(FluidLanguage.English, seen.language)
    assertEquals("Send", seen.send)
    assertEquals(FluidContentStateStrings.english().noResults, seen.noResults)
    assertEquals("Collapsed", seen.collapsed)
  }

  @Test fun `le parole date dall'app vincono sulla lingua`() {
    Locale.setDefault(Locale.ENGLISH)
    val seen = readWords { content ->
      CompositionLocalProvider(
        LocalFluidActionLabels provides FluidActionLabels().copy(
          send = FluidActionLabels().send.copy(idle = "Envoyer"),
        ),
      ) { content() }
    }
    assertEquals("Envoyer", seen.send)
    assertEquals("Nessun risultato", seen.noResults)
  }

  @Test fun `il gruppo a scomparsa e il tasto d'azione veri dicono le parole della lingua dell'app, non del sistema`() {
    Locale.setDefault(Locale.ENGLISH)
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        FluidDisclosureGroup(title = "Titolo", modifier = Modifier.testTag("gruppo")) {}
        FluidActionButton(FluidActionPreset.Send, FluidActionState.Idle, onClick = {})
      }
    }
    compose.waitForIdle()
    compose.onNodeWithText("Titolo").assertIsDisplayed()
    val withState = SemanticsMatcher("stateDescription = Compresso") {
      it.config.getOrNull(SemanticsProperties.StateDescription) == "Compresso"
    }
    compose.onNode(withState, useUnmergedTree = true).assertExists()
    compose.onNodeWithContentDescription("Invia").assertIsDisplayed()
  }

  @Test fun `FluidLanguage of(context) segue il Context anche se si alternano le lingue`() {
    Locale.setDefault(Locale.ENGLISH)
    val app = ApplicationProvider.getApplicationContext<Context>()
    fun with(tag: String): Context = app.createConfigurationContext(
      Configuration(app.resources.configuration).apply { setLocales(LocaleList.forLanguageTags(tag)) },
    )
    val en = with("en")
    val ita = with("it")
    assertEquals(FluidLanguage.English, FluidLanguage.of(en))
    assertEquals(FluidLanguage.Italian, FluidLanguage.of(ita))
    assertEquals(FluidLanguage.English, FluidLanguage.of(en))
    assertEquals(FluidLanguage.Italian, FluidLanguage.of(ita))
    // La Locale del sistema non c'entra: l'app e' in italiano anche con il sistema in inglese.
    assertEquals(FluidLanguage.English, FluidLanguage.current)
    assertEquals(FluidLanguage.Italian, FluidLanguage.of(app))
  }
}

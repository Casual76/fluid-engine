package dev.antigravity.fluidengine.aiui.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.keys.VerifyResult
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import dev.antigravity.fluidengine.aiui.strings.FluidProviderGuides
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · P-86 punto 4 (onboarding P-37, PampAI 13/12): nella riga di Mistral il segnaposto recitava «Incolla la chiave …»,
 * con uno spazio di troppo prima dei puntini, perche' Mistral non ha un inizio di chiave da mostrare (la guida porta solo
 * «…») e la frase lascia uno spazio davanti al segnaposto della guida.
 *
 * Il segnaposto di un servizio senza inizio noto non ha lo spazio davanti ai puntini, in italiano e in inglese; quelli con
 * un inizio (`gsk_…`) restano come prima.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R39P86OnboardingTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val italian = FluidAiSettingsStrings()
  private val english = FluidAiSettingsStrings.english()

  @Test fun `il segnaposto di Mistral non ha lo spazio davanti ai puntini, in italiano`() {
    val text = keyFieldPlaceholder(italian, italian.guide(ProviderId.MISTRAL), present = false)
    assertEquals("Incolla la chiave…", text)
    assertFalse(" …" in text || "  " in text)
  }

  @Test fun `il segnaposto di Mistral non ha lo spazio davanti ai puntini, in inglese`() {
    val text = keyFieldPlaceholder(english, english.guide(ProviderId.MISTRAL), present = false)
    assertEquals("Paste the key…", text)
    assertFalse(" …" in text || "  " in text)
  }

  @Test fun `gli altri servizi tengono l'inizio della chiave, come prima`() {
    assertEquals("Incolla la chiave gsk_…", keyFieldPlaceholder(italian, italian.guide(ProviderId.GROQ), present = false))
    assertEquals("Incolla la chiave AIza…", keyFieldPlaceholder(italian, italian.guide(ProviderId.GEMINI), present = false))
    assertEquals("Paste the sk-or-… key", keyFieldPlaceholder(english, english.guide(ProviderId.OPENROUTER), present = false))
  }

  @Test fun `con la chiave gia' salvata il segnaposto e' quello di sempre`() {
    for (provider in ProviderId.entries) {
      assertEquals(italian.keyPlaceholderKeep, keyFieldPlaceholder(italian, italian.guide(provider), present = true))
      assertEquals(english.keyPlaceholderKeep, keyFieldPlaceholder(english, english.guide(provider), present = true))
    }
  }

  @Test fun `una guida tradotta con tre puntini o con niente da' lo stesso segnaposto senza spazio`() {
    val base = italian.guide(ProviderId.MISTRAL)
    for (hint in listOf("…", "...", "", " … ", "  ")) {
      val text = keyFieldPlaceholder(italian, base.copy(placeholder = hint), present = false)
      assertEquals("«$hint»", "Incolla la chiave…", text)
    }
    // Un'app con la sua frase (senza il posto per l'inizio) non viene toccata.
    val own = italian.copy(keyPlaceholderNew = "Incolla qui la chiave")
    assertEquals("Incolla qui la chiave…", keyFieldPlaceholder(own, base, present = false))
    assertEquals("Incolla qui la chiave", keyFieldPlaceholder(own, base.copy(placeholder = "gsk_…"), present = false))
  }

  @Test fun `i dati della guida di Mistral non portano uno spazio a parte`() {
    for (guide in listOf(FluidProviderGuides.italian, FluidProviderGuides.english)) {
      val hint = guide.getValue(ProviderId.MISTRAL).placeholder
      assertEquals(hint, hint.trim())
    }
  }

  @Test
  @Config(qualifiers = "it-rIT-w411dp-h914dp-xxhdpi")
  fun `nella scheda di Mistral il campo dice la frase giusta`() = onCard(ProviderId.MISTRAL, italian) {
    compose.onNodeWithText("Incolla la chiave…", useUnmergedTree = true).assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = "en-rUS-w411dp-h914dp-xxhdpi")
  fun `nella scheda di Mistral il campo dice la frase giusta, in inglese`() = onCard(ProviderId.MISTRAL, english) {
    compose.onNodeWithText("Paste the key…", useUnmergedTree = true).assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = "it-rIT-w411dp-h914dp-xxhdpi")
  fun `nella scheda di Groq il campo resta com'era`() = onCard(ProviderId.GROQ, italian) {
    compose.onNodeWithText("Incolla la chiave gsk_…", useUnmergedTree = true).assertIsDisplayed()
  }

  /**
   * Un telefono medio (411 × 914 dp, barra dei gesti da 24 dp) con le quattro schede delle chiavi, Mistral compresa, in una
   * colonna che scorre e rispetta le barre di sistema come una pagina vera. L'ultimo tasto («Come si fa» della quarta scheda) si
   * raggiunge scorrendo e sta sopra la barra dei gesti, non sotto e non a filo: la scheda non ha altezze fisse ne' tasti
   * ancorati al bordo che possano finirci sotto. **Il tasto in fondo alla pagina e' dell'app**: il motore non ne ha uno qui, e
   * l'app lo posa con `navigationBarsPadding()` (scheda `ai-ui-impostazioni.md`).
   */
  @Test
  @Config(qualifiers = "it-rIT-w411dp-h914dp-xxhdpi")
  fun `con quattro schede l'ultimo tasto sta sopra la barra dei gesti`() {
    val density = compose.activity.resources.displayMetrics.density
    val gesturePx = (24 * density).toInt()
    compose.setContent {
      FluidTheme(settings = EngineSettings(dynamicColorEnabled = false)) {
        Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState())) {
          ProviderId.entries.forEach { provider ->
            FluidAiKeySetup(
              provider = provider,
              state = KeyState(present = false, verifiedAtMillis = null),
              saveAndVerify = { _, _ -> VerifyResult.Invalid },
              onRemove = {},
              strings = italian,
            )
          }
        }
      }
    }
    compose.runOnUiThread {
      ViewCompat.dispatchApplyWindowInsets(
        compose.activity.window.decorView,
        WindowInsetsCompat.Builder()
          .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, gesturePx))
          .setVisible(WindowInsetsCompat.Type.navigationBars(), true)
          .build(),
      )
    }
    compose.waitForIdle()
    val buttons = compose.onAllNodesWithText(italian.keyHowTo)
    assertEquals("le quattro schede", ProviderId.entries.size, buttons.fetchSemanticsNodes().size)
    buttons[ProviderId.entries.lastIndex].performScrollTo()
    compose.waitForIdle()
    val last = compose.onAllNodesWithText(italian.keyHowTo).fetchSemanticsNodes().last()
    val windowHeight = compose.activity.window.decorView.height
    assertTrue("senza la barra la prova non dice niente", gesturePx > 0 && windowHeight > 0)
    assertTrue(
      "l'ultimo tasto (${last.boundsInWindow.bottom}) tocca la barra dei gesti (da ${windowHeight - gesturePx})",
      last.boundsInWindow.bottom <= windowHeight - gesturePx - 0.5f,
    )
  }

  private fun onCard(provider: ProviderId, strings: FluidAiSettingsStrings, check: () -> Unit) {
    compose.setContent {
      FluidTheme(settings = EngineSettings(dynamicColorEnabled = false)) {
        Column(Modifier.padding(horizontal = FluidScreenDefaults.HorizontalPadding).verticalScroll(rememberScrollState())) {
          FluidAiKeySetup(
            provider = provider,
            state = KeyState(present = false, verifiedAtMillis = null),
            saveAndVerify = { _, _ -> VerifyResult.Invalid },
            onRemove = {},
            strings = strings,
          )
        }
      }
    }
    compose.onNodeWithText(strings.keyHowTo).performScrollTo()
    check()
    assertTrue(true)
  }
}

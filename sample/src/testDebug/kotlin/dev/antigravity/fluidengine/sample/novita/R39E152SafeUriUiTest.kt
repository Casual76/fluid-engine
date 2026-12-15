package dev.antigravity.fluidengine.sample.novita

import android.content.ActivityNotFoundException
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidLicense
import dev.antigravity.fluidengine.ui.fluid.FluidLicenseDetails
import dev.antigravity.fluidengine.ui.fluid.FluidLicenseGroup
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdown
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.fluidLicensesSection
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/**
 * R39 · E-152 (Pampa Archive, F11.1) · Aprire un collegamento che nessuna app apre non chiude l'app.
 *
 * Compose 1.11 trasforma l'`ActivityNotFoundException` di `openUri` in un `IllegalArgumentException`: senza protezione
 * l'eccezione esce dal tocco e l'app si chiude. Qui il gestore dei collegamenti **rifiuta tutto**, come un telefono senza
 * browser o un indirizzo che nessuna app apre (`git@github.com:…git`), e si tocca ogni posto in cui l'engine apre un link:
 * la riga della licenza, «Sorgenti» (nel gruppo e nella lista lunga), la sezione in una `LazyColumn`, il link del Markdown.
 * Ci si aspetta niente eccezione e l'avviso dell'engine: la card di vetro se la pagina ha l'host degli avvisi, se no un
 * `Toast`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
class R39E152SafeUriUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    Locale.setDefault(Locale.ITALY)
    ShadowToast.reset()
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  /** Gli indirizzi che il gestore ha ricevuto, in ordine. */
  private val attempts = mutableListOf<String>()

  /** Il gestore di un telefono senza app per quel link: lo stesso errore che Compose 1.11 lancia davvero. */
  private val refusing = object : UriHandler {
    override fun openUri(uri: String) {
      attempts += uri
      throw IllegalArgumentException("Can't open $uri.", ActivityNotFoundException("No Activity found to handle Intent"))
    }
  }

  private val sourced = FluidLicense(
    name = "Programma Tre", author = "Autori Tre", licence = "GPL-3.0", url = "git@example.org:tre/licenza.git",
    role = "Fa la prima cosa.", sourceUrl = "git@example.org:tre/sorgenti.git",
  )
  private val plain = FluidLicense(
    name = "Libreria Libera", author = "Autori Liberi", licence = "MIT License", url = "git@example.org:libera.git",
    role = "Fa la seconda cosa.",
  )

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
      left -= 16
    }
  }

  private fun show(content: @Composable () -> Unit) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalUriHandler provides refusing) { content() }
      }
    }
    advance(600)
  }

  private val notice get() = ShadowToast.getTextOfLatestToast()

  // --- La riga e «Sorgenti» ----------------------------------------------------------------------------------------

  @Test fun `la riga della licenza con un indirizzo che nessuna app apre non chiude l'app e dice l'avviso`() {
    show { FluidLicenseGroup(licences = listOf(sourced, plain)) }
    compose.onNodeWithText("Libreria Libera").performClick()
    assertEquals(listOf(plain.url), attempts)
    assertEquals("Nessuna app apre questo collegamento", notice)
    assertEquals(1, ShadowToast.shownToastCount())
  }

  @Test fun `Sorgenti nel gruppo, con un indirizzo che nessuna app apre, non chiude l'app e dice l'avviso`() {
    show { FluidLicenseGroup(licences = listOf(sourced)) }
    compose.onNodeWithText("Sorgenti").performClick()
    assertEquals(listOf(sourced.sourceUrl), attempts)
    assertEquals("Nessuna app apre questo collegamento", notice)
  }

  @Test fun `la sezione in una LazyColumn regge la riga e Sorgenti, e dopo l'errore la lista funziona ancora`() {
    show {
      LazyColumn { fluidLicensesSection(title = "Licenze", footnote = null, licences = listOf(sourced, plain)) }
    }
    compose.onNodeWithText("Programma Tre").performClick()
    compose.onNodeWithText("Sorgenti").performClick()
    compose.onNodeWithText("Libreria Libera").performClick()
    assertEquals(listOf(sourced.url, sourced.sourceUrl, plain.url), attempts)
    assertEquals("Nessuna app apre questo collegamento", notice)
    assertEquals("la pagina c'e' ancora", 1, compose.onAllNodesWithText("Libreria Libera").fetchSemanticsNodes().size)
  }

  @Test fun `Sorgenti nella lista lunga non chiude l'app e dice l'avviso`() {
    show { FluidLicenseDetails(licences = listOf(sourced)) }
    compose.onNodeWithText("Sorgenti").performClick()
    assertEquals(listOf(sourced.sourceUrl), attempts)
    assertEquals("Nessuna app apre questo collegamento", notice)
  }

  @Test @Config(qualifiers = "en-rUS-w411dp-h891dp-xxhdpi") fun `l'avviso e' in inglese con il telefono in inglese`() {
    Locale.setDefault(Locale.US)
    show { FluidLicenseGroup(licences = listOf(plain)) }
    compose.onNodeWithText("Libreria Libera").performClick()
    assertEquals("No app opens this link", notice)
  }

  // --- Con l'host degli avvisi, la card di vetro al posto del Toast ------------------------------------------------

  @Test fun `con l'host degli avvisi l'avviso e' la card dell'engine e non un Toast`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val notices = rememberFluidNotificationHostState()
        CompositionLocalProvider(LocalUriHandler provides refusing, LocalFluidNotificationHostState provides notices) {
          Box(androidx.compose.ui.Modifier.fillMaxSize()) {
            FluidLicenseGroup(licences = listOf(plain))
            FluidNotificationHost(notices)
          }
        }
      }
    }
    advance(600)
    compose.onNodeWithText("Libreria Libera").performClick()
    advance(900)
    assertEquals(listOf(plain.url), attempts)
    assertEquals("nessun Toast: l'avviso e' la card", 0, ShadowToast.shownToastCount())
    compose.onNodeWithText("Nessuna app apre questo collegamento").assertExists()
  }

  // --- I link del Markdown, senza `onLinkClick` --------------------------------------------------------------------

  private val linkText = "Apri la guida del programma"

  private fun tapMarkdownWord(word: String) {
    val textNode = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and hasText(linkText, substring = true)
    val node = compose.onNode(textNode, useUnmergedTree = true).fetchSemanticsNode()
    val layouts = mutableListOf<TextLayoutResult>()
    compose.runOnIdle { node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts) }
    val layout = layouts.single()
    val offset = node.positionInRoot + layout.getBoundingBox(layout.layoutInput.text.text.indexOf(word) + 1).center
    compose.onRoot().performTouchInput { down(offset); up() }
    advance(100)
  }

  @Test fun `un link del Markdown senza onLinkClick, che nessuna app apre, non chiude l'app e dice l'avviso`() {
    show { FluidMarkdown("[$linkText](git@example.org:tre/guida.git) e basta.") }
    val text = compose.onNode(hasText(linkText, substring = true), useUnmergedTree = true).fetchSemanticsNode()
      .config[SemanticsProperties.Text].single()
    assertTrue("il link c'e' ed e' un link vero", text.getLinkAnnotations(0, text.length).size == 1)
    tapMarkdownWord("guida")
    assertEquals(listOf("git@example.org:tre/guida.git"), attempts)
    assertEquals("Nessuna app apre questo collegamento", notice)
  }

  @Test fun `con onLinkClick l'app decide lei, il gestore non si tocca e l'engine non dice niente`() {
    val tapped = mutableListOf<String>()
    show { FluidMarkdown("[$linkText](git@example.org:tre/guida.git)", onLinkClick = { tapped += it }) }
    tapMarkdownWord("guida")
    assertEquals(listOf("git@example.org:tre/guida.git"), tapped)
    assertTrue(attempts.isEmpty())
    assertEquals(0, ShadowToast.shownToastCount())
  }
}

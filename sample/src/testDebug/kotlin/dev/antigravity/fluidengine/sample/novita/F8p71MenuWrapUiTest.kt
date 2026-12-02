package dev.antigravity.fluidengine.sample.novita

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextLeading
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenu
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Person
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.71 (M-80, Pampa Mail): il menu dell'avatar di Mail (F3.4b) nel menu vero dell'host dei modali, col testo al 200% e in
 * inglese, e al 100% con un sottotitolo lungo. Prima etichetta e sottotitolo stavano su una riga e finivano coi puntini;
 * ora vanno a capo interi, la riga si alza quanto il testo e le voci non si sovrappongono.
 *
 * Usa solo l'API che c'era gia' (la voce dell'account scritta a mano come la scrive Mail oggi), cosi' gira anche sulla
 * base e ci cade.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class F8p71MenuWrapUiTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  /** Il sottotitolo inglese di Mail prima della correzione di F3.4b: «…with Pampa St…» al 100% su un telefono. */
  private val mailSubtitle = "Theme, glass and icon with Pampa Store"

  /** Una frase che su un telefono da 360 dp non ci sta su una riga neanche al 100% (il pannello arriva a 328 dp). */
  private val longSubtitle = "Theme, glass and icon with Pampa Store, in every Pampa app"
  private val mailbox = "Work, Alessio Pampaloni"

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun openMailMenu(fontScale: Float, subtitle: String) {
    compose.setContent {
      val base = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
        FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
          val host = rememberFluidGlassModalHostState()
          CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
            Box(Modifier.fillMaxSize()) {
              Box(
                Modifier
                  .align(Alignment.TopCenter)
                  .padding(vertical = 24.dp)
                  .size(64.dp)
                  .fluidContextMenu(actions = {
                    listOf(
                      FluidContextAction("Pampa Account", subtitle = subtitle, leading = FluidContextLeading.Icon(FluidIcons.Person)) {},
                      FluidContextAction(mailbox, leading = FluidContextLeading.Dot(Color(0xFF007AFF)), startsSection = true) {},
                      FluidContextAction("Settings", icon = FluidIcons.Settings, startsSection = true) {},
                    )
                  })
                  .testTag("avatar"),
              )
              FluidGlassModalHost(state = host, backdrop = null)
            }
          }
        }
      }
    }
    compose.waitForIdle()
    compose.onNodeWithTag("avatar").performTouchInput { down(center) }
    compose.mainClock.advanceTimeBy(900)
    compose.waitForIdle()
    compose.onNodeWithTag("avatar").performTouchInput { up() }
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(1_500)
    compose.waitForIdle()
  }

  private fun node(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().single()

  private fun bounds(text: String): Rect = node(text).boundsInWindow

  private fun layout(text: String): TextLayoutResult {
    val results = mutableListOf<TextLayoutResult>()
    node(text).config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
    return results.single()
  }

  /** Cosa ha avuto il testo per disegnarsi: righe al massimo, vincoli, misura, scala del testo. Per i messaggi. */
  private fun seen(text: String): String {
    val l = layout(text)
    val i = l.layoutInput
    return "«$text»: righe ${l.lineCount}/${i.maxLines}, vincoli ${i.constraints}, misura ${l.size}, " +
      "fontScale ${i.density.fontScale}, fontSize ${i.style.fontSize}, cella ${bounds(text)}"
  }

  private fun assertWhole(text: String, minLines: Int) {
    println("F8.71 " + seen(text))
    val l = layout(text)
    assertTrue("«$text» sta su ${l.lineCount} righe, ne servono almeno $minLines", l.lineCount >= minLines)
    // Non `hasVisualOverflow`: per un testo a una riga coi puntini e' vero anche quando ci sta (il paragrafo e' largo quanto
    // il posto, il testo meno). Contano le righe oltre il massimo e il testo tagliato in altezza.
    assertFalse("non ci sta nelle sue righe: ${seen(text)}", l.multiParagraph.didExceedMaxLines)
    assertFalse("esce dalla riga in altezza: ${seen(text)}", l.didOverflowHeight)
    assertFalse("«$text» finisce coi puntini", l.isLineEllipsized(l.lineCount - 1))
  }

  @Test
  fun `al 200 per cento in inglese le voci vanno a capo, intere, e ogni riga e' alta quanto il suo testo`() {
    openMailMenu(fontScale = 2f, subtitle = mailSubtitle)
    for (t in listOf("Pampa Account", mailSubtitle, mailbox, "Settings")) println("F8.71 " + seen(t))
    assertWhole("Pampa Account", minLines = 1)
    assertWhole(mailSubtitle, minLines = 2)
    assertWhole(mailbox, minLines = 2)
    assertWhole("Settings", minLines = 1)

    val density = compose.density.density
    val title = bounds("Pampa Account")
    val subtitle = bounds(mailSubtitle)
    val box = bounds(mailbox)
    val settings = bounds("Settings")
    // L'altezza delle voci: ogni testo e' alto quanto le sue righe (nessuna tagliata) e sta nella sua riga, sopra la voce
    // dopo, col respiro della riga (8 dp sopra e sotto il testo di una voce col sottotitolo, 12 dp senza) e la banda.
    val subtitleLayout = layout(mailSubtitle)
    assertEquals(subtitleLayout.size.height.toFloat(), subtitle.height, 1f)
    assertTrue(
      "il sottotitolo e' alto ${subtitle.height}px per ${subtitleLayout.lineCount} righe",
      subtitle.height >= subtitleLayout.lineCount * 15f * 2f * density,
    )
    assertTrue("il titolo sta sopra il sottotitolo", title.bottom <= subtitle.top + 1f)
    assertTrue("il sottotitolo (fino a ${subtitle.bottom}) entra nella casella (da ${box.top})", subtitle.bottom + 12f * density <= box.top)
    assertTrue("la casella (fino a ${box.bottom}) entra in Settings (da ${settings.top})", box.bottom + 20f * density <= settings.top)
    // Le etichette restano allineate dalla colonna del segno.
    assertEquals(title.left, box.left, 1f)
    assertEquals(title.left, settings.left, 1f)
  }

  @Test
  fun `al 100 per cento il sottotitolo lungo va a capo una volta e l'etichetta resta su una riga`() {
    openMailMenu(fontScale = 1f, subtitle = longSubtitle)
    assertEquals("sul telefono da 360 dp il sottotitolo non ci sta su una riga", 2, layout(longSubtitle).lineCount)
    assertWhole(longSubtitle, minLines = 2)
    assertEquals(1, layout("Pampa Account").lineCount)
    assertEquals(1, layout(mailbox).lineCount)
    assertWhole(mailbox, minLines = 1)
    assertTrue(bounds(longSubtitle).bottom + 12f * compose.density.density <= bounds(mailbox).top)
  }
}

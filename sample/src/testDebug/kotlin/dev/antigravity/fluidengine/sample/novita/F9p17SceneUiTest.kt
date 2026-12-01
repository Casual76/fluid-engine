package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaTags
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPresentation
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F9.17 · La scena della galleria «Chiedi ad Aria su un file», coi file veri della galleria: la foto si apre nel foglio,
 * la goccia nella barra del visore chiama Aria sopra la capsula in basso, Aria a copione risponde; con PampAI che manca,
 * fuori casa e col file della cartella sicura la goccia è spenta e mostra la sua riga (e l'azione, se c'è).
 *
 * Il PDF qui non si apre: al PC il motore dei PDF non c'è. Le misure sul PDF le fa `F9p17AriaViewerBoardsTest`, con le
 * pagine finte.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h915dp-port-xhdpi")
class F9p17SceneUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
    F9p17Aria.reset()
  }

  @After fun stop() {
    F9p17Aria.reset()
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun show(pampai: F9p17Pampai = F9p17Pampai.Ready, form: FluidViewerPresentation = FluidViewerPresentation.Sheet) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            F9p17Scene(onBack = {}, initialForm = form, initialPampai = pampai)
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(600)
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      compose.waitForIdle()
    }
  }

  /** I file si copiano su un altro filo e le miniature pure: si aspetta col tempo vero, a piccoli passi. */
  private fun waitFor(what: String, condition: () -> Boolean) {
    repeat(400) {
      if (condition()) return
      advance(32)
      Thread.sleep(2)
    }
    throw AssertionError("non è successo: $what")
  }

  private fun exists(tag: String): Boolean = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
  private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
  private fun texts(part: String): Int = compose.onAllNodesWithText(part, substring = true, useUnmergedTree = true).fetchSemanticsNodes().size

  /** Il tasto di Aria nella barra del visore: il suo nome comincia con «Chiedi ad Aria» (spento, dice anche perché). */
  private fun keys(): List<SemanticsNode> = compose.onAllNodesWithContentDescription("Chiedi ad Aria", substring = true).fetchSemanticsNodes()
    .filter { node ->
      val name = node.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull().orEmpty()
      name == "Chiedi ad Aria" || name.startsWith("Chiedi ad Aria: ")
    }

  private fun keyName(): String = keys().first().config.getOrNull(SemanticsProperties.ContentDescription)!!.first()

  private fun open(id: String) {
    waitFor("la riga del file $id") { exists(F9p17Tags.file(id)) }
    compose.onNodeWithTag(F9p17Tags.file(id)).performClick()
    waitFor("il visore col tasto di Aria") { keys().isNotEmpty() }
    advance(900)
  }

  private fun tapKey() {
    val name = keyName()
    compose.onAllNodesWithContentDescription(name).onFirst().performClick()
    advance(900)
  }

  @Test fun `la foto nel foglio - la goccia chiama Aria sopra la capsula e Aria risponde`() {
    show()
    open("lancio")
    assertEquals("Chiedi ad Aria", keyName())
    tapKey()
    assertTrue("il campo di Aria", exists(FluidAskAriaTags.Field))
    val glass = bounds(FluidAskAriaTags.Glass)
    // Nel foglio «i» sta nella fila in basso: è la capsula che il campo non deve coprire.
    val info = compose.onAllNodesWithContentDescription("Informazioni").fetchSemanticsNodes().maxBy { it.boundsInRoot.top }.boundsInRoot
    assertTrue("il campo sta sopra la fila in basso: il suo fondo ${glass.bottom}, la cima di «i» ${info.top}", glass.bottom <= info.top + 1f)
    // Un suggerimento: Aria a copione pensa, guarda la foto, scrive.
    compose.onNodeWithTag(FluidAskAriaTags.suggestion(0), useUnmergedTree = true).performClick()
    waitFor("la risposta di Aria") { texts("È la foto di un lancio") > 0 }
    advance(1500)
    assertTrue(exists(FluidAskAriaTags.Answer))
    assertTrue("la riga di che cosa ha guardato", texts("Aria ha guardato la foto") > 0)
  }

  @Test fun `con PampAI che manca la goccia è spenta e mostra la riga con Installa PampAI`() {
    show(pampai = F9p17Pampai.Missing)
    open("lancio")
    assertEquals("il tasto dice perché", "Chiedi ad Aria: PampAI non c'è", keyName())
    tapKey()
    assertFalse("il campo non si apre", exists(FluidAskAriaTags.Field))
    assertTrue(exists(FluidAskAriaTags.Unavailable))
    assertTrue(texts("PampAI non c'è") > 0)
    assertEquals(1, texts("Installa PampAI"))
    compose.onNodeWithTag(FluidAskAriaTags.UnavailableAction, useUnmergedTree = true).performClick()
    advance(900)
    assertEquals("l'azione arriva all'app", "Installa PampAI", F9p17Actions.last)
    assertFalse("e la riga se ne va", exists(FluidAskAriaTags.Unavailable))
  }

  @Test fun `con PampAI vecchia la riga propone Aggiorna PampAI`() {
    show(pampai = F9p17Pampai.Old)
    open("lancio")
    tapKey()
    assertTrue(exists(FluidAskAriaTags.Unavailable))
    assertEquals(1, texts("Aggiorna PampAI"))
  }

  @Test fun `fuori casa la riga è dell'app e non c'è niente da fare`() {
    show(pampai = F9p17Pampai.Away)
    open("lancio")
    assertEquals("Chiedi ad Aria: Non sei a casa", keyName())
    tapKey()
    assertTrue(exists(FluidAskAriaTags.Unavailable))
    assertFalse(exists(FluidAskAriaTags.UnavailableAction))
  }

  @Test fun `il file della cartella sicura ha la goccia spenta anche con PampAI pronta`() {
    show()
    open(F9p17Files.SecureId)
    assertEquals("Chiedi ad Aria: Aria non legge i file della cartella sicura", keyName())
    tapKey()
    assertFalse("il campo non si apre: quel file non va ad Aria in nessuna forma", exists(FluidAskAriaTags.Field))
    assertTrue(exists(FluidAskAriaTags.Unavailable))
    assertFalse("nessuna azione: qui non c'è niente da fare", exists(FluidAskAriaTags.UnavailableAction))
  }

  @Test fun `a tutto schermo la goccia chiama Aria allo stesso modo`() {
    show(form = FluidViewerPresentation.Overlay)
    open("lancio")
    tapKey()
    assertTrue(exists(FluidAskAriaTags.Field))
    assertTrue(exists(FluidAskAriaTags.Glass))
  }
}

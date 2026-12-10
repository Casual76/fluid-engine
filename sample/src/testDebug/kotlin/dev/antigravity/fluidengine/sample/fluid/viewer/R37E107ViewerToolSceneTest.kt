package dev.antigravity.fluidengine.sample.fluid.viewer

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPresentation
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerToolCloseReason
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerToolState
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerToolsScope
import dev.antigravity.fluidengine.ui.fluid.viewer.rememberFluidViewerToolState
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Revisione della R37 · E-107 · **`Forced` solo col visore in composizione.**
 *
 * La R37 chiudeva lo strumento come `Forced` ogni volta che il visore lasciava la composizione, anche solo per un momento:
 * con la pila `lista → visore (strumento aperto) → A → B` l'host compone solo le due pagine in cima, il visore usciva, lo
 * strumento si chiudeva e tornando indietro restava chiuso (nella R36 si riapriva). Dal terzo giro della revisione la
 * regola è una: il visore che esce dalla composizione (coperto, tolto dall'app, il foglio chiuso, la pagina tolta) non
 * avvisa e la selezione resta; il suo visore che torna la riapre; un visore **diverso** che compone con lo stesso stato
 * la trova scaduta, la svuota e avvisa allora con `Forced`, una volta, prima di mostrare qualcosa (scheda
 * [R37E107ViewerToolOwnerTest]). Il primo e il secondo giro chiudevano con `Forced` già all'uscita del visore tolto
 * dall'app, del foglio e della pagina tolta: le tre prove qui sotto ora dicono la regola nuova.
 *
 * Il visore senza `toolState` (la forma della R36) torna alla R36 sul file sparito: lo strumento resta aperto sul file che
 * va al suo posto.
 *
 * Qui anche le prove che mancavano: lo strumento non più offerto, il visore tolto dall'app, la forma col foglio e
 * `toolState`. La ricreazione senza cambio di configurazione è in [R37E107ViewerToolRecreateTest].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-mdpi")
class R37E107ViewerToolSceneTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var count by mutableIntStateOf(2)
  private var offered by mutableStateOf(true)
  private var shown by mutableStateOf(true)
  private var initial = 0
  private val dismissed = mutableListOf<Pair<String, FluidViewerToolCloseReason>>()
  private val requests = mutableListOf<FluidViewerToolCloseReason>()
  private lateinit var tools: FluidViewerToolState
  private lateinit var nav: NavHostController

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  private fun write(block: () -> Unit) {
    compose.runOnIdle {
      block()
      Snapshot.sendApplyNotifications()
    }
    compose.waitForIdle()
  }

  /** Lo strumento col veto sempre a no: le chiusure forzate passano lo stesso. */
  private val toolsOf: FluidViewerToolsScope.() -> Unit = {
    if (offered) tool("crop", FluidIcons.Info, "Ritaglia", onCloseRequest = { _, reason ->
      requests += reason
      false
    }) { Text("Editor aperto") }
  }

  @Composable
  private fun Theme(content: @Composable () -> Unit) {
    FluidTheme(settings = remember { EngineSettings() }) {
      tools = rememberFluidViewerToolState(onToolDismissed = { id, reason -> dismissed += id to reason })
      content()
    }
  }

  private fun showInline(withToolState: Boolean = true) {
    compose.setContent {
      Theme {
        Box(Modifier.fillMaxSize()) {
          if (shown) {
            if (withToolState) {
              FluidFileViewer(count, initial = initial, content = { FluidViewerContent.Image {} }, tools = toolsOf,
                toolState = tools)
            } else {
              FluidFileViewer(count, initial = initial, content = { FluidViewerContent.Image {} }, tools = toolsOf)
            }
          }
        }
      }
    }
    settle()
  }

  private fun openTool() {
    compose.onNodeWithContentDescription("Ritaglia").performClick()
    settle()
    compose.onNodeWithText("Editor aperto").assertIsDisplayed()
  }

  private fun assertForced() {
    compose.onNodeWithText("Editor aperto").assertDoesNotExist()
    assertNull(tools.selected)
    assertEquals(listOf("crop" to FluidViewerToolCloseReason.Forced), dismissed)
    assertEquals("il veto non vale", emptyList<FluidViewerToolCloseReason>(), requests)
  }

  @Test fun `lo strumento non piu' offerto si chiude come Forced anche col veto`() {
    showInline()
    openTool()
    write { offered = false }
    assertForced()
    write { offered = true }
    compose.onNodeWithText("Editor aperto").assertDoesNotExist()
  }

  @Test fun `il visore tolto dall'app non avvisa, il visore nuovo trova la selezione scaduta e avvisa allora`() {
    showInline()
    openTool()
    write { shown = false }
    assertEquals("uscito dalla composizione: nessun avviso", emptyList<Pair<String, FluidViewerToolCloseReason>>(), dismissed)
    assertEquals("crop", tools.selected)
    // Un visore nuovo (lo stato del visore tolto non c'è più): niente strumento, e l'avviso arriva adesso.
    write { shown = true }
    assertForced()
  }

  @Test fun `forma R36 - il file sotto lo strumento sparito non lo chiude, come nella R36`() {
    initial = 1
    showInline(withToolState = false)
    openTool()
    write { count = 1 }
    compose.onNodeWithText("Editor aperto").assertIsDisplayed()
    // Lo strumento non più offerto lo chiude, come nella R36.
    write { offered = false }
    compose.onNodeWithText("Editor aperto").assertDoesNotExist()
  }

  @Test fun `forma col foglio e toolState - Indietro chiede il veto, il foglio tolto non avvisa, il foglio nuovo si'`() {
    compose.setContent {
      Theme {
        val modal = rememberFluidGlassModalHostState()
        val backdrop = rememberGlassBackdrop()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modal) {
          Box(Modifier.fillMaxSize()) {
            if (shown) {
              FluidFileViewer(count, content = { FluidViewerContent.Image {} }, tools = toolsOf,
                onDismissRequest = { shown = false }, presentation = FluidViewerPresentation.Sheet, toolState = tools)
            }
            FluidGlassModalHost(modal, backdrop)
          }
        }
      }
    }
    settle()
    write { tools.select("crop") }
    compose.onNodeWithText("Editor aperto").assertIsDisplayed()

    compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
    settle()
    compose.onNodeWithText("Editor aperto").assertIsDisplayed()
    assertEquals(listOf(FluidViewerToolCloseReason.Back), requests)
    requests.clear()

    write { shown = false }
    assertEquals("il foglio tolto: nessun avviso", emptyList<Pair<String, FluidViewerToolCloseReason>>(), dismissed)
    assertEquals("crop", tools.selected)
    // Un foglio nuovo è un altro visore: la selezione vecchia è scaduta.
    write { shown = true }
    assertForced()
  }

  // --- La pila profonda ----------------------------------------------------------------------------------------------

  private fun showStack(withToolState: Boolean) {
    compose.setContent {
      Theme {
        nav = rememberFluidNavController()
        FluidNavHost(nav, "lista") {
          composable("lista") { Text("Lista") }
          composable("visore") {
            if (withToolState) {
              FluidFileViewer(count, content = { FluidViewerContent.Image {} }, tools = toolsOf, toolState = tools)
            } else {
              FluidFileViewer(count, content = { FluidViewerContent.Image {} }, tools = toolsOf)
            }
          }
          composable("a") { Text("Pagina A") }
          composable("b") { Text("Pagina B") }
        }
      }
    }
    settle()
    write { nav.navigate("visore") }
    openTool()
  }

  private fun deepAndBack() {
    write { nav.navigate("a") }
    write { nav.navigate("b") }
    compose.onNodeWithText("Pagina B").assertIsDisplayed()
    // Con «A» e «B» in cima il visore non è più in composizione.
    compose.onNodeWithText("Editor aperto").assertDoesNotExist()
    assertEquals("il visore coperto non è una chiusura", emptyList<Pair<String, FluidViewerToolCloseReason>>(), dismissed)

    write { nav.popBackStack() }
    write { nav.popBackStack() }
    compose.onNodeWithText("Editor aperto").assertIsDisplayed()
    assertEquals(emptyList<Pair<String, FluidViewerToolCloseReason>>(), dismissed)
    assertEquals(emptyList<FluidViewerToolCloseReason>(), requests)
  }

  @Test fun `pila profonda con toolState - lo strumento resta aperto e nessun Forced`() {
    showStack(withToolState = true)
    deepAndBack()
    assertEquals("crop", tools.selected)

    // Il visore tolto dalla pila esce dalla composizione: nessun avviso, la selezione resta ma non si vede.
    write { nav.popBackStack() }
    compose.onNodeWithText("Lista").assertIsDisplayed()
    assertEquals(emptyList<Pair<String, FluidViewerToolCloseReason>>(), dismissed)
    assertEquals("crop", tools.selected)
    // Il visore dopo (un'altra voce) la trova scaduta: niente strumento, avviso adesso.
    write { nav.navigate("visore") }
    assertForced()
  }

  @Test fun `pila profonda senza toolState (forma R36) - lo strumento si riapre al ritorno`() {
    showStack(withToolState = false)
    deepAndBack()
  }

  @Test fun `ricreazione per un cambio di configurazione - lo strumento si riapre e nessun Forced`() {
    val content: @Composable () -> Unit = {
      Theme {
        FluidFileViewer(count, content = { FluidViewerContent.Image {} }, tools = toolsOf, toolState = tools)
      }
    }
    compose.setContent(content)
    settle()
    openTool()
    compose.activityRule.scenario.recreate()
    compose.setContent(content)
    settle()
    assertEquals(emptyList<Pair<String, FluidViewerToolCloseReason>>(), dismissed)
    compose.onNodeWithText("Editor aperto").assertIsDisplayed()
    assertEquals("crop", tools.selected)
  }
}

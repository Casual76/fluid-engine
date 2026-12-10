package dev.antigravity.fluidengine.sample.fluid.viewer

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.icons.History
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerToolCloseReason
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerToolState
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerToolsScope
import dev.antigravity.fluidengine.ui.fluid.viewer.rememberFluidViewerToolState
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R37.1 · E-134 (Pampa Archive, dall'adozione della R37): **una scheda nascosta non è una pagina «in preparazione».**
 *
 * `FluidTabPages` dà a ogni scheda nascosta `LocalFluidPagePreparing` (dalla R36: la sua `FluidScreen` non offre il fondale,
 * non pubblica la barra, non tiene la tastiera), e il valore arriva fino al `FluidFileViewer` dentro il `FluidNavHost`
 * della scheda. Con la R37 (E-107, quarto giro) il visore «in preparazione» non mostra lo strumento: è la regola del
 * visore composto in anticipo da un host (`precomposePage`, il caso c8 di `R37E107ViewerToolOwnerTest`). Così lo
 * strumento aperto spariva appena si cambiava scheda, e l'editor dell'app si staccava e si riattaccava: lo scorrimento e
 * la tastiera persi, e dopo «Salva» anche la cronologia e il cursore.
 *
 * Il caso di Pampa Archive: Cerca → un `.txt` → «Modifica» → si scrive → scheda Recenti → di nuovo Cerca. Qui l'editor è un
 * testo con uno stato `remember` (quello che si perde staccandolo) e un contatore di entrate e uscite.
 *
 * La regola di E-107 resta: lo strumento è del suo visore; la scheda nascosta col suo visore lo tiene composto ma non
 * decide niente (non prende la selezione, non la fa scadere, non avvisa); il visore preparato in anticipo resta com'è.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-mdpi")
class R371E134TabViewerToolTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var selected by mutableStateOf("cerca")
  private val navs = mutableMapOf<String, NavHostController>()
  private val states = mutableMapOf<String, FluidViewerToolState>()
  private val dismissed = mutableListOf<Pair<String, FluidViewerToolCloseReason>>()
  private val requests = mutableListOf<FluidViewerToolCloseReason>()

  /** Quante volte l'editor è entrato in composizione e ne è uscito, e il suo testo (uno stato `remember`). */
  private var mounted = 0
  private var unmounted = 0
  private var draft: MutableState<String>? = null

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

  /** L'editor del testo di Pampa Archive in piccolo: veto sempre a no (ci sono modifiche), e uno stato che si perde. */
  private val toolsOf: FluidViewerToolsScope.() -> Unit = {
    tool("modifica", FluidIcons.Info, "Modifica", onCloseRequest = { _, reason ->
      requests += reason
      false
    }) {
      val text = remember { mutableStateOf("") }
      SideEffect { draft = text }
      DisposableEffect(Unit) {
        mounted++
        onDispose { unmounted++ }
      }
      Text("Editor: ${text.value}")
    }
  }

  private fun notice(id: String, reason: FluidViewerToolCloseReason) {
    dismissed += id to reason
  }

  @Composable
  private fun TabHost(tab: String, shared: FluidViewerToolState?) {
    val controller = rememberFluidNavController()
    SideEffect { navs[tab] = controller }
    FluidNavHost(controller, "radice") {
      composable("radice") { Text("Radice $tab") }
      composable("visore") {
        val state = shared ?: rememberFluidViewerToolState(onToolDismissed = ::notice)
        SideEffect { states[tab] = state }
        FluidFileViewer(2, content = { FluidViewerContent.Image {} }, tools = toolsOf, toolState = state)
      }
    }
  }

  /** Le schede come in Pampa Archive: `FluidTabPages` con un `FluidNavHost` per scheda. */
  private fun show(sharedState: Boolean = false) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val shared = if (sharedState) rememberFluidViewerToolState(onToolDismissed = ::notice) else null
        FluidTabPages(selected = selected) { tab -> TabHost(tab, shared) }
      }
    }
    settle()
  }

  /** La stessa cosa dentro la navigazione adattiva (la tab bar che lo strumento sostituisce con la sua capsula). */
  private fun showAdaptive() {
    val items = listOf(
      FluidTabItem("cerca", "Cerca", FluidIcons.Search),
      FluidTabItem("recenti", "Recenti", FluidIcons.History),
    )
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.width(400.dp).fillMaxHeight()) {
          FluidAdaptiveNavigation(items, selected, { selected = it.route }) {
            FluidTabPages(selected = selected) { tab -> TabHost(tab, null) }
          }
        }
      }
    }
    settle()
  }

  private fun openEditorAndWrite() {
    write { navs.getValue("cerca").navigate("visore") }
    compose.onNodeWithContentDescription("Modifica").performClick()
    settle()
    compose.onNodeWithText("Editor: ").assertIsDisplayed()
    write { draft!!.value = "scritto" }
    compose.onNodeWithText("Editor: scritto").assertIsDisplayed()
    assertEquals(1, mounted)
  }

  private fun noNotice(why: String) = assertEquals(why, emptyList<Pair<String, FluidViewerToolCloseReason>>(), dismissed)

  private fun awayAndBack() {
    write { selected = "recenti" }
    compose.onNodeWithText("Radice recenti").assertIsDisplayed()
    assertEquals("con la scheda nascosta l'editor resta composto", 0, unmounted)
    write { selected = "cerca" }
  }

  private fun editorKept() {
    compose.onNodeWithText("Editor: scritto").assertIsDisplayed()
    assertEquals("l'editor non si è mai staccato", 0, unmounted)
    assertEquals("ed è entrato una volta sola", 1, mounted)
    assertEquals("modifica", states.getValue("cerca").selected)
    noNotice("cambiare scheda non avvisa")
    assertEquals("e non chiede il veto", emptyList<FluidViewerToolCloseReason>(), requests)
  }

  @Test fun `E-134 toolState nella pagina - cambiare scheda e tornare lascia l'editor composto col suo testo`() {
    show()
    openEditorAndWrite()
    awayAndBack()
    editorKept()
    // E l'Indietro, dopo, chiede ancora il veto allo strumento (che resta aperto).
    compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
    settle()
    assertEquals(listOf(FluidViewerToolCloseReason.Back), requests)
    compose.onNodeWithText("Editor: scritto").assertIsDisplayed()
    assertEquals("visore", compose.runOnIdle { navs.getValue("cerca").currentBackStackEntry?.destination?.route })
  }

  @Test fun `E-134 toolState fuori dalle schede - lo stesso, e piu' giri`() {
    show(sharedState = true)
    openEditorAndWrite()
    repeat(3) { awayAndBack() }
    editorKept()
  }

  @Test fun `E-134 nella navigazione adattiva - la scheda nascosta non prende la barra, al ritorno la capsula torna`() {
    showAdaptive()
    openEditorAndWrite()
    compose.onNodeWithContentDescription("Fine").assertIsDisplayed()
    write { selected = "recenti" }
    compose.onNodeWithText("Radice recenti").assertIsDisplayed()
    // La capsula dello strumento è della scheda nascosta: la barra delle schede resta quella di Recenti.
    compose.onNodeWithContentDescription("Fine").assertDoesNotExist()
    compose.onNodeWithText("Recenti").assertIsDisplayed()
    assertEquals(0, unmounted)
    write { selected = "cerca" }
    compose.onNodeWithContentDescription("Fine").assertIsDisplayed()
    editorKept()
  }

  @Test fun `E-134 la scheda nascosta col suo visore non fa scadere la selezione del visore davanti`() {
    show(sharedState = true)
    // Recenti ha un visore suo sullo stesso stato, poi resta nascosta e composta.
    write { selected = "recenti" }
    write { navs.getValue("recenti").navigate("visore") }
    write { selected = "cerca" }
    openEditorAndWrite()
    repeat(5) { settle() }
    noNotice("il visore della scheda nascosta non decide niente")
    compose.onNodeWithText("Editor: scritto").assertIsDisplayed()
    assertEquals(0, unmounted)
    assertEquals("modifica", states.getValue("cerca").selected)
  }
}

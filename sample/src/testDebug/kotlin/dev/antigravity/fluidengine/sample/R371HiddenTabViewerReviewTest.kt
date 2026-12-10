package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.navigation.NavHostController
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerToolCloseReason
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerToolState
import dev.antigravity.fluidengine.ui.fluid.viewer.rememberFluidViewerToolState
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R37.1 · revisione di `369aa584` · I casi del revisore sul visore di una scheda nascosta di `FluidTabPages`.
 *
 * - **P1, P2 (E-134):** mentre la scheda è nascosta il visore non decide niente (la lista che si svuota, lo strumento non
 *   più offerto); al ritorno i casi forzati partono, una volta, con l'avviso `Forced`.
 * - **P4 (E-134/E-135):** il `BackHandler` dell'editor nello strumento di una scheda nascosta (composto, col ciclo di vita a
 *   `CREATED`) non prende l'Indietro della scheda davanti.
 * - **P5, P5b (E-135, la regressione trovata dal revisore):** il visore e lo strumento aperti **mentre la scheda è
 *   nascosta** (un collegamento, un risultato aperto da un'altra scheda). Il `BackHandler` dell'editor entra nella fila in
 *   composizione; il gestore del visore in `369aa584` ci entrava solo al primo `START`, cioè al ritorno, e finiva sopra
 *   l'editor: Indietro chiudeva lo strumento senza la domanda dell'editor. Rosse su `369aa584`, verdi dalla correzione (il
 *   gestore del visore entra nella fila quando è composto, come quelli di androidx 1.13). Su `c88891c6` erano verdi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-mdpi")
class R371HiddenTabViewerReviewTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var selected by mutableStateOf("cerca")
  private val navs = mutableMapOf<String, NavHostController>()
  private var tools: FluidViewerToolState? = null
  private val dismissed = mutableListOf<Pair<String, FluidViewerToolCloseReason>>()
  private val requests = mutableListOf<FluidViewerToolCloseReason>()
  private var count by mutableIntStateOf(2)
  private var offerEdit by mutableStateOf(true)
  private var bodyBacks = 0
  private var androidxBodyBacks = 0
  private var pageBacks = 0

  private fun frame() {
    compose.mainClock.advanceTimeBy(16)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) { frame() }
    compose.waitForIdle()
  }

  private fun write(block: () -> Unit) = compose.runOnIdle {
    block()
    Snapshot.sendApplyNotifications()
  }

  private fun back() {
    compose.runOnUiThread {
      compose.activity.onBackPressedDispatcher.onBackPressed()
      Snapshot.sendApplyNotifications()
    }
    advance(800)
  }

  private fun route(tab: String) = compose.runOnIdle { navs.getValue(tab).currentBackStackEntry?.destination?.route }

  @Composable
  private fun TabHost(tab: String) {
    val controller = rememberFluidNavController()
    SideEffect { navs[tab] = controller }
    FluidNavHost(controller, "radice") {
      composable("radice") { Text("Radice $tab") }
      composable("visore") {
        val state = rememberFluidViewerToolState(onToolDismissed = { id, r -> dismissed += id to r })
        SideEffect { tools = state }
        FluidFileViewer(
          count,
          content = { FluidViewerContent.Image {} },
          tools = {
            if (offerEdit) tool("modifica", FluidIcons.Info, "Modifica", onCloseRequest = { _, reason ->
              requests += reason
              false
            }) { Text("Editor aperto") }
            tool("testo", FluidIcons.Search, "Testo") {
              FluidBackHandler(enabled = true) { bodyBacks++ }
              Text("Editor di testo")
            }
            tool("androidx", FluidIcons.Search, "AndroidX") {
              BackHandler(enabled = true) { androidxBodyBacks++ }
              Text("Editor androidx")
            }
          },
          toolState = state,
        )
      }
      composable("pagina") {
        FluidBackHandler(enabled = true) { pageBacks++ }
        Text("Pagina $tab")
      }
      composable("semplice") { Text("Semplice $tab") }
    }
  }

  private fun show(initial: String = "cerca") {
    selected = initial
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        FluidTabPages(selected = selected) { tab -> TabHost(tab) }
      }
    }
    advance(400)
  }

  private fun openTool(id: String) {
    write { navs.getValue("cerca").navigate("visore") }
    advance(800)
    write { tools!!.select(id) }
    advance(400)
  }

  // --- E-134: le decisioni riprendono al ritorno ---

  @Test fun `P1 la lista vuota con la scheda nascosta - niente mentre nascosta, Forced al ritorno una volta`() {
    show()
    openTool("modifica")
    write { selected = "recenti" }
    advance(800)
    write { count = 0 }
    advance(800)
    assertEquals("nascosta non decide", emptyList<Any>(), dismissed)
    assertEquals("modifica", tools!!.selected)
    write { selected = "cerca" }
    advance(800)
    assertEquals(listOf("modifica" to FluidViewerToolCloseReason.Forced), dismissed)
    assertEquals(null, tools!!.selected)
  }

  @Test fun `P2 lo strumento non piu' offerto con la scheda nascosta - Forced al ritorno una volta`() {
    show()
    openTool("modifica")
    write { selected = "recenti" }
    advance(800)
    write { offerEdit = false }
    advance(800)
    assertEquals(emptyList<Any>(), dismissed)
    write { selected = "cerca" }
    advance(800)
    assertEquals(listOf("modifica" to FluidViewerToolCloseReason.Forced), dismissed)
  }

  // --- E-134/E-135: il BackHandler dell'editor nella scheda nascosta non ruba Indietro ---

  @Test fun `P4 l'editor col BackHandler nella scheda nascosta - Indietro in Recenti chiude la pagina di Recenti`() {
    show()
    openTool("testo")
    write { selected = "recenti" }
    advance(800)
    write { navs.getValue("recenti").navigate("semplice") }
    advance(800)
    back()
    assertEquals("l'editor nascosto non riceve niente", 0, bodyBacks)
    assertEquals("radice", route("recenti"))
    assertEquals("testo", tools!!.selected)
  }

  // --- E-135: visore composto per la prima volta da nascosto (deep link nella scheda nascosta) ---

  @Test fun `P5 visore e strumento aperti con la scheda nascosta, poi mostrata - Indietro all'editor (FluidBackHandler)`() {
    show()
    write { selected = "recenti" }
    advance(800)
    write { navs.getValue("cerca").navigate("visore") }
    advance(800)
    write { tools!!.select("testo") }
    advance(400)
    write { selected = "cerca" }
    advance(800)
    back()
    assertEquals("risponde l'editor dell'app", 1, bodyBacks)
    assertEquals("testo", tools!!.selected)
  }

  @Test fun `P5b come P5 col BackHandler di androidx`() {
    show()
    write { selected = "recenti" }
    advance(800)
    write { navs.getValue("cerca").navigate("visore") }
    advance(800)
    write { tools!!.select("androidx") }
    advance(400)
    write { selected = "cerca" }
    advance(800)
    back()
    assertEquals(1, androidxBodyBacks)
    assertEquals("androidx", tools!!.selected)
  }



}

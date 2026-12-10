package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.State
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabRole
import dev.antigravity.fluidengine.ui.fluid.FluidTabSearchActivation
import dev.antigravity.fluidengine.ui.fluid.icons.History
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Info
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
import dev.antigravity.fluidengine.ui.theme.LocalFluidRouteFront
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
 * R37.1 · E-135 (Pampa Archive, dall'adozione della R37): **dopo il ritorno su una scheda, e dal primo fotogramma,
 * l'Indietro è dei gestori della pagina, nel loro ordine, poi dell'host, poi della chrome.**
 *
 * Il caso di Pampa Archive: un `.txt` in «Modifica» con modifiche → Recenti → Cerca e **subito** Indietro. Qui l'orologio è
 * fermo e Indietro arriva nei primi fotogrammi dopo il ritorno su Cerca (`FluidTabPages` + `FluidNavHost` +
 * `FluidFileViewer`), anche col gesto predittivo, e nel guscio di Pampa Archive (la navigazione adattiva con la ricerca, sul
 * telefono e sul tablet, l'Indietro dell'editor in testa al corpo dello strumento).
 *
 * Cosa si è visto sulla R37 (`c88891c6`): l'host e i gestori della pagina si accendono **nello stesso fotogramma** (il
 * ciclo di vita della scheda arriva a `STARTED` insieme al «davanti»; i casi «al primo, secondo, terzo fotogramma» erano già
 * verdi e restano come guardia). Cadevano invece:
 * - il «torna alla scheda di prima» della chrome, nato nel fotogramma del ritorno con la pagina dell'host non ancora
 *   contata (casi «col campo sempre»): Indietro cambiava scheda invece di chiudere la pagina;
 * - `FluidSelectionBackEffect` (l'Indietro del visore che chiude lo strumento), che a ogni `START` rientrava in cima:
 *   dopo una pagina sopra e via, o l'app in sottofondo, passava davanti al `BackHandler` dell'editor e lo strumento si
 *   chiudeva senza domanda. Con E-134 (lo strumento resta composto nella scheda nascosta) lo stesso dopo ogni cambio di
 *   scheda: i casi «il BackHandler in testa allo strumento» del guscio e «a riposo» cadono con la sola E-134.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-mdpi")
class R371E135TabBackFirstFramesTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private var selected by mutableStateOf("cerca")
  private val navs = mutableMapOf<String, NavHostController>()
  private var tools: FluidViewerToolState? = null
  private val requests = mutableListOf<FluidViewerToolCloseReason>()
  private var pageBacks = 0
  private var bodyBacks = 0
  private val fronts = mutableMapOf<String, State<Boolean>>()
  private var query by mutableStateOf("")
  /** Come Pampa Archive: sopra una pagina aperta in Cerca il guscio toglie il campo della ricerca. */
  private var keepField = false

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) { frame() }
    compose.waitForIdle()
  }

  /** Un fotogramma, e solo quello. */
  private fun frame() {
    compose.mainClock.advanceTimeBy(16)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun write(block: () -> Unit) = compose.runOnIdle {
    block()
    Snapshot.sendApplyNotifications()
  }

  /** Chi riceve Indietro quando nessuno lo vuole: l'attività. */
  private fun installActivityBack(): IntArray {
    val received = intArrayOf(0)
    compose.runOnUiThread {
      compose.activity.onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
          received[0]++
        }
      })
    }
    return received
  }

  @Composable
  private fun TabHost(tab: String) {
    val controller = rememberFluidNavController()
    val front = LocalFluidRouteFront.current
    SideEffect {
      navs[tab] = controller
      fronts[tab] = front
    }
    FluidNavHost(controller, "radice") {
      composable("radice") { Text("Radice $tab") }
      composable("visore") {
        val state = rememberFluidViewerToolState()
        SideEffect { tools = state }
        FluidFileViewer(
          2,
          content = { FluidViewerContent.Image {} },
          tools = {
            tool("modifica", FluidIcons.Info, "Modifica", onCloseRequest = { _, reason ->
              requests += reason
              false
            }) { Text("Editor aperto") }
            // L'editor di testo di Pampa Archive: il suo Indietro sta in testa al corpo dello strumento.
            tool("testo", FluidIcons.Search, "Testo") {
              FluidBackHandler(enabled = true) { bodyBacks++ }
              Text("Editor di testo")
            }
          },
          info = { Text("Dettagli del file") },
          toolState = state,
        )
      }
      composable("semplice") { Text("Semplice $tab") }
      composable("pagina") {
        // Il `BackHandler` di un'app (un editor tutto suo): acceso finché ci sono modifiche.
        FluidBackHandler(enabled = true) { pageBacks++ }
        Text("Pagina $tab")
      }
    }
  }

  private fun show() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        FluidTabPages(selected = selected) { tab -> TabHost(tab) }
      }
    }
    advance(400)
  }

  private fun select(tab: String) {
    write { selected = tab }
    advance(400)
  }

  private fun route(tab: String): String? = compose.runOnIdle { navs.getValue(tab).currentBackStackEntry?.destination?.route }

  /** Il ritorno su Cerca, e Indietro dopo [frames] fotogrammi a orologio fermo. */
  private fun backAfterReturn(frames: Int, predictive: Boolean = false) {
    select("recenti")
    write { selected = "cerca" }
    repeat(frames) { frame() }
    val dispatcher = compose.activity.onBackPressedDispatcher
    compose.runOnUiThread {
      if (predictive) {
        dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 300f, 0f, BackEventCompat.EDGE_LEFT))
        dispatcher.dispatchOnBackProgressed(BackEventCompat(120f, 300f, .6f, BackEventCompat.EDGE_LEFT))
      }
      dispatcher.onBackPressed()
      Snapshot.sendApplyNotifications()
    }
    advance(800)
  }

  private fun openTool() {
    write { navs.getValue("cerca").navigate("visore") }
    advance(800)
    write { tools!!.select("modifica") }
    advance(400)
    compose.onNodeWithText("Editor aperto").assertExists()
  }

  private fun assertVetoAsked() {
    assertEquals("Indietro chiede allo strumento («Eliminare le modifiche?»), una volta", listOf(FluidViewerToolCloseReason.Back), requests)
    assertEquals("la pagina del visore resta", "visore", route("cerca"))
    assertEquals("modifica", tools!!.selected)
  }

  @Test fun `E-135 lo strumento aperto - Indietro al primo fotogramma del ritorno chiede il veto`() {
    show()
    openTool()
    backAfterReturn(frames = 1)
    assertVetoAsked()
  }

  @Test fun `E-135 lo strumento aperto - Indietro al secondo fotogramma del ritorno chiede il veto`() {
    show()
    openTool()
    backAfterReturn(frames = 2)
    assertVetoAsked()
  }

  @Test fun `E-135 lo strumento aperto - Indietro al terzo fotogramma del ritorno chiede il veto`() {
    show()
    openTool()
    backAfterReturn(frames = 3)
    assertVetoAsked()
  }

  @Test fun `E-135 lo strumento aperto - il gesto predittivo al primo fotogramma chiede il veto una volta`() {
    show()
    openTool()
    backAfterReturn(frames = 1, predictive = true)
    assertVetoAsked()
  }

  @Test fun `E-135 il pannello info aperto - Indietro al primo fotogramma del ritorno chiude il pannello, non la pagina`() {
    show()
    write { navs.getValue("cerca").navigate("visore") }
    advance(800)
    compose.onNodeWithContentDescription("Informazioni").performClick()
    advance(800)
    compose.onNodeWithText("Dettagli del file").assertExists()
    backAfterReturn(frames = 1)
    assertEquals("la pagina del visore resta", "visore", route("cerca"))
    compose.onNodeWithText("Dettagli del file").assertDoesNotExist()
  }

  @Test fun `E-135 il BackHandler di una pagina - Indietro al primo fotogramma del ritorno e' suo`() {
    show()
    write { navs.getValue("cerca").navigate("pagina") }
    advance(800)
    backAfterReturn(frames = 1)
    assertEquals("il gestore della pagina risponde, una volta", 1, pageBacks)
    assertEquals("la pagina resta", "pagina", route("cerca"))
  }

  @Test fun `E-135 senza gestori nella pagina Indietro al primo fotogramma chiude la pagina, una volta`() {
    val activity = installActivityBack()
    show()
    write { navs.getValue("cerca").navigate("visore") }
    advance(800)
    backAfterReturn(frames = 1)
    assertEquals("l'host toglie la pagina", "radice", route("cerca"))
    assertEquals("e l'attività non riceve niente", 0, activity[0])
  }

  // --- Il guscio come quello di Pampa Archive: la navigazione adattiva con la ricerca, e il tocco sulla scheda ---------

  private fun showAdaptive(width: Dp) {
    compose.mainClock.autoAdvance = false
    val items = listOf(
      FluidTabItem("recenti", "Recenti", FluidIcons.History),
      FluidTabItem("cerca", "Cerca", FluidIcons.Search, role = FluidTabRole.Search),
    )
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.width(width).fillMaxHeight()) {
          val atHome = cercaRoute != "visore"
          val field: (@Composable (Modifier) -> Unit)? =
            if (atHome || keepField) ({ m -> FluidSearchField(query, { query = it }, m, autoFocus = false) }) else null
          FluidAdaptiveNavigation(
            items, selected, { selected = it.route },
            searchActivation = if (field != null) FluidTabSearchActivation.SearchTabSelection else FluidTabSearchActivation.Automatic,
            searchBarContent = field,
          ) {
            FluidTabPages(selected = selected) { tab -> TabHost(tab) }
          }
        }
      }
    }
    advance(600)
  }

  private var cercaRoute by mutableStateOf<String?>("radice")

  private fun navigateCerca(route: String) {
    write {
      navs.getValue("cerca").navigate(route)
      cercaRoute = route
    }
    advance(800)
  }

  /**
   * Come `backRightAfterReturning` di Pampa Archive: si sceglie Recenti, poi di nuovo Cerca, si aspetta un fotogramma alla
   * volta che Cerca sia davanti e si manda Indietro subito. Sul telefono il visore prende il posto della tab bar: la scelta
   * arriva dallo stato, come la consegna della tab bar dopo la bolla.
   */
  private fun tapAwayAndBackThenBack() {
    write { selected = "recenti" }
    advance(800)
    write { selected = "cerca" }
    var frames = 0
    while (fronts["cerca"]?.value != true) {
      check(frames++ < 60) { "Cerca non è tornata davanti" }
      Snapshot.sendApplyNotifications()
      frame()
    }
    compose.runOnUiThread {
      compose.activity.onBackPressedDispatcher.onBackPressed()
      Snapshot.sendApplyNotifications()
    }
    advance(800)
  }

  private fun shellTool(width: Dp, id: String) {
    showAdaptive(width)
    write { selected = "cerca" }
    advance(800)
    navigateCerca("visore")
    write { tools!!.select(id) }
    advance(400)
    tapAwayAndBackThenBack()
    assertEquals("si resta in Cerca", "cerca", selected)
    assertEquals("la pagina del visore resta", "visore", route("cerca"))
    assertEquals(id, tools!!.selected)
  }

  @Test fun `E-135 guscio telefono - lo strumento col veto chiede appena tornati`() {
    shellTool(400.dp, "modifica")
    assertEquals(listOf(FluidViewerToolCloseReason.Back), requests)
  }

  @Test @Config(sdk = [35], qualifiers = "it-w800dp-h1280dp-mdpi")
  fun `E-135 guscio tablet - lo strumento col veto chiede appena tornati`() {
    shellTool(800.dp, "modifica")
    assertEquals(listOf(FluidViewerToolCloseReason.Back), requests)
  }

  @Test fun `E-135 guscio telefono - il BackHandler in testa allo strumento risponde appena tornati`() {
    shellTool(400.dp, "testo")
    assertEquals(1, bodyBacks)
  }

  @Test @Config(sdk = [35], qualifiers = "it-w800dp-h1280dp-mdpi")
  fun `E-135 guscio tablet - il BackHandler in testa allo strumento risponde appena tornati`() {
    shellTool(800.dp, "testo")
    assertEquals(1, bodyBacks)
  }

  @Test fun `E-135 guscio telefono col campo sempre - lo strumento prima del torna alla scheda di prima`() {
    keepField = true
    shellTool(400.dp, "modifica")
    assertEquals(listOf(FluidViewerToolCloseReason.Back), requests)
  }

  private fun shellInfo(width: Dp) {
    showAdaptive(width)
    write { selected = "cerca" }
    advance(800)
    navigateCerca("visore")
    compose.onNodeWithContentDescription("Informazioni").performClick()
    advance(800)
    compose.onNodeWithText("Dettagli del file").assertExists()
    tapAwayAndBackThenBack()
    assertEquals("si resta in Cerca", "cerca", selected)
    assertEquals("la pagina del visore resta", "visore", route("cerca"))
    compose.onNodeWithText("Dettagli del file").assertDoesNotExist()
  }

  @Test fun `E-135 guscio telefono - il pannello info si chiude appena tornati`() = shellInfo(400.dp)

  @Test @Config(sdk = [35], qualifiers = "it-w800dp-h1280dp-mdpi")
  fun `E-135 guscio tablet - il pannello info si chiude appena tornati`() = shellInfo(800.dp)

  @Test fun `E-135 guscio telefono col campo sempre - una pagina senza gestori si chiude appena tornati, la scheda resta`() {
    keepField = true
    showAdaptive(400.dp)
    navigateCerca("semplice")
    tapAwayAndBackThenBack()
    assertEquals("si resta in Cerca", "cerca", selected)
    assertEquals("l'host toglie la pagina", "radice", route("cerca"))
  }

  @Test @Config(sdk = [35], qualifiers = "it-w800dp-h1280dp-mdpi")
  fun `E-135 guscio tablet col campo sempre - una pagina senza gestori si chiude appena tornati, la scheda resta`() {
    keepField = true
    showAdaptive(800.dp)
    navigateCerca("semplice")
    tapAwayAndBackThenBack()
    assertEquals("si resta in Cerca", "cerca", selected)
    assertEquals("l'host toglie la pagina", "radice", route("cerca"))
  }

  @Test fun `E-135 il visore coperto e scoperto - il BackHandler in testa allo strumento resta prima del visore`() {
    show()
    write { navs.getValue("cerca").navigate("visore") }
    advance(800)
    write { tools!!.select("testo") }
    advance(400)
    write { navs.getValue("cerca").navigate("semplice") }
    advance(800)
    write { navs.getValue("cerca").popBackStack() }
    advance(800)
    compose.runOnUiThread {
      compose.activity.onBackPressedDispatcher.onBackPressed()
      Snapshot.sendApplyNotifications()
    }
    advance(800)
    assertEquals("risponde l'editor dell'app («Salvare le modifiche?»)", 1, bodyBacks)
    assertEquals("testo", tools!!.selected)
    assertEquals("visore", route("cerca"))
  }

  @Test fun `E-135 l'app in sottofondo e ritorno - il BackHandler in testa allo strumento resta prima del visore`() {
    show()
    write { navs.getValue("cerca").navigate("visore") }
    advance(800)
    write { tools!!.select("testo") }
    advance(400)
    compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
    advance(100)
    compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
    advance(400)
    compose.runOnUiThread {
      compose.activity.onBackPressedDispatcher.onBackPressed()
      Snapshot.sendApplyNotifications()
    }
    advance(800)
    assertEquals("risponde l'editor dell'app", 1, bodyBacks)
    assertEquals("testo", tools!!.selected)
  }

  @Test fun `E-135 cambio di scheda e ritorno, a riposo - il BackHandler in testa allo strumento resta prima del visore`() {
    show()
    write { navs.getValue("cerca").navigate("visore") }
    advance(800)
    write { tools!!.select("testo") }
    advance(400)
    select("recenti")
    select("cerca")
    compose.runOnUiThread {
      compose.activity.onBackPressedDispatcher.onBackPressed()
      Snapshot.sendApplyNotifications()
    }
    advance(800)
    assertEquals("risponde l'editor dell'app", 1, bodyBacks)
    assertEquals("testo", tools!!.selected)
  }
}

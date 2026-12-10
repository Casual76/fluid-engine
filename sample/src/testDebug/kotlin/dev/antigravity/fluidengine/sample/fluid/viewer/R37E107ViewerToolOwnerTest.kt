package dev.antigravity.fluidengine.sample.fluid.viewer

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerToolCloseReason
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerToolState
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerToolsScope
import dev.antigravity.fluidengine.ui.fluid.viewer.rememberFluidViewerToolState
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Revisione della R37, terzo giro · E-107 · **La regola dello strumento in mano all'app.**
 *
 * 1. L'avviso e lo stato coincidono: se parte `Forced` la selezione è vuota (anche quella salvata); se la selezione resta,
 *    al ritorno del **suo** visore lo strumento si riapre e nessun avviso è partito.
 * 2. `Forced` parte col visore **in composizione** (lista vuota, file sparito, strumento non più offerto, attività che
 *    finisce davvero).
 * 3. Il visore che esce dalla composizione (coperto, pagina tolta, scheda cambiata con `saveState`) non avvisa e la
 *    selezione resta: se il suo visore torna (stessa pagina, anche dopo `restoreState` o una rotazione) lo strumento si
 *    riapre come nella R36.
 * 4. Mai uno strumento nel visore sbagliato: la selezione ricorda il suo visore; un visore **diverso** che compone con lo
 *    stesso stato la trova scaduta, la svuota e manda un `Forced` in ritardo, una volta, prima di mostrare qualcosa.
 *
 * I casi A–D sono le sonde del revisore del secondo giro (su `0284d62d`: un `Forced` doppio o dopo un `close()`, nessun
 * avviso dopo una rotazione col visore dopo che riapriva il ritaglio, un avviso perso con un host annidato rifatto).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-mdpi")
class R37E107ViewerToolOwnerTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val dismissed = mutableListOf<Pair<String, FluidViewerToolCloseReason>>()
  private var tools: FluidViewerToolState? = null
  private lateinit var nav: NavHostController
  private var stack by mutableStateOf(listOf("lista"))
  private var outer by mutableStateOf(listOf("home", "P"))
  private var inner by mutableStateOf(listOf("x"))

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

  private val toolsOf: FluidViewerToolsScope.() -> Unit = {
    tool("crop", FluidIcons.Info, "Ritaglia", onCloseRequest = { _, _ -> false }) { Text("Editor aperto") }
  }

  @Composable
  private fun outerState(): FluidViewerToolState =
    rememberFluidViewerToolState(onToolDismissed = { id, reason -> dismissed += id to reason }).also { state ->
      SideEffect { tools = state }
    }

  @Composable
  private fun Viewer(state: FluidViewerToolState) {
    FluidFileViewer(2, content = { FluidViewerContent.Image {} }, tools = toolsOf, toolState = state)
  }

  private fun openTool() {
    compose.onNodeWithContentDescription("Ritaglia").performClick()
    settle()
    compose.onNodeWithText("Editor aperto").assertIsDisplayed()
  }

  private fun noNotice(why: String) = assertEquals(why, emptyList<Pair<String, FluidViewerToolCloseReason>>(), dismissed)

  private fun forcedOnce() = assertEquals(listOf("crop" to FluidViewerToolCloseReason.Forced), dismissed)

  // --- A e B: il toolState nella pagina del visore -----------------------------------------------------------------

  private fun showInPage() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        FluidPageHost(stack = stack, onBack = { stack = stack.dropLast(1) }) { page ->
          if (page == "visore") Viewer(outerState()) else Text("Pagina $page")
        }
      }
    }
    settle()
    write { stack = listOf("lista", "visore") }
    openTool()
    write { stack = listOf("lista", "visore", "a", "b") }
    compose.onNodeWithText("Editor aperto").assertDoesNotExist()
    noNotice("coperto non avvisa")
    write { stack = listOf("lista", "visore") }
    compose.onNodeWithText("Editor aperto").assertIsDisplayed()
    noNotice("il suo visore torna e lo strumento si riapre, senza avviso")
  }

  @Test fun `A - toolState nella pagina, la pagina torna da sotto e poi esce - nessun avviso`() {
    showInPage()
    write { stack = listOf("lista") }
    compose.onNodeWithText("Pagina lista").assertIsDisplayed()
    noNotice("la pagina tolta porta via il suo stato: nessun avviso")
  }

  @Test fun `B - toolState nella pagina, close() dall'app e poi la pagina esce - nessun avviso`() {
    showInPage()
    compose.runOnIdle { tools!!.close() }
    settle()
    compose.onNodeWithText("Editor aperto").assertDoesNotExist()
    write { stack = listOf("lista") }
    noNotice("close() non avvisa, e la pagina tolta nemmeno")
  }

  // --- C: il toolState fuori, la rotazione ---------------------------------------------------------------------------

  @Composable
  private fun NavPages(state: FluidViewerToolState) {
    val controller = rememberFluidNavController()
    SideEffect { nav = controller }
    FluidNavHost(controller, "lista") {
      composable("lista") { Text("Lista") }
      composable("visore") { Viewer(state) }
      composable("a") { Text("Pagina A") }
      composable("b") { Text("Pagina B") }
    }
  }

  private val navContent: @Composable () -> Unit = {
    FluidTheme(settings = remember { EngineSettings() }) { NavPages(outerState()) }
  }

  /** Il visore nuovo sullo stesso file: la selezione vecchia è scaduta, si svuota prima di mostrare, e l'avviso arriva ora. */
  private fun newViewerDoesNotReopen() {
    write { nav.navigate("visore") }
    compose.onNodeWithContentDescription("Ritaglia").assertIsDisplayed()
    compose.onNodeWithText("Editor aperto").assertDoesNotExist()
    forcedOnce()
    assertNull(tools!!.selected)
  }

  @Test fun `C - toolState fuori, pila profonda, rotazione, Indietro alla lista - l'avviso al visore dopo, una volta`() {
    compose.setContent(navContent)
    settle()
    write { nav.navigate("visore") }
    openTool()
    write { nav.navigate("a") }
    write { nav.navigate("b") }
    compose.activityRule.scenario.recreate()
    compose.setContent(navContent)
    settle()
    assertEquals("la rotazione tiene la selezione", "crop", tools!!.selected)
    noNotice("la rotazione non avvisa")

    write { nav.popBackStack("lista", inclusive = false) }
    compose.onNodeWithText("Lista").assertIsDisplayed()
    noNotice("il visore tolto mentre era coperto non avvisa")
    assertEquals("la selezione resta, ma non si vede", "crop", tools!!.selected)

    newViewerDoesNotReopen()
  }

  @Test fun `pila profonda, Indietro alla lista, visore nuovo sullo stesso indice - niente riapertura, avviso in ritardo una volta`() {
    compose.setContent(navContent)
    settle()
    write { nav.navigate("visore") }
    openTool()
    write { nav.navigate("a") }
    write { nav.navigate("b") }
    write { nav.popBackStack("lista", inclusive = false) }
    noNotice("Indietro alla lista non avvisa")
    newViewerDoesNotReopen()
    // E una volta sola: il visore che resta e si ricompone non manda altro.
    write { nav.navigate("a") }
    write { nav.popBackStack() }
    assertEquals(1, dismissed.size)
  }

  @Test fun `l'attivita' che finisce con il visore coperto - nessun avviso`() {
    compose.setContent(navContent)
    settle()
    write { nav.navigate("visore") }
    openTool()
    write { nav.navigate("a") }
    write { nav.navigate("b") }
    compose.activityRule.scenario.moveToState(Lifecycle.State.DESTROYED)
    shadowOf(Looper.getMainLooper()).idle()
    noNotice("il visore non era in composizione")
  }

  @Test fun `l'attivita' che finisce con il visore davanti - Forced`() {
    compose.setContent(navContent)
    settle()
    write { nav.navigate("visore") }
    openTool()
    val state = tools!!
    compose.activityRule.scenario.moveToState(Lifecycle.State.DESTROYED)
    shadowOf(Looper.getMainLooper()).idle()
    forcedOnce()
    assertNull(state.selected)
  }

  // --- D: un host annidato rifatto -------------------------------------------------------------------------------

  @Test fun `D - host annidato rifatto, il visore tolto dalla pila interna - avviso al visore dopo, una volta`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val state = outerState()
        FluidPageHost(stack = outer, onBack = { outer = outer.dropLast(1) }) { o ->
          if (o == "P") {
            FluidPageHost(stack = inner, onBack = { inner = inner.dropLast(1) }) { i ->
              if (i == "V") Viewer(state) else Text("Interna $i")
            }
          } else {
            Text("Esterna $o")
          }
        }
      }
    }
    settle()
    write { inner = listOf("x", "V") }
    openTool()
    write { inner = listOf("x", "V", "y", "z") }
    write { outer = listOf("home", "P", "a", "b") }
    write { outer = listOf("home", "P") }
    compose.onNodeWithText("Interna z").assertIsDisplayed()
    noNotice("coperto, poi l'host interno rifatto: nessun avviso")

    write { inner = listOf("x") }
    compose.onNodeWithText("Interna x").assertIsDisplayed()
    noNotice("la pagina del visore tolta mentre era coperta: nessun avviso")
    assertEquals("crop", tools!!.selected)

    // «V» rimessa è una visita nuova (l'host interno rifatto toglie lo stato della pagina tolta: quarto giro): un visore
    // diverso, niente riapertura, avviso ora.
    write { inner = listOf("x", "V") }
    compose.onNodeWithContentDescription("Ritaglia").assertIsDisplayed()
    compose.onNodeWithText("Editor aperto").assertDoesNotExist()
    forcedOnce()
    write { outer = listOf("home") }
    assertEquals("una volta sola", 1, dismissed.size)
  }

  // --- Quarto giro: la stessa chiave rimessa dopo una rotazione, e un visore preparato in anticipo -------------------

  private var precompose by mutableStateOf<String?>(null)

  private val pageContent: @Composable () -> Unit = {
    FluidTheme(settings = remember { EngineSettings() }) {
      val state = outerState()
      FluidPageHost(stack = stack, onBack = { stack = stack.dropLast(1) }, precomposePage = precompose) { page ->
        if (page == "visore" || page == "altro") Viewer(state) else Text("Pagina $page")
      }
    }
  }

  @Test fun `c1 - FluidPageHost, rotazione, il visore tolto da coperto e la stessa chiave rimessa - avviso una volta, niente ritaglio`() {
    compose.setContent(pageContent)
    settle()
    write { stack = listOf("lista", "visore") }
    openTool()
    write { stack = listOf("lista", "visore", "a", "b") }
    compose.activityRule.scenario.recreate()
    compose.setContent(pageContent)
    settle()
    write { stack = listOf("lista") }
    noNotice("tolto mentre era coperto: nessun avviso")
    // La stessa chiave rimessa è una visita nuova: lo stato della visita vecchia non c'è più, il visore è un altro.
    write { stack = listOf("lista", "visore") }
    compose.onNodeWithContentDescription("Ritaglia").assertIsDisplayed()
    compose.onNodeWithText("Editor aperto").assertDoesNotExist()
    forcedOnce()
  }

  @Test fun `c8 - un altro visore preparato in anticipo non prende ne' fa scadere la selezione`() {
    compose.setContent(pageContent)
    settle()
    write { stack = listOf("lista", "visore") }
    openTool()
    write { stack = listOf("lista", "visore", "a") }
    write { precompose = "altro" }
    repeat(5) { settle() }
    noNotice("il visore preparato in anticipo non decide niente")
    assertEquals("crop", tools!!.selected)
    write { precompose = null }
    write { stack = listOf("lista", "visore") }
    compose.onNodeWithText("Editor aperto").assertIsDisplayed()
    noNotice("il primo visore torna col suo strumento")
  }

  @Test fun `c8 - il visore preparato, promosso, trova la selezione scaduta - avviso una volta, niente ritaglio`() {
    compose.setContent(pageContent)
    settle()
    write { stack = listOf("lista", "visore") }
    openTool()
    write { stack = listOf("lista", "visore", "a") }
    write { precompose = "altro" }
    repeat(5) { settle() }
    noNotice("preparato: niente")
    // Promosso: è un visore diverso in scena, decide adesso.
    write { stack = listOf("lista", "visore", "a", "altro") }
    compose.onNodeWithContentDescription("Ritaglia").assertIsDisplayed()
    compose.onNodeWithText("Editor aperto").assertDoesNotExist()
    forcedOnce()
  }

  // --- La ricetta delle schede (saveState e restoreState) -----------------------------------------------------------

  private fun switchTo(route: String) {
    write {
      nav.navigate(route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
      }
    }
  }

  private enum class Where { InEntry, Outside, R36 }

  private fun showTabs(where: Where) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val outside = outerState()
        val controller = rememberFluidNavController()
        SideEffect { nav = controller }
        FluidNavHost(controller, "radice") {
          composable("radice") { Text("Radice") }
          composable("a-lista") { Text("Lista A") }
          composable("a-visore") {
            when (where) {
              Where.InEntry -> Viewer(outerState())
              Where.Outside -> Viewer(outside)
              Where.R36 -> FluidFileViewer(2, content = { FluidViewerContent.Image {} }, tools = toolsOf)
            }
          }
          composable("b-home") { Text("Casa B") }
        }
      }
    }
    settle()
    switchTo("a-lista")
    write { nav.navigate("a-visore") }
    openTool()
    switchTo("b-home")
    compose.onNodeWithText("Casa B").assertIsDisplayed()
    noNotice("la scheda cambiata con saveState non avvisa")
    switchTo("a-lista")
    compose.onNodeWithText("Editor aperto").assertIsDisplayed()
    noNotice("il suo visore torna con restoreState: lo strumento si riapre, senza avviso")
  }

  @Test fun `ricetta delle schede, toolState nella voce - nessun avviso, al ritorno lo strumento e' aperto`() =
    showTabs(Where.InEntry)

  @Test fun `ricetta delle schede, toolState fuori - nessun avviso, al ritorno lo strumento e' aperto`() =
    showTabs(Where.Outside)

  @Test fun `ricetta delle schede, forma R36 - lo strumento torna aperto come nella R36`() = showTabs(Where.R36)
}

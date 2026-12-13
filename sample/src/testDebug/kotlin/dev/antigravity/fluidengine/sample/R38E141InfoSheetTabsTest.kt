package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationAction
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.History
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * R38 · E-141 di Pampa Archive (11/12, R37.1) · **Il foglio Informazioni di un visore a pagina intera e le schede tenute
 * vive.** Sul telefono da 411 dp: un file aperto in Sfoglia, il suo foglio Informazioni, una notifica che porta a
 * Trasferimenti. Il foglio restava registrato nell'host **dell'app** (quello globale, fuori dalle schede) e, con la scheda
 * di Sfoglia nascosta ma composta (`FluidTabPages`), continuava a intercettare i tocchi, a esporsi a TalkBack e a prendere
 * Indietro sopra Trasferimenti.
 *
 * Qui: l'host globale vero (`FluidGlassModalHost` alla radice, come le app), **senza** il rimedio di Archive
 * (`LocalFluidGlassModalHostState provides null` attorno al visore). Il ritorno è un tocco Compose vero sulla barra delle
 * schede, mai la selezione scritta dalla prova. Le prove di accettazione della sezione E delle aggiunte del 12/12:
 * 411 dp con altezza media ed estesa, notifica, tocco e Indietro nella scheda di destinazione, ritorno, il primo Indietro
 * che chiude Informazioni col file aperto, il ciclo ripetuto, la soglia 839/840 dp, l'ispettore a 1024 dp, il visore in un
 * foglio, un modale indipendente della scheda corrente, niente intercettazione durante l'animazione di uscita, tocchi e
 * semantiche.
 *
 * Rossa sulla base `cf4862a0` (riprodotta: vedi il rapporto del pacchetto), verde dalla correzione: il pannello sta in un
 * host del visore, dentro la sua pagina.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-mdpi")
class R38E141InfoSheetTabsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var selected by mutableStateOf("sfoglia")
  private val navs = mutableMapOf<String, NavHostController>()
  private lateinit var modal: FluidGlassModalHostState
  private lateinit var notices: FluidNotificationHostState
  private lateinit var scope: CoroutineScope
  private var started by mutableIntStateOf(0)
  private var sheetViewer by mutableStateOf(false)
  private var ownSheet by mutableStateOf(false)
  private var ownSheetTaps = 0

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

  private val info = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Informazioni")

  /**
   * Il pannello Informazioni è esposto a TalkBack: nell'albero **unito**, quello dei servizi di accessibilità. L'albero non
   * unito delle prove tiene anche i nodi che `clearAndSetSemantics` della scheda nascosta toglie (`includeReplacedSemantics`).
   */
  private fun infoExposed() = compose.onAllNodes(hasText("Dettagli del file", substring = true), useUnmergedTree = false)
    .fetchSemanticsNodes().isNotEmpty()

  /** Dove sta il pannello esposto: la catena dei genitori (riquadri, tag, descrizioni), per capire chi lo espone. */
  private fun exposedPath(): String = compose.onAllNodes(hasText("Dettagli del file", substring = true), useUnmergedTree = false).fetchSemanticsNodes()
    .joinToString(" ‖ ") { node ->
      generateSequence(node) { it.parent }.mapNotNull { n ->
        n.config.getOrNull(SemanticsProperties.PaneTitle)?.let { "[$it]" }
          ?: n.config.getOrNull(SemanticsProperties.TestTag)
          ?: n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
      }.joinToString(" < ")
    }

  /** La larghezza del pannello Informazioni in dp, o null se non c'è. */
  private fun infoWidthDp(): Float? {
    val node = compose.onAllNodes(info, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull() ?: return null
    return node.boundsInRoot.width / compose.activity.resources.displayMetrics.density
  }

  /** La cima del foglio Informazioni, in pixel della finestra, o null se non c'è. */
  private fun infoTop(): Float? = compose.onAllNodes(info, useUnmergedTree = true).fetchSemanticsNodes()
    .firstOrNull()?.boundsInRoot?.top

  @Composable
  private fun TabHost(tab: String) {
    val controller = rememberFluidNavController()
    SideEffect { navs[tab] = controller }
    FluidNavHost(controller, "radice") {
      composable("radice") {
        if (tab == "sfoglia") {
          Box(Modifier.fillMaxSize()) {
            Text("Radice sfoglia", Modifier.align(Alignment.Center))
            if (sheetViewer) FluidFileViewer(1, content = { FluidViewerContent.Image {} }, info = { Text("Dettagli del file") },
              onDismissRequest = { sheetViewer = false })
          }
        } else {
          // La scheda di destinazione: un tasto in basso, dove starebbe il foglio di Sfoglia, e una pagina sopra.
          Box(Modifier.fillMaxSize()) {
            Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 140.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
              FluidButton("Avvia il trasferimento", { started++ })
              FluidButton("Dettaglio", { navs.getValue(tab).navigate("dettaglio") })
              FluidButton("Foglio della scheda", { ownSheet = true })
            }
            FluidGlassSheet(visible = ownSheet, onDismissRequest = { ownSheet = false }, paneTitle = "Foglio di Trasferimenti") {
              FluidButton("Tocca nel foglio", { ownSheetTaps++ })
            }
          }
        }
      }
      composable("visore") {
        FluidFileViewer(1, content = { FluidViewerContent.Image {} }, info = { Text("Dettagli del file") })
      }
      composable("dettaglio") { Text("Dettaglio del trasferimento") }
    }
  }

  private fun show() {
    compose.mainClock.autoAdvance = false
    val items = listOf(
      FluidTabItem("sfoglia", "Sfoglia", FluidIcons.Search),
      FluidTabItem("trasferimenti", "Trasferimenti", FluidIcons.History),
    )
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        modal = rememberFluidGlassModalHostState()
        notices = rememberFluidNotificationHostState()
        scope = rememberCoroutineScope()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modal) {
          Box(Modifier.fillMaxSize()) {
            FluidAdaptiveNavigation(items, selected, { selected = it.route }) {
              FluidTabPages(selected = selected, step = { from, to -> if (from == to) 0 else if (to == "trasferimenti") 1 else -1 }) { tab ->
                TabHost(tab)
              }
            }
            // L'host globale vero, alla radice, come nelle app; e le notifiche di vetro.
            FluidGlassModalHost(modal, null)
            FluidNotificationHost(notices)
          }
        }
      }
    }
    advance(600)
  }

  /** Il file aperto in Sfoglia e il suo foglio Informazioni; [large] lo porta all'altezza estesa. */
  private fun openInfo(large: Boolean) {
    write { navs.getValue("sfoglia").navigate("visore") }
    advance(800)
    openInfoSheet(large)
  }

  /** Il foglio Informazioni del file già aperto. */
  private fun openInfoSheet(large: Boolean) {
    compose.onNodeWithContentDescription("Informazioni").performClick()
    advance(800)
    assertTrue("il foglio Informazioni è aperto", infoExposed())
    if (large) {
      val medium = infoTop()!!
      compose.onNode(info, useUnmergedTree = true).performTouchInput { swipeUp(startY = top + 40f, endY = top - 500f, durationMillis = 300) }
      advance(800)
      val now = infoTop()!!
      assertTrue("altezza estesa: la cima sale ($medium → $now)", now < medium - 100f)
    }
  }

  /** La notifica di un trasferimento, col suo «Vedi» che porta alla scheda Trasferimenti: toccato davvero. */
  private fun notificationToTransfers() {
    compose.runOnIdle {
      scope.launch {
        notices.show(FluidNotification(id = "trasferimento", title = "Copia finita", message = "documento-sintetico.pdf",
          inlineActions = listOf(FluidNotificationAction("Vedi") { selected = "trasferimenti" }), durationMillis = 60_000))
      }
    }
    advance(800)
    compose.onNode(hasText("Vedi") and hasClickAction()).performClick()
  }

  /** Il ritorno a Sfoglia: un tocco Compose vero sulla voce della barra. */
  private fun tapSfoglia() {
    compose.onNode(hasText("Sfoglia") and hasClickAction(), useUnmergedTree = false).performClick()
    advance(1_000)
    assertEquals("la barra ha portato a Sfoglia", "sfoglia", selected)
  }

  /** In Trasferimenti: niente del foglio di Sfoglia, i tocchi e Indietro sono della scheda. */
  private fun assertDestinationIsFree() {
    assertEquals("trasferimenti", selected)
    assertFalse("TalkBack non trova il foglio di Sfoglia: ${exposedPath()}", infoExposed())
    assertFalse("l'host dell'app non presenta niente per Sfoglia", modal.isPresenting)
    val before = started
    compose.onNodeWithText("Avvia il trasferimento").performClick()
    advance(200)
    assertEquals("il tocco arriva a Trasferimenti", before + 1, started)
    compose.onNodeWithText("Dettaglio").performClick()
    advance(800)
    assertEquals("dettaglio", route("trasferimenti"))
    back()
    assertEquals("Indietro chiude la pagina di Trasferimenti", "radice", route("trasferimenti"))
  }

  private fun cycle(large: Boolean) {
    val top = infoTop()
    notificationToTransfers()
    // L'animazione di uscita, fotogramma per fotogramma: mai il foglio di Sfoglia nell'host dell'app.
    repeat(20) {
      frame()
      assertFalse("fotogramma $it dell'uscita: l'host dell'app non presenta il foglio di Sfoglia", modal.isPresenting)
    }
    advance(800)
    assertDestinationIsFree()
    tapSfoglia()
    assertTrue("al ritorno Informazioni c'è ancora", infoExposed())
    val again = infoTop()
    assertTrue("alla stessa altezza ($top → $again, estesa: $large)", top != null && again != null && abs(top - again) < 2f)
    back()
    assertFalse("il primo Indietro chiude Informazioni", infoExposed())
    assertEquals("il file resta aperto", "visore", route("sfoglia"))
  }

  @Test fun `411 dp altezza media - notifica, Trasferimenti libera, ritorno con la barra, Indietro chiude Informazioni, due volte`() {
    show()
    openInfo(large = false)
    cycle(large = false)
    openInfoSheet(large = false)
    cycle(large = false)
  }

  @Test fun `411 dp altezza estesa - lo stesso ciclo, e il foglio torna esteso`() {
    show()
    openInfo(large = true)
    cycle(large = true)
    openInfoSheet(large = true)
    cycle(large = true)
  }

  @Test fun `un tocco durante l'animazione di uscita arriva a Trasferimenti`() {
    show()
    openInfo(large = false)
    notificationToTransfers()
    // Il passo laterale fra le schede è in corso: la pagina che arriva è sopra.
    repeat(6) { frame() }
    val before = started
    compose.onNodeWithText("Avvia il trasferimento").performClick()
    advance(800)
    assertEquals(before + 1, started)
  }

  @Test fun `un modale indipendente della scheda corrente funziona, e Informazioni resta a Sfoglia`() {
    show()
    openInfo(large = false)
    notificationToTransfers()
    advance(800)
    compose.onNodeWithText("Foglio della scheda").performClick()
    advance(800)
    assertTrue("il foglio di Trasferimenti è nell'host dell'app", modal.isPresenting)
    compose.onNodeWithText("Tocca nel foglio").performClick()
    advance(200)
    assertEquals(1, ownSheetTaps)
    assertFalse("e Informazioni non c'è", infoExposed())
    back()
    assertFalse("Indietro chiude il foglio di Trasferimenti", ownSheet)
    tapSfoglia()
    assertTrue(infoExposed())
  }

  @Test @Config(sdk = [35], qualifiers = "it-w839dp-h1000dp-mdpi")
  fun `839 dp - ancora il foglio, e il ciclo resta libero`() {
    show()
    openInfo(large = false)
    val width = infoWidthDp()
    assertTrue("sotto 840 dp il pannello è un foglio, non la colonna laterale ($width dp)", width != null && width > 480f)
    cycle(large = false)
  }

  @Test @Config(sdk = [35], qualifiers = "it-w840dp-h1000dp-mdpi")
  fun `840 dp - l'ispettore laterale nella pagina, e il ciclo resta libero`() {
    show()
    openInfo(large = false)
    val width = infoWidthDp()
    assertTrue("da 840 dp l'ispettore è la colonna laterale, non un foglio largo ($width dp)", width != null && width < 420f)
    notificationToTransfers()
    advance(800)
    assertDestinationIsFree()
    tapSfoglia()
    assertTrue(infoExposed())
    back()
    advance(1_500)
    assertFalse("il primo Indietro chiude l'ispettore (scheda $selected, rotta ${route("sfoglia")})", infoExposed())
    assertEquals("visore", route("sfoglia"))
  }

  @Test @Config(sdk = [35], qualifiers = "it-w1024dp-h768dp-mdpi")
  fun `1024 dp - l'ispettore, il ciclo e Indietro`() {
    show()
    openInfo(large = false)
    notificationToTransfers()
    advance(800)
    assertDestinationIsFree()
    tapSfoglia()
    assertTrue(infoExposed())
    back()
    advance(1_500)
    assertFalse("il primo Indietro chiude l'ispettore (scheda $selected, rotta ${route("sfoglia")})", infoExposed())
    assertEquals("visore", route("sfoglia"))
  }

  @Test fun `il visore presentato in un foglio - Informazioni dentro il foglio, Indietro chiude prima lei poi il foglio`() {
    show()
    write { sheetViewer = true }
    advance(1_000)
    compose.onNodeWithContentDescription("Informazioni").performClick()
    advance(800)
    assertTrue(infoExposed())
    back()
    assertFalse("il primo Indietro chiude Informazioni", infoExposed())
    assertTrue("il foglio del visore resta", sheetViewer)
    back()
    assertFalse("il secondo chiude il foglio", sheetViewer)
  }
}

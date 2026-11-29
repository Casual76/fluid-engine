@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.dynamic.TitlePanelScene
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.FluidTransitionSource
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidTransitionSource
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.IosShare
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassNamespace
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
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
 * M1 · I fogli sempre dal basso (scelta di Alessio del 28/11/2026): un foglio che sale dal basso entra ed esce dal basso,
 * **qualunque tasto lo apra**. Prima (F5B.3) un `FluidGlassSheet` con una sorgente nasceva dal tasto: il vetro cresceva
 * dalla capsula del gruppo in alto, e alla chiusura ci rientrava e ci restava parcheggiato, vuoto, per la coda della molla
 * (le diagnosi `foglio-dal-tasto`, `rientro-senza-icone` e la parte A di `ombre-pop`).
 *
 * Fotogramma per fotogramma (16 ms, orologio a mano), il riquadro del foglio (il nodo col suo titolo di pannello, che
 * conta la traslazione del suo strato): **in ogni fotogramma** è largo e alto quanto a riposo, al suo posto in
 * orizzontale, mai sopra il suo posto di riposo; salendo la cima scende sempre, scendendo sale sempre; il primo
 * fotogramma in cui si vede ha la cima nella metà bassa dello schermo. Con la sorgente nella prova, il tasto non è mai
 * nascosto (consumato).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xhdpi")
class M1SheetFromBottomTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var open by mutableStateOf(false)
  private var source: FluidTransitionSource? = null

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun frame() {
    compose.mainClock.advanceTimeBy(16)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
  }

  private fun advance(ms: Int) = repeat((ms + 15) / 16) { frame() }

  private fun pane(title: String): DpRect? = runCatching {
    compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title)).fetchSemanticsNodes()
      .firstOrNull() ?: return@runCatching null
    compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title)).getUnclippedBoundsInRoot()
  }.getOrNull()

  private fun screenHeight(): Float = compose.onRoot().getUnclippedBoundsInRoot().bottom.value

  /** Un fotogramma del movimento: il riquadro del foglio (dp, null se non c'è) e se la sorgente è nascosta. */
  private data class Step(val ms: Int, val pane: DpRect?, val hidden: Boolean)

  private fun record(title: String, frames: Int): List<Step> = (1..frames).map {
    frame()
    Step(it * 16, pane(title), source?.isHidden == true)
  }

  private fun DpRect.text() = "x ${left.value.r()}..${right.value.r()} y ${top.value.r()}..${bottom.value.r()}"

  private fun Float.r() = (this * 10f).toInt() / 10f

  /**
   * Il controllo comune, sui fotogrammi [steps] di un movimento ([opening] o chiusura), contro il foglio a riposo [rest].
   * Ritorna il numero di fotogrammi col foglio in scena.
   */
  private fun assertFromBottom(what: String, steps: List<Step>, rest: DpRect, opening: Boolean): Int {
    val screen = screenHeight()
    val shown = steps.filter { it.pane != null && it.pane.top.value < screen - 0.5f }
    val table = steps.joinToString("\n") { "  ${it.ms} ms: ${it.pane?.text() ?: "-"} nascosto=${it.hidden}" }
    println("M1 $what (riposo ${rest.text()}):\n$table")
    assertTrue("$what: il foglio non si è visto\n$table", shown.isNotEmpty())
    for (s in shown) {
      val p = s.pane!!
      assertTrue("$what, ${s.ms} ms: largo quanto a riposo (${p.text()} contro ${rest.text()})\n$table",
        kotlin.math.abs(p.width.value - rest.width.value) <= 0.6f)
      assertTrue("$what, ${s.ms} ms: alto quanto a riposo (${p.text()} contro ${rest.text()})\n$table",
        kotlin.math.abs(p.height.value - rest.height.value) <= 0.6f)
      assertTrue("$what, ${s.ms} ms: al suo posto in orizzontale (${p.text()})\n$table",
        kotlin.math.abs(p.left.value - rest.left.value) <= 0.6f)
      assertTrue("$what, ${s.ms} ms: mai sopra il suo posto (${p.text()})\n$table", p.top.value >= rest.top.value - 0.6f)
    }
    // Salendo la cima scende sempre; scendendo sale sempre (i contenitori non rimbalzano).
    shown.zipWithNext().forEach { (a, b) ->
      val moved = b.pane!!.top.value - a.pane!!.top.value
      assertTrue("$what, ${a.ms}→${b.ms} ms: la cima va nel verso del movimento ($moved dp)\n$table",
        if (opening) moved <= 0.6f else moved >= -0.6f)
    }
    if (opening) {
      val first = shown.first().pane!!
      assertTrue("$what: il primo fotogramma visibile spunta dal fondo (${first.text()}, schermo $screen)\n$table",
        first.top.value > screen / 2f)
    }
    assertFalse("$what: il tasto che lo apre non sparisce mai\n$table", steps.any { it.hidden })
    return shown.size
  }

  @Composable
  private fun SheetWithSource() {
    FluidTheme(settings = remember { EngineSettings() }) {
      val host = rememberFluidGlassModalHostState()
      val page = rememberGlassBackdrop()
      val namespace = rememberFluidGlassNamespace()
      val made = remember(namespace) { FluidTransitionSource("condividi", namespace) }
      source = made
      CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color.White)) {
            Column {
              Box(Modifier.fillMaxWidth().height(300.dp).background(Color(0xFF2F5D3A)))
              repeat(16) { BasicText("Una riga della pagina sotto il foglio") }
            }
          }
          FluidGlassIconButton(
            onClick = { open = true },
            size = 44.dp,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 24.dp, end = 12.dp)
              .fluidTransitionSource("condividi", namespace, CircleShape),
          ) { FluidIcon(FluidIcons.IosShare, contentDescription = "Condividi") }
          @Suppress("DEPRECATION")
          FluidGlassSheet(
            visible = open,
            onDismissRequest = { open = false },
            detents = setOf(FluidSheetDetent.Medium, FluidSheetDetent.Large),
            paneTitle = "Foglio",
            source = made,
          ) {
            BasicText("1 foto", Modifier.padding(16.dp))
            Spacer(Modifier.height(320.dp))
          }
          FluidGlassModalHost(state = host, backdrop = page)
        }
      }
    }
  }

  @Test fun `un foglio con la sorgente sale e scende dal basso, intero, e il tasto resta`() {
    compose.setContent { SheetWithSource() }
    advance(400)
    open = true
    Snapshot.sendApplyNotifications()
    val opening = record("Foglio", 50)
    val rest = requireNotNull(pane("Foglio")) { "il foglio non c'è a riposo" }
    assertFromBottom("apertura", opening, rest, opening = true)
    open = false
    Snapshot.sendApplyNotifications()
    val closing = record("Foglio", 50)
    assertFromBottom("chiusura", closing, rest, opening = false)
    assertTrue("chiuso, il foglio esce di scena", pane("Foglio") == null)
  }

  @Test fun `nella scena Zoom «Sposta» sale e scende dal basso e il gruppo non resta vuoto`() {
    compose.setContent { FluidTheme(settings = remember { EngineSettings() }) { ZoomDemo() } }
    advance(600)
    val button = compose.onNodeWithContentDescription("Sposta").getUnclippedBoundsInRoot()
    clickSposta()
    val opening = record("Sposta", 50)
    val rest = requireNotNull(pane("Sposta")) { "il foglio «Sposta» non c'è a riposo" }
    assertFromBottom("Zoom, apertura", opening, rest, opening = true)
    // Il tasto resta nella sua barra, in alto: il foglio non ci nasce e non ci si posa.
    assertTrue("il tasto è in alto: $button", button.bottom.value < 200f)
    // Chiusura con la scelta di una riga (come Alessio nel video, la riga «Posta in arrivo»).
    val row = compose.onAllNodesWithText(ZoomSheetFirstRow).fetchSemanticsNodes().first { SemanticsActions.OnClick in it.config }
    compose.runOnUiThread { row.config[SemanticsActions.OnClick].action?.invoke() }
    Snapshot.sendApplyNotifications()
    val closing = record("Sposta", 50)
    assertFromBottom("Zoom, chiusura", closing, rest, opening = false)
    assertTrue("chiuso, il foglio esce di scena", pane("Sposta") == null)
  }

  private fun clickSposta() {
    val node = compose.onAllNodes(SemanticsMatcher("Sposta") {
      it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Sposta") == true &&
        SemanticsActions.OnClick in it.config
    }).fetchSemanticsNodes().first()
    compose.runOnUiThread { node.config[SemanticsActions.OnClick].action?.invoke() }
    Snapshot.sendApplyNotifications()
  }

  @Test fun `sul telefono il pannello del titolo sale dal basso`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val modals = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          Box(Modifier.fillMaxSize()) {
            TitlePanelScene(onBack = {})
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    advance(900)
    val title = compose.onAllNodesWithText("Firenze").fetchSemanticsNodes().first { SemanticsActions.OnClick in it.config }
    compose.runOnUiThread { title.config[SemanticsActions.OnClick].action?.invoke() }
    Snapshot.sendApplyNotifications()
    val opening = record("Firenze", 50)
    val rest = requireNotNull(pane("Firenze")) { "il pannello del titolo non c'è a riposo" }
    assertFromBottom("pannello del titolo, apertura", opening, rest, opening = true)
    // A riposo è un foglio: largo quanto lo schermo meno il rientro, attaccato al fondo.
    val screen = screenHeight()
    assertTrue("a riposo il pannello è un foglio sul fondo: ${rest.text()}", rest.bottom.value > screen - 8f && rest.width.value > 380f)
  }
}

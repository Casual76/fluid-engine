package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassMenuButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · FY-83 · Il foglio con detent (largo al più 620 dp) sta centrato su tablet anche quando lo apre un menu.
 *
 * La segnalazione (collaudo Tab S9 di Fluidify): il foglio «Aggiungi a playlist» aperto da un menu è comparso ancorato in
 * basso a sinistra invece che centrato a `(larghezza finestra − larghezza) / 2`. Qui la stessa forma: un menu
 * (`FluidGlassMenuButton`, aperto con la pressione lunga) la cui voce apre un `FluidGlassSheet` con i detent Medio e
 * Grande. Si misurano finestra e pannello (il nodo col `paneTitle` del foglio):
 * - nei due orientamenti (1205 × 753 dp e 753 × 1205 dp);
 * - nel cambio di detent (Medio → Grande);
 * - nel passaggio della finestra da Media (753 dp) a Grande (1205 dp) col foglio aperto.
 * Il pannello deve essere largo 620 dp e stare a `(finestra − 620) / 2`, con lo scarto di un dp di arrotondamento.
 */
@Suppress("DEPRECATION") // FluidGlassMenuButton: il menu di sempre, quello che le app usano ancora.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w1205dp-h753dp-xhdpi")
class R39FY83SheetCenterTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val sheet = mutableStateOf(false)
  private val detent = mutableStateOf<FluidSheetDetent>(FluidSheetDetent.Medium)
  /** La larghezza della finestra dell'app: null, tutto lo schermo; un valore, la finestra più stretta (Media). */
  private val window = mutableStateOf<Dp?>(null)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun scene() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          val width = window.value
          Box(Modifier.fillMaxSize()) {
            Box((if (width == null) Modifier.fillMaxSize() else Modifier.width(width).fillMaxHeight()).testTag(Window)) {
              Box(Modifier.fillMaxSize().padding(top = 120.dp), contentAlignment = Alignment.TopCenter) {
                FluidGlassMenuButton(
                  actions = {
                    listOf(
                      FluidContextAction("Riproduci dopo") {},
                      FluidContextAction(Action) { sheet.value = true },
                    )
                  },
                  onClick = {},
                  text = "Altro",
                )
              }
              FluidGlassSheet(
                visible = sheet.value,
                onDismissRequest = { sheet.value = false },
                detents = setOf(FluidSheetDetent.Medium, FluidSheetDetent.Large),
                selectedDetent = detent.value,
                onSelectedDetentChange = { detent.value = it },
                paneTitle = Title,
              ) {
                listOf("Preferiti", "In macchina", "Per correre").forEach { BasicText(it, Modifier.padding(16.dp)) }
              }
              FluidGlassModalHost(host, backdrop = null)
            }
          }
        }
      }
    }
    compose.waitForIdle()
  }

  /** Il menu con la pressione lunga (l'azione che offre anche TalkBack), poi la sua voce che apre il foglio. */
  private fun openFromMenu() {
    val button = compose.onAllNodesWithText("Altro").fetchSemanticsNodes().first { SemanticsActions.OnLongClick in it.config }
    compose.runOnUiThread { button.config[SemanticsActions.OnLongClick].action?.invoke() }
    compose.waitForIdle()
    // La voce del menu (una sola ha l'azione: le copie che il vetro disegna non ce l'hanno).
    val row = compose.onAllNodesWithText(Action).fetchSemanticsNodes().first { SemanticsActions.OnClick in it.config }
    compose.runOnUiThread { row.config[SemanticsActions.OnClick].action?.invoke() }
    compose.waitForIdle()
    assertTrue("la voce del menu apre il foglio", sheet.value)
  }

  private fun pane(): DpRect =
    compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, Title), useUnmergedTree = true)
      .getUnclippedBoundsInRoot()

  private fun windowBounds(): DpRect = compose.onNodeWithTag(Window).getUnclippedBoundsInRoot()

  /** Le misure lette, per il messaggio e per il rapporto. */
  private fun measure(what: String): String {
    val w = windowBounds()
    val p = pane()
    val width = (p.right - p.left).value
    val expected = w.left.value + ((w.right - w.left).value - width) / 2f
    val line = "$what: finestra ${w.left.value}..${w.right.value} dp, pannello ${p.left.value}..${p.right.value} dp " +
      "(largo $width, atteso a sinistra $expected)"
    println("FY-83 · $line")
    assertTrue("$line: il pannello è largo 620 dp", abs(width - 620f) <= 1f)
    assertTrue("$line: il pannello è centrato", abs(p.left.value - expected) <= 1f)
    return line
  }

  private fun checkOrientation(name: String) {
    scene()
    openFromMenu()
    measure("$name, detent Medio")
    compose.runOnIdle { detent.value = FluidSheetDetent.Large }
    compose.waitForIdle()
    measure("$name, detent Grande")
    compose.runOnIdle { detent.value = FluidSheetDetent.Medium }
    compose.waitForIdle()
    measure("$name, di nuovo Medio")
  }

  @Test fun `orizzontale 1205 x 753 - il foglio aperto da un menu sta centrato a ogni detent`() = checkOrientation("orizzontale")

  @Config(qualifiers = "it-rIT-w753dp-h1205dp-xhdpi")
  @Test fun `verticale 753 x 1205 - il foglio aperto da un menu sta centrato a ogni detent`() = checkOrientation("verticale")

  /**
   * La cattura di Fluidify può essere di un fotogramma della salita, non del foglio fermo: qui l'apertura dal menu si guarda
   * fotogramma per fotogramma (orologio a mano). In ogni fotogramma in cui il pannello c'è, il suo centro orizzontale sta al
   * centro della finestra (la salita è una traslazione verticale; la scala del ritorno ha il perno al centro in basso).
   */
  @Test fun `orizzontale - durante la salita dal menu il pannello e' centrato in ogni fotogramma`() {
    scene()
    val button = compose.onAllNodesWithText("Altro").fetchSemanticsNodes().first { SemanticsActions.OnLongClick in it.config }
    compose.runOnUiThread { button.config[SemanticsActions.OnLongClick].action?.invoke() }
    compose.waitForIdle()
    val row = compose.onAllNodesWithText(Action).fetchSemanticsNodes().first { SemanticsActions.OnClick in it.config }
    compose.mainClock.autoAdvance = false
    compose.runOnUiThread { row.config[SemanticsActions.OnClick].action?.invoke() }
    val centre = (windowBounds().left.value + windowBounds().right.value) / 2f
    val frames = ArrayList<String>()
    repeat(60) { frame ->
      compose.mainClock.advanceTimeByFrame()
      val nodes = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, Title), useUnmergedTree = true)
        .fetchSemanticsNodes()
      if (nodes.isEmpty()) return@repeat
      val p = pane()
      val mid = (p.left.value + p.right.value) / 2f
      frames += "f$frame: ${p.left.value}..${p.right.value} (centro $mid)"
      assertTrue("fotogramma $frame: il centro del pannello ($mid) sta al centro della finestra ($centre)\n" +
        frames.joinToString("\n"), abs(mid - centre) <= 1f)
    }
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()
    println("FY-83 · salita, ${frames.size} fotogrammi col pannello: ${frames.firstOrNull()} … ${frames.lastOrNull()}")
    assertTrue("il pannello compare durante la salita", frames.isNotEmpty())
    measure("orizzontale, a fine salita")
  }

  @Test fun `finestra da Media a Grande col foglio aperto - il foglio resta centrato`() {
    window.value = 753.dp
    scene()
    openFromMenu()
    measure("finestra Media (753 dp), Medio")
    compose.runOnIdle { window.value = null }
    compose.waitForIdle()
    measure("finestra Grande (1205 dp), Medio")
    compose.runOnIdle { detent.value = FluidSheetDetent.Large }
    compose.waitForIdle()
    measure("finestra Grande (1205 dp), Grande")
    compose.runOnIdle { window.value = 753.dp }
    compose.waitForIdle()
    measure("di nuovo Media (753 dp), Grande")
  }

  private companion object {
    const val Window = "finestra"
    const val Action = "Aggiungi a playlist"
    const val Title = "Playlist"
  }
}

package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.height
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidCompactAdaptation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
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
 * M1 · La scelta dell'app per il pannello del titolo sul telefono (`title(…, panelCompactAdaptation)`): di serie un foglio
 * dal basso (la prova è in [M1SheetFromBottomTest]); con [FluidCompactAdaptation.Popover] il popover che nasce dal
 * titolo, come sul tablet. Qui la seconda: il primo fotogramma del pannello è piccolo e sta in alto, attorno al titolo;
 * a riposo è un popover (non tocca il fondo e non è largo quanto lo schermo).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xhdpi")
class M1TitlePanelPopoverTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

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

  private fun pane(): DpRect? = runCatching {
    val matcher = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Firenze")
    if (compose.onAllNodes(matcher).fetchSemanticsNodes().isEmpty()) null else compose.onNode(matcher).getUnclippedBoundsInRoot()
  }.getOrNull()

  @Composable
  private fun Scene() {
    FluidScreen(
      title = "Firenze",
      toolbar = {
        title(
          FluidToolbarTitleMode.Inline,
          panel = {
            val close: () -> Unit = { dismiss() }
            FluidListGroup {
              FluidListRow(title = "Milano", subtitle = "", onClick = close)
              FluidListRow(title = "Roma", subtitle = "", onClick = close)
            }
          },
          selectorHint = "Cambia località",
          panelCompactAdaptation = FluidCompactAdaptation.Popover,
        )
      },
    ) {
      item(key = "riga") { FluidListRow(title = "Oggi a Firenze", subtitle = "") }
    }
  }

  @Test fun `con Popover il pannello del titolo nasce dal titolo anche sul telefono`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val modals = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          Box(Modifier.fillMaxSize()) {
            Scene()
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    repeat(60) { frame() }
    val title = compose.onAllNodesWithText("Firenze").fetchSemanticsNodes().first { SemanticsActions.OnClick in it.config }
    compose.runOnUiThread { title.config[SemanticsActions.OnClick].action?.invoke() }
    Snapshot.sendApplyNotifications()
    var first: DpRect? = null
    repeat(10) { if (first == null) { frame(); first = pane() } }
    val start = requireNotNull(first) { "il pannello non è comparso" }
    repeat(60) { frame() }
    val rest = requireNotNull(pane()) { "il pannello non c'è a riposo" }
    val screen = compose.onRoot().getUnclippedBoundsInRoot()
    println("M1 popover del titolo: primo $start, riposo $rest, schermo $screen")
    // Il popover nasce dal titolo (in alto, al suo posto in orizzontale) e viaggia fino al suo posto: la misura del nodo non
    // conta la scala, la posizione sì.
    assertTrue("nasce in alto, dal titolo: $start, riposo $rest", start.top.value < rest.top.value - 20f && start.left.value > rest.left.value + 40f)
    assertTrue("a riposo è un popover, non un foglio: $rest", rest.bottom.value < screen.bottom.value - 8f)
  }
}

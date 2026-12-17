@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextMenuController
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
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
 * R39 · A11-E27 (Archive, F11.5a), la parte del menu. In cima a ogni menu c'e' un'ancora di fuoco da 1 dp con `focusable()`,
 * dove il fuoco della tastiera entra all'apertura. Per TalkBack era un nodo focalizzabile senza nome e senza figli: un passo
 * muto in cima al menu. Ora e' nascosta all'accessibilita' (`hideFromAccessibility()`), e il fuoco della tastiera resta li'.
 *
 * Sulla base `2f13ea06d` l'ancora non aveva `HideFromAccessibility`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xhdpi")
class R39A11E27MenuAnchorTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var menu: FluidContextMenuController

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun step(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun openMenu() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(dynamicColorEnabled = false) }, systemBars = false) {
        val modals = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          Box(Modifier.fillMaxSize()) {
            menu = rememberFluidContextMenu(actions = { listOf(FluidContextAction("Copia") {}, FluidContextAction("Sposta") {}) })
            Box(Modifier.padding(48.dp).size(200.dp, 64.dp).fluidContextMenuAnchor(menu).background(Color.Gray))
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    step(300)
    compose.runOnIdle { assertTrue(menu.open()) }
    // Il cambio di stato lo consegna la prova. Da sé passa per il dispatcher di Compose, uno per processo: Robolectric ne
    // svuota la coda fra una prova e l'altra, e se lì c'era un avviso in attesa il dispatcher si crede occupato per sempre.
    // Dopo una prova così (`R39A11E18ActionChipTest`) il menu non si componeva mai, per quanto l'orologio andasse avanti.
    compose.waitForIdle()
    step(900)
    assertTrue("il menu e' aperto", compose.onAllNodesWithText("Copia").fetchSemanticsNodes().isNotEmpty())
  }

  /** I nodi focalizzabili da 1 dp senza nome: le ancore di fuoco. */
  private fun anchors(): List<SemanticsNode> {
    val onePx = compose.runOnIdle { compose.activity.resources.displayMetrics.density } * 1.5f
    return compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Focused), useUnmergedTree = true)
      .fetchSemanticsNodes()
      .filter { it.boundsInRoot.width <= onePx && it.boundsInRoot.height <= onePx }
      .filter { it.config.getOrNull(SemanticsProperties.Text).isNullOrEmpty() && it.config.getOrNull(SemanticsProperties.ContentDescription).isNullOrEmpty() }
  }

  @Test fun `l'ancora di fuoco in cima al menu e' muta per TalkBack`() {
    openMenu()
    val found = anchors()
    assertEquals("un'ancora di fuoco nel menu aperto: ${found.map { it.config }}", 1, found.size)
    assertTrue(
      "l'ancora e' nascosta all'accessibilita': TalkBack non ci si ferma (${found.single().config})",
      SemanticsProperties.HideFromAccessibility in found.single().config,
    )
  }

  @Test fun `il fuoco della tastiera entra ancora nell'ancora all'apertura`() {
    openMenu()
    val anchor = anchors().single()
    assertEquals("il fuoco della tastiera e' sull'ancora, come prima", true, anchor.config.getOrNull(SemanticsProperties.Focused))
  }
}

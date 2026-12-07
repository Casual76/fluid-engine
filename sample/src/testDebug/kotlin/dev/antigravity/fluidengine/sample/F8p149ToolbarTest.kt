@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.SyncState
import dev.antigravity.fluidengine.foundation.SyncStatus
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidTitleSelectorDiscSpot
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1000dp-h720dp-xhdpi")
class F8p149ToolbarTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val syncing = mutableStateOf(false)
  private val title = "Posta in arrivo • Account personale"

  @Test fun syncReservesTitleRoomDuringItsFlightAt100Percent() = exercise(1f)
  @Test fun syncReservesTitleRoomDuringItsFlightAt200Percent() = exercise(2f)

  private fun exercise(fontScale: Float) {
    var density = Density(1f)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      density = Density(LocalDensity.current.density, fontScale)
      CompositionLocalProvider(LocalDensity provides density) {
        FluidTheme(EngineSettings(dynamicColorEnabled = false)) {
          Box(Modifier.width(if (fontScale == 1f) 398.dp else 540.dp)) {
            FluidScreen(title = title, toolbar = {
              if (fontScale == 2f) search(FluidSearchSpec.search("", {}, placement = FluidSearchPlacement.TopBar,
                behavior = FluidSearchBehavior.AlwaysVisible))
              title(FluidToolbarTitleMode.Inline, menu = { listOf(FluidContextAction("Personale") {}) })
              if (syncing.value) sync(SyncStatus(state = SyncState.SYNCING))
              item(id = "account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, onClick = {}) {}
            }) {
              item { Box(Modifier.height(48.dp)) }
            }
          }
        }
      }
    }
    compose.frames(35)
    val idle = titleLayout()
    val idleRight = discRight(idle, density)
    compose.runOnIdle { syncing.value = true }
    repeat(8) {
      compose.frames(1)
      syncLeft()?.let { left ->
        assertTrue("Lo slot del sync è libero al fotogramma ${it + 1} di ingresso",
          discRight(titleLayout(), density) <= left)
      }
    }
    compose.frames(35)
    val syncLeft = checkNotNull(syncLeft()) { "Il sync non ha un pulsante nella barra" }
    val active = titleLayout()
    assertTrue("Titolo e chevron non entrano nello slot sync", discRight(active, density) <= syncLeft)
    assertTrue("Lo slot sync riduce lo spazio del titolo", discRight(active, density) < idleRight)
    assertTrue("Titolo lungo con sync: ellissi", active.isLineEllipsized(0))

    compose.runOnIdle { syncing.value = false }
    repeat(5) {
      compose.frames(1)
      assertTrue("Il chevron aspetta che il sync liberi lo slot, frame ${it + 1}",
        discRight(titleLayout(), density) <= syncLeft)
    }
    compose.frames(35)
    assertTrue("A fine animazione il titolo recupera spazio", discRight(titleLayout(), density) > syncLeft)
  }

  private fun syncLeft(): Float? = compose.onAllNodesWithContentDescription("Aggiornamento in corso")
    .fetchSemanticsNodes().firstOrNull { SemanticsActions.OnClick in it.config }?.boundsInRoot?.left

  private fun titleNode() = compose.onNodeWithText(title, useUnmergedTree = true).fetchSemanticsNode()

  private fun titleLayout(): TextLayoutResult {
    val layouts = mutableListOf<TextLayoutResult>()
    val node = titleNode()
    compose.runOnIdle { node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) }
    return layouts.single()
  }

  private fun discRight(layout: TextLayoutResult, density: Density): Float {
    val fontPx = with(density) { layout.layoutInput.style.fontSize.toPx() }
    val disc = checkNotNull(fluidTitleSelectorDiscSpot(layout, fontPx, rtl = false))
    // Il nodo include la riserva simmetrica; il blocco di testo è centrato al suo interno.
    val textLeft = titleNode().boundsInRoot.center.x - layout.size.width / 2f
    return textLeft + disc.center.x + disc.diameter / 2f
  }
}

package dev.antigravity.fluidengine.sample.adaptive

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailSizes
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationPrimaryAction
import dev.antigravity.fluidengine.ui.fluid.FluidPaneSizes
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidTabBarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.withWindowBreakpoint
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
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

// F8.70: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1280dp-h768dp-mdpi")
class F8p51NavigationTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var width by mutableStateOf(400.dp)
  private var route by mutableStateOf("posta")
  private var clicks = 0
  private val items = listOf(
    FluidTabItem("posta", "Posta", FluidIcons.Inbox),
    FluidTabItem("cartelle", "Cartelle archiviate", FluidIcons.Folder),
  )

  private fun show(
    start: Dp,
    options: FluidAdaptiveNavigationOptions = FluidAdaptiveNavigationOptions(),
    fontScale: Float = 1f,
    listDetail: Boolean = false,
  ) {
    width = start
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
          Box(Modifier.width(width).fillMaxHeight()) {
            FluidAdaptiveNavigation(items, route, { route = it.route }, options = options) {
              if (listDetail) {
                val sizes = FluidListDetailSizes(listMin = 320.dp)
                  .withWindowBreakpoint(twoPaneFrom = 840.dp, reservedWidth = FluidPaneSizes().rail)
                FluidListDetailScaffold(
                  ambient = null,
                  sizes = sizes,
                  list = { Text("Elenco") },
                  detail = { Text("Messaggio") },
                )
              } else {
                FluidScreen(title = "Elenco", modifier = Modifier.testTag("pagina")) {
                  items(60) { Text("Riga $it", Modifier.height(56.dp)) }
                }
              }
            }
          }
        }
      }
    }
    settle()
  }

  private fun settle(ms: Int = 1_200) {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun action() = compose.onNodeWithContentDescription("Scrivi")

  @Test fun m59PinnedActionSurvivesFolding() {
    show(400.dp, FluidAdaptiveNavigationOptions(primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit) { clicks++ }))
    action().assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
    val open = action().getBoundsInRoot()
    assertTrue(open.right > 375.dp)
    action().performClick()
    compose.onNodeWithTag("pagina").performTouchInput { swipeUp(startY = bottom * .75f, endY = bottom * .3f) }
    settle()
    assertEquals(0, compose.onAllNodesWithText("Cartelle archiviate").fetchSemanticsNodes().size)
    assertEquals(open, action().getBoundsInRoot())
    action().performClick()
    assertEquals(2, clicks)
    assertEquals("posta", route)
  }

  @Test fun m59WideRailHasActionAboveTabsAndPageAlongside() {
    show(1200.dp, FluidAdaptiveNavigationOptions(
      keepRailOnWideScreens = true,
      primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit) { clicks++ },
    ))
    val first = compose.onNodeWithTag("top_level_posta").getBoundsInRoot()
    assertTrue(action().getBoundsInRoot().bottom < first.top)
    assertEquals(FluidPaneSizes().rail, compose.onNodeWithTag("pagina").getBoundsInRoot().left)
    action().performClick()
    assertEquals(1, clicks)
  }

  @Test fun m59DefaultWideNavigationKeepsActionAtTopOfSidebar() {
    show(1200.dp, FluidAdaptiveNavigationOptions(
      primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit) { clicks++ },
    ))
    val toggle = compose.onNodeWithContentDescription("Pannello laterale")
    val topAction = action().getBoundsInRoot()
    assertEquals(topAction.top, toggle.getBoundsInRoot().top)
    toggle.performClick()
    settle(2_500)
    compose.onNodeWithContentDescription("Chiudi il pannello").assertExists()
    val header = action().getBoundsInRoot()
    val firstTab = compose.onNodeWithText("Posta").getBoundsInRoot()
    assertTrue("Scrivi sopra la prima scheda: $header / $firstTab", header.bottom <= firstTab.top)
    action().performClick()
    assertEquals(1, clicks)
  }

  @Test fun m60WindowThresholdIncludesRailAt840Dp() {
    show(839.dp, listDetail = true)
    compose.onNodeWithText("Messaggio").assertDoesNotExist()
    compose.runOnIdle { width = 840.dp }
    settle()
    assertEquals(FluidPaneSizes().rail + 320.dp, compose.onNodeWithText("Messaggio").getBoundsInRoot().left)
  }

  @Test fun m62RailShowsEntireLabelAt200Percent() {
    show(800.dp, fontScale = 2f)
    val first = compose.onNodeWithTag("top_level_posta").getBoundsInRoot()
    val second = compose.onNodeWithTag("top_level_cartelle").getBoundsInRoot()
    assertTrue(second.bottom - second.top > FluidTabBarDefaults.Height)
    assertTrue(first.bottom <= second.top)
    val label = compose.onAllNodes(
      hasText("Cartelle archiviate") and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
      useUnmergedTree = true,
    )[0]
    val layouts = mutableListOf<TextLayoutResult>()
    label.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    val layout = layouts.single()
    assertTrue(layout.lineCount >= 2)
    assertFalse(layout.hasVisualOverflow)
    val labelBounds = label.getBoundsInRoot()
    assertTrue(labelBounds.top - second.top >= FluidTabBarDefaults.RailIconSize)
    assertTrue(labelBounds.bottom <= second.bottom)
  }
}

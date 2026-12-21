package dev.antigravity.fluidengine.sample.r40b3

import android.graphics.Rect
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationSidebar
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.Home
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Layers
import dev.antigravity.fluidengine.ui.fluid.icons.Star
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R40-B3 · n. 1 · Tablet (`it-w1205dp-h753dp-land-xhdpi`):
 * - schede in alto di `FluidAdaptiveNavigation`: il segno della voce scelta scorre fluido (non scatta al 100% in 1 frame),
 *   0 disegni a riposo, rispetto movimento ridotto;
 * - `FluidNavigationSidebar` (zone e sezioni): il segno della scelta sfuma fluido, 0 disegni a riposo, rispetto movimento ridotto.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-xhdpi")
class R40B3NavSelectionMotionTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val tabs = listOf(
    FluidTabItem("a", "Casa", FluidIcons.Home),
    FluidTabItem("b", "Raccolta", FluidIcons.Layers),
    FluidTabItem("c", "Preferiti", FluidIcons.Star),
  )

  private val groups = listOf(
    FluidSidebarGroup(
      "Cartelle",
      listOf(
        FluidSidebarItem("s1", "In arrivo", FluidIcons.Inbox),
        FluidSidebarItem("s2", "Archivio", FluidIcons.Folder),
      ),
    ),
  )

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun topBarRegion(view: View): Rect =
    Rect(0, 0, view.width, (140 * view.resources.displayMetrics.density).toInt().coerceAtMost(view.height))

  private fun sidebarRegion(view: View): Rect =
    Rect(0, 0, (340 * view.resources.displayMetrics.density).toInt().coerceAtMost(view.width), view.height)

  @Test fun tabletTopBarSelectionSlidesSmoothlyAndIdlesAtZeroFrames() {
    var route by mutableStateOf("a")
    var draws = 0
    lateinit var view: View
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        FluidAdaptiveNavigation(
          items = tabs,
          selectedRoute = route,
          onSelect = { route = it.route },
          modifier = Modifier.fillMaxSize().drawWithContent { draws++; drawContent() },
        ) { Box(Modifier.fillMaxSize()) }
      }
    }
    compose.stepFrames(40)
    val region = topBarRegion(view)
    val motion = compose.profile(view, frames = 40, region = region) { route = "b" }
    assertSmoothMotion("FluidAdaptiveNavigation top bar a->b", motion, minActiveFrames = 6)
    compose.stepFrames(30)
    compose.assertIdleZeroFrames("FluidAdaptiveNavigation top bar idle", view, { draws }, region = region)
  }

  @Test fun tabletTopBarSelectionRespectsReducedMotion() {
    var route by mutableStateOf("a")
    lateinit var view: View
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          FluidAdaptiveNavigation(items = tabs, selectedRoute = route, onSelect = { route = it.route }) {
            Box(Modifier.fillMaxSize())
          }
        }
      }
    }
    compose.stepFrames(20)
    val motion = compose.profile(view, frames = 15, region = topBarRegion(view)) { route = "b" }
    assertInstantMotion("FluidAdaptiveNavigation top bar reduced motion", motion)
  }

  @Test fun navigationSidebarZoneAndSectionSelectionAnimateSmoothlyAndIdleAtZeroFrames() {
    var route by mutableStateOf("a")
    var section by mutableStateOf("s1")
    var draws = 0
    lateinit var view: View
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        FluidAdaptiveNavigation(
          items = tabs,
          selectedRoute = route,
          onSelect = { route = it.route },
          options = FluidAdaptiveNavigationOptions(
            sidebar = FluidNavigationSidebar(groups = groups, selectedKey = section, onSelect = { section = it.key }),
          ),
          modifier = Modifier.fillMaxSize().drawWithContent { draws++; drawContent() },
        ) { Box(Modifier.fillMaxSize()) }
      }
    }
    compose.stepFrames(40)
    val region = sidebarRegion(view)

    val zoneMotion = compose.profile(view, frames = 35, region = region) { route = "b" }
    assertSmoothMotion("FluidNavigationSidebar zone a->b", zoneMotion, minActiveFrames = 5)
    compose.stepFrames(30)
    compose.assertIdleZeroFrames("FluidNavigationSidebar zone idle", view, { draws }, region = region)

    val sectionMotion = compose.profile(view, frames = 35, region = region) { section = "s2" }
    assertSmoothMotion("FluidNavigationSidebar section s1->s2", sectionMotion, minActiveFrames = 5)
    compose.stepFrames(30)
    compose.assertIdleZeroFrames("FluidNavigationSidebar section idle", view, { draws }, region = region)
  }

  @Test fun navigationSidebarSelectionRespectsReducedMotion() {
    var route by mutableStateOf("a")
    var section by mutableStateOf("s1")
    lateinit var view: View
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          FluidAdaptiveNavigation(
            items = tabs,
            selectedRoute = route,
            onSelect = { route = it.route },
            options = FluidAdaptiveNavigationOptions(
              sidebar = FluidNavigationSidebar(groups = groups, selectedKey = section, onSelect = { section = it.key }),
            ),
          ) { Box(Modifier.fillMaxSize()) }
        }
      }
    }
    compose.stepFrames(20)
    val region = sidebarRegion(view)
    val zoneMotion = compose.profile(view, frames = 15, region = region) { route = "b" }
    assertInstantMotion("FluidNavigationSidebar zone reduced motion", zoneMotion)

    val sectionMotion = compose.profile(view, frames = 15, region = region) { section = "s2" }
    assertInstantMotion("FluidNavigationSidebar section reduced motion", sectionMotion)
  }
}

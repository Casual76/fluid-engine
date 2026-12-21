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
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    assertTrue("movimento ridotto deve aggiornare sul frame 0 ($motion)", motion.deltas[0] > 0L)
    assertEquals("nessun ritardo sul frame 1 in movimento ridotto ($motion)", 0L, motion.deltas[1])
  }

  private fun tabBackgroundStripRect(label: String, view: View): Rect {
    // Fascia alta interna della cella (sopra il testo), sensibile allo sfondo dell'indicatore senza testo dentro.
    val b = compose.onNodeWithText(label).fetchSemanticsNode().boundsInWindow
    val padX = ((b.right - b.left) * 0.25f).toInt().coerceAtLeast(4)
    val h = (b.bottom - b.top).toInt()
    val top = (b.top.toInt() + (h * 0.08f).toInt().coerceAtLeast(2)).coerceIn(0, view.height - 2)
    val bottom = (b.top.toInt() + (h * 0.24f).toInt().coerceAtLeast(6)).coerceIn(top + 1, view.height)
    return Rect(
      (b.left.toInt() + padX).coerceIn(0, view.width - 2),
      top,
      (b.right.toInt() - padX).coerceIn(1, view.width),
      bottom,
    )
  }

  private fun meanLuminance(bitmap: android.graphics.Bitmap): Double {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    var sum = 0.0
    for (p in pixels) {
      sum += 0.299 * android.graphics.Color.red(p) +
        0.587 * android.graphics.Color.green(p) +
        0.114 * android.graphics.Color.blue(p)
    }
    return sum / pixels.size.coerceAtLeast(1)
  }

  @Test fun tabletTopBarRemovingTabBeforeSelectedDoesNotSlideIndicator() {
    val extraTab = FluidTabItem("d", "Esplora", FluidIcons.Folder)
    var currentTabs by mutableStateOf(tabs)
    var route by mutableStateOf("c")
    var draws = 0
    lateinit var view: View
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        FluidAdaptiveNavigation(
          items = currentTabs,
          selectedRoute = route,
          onSelect = { route = it.route },
          modifier = Modifier.fillMaxSize().drawWithContent { draws++; drawContent() },
        ) { Box(Modifier.fillMaxSize()) }
      }
    }
    compose.stepFrames(40)
    val region = topBarRegion(view)
    // Caso 1a (stesso numero di schede, 0 resize del vetro): [a, b, c] -> [b, c, d] con selected = "c" (indice 2 -> 1).
    // L'indicatore deve scattare subito sul posto 1 senza scorrere: 0 fotogrammi in coda dopo il frame 0.
    val sameSizeShift = compose.profile(view, frames = 25, region = region) {
      currentTabs = listOf(tabs[1], tabs[2], extraTab)
    }
    assertEquals(
      "spostamento stessa rotta [a,b,c]->[b,c,d] non deve far scorrere l'indicatore ($sameSizeShift)",
      0L,
      sameSizeShift.deltas.drop(1).sum(),
    )
    compose.assertIdleZeroFrames("FluidAdaptiveNavigation after same-size shift", view, { draws }, region = region)

    // Caso 1b (riduzione di lista): [a, b, c] -> [b, c] con selected = "c" (indice 2 -> 1).
    // Ripristiniamo [a, b, c] e assestiamo, poi togliamo "a": già al frame 1 "Preferiti" ("c") ha il segno
    // della selezione (più scuro di "Raccolta" non selezionata), invece di attendere lo scorrimento da 2f.
    currentTabs = tabs
    compose.stepFrames(40)
    currentTabs = listOf(tabs[1], tabs[2])
    compose.stepFrame()
    val unselectedShot = compose.captureWindow(view, tabBackgroundStripRect("Raccolta", view))
    val selectedShot = compose.captureWindow(view, tabBackgroundStripRect("Preferiti", view))
    val unselectedLum = meanLuminance(unselectedShot)
    val selectedLum = meanLuminance(selectedShot)
    unselectedShot.recycle()
    selectedShot.recycle()
    assertTrue(
      "rimozione scheda prima dell'attiva [a,b,c]->[b,c]: 'Preferiti' deve avere subito l'indicatore al frame 1 " +
        "(unselectedLum=$unselectedLum, selectedLum=$selectedLum)",
      unselectedLum - selectedLum > 4.0,
    )
    compose.stepFrames(40)
    compose.assertIdleZeroFrames("FluidAdaptiveNavigation after removing leading tab", view, { draws }, region = region)
  }

  @Test fun tabletTopBarRemovingActiveTabDoesNotGhostFadeOnNeighbor() {
    val extraTab = FluidTabItem("d", "Esplora", FluidIcons.Folder)
    var currentTabs by mutableStateOf(tabs)
    var route by mutableStateOf("b")
    var draws = 0
    lateinit var view: View
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        FluidAdaptiveNavigation(
          items = currentTabs,
          selectedRoute = route,
          onSelect = { route = it.route },
          modifier = Modifier.fillMaxSize().drawWithContent { draws++; drawContent() },
        ) { Box(Modifier.fillMaxSize()) }
      }
    }
    compose.stepFrames(40)
    val region = topBarRegion(view)
    // Caso 2a (stesso numero di schede, 0 resize del vetro): rimozione della scheda attiva "b" -> [a, d, c] (selectedIndex = -1).
    // Nessun fade fantasma su "d" (che eredita lo slot 1): 0 fotogrammi in coda dopo il frame 0.
    val sameSizeRemove = compose.profile(view, frames = 20, region = region) {
      currentTabs = listOf(tabs[0], extraTab, tabs[2])
    }
    assertEquals(
      "rimozione scheda attiva [a,b,c]->[a,d,c] non deve fare fade fantasma sullo slot 1 ($sameSizeRemove)",
      0L,
      sameSizeRemove.deltas.drop(1).sum(),
    )

    // Caso 2b (riduzione di lista): [a, b, c] -> [a, c] con selected = "b" (selectedIndex = -1).
    // Già al frame 1 "Preferiti" ("c", scivolata sullo slot 1 di "b") ha lo stesso sfondo neutro di "Casa" ("a").
    currentTabs = tabs
    compose.stepFrames(40)
    currentTabs = listOf(tabs[0], tabs[2])
    compose.stepFrame()
    val casaShot = compose.captureWindow(view, tabBackgroundStripRect("Casa", view))
    val prefShot = compose.captureWindow(view, tabBackgroundStripRect("Preferiti", view))
    val casaLum = meanLuminance(casaShot)
    val prefLum = meanLuminance(prefShot)
    casaShot.recycle()
    prefShot.recycle()
    assertTrue(
      "nessun fade fantasma su 'Preferiti' dopo rimozione della scheda attiva 'b' " +
        "(casaLum=$casaLum, prefLum=$prefLum)",
      kotlin.math.abs(casaLum - prefLum) < 2.0,
    )
    compose.stepFrames(40)
    compose.assertIdleZeroFrames("FluidAdaptiveNavigation after removing active tab", view, { draws }, region = region)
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

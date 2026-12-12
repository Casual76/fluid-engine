package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWave
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWaveState
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDistortionWaveState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class DistortionWaveDisplayTest {
  @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

  @Test fun smallPrintContrastsWithTheOrbitAtRest() {
    var dark by mutableStateOf(false)
    ui.setContent {
      FluidTheme(EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)) {
        DistortionWaveDemo()
      }
    }
    ui.onNodeWithText("Avatar").performClick()
    val slider = ui.onNodeWithContentDescription("Posizione dell’onda")
    for (night in listOf(false, true)) {
      ui.runOnIdle { dark = night }
      for (open in listOf(false, true)) {
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(if (open) 1f else 0f) }
        val labels = if (open) listOf("IL TUO PASS", "Ingresso dalle 20") else listOf("UN INVITO", "14 giugno · 20.30")
        ui.waitForIdle()
        val image = ui.windowImage(ui.activity.window.decorView)
        try {
          for (label in labels) {
            val bounds = ui.onNodeWithText(label).assertIsDisplayed().fetchSemanticsNode().boundsInWindow
            val xs = bounds.left.toInt() until bounds.right.toInt()
            val ys = bounds.top.toInt() until bounds.bottom.toInt()
            fun light(x: Int, y: Int) = Color(image.getPixel(x, y)).luminance()
            // Stima l'inchiostro pieno evitando il singolo pixel estremo e i bordi antialias.
            val values = ys.flatMap { y -> xs.map { x -> light(x, y) } }.sorted()
            val margin = values.size / 50
            val ink = values[if (night) values.lastIndex - margin else margin]
            // Le orbite passano anche dietro alle scritte. Campiona il fondo appena sopra e sotto la riga.
            val paper = xs.flatMap { x -> listOf(light(x, ys.first - 1), light(x, ys.last + 1)) }
            val background = if (night) paper.max() else paper.min()
            val contrast = (maxOf(ink, background) + 0.05f) / (minOf(ink, background) + 0.05f)
            assertTrue("$label, scuro=$night, contrasto=$contrast", contrast >= 4.5f)
          }
        } finally {
          image.recycle()
        }
      }
    }
  }

  /** La prima faccia ha due operazioni opache. Il rosso coperto dal verde non deve MAI riapparire,
   * neanche sulla giuntura tra le due porzioni o al cambio della faccia che sta sopra. */
  @Test fun groupedFadeOnBothSidesOfTheMidpoint() {
    var width by mutableIntStateOf(350)
    lateinit var wave: FluidDistortionWaveState
    ui.setContent {
      wave = rememberFluidDistortionWaveState()
      FluidMotionPolicyProvider(FluidMotionPolicy(0f)) {
        Box(Modifier.fillMaxSize()) {
          FluidDistortionWave(
            state = wave, modifier = Modifier.requiredWidth(width.dp).height(240.dp),
            revealedContent = { Box(Modifier.fillMaxSize().background(Color.Blue)) },
          ) {
            Box(Modifier.fillMaxSize().background(Color.Red)) {
              Box(Modifier.fillMaxSize().background(Color.Green))
            }
          }
        }
      }
    }
    ui.waitForIdle()
    ui.mainClock.autoAdvance = false
    val root = ui.activity.window.decorView
    for (dp in listOf(350, 2100, 4500)) {
      ui.runOnIdle { width = dp }
      ui.frames(4)
      for (p in listOf(0f, 0.25f, 0.5f, 0.51f, 1f, 0.51f, 0.5f, 0.25f, 0f)) {
        ui.runOnIdle { wave.seekTo(p) }
        ui.frames(4)
        val image = ui.windowImage(root)
        val fraction = if (dp < 4500) p else if (p < 0.5f) 0f else 1f
        // A 4.200 px la giuntura x=2.048 del contenuto cade a x=308 nella finestra.
        for (x in 300..320) {
          val rgb = image.getPixel(x, 300)
          val ref = "larghezza ${2 * dp}, p=$p, x=$x"
          assertEquals(ref, 0, android.graphics.Color.red(rgb))
          assertEquals(ref, 255f * fraction, android.graphics.Color.blue(rgb).toFloat(), 2f)
          assertEquals(ref, 255f * (1f - fraction), android.graphics.Color.green(rgb).toFloat(), 2f)
        }
        image.recycle()
      }
    }
  }

  @Test fun galleryTabScrubResumeReverseAndAccessiblePulse() {
    val nav = GalleryNav(listOf(GalleryEntry.Tab(RouteSettings)))
    ui.mainClock.autoAdvance = false
    ui.setContent {
      val settings = remember { EngineSettings() }
      FluidTheme(settings) { Gallery(settings, onSettingsChange = {}, nav = nav, tools = GalleryTools()) }
    }
    ui.frames(90)
    val tab = ui.onAllNodesWithText("Controlli", useUnmergedTree = true)
      .fetchSemanticsNodes().map { it.boundsInRoot }.filter { it.width > 0f }.maxBy { it.top }
    ui.onRoot().performTouchInput { click(tab.center) }
    ui.frames(80)
    assertEquals(RouteControls, nav.route)
    ui.onAllNodes(hasScrollToKeyAction()).onFirst().performScrollToKey("distortion-wave")
    ui.frames(45)
    val button = ui.onNodeWithTag("waves:source")
    val slider = ui.onNodeWithContentDescription("Posizione dell’onda")
    slider.performSemanticsAction(SemanticsActions.SetProgress) { it(0.4f) }
    ui.frames(10)
    ui.onNodeWithText("Sala Luna").assertIsDisplayed()
    button.assert(hasText("Riprendi")).performTouchInput { click() }
    ui.frames(28)
    assertTrue(slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current > 0.4f)
    button.assert(hasText("Torna")).performClick()
    ui.frames(170)
    button.assert(hasText("Apri invito"))
    val label = "Impulso su una sola vista"
    ui.onAllNodes(hasText(label) and hasClickAction()).assertCountEquals(1)
    val toggle = ui.onNodeWithText(label).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
    toggle.assertHasClickAction().assertIsOff().performClick()
    ui.frames(22)
    toggle.assertIsOn()
    button.assert(hasText("Impulso")).performClick()
    ui.frames(55)
    ui.onNodeWithText("Notturno").assertExists()
    ui.onNodeWithText("Sala Luna").assertDoesNotExist()
    ui.onAllNodes(hasScrollToKeyAction()).onFirst().performScrollToKey("segments-header")
    ui.frames(25)
    ui.onNodeWithText("Giorno").assertIsDisplayed()
  }
}

package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWave
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWaveState
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.antigravity.fluidengine.ui.fluid.fluidDistortionWaveSource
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
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class DistortionWaveUiTest {
  @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
  private lateinit var state: FluidDistortionWaveState
  private val callbacks = mutableListOf<Boolean>()
  private val mounted = mutableSetOf<String>()
  private val taps = mutableListOf<String>()
  private var compositions = 0
  private var show by mutableStateOf(true)
  private var wide by mutableStateOf(false)

  private fun scene(single: Boolean = false, reduced: Boolean = true) {
    ui.setContent {
      state = rememberFluidDistortionWaveState()
      FluidMotionPolicyProvider(FluidMotionPolicy(if (reduced) 0f else 1f)) {
        if (show) FluidDistortionWave(
          state, Modifier.size(if (wide) 260.dp else 210.dp).testTag("stage"),
          revealedContent = if (single) null else ({
            Face("B", Color.Blue)
          }),
          onSettled = {
            assertEquals(setOf(if (it && !single) "B" else "A"), mounted)
            callbacks.add(it)
          },
          overlay = {
            Box(Modifier.align(Alignment.TopStart).size(48.dp).testTag("live")
              .fluidDistortionWaveSource(state).clickable { taps += "overlay" })
          },
        ) { Face("A", Color.Red) }
      }
    }
    ui.waitForIdle()
  }

  @androidx.compose.runtime.Composable
  private fun Face(name: String, color: Color) {
    SideEffect { compositions++ }
    DisposableEffect(name) {
      mounted += name
      onDispose { mounted -= name }
    }
    Box(Modifier.fillMaxSize().background(color).clickable { taps += name }) { Text(name) }
  }

  @Test fun idleSeekResizeHitTestingAndSemantics() {
    scene()
    ui.runOnIdle {
      assertEquals(setOf("A"), mounted)
      assertTrue(callbacks.isEmpty())
      state.seekTo(0.35f)
    }
    ui.onNodeWithText("A").assertIsDisplayed()
    ui.onNodeWithText("B").assertDoesNotExist()
    ui.onNodeWithTag("stage").performTouchInput { click() }
    ui.onNodeWithTag("live").performTouchInput { click() }
    ui.runOnIdle {
      assertEquals(listOf("A", "overlay"), taps)
      wide = true
      state.seekTo(0.75f)
    }
    ui.onNodeWithText("B").assertIsDisplayed()
    ui.onNodeWithText("A").assertDoesNotExist()
    ui.onNodeWithTag("stage").performTouchInput { click() }
    ui.runOnIdle {
      assertEquals(listOf("A", "overlay", "B"), taps)
      state.seekTo(2f)
    }
    val resting = ui.runOnIdle {
      assertEquals(setOf("B"), mounted)
      compositions
    }
    ui.mainClock.advanceTimeBy(5000)
    ui.runOnIdle {
      assertEquals(resting, compositions)
      assertTrue(callbacks.isEmpty())
      assertFalse(state.isRunning)
    }
  }

  @Test fun aPressCannotLandOnTheFaceThatHasJustGoneBehind() {
    scene()
    ui.runOnIdle { state.seekTo(0.25f) }
    ui.onNodeWithTag("stage").performTouchInput { down(center) }
    ui.runOnIdle { state.seekTo(0.75f) }
    ui.onNodeWithTag("stage").performTouchInput { up() }
    ui.runOnIdle { assertTrue("tocchi arrivati ${taps}", taps.isEmpty()) }
  }

  @Test fun reducedMotionCanReverseAndCancelWithoutDeliveringTheWrongResult() {
    scene()
    ui.mainClock.autoAdvance = false
    ui.runOnIdle { state.reveal() }
    ui.frames(10)
    ui.runOnIdle {
      assertTrue("avanzamento a 160 ms ${state.progress}", state.progress in 0.25f..0.65f)
      state.reverse()
    }
    ui.frames(29)
    ui.runOnIdle {
      assertEquals(listOf(false), callbacks)
      state.reveal()
    }
    ui.frames(9)
    ui.runOnIdle { state.reset() }
    ui.frames(25)
    ui.runOnIdle { state.reveal() }
    ui.frames(32)
    ui.runOnIdle {
      state.reveal()
      assertEquals(listOf(false, true), callbacks)
      state.reverse()
    }
    ui.frames(7)
    ui.runOnIdle { show = false }
    ui.frames(38)
    ui.runOnIdle {
      assertFalse(state.isRunning)
      assertEquals(listOf(false, true), callbacks)
      assertTrue(mounted.isEmpty())
    }
  }

  @Test @Config(sdk = [32]) fun pre33CrossFadeUsesTheTwoRealLayers() {
    scene(reduced = false)
    ui.mainClock.autoAdvance = false
    val center = ui.onNodeWithTag("stage").fetchSemanticsNode().boundsInWindow.center
    val root = ui.activity.window.decorView
    for (fraction in listOf(0f, 0.3f, 0.6f, 1f)) {
      ui.runOnIdle { state.seekTo(fraction) }
      ui.frames(5)
      val rgb = ui.windowImage(root).getPixel(center.x.toInt(), center.y.toInt())
      assertEquals("blu a $fraction", fraction * 255f, android.graphics.Color.blue(rgb).toFloat(), 2f)
      assertEquals("rosso a $fraction", (1f - fraction) * 255f, android.graphics.Color.red(rgb).toFloat(), 2f)
    }
  }

  @Test @Config(sdk = [32]) fun pre33AndRepeatedSingleViewPulse() {
    scene(single = true, reduced = false)
    repeat(2) {
      ui.runOnIdle { state.play() }
      ui.frames(29)
      ui.runOnIdle {
        assertFalse(state.isRunning)
        assertEquals(setOf("A"), mounted)
      }
    }
    assertEquals(listOf(true, true), callbacks)
  }

  @Test fun galleryOpensAndReturnsFromEachSource() {
    ui.setContent {
      FluidTheme(remember { EngineSettings() }) { DistortionWaveDemo() }
    }
    for (item in listOf("Tasto", "Scheda", "Avatar")) {
      ui.onNodeWithText(item).performClick()
      ui.onNodeWithText("Notturno").assertIsDisplayed()
      ui.onNodeWithTag("waves:source").performTouchInput { click() }
      ui.mainClock.advanceTimeBy(4500)
      ui.onNodeWithText("Sala Luna").assertIsDisplayed()
      ui.onNodeWithTag("waves:source").performTouchInput { click() }
      ui.mainClock.advanceTimeBy(4500)
      ui.onNodeWithText("Notturno").assertIsDisplayed()
    }
  }
}

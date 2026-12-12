package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWave
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWaveState
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.antigravity.fluidengine.ui.fluid.FluidPressFeedback
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDistortionWaveState
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Il down si consegna una volta sola. Dopo la perdita della scena nemmeno un timer senza altri
 * eventi può attivare la vecchia faccia. Il controllo deve continuare a funzionare al tocco seguente. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class DistortionWaveInteractionTest {
  @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
  private lateinit var state: FluidDistortionWaveState
  private val events = mutableListOf<String>()
  private val host get() = ui.onNodeWithTag("wave")
  private var created = 0
  private var disposed = 0

  private fun seek(p: Float) {
    ui.runOnIdle { state.seekTo(p) }
    ui.frames(4)
    ui.recordWaveFrame()
    ui.waitForIdle()
  }

  private fun mount(reduced: Boolean, fluid: Boolean) {
    ui.setContent {
      state = rememberFluidDistortionWaveState()
      FluidMotionPolicyProvider(FluidMotionPolicy(if (reduced) 0f else 1f)) {
        FluidDistortionWave(
          state, Modifier.size(240.dp).testTag("wave"),
          revealedContent = {
            Box(Modifier.fillMaxSize().background(Color.Blue).combinedClickable(
              onClick = { events += "B" }, onLongClick = { events += "longB" },
            ))
          },
          overlay = {
            Box(Modifier.align(Alignment.TopStart).size(48.dp).testTag("overlay").combinedClickable(
              onClick = { events += "overlay" }, onLongClick = { events += "longOverlay" },
            ))
          },
        ) {
          val id = remember { ++created }
          DisposableEffect(Unit) { onDispose { disposed++ } }
          val onClick: () -> Unit = { events += "A$id" }
          val onLong: () -> Unit = { events += "longA$id" }
          val modifier = Modifier.fillMaxSize().background(Color.Red)
          Box(
            if (fluid) modifier.fluidPressable(onClick = onClick, onLongClick = onLong, feedback = FluidPressFeedback.Expand)
            else modifier.combinedClickable(onClick = onClick, onLongClick = onLong),
          )
        }
      }
    }
    ui.waitForIdle()
    ui.mainClock.autoAdvance = false
  }

  private fun held(reduced: Boolean, fluid: Boolean) {
    mount(reduced, fluid)
    val a = if (reduced) 0.25f else 0.09f
    val covered = if (reduced) 0.75f else 0.20f
    repeat(2) { long ->
      seek(a)
      host.performTouchInput { down(center) }
      ui.frames(2)
      seek(covered)
      if (long == 1) ui.frames(45)
      assertEquals("dito fermo", emptyList<String>(), events)
      seek(a)
      host.performTouchInput {
        advanceEventTime(if (long == 1) 940L else 120L)
        up()
      }
      ui.frames(3)
      assertTrue("rilascio spurio $events", events.isEmpty())
      assertEquals(1, created)
      assertEquals(0, disposed)
      host.performTouchInput { click() }
      ui.frames(3)
      assertEquals(listOf("A1"), events)
      events.clear()
    }
    // La pressione che nasce sull'overlay, invece, sopravvive al cambio delle facce.
    val overlay = ui.onNodeWithTag("overlay")
    overlay.performTouchInput { down(center) }
    seek(covered)
    ui.frames(43)
    assertEquals(listOf("longOverlay"), events)
    overlay.performTouchInput { advanceEventTime(760); up() }
    ui.frames(4)
    assertEquals(listOf("longOverlay"), events)
  }

  @Test fun combinedClickableKeepsStateAndCancelsTheHold() = held(false, false)
  @Test fun expandKeepsStateAndCancelsTheHold() = held(false, true)
  @Test fun combinedClickableKeepsStateAndCancelsTheHoldInFade() = held(true, false)
  @Test fun expandKeepsStateAndCancelsTheHoldInFade() = held(true, true)

  private fun realRun(fluid: Boolean, reduced: Boolean) {
    mount(reduced, fluid)
    ui.runOnIdle { state.reveal() }
    ui.frames(if (reduced) 5 else 25)
    host.performTouchInput { down(center) }
    repeat(41) {
      ui.frames(1)
      ui.recordWaveFrame()
    }
    assertTrue("prima dell'up $events", events.isEmpty())
    host.performTouchInput { advanceEventTime(680); up() }
    ui.frames(5)
    assertTrue("dopo l'up $events", events.isEmpty())
    host.performTouchInput { click() }
    ui.frames(3)
    assertEquals(listOf("B"), events)
  }

  @Test fun combinedClickableDuringTravel() = realRun(false, false)
  @Test fun expandDuringTravel() = realRun(true, false)
  @Test fun combinedClickableDuringFade() = realRun(false, true)
  @Test fun expandDuringFade() = realRun(true, true)

  @OptIn(ExperimentalComposeUiApi::class, ExperimentalTestApi::class)
  private fun textFields(reduced: Boolean) {
    val requesters = listOf("A", "B", "overlay", "outside").associateWith { FocusRequester() }
    val focused = mutableSetOf<String>()
    @Composable fun field(name: String) {
      BasicTextField(
        value = name,
        onValueChange = { events += name },
        modifier = Modifier.size(110.dp, 48.dp).testTag(name)
          .focusRequester(requesters.getValue(name))
          .onFocusChanged { if (it.isFocused) focused.add(name) else focused.remove(name) },
        singleLine = true, // Tab sposta il focus invece di scrivere una tabulazione.
      )
    }
    ui.setContent {
      val input = LocalInputModeManager.current
      SideEffect { input.requestInputMode(InputMode.Keyboard) }
      state = rememberFluidDistortionWaveState()
      FluidMotionPolicyProvider(FluidMotionPolicy(if (reduced) 0f else 1f)) {
        Column {
          FluidDistortionWave(
            state, Modifier.size(240.dp),
            revealedContent = { field("B") },
            overlay = { Box(Modifier.align(Alignment.BottomCenter)) { field("overlay") } },
          ) { field("A") }
          field("outside")
        }
      }
    }
    ui.waitForIdle()
    ui.mainClock.autoAdvance = false
    fun focus(name: String) {
      ui.runOnIdle { assertTrue(name, requesters.getValue(name).requestFocus()) }
      ui.frames(3)
      assertEquals(setOf(name), focused)
    }
    fun tab() {
      ui.onRoot().performKeyInput { pressKey(Key.Tab) }
      ui.frames(3)
    }
    val a = if (reduced) 0.25f else 0.09f
    val b = 0.65f
    seek(a)
    focus("A")
    seek(if (reduced) b else 0.20f)
    ui.onNodeWithTag("A").assertDoesNotExist()
    assertFalse("A ancora attiva $focused", "A" in focused)
    if (focused.isEmpty()) tab()
    assertEquals(setOf(if (reduced) "B" else "overlay"), focused)
    ui.runOnIdle { assertFalse(requesters.getValue("A").requestFocus()) }
    seek(b)
    focus("B")
    seek(if (reduced) a else 0.20f)
    ui.onNodeWithTag("B").assertDoesNotExist()
    // In modalità tastiera Compose può aver già assegnato il focus alla prima fermata visibile.
    assertFalse("B ancora attiva $focused", "B" in focused)
    if (focused.isEmpty()) tab()
    assertEquals(setOf(if (reduced) "A" else "overlay"), focused)
    ui.runOnIdle { assertFalse(requesters.getValue("B").requestFocus()) }
    tab()
    assertEquals(setOf(if (reduced) "overlay" else "outside"), focused)
    for (name in listOf("overlay", "outside")) {
      focus(name)
      for (p in listOf(a, 0.20f, 0.50f, b, 0.2f, a)) {
        seek(p)
        assertEquals("$name a $p", setOf(name), focused)
      }
    }
    if (reduced) {
      focus("A")
      seek(0.5f)
      ui.onNodeWithTag("B").assertExists()
      assertTrue(state.targetRevealed)
      assertFalse(focused.contains("A"))
      focus("B")
      ui.runOnIdle { state.reverse() }
      ui.frames(6)
      ui.recordWaveFrame()
      ui.waitForIdle()
      assertFalse(focused.contains("B"))
    }
    assertTrue("scritture inattese $events", events.isEmpty())
  }

  @Test fun textFocusAndTab() = textFields(false)
  @Test fun textFocusAndTabDuringReducedMotion() = textFields(true)
}

@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.antigravity.fluidengine.sample

import android.graphics.RenderNode
import androidx.activity.ComponentActivity
import androidx.compose.animation.animateBounds
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWave
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWaveState
import dev.antigravity.fluidengine.ui.fluid.FluidPressFeedback
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDistortionWaveState
import java.util.IdentityHashMap
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** animateBounds può posare due altezze nello stesso passo. Conta il ruolo al disegno. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class DistortionWavePresentedTest {
  @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
  private lateinit var wave: FluidDistortionWaveState
  private var details by mutableStateOf(false)
  private var compact by mutableStateOf(false)
  private val focus = FocusRequester()
  private var focused = false
  private val actions = mutableListOf<String>()
  private val painted = mutableListOf<Int>()
  private val host get() = ui.onNodeWithTag("host")
  private val spot = Offset(210f, 41f)

  private data class Case(val progress: Float, val delay: Int, val height: Int, val visible: Boolean)

  private val cases = listOf(
    Case(0.325f, 7, 299, false),
    Case(0.325f, 8, 267, true),
    Case(0.325f, 9, 240, true),
    Case(0.3305f, 4, 382, false),
    Case(0.3305f, 5, 362, true),
    Case(0.3305f, 6, 333, true),
    Case(0.329f, 5, 362, false),
    Case(0.332f, 5, 362, true),
  )

  @Composable
  private fun face(name: String, fluid: Boolean) {
    val tap: () -> Unit = { actions += name }
    val hold: () -> Unit = { actions += "long$name" }
    Column(Modifier.fillMaxWidth().background(if (name == "A") Color.Green else Color.Blue)) {
      val button = Modifier.fillMaxWidth().height(40.dp).testTag(name)
      val m = if (name == "B") button.focusRequester(focus).onFocusChanged { focused = it.isFocused }.focusable() else button
      Box(
        if (fluid) m.fluidPressable(onClick = tap, onLongClick = hold, feedback = FluidPressFeedback.Expand)
        else m.combinedClickable(interactionSource = null, indication = null, onClick = tap, onLongClick = hold),
      )
      if (details) repeat(3) { Spacer(Modifier.height(40.dp)) }
      Spacer(Modifier.fillMaxWidth().height(40.dp).background(Color.Yellow))
    }
  }

  private fun step(direct: Boolean, change: () -> Unit = {}) {
    val sizes = IdentityHashMap<Any, Int>()
    var applies = 0
    val guard = Snapshot.registerApplyObserver { changed, _ ->
      if (++applies == 1024) fail("1024 applicazioni nello stesso passo")
      for (item in changed) {
        if (item !is MutableState<*> || Snapshot.withoutReadObservation { item.value } !is IntSize) continue
        val n = (sizes[item] ?: 0) + 1
        sizes[item] = n
        if (n == 128) {
          wave.reset()
          fail("128 cambi della stessa misura")
        }
      }
    }
    try {
      ui.runOnIdle(change)
      if (direct) ui.mainClock.advanceTimeByFrame() else ui.frames(1)
      val time = ui.mainClock.currentTime
      ui.waitForIdle()
      assertEquals(time, ui.mainClock.currentTime)
      assertTrue((sizes.values.maxOrNull() ?: 0) <= 8)
    } finally {
      guard.dispose()
    }
  }

  private fun exercise(direct: Boolean = false, focusOnly: Boolean = false, timer: Boolean = false, fluid: Boolean = false) {
    ui.setContent {
      LookaheadScope {
        wave = rememberFluidDistortionWaveState()
        Column(Modifier.width(300.dp).testTag("host")) {
          Box(
            Modifier.animateBounds(
              this@LookaheadScope, modifier = Modifier.height(if (compact) 80.dp else 200.dp),
              boundsTransform = { _, _ -> tween(300) },
            ),
          ) {
            val m = if (direct) Modifier else Modifier.drawBehind { painted += size.height.toInt() }
            FluidDistortionWave(wave, m.fillMaxWidth(), revealedContent = { face("B", fluid) }) { face("A", fluid) }
          }
          Spacer(Modifier.fillMaxWidth().height(48.dp).background(Color.Magenta).testTag("next"))
        }
      }
    }
    ui.waitForIdle()
    ui.mainClock.autoAdvance = false
    val failures = mutableListOf<String>()
    for ((p, delay, h, visible) in cases) {
      step(direct) {
        details = false
        compact = false
        wave.seekTo(p)
      }
      repeat(25) { step(direct) }
      actions.clear()
      val n = if (direct) delay + 1 else delay
      if (timer) {
        host.performTouchInput { down(spot) }
        repeat(30 - n) { step(direct) }
      }
      step(direct) { compact = true }
      repeat(n - 1) { step(direct) }
      if (focusOnly) ui.runOnIdle { assertTrue(focus.requestFocus()) }
      else if (!timer) host.performTouchInput { down(spot) }
      assertTrue(actions.isEmpty())
      painted.clear()
      step(direct) { details = true }
      val time = ui.mainClock.currentTime
      // Con il clock diretto rilasciare prima di qualsiasi lettura o cattura. Nell'altra
      // variante registrare il draw della finestra anche se il layer è stato riusato.
      if (!direct) ui.runOnIdle {
        val root = ui.activity.window.decorView
        val node = RenderNode("wave").apply { setPosition(0, 0, root.width, root.height) }
        val canvas = node.beginRecording()
        try { root.draw(canvas) } finally { node.endRecording() }
      }
      if (!timer && !focusOnly) host.performTouchInput { up() }
      val label = "p=$p dopo $n passi"
      assertEquals(label, h.toFloat(), ui.onNodeWithTag("next").fetchSemanticsNode().boundsInWindow.top, 0f)
      assertEquals(label, visible, ui.onAllNodesWithTag("B").fetchSemanticsNodes().isNotEmpty())
      assertTrue(ui.onAllNodesWithTag("A").fetchSemanticsNodes().isEmpty())
      if (!direct) assertEquals(label, listOf(h), painted)
      if (focusOnly && focused != visible) failures += "$label focus=$focused"
      if (timer) {
        // Nel caso coperto B può ricomparire subito. Il vecchio contatto deve restare annullato.
        repeat(4) { step(direct) }
        host.performTouchInput { up() }
      }
      val expected = if (focusOnly || !visible) emptyList() else listOf(if (timer) "longB" else "B")
      if (actions != expected) failures += "$label azioni=$actions attese=$expected"
      actions.clear()
      if (!timer) {
        if (visible) ui.onNodeWithTag("B").performSemanticsAction(SemanticsActions.OnClick)
        host.performTouchInput { down(spot); up() }
        assertEquals(label, if (visible) listOf("B", "B") else emptyList<String>(), actions)
        assertEquals(time, ui.mainClock.currentTime)
      }
    }
    assertTrue(failures.joinToString(), failures.isEmpty())
  }

  @Test(timeout = 90_000) fun tap() = exercise()
  @Test(timeout = 90_000) fun focusWithoutTouch() = exercise(focusOnly = true)
  @Test(timeout = 90_000) fun releaseBeforeCapture() = exercise(direct = true)
  @Test(timeout = 90_000) fun longPress() = exercise(timer = true)
  @Test(timeout = 90_000) fun longPressExpand() = exercise(timer = true, fluid = true)
}

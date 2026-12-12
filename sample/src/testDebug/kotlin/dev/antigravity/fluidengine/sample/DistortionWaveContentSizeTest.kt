package dev.antigravity.fluidengine.sample

import android.graphics.Color as Pixel
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWave
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWaveState
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDistortionWaveState
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Solo le facce leggono lo stato di espansione. Nessun aggiornamento dei vincoli dal genitore. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class DistortionWaveContentSizeTest {
  @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
  private lateinit var wave: FluidDistortionWaveState
  private var expanded by mutableStateOf(false)
  private var area = IntSize.Zero
  private val hits = mutableListOf<String>()
  private val focus = mutableSetOf<String>()
  private val requests = listOf("A", "B").associateWith { FocusRequester() }
  private var born = 0
  private var disposed = 0

  @Composable
  private fun card(face: String) {
    Column(Modifier.fillMaxWidth().background(Color.White)) {
      BasicText("Concerto", Modifier.height(40.dp))
      if (expanded) repeat(3) { BasicText("Dettaglio $it", Modifier.height(40.dp)) }
      BasicText(
        "Prenota",
        Modifier.fillMaxWidth().height(40.dp).background(Color.Yellow).testTag("book")
          .clickable(interactionSource = null, indication = null) { hits += face },
      )
    }
  }

  private fun mountCard(reduced: Boolean, lookahead: Boolean = false) {
    @Composable fun scene() {
      wave = rememberFluidDistortionWaveState()
      FluidMotionPolicyProvider(FluidMotionPolicy(if (reduced) 0f else 1f)) {
        Column(Modifier.width(300.dp)) {
          Spacer(Modifier.height(40.dp))
          FluidDistortionWave(
            wave, Modifier.fillMaxWidth().onSizeChanged { area = it }, revealedContent = { card("B") },
          ) { card("A") }
          Spacer(Modifier.fillMaxWidth().height(48.dp).background(Color.Magenta).testTag("next"))
        }
      }
    }
    ui.setContent { if (lookahead) LookaheadScope { scene() } else scene() }
    ui.waitForIdle()
    ui.mainClock.autoAdvance = false
  }

  private fun resizeCard(open: Boolean, face: String?) {
    ui.runOnIdle { expanded = open }
    ui.frames(1)
    val h = if (open) 400 else 160
    assertEquals(IntSize(600, h), area)
    assertEquals(80f + h, ui.onNodeWithTag("next").fetchSemanticsNode().boundsInWindow.top, 0f)
    val image = ui.windowImage(ui.activity.window.decorView)
    try {
      assertEquals(Pixel.MAGENTA, image.getPixel(510, 80 + h))
      if (face != null) {
        val color = image.getPixel(510, 79 + h)
        assertTrue(Pixel.alpha(color) == 255 && Pixel.red(color) >= 252 && Pixel.green(color) >= 252 && Pixel.blue(color) == 0)
      }
    } finally {
      image.recycle()
    }
    if (face != null) {
      val book = ui.onNodeWithTag("book").assertIsDisplayed()
      assertEquals(h.toFloat(), book.fetchSemanticsNode().boundsInWindow.top, 0f)
      hits.clear()
      book.performSemanticsAction(SemanticsActions.OnClick)
      book.performTouchInput { click(center) }
      assertEquals(listOf(face, face), hits)
    }
  }

  @Test fun expandingRowsMoveTheSiblingOnBothFaces() {
    mountCard(reduced = false)
    for (p in listOf(0f, 0.25f, 1f)) {
      ui.runOnIdle { wave.seekTo(p) }
      ui.frames(4)
      // Durante l'incrocio della lente nessuna delle due facce deve ricevere il tocco.
      val face = when (p) {
        0f -> "A"
        1f -> "B"
        else -> null
      }
      repeat(2) {
        resizeCard(true, face)
        resizeCard(false, face)
      }
      if (face == null) assertTrue(ui.onAllNodesWithTag("book").fetchSemanticsNodes().isEmpty())
    }
  }

  @Test fun wrappingDuringFadeAndLookahead() {
    mountCard(reduced = true, lookahead = true)
    ui.runOnIdle { wave.seekTo(0.25f) }
    ui.frames(4)
    resizeCard(true, "A")
    resizeCard(false, "A")
    ui.runOnIdle { wave.reveal() }
    ui.frames(2)
    repeat(8) { resizeCard(it % 2 == 0, null) }
    assertTrue(wave.isRunning && wave.progress > 0.5f)
  }

  @Composable
  private fun panel(name: String, vertical: Boolean) {
    remember { ++born }
    DisposableEffect(Unit) { onDispose { disposed++ } }
    val length = if (expanded) 2048.5.dp else 350.dp
    val dims = if (vertical) Modifier.size(240.dp, length) else Modifier.size(length, 240.dp)
    Box(
      dims.background(if (name == "A") Color.Green else Color.Blue).testTag(name)
        .focusRequester(requests.getValue(name))
        .onFocusChanged { if (it.isFocused) focus.add(name) else focus.remove(name) }.focusable()
        .clickable(interactionSource = null, indication = null) { hits += name },
    )
  }

  private fun switchPath(vertical: Boolean) {
    expanded = true
    ui.setContent {
      wave = rememberFluidDistortionWaveState()
      Box(Modifier.size(215.dp).clipToBounds().testTag("window").wrapContentSize(Alignment.TopStart, unbounded = true)) {
        FluidDistortionWave(wave, Modifier.onSizeChanged { area = it }, revealedContent = { panel("B", vertical) }) {
          panel("A", vertical)
        }
      }
    }
    ui.waitForIdle()
    ui.mainClock.autoAdvance = false
    ui.runOnIdle { wave.seekTo(0.45f) }
    ui.frames(4)
    ui.runOnIdle { assertTrue(requests.getValue("A").requestFocus()) }
    for (large in listOf(false, true, false, true)) {
      ui.runOnIdle { expanded = large }
      val length = if (large) 4097 else 700
      val name = if (large) "A" else "B"
      val other = if (large) "B" else "A"
      for (ticks in listOf(1, 16)) {
        ui.frames(ticks)
        val time = ui.mainClock.currentTime
        assertEquals(if (vertical) IntSize(480, length) else IntSize(length, 480), area)
        val image = ui.windowImage(ui.activity.window.decorView)
        val pixel = image.getPixel(220, 220)
        image.recycle()
        assertEquals(255, Pixel.alpha(pixel))
        assertEquals(0, Pixel.red(pixel))
        assertEquals(if (large) 140f else 0f, Pixel.green(pixel).toFloat(), 2f)
        assertEquals(if (large) 115f else 255f, Pixel.blue(pixel).toFloat(), 2f)
        assertFalse(other in focus)
        assertTrue(ui.onAllNodesWithTag(other).fetchSemanticsNodes().isEmpty())
        ui.runOnIdle {
          assertFalse(requests.getValue(other).requestFocus())
          assertTrue(requests.getValue(name).requestFocus())
        }
        hits.clear()
        ui.onNodeWithTag(name).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(time, ui.mainClock.currentTime)
        ui.onNodeWithTag("window").performTouchInput { click(center) }
        assertEquals(listOf(name, name), hits)
        assertEquals(2, born)
        assertEquals(0, disposed)
      }
    }
  }

  @Test fun widthAloneChangesTheRecipient() = switchPath(vertical = false)
  @Test fun heightAloneChangesTheRecipient() = switchPath(vertical = true)

  @Test fun nestedContentMeasuresAndPlacesOnceAtRest() {
    var measures = 0
    var placements = 0
    @Composable fun nested(depth: Int) {
      if (depth > 0) FluidDistortionWave(rememberFluidDistortionWaveState()) { nested(depth - 1) }
      else Spacer(Modifier.layout { child, limits ->
        measures++
        val item = child.measure(limits)
        layout(160, if (expanded) 400 else 160) {
          placements++
          item.place(0, 0)
        }
      })
    }
    ui.setContent { Box(Modifier.size(300.dp)) { Box(Modifier.onSizeChanged { area = it }) { nested(3) } } }
    ui.waitForIdle()
    ui.mainClock.autoAdvance = false
    repeat(4) {
      measures = 0
      placements = 0
      ui.runOnIdle { expanded = !expanded }
      ui.frames(1)
      val tick = ui.mainClock.currentTime
      ui.waitForIdle()
      assertEquals(tick, ui.mainClock.currentTime)
      assertEquals("misure $measures, pose $placements", IntSize(160, if (expanded) 400 else 160), area)
      assertEquals(1, placements)
      assertTrue("misure della foglia $measures", measures in 1..2)
    }
    measures = 0
    placements = 0
    ui.frames(100)
    assertEquals(0, measures)
    assertEquals(0, placements)
  }
}

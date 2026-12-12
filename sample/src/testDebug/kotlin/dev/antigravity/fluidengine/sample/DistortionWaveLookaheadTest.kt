@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.antigravity.fluidengine.sample

import android.graphics.Color as Pixel
import androidx.activity.ComponentActivity
import androidx.compose.animation.animateBounds
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWave
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWaveState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDistortionWaveState
import java.util.IdentityHashMap
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** La destinazione di una transizione dei limiti può essere diversa dalla superficie sullo schermo. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class DistortionWaveLookaheadTest {
  @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
  private lateinit var wave: FluidDistortionWaveState
  private var predicted by mutableIntStateOf(400)
  private var current by mutableIntStateOf(400)
  private var wide by mutableStateOf(false)
  private var compact by mutableStateOf(false)
  private var area = IntSize.Zero
  private val actions = mutableListOf<String>()
  private val focus = mutableSetOf<String>()
  private val controls = listOf("A", "B", "O").associateWith { FocusRequester() }
  private val host get() = ui.onNodeWithTag("host")
  private var created = 0
  private var disposed = 0

  // Non lasciare che una regressione alterni due IntSize all'infinito durante lo stesso passo.
  private fun tick(change: () -> Unit = {}): Int {
    val counts = IdentityHashMap<Any, Int>()
    var applies = 0
    val guard = Snapshot.registerApplyObserver { changed, _ ->
      applies++
      for (item in changed) {
        if (item !is MutableState<*> || Snapshot.withoutReadObservation { item.value } !is IntSize) continue
        val count = (counts[item] ?: 0) + 1
        counts[item] = count
        if (count == 128) {
          wave.reset()
          fail("128 cambi della stessa misura in un tick")
        }
      }
      if (applies == 1024) {
        wave.reset()
        fail("1024 notifiche in un tick")
      }
    }
    try {
      ui.runOnIdle(change)
      ui.frames(1)
      val t = ui.mainClock.currentTime
      ui.waitForIdle()
      assertEquals(t, ui.mainClock.currentTime)
      val peak = counts.values.maxOrNull() ?: 0
      assertTrue("misura aggiornata $peak volte", peak <= 8)
      return peak
    } finally {
      guard.dispose()
    }
  }

  @Composable
  private fun Control(name: String, modifier: Modifier) {
    remember { ++created }
    DisposableEffect(Unit) { onDispose { disposed++ } }
    val color = when (name) {
      "A" -> Color.Green
      "B" -> Color.Blue
      else -> Color.Yellow
    }
    Box(
      modifier.background(color).testTag(name).focusRequester(controls.getValue(name))
        .onFocusChanged { if (it.isFocused) focus.add(name) else focus.remove(name) }.focusable()
        .clickable(interactionSource = null, indication = null) { actions += name },
    )
  }

  @Composable
  private fun Scene(wrapping: Boolean) {
    @Composable fun plate(name: String) {
      Control(name, if (wrapping) Modifier.width(if (wide) 2048.5.dp else 350.dp).height(240.dp) else Modifier.fillMaxSize())
    }
    FluidDistortionWave(
      wave, (if (wrapping) Modifier else Modifier.fillMaxSize()).onSizeChanged { area = it },
      revealedContent = { plate("B") }, overlay = { Control("O", Modifier.size(20.dp)) },
    ) { plate("A") }
  }

  private fun mount(wrapping: Boolean = false, horizontal: Boolean = false) {
    if (horizontal) {
      predicted = 4097
      current = 4097
    }
    ui.setContent {
      LookaheadScope {
        wave = rememberFluidDistortionWaveState()
        Layout(
          modifier = Modifier.size(220.dp).clipToBounds().testTag("host"),
          content = { Scene(wrapping) },
        ) { children, _ ->
          val length = if (isLookingAhead) predicted else current
          val limits = when {
            wrapping -> Constraints(0, if (isLookingAhead) 700 else 4097, 480, 480)
            horizontal -> Constraints.fixed(length, 480)
            else -> Constraints.fixed(600, length)
          }
          val child = children.single().measure(limits)
          layout(440, 440) { child.place(0, 0) }
        }
      }
    }
    ui.waitForIdle()
    ui.mainClock.autoAdvance = false
  }

  private fun seek(p: Float) {
    tick { wave.seekTo(p) }
    repeat(3) { tick() }
  }

  private fun pixel(): Int {
    val frame = ui.windowImage(ui.activity.window.decorView)
    return try {
      assertEquals(Pixel.YELLOW, frame.getPixel(12, 12))
      frame.getPixel(220, 120).also { assertEquals(255, Pixel.alpha(it)) }
    } finally {
      frame.recycle()
    }
  }

  private fun checkInput(face: String?) {
    val now = ui.mainClock.currentTime
    val tags = controls.keys.filter { ui.onAllNodesWithTag(it).fetchSemanticsNodes().isNotEmpty() }
    assertEquals(listOfNotNull(face, "O"), tags)
    assertTrue(actions.isEmpty())
    ui.runOnIdle {
      for (name in listOf("A", "B")) assertEquals(name == face, controls.getValue(name).requestFocus())
    }
    if (face != null) ui.onNodeWithTag(face).performSemanticsAction(SemanticsActions.OnClick)
    host.performTouchInput {
      down(Offset(130f, 100f))
      up()
      down(Offset(12f, 12f))
      up()
    }
    assertEquals(listOfNotNull(face, face, "O"), actions)
    assertEquals(now, ui.mainClock.currentTime)
    actions.clear()
  }

  @Test fun firstShieldAfterContentGrows() {
    mount(wrapping = true)
    seek(0.45f)
    assertEquals(IntSize(700, 480), area)
    assertEquals(Pixel.BLUE, pixel())
    checkInput("B")
    ui.runOnIdle { assertTrue(controls.getValue("B").requestFocus()) }
    host.performTouchInput { down(center) }
    tick { wide = true }
    assertEquals(IntSize(4097, 480), area)
    val color = pixel()
    assertEquals(140f, Pixel.green(color).toFloat(), 2f)
    assertEquals(115f, Pixel.blue(color).toFloat(), 2f)
    assertFalse("B" in focus)
    host.performTouchInput { up() }
    checkInput("A")
    tick { wide = false }
    assertEquals(Pixel.BLUE, pixel())
    checkInput("B")
    assertEquals(3, created)
    assertEquals(0, disposed)
  }

  @Test fun forecastAloneCannotChangeTheLensOrItsRecipient() {
    mount()
    seek(0.325f)
    val before = pixel()
    tick { predicted = 160 }
    assertEquals(IntSize(600, 400), area)
    assertEquals(before, pixel())
    checkInput(null)
    tick { current = 160 }
    assertEquals(IntSize(600, 160), area)
    checkInput("B")
    tick { current = 400 }
    assertEquals(before, pixel())
    checkInput(null)
    repeat(16) { assertEquals(0, tick()) }
  }

  @Test fun predictedLensDoesNotReplaceActualTiles() {
    mount(horizontal = true)
    seek(0.45f)
    val before = pixel()
    tick { predicted = 700 }
    assertEquals(IntSize(4097, 480), area)
    assertEquals(before, pixel())
    checkInput("A")
    tick { current = 700 }
    assertEquals(Pixel.BLUE, pixel())
    checkInput("B")
    tick { predicted = 4097 }
    assertEquals(Pixel.BLUE, pixel())
    checkInput("B")
  }

  @Test fun addingRowsDuringBoundsContractionMeasuresTheShieldBeforePlacingIt() {
    var details by mutableStateOf(false)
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
            @Composable fun rows(name: String) {
              Column(Modifier.fillMaxWidth()) {
                Control(name, Modifier.fillMaxWidth().height(80.dp))
                if (details) repeat(3) { Spacer(Modifier.height(40.dp)) }
              }
            }
            FluidDistortionWave(
              wave, Modifier.fillMaxWidth().onSizeChanged { area = it },
              revealedContent = { rows("B") }, overlay = { Control("O", Modifier.size(20.dp)) },
            ) { rows("A") }
          }
        }
      }
    }
    ui.waitForIdle()
    ui.mainClock.autoAdvance = false
    seek(0.325f)
    assertEquals(IntSize(600, 160), area)
    checkInput("B")
    tick { compact = true }
    tick { details = true }
    assertEquals(IntSize(600, 400), area)
    ui.recordWaveFrame()
    checkInput(null)
    repeat(24) { tick() }
    assertEquals(IntSize(600, 160), area)
    checkInput("B")
  }

  @Test fun animateBoundsCanShrinkAndExpandWhileTheLensIsPaused() {
    ui.setContent {
      LookaheadScope {
        wave = rememberFluidDistortionWaveState()
        Column(Modifier.width(300.dp).testTag("host")) {
          Box(
            Modifier.animateBounds(
              this@LookaheadScope, modifier = Modifier.height(if (compact) 80.dp else 200.dp),
              boundsTransform = { _, _ -> tween(300) },
            ),
          ) { Scene(wrapping = false) }
          Spacer(Modifier.fillMaxWidth().height(40.dp).background(Color.Magenta))
        }
      }
    }
    ui.waitForIdle()
    ui.mainClock.autoAdvance = false
    seek(0.325f)
    for (shrink in listOf(true, false)) {
      val heights = mutableListOf<Int>()
      repeat(25) { step ->
        tick { if (step == 0) compact = shrink }
        heights += area.height
        assertEquals(0.325f, wave.progress, 0f)
      }
      assertEquals(if (shrink) 400 else 160, heights.first())
      assertEquals(if (shrink) 160 else 400, heights.last())
      assertTrue(heights.distinct().size > 8)
      assertTrue(heights.zipWithNext().all { (a, b) -> if (shrink) a >= b else a <= b })
      repeat(16) { assertEquals(0, tick()) }
    }
    assertEquals(3, created)
    assertEquals(0, disposed)
  }
}

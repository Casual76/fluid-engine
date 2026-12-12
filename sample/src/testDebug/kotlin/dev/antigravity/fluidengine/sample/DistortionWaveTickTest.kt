package dev.antigravity.fluidengine.sample

import android.graphics.Rect
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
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

/** La misura cambia senza ricomporre il genitore. Un tick di ritardo basta a perdere la miscela,
 * consegnare un click al vecchio controllo o lasciar scadere il suo timer. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class DistortionWaveTickTest {
  @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
  private lateinit var wave: FluidDistortionWaveState
  private var size by mutableStateOf(IntSize(4097, 480))
  private val clips = mutableListOf<Pair<String, Rect>>()
  private val events = mutableListOf<String>()
  private val nodes = listOf("A", "B", "O")
  private val requests = nodes.associateWith { FocusRequester() }
  private val focused = mutableSetOf<String>()
  private var created = 0
  private var disposed = 0
  private var commits = 0
  private val host get() = ui.onNodeWithTag("host")

  @Composable
  private fun Face(name: String, fluid: Boolean) {
    remember { ++created }
    DisposableEffect(Unit) { onDispose { disposed++ } }
    SideEffect { commits++ }
    val shape = if (name == "O") Modifier.size(20.dp) else Modifier.fillMaxSize()
    val base = shape.drawBehind {
      if (name != "O") clips += name to drawContext.canvas.nativeCanvas.clipBounds
      drawRect(Color.Red)
      drawRect(when (name) {
        "A" -> Color.Green
        "B" -> Color.Blue
        else -> Color.Yellow
      })
    }.testTag(name).focusRequester(requests.getValue(name))
      .onFocusChanged { if (it.isFocused) focused.add(name) else focused.remove(name) }.focusable()
    val tap: () -> Unit = { events += name }
    val long: () -> Unit = { events += "long$name" }
    Box(if (fluid && name != "O") {
      base.fluidPressable(onClick = tap, onLongClick = long, feedback = FluidPressFeedback.Expand)
    } else {
      base.combinedClickable(interactionSource = null, indication = null, onClick = tap, onLongClick = long)
    })
  }

  private fun mount(reduced: Boolean = false, fluid: Boolean = false, loose: Boolean = false) {
    ui.setContent {
      wave = rememberFluidDistortionWaveState()
      FluidMotionPolicyProvider(FluidMotionPolicy(if (reduced) 0f else 1f)) {
        Layout(
          modifier = Modifier.size(256.dp, 216.dp).background(Color.Black).clipToBounds().testTag("host"),
          content = {
            FluidDistortionWave(
              wave, if (loose) Modifier else Modifier.fillMaxSize(),
              revealedContent = { Face("B", fluid) }, overlay = { Face("O", fluid) },
            ) { Face("A", fluid) }
          },
        ) { children, _ ->
          val constraints = if (loose) Constraints(maxWidth = size.width, maxHeight = size.height)
            else Constraints.fixed(size.width, size.height)
          val child = children.single().measure(constraints)
          layout(512, 432) { child.place(0, 0) }
        }
      }
    }
    ui.waitForIdle()
    ui.mainClock.autoAdvance = false
  }

  private fun start(p: Float, area: IntSize = IntSize(4097, 480)) {
    ui.runOnIdle { size = area; wave.seekTo(p) }
    ui.frames(4)
    events.clear()
  }

  private fun tick(area: IntSize) {
    clips.clear()
    ui.runOnIdle { size = area }
    ui.frames(1)
    ui.recordWaveFrame()
  }

  private fun semantics() = nodes.filter { ui.onAllNodesWithTag(it).fetchSemanticsNodes().isNotEmpty() }

  private fun moving(reduced: Boolean) {
    mount(reduced)
    val wide = IntSize(4200, 480)
    val pairs = listOf(
      wide to wide,
      IntSize(520, 4200) to IntSize(520, 4200),
      IntSize(8192, 480) to IntSize(8192, 480),
      IntSize(8193, 480) to IntSize(8193, 480),
      IntSize(8192, 480) to IntSize(8193, 480),
      IntSize(10000, 480) to wide,
      IntSize(4500, 2001) to IntSize(4500, 2000),
      IntSize(4500, 2000) to IntSize(4500, 2001),
      IntSize(4096, 480) to IntSize(4097, 480),
    )
    for ((a, b) in pairs) {
      // La lente parte con il suo orologio anche se al terzo tick la misura richiede la dissolvenza.
      val lens = !reduced && a.width == 4096
      val starts = if (lens) listOf(0.499f, 0.501f) else listOf(0.48f, 0.52f, 0.44666666f)
      for (from in starts) {
        start(from, a)
        ui.runOnIdle { if (from > 0.5f) wave.reverse() else wave.reveal() }
        ui.frames(2)
        tick(b)
        val p = wave.progress
        if (from < 0.48f) assertEquals(0.5f, p, 0f) else assertEquals(from < 0.5f, p > 0.5f)
        val (w, h) = b
        val cut = maxOf(w, h) > 8192 || w.toLong() * h > 9_000_000L
        val front = if (p >= 0.5f) "B" else "A"
        val fraction = if (!cut) p else if (front == "B") 1f else 0f
        val image = ui.windowImage(ui.activity.window.decorView)
        val rgb = image.getPixel(320, 300)
        image.recycle()
        val at = "$a → $b, p=$p, $clips"
        assertEquals(at, 0, android.graphics.Color.red(rgb))
        assertEquals(at, 255f * fraction, android.graphics.Color.blue(rgb).toFloat(), 2f)
        assertEquals(at, 255f * (1f - fraction), android.graphics.Color.green(rgb).toFloat(), 2f)
        val expected = buildList {
          if (cut) add(front to Rect(0, 0, w, h))
          else {
            add((if (front == "B") "A" else "B") to Rect(0, 0, w, h))
            for (y in 0 until h step 2048) for (x in 0 until w step 2048) {
              add(front to Rect(x, y, minOf(x + 2048, w), minOf(y + 2048, h)))
            }
          }
        }
        assertEquals(at, expected, clips)
        assertEquals(at, listOf(front, "O"), semantics())
      }
    }
    assertEquals(3, created)
    assertEquals(0, disposed)
  }

  @Test fun movingFade() = moving(false)
  @Test fun movingReducedFade() = moving(true)

  private fun holding(fluid: Boolean, timer: Boolean) {
    mount(fluid = fluid)
    for (wait in if (timer) listOf(28, 29, 30) else listOf(2)) {
      start(0.25f)
      host.performTouchInput { down(center) }
      ui.frames(wait)
      assertTrue(events.isEmpty())
      tick(IntSize(4096, 480))
      if (timer) ui.frames(4)
      host.performTouchInput { up() }
      ui.frames(2)
      assertTrue("A coperta dopo $wait tick $events", events.isEmpty())
      host.performTouchInput { click(center); click(Offset(12f, 12f)) }
      ui.frames(2)
      assertEquals(listOf("O"), events)
      tick(IntSize(4097, 480))
      host.performTouchInput { click(center) }
      ui.frames(2)
      assertEquals(listOf("O", "A"), events)
    }
    start(0.25f)
    host.performTouchInput { down(center) }
    tick(IntSize(4096, 480))
    tick(IntSize(4097, 480))
    ui.frames(42)
    host.performTouchInput { up() }
    ui.frames(2)
    assertTrue(events.isEmpty())
    assertEquals(3, created)
    assertEquals(0, disposed)
  }

  @Test fun firstUpCombined() = holding(false, false)
  @Test fun firstUpExpand() = holding(true, false)
  @Test fun timerCombined() = holding(false, true)
  @Test fun timerExpand() = holding(true, true)

  @Test fun steadyAnimationLeavesChildCompositionsAlone() {
    mount()
    start(0.15f, IntSize(4200, 480))
    ui.runOnIdle { wave.reveal() }
    ui.frames(3)
    val initial = commits
    ui.frames(10)
    assertTrue(wave.progress > 0.5f)
    assertTrue(wave.isRunning)
    assertEquals(initial, commits)
  }

  @Test fun firstSemanticsAndFocus() = semanticsAndFocus(loose = false)
  @Test fun firstSemanticsAndFocusWhenWrapping() = semanticsAndFocus(loose = true)

  private fun semanticsAndFocus(loose: Boolean) {
    mount(loose = loose)
    for ((p, width) in listOf(0.45f to 700, 0.20f to 700, 0.25f to 4096)) {
      start(p)
      ui.runOnIdle { assertTrue(requests.getValue("A").requestFocus()) }
      ui.frames(2)
      tick(IntSize(width, 480))
      val exposed = semantics()
      if ("A" in exposed) ui.onNodeWithTag("A").performSemanticsAction(SemanticsActions.OnClick)
      assertTrue("azione sulla faccia coperta $events", events.isEmpty())
      assertEquals(if (p == 0.45f) listOf("B", "O") else listOf("O"), exposed)
      assertFalse("A" in focused)
      ui.runOnIdle {
        assertFalse(requests.getValue("A").requestFocus())
        assertEquals(p == 0.45f, requests.getValue("B").requestFocus())
      }
      tick(IntSize(4097, 480))
      assertEquals(listOf("A", "O"), semantics())
      ui.runOnIdle { assertTrue(requests.getValue("A").requestFocus()) }
      ui.onNodeWithTag("A").performSemanticsAction(SemanticsActions.OnClick)
      assertEquals(listOf("A"), events)
    }
    assertEquals(3, created)
    assertEquals(0, disposed)
  }
}

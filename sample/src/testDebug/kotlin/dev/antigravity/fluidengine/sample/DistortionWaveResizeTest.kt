package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.Rect
import android.graphics.RenderNode
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Constraints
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

/** Solo il genitore legge la misura, in layout. Il primo disegno non può aspettare una ricomposizione. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class DistortionWaveResizeTest {
  @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
  private lateinit var wave: FluidDistortionWaveState
  private var bounds by mutableStateOf(IntSize(700, 480))
  private val draws = mutableListOf<Pair<Boolean, Rect>>()
  private val live = mutableSetOf<Boolean>()
  private val pressed = mutableListOf<Boolean>()
  private val requester = FocusRequester()
  private var focused = false
  private var started = 0

  @Composable
  private fun face(second: Boolean) {
    remember { ++started }
    DisposableEffect(second) {
      live += second
      onDispose { live -= second }
    }
    val focus = if (second) Modifier else Modifier
      .focusRequester(requester).onFocusChanged { focused = it.isFocused }.focusable()
    // Nessuna tinta di pressione sopra i colori di prova.
    Box(
      focus.fillMaxSize().drawBehind {
        draws += second to drawContext.canvas.nativeCanvas.clipBounds
        drawRect(Color.Red)
        drawRect(if (second) Color.Blue else Color.Green)
      }.clickable(interactionSource = null, indication = null) { pressed += second },
    )
  }

  private fun mount(reduced: Boolean, loose: Boolean = false) {
    ui.setContent {
      wave = rememberFluidDistortionWaveState()
      FluidMotionPolicyProvider(FluidMotionPolicy(if (reduced) 0f else 1f)) {
        Layout(
          modifier = Modifier.size(256.dp, 216.dp).background(Color.Black).clipToBounds().testTag("viewport"),
          content = {
            FluidDistortionWave(
              state = wave,
              modifier = if (loose) Modifier else Modifier.fillMaxSize(),
              revealedContent = { face(true) },
            ) { face(false) }
          },
        ) { children, _ ->
          val (w, h) = bounds
          val constraints = if (loose) Constraints(maxWidth = w, maxHeight = h) else Constraints.fixed(w, h)
          val child = children.single().measure(constraints)
          layout(512, 432) { child.place(0, 0) }
        }
      }
    }
    ui.waitForIdle()
    ui.mainClock.autoAdvance = false
    assertEquals(setOf(false), live)
  }

  // Registriamo la finestra piccola, senza creare immagini della superficie intera.
  private fun pixel(): Int = ui.runOnIdle {
    val root = ui.activity.window.decorView
    val node = RenderNode("viewport").apply { setPosition(0, 0, root.width, root.height) }
    val canvas = node.beginRecording()
    try { root.draw(canvas) } finally { node.endRecording() }
    val render = HardwareRenderer::class.java.getDeclaredMethod(
      "createHardwareBitmap", RenderNode::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
    )
    val hw = render.invoke(null, node, node.width, node.height) as Bitmap
    val image = hw.copy(Bitmap.Config.ARGB_8888, false)
    try { image.getPixel(320, 300) } finally {
      image.recycle()
      hw.recycle()
    }
  }

  private fun change(size: IntSize, p: Float, reference: Int? = null) {
    val (w, h) = size
    val second = p >= 0.5f
    val cut = maxOf(w, h) > 8192 || w.toLong() * h > 9_000_000L
    val full = Rect(0, 0, w, h)
    val expected = buildList {
      if (!cut) add(!second to full)
      if (cut || maxOf(w, h) <= 4096) {
        add(second to full)
      } else {
        for (y in 0 until h step 2048) for (x in 0 until w step 2048) {
          add(second to Rect(x, y, minOf(w, x + 2048), minOf(h, y + 2048)))
        }
      }
    }
    val fraction = if (!cut) p else if (second) 1f else 0f
    ui.runOnIdle { bounds = size }
    repeat(2) { tick ->
      draws.clear()
      ui.frames(1)
      val rgb = pixel()
      val at = "$size p=$p frame=$tick disegni=$draws"
      if (reference != null) {
        assertEquals(at, reference, rgb)
        if (tick == 0) assertTrue(at, draws.isNotEmpty())
        assertTrue(at, draws.size <= 2 && draws.all { it.second == full })
      } else {
        assertEquals(at, 0, android.graphics.Color.red(rgb))
        assertEquals(at, 255f * fraction, android.graphics.Color.blue(rgb).toFloat(), 2f)
        assertEquals(at, 255f * (1f - fraction), android.graphics.Color.green(rgb).toFloat(), 2f)
        if (tick == 0 || draws.isNotEmpty()) assertEquals(at, expected, draws)
      }
    }
  }

  @Test fun firstDrawOnEachSideOfTheLimits() {
    mount(true)
    val limits = listOf(
      IntSize(4096, 480) to IntSize(4097, 480),
      IntSize(8192, 480) to IntSize(8193, 480),
      IntSize(4500, 2000) to IntSize(4500, 2001),
      IntSize(4200, 480) to IntSize(10000, 480),
    )
    for ((a, b) in limits) for (vertical in listOf(false, true)) {
      fun orient(s: IntSize) = if (vertical) IntSize(s.height, s.width) else s
      for (p in listOf(0.25f, 0.50f, 0.75f)) {
        ui.runOnIdle { bounds = orient(a); wave.seekTo(p) }
        ui.frames(3)
        change(orient(b), p)
        change(orient(a), p)
      }
    }
  }

  @Test fun backToTheRealShaderOnFirstDraw() {
    mount(false)
    val small = IntSize(4096, 480)
    for (p in listOf(0.25f, 0.5f, 0.75f)) {
      ui.runOnIdle { bounds = small; wave.seekTo(p) }
      ui.frames(3)
      val before = pixel()
      change(IntSize(4097, 480), p)
      change(small, p, before)
    }
  }

  @Test fun changingPathDoesNotRestartTheClock() {
    mount(false)
    fun run(resize: Boolean, reverse: Boolean): List<Float> {
      ui.runOnIdle {
        bounds = IntSize(700, 480)
        wave.reset(reverse)
      }
      ui.frames(4)
      ui.runOnIdle { if (reverse) wave.reverse() else wave.reveal() }
      ui.frames(5)
      return listOf(4200, 10000, 4200, 700).flatMap { width ->
        if (resize) ui.runOnIdle { bounds = IntSize(width, 480) }
        List(4) {
          ui.frames(1)
          wave.progress
        }
      }
    }
    for (reverse in listOf(false, true)) {
      val steady = run(resize = false, reverse)
      assertNotEquals(steady.first(), steady.last())
      assertEquals(steady, run(resize = true, reverse))
    }
  }

  @Test fun looseConstraintsKeepFocusContactAndStateAcrossTheCut() {
    mount(true, loose = true)
    ui.runOnIdle { wave.seekTo(0.25f) }
    ui.frames(4)
    ui.runOnIdle { assertTrue(requester.requestFocus()) }
    ui.frames(2)
    ui.onNodeWithTag("viewport").performTouchInput { down(center) }
    for (width in listOf(4096, 4097, 8193, 8192, 4096)) {
      change(IntSize(width, 480), 0.25f)
      assertTrue(focused)
    }
    ui.onNodeWithTag("viewport").performTouchInput { up() }
    ui.frames(3)
    assertEquals(listOf(false), pressed)
    assertEquals(2, started)
    ui.runOnIdle { wave.reset(true) }
    ui.frames(5)
    assertEquals(setOf(true), live)
  }
}

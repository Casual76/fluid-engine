package dev.antigravity.fluidengine.sample.r40b1

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.RenderNode
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.LocalRouteMotionSignals
import dev.antigravity.fluidengine.ui.theme.rememberRouteMotionSignals
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R40-B1 · n. 13 (`engine-ui`) · `FluidScreen(isRefreshing = r, onRefresh = {})`: quando `isRefreshing` cambia da
 * codice (`false -> true` e `true -> false`) senza gesto del dito, la rotella entra ed esce dolcemente su più
 * fotogrammi, non lascia fotogrammi richiesti né ricomposizioni a riposo, e rispetta movimento ridotto /
 * `durationScale == 0f`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
class R40B1ScreenRefreshAnimationTest {

  private val warm = FluidGlassDiagnostics.warmUpEnabled

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    FluidGlassDiagnostics.warmUpEnabled = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = warm
  }

  private fun runScenario(
    reducedMotion: Boolean = false,
    systemScale: Float = 1f,
    body: Harness.() -> Unit,
  ) {
    val clock = BroadcastFrameClock()
    val scale = object : MotionDurationScale {
      var factor by mutableFloatStateOf(systemScale)
      override val scaleFactor: Float get() = factor
    }
    val scope = CoroutineScope(Dispatchers.Main.immediate + clock + scale)
    val recomposer = Recomposer(scope.coroutineContext)
    scope.launch { recomposer.runRecomposeAndApplyChanges() }
    val controller = Robolectric.buildActivity(ComponentActivity::class.java)
    val main = shadowOf(Looper.getMainLooper())
    val display = RenderNode("screen-refresh")
    try {
      val activity = controller.setup().get()
      val harness = Harness(clock, main, display, activity, reducedMotion)
      val content = ComposeView(activity)
      content.setParentCompositionContext(recomposer)
      content.setContent {
        FluidMotionPolicyProvider(FluidMotionPolicy(durationScale = if (harness.reducedMotion) 0f else 1f)) {
          FluidTheme(
            EngineSettings(
              themeMode = ThemeMode.LIGHT,
              dynamicColorEnabled = false,
              reducedMotion = harness.reducedMotion,
            ),
          ) {
            CompositionLocalProvider(LocalRouteMotionSignals provides rememberRouteMotionSignals()) {
              val density = LocalDensity.current
              val barTop = FluidScreenDefaults.topBarHeight()
              SideEffect {
                harness.compositions++
                harness.topBarHeightPx = with(density) { barTop.toPx().roundToInt() }
                harness.boxHalfPx = with(density) { 24.dp.toPx().roundToInt() }
              }
              FluidScreen(
                title = "Posta",
                isRefreshing = harness.isRefreshing,
                onRefresh = {},
              ) {
                items(10) { Spacer(Modifier.fillMaxWidth().height(56.dp)) }
              }
            }
          }
        }
      }
      activity.setContentView(content)
      repeat(12) { harness.tick() }
      harness.body()
      content.disposeComposition()
    } finally {
      display.discardDisplayList()
      controller.close()
      recomposer.cancel()
      scope.cancel()
      main.idle()
    }
  }

  private class Harness(
    val clock: BroadcastFrameClock,
    private val main: org.robolectric.shadows.ShadowLooper,
    private val display: RenderNode,
    private val activity: ComponentActivity,
    val reducedMotion: Boolean,
  ) {
    var isRefreshing by mutableStateOf(false)
    var compositions = 0
    var topBarHeightPx = 0
    var boxHalfPx = 48
    private var now = 1_000_000_000L
    private val stepNs = 16_666_667L

    fun tick(draw: Boolean = true) {
      now += stepNs
      Snapshot.sendApplyNotifications()
      main.idleFor(Duration.ofNanos(stepNs))
      Snapshot.sendApplyNotifications()
      main.idle()
      clock.sendFrame(now)
      Snapshot.sendApplyNotifications()
      if (draw) {
        val decor = activity.window.decorView
        display.setPosition(0, 0, decor.width, decor.height)
        val canvas = display.beginRecording()
        try { decor.draw(canvas) } finally { display.endRecording() }
      }
    }

    fun capture(): Bitmap {
      val decor = activity.window.decorView
      val image = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
      var result = -1
      PixelCopy.request(activity.window, image, { result = it }, Handler(Looper.getMainLooper()))
      main.idle()
      assertEquals(PixelCopy.SUCCESS, result)
      return image
    }

    fun spinnerInk(baseline: Bitmap): Double {
      val current = capture()
      return try {
        val cx = current.width / 2
        val left = (cx - boxHalfPx).coerceAtLeast(0)
        val right = (cx + boxHalfPx).coerceAtMost(current.width)
        val top = (topBarHeightPx - boxHalfPx).coerceAtLeast(0)
        val bottom = (topBarHeightPx + boxHalfPx).coerceAtMost(current.height)
        var sum = 0.0
        for (y in top until bottom) {
          for (x in left until right) {
            val a = baseline.getPixel(x, y)
            val b = current.getPixel(x, y)
            if (a != b) {
              sum += abs(AndroidColor.red(b) - AndroidColor.red(a)) +
                abs(AndroidColor.green(b) - AndroidColor.green(a)) +
                abs(AndroidColor.blue(b) - AndroidColor.blue(a))
            }
          }
        }
        sum / (255.0 * 3.0)
      } finally {
        current.recycle()
      }
    }
  }

  @Test
  fun `isRefreshing programmatico entra ed esce gradualmente e a riposo non chiede fotogrammi`() = runScenario {
    assertFalse("a riposo con isRefreshing=false non deve chiedere fotogrammi", clock.hasAwaiters)
    val baseline = capture()
    try {
      val restBefore = compositions
      repeat(20) { tick(draw = false) }
      assertFalse("a riposo continuo non deve chiedere fotogrammi", clock.hasAwaiters)
      assertEquals("nessuna ricomposizione a riposo", restBefore, compositions)

      // Ingresso programmatico: false -> true senza gesto
      isRefreshing = true
      val enter = mutableListOf(0.0)
      repeat(30) {
        tick()
        enter += spinnerInk(baseline)
      }
      val enterTotal = enter.last()
      val enterWorst = enter.zipWithNext().maxOf { (a, b) -> abs(b - a) }
      val enterMid = enter.count { it > enterTotal * 0.1 && it < enterTotal * 0.9 }
      println("R40B1-SCREEN ENTER total=$enterTotal worst=$enterWorst ratio=${enterWorst / enterTotal.coerceAtLeast(1e-6)} mid=$enterMid series=${enter.take(16)}")
      assertTrue("la rotella deve comparire: total=$enterTotal", enterTotal > 5.0)
      assertTrue(
        "ingresso in un solo fotogramma: worst=$enterWorst total=$enterTotal ratio=${enterWorst / enterTotal}",
        enterWorst / enterTotal < 0.75,
      )
      assertTrue("servono fotogrammi intermedi in ingresso: mid=$enterMid series=$enter", enterMid >= 3)

      // Uscita programmatica: true -> false senza gesto
      isRefreshing = false
      val exit = mutableListOf(enterTotal)
      repeat(30) {
        tick()
        exit += spinnerInk(baseline)
      }
      val exitStart = exit.first()
      val exitWorst = exit.zipWithNext().maxOf { (a, b) -> abs(b - a) }
      val exitMid = exit.count { it > exitStart * 0.1 && it < exitStart * 0.9 }
      println("R40B1-SCREEN EXIT start=$exitStart end=${exit.last()} worst=$exitWorst ratio=${exitWorst / exitStart.coerceAtLeast(1e-6)} mid=$exitMid series=${exit.take(16)}")
      assertEquals("la rotella deve sparire a fine uscita", 0.0, exit.last(), 0.01)
      assertTrue(
        "uscita in un solo fotogramma: worst=$exitWorst total=$exitStart ratio=${exitWorst / exitStart}",
        exitWorst / exitStart < 0.75,
      )
      assertTrue("servono fotogrammi intermedi in uscita: mid=$exitMid series=$exit", exitMid >= 3)

      // Riposo finale: 0 fotogrammi richiesti e 0 ricomposizioni
      assertFalse("a riposo dopo uscita nessun fotogramma richiesto", clock.hasAwaiters)
      val afterComp = compositions
      repeat(20) { tick(draw = false) }
      assertFalse("a riposo prolungato nessun fotogramma richiesto", clock.hasAwaiters)
      assertEquals("nessuna ricomposizione a riposo finale", afterComp, compositions)
    } finally {
      baseline.recycle()
    }
  }

  @Test
  fun `movimento ridotto e scala sistema zero completano subito senza animazioni appese`() {
    for ((reduced, scale) in listOf(true to 1f, false to 0f)) {
      runScenario(reducedMotion = reduced, systemScale = scale) {
        assertFalse("riposo iniziale reduced=$reduced scale=$scale", clock.hasAwaiters)
        val baseline = capture()
        try {
          isRefreshing = true
          repeat(3) { tick() }
          val shown = spinnerInk(baseline)
          assertTrue("con reduced=$reduced scale=$scale la rotella deve comparire ($shown)", shown > 5.0)

          isRefreshing = false
          repeat(3) { tick() }
          assertEquals("con reduced=$reduced scale=$scale la rotella deve sparire subito", 0.0, spinnerInk(baseline), 0.01)
          assertFalse("con reduced=$reduced scale=$scale nessuna animazione appesa dopo uscita", clock.hasAwaiters)
        } finally {
          baseline.recycle()
        }
      }
    }
  }
}

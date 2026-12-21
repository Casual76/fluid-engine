package dev.antigravity.fluidengine.wear.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.RenderNode
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.BroadcastFrameClock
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
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.antigravity.fluidengine.wear.testing.FluidWearCapture
import dev.antigravity.fluidengine.wear.theme.FluidWearTheme
import java.time.Duration
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R40-B1 · n. 13 (`engine-wear`) · `FluidWearRefresh`: quando `refreshing` cambia da codice (`false -> true` e
 * `true -> false`) senza gesto del dito né della ghiera, l'arco entra ed esce dolcemente su più fotogrammi, rispetta
 * movimento ridotto e `durationScale == 0f`, e a riposo non richiede fotogrammi né ricomposizioni.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w192dp-h192dp-round-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R40B1WearRefreshAnimationTest {

  private fun runScenario(
    policyScale: Float = 1f,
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
    val display = RenderNode("wear-refresh")
    try {
      val activity = controller.setup().get()
      val harness = Harness(clock, main, display, activity, policyScale)
      val content = ComposeView(activity)
      content.setParentCompositionContext(recomposer)
      content.setContent {
        FluidWearTheme {
          FluidMotionPolicyProvider(FluidMotionPolicy(durationScale = harness.policyScale)) {
            SideEffect { harness.compositions++ }
            FluidWearList(
              title = null,
              onRefresh = {},
              refreshing = harness.refreshing,
              refreshFromBezel = false,
            ) {
              items((1..12).toList()) { Box(Modifier.fillMaxWidth().height(40.dp)) }
            }
          }
        }
      }
      activity.setContentView(content)
      // ScreenScaffold di Wear tiene lo ScrollIndicator visibile per ~1,5-2,5 s e poi lo dissolve:
      // superiamo il ritardo di auto-hide prima di iniziare le misure di riposo reale.
      repeat(180) { harness.tick(draw = false) }
      var settle = 0
      while (clock.hasAwaiters && settle < 120) {
        harness.tick(draw = false)
        settle++
      }
      harness.tick()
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
    val policyScale: Float,
  ) {
    var refreshing by mutableStateOf(false)
    var compositions = 0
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

    fun capture(): Bitmap = FluidWearCapture.round(activity.window)

    fun topArcInk(baseline: Bitmap): Double {
      val current = capture()
      return try {
        val d = current.width
        var sum = 0.0
        for (y in 0 until d / 6) {
          for (x in d / 4 until 3 * d / 4) {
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
  fun `refreshing programmatico entra ed esce gradualmente e tace a riposo`() = runScenario {
    assertFalse("a riposo iniziale non deve chiedere fotogrammi", clock.hasAwaiters)
    val baseline = capture()
    try {
      val restCompBefore = compositions
      repeat(15) { tick(draw = false) }
      assertFalse("a riposo continua a non chiedere fotogrammi", clock.hasAwaiters)
      assertEquals("nessuna ricomposizione a riposo", restCompBefore, compositions)

      // Ingresso programmatico: false -> true senza gesto
      refreshing = true
      val enter = mutableListOf(0.0)
      repeat(30) {
        tick()
        enter += topArcInk(baseline)
      }
      val enterTotal = enter.last()
      val enterWorst = enter.zipWithNext().maxOf { (a, b) -> abs(b - a) }
      val enterMid = enter.count { it > enterTotal * 0.1 && it < enterTotal * 0.9 }
      println("R40B1-WEAR ENTER total=$enterTotal worst=$enterWorst ratio=${enterWorst / enterTotal.coerceAtLeast(1e-6)} mid=$enterMid series=${enter.take(16)}")
      assertTrue("l'arco deve essere visibile a fine ingresso: total=$enterTotal", enterTotal > 20.0)
      assertTrue(
        "ingresso in un fotogramma solo: worst=$enterWorst total=$enterTotal ratio=${enterWorst / enterTotal}",
        enterWorst / enterTotal < 0.75,
      )
      assertTrue("servono fotogrammi intermedi in ingresso: mid=$enterMid series=$enter", enterMid >= 3)

      // Uscita programmatica: true -> false senza gesto
      refreshing = false
      val exit = mutableListOf(enterTotal)
      repeat(30) {
        tick()
        exit += topArcInk(baseline)
      }
      val exitStart = exit.first()
      val exitWorst = exit.zipWithNext().maxOf { (a, b) -> abs(b - a) }
      val exitMid = exit.count { it > exitStart * 0.1 && it < exitStart * 0.9 }
      println("R40B1-WEAR EXIT start=$exitStart end=${exit.last()} worst=$exitWorst ratio=${exitWorst / exitStart.coerceAtLeast(1e-6)} mid=$exitMid series=${exit.take(16)}")
      assertEquals("l'arco deve sparire a fine uscita", 0.0, exit.last(), 0.01)
      assertTrue(
        "uscita in un fotogramma solo: worst=$exitWorst total=$exitStart ratio=${exitWorst / exitStart}",
        exitWorst / exitStart < 0.75,
      )
      assertTrue("servono fotogrammi intermedi in uscita: mid=$exitMid series=$exit", exitMid >= 3)

      // Riposo finale: 0 fotogrammi richiesti e 0 ricomposizioni
      assertFalse("dopo uscita nessun fotogramma appeso", clock.hasAwaiters)
      val afterComp = compositions
      repeat(20) { tick(draw = false) }
      assertFalse("a riposo finale nessun fotogramma", clock.hasAwaiters)
      assertEquals("nessuna ricomposizione a riposo finale", afterComp, compositions)
    } finally {
      baseline.recycle()
    }
  }

  @Test
  fun `movimento ridotto e scala sistema zero completano subito senza animazioni appese`() {
    for ((policy, system) in listOf(0f to 1f, 1f to 0f)) {
      runScenario(policyScale = policy, systemScale = system) {
        val baseline = capture()
        try {
          refreshing = true
          repeat(3) { tick() }
          val shown = topArcInk(baseline)
          assertTrue("con policy=$policy system=$system l'arco deve comparire ($shown)", shown > 20.0)
          assertFalse("con policy=$policy system=$system nessuna animazione appesa in ingresso", clock.hasAwaiters)

          refreshing = false
          repeat(3) { tick() }
          assertEquals("con policy=$policy system=$system l'arco deve sparire subito", 0.0, topArcInk(baseline), 0.01)
          assertFalse("con policy=$policy system=$system nessuna animazione appesa in uscita", clock.hasAwaiters)
        } finally {
          baseline.recycle()
        }
      }
    }
  }
}

@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.r40b4a

import android.app.Activity
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidNumericTextDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidRowValue
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidMetricTile
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R40-B4a · E7 · Numeri fluidi in [FluidMetricTile] e [FluidRowValue]:
 * - le quantita' numeriche ("12" -> "48", "12,5%" -> "18,9%", "3,4 GB" -> "5,2 GB") scorrono su piu' fotogrammi;
 * - orari ("14:30" -> "14:31"), date ("21/12/2026" -> "22/12/2026"), versioni ("v4.0.0" -> "v4.1.0") e testo
 *   ("Attivo" -> "Spento") restano `Text` statici (1 fotogramma, 0 roll);
 * - 0 fotogrammi a riposo e rispetto di `reducedMotion`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h640dp-xhdpi")
class R40B4aNumericMetricsUiTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View

  @Before
  fun setUp() {
    compose.mainClock.autoAdvance = false
    FluidNumericTextDiagnostics.rolls = 0
    FluidNumericTextDiagnostics.jumps = 0
  }

  private fun stepFrame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun advanceFrames(count: Int) = repeat(count) { stepFrame() }

  private fun writesDuringFrames(count: Int): Int {
    var writes = 0
    val observer = Snapshot.registerGlobalWriteObserver { writes++ }
    try {
      advanceFrames(count)
    } finally {
      observer.dispose()
    }
    return writes
  }

  private fun captureRegion(bounds: Rect): Bitmap {
    val activity = generateSequence(view.context) { (it as? ContextWrapper)?.baseContext }
      .filterIsInstance<Activity>()
      .first()
    val window = activity.window
    val decor = window.decorView
    val left = bounds.left.roundToInt().coerceIn(0, decor.width - 1)
    val top = bounds.top.roundToInt().coerceIn(0, decor.height - 1)
    val right = bounds.right.roundToInt().coerceIn(left + 1, decor.width)
    val bottom = bounds.bottom.roundToInt().coerceIn(top + 1, decor.height)
    val region = android.graphics.Rect(left, top, right, bottom)
    val bitmap = Bitmap.createBitmap(region.width(), region.height(), Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread {
      PixelCopy.request(window, region, bitmap, { result = it }, Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy regione metrica", PixelCopy.SUCCESS, result)
    return bitmap
  }

  private fun diffScore(a: Bitmap, b: Bitmap): Long {
    val w = minOf(a.width, b.width)
    val h = minOf(a.height, b.height)
    val pa = IntArray(w * h)
    val pb = IntArray(w * h)
    a.getPixels(pa, 0, w, 0, 0, w, h)
    b.getPixels(pb, 0, w, 0, 0, w, h)
    var sum = 0L
    for (i in pa.indices) {
      val c1 = pa[i]
      val c2 = pb[i]
      if (c1 == c2) continue
      sum += abs((c1 shr 16 and 0xFF) - (c2 shr 16 and 0xFF)) +
        abs((c1 shr 8 and 0xFF) - (c2 shr 8 and 0xFF)) +
        abs((c1 and 0xFF) - (c2 and 0xFF))
    }
    return sum
  }

  private data class StepTrace(val movingFrames: Int, val totalDiff: Long, val worstDiff: Long) {
    val worstRatio: Float get() = if (totalDiff == 0L) 1f else worstDiff.toFloat() / totalDiff.toFloat()
  }

  private fun traceChange(tag: String, frames: Int = 45, act: () -> Unit): StepTrace {
    val bounds = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
    var prev = captureRegion(bounds)
    compose.runOnUiThread(act)
    var moving = 0
    var total = 0L
    var worst = 0L
    repeat(frames) {
      stepFrame()
      val next = captureRegion(bounds)
      val d = diffScore(prev, next)
      if (d > 200L) {
        moving++
        total += d
        if (d > worst) worst = d
      }
      prev.recycle()
      prev = next
    }
    prev.recycle()
    return StepTrace(moving, total, worst)
  }

  private fun setHost(reducedMotion: Boolean = false, content: @Composable () -> Unit) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(
        settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) },
        systemBars = false,
      ) {
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = if (reducedMotion) 0f else 1f),
        ) {
          Box(Modifier.fillMaxSize().background(Color.White).padding(24.dp)) {
            content()
          }
        }
      }
    }
    advanceFrames(12)
  }

  @Test
  fun `E7 FluidMetricTile anima le quantita' numeriche su piu' fotogrammi e mantiene semantica Text`() {
    var value by mutableStateOf("12")
    setHost {
      FluidMetricTile(
        label = "Messaggi",
        value = value,
        modifier = Modifier.width(220.dp).testTag("metric-tile"),
      )
    }

    compose.onNodeWithText("12").assertExists()
    val rollsBefore = FluidNumericTextDiagnostics.rolls
    val trace = traceChange("metric-tile") { value = "48" }
    println("E7 FluidMetricTile 12->48 trace=$trace rolls=${FluidNumericTextDiagnostics.rolls - rollsBefore}")
    assertTrue("FluidMetricTile deve animare 12 -> 48 su piu' fotogrammi: $trace", trace.movingFrames >= 8)
    assertTrue("nessun salto secco in 1 fotogramma (worst/total < 0.75): $trace", trace.worstRatio < 0.75f)
    assertTrue("FluidNumericText deve aver registrato un roll", FluidNumericTextDiagnostics.rolls > rollsBefore)
    compose.onNodeWithText("48").assertExists()

    // A riposo: 0 scritture.
    advanceFrames(15)
    assertEquals("0 scritture a riposo su FluidMetricTile", 0, writesDuringFrames(30))
  }

  @Test
  fun `E7 FluidRowValue anima le quantita' numeriche su piu' fotogrammi`() {
    var text by mutableStateOf("12")
    setHost {
      Box(Modifier.width(180.dp).padding(8.dp).testTag("row-value-box")) {
        FluidRowValue(text = text)
      }
    }

    compose.onNodeWithText("12").assertExists()
    val rollsBefore = FluidNumericTextDiagnostics.rolls
    val trace = traceChange("row-value-box") { text = "48" }
    println("E7 FluidRowValue 12->48 trace=$trace rolls=${FluidNumericTextDiagnostics.rolls - rollsBefore}")
    assertTrue("FluidRowValue deve animare 12 -> 48 su piu' fotogrammi: $trace", trace.movingFrames >= 8)
    assertTrue("nessun salto secco in 1 fotogramma (worst/total < 0.75): $trace", trace.worstRatio < 0.75f)
    assertTrue("FluidNumericText deve aver registrato un roll", FluidNumericTextDiagnostics.rolls > rollsBefore)
    compose.onNodeWithText("48").assertExists()

    advanceFrames(15)
    assertEquals("0 scritture a riposo su FluidRowValue", 0, writesDuringFrames(30))
  }

  @Test
  fun `E7 orari e testo generico restano statici senza animazione numerica`() {
    var tileValue by mutableStateOf("14:30")
    var rowValue by mutableStateOf("Attivo")
    setHost {
      Column {
        FluidMetricTile(
          label = "Prossimo avviso",
          value = tileValue,
          modifier = Modifier.width(220.dp).testTag("tile-static"),
        )
        Box(Modifier.width(180.dp).padding(8.dp).testTag("row-static")) {
          FluidRowValue(text = rowValue)
        }
      }
    }

    val rollsBefore = FluidNumericTextDiagnostics.rolls
    val timeTrace = traceChange("tile-static", frames = 20) { tileValue = "14:31" }
    val wordTrace = traceChange("row-static", frames = 20) { rowValue = "Spento" }
    println("E7 static time=$timeTrace word=$wordTrace rolls=${FluidNumericTextDiagnostics.rolls - rollsBefore}")
    assertEquals("orario 14:30 -> 14:31 deve cambiare in 1 solo fotogramma", 1, timeTrace.movingFrames)
    assertEquals("testo Attivo -> Spento deve cambiare in 1 solo fotogramma", 1, wordTrace.movingFrames)
    assertEquals("nessun roll FluidNumericText per orari o testo", rollsBefore, FluidNumericTextDiagnostics.rolls)
    assertEquals("0 scritture a riposo", 0, writesDuringFrames(25))
  }
}

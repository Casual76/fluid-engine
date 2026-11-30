package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import java.time.Duration
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** M1c3, diagnostica · Quanto avanzano l'orologio di Compose e quello di sistema a ogni passo delle prove. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-notnight-xhdpi")
class M1c3ClockStepTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun `orologi a ogni passo`() {
    val frameTime = mutableLongStateOf(0L)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      LaunchedEffect(Unit) { while (true) withFrameMillis { frameTime.longValue = it } }
      Box(Modifier.fillMaxSize())
    }
    repeat(5) { step(true) }
    val rows = StringBuilder()
    for (mode in listOf("advanceTimeByFrame + idleFor(16)", "solo advanceTimeByFrame", "advanceTimeByFrame + idle()")) {
      val up0 = SystemClock.uptimeMillis()
      val f0 = frameTime.longValue
      val c0 = compose.mainClock.currentTime
      repeat(10) {
        when (mode) {
          "advanceTimeByFrame + idleFor(16)" -> step(true)
          "solo advanceTimeByFrame" -> { Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeByFrame() }
          else -> { Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeByFrame(); shadowOf(Looper.getMainLooper()).idle() }
        }
      }
      rows.append("  $mode: 10 passi = sistema ${SystemClock.uptimeMillis() - up0} ms, fotogrammi di Compose ")
        .append("${frameTime.longValue - f0} ms, mainClock ${compose.mainClock.currentTime - c0} ms\n")
    }
    println("M1c3 · orologi\n$rows")
  }

  private fun step(idle: Boolean) {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    if (idle) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
  }
}

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.test.ext.junit.rules.ActivityScenarioRule
import java.time.Duration
import org.junit.Assert.assertEquals
import org.robolectric.Shadows.shadowOf

internal typealias F8p149ComposeRule = AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>

internal fun F8p149ComposeRule.frames(count: Int) {
  repeat(count) {
    Snapshot.sendApplyNotifications()
    mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }
}

internal fun F8p149ComposeRule.windowImage(view: View): Bitmap {
  val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
  var result = -1
  PixelCopy.request(activity.window, android.graphics.Rect(0, 0, view.width, view.height), bitmap,
    { result = it }, Handler(Looper.getMainLooper()))
  shadowOf(Looper.getMainLooper()).idle()
  assertEquals(PixelCopy.SUCCESS, result)
  return bitmap
}

internal fun redInk(pixel: Int): Boolean =
  AndroidColor.red(pixel) - AndroidColor.green(pixel) > 120

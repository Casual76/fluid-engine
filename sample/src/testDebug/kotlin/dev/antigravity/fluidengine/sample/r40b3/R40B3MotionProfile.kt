package dev.antigravity.fluidengine.sample.r40b3

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.test.ext.junit.rules.ActivityScenarioRule
import java.time.Duration
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf

internal typealias R40B3ComposeRule = AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>

internal data class MotionProfile(
  val deltas: List<Long>,
  val total: Long,
  val worst: Long,
  val activeFrames: Int,
  val endToEnd: Long,
) {
  val worstShare: Double get() = if (total == 0L) 1.0 else worst.toDouble() / total.toDouble()

  override fun toString(): String =
    "total=$total, worst=$worst, worst/total=${"%.3f".format(worstShare)}, activeFrames=$activeFrames, endToEnd=$endToEnd, deltas=${deltas.take(25)}"
}

internal fun R40B3ComposeRule.stepFrame() {
  Snapshot.sendApplyNotifications()
  mainClock.advanceTimeByFrame()
  shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
}

internal fun R40B3ComposeRule.stepFrames(count: Int) {
  repeat(count) { stepFrame() }
}

internal fun R40B3ComposeRule.captureWindow(view: View, region: Rect? = null): Bitmap {
  val rect = region ?: Rect(0, 0, view.width, view.height)
  val bitmap = Bitmap.createBitmap(rect.width(), rect.height(), Bitmap.Config.ARGB_8888)
  var result = -1
  PixelCopy.request(activity.window, rect, bitmap, { result = it }, Handler(Looper.getMainLooper()))
  shadowOf(Looper.getMainLooper()).idle()
  assertEquals(PixelCopy.SUCCESS, result)
  return bitmap
}

internal fun bitmapDiffL1(a: Bitmap, b: Bitmap): Long {
  assertEquals(a.width, b.width)
  assertEquals(a.height, b.height)
  val pa = IntArray(a.width * a.height)
  val pb = IntArray(b.width * b.height)
  a.getPixels(pa, 0, a.width, 0, 0, a.width, a.height)
  b.getPixels(pb, 0, b.width, 0, 0, b.width, b.height)
  var sum = 0L
  for (i in pa.indices) {
    val c1 = pa[i]
    val c2 = pb[i]
    if (c1 == c2) continue
    sum += abs(AndroidColor.red(c1) - AndroidColor.red(c2))
    sum += abs(AndroidColor.green(c1) - AndroidColor.green(c2))
    sum += abs(AndroidColor.blue(c1) - AndroidColor.blue(c2))
  }
  return sum
}

/**
 * Cattura [frames] fotogrammi da 16 ms dopo [trigger] su [region] (o tutta la finestra) e calcola
 * le differenze L1 fotogramma per fotogramma: uno scatto secco in 1 frame ha `worst / total >= 0.95`,
 * un'animazione fluida ha `worst / total < 0.75` e più fotogrammi intermedi.
 */
internal fun R40B3ComposeRule.profile(
  view: View,
  frames: Int = 50,
  region: Rect? = null,
  trigger: () -> Unit,
): MotionProfile {
  val first = captureWindow(view, region)
  var prev = first
  trigger()
  val deltas = ArrayList<Long>(frames)
  for (i in 0 until frames) {
    stepFrame()
    val next = captureWindow(view, region)
    val diff = bitmapDiffL1(prev, next)
    deltas += diff
    if (prev !== first) prev.recycle()
    prev = next
  }
  val endToEnd = bitmapDiffL1(first, prev)
  if (prev !== first) prev.recycle()
  first.recycle()
  val total = deltas.sum()
  val worst = deltas.maxOrNull() ?: 0L
  val noiseFloor = maxOf(64L, total / 200L)
  val activeFrames = deltas.count { it > noiseFloor }
  return MotionProfile(deltas, total, worst, activeFrames, endToEnd)
}

internal fun assertSmoothMotion(label: String, profile: MotionProfile, minActiveFrames: Int = 4) {
  assertTrue("$label: nessun cambio visivo ($profile)", profile.total > 0L)
  assertTrue("$label: scatto secco, worst/total=${"%.3f".format(profile.worstShare)} >= 0.75 ($profile)", profile.worstShare < 0.75)
  assertTrue("$label: troppi pochi fotogrammi intermedi (${profile.activeFrames} < $minActiveFrames) ($profile)", profile.activeFrames >= minActiveFrames)
}

internal fun assertInstantMotion(label: String, profile: MotionProfile) {
  assertTrue("$label: nessun cambio visivo ($profile)", profile.total > 0L)
  assertTrue("$label: dovrebbe aggiornarsi subito in 1 fotogramma, invece worst/total=${"%.3f".format(profile.worstShare)} ($profile)", profile.worstShare >= 0.95)
  assertEquals("$label: 1 solo fotogramma attivo atteso ($profile)", 1, profile.activeFrames)
}

internal fun R40B3ComposeRule.assertIdleZeroFrames(label: String, view: View, drawCounter: () -> Int, region: Rect? = null, idleFrames: Int = 10) {
  // Un fotogramma e uno scatto di assestamento prima di contare, così PixelCopy non forza il primo disegno nel conteggio.
  val beforeShot = captureWindow(view, region)
  stepFrame()
  val beforeDraws = drawCounter()
  repeat(idleFrames) { stepFrame() }
  val afterDraws = drawCounter()
  val afterShot = captureWindow(view, region)
  val diff = bitmapDiffL1(beforeShot, afterShot)
  beforeShot.recycle()
  afterShot.recycle()
  assertEquals("$label: 0 disegni attesi a riposo (su $idleFrames fotogrammi)", beforeDraws, afterDraws)
  assertEquals("$label: 0 pixel cambiati a riposo", 0L, diff)
}

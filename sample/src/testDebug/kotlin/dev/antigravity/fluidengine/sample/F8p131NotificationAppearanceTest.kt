package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationAction
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
class F8p131NotificationAppearanceTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var host: FluidNotificationHostState
  private lateinit var scope: CoroutineScope
  private var primary = Color.Unspecified
  private var secondary = Color.Unspecified

  @Test fun untitledMessageUsesPrimaryInkInLightTheme() = checkInk(ThemeMode.LIGHT, title = "")
  @Test fun untitledMessageUsesPrimaryInkInDarkTheme() = checkInk(ThemeMode.DARK, title = "")
  @Test fun titledMessageKeepsSecondaryInkInLightTheme() = checkInk(ThemeMode.LIGHT, title = "Posta")
  @Test fun titledMessageKeepsSecondaryInkInDarkTheme() = checkInk(ThemeMode.DARK, title = "Posta")

  private fun checkInk(theme: ThemeMode, title: String) {
    install(theme, stripes = false)
    publish(title)
    val layouts = mutableListOf<TextLayoutResult>()
    compose.onNodeWithText(Message).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    assertEquals(if (title.isEmpty()) primary else secondary, layouts.single().layoutInput.style.color)
  }

  @Test fun glassAlreadyHidesThePageWhenContentFirstAppears() {
    install(ThemeMode.LIGHT, stripes = true)
    val page = window()
    compose.mainClock.autoAdvance = false
    publish("")
    repeat(24) { index ->
      val frame = nextFrame()
      val iconY = firstIconRow(frame)
      if (iconY != null) {
        // Sample at the icon's height, in blank space between the message and
        // the close button, away from the glass edge.
        val contrast = stripeContrast(frame, iconY + 8)
        val original = stripeContrast(page, iconY + 8)
        assertTrue("The page stripes start at full contrast: $original", original >= 240)
        val sample = "Frame ${index + 1}: $contrast/$original levels of the page still visible under the icon"
        println(sample)
        assertTrue(sample, contrast <= original * 0.15f)
        return
      }
    }
    error("The notification icon never appears")
  }

  @Test fun glassHidesThePageUntilContentDisappears() = checkExit {
    compose.runOnIdle { host.dismissCurrent() }
  }

  @Test fun glassHidesThePageUntilThrownContentDisappears() = checkExit {
    compose.onNodeWithText(Message).performTouchInput {
      down(center)
      repeat(6) { moveBy(Offset(0f, 10f)) }
      up()
    }
  }

  private fun checkExit(dismiss: () -> Unit) {
    install(ThemeMode.DARK, stripes = true)
    val page = window()
    compose.mainClock.autoAdvance = false
    publish("")
    repeat(24) { advanceFrame() }
    assertTrue("The icon is visible before dismissal", firstIconRow(window()) != null)
    dismiss()

    val contrastByFrame = mutableListOf<Pair<Int, Float>>()
    repeat(24) { index ->
      val frame = nextFrame()
      val iconY = firstIconRow(frame)
      if (iconY != null) {
        val fromY = (iconY + 8).coerceAtMost(frame.height - 4 * StripeHeight)
        val original = stripeContrast(page, fromY)
        assertTrue("The page stripes start at full contrast: $original", original >= 240)
        contrastByFrame += (index + 1) to (stripeContrast(frame, fromY) / original)
      } else if (contrastByFrame.isNotEmpty()) {
        val (lastFrame, lastContrast) = contrastByFrame.last()
        val (worstFrame, worstContrast) = contrastByFrame.maxBy { it.second }
        val trace = "Exit: last visible frame $lastFrame kept ${lastContrast * 100}% contrast; " +
          "maximum ${worstContrast * 100}% in frame $worstFrame"
        println(trace)
        assertTrue(trace, worstContrast <= 0.15f)
        return
      }
    }
    error("Expected the icon to be visible during dismissal and then disappear")
  }

  private fun nextFrame(): Bitmap {
    advanceFrame()
    return window()
  }

  private fun advanceFrame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun install(theme: ThemeMode, stripes: Boolean) {
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = theme)) {
        primary = MaterialTheme.colorScheme.onSurface
        secondary = MaterialTheme.colorScheme.onSurfaceVariant
        host = rememberFluidNotificationHostState()
        scope = rememberCoroutineScope()
        val backdrop = if (stripes) rememberGlassBackdrop() else null
        Box(Modifier.fillMaxSize()) {
          if (backdrop != null) {
            Canvas(Modifier.fillMaxSize().glassBackdropSource(backdrop)) {
              for (y in 0 until size.height.toInt() step StripeHeight) {
                val color = if (y / StripeHeight % 2 == 0) Color.White else Color.Black
                drawRect(color, Offset(0f, y.toFloat()), Size(size.width, StripeHeight.toFloat()))
              }
            }
          }
          FluidNotificationHost(host, backdrop = backdrop)
        }
      }
    }
  }

  private fun publish(title: String) = compose.runOnIdle {
    scope.launch {
      host.show(FluidNotification(
        id = "archive",
        title = title,
        message = Message,
        tone = FluidNotificationTone.Success,
        inlineActions = listOf(FluidNotificationAction("Annulla") {}),
        durationMillis = 60_000,
      ))
    }
  }

  private fun window(): Bitmap {
    val window = compose.activity.window
    val decor = window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    var result = PixelCopy.ERROR_UNKNOWN
    PixelCopy.request(window, bitmap, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    return bitmap
  }

  private fun firstIconRow(bitmap: Bitmap): Int? =
    (bitmap.height / 2 until bitmap.height).firstOrNull { y ->
      val pixel = bitmap.getPixel(35, y)
      val green = android.graphics.Color.green(pixel)
      green - maxOf(android.graphics.Color.red(pixel), android.graphics.Color.blue(pixel)) >= 8
    }

  private fun stripeContrast(bitmap: Bitmap, fromY: Int): Float {
    val x = bitmap.width * 3 / 4
    val rows = fromY until fromY + 4 * StripeHeight
    val white = rows.filter { it / StripeHeight % 2 == 0 }.map { android.graphics.Color.green(bitmap.getPixel(x, it)) }
    val black = rows.filter { it / StripeHeight % 2 == 1 }.map { android.graphics.Color.green(bitmap.getPixel(x, it)) }
    return abs(white.average() - black.average()).toFloat()
  }

  private companion object {
    const val Message = "Archiviata."
    const val StripeHeight = 4
  }
}

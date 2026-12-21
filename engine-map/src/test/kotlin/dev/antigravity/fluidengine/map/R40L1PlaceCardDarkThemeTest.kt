package dev.antigravity.fluidengine.map

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R40 · L1 (`engine-map`) · [FluidMapPlaceCard] usata fuori da un foglio in tema scuro deve disegnare il titolo con
 * `MaterialTheme.colorScheme.onSurface` (contrasto leggibile sullo sfondo scuro, non nero su nero da
 * `LocalContentColor`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R40L1PlaceCardDarkThemeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun contrastRatio(a: Color, b: Color): Float {
    val l1 = max(a.luminance(), b.luminance())
    val l2 = min(a.luminance(), b.luminance())
    return (l1 + 0.05f) / (l2 + 0.05f)
  }

  private fun captureWindow(): Bitmap {
    val view = compose.activity.window.decorView
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    PixelCopy.request(
      compose.activity.window,
      android.graphics.Rect(0, 0, view.width, view.height),
      bitmap,
      {},
      Handler(Looper.getMainLooper()),
    )
    shadowOf(Looper.getMainLooper()).idle()
    return bitmap
  }

  @Test fun `titolo di FluidMapPlaceCard in tema scuro fuori dal foglio ha contrasto leggibile`() {
    var surfaceColor = Color.Black
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = ThemeMode.DARK, dynamicColorEnabled = false)) {
        surfaceColor = MaterialTheme.colorScheme.surface
        // Fuori da qualsiasi FluidGlassSheet o Surface: LocalContentColor di default è Color.Black.
        Box(Modifier.fillMaxSize().background(surfaceColor)) {
          FluidMapPlaceCard(
            place = FluidMapPlace(
              title = "Piazza della Signoria",
              point = FluidGeoPoint(43.76956, 11.25581),
              subtitle = "Firenze",
              detail = "Centro storico",
            ),
            onDirections = {},
          )
        }
      }
    }
    repeat(30) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
    }
    compose.waitForIdle()

    val bitmap = captureWindow()
    val titleBounds = compose.onNodeWithText("Piazza della Signoria").fetchSemanticsNode().boundsInRoot
    val left = titleBounds.left.roundToInt().coerceIn(0, bitmap.width - 1)
    val top = titleBounds.top.roundToInt().coerceIn(0, bitmap.height - 1)
    val right = titleBounds.right.roundToInt().coerceIn(left + 1, bitmap.width)
    val bottom = titleBounds.bottom.roundToInt().coerceIn(top + 1, bitmap.height)

    var bestContrast = 1f
    for (y in top until bottom) {
      for (x in left until right) {
        val px = Color(bitmap.getPixel(x, y))
        val ratio = contrastRatio(px, surfaceColor)
        if (ratio > bestContrast) bestContrast = ratio
      }
    }

    assertTrue(
      "L1: il titolo di FluidMapPlaceCard in tema scuro fuori dal foglio deve avere contrasto >= 4.5 sullo sfondo scuro (trovato $bestContrast)",
      bestContrast >= 4.5f,
    )
  }
}

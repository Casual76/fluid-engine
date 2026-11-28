package dev.antigravity.fluidengine.map

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R4 · W4 opus 11 (F8.26): col foglio che sale, i comandi della mappa (la bussola e la capsula con livelli e posizione)
 * uscivano di colpo al 60% dell'altezza. Ora svaniscono fra il 50% e il 60%, nel disegno, e al 60% escono come prima
 * (R3: niente tocchi né TalkBack sui comandi nascosti). Si misura il contrasto dentro la colonna dei comandi: l'icona
 * nera sul vetro, che si sbiadisce con l'alfa.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R4MapControlsFadeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val state = FluidMapState(FluidMapCamera(FluidGeoPoint(43.77310, 11.25600), 14.0))

  private fun show() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(EngineSettings()) {
        // Col movimento ridotto i comandi seguono il foglio subito: la misura non dipende dalla molla.
        CompositionLocalProvider(
          LocalFluidMapEngine provides FluidSketchMapEngine(),
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f),
        ) {
          Box(Modifier.fillMaxSize()) { FluidMap(state, Modifier.fillMaxSize(), onLocationRequest = {}) }
        }
      }
    }
    settle()
  }

  private fun settle(ms: Long = 800) {
    var t = 0L
    while (t < ms) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idle()
      t += 16
    }
    compose.waitForIdle()
  }

  private fun controls(): Rect? =
    compose.onAllNodesWithTag(FluidMapTags.Controls, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInWindow

  private fun capture(): Bitmap {
    val window = compose.activity.window
    val view = window.decorView
    val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    return image
  }

  private fun luminance(argb: Int): Double {
    fun c(v: Int): Double = (v / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
    return 0.2126 * c(argb shr 16 and 0xFF) + 0.7152 * c(argb shr 8 and 0xFF) + 0.0722 * c(argb and 0xFF)
  }

  /** Il contrasto fra il pixel più scuro (l'icona) e la mediana (il vetro) dentro i comandi. */
  private fun inkContrast(at: Float): Double? {
    val height = compose.activity.window.decorView.height / compose.activity.resources.displayMetrics.density
    state.bottomObscured = (height * at).dp
    settle()
    val r = controls() ?: return null
    val shot = capture()
    val values = ArrayList<Double>()
    for (y in r.top.toInt().coerceAtLeast(0) until r.bottom.toInt().coerceAtMost(shot.height)) {
      for (x in r.left.toInt().coerceAtLeast(0) until r.right.toInt().coerceAtMost(shot.width)) values += luminance(shot.getPixel(x, y))
    }
    values.sort()
    return (values[values.size / 2] + 0.05) / (values.first() + 0.05)
  }

  @Test fun iComandiSvanisconoFraMetaESessantaPerCento() {
    show()
    val steady = inkContrast(0.40f)!!
    val half = inkContrast(0.50f)!!
    val mid = inkContrast(0.55f)!!
    val late = inkContrast(0.59f)!!
    val gone = inkContrast(0.65f)
    println("R4 comandi della mappa: 40% ${"%.2f".format(steady)}, 50% ${"%.2f".format(half)}, 55% ${"%.2f".format(mid)}, " +
      "59% ${"%.2f".format(late)}, 65% ${gone?.let { "%.2f".format(it) } ?: "fuori"}")
    assertTrue("al 50% ancora pieni: $half contro $steady", half > steady * 0.9)
    assertTrue("al 55% a metà strada: $mid contro $steady", mid < 1.0 + (steady - 1.0) * 0.7)
    assertTrue("al 59% quasi spariti: $late", late < 1.0 + (steady - 1.0) * 0.25)
    assertEquals("al 65% fuori dalla composizione, come in R3", null, gone)
  }
}

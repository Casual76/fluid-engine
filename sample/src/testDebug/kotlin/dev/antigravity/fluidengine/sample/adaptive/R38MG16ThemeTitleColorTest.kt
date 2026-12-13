@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.adaptive

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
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
 * R38 · MG-16 (MyCloud Gallery) · Al cambio tema Chiaro ↔ Scuro il titolo grande di [FluidScreen] cambia colore
 * nello stesso istante dello sfondo, senza restare scuro su sfondo già scuro per ~0,9 s (la vecchia lettura della
 * sonda della barra + il giro da 700 ms di `GlassFlipTimings.Ios26`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
  sdk = [35],
  qualifiers = "it-w400dp-h800dp-mdpi",
  application = GlassBenchDevice::class,
  shadows = [GlassBenchHeap::class],
)
class R38MG16ThemeTitleColorTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var dark by mutableStateOf(false)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    // La sonda finta legge il colore vero dello sfondo corrente (chiaro in Light, scuro in Dark).
    FluidGlassProbeDiagnostics.readerForTesting = { if (dark) Color(0xFF0E0E10) else Color(0xFFF6F6FA) }
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private fun capture(): Bitmap {
    val window = compose.activity.window
    var image: Bitmap? = null
    repeat(2) {
      val copy = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
      var result = -1
      compose.runOnUiThread { PixelCopy.request(window, copy, { result = it }, Handler(Looper.getMainLooper())) }
      shadowOf(Looper.getMainLooper()).idle()
      assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
      image = copy
    }
    return checkNotNull(image)
  }

  /** Quanti pixel dentro [box] hanno luma >= [minLuma] (inchiostro chiaro) o <= [maxLuma] (inchiostro scuro). */
  private fun countInk(image: Bitmap, box: Rect, bright: Boolean): Int {
    val left = box.left.toInt().coerceIn(0, image.width - 1)
    val right = box.right.toInt().coerceIn(left + 1, image.width)
    val top = box.top.toInt().coerceIn(0, image.height - 1)
    val bottom = box.bottom.toInt().coerceIn(top + 1, image.height)
    var hits = 0
    for (y in top until bottom) for (x in left until right) {
      val p = image.getPixel(x, y)
      val luma = (android.graphics.Color.red(p) * 299 + android.graphics.Color.green(p) * 587 +
        android.graphics.Color.blue(p) * 114) / 1000
      if (bright && luma >= 180) hits++
      if (!bright && luma <= 80) hits++
    }
    return hits
  }

  private fun headingBox(): Rect =
    compose.onNode(hasText("Galleria") and isHeading(), useUnmergedTree = true)
      .fetchSemanticsNode().boundsInWindow

  @Test fun `cambio tema Chiaro a Scuro e ritorno - il titolo grande e' leggibile subito senza ritardo`() {
    dark = false
    compose.setContent {
      FluidTheme(
        settings = remember(dark) {
          EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false)
        },
      ) {
        FluidScreen(title = "Galleria", modifier = Modifier.fillMaxSize()) {
          items(10) { Text("Elemento $it", Modifier.fillMaxWidth().height(56.dp)) }
        }
      }
    }
    // Lascia che la sonda legga lo sfondo chiaro (measured = true, dark = false).
    advance(600)
    val box = headingBox()
    val lightImg = capture()
    val darkInkOnLight = countInk(lightImg, box, bright = false)
    lightImg.recycle()
    assertTrue("in tema chiaro il titolo grande deve avere inchiostro scuro: $darkInkOnLight", darkInkOnLight >= 40)

    // Passa al tema scuro: la sonda non ha ancora letto il nuovo sfondo, ma il titolo deve essere SUBITO chiaro!
    dark = true
    advance(32) // soli 2 fotogrammi (~32 ms), molto prima dei 900 ms del vecchio giro
    val darkImgImmediate = capture()
    val brightInkImmediate = countInk(darkImgImmediate, box, bright = true)
    darkImgImmediate.recycle()
    assertTrue(
      "subito dopo il cambio Chiaro->Scuro (32 ms) il titolo grande deve essere chiaro su sfondo scuro, non scuro: $brightInkImmediate",
      brightInkImmediate >= 40,
    )

    // Anche dopo che la sonda consegna le letture del tema scuro resta chiaro, senza lampeggi.
    advance(600)
    val darkImgSettled = capture()
    val brightInkSettled = countInk(darkImgSettled, box, bright = true)
    darkImgSettled.recycle()
    assertTrue("dopo la lettura della sonda in scuro il titolo resta chiaro: $brightInkSettled", brightInkSettled >= 40)

    // E tornando da Scuro a Chiaro: subito inchiostro scuro sul fondo chiaro!
    dark = false
    advance(32)
    val backLightImg = capture()
    val darkInkImmediate = countInk(backLightImg, box, bright = false)
    backLightImg.recycle()
    assertTrue(
      "subito dopo il cambio Scuro->Chiaro (32 ms) il titolo grande deve essere scuro su sfondo chiaro: $darkInkImmediate",
      darkInkImmediate >= 40,
    )
  }

  @Test fun `in FluidPageHost il cambio tema Chiaro a Scuro aggiorna subito il titolo grande senza residuo della memoria`() {
    dark = false
    compose.setContent {
      FluidTheme(
        settings = remember(dark) {
          EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false)
        },
      ) {
        FluidPageHost(stack = listOf("home"), onBack = {}, modifier = Modifier.fillMaxSize()) {
          FluidScreen(title = "Galleria", modifier = Modifier.fillMaxSize()) {
            items(10) { Text("Elemento $it", Modifier.fillMaxWidth().height(56.dp)) }
          }
        }
      }
    }
    advance(600)
    val box = headingBox()

    dark = true
    advance(32)
    val img = capture()
    val bright = countInk(img, box, bright = true)
    img.recycle()
    assertTrue("in FluidPageHost a 32 ms dal cambio Chiaro->Scuro il titolo è subito chiaro: $bright", bright >= 40)
  }
}

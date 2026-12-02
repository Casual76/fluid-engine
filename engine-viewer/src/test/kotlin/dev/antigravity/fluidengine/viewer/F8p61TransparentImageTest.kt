package dev.antigravity.fluidengine.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.61 · E-46 di Pampa Archive: `immagini/png-trasparente.png` del corpus ha una scritta scura su un fondo trasparente,
 * e sul nero del visore delle foto non si leggeva. Un'immagine con il canale alfa ha dietro di sé, solo dentro i suoi
 * bordi, la scacchiera chiara; il resto della pagina resta nero.
 *
 * Sulla JVM le due metà stanno separate: l'`ImageDecoder` di Robolectric non legge i file, e su Android 9 (dove
 * `FluidDecodedImage` passa da `BitmapFactory`) Compose con la grafica nativa fa cadere il processo dei test. Qui, su
 * Android 15, il telaio disegna il PNG del corpus (letto con `BitmapFactory`) e si guardano i pixel, con e senza
 * `transparent`; il decodificatore è in [F8p61TransparentDecodeTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class F8p61TransparentImageTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    // Il registro della memoria del visore, che l'app accende con AndroidX Startup.
    FluidGlassResources.get(RuntimeEnvironment.getApplication())
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun corpus(name: String): ByteArray =
    checkNotNull(javaClass.classLoader?.getResourceAsStream("corpus/$name")) { "manca corpus/$name" }.use { it.readBytes() }

  private fun luminance(color: Int): Int = (Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) / 1000

  /** Il PNG del corpus nel visore; restituisce i bordi dell'immagine e la schermata. */
  private fun show(transparent: Boolean): Pair<Rect, Bitmap> {
    val bytes = corpus("png-trasparente.png")
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap()
    val content = FluidViewerContent.Image(bitmap.width.toFloat() / bitmap.height, transparent) {
      Image(bitmap, "png-trasparente.png", Modifier.fillMaxSize())
    }
    compose.setContent {
      FluidTheme(EngineSettings()) {
        FluidFileViewer(count = 1, onBack = {}, content = { content }, modifier = Modifier.fillMaxSize())
      }
    }
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
    val described = SemanticsMatcher("l'immagine") {
      it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("png-trasparente.png") == true
    }
    var bounds: Rect? = null
    compose.waitUntil(10_000) {
      bounds = compose.onAllNodes(described, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInWindow
        ?.takeIf { it.width > 0f && it.height > 0f }
      bounds != null
    }
    return checkNotNull(bounds) to window()
  }

  /**
   * La finestra intera con `PixelCopy`, come le prove della galleria (F6D, F8.1): `captureToImage` sotto Robolectric
   * aspetta una ridisegnata che non arriva. Prima un disegno forzato, senza il quale la finestra ha il primo disegno.
   */
  private fun window(): Bitmap {
    val window = compose.activity.window
    val view = window.decorView
    val node = android.graphics.RenderNode("F8.61")
    node.setPosition(0, 0, view.width, view.height)
    val canvas = node.beginRecording()
    try { compose.runOnUiThread { view.draw(canvas) } } finally { node.endRecording() }
    val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return image
  }

  /** Quanti punti della zona trasparente in alto a destra (x 340–396, y 6–40 dell'immagine 400 × 300) sono chiari. */
  private fun lightInTransparentCorner(box: Rect, shot: Bitmap): Pair<Int, Int> {
    var light = 0
    var total = 0
    for (ix in 340 until 396 step 4) for (iy in 6 until 40 step 4) {
      val x = (box.left + box.width * ix / 400f).toInt().coerceIn(0, shot.width - 1)
      val y = (box.top + box.height * iy / 300f).toInt().coerceIn(0, shot.height - 1)
      total++
      if (luminance(shot.getPixel(x, y)) > 170) light++
    }
    return light to total
  }

  @Test fun `a transparent png shows the light board behind itself, and outside the page stays black`() {
    val (box, shot) = show(transparent = true)
    val (light, total) = lightInTransparentCorner(box, shot)
    val writing = shot.getPixel((box.left + box.width * 40 / 400f).toInt(), (box.top + box.height * 20 / 300f).toInt())
    println("con transparent: immagine a $box; zona trasparente chiara $light/$total; un punto della scritta ${Integer.toHexString(writing)}")
    assertTrue("dietro la parte trasparente un fondo chiaro, non il nero del visore ($light/$total)", light >= total * 9 / 10)
    val outside = shot.getPixel(box.center.x.toInt(), (box.bottom + 40f).toInt().coerceAtMost(shot.height - 1))
    assertTrue("fuori dall'immagine resta il nero (${Integer.toHexString(outside)})", luminance(outside) < 40)
  }

  @Test fun `without transparent the viewer is as before, black behind the image`() {
    // È la scena della base (E-46 com'era): la scritta scura sul nero.
    val (box, shot) = show(transparent = false)
    val (light, total) = lightInTransparentCorner(box, shot)
    println("senza transparent (come prima di F8.61): zona trasparente chiara $light/$total")
    assertTrue("senza il segno resta il nero di sempre ($light/$total)", light == 0)
  }
}

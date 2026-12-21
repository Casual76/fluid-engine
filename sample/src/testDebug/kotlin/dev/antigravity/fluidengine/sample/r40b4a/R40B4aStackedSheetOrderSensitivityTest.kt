@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.r40b4a

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.media.ImageReader
import android.os.Looper
import android.view.Surface
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.sample.R39GlassLegibilityBench
import dev.antigravity.fluidengine.sample.R39TabletGlass
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val SensitivityTablet = "it-rIT-w753dp-h1205dp-port-48dpi"

/**
 * R40-B4a · L2 · Verifica che l'ottimizzazione di `R39AA1StackedSheetOrderTest` (densità 48 dpi a geometria dp
 * invariata + renderer riusato sulla fascia campionata + `updateDisplayListIfDirty`) mantenga:
 * 1) parità esatta al singolo canale RGB (distanza 0) rispetto a `PixelCopy` a schermo intero;
 * 2) piena sensibilità a una rottura del materiale/ordine dei fogli impilati e a un salto di 1 fotogramma.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = SensitivityTablet, application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R40B4aStackedSheetOrderSensitivityTest : R39TabletGlass() {
  override val width get() = (compose.activity.resources.configuration.screenWidthDp * density).roundToInt()
  override val height get() = (compose.activity.resources.configuration.screenHeightDp * density).roundToInt()

  private val stripNode = RenderNode("r40b4a-aa1-strip")
  private var renderer: HardwareRenderer? = null
  private var reader: ImageReader? = null
  private var surface: Surface? = null
  private var stripBitmap: Bitmap? = null
  private var one by mutableStateOf(false)
  private var two by mutableStateOf(false)
  private var below by mutableStateOf(Page)

  @After
  fun releaseStrip() {
    stripNode.discardDisplayList()
    renderer?.destroy()
    renderer = null
    surface?.release()
    surface = null
    reader?.close()
    reader = null
    stripBitmap?.recycle()
    stripBitmap = null
  }

  private fun mountScene() {
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = ThemeMode.DARK, dynamicColorEnabled = false)) {
        val host = rememberFluidGlassModalHostState()
        val photo = rememberGlassBackdrop()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(photo).background(Page))
            FluidGlassSheet(one, { one = false }, detents = setOf(FluidSheetDetent.Height(480.dp)), paneTitle = "Sotto") {
              Box(Modifier.fillMaxSize().background(below))
            }
            FluidGlassModalPortal(
              visible = two,
              onDismissRequest = { two = false },
              presentation = FluidGlassModalPresentation.Sheet,
              paneTitle = "Sopra 260",
            ) {
              Box(Modifier.fillMaxWidth().height(260.dp))
            }
            FluidGlassModalHost(host, photo)
          }
        }
      }
    }
    frames(8)
    drawOnly()
  }

  private fun drawOnly() {
    val decor = window.decorView
    decor.viewTreeObserver.dispatchOnPreDraw()
    UpdateDisplayList.invoke(decor)
  }

  private fun rest() {
    for (n in listOf(44, 30)) {
      var remaining = n
      while (remaining > 0) {
        val chunk = minOf(remaining, 4)
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(chunk * 16L)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(chunk * 16L))
        remaining -= chunk
      }
      drawOnly()
    }
  }

  private fun stripGlass(): IntArray {
    val decor = window.decorView
    decor.viewTreeObserver.dispatchOnPreDraw()
    val root = UpdateDisplayList.invoke(decor) as RenderNode
    val stripTop = (height - (170 * density).roundToInt()).coerceAtLeast(0)
    val stripBottom = (height - (10 * density).roundToInt()).coerceAtMost(decor.height)
    val stripWidth = decor.width.coerceAtLeast(1)
    val stripHeight = (stripBottom - stripTop).coerceAtLeast(1)
    if (reader == null) {
      val newReader = ImageReader.newInstance(stripWidth, stripHeight, PixelFormat.RGBA_8888, 2)
      val newSurface = newReader.surface
      val newRenderer = HardwareRenderer().apply {
        setSurface(newSurface)
        setLightSourceGeometry(stripWidth / 2f, 0f, 600f * density, 800f * density)
        setLightSourceAlpha(0.039f, 0.19f)
      }
      reader = newReader
      surface = newSurface
      renderer = newRenderer
      stripBitmap = Bitmap.createBitmap(stripWidth, stripHeight, Bitmap.Config.ARGB_8888)
    }
    stripNode.setPosition(0, 0, stripWidth, stripHeight)
    val canvas = stripNode.beginRecording()
    try {
      canvas.translate(0f, -stripTop.toFloat())
      canvas.drawRenderNode(root)
    } finally {
      stripNode.endRecording()
    }
    val hw = renderer!!
    hw.setContentRoot(stripNode)
    hw.createRenderRequest().syncAndDraw()
    val image = reader!!.acquireNextImage()
    try {
      val buffer = image.planes[0].buffer
      buffer.rewind()
      val bitmap = stripBitmap!!
      bitmap.copyPixelsFromBuffer(buffer)
      val xs = (1..7).map { (width * it / 8).coerceIn(0, stripWidth - 1) }
      val ys = listOf(130, 100, 70, 40).map { (height - (it * density).roundToInt() - stripTop).coerceIn(0, stripHeight - 1) }
      return IntArray(xs.size * ys.size) { idx -> bitmap.getPixel(xs[idx % xs.size], ys[idx / xs.size]) }
    } finally {
      image.close()
    }
  }

  private fun pixelCopyGlass(): IntArray {
    val image = R39GlassLegibilityBench.capture(window)
    val xs = (1..7).map { (width * it / 8).coerceIn(0, image.width - 1) }
    val ys = listOf(130, 100, 70, 40).map { (height - (it * density).roundToInt()).coerceIn(0, image.height - 1) }
    return IntArray(xs.size * ys.size) { idx -> image.getPixel(xs[idx % xs.size], ys[idx / xs.size]) }
      .also { image.recycle() }
  }

  private fun distance(a: IntArray, b: IntArray): Int = a.indices.maxOf { i ->
    maxOf(
      abs((a[i] shr 16 and 255) - (b[i] shr 16 and 255)),
      abs((a[i] shr 8 and 255) - (b[i] shr 8 and 255)),
      abs((a[i] and 255) - (b[i] and 255)),
    )
  }

  @Test
  fun strip48dpiMantieneParitaPixelCopyESensibilitaOrdineFogli() {
    mountScene()
    // 1) Foglio impilato sopra "Sotto" (materiale protetto) -> parità RGB esatta col PixelCopy intero.
    compose.runOnUiThread { one = true }
    rest()
    compose.runOnUiThread { two = true }
    rest()
    val stackedStrip = stripGlass()
    val stackedFull = pixelCopyGlass()
    assertEquals(
      "Il campionatore su fascia 48 dpi deve coincidere al pixel con PixelCopy a schermo intero",
      0,
      distance(stackedStrip, stackedFull),
    )

    // 2) Sensibilità a un salto di 1 fotogramma sul foglio sottostante (come una rottura del fondale/ordine).
    compose.runOnUiThread { below = Color(0xFF20A040) }
    frames(1)
    val singleFrameBreak = stripGlass()
    val jumpStep = distance(stackedStrip, singleFrameBreak)
    assertTrue(
      "Un salto di 1 fotogramma sul foglio sotto deve superare nettamente la soglia Same=3 (trovato $jumpStep)",
      jumpStep > 20,
    )

    // 3) Sensibilità alla perdita della pellicola impilata (stacked vs singolo: la stessa regressione di AA-1).
    compose.runOnUiThread { one = false; two = false; below = Page }
    rest()
    compose.runOnUiThread { two = true }
    rest()
    val singleSheet = stripGlass()
    val materialGap = distance(stackedStrip, singleSheet)
    assertTrue(
      "La differenza fra foglio impilato e singolo deve restare chiaramente misurabile (trovato $materialGap)",
      materialGap > 40,
    )
  }

  private companion object {
    val Page = Color(0xFFE08020)
    val UpdateDisplayList = View::class.java.getDeclaredMethod("updateDisplayListIfDirty").apply {
      isAccessible = true
    }
  }
}

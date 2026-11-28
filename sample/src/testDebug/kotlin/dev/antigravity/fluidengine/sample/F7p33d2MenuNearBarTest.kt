package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPageLayer
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.viewer.ocr.FluidLiveTextOverlay
import dev.antigravity.fluidengine.viewer.ocr.FluidLiveTextState
import dev.antigravity.fluidengine.viewer.ocr.FluidLiveTextTags
import dev.antigravity.fluidengine.viewer.ocr.FluidRecognizedBlock
import dev.antigravity.fluidengine.viewer.ocr.FluidRecognizedLine
import dev.antigravity.fluidengine.viewer.ocr.FluidRecognizedText
import dev.antigravity.fluidengine.viewer.ocr.FluidRecognizedWord
import dev.antigravity.fluidengine.viewer.ocr.FluidTextMatch
import dev.antigravity.fluidengine.viewer.ocr.FluidTextQuad
import java.io.File
import java.time.Duration
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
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
 * F7.33d2 · Il livello dello schermo del visore (`FluidViewerPageLayer`, il menu della selezione di «Leggi testo») sopra la
 * barra in alto. Sul Tab S9 (27/11/2026, 19:31) il menu che compariva entro circa 360 px dalla barra aveva la metà alta
 * nascosta: il livello stava sotto il telaio, e la striscia della barra ridisegnava la pagina registrata, che il livello
 * non ce l'ha.
 *
 * - **Il menu vicino alla barra si vede intero**: le voci hanno l'inchiostro scuro sia nella metà alta sia in quella bassa.
 * - **La guardia**: due riquadri magenta nel livello, uno sotto la striscia della barra (fra i tasti e la fine della
 *   striscia) e uno sopra la riga del titolo, restano magenta. Nessuna striscia, nessun vetro del telaio copre un livello
 *   che sta sopra.
 *
 * La sonda legge la miniatura vera (`FluidGlassProbeDiagnostics.thumbnailReaderForTesting`). PNG in `build/reports/f7-33d2/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class F7p33d2MenuNearBarTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out = File("build/reports/f7-33d2")
  private var warmUpWas = true

  @Before fun start() {
    warmUpWas = FluidGlassDiagnostics.warmUpEnabled
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = false
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = ::renderThumbnail
    compose.mainClock.autoAdvance = false
    out.mkdirs()
  }

  @After fun stop() {
    FluidGlassDiagnostics.warmUpEnabled = warmUpWas
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  /** La miniatura della sonda, resa come la rende il lettore della finestra. */
  private fun renderThumbnail(layer: GraphicsLayer): ByteArray? {
    val side = 64
    val node = RenderNode("sonda").apply { setPosition(0, 0, side, side) }
    val canvas = node.beginRecording()
    try {
      CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(canvas),
        Size(side.toFloat(), side.toFloat())) { drawLayer(layer) }
    } finally {
      node.endRecording()
    }
    val render = HardwareRenderer::class.java.getDeclaredMethod("createHardwareBitmap", RenderNode::class.java,
      Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
    val hardware = render.invoke(null, node, side, side) as? Bitmap ?: return null
    val bitmap = hardware.copy(Bitmap.Config.ARGB_8888, false) ?: return null
    val pixels = IntArray(side * side)
    bitmap.getPixels(pixels, 0, side, 0, 0, side, side)
    return ByteArray(side * side * 4).also { rgba ->
      for (i in pixels.indices) {
        val c = pixels[i]
        rgba[i * 4] = (c shr 16).toByte()
        rgba[i * 4 + 1] = (c shr 8).toByte()
        rgba[i * 4 + 2] = c.toByte()
        rgba[i * 4 + 3] = (c ushr 24).toByte()
      }
    }
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private fun capture(name: String? = null): Bitmap {
    val window = compose.activity.window
    val view = window.decorView
    var image: Bitmap? = null
    repeat(2) {
      image?.recycle()
      val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
      var result = -1
      PixelCopy.request(window, bitmap, { result = it }, Handler(Looper.getMainLooper()))
      shadowOf(Looper.getMainLooper()).idle()
      assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
      image = bitmap
      advance(48)
    }
    val shot = image!!
    if (name != null) File(out, "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return shot
  }

  /** Un disegno vero della finestra (la sorgente del visore si registra) ogni 64 ms, per [ms]. */
  private fun settle(ms: Long) {
    var left = ms
    while (left > 0) {
      advance(64)
      capture().recycle()
      left -= 64
    }
  }

  /** La luminanza relativa più scura nella fascia [top]..[bottom] del riquadro [b] (pixel della finestra). */
  private fun darkest(shot: Bitmap, b: Rect, top: Float, bottom: Float): Float {
    val left = ceil(b.left + b.width * 0.08f).toInt()
    val right = floor(b.right - b.width * 0.08f).toInt()
    val y0 = ceil(top).toInt()
    val y1 = floor(bottom).toInt().coerceAtMost(shot.height)
    val pixels = IntArray((right - left) * (y1 - y0))
    shot.getPixels(pixels, 0, right - left, left, y0, right - left, y1 - y0)
    return pixels.minOf { Color(it).luminance() }
  }

  private fun backButton(): Rect =
    compose.onAllNodesWithContentDescription("Indietro", useUnmergedTree = true).fetchSemanticsNodes().first().boundsInWindow

  /** Il visore con una foto bianca che riempie lo schermo; [layer] va nel livello dello schermo della pagina. */
  private fun viewer(page: @androidx.compose.runtime.Composable () -> Unit) {
    val metrics = compose.activity.resources.displayMetrics
    val aspect = metrics.widthPixels.toFloat() / metrics.heightPixels
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.DARK, dynamicColorEnabled = false) }) {
        FluidFileViewer(count = 1, onBack = {}, content = {
          FluidViewerContent.Image(aspect) {
            Box(Modifier.fillMaxSize().background(Color.White))
            page()
          }
        })
      }
    }
  }

  @Test fun ilMenuVicinoAllaBarraSiVedeIntero() {
    // Una riga a 0,131 dell'altezza: il menu va sopra la parola, subito sotto la riga dei tasti, dove arriva ancora la
    // striscia della barra (in questa finestra la riga dei tasti finisce a circa 94 px e la striscia a circa 210).
    var x = 0.25f
    val words = "Cordiali saluti, Marco".split(' ').map { w ->
      val width = 0.03f * w.length
      FluidRecognizedWord(w, FluidTextQuad.of(Rect(x, 0.131f, x + width, 0.147f)), 0.95f).also { x += width + 0.02f }
    }
    val line = FluidRecognizedLine(words, FluidTextQuad.of(Rect(0.25f, 0.131f, x, 0.147f)))
    val text = FluidRecognizedText(listOf(FluidRecognizedBlock(listOf(line), FluidTextQuad.of(Rect(0f, 0f, 1f, 1f)))), 822, 1782)
    val metrics = compose.activity.resources.displayMetrics
    val state = FluidLiveTextState(metrics.widthPixels.toFloat() / metrics.heightPixels).also { it.show(text) }
    viewer { FluidLiveTextOverlay(state) }
    settle(1_000)
    compose.runOnUiThread { state.selection = FluidTextMatch(0, 1) }
    settle(2_500)
    val shot = capture("menu-vicino-alla-barra")
    val back = backButton()
    val menu = compose.onAllNodesWithTag(FluidLiveTextTags.Menu, useUnmergedTree = true).fetchSemanticsNodes().single().boundsInWindow
    val report = StringBuilder("tasto indietro ${back.bottom} px; menu da ${menu.top} a ${menu.bottom} px\n")
    // Il caso del tablet: il menu entro circa 360 px della barra (qui a densità 2, contro 2,625 sul tablet).
    assertTrue("il menu sta vicino alla barra, dentro la striscia: $report", menu.top < back.bottom + 80f)
    for (tag in listOf(FluidLiveTextTags.MenuCopy, FluidLiveTextTags.MenuSelectAll)) {
      val item = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().single().boundsInWindow
      val middle = (item.top + item.bottom) / 2
      val upper = darkest(shot, item, item.top, middle)
      val lower = darkest(shot, item, middle, item.bottom)
      report.append("$tag: inchiostro più scuro in alto $upper, in basso $lower\n")
      assertTrue("$tag: la metà alta della voce ha l'inchiostro (luminanza $upper): $report", upper < 0.1f)
      assertTrue("$tag: la metà bassa della voce ha l'inchiostro (luminanza $lower): $report", lower < 0.1f)
    }
    File(out, "menu-vicino-alla-barra.txt").writeText(report.toString())
  }

  @Test fun laStrisciaDellaBarraNonCopreIlLivelloSopra() {
    // Due riquadri magenta nel livello: uno sopra la riga del titolo, uno sotto i tasti dove arriva ancora la striscia.
    var titleY by mutableIntStateOf(0)
    var stripY by mutableIntStateOf(0)
    viewer {
      FluidViewerPageLayer {
        val density = LocalDensity.current
        Box(Modifier.offset { IntOffset(with(density) { 180.dp.roundToPx() }, titleY) }.size(40.dp).background(Color.Magenta))
        Box(Modifier.offset { IntOffset(with(density) { 180.dp.roundToPx() }, stripY) }.size(40.dp).background(Color.Magenta))
      }
    }
    settle(600)
    val back = backButton()
    compose.runOnUiThread {
      titleY = (back.center.y - 40f).roundToInt()
      stripY = (back.bottom + 30f).roundToInt()
    }
    settle(1_500)
    val shot = capture("guardia-livello")
    val x = (180 * 2 + 40).coerceAtMost(shot.width - 1)
    val report = StringBuilder()
    for ((name, y) in listOf("sopra la riga del titolo" to titleY + 40, "sotto i tasti, nella striscia" to stripY + 40)) {
      val c = Color(shot.getPixel(x, y))
      report.append("$name ($x, $y): r=${(c.red * 255).roundToInt()} g=${(c.green * 255).roundToInt()} b=${(c.blue * 255).roundToInt()}\n")
      assertTrue("$name: il riquadro magenta del livello si vede: $report", c.red > 0.8f && c.green < 0.25f && c.blue > 0.8f)
    }
    File(out, "guardia-livello.txt").writeText(report.toString())
  }
}

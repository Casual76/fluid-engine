@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import java.util.Locale
import kotlin.math.abs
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
 * M1c (scelta di Alessio del 29/11: «il foglio di condivisione, e ogni vetro grande che entra sopra un fondo scuro, sale
 * già scuro») · Un foglio di vetro col materiale `Liquid` che sale sopra una pagina nera o bianca, con **la lettura vera
 * della sonda** (la miniatura registrata come sul dispositivo e resa in una bitmap hardware, come `F7p33dViewerGlassTest`).
 *
 * Fino a M1b la sonda taceva mentre il foglio volava e leggeva a foglio fermo: sopra il nero il foglio saliva chiaro (corpo
 * ≈140) col testo scuro del tema, e solo dopo l'arrivo si scuriva (in un fotogramma fino a R9, in ≈1,5 s con M1b). Qui,
 * a ogni fotogramma di 16 ms: l'inchiostro del contenuto del foglio (`LocalContentColor`, che segue il lato del vetro), la
 * luce del corpo del vetro vicino alla cima del foglio, quante letture ha chiesto la sonda.
 *
 * Tavole in `build/m1c-tavole/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class M1cSheetGlassTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private var warmUpWas = true
  private var ink: Color = Color.Unspecified

  @Before fun start() {
    warmUpWas = FluidGlassDiagnostics.warmUpEnabled
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = false
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = ::renderThumbnail
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.warmUpEnabled = warmUpWas
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
  }

  /** La miniatura della sonda resa come la rende il lettore della finestra (vedi `F7p33dViewerGlassTest`). */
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

  /**
   * Un fotogramma: l'orologio, il filo principale e, con [draw], un disegno vero della finestra (in Robolectric il disegno
   * non parte da sé: è lui che registra la sorgente e che fa scrivere allo strato del foglio la sua salita).
   */
  private fun frame(draw: Boolean = true): Bitmap? {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
    if (!draw) return null
    val window = compose.activity.window
    val decor = window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, bitmap, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return bitmap
  }

  private fun luminance(pixel: Int): Float = 0.2126f * android.graphics.Color.red(pixel) +
    0.7152f * android.graphics.Color.green(pixel) + 0.0722f * android.graphics.Color.blue(pixel)

  private fun mean(image: Bitmap, box: android.graphics.Rect): Float {
    var sum = 0f
    var n = 0
    for (y in box.top.coerceAtLeast(0) until box.bottom.coerceAtMost(image.height)) {
      for (x in box.left.coerceAtLeast(0) until box.right.coerceAtMost(image.width)) {
        sum += luminance(image.getPixel(x, y)); n++
      }
    }
    return if (n == 0) Float.NaN else sum / n
  }

  private fun pane(): Rect? = compose.onAllNodes(
    SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Condividi"), useUnmergedTree = true,
  ).fetchSemanticsNodes().firstOrNull()?.let { node ->
    val c = node.layoutInfo.coordinates
    val p = c.localToRoot(Offset.Zero)
    Rect(p.x, p.y, p.x + c.size.width, p.y + c.size.height)
  }

  /** Il contenuto del foglio: annota l'inchiostro che il vetro gli dà. */
  @Composable
  private fun InkProbe() {
    val color = LocalContentColor.current
    SideEffect { ink = color }
    Text("Condividi la foto", Modifier.fillMaxWidth().height(120.dp))
  }

  private class Row(val ms: Int, val top: Float, val course: Float, val ink: Float, val body: Float, val requests: Long)

  private fun run(name: String, page: Color, wantsDarkGlass: Boolean, checkBody: Boolean) {
    val open = mutableStateOf(false)
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        val backdrop = rememberGlassBackdrop()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(page))
            FluidGlassSheet(visible = open.value, onDismissRequest = { open.value = false },
              detents = setOf(FluidSheetDetent.Medium), paneTitle = "Condividi") { InkProbe() }
            FluidGlassModalHost(state = host, backdrop = backdrop)
          }
        }
      }
    }
    repeat(12) { frame() }
    val readsBefore = FluidGlassProbeDiagnostics.totalReadings
    val requestsBefore = FluidGlassProbeDiagnostics.totalRequests
    compose.runOnUiThread { open.value = true }
    val dir = File("build/m1c-tavole/$name").apply { deleteRecursively(); mkdirs() }
    val rows = ArrayList<Row>()
    var restRect: Rect? = null
    val frames = 160 // 2,5 s: anche lo scurimento lento di M1b arriva in fondo
    val images = ArrayList<Pair<Int, Bitmap>>()
    for (i in 1..frames) {
      val image = frame(draw = i <= 40 || i % 10 == 0 || i == frames)
      val rect = pane()
      if (i == frames) restRect = rect
      val top = rect?.top ?: Float.NaN
      // Il corpo del vetro: una fascia a destra della maniglia, sotto la cima (il testo sta a sinistra).
      val body = if (image != null && rect != null && top + 70 < view.height) {
        mean(image, android.graphics.Rect((rect.left + rect.width * 0.70f).toInt(), (top + 40).toInt(),
          (rect.left + rect.width * 0.92f).toInt(), (top + 64).toInt()))
      } else Float.NaN
      rows += Row(i * 16, top, Float.NaN, if (ink.isSpecified) ink.luminance() else Float.NaN, body,
        FluidGlassProbeDiagnostics.totalRequests - requestsBefore)
      if (image != null && (i <= 16 || i == frames)) {
        images += i * 16 to Bitmap.createScaledBitmap(image, image.width / 2, image.height / 2, true)
      }
      image?.recycle()
    }
    for ((ms, image) in images) {
      File(dir, "${ms.toString().padStart(4, '0')}.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    val rest = restRect ?: error("il foglio non è arrivato")
    val withCourse = rows.map {
      Row(it.ms, it.top, if (it.top.isFinite()) 1f - (it.top - rest.top) / rest.height else 0f, it.ink, it.body, it.requests)
    }
    val reads = FluidGlassProbeDiagnostics.totalReadings - readsBefore
    val requests = FluidGlassProbeDiagnostics.totalRequests - requestsBefore
    val table = withCourse.filter { it.ms <= 400 || it.ms % 160 == 0 || it.ms == frames * 16 }.joinToString("\n") {
      "%4d ms  cima %7.1f  corsa %5.2f  inchiostro %.2f  corpo %6.1f  richieste %d".format(Locale.ROOT, it.ms, it.top, it.course,
        it.ink, it.body, it.requests)
    }
    println("M1c · $name: letture $reads (richieste $requests)\n$table")

    // Il primo fotogramma in cui il foglio si vede: il primo in cui si muove (prima sta sotto lo schermo a opacità zero,
    // perché l'opacità di un foglio è la sua corsa per quattro).
    val firstSeen = withCourse.indexOfFirst { it.course > 0.01f }
    assertTrue("$name: il foglio si vede salire\n$table", firstSeen >= 0)
    val seen = withCourse.drop(firstSeen)
    // L'inchiostro del contenuto: chiaro sul vetro scuro, scuro sul chiaro, dal primo fotogramma visibile e senza cambi.
    val inkWanted = { l: Float -> if (wantsDarkGlass) l > 0.6f else l < 0.4f }
    assertTrue("$name: al primo fotogramma visibile l'inchiostro è già del suo lato (${seen.first().ink})\n$table",
      inkWanted(seen.first().ink))
    assertTrue("$name: l'inchiostro non cambia lato durante la salita\n$table", seen.all { inkWanted(it.ink) })
    if (checkBody) {
      // Il corpo del vetro, appena il foglio è pieno (l'opacità di un foglio è la corsa per quattro): quello d'arrivo.
      val restBody = withCourse.last { it.body.isFinite() }.body
      val rising = seen.filter { it.course >= 0.3f && it.course < 0.98f && it.body.isFinite() }
      assertTrue("$name: ci sono fotogrammi della salita da misurare\n$table", rising.isNotEmpty())
      val worst = rising.maxOf { abs(it.body - restBody) }
      assertTrue("$name: in salita il corpo si scosta di $worst livelli da quello d'arrivo ($restBody)\n$table", worst <= 20f)
    }
    // Il costo (M1c2): la sonda ferma del foglio legge una volta alla nascita ed esce di scena; mentre il foglio sale
    // la sonda del suo vetro tace come prima: nessuna richiesta dal primo fotogramma in cui si muove all'arrivo.
    // Fino al fotogramma prima dell'arrivo: all'arrivo la sonda rilegge, come prima di M1c.
    val arrived = withCourse.indexOfFirst { it.course >= 0.99f } - 1
    val duringRise = withCourse[arrived].requests - withCourse[firstSeen].requests
    assertTrue("$name: $duringRise richieste alla sonda mentre il foglio sale\n$table", duringRise == 0L)
    assertTrue("$name: la sonda ha letto ($reads)\n$table", reads >= 1)
  }

  @Test @Config(sdk = [35], qualifiers = "w400dp-h900dp-notnight-xhdpi")
  fun `chiaro - sopra il nero il foglio sale gia scuro`() =
    run("chiaro-nero", Color.Black, wantsDarkGlass = true, checkBody = true)

  @Test @Config(sdk = [35], qualifiers = "w400dp-h900dp-notnight-xhdpi")
  fun `chiaro - sopra il bianco il foglio sale chiaro`() =
    run("chiaro-bianco", Color.White, wantsDarkGlass = false, checkBody = false)

  @Test @Config(sdk = [35], qualifiers = "w400dp-h900dp-night-xhdpi")
  fun `scuro - sopra il nero il foglio sale scuro`() =
    run("scuro-nero", Color.Black, wantsDarkGlass = true, checkBody = true)

  @Test @Config(sdk = [35], qualifiers = "w400dp-h900dp-night-xhdpi")
  fun `scuro - sopra il bianco il foglio resta del tema scuro`() =
    run("scuro-bianco", Color.White, wantsDarkGlass = true, checkBody = false)
}

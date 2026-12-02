@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerFileActions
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
 * M1c2 · **La scena del tablet** (rapporto `unione-r10/tablet-B`, «M1c»): il foglio Condividi del visore nel foglio,
 * sopra una foto nera, in tema chiaro. Sul Tab S9 con M1b e con M1c il foglio saliva chiaro (164/255 a 400 ms) col testo
 * nero, e diventava scuro solo a 0,9–1,1 s. La prova di M1c (`M1cSheetGlassTest`) usava un foglio sopra la pagina; qui il
 * foglio di condivisione sta **dentro** il foglio del visore, con l'host dei modali del visore, e campiona il visore.
 *
 * La lettura della sonda è quella vera della miniatura (come `F7p33dViewerGlassTest`). A ogni fotogramma: il bordo alto
 * del foglio di condivisione e la luce del suo vetro in una fascia a metà del foglio. Due tempi del lettore:
 *
 * - **libero**: i numeri tornano un fotogramma dopo la richiesta (`thumbnailDelayMillisForTesting`), come col
 *   RenderThread libero. Qui M1c era verde: al PC non si vedeva il difetto del tablet.
 * - **occupato**, i tempi del Tab S9 mentre il foglio sale: il lettore vero legge solo col RenderThread libero
 *   (`GlassProbeReadGate`), e in un'apertura il RenderThread disegna a ogni fotogramma, quindi la lettura aspetta il tetto,
 *   250 ms, più il fotogramma del lettore. Così cade M1c come sul tablet. Con M1c2 la lettura di nascita del foglio ha il
 *   tetto corto, 33 ms (`GlassProbeUrgentCeilingNanos`, `thumbnailUrgentDelayMillisForTesting`); le altre restano a 250.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-notnight-xhdpi")
class M1c2ViewerShareGlassTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private var warmUpWas = true

  @Before fun start() {
    warmUpWas = FluidGlassDiagnostics.warmUpEnabled
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = false
    // Il vetro nuovo per le lastre, il vetro di prima per Fluid-physics e i gruppi: il compilatore AGSL di Robolectric
    // rifiuta i programmi a otto lastre (program is too large), e senza questo la prima PixelCopy cadeva.
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true,
      refusing = setOf("GlassBody8ShaderString", "GlassBodyFilms8ShaderString", "GlassLight8ShaderString"))
    // Il registro dei fogli (M1c2), se c'e': dove arriva la prima misura.
    org.robolectric.shadows.ShadowLog.setLoggable("FluidSheetProbe", android.util.Log.DEBUG)
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = ::renderThumbnail
    FluidGlassProbeDiagnostics.thumbnailDelayMillisForTesting = 16L
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.warmUpEnabled = warmUpWas
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
  }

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

  private val viewerSheet = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "File")
  private val shareSheet = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Condividi")

  private fun sharePane(): Rect? = compose.onAllNodes(shareSheet, useUnmergedTree = true).fetchSemanticsNodes()
    .firstOrNull()?.let { node ->
      val c = node.layoutInfo.coordinates
      val p = c.localToRoot(Offset.Zero)
      Rect(p.x, p.y, p.x + c.size.width, p.y + c.size.height)
    }

  private class Row(val ms: Int, val top: Float, val course: Float, val body: Float, val requests: Long)

  /** Il ritardo della lettura di nascita (M1c2), se questa versione dell'engine lo conosce. */
  private fun urgentDelay(ms: Long): Boolean = runCatching {
    FluidGlassProbeDiagnostics::class.java.getMethod("setThumbnailUrgentDelayMillisForTesting", Long::class.javaPrimitiveType)
      .invoke(FluidGlassProbeDiagnostics, ms)
  }.isSuccess

  @Test fun `il foglio Condividi del visore sale gia scuro sopra la foto nera`() = shareOverBlackPhoto("libero", "visore-condividi")

  @Test fun `col RenderThread occupato come sul tablet il foglio sale gia scuro`() {
    // Il tetto del lettore vero (250 ms) più il suo fotogramma; la lettura di nascita, il tetto corto (33 ms) più uno.
    FluidGlassProbeDiagnostics.thumbnailDelayMillisForTesting = 266L
    val known = urgentDelay(49L)
    println("M1c2 · RenderThread occupato: lettura di nascita ${if (known) "a 49 ms" else "sconosciuta (prima di M1c2)"}")
    shareOverBlackPhoto("occupato", "visore-condividi-occupato")
  }

  private fun shareOverBlackPhoto(label: String, folder: String) {
    val photo = FluidViewerContent.Image(aspectRatio = 0.75f) { Box(Modifier.fillMaxSize().background(Color.Black)) }
    val item = FluidShareItem(title = "Lancio.jpg", mimeType = "image/jpeg",
      uris = listOf(Uri.parse("content://dev.antigravity.fluidengine.prova/lancio.jpg")), fileName = "Lancio.jpg")
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        val backdrop = rememberGlassBackdrop()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(Color.White)) { Text("Gli allegati in un foglio") }
            FluidFileViewer(count = 1, content = { photo }, fileActions = { FluidViewerFileActions(shareItem = item) },
              onDismissRequest = {})
            FluidGlassModalHost(state = host, backdrop = backdrop)
          }
        }
      }
    }
    repeat(60) { frame()?.recycle() }
    val share = compose.onAllNodes(hasContentDescription("Condividi") and hasClickAction() and hasAnyAncestor(viewerSheet))
      .fetchSemanticsNodes().first()
    val requestsBefore = FluidGlassProbeDiagnostics.totalRequests
    val readsBefore = FluidGlassProbeDiagnostics.totalReadings
    compose.runOnUiThread { share.config[SemanticsActions.OnClick].action?.invoke() }
    val dir = File("build/m1c2-tavole/$folder").apply { deleteRecursively(); mkdirs() }
    val frames = 160
    val rows = ArrayList<Row>()
    var rest: Rect? = null
    for (i in 1..frames) {
      val image = frame(draw = i <= 40 || i % 10 == 0 || i == frames)
      val rect = sharePane()
      if (i == frames) rest = rect
      val top = rect?.top ?: Float.NaN
      // Una fascia larga a metà del foglio (le righe delle azioni sopra il vetro): la luce media la fa il vetro, come la
      // «fascia bassa» misurata sul tablet. Si muove col foglio, quindi ha sotto sempre lo stesso contenuto.
      val bandTop = top + (rect?.height ?: 0f) * 0.55f
      val bandBottom = top + (rect?.height ?: 0f) * 0.62f
      val body = if (image != null && rect != null && bandBottom < view.height) {
        mean(image, android.graphics.Rect((rect.left + rect.width * 0.05f).toInt(), bandTop.toInt(),
          (rect.left + rect.width * 0.95f).toInt(), bandBottom.toInt()))
      } else Float.NaN
      rows += Row(i * 16, top, Float.NaN, body, FluidGlassProbeDiagnostics.totalRequests - requestsBefore)
      if (image != null && (i <= 16 || i == frames)) {
        val small = Bitmap.createScaledBitmap(image, image.width / 2, image.height / 2, true)
        File(dir, "${(i * 16).toString().padStart(4, '0')}.png").outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
      }
      image?.recycle()
    }
    val restRect = rest ?: error("il foglio di condivisione non si è aperto")
    val withCourse = rows.map {
      Row(it.ms, it.top, if (it.top.isFinite()) 1f - (it.top - restRect.top) / restRect.height else 0f, it.body, it.requests)
    }
    val reads = FluidGlassProbeDiagnostics.totalReadings - readsBefore
    val table = withCourse.filter { it.ms <= 400 || it.ms % 160 == 0 || it.ms == frames * 16 }.joinToString("\n") {
      "%4d ms  cima %7.1f  corsa %5.2f  corpo %6.1f  richieste %d".format(Locale.ROOT, it.ms, it.top, it.course, it.body, it.requests)
    }
    val log = org.robolectric.shadows.ShadowLog.getLogsForTag("FluidSheetProbe").joinToString("\n") { "  " + it.msg }
    println("M1c2 · il foglio Condividi del visore, lettore $label: letture $reads\n$table\nregistro FluidSheetProbe:\n$log")
    val restBody = withCourse.last { it.body.isFinite() }.body
    assertTrue("a riposo il vetro del foglio sopra la foto nera è scuro ($restBody)\n$table", restBody < 80f)
    // Prima (M1b, M1c sul tablet): sale chiaro (≈110–160) e si scurisce dopo l'arrivo.
    val rising = withCourse.filter { it.course >= 0.3f && it.course < 0.98f && it.body.isFinite() }
    assertTrue("ci sono fotogrammi della salita da misurare\n$table", rising.isNotEmpty())
    val worst = rising.maxOf { abs(it.body - restBody) }
    assertTrue("in salita il vetro si scosta di $worst livelli da quello d'arrivo ($restBody)\n$table", worst <= 20f)
  }
}

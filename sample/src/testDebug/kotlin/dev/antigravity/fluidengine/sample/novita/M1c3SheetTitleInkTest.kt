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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheet
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerFileActions
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import java.util.Locale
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
 * M1c3 · **Il titolo del foglio non si vede mai col colore sbagliato.** Sul Tab S9 con M1c2 (R12, `unione-r12/tablet`,
 * punto 1) il foglio Condividi sopra Lancio.jpg saliva scuro, ma in 2 aperture su 5 il primo fotogramma in cui il titolo
 * si distingueva lo mostrava **nero** sul vetro ancora chiaro, e 16–18 ms dopo tutto diventava scuro col titolo bianco: la
 * prima lettura della sonda ferma (31–53 ms dalla nascita) arrivava dopo il primo fotogramma visibile.
 *
 * **Gli orologi.** Il passo delle prove di prima (`advanceTimeByFrame` + `idleFor(16)`) fa avanzare l'orologio di Compose
 * di 16 ms e quello di sistema di circa 31 (`M1c3ClockStepTest`): la salita del foglio va col primo, i ritardi della sonda
 * e i tempi dei `postDelayed` col secondo, che correva il doppio, e una lettura «a 81 ms» arrivava a metà della salita che
 * avrebbe sul telefono. L'orologio di sistema non si può fermare (anche la cattura del fotogramma lo porta avanti), quindi
 * qui a ogni passo è **l'orologio di Compose a raggiungere quello di sistema**: i passi diventano di circa 30 ms, ma la
 * salita del foglio e i ritardi della sonda vanno sullo stesso tempo, come sul telefono. Le righe dicono il tempo di Compose
 * dal tocco e quanto i due orologi restano distanti (meno di un fotogramma).
 *
 * I tempi del tablet: le letture tornano dopo 266 ms (il tetto del lettore col RenderThread occupato più un
 * fotogramma), quella di nascita del foglio dopo 49, 81 o 113 ms. Sul tablet arrivava fra 31 e 53 ms dalla nascita, e
 * nelle due aperture sbagliate dopo il primo fotogramma visibile: lì il primo fotogramma del foglio costa 25–45 ms e il
 * foglio si vede presto; al PC i fotogrammi sono tutti di 16 ms e il foglio si vede 80–100 ms dopo la nascita, quindi la
 * lettura «dopo il primo fotogramma visibile» è quella a 113 ms. I fotogrammi prima del tocco si catturano: in Robolectric
 * senza cattura la finestra non disegna, e lo sfondo del foglio non sarebbe registrato alla sua nascita. Sulla
 * pagina c'è un tasto di vetro che la legge, come la barra di una schermata vera: così lo sfondo della pagina è già
 * registrato quando il foglio nasce. Senza, la prima lettura del foglio salterebbe, e il lettore delle prove la dice saltata
 * solo dopo il suo ritardo (il lettore vero aspetta prima e prepara la miniatura dopo). A ogni fotogramma
 * si guarda il titolo nei pixel: la luce mediana del suo riquadro è il vetro, i pixel più scuri e più chiari sono le
 * lettere. Lettere più scure del vetro di oltre 12 livelli = il titolo si distingue nero. Non deve succedere mai; a
 * riposo il titolo è chiaro sul vetro scuro.
 *
 * Il foglio Condividi in due scene. **Sopra una pagina nera** (`FluidShareSheet` da solo, il titolo «Lancio.jpg»): nasce
 * col lato del tema, chiaro, come sul tablet, e finché la misura non arriva il suo titolo si vede nero. **Dentro il
 * visore** con una foto nera (la scena di `M1c2ViewerShareGlassTest`): lì al PC il foglio nasce già scuro (il visore dice
 * «scuro» a `GlassDefaults.isDarkSurface`) e il difetto non si vede; resta come guardia. La scena della galleria
 * (`F8p27AttachmentsScene`) al PC non serve: Robolectric non ha l'anteprima delle foto JPG, e Lancio.jpg è un fondo chiaro.
 * Più un foglio di vetro qualunque sopra una pagina nera, e la guardia: senza nessuna lettura il foglio si mostra lo
 * stesso (al più 150 ms di attesa, poi la riserva di M1b).
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-notnight-xhdpi")
class M1c3SheetTitleInkTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private var warmUpWas = true

  @Before fun start() {
    warmUpWas = FluidGlassDiagnostics.warmUpEnabled
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = false
    // Il compilatore AGSL di Robolectric rifiuta i programmi a otto lastre (program is too large): il vetro di prima per
    // quelle superfici, `Liquid` per le lastre semplici (come `M1c2ViewerShareGlassTest`).
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true,
      refusing = setOf("GlassBody8ShaderString", "GlassBodyFilms8ShaderString", "GlassLight8ShaderString"))
    org.robolectric.shadows.ShadowLog.setLoggable("FluidSheetProbe", android.util.Log.DEBUG)
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = ::renderThumbnail
    // I tempi del tablet col RenderThread occupato: il tetto (250 ms) più un fotogramma.
    FluidGlassProbeDiagnostics.thumbnailDelayMillisForTesting = 266L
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

  private var systemStart = Long.MIN_VALUE
  private var composeStart = 0L

  /** Quanto l'orologio di sistema è avanti (+) o indietro (−) su quello di Compose, dall'inizio della prova. */
  private fun clockSkew(): Long =
    (android.os.SystemClock.uptimeMillis() - systemStart) - (compose.mainClock.currentTime - composeStart)

  /**
   * Un passo: l'orologio di Compose avanza di un fotogramma, o di più se quello di sistema è già avanti (i fotogrammi di
   * Compose sono di 16 ms: resta indietro di meno di uno); poi quello di sistema raggiunge Compose se è indietro. Così i
   * due orologi vanno insieme, come sul telefono, dove sono lo stesso.
   */
  private fun frame(draw: Boolean = true): Bitmap? {
    if (systemStart == Long.MIN_VALUE) {
      systemStart = android.os.SystemClock.uptimeMillis()
      composeStart = compose.mainClock.currentTime
    }
    Snapshot.sendApplyNotifications()
    val ahead = clockSkew()
    if (ahead >= 16L) compose.mainClock.advanceTimeBy(ahead) else compose.mainClock.advanceTimeByFrame()
    val behind = -clockSkew()
    if (behind > 0L) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(behind))
    else shadowOf(Looper.getMainLooper()).idle()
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

  /** Un fotogramma del titolo: la luce del vetro (mediana) e quanto le lettere vanno sotto e sopra (3° e 97° percentile). */
  private class Ink(val ms: Int, val glass: Float, val darker: Float, val lighter: Float, val system: Long = -1L) {
    /** Il titolo si distingue nero sul vetro: lettere scure, ben sotto il vetro e più di quanto qualcosa vada sopra. */
    val wrong: Boolean get() = darker > 12f && darker > lighter + 4f
    val readable: Boolean get() = darker > 12f || lighter > 12f
    override fun toString() = "%4d ms (sistema %+3d)  vetro %6.1f  lettere sotto %5.1f  sopra %5.1f%s".format(Locale.ROOT,
      ms, system, glass, darker, lighter, if (wrong) "  <- titolo nero" else "")
  }

  private fun inkOf(image: Bitmap, box: Rect, ms: Int, system: Long): Ink? {
    val top = box.top.toInt().coerceAtLeast(0)
    val bottom = box.bottom.toInt().coerceAtMost(image.height)
    val left = box.left.toInt().coerceAtLeast(0)
    val right = box.right.toInt().coerceAtMost(image.width)
    if (bottom - top < 6 || right - left < 6) return null
    val values = ArrayList<Float>((bottom - top) * (right - left))
    for (y in top until bottom) for (x in left until right) values += luminance(image.getPixel(x, y))
    values.sort()
    val median = values[values.size / 2]
    val p03 = values[(values.size * 0.03f).toInt()]
    val p97 = values[(values.size * 0.97f).toInt().coerceAtMost(values.size - 1)]
    return Ink(ms, median, median - p03, p97 - median, system)
  }

  private fun titleBox(text: String, inside: SemanticsMatcher): Rect? =
    compose.onAllNodes(hasText(text) and hasAnyAncestor(inside), useUnmergedTree = true).fetchSemanticsNodes()
      .firstOrNull()?.boundsInRoot

  /** I fotogrammi dal tocco: il titolo [text] dentro [inside] in ogni fotogramma in cui è nello schermo. */
  private fun watchTitle(label: String, text: String, inside: SemanticsMatcher, frames: Int = 40): List<Ink> {
    val dir = File("build/m1c3-tavole/$label").apply { deleteRecursively(); mkdirs() }
    val rows = ArrayList<Ink>()
    val tapCompose = compose.mainClock.currentTime
    for (i in 1..frames) {
      val image = frame() ?: continue
      val box = titleBox(text, inside)
      val ms = (compose.mainClock.currentTime - tapCompose).toInt()
      if (box != null && box.top >= 0f && box.bottom <= view.height) inkOf(image, box, ms, clockSkew())?.let { rows += it }
      if (i <= 14 || i == frames) {
        val small = Bitmap.createScaledBitmap(image, image.width / 2, image.height / 2, true)
        File(dir, "${(compose.mainClock.currentTime - tapCompose).toString().padStart(4, '0')}.png").outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
      }
      image.recycle()
    }
    return rows
  }

  private fun report(label: String, rows: List<Ink>) {
    val log = org.robolectric.shadows.ShadowLog.getLogsForTag("FluidSheetProbe").joinToString("\n") { "  " + it.msg }
    println("M1c3 · $label (orologio di sistema avanti di ${clockSkew()} ms su Compose)\n" +
      "${rows.joinToString("\n") { "  $it" }}\nregistro FluidSheetProbe:\n$log")
  }

  /** Il ritardo della lettura di nascita (M1c2): c'è dalla base di M1c3. */
  private fun birthDelay(ms: Long) {
    FluidGlassProbeDiagnostics.thumbnailUrgentDelayMillisForTesting = ms
  }

  private val viewerSheet = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "File")
  private val shareSheet = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Condividi")

  private fun openShareOverBlackPhoto(label: String): List<Ink> {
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
    compose.runOnUiThread { share.config[SemanticsActions.OnClick].action?.invoke() }
    val rows = watchTitle(label, "Lancio.jpg", shareSheet)
    report("il titolo del foglio Condividi, $label", rows)
    return rows
  }

  private fun assertNeverBlack(label: String, rows: List<Ink>) {
    val table = rows.joinToString("\n") { "  $it" }
    assertTrue("$label: il titolo non è mai entrato nello schermo\n$table", rows.isNotEmpty())
    val wrong = rows.filter { it.wrong }
    assertTrue("$label: il titolo si vede nero a ${wrong.map { it.ms }} ms\n$table", wrong.isEmpty())
    val rest = rows.last()
    assertTrue("$label: a riposo il titolo è chiaro sul vetro scuro\n$table", rest.lighter > 40f && rest.glass < 90f)
  }

  /** Un tasto di vetro in cima alla pagina, che la legge: come la barra di una schermata vera. */
  @androidx.compose.runtime.Composable
  private fun PageGlass(backdrop: dev.antigravity.fluidengine.ui.fluid.GlassBackdropState) {
    androidx.compose.foundation.layout.Column(Modifier.padding(24.dp)) {
      dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton(onClick = {}, backdrop = backdrop) {
        Box(Modifier.padding(11.dp).background(Color.White))
      }
    }
  }

  /** Il foglio Condividi da solo sopra una pagina nera: nasce col lato del tema (chiaro), come sul tablet. */
  private fun openShareOverBlackPage(label: String): List<Ink> {
    val item = FluidShareItem(title = "Lancio.jpg", mimeType = "image/jpeg",
      uris = listOf(Uri.parse("content://dev.antigravity.fluidengine.prova/lancio.jpg")), fileName = "Lancio.jpg")
    val open = mutableStateOf(false)
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        val backdrop = rememberGlassBackdrop()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(Color.Black))
            PageGlass(backdrop)
            FluidShareSheet(item = item.takeIf { open.value }, onDismissRequest = { open.value = false })
            FluidGlassModalHost(state = host, backdrop = backdrop)
          }
        }
      }
    }
    repeat(12) { frame()?.recycle() }
    compose.runOnUiThread { open.value = true }
    val rows = watchTitle(label, "Lancio.jpg", shareSheet)
    report("il titolo del foglio Condividi sopra una pagina nera, $label", rows)
    return rows
  }

  @Test fun `Condividi sopra una pagina nera - lettura di nascita a 49 ms`() {
    birthDelay(49L)
    assertNeverBlack("Condividi sopra il nero, 49 ms", openShareOverBlackPage("condividi-pagina-49"))
  }

  @Test fun `Condividi sopra una pagina nera - lettura di nascita a 81 ms`() {
    birthDelay(81L)
    assertNeverBlack("Condividi sopra il nero, 81 ms", openShareOverBlackPage("condividi-pagina-81"))
  }

  @Test fun `Condividi sopra una pagina nera - lettura di nascita a 113 ms`() {
    birthDelay(113L)
    assertNeverBlack("Condividi sopra il nero, 113 ms", openShareOverBlackPage("condividi-pagina-113"))
  }

  @Test fun `Condividi sopra la foto nera - lettura di nascita a 49 ms`() {
    birthDelay(49L)
    assertNeverBlack("lettura di nascita a 49 ms", openShareOverBlackPhoto("condividi-49"))
  }

  @Test fun `Condividi sopra la foto nera - lettura di nascita a 113 ms`() {
    birthDelay(113L)
    assertNeverBlack("lettura di nascita a 113 ms", openShareOverBlackPhoto("condividi-113"))
  }

  private fun openGlassSheetOverBlack(label: String): List<Ink> {
    val open = mutableStateOf(false)
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        val backdrop = rememberGlassBackdrop()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(Color.Black))
            PageGlass(backdrop)
            FluidGlassSheet(visible = open.value, onDismissRequest = { open.value = false },
              detents = setOf(FluidSheetDetent.Medium), paneTitle = "Foglio") {
              Text("Il titolo del foglio", Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
                fontSize = 28.sp, fontWeight = FontWeight.Bold)
            }
            FluidGlassModalHost(state = host, backdrop = backdrop)
          }
        }
      }
    }
    repeat(12) { frame()?.recycle() }
    compose.runOnUiThread { open.value = true }
    val rows = watchTitle(label, "Il titolo del foglio", SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Foglio"))
    report("il titolo di un foglio di vetro sopra il nero, $label", rows)
    return rows
  }

  @Test fun `un foglio di vetro sopra il nero - lettura di nascita a 49 ms`() {
    birthDelay(49L)
    assertNeverBlack("foglio sopra il nero, 49 ms", openGlassSheetOverBlack("foglio-49"))
  }

  @Test fun `un foglio di vetro sopra il nero - lettura di nascita a 113 ms`() {
    birthDelay(113L)
    assertNeverBlack("foglio sopra il nero, 113 ms", openGlassSheetOverBlack("foglio-113"))
  }

  @Test fun `senza nessuna lettura il foglio si mostra lo stesso`() {
    // La sonda non legge mai (nessuna miniatura): il foglio non aspetta per sempre il suo lato.
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = { null }
    val rows = openGlassSheetOverBlack("senza-lettura")
    val firstReadable = rows.firstOrNull { it.readable }
    assertTrue("senza letture il titolo non si vede mai\n${rows.joinToString("\n") { "  $it" }}", firstReadable != null)
    // L'attesa è al più 150 ms dalla nascita, più la comparsa (48 ms) e qualche fotogramma.
    assertTrue("senza letture il titolo compare a ${firstReadable!!.ms} ms, oltre 320\n${rows.joinToString("\n") { "  $it" }}",
      firstReadable.ms <= 320)
  }
}

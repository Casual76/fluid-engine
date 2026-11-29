package dev.antigravity.fluidengine.sample

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.RenderNode
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import android.view.View
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidZoomState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassNamespace
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPresentation
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerThumbnail
import dev.antigravity.fluidengine.ui.fluid.viewer.currentFluidViewerZoom
import dev.antigravity.fluidengine.ui.fluid.viewer.fluidFileViewerRoute
import dev.antigravity.fluidengine.ui.fluid.viewer.fluidViewerThumbnail
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.ceil
import kotlin.math.floor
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
 * F7.33f · L'ora e le icone di sistema seguono la striscia della barra in alto del visore (D6 di F7.33, Alessio: B),
 * con **la lettura vera della sonda** (la miniatura resa in una bitmap hardware, come in F7.33d). Il visore comandava le
 * icone dal tipo di file (`ViewerSystemBars`: chiare sulle foto, del tema sul resto): sul Tab S9 (tablet R8, 28/11), in
 * scuro, l'ora era bianca sopra il PDF bianco.
 *
 * Si legge `isAppearanceLightStatusBars` della finestra (vero = icone scure). Robolectric non disegna la barra di sistema:
 * le tavole (`tavole`) la ricostruiscono sopra la cattura vera, con i colori delle icone di AOSP.
 *
 * PNG e misure in `build/reports/f7-33f/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class F7p33fStatusBarTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out = File("build/reports/f7-33f")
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

  // ---- Gli attrezzi (quelli di F7.33d) ----------------------------------------------------------------------------

  /** La miniatura della sonda (un `GraphicsLayer` già registrato), resa come la rende il lettore della finestra. */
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

  /** Le icone della barra di stato scure (la barra «chiara»), adesso. */
  private fun darkIcons(): Boolean {
    val window = compose.activity.window
    return WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars
  }

  /** I valori di [darkIcons] uno per fotogramma, da [watch] in poi (per lo sfarfallio). */
  private val seen = mutableListOf<Pair<Long, Boolean>>()
  private var watching = false
  private fun watch() {
    seen.clear()
    watching = true
  }

  /** Quante volte le icone hanno cambiato lato nei fotogrammi guardati. */
  private fun changes(): Int = seen.zipWithNext().count { (a, b) -> a.second != b.second }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      if (watching) seen += SystemClock.uptimeMillis() to darkIcons()
      left -= 16
    }
  }

  private val updateDisplayList = View::class.java.getDeclaredMethod("updateDisplayListIfDirty").apply { isAccessible = true }
  private val canHaveDisplayList = View::class.java.getDeclaredMethod("canHaveDisplayList").apply { isAccessible = true }

  /**
   * Un disegno della finestra come `ViewRootImpl.draw` sul dispositivo (quello di F7.33e): prima gli `OnDrawListener`
   * (la sonda sente i fotogrammi della finestra e rilegge una pagina che cambia da sola), poi la vista registra ciò che è
   * cambiato. Dove la vista non può registrare da sola, una PixelCopy.
   */
  private fun drawWindow() {
    val view = compose.activity.window.decorView
    view.viewTreeObserver.dispatchOnDraw()
    if (canHaveDisplayList.invoke(view) == true) {
      updateDisplayList.invoke(view)
    } else {
      val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
      PixelCopy.request(compose.activity.window, bitmap, { }, Handler(Looper.getMainLooper()))
      shadowOf(Looper.getMainLooper()).idle()
      bitmap.recycle()
    }
  }

  private fun settle(ms: Long) {
    var left = ms
    while (left > 0) {
      advance(32)
      drawWindow()
      left -= 32
    }
  }

  private fun onUi(action: () -> Unit) {
    compose.runOnUiThread(action)
    Snapshot.sendApplyNotifications()
  }

  /** La striscia in alto della finestra, col PixelCopy. */
  private fun captureTop(bottom: Int): Bitmap {
    val window = compose.activity.window
    val view = window.decorView
    val bitmap = Bitmap.createBitmap(view.width, bottom, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, android.graphics.Rect(0, 0, view.width, bottom), bitmap, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return bitmap
  }

  private fun backButton(): Rect =
    compose.onAllNodesWithContentDescription("Indietro", useUnmergedTree = true).fetchSemanticsNodes().first().boundsInWindow

  /** Il corpo del vetro (la mediana delle luminanze) e l'inchiostro chiaro e scuro, come alfa efficaci (F7.33d). */
  private class Glyph(val body: Float, val lightAlpha: Float, val darkAlpha: Float)

  private fun glyph(shot: Bitmap, bounds: Rect): Glyph {
    val inset = 0.22f
    val left = ceil(bounds.left + bounds.width * inset).toInt()
    val right = floor(bounds.right - bounds.width * inset).toInt()
    val top = ceil(bounds.top + bounds.height * inset).toInt()
    val bottom = floor(bounds.bottom - bounds.height * inset).toInt().coerceAtMost(shot.height)
    val pixels = IntArray((right - left) * (bottom - top))
    shot.getPixels(pixels, 0, right - left, left, top, right - left, bottom - top)
    val values = FloatArray(pixels.size) { Color(pixels[it]).luminance() }.apply { sort() }
    val body = values[values.size / 2]
    val low = values[values.size / 100]
    val high = values[values.lastIndex - values.size / 100]
    val light = if (body < 0.99f) ((high - body) / (1f - body)).coerceIn(0f, 1f) else 0f
    val dark = if (body > 0.01f) ((body - low) / body).coerceIn(0f, 1f) else 0f
    return Glyph(body, light, dark)
  }

  // ---- Le scene ---------------------------------------------------------------------------------------------------

  private var themeDark by mutableStateOf(false)

  /** La foto: tutta di un colore ([paper]), divisa in verticale ([split], il bianco a sinistra), o con una fascia ([band]). */
  private var paper by mutableStateOf(Color.Black)
  private var split by mutableStateOf(Float.NaN)
  private var band by mutableStateOf(0f)
  private var zoom: FluidZoomState? = null

  private val photo: () -> FluidViewerContent = {
    val metrics = compose.activity.resources.displayMetrics
    FluidViewerContent.Image(metrics.widthPixels.toFloat() / metrics.heightPixels) {
      zoom = currentFluidViewerZoom()
      Box(Modifier.fillMaxSize().drawBehind {
        val s = split
        if (s.isNaN()) {
          drawRect(paper)
          if (band > 0f) drawRect(Color.Black, size = Size(size.width, size.height * band))
        } else {
          drawRect(Color.White, size = Size(size.width * s, size.height))
          drawRect(Color.Black, topLeft = Offset(size.width * s, 0f), size = Size(size.width * (1 - s), size.height))
        }
      })
    }
  }

  /** Un documento bianco che riempie la pagina, come le pagine del PDF sotto la barra (fondo del tema). */
  private val document: () -> FluidViewerContent = {
    FluidViewerContent.Custom { Box(Modifier.fillMaxSize().background(Color.White)) }
  }

  /** La scena di adesso: la prova chiama `setContent` una volta sola, e cambia scena da qui (una composizione nuova). */
  private var scene by mutableStateOf<(@Composable () -> Unit)?>(null)
  private var sceneId by mutableIntStateOf(0)
  private var contentSet = false

  private fun show(content: @Composable () -> Unit) {
    if (!contentSet) {
      scene = content
      contentSet = true
      compose.setContent { key(sceneId) { scene?.invoke() } }
    } else {
      onUi {
        scene = content
        sceneId++
      }
    }
  }

  @Composable
  private fun Themed(content: @Composable () -> Unit) {
    val dark = themeDark
    FluidTheme(settings = remember(dark) {
      EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false)
    }, content = content)
  }

  /** Il visore da solo (la sua barra), come nella galleria. */
  private var viewerShown by mutableStateOf(false)

  /**
   * Il visore da solo (la sua barra), come nella galleria. Si apre dopo che il tema si è assestato, come quando lo apre
   * l'utente; con [first] nasce insieme al tema, come la prima pagina di un'Activity che apre un file.
   */
  private fun standalone(dark: Boolean, content: () -> FluidViewerContent, first: Boolean = false) {
    themeDark = dark
    viewerShown = first
    show {
      Themed {
        Box(Modifier.fillMaxSize()) {
          if (viewerShown) FluidFileViewer(count = 1, onBack = {}, content = { content() })
        }
      }
    }
    if (!first) {
      settle(320)
      onUi { viewerShown = true }
    }
  }

  private lateinit var nav: NavHostController

  /** Il visore in una rotta di `FluidNavHost` (la barra dell'host), come «Un PDF di 3000 pagine» del tablet. */
  private fun route(dark: Boolean, content: () -> FluidViewerContent) {
    themeDark = dark
    show {
      Themed {
        nav = rememberFluidNavController()
        val ns = rememberFluidGlassNamespace()
        FluidNavHost(nav, "griglia") {
          composable("griglia") {
            Box(Modifier.fillMaxSize()) {
              Box(Modifier.padding(top = 160.dp, start = 24.dp).size(110.dp, 72.dp).background(Color.Gray)
                .fluidViewerThumbnail(FluidViewerThumbnail(0, ns)))
            }
          }
          fluidFileViewerRoute("file/{index}", listOf(navArgument("index") { type = NavType.IntType }),
            initial = { it.arguments!!.getInt("index") }, thumbnail = { _, i -> FluidViewerThumbnail(i, ns) }) {
            FluidFileViewer(count = 1, content = { content() }, onBack = { nav.popBackStack() })
          }
        }
      }
    }
  }

  private var opened by mutableStateOf(false)

  /** Il visore che l'app apre e toglie ([opened]), nella forma [form], sopra una pagina del tema. */
  private fun presented(dark: Boolean, form: FluidViewerPresentation, content: () -> FluidViewerContent) {
    themeDark = dark
    opened = false
    show {
      Themed {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            if (opened) FluidFileViewer(count = 1, content = { content() }, onDismissRequest = { opened = false },
              presentation = form)
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
  }

  private fun back() = onUi { compose.activity.onBackPressedDispatcher.onBackPressed() }

  // ---- 1 · Il lato delle icone: sopra cosa sta la barra -----------------------------------------------------------

  private fun iconsOver(name: String, open: () -> Unit): Boolean {
    open()
    settle(1_400)
    val value = darkIcons()
    File(out, "$name.txt").writeText("icone scure=$value\n")
    return value
  }

  @Test fun inScuroSopraUnaPaginaBiancaLOraEScura() {
    // Il caso del Tab S9 (tablet R8): in scuro, la pagina bianca sotto la barra, l'ora bianca sul bianco.
    assertTrue("tema scuro, documento bianco: icone scure", iconsOver("documento-scuro") { standalone(true, document) })
  }

  @Test fun inChiaroSopraUnaPaginaBiancaLOraEScura() {
    assertTrue("tema chiaro, documento bianco: icone scure", iconsOver("documento-chiaro") { standalone(false, document) })
  }

  @Test fun sopraLaCartaDiUnaFotoLOraEScuraInScuro() {
    paper = Color.White
    assertTrue("tema scuro, foto bianca: icone scure", iconsOver("foto-chiara-scuro") { standalone(true, photo) })
  }

  @Test fun sopraLaCartaDiUnaFotoLOraEScuraInChiaro() {
    paper = Color.White
    assertTrue("tema chiaro, foto bianca: icone scure", iconsOver("foto-chiara-chiaro") { standalone(false, photo) })
  }

  @Test fun sopraUnaFotoScuraLOraEChiara() {
    paper = Color.Black
    assertTrue("tema chiaro, foto nera: icone chiare", !iconsOver("foto-scura-chiaro") { standalone(false, photo) })
    assertTrue("tema scuro, foto nera: icone chiare", !iconsOver("foto-scura-scuro") { standalone(true, photo) })
  }

  @Test fun unaFotoAMetaInChiaroLOraSegueLaBarraChiara() {
    // D9 e D-3 (F7.33d): a cavallo la barra resta del tema dell'app; in chiaro è chiara col titolo scuro, e l'ora con lei.
    split = 0.5f
    assertTrue("tema chiaro, foto a metà: la barra resta chiara, icone scure", iconsOver("foto-a-meta-chiaro") { standalone(false, photo) })
  }

  @Test fun unaFotoAMetaInScuroLOraSegueLaBarraScura() {
    split = 0.7f
    assertTrue("tema scuro, foto a metà: la barra resta scura, icone chiare", !iconsOver("foto-a-meta-scuro") { standalone(true, photo) })
  }

  @Test fun ilVisoreComePrimaPaginaTieneLeSueIcone() {
    // Guardia: un'Activity che apre un file, il tema e il visore nascono insieme. Il tema rimette le barre anche un attimo
    // dopo (un `post`, F6B.12); da F7.33f le icone del visore le scrive lui stesso, e il `post` le rilegge giuste. Sulla
    // base non è caduta (nella prima corsa sì, in una tavola: dipende dall'ordine dei messaggi), quindi non conta come rossa.
    paper = Color.Black
    assertTrue("tema chiaro, foto nera, visore come prima pagina: icone chiare",
      !iconsOver("prima-pagina-foto-scura-chiaro") { standalone(false, photo, first = true) })
  }

  // ---- 2 · I tempi: il giro della barra e la pagina che cambia da sola ---------------------------------------------

  @Test fun loZoomFaGirareLOraConLaBarraUnaVolta() {
    // Tema scuro, la foto con una fascia nera in alto e il resto bianco: a scala 1 la barra sta sul nero (icone chiare),
    // ingrandita a 2,5× sulla carta (icone scure). Le icone cambiano una volta, quando il simbolo della barra gira:
    // dopo che il bianco del simbolo vecchio è svanito e non oltre la comparsa del nero (più due fotogrammi, il tema che
    // le scrive arriva al fotogramma dopo).
    paper = Color.White
    band = 0.2f
    standalone(true, photo)
    FluidGlassProbeDiagnostics.thumbnailDelayMillisForTesting = 20L
    settle(1_500)
    val before = darkIcons()
    val back = backButton()
    val bottom = ceil(back.bottom + 8f).toInt()
    advance(400)
    watch()
    val start = SystemClock.uptimeMillis()
    onUi { zoom?.zoomTo(2.5f) }
    val frames = mutableListOf<Triple<Long, Glyph, Boolean>>()
    while (SystemClock.uptimeMillis() - start < 1_300) {
      advance(32)
      val shot = captureTop(bottom)
      frames += Triple(SystemClock.uptimeMillis() - start, glyph(shot, back), darkIcons())
      shot.recycle()
    }
    watching = false
    val gone = frames.firstOrNull { it.second.lightAlpha < 0.2f }?.first
    val appear = frames.firstOrNull { it.second.darkAlpha > 0.2f && it.second.darkAlpha > it.second.lightAlpha }?.first
    // Le icone si leggono a ogni fotogramma (16 ms), il simbolo ogni 32 ms.
    val flip = seen.firstOrNull { it.second }?.first?.minus(start)
    File(out, "giro.tsv").writeText("ms\tcorpo\talfa_chiara\talfa_scura\ticone_scure\n" + frames.joinToString("\n") { (t, g, d) ->
      "$t\t${"%.3f".format(g.body)}\t${"%.2f".format(g.lightAlpha)}\t${"%.2f".format(g.darkAlpha)}\t$d"
    })
    File(out, "giro.txt").writeText("prima: icone scure=$before; il bianco del simbolo svanito a $gone ms, il nero compare a " +
      "$appear ms, le icone girano a $flip ms; cambi nei fotogrammi: ${changes()}\n")
    assertTrue("prima, sopra la fascia nera: icone chiare", !before)
    assertTrue("dopo, sopra la carta: icone scure (${frames.last()})", frames.last().third)
    assertEquals("le icone cambiano una volta sola: $seen", 1, changes())
    assertTrue("il simbolo gira ($gone, $appear)", gone != null && appear != null)
    assertTrue("le icone girano col simbolo della barra: $flip ms, simbolo bianco svanito a $gone, nero a $appear",
      flip != null && flip >= gone!! - 32 && flip <= appear!! + 48)
  }

  @Test fun laFotoCheArrivaFaGirareLOra() {
    // F7.33e: la foto che finisce di caricarsi cambia solo il suo strato, senza zoom né scorrimento; la barra rilegge, e
    // l'ora gira con lei.
    paper = Color(0xFF141414)
    standalone(true, photo)
    settle(1_500)
    val before = darkIcons()
    advance(400)
    watch()
    onUi { paper = Color.White }
    settle(1_500)
    watching = false
    File(out, "foto-che-arriva.txt").writeText("segnaposto: icone scure=$before; foto arrivata: ${darkIcons()}; cambi ${changes()}\n")
    assertTrue("sul segnaposto scuro: icone chiare", !before)
    assertTrue("arrivata la foto bianca: icone scure", darkIcons())
    assertEquals("un cambio solo: $seen", 1, changes())
  }

  // ---- 3 · Il ripristino all'uscita ---------------------------------------------------------------------------------

  @Test fun laRottaInScuroSulPdfBiancoEIlRitorno() {
    route(true, document)
    settle(400)
    val grid = darkIcons()
    watch()
    onUi { nav.navigate("file/0") }
    settle(1_400)
    val open = darkIcons()
    val openChanges = changes()
    back()
    settle(1_200)
    watching = false
    File(out, "rotta-scuro.txt").writeText("griglia: icone scure=$grid; visore sul bianco: $open (cambi all'apertura $openChanges); " +
      "dopo il ritorno: ${darkIcons()}; tutti: $seen\n")
    assertTrue("la griglia in scuro: icone chiare", !grid)
    assertTrue("il visore in scuro sopra la pagina bianca: icone scure", open)
    assertTrue("all'apertura un cambio solo ($openChanges)", openChanges <= 1)
    assertTrue("tornati alla griglia: icone chiare del tema", !darkIcons())
  }

  @Test fun laRottaInChiaroSullaFotoNeraEIlRitorno() {
    paper = Color.Black
    route(false, photo)
    settle(400)
    val grid = darkIcons()
    onUi { nav.navigate("file/0") }
    settle(1_400)
    val open = darkIcons()
    back()
    settle(1_200)
    assertTrue("la griglia in chiaro: icone scure", grid)
    assertTrue("il visore sulla foto nera: icone chiare", !open)
    assertTrue("tornati alla griglia: icone scure del tema", darkIcons())
  }

  @Test fun ilBackPredittivoAnnullatoNonFaSfarfallareLOra() {
    // Mentre il dito tira indietro, la barra dell'host legge le due pagine insieme: le icone restano quelle decise sul
    // file, e annullato il gesto non ripassano dal lato di partenza. Poi l'indietro vero le rimette del tema.
    route(true, document)
    settle(400)
    onUi { nav.navigate("file/0") }
    settle(1_400)
    val open = darkIcons()
    watch()
    val dispatcher = compose.activity.onBackPressedDispatcher
    onUi { dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 900f, 0f, BackEventCompat.EDGE_LEFT)) }
    for (i in 1..10) {
      onUi { dispatcher.dispatchOnBackProgressed(BackEventCompat(16f * i, 900f, 0.03f * i, BackEventCompat.EDGE_LEFT)) }
      advance(16)
      drawWindow()
    }
    onUi { dispatcher.dispatchOnBackCancelled() }
    settle(1_200)
    val during = seen.map { it.second }.distinct()
    watching = false
    val cancelled = darkIcons()
    back()
    settle(1_200)
    File(out, "back-predittivo.txt").writeText("aperto: icone scure=$open; durante e dopo l'annullo: $during; dopo l'indietro: ${darkIcons()}\n")
    assertTrue("aperto sul bianco in scuro: icone scure", open)
    assertEquals("durante il gesto e dopo l'annullo le icone non cambiano: $seen", listOf(true), during)
    assertTrue("annullato: icone scure", cancelled)
    assertTrue("dopo l'indietro: icone chiare del tema scuro", !darkIcons())
  }

  @Test fun ilFoglioLasciaLOraDellAppSopraLaPaginaScurita() {
    // F8.27 e Mail di iOS 26 (WWDC25 284, f25405–f25425): sopra il foglio l'ora resta quella dell'app, sopra la pagina
    // scurita, anche col file bianco in scuro. All'uscita non cambia niente.
    presented(true, FluidViewerPresentation.Sheet, document)
    settle(400)
    val page = darkIcons()
    watch()
    onUi { opened = true }
    settle(1_400)
    val open = darkIcons()
    back()
    settle(1_500)
    watching = false
    File(out, "foglio-scuro.txt").writeText("pagina: icone scure=$page; foglio col file bianco: $open; chiuso (aperto=$opened): " +
      "${darkIcons()}; cambi ${changes()}\n")
    assertTrue("il foglio si è chiuso", !opened)
    assertTrue("la pagina in scuro: icone chiare", !page)
    assertTrue("col foglio aperto: ancora quelle dell'app", !open)
    assertEquals("nessun cambio: $seen", 0, changes())
  }

  @Test fun laSovrapposizioneRimetteLOraDellaPagina() {
    paper = Color.Black
    presented(false, FluidViewerPresentation.Overlay, photo)
    settle(400)
    val page = darkIcons()
    onUi { opened = true }
    settle(1_400)
    val open = darkIcons()
    onUi { opened = false }
    settle(400)
    assertTrue("la pagina in chiaro: icone scure", page)
    assertTrue("la sovrapposizione sulla foto nera: icone chiare", !open)
    assertTrue("chiusa: icone scure della pagina", darkIcons())
  }

  @Test fun laRotazioneColVisoreApertoNonRimetteLOraDelTema() {
    // La galleria gestisce da sé la rotazione (`configChanges`): il tema rimette le barre a ogni cambio di configurazione
    // (F6B.12). Col visore aperto le deve rimettere come le vuole il visore.
    paper = Color.Black
    presented(false, FluidViewerPresentation.Overlay, photo)
    settle(400)
    onUi { opened = true }
    settle(1_400)
    val open = darkIcons()
    val activity = compose.activity
    val config = Configuration(activity.resources.configuration).apply {
      orientation = Configuration.ORIENTATION_LANDSCAPE
      val width = screenWidthDp
      screenWidthDp = screenHeightDp
      screenHeightDp = width
    }
    onUi {
      activity.onConfigurationChanged(config)
      activity.window.decorView.dispatchConfigurationChanged(config)
    }
    settle(1_500)
    val navigation = WindowCompat.getInsetsController(activity.window, activity.window.decorView).isAppearanceLightNavigationBars
    File(out, "rotazione.txt").writeText("visore sulla foto nera in chiaro: icone scure=$open; dopo la rotazione: ${darkIcons()} " +
      "(maniglia dei gesti scura=$navigation, non è di F7.33f)\n")
    assertTrue("prima: icone chiare", !open)
    assertTrue("dopo la rotazione: ancora chiare sopra la foto nera", !darkIcons())
  }

  // ---- R5 · C1 (`review/R5/w2/opus.md` 6): la maniglia dei gesti dopo una rotazione ----------------------------------

  /** La maniglia dei gesti scura (la barra di navigazione «chiara»), adesso. */
  private fun darkHandle(): Boolean {
    val window = compose.activity.window
    return WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars
  }

  /** La rotazione di un'app che la gestisce da sé (`configChanges`), come in [laRotazioneColVisoreApertoNonRimetteLOraDelTema]. */
  private fun rotateInPlace() {
    val activity = compose.activity
    val config = Configuration(activity.resources.configuration).apply {
      orientation = Configuration.ORIENTATION_LANDSCAPE
      val width = screenWidthDp
      screenWidthDp = screenHeightDp
      screenHeightDp = width
    }
    onUi {
      activity.onConfigurationChanged(config)
      activity.window.decorView.dispatchConfigurationChanged(config)
    }
  }

  private fun handleAfterRotation(form: FluidViewerPresentation): Pair<Boolean, Boolean> {
    paper = Color.Black
    presented(false, form, photo)
    settle(400)
    onUi { opened = true }
    settle(1_400)
    val open = darkHandle()
    rotateInPlace()
    settle(1_500)
    val rotated = darkHandle()
    File(out, "maniglia-${form.name.lowercase()}.txt").writeText(
      "visore (${form.name}) sulla foto nera in chiaro: maniglia scura=$open; dopo la rotazione: $rotated\n")
    return open to rotated
  }

  @Test fun laRotazioneColVisoreApertoNonRimetteLaManigliaDelTema() {
    // Il tema rimette le barre a ogni cambio di configurazione (F6B.12): anche quella di navigazione, del tema, scura sul
    // chiaro. Sopra la foto nera del visore la maniglia diventava scura sul nero e quasi spariva (F7.33f, «vista per caso»).
    val (open, rotated) = handleAfterRotation(FluidViewerPresentation.Overlay)
    assertTrue("prima: la maniglia chiara sopra la foto nera", !open)
    assertTrue("dopo la rotazione: ancora chiara sopra la foto nera", !rotated)
  }

  @Test fun laRotazioneColFoglioDelVisoreApertoNonRimetteLaManigliaDelTema() {
    // Nel foglio il visore governa solo la barra di navigazione, che sta sopra il fondo nero della foto.
    val (open, rotated) = handleAfterRotation(FluidViewerPresentation.Sheet)
    assertTrue("prima: la maniglia chiara sopra la foto nera del foglio", !open)
    assertTrue("dopo la rotazione: ancora chiara sopra la foto nera del foglio", !rotated)
  }

  @Test fun chiusoIlVisoreDopoLaRotazioneTornaLaManigliaDelTema() {
    val (_, rotated) = handleAfterRotation(FluidViewerPresentation.Overlay)
    onUi { opened = false }
    settle(600)
    assertTrue("col visore: chiara ($rotated)", !rotated)
    assertTrue("chiuso: la maniglia del tema chiaro, scura", darkHandle())
  }

  @Test fun ilTemaCambiatoColVisoreApertoTornaGiustoAllUscita() {
    paper = Color.Black
    presented(false, FluidViewerPresentation.Overlay, photo)
    settle(400)
    onUi { opened = true }
    settle(1_400)
    onUi { themeDark = true }
    settle(1_500)
    val open = darkIcons()
    onUi { opened = false }
    settle(400)
    File(out, "tema-cambiato.txt").writeText("visore aperto, tema passato allo scuro: icone scure=$open; chiuso: ${darkIcons()}\n")
    assertTrue("col visore aperto sulla foto nera: icone chiare", !open)
    assertTrue("chiuso, l'app ora è scura: icone chiare del tema scuro", !darkIcons())
  }

  @Test fun allUscitaTornaLaRichiestaDellaSchermataSotto() {
    // Una schermata la cui barra scurisce sopra un contenuto nero chiede le icone chiare (F2.3b). Il visore sopra un file
    // bianco le vuole scure; quando se ne va tornano quelle della schermata, non quelle del tema.
    themeDark = false
    opened = false
    val list = LazyListState()
    show {
      Themed {
        Box(Modifier.fillMaxSize()) {
          FluidScreen(title = "Pagina", listState = list) {
            item { Box(Modifier.fillMaxWidth().height(3000.dp).background(Color.Black)) }
          }
          if (opened) FluidFileViewer(count = 1, content = { document() }, onDismissRequest = { opened = false },
            presentation = FluidViewerPresentation.Overlay)
        }
      }
    }
    settle(400)
    onUi { list.requestScrollToItem(0, 1200) }
    // La premessa, non la prova: la barra della schermata decide sul nero (al più 5 s, poi la prova dice cosa ha visto).
    var waited = 0
    while (darkIcons() && waited < 5_000) {
      settle(200)
      waited += 200
    }
    val screen = darkIcons()
    onUi { opened = true }
    settle(1_400)
    val open = darkIcons()
    onUi { opened = false }
    settle(1_000)
    File(out, "schermata-sotto.txt").writeText("schermata sul nero: icone scure=$screen; visore sul bianco: $open; chiuso: ${darkIcons()}\n")
    assertTrue("la schermata sul nero, in chiaro: icone chiare", !screen)
    assertTrue("il visore sul bianco: icone scure", open)
    assertTrue("chiuso: di nuovo chiare, come vuole la schermata", !darkIcons())
  }

  // ---- 4 · Le tavole ------------------------------------------------------------------------------------------------

  /**
   * La striscia in alto con la barra di stato ricostruita **sopra** (Robolectric non ha la barra di stato: la barra del
   * visore parte dal bordo). La fascia della barra di stato (28 dp) ha il colore che la striscia ha al bordo alto (la
   * mediana delle prime righe, lontano dai tasti), e l'ora e i simboli nei colori delle icone di AOSP (scure `#99000000`,
   * chiare `#FFFFFF`) secondo [darkIcons]. Il contrasto è quello dell'ora su quel fondo. Nessuna asserzione: la stessa
   * prova sulla base e dopo dà il prima e il dopo.
   */
  private fun plate(name: String) {
    val density = compose.activity.resources.displayMetrics.density
    val shot = captureTop((120 * density).toInt())
    val band = (28 * density).toInt()
    // Il fondo sotto la barra di stato: le prime righe della striscia fra 80 e 160 dp (fuori dai tasti).
    val left = (80 * density).toInt()
    val w = (80 * density).toInt()
    val rows = (3 * density).toInt()
    val samples = IntArray(w * rows)
    shot.getPixels(samples, 0, w, left, 0, w, rows)
    val ordered = samples.sortedBy { Color(it).luminance() }
    val groundColor = ordered[ordered.size / 2]
    val ground = Color(groundColor).luminance()
    val bitmap = Bitmap.createBitmap(shot.width, shot.height + band, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    canvas.drawColor(groundColor)
    canvas.drawBitmap(shot, 0f, band.toFloat(), null)
    shot.recycle()
    val dark = darkIcons()
    val ink = if (dark) 0x99000000.toInt() else android.graphics.Color.WHITE
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = ink
      textSize = 14f * density
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    val baseline = 19f * density
    canvas.drawText("9:41", 20f * density, baseline, paint)
    val right = bitmap.width - 20f * density
    canvas.drawRoundRect(right - 22f * density, baseline - 10f * density, right, baseline - 1f * density,
      2.5f * density, 2.5f * density, paint)
    canvas.drawCircle(right - 31f * density, baseline - 5.5f * density, 3.5f * density, paint)
    val inkOver = Color(ink).let { c ->
      // L'icona scura è semitrasparente: il suo colore sul fondo.
      val g = Color(groundColor)
      val a = c.alpha
      Color(c.red * a + g.red * (1 - a), c.green * a + g.green * (1 - a), c.blue * a + g.blue * (1 - a)).luminance()
    }
    val contrast = (maxOf(ground, inkOver) + .05f) / (minOf(ground, inkOver) + .05f)
    File(out, "tavola-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    File(out, "tavola-$name.txt").writeText("icone scure=$dark fondo=${"%.3f".format(ground)} contrasto=${"%.1f".format(contrast)}:1\n")
    bitmap.recycle()
  }

  @Test fun tavole() {
    for (dark in listOf(false, true)) {
      val side = if (dark) "scuro" else "chiaro"
      split = Float.NaN
      band = 0f
      standalone(dark, document)
      settle(1_400)
      plate("pdf-$side")
      paper = Color.Black
      standalone(dark, photo)
      settle(1_400)
      plate("foto-scura-$side")
      split = 0.5f
      standalone(dark, photo)
      settle(1_400)
      plate("foto-a-meta-$side")
    }
  }
}

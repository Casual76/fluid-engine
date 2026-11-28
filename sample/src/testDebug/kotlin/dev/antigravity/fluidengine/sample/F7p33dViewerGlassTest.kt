package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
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
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidZoomState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassAppearance
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPageAccessory
import dev.antigravity.fluidengine.ui.fluid.viewer.currentFluidViewerZoom
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.viewer.ocr.FluidLiveTextControls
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
 * F7.33d · Il vetro dentro il visore vero (`FluidFileViewer`), con **la lettura vera della sonda**: ogni sonda registra la
 * sua miniatura come sul dispositivo (la sorgente a cui è legata, nelle sue coordinate) e la prova la rende in una bitmap
 * hardware ([FluidGlassProbeDiagnostics.thumbnailReaderForTesting]). Il lettore finto di F7.33 dava il bianco a ogni
 * sonda da sé, e la prova del menu passava anche se il menu non vedeva la pagina.
 *
 * - **Il menu della selezione di «Leggi testo» sopra la carta bianca, con la foto ingrandita, in tema scuro.** Sul Tab S9
 *   (27/11/2026) restava del tema: voci bianche su un grigio di 188, 1,7:1, uguale alla base. Il menu stava dentro la
 *   foto, che è la sorgente stessa, e il suo vetro non leggeva la pagina del visore. Ora le voci sono scure su un vetro
 *   chiaro, a 4,5:1 almeno.
 *
 * PNG e misure in `build/reports/f7-33d/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class F7p33dViewerGlassTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out = File("build/reports/f7-33d")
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

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  /**
   * Un disegno vero della finestra (PixelCopy, col renderer hardware: il vetro del telaio usa shader che un Canvas di
   * software non accetta): la sorgente del visore si registra, e la sonda ha qualcosa da leggere.
   */
  private fun drawWindow() {
    val window = compose.activity.window
    val view = window.decorView
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    PixelCopy.request(window, bitmap, { }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    bitmap.recycle()
  }

  private fun settle(ms: Long) {
    var left = ms
    while (left > 0) {
      advance(64)
      drawWindow()
      left -= 64
    }
  }

  private fun capture(name: String): Bitmap {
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
    File(out, "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return shot
  }

  /** Il lato dell'inchiostro e il contrasto nel riquadro [bounds] (pixel della finestra), ristretto di [inset]. */
  private fun ink(shot: Bitmap, bounds: Rect, inset: Float): Pair<Boolean, Float> {
    val dx = bounds.width * inset
    val dy = bounds.height * inset
    val left = ceil(bounds.left + dx).toInt().coerceAtLeast(0)
    val right = floor(bounds.right - dx).toInt().coerceAtMost(shot.width)
    val top = ceil(bounds.top + dy).toInt().coerceAtLeast(0)
    val bottom = floor(bounds.bottom - dy).toInt().coerceAtMost(shot.height)
    val pixels = IntArray((right - left) * (bottom - top))
    shot.getPixels(pixels, 0, right - left, left, top, right - left, bottom - top)
    val values = FloatArray(pixels.size) { Color(pixels[it]).luminance() }.apply { sort() }
    val ground = values[values.size / 2]
    val low = values[values.size / 100]
    val high = values[values.lastIndex - values.size / 100]
    val light = (high + .05f) / (ground + .05f)
    val dark = (ground + .05f) / (low + .05f)
    return if (light > dark) true to light else false to dark
  }

  /** Una riga sola al centro della foto: «Cordiali saluti, Marco». */
  private fun letter(): FluidLiveTextState {
    var x = 0.25f
    val words = "Cordiali saluti, Marco".split(' ').map { w ->
      val width = 0.03f * w.length
      FluidRecognizedWord(w, FluidTextQuad.of(Rect(x, 0.5f, x + width, 0.52f)), 0.95f).also { x += width + 0.02f }
    }
    val line = FluidRecognizedLine(words, FluidTextQuad.of(Rect(0.25f, 0.5f, x, 0.52f)))
    val text = FluidRecognizedText(listOf(FluidRecognizedBlock(listOf(line), FluidTextQuad.of(Rect(0f, 0f, 1f, 1f)))), 720, 1440)
    return FluidLiveTextState(0.5f).also { it.show(text) }
  }

  @Test fun ilMenuDellaSelezioneLeggeLaPaginaDelVisore() {
    val state = letter()
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.DARK, dynamicColorEnabled = false) }) {
        FluidFileViewer(count = 1, onBack = {}, content = {
          FluidViewerContent.Image(0.5f) {
            zoom = currentFluidViewerZoom()
            Box(Modifier.fillMaxSize().background(Color.White))
            FluidLiveTextOverlay(state)
            FluidViewerPageAccessory { FluidLiveTextControls(state) }
          }
        })
      }
    }
    settle(1_000)
    // La foto ingrandita a 2,5× attorno al centro (lo strato della foto, come col pizzico), poi la parola scelta.
    compose.runOnUiThread { zoom?.zoomTo(2.5f) }
    settle(600)
    compose.runOnUiThread { state.selection = FluidTextMatch(0, 1) }
    settle(2_500)
    val shot = capture("menu-ingrandito-scuro")
    val sides = linkedMapOf<String, Pair<Boolean, Float>>()
    for (tag in listOf(FluidLiveTextTags.MenuCopy, FluidLiveTextTags.MenuSelectAll)) {
      val node = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().single()
      sides[tag] = ink(shot, node.boundsInWindow, 0.1f)
    }
    File(out, "menu-ingrandito-scuro.txt").writeText(sides.entries.joinToString("\n") { (k, v) -> "$k chiaro=${v.first} ${"%.2f".format(v.second)}:1" })
    assertTrue("le voci del menu scure sul vetro chiaro, sopra la carta: $sides", sides.values.none { it.first })
    for ((tag, side) in sides) assertTrue("$tag a ${side.second}:1, serve 4,5:1: $sides", side.second >= 4.5f)
  }

  // ------------------------------------------------------------------------------------------------------------
  // La barra in alto del visore che gira (punti 2 e 3) e che sta a cavallo (punto 4)
  // ------------------------------------------------------------------------------------------------------------

  /** Il colore della foto: tutta di un colore, o divisa ([split] = dove finisce il bianco a sinistra, 0..1). */
  private var paper by mutableStateOf(Color.Black)
  private var split by mutableStateOf(Float.NaN)

  /** Lo zoom della foto, preso dentro il suo contenuto. */
  private var zoom: FluidZoomState? = null

  /**
   * Il visore con una foto che riempie lo schermo (le proporzioni della finestra): la barra in alto sta tutta sopra di lei.
   * [split] divide la foto in verticale (il bianco a sinistra); senza, la foto ha una fascia nera in alto ([band], in
   * frazione dell'altezza) e il resto bianco: a scala 1 la barra sta sul nero, ingrandita a 2,5× attorno al centro sul
   * bianco. Lo zoom cambia solo lo strato della foto e avvisa la sonda a ogni passo, come col pizzico sul tablet.
   */
  private fun viewer(dark: Boolean, band: Float = 0.2f) {
    val metrics = compose.activity.resources.displayMetrics
    val aspect = metrics.widthPixels.toFloat() / metrics.heightPixels
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        FluidFileViewer(count = 1, onBack = {}, content = {
          FluidViewerContent.Image(aspect) {
            zoom = currentFluidViewerZoom()
            Box(Modifier.fillMaxSize().drawBehind {
              val s = split
              if (s.isNaN()) {
                drawRect(Color.White)
                drawRect(Color.Black, size = Size(size.width, size.height * band))
              } else {
                drawRect(Color.White, size = Size(size.width * s, size.height))
                drawRect(Color.Black, topLeft = Offset(size.width * s, 0f), size = Size(size.width * (1 - s), size.height))
              }
            })
          }
        })
      }
    }
  }

  /** Dove sta il tasto indietro della barra in alto, in pixel della finestra. */
  private fun backButton(): Rect =
    compose.onAllNodesWithContentDescription("Indietro", useUnmergedTree = true).fetchSemanticsNodes().first().boundsInWindow

  /** La striscia in alto della finestra, col PixelCopy (un disegno vero). */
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

  /** Il corpo del vetro (la mediana delle luminanze relative) e l'inchiostro chiaro e scuro, come alfa efficaci. */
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
    // L'inchiostro chiaro è il bianco, quello scuro quasi il nero: l'alfa che darebbe quel pixel sopra il corpo.
    val light = if (body < 0.99f) ((high - body) / (1f - body)).coerceIn(0f, 1f) else 0f
    val dark = if (body > 0.01f) ((body - low) / body).coerceIn(0f, 1f) else 0f
    return Glyph(body, light, dark)
  }

  /**
   * Il giro della barra dal nero alla carta, fotogramma per fotogramma: ms dall'inizio dello zoom, corpo, alfa chiara e
   * scura del simbolo del tasto indietro. Il lettore delle prove rende 20 ms dopo la richiesta, come sul tablet.
   */
  private fun flipFrames(name: String): List<Pair<Long, Glyph>> {
    viewer(dark = true)
    FluidGlassProbeDiagnostics.thumbnailDelayMillisForTesting = 20L
    settle(1_500)
    val back = backButton()
    val bottom = ceil(back.bottom + 8f).toInt()
    // Una pausa senza disegni, come sul tablet a schermo fermo: la sonda vede lo zoom come un cambio (F7.24b, 240 ms).
    advance(400)
    val requests = FluidGlassProbeDiagnostics.totalRequests
    val readings = FluidGlassProbeDiagnostics.totalReadings
    val start = SystemClock.uptimeMillis()
    compose.runOnUiThread { zoom?.zoomTo(2.5f) }
    val frames = mutableListOf<Pair<Long, Glyph>>()
    while (SystemClock.uptimeMillis() - start < 1_200) {
      advance(16)
      val shot = captureTop(bottom)
      frames += (SystemClock.uptimeMillis() - start) to glyph(shot, back)
      shot.recycle()
    }
    File(out, "$name.tsv").writeText("# letture chieste ${FluidGlassProbeDiagnostics.totalRequests - requests}, " +
      "consegnate ${FluidGlassProbeDiagnostics.totalReadings - readings}\n" + "ms\tcorpo\talfa_chiara\talfa_scura\n" +
      frames.joinToString("\n") { (t, g) ->
        "$t\t${"%.3f".format(g.body)}\t${"%.2f".format(g.lightAlpha)}\t${"%.2f".format(g.darkAlpha)}"
      })
    return frames
  }

  @Test fun ilGiroDellaBarraContaLAttesaUnaVolta() {
    // Sul Tab S9 (27/11/2026) il corpo partiva circa 320 ms dopo lo sfondo nuovo (Apple 130, WWDC25 219 a 6:52): all'attesa
    // del filtro (197 ms da uno scalino, la scelta di S3 e G1, D10: A) si sommavano la cadenza della sonda (fino a 120 ms) e
    // il lettore (10–30). Qui lo zoom porta il bianco sotto la barra (il corpo, ancora scuro, lo lascia vedere: il primo
    // fotogramma più chiaro del nero), la sonda ha letto all'inizio dello zoom e può rileggere solo 120 ms dopo, e i numeri
    // tornano 20 ms dopo la richiesta. Contando l'attesa dal cambio, il corpo è a metà entro il filtro (197 ms) più mezzo
    // corpo (circa 150) e un margine: 400 ms dall'arrivo del bianco. Con la cadenza e il lettore sommati (F7.33c), oltre.
    val frames = flipFrames("giro-barra")
    val before = frames.first().second.body
    val after = frames.last().second.body
    val half = (before + after) / 2
    val white = frames.firstOrNull { it.second.body > before + 0.1f }?.first
    val crossed = frames.firstOrNull { it.second.body >= half }?.first
    File(out, "giro-barra.txt").writeText(
      "corpo da $before a $after; il bianco sotto la barra a $white ms, il corpo a metà a $crossed ms dall'inizio dello zoom",
    )
    assertTrue("il corpo arriva al chiaro: $before -> $after", after > before + 0.3f)
    assertTrue("il bianco arriva sotto la barra", white != null)
    assertTrue("il corpo a metà ${crossed?.minus(white!!)} ms dopo l'arrivo del bianco, atteso entro 400",
      crossed != null && crossed - white!! <= 400)
  }

  @Test fun ilSimboloDellaBarraSvanisceERisale() {
    // Apple: il simbolo vecchio svanisce in circa 110 ms e il nuovo sale fino a circa 700 ms. Sul Tab S9 il bianco restava
    // pieno fino al cambio e il nero compariva intero in un fotogramma (i tasti del visore stanno in un contenitore
    // ospitato dalla barra, e prendevano una dissolvenza fissa a uno).
    val frames = flipFrames("simbolo-barra")
    val appear = frames.indexOfFirst { it.second.darkAlpha > 0.2f && it.second.darkAlpha > it.second.lightAlpha }
    assertTrue("il simbolo scuro compare: ${frames.map { it.second.darkAlpha }}", appear >= 0)
    val rising = frames.drop(appear).take(25).count { it.second.darkAlpha in 0.2f..0.85f }
    File(out, "simbolo-barra.txt").writeText("compare a ${frames[appear].first} ms con alfa ${frames[appear].second.darkAlpha}; fotogrammi a metà strada: $rising")
    assertTrue("il simbolo nuovo compare a metà (alfa ${frames[appear].second.darkAlpha}), non intero", frames[appear].second.darkAlpha < 0.7f)
    assertTrue("il simbolo nuovo sale in più fotogrammi ($rising a metà strada)", rising >= 3)
    val beforeAppear = frames.take(appear).lastOrNull()?.second
    assertTrue("il simbolo vecchio è già svanito quando compare il nuovo (alfa ${beforeAppear?.lightAlpha})",
      beforeAppear == null || beforeAppear.lightAlpha < 0.5f)
  }

  private fun straddle(dark: Boolean, whiteShare: Float): Pair<Boolean, Float> {
    viewer(dark)
    compose.runOnUiThread { split = whiteShare }
    settle(2_500)
    val back = backButton()
    val shot = captureTop(ceil(back.bottom + 8f).toInt())
    File(out, "barra-a-cavallo-${if (dark) "scuro" else "chiaro"}.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return ink(shot, back, 0.22f)
  }

  @Test fun aCavalloLaBarraDelVisoreSegueIlTemaDellApp() {
    // D9 (Alessio: B) e D-3 (B): a cavallo vince il tema dell'app anche nel visore nero, titolo e tasti compresi. In tema
    // chiaro la barra resta chiara col simbolo scuro (fino a F7.33c restava del visore, scura); in tema scuro resta scura
    // col simbolo bianco anche se la carta copre il 70% (fino a F7.33c girava al chiaro sulla media).
    val light = straddle(dark = false, whiteShare = 0.5f)
    assertTrue("tema chiaro, barra a cavallo: simbolo scuro sul vetro chiaro ($light)", !light.first && light.second >= 3f)
  }

  @Test fun aCavalloLaBarraDelVisoreRestaScuraInTemaScuro() {
    val dark = straddle(dark = true, whiteShare = 0.7f)
    assertTrue("tema scuro, barra a cavallo: simbolo chiaro sul vetro scuro ($dark)", dark.first && dark.second >= 3f)
  }

  // ------------------------------------------------------------------------------------------------------------
  // La ricreazione (punto 6, review R4 W5 difetto 5)
  // ------------------------------------------------------------------------------------------------------------

  private val seen = mutableListOf<Boolean?>()

  @Composable private fun Mark() {
    seen += LocalFluidGlassAppearance.current?.isDark
    Text("a")
  }

  @Test fun allaRicreazioneIlVetroRestaDelLatoDecisoPrima() {
    // Tema chiaro, un tasto di vetro sopra il nero: gira allo scuro. Poi l'Activity si ricrea (la rotazione) e la sonda non
    // legge più: il tasto deve restare scuro, non tornare al chiaro del tema finché non arriva una lettura.
    // La ricreazione alla stessa posizione (i valori di `rememberSaveable` hanno la chiave del posto): il contenuto esce,
    // e rientra con un registro nuovo che ha i valori salvati, come dopo `onSaveInstanceState`.
    var shown by mutableStateOf(true)
    var restored: Map<String, List<Any?>>? = null
    var registry: SaveableStateRegistry? = null
    compose.setContent {
      if (shown) {
        val r = remember { SaveableStateRegistry(restored) { true } }
        registry = r
        CompositionLocalProvider(LocalSaveableStateRegistry provides r) {
          FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
            val backdrop = rememberGlassBackdrop()
            Box(Modifier.fillMaxSize()) {
              Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(Color.Black))
              CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                FluidGlassIconButton(onClick = {}, modifier = Modifier.padding(24.dp), backdrop = backdrop) { Mark() }
              }
            }
          }
        }
      }
    }
    settle(1_500)
    assertEquals("prima della ricreazione il tasto è scuro: $seen", true, seen.lastOrNull())
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = { null }
    compose.runOnUiThread {
      restored = registry!!.performSave()
      shown = false
    }
    advance(32)
    compose.runOnUiThread {
      seen.clear()
      shown = true
    }
    advance(48)
    File(out, "ricreazione.txt").writeText("lati dopo la ricreazione: $seen")
    assertTrue("dopo la ricreazione il tasto resta scuro: $seen", seen.isNotEmpty() && seen.filterNotNull().takeLast(1) == listOf(true))
  }
}

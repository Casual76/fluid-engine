package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassAppearance
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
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
 * F7.33e · Un contenuto che cambia **da solo**, senza che niente si muova, sotto il vetro: la foto o la pagina che finisce
 * di caricarsi, un video che va, un contenuto che si aggiorna. Sul Tab S9 (prova di F7.33d, 27/11/2026) la barra sopra
 * restava col colore e con l'inchiostro di prima finché qualcosa non scorreva: il cambio sta nello strato di un figlio
 * della sorgente (la foto del visore, la pagina del pager, la riga di una lista), e la sorgente non si registra di nuovo.
 *
 * La finestra lo sa: ogni strato che cambia la fa disegnare. Robolectric non disegna la finestra da sé: qui un disegno è
 * quello che fa `ViewRootImpl.draw` sul dispositivo, nello stesso ordine, l'avviso agli `OnDrawListener`
 * (`dispatchOnDraw`) e poi la registrazione della vista (`updateDisplayListIfDirty`). La sonda legge **la miniatura vera**
 * ([FluidGlassProbeDiagnostics.thumbnailReaderForTesting], resa in una bitmap hardware), 20 ms dopo la richiesta come il
 * lettore del tablet. Il log `FluidGlassFrame` resta spento.
 *
 * Misure in `build/reports/f7-33e/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class F7p33eSelfChangingContentTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out = File("build/reports/f7-33e")
  private var warmUpWas = true

  @Before fun start() {
    warmUpWas = FluidGlassDiagnostics.warmUpEnabled
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = false
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = ::renderThumbnail
    FluidGlassProbeDiagnostics.thumbnailDelayMillisForTesting = 20L
    compose.mainClock.autoAdvance = false
    out.mkdirs()
  }

  @After fun stop() {
    observer?.let { if (it.isAlive) it.removeOnDrawListener(counter) }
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

  // ---- Il disegno della finestra ---------------------------------------------------------------------------------

  /** Quanti `onDraw` sente la finestra in tutto, e quanti ne fa questa prova: gli altri li farebbe Robolectric da sé. */
  private var heardDraws = 0
  private var madeDraws = 0
  private var observer: ViewTreeObserver? = null
  private val counter = ViewTreeObserver.OnDrawListener { heardDraws++ }

  private val updateDisplayList = View::class.java.getDeclaredMethod("updateDisplayListIfDirty").apply { isAccessible = true }
  private val canHaveDisplayList = View::class.java.getDeclaredMethod("canHaveDisplayList").apply { isAccessible = true }

  /** Quante volte la vista non poteva registrare da sola e il disegno è passato da una PixelCopy. */
  private var copiedDraws = 0

  /**
   * Un disegno della finestra come `ViewRootImpl.draw` sul dispositivo: prima gli `OnDrawListener`, poi la vista registra
   * ciò che è cambiato (gli strati di Compose sporchi compresi). Le sonde avvisate leggono al messaggio dopo, cioè dopo la
   * registrazione, come sul tablet.
   */
  private fun windowDraw() {
    val view = compose.activity.window.decorView
    val tree = view.viewTreeObserver
    if (observer !== tree) {
      observer?.let { if (it.isAlive) it.removeOnDrawListener(counter) }
      tree.addOnDrawListener(counter)
      observer = tree
    }
    madeDraws++
    tree.dispatchOnDraw()
    if (canHaveDisplayList.invoke(view) == true) {
      updateDisplayList.invoke(view)
    } else {
      copiedDraws++
      val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
      PixelCopy.request(compose.activity.window, bitmap, { }, Handler(Looper.getMainLooper()))
      bitmap.recycle()
    }
  }

  private fun settle(ms: Long) {
    var left = ms
    while (left > 0) {
      advance(32)
      windowDraw()
      left -= 32
    }
  }

  private fun drawReport(): String = "disegni della finestra: $madeDraws di questa prova ($copiedDraws con la PixelCopy), " +
    "${heardDraws - madeDraws} di Robolectric da sé"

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

  private class Counts(
    val requests: Long = FluidGlassProbeDiagnostics.totalRequests,
    val readings: Long = FluidGlassProbeDiagnostics.totalReadings,
    val frames: Long = FluidGlassProbeDiagnostics.wakes()["Frame"] ?: 0L,
    val revisions: Long = FluidGlassProbeDiagnostics.wakes()["Revision"] ?: 0L,
  ) {
    fun since(before: Counts) =
      "richieste ${requests - before.requests}, letture ${readings - before.readings}, " +
        "avvisi dei fotogrammi ${frames - before.frames}, revisioni ${revisions - before.revisions}"
  }

  // ---- 1 · La foto del visore che finisce di caricarsi ------------------------------------------------------------

  /** Il colore della foto: prima il segnaposto scuro, poi la foto chiara. */
  private var paper by mutableStateOf(Color(0xFF141414))

  /**
   * Il visore vero: la foto riempie lo schermo e la barra in alto sta tutta sopra di lei. Il segnaposto è scuro (la barra
   * del visore resta scura col simbolo bianco); poi arriva la foto, bianca, senza zoom né movimento: cambia solo lo strato
   * della foto. La barra deve girare al chiaro col simbolo scuro, come se la foto ci fosse stata da subito (F7.33: «foto
   * bianca, scuro: titolo nero»; in tema chiaro il visore delle foto è comunque del lato scuro).
   */
  private fun photoArrives(dark: Boolean, name: String) {
    paper = Color(0xFF141414)
    val metrics = compose.activity.resources.displayMetrics
    val aspect = metrics.widthPixels.toFloat() / metrics.heightPixels
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        FluidFileViewer(count = 1, onBack = {}, content = {
          FluidViewerContent.Image(aspect) {
            Box(Modifier.fillMaxSize().drawBehind { drawRect(paper) })
          }
        })
      }
    }
    val born = SystemClock.uptimeMillis()
    val wakesAtStart = FluidGlassProbeDiagnostics.wakes()
    settle(1_500)
    val wakesSettled = FluidGlassProbeDiagnostics.wakes()
    val back = compose.onAllNodesWithContentDescription("Indietro", useUnmergedTree = true).fetchSemanticsNodes().first().boundsInWindow
    val before = ink(capture("$name-segnaposto"), back, 0.22f)
    // A schermo fermo, come sul tablet: nessun disegno per 400 ms. Poi la foto arriva.
    advance(400)
    val counts = Counts()
    val wakesBefore = FluidGlassProbeDiagnostics.wakes()
    val arrived = SystemClock.uptimeMillis()
    compose.runOnUiThread { paper = Color.White }
    settle(1_500)
    val reads = Counts().since(counts)
    val wakesAfter = FluidGlassProbeDiagnostics.wakes()
    val after = ink(capture("$name-caricata"), back, 0.22f)
    fun delta(a: Map<String, Long>, b: Map<String, Long>) = b.mapValues { (k, v) -> v - (a[k] ?: 0L) }.filterValues { it != 0L }
    File(out, "$name.txt").writeText(
      "segnaposto: simbolo chiaro=${before.first} ${"%.2f".format(before.second)}:1\n" +
        "foto arrivata (+${SystemClock.uptimeMillis() - arrived} ms): simbolo chiaro=${after.first} ${"%.2f".format(after.second)}:1\n" +
        "dopo l'arrivo: $reads\n${drawReport()}\n" +
        "orologio alla nascita del visore $born ms, sonde vive ${FluidGlassProbeDiagnostics.liveProbes}\n" +
        "risvegli nell'assestamento: ${delta(wakesAtStart, wakesSettled)}\n" +
        "risvegli dopo l'arrivo: ${delta(wakesBefore, wakesAfter)}\n",
    )
    assertTrue("sul segnaposto scuro la barra è scura col simbolo bianco: $before", before.first)
    assertTrue("arrivata la foto bianca, il simbolo è scuro sul vetro chiaro: $after ($reads)", !after.first && after.second >= 3f)
  }

  @Test fun laFotoCheFinisceDiCaricarsiFaGirareLaBarraDelVisore() = photoArrives(dark = true, name = "foto-scuro")

  @Test fun laFotoCheFinisceDiCaricarsiInTemaChiaro() = photoArrives(dark = false, name = "foto-chiaro")

  // ---- 2 · Un contenuto che cambia da solo sotto un tasto ---------------------------------------------------------

  /** La luminanza del contenuto sotto il tasto, 0..1, scritta dalla prova (il «video»). */
  private val luma = mutableFloatStateOf(1f)

  /** Il lato del tasto a ogni sua composizione (null fuori da un vetro adattivo). */
  private val seen = mutableListOf<Boolean?>()

  @Composable private fun Mark() {
    seen += LocalFluidGlassAppearance.current?.isDark
    Text("a")
  }

  /**
   * Una pagina (sotto lo strato di un antenato, come una pagina di `FluidNavHost`) con la sorgente del vetro e dentro un
   * figlio con uno strato suo, come la superficie di un video, la riga di una lista o la pagina di un pager: il suo
   * disegno legge [luma] e si rifà da solo. Sopra, un tasto di vetro col suo lato ([Mark]); lontano dal tasto, se
   * [spinner], qualcosa che si anima a ogni fotogramma fuori dalla sorgente.
   */
  private fun page(dark: Boolean, spinner: (() -> Float)? = null) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val backdrop = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize().graphicsLayer()) {
          Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(Color.Black)) {
            Box(Modifier.fillMaxSize().graphicsLayer().drawBehind {
              val v = luma.floatValue.coerceIn(0f, 1f)
              drawRect(Color(v, v, v))
            })
          }
          CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
            FluidGlassIconButton(onClick = {}, modifier = Modifier.padding(24.dp), backdrop = backdrop) { Mark() }
          }
          if (spinner != null) {
            Box(Modifier.align(Alignment.BottomCenter).padding(48.dp).size(24.dp).graphicsLayer {
              rotationZ = spinner() * 360f
            }.background(Color.Red))
          }
        }
      }
    }
  }

  private fun sides(): List<Boolean> = seen.filterNotNull().let { list ->
    list.filterIndexed { i, side -> i == 0 || list[i - 1] != side }
  }

  @Test fun unContenutoCheDiventaScuroDaSoloFaGirareIlTasto() {
    // Tema chiaro, il tasto sopra il bianco (chiaro). Poi, senza movimento, il contenuto diventa scuro: il tasto deve
    // girare allo scuro, una volta.
    luma.floatValue = 1f
    page(dark = false)
    settle(1_500)
    advance(400)
    val counts = Counts()
    compose.runOnUiThread { luma.floatValue = 0.06f }
    settle(1_500)
    val reads = Counts().since(counts)
    val turns = sides()
    File(out, "contenuto-che-cambia.txt").writeText("lati del tasto: $turns\ndopo il cambio: $reads\n${drawReport()}\n")
    assertEquals("il tasto parte chiaro e gira allo scuro, una volta: $turns ($reads)", listOf(false, true), turns)
  }

  // ---- 3 · Il video finto ------------------------------------------------------------------------------------------

  /** Ciò che una sonda ha fatto in un tratto della prova, misurato sull'orologio di sistema (quello della sonda). */
  private class Run(val elapsedMillis: Long, val readings: Long, val text: String)

  /**
   * Un tratto di [seconds] secondi dell'orologio di sistema, un fotogramma della prova alla volta: in Robolectric un
   * fotogramma fa avanzare l'orologio di circa 31 ms (i 15 del fotogramma di Compose e i 16 dell'attesa), cioè un video a
   * circa 32 fotogrammi al secondo. A ogni fotogramma [step] (il fotogramma del video, o il passo di ciò che si anima) e un
   * disegno della finestra.
   */
  private fun play(seconds: Int, step: (Int) -> Unit): Run {
    val counts = Counts()
    val start = SystemClock.uptimeMillis()
    var n = 0
    while (SystemClock.uptimeMillis() - start < seconds * 1_000L) {
      val i = n++
      compose.runOnUiThread { step(i) }
      advance(16)
      windowDraw()
    }
    val elapsed = SystemClock.uptimeMillis() - start
    val text = "${"%.1f".format(elapsed / 1_000f)} s, $n fotogrammi: " + Counts().since(counts)
    return Run(elapsed, FluidGlassProbeDiagnostics.totalReadings - counts.readings, text)
  }

  /** Il video: a ogni fotogramma la luminanza che dice [frame]. */
  private fun video(seconds: Int, frame: (Int) -> Float): Run = play(seconds) { n -> luma.floatValue = frame(n) }

  /** Al più una lettura ogni [millis] dell'orologio di sistema (più quella di partenza). */
  private fun assertAtMostEvery(millis: Long, run: Run) {
    val allowed = run.elapsedMillis / millis + 1
    assertTrue("al più una lettura ogni $millis ms: ${run.readings} in ${run.elapsedMillis} ms, al più $allowed (${run.text})",
      run.readings <= allowed)
    assertTrue("il video si legge (${run.text})", run.readings > 0)
  }

  /** Il tetto del riposo della sonda (F7.4: quattro volte la cadenza massima di 120 ms). */
  private val GlassProbeRestCeilingMillis = 480L

  /** Una piccola oscillazione, -1..1, che non si ripete per un po'. */
  private fun wobble(n: Int): Float = ((n * 7919) % 101 - 50) / 50f

  @Test fun unVideoChiaroCheCambiaPocoFaGirareIlTastoUnaVoltaSola() {
    // Tema scuro: il video parte scuro (il primo fotogramma), poi per 10 s è una scena chiara che cambia poco (0,80 ± 0,04).
    // Il tasto gira al chiaro una volta e ci resta: la media del filtro sta sopra 0,62 e le oscillazioni non la riportano
    // sotto 0,45.
    luma.floatValue = 0.08f
    page(dark = true)
    settle(1_000)
    val run = video(10) { n -> 0.80f + 0.04f * wobble(n) }
    val turns = sides()
    File(out, "video-chiaro.txt").writeText("lati del tasto: $turns\nil video: ${run.text}\n${drawReport()}\n")
    assertEquals("scuro sul primo fotogramma, poi chiaro una volta sola: $turns (${run.text})", listOf(true, false), turns)
    assertAtMostEvery(120L, run)
  }

  @Test fun unVideoCheCambiaPocoInMezzoNonFaGirareIlTasto() {
    // Tema chiaro: il video sta fra le due soglie (0,55 ± 0,05) per 10 s. Il tasto resta chiaro: la media del filtro non
    // passa mai sotto 0,45, e un video che cambia di poco non fa girare il vetro avanti e indietro.
    luma.floatValue = 0.55f
    page(dark = false)
    settle(1_000)
    val run = video(10) { n -> 0.55f + 0.05f * wobble(n) }
    val turns = sides()
    File(out, "video-in-mezzo.txt").writeText("lati del tasto: $turns\nil video: ${run.text}\n${drawReport()}\n")
    assertEquals("resta chiaro: $turns (${run.text})", listOf(false), turns)
    assertAtMostEvery(120L, run)
  }

  // ---- 4 · Il costo: una pagina che disegna altrove ----------------------------------------------------------------

  @Test fun unaPaginaCheDisegnaAltroveRiposa() {
    // Sotto il tasto niente cambia; lontano da lui qualcosa gira a ogni fotogramma (fuori dalla sorgente), e la finestra
    // disegna di continuo. La sonda rallenta come in F7.4 (letture uguali: fino a una ogni 480 ms).
    luma.floatValue = 0.9f
    var turn = 0f
    val spin = mutableFloatStateOf(0f)
    page(dark = false, spinner = { spin.floatValue })
    settle(1_000)
    val run = play(10) {
      turn += 0.02f
      spin.floatValue = turn
    }
    File(out, "pagina-viva.txt").writeText("la finestra disegna a ogni fotogramma per qualcos'altro: ${run.text}\n${drawReport()}\n")
    // Le prime letture alla cadenza di sempre (fino alla seconda uguale), poi al più una ogni 480 ms (F7.4).
    val allowed = 3 + run.elapsedMillis / GlassProbeRestCeilingMillis + 1
    assertTrue("al più una lettura ogni 480 ms dopo le prime: ${run.readings}, al più $allowed (${run.text})", run.readings <= allowed)
    assertEquals("il tasto non gira: ${sides()}", listOf(false), sides())
  }
}

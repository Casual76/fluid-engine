@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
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
import java.io.File
import java.time.Duration

/**
 * F8.27 · I fotogrammi del foglio del visore, per la tavola contro Apple: la salita, la chiusura col dito e il ritorno con
 * la X, un fotogramma ogni 33 ms (30 al secondo, come le clip di Apple), con la finestra vera (`PixelCopy`) e il vetro di
 * ripiego (il corpo grande del vetro non compila sotto Robolectric). Per ogni fotogramma: dove sta il bordo alto del
 * foglio (la prima riga nera di una foto, dall'alto) e quanto è scura la pagina dietro (la fascia sopra il foglio, contro
 * la stessa fascia prima di aprire). I PNG e `fasi.csv` vanno in `sample/build/reports/f8-27/`; le catture a riposo, in
 * chiaro e in scuro, nella stessa cartella.
 *
 * Le verifiche: il foglio arriva in cima senza superarla (nessun rimbalzo del contenitore) e senza tornare indietro; il
 * velo della pagina cresce con la salita fino al 23% (31% sullo scuro); il dito lo porta giù e il velo si schiarisce con
 * lui; dopo il rilascio il foglio continua a scendere, mai su.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class F8p27SheetFramesTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private lateinit var finger: MaterialFinger
  private val statusBarPx = 48
  private val out = File("build/reports/f8-27").apply { mkdirs() }
  private val csv = StringBuilder()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    if (csv.isNotEmpty()) File(out, "fasi-${System.nanoTime()}.csv").writeText("fase,fotogramma,ms,bordo_px,velo\n$csv")
  }

  private fun show(mode: ThemeMode) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = mode) }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            F8p27AttachmentsScene(onBack = {})
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
    compose.runOnUiThread {
      val insets = WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, statusBarPx, 0, 0))
        .setVisible(WindowInsetsCompat.Type.statusBars(), true)
        .build()
      ViewCompat.dispatchApplyWindowInsets(view, insets)
    }
    compose.mainClock.autoAdvance = false
    advance(700)
    finger = MaterialFinger(view)
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      val step = minOf(left, 16L)
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(step)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step))
      left -= step
    }
  }

  /** Un fotogramma di Apple: 33 ms, in due passi da 16 e uno da 1 (il nostro orologio va a 16 ms). */
  private fun frame() = advance(33)

  private fun window(): Bitmap {
    val decor = compose.activity.window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    var done = false
    PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, decor.width, decor.height), bitmap, { result ->
      assertEquals(PixelCopy.SUCCESS, result)
      done = true
    }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    var waits = 0
    while (!done && waits++ < 50) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1))
    assertTrue("PixelCopy non ha risposto", done)
    return bitmap
  }

  private fun luma(c: Int): Float = 0.2126f * ((c shr 16) and 0xFF) + 0.7152f * ((c shr 8) and 0xFF) + 0.0722f * (c and 0xFF)

  /**
   * Il bordo alto del foglio: i limiti del suo riquadro (il nodo col nome del riquadro sta dentro lo strato che lo muove,
   * quindi la traslazione della salita e del dito ci sono). Fuori scena, il fondo dello schermo.
   */
  private fun Bitmap.sheetTop(): Int =
    compose.onAllNodes(sheetPane, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top
      ?.toInt()?.coerceIn(0, height) ?: height

  /**
   * Quanto è scura la fascia in cima (la barra di stato, sopra il foglio) rispetto a [bare], la stessa fascia senza foglio.
   * Su una pagina quasi nera il velo non si misura (−1).
   */
  private fun Bitmap.veil(bare: Float): Float {
    if (bare < 60f) return -1f
    val sample = (4 until 20).map { y -> luma(getPixel(width / 2, y)) }.average().toFloat()
    return (1f - sample / bare).coerceIn(0f, 1f)
  }

  private fun save(name: String, bitmap: Bitmap) {
    val file = File(out, "$name.png")
    file.parentFile?.mkdirs()
    val half = Bitmap.createScaledBitmap(bitmap, bitmap.width / 2, bitmap.height / 2, true)
    file.outputStream().use { half.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  /** La riga di un allegato: i file si preparano in sottofondo, quindi si aspetta anche col tempo vero. */
  private fun row(id: String): Offset {
    fun found() = compose.onAllNodes(hasTestTag(F8p27Tags.attachment(id)), useUnmergedTree = true).fetchSemanticsNodes()
    var tries = 0
    while (found().isEmpty() && tries++ < 200) {
      advance(32)
      Thread.sleep(25)
    }
    return found().first().boundsInRoot.center
  }

  // R5 (Opus 9 di `review/R5/w2`): il foglio si chiama col nome del file; «File» resta per un file senza informazioni.
  private val sheetPane = SemanticsMatcher("il foglio del visore") {
    it.config.getOrNull(SemanticsProperties.PaneTitle) in
      setOf("File") + F8p27Files.attachments.map { file -> file.name.substringBeforeLast('.') }
  }

  private fun tap(at: Offset) {
    finger.down(at)
    advance(32)
    finger.up(at)
    Snapshot.sendApplyNotifications()
  }

  private data class Frame(val ms: Int, val top: Int, val veil: Float)

  private fun record(phase: String, count: Int, bare: Float, tag: String): List<Frame> = (0 until count).map { i ->
    val bitmap = window()
    val f = Frame(i * 33, bitmap.sheetTop(), bitmap.veil(bare))
    csv.append("$phase-$tag,$i,${f.ms},${f.top},${"%.3f".format(java.util.Locale.ROOT, f.veil)}\n")
    save("$tag/$phase/f%02d".format(i), bitmap)
    frame()
    f
  }

  private fun phases(mode: ThemeMode, tag: String, expectedVeil: Float) {
    show(mode)
    val bare = (4 until 20).map { y -> luma(window().getPixel(view.width / 2, y)) }.average().toFloat()
    save("$tag/pagina", window())

    // 1 · La salita e l'assestamento.
    tap(row("lancio"))
    val rise = record("salita", 20, bare, tag)
    val restTop = rise.last().top
    assertTrue("il foglio arriva sotto la barra di stato: ${rise.map { it.top }}", restTop in statusBarPx..statusBarPx + 20)
    assertTrue("non supera la cima (i contenitori non rimbalzano): ${rise.map { it.top }}", rise.all { it.top >= restTop })
    assertTrue("sale e non torna indietro: ${rise.map { it.top }}", rise.zipWithNext().all { (a, b) -> b.top <= a.top })
    val measured = bare >= 60f
    if (measured) {
      assertEquals("il velo della pagina a riposo: ${rise.map { it.veil }}", expectedVeil, rise.last().veil, 0.04f)
      assertTrue("il velo cresce con la salita: ${rise.map { it.veil }}", rise[2].veil < rise.last().veil - 0.03f)
    }
    save("$tag/riposo-foto", window())

    // 2 · La chiusura col dito: giù per 10 fotogrammi, poi il rilascio.
    val start = Offset(view.width / 2f, view.height * 0.45f)
    finger.down(start)
    advance(16)
    val pull = (1..10).map { i ->
      finger.move(start + Offset(0f, 36f * i))
      val bitmap = window()
      val f = Frame(i * 33, bitmap.sheetTop(), bitmap.veil(bare))
      csv.append("dito-$tag,$i,${f.ms},${f.top},${"%.3f".format(java.util.Locale.ROOT, f.veil)}\n")
      save("$tag/dito/f%02d".format(i), bitmap)
      frame()
      f
    }
    assertTrue("il foglio segue il dito: ${pull.map { it.top }}", pull.last().top - restTop in 250..400)
    if (measured) assertTrue("il velo si schiarisce col dito: ${pull.map { it.veil }}", pull.last().veil < expectedVeil - 0.02f)
    finger.up(start + Offset(0f, 360f))
    Snapshot.sendApplyNotifications()
    val exit = record("uscita-dito", 12, bare, tag)
    assertTrue("dopo il rilascio scende soltanto: ${exit.map { it.top }}", exit.zipWithNext().all { (a, b) -> b.top >= a.top })
    // Il rilascio arriva al foglio nel fotogramma dopo (il trascinamento si ferma, la corsa parte al suo primo
    // fotogramma): a 30 al secondo di cattura, entro due fotogrammi è già più giù del dito.
    assertTrue("entro due fotogrammi è già più giù del dito: ${exit.map { it.top }}", exit[2].top > pull.last().top)
    // F8.27: esce da dove l'ha lasciato il dito con l'uscita dei fogli, non di colpo (prima: 575 → 1548 px in un
    // fotogramma, la corsa del dito sommata a quella intera dell'host).
    val travel = view.height - restTop
    assertTrue("niente salti: ${exit.map { it.top }}", exit.zipWithNext().all { (a, b) -> b.top - a.top < travel * 0.3f })
    advance(600)
    assertTrue("chiuso", compose.onAllNodes(sheetPane, useUnmergedTree = true).fetchSemanticsNodes().isEmpty())

    // 3 · Il ritorno con la X.
    tap(row("lancio"))
    advance(900)
    val close = compose.onAllNodes(hasContentDescription("Chiudi") and hasAnyAncestor(sheetPane), useUnmergedTree = true)
      .fetchSemanticsNodes().maxBy { it.boundsInRoot.width }.boundsInRoot.center
    tap(close)
    val back = record("ritorno-x", 16, bare, tag)
    assertTrue("il ritorno scende soltanto: ${back.map { it.top }}", back.zipWithNext().all { (a, b) -> b.top >= a.top })
    advance(600)
  }

  @Test fun `le fasi in chiaro`() = phases(ThemeMode.LIGHT, "chiaro", 0.23f)

  @Test fun `le fasi in scuro`() = phases(ThemeMode.DARK, "scuro", 0.31f)

  /** Le catture a riposo di un tema: un `setContent` per prova (l'attività ne accetta uno solo). */
  private fun stills(mode: ThemeMode, tag: String) {
    show(mode)
    for (id in listOf("lancio", "diario", "scena")) {
      tap(row(id))
      advance(1000)
      save("catture/$tag-$id", window())
      val close = compose.onAllNodes(hasContentDescription("Chiudi") and hasAnyAncestor(sheetPane), useUnmergedTree = true)
        .fetchSemanticsNodes().maxBy { it.boundsInRoot.width }.boundsInRoot.center
      tap(close)
      advance(900)
    }
  }

  @Test fun `le catture a riposo in chiaro`() = stills(ThemeMode.LIGHT, "chiaro")

  @Test fun `le catture a riposo in scuro`() = stills(ThemeMode.DARK, "scuro")
}

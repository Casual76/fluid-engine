package dev.antigravity.fluidengine.viewer.ocr

import android.graphics.Bitmap
import android.net.Uri
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.viewer.FluidViewerFile
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONObject
import org.robolectric.Shadows.shadowOf
import java.io.File
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R4 · W4 sol 7 (F8.17): con «Leggi testo» acceso, su una schermata alta quanto il telefono, le righe in basso finivano
 * dietro l'azione rapida e il tasto «Testo» (`per-alessio/leggi-testo-360dp-*.png` di F8.17: la riga sopra «Importo» si
 * vedeva a pezzi). La prova passa dalla strada vera dell'estensione ([FluidLiveTextExtension.decorate]) con il risultato
 * già in memoria, accende Testo attivo col dito e controlla che **nessuna riga riconosciuta stia sotto un comando**.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R4LiveTextBottomRowTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  /** Una schermata alta quanto il telefono (720 × 1560, come 360 × 780 dp): grigia, con le righe fino in fondo. */
  private val picture: Bitmap = Bitmap.createBitmap(720, 1560, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF8A8A90.toInt()) }

  /** Le righe: tre in alto (una col numero, l'azione rapida) e una ogni 4% da metà fino al bordo di sotto. */
  private val text: FluidRecognizedText = run {
    fun line(words: List<String>, top: Float): FluidRecognizedLine {
      var x = 0.08f
      val recognized = words.map { w ->
        val width = 0.02f * w.length
        FluidRecognizedWord(w, FluidTextQuad.of(Rect(x, top, x + width, top + 0.022f)), 0.95f).also { x += width + 0.012f }
      }
      return FluidRecognizedLine(recognized, FluidTextQuad.of(Rect(0.08f, top, x, top + 0.022f)))
    }
    val lines = buildList {
      add(line("Ciao! Ci vediamo domani alle 18.30".split(' '), 0.10f))
      add(line("Il mio numero nuovo è 348 112 2334.".split(' '), 0.16f))
      add(line("Ricordati l'indirizzo: via Garibaldi 15".split(' '), 0.22f))
      var top = 0.50f
      var n = 1
      while (top < 0.96f) {
        add(line("Riga $n del promemoria in fondo".split(' '), top))
        top += 0.04f
        n++
      }
      add(line("Importo: 64,30 euro".split(' '), 0.965f))
    }
    FluidRecognizedText(listOf(FluidRecognizedBlock(lines, FluidTextQuad.of(Rect(0f, 0f, 1f, 1f)))), 720, 1560)
  }

  private val file = FluidViewerFile(
    uri = Uri.parse("file:///prova/r4-schermata.png"), name = "r4-schermata.png", mimeType = "image/png",
    sizeBytes = 1234L, modifiedAtMillis = 1_764_000_000_000L,
  )

  @After fun clean() = FluidLiveText.clearCache()

  private fun bounds(tag: String): Rect? = runCatching { compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow }.getOrNull()

  private fun mount(shot: Bitmap = picture, recognized: FluidRecognizedText = text, dark: Boolean = false) {
    FluidLiveText.remember(FluidLiveTextExtension.readingKey(file), recognized)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      val context = LocalContext.current
      FluidTheme(EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)) {
        val content = remember {
          FluidLiveTextExtension().decorate(context, file, FluidViewerContent.Image(shot.width.toFloat() / shot.height) {
            Image(remember { shot.asImageBitmap() }, null, Modifier.fillMaxSize())
          })
        }
        FluidFileViewer(count = 1, onBack = {}, content = { content })
      }
    }
    compose.mainClock.advanceTimeBy(1_500)
    compose.waitForIdle()
  }

  @Test fun conTestoAttivoNessunaRigaStaSottoIComandi() {
    mount()
    compose.onNodeWithTag(FluidLiveTextTags.Button).performClick()
    compose.mainClock.advanceTimeBy(1_500)
    compose.waitForIdle()
    val controls = listOf(FluidLiveTextTags.QuickAction, FluidLiveTextTags.ShowText, FluidLiveTextTags.CopyAll, FluidLiveTextTags.Button)
      .mapNotNull { tag -> bounds(tag)?.let { tag to it } }
    assertTrue("il tasto c'è: $controls", controls.any { it.first == FluidLiveTextTags.Button })
    println("R4 W4 sol 7: comandi " + controls.joinToString { "${it.first} ${it.second}" })
    val covered = text.lines.indices.mapNotNull { i ->
      val line = bounds(FluidLiveTextTags.line(i)) ?: return@mapNotNull null
      controls.firstOrNull { (_, c) -> c.overlaps(line) }?.let { (tag, c) -> "riga $i «${text.lines[i].text}» $line sotto $tag $c" }
    }
    println("R4 W4 sol 7: righe coperte ${covered.size}\n  " + covered.joinToString("\n  "))
    assertTrue("righe sotto i comandi:\n" + covered.joinToString("\n"), covered.isEmpty())
    // Le righe restano tutte sullo schermo (nessuna esce sopra o sotto per far posto).
    val height = compose.activity.window.decorView.height.toFloat()
    for (i in text.lines.indices) {
      val line = bounds(FluidLiveTextTags.line(i)) ?: continue
      assertTrue("riga $i fuori dallo schermo: $line", line.top >= 0f && line.bottom <= height)
    }
  }

  @Test fun spentoLaFotoRestaAlSuoPosto() {
    mount()
    // Senza Testo attivo le righe non hanno nodi: si guarda il riquadro del disegno, che riempie la foto.
    val before = bounds(FluidLiveTextTags.Overlay)!!
    compose.onNodeWithTag(FluidLiveTextTags.Button).performClick()
    compose.mainClock.advanceTimeBy(1_500)
    compose.onNodeWithTag(FluidLiveTextTags.Button).performClick()
    compose.mainClock.advanceTimeBy(1_500)
    compose.waitForIdle()
    val after = bounds(FluidLiveTextTags.Overlay)!!
    assertTrue("spento torna com'era: $before -> $after", kotlin.math.abs(before.top - after.top) < 1f && kotlin.math.abs(before.height - after.height) < 1f)
  }
  /**
   * Non è una prova: con `R4EG_CATTURE=<cartella>` salva la schermata vera di F8.17 (`ocr/schermata.png`, le sue righe da
   * `ocr/righe.json`) con Testo attivo, a 360 dp, per le catture prima e dopo del rapporto. Senza la variabile non fa niente.
   */
  @Test fun fotoChiaro() = photo(dark = false)

  /** Come [fotoChiaro], in scuro. */
  @Test fun fotoScuro() = photo(dark = true)

  private fun photo(dark: Boolean) {
    val out = System.getenv("R4EG_CATTURE") ?: return
    val entry = JSONObject(javaClass.classLoader!!.getResourceAsStream("ocr/righe.json")!!.readBytes().toString(Charsets.UTF_8))
      .getJSONArray("images").let { a -> (0 until a.length()).map(a::getJSONObject).first { it.getString("name") == "schermata.png" } }
    val w = entry.getInt("width").toFloat()
    val h = entry.getInt("height").toFloat()
    val rows = entry.getJSONArray("lines")
    val lines = (0 until rows.length()).map { i ->
      val b = rows.getJSONObject(i).getJSONArray("box")
      val r = Rect(b.getInt(0) / w, b.getInt(1) / h, b.getInt(2) / w, b.getInt(3) / h)
      val words = rows.getJSONObject(i).getString("text").split(' ')
      val total = words.sumOf { it.length + 1 }.toFloat()
      var x = r.left
      FluidRecognizedLine(words.map { word ->
        val span = r.width * (word.length + 1) / total
        FluidRecognizedWord(word, FluidTextQuad.of(Rect(x, r.top, x + span * word.length / (word.length + 1), r.bottom)), 0.95f).also { x += span }
      }, FluidTextQuad.of(r))
    }
    val bitmap = javaClass.classLoader!!.getResourceAsStream("ocr/schermata.png").use { BitmapFactory.decodeStream(it) }!!
    mount(bitmap, FluidRecognizedText(listOf(FluidRecognizedBlock(lines, FluidTextQuad.of(Rect(0f, 0f, 1f, 1f)))), w.toInt(), h.toInt()), dark)
    compose.onNodeWithTag(FluidLiveTextTags.Button).performClick()
    compose.mainClock.advanceTimeBy(1_500)
    compose.waitForIdle()
    val window = compose.activity.window
    val view = window.decorView
    val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var status = PixelCopy.ERROR_UNKNOWN
    compose.runOnIdle { PixelCopy.request(window, image, { status = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    if (status == PixelCopy.SUCCESS) {
      File(out).mkdirs()
      File(out, "leggi-testo-360dp-${if (dark) "scuro" else "chiaro"}.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
  }
}

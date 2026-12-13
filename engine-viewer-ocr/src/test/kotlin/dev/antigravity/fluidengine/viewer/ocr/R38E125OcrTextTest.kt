package dev.antigravity.fluidengine.viewer.ocr

import android.net.Uri
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPagePassword
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageText
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageTextLayout
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.viewer.FluidViewerExtensions
import dev.antigravity.fluidengine.viewer.FluidViewerFile
import dev.antigravity.fluidengine.viewer.FluidViewerFiles
import dev.antigravity.fluidengine.viewer.FluidViewerOptions
import dev.antigravity.fluidengine.viewer.FluidViewerText
import dev.antigravity.fluidengine.viewer.rememberFluidViewerFiles
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R38 · E-125 di Pampa Archive · **Il testo riconosciuto per l'app.** `FluidViewerText.pdf(…, ocr = …)` vuole le pagine
 * lette con «Leggi testo», ma il visore non le esponeva: l'offerta «Leggi il testo» di Aria per un PDF scansito
 * (`file_no_text`) non si collegava. Ora `FluidViewerFiles.ocrText(index)` le dà, attraverso l'aggancio
 * `FluidViewerExtension.recognizedText` che `engine-viewer-ocr` riempie (engine-viewer non dipende dall'OCR).
 *
 * E-138, la memoria svuotabile per file: `FluidLiveText.forget(file)` dimentica le pagine di quel file e basta.
 *
 * Dati sintetici. Rossa sulla base `cf4862a0` per compilazione (`ocrText`, `recognizedText`, `forget` non c'erano).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R38E125OcrTextTest {
  @get:Rule val compose = createComposeRule()

  @After fun reset() = FluidLiveText.clearCache()

  private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

  /** Un PDF scansito finto: tre pagine, nessun testo vero. */
  private class Scan : FluidPageSource {
    override val count: Int = 3
    override suspend fun size(index: Int) = IntSize(595, 842)
    override suspend fun render(index: Int, target: IntSize) = ImageBitmap(target.width, target.height)
  }

  private fun file(name: String = "scansione.pdf") =
    FluidViewerFile(Uri.parse("content://prova/$name"), name, "application/pdf", sizeBytes = 2048L, modifiedAtMillis = 1_700_000_000_000L)

  private fun key(file: FluidViewerFile) = "${file.uri}|${file.sizeBytes}|${file.modifiedAtMillis}"

  private fun recognized(text: String) = FluidRecognizedText(listOf(FluidRecognizedBlock(listOf(FluidRecognizedLine(
    text.split(' ').mapIndexed { i, word -> FluidRecognizedWord(word, FluidTextQuad.of(Rect(i * .1f, .1f, i * .1f + .09f, .2f)), 90f) },
    FluidTextQuad.of(Rect(0f, .1f, 1f, .2f)))), FluidTextQuad.of(Rect(0f, 0f, 1f, 1f)))), 1000, 1000)

  @Test fun `le pagine gia' lette arrivano all'app, le altre no`() = runBlocking {
    val scan = file()
    val decorated = FluidLiveTextExtension().decorate(context, scan, FluidViewerContent.Pages(Scan()))
    FluidLiveText.remember("${key(scan)}#1", recognized("Ricevuta del pagamento"))
    val text = FluidViewerExtensions.recognizedText(scan, decorated)
    assertNotNull("l'estensione trovata da sola dà il testo", text)
    assertEquals(3, text!!.pageCount)
    assertNull("la pagina 1 non è ancora letta", text.pageText(1))
    assertEquals("Ricevuta del pagamento", text.pageText(2))
    assertNull(text.pageText(4))
    // L'uso dell'app: l'offerta «Leggi il testo» di Aria, senza il testo vero del PDF.
    val aria = FluidViewerText.pdf(context, scan.uri, maxChars = 1_000, ocr = text, providers = emptyList())
    assertEquals("[Pagina 1]\n\n\n[Pagina 2]\nRicevuta del pagamento\n\n[Pagina 3]\n", aria.text)
  }

  @Test fun `una foto letta da' la sua sola pagina`() = runBlocking {
    val photo = FluidViewerFile(Uri.parse("content://prova/scontrino.png"), "scontrino.png", "image/png", 10L, 1L)
    val decorated = FluidLiveTextExtension().decorate(context, photo, FluidViewerContent.Image(1f) {})
    val text = FluidLiveTextExtension().recognizedText(photo, decorated)
    assertNotNull(text)
    assertNull("non ancora letta", text!!.pageText(1))
    FluidLiveText.remember(key(photo), recognized("Totale 12,50"))
    assertEquals("Totale 12,50", text.pageText(1))
    assertEquals(1, text.pageCount)
  }

  @Test fun `col testo vero del PDF le pagine col testo non passano da Leggi testo`() = runBlocking {
    val rich = object : FluidPageSource, FluidPageText, FluidPagePassword {
      override val count = 2
      override suspend fun size(index: Int) = IntSize(595, 842)
      override suspend fun render(index: Int, target: IntSize) = ImageBitmap(target.width, target.height)
      override suspend fun pageText(index: Int) =
        if (index == 0) FluidPageTextLayout("testo vero", FloatArray(40)) else FluidPageTextLayout("", FloatArray(0))
      override val locked = false
      override suspend fun unlock(password: String) = true
    }
    val scan = file("misto.pdf")
    val decorated = FluidLiveTextExtension().decorate(context, scan, FluidViewerContent.Pages(rich))
    FluidLiveText.remember("${key(scan)}#0", recognized("t3sto ver0"))
    FluidLiveText.remember("${key(scan)}#1", recognized("Firma"))
    val text = FluidViewerExtensions.recognizedText(scan, decorated)!!
    assertNull("la pagina col testo vero lo dà il PDF", text.pageText(1))
    assertEquals("Firma", text.pageText(2))
  }

  @Test fun `ocrText del visore - il PDF aperto nel visore espone le pagine lette, spento no`() {
    val scan = file()
    var files: FluidViewerFiles? = null
    var off: FluidViewerFiles? = null
    compose.setContent {
      files = rememberFluidViewerFiles(listOf(scan))
      off = rememberFluidViewerFiles(listOf(scan), options = FluidViewerOptions(extensions = false))
    }
    compose.runOnIdle {
      files!!.content(0)
      off!!.content(0)
      assertNotNull("«Leggi testo» c'è: la sorgente delle pagine lette", files!!.ocrText(0))
      assertNull("E-138: con le estensioni spente niente", off!!.ocrText(0))
    }
  }

  @Test fun `E-138 forget dimentica le pagine di un file solo`() {
    val one = file("uno.pdf")
    val two = file("due.pdf")
    FluidLiveText.remember("${key(one)}#0", recognized("uno"))
    FluidLiveText.remember("${key(one)}#4", recognized("uno bis"))
    FluidLiveText.remember("${key(two)}#0", recognized("due"))
    FluidLiveText.forget(one)
    assertNull(FluidLiveText.cached("${key(one)}#0"))
    assertNull(FluidLiveText.cached("${key(one)}#4"))
    assertTrue("l'altro file resta", FluidLiveText.cached("${key(two)}#0") != null)
  }

  @Test fun `E-138 forget copre anche la lettura in corso - non torna in memoria e non arriva alla pagina`() = runBlocking {
    val scan = file("in-corso.pdf")
    val pageKey = "${key(scan)}#0"
    val bitmap = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
    // La cartella si richiude mentre Tesseract legge la pagina: `forget` arriva dopo la partenza della lettura.
    val read = FluidLiveText.read(context, pageKey) { FluidLiveText.forget(scan); bitmap }
    assertNull("la lettura dimenticata non arriva alla pagina", read)
    assertNull("e non torna in memoria", FluidLiveText.cached(pageKey))
  }
}

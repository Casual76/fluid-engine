package dev.antigravity.fluidengine.viewer.pdf

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageTextLayout
import dev.antigravity.fluidengine.viewer.FluidPdfTextSource
import dev.antigravity.fluidengine.viewer.FluidViewerText
import dev.antigravity.fluidengine.viewer.FluidViewerTextException
import dev.antigravity.fluidengine.viewer.FluidViewerTextFailure
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R6 · C2 (review R6, W2 Sol 2 e Opus 2) · Il testo vero dei PDF per Aria: `engine-viewer-pdf` dichiara il suo fornitore in
 * `META-INF/services/dev.antigravity.fluidengine.viewer.FluidPdfTextProvider` e `FluidViewerText.pdf` lo trova da solo,
 * con i parametri di serie. Il § 13 del rapporto di F9.13 lo chiedeva all'unione R11, e non c'era: la scheda e il
 * CHANGELOG dicevano «collegato».
 *
 * PDFium gira solo nel processo isolato del telefono: sul PC le prove del testo cambiano solo chi apre il documento
 * (`FluidPdfAriaText.opener`), e passano dalla scoperta vera e dalla chiamata pubblica coi parametri di serie. Lo stesso
 * percorso col motore vero e un PDF vero e' in `FluidPdfDeviceTest` (sul dispositivo).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R6c2PdfAriaTextTest {

  @After fun reset() { FluidPdfAriaText.opener = FluidPdfAriaText.Default }

  private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
  private val uri = Uri.parse("content://prova/bolletta.pdf")

  /** Un PDF aperto finto: il testo di ogni pagina (da 0), una pagina vuota per una scansione. */
  private class Document(private val texts: List<String>, override val locked: Boolean = false) : FluidPdfAriaText.Document {
    var closed = false
    override val count: Int get() = if (locked) 0 else texts.size
    override suspend fun pageText(index: Int): FluidPageTextLayout = texts[index].let { FluidPageTextLayout(it, FloatArray(it.length * 4)) }
    override fun close() { closed = true }
  }

  private class Ocr(private val texts: Map<Int, String>, override val pageCount: Int) : FluidPdfTextSource {
    val read = ArrayList<Int>()
    override suspend fun pageText(page: Int): String? { read += page; return texts[page] }
  }

  @Test
  fun `il fornitore del testo vero del PDF si trova da solo`() {
    // Per nome: sulla base la classe non c'era, e la prova deve compilare anche li'.
    assertEquals(listOf("dev.antigravity.fluidengine.viewer.pdf.FluidPdfAriaText"), FluidViewerText.pdfProviders.map { it.javaClass.name })
  }

  @Test
  fun `sul PC senza il motore la chiamata di serie non cade e passa a Leggi testo`() = runBlocking {
    // PDFium gira solo nel processo isolato del telefono: qui il fornitore trovato non apre il file e cede il passo.
    val file = File.createTempFile("r6c2", ".pdf").apply { writeBytes("%PDF-1.7\n%%EOF\n".toByteArray()) }
    val ocr = object : FluidPdfTextSource {
      override val pageCount = 1
      override suspend fun pageText(page: Int) = "letto da Leggi testo"
    }
    val r = FluidViewerText.pdf(ApplicationProvider.getApplicationContext(), Uri.fromFile(file), maxChars = 1_000, ocr = ocr)
    assertEquals("[Pagina 1]\nletto da Leggi testo", r.text)
  }

  @Test
  fun `un PDF con testo - la chiamata di serie da' il testo vero, Leggi testo solo per la pagina scansita`() = runBlocking {
    val document = Document(listOf("Bolletta di novembre", "  ", "Totale da pagare 42,10 euro"))
    FluidPdfAriaText.opener = { _, _, _ -> document }
    val ocr = Ocr(mapOf(1 to "B0lletta", 2 to "Ricevuta del pagamento", 3 to "T0tale"), 3)
    val r = FluidViewerText.pdf(context, uri, maxChars = 10_000, ocr = ocr)
    assertEquals("[Pagina 1]\nBolletta di novembre\n\n[Pagina 2]\nRicevuta del pagamento\n\n[Pagina 3]\nTotale da pagare 42,10 euro", r.text)
    assertEquals(3, r.pageCount)
    assertEquals("l'OCR solo per la pagina senza testo", listOf(2), ocr.read)
    assertTrue("il documento si chiude", document.closed)

    // Senza «Leggi testo» (niente engine-viewer-ocr) il testo vero arriva lo stesso: prima era NoText.
    val alone = Document(listOf("Contratto d'affitto", "Firme"))
    FluidPdfAriaText.opener = { _, _, _ -> alone }
    assertEquals("[Pagina 1]\nContratto d'affitto\n\n[Pagina 2]\nFirme", FluidViewerText.pdf(context, uri, maxChars = 10_000).text)
    // Le pagine scelte restano quelle.
    FluidPdfAriaText.opener = { _, _, _ -> Document((1..50).map { "pagina $it" }) }
    assertEquals("[Pagina 41]\npagina 41\n\n[Pagina 42]\npagina 42", FluidViewerText.pdf(context, uri, pages = 41..42, maxChars = 10_000).text)
  }

  @Test
  fun `un PDF chiuso dalla password o una pagina che fa cadere il motore non fanno cadere niente`() = runBlocking {
    val locked = Document(listOf("segreto"), locked = true)
    FluidPdfAriaText.opener = { _, _, _ -> locked }
    // Chiuso: il fornitore cede il passo a «Leggi testo», e il documento si chiude subito.
    assertEquals("[Pagina 1]\ndall'OCR", FluidViewerText.pdf(context, uri, maxChars = 1_000, ocr = Ocr(mapOf(1 to "dall'OCR"), 1)).text)
    assertTrue(locked.closed)

    FluidPdfAriaText.opener = { _, _, _ ->
      object : FluidPdfAriaText.Document {
        override val count = 2
        override val locked = false
        override suspend fun pageText(index: Int): FluidPageTextLayout = throw IllegalStateException("il motore e' caduto")
        override fun close() {}
      }
    }
    try {
      FluidViewerText.pdf(context, uri, maxChars = 1_000)
      fail("doveva dire Damaged")
    } catch (e: FluidViewerTextException) {
      assertEquals(FluidViewerTextFailure.Damaged, e.failure)
    }
  }
}

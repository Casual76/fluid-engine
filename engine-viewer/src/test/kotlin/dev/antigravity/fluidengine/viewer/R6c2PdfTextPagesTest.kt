package dev.antigravity.fluidengine.viewer

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * R6 · C2 (review R6, W2 Sol 2 e Opus 2) · Il testo di un PDF per Aria, la parte di `engine-viewer`: il testo vero del
 * documento vale per le pagine che lo hanno, e «Leggi testo» (l'OCR) **solo per le pagine senza testo**. Prima un PDF con
 * una pagina scansita in mezzo dava il segno della pagina vuoto (il testo vero c'era altrove), e l'OCR non si guardava mai.
 *
 * Il fornitore qui e' finto perche' `engine-viewer` non conosce PDFium: la scoperta vera del fornitore di
 * `engine-viewer-pdf` e' provata in quel modulo (`R6c2PdfAriaTextTest`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R6c2PdfTextPagesTest {

  private class Pages(private val texts: Map<Int, String>, override val pageCount: Int) : FluidPdfTextSource {
    val read = ArrayList<Int>()
    var closed = false
    override suspend fun pageText(page: Int): String? { read += page; return texts[page] }
    override fun close() { closed = true }
  }

  private val context: Context get() = RuntimeEnvironment.getApplication()
  private val uri: Uri = Uri.parse("content://prova/bolletta.pdf")

  @Test
  fun `il testo vero per le pagine che lo hanno, Leggi testo solo per quelle scansite`() = runBlocking {
    // Una bolletta di tre pagine: la seconda e' una scansione incollata nel PDF.
    val real = Pages(mapOf(1 to "Bolletta di novembre", 3 to "Totale da pagare 42,10 euro"), 3)
    val ocr = Pages(mapOf(1 to "B0lletta letta male", 2 to "Ricevuta del pagamento", 3 to "T0tale letto male"), 3)
    val provider = object : FluidPdfTextProvider { override suspend fun open(context: Context, uri: Uri, password: String?) = real }
    val r = FluidViewerText.pdf(context, uri, maxChars = 10_000, ocr = ocr, providers = listOf(provider))
    assertEquals(
      "[Pagina 1]\nBolletta di novembre\n\n[Pagina 2]\nRicevuta del pagamento\n\n[Pagina 3]\nTotale da pagare 42,10 euro",
      r.text,
    )
    assertEquals("l'OCR legge solo la pagina senza testo", listOf(2), ocr.read)
    assertTrue("il documento si chiude", real.closed)
  }

  @Test
  fun `un PDF tutto testo non tocca Leggi testo, uno tutto scansito si`() = runBlocking {
    val real = Pages(mapOf(1 to "Contratto", 2 to "Firme"), 2)
    val ocr = Pages(mapOf(1 to "dall'OCR 1", 2 to "dall'OCR 2"), 2)
    val provider = object : FluidPdfTextProvider { override suspend fun open(context: Context, uri: Uri, password: String?) = real }
    assertEquals("[Pagina 1]\nContratto\n\n[Pagina 2]\nFirme", FluidViewerText.pdf(context, uri, maxChars = 10_000, ocr = ocr, providers = listOf(provider)).text)
    assertTrue("l'OCR non si legge", ocr.read.isEmpty())

    val scan = object : FluidPdfTextProvider { override suspend fun open(context: Context, uri: Uri, password: String?) = Pages(emptyMap(), 2) }
    assertEquals("[Pagina 1]\ndall'OCR 1\n\n[Pagina 2]\ndall'OCR 2", FluidViewerText.pdf(context, uri, maxChars = 10_000, ocr = ocr, providers = listOf(scan)).text)
  }
}

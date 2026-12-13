package dev.antigravity.fluidengine.viewer.pdf

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageTextLayout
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
 * R38 · E-128 di Pampa Archive (bassa, sicurezza leggera) · **Il testo di un PDF da un descrittore.** Per un file di
 * un'altra app l'archivio controlla il peso su un descrittore, ma `FluidViewerText.pdf` prendeva solo un `Uri` e l'engine
 * leggeva da un'altra apertura (il file poteva essere cambiato nel frattempo). Ora `FluidViewerText.pdf(context,
 * descriptor, …)` e `FluidPdfTextProvider.open(context, descriptor, …)`: il fornitore di `engine-viewer-pdf` legge **la
 * stessa apertura** (da un duplicato, che chiude lui), il descrittore resta dell'app e aperto, e non si fa mai una copia
 * privata in chiaro (`maxCopyBytes` 0).
 *
 * Come in `R6c2PdfAriaTextTest`, PDFium gira solo nel processo isolato del telefono: qui cambia solo chi apre il documento
 * (`FluidPdfAriaText.descriptorOpener`), e la scoperta del fornitore e la chiamata pubblica restano quelle vere.
 *
 * Rossa sulla base `cf4862a0` per compilazione (le due firme col descrittore non c'erano).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R38E128DescriptorTest {
  @After fun reset() {
    FluidPdfAriaText.descriptorOpener = FluidPdfAriaText.DefaultDescriptor
    FluidPdfAriaText.opener = FluidPdfAriaText.Default
  }

  private val context get() = ApplicationProvider.getApplicationContext<Context>()

  private class Document(private val texts: List<String>, override val locked: Boolean = false) : FluidPdfAriaText.Document {
    var closed = false
    override val count: Int get() = if (locked) 0 else texts.size
    override suspend fun pageText(index: Int) = texts[index].let { FluidPageTextLayout(it, FloatArray(it.length * 4)) }
    override fun close() { closed = true }
  }

  private fun descriptor(): ParcelFileDescriptor {
    val file = File(context.cacheDir, "r38e128.pdf").apply { writeBytes("%PDF-1.7\n%%EOF\n".toByteArray()) }
    return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
  }

  @Test fun `il testo vero dallo stesso descrittore, senza riaprire l'indirizzo`() = runBlocking {
    val document = Document(listOf("Fattura sintetica", "Totale 10,00"))
    val received = mutableListOf<ParcelFileDescriptor>()
    FluidPdfAriaText.descriptorOpener = { _, pfd, password ->
      received += pfd
      assertEquals(null, password)
      document
    }
    FluidPdfAriaText.opener = { _, _, _ -> fail("l'indirizzo non si riapre"); null }
    descriptor().use { pfd ->
      val result = FluidViewerText.pdf(context, pfd, maxChars = 1_000)
      assertEquals("[Pagina 1]\nFattura sintetica\n\n[Pagina 2]\nTotale 10,00", result.text)
      assertEquals("il fornitore riceve il descrittore dell'app", listOf(pfd), received)
      assertTrue("il documento (il duplicato) si chiude", document.closed)
      assertTrue("il descrittore dell'app resta aperto e suo", pfd.fileDescriptor.valid())
    }
  }

  @Test fun `chiuso dalla password senza la password - Leggi testo, come con l'indirizzo`() = runBlocking {
    val document = Document(listOf("segreto"), locked = true)
    FluidPdfAriaText.descriptorOpener = { _, _, _ -> document }
    val ocr = object : dev.antigravity.fluidengine.viewer.FluidPdfTextSource {
      override val pageCount = 1
      override suspend fun pageText(page: Int) = "letto con Leggi testo"
    }
    descriptor().use { pfd ->
      assertEquals("[Pagina 1]\nletto con Leggi testo", FluidViewerText.pdf(context, pfd, maxChars = 1_000, ocr = ocr).text)
    }
    assertTrue(document.closed)
  }

  @Test fun `la cartella sicura rifiuta prima di leggere`() = runBlocking {
    FluidPdfAriaText.descriptorOpener = { _, _, _ -> fail("niente si apre"); null }
    descriptor().use { pfd ->
      try {
        FluidViewerText.pdf(context, pfd, maxChars = 1_000, sensitive = true)
        fail("doveva rifiutare")
      } catch (e: FluidViewerTextException) {
        assertEquals(FluidViewerTextFailure.Sensitive, e.failure)
      }
    }
  }

  @Test fun `sul PC il motore non c'e' - il fornitore di serie cede il passo senza toccare il descrittore`() = runBlocking {
    descriptor().use { pfd ->
      val ocr = object : dev.antigravity.fluidengine.viewer.FluidPdfTextSource {
        override val pageCount = 1
        override suspend fun pageText(page: Int) = "solo Leggi testo"
      }
      assertEquals("[Pagina 1]\nsolo Leggi testo", FluidViewerText.pdf(context, pfd, maxChars = 100, ocr = ocr).text)
      assertTrue(pfd.fileDescriptor.valid())
    }
  }
}

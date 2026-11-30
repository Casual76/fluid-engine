package dev.antigravity.fluidengine.viewer

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F9.13, pezzo 6 · Il testo per Aria dai visori, la parte di `engine-viewer`: la famiglia «testo» (anche UTF-16 e Latin-1,
 * sempre in UTF-8), la mail EML, il PDF a pagine coi segni (dal testo vero o da «Leggi testo»), il tetto che si dice, la
 * cartella sicura rifiutata prima di leggere, un tipo senza testo e un file rovinato che non fanno cadere niente.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F9p13ViewerTextTest {

  private fun extract(bytes: ByteArray, mime: String, ext: String, max: Int = 10_000, sensitive: Boolean = false) =
    FluidViewerText.extract(ByteArrayInputStream(bytes), mime, ext, max, sensitive)

  @Test fun `la famiglia testo - UTF-8, UTF-16 e Latin-1 diventano lo stesso testo`() {
    val text = "Perché la disdetta scade il 31 marzo?\nCosì è."
    assertEquals(text, extract(text.toByteArray(Charsets.UTF_8), "text/plain", "txt").text)
    val utf16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)
    assertEquals(text, extract(utf16, "text/plain", "txt").text)
    assertEquals(text, extract(text.toByteArray(Charsets.ISO_8859_1), "text/plain; charset=iso-8859-1", "txt").text)
    // Il testo esce in UTF-8: le stesse lettere, da mandare con text/plain; charset=utf-8.
    assertTrue(extract(text.toByteArray(Charsets.ISO_8859_1), "text/plain; charset=iso-8859-1", "txt").text.toByteArray(Charsets.UTF_8).contentEquals(text.toByteArray(Charsets.UTF_8)))
    // Codice e JSON sono testo anche loro.
    assertEquals("{\"a\": 1}", extract("{\"a\": 1}".toByteArray(), "application/json", "json").text)
    assertEquals("fun main() = Unit", extract("fun main() = Unit".toByteArray(), "", "kt").text)
  }

  @Test fun `si ferma al tetto e lo dice`() {
    val long = "parola ".repeat(10_000)
    val r = extract(long.toByteArray(), "text/plain", "txt", max = 1_000)
    assertTrue(r.text.length <= 1_000)
    assertTrue(r.truncated)
    assertEquals(long.trim().length, r.totalChars)
    assertFalse(extract("corto".toByteArray(), "text/plain", "txt").truncated)
  }

  @Test fun `la mail - da, a, data, oggetto e testo, senza gli allegati`() {
    val eml = """
      From: Mario Rossi <mario@example.test>
      To: =?UTF-8?B?QWxlc3NpbyDDqA==?= <a@example.test>
      Date: Fri, 27 Nov 2026 10:00:00 +0100
      Subject: =?UTF-8?Q?La_disdetta_=C3=A8_pronta?=
      MIME-Version: 1.0
      Content-Type: multipart/mixed; boundary="XYZ"

      --XYZ
      Content-Type: text/plain; charset=UTF-8
      Content-Transfer-Encoding: quoted-printable

      Ciao, la disdetta scade il 31 marzo. Perch=C3=A9 non la mandi?
      --XYZ
      Content-Type: application/pdf; name="segreto.pdf"
      Content-Disposition: attachment; filename="segreto.pdf"
      Content-Transfer-Encoding: base64

      JVBERi0xLjcKc2VncmV0bw==
      --XYZ--
    """.trimIndent().replace("\n", "\r\n").toByteArray(Charsets.ISO_8859_1)
    val text = extract(eml, "message/rfc822", "eml").text
    assertTrue(text, text.contains("Da: Mario Rossi <mario@example.test>"))
    assertTrue(text, text.contains("A: Alessio è <a@example.test>"))
    assertTrue(text, text.contains("Oggetto: La disdetta è pronta"))
    assertTrue(text, text.contains("Perché non la mandi?"))
    assertFalse("l'allegato della mail no", text.contains("JVBER") || text.contains("segreto"))
  }

  private class Pages(private val texts: Map<Int, String>, override val pageCount: Int) : FluidPdfTextSource {
    var closed = false
    var reads = 0
    override suspend fun pageText(page: Int): String? { reads++; return texts[page] }
    override fun close() { closed = true }
  }

  @Test fun `il PDF - prima il testo vero, poi Leggi testo, e senza nessuno dei due NoText`() = kotlinx.coroutines.runBlocking {
    val context = org.robolectric.RuntimeEnvironment.getApplication()
    val uri = android.net.Uri.parse("content://prova/contratto.pdf")
    val real = Pages(mapOf(1 to "testo vero"), 1)
    val provider = object : FluidPdfTextProvider { override suspend fun open(context: android.content.Context, uri: android.net.Uri, password: String?) = real }
    assertEquals("[Pagina 1]\ntesto vero", FluidViewerText.pdf(context, uri, maxChars = 100, providers = listOf(provider)).text)
    assertTrue("il documento si chiude", real.closed)
    // Una scansione: il testo vero non c'e', vale «Leggi testo».
    val scan = object : FluidPdfTextProvider { override suspend fun open(context: android.content.Context, uri: android.net.Uri, password: String?) = Pages(emptyMap(), 1) }
    assertEquals("[Pagina 1]\ndall'OCR", FluidViewerText.pdf(context, uri, maxChars = 100, ocr = Pages(mapOf(1 to "dall'OCR"), 1), providers = listOf(scan)).text)
    // Senza F8.31 nell'app (nessun fornitore) e senza «Leggi testo»: NoText, e il tasto propone «Leggi testo».
    try { FluidViewerText.pdf(context, uri, maxChars = 100, providers = emptyList()); fail() } catch (e: FluidViewerTextException) { assertEquals(FluidViewerTextFailure.NoText, e.failure) }
    // La cartella sicura: rifiutata prima di aprire il file.
    var opened = false
    val spy = object : FluidPdfTextProvider { override suspend fun open(context: android.content.Context, uri: android.net.Uri, password: String?): FluidPdfTextSource? { opened = true; return real } }
    try { FluidViewerText.pdf(context, uri, maxChars = 100, sensitive = true, providers = listOf(spy)); fail() } catch (e: FluidViewerTextException) { assertEquals(FluidViewerTextFailure.Sensitive, e.failure) }
    assertTrue(!opened)
    // In questo modulo non c'e' engine-viewer-pdf: nessun fornitore scoperto.
    assertTrue(FluidViewerText.pdfProviders.isEmpty())
  }

  @Test fun `il PDF - le pagine scelte coi segni, dal testo vero o da Leggi testo`() = kotlinx.coroutines.runBlocking {
    val source = Pages((1..120).associateWith { "testo della pagina $it" }, 120)
    val r = FluidViewerText.pdf(source, pages = 41..43, maxChars = 10_000)
    assertEquals("[Pagina 41]\ntesto della pagina 41\n\n[Pagina 42]\ntesto della pagina 42\n\n[Pagina 43]\ntesto della pagina 43", r.text)
    assertEquals(41..43, r.pages)
    assertEquals(120, r.pageCount)
    assertTrue(FluidViewerText.pdf(source, pages = 1..1, maxChars = 100, language = "en").text.startsWith("[Page 1]"))
    // Una pagina senza testo resta col suo segno; nessuna pagina con testo: NoText (il tasto propone «Leggi testo»).
    val scan = Pages(emptyMap(), 3)
    try { FluidViewerText.pdf(scan, maxChars = 100); fail("senza testo") } catch (e: FluidViewerTextException) { assertEquals(FluidViewerTextFailure.NoText, e.failure) }
    // Il tetto vale anche qui, e passato il tetto non si leggono altre pagine: le pagine dette sono quelle lette.
    val before = source.reads
    val capped = FluidViewerText.pdf(source, maxChars = 500)
    assertTrue(capped.truncated)
    assertTrue("lette ${source.reads - before} pagine", source.reads - before < 30)
    assertEquals(1, capped.pages!!.first)
    assertEquals(source.reads - before, capped.pages!!.last)
    assertEquals(null, capped.totalChars)
    assertTrue(capped.text.length <= 500)
  }

  @Test fun `la cartella sicura - rifiutata prima di leggere, in ogni forma`() = kotlinx.coroutines.runBlocking {
    var read = false
    val input = object : java.io.InputStream() { override fun read(): Int { read = true; return -1 } }
    try { FluidViewerText.extract(input, "text/plain", "txt", 100, sensitive = true); fail() } catch (e: FluidViewerTextException) { assertEquals(FluidViewerTextFailure.Sensitive, e.failure) }
    assertFalse("non si legge nemmeno un byte", read)
    try { FluidViewerText.pdf(Pages(mapOf(1 to "x"), 1), maxChars = 100, sensitive = true); fail() } catch (e: FluidViewerTextException) { assertEquals(FluidViewerTextFailure.Sensitive, e.failure) }
  }

  @Test fun `un tipo senza testo e un file rovinato danno un errore, senza cadere`() {
    try { extract(byteArrayOf(1, 2, 3), "audio/mpeg", "mp3"); fail() } catch (e: FluidViewerTextException) { assertEquals(FluidViewerTextFailure.Unsupported, e.failure) }
    // Un «testo» che e' binario.
    try { extract(ByteArray(4_000) { (it % 7).toByte() }, "text/plain", "txt"); fail() } catch (e: FluidViewerTextException) { assertTrue(e.failure == FluidViewerTextFailure.Unsupported || e.failure == FluidViewerTextFailure.Damaged) }
    // Vuoto.
    try { extract("   \n".toByteArray(), "text/plain", "txt"); fail() } catch (e: FluidViewerTextException) { assertEquals(FluidViewerTextFailure.NoText, e.failure) }
    // Un estrattore che si rompe diventa Damaged.
    val broken = object : FluidViewerTextExtractor {
      override fun accepts(mime: String, extension: String) = extension == "rotto"
      override fun extract(bytes: ByteArray, mime: String, extension: String, maxChars: Int): FluidViewerTextResult = throw IllegalStateException("boom")
    }
    try { FluidViewerText.extract(ByteArrayInputStream(byteArrayOf(1)), "", "rotto", 100, extractors = listOf(broken)); fail() } catch (e: FluidViewerTextException) { assertEquals(FluidViewerTextFailure.Damaged, e.failure) }
    // Una sorgente oltre il tetto.
    try { FluidViewerText.extract(ByteArrayInputStream(ByteArray(2_000)), "text/plain", "txt", 100, sourceMaxBytes = 1_000); fail() } catch (e: FluidViewerTextException) { assertEquals(FluidViewerTextFailure.Damaged, e.failure) }
  }
}

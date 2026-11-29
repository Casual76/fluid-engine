package dev.antigravity.fluidengine.viewer.pdf

import androidx.compose.ui.geometry.Rect
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageLink
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageOutlineItem
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageTextLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Calendar
import java.util.TimeZone

/**
 * F8.31 · Quello che il motore isolato legge senza PDFium (la versione, la cifratura, le date), le righe del pannello info,
 * il testo carattere per carattere (parole, righe, il punto sotto il dito) e i collegamenti che il visore apre. Tutto sulla
 * JVM: PDFium sta nel processo isolato e si prova sul dispositivo (`FluidPdfDeviceTest`).
 */
class PdfFactsTest {

  private fun asset(name: String) = File("src/androidTest/assets/$name").readBytes()

  @Test
  fun `the dates of a pdf, with and without the time zone, and the bad ones`() {
    fun utc(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int) = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
      clear(); set(y, mo - 1, d, h, mi, s)
    }.timeInMillis
    assertEquals(utc(2026, 11, 29, 9, 30, 0), PdfDates.parse("D:20261129103000+01'00'"))
    assertEquals(utc(2026, 11, 29, 11, 30, 0), PdfDates.parse("D:20261129113000Z"))
    assertEquals(utc(2026, 11, 29, 16, 30, 0), PdfDates.parse("D:20261129113000-05'00"))
    assertEquals("senza fuso vale l'ora universale", utc(2024, 3, 1, 0, 0, 0), PdfDates.parse("D:20240301"))
    assertEquals("anche senza D:", utc(2024, 1, 1, 0, 0, 0), PdfDates.parse("2024"))
    assertNull(PdfDates.parse(null))
    assertNull(PdfDates.parse(""))
    assertNull(PdfDates.parse("ieri sera"))
    assertNull("un mese tredici non è una data", PdfDates.parse("D:20241301"))
  }

  @Test
  fun `the version comes from the header and the encryption from the last trailer, not from a word in the content`() {
    assertEquals("1.7", PdfFileFacts.version(asset("completo.pdf")))
    assertEquals("1.6", PdfFileFacts.version(asset("password.pdf")))
    assertNull(PdfFileFacts.version("Ciao".toByteArray()))
    assertFalse(PdfFileFacts.encrypted(asset("completo.pdf")))
    assertTrue(PdfFileFacts.encrypted(asset("password.pdf")))
    assertTrue("cifrato anche se si apre senza password", PdfFileFacts.encrypted(asset("cifrato-aperto.pdf")))
    val prose = "1 0 obj\n(la parola /Encrypt in un testo)\nendobj\ntrailer\n<</Size 2 /Root 1 0 R>>\nstartxref\n9\n%%EOF".toByteArray()
    assertFalse("/Encrypt fuori dal trailer non conta", PdfFileFacts.encrypted(prose))
    val xrefStream = "5 0 obj\n<</Type /XRef /Size 6 /Encrypt 4 0 R /W [1 2 1]>>\nstream\n...\nendstream\nendobj\nstartxref\n0\n%%EOF".toByteArray()
    assertTrue("la tabella in flusso", PdfFileFacts.encrypted(xrefStream))
    assertFalse("un trailer che non si chiude non dice niente", PdfFileFacts.encrypted("trailer\n<</Encrypt 4 0 R".toByteArray()))
  }

  @Test
  fun `the info panel rows, in order, with the encryption said in words`() {
    val strings = FluidPdfStrings(date = { "data $it" })
    val p = FluidPdfProperties(pageCount = 5, version = "1.7", title = "Relazione", author = "Fluid Engine", subject = null,
      keywords = "prova", creator = "genera_pdf.py", producer = "Fluid Engine F8.31", createdAtMillis = 1L, modifiedAtMillis = 2L,
      encrypted = true, passwordProtected = false)
    val rows = pdfDetails(p, locked = false, strings).map { listOf(it.section, it.label, it.value) }
    assertEquals(listOf(
      listOf(null, "Pagine", "5"),
      listOf(null, "Versione", "PDF 1.7"),
      listOf("Documento", "Titolo", "Relazione"),
      listOf("Documento", "Autore", "Fluid Engine"),
      listOf("Documento", "Parole chiave", "prova"),
      listOf("Documento", "Creato con", "genera_pdf.py"),
      listOf("Documento", "Prodotto da", "Fluid Engine F8.31"),
      listOf("Documento", "Creato", "data 1"),
      listOf("Documento", "Modificato", "data 2"),
      listOf("Sicurezza", "Cifratura", "Sì, si apre senza password"),
    ), rows)
    assertEquals("Sì, con password", pdfDetails(p.copy(passwordProtected = true), false, strings).last().value)
    assertEquals("No", pdfDetails(p.copy(encrypted = false), false, strings).last().value)
    assertEquals("chiuso: solo la riga della password", listOf("Protetto da password"),
      pdfDetails(null, locked = true, strings).map { it.value })
  }

  /** «Il gatto dorme» su una riga, poi un a capo del motore senza riquadro, poi «Sì-forse» sulla riga dopo. */
  private val layout: FluidPageTextLayout = run {
    val text = "Il gatto dorme\r\nSì-forse"
    val boxes = FloatArray(text.length * 4)
    var x = 0.1f
    for (i in text.indices) {
      val line2 = i >= 16
      if (text[i] == '\r' || text[i] == '\n') continue
      if (i == 16) x = 0.1f
      val top = if (line2) 0.2f else 0.1f
      boxes[i * 4] = x; boxes[i * 4 + 1] = top; boxes[i * 4 + 2] = x + 0.02f; boxes[i * 4 + 3] = top + 0.03f
      x += 0.025f
    }
    FluidPageTextLayout(text, boxes)
  }

  @Test
  fun `the word under the finger, the line it belongs to and the text of a selection`() {
    val g = layout.text.indexOf("gatto")
    val box = layout.box(g + 2)!!
    assertEquals("il punto dentro un carattere", g + 2, layout.charAt(box.center.x, box.center.y))
    assertEquals("la parola intera", g until g + 5, layout.wordAt(g + 2))
    assertEquals("il trattino resta dentro la parola", 16 until 24, layout.wordAt(18))
    assertEquals("uno spazio è un carattere solo", 2..2, layout.wordAt(2))
    assertEquals(-1, layout.charAt(0.9f, 0.9f))
    assertNull("l'a capo del motore non ha riquadro", layout.box(14))
    // Una selezione su due righe: due rettangoli, uno per riga.
    val rects = layout.rects(g until layout.text.length)
    assertEquals(2, rects.size)
    assertTrue(rects[0].top < rects[1].top)
    assertEquals("gatto dorme\nSì-forse", layout.textOf(g until layout.text.length))
    assertEquals("", layout.textOf(IntRange.EMPTY))
    assertTrue(FluidPageTextLayout.Empty.isBlank)
  }

  @Test
  fun `a document link opens only http, https, mailto and tel`() {
    fun link(uri: String) = FluidPageLink(Rect(0f, 0f, 1f, 1f), uri = uri)
    assertTrue(link("https://www.esempio.it/prova").isSafeExternal)
    assertTrue(link("HTTP://esempio.it").isSafeExternal)
    assertTrue(link("mailto:ciao@esempio.it").isSafeExternal)
    assertTrue(link("tel:+390000000").isSafeExternal)
    for (bad in listOf("javascript:alert(1)", "intent://x#Intent;end", "file:///sdcard/x", "content://x/y", "https:",
      "market://details?id=x", "https://a\u0000b", "")) assertFalse(bad, link(bad).isSafeExternal)
    assertFalse("uno interno non è esterno", FluidPageLink(Rect.Zero, page = 2, uri = "https://x.it").isSafeExternal)
  }

  @Test
  fun `the flattened outline goes back to the same tree, and a depth that jumps attaches to the last one`() {
    val tree = listOf(
      FluidPageOutlineItem("Introduzione", 0),
      FluidPageOutlineItem("Moduli", 1, listOf(FluidPageOutlineItem("Campo nome", 1, listOf(FluidPageOutlineItem("Dettaglio", null))))),
      FluidPageOutlineItem("Capitolo tre", 2),
    )
    val flat = tree.flatMap { it.flatten() }.map { (d, item) -> Triple(d, item.title, item.page) }
    assertEquals(tree, PdfProtocol.outlineTree(flat))
    // Una profondità che salta due livelli diventa figlia dell'ultima voce.
    val jumped = PdfProtocol.outlineTree(listOf(Triple(0, "A", 0), Triple(3, "B", 1)))
    assertEquals(listOf(FluidPageOutlineItem("A", 0, listOf(FluidPageOutlineItem("B", 1)))), jumped)
  }
}

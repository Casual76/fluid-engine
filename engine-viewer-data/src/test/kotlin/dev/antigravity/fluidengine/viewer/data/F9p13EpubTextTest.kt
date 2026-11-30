package dev.antigravity.fluidengine.viewer.data

import dev.antigravity.fluidengine.viewer.FluidViewerText
import dev.antigravity.fluidengine.viewer.FluidViewerTextException
import dev.antigravity.fluidengine.viewer.FluidViewerTextFailure
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F9.13, pezzo 6 · Il testo per Aria di un EPUB: i capitoli nell'ordine della spina, senza i tag; un EPUB rotto non cade. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F9p13EpubTextTest {

  private fun epub(chapters: List<Pair<String, String>>): ByteArray = ByteArrayOutputStream().also { out ->
    ZipOutputStream(out).use { z ->
      fun put(name: String, text: String) { z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() }
      put("mimetype", "application/epub+zip")
      put("META-INF/container.xml", """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""")
      val manifest = chapters.indices.joinToString("") { """<item id="c$it" href="c$it.xhtml" media-type="application/xhtml+xml"/>""" }
      val spine = chapters.indices.reversed().joinToString("") { """<itemref idref="c$it"/>""" }
      put("OEBPS/content.opf", """<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Libro</dc:title><dc:identifier id="id">x</dc:identifier></metadata><manifest>$manifest</manifest><spine>$spine</spine></package>""")
      chapters.forEachIndexed { i, (title, body) ->
        put("OEBPS/c$i.xhtml", """<?xml version="1.0" encoding="UTF-8"?><html xmlns="http://www.w3.org/1999/xhtml"><head><title>$title</title><style>p{color:red}</style></head><body><h1>$title</h1><p>$body</p></body></html>""")
      }
    }
  }.toByteArray()

  @Test fun `i capitoli in ordine, senza tag, con le entita'`() {
    val book = epub(listOf("Uno" to "Il primo &amp; vero capitolo.", "Due" to "Il secondo."))
    val text = FluidViewerText.extract(ByteArrayInputStream(book), "application/epub+zip", "epub", 10_000, extractors = listOf(FluidDataText)).text
    // La spina mette il capitolo 1 prima dello 0.
    assertEquals("Due\nIl secondo.\n\nUno\nIl primo & vero capitolo.", text)
    assertTrue(!text.contains("color"))
  }

  @Test fun `un EPUB rotto da' un errore, senza cadere`() {
    try {
      FluidViewerText.extract(ByteArrayInputStream("non e' un libro".toByteArray()), "application/epub+zip", "epub", 100, extractors = listOf(FluidDataText))
      fail()
    } catch (e: FluidViewerTextException) {
      assertEquals(FluidViewerTextFailure.Damaged, e.failure)
    }
  }
}

package dev.antigravity.fluidengine.viewer.office

import dev.antigravity.fluidengine.viewer.FluidViewerText
import dev.antigravity.fluidengine.viewer.FluidViewerTextException
import dev.antigravity.fluidengine.viewer.FluidViewerTextFailure
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * F9.13, pezzo 6 · Il testo per Aria di Word, fogli, presentazioni, OpenDocument e RTF, coi file piccoli costruiti qui:
 * il testo atteso, l'ordine, le tabulazioni delle righe, le note delle diapositive, un DOCX grande col testo piccolo che
 * passa, un file rovinato o protetto che da' un errore senza cadere.
 */
class F9p13OfficeTextTest {

  private fun zip(vararg parts: Pair<String, Any>): ByteArray = ByteArrayOutputStream().also { out ->
    ZipOutputStream(out).use { z ->
      parts.forEach { (name, content) ->
        z.putNextEntry(ZipEntry(name))
        z.write(if (content is ByteArray) content else (content as String).toByteArray(Charsets.UTF_8))
        z.closeEntry()
      }
    }
  }.toByteArray()

  private fun extract(bytes: ByteArray, ext: String, max: Int = 100_000) =
    FluidViewerText.extract(ByteArrayInputStream(bytes), "", ext, max, extractors = listOf(FluidOfficeText))

  private val docxXml = """<?xml version="1.0" encoding="UTF-8"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>
  <w:p><w:r><w:t>Contratto di affitto</w:t></w:r></w:p>
  <w:p><w:r><w:t xml:space="preserve">La disdetta va mandata </w:t></w:r><w:r><w:t>entro il 31 marzo &amp; per iscritto.</w:t></w:r></w:p>
  <w:tbl><w:tr><w:tc><w:p><w:r><w:t>Canone</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>800 €</w:t></w:r></w:p></w:tc></w:tr></w:tbl>
  <w:p><w:r><w:t>Prima</w:t></w:r><w:r><w:tab/><w:t>dopo</w:t></w:r></w:p>
</w:body></w:document>"""

  @Test fun `Word - i paragrafi in ordine, le tabelle e le tabulazioni`() {
    val text = extract(zip("[Content_Types].xml" to "<Types/>", "word/document.xml" to docxXml), "docx").text
    assertTrue(text, text.startsWith("Contratto di affitto\nLa disdetta va mandata entro il 31 marzo & per iscritto."))
    assertTrue(text, text.contains("Canone"))
    assertTrue(text, text.contains("800 €"))
    assertTrue(text, text.contains("Prima\tdopo"))
  }

  @Test fun `un DOCX grande col testo piccolo passa - le immagini non si leggono`() {
    val image = ByteArray(10 * 1024 * 1024) { (it % 251).toByte() }
    val r = extract(zip("word/document.xml" to docxXml, "word/media/image1.png" to image), "docx")
    assertTrue(r.text.contains("Contratto di affitto"))
    assertFalse(r.truncated)
  }

  @Test fun `Fogli - un foglio dopo l'altro, le righe con le tabulazioni`() {
    val workbook = """<workbook xmlns:r="r"><sheets><sheet name="Spese" sheetId="1" r:id="rId1"/><sheet name="Entrate" sheetId="2" r:id="rId2"/></sheets></workbook>"""
    val rels = """<Relationships><Relationship Id="rId1" Type="worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="worksheet" Target="worksheets/sheet2.xml"/></Relationships>"""
    val shared = """<sst><si><t>Mese</t></si><si><t>Importo</t></si><si><r><t>Gen</t></r><r><t>naio</t></r></si></sst>"""
    val sheet1 = """<worksheet><sheetData><row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c></row><row r="2"><c r="A2" t="s"><v>2</v></c><c r="B2"/><c r="C2"><v>12.5</v></c></row></sheetData></worksheet>"""
    val sheet2 = """<worksheet><sheetData><row r="1"><c r="A1" t="inlineStr"><is><t>Stipendio</t></is></c></row></sheetData></worksheet>"""
    val text = extract(zip("xl/workbook.xml" to workbook, "xl/_rels/workbook.xml.rels" to rels, "xl/sharedStrings.xml" to shared,
      "xl/worksheets/sheet1.xml" to sheet1, "xl/worksheets/sheet2.xml" to sheet2), "xlsx").text
    assertEquals("# Spese\nMese\tImporto\nGennaio\t\t12.5\n\n# Entrate\nStipendio", text)
  }

  @Test fun `Presentazioni - una diapositiva dopo l'altra, con le note`() {
    val presentation = """<p:presentation xmlns:p="p" xmlns:r="r"><p:sldIdLst><p:sldId id="256" r:id="rId2"/><p:sldId id="257" r:id="rId3"/></p:sldIdLst></p:presentation>"""
    val rels = """<Relationships><Relationship Id="rId2" Target="slides/slide2.xml"/><Relationship Id="rId3" Target="slides/slide1.xml"/></Relationships>"""
    val slideA = """<p:sld><a:p><a:r><a:t>Titolo primo</a:t></a:r></a:p><a:p><a:r><a:t>Punto uno</a:t></a:r></a:p></p:sld>"""
    val slideB = """<p:sld><a:p><a:r><a:t>Seconda</a:t></a:r></a:p></p:sld>"""
    val slideRels = """<Relationships><Relationship Id="rId1" Target="../notesSlides/notesSlide1.xml"/></Relationships>"""
    val notes = """<p:notes><a:p><a:r><a:t>Ricordati di dirlo</a:t></a:r></a:p><a:p><a:r><a:t>1</a:t></a:r></a:p></p:notes>"""
    val text = extract(zip("ppt/presentation.xml" to presentation, "ppt/_rels/presentation.xml.rels" to rels,
      "ppt/slides/slide2.xml" to slideA, "ppt/slides/slide1.xml" to slideB, "ppt/slides/_rels/slide2.xml.rels" to slideRels,
      "ppt/notesSlides/notesSlide1.xml" to notes), "pptx").text
    assertEquals("# 1\nTitolo primo\nPunto uno\nNote: Ricordati di dirlo\n\n# 2\nSeconda", text)
  }

  @Test fun `OpenDocument - testo, foglio, presentazione`() {
    val odt = """<office:document-content><office:body><office:text><text:h>Titolo</text:h><text:p>Uno<text:tab/>due<text:s/>tre</text:p></office:text></office:body></office:document-content>"""
    assertEquals("Titolo\nUno\tdue tre", extract(zip("content.xml" to odt), "odt").text)
    val ods = """<office:body><table:table table:name="Conti"><table:table-row><table:table-cell><text:p>A</text:p></table:table-cell><table:table-cell><text:p>B</text:p></table:table-cell></table:table-row></table:table></office:body>"""
    assertEquals("# Conti\nA\tB", extract(zip("content.xml" to ods), "ods").text)
    val odp = """<office:body><draw:page><draw:frame><text:p>Diapositiva</text:p></draw:frame><presentation:notes><text:p>Nota</text:p></presentation:notes></draw:page></office:body>"""
    assertEquals("# 1\nDiapositiva\nNote: Nota", extract(zip("content.xml" to odp), "odp").text)
  }

  @Test fun `RTF - il testo senza caratteri, colori e stili`() {
    val rtf = """{\rtf1\ansi{\fonttbl{\f0 Arial;}}{\colortbl;\red0\green0\blue0;}\f0 Perch\'e8 la disdetta\par scade il 31 marzo\tab ok """ + "\\u8212? fine}"
    assertEquals("Perchè la disdetta\nscade il 31 marzo\tok — fine", extract(rtf.toByteArray(Charsets.ISO_8859_1), "rtf").text)
  }

  @Test fun `un file rovinato o protetto da' un errore, senza cadere`() {
    try { extract("non sono uno zip".toByteArray(), "docx"); fail() } catch (e: FluidViewerTextException) { assertEquals(FluidViewerTextFailure.Damaged, e.failure) }
    try { extract(zip("word/altro.xml" to "<x/>"), "docx"); fail() } catch (e: FluidViewerTextException) { assertEquals(FluidViewerTextFailure.Damaged, e.failure) }
    val encrypted = zip("META-INF/manifest.xml" to "<manifest:manifest><manifest:encryption-data/></manifest:manifest>", "content.xml" to "<x/>")
    try { extract(encrypted, "odt"); fail() } catch (e: FluidViewerTextException) { assertEquals(FluidViewerTextFailure.Damaged, e.failure) }
    try { extract("ciao".toByteArray(), "rtf"); fail() } catch (e: FluidViewerTextException) { assertEquals(FluidViewerTextFailure.Damaged, e.failure) }
    // Un documento senza testo.
    try { extract(zip("word/document.xml" to "<w:document><w:body><w:p/></w:body></w:document>"), "docx"); fail() } catch (e: FluidViewerTextException) { assertEquals(FluidViewerTextFailure.NoText, e.failure) }
  }

  @Test fun `il tetto vale anche qui`() {
    val many = "<w:document><w:body>" + (1..2_000).joinToString("") { "<w:p><w:r><w:t>Paragrafo $it</w:t></w:r></w:p>" } + "</w:body></w:document>"
    val r = extract(zip("word/document.xml" to many), "docx", max = 500)
    assertTrue(r.truncated)
    assertTrue(r.text.length <= 500)
  }
}

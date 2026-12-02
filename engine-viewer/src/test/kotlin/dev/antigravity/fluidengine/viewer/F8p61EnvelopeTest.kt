package dev.antigravity.fluidengine.viewer

import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

/**
 * F8.61 · E-45 di Pampa Archive, la regola del risolutore con due famiglie finte (quelle vere stanno nella prova della
 * galleria, `F8p61SvgzTest`): la firma di una compressione è un involucro. Una famiglia che riconosce il file dal nome o
 * dal MIME viene prima; il nome dell'archivio (`.gz`), un gzip senza nome conosciuto e i preset di serie no.
 */
class F8p61EnvelopeTest {
  private class Family(override val id: String, override val types: List<FluidViewerFamilyType>) : FluidViewerFamily {
    override suspend fun open(request: FluidViewerRequest) = FluidViewerOpened(FluidViewerContent.Custom {})
  }

  private val archive = Family("archive", listOf(FluidViewerFamilyType("Compressed", "Archivio compresso",
    setOf("gz", "tgz", "bz2", "xz", "zst"), setOf("application/gzip", "application/x-bzip2", "application/x-xz", "application/zstd"),
    FluidViewerSignature.anyOf(FluidViewerSignature.bytes(0x1f, 0x8b, 8), FluidViewerSignature.bytes(0x42, 0x5a, 0x68),
      FluidViewerSignature.bytes(0xfd, 0x37, 0x7a, 0x58, 0x5a, 0), FluidViewerSignature.bytes(0x28, 0xb5, 0x2f, 0xfd)),
    FluidFileKind.Archive)))
  private val graphics = Family("graphics", listOf(FluidViewerFamilyType("svg", "SVG", setOf("svg", "svgz"),
    setOf("image/svg+xml", "image/svg+xml-compressed"), kind = FluidFileKind.Image, priority = 10, preset = FluidViewerPreset.Image)))
  private val families = listOf(archive, graphics)

  private val gzip = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write("<svg/>".toByteArray()) } }.toByteArray()
  private val bzip2 = byteArrayOf(0x42, 0x5a, 0x68, 0x39, 0x31, 0x41)
  private val xz = byteArrayOf(0xfd.toByte(), 0x37, 0x7a, 0x58, 0x5a, 0)
  private val zstd = byteArrayOf(0x28, 0xb5.toByte(), 0x2f, 0xfd.toByte())

  private fun first(mime: String?, name: String, header: ByteArray?): String =
    FluidViewerResolver.candidates(families, mime, name, header, null).first().let { "${it.family?.id ?: "serie"}:${it.familyType?.id ?: it.type.preset}" }

  @Test fun `a name a family knows beats the compression signature`() {
    assertEquals("graphics:svg", first(null, "disegno.svgz", gzip))
    assertEquals("graphics:svg", first("image/svg+xml-compressed", "disegno", gzip))
    assertEquals("graphics:svg", first("application/gzip", "disegno.svgz", gzip))
    // La stessa regola per le altre compressioni.
    for (header in listOf(bzip2, xz, zstd)) assertEquals("graphics:svg", first(null, "disegno.svgz", header))
    // E l'archivio resta il candidato dopo: se la famiglia non lo apre, lo apre lui.
    assertEquals(listOf("graphics", "archive"), FluidViewerResolver.candidates(families, null, "disegno.svgz", gzip, null).map { it.family?.id })
  }

  @Test fun `an archive name, an unknown name and the built-in presets keep the archive first`() {
    assertEquals("archive:Compressed", first(null, "nota.txt.gz", gzip))
    assertEquals("archive:Compressed", first(null, "disegno.svg.gz", gzip))
    assertEquals("archive:Compressed", first(null, "senza-estensione", gzip))
    assertEquals("archive:Compressed", first("application/gzip", "scaricato", gzip))
    // Un testo compresso col nome .txt: il preset di serie del testo non è una famiglia, l'archivio resta davanti.
    assertEquals("archive:Compressed", first(null, "nota.txt", gzip))
    // Senza la firma (un svgz senza i suoi byte) decide il nome, come sempre.
    assertEquals("graphics:svg", first(null, "disegno.svgz", null))
  }
}

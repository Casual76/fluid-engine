package dev.antigravity.fluidengine.viewer

import android.content.ContextWrapper
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * R38 · E-136 di Pampa Archive (alta, sicurezza) · **Nessuna famiglia scelta solo dai byte, e le famiglie ammesse per
 * visore.** Nel visore protetto della Cartella sicura un `vacanze.jpg` che è uno ZIP apriva gli archivi (la firma vale più
 * dell'estensione) e un `.txt` che è un EPUB la famiglia dei dati, aggirando l'elenco positivo dei tipi dell'app.
 *
 * Con `FluidViewerOptions(familiesFromBytes = false)` la firma conferma un tipo nominato (estensione o MIME) e non lo
 * sceglie; con `FluidViewerOptions(families = …)` una famiglia fuori dall'elenco per quel visore non esiste (apertura,
 * miniature, file dentro i file). I valori di serie lasciano tutto com'era (la prova di chi non cambia niente).
 *
 * Rossa sulla base `cf4862a0` per compilazione: i due campi non c'erano.
 */
class R38E136FamiliesTest {
  private val context = object : ContextWrapper(null) {}

  private class TestFamily(override val id: String, override val types: List<FluidViewerFamilyType>) : FluidViewerFamily {
    val calls = AtomicInteger()
    val inner = mutableListOf<FluidViewerOptions>()
    override suspend fun open(request: FluidViewerRequest): FluidViewerOpened? {
      calls.incrementAndGet()
      inner += request.options
      return FluidViewerOpened(FluidViewerContent.Custom {})
    }
  }

  private val archive = TestFamily("archive", listOf(
    FluidViewerFamilyType("zip", "ZIP", setOf("zip"), setOf("application/zip"), FluidViewerSignature.bytes(0x50, 0x4B, 0x03, 0x04)),
  ))
  private val data = TestFamily("data", listOf(
    FluidViewerFamilyType("epub", "EPUB", setOf("epub"), setOf("application/epub+zip"), FluidViewerSignature.zipEntry("META-INF/container.xml")),
    FluidViewerFamilyType("md", "Markdown", setOf("md"), setOf("text/markdown")),
  ))
  private val families = listOf(archive, data)

  private fun zip(vararg entries: String): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    ZipOutputStream(out).use { z ->
      for (entry in entries) {
        z.putNextEntry(ZipEntry(entry))
        z.write("contenuto sintetico".toByteArray())
        z.closeEntry()
      }
    }
    return out.toByteArray()
  }

  private fun temp(name: String, bytes: ByteArray): File = File(Files.createTempDirectory("r38e136").toFile(), name).apply { writeBytes(bytes) }

  private fun open(file: File, mime: String?, options: FluidViewerOptions, list: List<FluidViewerFamily> = families) = runBlocking {
    fluidOpenWithRegistry(context, FluidViewerSource.of(file, mimeType = mime, deleteOnClose = true), fluidFamiliesFor(options, list),
      options, null, null, null)
  }

  @Test fun `di serie la firma sceglie ancora - vacanze jpg che e' uno ZIP apre gli archivi, come prima`() {
    val opening = open(temp("vacanze.jpg", zip("a.txt")), "image/jpeg", FluidViewerOptions())
    assertEquals("archive", opening.type.family)
    assertEquals(1, archive.calls.get())
  }

  @Test fun `senza la scelta dai byte vacanze jpg che e' uno ZIP non arriva agli archivi`() {
    val opening = open(temp("vacanze.jpg", zip("a.txt")), "image/jpeg", FluidViewerOptions(familiesFromBytes = false))
    assertEquals("nessuna famiglia l'ha aperto", 0, archive.calls.get())
    assertNull("il tipo non è di una famiglia", opening.type.family)
  }

  @Test fun `senza la scelta dai byte un txt che e' un EPUB non apre la famiglia dei dati`() {
    val epub = zip("mimetype", "META-INF/container.xml", "OEBPS/capitolo.xhtml")
    val opening = open(temp("appunti.txt", epub), "text/plain", FluidViewerOptions(familiesFromBytes = false))
    assertEquals(0, data.calls.get())
    assertNull(opening.type.family)
  }

  @Test fun `senza la scelta dai byte un tipo nominato si apre ancora, e la firma lo conferma`() {
    val named = open(temp("pacco.zip", zip("a.txt")), null, FluidViewerOptions(familiesFromBytes = false))
    assertEquals("archive", named.type.family)
    val byMime = open(temp("senza-estensione", zip("a.txt")), "application/zip", FluidViewerOptions(familiesFromBytes = false))
    assertEquals("anche dal MIME", "archive", byMime.type.family)
  }

  @Test fun `il risolutore puro - fromBytes falso toglie i candidati di famiglia riconosciuti solo dalla firma`() {
    val header = zip("META-INF/container.xml")
    val all = FluidViewerResolver.candidates(families, "image/jpeg", "vacanze.jpg", header, setOf("META-INF/container.xml"))
    assertTrue(all.any { it.family?.id == "archive" } && all.any { it.family?.id == "data" })
    val named = FluidViewerResolver.candidates(families, "image/jpeg", "vacanze.jpg", header, setOf("META-INF/container.xml"),
      fromBytes = false)
    assertTrue("restano solo i preset di serie: $named", named.all { it.family == null })
    assertTrue("la foto di serie resta", named.any { it.type.preset == FluidViewerPreset.Image })
  }

  @Test fun `le famiglie ammesse - una famiglia fuori dall'elenco non apre nemmeno un file col suo nome`() {
    val options = FluidViewerOptions(families = setOf("data"))
    val opening = open(temp("pacco.zip", zip("a.txt")), "application/zip", options)
    assertEquals(0, archive.calls.get())
    assertNull(opening.type.family)
    val epub = open(temp("libro.epub", zip("mimetype", "META-INF/container.xml")), "application/epub+zip", options)
    assertEquals("la famiglia ammessa apre il suo tipo", "data", epub.type.family)
  }

  @Test fun `le famiglie ammesse vuote - solo i preset di serie`() {
    assertEquals(emptyList<FluidViewerFamily>(), fluidFamiliesFor(FluidViewerOptions(families = emptySet()), families))
    assertEquals(families, fluidFamiliesFor(FluidViewerOptions(), families))
  }

  @Test fun `le opzioni arrivano alla famiglia - i file dentro i file le riusano col registro`() {
    val options = FluidViewerOptions(families = setOf("archive"), familiesFromBytes = false, innerFiles = false)
    open(temp("pacco.zip", zip("a.txt")), null, options)
    assertEquals(options, archive.inner.single())
    // Il registro dei file dentro i file (`FluidViewerRegistry.open`) filtra con le stesse opzioni.
    assertEquals(listOf("archive"), fluidFamiliesFor(options, families).map { it.id })
  }

  // Le miniature con le opzioni del visore (la famiglia esclusa non riceve `thumbnail()`): `R38E136ThumbnailsTest`.
}

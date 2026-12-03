package dev.antigravity.fluidengine.files

import android.net.Uri
import dev.antigravity.fluidengine.viewer.FluidThumbnailData
import dev.antigravity.fluidengine.viewer.FluidThumbnailSource
import dev.antigravity.fluidengine.viewer.FluidViewerOptions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * F8.89 (E-60, E-61 di Pampa Archive) · Gli agganci di una sorgente di file: la revisione che arriva al visore e alle
 * miniature (e resta nei recenti), le miniature già fatte della sorgente e le opzioni del visore per un suo file. Di serie
 * niente: una sorgente di oggi resta com'è.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p89SourceHooksTest {
  private val context get() = RuntimeEnvironment.getApplication()

  /** Una sorgente di oggi: solo la lista. */
  private class Plain : FluidFileSource {
    override val id = "telefono"
    override val title = "Su questo telefono"
    override suspend fun list(query: FluidFileQuery) = FluidFilePage(emptyList())
  }

  /** Il NAS di Pampa Archive, come lo scriverebbe l'app. */
  private class Nas : FluidFileSource {
    override val id = "nas"
    override val title = "NAS"
    val asked = mutableListOf<String>()
    override suspend fun list(query: FluidFileQuery) = FluidFilePage(emptyList())
    override val thumbnails = FluidThumbnailSource { _, file, _ ->
      asked += file.name
      FluidThumbnailData(byteArrayOf(1), fillsFrame = true)
    }
    override fun viewerOptions(item: FluidFileItem): FluidViewerOptions? =
      if (item.name.endsWith(".docx")) FluidViewerOptions(sourceMaxCopyBytes = 200_000_000L, copyBeforeOpen = true) else null
  }

  private val doc = FluidFileItem("share/Contratto.docx", "Contratto.docx", mimeType = null, sizeBytes = 84_000_000L,
    modifiedAtMillis = 1_700_000_000_000L, uri = Uri.parse("content://archivio/nas/Contratto.docx"), revision = "etag-42")

  @Test fun `la revisione dell'elemento arriva al file del visore`() {
    val file = doc.viewerFile()!!
    assertEquals("etag-42", file.revision)
    assertEquals(84_000_000L, file.sizeBytes)
    // Senza revisione, come prima.
    assertNull(doc.copy(revision = null).viewerFile()!!.revision)
  }

  @Test fun `una sorgente di oggi non da' miniature ne' opzioni`() {
    val plain = Plain()
    assertNull(plain.thumbnails)
    assertNull(plain.viewerOptions(doc))
  }

  @Test fun `la sorgente del NAS da' le sue miniature e le opzioni per file`() {
    val nas = Nas()
    val thumbnail = runBlocking { nas.thumbnails.thumbnail(context, doc.viewerFile()!!, 224) }!!
    assertEquals(true, thumbnail.fillsFrame)
    assertEquals(listOf("Contratto.docx"), nas.asked)
    val options = nas.viewerOptions(doc)!!
    assertTrue(options.copyBeforeOpen)
    assertEquals(200_000_000L, options.sourceMaxCopyBytes)
    assertNull(nas.viewerOptions(doc.copy(name = "Video.mp4")))
  }

  @Test fun `i recenti tengono la revisione, e leggono quelli scritti prima`() {
    val file = File(context.cacheDir, "recenti-f8p89-${System.nanoTime()}.tsv")
    val recents = FluidFileRecents(file)
    recents.record("nas", doc)
    recents.awaitWrites()
    val again = FluidFileRecents(file).entries.single().item
    assertEquals("etag-42", again.revision)
    assertSame(null, FluidFileRecents(file).entries.single().item.copy(revision = null).revision)
    // Una riga di un engine di prima (otto colonne): si legge, senza revisione.
    val old = File(context.cacheDir, "recenti-f8p89-vecchi-${System.nanoTime()}.tsv")
    old.writeText("nas\tid\tNota.txt\ttext/plain\t12\t34\tcontent://archivio/nas/Nota.txt\t56\n")
    val item = FluidFileRecents(old).entries.single().item
    assertEquals("Nota.txt", item.name)
    assertNull(item.revision)
  }
}

package dev.antigravity.fluidengine.sharein

import android.net.Uri
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.net.URLDecoder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p154ShareInReviewTest {
  @get:Rule val temp = TemporaryFolder()
  private val payload = byteArrayOf(1, 2, 3)
  private val uri = Uri.parse("content://sender/document")
  private class ProcessDeath : Error()

  // La verifica non è ancora nell'indice, ma l'uscita è già chiusa e i byte sono sul disco.
  private suspend fun interrupt(folder: File, name: String?, mimeType: String?): File {
    val file = FluidIncomingFile(uri, mimeType, name, payload.size.toLong())
    val io = FluidCopyIo({ FluidIncomingStream(payload.inputStream(), null) { throw ProcessDeath() } }, { Long.MAX_VALUE })
    val error = runCatching { fluidCopyIncoming(io, listOf(file), FluidShareInPolicy(), folder, {}) }.exceptionOrNull()
    assertTrue(error is ProcessDeath)
    val entry = fluidReadIndex(folder).entries.single()
    assertEquals(FluidIndexState.Writing, entry.state)
    return File(folder, entry.part!!)
  }

  private fun metadata(copy: FluidShareInReviewCopy, getter: String): String? =
    FluidShareInReviewCopy::class.java.getMethod(getter).invoke(copy) as String?

  @Test fun writingKeepsTheOriginalNameAndMimeTypeThroughCleanup() = runBlocking {
    val folder = temp.newFolder()
    val piece = interrupt(folder, " Rendiconto 東京.pdf \r\n", " application/pdf ")
    val other = File(folder, "other.pdf").apply { writeBytes(payload) }
    val complete = FluidIndexEntry(1, "content://sender/other", other.name, other.length())
    fluidWriteIndex(folder, fluidReadIndex(folder).entries + complete, ::FileOutputStream)
    assertTrue(FluidShareInFiles.dropNow(folder))
    assertFalse(other.exists())
    val copy = FluidShareInFiles.copiesToReview(folder).single()
    assertEquals(piece, copy.file)
    assertArrayEquals(payload, copy.file.readBytes())
    assertEquals(payload.size.toLong(), copy.expectedBytes)
    assertEquals(0, copy.position)
    assertEquals("Rendiconto 東京.pdf", metadata(copy, "getDisplayName"))
    assertEquals("application/pdf", metadata(copy, "getMimeType"))
  }

  @Test fun unsafeMetadataCannotInjectAnIndexRowOrEscapeTheFolder() = runBlocking {
    val folder = temp.newFolder()
    val piece = interrupt(folder, "../archivio\\fattura..\r\n\t|+100%.pdf", "application/pdf; x=\r\n\t|../")
    val lines = File(folder, FluidShareInIndexName).readLines()
    assertEquals(2, lines.size)
    val columns = lines.last().split('\t')
    assertEquals("fattura.____+100%.pdf", columns.getOrNull(7)?.let { URLDecoder.decode(it, "UTF-8") })
    assertEquals("application/pdf", columns.getOrNull(8)?.let { URLDecoder.decode(it, "UTF-8") })
    assertTrue(fluidReadIndex(folder).readable)
    val copy = FluidShareInFiles.copiesToReview(folder).single()
    assertEquals(piece, copy.file)
    val name = metadata(copy, "getDisplayName")!!
    assertEquals("fattura.____+100%.pdf", name)
    assertEquals(folder.canonicalFile, File(folder, name).canonicalFile.parentFile)
    assertEquals("application/pdf", metadata(copy, "getMimeType"))
  }

  @Test fun missingOrUnusableMetadataRemainsOptional() = runBlocking {
    val inputs = listOf(
      Triple(null, null, null to null),
      Triple(" ", "", null to null),
      Triple("\r\n\t", "\r\n\t", null to null),
      Triple("../..", "application/../pdf", null to null),
      Triple("", "image\\png", null to null),
      Triple("foto.jpg", "image/jpeg\r\nX-Header: 1", "foto.jpg" to null),
      Triple(null, "image/jpeg", null to "image/jpeg"),
    )
    inputs.forEach { (name, mimeType, expected) ->
      val folder = temp.newFolder()
      interrupt(folder, name, mimeType)
      val copy = FluidShareInFiles.copiesToReview(folder).single()
      assertEquals(expected, metadata(copy, "getDisplayName") to metadata(copy, "getMimeType"))
    }
  }

  @Test fun readsLiteralVersionTwoWritingWithoutMetadata() = runBlocking {
    val folder = temp.newFolder()
    val piece = File(folder, "${FluidShareInPartPrefix}legacy").apply { writeBytes(payload) }
    File(folder, FluidShareInIndexName).writeText(
      "fluid-share-in-index 2\n0\tcontent%3A%2F%2Fsender%2Fdocument\t\t3\t${piece.name}\tw\t\n",
    )
    assertTrue(fluidReadIndex(folder).readable)
    val copy = FluidShareInFiles.copiesToReview(folder).single()
    assertEquals(piece, copy.file)
    assertEquals(0, copy.position)
    assertEquals(3L, copy.expectedBytes)
    assertNull(metadata(copy, "getDisplayName"))
    assertNull(metadata(copy, "getMimeType"))
  }

  @Test fun oldJvmConstructorStillWorksWithAbsentMetadata() {
    val copy = FluidShareInReviewCopy::class.java.getConstructor(
      File::class.java, Long::class.javaPrimitiveType, Long::class.javaObjectType, Int::class.javaObjectType,
    ).newInstance(temp.newFile(), 0L, null, null)
    assertEquals(0L, copy.bytes)
    assertNull(metadata(copy, "getDisplayName"))
    assertNull(metadata(copy, "getMimeType"))
  }

  @Test fun expiryRetainsPendingVerifiedPieceAndCopyResumesWithoutTheSender() = runBlocking {
    val root = temp.newFolder()
    val folder = FluidShareInFiles.newSession(root)
    val piece = File(folder, "${FluidShareInPartPrefix}pending").apply { writeBytes(payload) }
    val target = File(folder, "contratto.pdf")
    val entry = FluidIndexEntry(0, uri.toString(), target.name, piece.length(), piece.name, sha256 = fluidSha256(piece))
    fluidWriteIndex(folder, listOf(entry), ::FileOutputStream)
    assertFalse(target.exists())
    assertTrue(FluidShareInFiles.completeCopies(folder).isEmpty())
    // E-102: a sessione inattiva il pezzo Verified pendente (senza file finale) è esposto in copiesToReview.
    val beforeClean = FluidShareInFiles.copiesToReview(folder).single()
    assertEquals(piece, beforeClean.file)
    assertEquals("contratto.pdf", beforeClean.displayName)

    FluidShareInFiles.clean(root, olderThanMillis = 0, now = Long.MAX_VALUE)
    assertTrue("La scadenza conserva l'unico pezzo verificato", piece.isFile)
    assertArrayEquals(payload, piece.readBytes())
    assertEquals(FluidIndexState.Verified, fluidReadIndex(folder).entries.single().state)
    assertFalse(target.exists())
    assertEquals(piece, FluidShareInFiles.copiesToReview(folder).single().file)

    val io = FluidCopyIo({ error("Il mittente non deve essere riaperto") }, { Long.MAX_VALUE })
    val file = FluidIncomingFile(uri, "application/pdf", target.name, payload.size.toLong())
    val resumed = fluidCopyIncoming(io, listOf(file), FluidShareInPolicy(), folder, {}).single()
    assertTrue(resumed.ok)
    assertEquals(target, resumed.file)
    assertArrayEquals(payload, target.readBytes())
    assertFalse(piece.exists())
    assertEquals(listOf(target), FluidShareInFiles.completeCopies(folder))
    assertTrue(FluidShareInFiles.dropNow(folder))
    assertFalse(folder.exists())
  }
}

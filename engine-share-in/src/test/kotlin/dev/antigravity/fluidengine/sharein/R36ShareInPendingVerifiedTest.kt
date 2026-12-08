package dev.antigravity.fluidengine.sharein

import android.net.Uri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R36ShareInPendingVerifiedTest {
  @get:Rule val temp = TemporaryFolder()
  private val payload = byteArrayOf(10, 20, 30, 40)
  private val uri = Uri.parse("content://sender/contratto")

  @Test
  fun e102_pendingVerifiedPieceOfInactiveSessionIsExposedAndCanBeDiscarded() = runBlocking {
    val root = temp.newFolder()
    val folder = FluidShareInFiles.newSession(root)
    val piece = File(folder, "${FluidShareInPartPrefix}pending1").apply { writeBytes(payload) }
    val target = File(folder, "contratto.pdf")
    val entry = FluidIndexEntry(
      position = 0,
      uri = uri.toString(),
      name = target.name,
      bytes = piece.length(),
      part = piece.name,
      state = FluidIndexState.Verified,
      sha256 = fluidSha256(piece),
      displayName = null,
      mimeType = "application/pdf",
    )
    fluidWriteIndex(folder, listOf(entry), ::FileOutputStream)

    // Anche dopo scadenza/dropNow, il pezzo Verified senza file finale resta trattenuto ma esposto in copiesToReview.
    FluidShareInFiles.clean(root, olderThanMillis = 0, now = Long.MAX_VALUE)
    assertTrue(piece.isFile)
    assertFalse(target.exists())

    val review = FluidShareInFiles.copiesToReview(folder)
    assertEquals("E-102: il pezzo Verified pendente deve comparire in copiesToReview", 1, review.size)
    val copy = review.single()
    assertEquals(piece, copy.file)
    assertEquals("E-102: displayName deve fare fallback su entry.name", "contratto.pdf", copy.displayName)
    assertEquals("application/pdf", copy.mimeType)
    assertEquals(payload.size.toLong(), copy.bytes)
    assertEquals(payload.size.toLong(), copy.expectedBytes)
    assertEquals(0, copy.position)

    // Deve essere scartabile pulitamente e permettere la pulizia della cartella orfana.
    assertTrue("E-102: discardCopyToReview deve scartare il pezzo Verified pendente", FluidShareInFiles.discardCopyToReview(folder, piece))
    assertFalse(piece.exists())
    assertTrue(FluidShareInFiles.copiesToReview(folder).isEmpty())
    assertTrue(FluidShareInFiles.dropNow(folder))
    assertFalse("senza pezzi rimasti la cartella orfana viene rimossa", folder.exists())
  }

  @Test
  fun e102_pendingVerifiedPrefersExplicitDisplayNameOverEntryName() = runBlocking {
    val folder = temp.newFolder()
    val piece = File(folder, "${FluidShareInPartPrefix}pending2").apply { writeBytes(payload) }
    val entry = FluidIndexEntry(
      position = 0,
      uri = uri.toString(),
      name = "contratto (2).pdf",
      bytes = piece.length(),
      part = piece.name,
      state = FluidIndexState.Verified,
      sha256 = fluidSha256(piece),
      displayName = "contratto originale.pdf",
      mimeType = "application/pdf",
    )
    fluidWriteIndex(folder, listOf(entry), ::FileOutputStream)

    val copy = FluidShareInFiles.copiesToReview(folder).single()
    assertEquals("contratto originale.pdf", copy.displayName)
  }

  @Test
  fun e102_activeSessionHidesPendingVerifiedAndPreservesE99Recovery() = runBlocking {
    val root = temp.newFolder()
    val folder = FluidShareInFiles.newSession(root)
    val piece = File(folder, "${FluidShareInPartPrefix}pending3").apply { writeBytes(payload) }
    val target = File(folder, "contratto.pdf")
    val entry = FluidIndexEntry(
      position = 0,
      uri = uri.toString(),
      name = target.name,
      bytes = piece.length(),
      part = piece.name,
      state = FluidIndexState.Verified,
      sha256 = fluidSha256(piece),
    )
    fluidWriteIndex(folder, listOf(entry), ::FileOutputStream)

    // Finché la sessione è attiva (activeCopies > 0), il pezzo Verified non va esposto né scartato.
    val entered = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val active = async(Dispatchers.IO) {
      fluidWhileCopying(folder) {
        entered.complete(Unit)
        release.await()
      }
    }
    entered.await()
    assertTrue("sessione attiva: Verified pendente nascosto da copiesToReview", FluidShareInFiles.copiesToReview(folder).isEmpty())
    assertFalse("sessione attiva: Verified pendente protetto da discardCopyToReview", FluidShareInFiles.discardCopyToReview(folder, piece))
    release.complete(Unit)
    active.await()

    // A sessione inattiva è visibile in copiesToReview, ma se la copia riparte il recupero E-99 resta intatto.
    assertEquals(1, FluidShareInFiles.copiesToReview(folder).size)
    val io = FluidCopyIo({ error("Il mittente non deve essere riaperto") }, { Long.MAX_VALUE })
    val file = FluidIncomingFile(uri, "application/pdf", target.name, payload.size.toLong())
    val resumed = fluidCopyIncoming(io, listOf(file), FluidShareInPolicy(), folder, {}).single()
    assertTrue(resumed.ok)
    assertEquals(target, resumed.file)
    assertArrayEquals(payload, target.readBytes())
    assertFalse(piece.exists())
    assertTrue(FluidShareInFiles.copiesToReview(folder).isEmpty())
  }

  @Test
  fun e102_verifiedPieceWithExistingFinalFileIsExcludedFromReviewAndDiscard() = runBlocking {
    val folder = temp.newFolder()
    val piece = File(folder, "${FluidShareInPartPrefix}done").apply { writeBytes(payload) }
    val target = File(folder, "contratto.pdf").apply { writeBytes(payload) }
    val entry = FluidIndexEntry(
      position = 0,
      uri = uri.toString(),
      name = target.name,
      bytes = piece.length(),
      part = piece.name,
      state = FluidIndexState.Verified,
      sha256 = fluidSha256(piece),
    )
    fluidWriteIndex(folder, listOf(entry), ::FileOutputStream)

    assertTrue(FluidShareInFiles.copiesToReview(folder).isEmpty())
    assertFalse(FluidShareInFiles.discardCopyToReview(folder, piece))
  }
}

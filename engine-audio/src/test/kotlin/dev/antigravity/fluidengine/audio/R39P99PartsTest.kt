package dev.antigravity.fluidengine.audio

import android.media.MediaFormat
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaExtractor
import org.robolectric.shadows.util.DataSource

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R39P99PartsTest {
  @get:Rule val folder = TemporaryFolder()

  // Il codec di Robolectric restituisce in uscita i byte forniti. Le durate dipendono
  // dai campioni effettivi anche quando l'estrattore non annuncia la durata.
  private fun source(millis: Int, rate: Int = 16_000, channels: Int = 1): File {
    val file = folder.newFile()
    val pcm = ByteArray((millis.toLong() * rate / 1_000 * channels * 2).toInt()) { it.toByte() }
    ShadowMediaExtractor.addTrack(DataSource.toDataSource(file.path),
      MediaFormat.createAudioFormat("audio/mp4a-latm", rate, channels), pcm)
    return file
  }

  @Test fun intervalliContiguiSottoTrentacinqueSecondiEImprontaDelFileChiuso() = runBlocking {
    val parts = mutableListOf<FluidTranscriptionPart>()
    val directory = folder.newFolder()
    FluidTranscriptionAudio.prepare(source(60_001), directory) { part ->
      assertTrue(part.file.isFile && part.file.length() > 0)
      assertEquals(part.bytes, part.file.length())
      val hash = MessageDigest.getInstance("SHA-256").digest(part.file.readBytes()).joinToString("") { "%02x".format(it) }
      assertEquals(hash, part.sha256)
      assertTrue(part.endMillis - part.startMillis in 1..35_000)
      parts += part
    }
    assertEquals(listOf(0L, 30_000L, 60_000L), parts.map { it.startMillis })
    assertEquals(listOf(30_000L, 60_000L, 60_001L), parts.map { it.endMillis })
    assertEquals(parts.map { it.file }.toSet(), directory.listFiles()!!.toSet())
  }

  @Test fun stereoQuarantottomilaEFinaleEsattoNonAggiungonoUnPezzoVuoto() = runBlocking {
    val parts = mutableListOf<FluidTranscriptionPart>()
    FluidTranscriptionAudio.prepare(source(30_000, 48_000, 2), folder.newFolder()) { parts += it }
    assertEquals(30_000L, parts.single().endMillis)
  }

  @Test fun unMinutoPerP36RestaUnPezzoSolo() = runBlocking {
    val parts = mutableListOf<FluidTranscriptionPart>()
    FluidTranscriptionAudio.prepareLong(source(61_000), folder.newFolder()) { parts += it }
    assertEquals(61_000L, parts.single().endMillis)
  }

  @Test fun taglioDopoDieciMinutiESenzaPerdereLaCoda() = runBlocking {
    val parts = mutableListOf<FluidTranscriptionPart>()
    FluidTranscriptionAudio.prepareLong(source(600_001, 8_000), folder.newFolder()) { parts += it }
    assertEquals(listOf(0L, 600_000L), parts.map { it.startMillis })
    assertEquals(listOf(600_000L, 600_001L), parts.map { it.endMillis })
  }

  @Test fun vuotoRifiutatoSenzaTemporanei() = runBlocking {
    val directory = folder.newFolder()
    val error = runCatching { FluidTranscriptionAudio.prepare(source(0), directory) { fail() } }.exceptionOrNull()
    assertTrue("$error", error is IOException)
    assertTrue(directory.listFiles()!!.isEmpty())
  }

  @Test fun cancellazioneDopoIlPrimoPezzoNonApreIlSecondo() = runBlocking {
    val directory = folder.newFolder()
    val delivered = mutableListOf<File>()
    val job = launch {
      FluidTranscriptionAudio.prepare(source(31_000), directory) {
        delivered += it.file
        cancel()
      }
    }
    job.join()
    assertTrue(job.isCancelled)
    assertEquals(1, delivered.size)
    assertEquals(delivered, directory.listFiles()!!.toList())
  }

  @Test fun rifiutoDelDestinatarioRimuoveIlPezzo() = runBlocking {
    val directory = folder.newFolder()
    val error = runCatching {
      FluidTranscriptionAudio.prepare(source(200), directory) { throw CancellationException() }
    }.exceptionOrNull()
    assertTrue(error is CancellationException)
    assertTrue(directory.listFiles()!!.isEmpty())
  }

  @Test @Config(shadows = [LostEndCodec::class])
  fun laFineDelDecodificatoreMancanteEliminaIlTemporaneo() = runBlocking {
    val directory = folder.newFolder()
    val error = runCatching { FluidTranscriptionAudio.prepare(source(1000), directory) { fail() } }.exceptionOrNull()
    assertTrue("$error", error is IOException)
    assertTrue(directory.listFiles()!!.isEmpty())
  }
}

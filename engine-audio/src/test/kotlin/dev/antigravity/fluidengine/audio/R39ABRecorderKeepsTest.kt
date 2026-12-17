package dev.antigravity.fluidengine.audio

import android.media.MediaCodec
import android.media.MediaFormat
import java.io.File
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowMediaCodec
import org.robolectric.shadows.ShadowMediaExtractor
import org.robolectric.shadows.util.DataSource

/** Dopo [dead] il codificatore lancia a ogni richiesta, come un `CodecException`. */
@Implements(MediaCodec::class)
class DyingCodec : ShadowMediaCodec() {
  @Implementation
  override fun native_dequeueInputBuffer(timeoutUs: Long): Int {
    if (dead) throw IllegalStateException("codificatore fermo")
    return super.native_dequeueInputBuffer(timeoutUs)
  }

  companion object {
    @Volatile var dead = false
  }
}

/**
 * R39-AB · 1. `stop()` non butta mai l'audio registrato: il file del registratore è l'unica copia. Cancella solo
 * l'annullamento voluto (`discard()`); dopo una cattura fallita restano le regole del 26 novembre (`reset()` e `start()`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [CountingMediaMuxerShadow::class])
class R39ABRecorderKeepsTest {
  @get:Rule val folder = TemporaryFolder()

  /** Blocchi pieni ogni 5 ms. [hold] ferma il microfono senza spegnerlo. */
  private class Mic : FluidPcmSource {
    override var onInterrupted: (() -> Unit)? = null
    override fun start(sampleRate: Int) = true
    override fun read(frame: ShortArray): Int {
      Thread.sleep(5)
      frame.fill(1000)
      return frame.size
    }
    override fun stop() = Unit
  }

  private val target get() = File(folder.root, "lezione.m4a")

  @Before @After fun reset() {
    DyingCodec.dead = false
    CountingMediaMuxerShadow.failStop = false
  }

  private fun recorder(format: FluidRecordingFormat = FluidRecordingFormat.Aac) =
    FluidAudioRecorder(Mic(), FluidRecorderConfig(format = format))

  private suspend fun FluidAudioRecorder.untilFrames(count: Int) = waitFor { envelope.size >= count }

  private suspend fun waitFor(condition: () -> Boolean) {
    val end = System.currentTimeMillis() + 10_000L
    while (!condition()) {
      check(System.currentTimeMillis() < end) { "non e' successo in tempo" }
      delay(5)
    }
  }

  @Test @Config(shadows = [LostEndCodec::class, CountingMediaMuxerShadow::class])
  fun senzaConfermaDiFineLaRegistrazioneRestaEDiceDiNonEssereIntera() = runBlocking {
    val recorder = recorder()
    assertTrue(recorder.start(target))
    recorder.untilFrames(50)
    val recording = recorder.stop()
    assertNotNull("${recorder.status.value}", recording)
    assertTrue("il file resta", target.isFile && target.length() > 0)
    assertFalse("l'esito lo dice", recording!!.complete)
    assertTrue("durata ${recording.durationMillis}", recording.durationMillis >= 900L)
    assertEquals(FluidRecorderStatus.Finished(recording), recorder.status.value)
    recorder.reset()
    assertTrue("anche dopo", target.isFile)
  }

  @Test @Config(shadows = [DyingCodec::class, CountingMediaMuxerShadow::class])
  fun codificatoreMortoMentreRegistraStopConsegnaQuelCheCe() = runBlocking {
    val recorder = recorder()
    assertTrue(recorder.start(target))
    recorder.untilFrames(50)
    DyingCodec.dead = true
    waitFor { recorder.status.value is FluidRecorderStatus.Failed }
    val recording = recorder.stop()
    assertNotNull("${recorder.status.value}", recording)
    assertFalse(recording!!.complete)
    assertTrue(target.isFile && target.length() > 0)
    assertTrue("durata ${recording.durationMillis}", recording.durationMillis >= 900L)
    Unit
  }

  @Test @Config(shadows = [DyingCodec::class, CountingMediaMuxerShadow::class])
  fun codificatoreMortoAlloStop() = runBlocking {
    val recorder = recorder()
    assertTrue(recorder.start(target))
    recorder.untilFrames(50)
    recorder.pause()
    DyingCodec.dead = true
    val recording = recorder.stop()
    assertNotNull("${recorder.status.value}", recording)
    assertFalse(recording!!.complete)
    assertTrue(target.isFile && target.length() > 0)
  }

  @Test fun indiceFinaleNonScrittoIlFileRestaELEsitoDiceCheNonSiApre() = runBlocking {
    val recorder = recorder()
    assertTrue(recorder.start(target))
    recorder.untilFrames(50)
    CountingMediaMuxerShadow.failStop = true
    assertNull("non si apre: nessuna registrazione da consegnare", recorder.stop())
    assertTrue("${recorder.status.value}", recorder.status.value is FluidRecorderStatus.Failed)
    assertTrue("i dati restano sul disco", target.isFile && target.length() > 0)
    recorder.reset()
    CountingMediaMuxerShadow.failStop = false
    assertTrue(recorder.start(File(folder.root, "altra.m4a")))
    assertTrue("una registrazione nuova non la tocca", target.isFile && target.length() > 0)
    recorder.discard()
    assertTrue(target.isFile)
  }

  /** Android 11 e dopo: a disco pieno `MediaMuxer.stop()` lancia, ma l'indice è scritto nello spazio riservato. */
  @Test fun indiceScrittoMaChiusuraConErroreSiConsegna() = runBlocking {
    val recorder = recorder()
    assertTrue(recorder.start(target))
    recorder.untilFrames(50)
    val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 48_000, 1).apply {
      setLong(MediaFormat.KEY_DURATION, 900_000L)
    }
    ShadowMediaExtractor.addTrack(DataSource.toDataSource(target.path), format, ByteArray(16))
    CountingMediaMuxerShadow.failStop = true
    val recording = recorder.stop()
    assertNotNull("${recorder.status.value}", recording)
    assertFalse(recording!!.complete)
    assertEquals(900L, recording.durationMillis)
    assertEquals("l'onda dura quanto il file", 900L, recording.envelope.durationMillis)
  }

  @Test fun ilDiscoQuasiPienoFermaLAacFinoACheSiPuoChiudere() = runBlocking {
    val recorder = recorder()
    var free = 50_000_000L
    recorder.freeSpace = { free }
    assertTrue(recorder.start(target))
    recorder.untilFrames(60)
    free = 1_000_000L
    waitFor { recorder.status.value is FluidRecorderStatus.Failed }
    val failure = recorder.status.value as FluidRecorderStatus.Failed
    assertTrue(failure.cause is IOException)
    assertFalse("niente percorsi", failure.cause!!.message.orEmpty().contains("lezione"))
    val recording = recorder.stop()
    assertNotNull(recording)
    assertFalse("si è fermata da sola", recording!!.complete)
    assertTrue(target.isFile && target.length() > 0)
    assertFalse("con così poco posto non si comincia", recorder.start(File(folder.root, "nuova.m4a")))
    assertTrue(recorder.status.value is FluidRecorderStatus.Failed)
    assertFalse(File(folder.root, "nuova.m4a").exists())
  }

  @Test fun unDiscoCheNonDiceQuantoPostoHaNonFermaNiente() = runBlocking {
    val recorder = recorder()
    recorder.freeSpace = { 0L }
    assertTrue(recorder.start(target))
    recorder.untilFrames(120)
    val recording = recorder.stop()
    assertNotNull(recording)
    assertTrue(recording!!.complete)
  }

  @Test fun ilWavCheNonSiChiudeRestaConLUltimoSecondoScritto() {
    val file = File(folder.root, "lezione.wav")
    val writer = FluidWavWriter(file, 8_000)
    writer.write(ShortArray(12_000) { 500 }, 12_000)
    writer.write(ShortArray(2_000) { 500 }, 2_000)
    // Il descrittore chiuso fa fallire la riscrittura finale, come un errore di I/O.
    val out = FluidWavWriter::class.java.getDeclaredField("out").apply { isAccessible = true }.get(writer)
    (out as java.io.RandomAccessFile).close()
    val closed = writer.closeKeeping { }
    assertFalse(closed.complete)
    assertEquals("quel che dice l'intestazione sul disco", 12_000L, closed.samples)
    assertTrue(file.isFile)
    assertEquals(1_500L, file.inputStream().use { FluidAudioEnvelopes.fromWav(it) }.durationMillis)
  }

  @Test fun soloLAnnullamentoVolutoCancella() = runBlocking {
    val recorder = recorder()
    assertTrue(recorder.start(target))
    recorder.untilFrames(20)
    recorder.discard()
    assertFalse(target.exists())
  }

  @Test fun unaRegistrazioneNormaleEIntera() = runBlocking {
    for (format in FluidRecordingFormat.entries) {
      val recorder = recorder(format)
      val file = File(folder.root, "ok.${format.extension}")
      assertTrue(recorder.start(file))
      recorder.untilFrames(20)
      val recording = recorder.stop()!!
      assertTrue("$format", recording.complete)
    }
  }

  @Test fun leFirmeDiPrimaRestano() {
    val type = FluidRecording::class.java
    val old = arrayOf(
      File::class.java, Long::class.javaPrimitiveType,
      dev.antigravity.fluidengine.foundation.audio.FluidAudioEnvelope::class.java,
      FluidRecordingFormat::class.java, Boolean::class.javaPrimitiveType,
    )
    assertNotNull(type.getConstructor(*old))
    assertNotNull(type.getMethod("copy", *old))
    val recording = FluidRecording(
      target, 20L, dev.antigravity.fluidengine.foundation.audio.FluidAudioEnvelope.of(FloatArray(1), 20), FluidRecordingFormat.Aac, complete = false,
    )
    val copy = type.getMethod("copy", *old).invoke(recording, target, 40L, recording.envelope, recording.format, false) as FluidRecording
    assertFalse("la copia di prima non inventa un file intero", copy.complete)
  }
}

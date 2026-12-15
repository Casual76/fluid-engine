package dev.antigravity.fluidengine.audio

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.io.FileDescriptor
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

/** Un M4A chiuso e rinominato. Intervallo `[startMillis, endMillis)` nella registrazione originale. */
class FluidTranscriptionPart internal constructor(
  val file: File,
  val startMillis: Long,
  val endMillis: Long,
  val bytes: Long,
  /** SHA-256 integrale del pezzo in esadecimale minuscolo. */
  val sha256: String,
) {
  override fun toString() = "FluidTranscriptionPart(bytes=$bytes)"
}

/**
 * Prepara AAC-LC mono a 16 kHz, 48 kbit/s dalla prima traccia audio del file.
 * Lavora su Dispatchers.IO in flusso, senza sovrapposizioni. Usare una cartella privata per lavoro.
 * Il destinatario riceve un file alla volta su IO e ne assume la gestione al ritorno.
 * Annullare la coroutine per interrompere. L'errore o l'annullamento elimina il pezzo non consegnato.
 * Un flusso vuoto o senza conferma di fine è un errore.
 */
object FluidTranscriptionAudio {
  /** Pezzi brevi da 30 s, sotto il limite di 35 s. La dettatura P-39 richiede invece WAV. */
  suspend fun prepare(source: File, directory: File, onPart: (FluidTranscriptionPart) -> Unit) =
    prepareFile(source, directory, 30, onPart)

  /** Trascrizione lunga P-36. Tagli ogni dieci minuti, salvo l'ultimo pezzo. */
  suspend fun prepareLong(source: File, directory: File, onPart: (FluidTranscriptionPart) -> Unit) =
    prepareFile(source, directory, 600, onPart)

  /** Come [prepareLong] sul descrittore dell'originale già verificato da PampAI. Lo chiude il chiamante. */
  suspend fun prepareLong(source: FileDescriptor, directory: File, onPart: (FluidTranscriptionPart) -> Unit) =
    decode(directory, 600, onPart) { setDataSource(source) }

  private suspend fun prepareFile(source: File, directory: File, seconds: Int, onPart: (FluidTranscriptionPart) -> Unit) =
    decode(directory, seconds, onPart) {
      if (source.length() > 4_294_967_296L) throw IOException("audio_too_large")
      setDataSource(source.path)
    }

  private suspend fun decode(
    directory: File, seconds: Int, onPart: (FluidTranscriptionPart) -> Unit, open: MediaExtractor.() -> Unit,
  ) = withContext(Dispatchers.IO) {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    val parts = Parts(directory, seconds, coroutineContext.job, onPart)
    try {
      extractor.open()
      val track = (0 until extractor.trackCount).firstOrNull {
        extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
      } ?: throw IOException("traccia audio mancante")
      extractor.selectTrack(track)
      val format = extractor.getTrackFormat(track)
      val decoder = MediaCodec.createDecoderByType(checkNotNull(format.getString(MediaFormat.KEY_MIME)))
      codec = decoder
      decoder.configure(format, null, null, 0)
      decoder.start()
      val info = MediaCodec.BufferInfo()
      var endSent = false
      var idle = 0
      var draining = 0
      while (true) {
        ensureActive()
        if (++idle > 250 || endSent && ++draining > 500) throw IOException("decodifica audio bloccata")
        if (!endSent) {
          val input = decoder.dequeueInputBuffer(10_000L)
          if (input >= 0) {
            val buffer = decoder.getInputBuffer(input) ?: throw IOException("ingresso audio mancante")
            buffer.clear()
            val n = extractor.readSampleData(buffer, 0)
            if (n < 0) {
              decoder.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
              endSent = true
            } else {
              decoder.queueInputBuffer(input, 0, n, extractor.sampleTime, 0)
              extractor.advance()
              if (n > 0) idle = 0
            }
          }
        }
        val output = decoder.dequeueOutputBuffer(info, 10_000L)
        if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) parts.format(decoder.outputFormat)
        if (output >= 0) {
          try {
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
              val pcm = decoder.getOutputBuffer(output) ?: throw IOException("uscita audio mancante")
              pcm.position(info.offset)
              pcm.limit(info.offset + info.size)
              parts.accept(pcm.order(ByteOrder.LITTLE_ENDIAN))
              idle = 0
            }
          } finally {
            decoder.releaseOutputBuffer(output, false)
          }
          if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
            if (!endSent) throw IOException("fine audio prematura")
            break
          }
        }
      }
      parts.finish()
    } finally {
      runCatching { codec?.stop() }
      runCatching { codec?.release() }
      runCatching { extractor.release() }
      parts.discard()
    }
  }

  private const val Rate = 16_000

  private class Parts(
    private val directory: File, seconds: Int, private val job: Job,
    private val onPart: (FluidTranscriptionPart) -> Unit,
  ) {
    private val limit = Rate * seconds
    private val buffer = ShortArray(4096)
    private var buffered = 0
    private var written = 0
    private var start = 0L
    private var temp: File? = null
    private var writer: FluidAacWriter? = null
    private var channels = 0
    private var rate = 0
    private var weight = 0
    private var sum = 0L

    fun format(format: MediaFormat) {
      val hz = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
      val count = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
      if (hz !in MinWavRate..MaxWavRate || count !in 1..MaxWavChannels || rate != 0 && rate != hz ||
        format.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
        format.getInteger(MediaFormat.KEY_PCM_ENCODING) != AudioFormat.ENCODING_PCM_16BIT) {
        throw IOException("formato PCM non supportato")
      }
      rate = hz
      channels = count
    }

    fun accept(pcm: ByteBuffer) {
      if (channels == 0 || pcm.remaining() % (channels * 2) != 0) throw IOException("blocco PCM incompleto")
      val samples = pcm.asShortBuffer()
      while (samples.hasRemaining()) {
        var mix = 0
        repeat(channels) { mix += samples.get().toInt() }
        mix /= channels
        // Media pesata nel tempo. Un campione sorgente dura Rate unità e uno di uscita
        // rate unità. Conservo la frazione tra i blocchi anche a 44,1 kHz.
        var left = Rate
        while (left > 0) {
          val take = minOf(left, rate - weight)
          sum += take.toLong() * mix
          weight += take
          left -= take
          if (weight == rate) sample()
        }
      }
    }

    private fun sample() {
      buffer[buffered++] = (sum / weight).toShort()
      weight = 0
      sum = 0
      if (written + buffered == limit) deliver()
      else if (buffered == buffer.size) flush()
    }

    private fun flush() {
      if (buffered == 0) return
      job.ensureActive()
      if (start >= 86_400_000L) throw IOException("audio_too_long")
      val out = writer ?: run {
        val file = File.createTempFile("audio-", ".part", directory)
        temp = file
        FluidAacWriter(file, Rate, 48_000).also { writer = it }
      }
      out.write(buffer, buffered)
      written += buffered
      buffered = 0
    }

    fun finish() {
      if (weight > 0) sample()
      if (written + buffered > 0) deliver()
      if (start == 0L) throw IOException("audio vuoto")
    }

    private fun deliver() {
      flush()
      job.ensureActive()
      checkNotNull(writer).finish()
      writer = null
      val file = checkNotNull(temp)
      val digest = MessageDigest.getInstance("SHA-256")
      file.inputStream().use { input ->
        val bytes = ByteArray(64 * 1024)
        while (true) {
          job.ensureActive()
          val n = input.read(bytes)
          if (n < 0) break
          digest.update(bytes, 0, n)
        }
      }
      val hash = digest.digest().joinToString("") { "%02x".format(it) }
      val end = start + (written * 1000L + Rate - 1) / Rate
      val target = File(directory, file.nameWithoutExtension + ".m4a")
      Files.move(file.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
      temp = target
      job.ensureActive()
      onPart(FluidTranscriptionPart(target, start, end, target.length(), hash))
      temp = null
      start = end
      written = 0
      job.ensureActive()
    }

    fun discard() {
      writer?.abandon()
      temp?.delete()
    }
  }
}

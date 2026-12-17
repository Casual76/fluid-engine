package dev.antigravity.fluidengine.audio

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import dev.antigravity.fluidengine.foundation.audio.FluidRecordingQuality
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** In che file finisce una registrazione. Nuovo nella 4.0 (F8.13). */
enum class FluidRecordingFormat(
  /** L'estensione del file, senza punto. */
  val extension: String,
  /** Il tipo MIME del file. */
  val mimeType: String,
) {
  /**
   * AAC-LC in un M4A, col codificatore di Android (`MediaCodec` e `MediaMuxer`): è la qualità «Compressa» di Memo Vocali
   * (AAC). Un'ora a 96 kbit/s mono, la qualità di serie, è circa 44 MB.
   */
  Aac("m4a", "audio/mp4"),

  /** PCM 16 bit in un WAV: la qualità «Senza perdita». Un'ora a 48 kHz mono è 346 MB. */
  Wav("wav", "audio/wav"),
  ;

  companion object {
    /** Il formato di una preimpostazione: WAV per quella senza perdita, AAC per le altre. */
    fun of(quality: FluidRecordingQuality): FluidRecordingFormat = if (quality.lossless) Wav else Aac
  }
}

/**
 * Chi scrive i campioni nel file, dal thread della cattura. [write] riceve i campioni in ordine e senza buchi: la pausa
 * non scrive niente, così il file è uno solo e continuo, come in Memo Vocali.
 */
internal interface FluidAudioWriter {
  @Throws(IOException::class)
  fun write(samples: ShortArray, count: Int)

  /** Chiude il file. Dopo, il file è completo e leggibile. */
  @Throws(IOException::class)
  fun finish()

  /** Butta tutto (una registrazione scartata): il file si cancella. */
  fun abandon()
}

/**
 * R39-AB · Com'è andata la chiusura di una registrazione. [samples] sono i campioni che il file fa riascoltare, 0 se il
 * file non si apre. [complete] è vero se ci sono tutti. [error] dice che cosa è andato storto.
 */
internal class FluidClosedAudio(val samples: Long, val complete: Boolean, val error: Throwable? = null)

/**
 * R39-AB · La chiusura del registratore: il file è l'unica copia, quindi qui non si cancella mai dell'audio. Se qualcosa va
 * storto si chiude quel che c'è e si dice quanto ne resta. Si cancella solo un file in cui non è entrato neanche un suono.
 * Lo toglie [remove], perché se intanto si è annullato quel nome può essere di un altro file.
 * [FluidAudioWriter.finish] resta severo, per chi l'originale ce l'ha ancora (i pezzi da trascrivere).
 */
internal fun FluidAudioWriter.closeKeeping(remove: () -> Unit): FluidClosedAudio = when (this) {
  is FluidWavWriter -> keep()
  is FluidAacWriter -> keep(remove)
  else -> error("scrittore sconosciuto")
}

/**
 * Il WAV scritto mentre si registra: l'intestazione di 44 byte, i campioni in coda, e le due misure dell'intestazione
 * (quanto è lungo il RIFF, quanti byte di dati) riscritte **ogni secondo di audio** e a [finish]. R1 (26 novembre 2026):
 * se il processo muore registrando (il sistema lo chiude, un crash altrove), il file sul disco si ascolta fino all'ultimo
 * secondo. Senza `fsync`, che sul thread della cattura potrebbe fermarlo oltre la riserva del microfono: i byte scritti
 * stanno già nel sistema e sopravvivono al processo; un telefono che si spegne di colpo può perdere gli ultimi secondi
 * che il sistema non aveva ancora portato sul disco. Un buffer di byte riusato: nessuna allocazione per blocco.
 */
internal class FluidWavWriter(private val file: File, private val sampleRate: Int) : FluidAudioWriter {
  private val out = RandomAccessFile(file, "rw")
  private var bytes = ByteArray(0)
  private var dataBytes = 0L

  /** I byte di dati che l'intestazione sul disco dice adesso. */
  private var headerBytes = 0L
  private val sizes: ByteBuffer = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)

  init {
    try {
      out.setLength(0L)
      out.write(wavHeader(0, sampleRate))
    } catch (error: Throwable) {
      // R1: un disco pieno all'apertura non lascia il file aperto.
      runCatching { out.close() }
      file.delete()
      throw error
    }
  }

  override fun write(samples: ShortArray, count: Int) {
    if (count <= 0) return
    if (bytes.size < count * 2) bytes = ByteArray(count * 2)
    for (i in 0 until count) {
      val s = samples[i].toInt()
      bytes[2 * i] = (s and 0xFF).toByte()
      bytes[2 * i + 1] = ((s shr 8) and 0xFF).toByte()
    }
    out.write(bytes, 0, count * 2)
    dataBytes += count * 2
    if (dataBytes - headerBytes >= sampleRate * 2L) writeSizes()
  }

  /** Le due misure dell'intestazione al loro posto, senza spostare il punto in cui si scrive. */
  private fun writeSizes() {
    val data = dataBytes.coerceAtMost(Int.MAX_VALUE.toLong() - 36).toInt()
    val channel = out.channel
    sizes.clear()
    sizes.putInt(36 + data)
    sizes.flip()
    channel.write(sizes, 4L)
    sizes.clear()
    sizes.putInt(data)
    sizes.flip()
    channel.write(sizes, 40L)
    headerBytes = dataBytes
  }

  override fun finish() {
    val data = dataBytes.coerceAtMost(Int.MAX_VALUE.toLong() - 36).toInt()
    out.seek(0L)
    out.write(wavHeader(data, sampleRate))
    out.close()
  }

  /** Vedi [closeKeeping]. Se l'intestazione finale non si scrive, sul disco c'è quella dell'ultimo secondo. */
  fun keep(): FluidClosedAudio = try {
    finish()
    FluidClosedAudio(dataBytes / 2, complete = true)
  } catch (error: Exception) {
    runCatching { out.close() }
    FluidClosedAudio(headerBytes / 2, complete = false, error)
  }

  override fun abandon() {
    runCatching { out.close() }
    file.delete()
  }
}

/** L'intestazione di un WAV PCM 16 bit mono, little-endian (mai `DataOutputStream`, che è big-endian). */
internal fun wavHeader(dataSize: Int, sampleRate: Int, channels: Int = 1): ByteArray =
  ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
    .put("RIFF".toByteArray(Charsets.US_ASCII))
    .putInt(36 + dataSize)
    .put("WAVE".toByteArray(Charsets.US_ASCII))
    .put("fmt ".toByteArray(Charsets.US_ASCII))
    .putInt(16)
    .putShort(1)
    .putShort(channels.toShort())
    .putInt(sampleRate)
    .putInt(sampleRate * channels * 2)
    .putShort((channels * 2).toShort())
    .putShort(16)
    .put("data".toByteArray(Charsets.US_ASCII))
    .putInt(dataSize)
    .array()

/**
 * L'AAC in M4A scritto mentre si registra: il codificatore di Android in modo sincrono sul thread della cattura, e il
 * contenitore MP4 di `MediaMuxer`. I tempi dei pacchetti vengono dal conto dei campioni scritti, quindi una pausa non
 * lascia buchi nel file.
 *
 * Usare su un solo thread di lavoro. [file] è una destinazione nuova, [sampleRate] è in Hz e
 * [bitRate] in bit al secondo. Passare a [write] campioni PCM mono a 16 bit. Chiamare [finish]
 * una volta, oppure [abandon] in caso di annullamento o errore di scrittura.
 *
 * L'indice del contenitore MP4 si scrive solo a [finish]: se il processo muore registrando, il file M4A resta sul disco
 * ma non si apre (per una lezione lunga da non perdere c'è il WAV, che si salva ogni secondo).
 *
 * [finish] è severo: senza la conferma di fine il file si cancella, perché un pezzo da trascrivere a metà non deve partire.
 * [FluidAudioRecorder] non passa di lì: il suo file è l'unica copia, e quel che c'è resta (R39-AB).
 */
class FluidAacWriter(
  private val file: File,
  private val sampleRate: Int,
  bitRate: Int,
) : FluidAudioWriter {
  private val codec: MediaCodec
  private val muxer: MediaMuxer
  private val info = MediaCodec.BufferInfo()
  private var track = -1
  private var muxing = false
  private var wroteAudio = false
  private var samples = 0L

  /** R39-AB · Fin dove arriva l'audio già nel contenitore, in microsecondi. */
  private var muxedMicros = 0L

  /** Vero quando codificatore e contenitore sono già liberati ([finish], anche fallito): [abandon] non li rilibera. */
  private var released = false

  init {
    require(sampleRate > 0 && bitRate > 0)
    val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
      setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
      setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
      setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, InputBytes)
    }
    // R1 (26 novembre 2026): se una fase dell'apertura fallisce (il contenitore che non si apre su una destinazione non
    // scrivibile, il codificatore che rifiuta il formato), quel che è già nato si libera subito, invece di restare aperto
    // fino al garbage collector.
    val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    val container = try {
      MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    } catch (error: Throwable) {
      runCatching { encoder.release() }
      throw error
    }
    try {
      encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
      encoder.start()
    } catch (error: Throwable) {
      runCatching { encoder.release() }
      runCatching { container.release() }
      file.delete()
      throw error
    }
    codec = encoder
    muxer = container
  }

  /** Scrive i primi [count] campioni di [samples]. */
  @Throws(IOException::class)
  override fun write(samples: ShortArray, count: Int) {
    check(!released)
    require(count in 0..samples.size)
    var offset = 0
    while (offset < count) {
      val index = inputIndex()
      val buffer = codec.getInputBuffer(index) ?: throw IOException("AAC senza buffer di ingresso")
      buffer.clear()
      buffer.order(ByteOrder.LITTLE_ENDIAN)
      val room = minOf(count - offset, buffer.remaining() / 2)
      if (room == 0) throw IOException("buffer AAC troppo piccolo")
      buffer.asShortBuffer().put(samples, offset, room)
      val time = this.samples * 1_000_000L / sampleRate
      codec.queueInputBuffer(index, 0, room * 2, time, 0)
      this.samples += room
      offset += room
      drain(endOfStream = false)
    }
  }

  private fun inputIndex(): Int {
    repeat(MaxPolls) {
      val index = codec.dequeueInputBuffer(TimeoutUs)
      if (index >= 0) return index
      drain(endOfStream = false)
    }
    throw IOException("ingresso AAC bloccato")
  }

  /** Conclude il contenitore. Flusso vuoto o fine non confermata danno un errore e il file viene rimosso. */
  @Throws(IOException::class)
  override fun finish() {
    check(!released)
    var complete = false
    try {
      if (samples == 0L) throw IOException("audio vuoto")
      codec.queueInputBuffer(inputIndex(), 0, 0, samples * 1_000_000L / sampleRate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
      drain(endOfStream = true)
      if (!wroteAudio) throw IOException("il codificatore AAC non ha prodotto niente")
      // Un errore dell'indice MP4 deve raggiungere anche il registratore.
      muxing = false
      muxer.stop()
      complete = true
    } finally {
      release()
      if (!complete) file.delete()
    }
  }

  /**
   * Vedi [closeKeeping]. La fine si chiede e si aspetta come in [finish], ma se non arriva (o se il codificatore si è
   * fermato) si scrive lo stesso l'indice dei pacchetti già nel contenitore. Se anche l'indice dà errore il file resta: si
   * guarda se si apre, perché a disco pieno Android può averlo scritto nello spazio riservato e dare comunque errore.
   */
  internal fun keep(remove: () -> Unit): FluidClosedAudio {
    check(!released)
    if (samples == 0L) {
      release()
      remove()
      return FluidClosedAudio(0L, complete = false, IOException("audio vuoto"))
    }
    var error: Exception? = null
    try {
      codec.queueInputBuffer(inputIndex(), 0, 0, samples * 1_000_000L / sampleRate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
      drain(endOfStream = true)
    } catch (failure: Exception) {
      error = failure
    }
    if (!wroteAudio) {
      release()
      remove()
      return FluidClosedAudio(0L, complete = false, error ?: IOException("il codificatore AAC non ha prodotto niente"))
    }
    var indexed = false
    try {
      muxing = false
      muxer.stop()
      indexed = true
    } catch (failure: Exception) {
      if (error == null) error = failure
    } finally {
      release()
    }
    if (indexed && error == null) return FluidClosedAudio(samples, complete = true)
    val micros = if (indexed) muxedMicros else readableMicros()
    return FluidClosedAudio((micros * sampleRate / 1_000_000L).coerceAtMost(samples), complete = false, error)
  }

  /** Quanto dura il file sul disco per chi lo apre, 0 se non si apre. */
  private fun readableMicros(): Long {
    val extractor = MediaExtractor()
    return try {
      extractor.setDataSource(file.path)
      (0 until extractor.trackCount).map { extractor.getTrackFormat(it) }
        .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
        ?.takeIf { it.containsKey(MediaFormat.KEY_DURATION) }?.getLong(MediaFormat.KEY_DURATION) ?: 0L
    } catch (_: Exception) {
      0L
    } finally {
      runCatching { extractor.release() }
    }
  }

  private fun release() {
    if (released) return
    runCatching { codec.stop() }
    runCatching { codec.release() }
    runCatching { if (muxing) muxer.stop() }
    runCatching { muxer.release() }
    released = true
  }

  /** Libera le risorse e cancella la destinazione. */
  override fun abandon() {
    release()
    file.delete()
  }

  private fun drain(endOfStream: Boolean) {
    // Limitare anche i buffer vuoti ripetuti. Solo il flag EOS prova che la coda è completa.
    repeat(MaxPolls) {
      val index = codec.dequeueOutputBuffer(info, if (endOfStream) TimeoutUs else 0L)
      when {
        index == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream) return
        index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
          track = muxer.addTrack(codec.outputFormat)
          muxer.start()
          muxing = true
        }
        index >= 0 -> {
          try {
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
              if (!muxing) throw IOException("formato AAC mancante")
              val data = codec.getOutputBuffer(index) ?: throw IOException("dati AAC mancanti")
              data.position(info.offset)
              data.limit(info.offset + info.size)
              muxer.writeSampleData(track, data, info)
              wroteAudio = true
              muxedMicros = maxOf(muxedMicros, info.presentationTimeUs + PacketSamples * 1_000_000L / sampleRate)
            }
          } finally {
            codec.releaseOutputBuffer(index, false)
          }
          if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
            if (!endOfStream) throw IOException("fine AAC prematura")
            return
          }
        }
      }
    }
    throw IOException("fine AAC non confermata")
  }

  private companion object {
    const val TimeoutUs = 10_000L
    const val InputBytes = 16 * 1024
    const val MaxPolls = 250
  }
}

/** I campioni di un pacchetto AAC-LC. */
private const val PacketSamples = 1_024L

/**
 * R39-AB · Quanto posto deve restare sul disco per poter chiudere un M4A di [samples] campioni: l'indice finale (al più 16
 * byte a pacchetto) e 2 MB per quel che è ancora in viaggio. Sotto questa soglia la registrazione si ferma da sola, finché
 * si può ancora chiudere: a disco pieno l'indice non si scriverebbe, e senza indice un M4A non si apre.
 */
internal fun aacClosingBytes(samples: Long): Long = 2_000_000L + samples / PacketSamples * 16L

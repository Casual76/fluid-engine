package dev.antigravity.fluidengine.ai.live

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** PCM 16 bit little-endian: da byte a campioni e ritorno, e il livello di un fotogramma. */
internal object LivePcm {
  fun toShorts(pcm: ByteArray): ShortArray = ShortArray(pcm.size / 2) {
    ((pcm[2 * it].toInt() and 0xFF) or (pcm[2 * it + 1].toInt() shl 8)).toShort()
  }

  fun toBytes(samples: ShortArray): ByteArray = ByteArray(samples.size * 2).also { out ->
    for (i in samples.indices) {
      val v = samples[i].toInt()
      out[2 * i] = v.toByte()
      out[2 * i + 1] = (v shr 8).toByte()
    }
  }

  /**
   * Il livello 0–1 di un fotogramma: l'RMS in dBFS, da [FLOOR_DB] (0) a 0 dBFS (1), lineare sui decibel. La scala dei dB e'
   * gia' la curva morbida che serve alla Perla: una voce normale sta a meta', il silenzio a zero.
   */
  fun level(pcm: ByteArray): Float {
    val n = pcm.size / 2
    if (n == 0) return 0f
    var sum = 0.0
    for (i in 0 until n) {
      val v = ((pcm[2 * i].toInt() and 0xFF) or (pcm[2 * i + 1].toInt() shl 8)).toShort().toDouble() / 32768.0
      sum += v * v
    }
    val rms = sqrt(sum / n)
    if (rms <= 0.0) return 0f
    val db = 20 * log10(rms)
    return ((db - FLOOR_DB) / -FLOOR_DB).coerceIn(0.0, 1.0).toFloat()
  }

  private const val FLOOR_DB = -60.0
}

/**
 * P-65a · **Il ricampionamento del microfono** a 16 kHz (la frequenza nativa di Gemini Live), a flusso: si chiama a ogni
 * fotogramma e tiene la coda fra uno e l'altro, cosi' non ci sono scatti ai bordi.
 *
 * Interpolazione a banda limitata (sinc con finestra di Blackman): **il passa-basso viene prima di scartare i campioni**,
 * col taglio al 90 % della nuova frequenza di Nyquist (7,2 kHz per 16 kHz), cosi' una voce a 48 kHz non porta a 16 kHz i
 * fischi oltre gli 8 kHz ripiegati nella banda (aliasing). Il nucleo e' in una tabella, letta con interpolazione lineare:
 * niente seni per campione. Ritardo: circa un millisecondo.
 */
internal class LiveResampler(private val from: Int, private val to: Int) {
  private val ratio = from.toDouble() / to
  private val cutoff = minOf(1.0, to.toDouble() / from) * CUTOFF
  private val halfWidth = ceil(ZERO_CROSSINGS / cutoff).toInt()
  private val table = FloatArray(halfWidth * TABLE_STEPS + 2) { kernel(it.toDouble() / TABLE_STEPS) }

  private var buffer = FloatArray(0)
  private var bufferStart = 0L
  private var next = 0.0

  val passthrough: Boolean get() = from == to

  /** La frequenza d'ingresso per cui e' fatto: un fotogramma a un'altra frequenza vuole un ricampionatore nuovo. */
  val rateFrom: Int get() = from

  fun process(input: ShortArray): ShortArray {
    if (passthrough) return input
    val merged = FloatArray(buffer.size + input.size)
    buffer.copyInto(merged)
    for (i in input.indices) merged[buffer.size + i] = input[i].toFloat()
    buffer = merged
    val end = bufferStart + buffer.size
    val out = ArrayList<Short>((input.size / ratio).toInt() + 2)
    while (floor(next).toLong() + halfWidth < end) {
      out.add(sampleAt(next).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
      next += ratio
    }
    // Si tiene solo quello che serve ancora al nucleo del prossimo campione.
    val keepFrom = (floor(next).toLong() - halfWidth).coerceAtLeast(bufferStart)
    val drop = (keepFrom - bufferStart).toInt().coerceIn(0, buffer.size)
    if (drop > 0) {
      buffer = buffer.copyOfRange(drop, buffer.size)
      bufferStart += drop
    }
    return out.toShortArray()
  }

  private fun sampleAt(t: Double): Double {
    val first = ceil(t - halfWidth).toLong()
    val last = floor(t + halfWidth).toLong()
    var sum = 0.0
    for (n in first..last) {
      val idx = n - bufferStart
      if (idx < 0 || idx >= buffer.size) continue // prima dell'inizio: silenzio
      sum += buffer[idx.toInt()] * lookup(kotlin.math.abs(t - n))
    }
    return sum
  }

  private fun lookup(distance: Double): Float {
    val pos = distance * TABLE_STEPS
    val i = pos.toInt()
    if (i >= table.size - 1) return 0f
    val f = (pos - i).toFloat()
    return table[i] * (1 - f) + table[i + 1] * f
  }

  /** Il nucleo alla distanza [x] (in campioni d'ingresso): sinc al taglio [cutoff], per la finestra di Blackman. */
  private fun kernel(x: Double): Float {
    if (x >= halfWidth) return 0f
    val sinc = if (x == 0.0) 1.0 else sin(PI * cutoff * x) / (PI * cutoff * x)
    val w = x / halfWidth
    val window = 0.42 + 0.5 * cos(PI * w) + 0.08 * cos(2 * PI * w)
    return (cutoff * sinc * window).toFloat()
  }

  private companion object {
    const val CUTOFF = 0.9
    const val ZERO_CROSSINGS = 16
    const val TABLE_STEPS = 256
  }
}

package dev.antigravity.fluidengine.ai.live.testing

import dev.antigravity.fluidengine.ai.live.EchoCancel
import dev.antigravity.fluidengine.ai.live.LiveAudioIo
import dev.antigravity.fluidengine.ai.live.LiveAudioReport
import dev.antigravity.fluidengine.ai.live.LiveRoute
import dev.antigravity.fluidengine.ai.live.PcmFrame
import dev.antigravity.fluidengine.ai.live.PcmSpec
import java.util.Collections
import kotlin.math.log10
import kotlin.math.sqrt
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * P-65a · **L'audio finto** della voce dal vivo: un microfono che manda i fotogrammi che gli si danno ([input], [push]) e un
 * altoparlante che **suona in tempo reale sull'orologio della prova** ([clock]): quello che si accoda finisce di suonare
 * dopo la sua durata, e [flush] butta il resto e dice quanto si e' sentito. Registra cosa suona ([played]) e quando si
 * svuota ([flushes]).
 *
 * @param frameIntervalMillis l'attesa fra un fotogramma e l'altro (0: tutti subito).
 * @param failOpen se non null, [open] lancia questo: il microfono che non si apre.
 */
class FakeLiveAudioIo(
  input: List<PcmFrame> = emptyList(),
  private val clock: () -> Long,
  private val frameIntervalMillis: Long = 20,
  private val echo: EchoCancel = EchoCancel.Platform,
  private val inputRate: Int = 16_000,
  private val failOpen: Throwable? = null,
) : LiveAudioIo {
  private val mic = Channel<PcmFrame>(Channel.UNLIMITED).also { ch -> input.forEach { ch.trySend(it) } }

  /** I pezzi accodati all'altoparlante, in ordine. */
  val played: MutableList<ByteArray> = Collections.synchronizedList(mutableListOf())

  /** L'ora di ogni [flush]. */
  val flushes: MutableList<Long> = Collections.synchronizedList(mutableListOf())

  /** Le operazioni sull'altoparlante in ordine: «play» e «flush». */
  val ops: MutableList<String> = Collections.synchronizedList(mutableListOf())

  /** Le uscite chieste con [setRoute]. */
  val routes: MutableList<LiveRoute> = Collections.synchronizedList(mutableListOf())

  @Volatile var openedWith: Triple<PcmSpec, PcmSpec, LiveRoute>? = null
    private set

  @Volatile var closed: Boolean = false
    private set

  private var outRate = 24_000
  private var enqueuedMillis = 0L
  private var queueEndsAt = 0L
  private var lastChunk: ByteArray? = null

  override fun open(input: PcmSpec, output: PcmSpec, route: LiveRoute): LiveAudioReport {
    failOpen?.let { throw it }
    openedWith = Triple(input, output, route)
    outRate = output.sampleRate
    return LiveAudioReport(echo, inputRate, route)
  }

  override val frames: Flow<PcmFrame> = flow {
    for (frame in mic) {
      emit(frame)
      if (frameIntervalMillis > 0) delay(frameIntervalMillis)
    }
  }

  /** Il microfono «sente» altri fotogrammi. */
  fun push(vararg frames: PcmFrame) {
    frames.forEach { mic.trySend(it) }
  }

  @Synchronized override fun play(pcm: ByteArray) {
    val now = clock()
    val ms = pcm.size / 2L * 1000L / outRate
    played += pcm
    ops += "play"
    lastChunk = pcm
    queueEndsAt = maxOf(queueEndsAt, now) + ms
    enqueuedMillis += ms
  }

  @Synchronized override fun flush(): Long {
    val now = clock()
    flushes += now
    ops += "flush"
    val remaining = (queueEndsAt - now).coerceAtLeast(0)
    enqueuedMillis -= remaining
    queueEndsAt = now
    return enqueuedMillis
  }

  override val playedMillis: Long
    @Synchronized get() = enqueuedMillis - (queueEndsAt - clock()).coerceAtLeast(0)

  /** Il livello dell'ultimo pezzo, finche' la coda suona; zero a coda vuota. */
  @Synchronized override fun outputLevel(): Float {
    if (queueEndsAt <= clock()) return 0f
    val chunk = lastChunk ?: return 0f
    val n = chunk.size / 2
    if (n == 0) return 0f
    var sum = 0.0
    for (i in 0 until n) {
      val v = ((chunk[2 * i].toInt() and 0xFF) or (chunk[2 * i + 1].toInt() shl 8)).toShort() / 32768.0
      sum += v * v
    }
    val rms = sqrt(sum / n)
    return if (rms <= 0) 0f else ((20 * log10(rms) + 60) / 60).coerceIn(0.0, 1.0).toFloat()
  }

  override fun setRoute(route: LiveRoute): LiveRoute {
    routes += route
    return route
  }

  override fun close() {
    closed = true
    mic.close()
  }

  /** I ms accodati in tutto (tolti quelli buttati da [flush]). */
  val enqueued: Long @Synchronized get() = enqueuedMillis

  override fun toString(): String = "FakeLiveAudioIo(${played.size} pezzi, ${flushes.size} svuotamenti)"
}

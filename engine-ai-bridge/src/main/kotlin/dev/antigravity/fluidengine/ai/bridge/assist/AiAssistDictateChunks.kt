package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.foundation.FluidLanguage
import java.io.File
import kotlin.math.sqrt

// R38 · P-39 · La dettatura a pezzi col nano (`assist_dictate_chunks`):
// capacita' separata da `assist_dictate` v1 (non tocca `dictate.version`, che resta 1).
// L'audio non lascia mai il telefono; al cloud puo' andare solo testo per vocabolario (P-40) o stili diversi da Pulito.

/** Costanti, limiti e calcoli puri della dettatura a pezzi col nano (R38, P-39). */
object AiAssistDictateChunks {
  /** La versione del blocco `dictateChunks` in `negotiate` e `assist_scope`. */
  const val Version = 1

  /** Le versioni del blocco `dictateChunks` che questo engine conosce. */
  val KnownVersions: Set<Int> = setOf(Version)

  /** Chiave del blocco in `negotiate` e `assist_scope`. */
  const val Block = "dictateChunks"

  const val MethodOpen = "dictate_session_open"
  const val MethodChunk = "dictate_session_chunk"
  const val MethodClose = "dictate_session_close"
  const val MethodCancel = "dictate_session_cancel"
  const val MethodStatus = "dictate_session_status"

  val Methods: Set<String> = setOf(MethodOpen, MethodChunk, MethodClose, MethodCancel, MethodStatus)

  /** Soglia massima di RTF per la dettatura dal vivo (V2-14, P-39 § 3): oltre, `device_unsupported`. */
  const val MaxRtf = 0.2

  /** Durata massima consigliata di un pezzo (sotto i 35 s della finestra del nano). */
  const val MaxChunkMillis = 30_000L

  /** Limite duro accettato sul filo: oltre 35 s l'ospite rifiuta con `chunk_too_long` senza leggere l'audio. */
  const val HardMaxChunkMillis = 35_000L

  /** Durata minima di un pezzo (tranne l'ultimo allo stop). */
  const val MinChunkMillis = 1_000L

  /** Intervallo del `targetMillis` calcolato (`1,5 s / rtf` in 6..30 s). */
  const val MinTargetMillis = 6_000L
  const val DefaultTargetMillis = 12_000L

  /** 44 byte di intestazione + 35 s * 16.000 campioni/s * 2 byte = 1.120.044 byte. */
  const val MaxChunkWavBytes: Long = AiAssistDictation.WavHeaderBytes + (HardMaxChunkMillis / 1_000L) * AiAssistDictation.SampleRate * 2L

  /** Limiti di sessione (P-39 § 5): al piu' 60 minuti e 360 pezzi. */
  const val MaxChunksPerSession = 360
  const val MaxSessionMillis = 3_600_000L

  /** Coda di attesa dei pezzi (P-39 § 5): da 4 in su evento `behind`, oltre 6 `busy` sul pezzo. */
  const val BehindThreshold = 4
  const val MaxWaitingChunks = 6

  /** Limite di calcolo per un singolo pezzo: oltre, `chunk` `failed` / `timeout`. */
  const val ChunkComputeTimeoutMillis = 20_000L

  /** Sessione ferma senza pezzi ne' `close`: PampAI la chiude dopo 60 s. */
  const val IdleTimeoutMillis = 60_000L

  /** Quanto PampAI tiene la sessione finita per `dictate_session_status` dopo la morte della tastiera (1 minuto). */
  const val KeepMillis = 60_000L

  /** Calcola `targetMillis = 1,5 s / rtf`, limitato fra [minMillis] (6 s) e [maxMillis] (30 s). */
  fun targetMillis(
    rtf: Double?,
    minMillis: Long = MinTargetMillis,
    maxMillis: Long = MaxChunkMillis,
  ): Long {
    if (rtf == null || !rtf.isFinite() || rtf <= 0.0) return DefaultTargetMillis.coerceIn(minMillis, maxMillis)
    return Math.round(1_500.0 / rtf).coerceIn(minMillis, maxMillis)
  }
}

/**
 * R38 · P-39 § 5 · I limiti della dettatura a pezzi, tenuti fuori da [AiAssistLimits] per preservare le firme JVM.
 */
data class AiAssistDictateChunksLimits(
  val maxChunkMillis: Long = AiAssistDictateChunks.MaxChunkMillis,
  val hardMaxChunkMillis: Long = AiAssistDictateChunks.HardMaxChunkMillis,
  val minChunkMillis: Long = AiAssistDictateChunks.MinChunkMillis,
  val maxChunkWavBytes: Long = AiAssistDictateChunks.MaxChunkWavBytes,
  val maxChunks: Int = AiAssistDictateChunks.MaxChunksPerSession,
  val maxSessionMillis: Long = AiAssistDictateChunks.MaxSessionMillis,
  val behindThreshold: Int = AiAssistDictateChunks.BehindThreshold,
  val maxWaitingChunks: Int = AiAssistDictateChunks.MaxWaitingChunks,
  val chunkTransferMillis: Long = 15_000L,
  val chunkComputeTimeoutMillis: Long = AiAssistDictateChunks.ChunkComputeTimeoutMillis,
  val idleTimeoutMillis: Long = AiAssistDictateChunks.IdleTimeoutMillis,
  val keepMillis: Long = AiAssistDictateChunks.KeepMillis,
  val maxRtf: Double = AiAssistDictateChunks.MaxRtf,
) {
  init {
    require(minChunkMillis in 1..maxChunkMillis)
    require(maxChunkMillis <= hardMaxChunkMillis)
    require(maxChunkWavBytes >= AiAssistDictation.WavHeaderBytes)
    require(maxChunks >= 1 && maxSessionMillis >= minChunkMillis)
    require(behindThreshold >= 1 && maxWaitingChunks >= behindThreshold)
    require(chunkTransferMillis > 0 && chunkComputeTimeoutMillis > 0 && idleTimeoutMillis > 0 && keepMillis >= 0)
    require(maxRtf > 0.0 && maxRtf.isFinite())
  }
}

/**
 * R38 · P-39 § 2 · Il blocco `dictateChunks` di `assist_scope`: letto prima di aprire una sessione, senza caricare
 * il modello sul dispositivo.
 */
data class AiAssistDictateChunksCapabilities(
  val version: Int = AiAssistDictateChunks.Version,
  val ready: Boolean = false,
  val reason: String? = null,
  val install: String? = if (reason == AiAssistError.ModelNotInstalled) AiAssistTranscribe.DefaultInstallUri else null,
  val model: String = AiAssistTranscribe.DefaultNanoModel,
  val clean: Boolean = true,
  val rtf: Double? = null,
  val languages: List<String> = AiAssistTranscribe.NanoLanguages,
  val auto: Boolean = true,
) {
  /** Vero se il nano supporta [language] (una delle 14 lingue, oppure `auto` con [auto]). */
  fun speaks(language: String): Boolean = when {
    language == AiAssistDictation.LanguageAuto -> auto
    languages.isEmpty() -> true
    else -> languages.any { AiAssistDictation.primaryLanguage(it) == AiAssistDictation.primaryLanguage(language) }
  }

  override fun toString(): String = "AiAssistDictateChunksCapabilities(ready=$ready, reason=$reason)"
}

/** Informazioni del modello restituite da `dictate_session_open` (P-39 § 2). */
data class AiAssistDictateChunksDeviceInfo(
  val model: String,
  val rtf: Double?,
  val clean: Boolean,
  val targetMillis: Long,
  val maxMillis: Long = AiAssistDictateChunks.MaxChunkMillis,
  val minMillis: Long = AiAssistDictateChunks.MinChunkMillis,
) {
  override fun toString(): String = "AiAssistDictateChunksDeviceInfo(clean=$clean, targetMillis=$targetMillis)"
}

/** Richiesta di apertura di una sessione di dettatura a pezzi (`dictate_session_open`, P-39 § 2). */
class AiAssistDictateChunksOpenRequest(
  val language: String = "it",
  val style: String = AiAssistDictation.StyleClean,
  val instruction: String? = null,
  val raw: Boolean = false,
  val vocabulary: List<String> = emptyList(),
  val context: AiAssistDictationContext? = null,
  val uiLanguage: String = FluidLanguage.current.tag,
  val sessionId: String = AiAssistDictation.newOpId(),
) {
  override fun toString(): String =
    "AiAssistDictateChunksOpenRequest(language=$language, style=$style, raw=$raw, vocabulary=${vocabulary.size}, context=${context != null})"
}

/** Risposta immediata di `dictate_session_chunk`. */
data class AiAssistDictateChunksChunkAck(
  val accepted: Boolean,
  val error: AiAssistError? = null,
) {
  override fun toString(): String = "AiAssistDictateChunksChunkAck(accepted=$accepted, error=${error?.code})"
}

/** Stato di un singolo pezzo della sessione, costruito dagli eventi in ordine di indice. */
data class AiAssistDictateChunksChunkResult(
  val index: Int,
  val startMillis: Long = 0L,
  val endMillis: Long = 0L,
  val receivedBytes: Long? = null,
  val rawText: String? = null,
  val text: String = "",
  val words: List<AiAssistTimedWord> = emptyList(),
  val empty: Boolean = false,
  val fixed: Boolean = false,
  val failedCode: String? = null,
) {
  /** Vero se PampAI ha finito di produrre l'esito del pezzo (`clean`/`fixed` oppure `failed`). */
  val settled: Boolean get() = failedCode != null || endMillis > startMillis || empty

  /** Vero se il testo del nano deve sostituire il riconoscitore del telefono (P-39 § 2 S-17). */
  val replacesPhoneText: Boolean get() = failedCode == null && !empty && text.isNotBlank()

  override fun toString(): String =
    "AiAssistDictateChunksChunkResult(index=$index, empty=$empty, fixed=$fixed, failedCode=$failedCode, textChars=${text.length}, words=${words.size})"
}

/** Stato intero e immutabile di una sessione di dettatura a pezzi. */
data class AiAssistDictateChunksProgress(
  val sessionId: String,
  val chunks: List<AiAssistDictateChunksChunkResult> = emptyList(),
  val waitingBehind: Int? = null,
  val styledText: String? = null,
  val totalChunks: Int = 0,
  val failedIndices: List<Int> = emptyList(),
  val rtf: Double? = null,
  val done: Boolean = false,
  val cancelled: Boolean = false,
  val error: AiAssistError? = null,
  val known: Boolean = true,
) {
  val finished: Boolean get() = done || cancelled || error != null

  /** Testo completo corrente (stile applicato se presente, altrimenti i pezzi non vuoti in ordine). */
  val combinedText: String
    get() = styledText ?: chunks.filter { it.replacesPhoneText }.joinToString(" ") { it.text.trim() }

  override fun toString(): String =
    "AiAssistDictateChunksProgress(chunks=${chunks.size}, done=$done, cancelled=$cancelled, error=${error?.code}, known=$known)"
}

/** Esito di `AiAssistClient.openDictationSession`. */
sealed interface AiAssistDictateChunksOpenResult {
  val sessionId: String

  class Opened(val session: AiAssistDictateChunksSession) : AiAssistDictateChunksOpenResult {
    override val sessionId: String get() = session.sessionId
    override fun toString(): String = "Opened(device=${session.device})"
  }

  data class Refused(
    override val sessionId: String,
    val error: AiAssistError,
    val install: String? = null,
  ) : AiAssistDictateChunksOpenResult {
    override fun toString(): String = "Refused(error=${error.code}, hasInstall=${install != null})"
  }
}

// ── dalla parte di PampAI ───────────────────────────────────────────────────────────────────────────────────────

/**
 * Un pezzo audio pronto per il nano ([AiAssistLocalDictationEngine.transcribe]):
 * WAV PCM16LE 16 kHz mono gia' verificato nella copia locale di PampAI (cancellata subito dopo la chiamata).
 */
class AiAssistLocalChunkCall(
  val sessionId: String,
  val caller: AiAssistCaller,
  val index: Int,
  val startMillis: Long,
  val endMillis: Long,
  val audio: File,
  val bytes: Long,
  val language: String?,
  val mode: String,
  val wantRaw: Boolean,
) {
  override fun toString(): String =
    "AiAssistLocalChunkCall(index=$index, bytes=$bytes, language=$language, mode=$mode)"
}

/** Esito del nano su un singolo pezzo; i tempi delle [words] sono relativi al pezzo (l'ospite somma `startMillis`). */
class AiAssistLocalChunkTranscript(
  val text: String,
  val words: List<AiAssistTimedWord> = emptyList(),
  val rawText: String? = null,
  val measuredRtf: Double? = null,
) {
  override fun toString(): String = "AiAssistLocalChunkTranscript(chars=${text.length}, words=${words.size})"
}

/**
 * R38 · P-39 · Il motore locale (il nano di `engine-ai-local`, condiviso tramite `LocalSpeechPool`) collegato da
 * PampAI ad [AiAssistDictateChunksHost].
 */
interface AiAssistLocalDictationEngine {
  /** Stato del nano e del dispositivo per [caller]: **non deve caricare il modello** (P-39 § 8 prova 14). */
  fun capabilities(caller: AiAssistCaller): AiAssistDictateChunksCapabilities

  /** Pre-carica il modello all'apertura della sessione (`dictate_session_open`), cosi' il primo pezzo non aspetta. */
  suspend fun load() {}

  /** Trascrive un pezzo WAV (<= 35 s). L'ospite cancella [AiAssistLocalChunkCall.audio] subito al ritorno. */
  suspend fun transcribe(call: AiAssistLocalChunkCall): AiAssistLocalChunkTranscript
}

/**
 * R38 · P-39 § 2 (rilievo S-17, prova 13) · Rilevatore di voce semplice eseguito prima del nano su PCM 16 kHz mono:
 * scarta silenzio e rumore d'ambiente costante/fruscio senza chiamare il nano (`empty = true`), cosi' il nano non
 * inventa parole nel rumore al posto del testo del telefono.
 */
interface AiAssistVoiceDetector {
  /** Vero se [pcm16] (campioni 16-bit a 16 kHz) contiene parlato reale, falso per silenzio o solo rumore d'ambiente. */
  fun hasVoice(pcm16: ShortArray): Boolean

  companion object {
    const val BlockSamples = 320 // 20 ms a 16 kHz
    const val DefaultSpeechRmsThreshold = 500.0
    const val DefaultMaxSpeechZcr = 0.42
    const val DefaultMinConsecutiveFrames = 4 // 80 ms

    private val Fillers: Set<String> = setOf(
      "ehm", "eh", "uhm", "uh", "um", "mmh", "mmm", "mh", "ah", "oh", "beh", "mah", "hmm", "hm", "er", "erm",
    )
    private val WordPattern = Regex("[\\p{L}\\p{N}]+")

    /** Rilevatore di serie basato su energia RMS + tasso di attraversamento dello zero (ZCR) su blocchi da 20 ms. */
    val Default: AiAssistVoiceDetector = EnergyZcrVoiceDetector()

    /** Vero se [text] e' vuoto o composto esclusivamente da riempitivi («ehm», «uhm»…; P-39 § 8 prova 13). */
    fun isFillerOnly(text: String): Boolean {
      val tokens = WordPattern.findAll(text.lowercase()).map { it.value }.toList()
      return tokens.isEmpty() || tokens.all { it in Fillers }
    }

    /** Legge i campioni PCM16LE da un WAV canonico (dopo i 44 byte di intestazione). */
    internal fun readWavPcm16(file: File): ShortArray {
      val bytes = file.readBytes()
      if (bytes.size <= AiAssistDictation.WavHeaderBytes) return ShortArray(0)
      val samples = (bytes.size - AiAssistDictation.WavHeaderBytes) / 2
      val out = ShortArray(samples)
      var offset = AiAssistDictation.WavHeaderBytes
      for (i in 0 until samples) {
        val lo = bytes[offset].toInt() and 0xFF
        val hi = bytes[offset + 1].toInt() and 0xFF
        out[i] = ((hi shl 8) or lo).toShort()
        offset += 2
      }
      return out
    }
  }
}

/** Rilevatore di voce energia + ZCR su blocchi da 20 ms (Kotlin puro). */
class EnergyZcrVoiceDetector(
  private val rmsThreshold: Double = AiAssistVoiceDetector.DefaultSpeechRmsThreshold,
  private val maxZcr: Double = AiAssistVoiceDetector.DefaultMaxSpeechZcr,
  private val minConsecutiveFrames: Int = AiAssistVoiceDetector.DefaultMinConsecutiveFrames,
) : AiAssistVoiceDetector {
  override fun hasVoice(pcm16: ShortArray): Boolean {
    val frameSize = AiAssistVoiceDetector.BlockSamples
    if (pcm16.size < frameSize) return false
    var consecutive = 0
    var pos = 0
    while (pos + frameSize <= pcm16.size) {
      var sumSq = 0.0
      var crossings = 0
      var prev = pcm16[pos].toInt()
      sumSq += prev.toDouble() * prev.toDouble()
      for (i in 1 until frameSize) {
        val cur = pcm16[pos + i].toInt()
        sumSq += cur.toDouble() * cur.toDouble()
        if ((prev >= 0 && cur < 0) || (prev < 0 && cur >= 0)) crossings++
        prev = cur
      }
      val rms = sqrt(sumSq / frameSize)
      val zcr = crossings.toDouble() / (frameSize - 1)
      if (rms >= rmsThreshold && zcr <= maxZcr) {
        consecutive++
        if (consecutive >= minConsecutiveFrames) return true
      } else {
        consecutive = 0
      }
      pos += frameSize
    }
    return false
  }
}

/** Un taglio prodotto da [AiAssistChunker] in tempo di sessione (millisecondi). */
data class AiAssistChunkCut(
  val index: Int,
  val startMillis: Long,
  val endMillis: Long,
  val last: Boolean = false,
) {
  val durationMillis: Long get() = endMillis - startMillis
}

/**
 * R38 · P-39 § 3 (prove 7 e 11) · **Tagliatore puro Kotlin per la tastiera**: riceve l'energia RMS a blocchi di 20 ms
 * e decide dove tagliare i pezzi:
 * - non manda il silenzio in testa: ogni pezzo comincia al piu' [leadingSilenceMillis] (200 ms) prima della voce;
 * - cerca la prima pausa di almeno [pauseMillis] (250 ms) dopo il 70% di [targetMillis];
 * - se non arriva nessuna pausa, a [maxMillis] (30 s) taglia nei [fallbackSubWindowMillis] (100 ms) piu' silenziosi
 *   degli ultimi [fallbackWindowMillis] (2 s);
 * - mai un pezzo sotto [minMillis] (1 s), tranne l'ultimo emesso da [finish] allo stop.
 */
class AiAssistChunker(
  targetMillis: Long = AiAssistDictateChunks.DefaultTargetMillis,
  val minMillis: Long = AiAssistDictateChunks.MinChunkMillis,
  val maxMillis: Long = AiAssistDictateChunks.MaxChunkMillis,
  val pauseMillis: Long = 250L,
  val leadingSilenceMillis: Long = 200L,
  val fallbackWindowMillis: Long = 2_000L,
  val fallbackSubWindowMillis: Long = 100L,
  val speechRmsThreshold: Double = AiAssistVoiceDetector.DefaultSpeechRmsThreshold,
) {
  val targetMillis: Long = targetMillis.coerceIn(AiAssistDictateChunks.MinTargetMillis.coerceAtMost(maxMillis), maxMillis)
  private val softTargetMillis: Long = maxOf(minMillis, (this.targetMillis * 70L) / 100L)

  private var blockCount: Long = 0L
  private var nextIndex: Int = 0
  private var lastCutEndMs: Long = 0L

  // Stato del pezzo corrente: active == false significa «in attesa della voce» (silenzio in testa scartato).
  private var active: Boolean = false
  private var chunkStartMs: Long = 0L
  private var silentRunMs: Long = 0L
  private val chunkEnergies = ArrayList<Double>()

  init {
    require(minMillis in BlockMillis..maxMillis)
    require(maxMillis <= AiAssistDictateChunks.MaxChunkMillis)
    require(pauseMillis >= BlockMillis)
    require(leadingSilenceMillis in 0L..maxMillis)
    require(fallbackSubWindowMillis in BlockMillis..fallbackWindowMillis)
    require(fallbackWindowMillis <= maxMillis)
  }

  /** Tempo corrente raggiunto dai blocchi alimentati (ms). */
  val positionMillis: Long get() = blockCount * BlockMillis

  /**
   * Alimenta un blocco di 20 ms con la sua energia RMS. Ritorna un [AiAssistChunkCut] se e' scattato un taglio,
   * altrimenti null.
   */
  fun pushBlock(rmsEnergy: Double): AiAssistChunkCut? {
    val blockStartMs = blockCount * BlockMillis
    val blockEndMs = blockStartMs + BlockMillis
    blockCount++
    val isSpeech = rmsEnergy >= speechRmsThreshold

    if (!active) {
      if (!isSpeech) return null
      // Inizia al piu' `leadingSilenceMillis` (200 ms) prima della voce, senza sovrapporsi al taglio precedente.
      chunkStartMs = maxOf(lastCutEndMs, blockStartMs - leadingSilenceMillis)
      active = true
      silentRunMs = 0L
      chunkEnergies.clear()
      val preRollBlocks = ((blockStartMs - chunkStartMs) / BlockMillis).toInt()
      repeat(preRollBlocks) { chunkEnergies.add(0.0) }
      chunkEnergies.add(rmsEnergy)
      return null
    }

    chunkEnergies.add(rmsEnergy)
    if (isSpeech) {
      silentRunMs = 0L
    } else {
      silentRunMs += BlockMillis
    }

    val durationMs = blockEndMs - chunkStartMs
    // 1. Prima pausa >= 250 ms dopo il 70% di targetMillis.
    if (durationMs >= softTargetMillis && silentRunMs >= pauseMillis) {
      val cutEndMs = blockEndMs
      val cut = AiAssistChunkCut(nextIndex++, chunkStartMs, cutEndMs, last = false)
      lastCutEndMs = cutEndMs
      active = false
      silentRunMs = 0L
      chunkEnergies.clear()
      return cut
    }

    // 2. Fallback a maxMillis (30 s): taglia nei 100 ms piu' silenziosi degli ultimi 2 s.
    if (durationMs >= maxMillis) {
      val totalBlocks = chunkEnergies.size
      val subBlocks = (fallbackSubWindowMillis / BlockMillis).toInt().coerceAtLeast(1)
      val windowBlocks = (fallbackWindowMillis / BlockMillis).toInt().coerceAtMost(totalBlocks)
      val searchStart = (totalBlocks - windowBlocks).coerceAtLeast((minMillis / BlockMillis).toInt())
      var bestIdx = totalBlocks - subBlocks
      var bestSum = Double.POSITIVE_INFINITY
      if (searchStart <= totalBlocks - subBlocks) {
        for (i in searchStart..(totalBlocks - subBlocks)) {
          var sum = 0.0
          for (j in 0 until subBlocks) sum += chunkEnergies[i + j]
          if (sum < bestSum) {
            bestSum = sum
            bestIdx = i
          }
        }
      }
      val cutBlocks = bestIdx + (subBlocks / 2).coerceAtLeast(1)
      val cutEndMs = (chunkStartMs + cutBlocks * BlockMillis).coerceIn(chunkStartMs + minMillis, blockEndMs)
      val cut = AiAssistChunkCut(nextIndex++, chunkStartMs, cutEndMs, last = false)
      lastCutEndMs = cutEndMs

      // I blocchi residui dopo cutEndMs restano per il pezzo successivo (scartando eventuale silenzio iniziale).
      val carried = chunkEnergies.subList(cutBlocks.coerceAtMost(totalBlocks), totalBlocks).toList()
      chunkEnergies.clear()
      val firstSpeechIdx = carried.indexOfFirst { it >= speechRmsThreshold }
      if (firstSpeechIdx < 0) {
        active = false
        silentRunMs = 0L
      } else {
        val speechAbsStart = cutEndMs + firstSpeechIdx * BlockMillis
        chunkStartMs = maxOf(cutEndMs, speechAbsStart - leadingSilenceMillis)
        val keepFrom = ((chunkStartMs - cutEndMs) / BlockMillis).toInt().coerceIn(0, carried.size)
        for (k in keepFrom until carried.size) chunkEnergies.add(carried[k])
        active = true
        var tailSilent = 0L
        for (k in chunkEnergies.lastIndex downTo 0) {
          if (chunkEnergies[k] < speechRmsThreshold) tailSilent += BlockMillis else break
        }
        silentRunMs = tailSilent
      }
      return cut
    }

    return null
  }

  /** Comodo per alimentare direttamente campioni PCM16 a 16 kHz (multipli di 320 campioni = 20 ms). */
  fun pushPcm16(samples: ShortArray, offset: Int = 0, length: Int = samples.size - offset): List<AiAssistChunkCut> {
    val cuts = ArrayList<AiAssistChunkCut>()
    var pos = offset
    val end = offset + length
    while (pos + BlockSamples <= end) {
      var sumSq = 0.0
      for (i in 0 until BlockSamples) {
        val s = samples[pos + i].toDouble()
        sumSq += s * s
      }
      pushBlock(sqrt(sumSq / BlockSamples))?.let { cuts += it }
      pos += BlockSamples
    }
    return cuts
  }

  /**
   * Chiamato allo stop dell'utente: emette subito quello che resta con `last = true` (anche sotto [minMillis]),
   * oppure null se dopo l'ultimo taglio non c'e' stata altra voce.
   */
  fun finish(): AiAssistChunkCut? {
    if (!active) return null
    val endMs = positionMillis
    active = false
    silentRunMs = 0L
    chunkEnergies.clear()
    if (endMs <= chunkStartMs) return null
    lastCutEndMs = endMs
    return AiAssistChunkCut(nextIndex++, chunkStartMs, endMs, last = true)
  }

  companion object {
    const val BlockMillis = 20L
    const val BlockSamples = AiAssistVoiceDetector.BlockSamples
  }
}

/** R38 · P-39 · Il blocco `dictateChunks` di `assist_scope` letto da [AiAssistStatus] (zero campi aggiunti). */
val AiAssistStatus.dictateChunks: AiAssistDictateChunksCapabilities?
  get() = blocks[AiAssistDictateChunks.Block]?.let { AiAssistDictateChunksWire.capabilitiesOf(it.content) }

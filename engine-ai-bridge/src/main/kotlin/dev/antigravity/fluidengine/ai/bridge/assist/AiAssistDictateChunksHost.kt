package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.File
import java.util.TreeMap
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * R38 · P-39 · **L'ospite della dettatura a pezzi col nano** (`assist_dictate_chunks`), registrato da PampAI come
 * pezzo di [AiAssistHost] (`parts = listOf(..., AiAssistDictateChunksHost(...))`).
 *
 * - Capacita' separata `assist_dictate_chunks` col blocco `dictateChunks: {"version": 1}`; **non tocca `dictate` v1**.
 * - Stesso ambito [AiAssistPolicy.ScopeDictate] e stesso consenso della dettatura di oggi (`app`, nessun foglio nuovo).
 * - [askLoad] resta 0: una sessione aperta **non** occupa i posti di «Chiedi ad Aria» (`maxPerApp = 2`).
 * - Una sola sessione attiva in tutto PampAI: all'apertura mette in pausa `device_busy` i lavori locali di
 *   [AiAssistTranscriptionHost] e li risveglia alla chiusura, annullamento o timeout di inattivita'.
 * - Pezzi emessi **rigorosamente in ordine di indice** anche se trascritti fuori ordine; indici duplicati idempotenti;
 *   buchi rifiutati con `chunk_out_of_order`; pezzi oltre 35 s o oltre [AiAssistDictateChunks.MaxChunkWavBytes]
 *   rifiutati con `chunk_too_long` prima di aprire l'URI.
 * - Solo voce reale va al nano ([AiAssistVoiceDetector]); silenzio, rumore d'ambiente o soli riempitivi in `clean`
 *   escono con `empty: true` (il telefono tiene il proprio testo).
 * - Vocabolario corretto con P-40 ([AiAssistCorrect]) solo verso parole del vocabolario (0 chiamate se vuoto, `fixed`
 *   solo se cambia); stili diversi da `clean` puliti alla chiusura con [AiAssistDictation.prompt] e `history = none`.
 * - Dopo la morte della tastiera (`callerGone`) la sessione sopravvive fino a `keepMillis` (60 s dopo la fine) per
 *   `dictate_session_status`.
 */
class AiAssistDictateChunksHost(
  val engine: AiAssistLocalDictationEngine,
  val reader: AiAssistFileReader,
  val temps: AiAssistAudioTemps,
  val corrector: AiAssistCorrector? = null,
  val voiceDetector: AiAssistVoiceDetector = AiAssistVoiceDetector.Default,
  val limits: AiAssistDictateChunksLimits = AiAssistDictateChunksLimits(),
  private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
  private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
  private val io: CoroutineDispatcher = Dispatchers.IO,
) : AiAssistHostPart() {

  internal override val feature = AiAssistFeatures.DictateChunks
  private lateinit var host: AiAssistHost
  private val lock = Any()

  /** Unica sessione attiva in tutto PampAI (P-39 § 5). */
  private var activeSession: LiveSession? = null

  /** Sessioni (attiva + finite entro `keepMillis`), indicizzate per `(packageName, sessionId)`. */
  private val sessions = LinkedHashMap<Pair<String, String>, LiveSession>()

  private class LiveSession(
    val key: Pair<String, String>,
    val requestId: String,
    val sessionId: String,
    val caller: AiAssistCaller,
    val language: String?,
    val style: String,
    val instruction: String?,
    val wantRaw: Boolean,
    val vocabulary: List<String>,
    val context: String?,
    val uiLanguage: String,
    val device: AiAssistDictateChunksDeviceInfo,
    @Volatile var listener: AiAssistListener?,
    var lastActivityAt: Long,
  ) {
    val loadReady = CompletableDeferred<AiAssistError?>()
    var loadJob: Job? = null
    var idleJob: Job? = null
    var idleGeneration: Long = 0L
    var finalizeJob: Job? = null

    var seq = 0L
    val events = ArrayList<AiAssistDictateChunksEvent>()

    /** Indice atteso del prossimo pezzo nuovo (parte da 0, cresce di 1). */
    var expectedIndex = 0
    var acceptedDurationMillis = 0L
    val acceptedChunks = HashMap<Int, ChunkMeta>()
    val chunkJobs = HashMap<Int, Job>()
    val tempFiles = HashSet<File>()
    val activeIncoming = HashSet<AiAssistIncoming>()

    /** Pezzi finiti in attesa di essere emessi in ordine di indice. */
    val readyToEmit = TreeMap<Int, ChunkOutcome>()
    var nextEmitIndex = 0
    val emittedCleanTexts = ArrayList<String>()
    val failedIndices = ArrayList<Int>()
    var totalAudioMillis = 0L
    var totalComputeMillis = 0L
    var reportedRtfSum = 0.0
    var reportedRtfCount = 0

    var closed = false
    var finalizing = false
    var cancelled = false
    var finished = false
    var finishedAt = 0L
    var preemptionReleased = false
  }

  private data class ChunkMeta(
    val index: Int,
    val startMillis: Long,
    val endMillis: Long,
    val last: Boolean,
  )

  private sealed interface ChunkOutcome {
    data class Done(
      val meta: ChunkMeta,
      val rawText: String?,
      val cleanText: String,
      val cleanWords: List<AiAssistTimedWord>,
      val empty: Boolean,
      val fixedText: String?,
      val fixedWords: List<AiAssistTimedWord>,
    ) : ChunkOutcome

    data class Failed(val meta: ChunkMeta, val code: String) : ChunkOutcome
  }

  override fun attach(host: AiAssistHost) {
    this.host = host
    runCatching { temps.cleanTemps() }
  }

  override fun scopeBlock(caller: AiAssistCaller, entry: AiAssistPolicy.Entry): JsonObject? {
    if (AiAssistPolicy.ScopeDictate !in entry.scopes) return null
    val pkg = caller.packageName
    // Non carica mai il modello (P-39 § 8 prova 14).
    val raw = runCatching { engine.capabilities(caller) }.getOrNull()
      ?: AiAssistDictateChunksCapabilities(ready = false, reason = AiAssistError.NotReady)
    val effective = evaluateCapabilities(pkg, raw, checkBusy = true)
    return AiAssistDictateChunksWire.capabilitiesJson(effective)
  }

  private fun evaluateCapabilities(
    pkg: String,
    raw: AiAssistDictateChunksCapabilities,
    checkBusy: Boolean,
  ): AiAssistDictateChunksCapabilities {
    if (host.consentRefusal(pkg, setOf(AiAssistError.NeedsApp)) != null) {
      return raw.copy(ready = false, reason = AiAssistError.ConsentRequired)
    }
    if (raw.rtf != null && raw.rtf > limits.maxRtf) {
      return raw.copy(ready = false, reason = AiAssistError.DeviceUnsupported, install = null)
    }
    if (!raw.ready) {
      val reason = raw.reason ?: AiAssistError.NotReady
      val install = if (reason == AiAssistError.ModelNotInstalled) raw.install ?: AiAssistTranscribe.DefaultInstallUri else null
      return raw.copy(ready = false, reason = reason, install = install)
    }
    if (checkBusy) {
      val busy = synchronized(lock) {
        pruneLocked()
        activeSession?.let { !it.finished } == true
      }
      if (busy) return raw.copy(ready = false, reason = AiAssistError.DeviceBusy, install = null)
    }
    return raw.copy(ready = true, reason = null)
  }

  internal override val methods: Map<String, AiAssistPartMethod> = mapOf(
    AiAssistDictateChunks.MethodOpen to AiAssistPartMethod { caller, req, listener -> open(caller, req, listener) },
    AiAssistDictateChunks.MethodChunk to AiAssistPartMethod { caller, req, _ -> AiAssistHost.AskOutcome(chunk(caller, req), null) },
    AiAssistDictateChunks.MethodClose to AiAssistPartMethod { caller, req, _ -> AiAssistHost.AskOutcome(close(caller, req), null) },
    AiAssistDictateChunks.MethodCancel to AiAssistPartMethod { caller, req, _ -> AiAssistHost.AskOutcome(cancel(caller, req), null) },
    AiAssistDictateChunks.MethodStatus to AiAssistPartMethod { caller, req, _ -> AiAssistHost.AskOutcome(status(caller, req), null) },
  )

  private fun refuse(error: AiAssistError, install: String? = null): JsonObject = buildJsonObject {
    AiAssistProtocol.errorResponse(error).forEach { (k, v) -> put(k, v) }
    install?.let { put("install", it) }
  }

  private fun authRefusal(pkg: String): AiAssistError? {
    val entry = host.policy.entryFor(pkg) ?: return AiAssistError(AiAssistError.NotAuthorized)
    if (host.isBlocked(pkg) || AiAssistPolicy.ScopeDictate !in entry.scopes) return AiAssistError(AiAssistError.NotAuthorized)
    return host.consentRefusal(pkg, setOf(AiAssistError.NeedsApp))
  }

  // ── dictate_session_open ─────────────────────────────────────────────────────────────────────────────────

  private fun open(caller: AiAssistCaller, json: JsonObject?, listener: AiAssistListener?): AiAssistHost.AskOutcome {
    fun fail(e: AiAssistError, install: String? = null) = AiAssistHost.AskOutcome(refuse(e, install), null)
    val pkg = caller.packageName
    authRefusal(pkg)?.let { return fail(it) }
    val req = AiAssistDictateChunksWire.openOf(json) ?: return fail(AiAssistError(AiAssistError.Failed))
    if (!host.supportsHistory || req.protocol != AiAssistProtocol.PROTOCOL_HISTORY) {
      return fail(AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsDictateChunks)))
    }
    if (req.history != AiAssistRequest.HistoryNone) return fail(AiAssistError(AiAssistError.Failed))
    if (!AiAssistDictation.validOpId(req.sessionId)) return fail(AiAssistError(AiAssistError.Failed))

    val style = req.style ?: AiAssistDictation.StyleClean
    if (style !in AiAssistDictation.Styles) {
      return fail(AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsDictateChunks)))
    }
    val instruction = req.instruction?.let { AiAssistWriting.cleanInstruction(it) }
    if (style == AiAssistDictation.StyleCustom) {
      if (instruction.isNullOrBlank()) return fail(AiAssistError(AiAssistError.Failed))
      if (instruction.length > AiAssistDictation.MaxInstructionChars) return fail(AiAssistError(AiAssistError.TooLarge))
    } else if (req.instruction != null) {
      return fail(AiAssistError(AiAssistError.Failed))
    }

    val spoken = req.language ?: return fail(AiAssistError(AiAssistError.Failed))
    if (!AiAssistDictation.validLanguage(spoken)) return fail(AiAssistError(AiAssistError.Failed))

    if (req.vocabularySent && req.vocabulary == null) return fail(AiAssistError(AiAssistError.Failed))
    val words = req.vocabulary.orEmpty().map { AiAssistDictation.cleanWord(it) }.filter { it.isNotEmpty() }
    if (words.size > AiAssistDictation.MaxVocabularyWords || words.any { it.length > AiAssistDictation.MaxWordChars }) {
      return fail(AiAssistError(AiAssistError.TooLarge))
    }

    var context: String? = null
    if (req.contextSent) {
      if (req.contextYes != AiAssistDictationProtocol.CONTEXT_YES) return fail(AiAssistError(AiAssistError.Failed))
      val cleanCtx = req.contextText?.let { AiAssistField.clean(it) }?.takeIf { it.isNotBlank() }
        ?: return fail(AiAssistError(AiAssistError.Failed))
      if (cleanCtx.length > AiAssistDictation.MaxContextChars) return fail(AiAssistError(AiAssistError.TooLarge))
      context = cleanCtx
    }

    val key = pkg to req.sessionId
    // Controlla se e' la stessa sessione gia' aperta (doppione) o se un'altra sessione occupa il nano.
    synchronized(lock) {
      pruneLocked()
      sessions[key]?.let { existing ->
        if (!existing.finished) {
          if (listener != null) existing.listener = listener
          val hostSession = AiAssistHost.Session(existing.requestId, caller, false, listener)
          return AiAssistHost.AskOutcome(
            AiAssistDictateChunksWire.openResponse(existing.requestId, existing.sessionId, existing.device),
            hostSession,
          )
        }
      }
      if (activeSession?.let { !it.finished } == true) {
        return fail(AiAssistError(AiAssistError.DeviceBusy))
      }
    }

    // Controlla nano e dispositivo PRIMA di caricare il modello.
    val rawCaps = runCatching { engine.capabilities(caller) }.getOrNull()
      ?: AiAssistDictateChunksCapabilities(ready = false, reason = AiAssistError.NotReady)
    val caps = evaluateCapabilities(pkg, rawCaps, checkBusy = false)
    if (!caps.ready) {
      val code = caps.reason?.takeIf { it in AiAssistError.Codes } ?: AiAssistError.NotReady
      return fail(AiAssistError(code), install = caps.install)
    }
    if (!caps.speaks(spoken)) return fail(AiAssistError(AiAssistError.LanguageUnsupported))

    val deviceInfo = AiAssistDictateChunksDeviceInfo(
      model = caps.model,
      rtf = caps.rtf,
      clean = caps.clean,
      targetMillis = AiAssistDictateChunks.targetMillis(caps.rtf, maxMillis = limits.maxChunkMillis),
      maxMillis = limits.maxChunkMillis,
      minMillis = limits.minChunkMillis,
    )
    val requestId = UUID.randomUUID().toString()
    val live = LiveSession(
      key = key,
      requestId = requestId,
      sessionId = req.sessionId,
      caller = caller,
      language = spoken.takeIf { it != AiAssistDictation.LanguageAuto },
      style = style,
      instruction = instruction,
      wantRaw = req.raw,
      vocabulary = words,
      context = context,
      uiLanguage = req.uiLanguage.take(35),
      device = deviceInfo,
      listener = listener,
      lastActivityAt = clock(),
    )

    synchronized(lock) {
      pruneLocked()
      authRefusal(pkg)?.let { return fail(it) }
      if (activeSession?.let { !it.finished } == true) {
        return fail(AiAssistError(AiAssistError.DeviceBusy))
      }
      activeSession = live
      sessions[key] = live
      armIdleTimerLocked(live)
    }

    // Precedenza della dettatura sui lavori locali di Notes (P-36b / P-39 § 5, prova 9).
    notifyTranscriptionDictationStarted()

    // Pre-carica il modello subito all'apertura, fuori dal filo Binder, con timeout esplicito e
    // garanzia in `finally` di completare SEMPRE `loadReady` (zero deadlock `device_busy`).
    val loadJob = scope.launch {
      var err: AiAssistError? = AiAssistError(AiAssistError.Cancelled)
      try {
        withTimeout(limits.chunkComputeTimeoutMillis) {
          withContext(io) { engine.load() }
        }
        err = null
      } catch (_: TimeoutCancellationException) {
        err = AiAssistError(AiAssistError.Timeout)
      } catch (e: CancellationException) {
        err = AiAssistError(AiAssistError.Cancelled)
        throw e
      } catch (e: AiAssistException) {
        err = e.error
      } catch (_: Throwable) {
        err = AiAssistError(AiAssistError.Failed)
      } finally {
        live.loadReady.complete(err)
      }
    }
    synchronized(lock) {
      if (live.cancelled) loadJob.cancel()
      else live.loadJob = loadJob
    }

    val hostSession = AiAssistHost.Session(requestId, caller, false, listener)
    return AiAssistHost.AskOutcome(AiAssistDictateChunksWire.openResponse(requestId, req.sessionId, deviceInfo), hostSession)
  }

  // ── dictate_session_chunk ────────────────────────────────────────────────────────────────────────────────

  private fun chunk(caller: AiAssistCaller, json: JsonObject?): JsonObject {
    val pkg = caller.packageName
    authRefusal(pkg)?.let { return refuse(it) }
    val c = AiAssistDictateChunksWire.chunkOf(json) ?: return refuse(AiAssistError(AiAssistError.Failed))
    if (c.protocol != AiAssistProtocol.PROTOCOL_HISTORY) {
      return refuse(AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsDictateChunks)))
    }
    if (c.index < 0 || c.startMillis < 0L || c.endMillis <= c.startMillis) {
      return refuse(AiAssistError(AiAssistError.Failed))
    }

    val key = pkg to c.sessionId
    val session = synchronized(lock) {
      pruneLocked()
      sessions[key]
    } ?: return refuse(AiAssistError(AiAssistError.ResultGone))

    val meta = ChunkMeta(c.index, c.startMillis, c.endMillis, c.last)
    var behindWaiting: Int? = null

    synchronized(lock) {
      if (session.cancelled) return refuse(AiAssistError(AiAssistError.Cancelled))
      // Doppione di un indice gia' ricevuto: stessa risposta, una sola trascrizione (prova 4).
      if (c.index in session.acceptedChunks) {
        return buildJsonObject { put("accepted", true) }
      }
      if (session.finished || session.closed) return refuse(AiAssistError(AiAssistError.Failed))
      if (c.index > session.expectedIndex) return refuse(AiAssistError(AiAssistError.ChunkOutOfOrder))

      // Limiti di durata e peso controllati PRIMA di aprire l'URI (prova 5).
      val duration = c.endMillis - c.startMillis
      if (duration > limits.hardMaxChunkMillis) return refuse(AiAssistError(AiAssistError.ChunkTooLong))
      if (AiAssistDictation.mime(c.mime) != AiAssistDictation.Wav) return refuse(AiAssistError(AiAssistError.AudioUnsupported))
      if (c.size < 0L) return refuse(AiAssistError(AiAssistError.AudioUnreadable))
      if (c.size > limits.maxChunkWavBytes) return refuse(AiAssistError(AiAssistError.ChunkTooLong))
      if (c.index >= limits.maxChunks || c.endMillis > limits.maxSessionMillis || session.acceptedDurationMillis + duration > limits.maxSessionMillis) {
        return refuse(AiAssistError(AiAssistError.AudioTooLong))
      }

      // Pezzi in attesa: fino a 6; da 4 in su evento `behind`, oltre 6 `busy` sul pezzo (P-39 § 5).
      val inFlight = session.acceptedChunks.size - session.nextEmitIndex - session.readyToEmit.size
      if (inFlight >= limits.maxWaitingChunks) return refuse(AiAssistError(AiAssistError.Busy))

      // L'indirizzo deve appartenere al provider dell'app che chiama (controllato prima di aprire).
      val authority = pkg + AiAssistProtocol.ATTACH_AUTHORITY_SUFFIX
      if (!c.uri.startsWith("content://$authority/")) return refuse(AiAssistError(AiAssistError.NotAuthorized))
      if (runCatching { reader.providerOwner(authority) }.getOrNull() != pkg) return refuse(AiAssistError(AiAssistError.NotAuthorized))

      session.acceptedChunks[c.index] = meta
      session.expectedIndex = c.index + 1
      session.acceptedDurationMillis += duration
      session.lastActivityAt = clock()
      if (c.last) session.closed = true
      armIdleTimerLocked(session)
      val waitingNow = inFlight + 1
      if (waitingNow >= limits.behindThreshold) behindWaiting = waitingNow
    }

    behindWaiting?.let { w ->
      emit(session, AiAssistDictateChunksEvent(0L, AiAssistDictateChunksWire.TYPE_BEHIND, waiting = w))
    }

    val job = scope.launch {
      processChunk(session, meta, c.uri, c.mime, c.size)
    }
    synchronized(lock) {
      if (session.cancelled) job.cancel()
      else session.chunkJobs[c.index] = job
    }

    return buildJsonObject { put("accepted", true) }
  }

  private suspend fun processChunk(session: LiveSession, meta: ChunkMeta, uri: String, mime: String, size: Long) {
    var temp: File? = null
    try {
      // 1. Legge e verifica il WAV dal provider usa e getta dell'app.
      val readResult = receiveChunkAudio(session, uri, mime, size)
      if (readResult is ChunkRead.Refused) {
        completeChunk(session, ChunkOutcome.Failed(meta, readResult.code))
        return
      }
      val ok = readResult as ChunkRead.Ok
      temp = ok.file

      // La tastiera cancella il proprio WAV appena riceve `chunk received`.
      emit(
        session,
        AiAssistDictateChunksEvent(
          seq = 0L,
          type = AiAssistDictateChunksWire.TYPE_CHUNK,
          state = AiAssistDictateChunksWire.STATE_RECEIVED,
          index = meta.index,
          bytes = ok.bytes,
        ),
      )

      if (synchronized(lock) { session.cancelled }) return

      // Verifica durata effettiva dai byte PCM (<= 35 s).
      val pcmBytes = (ok.bytes - AiAssistDictation.WavHeaderBytes).coerceAtLeast(0L)
      val actualDurationMs = (pcmBytes * 1_000L) / (AiAssistDictation.SampleRate * 2L)
      if (actualDurationMs > limits.hardMaxChunkMillis) {
        completeChunk(session, ChunkOutcome.Failed(meta, AiAssistError.ChunkTooLong))
        return
      }

      // 2. Silenzio (SilencePeak) e rilevatore di voce prima del nano (prova 13): solo rumore -> 0 chiamate al nano.
      val hasVoice = if (ok.silent) {
        false
      } else {
        val pcm = withContext(io) { AiAssistVoiceDetector.readWavPcm16(ok.file) }
        voiceDetector.hasVoice(pcm)
      }
      if (!hasVoice) {
        deleteTemp(session, temp)
        temp = null
        completeChunk(
          session,
          ChunkOutcome.Done(meta, rawText = null, cleanText = "", cleanWords = emptyList(), empty = true, fixedText = null, fixedWords = emptyList()),
        )
        return
      }

      // 3. Attende il caricamento del modello avviato in `open` (protetto da timeout difensivo).
      val loadError = try {
        withTimeout(limits.chunkComputeTimeoutMillis) {
          session.loadReady.await()
        }
      } catch (_: TimeoutCancellationException) {
        AiAssistError(AiAssistError.Timeout)
      }
      if (synchronized(lock) { session.cancelled }) return
      if (loadError != null) {
        deleteTemp(session, temp)
        temp = null
        completeChunk(session, ChunkOutcome.Failed(meta, loadError.code))
        return
      }

      // 4. Trascrizione locale sul nano (timeout 20 s -> `chunk failed/timeout`).
      val mode = if (session.device.clean) AiAssistDictation.StyleClean else "verbatim"
      val startCompute = clock()
      val transcript = try {
        withTimeout(limits.chunkComputeTimeoutMillis) {
          engine.transcribe(
            AiAssistLocalChunkCall(
              sessionId = session.sessionId,
              caller = session.caller,
              index = meta.index,
              startMillis = meta.startMillis,
              endMillis = meta.endMillis,
              audio = ok.file,
              bytes = ok.bytes,
              language = session.language,
              mode = mode,
              wantRaw = session.wantRaw,
            ),
          )
        }
      } catch (e: TimeoutCancellationException) {
        completeChunk(session, ChunkOutcome.Failed(meta, AiAssistError.Timeout))
        return
      } catch (e: CancellationException) {
        throw e
      } catch (e: AiAssistException) {
        completeChunk(session, ChunkOutcome.Failed(meta, e.error.code))
        return
      } catch (_: Throwable) {
        completeChunk(session, ChunkOutcome.Failed(meta, AiAssistError.Failed))
        return
      } finally {
        deleteTemp(session, temp)
        temp = null
      }
      val computeMs = (clock() - startCompute).coerceAtLeast(0L)

      if (synchronized(lock) { session.cancelled }) return

      synchronized(lock) {
        session.totalAudioMillis += (meta.endMillis - meta.startMillis).coerceAtLeast(1L)
        session.totalComputeMillis += computeMs
        transcript.measuredRtf?.takeIf { it.isFinite() && it > 0.0 }?.let {
          session.reportedRtfSum += it
          session.reportedRtfCount++
        }
      }

      // Sposta i tempi delle parole in tempo di sessione (+ startMillis; prova 12).
      val shiftedWords = transcript.words.map { w ->
        val s = (meta.startMillis + w.startMillis).coerceAtLeast(meta.startMillis)
        val e = (meta.startMillis + w.endMillis).coerceAtLeast(s)
        w.copy(startMillis = s, endMillis = e)
      }
      val rawText = if (session.wantRaw) AiAssistRedaction.scrub((transcript.rawText ?: transcript.text).trim()) else null
      val scrubbedClean = AiAssistRedaction.scrub(transcript.text.trim())

      // Solo riempitivi in `clean` (es. «ehm») o testo vuoto -> `empty: true` (prova 13).
      val isEmpty = scrubbedClean.isBlank() || (session.device.clean && AiAssistVoiceDetector.isFillerOnly(scrubbedClean))
      val cleanText = if (isEmpty) "" else scrubbedClean
      val cleanWords = if (isEmpty) emptyList() else shiftedWords

      // 5. Correzione del vocabolario con P-40: solo se il vocabolario non e' vuoto, solo verso parole del vocabolario.
      var fixedText: String? = null
      var fixedWords: List<AiAssistTimedWord> = emptyList()
      if (!isEmpty && session.vocabulary.isNotEmpty() && host.readyForAssist()) {
        val corr = resolveCorrector()
        if (corr != null) {
          val fixed = runVocabularyCorrection(session, meta.index, cleanText, cleanWords, corr)
          if (fixed != null && fixed.first != cleanText) {
            fixedText = fixed.first
            fixedWords = fixed.second
          }
        }
      }

      if (synchronized(lock) { session.cancelled }) return

      completeChunk(
        session,
        ChunkOutcome.Done(
          meta = meta,
          rawText = rawText,
          cleanText = cleanText,
          cleanWords = cleanWords,
          empty = isEmpty,
          fixedText = fixedText,
          fixedWords = fixedWords,
        ),
      )
    } catch (_: CancellationException) {
      // Cancellato da dictate_session_cancel / revoca / cancelAll: nessun evento dopo.
    } catch (_: Throwable) {
      // Garanzia difensiva: nessun errore imprevisto (es. I/O o voiceDetector custom) puo' bloccare nextEmitIndex.
      completeChunk(session, ChunkOutcome.Failed(meta, AiAssistError.Failed))
    } finally {
      deleteTemp(session, temp)
      synchronized(lock) { session.chunkJobs.remove(meta.index) }
    }
  }

  private sealed interface ChunkRead {
    class Ok(val file: File, val bytes: Long, val silent: Boolean) : ChunkRead
    class Refused(val code: String) : ChunkRead
  }

  private suspend fun receiveChunkAudio(session: LiveSession, uri: String, mime: String, declaredSize: Long): ChunkRead {
    val timedOut = AtomicBoolean(false)
    var currentIncoming: AiAssistIncoming? = null
    var temp: File? = null
    var succeeded = false
    fun closeThisIncoming() {
      val toClose = synchronized(lock) {
        val inc = currentIncoming
        currentIncoming = null
        if (inc != null) session.activeIncoming.remove(inc)
        inc
      }
      toClose?.let { runCatching { it.close() } }
    }
    val deadline = scope.launch {
      delay(limits.chunkTransferMillis)
      timedOut.set(true)
      closeThisIncoming()
    }
    try {
      val opened = try {
        withContext(io) {
          val inc = reader.open(uri)
          val stopped = synchronized(lock) {
            if (session.cancelled || timedOut.get()) true else {
              currentIncoming = inc
              session.activeIncoming += inc
              false
            }
          }
          if (stopped) {
            runCatching { inc.close() }
            null
          } else inc
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        return ChunkRead.Refused(if (timedOut.get()) AiAssistError.Timeout else AiAssistError.AudioUnreadable)
      }
      if (opened == null) {
        return ChunkRead.Refused(if (timedOut.get()) AiAssistError.Timeout else AiAssistError.Cancelled)
      }

      val file = try {
        withContext(io) { temps.newTemp() }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        return ChunkRead.Refused(if (timedOut.get()) AiAssistError.Timeout else AiAssistError.AudioUnreadable)
      }
      val accepted = synchronized(lock) {
        if (session.cancelled || timedOut.get()) false else {
          session.tempFiles += file
          true
        }
      }
      if (!accepted) {
        runCatching { file.delete() }
        return ChunkRead.Refused(if (timedOut.get()) AiAssistError.Timeout else AiAssistError.Cancelled)
      }
      temp = file

      val gate = AiAssistAudioGate(mime, declaredSize, limits.maxChunkWavBytes)
      var failure: AiAssistError? = null
      try {
        file.outputStream().use { out ->
          val buf = ByteArray(16_384)
          while (true) {
            if (timedOut.get()) {
              failure = AiAssistError(AiAssistError.Timeout)
              break
            }
            if (synchronized(lock) { session.cancelled }) {
              failure = AiAssistError(AiAssistError.Cancelled)
              break
            }
            val n = try {
              withContext(io) { opened.stream.read(buf) }
            } catch (e: CancellationException) {
              throw e
            } catch (_: Exception) {
              failure = AiAssistError(if (timedOut.get()) AiAssistError.Timeout else AiAssistError.AudioUnreadable)
              break
            }
            if (n < 0) break
            if (n == 0) {
              delay(20L)
              continue
            }
            gate.update(buf, n)?.let { err ->
              failure = if (err.code == AiAssistError.AudioTooLong) AiAssistError(AiAssistError.ChunkTooLong) else err
            }
            if (failure != null) break
            out.write(buf, 0, n)
          }
        }
        if (failure == null && timedOut.get()) {
          failure = AiAssistError(AiAssistError.Timeout)
        }
        if (failure == null) {
          try {
            opened.checkError()
          } catch (_: Exception) {
            failure = AiAssistError(if (timedOut.get()) AiAssistError.Timeout else AiAssistError.AudioUnreadable)
          }
        }
        if (failure == null && timedOut.get()) failure = AiAssistError(AiAssistError.Timeout)
        if (failure == null) failure = gate.finish()
      } catch (e: CancellationException) {
        throw e
      } catch (_: Throwable) {
        failure = failure ?: AiAssistError(if (timedOut.get()) AiAssistError.Timeout else AiAssistError.AudioUnreadable)
      }

      val err = failure
      if (err != null) return ChunkRead.Refused(err.code)
      succeeded = true
      return ChunkRead.Ok(file, gate.count, gate.silent)
    } finally {
      deadline.cancel()
      closeThisIncoming()
      if (!succeeded) deleteTemp(session, temp)
    }
  }

  private fun resolveCorrector(): AiAssistCorrector? =
    corrector ?: host.parts.filterIsInstance<AiAssistCorrectHost>().firstOrNull()?.correctorRef

  private suspend fun runVocabularyCorrection(
    session: LiveSession,
    index: Int,
    text: String,
    words: List<AiAssistTimedWord>,
    corr: AiAssistCorrector,
  ): Pair<String, List<AiAssistTimedWord>>? {
    val lang = session.language?.takeIf { AiAssistWriting.validLanguage(it) } ?: "it"
    val segId = "c$index"
    val req = AiAssistCorrectRequest(
      segments = listOf(AiAssistCorrectSegment(segId, text)),
      language = lang,
      vocabulary = session.vocabulary,
      opId = AiAssistDictation.newOpId(),
      uiLanguage = session.uiLanguage,
    )
    return try {
      val prompt = AiAssistCorrect.prompt(req)
      val output = withTimeout(15_000L) { corr.correct(session.caller, req.opId, prompt) }
      if (synchronized(lock) { session.cancelled }) return null
      val validated = AiAssistCorrect.validate(req, output.json)
      val vocabSet = session.vocabulary.toSet()
      // P-39 § 4: solo sostituzioni verso le parole del vocabolario.
      val vocabOnly = validated.replacements.filter { it.segment == segId && it.to in vocabSet }
      if (vocabOnly.isEmpty()) return null
      applyReplacements(text, words, vocabOnly)
    } catch (_: TimeoutCancellationException) {
      null
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      null
    }
  }

  private fun applyReplacements(
    text: String,
    words: List<AiAssistTimedWord>,
    replacements: List<AiAssistReplacement>,
  ): Pair<String, List<AiAssistTimedWord>> {
    // Trova gli intervalli esatti nell'originale e li applica da destra a sinistra.
    val located = ArrayList<Pair<IntRange, AiAssistReplacement>>()
    for (r in replacements) {
      val matches = Regex("(?<![\\p{L}\\p{M}\\p{N}_])(?=(" + Regex.escape(r.from) + ")(?![\\p{L}\\p{M}\\p{N}_]))")
        .findAll(text).map { it.groups[1]!!.range }.toList()
      val target = matches.getOrNull((r.occurrence ?: 1) - 1) ?: continue
      located += target to r
    }
    if (located.isEmpty()) return text to words
    val sb = StringBuilder(text)
    for ((range, r) in located.sortedByDescending { it.first.first }) {
      sb.replace(range.first, range.last + 1, r.to)
    }
    val updatedText = sb.toString()
    // Aggiorna le parole corrispondenti mantenendo i tempi di sessione originali.
    val updatedWords = ArrayList(words)
    for (r in replacements) {
      val fromTokens = r.from.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
      val toTokens = r.to.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
      if (fromTokens.size == 1 && toTokens.size == 1) {
        val targetOcc = r.occurrence ?: 1
        var seen = 0
        for (i in updatedWords.indices) {
          val w = updatedWords[i]
          val bare = w.text.trim { !it.isLetterOrDigit() && it != '_' }
          if (bare == fromTokens[0]) {
            seen++
            if (seen == targetOcc) {
              updatedWords[i] = w.copy(text = w.text.replace(bare, toTokens[0]))
              break
            }
          }
        }
      } else if (fromTokens.size > 1 && fromTokens.size == toTokens.size) {
        val targetOcc = r.occurrence ?: 1
        var seen = 0
        var i = 0
        while (i + fromTokens.size <= updatedWords.size) {
          val match = fromTokens.indices.all { k ->
            updatedWords[i + k].text.trim { !it.isLetterOrDigit() && it != '_' } == fromTokens[k]
          }
          if (match) {
            seen++
            if (seen == targetOcc) {
              for (k in fromTokens.indices) {
                val w = updatedWords[i + k]
                val bare = w.text.trim { !it.isLetterOrDigit() && it != '_' }
                updatedWords[i + k] = w.copy(text = w.text.replace(bare, toTokens[k]))
              }
              break
            }
          }
          i++
        }
      }
    }
    return updatedText to updatedWords
  }

  /**
   * Registra l'esito di un pezzo e svuota in ordine rigoroso di indice (`nextEmitIndex`) tutti i pezzi pronti.
   * Se il pezzo 1 finisce prima dello 0, aspetta lo 0 e poi escono 0 seguito da 1 (P-39 § 2, prova 2).
   */
  private fun completeChunk(session: LiveSession, outcome: ChunkOutcome) {
    val toEmit = ArrayList<AiAssistDictateChunksEvent>()
    var shouldFinalize = false
    synchronized(lock) {
      if (session.cancelled || session.finished) return
      val idx = when (outcome) {
        is ChunkOutcome.Done -> outcome.meta.index
        is ChunkOutcome.Failed -> outcome.meta.index
      }
      session.readyToEmit[idx] = outcome
      while (true) {
        val next = session.readyToEmit.remove(session.nextEmitIndex) ?: break
        when (next) {
          is ChunkOutcome.Done -> {
            if (session.wantRaw && !next.rawText.isNullOrBlank()) {
              toEmit += AiAssistDictateChunksEvent(
                seq = 0L,
                type = AiAssistDictateChunksWire.TYPE_CHUNK,
                state = AiAssistDictateChunksWire.STATE_RAW,
                index = next.meta.index,
                text = next.rawText,
              )
            }
            toEmit += AiAssistDictateChunksEvent(
              seq = 0L,
              type = AiAssistDictateChunksWire.TYPE_CHUNK,
              state = AiAssistDictateChunksWire.STATE_CLEAN,
              index = next.meta.index,
              startMillis = next.meta.startMillis,
              endMillis = next.meta.endMillis,
              text = next.cleanText,
              words = next.cleanWords,
              empty = next.empty,
            )
            if (next.fixedText != null) {
              toEmit += AiAssistDictateChunksEvent(
                seq = 0L,
                type = AiAssistDictateChunksWire.TYPE_CHUNK,
                state = AiAssistDictateChunksWire.STATE_FIXED,
                index = next.meta.index,
                startMillis = next.meta.startMillis,
                endMillis = next.meta.endMillis,
                text = next.fixedText,
                words = next.fixedWords,
              )
            }
            val finalPiece = next.fixedText ?: next.cleanText
            if (!next.empty && finalPiece.isNotBlank()) session.emittedCleanTexts += finalPiece
          }
          is ChunkOutcome.Failed -> {
            session.failedIndices += next.meta.index
            toEmit += AiAssistDictateChunksEvent(
              seq = 0L,
              type = AiAssistDictateChunksWire.TYPE_CHUNK,
              state = AiAssistDictateChunksWire.STATE_FAILED,
              index = next.meta.index,
              startMillis = next.meta.startMillis,
              endMillis = next.meta.endMillis,
              code = next.code,
            )
          }
        }
        session.nextEmitIndex++
      }
      if (session.closed && !session.finalizing && session.nextEmitIndex == session.expectedIndex) {
        session.finalizing = true
        shouldFinalize = true
      }
    }

    if (toEmit.isNotEmpty()) emitBatch(session, toEmit)
    if (shouldFinalize) startFinalize(session)
  }

  // ── dictate_session_close ────────────────────────────────────────────────────────────────────────────────

  private fun checkOptionalProtocol(json: JsonObject?): JsonObject? {
    json ?: return refuse(AiAssistError(AiAssistError.Failed))
    if (json["protocol"] == null) return null
    val proto = json.intNumber("protocol") ?: return refuse(AiAssistError(AiAssistError.Failed))
    if (proto != AiAssistProtocol.PROTOCOL_HISTORY) {
      return refuse(AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsDictateChunks)))
    }
    return null
  }

  private fun close(caller: AiAssistCaller, json: JsonObject?): JsonObject {
    val pkg = caller.packageName
    authRefusal(pkg)?.let { return refuse(it) }
    checkOptionalProtocol(json)?.let { return it }
    val sid = json?.string("sessionId") ?: return refuse(AiAssistError(AiAssistError.Failed))
    val session = synchronized(lock) {
      pruneLocked()
      sessions[pkg to sid]
    } ?: return refuse(AiAssistError(AiAssistError.ResultGone))

    var shouldFinalize = false
    val chunks: Int
    synchronized(lock) {
      if (session.cancelled) return refuse(AiAssistError(AiAssistError.Cancelled))
      session.closed = true
      session.lastActivityAt = clock()
      armIdleTimerLocked(session)
      chunks = session.expectedIndex
      if (!session.finished && !session.finalizing && session.nextEmitIndex == session.expectedIndex) {
        session.finalizing = true
        shouldFinalize = true
      }
    }
    if (shouldFinalize) startFinalize(session)
    return buildJsonObject { put("closed", true); put("chunks", chunks) }
  }

  /** Timer one-shot di inattivita' (60 s senza pezzi ne' close: P-39 § 5), riarmato ad ogni pezzo e spento su close/cancel/fine. */
  private fun armIdleTimerLocked(session: LiveSession) {
    session.idleJob?.cancel()
    session.idleJob = null
    val gen = ++session.idleGeneration
    val timeout = limits.idleTimeoutMillis
    if (session.finished || session.closed || session.cancelled || timeout <= 0L) return
    session.idleJob = scope.launch {
      delay(timeout)
      onIdleTimeout(session, gen)
    }
  }

  private fun onIdleTimeout(session: LiveSession, generation: Long) {
    var shouldFinalize = false
    synchronized(lock) {
      if (session.idleGeneration != generation || session.finished || session.cancelled || session.closed) return
      session.idleJob = null
      session.closed = true
      if (!session.finalizing && session.nextEmitIndex == session.expectedIndex) {
        session.finalizing = true
        shouldFinalize = true
      }
    }
    if (shouldFinalize) startFinalize(session)
  }

  private fun startFinalize(session: LiveSession) {
    val job = scope.launch {
      try {
        val (fullText, style) = synchronized(lock) {
          if (session.cancelled || session.finished) return@launch
          session.emittedCleanTexts.joinToString(" ") to session.style
        }
        // P-39 § 4: per stili diversi da «Pulito» (Chat, Email, Note, Personalizzato), pulizia sul testo intero
        // con AiAssistDictation.prompt e history = none -> evento `styled`.
        if (style != AiAssistDictation.StyleClean && fullText.isNotBlank()) {
          val styled = host.cleanDictationStyle(
            caller = session.caller,
            requestId = session.requestId,
            text = fullText,
            style = style,
            instruction = session.instruction,
            language = session.language,
            vocabulary = session.vocabulary,
            context = session.context,
            uiLanguage = session.uiLanguage,
          )
          if (synchronized(lock) { session.cancelled || session.finished }) return@launch
          if (!styled.isNullOrBlank()) {
            emit(session, AiAssistDictateChunksEvent(0L, AiAssistDictateChunksWire.TYPE_STYLED, text = styled))
          }
        }
        var shouldNotifyDone = false
        val doneEvent: AiAssistDictateChunksEvent? = synchronized(lock) {
          if (session.cancelled || session.finished) return@synchronized null
          val rtf = when {
            session.reportedRtfCount > 0 -> session.reportedRtfSum / session.reportedRtfCount
            session.totalAudioMillis > 0L -> session.totalComputeMillis.toDouble() / session.totalAudioMillis.toDouble()
            else -> session.device.rtf
          }
          val ev = AiAssistDictateChunksEvent(
            seq = ++session.seq,
            type = AiAssistDictateChunksWire.TYPE_SESSION_DONE,
            chunks = session.expectedIndex,
            failed = session.failedIndices.toList(),
            rtf = rtf,
          )
          session.events += ev
          session.finished = true
          session.finishedAt = clock()
          if (activeSession === session) activeSession = null
          session.idleJob?.cancel()
          if (!session.preemptionReleased) {
            session.preemptionReleased = true
            shouldNotifyDone = true
          }
          ev
        }
        if (doneEvent != null) {
          deliver(session, listOf(doneEvent))
          runCatching { session.listener?.closed() }
        }
        if (shouldNotifyDone) notifyTranscriptionDictationFinished()
      } catch (_: CancellationException) {
        // Annullata durante finalize.
      }
    }
    synchronized(lock) {
      if (session.cancelled) job.cancel()
      else session.finalizeJob = job
    }
  }

  // ── dictate_session_cancel ───────────────────────────────────────────────────────────────────────────────

  private fun cancel(caller: AiAssistCaller, json: JsonObject?): JsonObject {
    val pkg = caller.packageName
    // Anche se il consenso e' appena cambiato, l'app puo' annullare la propria sessione.
    val entry = host.policy.entryFor(pkg)
    if (entry == null || host.isBlocked(pkg) || AiAssistPolicy.ScopeDictate !in entry.scopes) {
      return refuse(AiAssistError(AiAssistError.NotAuthorized))
    }
    checkOptionalProtocol(json)?.let { return it }
    val sid = json?.string("sessionId") ?: return refuse(AiAssistError(AiAssistError.Failed))
    val session = synchronized(lock) {
      pruneLocked()
      sessions[pkg to sid]
    }
    val cancelled = if (session != null) cancelSession(session) else false
    return buildJsonObject { put("cancelled", cancelled) }
  }

  private fun cancelSession(session: LiveSession): Boolean {
    val jobsToCancel = ArrayList<Job>()
    val incomingToClose = ArrayList<AiAssistIncoming>()
    val filesToDelete = ArrayList<File>()
    var listenerToClose: AiAssistListener? = null
    var shouldNotifyDone = false
    val alreadyFinished: Boolean
    synchronized(lock) {
      alreadyFinished = session.finished
      if (!session.finished && !session.cancelled) {
        session.cancelled = true
        session.finished = true
        session.finishedAt = clock()
        if (activeSession === session) activeSession = null
        session.loadJob?.let { jobsToCancel += it }
        session.idleJob?.let { jobsToCancel += it }
        session.finalizeJob?.let { jobsToCancel += it }
        jobsToCancel.addAll(session.chunkJobs.values)
        session.chunkJobs.clear()
        incomingToClose.addAll(session.activeIncoming)
        session.activeIncoming.clear()
        filesToDelete.addAll(session.tempFiles)
        session.tempFiles.clear()
        listenerToClose = session.listener
        session.listener = null
        if (!session.preemptionReleased) {
          session.preemptionReleased = true
          shouldNotifyDone = true
        }
      }
    }
    // Nessun evento dopo dictate_session_cancel (P-39 § 2, § 8 prova 3).
    // Chiude gli stream in ingresso PRIMA/INSIEME al cancel dei job per sbloccare subito `InputStream.read()`.
    incomingToClose.forEach { runCatching { it.close() } }
    jobsToCancel.forEach { it.cancel() }
    filesToDelete.forEach { runCatching { it.delete() } }
    runCatching { listenerToClose?.closed() }
    if (shouldNotifyDone) notifyTranscriptionDictationFinished()
    return !alreadyFinished
  }

  // ── dictate_session_status ───────────────────────────────────────────────────────────────────────────────

  private fun status(caller: AiAssistCaller, json: JsonObject?): JsonObject {
    val pkg = caller.packageName
    authRefusal(pkg)?.let { return refuse(it) }
    checkOptionalProtocol(json)?.let { return it }
    val sid = json?.string("sessionId") ?: return refuse(AiAssistError(AiAssistError.Failed))
    val after = json.number("after") ?: 0L
    synchronized(lock) {
      pruneLocked()
      val s = sessions[pkg to sid] ?: return buildJsonObject { put("known", false) }
      val pending = s.events.filter { it.seq > after }
      return buildJsonObject {
        put("known", true)
        put("sessionId", s.sessionId)
        put("finished", s.finished)
        put("cancelled", s.cancelled)
        put("chunks", s.expectedIndex)
        put("events", buildJsonArray { pending.forEach { add(it.toJson()) } })
      }
    }
  }

  // ── ciclo di vita dell'ospite ────────────────────────────────────────────────────────────────────────────

  override fun callerGone(packageName: String, sessionId: String) {
    // Alla morte della tastiera la sessione resta leggibile via dictate_session_status fino a keepMillis;
    // stacchiamo solo il canale morto (i pezzi gia' ricevuti completano e restano negli eventi).
    synchronized(lock) {
      sessions.values.firstOrNull { it.caller.packageName == packageName && it.requestId == sessionId }?.let {
        it.listener = null
      }
    }
  }

  override fun consentChanged(packageName: String, need: String, consent: AiAssistConsentState) {
    if (consent != AiAssistConsentState.Allowed && need == AiAssistError.NeedsApp) {
      val mine = synchronized(lock) { sessions.values.filter { it.caller.packageName == packageName } }
      mine.forEach { cancelSession(it) }
      synchronized(lock) { sessions.entries.removeAll { it.key.first == packageName } }
    }
  }

  override fun inFlight(packageName: String): Int = synchronized(lock) {
    pruneLocked()
    sessions.values.count { it.caller.packageName == packageName && !it.finished }
  }

  // P-39 § 5 (prova 15): la sessione di dettatura NON occupa i posti delle domande (`maxPerApp = 2`).
  override fun askLoad(packageName: String?): Int = 0

  override fun cancelAll() {
    val all = synchronized(lock) { sessions.values.toList() }
    all.forEach { cancelSession(it) }
  }

  // ── utilita' interne ─────────────────────────────────────────────────────────────────────────────────────

  private fun emit(session: LiveSession, event: AiAssistDictateChunksEvent) {
    emitBatch(session, listOf(event))
  }

  private fun emitBatch(session: LiveSession, batch: List<AiAssistDictateChunksEvent>) {
    val numbered = synchronized(lock) {
      if (session.cancelled || session.finished) return
      batch.map { e ->
        val n = e.copy(seq = ++session.seq)
        session.events += n
        n
      }
    }
    deliver(session, numbered)
  }

  private fun deliver(session: LiveSession, events: List<AiAssistDictateChunksEvent>) {
    if (events.isEmpty()) return
    val listener = synchronized(lock) { session.listener } ?: return
    val payload = AiAssistDictateChunksWire.batch(session.requestId, session.sessionId, events)
    val ok = runCatching { listener.deliver(payload) }.getOrDefault(false)
    if (!ok) synchronized(lock) { if (session.listener === listener) session.listener = null }
  }

  private fun deleteTemp(session: LiveSession, file: File?) {
    file ?: return
    synchronized(lock) { session.tempFiles.remove(file) }
    runCatching { file.delete() }
  }

  private fun pruneLocked() {
    val now = clock()
    sessions.entries.removeAll { (_, s) -> s.finished && now - s.finishedAt >= limits.keepMillis }
    if (activeSession?.finished == true) activeSession = null
  }

  private fun notifyTranscriptionDictationStarted() {
    host.parts.filterIsInstance<AiAssistTranscriptionHost>().forEach { runCatching { it.onDictationStarted() } }
  }

  private fun notifyTranscriptionDictationFinished() {
    host.parts.filterIsInstance<AiAssistTranscriptionHost>().forEach { runCatching { it.onDictationFinished() } }
  }
}

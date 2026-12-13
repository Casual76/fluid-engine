package dev.antigravity.fluidengine.ai.live

import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.BadReason
import dev.antigravity.fluidengine.ai.net.asArray
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** P-65a · Gemini Live come [LiveVoiceProvider]. Si ottiene da [LiveProviders.availability], dopo il cancello. */
internal class GeminiLiveProvider(
  private val key: LiveKey,
  private val tariffs: LiveTariffBook,
  private val options: LiveOptions,
) : LiveVoiceProvider {
  override val provider: ProviderId = ProviderId.GEMINI

  @OptIn(ExperimentalCoroutinesApi::class)
  override suspend fun open(config: LiveSessionConfig, audio: LiveAudioIo, tools: LiveToolHandler): LiveSession {
    val dispatcher = options.dispatcher ?: Dispatchers.Default.limitedParallelism(1)
    val session = GeminiLiveSession(key, tariffs, options, config, audio, tools, dispatcher)
    try {
      session.start()
    } catch (e: CancellationException) {
      // Annullata anche a un passo dalla fine (withContext lo dice al ritorno): niente resta aperto.
      session.abandon()
      throw e
    }
    return session
  }

  override fun toString(): String = "GeminiLive(${tariffs.tariffs.size} prezzi, $options)"
}

/**
 * P-65a · **Una sessione di Gemini Live.** Tutto lo stato vive su un esecutore solo ([dispatcher]): i messaggi del servizio
 * si leggono in ordine, uno alla volta, e i metodi pubblici chiamati dall'interfaccia ci passano sopra.
 *
 * Il ciclo:
 * - **apertura**: audio, poi WebSocket e `setup` (modello, prompt, strumenti con `behavior`, VAD, trascrizioni,
 *   `sessionResumption`, `contextWindowCompression`, `historyConfig` per i modelli che lo vogliono), poi `setupComplete`;
 *   un modello inesistente fa passare al successivo della lista; una chiave non accettata nell'intestazione fa passare al
 *   token effimero. Annullare l'apertura chiude il canale e l'audio;
 * - **microfono**: ogni fotogramma ricampionato a 16 kHz, in base64, in `realtimeInput.audio`; col muto, silenzio (il
 *   servizio chiude dopo 120 s senza niente dal cliente);
 * - **risposta**: l'audio a 24 kHz in coda all'altoparlante, la trascrizione nei [LiveEvent.Said];
 * - **interruzione**: `interrupted` → la coda si svuota subito e la trascrizione si taglia a quello che si e' sentito;
 * - **strumenti**: `toolCall` → [LiveToolHandler] → `toolResponse` con lo stesso id; `toolCallCancellation`;
 * - **ripresa**: **una sola macchina**, con un solo tentativo vivo alla volta ([requestResume]). Il `goAway` ha la
 *   precedenza: si apre il canale nuovo con la maniglia e il vecchio si chiude solo dopo il `setupComplete` del nuovo; se
 *   intanto il vecchio cade, non parte una seconda riconnessione. Una rete caduta fa tre tentativi, poi `Ended(Network)`.
 */
internal class GeminiLiveSession(
  private val key: LiveKey,
  private val tariffs: LiveTariffBook,
  private val options: LiveOptions,
  private val config: LiveSessionConfig,
  private val audio: LiveAudioIo,
  private val handler: LiveToolHandler,
  private val dispatcher: CoroutineDispatcher,
) : LiveSession {
  private val clock = options.clock
  private val log = options.log

  /** Un errore inatteso in una coroutine della sessione non deve far cadere l'app: si registra (solo la classe). */
  private val scope = CoroutineScope(
    SupervisorJob() + dispatcher + CoroutineExceptionHandler { _, e -> log("live: errore interno ${e::class.java.simpleName}") },
  )
  private val sessionId = java.lang.Long.toString(clock(), 36)

  private val stateFlow = MutableStateFlow<LiveState>(LiveState.Connecting)
  override val state: StateFlow<LiveState> = stateFlow.asStateFlow()

  /** Limitata: un raccoglitore che non legge perde i piu' vecchi invece di far crescere la memoria. */
  private val eventChannel = Channel<LiveEvent>(EVENT_CAPACITY, BufferOverflow.DROP_OLDEST)
  override val events: Flow<LiveEvent> = eventChannel.receiveAsFlow()

  @Volatile private var inLevel = 0f
  override val inputLevel: () -> Float = { if (muted) 0f else inLevel }
  override val outputLevel: () -> Float = { if (ended) 0f else audio.outputLevel() }

  override var model: String = config.models.first()
    private set

  // ── la connessione ───────────────────────────────────────────────────────────────────────────────────────────
  private var socket: LiveSocket? = null

  /** Il canale di un tentativo in corso, prima del `setupComplete`: la chiusura della sessione lo chiude. */
  private var connecting: LiveSocket? = null
  private var handle: String? = null
  private var useToken = false
  private var token: String? = null
  private var tokenAt = 0L

  /** La ripresa in corso: una sola alla volta. */
  private var resumeJob: Job? = null
  private var reconnecting = false

  /** Vero solo durante la ripresa da `goAway`: il microfono si tiene in coda e parte sul canale nuovo. */
  private var bufferMic = false
  private val pendingMic = ArrayDeque<String>()

  // ── lo stato della conversazione ─────────────────────────────────────────────────────────────────────────────
  @Volatile private var muted = false
  @Volatile private var paused: LivePause? = null
  @Volatile private var ended = false
  private var startedAt = 0L
  private var summary: LiveSummary? = null
  private var userTurn: UserTurn? = null
  private var assistantTurn: AssistantTurn? = null
  private var discardUntilTurnEnd = false
  private val turns = mutableListOf<LiveTurn>()
  private var userCount = 0
  private var assistantCount = 0
  private val pendingTexts = ArrayDeque<String>()

  // ── l'audio ──────────────────────────────────────────────────────────────────────────────────────────────────
  /** I ms accodati all'altoparlante dall'apertura, tolti quelli buttati: con [LiveAudioIo.playedMillis] dice cosa si e' sentito. */
  private var queuedMillis = 0L
  private var resampler: LiveResampler? = null
  private val outSpec = PcmSpec(GeminiLiveProtocol.OUTPUT_RATE)

  // ── i consumi ────────────────────────────────────────────────────────────────────────────────────────────────
  private var audioInMillis = 0L
  private var audioOutMillis = 0L
  private var reported = false

  /** La stima dai secondi della parte prima del primo `usageMetadata` per tipo: resta nel conto, cosi' non scende. */
  private var estimatedBase = 0L
  private var audioInTokens = 0L
  private var audioOutTokens = 0L
  private var textInTokens = 0L
  private var textOutTokens = 0L
  private var lastUsage = LiveUsage()

  // ── gli strumenti ────────────────────────────────────────────────────────────────────────────────────────────
  private val toolJobs = LinkedHashMap<String, ToolJob>()

  private class UserTurn(val id: String, val startedAt: Long) {
    val text = StringBuilder()
  }

  private class Chunk(val text: String, val startMillis: Long?, val endMillis: Long?)

  private class AssistantTurn(val id: String, val startedAt: Long) {
    val text = StringBuilder()
    val chunks = mutableListOf<Chunk>()
    var audioStartQueued: Long? = null
    var receivedMillis = 0L
  }

  private enum class ToolPhase { Queued, Running, AwaitingTap, Done, Cancelled }

  private class ToolJob(val id: String, val name: String, val handleAtCall: String?) {
    var phase = ToolPhase.Queued
    var running: Deferred<LiveToolReply>? = null
    var waiter: Job? = null
    var outcome: Deferred<ToolOutput>? = null
    var tapped: Deferred<Boolean>? = null

    /** L'azione e' stata fatta (una risposta [LiveToolReply.Done]). */
    var ran = false
    var resultText = ""

    /** La `toolResponse` e' partita sul canale. */
    var responded = false

    /** Il servizio ripreso non conosce piu' questa chiamata: l'esito va al modello come testo. */
    var orphaned = false

    /** Finito senza canale: da dire al modello alla ripresa. */
    var pendingReport = false
    var reported = false
  }

  private class Established(val socket: LiveSocket, val model: String, val skipped: List<Pair<String, String>>)

  private enum class Trigger { GoAway, Dropped, Resume }

  private sealed interface ResumeResult {
    class Ok(val socket: LiveSocket) : ResumeResult
    class Fatal(val error: AiError) : ResumeResult
    data object Transient : ResumeResult
  }

  // ═════════════════════════════════════════════════════════════════════════════════════════════════════════════
  // Apertura
  // ═════════════════════════════════════════════════════════════════════════════════════════════════════════════

  suspend fun start() = withContext(dispatcher) {
    startedAt = clock()
    val report = try {
      audio.open(PcmSpec(GeminiLiveProtocol.INPUT_RATE), outSpec, config.route)
    } catch (e: CancellationException) {
      scope.cancel()
      throw e
    } catch (e: Exception) {
      scope.cancel()
      throw LiveOpenException(LiveRefusal.AudioUnavailable(e.message ?: e::class.java.simpleName))
    }
    log("live: audio aperto, eco=${report.echo}, ingresso=${report.inputRate} Hz, uscita=${report.route}")
    var ready: Established? = null
    val opened = try {
      establish(config.models, resumeHandle = null, fallback = true, checkPrice = true).also {
        ready = it
        sendInitialContext(it.socket, it.model)
      }
    } catch (e: Throwable) {
      // Annullata o fallita: niente resta aperto, ne' il canale ne' l'audio.
      ready?.socket?.close(1000)
      connecting?.close(1000)
      audio.close()
      scope.cancel()
      if (e is LiveOpenException || e is CancellationException) throw e
      throw LiveOpenException(LiveRefusal.Service(AiError.Network("rete", e)))
    }
    model = opened.model
    opened.skipped.forEach { (from, to) -> emit(LiveEvent.Warning(LiveWarning.ModelFallback(from, to))) }
    if (report.echo == EchoCancel.None) emit(LiveEvent.Warning(LiveWarning.NoEchoCanceller))
    attach(opened.socket)
    stateFlow.value = LiveState.Listening
    startMicrophone()
    startTimer()
    log("live: sessione aperta, modello=$model")
  }

  /**
   * Apre un canale pronto (`setupComplete` ricevuto). Prova [models] in ordine ma passa al successivo solo per «modello
   * inesistente»; all'apertura ([checkPrice]) un modello senza un prezzo valido la ferma. Nelle riprese il prezzo non si
   * ricontrolla: e' stato accettato all'apertura.
   */
  private suspend fun establish(models: List<String>, resumeHandle: String?, fallback: Boolean, checkPrice: Boolean): Established {
    val skipped = mutableListOf<Pair<String, String>>()
    var index = 0
    while (index < models.size) {
      val candidate = models[index]
      if (checkPrice) tariffs.valid(candidate, clock()) ?: throw LiveOpenException(LiveRefusal.NoPrice(candidate))
      when (val attempt = attempt(candidate, resumeHandle)) {
        is GeminiAttempt.Ready -> return Established(attempt.socket, candidate, skipped)
        GeminiAttempt.ModelMissing -> {
          log("live: modello inesistente, ${if (fallback && index + 1 < models.size) "provo il successivo" else "nessuna riserva"}")
          if (!fallback || index + 1 >= models.size) {
            throw LiveOpenException(LiveRefusal.Service(AiError.BadRequest(404, "modello dal vivo non disponibile", BadReason.MODEL_UNAVAILABLE)))
          }
          skipped += candidate to models[index + 1]
          index++
        }
        GeminiAttempt.HeaderRejected -> {
          if (useToken) throw LiveOpenException(LiveRefusal.Service(AiError.Unauthorized("credenziali rifiutate", 401)))
          log("live: la chiave nell'intestazione non e' accettata, passo al token effimero")
          useToken = true
        }
        is GeminiAttempt.Failed -> throw LiveOpenException(LiveRefusal.Service(attempt.error))
      }
    }
    throw LiveOpenException(LiveRefusal.Service(AiError.BadRequest(404, "nessun modello dal vivo", BadReason.MODEL_UNAVAILABLE)))
  }

  /** L'indirizzo e le intestazioni: la chiave in `x-goog-api-key`, o un token effimero (riusato nelle riprese). */
  private suspend fun credentials(fresh: Boolean): Pair<String, Map<String, String>> {
    if (!useToken) return GeminiLiveProtocol.URL to mapOf("x-goog-api-key" to key.reveal())
    val reuse = token?.takeIf { !fresh && clock() - tokenAt < TOKEN_REUSE_MILLIS }
    val current = reuse ?: options.tokens.mint(key).also {
      token = it
      tokenAt = clock()
    }
    return GeminiLiveProtocol.URL_CONSTRAINED to mapOf("Authorization" to "Token $current")
  }

  /**
   * Un tentativo: connessione, `setup`, attesa di `setupComplete`, tutto entro [LiveOptions.setupTimeoutMillis]. Un canale
   * che non diventa pronto si chiude sempre, anche se la coroutine viene annullata a meta'.
   */
  private suspend fun attempt(candidate: String, resumeHandle: String?): GeminiAttempt {
    val (url, headers) = try {
      credentials(fresh = resumeHandle == null)
    } catch (e: CancellationException) {
      throw e
    } catch (e: AiError) {
      return GeminiAttempt.Failed(e)
    } catch (e: IOException) {
      return GeminiAttempt.Failed(AiError.Network("rete", e))
    }
    val holder = arrayOfNulls<LiveSocket>(1)
    try {
      val outcome = withTimeoutOrNull(options.setupTimeoutMillis) { openAndSetup(url, headers, candidate, resumeHandle, holder) }
      val opened = holder[0]
      if (outcome == null) {
        opened?.close(1000)
        return GeminiAttempt.Failed(AiError.Timeout("nessun setupComplete"))
      }
      if (outcome !is GeminiAttempt.Ready) opened?.close(1000)
      return outcome
    } catch (e: CancellationException) {
      holder[0]?.close(1000)
      throw e
    } finally {
      if (connecting === holder[0]) connecting = null
    }
  }

  private suspend fun openAndSetup(
    url: String,
    headers: Map<String, String>,
    candidate: String,
    resumeHandle: String?,
    holder: Array<LiveSocket?>,
  ): GeminiAttempt {
    val opened = try {
      options.transport.connect(url, headers)
    } catch (e: CancellationException) {
      throw e
    } catch (e: LiveHandshakeException) {
      log("live: apertura rifiutata, http=${e.httpCode}")
      return GeminiLiveErrors.classifyOpening(null, e.httpCode, e.body)
    } catch (e: IOException) {
      return GeminiAttempt.Failed(AiError.Network("rete", e))
    }
    holder[0] = opened
    connecting = opened
    val initialHistory = resumeHandle == null && GeminiLiveProtocol.wantsHistoryConfig(candidate) &&
      GeminiLiveProtocol.contextTurns(config.context).isNotEmpty()
    try {
      opened.send(GeminiLiveProtocol.setup(config, candidate, resumeHandle, initialHistory))
    } catch (e: IOException) {
      return GeminiAttempt.Failed(AiError.Network("rete", e))
    }
    // Fino a setupComplete il cliente non manda altro (il riferimento lo chiede); i messaggi prima si ignorano.
    while (true) {
      val text = opened.receive()
      if (text == null) {
        log("live: chiuso prima del setup, codice=${opened.closeCode}")
        return GeminiLiveErrors.classifyOpening(opened.closeCode ?: 1006, null, opened.closeReason)
      }
      val message = parse(text) ?: continue
      if (message["setupComplete"] != null) return GeminiAttempt.Ready(opened)
      (message["sessionResumptionUpdate"] as? JsonObject)?.let(::onResumption)
    }
  }

  /**
   * La chat da cui si parte, prima del microfono. Sui modelli che vogliono `historyConfig` (3.8 e 3.1) chiude la storia con
   * `turnComplete: true` (il servizio non risponde: «This initial history will not trigger a model call»); sugli altri la
   * aggiunge senza chiudere il turno. Da confermare col servizio vero.
   */
  private suspend fun sendInitialContext(target: LiveSocket, model: String): Boolean {
    val turns = GeminiLiveProtocol.contextTurns(config.context)
    if (turns.isEmpty()) return true
    return try {
      target.send(GeminiLiveProtocol.clientText(turns, turnComplete = GeminiLiveProtocol.wantsHistoryConfig(model)))
      true
    } catch (e: IOException) {
      // La caduta la vede il lettore.
      false
    }
  }

  /** Il canale nuovo prende il posto del vecchio, che si chiude se e' ancora aperto. */
  private fun attach(fresh: LiveSocket) {
    val previous = socket
    socket = fresh
    if (previous != null && previous !== fresh) previous.close(1000, "ripresa")
    scope.launch { receiveLoop(fresh) }
  }

  private suspend fun receiveLoop(opened: LiveSocket) {
    while (true) {
      val text = opened.receive() ?: break
      if (opened !== socket) continue // un canale vecchio che finisce di parlare dopo la ripresa
      handle(text)
    }
    if (opened === socket && !ended && paused == null) onDropped(opened)
  }

  // ═════════════════════════════════════════════════════════════════════════════════════════════════════════════
  // Messaggi del servizio
  // ═════════════════════════════════════════════════════════════════════════════════════════════════════════════

  private suspend fun handle(text: String) {
    val message = parse(text) ?: run { log("live: messaggio illeggibile"); return }
    (message["serverContent"] as? JsonObject)?.let { onServerContent(it) }
    (message["toolCall"] as? JsonObject)?.let { onToolCall(it) }
    (message["toolCallCancellation"] as? JsonObject)?.let { onToolCancellation(it) }
    (message["sessionResumptionUpdate"] as? JsonObject)?.let { onResumption(it) }
    (message["goAway"] as? JsonObject)?.let { onGoAway(it) }
    (message["voiceActivity"] as? JsonObject)?.let { onVoiceActivity(it) }
    (message["usageMetadata"] as? JsonObject)?.let { onUsage(it) }
  }

  private fun onServerContent(content: JsonObject) {
    (content["inputTranscription"] as? JsonObject)?.let { onHeard(it["text"].string().orEmpty(), interim = false) }
    (content["interimInputTranscription"] as? JsonObject)?.let { onHeard(it["text"].string().orEmpty(), interim = true) }
    val parts = (content["modelTurn"] as? JsonObject)?.get("parts") as? JsonArray
    GeminiLiveProtocol.audioParts(parts).forEach { data -> GeminiLiveProtocol.decodeAudio(data)?.let { onAudio(it) } }
    (content["outputTranscription"] as? JsonObject)?.let { t ->
      onSaid(t["text"].string().orEmpty(), GeminiLiveProtocol.durationMillis(t["startOffset"].string()), GeminiLiveProtocol.durationMillis(t["endOffset"].string()))
    }
    if (content.flag("interrupted")) onServerInterrupted()
    if (content.flag("turnComplete")) onTurnComplete()
  }

  /**
   * La trascrizione di chi parla. Arriva «indipendente dagli altri messaggi, senza un ordine garantito»: anche dopo il primo
   * audio di Aria. Per questo il turno della persona resta aperto finche' quello di Aria non si chiude (o finche' il
   * servizio non dice che la persona ha ricominciato a parlare) e nella chat va sempre prima della risposta.
   */
  private fun onHeard(text: String, interim: Boolean) {
    if (text.isEmpty() || !config.transcripts) return
    val turn = userTurn ?: UserTurn("u${++userCount}", clock()).also { userTurn = it }
    if (interim) {
      emit(LiveEvent.Heard(turn.id, turn.text.toString() + text, final = false))
    } else {
      turn.text.append(text)
      emit(LiveEvent.Heard(turn.id, turn.text.toString(), final = false))
    }
  }

  private fun onAudio(pcm: ByteArray) {
    if (discardUntilTurnEnd || paused != null) return
    val turn = currentAssistant()
    if (turn.audioStartQueued == null) turn.audioStartQueued = queuedMillis
    val ms = outSpec.millisOf(pcm.size)
    turn.receivedMillis += ms
    audioOutMillis += ms
    queuedMillis += ms
    audio.play(pcm)
    if (stateFlow.value !is LiveState.UsingTools && !reconnecting) stateFlow.value = LiveState.Speaking
  }

  private fun onSaid(text: String, startMillis: Long?, endMillis: Long?) {
    if (discardUntilTurnEnd || text.isEmpty()) return
    val turn = currentAssistant()
    turn.text.append(text)
    turn.chunks += Chunk(text, startMillis, endMillis)
    if (config.transcripts) emit(LiveEvent.Said(turn.id, turn.text.toString(), final = false))
  }

  private fun currentAssistant(): AssistantTurn =
    assistantTurn ?: AssistantTurn("a${++assistantCount}", clock()).also { assistantTurn = it }

  /** Il servizio ha sentito parlare sopra Aria: la coda si svuota **in questo giro**, prima di leggere altro. */
  private fun onServerInterrupted() {
    discardUntilTurnEnd = false
    closeAssistantTurnHeard()
    if (stateFlow.value !is LiveState.UsingTools) stateFlow.value = LiveState.Listening
  }

  /** Il turno della persona, poi quello di Aria tagliato a quello che si e' sentito. */
  private fun closeAssistantTurnHeard() {
    finishUserTurn()
    assistantTurn?.let { cut(it) }
    assistantTurn = null
  }

  /** Svuota l'altoparlante e chiude il turno di Aria con la parte sentita (un turno senza parole sentite non si salva). */
  private fun cut(turn: AssistantTurn) {
    val played = audio.flush()
    val start = turn.audioStartQueued ?: played
    val heardMillis = (played - start).coerceIn(0, turn.receivedMillis)
    queuedMillis = played
    val timed = turn.chunks.isNotEmpty() && turn.chunks.all { it.endMillis != null }
    val heard = when {
      heardMillis >= turn.receivedMillis && turn.receivedMillis > 0 -> turn.text.toString().trim()
      timed -> {
        val base = turn.chunks.first().startMillis ?: 0L
        turn.chunks.takeWhile { it.endMillis!! - base <= heardMillis }.joinToString("") { it.text }.trim()
      }
      else -> proportional(turn.text.toString(), heardMillis, turn.receivedMillis)
    }
    log("live: interrotta dopo $heardMillis ms su ${turn.receivedMillis}, esatto=$timed")
    emit(LiveEvent.Interrupted(turn.id, heard, heardMillis, exact = timed))
    if (heard.isNotEmpty()) turns += LiveTurn(turn.id, LiveWho.Assistant, heard, interrupted = true, startedAt = turn.startedAt)
  }

  private fun onTurnComplete() {
    discardUntilTurnEnd = false
    finishUserTurn()
    assistantTurn?.let { turn ->
      val text = turn.text.toString().trim()
      if (config.transcripts) emit(LiveEvent.Said(turn.id, text, final = true))
      if (text.isNotEmpty()) turns += LiveTurn(turn.id, LiveWho.Assistant, text, interrupted = false, startedAt = turn.startedAt)
    }
    assistantTurn = null
    if (!reported) emitUsage()
    if (stateFlow.value !is LiveState.UsingTools && paused == null && !ended && !reconnecting) stateFlow.value = LiveState.Listening
    deliverPendingTexts()
  }

  private fun finishUserTurn() {
    val turn = userTurn ?: return
    userTurn = null
    val text = turn.text.toString().trim()
    if (text.isEmpty()) return
    if (config.transcripts) emit(LiveEvent.Heard(turn.id, text, final = true))
    turns += LiveTurn(turn.id, LiveWho.User, text, interrupted = false, startedAt = turn.startedAt)
  }

  private fun onVoiceActivity(activity: JsonObject) {
    when (activity["type"].string()) {
      "ACTIVITY_END" -> if (stateFlow.value == LiveState.Listening) stateFlow.value = LiveState.Thinking
      // La persona ricomincia a parlare mentre Aria risponde: quello che dice e' un turno nuovo.
      "ACTIVITY_START" -> if (assistantTurn != null) finishUserTurn()
    }
  }

  private fun onResumption(update: JsonObject) {
    val newHandle = update["newHandle"].string()
    if (update.flag("resumable") && !newHandle.isNullOrEmpty()) handle = newHandle
  }

  // ═════════════════════════════════════════════════════════════════════════════════════════════════════════════
  // Strumenti
  // ═════════════════════════════════════════════════════════════════════════════════════════════════════════════

  private fun onToolCall(call: JsonObject) {
    val calls = call["functionCalls"].asArray().mapNotNull { it as? JsonObject }.mapNotNull { fc ->
      val id = fc["id"].string() ?: return@mapNotNull null
      val name = fc["name"].string() ?: return@mapNotNull null
      Triple(id, name, fc["args"] as? JsonObject ?: JsonObject(emptyMap()))
    }
    if (calls.isEmpty()) return
    calls.forEach { (id, name, _) -> toolJobs[id] = ToolJob(id, name, handle) }
    stateFlow.value = LiveState.UsingTools(calls.map { it.second })
    // In ordine, uno alla volta: una cancellazione che arriva prima che uno strumento parta lo ferma davvero.
    scope.launch {
      var sentToModel = false
      for ((id, name, args) in calls) {
        val job = toolJobs[id] ?: continue
        if (job.phase != ToolPhase.Queued) continue
        job.phase = ToolPhase.Running
        emit(LiveEvent.ToolStarted(id, name))
        val running = scope.async {
          withTimeout(config.toolTimeoutMillis) {
            handler.run(LiveToolCall(id, name, args, ToolExecution("live-$sessionId-$id")))
          }
        }
        job.running = running
        val reply = try {
          running.await()
        } catch (e: CancellationException) {
          if (ended) return@launch
          if (job.phase == ToolPhase.Cancelled) continue
          // Il tetto del tempo (TimeoutCancellationException) o un annullamento dall'esterno.
          LiveToolReply.Refused("lo strumento non ha risposto in tempo")
        } catch (e: Exception) {
          log("live: strumento in errore (${e::class.java.simpleName})")
          LiveToolReply.Refused("lo strumento non ha funzionato")
        }
        if (job.phase == ToolPhase.Cancelled) continue
        if (answer(job, reply)) sentToModel = true
      }
      if (!ended && !reconnecting && paused == null && stateFlow.value is LiveState.UsingTools && runningTools().isEmpty()) {
        stateFlow.value = if (sentToModel) LiveState.Thinking else currentActivity()
      }
    }
  }

  private fun runningTools(): List<ToolJob> = toolJobs.values.filter { it.phase == ToolPhase.Queued || it.phase == ToolPhase.Running }

  /** Restituisce vero se qualcosa e' partito verso il modello (cosi' lo stato puo' passare a [LiveState.Thinking]). */
  private suspend fun answer(job: ToolJob, reply: LiveToolReply): Boolean {
    val scheduling = if (job.name in config.asyncTools) "WHEN_IDLE" else null
    return when (reply) {
      is LiveToolReply.Done -> {
        job.phase = ToolPhase.Done
        job.ran = true
        job.resultText = reply.output.text
        deliverResult(job, buildJsonObject { put("output", reply.output.text) }, scheduling)
      }
      is LiveToolReply.Refused -> {
        job.phase = ToolPhase.Done
        job.resultText = "non fatto: ${reply.reasonForModel}"
        deliverResult(job, buildJsonObject { put("error", reply.reasonForModel) }, scheduling)
      }
      is LiveToolReply.AwaitingTap -> {
        job.phase = ToolPhase.AwaitingTap
        job.outcome = reply.outcome
        job.tapped = reply.tapped
        var sent = false
        // Subito: il modello sa che deve aspettare il tocco, e lo dice. L'esito vero arriva dopo, come testo del cliente.
        if (socket != null && !job.orphaned && !reconnecting) {
          sendToolResponse(
            job,
            buildJsonObject {
              put("stato", "in_attesa_di_conferma")
              put("conferma", reply.prompt.title)
              put("istruzioni", "Di' che l'azione e' sullo schermo e aspetta il tocco su Conferma: un si' a voce non basta.")
            },
            scheduling,
          )
          sent = true
        }
        job.waiter = scope.launch {
          val output = try {
            awaitConfirmed(job, reply)
          } catch (e: CancellationException) {
            // Fermata l'attesa (annullata dal servizio, fine della sessione): niente da dire. Annullato l'esito dall'app: non fatto.
            if (!currentCoroutineContext().isActive || job.phase != ToolPhase.AwaitingTap) throw e
            LiveTools.notDone("confirmation_cancelled", "la conferma e' stata annullata: non fatto")
          } catch (e: Exception) {
            LiveTools.notDone("tool_error", "lo strumento non ha funzionato: non fatto")
          }
          if (job.phase != ToolPhase.AwaitingTap) return@launch
          job.phase = ToolPhase.Done
          pendingTexts += "Esito della conferma di «${job.name}» (chiamata ${job.id}): ${output.text.take(MAX_TOOL_TEXT)}"
          deliverPendingTexts()
        }
        sent
      }
    }
  }

  /**
   * L'esito di una conferma. La finestra ([LiveSessionConfig.confirmTimeoutMillis]) copre **l'attesa del tocco**; dopo un
   * si' l'azione non si annulla mai, e se non finisce entro [LiveSessionConfig.toolTimeoutMillis] il modello sente che
   * l'esito non e' noto, non «non fatto».
   */
  private suspend fun awaitConfirmed(job: ToolJob, reply: LiveToolReply.AwaitingTap): ToolOutput {
    val tapped = reply.tapped
    if (tapped != null) {
      val yes = withTimeoutOrNull(config.confirmTimeoutMillis + TAP_GRACE_MILLIS) { tapped.await() }
      if (yes == null) {
        reply.outcome.cancel()
        return LiveTools.notDone("confirmation_timeout", "nessun tocco in tempo: ho lasciato perdere, non fatto")
      }
      return withTimeoutOrNull(config.toolTimeoutMillis) { reply.outcome.await() } ?: unknownOutcome()
    }
    return withTimeoutOrNull(config.confirmTimeoutMillis + config.toolTimeoutMillis) { reply.outcome.await() } ?: unknownOutcome()
  }

  private fun unknownOutcome(): ToolOutput {
    val text = "esito non arrivato in tempo: non so se e' stato fatto, non dire che e' fatto ne' che non lo e'"
    return ToolOutput(text, result = ToolResultDetails(ToolOutcome.UNCERTAIN))
  }

  /** Vero se la persona ha gia' toccato Conferma: da li' l'azione e' sua, e non si annulla. */
  @OptIn(ExperimentalCoroutinesApi::class)
  private fun confirmed(job: ToolJob): Boolean = job.tapped?.let { it.isCompleted && !it.isCancelled && runCatching { it.getCompleted() }.getOrNull() == true } == true

  /** Senza canale, o per una chiamata che il servizio ripreso non conosce, l'esito non e' una `toolResponse`. */
  private suspend fun deliverResult(job: ToolJob, response: JsonObject, scheduling: String?): Boolean {
    if (socket == null || job.orphaned || reconnecting) {
      if (job.ran) {
        if (socket == null || reconnecting) {
          job.pendingReport = true
        } else {
          reportOrphan(job)
          return deliverPendingTexts()
        }
      }
      return false
    }
    sendToolResponse(job, response, scheduling)
    job.responded = true
    return true
  }

  /** L'azione e' stata fatta ma il servizio non lo sa: glielo si dice come testo, e l'app lo sa da [LiveEvent.ToolOrphaned]. */
  private fun reportOrphan(job: ToolJob) {
    job.reported = true
    job.pendingReport = false
    pendingTexts += "Mentre la connessione si riapriva hai chiamato «${job.name}» (chiamata ${job.id}): e' gia' stato fatto, " +
      "non rifarlo. Esito: ${job.resultText.take(MAX_TOOL_TEXT)}"
    emit(LiveEvent.ToolOrphaned(job.id, job.name))
  }

  /**
   * Dopo una ripresa dalla maniglia [resumedHandle]: le chiamate fatte dopo quella maniglia il servizio non le conosce piu'
   * (a strumenti in corso la sessione «non e' riprendibile»). Quelle finite si dicono al modello, quelle ancora in corso
   * risponderanno come testo.
   */
  private fun recoverTools(resumedHandle: String?) {
    for (job in toolJobs.values) {
      if (job.phase == ToolPhase.Cancelled || job.reported) continue
      val afterHandle = resumedHandle == null || job.handleAtCall == resumedHandle
      when {
        job.pendingReport -> reportOrphan(job)
        job.phase == ToolPhase.Done && job.ran && job.responded && afterHandle -> reportOrphan(job)
        job.phase != ToolPhase.Done && afterHandle -> job.orphaned = true
      }
    }
  }

  private suspend fun sendToolResponse(job: ToolJob, response: JsonObject, scheduling: String?) {
    send(GeminiLiveProtocol.toolResponse(job.id, job.name, response, scheduling))
  }

  /** Gli esiti si dicono quando Aria ha finito, e solo su un canale pronto: un testo mentre parla la interromperebbe. */
  private fun deliverPendingTexts(): Boolean {
    if (pendingTexts.isEmpty() || assistantTurn != null || ended || paused != null || socket == null || reconnecting) return false
    val texts = pendingTexts.toList()
    pendingTexts.clear()
    scope.launch {
      send(GeminiLiveProtocol.clientText(texts.map { "user" to it }, turnComplete = true))
      if (stateFlow.value == LiveState.Listening) stateFlow.value = LiveState.Thinking
    }
    return true
  }

  private fun onToolCancellation(cancellation: JsonObject) {
    cancellation["ids"].asArray().mapNotNull { it.string() }.forEach { id ->
      val job = toolJobs[id]
      val alreadyRan = when (job?.phase) {
        null -> false
        ToolPhase.Queued -> false
        ToolPhase.AwaitingTap -> if (confirmed(job)) {
          // Confermata: l'azione e' in corso o fatta. Non si annulla, e l'esito arrivera' al modello lo stesso.
          emit(LiveEvent.ToolCancelled(id, alreadyRan = true))
          return@forEach
        } else {
          job.waiter?.cancel()
          job.outcome?.cancel()
          false
        }
        ToolPhase.Running -> {
          job.running?.cancel()
          true
        }
        ToolPhase.Done -> true
        ToolPhase.Cancelled -> return@forEach
      }
      job?.phase = ToolPhase.Cancelled
      emit(LiveEvent.ToolCancelled(id, alreadyRan))
    }
    if (runningTools().isEmpty() && stateFlow.value is LiveState.UsingTools) stateFlow.value = LiveState.Listening
  }

  // ═════════════════════════════════════════════════════════════════════════════════════════════════════════════
  // Ripresa: una sola macchina
  // ═════════════════════════════════════════════════════════════════════════════════════════════════════════════

  /** Il servizio chiudera' fra poco: si riprende subito, e il canale vecchio resta finche' il nuovo non e' pronto. */
  private fun onGoAway(goAway: JsonObject) {
    val left = GeminiLiveProtocol.durationMillis(goAway["timeLeft"].string())
    log("live: goAway, restano ${left ?: "?"} ms")
    requestResume(Trigger.GoAway)
  }

  private fun onDropped(dropped: LiveSocket) {
    val code = dropped.closeCode
    val reason = dropped.closeReason
    log("live: canale chiuso dal servizio, codice=$code")
    socket = null
    // Una ripresa e' gia' in corso (il goAway): e' lei a portare la sessione sul canale nuovo. Nessuna seconda.
    if (resumeJob?.isActive == true) return
    if (code == 1000) {
      end(LiveEnd.ServerClosed)
      return
    }
    if (!GeminiLiveErrors.transient(code, reason)) {
      fail(GeminiLiveErrors.error(code, null, reason))
      return
    }
    requestResume(Trigger.Dropped)
  }

  /** L'unico ingresso delle riprese: se ce n'e' gia' una viva, e' quella. */
  private fun requestResume(trigger: Trigger): Job {
    resumeJob?.takeIf { it.isActive }?.let { return it }
    if (ended) return Job().apply { complete() }
    reconnecting = true
    bufferMic = trigger == Trigger.GoAway
    val job = scope.launch(start = CoroutineStart.LAZY) { runResume(trigger) }
    resumeJob = job
    job.start()
    return job
  }

  private suspend fun runResume(trigger: Trigger) {
    val self = currentCoroutineContext()[Job]!!
    try {
      if (trigger == Trigger.GoAway) {
        val resumedHandle = handle
        when (val result = tryResume(resumedHandle)) {
          is ResumeResult.Ok -> {
            if (ended || paused != null) {
              result.socket.close(1000)
              return
            }
            finishResume(result.socket, resumedHandle, self)
            return
          }
          is ResumeResult.Fatal -> {
            if (ended || paused != null) return
            fail(result.error)
            return
          }
          ResumeResult.Transient -> {
            if (ended || paused != null) return
            // Il nuovo non e' venuto su (forse la sessione doppia sulla stessa maniglia): si chiude il vecchio e si riprova.
            log("live: ripresa dopo goAway non riuscita, chiudo il canale vecchio")
            val old = socket
            socket = null
            old?.close(1000, "ripresa")
          }
        }
      }
      // Da qui la conversazione e' ferma: l'audio di questo tempo si perde, e il turno di Aria si chiude con quello sentito.
      bufferMic = false
      pendingMic.clear()
      closeAssistantTurnHeard()
      for ((index, wait) in options.reconnectDelaysMillis.withIndex()) {
        if (ended || paused != null) return
        stateFlow.value = LiveState.Reconnecting(index + 1)
        delay(if (trigger == Trigger.Resume && index == 0) 0 else wait)
        if (ended || paused != null) return
        val resumedHandle = handle
        when (val result = tryResume(resumedHandle)) {
          is ResumeResult.Ok -> {
            if (ended || paused != null) {
              result.socket.close(1000)
              return
            }
            finishResume(result.socket, resumedHandle, self)
            return
          }
          is ResumeResult.Fatal -> {
            if (ended || paused != null) return
            fail(result.error)
            return
          }
          ResumeResult.Transient -> log("live: tentativo ${index + 1} non riuscito")
        }
      }
      if (ended || paused != null) return
      emit(LiveEvent.Failed(AiError.Network("connessione persa: ${options.reconnectDelaysMillis.size} tentativi non riusciti")))
      end(LiveEnd.Network)
    } finally {
      if (resumeJob === self) {
        resumeJob = null
        reconnecting = false
        bufferMic = false
      }
    }
  }

  private suspend fun tryResume(resumedHandle: String?): ResumeResult = try {
    ResumeResult.Ok(establish(listOf(model), resumedHandle, fallback = false, checkPrice = false).socket)
  } catch (e: CancellationException) {
    throw e
  } catch (e: LiveOpenException) {
    val error = (e.reason as? LiveRefusal.Service)?.error
    if (error == null || GeminiLiveErrors.transient(error)) ResumeResult.Transient else ResumeResult.Fatal(error)
  } catch (e: Exception) {
    log("live: ripresa non riuscita (${e::class.java.simpleName})")
    ResumeResult.Transient
  }

  private suspend fun finishResume(fresh: LiveSocket, resumedHandle: String?, self: Job) {
    var broken = false
    connecting = fresh
    try {
      // Senza maniglia la sessione e' nuova: la chat iniziale di nuovo, prima di attaccare il canale.
      if (resumedHandle == null && !sendInitialContext(fresh, model)) broken = true
      // Il microfono tenuto in coda parte prima di quello nuovo, in ordine, ancora prima di attaccare il canale.
      while (!broken && pendingMic.isNotEmpty()) {
        if (ended || paused != null) {
          fresh.close(1000)
          return
        }
        val frame = pendingMic.removeFirst()
        try {
          fresh.send(frame)
        } catch (e: IOException) {
          broken = true
        }
      }
    } catch (e: CancellationException) {
      fresh.close(1000)
      throw e
    } finally {
      if (connecting === fresh) connecting = null
    }
    if (ended || paused != null) {
      fresh.close(1000)
      return
    }
    // Da qui niente piu' sospensioni: si libera la macchina prima di attach(fresh), cosi' una caduta o un nuovo goAway
    // sul canale nuovo possono avviare la prossima ripresa.
    if (resumeJob === self) resumeJob = null
    bufferMic = false
    reconnecting = false
    attach(fresh)
    if (broken || fresh.closeCode != null) {
      pendingMic.clear()
      if (fresh.closeCode == null) fresh.close(1006, "rete")
      return
    }
    recoverTools(resumedHandle)
    stateFlow.value = currentActivity()
    emit(LiveEvent.Warning(LiveWarning.Resumed))
    deliverPendingTexts()
  }

  /** Lo stato vero dopo una ripresa: dagli strumenti ancora in corso, non da quello di prima della caduta. */
  private fun currentActivity(): LiveState {
    val running = runningTools()
    return when {
      running.isNotEmpty() -> LiveState.UsingTools(running.map { it.name })
      assistantTurn != null -> LiveState.Speaking
      else -> LiveState.Listening
    }
  }

  private fun fail(error: AiError) {
    log("live: errore ${error::class.java.simpleName}, http=${error.httpCode}")
    emit(LiveEvent.Failed(error))
    end(LiveEnd.Error)
  }

  // ═════════════════════════════════════════════════════════════════════════════════════════════════════════════
  // Microfono, tempo, consumi
  // ═════════════════════════════════════════════════════════════════════════════════════════════════════════════

  private fun startMicrophone() {
    scope.launch {
      audio.frames.collect { frame ->
        if (ended) return@collect
        inLevel = LivePcm.level(frame.pcm)
        if (paused != null) return@collect
        val samples = if (muted) ShortArray(frame.pcm.size / 2) else LivePcm.toShorts(frame.pcm)
        val converter = resampler?.takeIf { it.rateFrom == frame.sampleRate }
          ?: LiveResampler(frame.sampleRate, GeminiLiveProtocol.INPUT_RATE).also { resampler = it }
        val pcm16k = LivePcm.toBytes(converter.process(samples))
        audioInMillis += frame.millis
        if (pcm16k.isEmpty()) return@collect
        val message = GeminiLiveProtocol.audio(pcm16k)
        if (reconnecting || socket == null) {
          // Solo durante la ripresa da goAway si tiene una coda breve (circa 2 s) da mandare dopo; altrimenti si perde.
          if (bufferMic) {
            pendingMic.addLast(message)
            while (pendingMic.size > MAX_PENDING_FRAMES) pendingMic.removeFirst()
          }
        } else {
          send(message)
        }
      }
    }
  }

  private fun startTimer() {
    scope.launch {
      val warnAt = (config.maxDurationMillis - config.warnBeforeEndMillis).coerceAtLeast(0)
      delay(warnAt)
      if (config.warnBeforeEndMillis > 0) emit(LiveEvent.Warning(LiveWarning.EndingSoon(config.maxDurationMillis - warnAt)))
      delay(config.maxDurationMillis - warnAt)
      end(LiveEnd.TimeLimit)
    }
  }

  private fun onUsage(metadata: JsonObject) {
    var any = false
    var dAudioIn = 0L
    var dAudioOut = 0L
    var dTextIn = 0L
    var dTextOut = 0L
    // Anche gli strumenti (Google Search) pesano in entrata: `toolUsePromptTokensDetails`.
    for ((field, isPrompt) in listOf("promptTokensDetails" to true, "toolUsePromptTokensDetails" to true, "responseTokensDetails" to false)) {
      metadata[field].asArray().mapNotNull { it as? JsonObject }.forEach { detail ->
        val count = (detail["tokenCount"] as? JsonPrimitive)?.longOrNull?.coerceAtLeast(0) ?: return@forEach
        any = true
        when (detail["modality"].string()) {
          "AUDIO" -> if (isPrompt) dAudioIn += count else dAudioOut += count
          "TEXT" -> if (isPrompt) dTextIn += count else dTextOut += count
        }
      }
    }
    // Il ragionamento si paga come il testo in uscita.
    (metadata["thoughtsTokenCount"] as? JsonPrimitive)?.longOrNull?.let { dTextOut += it.coerceAtLeast(0); any = true }
    if (!any) return // solo i totali: non si sa per tipo, resta la stima dai secondi
    if (!reported) {
      // La parte di prima, stimata dai secondi, resta nel conto: il costo non torna indietro.
      estimatedBase = tariff()?.let { LiveCosts.cost(it, LiveUsage(audioInMillis, audioOutMillis)) } ?: 0
      reported = true
    }
    audioInTokens += dAudioIn
    audioOutTokens += dAudioOut
    textInTokens += dTextIn
    textOutTokens += dTextOut
    emitUsage()
  }

  private fun tariff(): LiveTariff? = tariffs.tariffs.firstOrNull { it.model == model }

  private fun currentUsage(): LiveUsage {
    val tariff = tariff()
    return if (reported) {
      val tokens = LiveUsage(audioInMillis, audioOutMillis, audioInTokens, audioOutTokens, textInTokens, textOutTokens, null, LiveCertainty.REPORTED)
      tokens.copy(cost = tariff?.let { LiveCosts.plus(estimatedBase, LiveCosts.cost(it, tokens)) })
    } else {
      val estimated = LiveUsage(audioInMillis, audioOutMillis, certainty = LiveCertainty.ESTIMATED)
      estimated.copy(cost = tariff?.let { LiveCosts.cost(it, estimated) })
    }
  }

  private fun emitUsage() {
    val total = currentUsage()
    val previous = lastUsage
    fun d(a: Long?, b: Long?): Long? = if (a == null) null else (a - (b ?: 0)).coerceAtLeast(0)
    val delta = LiveUsage(
      audioInMillis = (total.audioInMillis - previous.audioInMillis).coerceAtLeast(0),
      audioOutMillis = (total.audioOutMillis - previous.audioOutMillis).coerceAtLeast(0),
      audioInTokens = d(total.audioInTokens, previous.audioInTokens),
      audioOutTokens = d(total.audioOutTokens, previous.audioOutTokens),
      textInTokens = d(total.textInTokens, previous.textInTokens),
      textOutTokens = d(total.textOutTokens, previous.textOutTokens),
      cost = total.cost?.let { (it - (previous.cost ?: 0)).coerceAtLeast(0) },
      certainty = total.certainty,
    )
    lastUsage = total
    emit(LiveEvent.Usage(delta, total))
  }

  // ═════════════════════════════════════════════════════════════════════════════════════════════════════════════
  // Comandi dall'app
  // ═════════════════════════════════════════════════════════════════════════════════════════════════════════════

  override fun setMuted(muted: Boolean) {
    this.muted = muted
  }

  override fun interrupt() {
    scope.launch {
      if (assistantTurn == null) {
        // Il turno e' gia' chiuso ma l'altoparlante puo' avere ancora una coda: si svuota lo stesso.
        queuedMillis = audio.flush()
        return@launch
      }
      closeAssistantTurnHeard()
      // Il resto del turno che il servizio sta ancora mandando si butta, finche' non dice interrupted o turnComplete.
      discardUntilTurnEnd = true
      if (stateFlow.value !is LiveState.UsingTools) stateFlow.value = LiveState.Listening
      // Un messaggio del cliente ferma la generazione in corso; turnComplete falso: niente risposta nuova.
      send(GeminiLiveProtocol.clientText(listOf("user" to TAP_INTERRUPT), turnComplete = false))
    }
  }

  override fun setRoute(route: LiveRoute) {
    scope.launch { audio.setRoute(route) }
  }

  override fun activity(start: Boolean) {
    if (config.vad != LiveVad.Client) return
    scope.launch { send(GeminiLiveProtocol.activity(start)) }
  }

  override suspend fun pause(reason: LivePause) = withContext(dispatcher) {
    if (ended || paused != null) return@withContext
    paused = reason
    // Una ripresa in corso si ferma qui: il suo canale in apertura si chiude, e niente torna in ascolto durante la pausa.
    resumeJob?.cancel()
    resumeJob = null
    connecting?.close(1000)
    reconnecting = false
    bufferMic = false
    pendingMic.clear()
    // Aria zitta: il turno in corso si taglia a quello che si e' sentito, e una coda rimasta si svuota comunque.
    if (assistantTurn != null) closeAssistantTurnHeard() else queuedMillis = audio.flush()
    // La pausa chiude il canale pulito: il servizio chiuderebbe da se' dopo 120 s senza niente. La maniglia vale 2 ore.
    val old = socket
    socket = null
    old?.close(1000, "pausa")
    stateFlow.value = LiveState.Paused(reason)
    log("live: pausa ($reason)")
  }

  override suspend fun resume() = withContext(dispatcher) {
    if (ended || paused == null) return@withContext
    paused = null
    requestResume(Trigger.Resume).join()
  }

  override suspend fun close(reason: LiveEnd): LiveSummary = withContext(dispatcher) { end(reason) }

  /** Un'apertura annullata dopo che il canale era pronto: si chiude tutto senza aspettare l'esecutore. */
  fun abandon() {
    ended = true
    socket?.close(1000, "annullato")
    connecting?.close(1000, "annullato")
    runCatching { audio.close() }
    eventChannel.close()
    scope.cancel()
  }

  private fun end(reason: LiveEnd): LiveSummary {
    summary?.let { return it }
    ended = true
    closeAssistantTurnHeard()
    toolJobs.values.forEach { job ->
      job.waiter?.cancel()
      job.running?.cancel()
      // Un'azione gia' confermata non si interrompe: e' dell'app.
      if (!confirmed(job)) job.outcome?.cancel()
    }
    val old = socket
    socket = null
    old?.close(1000, "fine")
    connecting?.close(1000, "fine")
    connecting = null
    runCatching { audio.close() }
    val result = LiveSummary(clock() - startedAt, currentUsage(), turns.toList(), reason, model)
    summary = result
    stateFlow.value = LiveState.Ended(reason)
    log("live: fine ($reason) dopo ${result.durationMillis} ms")
    eventChannel.close()
    scope.cancel()
    return result
  }

  private suspend fun send(text: String) {
    val target = socket ?: return
    try {
      target.send(text)
    } catch (e: IOException) {
      // La caduta la vede il lettore, che chiude il canale e riprova.
    }
  }

  private fun emit(event: LiveEvent) {
    eventChannel.trySend(event)
  }

  override fun toString(): String = "GeminiLiveSession(model=$model, state=${stateFlow.value})"

  private companion object {
    /** Circa 2 s di fotogrammi da 20 ms. */
    const val MAX_PENDING_FRAMES = 100
    const val MAX_TOOL_TEXT = 2_400
    const val EVENT_CAPACITY = 4_096

    /** Un margine sulla finestra della conferma, perche' il cancello dell'app decida prima della sessione. */
    const val TAP_GRACE_MILLIS = 1_000L

    /** Il token effimero vale 30 minuti: le riprese lo riusano finche' ne ha meno di 25. */
    const val TOKEN_REUSE_MILLIS = 25 * 60_000L
    const val TAP_INTERRUPT = "[L'utente ti ha interrotta toccando lo schermo: fermati e ascolta.]"

    fun parse(text: String): JsonObject? = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()

    fun JsonObject.flag(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true

    /**
     * Il taglio in proporzione: la parte del testo pari ai ms sentiti sul totale ricevuto, arrotondata alla parola prima.
     */
    fun proportional(text: String, heardMillis: Long, totalMillis: Long): String {
      if (totalMillis <= 0 || heardMillis <= 0) return ""
      val n = (text.length.toLong() * heardMillis / totalMillis).toInt().coerceIn(0, text.length)
      if (n >= text.length) return text.trim()
      val head = text.substring(0, n)
      val cut = if (text[n].isWhitespace()) head else head.substring(0, head.lastIndexOf(' ').coerceAtLeast(0))
      return cut.trim()
    }
  }
}

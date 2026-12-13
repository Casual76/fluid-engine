package dev.antigravity.fluidengine.ai.live

import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.orchestrator.AiConfirmationGate
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ToolSpec
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonObject

/**
 * P-65a · **Un servizio che sa parlare dal vivo**: una conversazione a voce continua, interrompibile parlando. La v1 ne ha
 * uno, Gemini Live; l'interfaccia non sa di Gemini, cosi' un altro servizio entra dopo senza
 * toccare l'app.
 *
 * Non si costruisce a mano: lo da' [LiveProviders.availability], che contiene il cancello DC-26 («Solo modelli gratuiti»),
 * o il finto delle prove (`FakeLiveVoiceProvider` nei testFixtures).
 */
interface LiveVoiceProvider {
  val provider: ProviderId

  /**
   * Apre la sessione e torna quando il servizio ha detto «pronto» (`setupComplete`): l'audio e' aperto, il microfono
   * manda, lo stato e' [LiveState.Listening]. Prova i modelli di [LiveSessionConfig.models] nell'ordine, ma passa al
   * successivo **solo** se il servizio risponde «modello inesistente» (e lo segnala con [LiveWarning.ModelFallback]).
   *
   * @throws LiveOpenException col motivo ([LiveRefusal]): il listino senza un prezzo valido per il modello, l'audio che non
   *   si apre, la chiave rifiutata, la rete. In quel caso l'audio e' gia' chiuso.
   */
  suspend fun open(config: LiveSessionConfig, audio: LiveAudioIo, tools: LiveToolHandler): LiveSession
}

/**
 * Come aprire una sessione. [models] e' l'ordine che da' l'app (dalla sua configurazione remota): il primo di serie, poi
 * le riserve. Niente qui e' scritto per Gemini: il dialetto lo traduce il servizio.
 *
 * Il `toString` non contiene il prompt, la chat ne' gli strumenti: solo i modelli e i numeri (§ 8, niente testo nei
 * registri).
 */
data class LiveSessionConfig(
  /** Gli id dei modelli dal vivo, nell'ordine in cui provarli («gemini-4-live», poi «gemini-3.8-live»). Almeno uno. */
  val models: List<String>,
  /** Il prompt di Aria, con le regole del telefono bloccato quando servono. */
  val systemInstruction: String,
  /** La chat da cui parte, gia' accorciata dall'app: entra come contesto senza far rispondere il modello. Solo il testo. */
  val context: List<Message> = emptyList(),
  /** La lingua della voce e della trascrizione (BCP-47). */
  val language: String = "it-IT",
  /** La voce: null = quella di serie del modello. */
  val voice: String? = null,
  /** Gli strumenti che il modello puo' chiamare, nel formato neutro di engine-ai. */
  val tools: List<ToolSpec> = emptyList(),
  /**
   * I nomi degli strumenti che girano **senza fermare** la conversazione (Gemini `NON_BLOCKING`). Gli altri sono
   * dichiarati sincroni (`BLOCKING`): Aria aspetta la risposta e la dice. Con il ragionamento al minimo (di serie) vanno
   * tutti e due.
   */
  val asyncTools: Set<String> = emptySet(),
  /** La trascrizione di chi parla e di Aria (gli eventi [LiveEvent.Heard] e [LiveEvent.Said]). */
  val transcripts: Boolean = true,
  /**
   * I tempi per parola nella trascrizione di Aria (`wordTimestamp`): con quelli il taglio all'interruzione e' esatto. **Spento
   * di serie**: la documentazione non dice se valga per l'uscita, e un parametro non accettato chiude la sessione (1007).
   */
  val wordTimestamps: Boolean = false,
  val vad: LiveVad = LiveVad.Server(),
  /** La finestra scorrevole del contesto: senza, Gemini chiude le sessioni solo audio a 15 minuti. Resta accesa. */
  val compression: Boolean = true,
  /** Google Search del servizio: solo dove l'app accende gia' la ricerca di Gemini. */
  val googleSearch: Boolean = false,
  /** Il tetto dell'app (non del servizio): a questo punto la sessione si chiude con [LiveEnd.TimeLimit]. */
  val maxDurationMillis: Long = 30 * 60_000L,
  /** Quanto prima del tetto arriva [LiveWarning.EndingSoon]. */
  val warnBeforeEndMillis: Long = 60_000L,
  /** Quanto aspettare il tocco di una [LiveToolReply.AwaitingTap] prima di dire al modello «ho lasciato perdere». */
  val confirmTimeoutMillis: Long = AiConfirmationGate.DEFAULT_TIMEOUT_MILLIS,
  /** Il tetto di un [LiveToolHandler.run] che non chiede conferme. */
  val toolTimeoutMillis: Long = 30_000L,
  /** L'uscita audio di partenza. */
  val route: LiveRoute = LiveRoute.Speaker,
) {
  init {
    require(models.isNotEmpty() && models.all { it.isNotBlank() }) { "serve almeno un modello dal vivo" }
    require(maxDurationMillis > 0 && warnBeforeEndMillis >= 0)
  }

  override fun toString(): String =
    "LiveSessionConfig(models=$models, prompt=${systemInstruction.length} caratteri, context=${context.size}, " +
      "tools=${tools.size}, async=${asyncTools.size}, language=$language, vad=$vad, compression=$compression, " +
      "maxDurationMillis=$maxDurationMillis)"
}

enum class LiveSensitivity { High, Low }

/** Chi decide che la persona ha smesso di parlare. */
sealed interface LiveVad {
  /** Il VAD del servizio: chi parla sopra Aria la interrompe (`START_OF_ACTIVITY_INTERRUPTS`). */
  data class Server(
    val startSensitivity: LiveSensitivity = LiveSensitivity.High,
    val endSensitivity: LiveSensitivity = LiveSensitivity.High,
    /** Il servizio consiglia 500–800 ms: meno spezza le frasi, piu' allunga l'attesa. */
    val silenceMillis: Int = 700,
    val prefixPaddingMillis: Int = 300,
  ) : LiveVad

  /** Il silenzio lo decide il telefono: l'app chiama [LiveSession.activity] all'inizio e alla fine. Per il mezzo duplex. */
  data object Client : LiveVad
}

/** La sessione aperta. Gli stati e gli eventi non portano mai audio; il testo solo negli eventi della trascrizione. */
interface LiveSession {
  /** Il modello davvero aperto: il primo di [LiveSessionConfig.models], o una riserva. */
  val model: String
  val state: StateFlow<LiveState>

  /**
   * Gli eventi, nell'ordine. **Un solo raccoglitore**: non si perdono quelli arrivati prima che si cominci a raccogliere
   * (il ripiego del modello, l'assenza della cancellazione dell'eco), e il flusso finisce quando la sessione finisce. La
   * coda tiene gli ultimi 4096: un raccoglitore che non legge perde i piu' vecchi invece di far crescere la memoria.
   */
  val events: Flow<LiveEvent>

  /** 0–1, la voce di chi parla, dai fotogrammi del microfono. Si legge nel ciclo dei fotogrammi: nessuna ricomposizione. */
  val inputLevel: () -> Float

  /** 0–1, la voce di Aria, da quello che l'audio sta suonando ([LiveAudioIo.outputLevel]): guida il fascio di P-78. */
  val outputLevel: () -> Float

  /** Chiude il microfono senza chiudere la sessione: al servizio va silenzio (§ 10, i 120 s). */
  fun setMuted(muted: Boolean)

  /** Il tocco sulla Perla: Aria si zittisce subito, come quando le si parla sopra. */
  fun interrupt()

  /** Altoparlante, auricolare, cuffie. */
  fun setRoute(route: LiveRoute)

  /** Solo con [LiveVad.Client]: la persona comincia ([start] vero) o smette di parlare. */
  fun activity(start: Boolean)

  /** Una chiamata, la perdita del focus: microfono chiuso, Aria zitta, connessione chiusa pulita (la maniglia resta). */
  suspend fun pause(reason: LivePause)

  /** Riprende dopo [pause] con la maniglia di ripresa. */
  suspend fun resume()

  /** Chiude tutto (audio compreso) e restituisce il riepilogo. Una seconda chiamata restituisce lo stesso. */
  suspend fun close(reason: LiveEnd = LiveEnd.User): LiveSummary
}

sealed interface LiveState {
  data object Connecting : LiveState
  data object Listening : LiveState

  /** Fra la fine della voce (o la risposta a uno strumento) e il primo audio di Aria. */
  data object Thinking : LiveState

  /** Aria parla: la Perla e' in `Answering`, col fascio di P-78 guidato da [LiveSession.outputLevel]. */
  data object Speaking : LiveState
  data class UsingTools(val names: List<String>) : LiveState
  data class Reconnecting(val attempt: Int) : LiveState
  data class Paused(val reason: LivePause) : LiveState
  data class Ended(val reason: LiveEnd) : LiveState
}

sealed interface LiveEvent {
  /** La trascrizione di chi parla; [final] quando il turno e' chiuso. */
  data class Heard(val turnId: String, val text: String, val final: Boolean) : LiveEvent {
    override fun toString(): String = "Heard($turnId, ${text.length} caratteri, final=$final)"
  }

  /** Quello che Aria ha detto finora nel turno; [final] quando il turno e' chiuso. */
  data class Said(val turnId: String, val text: String, val final: Boolean) : LiveEvent {
    override fun toString(): String = "Said($turnId, ${text.length} caratteri, final=$final)"
  }

  /**
   * Aria interrotta: [heardText] e' solo quello che e' uscito dall'altoparlante. [exact] vero se il taglio viene dai tempi per
   * parola del servizio; falso se e' in proporzione ai ms suonati (arrotondato alla parola prima).
   */
  data class Interrupted(val turnId: String, val heardText: String, val playedMillis: Long, val exact: Boolean) : LiveEvent {
    override fun toString(): String = "Interrupted($turnId, ${heardText.length} caratteri, playedMillis=$playedMillis, exact=$exact)"
  }

  data class ToolStarted(val callId: String, val name: String) : LiveEvent

  /** Il servizio ha annullato una chiamata: [alreadyRan] vero se lo strumento era gia' partito (la card resta con Annulla). */
  data class ToolCancelled(val callId: String, val alreadyRan: Boolean) : LiveEvent

  /**
   * Uno strumento e' finito mentre la connessione si riapriva, o prima di una ripresa da una maniglia presa prima della
   * chiamata: il servizio ripreso non conosce piu' quella chiamata. L'azione **e' stata fatta**: l'engine l'ha detto al
   * modello come testo del cliente («non rifarla»), e l'app tiene la sua card con Annulla invece di ripeterla.
   */
  data class ToolOrphaned(val callId: String, val name: String) : LiveEvent
  data class Usage(val delta: LiveUsage, val total: LiveUsage) : LiveEvent
  data class Warning(val kind: LiveWarning) : LiveEvent

  /** Gli [AiError] di engine-ai: la chiave sbagliata, il 429, il modello ritirato, la rete. */
  data class Failed(val error: AiError) : LiveEvent {
    override fun toString(): String = "Failed(${error::class.simpleName}, http=${error.httpCode})"
  }
}

sealed interface LiveWarning {
  /** Manca [millisLeft] al tetto di [LiveSessionConfig.maxDurationMillis]. */
  data class EndingSoon(val millisLeft: Long) : LiveWarning

  /** L'audio non ha la cancellazione dell'eco ([EchoCancel.None]): con l'altoparlante, il mezzo duplex (§ 4.4). */
  data object NoEchoCanceller : LiveWarning

  /** La connessione e' stata riaperta con la maniglia (dopo `goAway`, una rete caduta o una pausa). */
  data object Resumed : LiveWarning

  /** [from] non esiste per il servizio: si e' aperto [to], nella stessa apertura. */
  data class ModelFallback(val from: String, val to: String) : LiveWarning
}

enum class LiveCertainty {
  /** I token per tipo li ha detti il servizio (`usageMetadata`). */
  REPORTED,

  /** Il servizio non li ha detti: stima dai secondi mandati e ricevuti. */
  ESTIMATED,
}

/**
 * I consumi. Il costo e' in **micro-unita'** della valuta del listino (5_000 = 0,005 $), mai in virgola mobile; null se il
 * listino non ha il modello.
 */
data class LiveUsage(
  val audioInMillis: Long = 0,
  val audioOutMillis: Long = 0,
  val audioInTokens: Long? = null,
  val audioOutTokens: Long? = null,
  val textInTokens: Long? = null,
  val textOutTokens: Long? = null,
  val cost: Long? = null,
  val certainty: LiveCertainty = LiveCertainty.ESTIMATED,
)

enum class LiveWho { User, Assistant }

/** Un turno della conversazione, per la chat salvata. [text] di Aria interrotta e' solo la parte sentita. */
data class LiveTurn(val id: String, val who: LiveWho, val text: String, val interrupted: Boolean, val startedAt: Long) {
  override fun toString(): String = "LiveTurn($id, $who, ${text.length} caratteri, interrupted=$interrupted)"
}

data class LiveSummary(
  val durationMillis: Long,
  val usage: LiveUsage,
  val turns: List<LiveTurn>,
  val end: LiveEnd,
  val model: String,
)

/** L'app esegue gli strumenti (con le sue regole: conferme, impostazioni, telefono bloccato); l'engine fa il giro col servizio. */
fun interface LiveToolHandler {
  suspend fun run(call: LiveToolCall): LiveToolReply
}

data class LiveToolCall(val callId: String, val name: String, val args: JsonObject, val execution: ToolExecution) {
  override fun toString(): String = "LiveToolCall($callId, $name, ${args.size} argomenti)"
}

sealed interface LiveToolReply {
  data class Done(val output: ToolOutput) : LiveToolReply

  /**
   * L'azione aspetta un tocco: l'engine risponde subito al modello «in attesa di conferma» (e Aria lo dice), poi, quando
   * [outcome] arriva e Aria ha finito di parlare, gli manda l'esito vero. Un «sì» a voce non conta: decide [outcome].
   * Si costruisce di solito con [LiveTools.awaitingTap], sopra il cancello delle conferme dell'app.
   */
  data class AwaitingTap(
    val prompt: ConfirmationText,
    val outcome: Deferred<ToolOutput>,
    /**
     * Vero al tocco su Conferma, falso a un no o allo scadere. Con questo la sessione misura solo l'attesa del tocco
     * ([LiveSessionConfig.confirmTimeoutMillis]) e, dopo un si', aspetta l'azione senza mai annullarla. Null: la sessione
     * aspetta [outcome] per la conferma piu' [LiveSessionConfig.toolTimeoutMillis], e allo scadere dice al modello che
     * l'esito non e' noto (non «non fatto»).
     */
    val tapped: Deferred<Boolean>? = null,
  ) : LiveToolReply

  /** Lo strumento non si fa (il telefono bloccato, un'impostazione): [reasonForModel] e' la frase per il modello. */
  data class Refused(val reasonForModel: String) : LiveToolReply
}

enum class LiveRoute { Speaker, Earpiece, WiredHeadset, Bluetooth }

enum class LivePause { Call, FocusLoss, App }

enum class LiveEnd {
  /** Termina, o l'app che chiude. */
  User,

  /** Il tetto di [LiveSessionConfig.maxDurationMillis]. */
  TimeLimit,

  /** La rete caduta e i tre tentativi falliti. */
  Network,

  /** Un errore del servizio (la chiave, il 429, una richiesta rifiutata): prima c'e' [LiveEvent.Failed]. */
  Error,

  /** Il servizio ha chiuso senza un errore. */
  ServerClosed,
}

/** Perche' la voce dal vivo non si apre: il tasto spento dice questo. */
sealed interface LiveRefusal {
  /** DC-26: con «Solo modelli gratuiti» acceso si apre solo Gemini Live. */
  data class FreeOnly(val provider: ProviderId) : LiveRefusal

  /** Il servizio non ha una voce dal vivo nell'engine. */
  data class NotLive(val provider: ProviderId) : LiveRefusal

  /** La catena trascrizione → modello → voce, coi gratuiti: esclusa (DC-17/DC-26). */
  data object FreeOnlyChain : LiveRefusal

  /** Nessuna chiave per il servizio. */
  data object NoKey : LiveRefusal

  /** Il listino non ha un prezzo valido (assente o scaduto) per [model]: «Non so quanto costa adesso». */
  data class NoPrice(val model: String) : LiveRefusal

  /** L'audio non si e' aperto (il permesso, il dispositivo). */
  data class AudioUnavailable(val message: String) : LiveRefusal

  /** Il servizio ha rifiutato o non si e' raggiunto: chiave, modello, 429, rete. */
  data class Service(val error: AiError) : LiveRefusal {
    override fun toString(): String = "Service(${error::class.simpleName}, http=${error.httpCode})"
  }
}

class LiveOpenException(val reason: LiveRefusal) : Exception("voce dal vivo non aperta: $reason")

/** Il risultato del cancello: un servizio pronto da aprire, o il motivo per cui non c'e'. */
sealed interface LiveAvailability {
  data class Ready(val provider: LiveVoiceProvider) : LiveAvailability
  data class Closed(val reason: LiveRefusal) : LiveAvailability
}

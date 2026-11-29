package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.BadReason
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.Usage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** Una chiamata a un tool, com'e' andata. */
data class ToolTrace(val name: String, val millis: Long, val ok: Boolean, val chars: Int, val result: dev.antigravity.fluidengine.ai.tools.ToolResultDetails? = null)

/**
 * Un modello che ha risposto davvero in una domanda (1.29.0): quale provider, a quale livello, quale modello.
 *
 * Dalla 4.0 (F9.10j) [model] e' quello che **il servizio dice** di aver usato, se e' un altro da quello chiesto: dietro un
 * router (`openrouter/free`, che sceglie un gratuito a ogni richiesta) e' il modello vero, e [requested] e' il router. Senza
 * router, o se il servizio non lo dice, [model] e' quello chiesto e [requested] e' null.
 */
data class ModelUse(val provider: ProviderId, val tier: ModelTier, val model: String, val requested: String? = null)

/**
 * Un modello di servizio che il fornitore ha detto sparito (4.0, F9.10j): un 404, o il suo «model not found /
 * decommissioned». Sono i modelli che la domanda puo' saltare senza cambiare chi risponde: quello del router e quello del
 * riassunto della storia (il livello [ModelTier.ROUTER], o quello di `AiOrchestratorConfig.historySummaryTier`).
 *
 * [discovered] vero: il fornitore l'ha detto in questa domanda, che e' andata avanti col ripiego. Falso: l'aveva detto una
 * domanda di prima della stessa sessione ([AiDiagnosticsLog.unavailableModels]) e questa non l'ha chiamato. [replacement]
 * e' il modello che fa le sue veci da qui in poi (il router di serie dell'engine per quel fornitore), null se il suo lavoro
 * si salta.
 */
data class ModelGone(
  val provider: ProviderId,
  val tier: ModelTier,
  val model: String,
  val replacement: String?,
  val discovered: Boolean,
) {
  /** La riga per il registro, in italiano come il resto della diagnostica dell'engine. */
  val line: String
    get() {
      val what = "${provider.label}, ${tierName(tier)}: $model non c'e' piu'"
      val next = replacement?.let { "al suo posto $it" } ?: "si salta"
      return if (discovered) "$what (l'ha detto il servizio): d'ora in poi $next" else "$what: $next"
    }

  /** Il lavoro di quel livello: il router e il riassunto stanno sul piccolo; sugli altri c'e' solo il riassunto. */
  private fun tierName(tier: ModelTier): String = when (tier) {
    ModelTier.ROUTER -> "router e riassunto"
    ModelTier.CHAT -> "riassunto sul modello della chat"
    ModelTier.DEEP -> "riassunto sul modello profondo"
  }
}

/**
 * Cosa e' successo a un servizio, in termini che si dicono all'utente (2.8.0): perche' si e' passati
 * a un altro ([ProviderSwitch]), o perche' la domanda e' finita li' (`AssistantFailure.reason`).
 */
enum class SwitchReason {
  RATE_LIMITED,
  SERVER,
  TIMEOUT,
  NETWORK,
  TOOL_USE_FAILED,
  MODEL_UNAVAILABLE,
  CONTEXT_TOO_LONG,

  /** Un 400 che non si sa leggere meglio. */
  BAD_REQUEST,

  /** Il modello ha chiuso senza scrivere niente (fine dei token, chiamata malformata). */
  EMPTY_ANSWER,

  /** Una risposta che non si capisce. */
  PARSE,
  ;

  companion object {
    /** Il perche' di un errore; null per quelli che non riguardano il servizio (chiave, contenuto bloccato, altro). */
    fun of(error: Throwable?): SwitchReason? = when (error) {
      is AiError.RateLimited -> RATE_LIMITED
      is AiError.Server -> SERVER
      is AiError.Timeout -> TIMEOUT
      is AiError.Network -> NETWORK
      is AiError.Parse -> PARSE
      is AiError.BadRequest -> when (error.reason) {
        BadReason.TOOL_USE_FAILED -> TOOL_USE_FAILED
        BadReason.MODEL_UNAVAILABLE -> MODEL_UNAVAILABLE
        BadReason.CONTEXT_TOO_LONG -> CONTEXT_TOO_LONG
        BadReason.GENERIC -> BAD_REQUEST
        BadReason.BLOCKED -> null
      }
      else -> null
    }
  }
}

/** Un cambio di servizio a meta' domanda (2.8.0): da chi, a chi, e perche'. */
data class ProviderSwitch(val from: ProviderId, val to: ProviderId, val reason: SwitchReason)

/** Una domanda intera, per la pagina Diagnostica: chi ha risposto, con cosa, quanto e' costata. */
data class AiRequestLog(
  val startedAtMillis: Long,
  val question: String,
  val mode: AskMode,
  val provider: ProviderId,
  /** Il modello di chat con cui si e' partiti. */
  val model: String,
  val switchedTo: List<ProviderId>,
  val groups: List<String>,
  val classifierUsed: Boolean,
  val tools: List<ToolTrace>,
  val steps: Int,
  val usage: Usage?,
  val durationMillis: Long,
  val outcome: String,
  val error: String?,
  val rateLimit: RateLimitInfo?,
  val waitedSeconds: Int,
  /** Il livello piu' alto raggiunto e i modelli usati per ciascuno. */
  val tierReached: ModelTier = ModelTier.CHAT,
  val models: Map<ModelTier, String> = emptyMap(),
  /**
   * Tutti i modelli che hanno risposto, nell'ordine in cui l'hanno fatto (1.29.0), senza ripetere
   * un modello che risponde due giri di fila. [models] tiene una voce per livello, quindi un
   * cambio di provider sovrascrive il profondo di prima: "Gemini pro, poi il profondo di
   * OpenRouter" li' si legge come "il profondo di OpenRouter". Qui no.
   */
  val modelsUsed: List<ModelUse> = emptyList(),
  /**
   * I cambi di servizio, in ordine e col loro perche' (2.8.0). [switchedTo] dice solo dove si e'
   * andati; qui c'e' anche da dove e per cosa, che e' la frase che la card vuole dire.
   */
  val switches: List<ProviderSwitch> = emptyList(),
  /**
   * Le chiamate ai fornitori fatte in fila per questa domanda (4.0, F9.10a): il router, ogni giro, ogni riprova dopo un
   * errore o uno stream rotto. Non conta le riprove dentro un adattatore (un campo tolto dopo un 400). Ogni chiamata
   * rimanda il prompt e aspetta il primo pezzo: e' il primo numero che decide quanto aspetta l'utente.
   */
  val calls: Int = 0,
  /**
   * Dall'inizio della domanda al primo pezzo della risposta mostrato all'utente, nel giro che ha risposto (4.0, F9.10a).
   * Null se la risposta non e' passata da uno stato `Answering` (non succede, ma un log costruito a mano puo' non saperlo).
   */
  val firstTextMillis: Long? = null,
  /**
   * Quanti scambi questa domanda ha messo nel riassunto dei turni vecchi (4.0, F9.10e): 0 quasi sempre; piu' di 0 quando la
   * storia non stava piu' nella sua parte della finestra, e allora una delle [calls] e' quella del riassunto.
   */
  val summarized: Int = 0,
  /**
   * I modelli di servizio che questa domanda ha trovato spariti, o che ha saltato perche' spariti in una domanda di prima
   * (4.0, F9.10j): una voce per modello, con la sua riga ([ModelGone.line]). Vuota quasi sempre.
   */
  val modelsGone: List<ModelGone> = emptyList(),
)

/**
 * Le ultime dieci domande, in memoria: nessun contenuto sopravvive alla chiusura dell'app.
 *
 * Dalla 4.0 (F9.10j) tiene anche la memoria della sessione dei modelli spariti ([unavailableModels]), che l'orchestratore
 * consulta prima di chiamare il router o il riassunto. Sta qui perche' e' l'oggetto che l'app tiene per tutta la sessione e
 * passa a ogni orchestratore: PampAI ne costruisce uno a domanda, e una memoria dentro l'orchestratore durerebbe una
 * domanda sola.
 */
class AiDiagnosticsLog(private val capacity: Int = 10) {
  private val state = MutableStateFlow<List<AiRequestLog>>(emptyList())
  val entries: StateFlow<List<AiRequestLog>> = state

  private val gone = MutableStateFlow<Map<ProviderId, Set<String>>>(emptyMap())

  /**
   * I modelli che un fornitore ha detto spariti in questa sessione (4.0, F9.10j), per fornitore. Solo in memoria, come
   * `AiKeyVerifier.unavailable`: al riavvio dell'app un modello tornato disponibile si riprova. [clear] non la svuota: e'
   * lo stato dell'engine, non la lista delle domande.
   */
  val unavailableModels: StateFlow<Map<ProviderId, Set<String>>> = gone

  /** Segna [model] di [provider] come sparito per la sessione; vero se non lo era gia'. */
  fun markUnavailable(provider: ProviderId, model: String): Boolean {
    var added = false
    gone.update { now ->
      val models = now[provider].orEmpty()
      added = model !in models
      if (added) now + (provider to models + model) else now
    }
    return added
  }

  /** Vero se [provider] ha detto, in questa sessione, che [model] non c'e' piu'. */
  fun isUnavailable(provider: ProviderId, model: String): Boolean = model in gone.value[provider].orEmpty()

  /** Per provider: cio' che gli header hanno detto l'ultima volta sui limiti. */
  private val limits = MutableStateFlow<Map<ProviderId, RateLimitInfo>>(emptyMap())
  val rateLimits: StateFlow<Map<ProviderId, RateLimitInfo>> = limits

  fun add(log: AiRequestLog) {
    state.value = (listOf(log) + state.value).take(capacity)
  }

  fun rateLimit(provider: ProviderId, info: RateLimitInfo) {
    if (info == RateLimitInfo.EMPTY) return
    limits.value = limits.value + (provider to info)
  }

  fun clear() {
    state.value = emptyList()
  }
}

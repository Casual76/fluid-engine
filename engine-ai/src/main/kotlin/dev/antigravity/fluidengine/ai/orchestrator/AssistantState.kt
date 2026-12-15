package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.Usage
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep

/** Quanto forte si sta sentendo, e se in questo istante e' parlato: la materia dell'aureola. */
data class MicLevel(val level: Float = 0f, val speaking: Boolean = false)

/** Come e' arrivata la domanda: decide se la risposta va anche letta ad alta voce. */
enum class AskMode { VOICE, TEXT }

/**
 * Un chip sotto la risposta: il modello scrive `[[id]]` o `[[id:valore]]`, la card lo rende
 * toccabile. L'engine non sa cosa siano gli id: l'app li dichiara al modello nel prompt e li
 * filtra con `AskInput.chipFilter`, poi li traduce in una pagina, un posto, un dettaglio.
 */
data class AnswerChip(val id: String, val value: String? = null)

/**
 * Perche' e' andata male, in termini che la UI sa tradurre in una frase. Dalla 2.8.0 anche
 * [MODEL_UNAVAILABLE] (il modello scelto non c'e' piu' e non c'era un altro servizio a cui passare)
 * e [CONTEXT_TOO_LONG] (la domanda non ci stava nemmeno con la storia accorciata): in coda, perche'
 * un'app che avesse salvato un ordinale non ne veda cambiare nessuno.
 */
enum class FailureKind { NO_KEYS, UNAUTHORIZED, RATE_LIMITED, NETWORK, TIMEOUT, BLOCKED, PROVIDER, MICROPHONE, TRANSCRIPTION, UNKNOWN, MODEL_UNAVAILABLE, CONTEXT_TOO_LONG }

/**
 * Un'azione che aspetta il si' dell'utente: solo le parole con cui mostrarla. L'oggetto vero
 * dell'azione lo tiene l'app, che e' l'unica a sapere cosa sia.
 */
data class PendingConfirmation(val id: Long, val title: String, val detail: String?)

/**
 * Lo stato dell'assistente, uno solo per volta: la UI lo osserva e disegna aureola, card e
 * stati leggibili. Le stringhe non stanno qui (le chiavi si', le parole le mette la UI).
 */
sealed interface AssistantState {
  data object Idle : AssistantState

  /**
   * In ascolto. Il livello del microfono **non** sta qui: cambiava cinquanta volte al secondo e
   * ricomponeva tutto l'overlay a ogni frame audio (facendo ripartire, fra l'altro, gli effetti che
   * fermavano la voce di sistema). Sta in un flusso a parte, che legge solo l'aureola.
   */
  data class Listening(val elapsedMillis: Long) : AssistantState

  data object Transcribing : AssistantState

  /** Nessun parlato: la card lo dice e si chiude da sola. */
  data object HeardNothing : AssistantState

  data class Classifying(val question: String, val provider: ProviderId) : AssistantState

  /**
   * Il giro dei tool. [statusKey] e' la chiave del testo di stato: lo `statusKey` di un gruppo,
   * "thinking", "more_tools"; [statusExtra] quante chiamate in parallelo; [tier] con quale
   * livello di modello si sta lavorando (la UI puo' dire "puo' volerci un po'" sul profondo).
   */
  @ConsistentCopyVisibility
  data class Working private constructor(
    val question: String,
    val step: Int,
    val maxSteps: Int,
    val statusKey: String,
    val statusExtra: Int,
    val provider: ProviderId,
    val tier: ModelTier,
    /** Nome della prima chiamata del giro, se si stanno eseguendo strumenti. */
    val toolName: String?,
    /**
     * R39 · P-94 · La sequenza del ragionamento della domanda **fin qui**, nell'ordine: i pensieri del modello divisi in
     * passi (per titolo in grassetto, per paragrafo, per giro fra uno strumento e l'altro: [AiStatusPhrases.thoughtSteps]) e
     * uno strumento per passo. Si da' cosi' com'e' a `FluidAssistantReasoning(steps = reasoning, working = true)`: non serve
     * `AiStatusStep.append`. Vuota con un servizio che non manda pensieri e prima del primo strumento. A lavoro finito la
     * sequenza intera sta in [Done.reasoning] (da `AskResult.reasoning`). I pensieri non sono la risposta: mai nella
     * storia, nei titoli, nella memoria o nei registri.
     */
    val reasoning: List<AiStatusStep>,
  ) : AssistantState {
    constructor(
      question: String,
      step: Int,
      maxSteps: Int,
      statusKey: String,
      statusExtra: Int,
      provider: ProviderId,
      tier: ModelTier = ModelTier.CHAT,
    ) : this(question, step, maxSteps, statusKey, statusExtra, provider, tier, null, emptyList())

    // Conserva copy e copy$default usati dai binari compilati prima di toolName (la sequenza resta com'era).
    fun copy(
      question: String = this.question,
      step: Int = this.step,
      maxSteps: Int = this.maxSteps,
      statusKey: String = this.statusKey,
      statusExtra: Int = this.statusExtra,
      provider: ProviderId = this.provider,
      tier: ModelTier = this.tier,
    ): Working = Working(question, step, maxSteps, statusKey, statusExtra, provider, tier, toolName, reasoning)

    /**
     * R39 · P-94 · Il pensiero che il modello sta scrivendo adesso, se c'e': l'ultimo passo di [reasoning] mentre si pensa
     * (non mentre girano gli strumenti). E' quello che la riga di stato mostra al posto della frase fissa
     * (`toAiStatusStep`). Null con un servizio che non manda pensieri.
     */
    val currentThought: AiStatusStep?
      get() = reasoning.lastOrNull()?.takeIf { toolName == null && statusKey == ThinkingKey && it.thinking && it.hasThought }

    internal companion object {
      const val ThinkingKey = "thinking"

      fun forTool(
        question: String, step: Int, maxSteps: Int, statusKey: String, statusExtra: Int,
        provider: ProviderId, tier: ModelTier, toolName: String?, reasoning: List<AiStatusStep> = emptyList(),
      ): Working = Working(question, step, maxSteps, statusKey, statusExtra, provider, tier, toolName, reasoning)

      /** Un giro in cui il modello pensa, con la sequenza fin qui (R39, P-94). */
      fun thinking(
        question: String, step: Int, maxSteps: Int, provider: ProviderId, tier: ModelTier, reasoning: List<AiStatusStep>,
      ): Working = Working(question, step, maxSteps, ThinkingKey, 0, provider, tier, null, reasoning)
    }
  }

  data class WaitingRateLimit(val question: String, val provider: ProviderId, val secondsLeft: Int) : AssistantState

  /** Si passa a un altro servizio; [reason] dice perche' (2.8.0), cosi' la card puo' dirlo ("Groq e' al limite"). */
  data class SwitchingProvider(val question: String, val from: ProviderId, val to: ProviderId, val reason: SwitchReason? = null) : AssistantState

  data class Answering(val question: String, val partial: String, val provider: ProviderId, val tier: ModelTier = ModelTier.CHAT) : AssistantState

  /** Un'azione con conferma: la card mostra i chip Conferma/Annulla finche' l'utente non sceglie. */
  data class AwaitingConfirmation(val question: String, val confirmation: PendingConfirmation, val provider: ProviderId) : AssistantState

  data class Done(
    val question: String,
    val answer: String,
    val chips: List<AnswerChip>,
    val provider: ProviderId,
    val mode: AskMode,
    val usage: Usage?,
    val toolsUsed: List<String>,
    val durationMillis: Long,
    val tierReached: ModelTier = ModelTier.CHAT,
    /**
     * I cambi di servizio di questa domanda, in ordine (2.8.0; da `AskResult.log.switches`): la card
     * dice "Ha risposto Gemini: Groq era al limite" invece di cambiare nome in silenzio.
     */
    val switches: List<ProviderSwitch> = emptyList(),
    /**
     * R38 · P-46 · I suggerimenti di seguito (`[[segue:…]]`), **a parte** dai [chips] d'azione (da `AskResult.followUps`): chip
     * con id `segue` e il suggerimento come valore. Li disegna l'app sotto la risposta (PampAI: nello slot `below` di
     * `FluidAssistantBubble`). Vuota se l'app non li ha chiesti (`AskInput.followUps`, di serie 0).
     */
    val followUps: List<AnswerChip> = emptyList(),
    /**
     * R39 · P-94 · La sequenza intera del ragionamento (da `AskResult.reasoning`): i pensieri del modello divisi in passi e
     * gli strumenti, nell'ordine. L'app la salva con la risposta (PampAI: nel `Run`) e la mostra in
     * `FluidAssistantReasoning(steps = reasoning, working = false, workMillis = durationMillis)`. Senza pensieri ci sono
     * solo gli strumenti (vuota se non ce ne sono stati): l'app tiene la sequenza di prima ([AiStatusStep.hasThought] su
     * nessun passo). Mai nella risposta, nei titoli, nella memoria o nei registri.
     */
    val reasoning: List<AiStatusStep> = emptyList(),
  ) : AssistantState {
    /** La firma di R38, senza [reasoning] (R39, P-94): resta per chi e' compilato su R38. */
    @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
    constructor(
      question: String,
      answer: String,
      chips: List<AnswerChip>,
      provider: ProviderId,
      mode: AskMode,
      usage: Usage?,
      toolsUsed: List<String>,
      durationMillis: Long,
      tierReached: ModelTier = ModelTier.CHAT,
      switches: List<ProviderSwitch> = emptyList(),
      followUps: List<AnswerChip> = emptyList(),
    ) : this(question, answer, chips, provider, mode, usage, toolsUsed, durationMillis, tierReached, switches, followUps, emptyList())

    /** La `copy` di R38, senza [reasoning] (R39, P-94): la sequenza di questo stato resta com'era. */
    @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
    fun copy(
      question: String = this.question,
      answer: String = this.answer,
      chips: List<AnswerChip> = this.chips,
      provider: ProviderId = this.provider,
      mode: AskMode = this.mode,
      usage: Usage? = this.usage,
      toolsUsed: List<String> = this.toolsUsed,
      durationMillis: Long = this.durationMillis,
      tierReached: ModelTier = this.tierReached,
      switches: List<ProviderSwitch> = this.switches,
      followUps: List<AnswerChip> = this.followUps,
    ): Done = Done(question, answer, chips, provider, mode, usage, toolsUsed, durationMillis, tierReached, switches, followUps, reasoning)

    /** La firma di R37, senza [followUps] (R38, P-46): resta per chi e' compilato su R37. */
    @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
    constructor(
      question: String,
      answer: String,
      chips: List<AnswerChip>,
      provider: ProviderId,
      mode: AskMode,
      usage: Usage?,
      toolsUsed: List<String>,
      durationMillis: Long,
      tierReached: ModelTier = ModelTier.CHAT,
      switches: List<ProviderSwitch> = emptyList(),
    ) : this(question, answer, chips, provider, mode, usage, toolsUsed, durationMillis, tierReached, switches, emptyList(), emptyList())

    /** La `copy` di R37, senza [followUps] (R38, P-46): i suggerimenti di questo stato restano com'erano. */
    @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
    fun copy(
      question: String = this.question,
      answer: String = this.answer,
      chips: List<AnswerChip> = this.chips,
      provider: ProviderId = this.provider,
      mode: AskMode = this.mode,
      usage: Usage? = this.usage,
      toolsUsed: List<String> = this.toolsUsed,
      durationMillis: Long = this.durationMillis,
      tierReached: ModelTier = this.tierReached,
      switches: List<ProviderSwitch> = this.switches,
    ): Done = Done(question, answer, chips, provider, mode, usage, toolsUsed, durationMillis, tierReached, switches, followUps, reasoning)
  }

  /**
   * La domanda e' finita senza risposta. Dalla 2.8.0 [provider] e' il servizio che ha fallito per
   * ultimo e [reason] cosa gli e' successo (da [AssistantFailure]): con [AiError.httpCode] e
   * [AiError.providerMessage] sono la materia di un foglio "Dettagli".
   */
  data class Failed(
    val question: String?,
    val kind: FailureKind,
    val error: AiError?,
    val retryAfterSec: Int?,
    val partial: String?,
    val provider: ProviderId? = null,
    val reason: SwitchReason? = null,
  ) : AssistantState

  data class Cancelled(val question: String?, val partial: String?) : AssistantState

  val isBusy: Boolean
    get() = when (this) {
      is Listening, Transcribing, is Classifying, is Working, is WaitingRateLimit, is SwitchingProvider, is Answering, is AwaitingConfirmation -> true
      else -> false
    }
}

/**
 * La domanda a cui lo stato si riferisce, se ne ha una (3.0.0): ogni app se ne scriveva una copia
 * per riscrivere lo stato con una conferma o con un errore senza perdere il testo della domanda.
 */
fun AssistantState.questionOrNull(): String? = when (this) {
  is AssistantState.Classifying -> question
  is AssistantState.Working -> question
  is AssistantState.WaitingRateLimit -> question
  is AssistantState.SwitchingProvider -> question
  is AssistantState.Answering -> question
  is AssistantState.AwaitingConfirmation -> question
  is AssistantState.Done -> question
  is AssistantState.Failed -> question
  is AssistantState.Cancelled -> question
  else -> null
}

/**
 * Il provider che lo stato dice di stare usando (3.0.0): quello di arrivo per un cambio di servizio,
 * l'ultimo che ha fallito per un [AssistantState.Failed]; null dove non c'e' un provider (riposo,
 * ascolto, trascrizione).
 */
fun AssistantState.providerOrNull(): ProviderId? = when (this) {
  is AssistantState.Classifying -> provider
  is AssistantState.Working -> provider
  is AssistantState.WaitingRateLimit -> provider
  is AssistantState.SwitchingProvider -> to
  is AssistantState.Answering -> provider
  is AssistantState.AwaitingConfirmation -> provider
  is AssistantState.Done -> provider
  is AssistantState.Failed -> provider
  else -> null
}

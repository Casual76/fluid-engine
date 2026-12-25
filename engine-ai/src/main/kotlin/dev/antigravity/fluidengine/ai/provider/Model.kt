package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Un pezzo di un messaggio dell'utente: testo, un'immagine, un documento. Le immagini e i
 * documenti viaggiano in base64 dentro la richiesta (nessun provider dei tre offre un upload a
 * parte che valga la pena): chi li mette qui ha gia' deciso che sono abbastanza piccoli.
 */
sealed interface ContentPart {
  data class Text(val text: String) : ContentPart

  /** Un'immagine (JPEG o PNG) per un modello che vede. */
  class Image(val bytes: ByteArray, val mime: String) : ContentPart

  /** Un documento (di regola un PDF) per un modello, o un provider, che legge i documenti. */
  class Document(val bytes: ByteArray, val mime: String, val name: String) : ContentPart

  val isText: Boolean get() = this is Text
}

/** Il nome con cui parlare di una parte all'utente: quello del documento, o cos'e'. */
val ContentPart.displayName: String?
  get() = when (this) {
    is ContentPart.Document -> name
    is ContentPart.Image -> "immagine"
    is ContentPart.Text -> null
  }

/**
 * Il modello neutro della conversazione: quello che l'orchestratore vede, qualunque provider ci
 * sia sotto. Gli adapter lo traducono nel dialetto di ciascuno (OpenAI per Groq e OpenRouter,
 * `contents/parts` per Gemini) e ne conservano in [Message.Assistant.raw] cio' che il provider
 * pretende di rivedere identico al turno dopo (le thought signature di Gemini, i
 * `reasoning_details` di OpenRouter).
 */
sealed interface Message {
  data class System(val text: String) : Message

  /** Il messaggio dell'utente: una lista di parti, che nel caso comune e' un testo solo. */
  data class User(val parts: List<ContentPart>) : Message {
    constructor(text: String) : this(listOf(ContentPart.Text(text)))

    /** Il solo testo, per chi non sa che fare di immagini e documenti (storia, stime di token). */
    val text: String get() = parts.filterIsInstance<ContentPart.Text>().joinToString("\n") { it.text }

    val hasBinaryParts: Boolean get() = parts.any { !it.isText }
  }

  data class Assistant(
    val text: String?,
    val toolCalls: List<ToolCall> = emptyList(),
    /** Le parti grezze del provider che le ha prodotte, da rimandare intatte; null se non servono. */
    val raw: JsonElement? = null,
    val rawProvider: ProviderId? = null,
  ) : Message {
    /** R39-AB · Niente testo ne' argomenti, e di [raw] (puo' portare i pensieri del modello) solo se c'e' (SEC-35). */
    override fun toString(): String =
      "Assistant(text=${text?.length} caratteri, toolCalls=${toolCalls.map { it.name }}, raw=${raw != null}, rawProvider=$rawProvider)"
  }

  data class ToolResult(val callId: String, val name: String, val content: String) : Message
}

data class ToolCall(
  val id: String,
  val name: String,
  val arguments: JsonObject,
  /** Gemini 3: la firma del pensiero che ha prodotto la chiamata; va rimandata verbatim. */
  val thoughtSignature: String? = null,
)

/** Una funzione offerta al modello: nome, cosa fa, e lo schema JSON dei parametri. */
data class ToolSpec(val name: String, val description: String, val parameters: JsonObject)

sealed interface ToolChoice {
  data object Auto : ToolChoice
  data object None : ToolChoice
  data object Required : ToolChoice
  data class Named(val name: String) : ToolChoice
}

/** Quanto pensare in questa chiamata; ogni adapter lo mappa sui suoi parametri. */
enum class ReasoningLevel { NONE, LOW, MEDIUM, HIGH }

/**
 * I tre livelli di modello di un provider, scelti in base al compito e non una volta per tutte:
 * [ROUTER] e' il modello piccolo e veloce che sceglie i gruppi di strumenti; [CHAT] risponde e
 * chiama i tool; [DEEP] entra quando servono documenti, immagini o un contesto grande.
 */
enum class ModelTier { ROUTER, CHAT, DEEP }

/** Cosa un modello sa prendere in ingresso oltre al testo. */
data class ModelCapabilities(val vision: Boolean, val documents: Boolean) {
  fun accepts(part: ContentPart): Boolean = when (part) {
    is ContentPart.Text -> true
    is ContentPart.Image -> vision
    is ContentPart.Document -> documents
  }

  companion object {
    val TEXT_ONLY = ModelCapabilities(vision = false, documents = false)
  }
}

/**
 * Una fonte dal web citata da una risposta con ricerca (1.26.0): Gemini la chiama grounding chunk,
 * OpenRouter url citation, Groq search result. Qui e' un indirizzo con, se ci sono, titolo e
 * frammento.
 */
data class Citation(val url: String, val title: String? = null, val snippet: String? = null)

data class ChatRequest(
  val model: String,
  val messages: List<Message>,
  val tools: List<ToolSpec> = emptyList(),
  val toolChoice: ToolChoice = ToolChoice.Auto,
  val parallelToolCalls: Boolean = true,
  val reasoning: ReasoningLevel = ReasoningLevel.MEDIUM,
  /** Uscita strutturata (stadio 1): lo schema JSON della risposta attesa. */
  val jsonSchema: JsonObject? = null,
  val maxOutputTokens: Int? = null,
  val temperature: Double? = null,
  /**
   * Chiede al provider di cercare sul web prima di rispondere (1.26.0): Gemini con Google Search,
   * OpenRouter col plugin `web`, Groq con lo strumento del servizio `browser_search` (la
   * ricerca va fatta in una chiamata a parte, senza strumenti). Le fonti tornano in
   * [ChatTurn.citations] o in [ChatDelta.Finish.citations].
   */
  val webSearch: Boolean = false,
  val webSearchMaxResults: Int = 5,
  /**
   * La pazienza per questa richiesta (2.8.0): in streaming il silenzio massimo fra due pezzi,
   * senza stream l'attesa massima della risposta intera. Null = i default di `AiHttp`.
   * L'orchestratore la alza quando il modello pensa o lavora col livello profondo
   * (`AiOrchestratorConfig.readTimeoutFor`): il thinking di Gemini puo' tacere oltre mezzo minuto
   * prima del primo pezzo, e un timeout di trenta secondi lo scambiava per una connessione morta.
   */
  val readTimeoutMillis: Int? = null,
  /** Invoked before EACH wire dispatch, including parameter-rejection retries. Must persist before returning. */
  val beforeDispatch: suspend (ProviderDispatch) -> Unit = {},
  /** Per actual HTTP attempt; composes with inherited ProviderExecutionContext. */
  val lifecycle: ProviderAttemptLifecycle = ProviderAttemptLifecycle.None,
  /**
   * La chiave della cache della conversazione (4.0, F9.10c), uguale per tutte le sue richieste; null = nessuna. OpenRouter
   * la manda come `session_id`, che tiene la conversazione sullo stesso fornitore e quindi sulla sua cache. Non dice niente
   * del contenuto: l'orchestratore usa l'impronta dell'id della conversazione.
   */
  val cacheKey: String? = null,
  /**
   * Il posto per il ragionamento, **oltre** a [maxOutputTokens] che resta per la risposta (4.0, F9.10d). Gemini e OpenRouter
   * contano il ragionamento dentro il tetto d'uscita, Groq anche: con un tetto solo una risposta lunga usciva tronca o
   * vuota. L'adattatore somma i due solo quando il modello ragiona davvero (`ModelProfile.thinks`), e su OpenRouter lascia
   * alla risposta almeno [maxOutputTokens] anche con lo sforzo alto. Null = come prima: [maxOutputTokens] e' il tetto di tutto.
   */
  val reasoningMaxTokens: Int? = null,
  /**
   * F9.13: il motore del PDF su OpenRouter. [PdfEngineNative] per un modello che legge i file cosi' come sono (Claude,
   * Gemini: anche le immagini dentro il PDF); null = come prima, il parser gratuito `pdf-text` che ne fa testo. Gli altri
   * servizi lo ignorano: Gemini legge sempre il PDF in linea, Groq non lo legge mai.
   */
  val pdfEngine: String? = null,
) {
  companion object {
    /** F9.13: il PDF va al modello cosi' com'e' (OpenRouter, motore `native`). */
    const val PdfEngineNative = "native"
  }

  /** Vero se qualche messaggio porta un documento: OpenRouter allora vuole il plugin che li legge. */
  val hasDocuments: Boolean get() = messages.any { it is Message.User && it.parts.any { p -> p is ContentPart.Document } }
}

enum class FinishReason { STOP, TOOL_CALLS, LENGTH, BLOCKED, OTHER }

data class Usage(
  val promptTokens: Int,
  val completionTokens: Int,
  val totalTokens: Int,
  /** Costo osservato in dollari quando esposto dal provider; null non significa gratuito. */
  val costUsd: Double? = null,
  /**
   * Quanti dei [promptTokens] il fornitore ha ripreso dalla sua cache dei prompt (4.0, F9.10a): Groq, OpenAI e OpenRouter
   * li dicono in `prompt_tokens_details.cached_tokens`, Gemini in `cachedContentTokenCount`. Costano meno (Groq la meta',
   * Gemini un decimo), si rileggono prima e su Groq non contano nei limiti al minuto. Null = il fornitore non l'ha detto,
   * che non vuol dire zero.
   */
  val cachedPromptTokens: Int? = null,
  /**
   * Quanti dei [completionTokens] sono andati nel ragionamento (4.0, F9.10a): `completion_tokens_details.reasoning_tokens`
   * nel dialetto OpenAI, `thoughtsTokenCount` su Gemini. Sono gia' dentro [completionTokens]; null = non detto.
   */
  val reasoningTokens: Int? = null,
) {
  /** La parte dell'ingresso ripresa dalla cache, da 0 a 1; null se il fornitore non l'ha detto o l'ingresso e' vuoto. */
  val cachedShare: Double? get() = cachedPromptTokens?.takeIf { promptTokens > 0 }?.let { it.toDouble() / promptTokens }

  operator fun plus(other: Usage): Usage = Usage(
    promptTokens = promptTokens + other.promptTokens,
    completionTokens = completionTokens + other.completionTokens,
    totalTokens = totalTokens + other.totalTokens,
    costUsd = if (costUsd == null && other.costUsd == null) null else (costUsd ?: 0.0) + (other.costUsd ?: 0.0),
    cachedPromptTokens = sumKnown(cachedPromptTokens, other.cachedPromptTokens),
    reasoningTokens = sumKnown(reasoningTokens, other.reasoningTokens),
  )

  private fun sumKnown(a: Int?, b: Int?): Int? = if (a == null && b == null) null else (a ?: 0) + (b ?: 0)
}

data class ChatTurn(
  val message: Message.Assistant,
  val finishReason: FinishReason,
  val usage: Usage?,
  val rateLimit: RateLimitInfo,
  /** Le fonti, quando la richiesta aveva la ricerca web e il provider le ha dette. */
  val citations: List<Citation> = emptyList(),
  /**
   * Il modello che il servizio dice di aver usato (4.0, F9.10j): il campo `model` della risposta di Groq e OpenRouter. Conta
   * quando la richiesta va a un router: `openrouter/free` sceglie un modello gratuito a ogni richiesta, e qui c'e' quello
   * vero (`nvidia/nemotron-3.5-super-vl:free`). Null se il servizio non lo dice (Gemini non si legge).
   */
  val servedModel: String? = null,
)

/** I pezzi di uno stream, nell'ordine in cui arrivano. */
sealed interface ChatDelta {
  data class Text(val text: String) : ChatDelta

  /** Un frammento di tool call; l'indice tiene insieme i pezzi della stessa chiamata. */
  data class ToolCallPart(
    val index: Int,
    val id: String?,
    val name: String?,
    val argumentsFragment: String?,
    val thoughtSignature: String? = null,
  ) : ChatDelta

  /** Parti grezze del provider da conservare (thought signature, reasoning_details). */
  data class Raw(val raw: JsonElement) : ChatDelta {
    /** R39-AB · Puo' portare i pensieri del modello: mai nei log (SEC-35). */
    override fun toString(): String = "Raw()"
  }

  /**
   * R39 · P-94 · Un pezzo del **ragionamento** del modello, mentre arriva: il riassunto dei pensieri (Gemini con
   * `includeThoughts`, i `reasoning.summary` di OpenAI) o la loro traccia (`reasoning`/`reasoning_content` di Groq,
   * DeepSeek, Qwen, i `reasoning.text` di Claude su OpenRouter). [summary] vero se e' un riassunto, falso se e' la traccia
   * o non si sa.
   *
   * **Non e' la risposta**: non entra mai nel testo di [Text], nelle parti grezze, nella storia, nei titoli, nella memoria
   * ne' nei registri. Lo legge solo l'orchestratore, che lo divide in passi per la sequenza del ragionamento
   * (`AssistantState.Working.reasoning`, `AskResult.reasoning`). Un servizio che non manda pensieri non ne emette, e tutto
   * resta come prima. Il [toString] dice solo quanto e' lungo (SEC-35: niente contenuto nei log).
   */
  data class Thinking(val text: String, val summary: Boolean = false) : ChatDelta {
    override fun toString(): String = "Thinking(${text.length} caratteri, summary=$summary)"
  }

  data class Finish(
    val reason: FinishReason,
    val usage: Usage?,
    val rateLimit: RateLimitInfo,
    val citations: List<Citation> = emptyList(),
    /** Il modello che il servizio dice di aver usato, dal `model` dei pezzi dello stream (4.0, F9.10j): come [ChatTurn.servedModel]. */
    val servedModel: String? = null,
  ) : ChatDelta {
    /**
     * R39.5 · A3: vero quando [reason] e' [FinishReason.OTHER] per un errore dichiarato dal servizio
     * (come `MALFORMED_FUNCTION_CALL` o `MALFORMED_RESPONSE` di Gemini), distinto da un valore di fine sconosciuto.
     * Interno e fuori dal costruttore primario: nessuna firma pubblica cambia (nota: un eventuale `.copy()` non lo copia).
     */
    internal var declaredError: Boolean = false
  }
}

/** Precisione richiesta e massima precisione dichiarata da un modello di trascrizione. */
enum class TranscriptionTiming { NONE, SEGMENT, WORD }

data class TranscriptWord(val text: String, val startMillis: Long, val endMillis: Long)

data class TranscriptSegment(
  val text: String,
  val startMillis: Long,
  val endMillis: Long,
  val words: List<TranscriptWord> = emptyList(),
)

/** [language] resta la lingua chiesta. Durata, lingua rilevata e modello sono null se il servizio non li comunica. */
data class Transcript(
  val text: String,
  val language: String?,
  val segments: List<TranscriptSegment> = emptyList(),
  val durationMillis: Long? = null,
  val detectedLanguage: String? = null,
  val servedModel: String? = null,
  val usage: Usage? = null,
) {
  constructor(text: String, language: String?) : this(text, language, emptyList(), null, null, null, null)

  fun copy(text: String = this.text, language: String? = this.language): Transcript =
    Transcript(text, language, segments, durationMillis, detectedLanguage, servedModel, usage)

  /** WORD richiede copertura di tutto il parlato. Le parole parziali restano consultabili nei segmenti. */
  val timing: TranscriptionTiming get() = when {
    segments.isEmpty() -> TranscriptionTiming.NONE
    segments.any { it.words.isNotEmpty() } && segments.all { it.text.isBlank() || it.words.isNotEmpty() } &&
      normalized(text) == normalized(segments.flatMap { it.words }.joinToString("") { it.text }) -> TranscriptionTiming.WORD
    else -> TranscriptionTiming.SEGMENT
  }

  private fun normalized(value: String) = value.filter { it.isLetterOrDigit() }.lowercase()
}

/** Tre argomenti per la dettatura storica. Con [longJob] un pezzo richiede una decisione anche senza tempi. */
data class TranscribeOptions(
  val model: String,
  val language: String?,
  val prompt: String?,
  val timestamps: TranscriptionTiming = TranscriptionTiming.NONE,
  val longJob: Boolean = true,
) {
  constructor(model: String, language: String?, prompt: String?) : this(model, language, prompt, TranscriptionTiming.NONE, false)
  constructor(model: String, language: String?, prompt: String?, timestamps: TranscriptionTiming = TranscriptionTiming.NONE) :
    this(model, language, prompt, timestamps, true)

  fun copy(model: String = this.model, language: String? = this.language, prompt: String? = this.prompt): TranscribeOptions =
    TranscribeOptions(model, language, prompt, timestamps, longJob)

  fun copy(model: String = this.model, language: String? = this.language, prompt: String? = this.prompt,
    timestamps: TranscriptionTiming = this.timestamps): TranscribeOptions =
    TranscribeOptions(model, language, prompt, timestamps, longJob)
}

enum class ModelKind { CHAT, STT, OTHER, IMAGE }

/** Quello che serve per scegliere un modello in un elenco; i prezzi solo dove esistono. */
data class ModelInfo(
  val id: String,
  val displayName: String,
  val kind: ModelKind,
  val contextWindow: Int? = null,
  val maxOutputTokens: Int? = null,
  val supportsTools: Boolean = true,
  val supportsReasoning: Boolean = false,
  val audioInput: Boolean = false,
  /** Vede le immagini. Dai cataloghi dove lo dicono, da un'euristica sul nome altrove. */
  val supportsVision: Boolean = false,
  /** Legge un documento allegato (Gemini in linea, OpenRouter col suo parser); Groq mai. */
  val supportsDocuments: Boolean = false,
  val free: Boolean = false,
  /** Dollari per milione di token, in ingresso e in uscita; null se il provider non prezza. */
  val pricePromptPerM: Double? = null,
  val priceCompletionPerM: Double? = null,
  /** True only when input modalities were explicitly supplied by the catalog. */
  val visionVerified: Boolean = false,
  /**
   * F9.13: il modello legge i file **cosi' come sono** (un PDF con le sue immagini), perche' il catalogo lo dice
   * (`architecture.input_modalities` di OpenRouter contiene `file`). Diverso da [supportsDocuments], che su OpenRouter e'
   * sempre vero grazie al parser che ne fa testo.
   */
  val fileInput: Boolean = false,
  val timing: TranscriptionTiming = TranscriptionTiming.NONE,
  val vocabulary: Boolean = false,
  /** Prezzi unitari di OpenRouter in USD, per nome sul filo. Assente = ignoto, -1 = variabile. */
  val pricing: Map<String, Double> = emptyMap(),
  /** Il modello di modifica ha solo uscita immagine, quindi su OpenRouter richiede /images. */
  val imageOnly: Boolean = false,
  /** OpenRouter STT. Quando presente, usare keyterms al posto del prompt. */
  val keytermLimit: Int? = null,
  /** Formato raster per /images con una foto di riferimento. */
  val imageOutputFormat: String? = null,
) {
  constructor(
    id: String,
    displayName: String,
    kind: ModelKind,
    contextWindow: Int? = null,
    maxOutputTokens: Int? = null,
    supportsTools: Boolean = true,
    supportsReasoning: Boolean = false,
    audioInput: Boolean = false,
    supportsVision: Boolean = false,
    supportsDocuments: Boolean = false,
    free: Boolean = false,
    pricePromptPerM: Double? = null,
    priceCompletionPerM: Double? = null,
    visionVerified: Boolean = false,
    fileInput: Boolean = false,
  ) : this(
    id, displayName, kind, contextWindow, maxOutputTokens,
    supportsTools, supportsReasoning, audioInput, supportsVision, supportsDocuments,
    free, pricePromptPerM, priceCompletionPerM, visionVerified, fileInput,
    TranscriptionTiming.NONE, false, emptyMap(), false,
  )

  fun copy(
    id: String = this.id,
    displayName: String = this.displayName,
    kind: ModelKind = this.kind,
    contextWindow: Int? = this.contextWindow,
    maxOutputTokens: Int? = this.maxOutputTokens,
    supportsTools: Boolean = this.supportsTools,
    supportsReasoning: Boolean = this.supportsReasoning,
    audioInput: Boolean = this.audioInput,
    supportsVision: Boolean = this.supportsVision,
    supportsDocuments: Boolean = this.supportsDocuments,
    free: Boolean = this.free,
    pricePromptPerM: Double? = this.pricePromptPerM,
    priceCompletionPerM: Double? = this.priceCompletionPerM,
    visionVerified: Boolean = this.visionVerified,
    fileInput: Boolean = this.fileInput,
  ): ModelInfo = ModelInfo(
    id, displayName, kind, contextWindow, maxOutputTokens,
    supportsTools, supportsReasoning, audioInput, supportsVision, supportsDocuments,
    free, pricePromptPerM, priceCompletionPerM, visionVerified, fileInput,
    timing, vocabulary, pricing, imageOnly, keytermLimit, imageOutputFormat,
  )

  constructor(
    id: String,
    displayName: String,
    kind: ModelKind,
    contextWindow: Int? = null,
    maxOutputTokens: Int? = null,
    supportsTools: Boolean = true,
    supportsReasoning: Boolean = false,
    audioInput: Boolean = false,
    supportsVision: Boolean = false,
    supportsDocuments: Boolean = false,
    free: Boolean = false,
    pricePromptPerM: Double? = null,
    priceCompletionPerM: Double? = null,
    visionVerified: Boolean = false,
    fileInput: Boolean = false,
    timing: TranscriptionTiming = TranscriptionTiming.NONE,
    vocabulary: Boolean = false,
    pricing: Map<String, Double> = emptyMap(),
    imageOnly: Boolean = false,
  ) : this(
    id, displayName, kind, contextWindow, maxOutputTokens,
    supportsTools, supportsReasoning, audioInput, supportsVision, supportsDocuments,
    free, pricePromptPerM, priceCompletionPerM, visionVerified, fileInput,
    timing, vocabulary, pricing, imageOnly, null, null,
  )

  fun copy(
    id: String = this.id,
    displayName: String = this.displayName,
    kind: ModelKind = this.kind,
    contextWindow: Int? = this.contextWindow,
    maxOutputTokens: Int? = this.maxOutputTokens,
    supportsTools: Boolean = this.supportsTools,
    supportsReasoning: Boolean = this.supportsReasoning,
    audioInput: Boolean = this.audioInput,
    supportsVision: Boolean = this.supportsVision,
    supportsDocuments: Boolean = this.supportsDocuments,
    free: Boolean = this.free,
    pricePromptPerM: Double? = this.pricePromptPerM,
    priceCompletionPerM: Double? = this.priceCompletionPerM,
    visionVerified: Boolean = this.visionVerified,
    fileInput: Boolean = this.fileInput,
    timing: TranscriptionTiming = this.timing,
    vocabulary: Boolean = this.vocabulary,
    pricing: Map<String, Double> = this.pricing,
    imageOnly: Boolean = this.imageOnly,
  ): ModelInfo = ModelInfo(
    id, displayName, kind, contextWindow, maxOutputTokens,
    supportsTools, supportsReasoning, audioInput, supportsVision, supportsDocuments,
    free, pricePromptPerM, priceCompletionPerM, visionVerified, fileInput,
    timing, vocabulary, pricing, imageOnly, keytermLimit, imageOutputFormat,
  )

  val capabilities: ModelCapabilities get() = ModelCapabilities(supportsVision, supportsDocuments)
}

data class ModelCatalogue(
  val chat: List<ModelInfo>,
  val stt: List<ModelInfo>,
  val image: List<ModelInfo> = emptyList(),
  /** Un valore indica un elenco parziale. Le righe precedenti possono restare visibili senza autorizzare spese. */
  val sttRetryAtMillis: Long? = null,
  val imageRetryAtMillis: Long? = null,
) {
  constructor(chat: List<ModelInfo>, stt: List<ModelInfo>) : this(chat, stt, emptyList(), null, null)
  constructor(chat: List<ModelInfo>, stt: List<ModelInfo>, image: List<ModelInfo> = emptyList()) : this(chat, stt, image, null, null)

  fun copy(chat: List<ModelInfo> = this.chat, stt: List<ModelInfo> = this.stt): ModelCatalogue =
    ModelCatalogue(chat, stt, image, sttRetryAtMillis, imageRetryAtMillis)

  fun copy(chat: List<ModelInfo> = this.chat, stt: List<ModelInfo> = this.stt, image: List<ModelInfo> = this.image): ModelCatalogue =
    ModelCatalogue(chat, stt, image, sttRetryAtMillis, imageRetryAtMillis)

  fun chat(id: String): ModelInfo? = chat.firstOrNull { it.id == id }
}

interface ChatProvider {
  val id: ProviderId

  suspend fun complete(request: ChatRequest): ChatTurn

  fun stream(request: ChatRequest): Flow<ChatDelta>

  suspend fun listModels(): ModelCatalogue

  suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript
}

/** Effective means encoded on the wire, never a claim that a provider honored the field. */
data class ProviderDispatch(val provider: ProviderId, val model: String, val resolved: ReasoningLevel,
  val effective: String?, val support: String = "UNKNOWN", val adaptation: String? = null)

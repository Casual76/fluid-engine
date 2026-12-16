<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/ai-provider.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# API · engine-ai: provider e modelli

_Generato sull'engine 4.0.0-dev da `scripts/gen_api_catalog.py`. Non si modifica a mano._

## `engine-ai/ai/provider/AiFileModels.kt`

- `data class AiFileReading(val nativeTypes: Set<String>, val pdfPages: Int?, val maxBytes: Long, val routed: Boolean)` — Cosa un modello legge cosi' com'e' ([nativeTypes], MIME), le pagine di un PDF, il tetto di un originale, se e' un router.
  - `val readsPdf: Boolean get()` — Il modello legge il PDF cosi' com'e'.
  - `companion object`
    - `const val Pdf`
    - `val Photos: Set<String>`
    - `val Office: Set<String>` — DOCX, XLSX, PPTX, ODT: Gemini dice di leggerli, **da provare** prima di metterli fra i nativi (§ 4.1).
    - `const val MaxOriginalBytes: Long` — Il tetto di un originale scelto da Alessio (22.6): 25 MB.
    - `const val GeminiInlineBytes: Long` — Gemini in linea: 20 MB per richiesta **contando il base64** nelle pagine che si conoscevano (50 MB per file nella pagina di oggi): da verificare. Il caso prudente: 14 MB di file, che col base64 stanno sotto i 20.
    - `const val OpenRouterInlineBytes: Long` — OpenRouter: un margine sotto i 32 MB per richiesta di Claude, col base64.
    - `const val GroqImageBytes: Long` — Groq: le immagini in base64 fino a 4 MB per richiesta.
    - `const val GeminiPdfPages` — Le pagine che Gemini legge di un PDF.
    - `const val ClaudePdfPages` — Claude: 600 pagine, 100 coi modelli da 200.000 gettoni.
    - `const val ClaudeSmallPdfPages`
    - `const val OtherPdfPages` — Un altro modello di OpenRouter che dichiara `file`: il caso prudente.
    - `fun isRouter(provider: ProviderId, model: String): Boolean` — Un router (`openrouter/free`, `openrouter/auto`): il modello cambia a ogni domanda.
    - `fun of(provider: ProviderId, model: String, catalogue: ModelCatalogue?, visionHelper: Boolean = false, officeVerified: Boolean = false): AiFileReading` — Cosa legge [model] di [provider] col catalogo [catalogue]. [visionHelper] e' il «Supporto visivo» di PampAI (le foto descritte da un modello che vede, anche per un router); [officeVerified] mette Office fra i nativi di Gemini, solo dopo la prova su un servizio vero.
- `object AiFileTokens` — La stima dei gettoni del file in una domanda (§ 11.3): a occhio, da correggere col primo numero vero del fornitore ([corrected]). Testo: i caratteri diviso 4; un PDF letto da Gemini 258 gettoni a pagina (560 coi Gemini 3); da Claude da 1.500 a 3.000 (qui 2.250); una foto da 1.000 a 2.600 (qui 1.800).
  - `const val CharsPerToken`
  - `const val GeminiPerPage`
  - `const val Gemini3PerPage`
  - `const val ClaudePerPage`
  - `const val OtherPerPage`
  - `const val PerPhoto`
  - `const val Gemini3PerPhoto` — Una foto su Gemini 3: un numero fisso di gettoni, qualunque sia la grandezza.
  - `const val ParsedPerPage` — Un PDF trasformato in testo dal parser di OpenRouter (`pdf-text`): circa 800 gettoni a pagina.
  - `const val GroqPdfTextTokens` — Su Groq un PDF diventa il testo che ne estrae l'app, al piu' 12.000 caratteri.
  - `fun estimate(original: Boolean, mime: String, pages: Int?, chars: Int?, provider: ProviderId, model: String): Int` — I gettoni stimati di un file: [original] vero per l'originale (allora contano il tipo [mime] e le [pages]), falso per il testo (contano i [chars]). Un PDF originale va al modello cosi' com'e' (Gemini in linea, OpenRouter `native`).
  - `fun photo(provider: ProviderId?, model: String?): Int` — I gettoni di una foto per servizio: fissi su Gemini 3, altrove la stima di mezzo.
  - `fun part(part: ContentPart, provider: ProviderId? = null, model: String? = null): Int` — I gettoni di una parte binaria di un messaggio (la storia: `HistoryCompactor`), per servizio e per grandezza o pagine: una foto ([photo]); un PDF per le sue pagine, come lo legge quel servizio (Gemini in linea, OpenRouter col parser che ne fa testo, Groq il testo dell'app al piu' 12.000 caratteri); un altro documento per i suoi byte. Fino alla 4.0 ogni parte valeva 4.000 caratteri, comunque fosse grande.
  - `fun pdfPages(bytes: ByteArray): Int` — Le pagine di un PDF, contate dagli oggetti `/Type /Page` (senza aprirlo); se sono in flussi compressi e non si vedono, una pagina ogni 50 kB. Si ricordano per lo stesso array.
  - `fun corrected(promptTokens: Int, restEstimate: Int): Int` — La stima corretta dopo la prima domanda: i gettoni veri in ingresso ([promptTokens], dal fornitore) meno la stima del resto ([restEstimate]: storia, sistema e domanda). Si salva con la chat e le domande dopo partono da li'.
- `object AiModelCost` — Il costo di una domanda tipica di Aria, **in un posto solo** (4.0, F9.12 e F9.13): sistema, strumenti e storia in ingresso (6.000 gettoni), una risposta breve (600). Lo usano le parole dei modelli di `engine-ai-ui` (`FluidModelWords.cost`, «Circa 0,3 centesimi a domanda») e il segno di costo dei file ([AiFileCost]).
  - `const val TypicalInputTokens`
  - `const val TypicalOutputTokens`
  - `fun centsPerQuestion(model: ModelInfo?): Double?` — I centesimi di dollaro di una domanda tipica con [model]; null se il prezzo non si sa o e' zero.
- `object AiFileCost` — Il segno di costo di un modello per «Cosa vede Aria» (`files.cost`): le chiavi `free`, `low`, `medium`, `high`, senza nomi ne' prezzi, dalla domanda tipica di [AiModelCost]; con un file a ogni domanda costa di piu', e «Cosa vede Aria» lo dice a parole.
  - `const val Free`
  - `const val Low`
  - `const val Medium`
  - `const val High`
  - `const val TypicalInputTokens`
  - `const val TypicalOutputTokens`
  - `fun of(provider: ProviderId, model: ModelInfo?): String?` — Il segno per [model] di [provider]; null se il prezzo non si sa e il servizio non ha un gratuito.

## `engine-ai/ai/provider/Capabilities.kt`

- `object ProviderCapabilities` — Cosa un modello sa prendere in ingresso, quando il catalogo non lo dice. Gemini e' multimodale per intero; OpenRouter legge i documenti di chiunque col suo parser e vede le immagini dove il catalogo lo dichiara (qui si indovina dal nome); Groq vede solo coi modelli che lo dicono nel nome e non legge documenti mai.
  - `fun guess(provider: ProviderId, model: String): ModelCapabilities`
  - `fun of(provider: ProviderId, model: String, catalogue: ModelCatalogue?): ModelCapabilities` — Il modello del catalogo se c'e', l'euristica altrimenti.
- `object TierDefaults` — Quale modello del catalogo fa da livello profondo, se l'utente non ne ha scelto uno: quello che legge documenti e vede immagini, col contesto piu' grande, e che ragiona; sui gratuiti prima dove i gratuiti esistono. Null se il catalogo e' vuoto: allora il livello profondo e' la chat. I modelli di [AiDefaults.OPENROUTER_AVOID] non sono mai candidati, nemmeno come ripiego.
  - `fun pickDeep(provider: ProviderId, catalogue: ModelCatalogue, chatModel: String?): ModelInfo?`
  - `fun score(provider: ProviderId, model: ModelInfo): Int`

## `engine-ai/ai/provider/GeminiProvider.kt`

- `class GeminiProvider(private val http: AiHttp, private val apiKey: String, private val baseUrl: String = BASE_URL) : ChatProvider, ImageEditProvider` — Gemini via `generateContent` (stabile; l'Interactions API e' ancora beta). Le parti del modello si conservano grezze in [Message.Assistant.raw] e si rimandano identiche: Gemini 3 pretende di rivedere le sue thought signature sulle `functionCall`, e una parte ricostruita a mano senza firma e' un 400. Per le chiamate nate altrove (dopo un cambio di provider) c'e' il valore di bypass documentato.
  - `companion object`
    - `const val BASE_URL`
    - `const val FALLBACK_TRANSCRIBE_MODEL`
- `object GeminiCodec` — Il dialetto `contents/parts` di Gemini, puro e testabile.
  - `const val SKIP_SIGNATURE` — Il valore di bypass documentato per le functionCall che Gemini non ha firmato lui.
  - `fun systemInstruction(messages: List<Message>): JsonObject?`
  - `fun contents(messages: List<Message>): JsonArray` — I contenuti della richiesta. Dalla 4.0 (F9.10g) la `functionResponse` porta l'`id` della `functionCall` a cui risponde, quando Gemini gliel'ha dato (Gemini 3 lo da' a ogni chiamata, e la documentazione chiede di rimandarlo): con due chiamate parallele allo stesso strumento le risposte non si appaiano piu' per ordine.
  - `fun userParts(parts: List<ContentPart>): JsonArray` — Le parti di un messaggio dell'utente: testo com'e', immagini e documenti come `inlineData`.
  - `fun declarations(tools: List<ToolSpec>): JsonArray`
  - `fun callingConfig(choice: ToolChoice): JsonObject`
  - `fun thinkingLevel(level: ReasoningLevel): String` — Il livello di prima della 4.0, uguale per tutti i Gemini (`NONE` -> `minimal`). Dalla F9.10d la richiesta usa il profilo della famiglia ([ModelProfiles.gemini]), che ai Pro e ai Flash dal 3.7 manda `low` al posto di `minimal`.
  - `fun usage(json: JsonElement?): Usage?`
  - `fun finishReason(raw: String?, hasCalls: Boolean): FinishReason`
  - `fun parseResponse(body: JsonElement?, rateLimit: RateLimitInfo): ChatTurn`
  - `fun citations(candidate: JsonElement?): List<Citation>` — Le fonti della ricerca di Google: i `groundingChunks` del candidato che vengono dal web.
  - `class StreamState`
    - `val parts` — Le parti del modello da rimandare (le firme comprese). Mai il testo dei pensieri (R39, P-94).
    - `var callIndex`
    - `var finish: FinishReason?`
    - `var usage: Usage?`
    - `val citations`
    - `fun raw(): JsonArray?`
  - `fun parseStreamChunk(payload: String, state: StreamState): List<ChatDelta>`
- `object GeminiSchema` — Gemini accetta un sottoinsieme di JSON Schema e risponde 400 a `additionalProperties`, `$schema`, `default`, `examples`: si tengono solo le chiavi che capisce, ricorsivamente.
  - `fun sanitize(schema: JsonObject): JsonObject`

## `engine-ai/ai/provider/GroqProvider.kt`

- `open class GroqProvider(http: AiHttp, apiKey: String) : OpenAiCompatProvider(http, BASE_URL, apiKey)` — Groq: chat completions OpenAI-compatible con `reasoning_effort` e `reasoning_format`, Whisper in multipart, catalogo in `GET /models`. Free tier: 30 richieste e 8K token al minuto per modello — il motivo di meta' delle scelte dell'orchestratore.
  - `companion object`
    - `const val BASE_URL`
    - `const val SEARCH_MODEL` — Il modello di Groq che esegue browser_search.
    - `const val PROMPT_MAX_CHARS` — Il prompt di Whisper vale al massimo 224 token: 800 caratteri di nomi di posti ci stanno.

## `engine-ai/ai/provider/ImageEditProvider.kt`

- `interface ImageEditProvider` — Una sola modifica, con il modello scelto e senza riserve automatiche.
  - `suspend fun editImage(request: ImageEditRequest): ImageEditResult`
- `class ImageEditRequest(val model: String, val bytes: ByteArray, val mime: String, val instruction: String, val mask: ByteArray? = null, val size: String? = null, val imageOnly: Boolean = false, val lifecycle: ProviderAttemptLifecycle = ProviderAttemptLifecycle.None)` — Foto già orientata e ripulita dall'ospite. [mask] è un PNG binario delle stesse dimensioni, bianco da cambiare. [size] è la risoluzione richiesta, per esempio 1K. Per un client OpenRouter diretto passare [ModelInfo.imageOnly].
- `class ImageEditResult(val bytes: ByteArray, val mime: String, val text: String?, val servedModel: String?, val usage: Usage?)`

## `engine-ai/ai/provider/MistralProvider.kt`

- `class MistralProvider(private val http: AiHttp, private val apiKey: String) : ChatProvider` — Voxtral sul canale di trascrizione. Nessun ripiego della chat può inviare la conversazione a questa chiave.
  - `companion object`
    - `const val BASE_URL`

## `engine-ai/ai/provider/Model.kt`

- `sealed interface ContentPart` — Un pezzo di un messaggio dell'utente: testo, un'immagine, un documento. Le immagini e i documenti viaggiano in base64 dentro la richiesta (nessun provider dei tre offre un upload a parte che valga la pena): chi li mette qui ha gia' deciso che sono abbastanza piccoli.
  - `data class Text(val text: String) : ContentPart`
  - `class Image(val bytes: ByteArray, val mime: String) : ContentPart` — Un'immagine (JPEG o PNG) per un modello che vede.
  - `class Document(val bytes: ByteArray, val mime: String, val name: String) : ContentPart` — Un documento (di regola un PDF) per un modello, o un provider, che legge i documenti.
  - `val isText: Boolean get()`
- `val ContentPart.displayName: String?` — Il nome con cui parlare di una parte all'utente: quello del documento, o cos'e'.
- `sealed interface Message` — Il modello neutro della conversazione: quello che l'orchestratore vede, qualunque provider ci sia sotto. Gli adapter lo traducono nel dialetto di ciascuno (OpenAI per Groq e OpenRouter, `contents/parts` per Gemini) e ne conservano in [Message.Assistant.raw] cio' che il provider pretende di rivedere identico al turno dopo (le thought signature di Gemini, i `reasoning_details` di OpenRouter).
  - `data class System(val text: String) : Message`
  - `data class User(val parts: List<ContentPart>) : Message` — Il messaggio dell'utente: una lista di parti, che nel caso comune e' un testo solo.
    - `val text: String get()` — Il solo testo, per chi non sa che fare di immagini e documenti (storia, stime di token).
    - `val hasBinaryParts: Boolean get()`
  - `data class Assistant(val text: String?, val toolCalls: List<ToolCall> = emptyList(), val raw: JsonElement? = null, val rawProvider: ProviderId? = null) : Message`
  - `data class ToolResult(val callId: String, val name: String, val content: String) : Message`
- `data class ToolCall(val id: String, val name: String, val arguments: JsonObject, val thoughtSignature: String? = null)`
- `data class ToolSpec(val name: String, val description: String, val parameters: JsonObject)` — Una funzione offerta al modello: nome, cosa fa, e lo schema JSON dei parametri.
- `sealed interface ToolChoice`
  - `data object Auto : ToolChoice`
  - `data object None : ToolChoice`
  - `data object Required : ToolChoice`
  - `data class Named(val name: String) : ToolChoice`
- `enum class ReasoningLevel` — Quanto pensare in questa chiamata; ogni adapter lo mappa sui suoi parametri.
- `enum class ModelTier` — I tre livelli di modello di un provider, scelti in base al compito e non una volta per tutte: [ROUTER] e' il modello piccolo e veloce che sceglie i gruppi di strumenti; [CHAT] risponde e chiama i tool; [DEEP] entra quando servono documenti, immagini o un contesto grande.
- `data class ModelCapabilities(val vision: Boolean, val documents: Boolean)` — Cosa un modello sa prendere in ingresso oltre al testo.
  - `fun accepts(part: ContentPart): Boolean`
  - `companion object`
    - `val TEXT_ONLY`
- `data class Citation(val url: String, val title: String? = null, val snippet: String? = null)` — Una fonte dal web citata da una risposta con ricerca (1.26.0): Gemini la chiama grounding chunk, OpenRouter url citation, Groq search result. Qui e' un indirizzo con, se ci sono, titolo e frammento.
- `data class ChatRequest(val model: String, val messages: List<Message>, val tools: List<ToolSpec> = emptyList(), val toolChoice: ToolChoice = ToolChoice.Auto, val parallelToolCalls: Boolean = true, val reasoning: ReasoningLevel = ReasoningLevel.MEDIUM, val jsonSchema: JsonObject? = null, val maxOutputTokens: Int? = null, val temperature: Double? = null, val webSearch: Boolean = false, val webSearchMaxResults: Int = 5, val readTimeoutMillis: Int? = null, val beforeDispatch: suspend (ProviderDispatch) -> Unit = {}, val lifecycle: ProviderAttemptLifecycle = ProviderAttemptLifecycle.None, val cacheKey: String? = null, val reasoningMaxTokens: Int? = null, val pdfEngine: String? = null)`
  - `companion object`
    - `const val PdfEngineNative` — F9.13: il PDF va al modello cosi' com'e' (OpenRouter, motore `native`).
  - `val hasDocuments: Boolean get()` — Vero se qualche messaggio porta un documento: OpenRouter allora vuole il plugin che li legge.
- `enum class FinishReason`
- `data class Usage(val promptTokens: Int, val completionTokens: Int, val totalTokens: Int, val costUsd: Double? = null, val cachedPromptTokens: Int? = null, val reasoningTokens: Int? = null)`
  - `val cachedShare: Double? get()` — La parte dell'ingresso ripresa dalla cache, da 0 a 1; null se il fornitore non l'ha detto o l'ingresso e' vuoto.
  - `operator fun plus(other: Usage): Usage`
- `data class ChatTurn(val message: Message.Assistant, val finishReason: FinishReason, val usage: Usage?, val rateLimit: RateLimitInfo, val citations: List<Citation> = emptyList(), val servedModel: String? = null)`
- `sealed interface ChatDelta` — I pezzi di uno stream, nell'ordine in cui arrivano.
  - `data class Text(val text: String) : ChatDelta`
  - `data class ToolCallPart(val index: Int, val id: String?, val name: String?, val argumentsFragment: String?, val thoughtSignature: String? = null) : ChatDelta` — Un frammento di tool call; l'indice tiene insieme i pezzi della stessa chiamata.
  - `data class Raw(val raw: JsonElement) : ChatDelta` — Parti grezze del provider da conservare (thought signature, reasoning_details).
  - `data class Thinking(val text: String, val summary: Boolean = false) : ChatDelta` — R39 · P-94 · Un pezzo del **ragionamento** del modello, mentre arriva: il riassunto dei pensieri (Gemini con `includeThoughts`, i `reasoning.summary` di OpenAI) o la loro traccia (`reasoning`/`reasoning_content` di Groq, DeepSeek, Qwen, i `reasoning.text` di Claude su OpenRouter). [summary] vero se e' un riassunto, falso se e' la traccia o non si sa.
  - `data class Finish(val reason: FinishReason, val usage: Usage?, val rateLimit: RateLimitInfo, val citations: List<Citation> = emptyList(), val servedModel: String? = null) : ChatDelta`
- `enum class TranscriptionTiming` — Precisione richiesta e massima precisione dichiarata da un modello di trascrizione.
- `data class TranscriptWord(val text: String, val startMillis: Long, val endMillis: Long)`
- `data class TranscriptSegment(val text: String, val startMillis: Long, val endMillis: Long, val words: List<TranscriptWord> = emptyList())`
- `data class Transcript(val text: String, val language: String?, val segments: List<TranscriptSegment> = emptyList(), val durationMillis: Long? = null, val detectedLanguage: String? = null, val servedModel: String? = null, val usage: Usage? = null)` — [language] resta la lingua chiesta. Durata, lingua rilevata e modello sono null se il servizio non li comunica.
  - `fun copy(text: String = this.text, language: String? = this.language): Transcript`
  - `val timing: TranscriptionTiming get()` — WORD richiede copertura di tutto il parlato. Le parole parziali restano consultabili nei segmenti.
- `data class TranscribeOptions(val model: String, val language: String?, val prompt: String?, val timestamps: TranscriptionTiming = TranscriptionTiming.NONE, val longJob: Boolean = true)` — Tre argomenti per la dettatura storica. Con [longJob] un pezzo richiede una decisione anche senza tempi.
  - `fun copy(model: String = this.model, language: String? = this.language, prompt: String? = this.prompt): TranscribeOptions`
  - `fun copy(model: String = this.model, language: String? = this.language, prompt: String? = this.prompt, timestamps: TranscriptionTiming = this.timestamps): TranscribeOptions`
- `enum class ModelKind`
- `data class ModelInfo(val id: String, val displayName: String, val kind: ModelKind, val contextWindow: Int? = null, val maxOutputTokens: Int? = null, val supportsTools: Boolean = true, val supportsReasoning: Boolean = false, val audioInput: Boolean = false, val supportsVision: Boolean = false, val supportsDocuments: Boolean = false, val free: Boolean = false, val pricePromptPerM: Double? = null, val priceCompletionPerM: Double? = null, val visionVerified: Boolean = false, val fileInput: Boolean = false, val timing: TranscriptionTiming = TranscriptionTiming.NONE, val vocabulary: Boolean = false, val pricing: Map<String, Double> = emptyMap(), val imageOnly: Boolean = false, val keytermLimit: Int? = null, val imageOutputFormat: String? = null)` — Quello che serve per scegliere un modello in un elenco; i prezzi solo dove esistono.
  - `fun copy(id: String = this.id, displayName: String = this.displayName, kind: ModelKind = this.kind, contextWindow: Int? = this.contextWindow, maxOutputTokens: Int? = this.maxOutputTokens, supportsTools: Boolean = this.supportsTools, supportsReasoning: Boolean = this.supportsReasoning, audioInput: Boolean = this.audioInput, supportsVision: Boolean = this.supportsVision, supportsDocuments: Boolean = this.supportsDocuments, free: Boolean = this.free, pricePromptPerM: Double? = this.pricePromptPerM, priceCompletionPerM: Double? = this.priceCompletionPerM, visionVerified: Boolean = this.visionVerified, fileInput: Boolean = this.fileInput): ModelInfo`
  - `fun copy(id: String = this.id, displayName: String = this.displayName, kind: ModelKind = this.kind, contextWindow: Int? = this.contextWindow, maxOutputTokens: Int? = this.maxOutputTokens, supportsTools: Boolean = this.supportsTools, supportsReasoning: Boolean = this.supportsReasoning, audioInput: Boolean = this.audioInput, supportsVision: Boolean = this.supportsVision, supportsDocuments: Boolean = this.supportsDocuments, free: Boolean = this.free, pricePromptPerM: Double? = this.pricePromptPerM, priceCompletionPerM: Double? = this.priceCompletionPerM, visionVerified: Boolean = this.visionVerified, fileInput: Boolean = this.fileInput, timing: TranscriptionTiming = this.timing, vocabulary: Boolean = this.vocabulary, pricing: Map<String, Double> = this.pricing, imageOnly: Boolean = this.imageOnly): ModelInfo`
  - `val capabilities: ModelCapabilities get()`
- `data class ModelCatalogue(val chat: List<ModelInfo>, val stt: List<ModelInfo>, val image: List<ModelInfo> = emptyList(), val sttRetryAtMillis: Long? = null, val imageRetryAtMillis: Long? = null)`
  - `fun copy(chat: List<ModelInfo> = this.chat, stt: List<ModelInfo> = this.stt): ModelCatalogue`
  - `fun copy(chat: List<ModelInfo> = this.chat, stt: List<ModelInfo> = this.stt, image: List<ModelInfo> = this.image): ModelCatalogue`
  - `fun chat(id: String): ModelInfo?`
- `interface ChatProvider`
  - `val id: ProviderId`
  - `suspend fun complete(request: ChatRequest): ChatTurn`
  - `fun stream(request: ChatRequest): Flow<ChatDelta>`
  - `suspend fun listModels(): ModelCatalogue`
  - `suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript`
- `data class ProviderDispatch(val provider: ProviderId, val model: String, val resolved: ReasoningLevel, val effective: String?, val support: String = "UNKNOWN", val adaptation: String? = null)` — Effective means encoded on the wire, never a claim that a provider honored the field.

## `engine-ai/ai/provider/ModelCatalog.kt`

- `object ModelCatalog` — Dai cataloghi dei servizi agli elenchi che la persona sfoglia: chat, trascrizione e modifica immagini. Embedding, voci e guardie restano fuori. Le regole sono per sottostringa perche' e' l'unica cosa che i cataloghi promettono; i test le fissano su elenchi veri salvati.
  - `fun groq(body: JsonElement?): ModelCatalogue`
  - `fun gemini(models: JsonElement?): ModelCatalogue`
  - `fun openRouter(body: JsonElement?, includeModelsWithoutTools: Boolean = false): ModelCatalogue`
  - `fun openRouterTranscriptions(body: JsonElement?, general: JsonElement?): List<ModelInfo>` — /audio/transcriptions/models dichiara le capacità. Solo /models fornisce i prezzi, per id esatto.
  - `fun mistral(body: JsonElement?): ModelCatalogue`
  - `fun preferredFirst(models: List<ModelInfo>, preferred: String): List<ModelInfo>` — Il preferito in testa, poi per contesto decrescente e nome: l'ordine di un elenco da scegliere.

## `engine-ai/ai/provider/ModelProfiles.kt`

- `enum class StructuredOutput` — Come un servizio vuole il JSON del router per una famiglia di modelli (4.0, F9.10d).
- `enum class ReasoningVisibility` — Con quale campo Groq decide se il ragionamento si vede (4.0, F9.10d): `reasoning_format`, `include_reasoning`, o nessuno. I nomi dicono il valore senza stream, quello di prima; dalla R39 (P-94) nello stream il ragionamento si fa mandare a parte.
- `data class ModelProfile(val family: String, val reasoning: Map<ReasoningLevel, String>, val thinkingBudget: Map<ReasoningLevel, Int>? = null, val acceptsTemperature: Boolean = true, val structuredOutput: StructuredOutput = StructuredOutput.STRICT_SCHEMA, val reasoningVisibility: ReasoningVisibility = ReasoningVisibility.FORMAT_HIDDEN)` — Come parlare a una famiglia di modelli (4.0, F9.10d). Prima ogni adattatore mandava a tutti i modelli la stessa forma, e quella che un modello non conosceva era un 400 e una riprova, a ogni domanda: `minimal` ai Gemini Pro e ai Flash dal 3.7, il livello del pensiero ai Gemini 2.5 (che vogliono un budget), `reasoning_effort` e lo schema `strict` al router Llama di Groq, `reasoning_format` a gpt-oss.
  - `fun reasoningValue(level: ReasoningLevel): String?` — Il valore del ragionamento da mandare per [level]; null = il campo non parte.
  - `fun thinks(level: ReasoningLevel): Boolean` — Vero se con [level] il modello ragiona davvero: allora il tetto d'uscita gli fa posto (`ChatRequest.reasoningMaxTokens`).
- `object ModelProfiles` — I profili delle famiglie che l'engine conosce (4.0, F9.10d; documentazione dei servizi del 27/11/2026).
  - `val GROQ_DEFAULT` — Groq per un modello che non si conosce, OpenRouter per tutti (normalizza lui lo sforzo): come prima della 4.0.
  - `val OPENROUTER`
  - `fun of(provider: ProviderId, model: String): ModelProfile`
  - `fun groq(model: String): ModelProfile`
  - `fun gemini(model: String): ModelProfile`
- `class RejectedFields(private val capacity: Int = 128)` — I campi che un servizio ha rifiutato, per modello (4.0, F9.10d). Quando un 400 nomina un campo facoltativo, l'adattatore lo toglie e riprova; se la riprova va, il campo si ricorda qui, e la domanda dopo parte gia' senza. Prima il provider si rifaceva a ogni domanda (`ProviderFactory`) e ripagava lo stesso 400: col router di Groq, a ogni domanda.
  - `fun of(provider: ProviderId, endpoint: String, model: String): Set<String>` — I campi gia' rifiutati da [model] su questo servizio; vuoto se nessuno.
  - `fun remember(provider: ProviderId, endpoint: String, model: String, fields: Set<String>)` — Ricorda [fields] per [model]: si chiama dopo una riprova riuscita, mai sul solo 400.
  - `fun clear()`
  - `companion object`
    - `fun of(http: AiHttp): RejectedFields` — La memoria del client [http]: tutti i provider costruiti con lo stesso client la condividono.

## `engine-ai/ai/provider/ModelRouting.kt`

- `object ModelRouting` — I «router di modelli» (4.0, F9.12): un nome di modello che non e' un modello, ma un servizio che a ogni richiesta ne sceglie uno. Su OpenRouter sono quelli che cominciano per `openrouter/`: `openrouter/free` (un gratuito a caso, la chat di serie dalla F9.10j) e `openrouter/auto` (sceglie anche fra quelli a pagamento). La risposta dice quale ha usato davvero (`ChatTurn.servedModel`).
  - `fun isRouter(provider: ProviderId, model: String?): Boolean` — Vero se [model] su [provider] sceglie un modello a ogni richiesta.

## `engine-ai/ai/provider/OpenAiCompatCodec.kt`

- `object OpenAiCompatCodec` — Il dialetto OpenAI delle chat completions, che Groq e OpenRouter parlano entrambi: messaggi, tool, scelte, e le due letture (risposta intera, pezzo di stream). Puro, cosi' i test fissano la forma esatta del JSON che parte e leggono i pezzi registrati che arrivano.
  - `fun messages(messages: List<Message>, fileParts: Boolean = false): JsonArray` — [fileParts]: il provider accetta la parte `file` (OpenRouter, col suo parser). Dove non la accetta, un documento diventa una riga di testo che dice che c'era: meglio di un 400.
  - `fun dataUrl(mime: String, bytes: ByteArray): String`
  - `fun tools(tools: List<ToolSpec>): JsonArray`
  - `fun toolChoice(choice: ToolChoice): JsonElement`
  - `fun responseFormat(schema: JsonObject, strict: Boolean = true): JsonObject` — Lo schema della risposta; [strict] falso per le famiglie che lo seguono senza farne un vincolo (4.0, F9.10d).
  - `fun jsonObjectFormat(): JsonObject` — Il JSON e basta, per chi lo schema non lo regge (4.0, F9.10d): la forma la dice il prompt.
  - `fun finishReason(raw: String?, hasToolCalls: Boolean): FinishReason`
  - `fun usage(json: JsonElement?): Usage?`
  - `fun parseCompletion(body: JsonElement?, rateLimit: RateLimitInfo, provider: ProviderId): ChatTurn` — Una risposta intera: il primo `choice`, il suo messaggio, la ragione, l'uso.
  - `fun servedModel(node: JsonElement?): String?` — Il `model` di una risposta o di un pezzo di stream (4.0, F9.10j): quello che ha risposto davvero, dietro un router.
  - `fun citations(message: JsonElement?): List<Citation>` — Le fonti di una risposta con ricerca web, nei due dialetti: le `annotations` di tipo `url_citation` di OpenRouter, e i `browser_results` e `search_results` di Groq. Deduplicate per indirizzo, nell'ordine in cui compaiono.
  - `class StreamState` — Lo stato che uno stream accumula fra un pezzo e l'altro: la ragione, l'uso, i dettagli grezzi, le fonti.
    - `var finish: String?`
    - `var usage: Usage?`
    - `val reasoningDetails`
    - `val citations`
    - `var model: String?` — Il modello che il servizio dice di usare, dal primo pezzo che lo porta (4.0, F9.10j).
  - `fun parseStreamChunk(payload: String, state: StreamState): List<ChatDelta>` — Un pezzo di stream -> i delta che contiene. Un `error` a stream gia' aperto (Groq lo fa) e un choice con `finish_reason: "error"` (OpenRouter) sono errori, non testo: del server in generale, un [AiError.BadRequest] col suo perche' quando si sa leggere (2.8.0) — il `tool_use_failed` di Groq arriva proprio cosi', a stream aperto.
  - `fun thinking(delta: JsonElement?): ChatDelta.Thinking?` — R39 · P-94 · Il pezzo di ragionamento di un `delta` di stream, nei tre dialetti, o null se non ce n'e': - `reasoning_details` (OpenRouter): le voci `reasoning.summary` (il campo `summary`) e `reasoning.text` (il campo `text`), nell'ordine; quelle `reasoning.encrypted` non si leggono (restano solo nelle parti grezze da rimandare);
  - `fun rawFromStream(state: StreamState): JsonObject?` — Le parti grezze da conservare per OpenRouter: i reasoning_details raccolti lungo lo stream, ricomposti ([joined]).

## `engine-ai/ai/provider/OpenAiCompatProvider.kt`

- `abstract class OpenAiCompatProvider(protected val http: AiHttp, protected val baseUrl: String, private val apiKey: String) : ChatProvider` — Quello che Groq e OpenRouter hanno in comune oltre al dialetto: la costruzione della richiesta, il giro di auto-riparazione (un 400 che nomina un parametro opzionale -> si ritenta senza), lo stream con il suo stato. Le differenze (base URL, header, campi extra) stanno nelle due sottoclassi, in un metodo ciascuna.

## `engine-ai/ai/provider/OpenRouterCatalog.kt`

- `object OpenRouterCatalog` — Le euristiche sul catalogo di OpenRouter: quale modello gratuito con tool diventa il predefinito alla verifica della chiave, e quali otto vanno sotto "Consigliati". Sono euristiche, non liste: i modelli `:free` cambiano ogni settimana e una lista nel codice sarebbe vecchia alla prima release.
  - `fun family(id: String): String?`
  - `fun score(model: ModelInfo): Int`
  - `fun pickDefaultFree(catalogue: ModelCatalogue): ModelInfo?` — Il gratuito migliore secondo [score]; null se nessun `:free` sa usare i tool (o e' da evitare).
  - `fun recommended(catalogue: ModelCatalogue, limit: Int = 8): List<ModelInfo>` — Fino a otto: i gratuiti idonei in testa, poi per punteggio e prezzo crescente.

## `engine-ai/ai/provider/OpenRouterProvider.kt`

- `data class OpenRouterKeyInfo(val label: String?, val limitUsd: Double?, val limitRemainingUsd: Double?, val usageUsd: Double?, val usageDailyUsd: Double?, val isFreeTier: Boolean)` — Cosa `GET /key` dice della chiave: crediti, uso, se e' un account senza acquisti.
- `enum class OpenRouterDataPolicy` — La preferenza di OpenRouter per chat, foto e audio. DENY chiede il vincolo di instradamento data_collection, distinto da una garanzia di assenza di conservazione.
- `enum class OpenRouterRouting` — Come OpenRouter sceglie il fornitore di un modello (4.0, F9.10d; scelta di Alessio 4 B): l'interruttore «piu' affidabile / piu' economico» delle impostazioni.
- `open class OpenRouterProvider(http: AiHttp, apiKey: String, private val referer: String, private val title: String, private val fallbackModels: List<String> = emptyList(), private val dataPolicy: OpenRouterDataPolicy = OpenRouterDataPolicy.ACCOUNT, private val routing: OpenRouterRouting = OpenRouterRouting.RELIABLE) : OpenAiCompatProvider(http, BASE_URL, apiKey), ImageEditProvider` — OpenRouter: lo stesso dialetto di Groq piu' il routing (`models` di riserva, `provider` con la privacy e l'ordine dei fornitori), il `reasoning` unificato, l'uso col costo. Le trascrizioni viaggiano in JSON base64 o multipart su `/audio/transcriptions`. Il catalogo e' pubblico e grande: lo legge [ModelCatalog].
  - `suspend fun keyInfo(): OpenRouterKeyInfo`
  - `companion object`
    - `const val BASE_URL`
    - `const val MODELS_PATH` — P-73 · Il catalogo generale con le modalità: di serie `/models` elenca solo i modelli che scrivono testo, e i modelli di trascrizione (coi loro prezzi) restavano fuori. `output_modalities=text,transcription` li dà nella stessa chiamata: il 12/12/2026 466 voci con `/models`, 505 con questa (le 466 più le 39 di trascrizione). Le capacità della trascrizione restano in `/audio/transcriptions/models`.
    - `const val SESSION_ID_MAX` — La lunghezza massima di `session_id` (documentazione di OpenRouter, 27/11/2026).

## `engine-ai/ai/provider/ProviderAttemptLifecycle.kt`

- `interface ProviderAttemptLifecycle` — Atomic app-owned admission and durable settlement; no pricing or domain policy in the engine.
  - `suspend fun beforeAttempt(attempt: ProviderAttempt)`
  - `suspend fun afterAttempt(settlement: ProviderSettlement)`
  - `object None : ProviderAttemptLifecycle`
- `class ProviderExecutionContext(val executionId: String, val purpose: String, val lifecycle: ProviderAttemptLifecycle, val beforeDispatch: suspend (ProviderDispatch) -> Unit = {}) : AbstractCoroutineContextElement(Key)` — Inherited by chat and transcription calls, including internally constructed helper/router requests.
  - `companion object Key : CoroutineContext.Key<ProviderExecutionContext>`
- `class ProviderTransportStart(val onDispatch: (ProviderAttempt) -> Unit) : AbstractCoroutineContextElement(Key)` — Ultimo consenso dell'ospite per ciascun tentativo. Si installa nel contesto della coroutine insieme a [ProviderExecutionContext]. Dopo le ammissioni e i controlli locali, prima di aprire HTTP, [onDispatch] può registrare la partenza in modo durevole o fermarla lanciando. Nessun lock del motore durante la chiamata.
  - `companion object Key : CoroutineContext.Key<ProviderTransportStart>`
- `class ProviderAdmissionDenied @JvmOverloads constructor(val reason: String, provider: ProviderId? = null) : CancellationException(reason)` — Diniego locale di ammissione (P-31c / P-37): estende intenzionalmente [CancellationException] affinché un blocco di fatturazione (`key_billing`), di selezione (`selection_changed`) o di budget attraversi le barriere di cancellazione senza venire mangiato come failover silenzioso o replay verso altri provider cloud.
- `class ProviderObserverFailure(val attemptId: String, cause: Throwable) : CancellationException("Provider observer failed for $attemptId")` — Control signal raised when an app-owned attempt observer fails; crosses cancellation barriers without replay.
- `enum class ProviderAttemptKind` — Distingue la spesa per operazione indipendentemente dallo scopo scelto dall’ospite.
- `data class ProviderAttempt(val attemptId: String, val executionId: String?, val purpose: String?, val dispatch: ProviderDispatch, val streaming: Boolean, val payloadBytes: Int, val maxOutputTokens: Int?, val toolCount: Int, val binaryInputBytes: Long, val webSearch: Boolean, val webSearchMaxResults: Int?, val documents: Boolean, val structuredOutput: Boolean, val modelCandidates: List<String> = listOf(dispatch.model), val inputTokenUpperBound: Int? = null, val kind: ProviderAttemptKind = ProviderAttemptKind.CHAT)`
  - `fun copy(attemptId: String = this.attemptId, executionId: String? = this.executionId, purpose: String? = this.purpose, dispatch: ProviderDispatch = this.dispatch, streaming: Boolean = this.streaming, payloadBytes: Int = this.payloadBytes, maxOutputTokens: Int? = this.maxOutputTokens, toolCount: Int = this.toolCount, binaryInputBytes: Long = this.binaryInputBytes, webSearch: Boolean = this.webSearch, webSearchMaxResults: Int? = this.webSearchMaxResults, documents: Boolean = this.documents, structuredOutput: Boolean = this.structuredOutput, modelCandidates: List<String> = this.modelCandidates, inputTokenUpperBound: Int? = this.inputTokenUpperBound): ProviderAttempt`
- `enum class ProviderAttemptOutcome`
- `enum class ProviderDispatchCertainty`
- `data class ProviderSettlement(val attempt: ProviderAttempt, val outcome: ProviderAttemptOutcome, val certainty: ProviderDispatchCertainty, val usage: Usage?, val rateLimit: RateLimitInfo, val httpStatus: Int?, val retryAfterSec: Double?, val errorType: String?, val partialResponse: Boolean, val applicationStatus: Int? = null)`
  - `fun copy(attempt: ProviderAttempt = this.attempt, outcome: ProviderAttemptOutcome = this.outcome, certainty: ProviderDispatchCertainty = this.certainty, usage: Usage? = this.usage, rateLimit: RateLimitInfo = this.rateLimit, httpStatus: Int? = this.httpStatus, retryAfterSec: Double? = this.retryAfterSec, errorType: String? = this.errorType, partialResponse: Boolean = this.partialResponse)`

## `engine-ai/ai/provider/ProviderFactory.kt`

- `data class ReadyProvider(val provider: ChatProvider, val chatModel: String, val sttModel: String?, val classifierModel: String?, val deepModel: String? = null, val catalogue: ModelCatalogue? = null, val billing: AiKeyBilling = AiKeyBilling.Unknown)` — Un provider pronto a rispondere, coi modelli con cui lo si vuole usare adesso, uno per livello: [chatModel] risponde, [classifierModel] fa da router (null = la chat fa anche quello), [deepModel] legge documenti e testi lunghi (null = la chat fa anche quello). Il [catalogue], se c'e', dice cosa ogni modello sa prendere in ingresso. [sttModel] è null senza una trascrizione utilizzabile.
  - `fun copy(provider: ChatProvider = this.provider, chatModel: String = this.chatModel, sttModel: String? = this.sttModel, classifierModel: String? = this.classifierModel, deepModel: String? = this.deepModel, catalogue: ModelCatalogue? = this.catalogue): ReadyProvider` — **DEPRECATO: Firma mantenuta per la compatibilita' binaria.** — La `copy` della R37, senza [billing] (che resta quello di questo provider): firma JVM mantenuta.
  - `fun model(tier: ModelTier): String`
  - `fun capabilities(model: String): ModelCapabilities`
- `class ProviderFactory(private val http: AiHttp, private val keys: AiKeyStore, private val settings: AiSettingsStore, private val referer: String, private val appTitle: String, private val catalogs: ModelCatalogStore? = null, private val decorate: (ChatProvider) -> ChatProvider = { it }, private val clock: () -> Long = System::currentTimeMillis)` — Costruisce i provider per ogni domanda leggendo le chiavi dal loro deposito: una chiave cambiata nelle impostazioni vale alla domanda dopo, senza riavvii. L'ordine e' quello dell'utente, filtrato sui provider che hanno una chiave verificata.
  - `enum class Kind`
  - `suspend fun build(provider: ProviderId, settings: AiSettings): ReadyProvider?` — Costruisce un [ReadyProvider] per [provider] con le [settings] passate dal chiamante. Il controllo di invio confronta lo store al momento di `build()` contro quello attuale e ammette solo `openRouterFallbacks` come sottosequenza ordinata dello store (es. `emptyList()`) e `freeOnly` non meno restrittivo; su `sttModels`, `sttOrder`, `openRouterDataPolicy` e `openRouterRouting` esige corrispondenza stretta.
  - `suspend fun ordered(kind: Kind): List<ReadyProvider>` — I provider con chiave verificata, nell'ordine di [kind]. Per [Kind.STT] servono anche modelli utilizzabili.
  - `suspend fun forVerification(provider: ProviderId): ChatProvider?` — Un provider con chiave anche se non ancora verificata: per verificarla.

## `engine-ai/ai/provider/ProviderId.kt`

- `enum class ProviderId(val id: String, val label: String)` — I servizi che l'assistente sa usare, ognuno con la chiave dell'utente. L'ordine di dichiarazione e' anche l'ordine di default con cui rispondono (Groq -> Gemini -> OpenRouter): Groq perche' e' il piu' veloce e gratuito, Gemini perche' e' gratuito e largo, OpenRouter per ultimo perche' i suoi modelli migliori costano. Mistral entra solo nella trascrizione.
  - `companion object`
    - `fun fromId(id: String?): ProviderId?`
    - `val defaultOrder: List<ProviderId>` — L'ordine con cui l'app parte, prima che l'utente lo tocchi.
    - `val transcriptionOrder: List<ProviderId>`

## `engine-ai/ai/provider/ToolCallAssembler.kt`

- `class ToolCallAssembler(private val idFactory: () -> String = { localCallId() })` — Ricompone le tool call di uno stream. Groq e OpenRouter mandano il nome nel primo pezzo e gli argomenti a frammenti di stringa JSON; Gemini ogni `functionCall` intera in una parte. Qui si accumula per indice e alla fine si parsa una volta: argomenti malformati diventano `{"_raw": "..."}` ([RAW_ARGUMENTS]), invece di far cadere il giro.
  - `fun add(part: ChatDelta.ToolCallPart)`
  - `val isEmpty: Boolean get()`
  - `fun build(): List<ToolCall>`
  - `companion object`
    - `const val RAW_ARGUMENTS` — La chiave con cui arrivano argomenti che non sono un oggetto JSON (il testo com'era).
    - `fun parseArguments(raw: String): JsonObject`
    - `fun unreadable(arguments: JsonObject): String?` — Il testo degli argomenti se non erano un oggetto JSON leggibile (4.0, F9.10g); null se lo erano.
    - `fun localCallId(): String` — Un id locale per i provider che non ne danno (Gemini): stile OpenAI, cosi' Groq lo accetta.

## `engine-ai/ai/provider/TranscriptionModels.kt`

- `object TranscriptionModels` — Regola comune del selettore, della fabbrica e del controllo sul modello effettivo.
  - `fun cost(id: ProviderId, billing: AiKeyBilling, model: String, catalogue: ModelCatalogue?): AiKeyCost`
  - `fun select(id: ProviderId, settings: AiSettings, billing: AiKeyBilling, catalogue: ModelCatalogue?): String?` — Con filtro attivo Ask serve per chiedere la dichiarazione solo in mancanza di un gratuito.
  - `fun selectable(id: ProviderId, settings: AiSettings, billing: AiKeyBilling, catalogue: ModelCatalogue?): List<ModelInfo>`

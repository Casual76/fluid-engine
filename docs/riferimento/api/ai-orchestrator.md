<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/ai-orchestrator.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# API · engine-ai: orchestratore, router, tool

_Generato sull'engine 4.0.0-dev da `scripts/gen_api_catalog.py`. Non si modifica a mano._

## `engine-ai/ai/orchestrator/AiConfirmationGate.kt`

- `enum class ConfirmationOutcome`
- `class AiConfirmationGate(val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS)` — Il cancello delle conferme: un tool che vuole scrivere chiama [ask] e resta sospeso finche' la UI, che osserva [current], non chiama [resolve] — o finche' non scade il tempo.
  - `val current: StateFlow<PendingConfirmation?>` — La conferma a schermo, o null. E' sempre una: le altre aspettano in fila.
  - `val queued: StateFlow<Int>` — Quante richieste aspettano il loro turno dietro a quella a schermo: "1 di 3" per una card che lo dice.
  - `fun bindState(target: MutableStateFlow<AssistantState>, fallbackProvider: ProviderId = ProviderId.defaultOrder.first(), restore: (previous: AssistantState, awaiting: AssistantState.AwaitingConfirmation, current: AssistantState) -> AssistantState? = RestorePrevious)` — Il cancello scrive su [target] lo stato [AssistantState.AwaitingConfirmation] mentre una conferma e' a schermo: la domanda e il provider sono quelli dello stato di prima (o [fallbackProvider], se quello non ne ha uno: ascolto, trascrizione), le parole sono quelle della richiesta.
  - `fun unbindState()` — Il cancello smette di scrivere lo stato. Le conferme restano su [current].
  - `suspend fun ask(title: String, detail: String?): ConfirmationOutcome`
  - `fun resolve(id: Long, confirmed: Boolean)` — La risposta alla conferma a schermo: un [id] che non e' il suo (la richiesta di prima, una in fila) non conta.
  - `fun cancel()` — La domanda e' stata fermata: chi aspettava riceve un no — la conferma a schermo e tutte quelle in fila. Una richiesta che arriva dopo comincia da capo.
  - `companion object`
    - `const val DEFAULT_TIMEOUT_MILLIS`
    - `val RestorePrevious: (AssistantState, AssistantState.AwaitingConfirmation, AssistantState) -> AssistantState?` — La regola di serie di [bindState]: se lo stato e' ancora quello della conferma torna quello di prima, se e' arrivato altro nel frattempo non si tocca (uno stato vecchio non ne calpesta uno nuovo).

## `engine-ai/ai/orchestrator/AiDiagnosticsLog.kt`

- `data class ToolTrace(val name: String, val millis: Long, val ok: Boolean, val chars: Int, val result: dev.antigravity.fluidengine.ai.tools.ToolResultDetails? = null)` — Una chiamata a un tool, com'e' andata.
- `data class ModelUse(val provider: ProviderId, val tier: ModelTier, val model: String, val requested: String? = null)` — Un modello che ha risposto davvero in una domanda (1.29.0): quale provider, a quale livello, quale modello.
- `data class ModelGone(val provider: ProviderId, val tier: ModelTier, val model: String, val replacement: String?, val discovered: Boolean)` — Un modello di servizio che il fornitore ha detto sparito (4.0, F9.10j): un 404, o il suo «model not found / decommissioned». Sono i modelli che la domanda puo' saltare senza cambiare chi risponde: quello del router e quello del riassunto della storia (il livello [ModelTier.ROUTER], o quello di `AiOrchestratorConfig.historySummaryTier`).
  - `val line: String` — La riga per il registro, in italiano come il resto della diagnostica dell'engine.
- `enum class SwitchReason` — Cosa e' successo a un servizio, in termini che si dicono all'utente (2.8.0): perche' si e' passati a un altro ([ProviderSwitch]), o perche' la domanda e' finita li' (`AssistantFailure.reason`).
  - `companion object`
    - `fun of(error: Throwable?): SwitchReason?` — Il perche' di un errore; null per quelli che non riguardano il servizio (chiave, contenuto bloccato, altro).
- `data class ProviderSwitch(val from: ProviderId, val to: ProviderId, val reason: SwitchReason)` — Un cambio di servizio a meta' domanda (2.8.0): da chi, a chi, e perche'.
- `data class AiRequestLog(val startedAtMillis: Long, val question: String, val mode: AskMode, val provider: ProviderId, val model: String, val switchedTo: List<ProviderId>, val groups: List<String>, val classifierUsed: Boolean, val tools: List<ToolTrace>, val steps: Int, val usage: Usage?, val durationMillis: Long, val outcome: String, val error: String?, val rateLimit: RateLimitInfo?, val waitedSeconds: Int, val tierReached: ModelTier = ModelTier.CHAT, val models: Map<ModelTier, String> = emptyMap(), val modelsUsed: List<ModelUse> = emptyList(), val switches: List<ProviderSwitch> = emptyList(), val calls: Int = 0, val firstTextMillis: Long? = null, val summarized: Int = 0, val modelsGone: List<ModelGone> = emptyList())` — Una domanda intera, per la pagina Diagnostica: chi ha risposto, con cosa, quanto e' costata.
- `class AiDiagnosticsLog(private val capacity: Int = 10)` — Le ultime dieci domande, in memoria: nessun contenuto sopravvive alla chiusura dell'app.
  - `val entries: StateFlow<List<AiRequestLog>>`
  - `val unavailableModels: StateFlow<Map<ProviderId, Set<String>>>` — I modelli che un fornitore ha detto spariti in questa sessione (4.0, F9.10j), per fornitore. Solo in memoria, come `AiKeyVerifier.unavailable`: al riavvio dell'app un modello tornato disponibile si riprova. [clear] non la svuota: e' lo stato dell'engine, non la lista delle domande.
  - `fun markUnavailable(provider: ProviderId, model: String): Boolean` — Segna [model] di [provider] come sparito per la sessione; vero se non lo era gia'.
  - `fun isUnavailable(provider: ProviderId, model: String): Boolean` — Vero se [provider] ha detto, in questa sessione, che [model] non c'e' piu'.
  - `val rateLimits: StateFlow<Map<ProviderId, RateLimitInfo>>`
  - `fun add(log: AiRequestLog)`
  - `fun rateLimit(provider: ProviderId, info: RateLimitInfo)`
  - `fun clear()`

## `engine-ai/ai/orchestrator/AiOrchestrator.kt`

- `data class AskResult(val answer: String, val chips: List<AnswerChip>, val provider: ProviderId, val usage: Usage?, val toolsUsed: List<String>, val log: AiRequestLog, val tierReached: ModelTier, val lastCallUsage: Usage? = null, val lastCallModel: String? = null, val lastCallContextWindow: Int? = null, val followUps: List<AnswerChip> = emptyList(), val reasoning: List<AiStatusStep> = emptyList())` — Cio' che una domanda produce, oltre allo stato: la risposta e la sua traccia.
  - `val lastCallTokens: Int? get()` — F9.13 · Letti piu' scritti dell'ultima chiamata; null se il servizio non li ha detti.
  - `fun copy(answer: String = this.answer, chips: List<AnswerChip> = this.chips, provider: ProviderId = this.provider, usage: Usage? = this.usage, toolsUsed: List<String> = this.toolsUsed, log: AiRequestLog = this.log, tierReached: ModelTier = this.tierReached, lastCallUsage: Usage? = this.lastCallUsage, lastCallModel: String? = this.lastCallModel, lastCallContextWindow: Int? = this.lastCallContextWindow, followUps: List<AnswerChip> = this.followUps): AskResult` — **DEPRECATO: Retained for binary compatibility** — La `copy` di R38, senza [reasoning] (R39, P-94): la sequenza di questo risultato resta com'era.
  - `fun copy(answer: String = this.answer, chips: List<AnswerChip> = this.chips, provider: ProviderId = this.provider, usage: Usage? = this.usage, toolsUsed: List<String> = this.toolsUsed, log: AiRequestLog = this.log, tierReached: ModelTier = this.tierReached, lastCallUsage: Usage? = this.lastCallUsage, lastCallModel: String? = this.lastCallModel, lastCallContextWindow: Int? = this.lastCallContextWindow): AskResult` — **DEPRECATO: Retained for binary compatibility** — La `copy` di R37, senza [followUps] (R38, P-46): i suggerimenti di questo risultato restano com'erano.
- `class AskInput<C>(val question: String, val mode: AskMode, val language: String, val settings: AiSettings, val providers: List<ReadyProvider>, val toolContext: C, val systemPrompt: String, val conversation: Conversation, val actionsEnabled: Boolean, val forceFinalPrompt: String = AiPrompts.forceFinal(language), val preselectedGroups: Set<AiToolGroup>? = null, val routerHint: Set<AiToolGroup> = emptySet(), val deepRequested: Boolean = false, val chipFilter: (AnswerChip) -> Boolean = { true }, val attachmentFallback: suspend (ContentPart) -> String? = { null }, val attachments: List<ContentPart> = emptyList(), val pinProvider: Boolean = false, val onModelUnavailable: (ProviderId, String) -> Unit = { _, _ -> }, val prepareToolExecution: suspend (ToolCall) -> ToolExecution = { ToolExecution(UUID.randomUUID().toString()) }, val onToolOutput: suspend (ToolCall, ToolExecution?, ToolOutput) -> Unit = { _, _, _ -> }, val prepareToolParts: suspend (List<ContentPart>) -> List<ContentPart> = { it }, val strictToolExecution: Boolean = false, val skipRouter: Boolean = false, val turnContext: String = "", val fileTokens: Int = 0, val nativeDocuments: Boolean = false, val followUps: Int = 0, val chipTypes: Set<String> = ChipParser.KnownTypes, val toolApp: (String) -> AiStatusToolApp? = { null })` — Cio' che serve all'orchestratore per una domanda, preparato dall'app: il contesto dei tool ([C]), il prompt, la conversazione, e i ganci con cui l'app orienta il giro senza che l'engine conosca il suo dominio.
- `data class AiOrchestratorConfig(val maxRounds: Int = 8, val maxMoreTools: Int = 2, val maxOutputTokens: Int = 1_500, val parallelTools: Int = 4, val toolTimeoutMillis: Long = 30_000L, val totalBudgetMillis: Long = 240_000L, val finalReserveMillis: Long = 20_000L, val historyBudgetGroq: Int = 5_000, val historyBudgetOther: Int = 60_000, val escalationChars: Int = 12_000, val toolTextChars: Int = ToolText.MAX_CHARS, val attachmentTextChars: Int = 12_000, val fileTextShare: Double = 0.3, val fileTextMaxChars: Int = 400_000, val fileTextCharsGroq: Int = 24_000, val historyMinTokens: Int = 1_000, val publishMinChars: Int = 24, val publishMinMillis: Long = 150L, val temperature: Double? = null, val maxLoadedTools: Int = 80, val maxOpens: Int = 4, val streamChunkTimeoutMillis: Int = 45_000, val thinkingChunkTimeoutMillis: Int = 120_000, val confirmationTimeoutMillis: Long = AiConfirmationGate.DEFAULT_TIMEOUT_MILLIS, val deepTierEnabled: Boolean = true, val searchLimit: Int = ToolSearch.DEFAULT_LIMIT, val searchPreload: Int = 3, val searchPreloadMinScore: Double = 5.0, val maxSearchedTools: Int = 12, val historyToolResultChars: Int = 1_200, val reasoningOutputTokens: Map<ReasoningLevel, Int> = DEFAULT_REASONING_OUTPUT_TOKENS, val toolCallCorrections: Int = 1, val longHistory: Boolean = true, val historyWindowShare: Double = 1.0 / 3, val historySummaryTokens: Int = 700, val historySummaryTier: ModelTier = ModelTier.ROUTER, val historyKeepsTurnContext: Boolean = true, val offerDeepTool: Boolean = false, val searchPreloadApps: Int = 2, val reuseIdenticalReads: Boolean = true, val keepTurnModel: Boolean = true)` — I numeri dell'orchestratore, tutti in un posto: l'app li alza o li abbassa per il suo caso.
  - `companion object`
    - `val DEFAULT_REASONING_OUTPUT_TOKENS: Map<ReasoningLevel, Int>` — Il posto di serie per il ragionamento (4.0, F9.10d): basso 1.024, medio 2.048, alto 4.096 gettoni.
  - `fun fileTextChars(provider: dev.antigravity.fluidengine.ai.provider.ProviderId, contextWindow: Int?): Int` — F9.13 · Quanti caratteri del testo di un file di un'app Aria legge con un modello ([AiAssistFileCapabilities] di `engine-ai-bridge`, `text.chars`): la parte [fileTextShare] della finestra [contextWindow] (4 caratteri a gettone), fra 12.000 e [fileTextMaxChars]; su Groq al piu' [fileTextCharsGroq]. Senza la finestra nel catalogo, 48.000.
  - `fun readTimeoutFor(tier: ModelTier, reasoning: ReasoningLevel, budgetRemainingMillis: Long): Int` — Il timeout di lettura di un giro (2.8.0): [thinkingChunkTimeoutMillis] se il modello pensa ([reasoning] diverso da NONE) o il livello e' il profondo, [streamChunkTimeoutMillis] altrimenti.
- `class AiOrchestrator<C>(private val registry: ToolRegistry<C>, private val router: AiRouter, private val diagnostics: AiDiagnosticsLog, private val failover: FailoverPolicy = FailoverPolicy(), private val config: AiOrchestratorConfig = AiOrchestratorConfig(), private val clock: () -> Long = System::currentTimeMillis, private val usageSink: AiUsageSink? = null, private val gate: AiConfirmationGate? = null)` — Il cervello: stadio 1 (gruppi, o il pre-router dell'app) -> giro dei tool in stream con esecuzione parallela, budget di tempo e di giri, cambio di provider sui 429 e sui 5xx, attesa col conto alla rovescia quando non c'e' nessuno a cui passare.
  - `val maxRounds: Int get()`
  - `suspend fun previewRequest(input: AskInput<C>): AiRequestPreview` — Anteprima locale del primo giro, per il contatore del contesto prima dell'invio. Usa il primo provider e non modifica la conversazione. Può invocare [AskInput.attachmentFallback] per preparare gli allegati come [ask]. Quando occorrono il router remoto o un nuovo riassunto, usa i rispettivi ripieghi locali e lo indica nell'esito.
  - `suspend fun ask(input: AskInput<C>, state: MutableStateFlow<AssistantState>): AskResult`
  - `suspend fun askWithRequestPreview(input: AskInput<C>, state: MutableStateFlow<AssistantState>, onRequestPrepared: (AiRequestPreview) -> Unit): AskResult` — Come [ask], con il primo payload effettivo dopo le decisioni del router e del riassunto. [onRequestPrepared] lo riceve prima della prima chiamata di risposta, una volta per domanda.
  - `val confirmationWindowMillis: Long get()` — La finestra con cui l'utente puo' rispondere a una conferma: quella del cancello, se l'app l'ha dato.
  - `fun toolTimeoutMillis(tool: AiTool<C>, budgetRemainingMillis: Long, confirmationsInRound: Int = 1): Long` — Quanto aspetta l'orchestratore un tool prima di rispondere al modello "non ha risposto in tempo" (3.0.0). Dipende dal tool, da quanto budget resta nella domanda e da quante conferme stanno nel giro:
- `class AssistantFailure(val kind: FailureKind, val error: AiError?, val retryAfterSec: Int? = null, val provider: ProviderId? = null, val reason: SwitchReason? = null, val switches: List<ProviderSwitch> = emptyList()) : Exception(error?.message ?: kind.name)` — La fine di una domanda che non ha risposta: la sessione la traduce in [AssistantState.Failed]. Dalla 2.8.0 dice anche chi ha fallito per ultimo ([provider]), cosa gli e' successo ([reason]: un `tool_use_failed`, un modello sparito, una risposta vuota) e i cambi di servizio fatti prima ([switches]), per la frase della card e per il foglio "Dettagli".
  - `companion object`
    - `fun of(error: Throwable, other: FailureKind = FailureKind.UNKNOWN, provider: ProviderId? = null): AssistantFailure` — Il fallimento di un errore qualunque (3.0.0), per chi non passa dall'orchestratore: la trascrizione di una domanda parlata. [FailureKinds.of] sceglie la ragione ([other] per quelle che non sono di chiave, di limite o di rete), l'attesa del 429 diventa secondi interi (per eccesso: aspettare di meno non serve), e un [AssistantFailure] che c'e' gia' resta com'e'.

## `engine-ai/ai/orchestrator/AiRequestPreview.kt`

- `data class AiRequestPreview(val systemPrompt: String, val messages: List<Message>, val tools: List<ToolSpec>, val modelId: String, val contextWindow: Int?, val breakdown: AiContextBreakdown, val estimatesRouting: Boolean, val estimatesSummary: Boolean)` — Il primo giro della domanda, con il payload neutro che l'engine passa agli adapter. [estimatesRouting] e [estimatesSummary] indicano quando l'anteprima locale ha usato il ripiego del router o del riassunto. [contextWindow] è null se il catalogo non la dichiara.
- `data class AiContextBreakdown(val system: Int, val tools: Int, val history: Int, val historyAttachments: Int, val newAttachments: Int, val question: Int)` — I gettoni stimati in ingresso. [history] comprende il riassunto e i risultati degli strumenti riletti. In [question] rientrano il contesto del turno e l'eventuale richiesta di concludere. I ripieghi testuali di nuovi allegati contano in [newAttachments].
  - `val total: Int get()`

## `engine-ai/ai/orchestrator/AiRouter.kt`

- `data class RouterVerdict(val groups: Set<AiToolGroup>, val deep: Boolean = false, val category: AiToolCategory? = null, val none: Boolean = false)` — Cosa lo stadio 1 ha deciso: i gruppi da caricare e se servira' il livello profondo. Con un catalogo gerarchico anche la [category] scelta (i gruppi vuoti = "apri la categoria con i suoi gruppi di partenza") e [none], che dice "questa domanda non ha bisogno di strumenti".
- `class AiRouter(private val groups: List<AiToolGroup>, private val actionGroup: AiToolGroup?, private val domainHint: String, private val defaultGroups: List<AiToolGroup>, private val maxGroups: Int = MAX_GROUPS, private val categories: List<AiToolCategory> = emptyList())` — Lo stadio 1 del catalogo a due stadi: una chiamata piccola, con uscita strutturata, che sceglie i gruppi di strumenti (al massimo [maxGroups]) e dice se la domanda avra' bisogno di leggere un documento o molto testo — nel qual caso l'orchestratore parte gia' dal livello profondo. Non fa mai fallire la domanda: se il modello sbaglia o non risponde, c'e' [fallback].
  - `val hierarchical: Boolean get()`
  - `val schema: JsonObject`
  - `fun prompt(language: String, actionsEnabled: Boolean, loadedCategories: Set<AiToolCategory> = emptySet()): String`
  - `suspend fun classify(provider: ChatProvider, model: String, question: String, previousQuestion: String?, previousGroups: Set<AiToolGroup>, language: String, actionsEnabled: Boolean, hint: Set<AiToolGroup> = emptySet(), loadedCategories: Set<AiToolCategory> = emptySet()): RouterVerdict`
  - `suspend fun classifyWithTurn(provider: ChatProvider, model: String, question: String, previousQuestion: String?, previousGroups: Set<AiToolGroup>, language: String, actionsEnabled: Boolean, hint: Set<AiToolGroup> = emptySet(), loadedCategories: Set<AiToolCategory> = emptySet()): Pair<RouterVerdict, ChatTurn>` — Come [classify], ma torna anche il turno del provider: l'orchestratore ne registra l'uso.
  - `fun parse(text: String?, actionsEnabled: Boolean, loadedCategories: Set<AiToolCategory> = emptySet()): RouterVerdict?`
  - `fun fallback(previousGroups: Set<AiToolGroup>): Set<AiToolGroup>`
  - `companion object`
    - `const val MAX_GROUPS`
    - `const val NONE` — La categoria che il router scrive quando la domanda non ha bisogno di strumenti.
- `object AiPrompts` — Le frasi senza dominio che l'orchestratore aggiunge da solo, nella lingua dell'app.
  - `fun forceFinal(language: String): String` — La frase dell'ultimo giro: niente altri strumenti, si risponde con quello che c'e'. Dalla 4.0 (F9.10c) va come messaggio in coda alla conversazione (ruolo utente), con gli schemi ancora nella richiesta e `tool_choice` none; prima era un messaggio di sistema, che Gemini mette nella systemInstruction, in cima alla richiesta.
  - `fun turnContext(language: String, text: String): String` — Il blocco del contesto di una domanda (4.0, F9.10c, `AskInput.turnContext`), in coda al suo messaggio: una riga che dice cos'e' e poi il testo dell'app. Vuoto se il testo e' vuoto.
  - `fun toolCallRejected(language: String, detail: String, generation: String?): String` — La correzione dopo un `tool_use_failed` (4.0, F9.10g): il servizio ha rifiutato la chiamata che il modello aveva scritto (un nome o un argomento che non tornano con lo schema, un JSON rotto). Va in coda alla richiesta, una volta, come messaggio con ruolo utente: il modello sa cosa ha sbagliato e la riscrive. Prima si riprovava la richiesta identica.
  - `fun historySummary(language: String, text: String, exchanges: Int): String` — Il riassunto dei turni vecchi in testa alla storia (4.0, F9.10e): una riga che dice cos'e', poi il testo, scritto una volta e ripetuto identico finche' non serve riassumere ancora.
  - `fun summarizer(language: String, maxWords: Int): String` — Le istruzioni della chiamata che riassume i turni vecchi (4.0, F9.10e).
  - `fun repeatedRead(language: String): String` — La riga in testa a una lettura servita dalla memoria della domanda (4.0, F9.10f): la stessa chiamata, con gli stessi argomenti, c'era gia'; lo strumento non e' ripartito e il risultato e' quello di prima.
  - `fun attachmentEarlier(language: String, name: String?): String` — Nella storia lunga, al posto di un allegato di una domanda di prima (4.0, F9.10e): c'era, e il modello l'ha gia' letto.
  - `fun attachmentIntro(language: String, name: String?): String` — La riga che precede un allegato passato al modello come parte di un messaggio.
  - `fun attachmentUnreadable(language: String, name: String?): String` — Quando il modello non regge l'allegato e l'app non sa tradurlo in testo.
  - `fun attachmentDropped(language: String, name: String?): String` — Nella storia riletta per un altro modello: l'allegato c'era, questo modello non lo legge.
  - `fun userAttachmentText(language: String, name: String?): String` — La riga che precede il testo di un allegato dell'utente tradotto dall'app.

## `engine-ai/ai/orchestrator/AiUsageSink.kt`

- `data class AiUsageEvent(val atMillis: Long, val conversationId: Long, val provider: ProviderId, val model: String, val tier: ModelTier, val usage: Usage?, val rateLimit: RateLimitInfo, val durationMillis: Long, val error: AiError? = null, val firstDeltaMillis: Long? = null, val servedModel: String? = null)` — Una chiamata a un provider, com'e' andata: chi, con quale modello e livello, quanti token, cosa dicevano gli header sui limiti, quanto ha aspettato, e l'errore se non ha risposto. Una per turno — il router, ogni giro della chat, la riprova senza stream — non una per domanda: un'app che tiene il conto dei consumi per modello li vuole separati.
  - `val rateLimited: Boolean get()`
- `fun interface AiUsageSink` — Dove l'orchestratore e il router versano gli [AiUsageEvent] (1.26.0). L'engine non persiste niente: [AiDiagnosticsLog] tiene le ultime dieci domande in memoria, e per un tracker dei consumi che sopravviva alla chiusura dell'app serve un deposito dell'app. Viene chiamato sul thread della domanda: chi scrive su disco fa partire il lavoro altrove.
  - `fun onTurn(event: AiUsageEvent)`

## `engine-ai/ai/orchestrator/AssistantState.kt`

- `data class MicLevel(val level: Float = 0f, val speaking: Boolean = false)` — Quanto forte si sta sentendo, e se in questo istante e' parlato: la materia dell'aureola.
- `enum class AskMode` — Come e' arrivata la domanda: decide se la risposta va anche letta ad alta voce.
- `data class AnswerChip(val id: String, val value: String? = null)` — Un chip sotto la risposta: il modello scrive `[[id]]` o `[[id:valore]]`, la card lo rende toccabile. L'engine non sa cosa siano gli id: l'app li dichiara al modello nel prompt e li filtra con `AskInput.chipFilter`, poi li traduce in una pagina, un posto, un dettaglio.
- `enum class FailureKind` — Perche' e' andata male, in termini che la UI sa tradurre in una frase. Dalla 2.8.0 anche [MODEL_UNAVAILABLE] (il modello scelto non c'e' piu' e non c'era un altro servizio a cui passare) e [CONTEXT_TOO_LONG] (la domanda non ci stava nemmeno con la storia accorciata): in coda, perche' un'app che avesse salvato un ordinale non ne veda cambiare nessuno.
- `data class PendingConfirmation(val id: Long, val title: String, val detail: String?)` — Un'azione che aspetta il si' dell'utente: solo le parole con cui mostrarla. L'oggetto vero dell'azione lo tiene l'app, che e' l'unica a sapere cosa sia.
- `sealed interface AssistantState` — Lo stato dell'assistente, uno solo per volta: la UI lo osserva e disegna aureola, card e stati leggibili. Le stringhe non stanno qui (le chiavi si', le parole le mette la UI).
  - `data object Idle : AssistantState`
  - `data class Listening(val elapsedMillis: Long) : AssistantState` — In ascolto. Il livello del microfono **non** sta qui: cambiava cinquanta volte al secondo e ricomponeva tutto l'overlay a ogni frame audio (facendo ripartire, fra l'altro, gli effetti che fermavano la voce di sistema). Sta in un flusso a parte, che legge solo l'aureola.
  - `data object Transcribing : AssistantState`
  - `data object HeardNothing : AssistantState` — Nessun parlato: la card lo dice e si chiude da sola.
  - `data class Classifying(val question: String, val provider: ProviderId) : AssistantState`
  - `data class Working private constructor(val question: String, val step: Int, val maxSteps: Int, val statusKey: String, val statusExtra: Int, val provider: ProviderId, val tier: ModelTier, val toolName: String?, val reasoning: List<AiStatusStep>) : AssistantState` — Il giro dei tool. [statusKey] e' la chiave del testo di stato: lo `statusKey` di un gruppo, "thinking", "more_tools"; [statusExtra] quante chiamate in parallelo; [tier] con quale livello di modello si sta lavorando (la UI puo' dire "puo' volerci un po'" sul profondo).
    - `fun copy(question: String = this.question, step: Int = this.step, maxSteps: Int = this.maxSteps, statusKey: String = this.statusKey, statusExtra: Int = this.statusExtra, provider: ProviderId = this.provider, tier: ModelTier = this.tier): Working`
    - `val currentThought: AiStatusStep?` — R39 · P-94 · Il pensiero che il modello sta scrivendo adesso, se c'e': l'ultimo passo di [reasoning] mentre si pensa (non mentre girano gli strumenti). E' quello che la riga di stato mostra al posto della frase fissa (`toAiStatusStep`). Null con un servizio che non manda pensieri.
  - `data class WaitingRateLimit(val question: String, val provider: ProviderId, val secondsLeft: Int) : AssistantState`
  - `data class SwitchingProvider(val question: String, val from: ProviderId, val to: ProviderId, val reason: SwitchReason? = null) : AssistantState` — Si passa a un altro servizio; [reason] dice perche' (2.8.0), cosi' la card puo' dirlo ("Groq e' al limite").
  - `data class Answering(val question: String, val partial: String, val provider: ProviderId, val tier: ModelTier = ModelTier.CHAT) : AssistantState`
  - `data class AwaitingConfirmation(val question: String, val confirmation: PendingConfirmation, val provider: ProviderId) : AssistantState` — Un'azione con conferma: la card mostra i chip Conferma/Annulla finche' l'utente non sceglie.
  - `data class Done(val question: String, val answer: String, val chips: List<AnswerChip>, val provider: ProviderId, val mode: AskMode, val usage: Usage?, val toolsUsed: List<String>, val durationMillis: Long, val tierReached: ModelTier = ModelTier.CHAT, val switches: List<ProviderSwitch> = emptyList(), val followUps: List<AnswerChip> = emptyList(), val reasoning: List<AiStatusStep> = emptyList()) : AssistantState`
    - `fun copy(question: String = this.question, answer: String = this.answer, chips: List<AnswerChip> = this.chips, provider: ProviderId = this.provider, mode: AskMode = this.mode, usage: Usage? = this.usage, toolsUsed: List<String> = this.toolsUsed, durationMillis: Long = this.durationMillis, tierReached: ModelTier = this.tierReached, switches: List<ProviderSwitch> = this.switches, followUps: List<AnswerChip> = this.followUps): Done` — **DEPRECATO: Retained for binary compatibility** — La `copy` di R38, senza [reasoning] (R39, P-94): la sequenza di questo stato resta com'era.
    - `fun copy(question: String = this.question, answer: String = this.answer, chips: List<AnswerChip> = this.chips, provider: ProviderId = this.provider, mode: AskMode = this.mode, usage: Usage? = this.usage, toolsUsed: List<String> = this.toolsUsed, durationMillis: Long = this.durationMillis, tierReached: ModelTier = this.tierReached, switches: List<ProviderSwitch> = this.switches): Done` — **DEPRECATO: Retained for binary compatibility** — La `copy` di R37, senza [followUps] (R38, P-46): i suggerimenti di questo stato restano com'erano.
  - `data class Failed(val question: String?, val kind: FailureKind, val error: AiError?, val retryAfterSec: Int?, val partial: String?, val provider: ProviderId? = null, val reason: SwitchReason? = null) : AssistantState` — La domanda e' finita senza risposta. Dalla 2.8.0 [provider] e' il servizio che ha fallito per ultimo e [reason] cosa gli e' successo (da [AssistantFailure]): con [AiError.httpCode] e [AiError.providerMessage] sono la materia di un foglio "Dettagli".
  - `data class Cancelled(val question: String?, val partial: String?) : AssistantState`
  - `val isBusy: Boolean`
- `fun AssistantState.questionOrNull(): String?` — La domanda a cui lo stato si riferisce, se ne ha una (3.0.0): ogni app se ne scriveva una copia per riscrivere lo stato con una conferma o con un errore senza perdere il testo della domanda.
- `fun AssistantState.providerOrNull(): ProviderId?` — Il provider che lo stato dice di stare usando (3.0.0): quello di arrivo per un cambio di servizio, l'ultimo che ha fallito per un [AssistantState.Failed]; null dove non c'e' un provider (riposo, ascolto, trascrizione).

## `engine-ai/ai/orchestrator/AssistantStateStatusStep.kt`

- `data class AiStatusToolApp(val packageName: String? = null, val name: String? = null)` — Pacchetto per l'icona e nome visibile dello strumento, forniti dall'app che conosce il catalogo.
- `fun AssistantState.toAiStatusStep(language: String = FluidLanguage.current.tag, thoughtSummary: String? = null, thinkingIndex: Int? = null, resolveToolApp: (String) -> AiStatusToolApp? = { null }, modelThoughts: Boolean = true): AiStatusStep?` — La riga di stato da mostrare per un assistente attivo, con le stesse frasi fisse del ponte. Gli stati conclusi e il riposo restituiscono null.
- `fun AssistantState.toAiStatusStep(language: String = FluidLanguage.current.tag, thoughtSummary: String? = null, thinkingIndex: Int? = null, resolveToolApp: (String) -> AiStatusToolApp? = { null }): AiStatusStep?` — **DEPRECATO: Retained for binary compatibility** — La firma di R38, senza `modelThoughts` (R39, P-94): chi e' compilato su R38 vede la riga di prima, senza i pensieri.

## `engine-ai/ai/orchestrator/ChipParser.kt`

- `object ChipParser` — I marcatori `[[tipo:valore]]` nella risposta diventano chip; il testo mostrato non li ha. Quali chip valgono lo decide l'app con [accept]; i chip d'azione ammessi sono al massimo [max] (tre di serie).
  - `const val FOLLOW_UP_ID: String` — L'id dei suggerimenti di seguito (P-46): `[[segue:…]]`.
  - `const val FOLLOW_UP_MAX_CHARS: Int` — Quanto puo' essere lungo un suggerimento di seguito, in caratteri (P-46).
  - `val KnownTypes: Set<String>` — I tipi di marcatore di serie (R38): un `[[…]]` e' un chip solo se comincia con uno di questi e i due punti. Sono i chip che il prompt di PampAI chiede al modello (`apri`, `url`, `conversazione`, `luogo`, `impostazioni`, `promemoria`) e `segue`, i suggerimenti di seguito. L'app li allarga con `AskInput.chipTypes`.
  - `val ValuelessTypes: Set<String>` — I tipi di [KnownTypes] che non hanno un valore e valgono **anche senza i due punti**: `[[promemoria]]`. Gli altri tipi di serie restano `tipo:valore`.
  - `data class Parsed(val text: String, val chips: List<AnswerChip>, val followUps: List<AnswerChip>)` — Il risultato: il [text] da mostrare e salvare (senza i marcatori, col codice intatto), i [chips] d'azione e i [followUps] (chip con id [FOLLOW_UP_ID] e il suggerimento come valore). I [followUps] sono vuoti se non li ha chiesti l'app.
  - `fun effectiveTypes(types: Set<String>, followUps: Int): Set<String>` — Tipi usati dal salvataggio e dalla presentazione: quelli dell'app più `segue`, che si toglie sempre dal testo (C-6b3), anche con i seguiti spenti ([followUps] = 0) e con tutti i chip d'azione disattivati.
  - `fun stableText(text: String, types: Set<String> = KnownTypes, final: Boolean = false): String` — Per chi consuma il testo progressivamente, ad esempio la voce. Lo stesso testo ripulito del salvataggio, esclusi il possibile marcatore di [types] e il prefisso di una voce o citazione ancora senza corpo in fondo allo stream. Con [final] il testo si interpreta per intero. Usare [effectiveTypes] per i seguiti.
  - `fun parse(text: String, accept: (AnswerChip) -> Boolean = { true }, max: Int = 3, followUps: Int = 0, outsideCode: Boolean = true, types: Set<String> = KnownTypes): Parsed` — Cerca i marcatori in [text] e li toglie. I chip d'azione e i suggerimenti ([followUps], spenti di serie) escono a parte.
  - `fun extract(text: String, accept: (AnswerChip) -> Boolean = { true }, max: Int = 3, outsideCode: Boolean = true, types: Set<String> = KnownTypes): Pair<String, List<AnswerChip>>` — Il testo senza i marcatori e i chip d'azione, come prima di R38 (senza i suggerimenti): solo fuori dal codice, salvo `outsideCode = false`. Come [parse] coi seguiti spenti: `segue` si toglie e non e' un chip d'azione (C-6b3).
  - `fun extract(text: String, accept: (AnswerChip) -> Boolean = { true }, max: Int = 3): Pair<String, List<AnswerChip>>` — **DEPRECATO: Retained for binary compatibility** — La firma di R37: da R38 cerca solo fuori dal codice, e solo i tipi conosciuti.

## `engine-ai/ai/orchestrator/Conversation.kt`

- `data class Exchange(val question: String, val answer: String, val chips: List<AnswerChip>, val provider: ProviderId, val atMillis: Long, val attachments: List<ContentPart> = emptyList(), val messages: List<Message> = emptyList(), val fence: String? = null, val followUps: List<AnswerChip> = emptyList())` — Uno scambio finito, per la card: la domanda, la risposta, i chip. [attachments] sono le parti (immagini, documenti) che l'utente aveva messo nella domanda: il compattatore le ripropone solo per l'ultimo scambio, cosi' "e a destra cosa c'e'?" trova ancora lo screenshot.
  - `fun copy(question: String = this.question, answer: String = this.answer, chips: List<AnswerChip> = this.chips, provider: ProviderId = this.provider, atMillis: Long = this.atMillis, attachments: List<ContentPart> = this.attachments, messages: List<Message> = this.messages, fence: String? = this.fence): Exchange` — **DEPRECATO: Retained for binary compatibility** — La `copy` di R37, senza [followUps] (R38, P-46): i suggerimenti di questo scambio restano com'erano.
- `data class HistorySummary(val text: String, val exchanges: Int, val lastAtMillis: Long, val lastQuestion: String, val byModel: Boolean = true)` — Il riassunto dei turni vecchi di una conversazione (4.0, F9.10e; scelta di Alessio del 27/11): quando la storia non sta piu' nella sua parte della finestra del modello, gli scambi piu' vecchi diventano questo testo, **scritto una volta** e poi ripetuto identico a ogni domanda, finche' non serve riassumere ancora. [exchanges] sono gli scambi coperti, dal primo;
- `class Conversation(val id: Long, val startedAtMillis: Long)` — La conversazione in memoria: gli scambi conclusi, il traffico tool dell'ultima domanda (per i "e domani?"), i gruppi gia' aperti, il provider su cui si e' finiti. L'engine la tiene solo in memoria; un'app che vuole conservarla la ricostruisce da cio' che ha salvato ([exchanges] basta, il traffico tool si perde e va bene cosi';
  - `val exchanges`
  - `var lastToolRound: List<Message>` — `Assistant(toolCalls)` + `ToolResult` dell'ultima domanda. Con la storia di prima della 4.0 si ripropone una volta sola; con la storia lunga (F9.10e) il traffico tool di ogni domanda sta nel suo [Exchange.messages], e questo serve solo a uno scambio che l'app ha ricostruito senza messaggi.
  - `var lastGroups: Set<AiToolGroup>` — I gruppi dell'ultima domanda: il ripiego del router quando non capisce quella dopo.
  - `var lastToolNames: List<String>` — I nomi degli schemi dell'ultima domanda, nell'ordine in cui sono partiti (4.0, F9.10c): la domanda dopo riparte da qui, coi nuovi in coda, cosi' l'inizio della richiesta resta quello di prima e i fornitori lo riprendono dalla cache. Solo in memoria: una conversazione riletta dal disco riparte dall'ordine del catalogo, e va bene cosi'.
  - `val loadedGroups: LinkedHashSet<AiToolGroup>` — I gruppi aperti in questa conversazione (1.26.0), dal meno al piu' recente uso. Restano aperti finche' la conversazione vive: quello che il modello ha chiesto una volta non lo richiede a ogni domanda. L'orchestratore ne toglie dalla testa solo quando i loro tool superano il tetto (`AiOrchestratorConfig.maxLoadedTools`).
  - `val loadedCategories: LinkedHashSet<AiToolCategory>` — Le categorie aperte: quelle dei gruppi aperti, piu' quelle aperte senza sottocategoria.
  - `val loadedTools: LinkedHashSet<String>` — I tool caricati uno per uno dalla ricerca (4.0, F9.2: `cerca_strumenti` e il precaricamento), per nome, dal meno al piu' recente. Restano per la conversazione come i gruppi aperti, entro il tetto `AiOrchestratorConfig.maxSearchedTools` (cadono i piu' vecchi). Un'app che salva la conversazione salva anche questi nomi e li rimette qui.
  - `var summary: HistorySummary?` — Il riassunto dei turni vecchi (4.0, F9.10e), null finche' la storia ci sta intera. Lo scrive l'orchestratore all'inizio della domanda che non ci starebbe, e resta anche se quella domanda poi fallisce: vale per gli scambi gia' finiti. Un'app che salva la conversazione puo' salvarlo e rimetterlo qui: col testo di prima la cache dei fornitori riparte da dove era.
  - `var lastActivityMillis: Long`
  - `var provider: ProviderId?`
  - `fun touch(groups: Collection<AiToolGroup>)` — Segna questi gruppi come usati adesso: vanno in coda, e sono gli ultimi a cadere.
  - `fun isExpired(nowMillis: Long, ttlMillis: Long = TTL_MILLIS): Boolean`
  - `companion object`
    - `const val TTL_MILLIS: Long`
- `object HistoryCompactor` — Cosa del passato si manda al modello. Dalla 4.0 (F9.10e) di serie e' la **storia lunga** ([replay], [foldPoint], [shortened]): ogni scambio com'e' partito, e un riassunto scritto una volta per i turni che non ci stanno piu'.
  - `const val MAX_PAIRS`
  - `const val OLD_ANSWER_CHARS`
  - `const val CHARS_PER_TOKEN`
  - `const val MIN_REPLAY_CHARS` — Sotto questo tetto un risultato riproposto non dice piu' niente (4.0, F9.2).
  - `fun compact(conversation: Conversation, budgetTokens: Int, includeToolRound: Boolean = true, includeAttachments: Boolean = true, toolResultChars: Int = Int.MAX_VALUE, provider: ProviderId? = null, model: String? = null): List<Message>`
  - `fun replay(conversation: Conversation, language: String = "it"): List<Message>` — La storia lunga (4.0, F9.10e; scelta di Alessio del 27/11): il riassunto dei turni vecchi, se c'e', poi **ogni scambio com'e' partito** ([Exchange.messages]): la domanda col suo contesto, le chiamate e i risultati dei tool interi, la risposta intera.
  - `fun replayOf(exchange: Exchange, last: Boolean, language: String = "it", toolRound: List<Message> = emptyList()): List<Message>` — Uno scambio come torna nella storia lunga (4.0, F9.10e): i suoi [Exchange.messages], con le parti binarie degli allegati al posto loro solo se e' l'[last] (il piu' recente); se l'app l'ha ricostruito senza messaggi, la domanda e la risposta intere (e, per l'ultimo, il [toolRound] che l'app avesse rimesso in `Conversation.lastToolRound`).
  - `fun foldPoint(conversation: Conversation, budgetTokens: Int, language: String = "it", summaryTokens: Int = 700, keepShare: Double = 0.5, provider: ProviderId? = null, model: String? = null): Int` — Fin dove riassumere (4.0, F9.10e): quanti scambi, dal primo, devono finire nel riassunto perche' la storia stia in [budgetTokens]. Se ci sta gia', quelli che il riassunto copre adesso (niente da fare). Se no, si riassume dal piu' vecchio finche' il resto, col posto per il riassunto ([summaryTokens]), sta in [keepShare] del budget: cosi' il riassunto si riscrive di rado, e fra un riassunto e l'altro la storia cresce s…
  - `fun covered(conversation: Conversation): Int` — Quanti scambi copre il riassunto della conversazione: 0 se non c'e', o se gli scambi non sono piu' quelli (4.0, F9.10e).
  - `fun transcript(previous: String?, exchanges: List<Exchange>, language: String = "it"): String` — Il testo da riassumere (4.0, F9.10e): il riassunto di prima, se c'e', poi gli scambi [exchanges] in chiaro (la domanda, gli strumenti usati con l'inizio dei loro risultati, la risposta intera). E' l'ingresso della chiamata del riassunto.
  - `fun digest(previous: String?, exchanges: List<Exchange>, maxChars: Int = 2_400, language: String = "it"): String` — Il riassunto senza modello (4.0, F9.10e): quando la chiamata del riassunto non riesce, le domande e l'inizio delle risposte, in righe. Anche lui si scrive una volta e poi resta.
  - `fun shortened(conversation: Conversation, budgetTokens: Int, language: String = "it"): List<Message>` — La storia corta per una richiesta che non ci stava (4.0, F9.10e, l'accorciamento di [FailoverDecision.TrimAndRetry]): il riassunto, poi le coppie domanda/risposta piu' recenti che stanno in [budgetTokens], senza contesto, senza traffico tool e senza allegati. Almeno l'ultima.
  - `fun estimateTokens(messages: List<Message>, provider: ProviderId? = null, model: String? = null): Int` — I gettoni stimati di [messages]. F9.13: gli allegati pesano per quello che sono, per il servizio [provider] e il modello [model] ([AiFileTokens.part]: una foto, un PDF per le sue pagine), non piu' 4.000 caratteri l'uno.
  - `fun estimateTokens(text: String): Int`

## `engine-ai/ai/orchestrator/FailoverPolicy.kt`

- `class TimeBudget(private val startMillis: Long, private val totalMillis: Long = TOTAL_MILLIS, private val finalReserveMillis: Long = FINAL_RESERVE_MILLIS, private val clock: () -> Long)` — Quanto tempo resta a una domanda: [totalMillis] in tutto, poi si risponde con quello che si sa. I default sono quelli di una card che aspetta a schermo; un'app che lavora in un service ne passa di piu' larghi.
  - `val remainingMillis: Long get()`
  - `val elapsedMillis: Long get()`
  - `val forceFinal: Boolean get()` — Vero quando conviene chiudere: l'ultimo giro deve avere il tempo di scrivere.
  - `companion object`
    - `const val TOTAL_MILLIS: Long`
    - `const val FINAL_RESERVE_MILLIS: Long`
- `sealed interface FailoverDecision`
  - `data class Wait(val seconds: Int) : FailoverDecision`
  - `data class Switch(val to: ProviderId) : FailoverDecision`
  - `data object RetrySame : FailoverDecision`
  - `data class Fail(val kind: FailureKind, val retryAfterSec: Int?) : FailoverDecision`
  - `data object TrimAndRetry : FailoverDecision` — La richiesta non ci sta (2.8.0): stesso provider, con la storia compattata a meta' budget e i risultati dei tool piu' corti. Una volta sola; poi si cambia provider o si fallisce.
- `class FailoverPolicy(private val maxWaits: Int = 2, private val maxWaitSec: Int = 60)` — Cosa fare quando un provider fallisce, in una tabella: 429 -> il prossimo della lista, e se non c'e' nessuno si aspetta il `retry-after` (al massimo due volte, mai piu' del budget); 5xx e rete -> un secondo tentativo, poi il prossimo; chiave sbagliata -> ci si ferma e lo si dice, perche' un ripiego silenzioso nasconderebbe l'errore di configurazione.
  - `fun decide(error: Throwable, current: ProviderId, remaining: List<ProviderId>, waitsDone: Int, retriesDone: Int, budgetRemainingMillis: Long, pinned: Boolean = false, trimsDone: Int = 0): FailoverDecision`
  - `fun decideEmpty(finish: FinishReason, current: ProviderId, remaining: List<ProviderId>, emptyRetriesDone: Int, budgetRemainingMillis: Long, pinned: Boolean = false): FailoverDecision` — Una risposta finale vuota (2.8.0): un giro che chiude senza tool call e senza una parola. Prima finiva salvata come risposta riuscita — una bolla vuota — tranne sul giro forzato. Adesso non e' mai un successo: una riprova sullo stesso provider (quando la fine era `LENGTH` l'orchestratore la fa con piu' token o meno ragionamento;
  - `companion object`
    - `const val DEFAULT_WAIT_SEC`
    - `const val RETRY_MIN_BUDGET_MILLIS` — Sotto questo tempo rimasto una riprova non ha spazio per finire: si passa oltre.

## `engine-ai/ai/orchestrator/FailureKinds.kt`

- `object FailureKinds` — Da un errore del provider alla ragione che si dice all'utente (3.0.0), per cio' che non passa dal [FailoverPolicy]: la trascrizione di una domanda parlata. La domanda scritta ha la sua tabella ([FailoverPolicy.decide]);
  - `fun of(error: Throwable, other: FailureKind = FailureKind.UNKNOWN): FailureKind`

## `engine-ai/ai/tools/AiStatusPhrases.kt`

- `object AiStatusPhrases` — Le **frasi fisse** di cosa fa l'assistente, per le righe di stato che PampAI manda alle altre app (R4, scelta di Alessio del 27/11/2026): «Tante frasi fisse, con i riassunti del thinking generati dai modelli visibili almeno nelle prime parole, come nelle chat ChatGPT o Claude. E per i tool una piccola frase come "Leggo il meteo" con l'icona di Fluid Weather accanto».
  - `const val KindThinking` — La riga dice che l'assistente pensa ([thinking]).
  - `const val KindTool` — La riga dice che l'assistente usa uno strumento ([tool]).
  - `const val IconThinking` — Le chiavi delle icone di [AiStatusPhrase.icon]: l'app le disegna quando non ha l'icona dell'app.
  - `const val IconTool`
  - `const val StepPage` — Legge la pagina che l'app ha mandato.
  - `const val StepSummarize` — Riassume il testo.
  - `const val StepRewrite` — Riscrive il testo (gli stili di Writing Tools).
  - `const val StepWrite` — Scrive la risposta.
  - `const val StepSearchTools` — Cerca lo strumento giusto (`cerca_strumenti`, `altri_tool`, `apri_categoria`).
  - `const val StepDeep` — Passa al ragionamento piu' profondo (`modello_avanzato`).
  - `const val StepFile` — F9.13: legge il file arrivato da un'app (un documento cosi' com'e').
  - `const val StepFilePhoto` — F9.13: guarda la foto arrivata da un'app.
  - `const val StepFileText` — F9.13: legge il testo di un documento arrivato da un'app.
  - `const val StepQueued` — F9.13: aspetta che finisca la domanda di prima nella stessa chat.
  - `val ThinkingCount: Int` — Quante frasi del ragionamento ci sono (le stesse in ogni lingua).
  - `fun thinking(index: Int, language: String = FluidLanguage.current.tag): String` — La frase del ragionamento numero [index] (qualunque intero: si prende il resto).
  - `fun firstThinking(seed: Int): Int` — La prima frase per una domanda: [seed] e' qualcosa della domanda (il suo id), cosi' ogni domanda parte altrove.
  - `fun nextThinking(previous: Int): Int` — La frase dopo [previous]: mai la stessa, e il giro le tocca tutte prima di ripeterne una.
  - `fun thinkingIndexOf(line: String): Int?` — L'indice di [line] fra le frasi del ragionamento, in una lingua qualunque; null se non e' una di loro.
  - `fun tool(name: String, language: String = FluidLanguage.current.tag, hasApp: Boolean = false, appName: String? = null): AiStatusPhrase` — La frase fissa per lo strumento [name] (il nome del tool: `meteo_previsioni`, `evento_crea`, `getForecast`, il nome con il dominio davanti dei tool delle altre app, un passo `Step*`). Fuori catalogo: «Uso [appName]» («Uso Fluid Weather»), «Uso un'app» se c'e' l'app ([hasApp]) ma non il suo nome, «Uso uno strumento» senza app.
  - `fun fromLine(line: String, language: String = FluidLanguage.current.tag, hasApp: Boolean = false, seed: Int = 0, appName: String? = null): AiStatusPhrase` — La frase fissa per una riga scritta a mano dall'esecutore («Controllo il meteo», «Scrivo a Gemma Rossi»): la riga stessa se e' una frase di questo catalogo, altrimenti l'ambito e l'azione letti dalle sue parole, come per un nome di tool. **La riga non esce mai**: esce solo una frase fissa.
  - `fun isPhrase(line: String): Boolean` — Vero se [line] e' una frase di questo catalogo (in una lingua qualunque); «Uso <app>» no, perche' porta un nome.
  - `fun toolLines(language: String = FluidLanguage.current.tag): List<String>` — Tutte le frasi degli strumenti nella lingua [language], senza doppioni: per le prove e per chi le vuole mostrare.
  - `const val ThoughtMaxChars` — Il tetto di [thoughtPreview]: l'inizio, per la riga chiusa (che lo tronca ancora alla sua larghezza).
  - `const val ThoughtTextMaxChars` — Il tetto di [thought]: qualche paragrafo, quanto si legge nella sequenza aperta. «A occhio» (27/11/2026): un riassunto di Gemini o di OpenAI e' di solito un titolo e un paragrafo di 300–600 caratteri.
  - `fun thought(summary: String, maxChars: Int = ThoughtTextMaxChars): AiStatusThought?` — Il riassunto del ragionamento [summary] come lo mostra la sequenza aperta: [AiStatusThought.title] il titolo in grassetto con cui comincia (Gemini e OpenAI ne mettono uno: «**Analizzo il peso del voto**»), [AiStatusThought.text] il resto a paragrafi (separati da una riga vuota), ognuno su una riga, senza i segni del markdown, al piu' [maxChars] caratteri tagliati fra due parole («…» in fondo).
  - `fun thoughtSteps(text: String, maxChars: Int = ThoughtTextMaxChars): List<AiStatusThought>` — R39 · P-94 · Il ragionamento [text] **diviso in passi**, nell'ordine: un passo per ogni titolo in grassetto con cui comincia un blocco («**Controllo i voti**», il titolo prende il paragrafo che lo segue) e uno per ogni altro paragrafo (separati da una riga vuota).
  - `fun thoughtPreview(summary: String, maxChars: Int = ThoughtMaxChars): String?` — Le prime parole del riassunto del ragionamento [summary], su una riga: il titolo in grassetto se il modello ne mette uno (Gemini e i riassunti di OpenAI cominciano con «**Titolo**»), altrimenti l'inizio del testo; senza i segni del markdown, senza a capo, al piu' [maxChars] caratteri tagliati fra due parole («…» in fondo). Null se non resta niente.
  - `fun finished(line: String, language: String = FluidLanguage.current.tag): String` — R38 P-68. La frase di un passo già concluso, anche se la cronologia è stata scritta nell'altra lingua. Si coniugano solo frasi del catalogo, mai un riassunto dell'utente.
- `data class AiStatusPhrase(val line: String, val icon: String, val kind: String, val known: Boolean = true)` — Una riga di stato fissa: [line], le parole; [icon], la chiave dell'icona da disegnare quando non c'e' quella dell'app (`weather`, `grades`, `calendar`, `mail`…, `tool` per uno strumento fuori catalogo, `thinking`); [kind], [AiStatusPhrases.KindThinking] o [AiStatusPhrases.KindTool]; [known], falso per la frase generica («Uso …»).
- `data class AiStatusThought(val title: String?, val text: String?)` — Il riassunto del ragionamento a pezzi ([AiStatusPhrases.thought]): il titolo, se c'e', e i paragrafi.
- `data class AiStatusStep(val kind: String, val line: String, val app: String? = null, val icon: String? = null, val title: String? = null, val text: String? = null)` — Un passo del lavoro dell'assistente, nella **sequenza** che le app mostrano quando si apre il ragionamento (R4, scelta di Alessio del 27/11/2026, sul modello di ChatGPT web): i riassunti del ragionamento come paragrafi, i passi brevi come righe, gli strumenti come righe con l'icona.
  - `val thinking: Boolean get()` — Un ragionamento (non uno strumento).
  - `val hasThought: Boolean get()` — Vero se c'e' un riassunto del ragionamento da mostrare.
  - `companion object`
    - `const val MaxSteps` — Quanti passi tiene una sequenza: oltre, i piu' vecchi lasciano il posto. Una domanda dura al piu' 120 s.
    - `fun continues(last: AiStatusStep, next: AiStatusStep): Boolean` — Vero se [next] continua [last] invece di aggiungersi: lo stesso ragionamento (la stessa frase) senza un riassunto nuovo, o col riassunto di prima che cresce (comincia come il precedente, con lo stesso titolo).
    - `fun append(steps: List<AiStatusStep>, next: AiStatusStep): List<AiStatusStep>` — [steps] con [next] in coda: un ragionamento che continua prende il posto dell'ultimo passo (tenendo il riassunto se il nuovo non ne ha), e oltre [MaxSteps] i piu' vecchi lasciano il posto.

## `engine-ai/ai/tools/AiToolWrapper.kt`

- `interface AiToolWrapper` — F8.123c (P-02 di PampAI, M-15 di Pampa Mail) · Uno strumento che ne avvolge un altro (un tracciamento, una misura, una guardia) dice quale: [wrapped]. Serve alle domande non fidate di Aria (il segno `FluidUntrusted`): l'orchestratore fa girare solo lo strumento **ammesso** dal catalogo filtrato, per identita', e scende negli involucri che lo dicono per trovarlo.
  - `val wrapped: AiTool<*>` — Lo strumento avvolto, quello che fa davvero il lavoro (o un altro involucro).
- `abstract class DelegatingAiTool<C>(final override val wrapped: AiTool<C>) : AiTool<C> by wrapped, AiToolWrapper` — Base per gli involucri che intercettano `run(args, ctx)`. L'orchestratore può chiamare l'overload con [ToolExecution] e passare comunque dal metodo ridefinito nell'involucro.

## `engine-ai/ai/tools/ToolArgumentValidator.kt`

- `object ToolArgumentValidator` — Validates the structural JSON Schema subset used by tools. Unknown annotations are ignored; numeric/boolean strings accepted by Args remain accepted. Never substitutes missing arguments.
  - `fun error(args: JsonObject, schema: JsonObject): String?`

## `engine-ai/ai/tools/ToolCard.kt`

- `data class ToolCard(val domain: String, val view: String, val version: Int, val fields: JsonObject, val open: String? = null)` — Una scheda proposta dallo strumento. La vista sceglie come leggere [fields], secondo [version]. [open] è l'indirizzo canonico F8.12 della pagina, se ammesso per questa vista: `fluidtransit://stop/<hash>` per le partenze del bus; R36 (FW-05) + R38 (FW-16) `fluidweather://open/<id>[?placeId=<n>|gps]` per le viste meteo; R36 (MG-09) `mycloudgallery://media/<id>` per la foto di MyCloud Gallery.
  - `fun validate(): Boolean` — Controlla forma, limiti e destinazione prima di mostrare la scheda.
  - `fun validated(): ToolCard?` — Restituisce la scheda valida da mostrare, con l'eventuale copertina fuori regola omessa.
  - `companion object`
    - `const val WEATHER_PLACE_GPS: String` — R38 · FW-16 (3) · Il valore riservato di `placeId` per la posizione attuale (`fluidweather://open/<id>?placeId=gps`).
    - `val supportedCapabilities: ToolCardCapabilities by lazy` — R38 · FW-16 (1) · Le viste (`<domain>/<view>`) e le destinazioni `open` ammesse da questa versione di [ToolCard], ricavate direttamente da `cardFields` e dalle regole di apertura.
- `data class ToolCardCapabilities(val views: Set<String>, val openTargets: Map<String, String> = emptyMap())` — R38 · FW-16 (1) · Elenco delle viste [ToolCard] e delle destinazioni `open` ammesse da un'istanza del ponte (`card_views`).
  - `fun supportsView(domain: String, view: String): Boolean` — Vero se la vista `<domain>/<view>` e' supportata.
  - `fun supportsOpen(domain: String, view: String, targetPrefix: String? = null): Boolean` — Vero se la vista `<domain>/<view>` ammette `open` (e, se indicato, con prefisso [targetPrefix]).

## `engine-ai/ai/tools/ToolResults.kt`

- `enum class ToolOutcome` — Evidence about execution, independent of the human/model-facing text. Null means legacy.
- `data class ToolEntityRef(val source: String, val type: String, val id: String, val uri: String? = null)`
- `data class ToolOperationRef(val id: String, val source: String? = null)`
- `data class ToolSourceRef(val id: String, val uri: String? = null, val account: String? = null)`
- `data class ToolCoverage(val complete: Boolean? = null, val from: String? = null, val to: String? = null)` — Null fields mean unknown, never complete or current by assumption. Times are epoch milliseconds.
- `data class ToolFreshness(val observedAtMillis: Long? = null, val syncedAtMillis: Long? = null, val stale: Boolean? = null)`
- `data class ToolPagination(val nextCursor: String? = null, val hasMore: Boolean? = null, val total: Long? = null)`
- `data class ToolError(val code: String, val message: String, val retryable: Boolean = false)`
- `data class ToolResultDetails(val outcome: ToolOutcome, val data: JsonObject? = null, val entities: List<ToolEntityRef> = emptyList(), val operation: ToolOperationRef? = null, val sources: List<ToolSourceRef> = emptyList(), val coverage: ToolCoverage? = null, val freshness: ToolFreshness? = null, val pagination: ToolPagination? = null, val error: ToolError? = null, val card: ToolCard? = null)`
- `data class ToolExecution(val operationId: String)` — Caller persists this identity before dispatch and reuses it on reconciliation/retry. Identity alone provides no deduplication or durable execution guarantee.
- `fun ToolOutput.modelText(maxChars: Int, write: Boolean = true): String` — Il risultato di uno strumento come lo legge il modello, entro [maxChars] (4.0, F9.10b; scelta di Alessio del 27/11).
- `object ToolResultLines` — Le righe d'esito di [modelText] (4.0, F9.10b), in italiano: una sola prima del testo, una sola in coda.
  - `fun write(status: ToolOutcome): String`
  - `fun error(write: Boolean, retryable: Boolean): String`
  - `fun partial(evidence: ToolResultDetails?): String?` — La riga in coda di un risultato riuscito ma parziale o forse vecchio; null se l'esito non dice niente del genere. Con il cursore della pagina dopo (4.0, F9.10g) dice anche come averla.

## `engine-ai/ai/tools/ToolSearch.kt`

- `data class ToolHit<C>(val tool: AiTool<C>, val score: Double, val matched: Set<String>, val own: Set<String> = emptySet())` — Uno strumento trovato dalla ricerca (4.0, F9.2): il tool, il suo punteggio e le parole della richiesta che l'hanno trovato. [own] (4.0, F9.10f) sono quelle che l'hanno trovato nei suoi campi (nome, descrizione, parametri), non solo nella riga e nelle parole del suo gruppo: vuoto vuol dire che la richiesta nomina l'app, non questo strumento.
- `class ToolSearch<C>(private val tools: List<AiTool<C>>, extraTerms: Map<AiToolGroup, List<String>> = emptyMap())` — La ricerca dei tool (4.0, F9.2): trova fra **tutti** gli strumenti del catalogo quelli che servono a una richiesta scritta in poche parole, senza chiamare nessun modello. E' quello che sta dietro al tool built-in `cerca_strumenti` ([ToolRegistry.SEARCH_TOOLS]) e al precaricamento della prima domanda ([dev.antigravity.fluidengine.ai.orchestrator.AiOrchestratorConfig.searchPreload]).
  - `fun find(query: String, limit: Int = DEFAULT_LIMIT, exclude: Set<String> = emptySet(), minRelative: Double = MIN_RELATIVE): List<ToolHit<C>>` — I tool che rispondono a [query], dal piu' adatto, al massimo [limit], esclusi quelli di [exclude] (di solito quelli che il modello ha gia'). Un tool entra solo se una parola della richiesta lo trova nei suoi campi (nome, descrizione, parametri, riga e parole del gruppo): la sola categoria non basta, se no "il radar" porterebbe dentro tutti gli strumenti dell'app del meteo.
  - `companion object`
    - `const val DEFAULT_LIMIT`
    - `const val MIN_RELATIVE` — La parte del punteggio del primo sotto cui un risultato non entra. A occhio, 26/11/2026, provato sul banco.
    - `const val STEM` — Le lettere che due parole devono avere in comune all'inizio per incontrarsi (la radice corta).
    - `fun terms(text: String): List<String>` — Le parole di un testo per la ricerca: minuscole, senza accenti e apostrofi, senza parole vuote, con una grafia sola.
    - `fun matches(a: String, b: String): Boolean` — Due parole si incontrano se sono uguali o se hanno in comune le prime [STEM] lettere.

## `engine-ai/ai/tools/Tools.kt`

- `interface AiToolCategory` — Una categoria del catalogo a piu' livelli (1.26.0): un'app, un'area di cose che l'assistente sa fare. Lo stadio 1 sceglie la categoria (o nessuna) e le sue sottocategorie; il modello della chat ne apre altre da se' con i tool built-in [ToolRegistry.OPEN_CATEGORY] e [ToolRegistry.OPEN_GROUP]. Un'app con un dominio solo non ne dichiara e il catalogo resta piatto, come prima.
  - `val id: String`
  - `val label: String`
  - `val hint: String`
- `interface AiToolGroup` — Un gruppo del catalogo a due stadi: lo stadio 1 sceglie i gruppi, lo stadio 2 riceve i tool di quei gruppi. L'app li definisce (di solito con un enum), l'engine non sa cosa contengano.
  - `val id: String`
  - `val statusKey: String`
  - `val hint: String`
  - `val category: AiToolCategory? get()`
  - `val parent: AiToolGroup? get()`
  - `val loadsWithCategory: Boolean get()`
  - `val toolTimeoutMillis: Long? get()` — Quanto puo' lavorare un tool di questo gruppo, **senza** contare l'attesa di una conferma (3.0.0); null = il tetto dell'orchestratore ([AiOrchestratorConfig.toolTimeoutMillis]). Chi legge da una rete dichiara qui i suoi venti secondi; chi scrive dichiara quanto ci mette a scrivere, e se aspetta l'utente lo dice con [awaitsConfirmation] senza sommare niente a mano.
  - `val awaitsConfirmation: Boolean get()` — Vero se un tool di questo gruppo puo' fermarsi dentro `run` ad aspettare il si' dell'utente (un [AiConfirmationGate]; 3.0.0). All'attesa del tool l'orchestratore aggiunge la finestra del cancello, una per ogni conferma che puo' esserci in coda nello stesso giro.
- `val AiToolGroup.resolvedCategory: AiToolCategory?` — La categoria di un gruppo, risalendo i padri: null se il catalogo e' piatto.
- `data class ToolOutput(val text: String, val parts: List<ContentPart> = emptyList(), val escalate: Boolean = false, val result: ToolResultDetails? = null)` — Cio' che un tool restituisce: testo compatto per il modello e, se l'ha trovato, un allegato (immagini, un documento) che l'orchestratore passa al modello come parte di un messaggio se il modello lo regge, o fa tradurre in testo dall'app se non lo regge.
  - `companion object`
    - `fun error(message: String): ToolOutput`
- `data class ConfirmationText(val title: String, val detail: String? = null)` — Le parole con cui chiedere conferma di un'azione: il titolo del tasto e il dettaglio sotto.
- `interface AiTool<C>` — Un tool: un nome, un gruppo, una descrizione e uno schema per il modello, e un [run] che riceve gli argomenti e il contesto dell'app ([C], quello che i tool possono toccare: dati, ora, azioni).
  - `val name: String`
  - `val group: AiToolGroup`
  - `val description: String`
  - `val parameters: JsonObject`
  - `suspend fun run(args: JsonObject, ctx: C): ToolOutput` — Esegue lo strumento e restituisce testo compatto per il modello.
  - `suspend fun run(args: JsonObject, ctx: C, execution: ToolExecution): ToolOutput` — Punto di ingresso dell'orchestratore, con l'identità di esecuzione. Il default chiama `run(args, ctx)` sullo stesso oggetto. La delega Kotlin `by inner` inoltra invece la chiamata completa a `inner`. Un wrapper che deve usare [execution] ridefinisce questo overload e inoltra l'identità ricevuta quando chiama lo strumento avvolto.
  - `val spec: ToolSpec get()`
  - `val needsConfirmation: Boolean get()` — Vero se scrive o costa: chi lo chiama da fuori chiede conferma all'utente prima di [run].
  - `val longRunning: Boolean get()` — Vero se puo' durare piu' di una chiamata (un'installazione, una conversione di file).
  - `val isAction: Boolean get()` — Vero se agisce nell'app invece di leggere: sparisce quando l'utente spegne le azioni.
  - `suspend fun describe(args: JsonObject, ctx: C): ConfirmationText?` — Le parole per la conferma con questi argomenti; null = chi chiama ne inventa di generiche.
  - `val timeoutMillis: Long? get()` — Quanto puo' lavorare questo tool, **senza** l'attesa di una conferma (3.0.0). Di serie e' quello del gruppo ([AiToolGroup.toolTimeoutMillis]); null = il tetto dell'orchestratore.
  - `val awaitsConfirmation: Boolean get()` — Vero se [run] puo' fermarsi ad aspettare il si' dell'utente (3.0.0): di serie [needsConfirmation] oppure il gruppo lo dichiara. Un tool di un gruppo che ne ospita di due tipi (leggere e scrivere) dice di si' anche quando non aspetta: il tetto e' piu' largo, e un tool che finisce prima non lo usa. Un tool che chiede in un gruppo che non lo dichiara scrive `override val awaitsConfirmation = true`.
- `class ToolRegistry<C>(tools: List<AiTool<C>>, val groups: List<AiToolGroup>, val actionGroup: AiToolGroup? = null, val deferred: Set<AiToolGroup> = emptySet(), val searchTerms: Map<AiToolGroup, List<String>> = emptyMap(), refusedTools: Map<String, String>)` — Il catalogo: tutti i tool, quelli di un insieme di gruppi, e i tool built-in con cui il modello chiede quello che lo stadio 1 non gli ha dato. [groups] e' l'elenco completo dei gruppi dell'app, nell'ordine in cui il router li legge; [actionGroup] e' quello che sparisce quando le azioni nell'app sono spente.
  - `val tools: List<AiTool<C>>`
  - `val homeGroups: List<AiToolGroup>` — I gruppi di casa (4.0, F9.2): tutti meno i [deferred]. Sono quelli da dare al router (`AiRouter(groups = registry.homeGroups, categories = registry.categories, ...)`).
  - `val categories: List<AiToolCategory>` — Le categorie, nell'ordine in cui compaiono nei gruppi; vuoto se il catalogo e' piatto. Dalla 4.0 solo quelle dei gruppi di casa: una categoria con tutti i gruppi differiti (un'altra app, un connettore) sta in [deferredCategories].
  - `val deferredCategories: List<AiToolCategory>` — Le categorie raggiungibili solo con la ricerca (4.0, F9.2): le altre app, i connettori.
  - `val hierarchical: Boolean get()`
  - `val searchable: Boolean` — Vero se c'e' qualcosa da cercare: almeno un gruppo differito con dei tool (4.0, F9.2).
  - `val search: ToolSearch<C> by lazy` — La ricerca su tutti i tool del catalogo (4.0, F9.2): si costruisce alla prima domanda che la usa.
  - `fun specsFor(groups: Set<AiToolGroup>): List<ToolSpec>`
  - `fun allSpecs(): List<ToolSpec>`
  - `fun find(name: String): AiTool<C>?`
  - `fun group(id: String?): AiToolGroup?`
  - `fun category(id: String?): AiToolCategory?`
  - `fun groupsOf(category: AiToolCategory): List<AiToolGroup>` — I gruppi di una categoria, a qualunque livello.
  - `fun topGroupsOf(category: AiToolCategory): List<AiToolGroup>` — Le sottocategorie di primo livello di una categoria.
  - `fun childrenOf(group: AiToolGroup): List<AiToolGroup>`
  - `fun initialGroupsOf(category: AiToolCategory): List<AiToolGroup>` — Cosa si apre aprendo una categoria senza dire quale sottocategoria: i gruppi marcati [AiToolGroup.loadsWithCategory], o tutti quelli di primo livello se l'app non ne ha marcati.
  - `fun toolCount(groups: Set<AiToolGroup>): Int` — Quanti tool stanno in un insieme di gruppi: per il tetto dell'orchestratore.
  - `fun visibleGroups(actionsEnabled: Boolean): List<AiToolGroup>` — I gruppi che il modello puo' vedere senza cercarli: tutti quelli di casa, meno quello delle azioni se sono spente. Dalla 4.0 i [deferred] non ci sono.
  - `val moreTools: ToolSpec`
  - `val searchTool: ToolSpec` — Il tool con cui il modello cerca gli strumenti che non ha (4.0, F9.2): le altre app, i connettori, e i gruppi di casa non ancora aperti. Al giro dopo arrivano i tool trovati, uno per uno. La descrizione nomina le app e i connettori raggiungibili (solo il nome: una riga per tutti), perche' il modello sappia che esistono; le loro righe e i loro schemi non costano niente finche' non servono.
  - `val openCategoryTool: ToolSpec` — Il tool con cui il modello apre una categoria (un'app, un'area) che non ha ancora: al giro dopo arrivano i suoi strumenti di partenza e la lista delle sue sottocategorie. La descrizione elenca le categorie con la loro riga: e' quello che il modello legge per capire dove sta cio' che gli serve, e costa una riga per categoria a ogni giro.
  - `fun openGroupTool(loadedCategories: Set<AiToolCategory>, loaded: Set<AiToolGroup>, actionsEnabled: Boolean): ToolSpec?` — Il tool con cui il modello apre una sottocategoria delle categorie gia' aperte: solo quelle non ancora aperte, con la loro riga. Null se non c'e' niente da aprire.
  - `val deepTool: ToolSpec` — Il tool con cui il modello dice "questa e' difficile": l'orchestratore lo mostra solo finche' si sta lavorando col modello della chat e solo se il provider ne ha davvero uno piu' capace, e dal giro dopo il lavoro continua li', con la stessa storia.
  - `companion object`
    - `const val MORE_TOOLS`
    - `const val DEEP_MODEL`
    - `const val OPEN_CATEGORY`
    - `const val OPEN_GROUP`
    - `const val SEARCH_TOOLS` — Il tool built-in della ricerca dei tool (4.0, F9.2): [searchTool].
    - `val BUILT_IN: Set<String>` — I nomi che l'orchestratore gestisce da se', senza cercarli fra i tool dell'app.
- `object Schema` — Gli schemi JSON dei parametri. La descrizione di uno strumento e dei suoi parametri e' quello che il modello legge per scegliere e per riempire gli argomenti (4.0, F9.10g): dice cosa fa, **quando** usarlo, il formato e l'unita' dei valori, e i parametri senza cui lo strumento non lavora vanno in `required`. Con la cache dei prompt uno schema che non cambia costa poco;
  - `fun obj(properties: Map<String, JsonObject>, required: List<String> = emptyList()): JsonObject`
  - `fun str(description: String, enum: List<String>? = null): JsonObject`
  - `fun int(description: String, minimum: Int? = null, maximum: Int? = null): JsonObject`
  - `fun bool(description: String): JsonObject`
  - `fun strArray(description: String, enum: List<String>? = null): JsonObject`
- `object Args` — Lettura tollerante degli argomenti: il modello scrive numeri come stringhe e viceversa.
  - `fun JsonObject.str(key: String): String?`
  - `fun JsonObject.int(key: String): Int?`
  - `fun JsonObject.double(key: String): Double?`
  - `fun JsonObject.bool(key: String): Boolean?`
  - `fun JsonObject.list(key: String): List<String>`
- `object ToolText` — Il testo che torna al modello: righe brevi, un budget di caratteri (~600 token) oltre il quale si tronca dicendo quante righe mancano. I tool tagliano prima le loro liste; questo e' l'ultimo argine, e serve soprattutto su Groq.
  - `const val MAX_CHARS`
  - `const val MORE_HINT` — Cosa fare quando un risultato e' tagliato (4.0, F9.10g): restringere la richiesta o chiedere la parte dopo. Va nel segno del taglio dei testi per il modello ([forModel]); un tool che dichiara il cursore della pagina dopo (`ToolPagination.nextCursor`) lo trova anche nella riga in coda del risultato.
  - `fun limit(text: String, maxChars: Int = MAX_CHARS, more: String? = null): String` — Il testo entro [maxChars], tagliato a righe intere, col segno di quante ne mancano. [more] (4.0, F9.10g) si aggiunge al segno dopo i due punti, per dire come avere il resto; null = il segno di sempre.
  - `fun forModel(text: String, maxChars: Int): String` — Il testo di uno strumento come lo legge il modello (4.0, F9.10g): entro [maxChars], e se e' tagliato il segno dice quante righe mancano **e come averle** ([MORE_HINT]). Riconosce il segno che un tool (`ToolText.output`) o l'orchestratore hanno gia' messo: non lo ripete, ne tiene il conto e gli aggiunge la strada per il resto.
  - `fun omitted(missing: Int): String` — Cosa manca, al singolare e al plurale (3.0.0): prima "altre 1 righe omesse".
  - `class Builder(private val maxChars: Int = MAX_CHARS)`
    - `fun line(text: String)`
    - `fun line(key: String, value: Any?)`
    - `fun blank()`
    - `fun build(): String`
  - `inline fun build(maxChars: Int = MAX_CHARS, block: Builder.() -> Unit): String`
  - `inline fun output(maxChars: Int = MAX_CHARS, block: Builder.() -> Unit): ToolOutput` — La scorciatoia per il caso comune: un tool che risponde con solo testo. [maxChars] serve al tool che raccoglie davvero tanto (tutti i voti dell'anno, tutte le materie insieme) e che troncato a duemila caratteri farebbe rispondere il modello su meta' dei dati — ma deve restare sotto al tetto dell'orchestratore (`AiOrchestratorConfig.toolTextChars`), che ha l'ultima parola.

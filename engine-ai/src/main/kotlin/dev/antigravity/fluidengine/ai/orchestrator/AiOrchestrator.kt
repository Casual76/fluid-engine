package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.ThinkingLevel
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.BadReason
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.net.UnconfirmedSseEnd
import dev.antigravity.fluidengine.ai.net.string
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCapabilities
import dev.antigravity.fluidengine.ai.provider.ModelRouting
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.ReasoningLevel
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.provider.ToolCallAssembler
import dev.antigravity.fluidengine.ai.provider.ToolChoice
import dev.antigravity.fluidengine.ai.provider.ToolSpec
import dev.antigravity.fluidengine.ai.provider.Usage
import dev.antigravity.fluidengine.ai.provider.displayName
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolCategory
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.AiToolWrapper
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolArgumentValidator
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.modelText
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.antigravity.fluidengine.ai.tools.ToolText
import dev.antigravity.fluidengine.ai.tools.ToolSearch
import dev.antigravity.fluidengine.foundation.FluidUntrusted
import java.util.UUID
import kotlin.math.ceil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Cio' che una domanda produce, oltre allo stato: la risposta e la sua traccia. */
data class AskResult(
  val answer: String,
  val chips: List<AnswerChip>,
  val provider: ProviderId,
  /** La somma di **tutti** i giri della domanda (e del riassunto della storia): quello che la domanda e' costata. */
  val usage: Usage?,
  val toolsUsed: List<String>,
  val log: AiRequestLog,
  val tierReached: ModelTier,
  /**
   * F9.13 · L'uso dell'**ultima chiamata** della risposta, quella che ha scritto la risposta: i gettoni letti
   * ([Usage.promptTokens]) piu' quelli scritti. E' quanto contesto c'era davvero, file compreso: il numero che il
   * contatore del contesto mostra dopo la risposta. Null se il servizio non l'ha detto. [usage] resta la somma.
   */
  val lastCallUsage: Usage? = null,
  /** F9.13 · Il modello vero dell'ultima chiamata: dietro un router (`openrouter/free`) quello che ha risposto. */
  val lastCallModel: String? = null,
  /** F9.13 · La finestra di [lastCallModel] dal catalogo; null se il catalogo non la dice. */
  val lastCallContextWindow: Int? = null,
  /**
   * R38 · P-46 · I suggerimenti di seguito (`[[segue:…]]`), contati a parte dai [chips] d'azione: chip con id
   * [ChipParser.FOLLOW_UP_ID] e il suggerimento come valore. Vuota se l'app non li ha chiesti ([AskInput.followUps], di serie 0).
   * Li disegna l'app (PampAI: nello slot `below` di `FluidAssistantBubble`).
   */
  val followUps: List<AnswerChip> = emptyList(),
  /**
   * R39 · P-94 · La sequenza intera del ragionamento della domanda, nell'ordine: i pensieri del modello divisi in passi
   * (per titolo in grassetto, per paragrafo, per giro fra uno strumento e l'altro) e uno strumento per passo, con l'app di
   * [AskInput.toolApp]. Va in `AssistantState.Done.reasoning`, e PampAI la salva nel `Run` e la mostra in
   * `FluidAssistantReasoning`. Con un servizio che non manda pensieri ci sono solo gli strumenti. **Non e' la risposta**:
   * non entra in [answer], nello scambio salvato, nel riassunto della storia, nella memoria ne' in [log]; il `toString` dei
   * passi non porta i pensieri (SEC-35).
   */
  val reasoning: List<AiStatusStep> = emptyList(),
) {
  /** F9.13 · Letti piu' scritti dell'ultima chiamata; null se il servizio non li ha detti. */
  val lastCallTokens: Int? get() = lastCallUsage?.let { it.promptTokens + it.completionTokens }

  /** La firma di R38, senza [reasoning] (R39, P-94): resta per chi e' compilato su R38. */
  @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
  constructor(
    answer: String,
    chips: List<AnswerChip>,
    provider: ProviderId,
    usage: Usage?,
    toolsUsed: List<String>,
    log: AiRequestLog,
    tierReached: ModelTier,
    lastCallUsage: Usage? = null,
    lastCallModel: String? = null,
    lastCallContextWindow: Int? = null,
    followUps: List<AnswerChip> = emptyList(),
  ) : this(answer, chips, provider, usage, toolsUsed, log, tierReached, lastCallUsage, lastCallModel, lastCallContextWindow, followUps, emptyList())

  /** La `copy` di R38, senza [reasoning] (R39, P-94): la sequenza di questo risultato resta com'era. */
  @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
  fun copy(
    answer: String = this.answer,
    chips: List<AnswerChip> = this.chips,
    provider: ProviderId = this.provider,
    usage: Usage? = this.usage,
    toolsUsed: List<String> = this.toolsUsed,
    log: AiRequestLog = this.log,
    tierReached: ModelTier = this.tierReached,
    lastCallUsage: Usage? = this.lastCallUsage,
    lastCallModel: String? = this.lastCallModel,
    lastCallContextWindow: Int? = this.lastCallContextWindow,
    followUps: List<AnswerChip> = this.followUps,
  ): AskResult = AskResult(
    answer, chips, provider, usage, toolsUsed, log, tierReached, lastCallUsage, lastCallModel, lastCallContextWindow, followUps, reasoning,
  )

  /** La firma di R37, senza [followUps] (R38, P-46): resta per chi e' compilato su R37. */
  @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
  constructor(
    answer: String,
    chips: List<AnswerChip>,
    provider: ProviderId,
    usage: Usage?,
    toolsUsed: List<String>,
    log: AiRequestLog,
    tierReached: ModelTier,
    lastCallUsage: Usage? = null,
    lastCallModel: String? = null,
    lastCallContextWindow: Int? = null,
  ) : this(answer, chips, provider, usage, toolsUsed, log, tierReached, lastCallUsage, lastCallModel, lastCallContextWindow, emptyList(), emptyList())

  /** La `copy` di R37, senza [followUps] (R38, P-46): i suggerimenti di questo risultato restano com'erano. */
  @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
  fun copy(
    answer: String = this.answer,
    chips: List<AnswerChip> = this.chips,
    provider: ProviderId = this.provider,
    usage: Usage? = this.usage,
    toolsUsed: List<String> = this.toolsUsed,
    log: AiRequestLog = this.log,
    tierReached: ModelTier = this.tierReached,
    lastCallUsage: Usage? = this.lastCallUsage,
    lastCallModel: String? = this.lastCallModel,
    lastCallContextWindow: Int? = this.lastCallContextWindow,
  ): AskResult = AskResult(
    answer, chips, provider, usage, toolsUsed, log, tierReached, lastCallUsage, lastCallModel, lastCallContextWindow, followUps, reasoning,
  )
}

/**
 * Cio' che serve all'orchestratore per una domanda, preparato dall'app: il contesto dei tool
 * ([C]), il prompt, la conversazione, e i ganci con cui l'app orienta il giro senza che l'engine
 * conosca il suo dominio.
 */
class AskInput<C>(
  val question: String,
  val mode: AskMode,
  val language: String,
  val settings: AiSettings,
  val providers: List<ReadyProvider>,
  val toolContext: C,
  val systemPrompt: String,
  val conversation: Conversation,
  val actionsEnabled: Boolean,
  /** La frase dell'ultimo giro, dalla 4.0 (F9.10c) un messaggio in coda e non piu' di sistema ([AiPrompts.forceFinal]). */
  val forceFinalPrompt: String = AiPrompts.forceFinal(language),
  /** I gruppi decisi da un pre-router locale: se non e' null, lo stadio 1 non parte. */
  val preselectedGroups: Set<AiToolGroup>? = null,
  /** I gruppi che il pre-router locale ritiene probabili, da suggerire allo stadio 1. */
  val routerHint: Set<AiToolGroup> = emptySet(),
  /** L'app sa gia' che servira' il livello profondo (un allegato citato, una domanda lunga). */
  val deepRequested: Boolean = false,
  /** Quali chip `[[id]]` l'app riconosce: gli altri spariscono dal testo e basta. */
  val chipFilter: (AnswerChip) -> Boolean = { true },
  /**
   * Quando un tool porta un allegato che il modello non regge, l'app puo' tradurlo in testo
   * (estrarre un PDF, descrivere un'immagine); null se non sa farlo.
   */
  val attachmentFallback: suspend (ContentPart) -> String? = { null },
  /**
   * Le parti che l'utente ha messo nella domanda (1.26.0): uno screenshot, una foto, un PDF. Vanno
   * al modello nel suo messaggio se lo regge; se le regge solo il livello profondo si parte da li';
   * se non le regge nessuno passano da [attachmentFallback], come gli allegati dei tool.
   */
  val attachments: List<ContentPart> = emptyList(),
  /**
   * Restare sul servizio scelto (1.29.0): nessun cambio di provider, mai, anche se in [providers]
   * ce ne sono altri. Un 429 aspetta il `retry-after` (al massimo due volte, entro il budget) e
   * poi la domanda fallisce con [FailureKind.RATE_LIMITED]; un 5xx o la rete riprovano una volta
   * e poi falliscono. Lo stadio 1 che fallisce non fa fallire la domanda: si prosegue col ripiego
   * del router ([routerHint] e i gruppi di prima). E' il contrario della riserva: chi ha scelto
   * Gemini vuole Gemini, non "chi risponde per primo" — e senza questo un 429 sul profondo di
   * Gemini portava ogni domanda complessa sul profondo di OpenRouter, qualunque cosa avesse
   * scelto l'utente.
   */
  val pinProvider: Boolean = false,
  /**
   * Un provider ha detto che un modello non c'e' piu' (2.8.0): ritirato, rinominato, senza endpoint
   * per questa chiave. Riceve il provider e il modello, per qualunque livello (anche il router), e
   * arriva prima della decisione di failover. L'app ci riallinea le scelte salvate — di solito con
   * `AiKeyVerifier.markUnavailable` — cosi' la domanda dopo non ci ribatte contro. Non sospende:
   * un lavoro lungo l'app lo lancia nel suo scope.
   */
  val onModelUnavailable: (ProviderId, String) -> Unit = { _, _ -> },
  /**
   * L'identita' dell'operazione di ogni chiamata di tool (3.0.6): l'orchestratore la chiede **una
   * volta per chiamata**, prima di eseguirla, e la passa al tool con `run(args, ctx, execution)`.
   * Resta la stessa per tutta l'esecuzione, attesa della conferma compresa; due chiamate diverse
   * ne hanno due diverse. Un tool remoto (`engine-ai-bridge`) la manda all'ospite come `requestId`,
   * e senza un'identita' una scrittura remota non parte.
   *
   * Di serie e' un UUID nuovo per chiamata, solo in memoria: basta a far partire le scritture ma
   * non fa riconoscere una ripetizione. L'app che vuole riconoscerla (un registro delle operazioni,
   * come in PampAI) la scrive **prima** di restituirla e restituisce quella gia' scritta quando la
   * stessa operazione si ripete (una rigenerazione, un nuovo tentativo dopo un errore di rete). Gli
   * id delle tool call del provider non bastano: alcuni ripartono da `call_0` a ogni giro.
   *
   * Si chiama in parallelo per i tool dello stesso giro, ed entro il tempo del tool. Se lancia, il
   * tool **non** parte e il modello riceve un errore. I tool locali che implementano solo
   * `run(args, ctx)` non vedono differenze: l'overload a tre argomenti di serie la ignora.
   */
  val prepareToolExecution: suspend (ToolCall) -> ToolExecution = { ToolExecution(UUID.randomUUID().toString()) },
  /** Full untruncated result for persistence/cards, before model-facing text limits. */
  val onToolOutput: suspend (ToolCall, ToolExecution?, ToolOutput) -> Unit = { _, _, _ -> },
  /** App-owned immutable policy for every dynamic part; throw to preserve a recoverable failed turn. */
  val prepareToolParts: suspend (List<ContentPart>) -> List<ContentPart> = { it },
  /** Opt-in Aria: valida argomenti e distingue timeout incerti e tracce typed. Default: semantica 3.0.6. */
  val strictToolExecution: Boolean = false,
  /**
   * Niente stadio 1 (4.0, F9.2): nessuna chiamata al router. I gruppi sono quelli del pre-router
   * ([preselectedGroups]), o quelli suggeriti ([routerHint]) e quelli gia' aperti nella conversazione;
   * il resto il modello lo apre (`apri_categoria`) o lo cerca (`cerca_strumenti`). Con la ricerca dei
   * tool il router serve meno: la sua chiamata manda a ogni domanda tutto il catalogo delle categorie, e
   * aggiunge un'attesa prima della risposta. Di serie spento: tutto come prima.
   */
  val skipRouter: Boolean = false,
  /**
   * Il contesto di questa domanda (4.0, F9.10c; scelta di Alessio del 27/11): l'ora, lo schermo, gli allegati, i ricordi
   * pertinenti, le categorie aperte, tutto cio' che cambia da una domanda all'altra. Va **in coda al messaggio della
   * domanda**, in un blocco «Contesto» ([AiPrompts.turnContext]), e non nel prompt di sistema: i fornitori riusano dalla
   * cache l'inizio della richiesta solo se e' identico, e un'ora al minuto in [systemPrompt] faceva rileggere tutto a
   * ogni domanda. Nella storia la domanda torna senza il suo contesto, che era di allora. Vuoto = niente blocco.
   */
  val turnContext: String = "",
  /**
   * F9.13: i gettoni del file della chat che va al modello **con questa domanda** (le chat dei file: il file torna a ogni
   * domanda). La stima di `AiFileTokens.estimate`, o quella corretta col numero vero della prima domanda. Il tetto della
   * storia li toglie ([AiOrchestratorConfig.historyBudgetGroq], `historyWindowShare`): storia e file insieme stanno nella
   * finestra del modello, e con un file grande la storia si riassume prima. 0 = nessun file.
   */
  val fileTokens: Int = 0,
  /**
   * F9.13: il PDF della domanda lo legge il modello cosi' com'e' (su OpenRouter il motore `native`, e non il parser che
   * ne fa testo). PampAI lo accende quando la chat ha l'originale e il modello legge i file (`AiFileReading.readsPdf`).
   */
  val nativeDocuments: Boolean = false,
  /**
   * R38 · P-46 · Quanti suggerimenti di seguito (`[[segue:Fammi un esempio]]`) al massimo dopo la risposta, **contati a parte**
   * dai chip d'azione (al piu' tre, [chipFilter]): vanno in [AskResult.followUps], [Exchange.followUps] e
   * `AssistantState.Done.followUps`. Valgono solo fuori dal codice e nel blocco in fondo alla risposta, di una riga e al piu'
   * [ChipParser.FOLLOW_UP_MAX_CHARS] caratteri ([ChipParser]). Di serie **0**: spenti; `[[segue:…]]` fuori dal codice si toglie
   * comunque dal testo salvato e non diventa mai un chip d'azione (C-6b3). L'app che li accende lo dice anche al modello nel prompt.
   */
  val followUps: Int = 0,
  /**
   * R38 · I tipi di marcatore che l'app riconosce: **tutti**, quelli di serie compresi. Di serie [ChipParser.KnownTypes] (`apri`,
   * `url`, `conversazione`, `luogo`, `impostazioni`, `promemoria`, `segue`): un `[[…]]` e' un chip solo se comincia con uno di
   * questi e i due punti (`promemoria`, senza valore, anche senza). Un'app con altri tipi (`[[radar]]`, `[[page:voti]]`) li
   * dichiara qui, `ChipParser.KnownTypes + setOf("radar", "page")`: un tipo dell'app vale con e senza i due punti. Quello che non e'
   * un tipo dichiarato resta testo, nella risposta e nello scambio salvato. Chi disegna il testo mentre arriva li passa anche a
   * `FluidMarkdownOptions.chipTypes`. [chipFilter] sceglie poi, fra i tipi riconosciuti, quali chip tenere.
   */
  val chipTypes: Set<String> = ChipParser.KnownTypes,
  /**
   * R39 · P-94 · L'app di uno strumento, per i passi della sequenza del ragionamento ([AskResult.reasoning],
   * `AssistantState.Working.reasoning`): riceve il nome dello strumento e da' il pacchetto (per l'icona) e l'etichetta,
   * come `resolveToolApp` di `toAiStatusStep`. Di serie nessuna: la frase fissa del catalogo e il glifo dell'ambito.
   */
  val toolApp: (String) -> AiStatusToolApp? = { null },
) {
  /** La firma di R38, senza [toolApp] (R39, P-94): resta per chi e' compilato su R38. */
  @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
  constructor(
    question: String,
    mode: AskMode,
    language: String,
    settings: AiSettings,
    providers: List<ReadyProvider>,
    toolContext: C,
    systemPrompt: String,
    conversation: Conversation,
    actionsEnabled: Boolean,
    forceFinalPrompt: String = AiPrompts.forceFinal(language),
    preselectedGroups: Set<AiToolGroup>? = null,
    routerHint: Set<AiToolGroup> = emptySet(),
    deepRequested: Boolean = false,
    chipFilter: (AnswerChip) -> Boolean = { true },
    attachmentFallback: suspend (ContentPart) -> String? = { null },
    attachments: List<ContentPart> = emptyList(),
    pinProvider: Boolean = false,
    onModelUnavailable: (ProviderId, String) -> Unit = { _, _ -> },
    prepareToolExecution: suspend (ToolCall) -> ToolExecution = { ToolExecution(UUID.randomUUID().toString()) },
    onToolOutput: suspend (ToolCall, ToolExecution?, ToolOutput) -> Unit = { _, _, _ -> },
    prepareToolParts: suspend (List<ContentPart>) -> List<ContentPart> = { it },
    strictToolExecution: Boolean = false,
    skipRouter: Boolean = false,
    turnContext: String = "",
    fileTokens: Int = 0,
    nativeDocuments: Boolean = false,
    followUps: Int = 0,
    chipTypes: Set<String> = ChipParser.KnownTypes,
  ) : this(
    question, mode, language, settings, providers, toolContext, systemPrompt, conversation, actionsEnabled, forceFinalPrompt,
    preselectedGroups, routerHint, deepRequested, chipFilter, attachmentFallback, attachments, pinProvider, onModelUnavailable,
    prepareToolExecution, onToolOutput, prepareToolParts, strictToolExecution, skipRouter, turnContext, fileTokens,
    nativeDocuments, followUps, chipTypes, { null },
  )

  /** La firma di R37, senza [followUps] e [chipTypes] (R38): resta per chi e' compilato su R37. */
  @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
  constructor(
    question: String,
    mode: AskMode,
    language: String,
    settings: AiSettings,
    providers: List<ReadyProvider>,
    toolContext: C,
    systemPrompt: String,
    conversation: Conversation,
    actionsEnabled: Boolean,
    forceFinalPrompt: String = AiPrompts.forceFinal(language),
    preselectedGroups: Set<AiToolGroup>? = null,
    routerHint: Set<AiToolGroup> = emptySet(),
    deepRequested: Boolean = false,
    chipFilter: (AnswerChip) -> Boolean = { true },
    attachmentFallback: suspend (ContentPart) -> String? = { null },
    attachments: List<ContentPart> = emptyList(),
    pinProvider: Boolean = false,
    onModelUnavailable: (ProviderId, String) -> Unit = { _, _ -> },
    prepareToolExecution: suspend (ToolCall) -> ToolExecution = { ToolExecution(UUID.randomUUID().toString()) },
    onToolOutput: suspend (ToolCall, ToolExecution?, ToolOutput) -> Unit = { _, _, _ -> },
    prepareToolParts: suspend (List<ContentPart>) -> List<ContentPart> = { it },
    strictToolExecution: Boolean = false,
    skipRouter: Boolean = false,
    turnContext: String = "",
    fileTokens: Int = 0,
    nativeDocuments: Boolean = false,
  ) : this(
    question, mode, language, settings, providers, toolContext, systemPrompt, conversation, actionsEnabled, forceFinalPrompt,
    preselectedGroups, routerHint, deepRequested, chipFilter, attachmentFallback, attachments, pinProvider, onModelUnavailable,
    prepareToolExecution, onToolOutput, prepareToolParts, strictToolExecution, skipRouter, turnContext, fileTokens,
    nativeDocuments, 0, ChipParser.KnownTypes, { null },
  )
}

/** I numeri dell'orchestratore, tutti in un posto: l'app li alza o li abbassa per il suo caso. */
data class AiOrchestratorConfig(
  val maxRounds: Int = 8,
  val maxMoreTools: Int = 2,
  val maxOutputTokens: Int = 1_500,
  val parallelTools: Int = 4,
  /**
   * Quanto puo' lavorare un tool che non dichiara il suo tempo (`AiTool.timeoutMillis`, di serie
   * quello del gruppo: `AiToolGroup.toolTimeoutMillis`), **senza** l'attesa di una conferma: quella
   * la somma [AiOrchestrator.toolTimeoutMillis] a chi ne aspetta una.
   */
  val toolTimeoutMillis: Long = 30_000L,
  val totalBudgetMillis: Long = 240_000L,
  val finalReserveMillis: Long = 20_000L,
  /**
   * Il tetto della storia su Groq, in gettoni stimati. Dalla 4.0 (F9.10e, [longHistory]) e' un tetto sopra la parte della
   * finestra del modello ([historyWindowShare]): il piano gratuito di Groq ha limiti di gettoni al minuto, e la storia deve
   * starci insieme a sistema, schemi e risposta. Senza la finestra nel catalogo vale lui.
   */
  val historyBudgetGroq: Int = 5_000,
  /** Il tetto della storia sugli altri servizi, come [historyBudgetGroq]. */
  val historyBudgetOther: Int = 60_000,
  /** Oltre questi caratteri di risultati dei tool si passa al livello profondo, se c'e'. */
  val escalationChars: Int = 12_000,
  /** Il tetto di un singolo risultato di tool: l'ultimo argine, sopra a quello che si da' il tool. */
  val toolTextChars: Int = ToolText.MAX_CHARS,
  /** Quanto testo di un allegato tradotto dall'app puo' entrare nel giro. */
  val attachmentTextChars: Int = 12_000,
  /**
   * F9.13: la parte della finestra del modello che il testo di un file di un'app puo' prendere ([fileTextChars]), a
   * occhio (29/11): un terzo, cosi' restano posto per la storia, gli schemi e la risposta.
   */
  val fileTextShare: Double = 0.3,
  /** F9.13: il tetto del testo di un file in caratteri, qualunque sia la finestra. */
  val fileTextMaxChars: Int = 400_000,
  /**
   * F9.13: il tetto del testo di un file su Groq: il piano gratuito ha pochi gettoni al minuto, e il file torna a ogni
   * domanda (circa 6.000 gettoni).
   */
  val fileTextCharsGroq: Int = 24_000,
  /** F9.13: la storia non scende mai sotto questi gettoni, anche con un file grande. */
  val historyMinTokens: Int = 1_000,
  val publishMinChars: Int = 24,
  val publishMinMillis: Long = 150L,
  /**
   * La temperatura dei giri della chat (4.0, F9.10d; scelta di Alessio 3 A): di serie **non si manda**, e vale quella del
   * modello. Prima era 0,3 per tutti: Google raccomanda 1,0 per i Gemini 3 (sotto puo' andare in loop e ragionare peggio),
   * Qwen 0,6–0,7, gpt-oss 1,0. Il router (0) e l'estrattore dei ricordi tengono la loro. Un'app che la vuole la scrive qui;
   * i modelli che la ignorano non la ricevono comunque (`ModelProfile.acceptsTemperature`).
   */
  val temperature: Double? = null,
  /**
   * Catalogo gerarchico (1.26.0): quanti tool possono restare aperti in una conversazione. Oltre,
   * cadono i gruppi usati meno di recente. Ottanta strumenti sono cinque-seimila token di schema:
   * il tetto di quello che un giro su Groq gratuito regge.
   */
  val maxLoadedTools: Int = 80,
  /** Quante categorie o sottocategorie il modello puo' aprire da se' in una domanda. */
  val maxOpens: Int = 4,
  /**
   * La pazienza di un giro che non pensa (2.8.0): il silenzio massimo fra due pezzi dello stream,
   * e l'attesa della risposta intera nella riprova senza stream.
   */
  val streamChunkTimeoutMillis: Int = 45_000,
  /**
   * La pazienza di un giro che pensa o lavora col profondo (2.8.0). Il thinking di Gemini tace anche
   * oltre mezzo minuto prima del primo pezzo: con i trenta secondi di prima quel silenzio era un
   * timeout, poi una riprova, poi un fallimento TIMEOUT su una domanda che stava andando benissimo.
   */
  val thinkingChunkTimeoutMillis: Int = 120_000,
  /**
   * La finestra con cui l'utente puo' rispondere a una conferma (3.0.0): quanto aspetta il cancello
   * ([AiConfirmationGate.timeoutMillis]) e, per l'orchestratore, quanto sommare al tetto di un tool
   * che ne aspetta una. **Deve essere lo stesso numero**: il modo di non sbagliarlo e' costruire il
   * cancello da qui (`AiConfirmationGate(config)`), o dare il cancello all'orchestratore
   * ([AiOrchestrator]'s `gate`), che allora vale lui.
   */
  val confirmationTimeoutMillis: Long = AiConfirmationGate.DEFAULT_TIMEOUT_MILLIS,
  /**
   * Il livello profondo (3.0.0), acceso di serie. Spento, nessuna domanda esce mai dal modello della
   * chat: il router che dice `profondo`, [AskInput.deepRequested], un allegato, molto testo dai tool
   * ([escalationChars]) e un tool che chiede l'escalation non cambiano modello, e il tool
   * `modello_avanzato` non si offre al modello. Un'app con un solo modello di chat (FluidWeather non
   * ha allegati; Fluid-transit voleva i due modelli di sempre) lo diceva togliendo il modello profondo
   * da ogni provider a ogni domanda, mentre la verifica della chiave continuava a sceglierne uno e a
   * salvarlo: adesso e' una riga di configurazione, e i provider restano com'e' li' costruisce la
   * `ProviderFactory`. Un allegato che il modello della chat regge entra lo stesso come parte del
   * messaggio; uno che non regge passa da [AskInput.attachmentFallback].
   */
  val deepTierEnabled: Boolean = true,
  /** Quanti tool porta al massimo una chiamata a `cerca_strumenti` (4.0, F9.2). */
  val searchLimit: Int = ToolSearch.DEFAULT_LIMIT,
  /**
   * Il precaricamento (4.0, F9.2): prima del primo giro la ricerca dei tool gira sulla domanda, e fino a
   * questi tool **dei gruppi differiti** (con `AskInput.skipRouter` anche quelli di casa) entrano subito, senza aspettare che il modello li cerchi. Risparmia
   * un giro intero (che rimanda sistema, storia e schemi) quando la domanda nomina chiaramente un'altra
   * app ("che voti ho preso?"); quando non la nomina non entra niente. Vale solo con un catalogo che ha
   * gruppi differiti ([ToolRegistry.searchable]); 0 = spento. Tre: misurato sul banco di F9.2. Dalla F9.10f vale per ogni app
   * ([searchPreloadApps]).
   */
  val searchPreload: Int = 3,
  /**
   * Il punteggio minimo del primo risultato perche' il precaricamento carichi qualcosa (4.0, F9.2), e gli
   * altri devono arrivare almeno a meta' del primo. A occhio sul banco di F9.2 (26/11/2026): sotto, una
   * domanda generica ("spiegami la fotosintesi") trovava per caso un tool con una parola in comune.
   */
  val searchPreloadMinScore: Double = 5.0,
  /** Quanti tool caricati dalla ricerca restano aperti in una conversazione: oltre, cadono i piu' vecchi (4.0, F9.2). */
  val maxSearchedTools: Int = 12,
  /**
   * Il tetto di ogni risultato di tool **riproposto nella storia** (4.0, F9.2): il traffico tool della
   * domanda di prima torna una volta nella domanda dopo, per i "e domani?". Prima tornava intero (fino a
   * [toolTextChars] per tool, quattro tool = ~3.000 gettoni a ogni giro della domanda dopo); ora la sua
   * testa, che e' dove i tool mettono il riepilogo. `Int.MAX_VALUE` = come prima. Dalla 4.0 (F9.10e) vale solo con
   * [longHistory] spento: la storia lunga ripete i risultati come sono partiti, perche' la cache li riconosca.
   */
  val historyToolResultChars: Int = 1_200,
  /**
   * Il posto per il ragionamento, per livello, **sopra** [maxOutputTokens] che resta per la risposta (4.0, F9.10d). Gemini,
   * OpenRouter e Groq contano il ragionamento dentro il tetto d'uscita: con 1.500 gettoni in tutto e lo sforzo medio una
   * risposta lunga usciva tronca, o vuota e rifatta col tetto triplicato (una chiamata in piu'). L'adattatore lo somma solo
   * se il modello ragiona davvero, e il tetto del modello nel catalogo ha l'ultima parola. Vuota = come prima.
   */
  val reasoningOutputTokens: Map<ReasoningLevel, Int> = DEFAULT_REASONING_OUTPUT_TOKENS,
  /**
   * Quante volte, dopo un `tool_use_failed`, la riprova dice al modello cosa ha sbagliato (4.0, F9.10g). Il servizio ha
   * rifiutato la chiamata che il modello aveva scritto: la riprova porta in coda la frase del servizio e la chiamata
   * sbagliata ([AiPrompts.toolCallRejected]), e prende il posto della riprova identica di prima (le chiamate sono le
   * stesse). Poi vale la tabella di [FailoverPolicy]. 0 = come prima.
   */
  val toolCallCorrections: Int = 1,
  /**
   * La storia lunga (4.0, F9.10e; scelta di Alessio del 27/11), accesa di serie. Il modello vede **tutta la
   * conversazione** finche' sta nella sua parte della finestra ([historyWindowShare], sotto i tetti [historyBudgetGroq] e
   * [historyBudgetOther]): ogni scambio com'e' partito ([Exchange.messages]), con le risposte intere e il traffico tool
   * di ogni domanda, non solo dell'ultima. Quando non ci sta piu', gli scambi vecchi diventano un riassunto
   * ([HistorySummary]) scritto una volta e poi fermo. Cosi' la richiesta di una domanda comincia con l'ultima della domanda
   * prima, e la cache dei fornitori la riprende quasi tutta; "modificalo" e "come dicevi prima" trovano il testo intero.
   * Spenta = la storia di prima della 4.0: al piu' [HistoryCompactor.MAX_PAIRS] scambi, le risposte vecchie a
   * [HistoryCompactor.OLD_ANSWER_CHARS] caratteri, il traffico tool della sola ultima domanda a [historyToolResultChars].
   */
  val longHistory: Boolean = true,
  /**
   * La parte della finestra del modello che la storia puo' usare (4.0, F9.10e): un terzo, il resto e' per il sistema, gli
   * schemi, la domanda, i risultati e la risposta. La finestra viene dal catalogo (`ModelInfo.contextWindow`).
   */
  val historyWindowShare: Double = 1.0 / 3,
  /** Quanto puo' essere lungo il riassunto dei turni vecchi, in gettoni d'uscita (4.0, F9.10e). */
  val historySummaryTokens: Int = 700,
  /**
   * Con quale modello si scrive il riassunto (4.0, F9.10e): di serie il piccolo del router, veloce e su Groq con limiti suoi;
   * `CHAT` per un riassunto piu' fedele. Se la chiamata non riesce, l'engine lo mette insieme da se' ([HistoryCompactor.digest]).
   */
  val historySummaryTier: ModelTier = ModelTier.ROUTER,
  /**
   * Se nella storia la domanda torna **col suo contesto** (`AskInput.turnContext`), com'era partita (4.0, F9.10e). Di serie
   * si': la storia cresce solo in coda e la cache la riprende tutta, e il modello sa che ora era quando l'aveva chiesta.
   * Falso: la domanda torna senza (com'era con la F9.10c), e la cache riparte dall'ultima domanda a ogni domanda; serve a
   * un'app che nel contesto mette cose che non devono restare (un ricordo che l'utente puo' cancellare).
   */
  val historyKeepsTurnContext: Boolean = true,
  /**
   * Il tool `modello_avanzato` (4.0, F9.10f; scelta di Alessio del 27/11, domanda 5 A), spento di serie. Il livello si decide
   * **prima del primo giro**: [AskInput.deepRequested] (il pre-router dell'app: un allegato, una domanda lunga o difficile),
   * il router che dice `profondo`, un allegato che legge solo il profondo. Il tool costava un giro intero solo per cambiare
   * modello, e a meta' domanda: la cache del primo modello non serve al secondo. Un modello che lo chiama lo stesso riceve
   * "continua tu" e non cambia modello. Acceso = come prima della 4.0 (il tool si offre finche' si lavora con la chat).
   * Restano i passaggi al profondo che vengono dai dati: un allegato portato da un tool, i risultati oltre [escalationChars],
   * un tool che chiede l'escalation.
   */
  val offerDeepTool: Boolean = false,
  /**
   * Da quante app (categorie) il precaricamento puo' prendere strumenti (4.0, F9.10f): due, quando la domanda le nomina tutte
   * e due con parole sue ("piove domani? e quando passa il 23?"). La seconda entra se il suo primo risultato arriva almeno a
   * meta' del primo, e se l'hanno trovata parole che la prima non ha usato. [searchPreload] vale per ogni app. 1 = come prima.
   *
   * E da un'app che e' **gia' nell'elenco** entrano solo gli strumenti che la domanda nomina con parole loro (nome,
   * descrizione, parametri: `ToolHit.own`), non solo con le parole dell'app: con la storia lunga ogni schema nuovo fa
   * rileggere tutta la conversazione, e "perche' quando piove fa freddo?" trovava tutti gli strumenti del meteo con lo
   * stesso punteggio, per la sola parola "piove" del gruppo. "Cosa mi serve per arrivare a 7?" porta lo stesso il suo.
   */
  val searchPreloadApps: Int = 2,
  /**
   * Le letture identiche dalla memoria della domanda (4.0, F9.10f), accese di serie: se dentro una domanda il modello rifa' la
   * stessa lettura (stesso strumento, stessi argomenti), lo strumento non riparte e torna il risultato di prima, con una riga
   * che lo dice (`AiPrompts.repeatedRead`). Vale per gli strumenti che leggono (non `isAction`, non `needsConfirmation`, non
   * `longRunning`, fuori dal gruppo delle azioni) e per i risultati riusciti di solo testo; una scrittura nella domanda
   * svuota la memoria, perche' dopo la lettura potrebbe dire altro.
   */
  val reuseIdenticalReads: Boolean = true,
  /**
   * Il modello con cui parte la risposta resta fino alla fine della domanda (4.0, F9.12; scelta di Alessio del 29/11,
   * domanda 3: «quando si fa una domanda, il modello iniziale è usato per tutto», per la cache). Acceso di serie.
   *
   * Il livello si decide prima del primo giro: [AskInput.deepRequested], il router che dice `profondo`, un allegato
   * dell'utente che legge solo il profondo. Dentro la domanda non cambia piu':
   *  - un allegato portato da un tool lo legge il modello di adesso, se puo'; se no diventa testo
   *    ([AskInput.attachmentFallback]), come un allegato che non regge nessuno;
   *  - i risultati oltre [escalationChars] e un tool che chiede l'escalation non spostano il giro sul profondo;
   *  - il tool `modello_avanzato` non si offre, nemmeno con [offerDeepTool];
   *  - dietro un router di modelli (`openrouter/free`, che sceglie un modello a ogni richiesta: [ModelRouting]) i giri
   *    dopo il primo chiedono il modello che il servizio ha usato davvero (`servedModel`). Se quel modello e' al limite o
   *    sparito, il giro torna al router, che ne sceglie un altro e da li' si tiene quello. Alla domanda dopo si riparte
   *    dal router.
   *
   * Restano fuori, perche' non sono la risposta e girano prima del primo giro col loro modello: il router dei gruppi e il
   * riassunto della storia. E il cambio di servizio quando quello di adesso non risponde (il failover), che spegne
   * [AskInput.pinProvider]: li' la cache non c'e' gia' piu'. Spento = come prima della F9.12.
   */
  val keepTurnModel: Boolean = true,
) {

  companion object {
    /** Il posto di serie per il ragionamento (4.0, F9.10d): basso 1.024, medio 2.048, alto 4.096 gettoni. */
    val DEFAULT_REASONING_OUTPUT_TOKENS: Map<ReasoningLevel, Int> = mapOf(
      ReasoningLevel.LOW to 1_024,
      ReasoningLevel.MEDIUM to 2_048,
      ReasoningLevel.HIGH to 4_096,
    )
  }

  /**
   * F9.13 · Quanti caratteri del testo di un file di un'app Aria legge con un modello ([AiAssistFileCapabilities] di
   * `engine-ai-bridge`, `text.chars`): la parte [fileTextShare] della finestra [contextWindow] (4 caratteri a gettone),
   * fra 12.000 e [fileTextMaxChars]; su Groq al piu' [fileTextCharsGroq]. Senza la finestra nel catalogo, 48.000. E' il
   * numero che PampAI annuncia **e** applica: diverso da [attachmentTextChars] dei tool.
   */
  fun fileTextChars(provider: dev.antigravity.fluidengine.ai.provider.ProviderId, contextWindow: Int?): Int {
    val fromWindow = contextWindow?.takeIf { it > 0 }?.let { (it * fileTextShare * 4).toInt() } ?: 48_000
    val capped = fromWindow.coerceIn(12_000, fileTextMaxChars)
    return if (provider == dev.antigravity.fluidengine.ai.provider.ProviderId.GROQ) minOf(capped, fileTextCharsGroq) else capped
  }

  /**
   * Il timeout di lettura di un giro (2.8.0): [thinkingChunkTimeoutMillis] se il modello pensa
   * ([reasoning] diverso da NONE) o il livello e' il profondo, [streamChunkTimeoutMillis] altrimenti.
   *
   * E si misura sul budget. [TimeBudget] si controlla solo fra un giro e l'altro — uno stream gia'
   * partito lo ferma soltanto questo timeout — quindi con una card da novanta secondi un silenzio da
   * centoventi sforerebbe di mezzo minuto. Il timeout lungo vale finche' il budget ha quel tempo;
   * sotto, il timeout e' quel che resta del budget, e mai meno di quello corto: un giro partito a
   * budget quasi finito aspetta quanto uno normale, invece di morire subito. Col budget di default
   * (240 s) il profondo ha i suoi centoventi secondi pieni; un'app che vuole lasciar pensare a lungo
   * una card a schermo alza [totalBudgetMillis].
   */
  fun readTimeoutFor(tier: ModelTier, reasoning: ReasoningLevel, budgetRemainingMillis: Long): Int {
    val wanted = if (tier == ModelTier.DEEP || reasoning != ReasoningLevel.NONE) thinkingChunkTimeoutMillis else streamChunkTimeoutMillis
    val room = budgetRemainingMillis.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
    return minOf(wanted, maxOf(streamChunkTimeoutMillis, room))
  }
}

/**
 * Il cervello: stadio 1 (gruppi, o il pre-router dell'app) -> giro dei tool in stream con
 * esecuzione parallela, budget di tempo e di giri, cambio di provider sui 429 e sui 5xx, attesa
 * col conto alla rovescia quando non c'e' nessuno a cui passare. In piu', rispetto al primo
 * orchestratore: tre livelli di modello con l'escalation al profondo quando un tool porta un
 * allegato o i risultati si fanno lunghi, e la riprova senza stream quando il flusso si spezza a
 * meta'. Tutto lo stato osservabile passa da [ask]'s `state`.
 *
 * Con un catalogo gerarchico ([ToolRegistry.hierarchical]) lo stadio 1 sceglie una categoria e le
 * sue sottocategorie, il modello ne apre altre con `apri_categoria` e `apri_sottocategoria`, e
 * quello che e' stato aperto resta nella [Conversation] per le domande dopo.
 *
 * Dalla 1.29.0 il cambio di provider si puo' spegnere ([AskInput.pinProvider]: si aspetta, si
 * riprova, o si fallisce, mai si migra), e quando invece avviene la riserva **riparte dalla chat**
 * e non eredita il profondo di prima ([tierAfterSwitch]). Ogni modello che ha risposto finisce,
 * in ordine, in [AiRequestLog.modelsUsed].
 *
 * Dalla 2.8.0 un 400 si legge ([dev.antigravity.fluidengine.ai.net.BadReason]): un `tool_use_failed`
 * si riprova, un modello sparito si dice all'app ([AskInput.onModelUnavailable]) e si passa oltre,
 * una richiesta troppo lunga si accorcia una volta ([FailoverDecision.TrimAndRetry]). Una risposta
 * finale vuota non e' mai un successo. Ogni cambio di provider ha il suo perche'
 * ([AiRequestLog.switches], [AssistantState.SwitchingProvider.reason]), e il timeout di lettura di
 * un giro dipende da cosa si chiede ([AiOrchestratorConfig.readTimeoutFor]).
 *
 * Dalla 3.0.0 ogni tool ha il suo tetto di tempo ([toolTimeoutMillis]): quello del gruppo o del tool
 * (`AiToolGroup.toolTimeoutMillis`, `AiTool.timeoutMillis`) o quello della configurazione, e per un
 * tool che aspetta una conferma ([AiTool.awaitsConfirmation]) la finestra del cancello in piu', una
 * per ogni conferma che puo' esserci in fila nello stesso giro. E il livello profondo si spegne con
 * [AiOrchestratorConfig.deepTierEnabled].
 */
class AiOrchestrator<C>(
  private val registry: ToolRegistry<C>,
  private val router: AiRouter,
  private val diagnostics: AiDiagnosticsLog,
  private val failover: FailoverPolicy = FailoverPolicy(),
  private val config: AiOrchestratorConfig = AiOrchestratorConfig(),
  private val clock: () -> Long = System::currentTimeMillis,
  /** Dove versare un evento per ogni chiamata a un provider; null = nessuno lo vuole. */
  private val usageSink: AiUsageSink? = null,
  /**
   * Il cancello delle conferme dell'app (3.0.0). Serve solo a una cosa: sapere quanto dura la
   * finestra di una conferma ([AiConfirmationGate.timeoutMillis]) per sommarla al tetto dei tool che
   * ne aspettano una. Se c'e', vale il suo numero e non quello di
   * [AiOrchestratorConfig.confirmationTimeoutMillis]: un cancello da 60 secondi e un tetto che ne
   * conta 30 non si possono avere insieme.
   */
  private val gate: AiConfirmationGate? = null,
) {

  /**
   * Lo stato del failover di una domanda. [retries], [trims] ed [emptyRetries] valgono per il
   * provider corrente e ripartono da zero a ogni cambio; [switches] tiene la storia per il log.
   */
  private class Attempt(
    var provider: ReadyProvider,
    val switched: MutableList<ProviderId> = mutableListOf(),
    var waits: Int = 0,
    var retries: Int = 0,
    var trims: Int = 0,
    var emptyRetries: Int = 0,
    val switches: MutableList<ProviderSwitch> = mutableListOf(),
    /** Le chiamate ai fornitori di tutta la domanda (4.0, F9.10a): non riparte da zero a un cambio di provider. */
    var calls: Int = 0,
    /** Le correzioni dopo un `tool_use_failed` su questo provider (4.0, F9.10g). */
    var corrections: Int = 0,
    /** I modelli di servizio trovati spariti o saltati in questa domanda (4.0, F9.10j), per il registro. */
    val modelsGone: MutableList<ModelGone> = mutableListOf(),
  ) {
    /** Una voce per modello: la seconda (il router e poi il riassunto, o il router dopo un cambio) non si ripete. */
    fun noteGone(entry: ModelGone) {
      if (modelsGone.none { it.provider == entry.provider && it.tier == entry.tier && it.model == entry.model }) modelsGone += entry
    }
  }

  /**
   * Com'e' finito un giro, e chi l'ha fatto davvero: dopo un cambio di provider [tier] e [model] possono differire da quelli
   * chiesti. [shownAt] e' quando il suo primo testo e' arrivato all'utente (4.0, F9.10a), null se non ne ha mostrato.
   */
  private class TurnOutcome(val text: String?, val calls: List<ToolCall>, val raw: JsonElement?, val usage: Usage?, val rateLimit: RateLimitInfo, val finish: FinishReason, val tier: ModelTier, val model: String, val shownAt: Long? = null, val served: String? = null)

  private class ToolRun(val call: ToolCall, val output: ToolOutput)

  /**
   * Il messaggio dell'utente com'e' pronto per il modello, e il livello con cui partire. [bare] e' lo stesso messaggio senza
   * il blocco del contesto: e' quello che torna nella storia con `historyKeepsTurnContext` spento (4.0, F9.10e).
   */
  private class UserTurn(val parts: List<ContentPart>, val tier: ModelTier, val bare: List<ContentPart> = parts)

  val maxRounds: Int get() = config.maxRounds

  /**
   * Anteprima locale del primo giro, per il contatore del contesto prima dell'invio.
   * Usa il primo provider e non modifica la conversazione. Può invocare [AskInput.attachmentFallback]
   * per preparare gli allegati come [ask]. Quando occorrono il router remoto o un nuovo riassunto,
   * usa i rispettivi ripieghi locali e lo indica nell'esito. Le decisioni successive all'invio
   * (tool, cambi di provider e riprove) dipendono dalle risposte del servizio.
   */
  suspend fun previewRequest(input: AskInput<C>): AiRequestPreview {
    val conversation = input.conversation.copyForRequestPreview()
    val ready = providersOf(input).firstOrNull() ?: throw AssistantFailure(FailureKind.NO_KEYS, null)
    val userTurn = prepareUserTurn(input, ready, initialTier(input))
    val tier = userTurn.tier
    val localGroups = localInitialGroups(input, ready)
    val groups = activateInitialGroups(input, conversation, localGroups ?: routerFallback(input, conversation))
    val tools = initialTools(input, conversation, groups, deepOffered(ready, tier))
    val covered = HistoryCompactor.covered(conversation)
    val fold = if (config.longHistory) historyFoldPoint(input, conversation, ready, tier) else covered
    if (fold > covered) {
      val previous = conversation.summary?.takeIf { covered > 0 }?.text
      conversation.summary = historySummary(previous, conversation.exchanges.subList(covered, fold), fold, input.language)
    }
    val mark = FluidUntrusted.current()
    val frame = mark?.let { historyFrame(it, conversation) }
    val messages = initialMessages(input, conversation, ready, tier, userTurn, frame, mark)
    val forceFinal = config.maxRounds == 1 || config.totalBudgetMillis.coerceAtLeast(0) < config.finalReserveMillis
    return requestPreview(
      input, ready, ready.model(tier), requestMessages(input, messages, forceFinal), tools, messages.lastIndex,
      estimatesRouting = localGroups == null, estimatesSummary = fold > covered,
    )
  }

  suspend fun ask(input: AskInput<C>, state: MutableStateFlow<AssistantState>): AskResult =
    askInternal(input, state, onRequestPrepared = null)

  /**
   * Come [ask], con il primo payload effettivo dopo le decisioni del router e del riassunto.
   * [onRequestPrepared] lo riceve prima della prima chiamata di risposta, una volta per domanda.
   */
  suspend fun askWithRequestPreview(
    input: AskInput<C>,
    state: MutableStateFlow<AssistantState>,
    onRequestPrepared: (AiRequestPreview) -> Unit,
  ): AskResult = askInternal(input, state, onRequestPrepared)

  private suspend fun askInternal(
    input: AskInput<C>,
    state: MutableStateFlow<AssistantState>,
    onRequestPrepared: ((AiRequestPreview) -> Unit)?,
  ): AskResult {
    val startedAt = clock()
    val budget = TimeBudget(startedAt, config.totalBudgetMillis, config.finalReserveMillis, clock)
    val question = input.question
    val conversation = input.conversation
    if (input.providers.isEmpty()) throw AssistantFailure(FailureKind.NO_KEYS, null)
    val attempt = Attempt(providersOf(input).first())
    // R39 · P-94: i pensieri del modello e gli strumenti, a passi, per Working, AskResult e Done. Mai nella risposta.
    val trail = ReasoningTrail(input.language, question.hashCode(), input.toolApp)
    val toolTraces = mutableListOf<ToolTrace>()
    var usageTotal: Usage? = null
    // F9.13: l'ultima chiamata della risposta (non la somma), e il modello vero che l'ha servita.
    var lastCallUsage: Usage? = null
    var lastCallModel: String? = null
    var waitedSeconds = 0
    var routerUsed = false
    var lastRateLimit: RateLimitInfo? = null
    var tier = initialTier(input)
    // Gli allegati dell'utente decidono il livello prima di tutto: uno screenshot che vede solo
    // il modello profondo fa partire il giro da li'.
    val userTurn = prepareUserTurn(input, attempt.provider, tier)
    tier = userTurn.tier
    var tierReached = tier
    val modelsUsed = linkedMapOf<ModelTier, String>()
    // Tutti i modelli che hanno risposto, in ordine, senza ripetere chi risponde due giri di fila. Dalla 4.0 (F9.10j) quello
    // che il servizio dice di aver usato, se e' un altro: dietro `openrouter/free` il modello cambia da un giro all'altro.
    val used = mutableListOf<ModelUse>()
    fun use(provider: ProviderId, usedTier: ModelTier, model: String, served: String?) {
      val answered = served?.takeIf { it != model }
      val entry = ModelUse(provider, usedTier, answered ?: model, requested = model.takeIf { answered != null })
      if (used.lastOrNull() != entry) used += entry
    }
    val hierarchical = registry.hierarchical

    // Con un pre-router, o dove basta il catalogo locale, non serve un giro in rete.
    val pickedGroups = localInitialGroups(input, attempt.provider)
      ?: when (val routerModel = serviceModel(attempt.provider, ModelTier.ROUTER, attempt)) {
        // F9.10j: un modello sparito senza riserva usa il ripiego del router.
        null -> routerFallback(input, conversation)
        else -> {
          state.value = AssistantState.Classifying(question, attempt.provider.provider.id)
          routerUsed = true
          modelsUsed[ModelTier.ROUTER] = routerModel
          val verdict = classifyWithFailover(input, attempt, budget, state, conversation, ::use)
          if (verdict.deep && tier == ModelTier.CHAT && config.deepTierEnabled) tier = ModelTier.DEEP
          resolve(verdict, input)
        }
      }
    var groups = activateInitialGroups(input, conversation, pickedGroups)
    fun deepAvailable(): Boolean = deepAvailable(attempt.provider, tier)
    fun deepOffered(): Boolean = deepOffered(attempt.provider, tier)
    var tools = initialTools(input, conversation, groups, deepOffered())
    // Il livello per cui l'elenco e' stato fatto: cambiato il modello, l'elenco si puo' ricomporre (F9.10c).
    var toolsTier = tier
    var moreToolsUsed = 0
    var opens = 0

    // F9.10e: la storia lunga. Se non sta nella sua parte della finestra, gli scambi vecchi vanno nel riassunto, una volta;
    // poi la storia e' il riassunto e gli scambi come sono partiti, e la richiesta comincia con quella della domanda prima.
    var summarized = 0
    if (config.longHistory) {
      val covered = HistoryCompactor.covered(conversation)
      val fold = historyFoldPoint(input, conversation, attempt.provider, tier)
      if (fold > covered) {
        state.value = AssistantState.Working.thinking(question, 0, config.maxRounds, attempt.provider.provider.id, tier, trail.steps())
        val (summary, usage) = summarize(input, attempt, conversation, covered, fold)
        conversation.summary = summary
        summarized = fold - covered
        usage?.let { usageTotal = usageTotal?.plus(it) ?: it }
      }
    }
    // F8.123c (AI-50): in una domanda non fidata il nome di un allegato di prima resta nel suo blocco di dati.
    // F8.123d: e i blocchi degli scambi di prima tornano col sigillo di adesso, il riassunto nel suo blocco.
    val mark = FluidUntrusted.current()
    val frame = mark?.let { historyFrame(it, conversation) }
    val cacheKey = cacheKeyOf(conversation)
    val messages = initialMessages(input, conversation, attempt.provider, tier, userTurn, frame, mark)
    val system = messages.first()
    // Dove finisce la storia e comincia questa domanda: [trimForContext] riscrive solo la prima parte.
    var historyEnd = messages.lastIndex

    /**
     * La richiesta non ci stava (2.8.0, [FailoverDecision.TrimAndRetry]): la storia si ricompatta
     * a meta' del budget del provider di adesso, senza il traffico tool della domanda prima e senza
     * i suoi allegati, e i risultati dei tool di questa domanda (e gli allegati tradotti in testo)
     * scendono a un terzo del loro tetto. La domanda dell'utente e le coppie chiamata/risultato
     * restano intere: un risultato orfano e' un 400.
     */
    fun trimForContext() {
      // F9.10e: con la storia lunga, il riassunto e le coppie piu' recenti che stanno a meta' del budget.
      val shorter = if (config.longHistory) {
        HistoryCompactor.shortened(conversation, historyBudget(attempt.provider, tier, input.fileTokens) / 2, input.language, frame)
      } else {
        HistoryCompactor.compact(
          conversation,
          budgetTokens = legacyHistoryBudget(attempt.provider.provider.id) / 2,
          includeToolRound = false,
          includeAttachments = false,
          provider = null,
          model = null,
          frame = frame,
        )
      }
      val limit = (config.toolTextChars / 3).coerceAtLeast(TRIMMED_TOOL_TEXT_MIN)
      val tail = messages.drop(historyEnd).mapIndexed { index, message ->
        when {
          message is Message.ToolResult -> message.copy(content = ToolText.forModel(message.content, limit))
          index > 0 && message is Message.User && !message.hasBinaryParts -> Message.User(ToolText.limit(message.text, limit))
          else -> message
        }
      }
      messages.clear()
      messages += system
      messages += shorter
      historyEnd = messages.size
      messages += tail
    }

    val toolRound = mutableListOf<Message>()
    var answer: String? = null
    var answerProvider = attempt.provider.provider.id
    var steps = 0
    var toolChars = 0
    // Quando il primo pezzo della risposta e' arrivato all'utente (4.0, F9.10a).
    var firstTextAt: Long? = null
    // Le letture gia' fatte in questa domanda (4.0, F9.10f): una lettura identica non riparte.
    val reads = HashMap<ReadKey, ToolOutput>()
    // F9.12: dietro un router di modelli ([ModelRouting]), il modello vero del primo giro, per i giri dopo della domanda.
    val kept = HashMap<Pair<ProviderId, ModelTier>, String>()

    for (step in 1..config.maxRounds) {
      steps = step
      val forceFinal = step == config.maxRounds || budget.forceFinal
      val routed = attempt.provider.model(tier)
      val keptKey = attempt.provider.provider.id to tier
      val model = kept[keptKey] ?: routed
      val reasoning = reasoningFor(input.settings.thinking, final = forceFinal)
      val request = ChatRequest(
        model = model,
        // F9.10c: il giro forzato tiene gli schemi (con tool_choice none) e dice "rispondi ora" come messaggio in coda.
        // Prima toglieva gli schemi e aggiungeva un messaggio di sistema, che Gemini mette nella systemInstruction, in
        // cima alla richiesta: l'ultimo giro rileggeva tutto da capo, senza cache.
        messages = requestMessages(input, messages, forceFinal),
        tools = tools,
        toolChoice = if (forceFinal) ToolChoice.None else ToolChoice.Auto,
        reasoning = reasoning,
        maxOutputTokens = config.maxOutputTokens,
        temperature = config.temperature,
        readTimeoutMillis = config.readTimeoutFor(tier, reasoning, budget.remainingMillis),
        cacheKey = cacheKey,
        reasoningMaxTokens = reasoningReserve(attempt.provider, model, reasoning, config.maxOutputTokens),
        // F9.13: un PDF che il modello legge cosi' com'e' (OpenRouter `native`).
        pdfEngine = if (input.nativeDocuments) ChatRequest.PdfEngineNative else null,
      )
      state.value = AssistantState.Working.thinking(question, step, config.maxRounds, attempt.provider.provider.id, tier, trail.steps())
      if (step == 1 && onRequestPrepared != null) {
        onRequestPrepared(requestPreview(input, attempt.provider, request.model, request.messages, request.tools, historyEnd))
      }
      val outcome = runTurnWithFailover(
        input, attempt, budget, state, request, messages, tier, forceFinal, ::trimForContext, trail,
        routedFrom = routed.takeIf { it != model },
        onUnkept = { kept.remove(keptKey) },
      ) { s ->
        waitedSeconds += s
      }
      // Chi ha risposto davvero: dopo un cambio di provider puo' essere un altro modello, e anche
      // un altro livello (la riserva riparte dalla chat: [tierAfterSwitch]).
      if (outcome.tier != tier) {
        tier = outcome.tier
        neutralize(messages)
      }
      // F9.12: un giro sul modello tenuto dietro il router si scrive come il primo (chiesto il router, ha risposto lui).
      val outcomeKey = attempt.provider.provider.id to tier
      val asked = if (kept[outcomeKey] == outcome.model) attempt.provider.model(tier) else outcome.model
      modelsUsed[tier] = asked
      use(attempt.provider.provider.id, tier, asked, outcome.served ?: outcome.model.takeIf { it != asked })
      if (config.keepTurnModel && ModelRouting.isRouter(attempt.provider.provider.id, outcome.model)) {
        outcome.served?.takeIf { it != outcome.model }?.let { kept[outcomeKey] = it }
      }
      if (tier.ordinal > tierReached.ordinal) tierReached = tier
      outcome.usage?.let { usageTotal = usageTotal?.plus(it) ?: it }
      lastCallUsage = outcome.usage
      lastCallModel = outcome.served ?: outcome.model
      lastRateLimit = outcome.rateLimit
      diagnostics.rateLimit(attempt.provider.provider.id, outcome.rateLimit)
      answerProvider = attempt.provider.provider.id
      // Al giro forzato non ci sono tool: una chiamata che arriva lo stesso si ignora e vale il testo.
      // Una risposta vuota qui non arriva mai (2.8.0): [runTurnWithFailover] la riprova, cambia
      // provider o fallisce. Il controllo resta come argine: una bolla vuota non e' un successo.
      if (outcome.calls.isEmpty() || forceFinal) {
        firstTextAt = outcome.shownAt
        // ChipParser distingue prosa e codice prima di rifilare. La storia completa conserva
        // anche i rientri, i marcatori e gli spazi finali della risposta originale.
        answer = outcome.text.orEmpty()
        if (answer.isBlank()) {
          throw AssistantFailure(FailureKind.PROVIDER, null, provider = attempt.provider.provider.id, reason = SwitchReason.EMPTY_ANSWER, switches = attempt.switches.toList())
        }
        break
      }
      val assistant = Message.Assistant(outcome.text, outcome.calls, raw = outcome.raw, rawProvider = attempt.provider.provider.id)
      messages += assistant
      toolRound += assistant
      trail.tools(outcome.calls.map { it.name })
      state.value = AssistantState.Working.forTool(
        question, step, config.maxRounds, statusKeyFor(outcome.calls), outcome.calls.size - 1,
        attempt.provider.provider.id, tier, toolName = outcome.calls.firstOrNull()?.name, reasoning = trail.steps(),
      )

      // Le aperture di categorie e sottocategorie si decidono prima di eseguire: il testo che
      // torna al modello deve dire la verita' su cosa avra' al giro dopo.
      val opened = mutableMapOf<String, ToolOutput>()
      outcome.calls.forEach { call ->
        // F9.10g: argomenti che non sono un oggetto JSON non fanno partire niente, nemmeno un built-in: il modello riceve
        // un errore che dice cosa ha scritto e come correggerlo. Prima lo strumento partiva con gli argomenti vuoti.
        ToolCallAssembler.unreadable(call.arguments)?.let { raw ->
          opened[call.id] = unreadableArguments(call.name, raw)
          return@forEach
        }
        when (call.name) {
          ToolRegistry.MORE_TOOLS -> {
            val group = registry.group(call.arguments["gruppo"].string())
            opened[call.id] = when {
              group == null -> ToolOutput.error("gruppo sconosciuto")
              group !in groups && (group != registry.actionGroup || input.actionsEnabled) && moreToolsUsed < config.maxMoreTools -> {
                groups = groups + group
                moreToolsUsed++
                if (hierarchical) open(conversation, listOf(group))
                builtIn("ok: gli strumenti del gruppo ${group.id} saranno disponibili dal prossimo passo")
              }
              group in groups -> builtIn("ok: gli strumenti del gruppo ${group.id} sono già disponibili")
              else -> ToolOutput.error("non si possono aprire altri gruppi in questa domanda: rispondi con quello che hai")
            }
          }
          ToolRegistry.OPEN_CATEGORY -> {
            val category = registry.category(call.arguments["categoria"].string())
            opened[call.id] = when {
              category == null -> ToolOutput.error("categoria sconosciuta; quelle che esistono: ${registry.categories.joinToString(", ") { it.id }}")
              opens >= config.maxOpens -> ToolOutput.error("non si possono aprire altre categorie in questa domanda: rispondi con quello che hai")
              else -> {
                opens++
                val initial = registry.initialGroupsOf(category).filter { input.actionsEnabled || it != registry.actionGroup }
                open(conversation, initial, category)
                ToolOutput(
                  "ok: gli strumenti della categoria ${category.id} saranno disponibili dal prossimo passo" +
                    " (sottocategorie: ${registry.topGroupsOf(category).joinToString(", ") { it.id }})",
                )
              }
            }
          }
          ToolRegistry.OPEN_GROUP -> {
            val group = registry.group(call.arguments["sottocategoria"].string())
            opened[call.id] = when {
              group == null -> ToolOutput.error("sottocategoria sconosciuta")
              group == registry.actionGroup && !input.actionsEnabled -> ToolOutput.error("le azioni nell'app sono disattivate dall'utente")
              group in groups -> builtIn("ok: gli strumenti di ${group.id} sono già disponibili")
              opens >= config.maxOpens -> ToolOutput.error("non si possono aprire altre sottocategorie in questa domanda: rispondi con quello che hai")
              else -> {
                opens++
                open(conversation, listOf(group))
                builtIn("ok: gli strumenti di ${group.id} saranno disponibili dal prossimo passo")
              }
            }
          }
          ToolRegistry.SEARCH_TOOLS -> {
            val query = call.arguments["cosa"].string()?.trim().orEmpty()
            opened[call.id] = when {
              query.isEmpty() -> ToolOutput.error("scrivi in poche parole cosa ti serve")
              opens >= config.maxOpens -> ToolOutput.error("non si possono cercare altri strumenti in questa domanda: rispondi con quello che hai")
              else -> {
                opens++
                val available = tools.mapTo(HashSet()) { it.name }
                val hits = registry.search.find(query, config.searchLimit, exclude = available)
                  .filter { input.actionsEnabled || it.tool.group != registry.actionGroup }
                if (hits.isEmpty()) {
                  builtIn("nessuno strumento trovato per \"$query\": prova con altre parole, oppure rispondi con quello che hai")
                } else {
                  loadTools(conversation, hits.map { it.tool.name })
                  builtIn("ok: dal prossimo passo hai " + hits.joinToString(", ") { hit -> "${hit.tool.name} (${originOf(hit.tool)})" })
                }
              }
            }
          }
        }
      }

      val runs = executeParallel(outcome.calls, input.toolContext, budget, toolTraces, opened, input, reads)
      val parts = mutableListOf<ContentPart>()
      // F8.123b (P-02, M-15): in una domanda non fidata di Aria le risposte degli strumenti arrivano al modello chiuse in
      // `<tool-…>`, col sigillo delle regole: sono dati. Il blocco va attorno al testo gia' tagliato, cosi' si chiude sempre.
      val untrusted = FluidUntrusted.current()
      runs.forEach { run ->
        // F9.10b: una lettura riuscita arriva senza intestazione; una scrittura con la sua riga d'esito.
        val write = registry.find(run.call.name)?.let { it.isAction || it.needsConfirmation } ?: false
        val text = run.output.modelText(config.toolTextChars, write)
        val message = Message.ToolResult(run.call.id, run.call.name, untrusted?.frame(run.call.name, text) ?: text)
        messages += message
        toolRound += message
        toolChars += run.output.text.length
        parts += input.prepareToolParts(run.output.parts)
        registry.find(run.call.name)?.let { tool ->
          // Un tool trovato dalla ricerca resta da solo: toccarne il gruppo aprirebbe tutto il gruppo.
          when {
            tool.name in conversation.loadedTools -> loadTools(conversation, listOf(tool.name))
            hierarchical -> conversation.touch(listOf(tool.group))
          }
        }
      }

      // Un allegato: va al modello come parte di un messaggio se il livello profondo lo regge,
      // altrimenti l'app lo traduce in testo. In entrambi i casi la storia lo ricorda a parole.
      // F8.123c (AI-50): in una domanda non fidata nome e testo stanno in un blocco `<file-…>` col sigillo del turno, e la
      // parte accettata segue subito il suo blocco: niente del file arriva al modello fuori dalla cornice.
      if (parts.isNotEmpty() && untrusted != null) {
        val reader = if (config.keepTurnModel) tier else ModelTier.DEEP
        val capabilities = attempt.provider.capabilities(attempt.provider.model(reader))
        val accepted = parts.filter { capabilities.accepts(it) }
        val rejected = parts.filter { !capabilities.accepts(it) }
        if (accepted.isNotEmpty()) {
          if (config.deepTierEnabled && !config.keepTurnModel && tier != ModelTier.DEEP) {
            tier = ModelTier.DEEP
            neutralize(messages)
          }
          messages += Message.User(accepted.flatMap { listOf(ContentPart.Text(untrusted.file(it.displayName, null)), anonymous(it)) })
          toolRound += Message.User(accepted.joinToString("\n") { untrusted.file(it.displayName, null, FluidUntrusted.FileRead) })
        }
        rejected.forEach { part ->
          val translated = input.attachmentFallback(part)?.takeIf { it.isNotBlank() }
          val content = if (translated != null) {
            untrusted.file(part.displayName, ToolText.limit(translated, config.attachmentTextChars))
          } else {
            untrusted.file(part.displayName, null, FluidUntrusted.FileUnreadable)
          }
          val user = Message.User(content)
          messages += user
          toolRound += user
          toolChars += content.length
        }
      } else if (parts.isNotEmpty()) {
        // F9.12: col modello tenuto per tutta la domanda l'allegato lo legge il modello di adesso, o diventa testo.
        val reader = if (config.keepTurnModel) tier else ModelTier.DEEP
        val capabilities = attempt.provider.capabilities(attempt.provider.model(reader))
        val accepted = parts.filter { capabilities.accepts(it) }
        val rejected = parts.filter { !capabilities.accepts(it) }
        val name = parts.filterIsInstance<ContentPart.Document>().firstOrNull()?.name
        if (accepted.isNotEmpty()) {
          if (config.deepTierEnabled && !config.keepTurnModel && tier != ModelTier.DEEP) {
            tier = ModelTier.DEEP
            neutralize(messages)
          }
          val intro = AiPrompts.attachmentIntro(input.language, name)
          messages += Message.User(listOf(ContentPart.Text(intro)) + accepted)
          toolRound += Message.User("$intro (contenuto già letto)")
        }
        rejected.forEach { part ->
          val translated = input.attachmentFallback(part)?.takeIf { it.isNotBlank() }
          val content = if (translated != null) {
            AiPrompts.attachmentIntro(input.language, (part as? ContentPart.Document)?.name ?: name) + "\n" + ToolText.limit(translated, config.attachmentTextChars)
          } else {
            AiPrompts.attachmentUnreadable(input.language, (part as? ContentPart.Document)?.name ?: name)
          }
          val user = Message.User(content)
          messages += user
          toolRound += user
          toolChars += content.length
        }
      }

      // Molto testo dai tool: da qui in poi conviene il modello col contesto grande, se ce n'e' uno.
      if (!config.keepTurnModel && tier == ModelTier.CHAT && toolChars > config.escalationChars && attempt.provider.model(ModelTier.DEEP) != attempt.provider.chatModel) {
        tier = ModelTier.DEEP
        neutralize(messages)
      }

      // L'ha chiesto il modello (o un tool che sa di aver portato roba pesante): il resto del giro
      // lo fa quello piu' capace. Cambiare modello a meta' e' come cambiare provider, quindi i
      // pezzi grezzi scritti dall'altro modello non possono restare nella storia.
      if (!config.keepTurnModel && runs.any { it.output.escalate } && deepAvailable()) {
        tier = ModelTier.DEEP
        neutralize(messages)
      }

      if (hierarchical) groups = activeGroups(conversation, input)
      // Gli schemi gia' mandati restano al loro posto e i nuovi vanno in coda (4.0, F9.2): il prefisso
      // della richiesta resta lo stesso da un giro all'altro, e i provider che tengono in cache il
      // prefisso (Gemini, OpenRouter, Groq su alcuni modelli) lo fanno pagare meno. Dalla F9.10c dentro una domanda
      // l'elenco solo cresce finche' risponde lo stesso modello: uno schema gia' mandato non sparisce (apri_sottocategoria
      // quando non resta niente da aprire, un tool cercato che esce dal tetto della conversazione) e resta chiamabile. Se
      // il livello e' cambiato (il profondo, un'altra riserva) la cache di prima non serve al modello nuovo, e l'elenco si
      // ricompone nell'ordine di prima: e' li' che modello_avanzato esce.
      val nextSpecs = specsFor(groups, input, deepOffered())
      tools = if (tier != toolsTier) continued(tools.map { it.name }, nextSpecs, input) else grown(tools, nextSpecs)
      toolsTier = tier
    }
    val finalAnswer = answer ?: throw AssistantFailure(FailureKind.TIMEOUT, null, provider = attempt.provider.provider.id, switches = attempt.switches.toList())
    // R38: i marcatori si cercano solo fuori dal codice (P-60), e i suggerimenti di seguito si contano a parte (P-46).
    val parsed = ChipParser.parse(finalAnswer, input.chipFilter, followUps = input.followUps, types = input.chipTypes)
    val cleanText = parsed.text
    val chips = parsed.chips
    conversation.exchanges += Exchange(
      question, cleanText, chips, answerProvider, clock(), attachments = input.attachments,
      // R39-AB: i pensieri servono solo fra uno strumento e l'altro di questa domanda.
      messages = sentTurn(messages.drop(historyEnd), userTurn, finalAnswer, mark).withoutReasoning(),
      // F8.123d: il sigillo di questo turno, per rifare i suoi blocchi quando lo si rilegge.
      fence = mark?.fence,
      followUps = parsed.followUps,
    )
    conversation.lastToolRound = toolRound.withoutReasoning()
    conversation.lastToolNames = tools.map { it.name }
    conversation.lastActivityMillis = clock()
    conversation.provider = answerProvider
    val log = AiRequestLog(
      startedAtMillis = startedAt,
      question = question,
      mode = input.mode,
      provider = input.providers.first().provider.id,
      model = attempt.provider.chatModel,
      switchedTo = attempt.switched.toList(),
      groups = groups.map { it.id },
      classifierUsed = routerUsed,
      tools = toolTraces.toList(),
      steps = steps,
      usage = usageTotal,
      durationMillis = clock() - startedAt,
      outcome = "ok",
      error = null,
      rateLimit = lastRateLimit,
      waitedSeconds = waitedSeconds,
      tierReached = tierReached,
      models = modelsUsed.toMap(),
      modelsUsed = used.toList(),
      switches = attempt.switches.toList(),
      calls = attempt.calls,
      firstTextMillis = firstTextAt?.let { it - startedAt },
      summarized = summarized,
      modelsGone = attempt.modelsGone.toList(),
    )
    diagnostics.add(log)
    // La finestra viene dal modello vero dell'ultima chiamata: dietro il router, quello che ha risposto (F9.10j).
    val lastWindow = lastCallModel?.let { m -> attempt.provider.catalogue?.chat(m)?.contextWindow?.takeIf { it > 0 } }
    return AskResult(
      cleanText, chips, answerProvider, usageTotal, toolTraces.map { it.name }.distinct(), log, tierReached,
      lastCallUsage = lastCallUsage, lastCallModel = lastCallModel, lastCallContextWindow = lastWindow,
      followUps = parsed.followUps,
      reasoning = trail.close(),
    )
  }

  /**
   * Il messaggio dell'utente con i suoi allegati: entrano come parti se il livello con cui si parte
   * li regge; se li regge solo il profondo, si parte dal profondo; se non li regge nessuno, l'app
   * li traduce in testo (o il modello viene avvertito che non li puo' leggere).
   */
  private fun initialTier(input: AskInput<C>): ModelTier =
    if (input.deepRequested && config.deepTierEnabled) ModelTier.DEEP else ModelTier.CHAT

  /** Null se serve il verdetto del router; un insieme vuoto può essere una scelta locale valida. */
  private fun localInitialGroups(input: AskInput<C>, ready: ReadyProvider): Set<AiToolGroup>? {
    val preselected = input.preselectedGroups?.filter { input.actionsEnabled || it != registry.actionGroup }?.toSet()
    return when {
      ready.provider.id == ProviderId.OPENROUTER && !registry.hierarchical -> allGroups(input)
      !preselected.isNullOrEmpty() -> preselected
      ready.provider.id == ProviderId.OPENROUTER || input.skipRouter ->
        input.routerHint.filter { input.actionsEnabled || it != registry.actionGroup }.toSet()
      else -> null
    }
  }

  private fun routerFallback(input: AskInput<C>, conversation: Conversation): Set<AiToolGroup> =
    resolve(RouterVerdict(router.fallback(conversation.lastGroups + input.routerHint)), input, conversation)

  private fun activateInitialGroups(input: AskInput<C>, conversation: Conversation, picked: Set<AiToolGroup>): Set<AiToolGroup> {
    val groups = if (registry.hierarchical) {
      open(conversation, picked)
      activeGroups(conversation, input)
    } else picked
    conversation.lastGroups = groups
    return groups
  }

  private fun deepAvailable(ready: ReadyProvider, tier: ModelTier): Boolean =
    tier == ModelTier.CHAT && ready.model(ModelTier.DEEP) != ready.model(ModelTier.CHAT)

  // Col modello tenuto per tutta la domanda, il tool non cambierebbe il modello.
  private fun deepOffered(ready: ReadyProvider, tier: ModelTier): Boolean =
    config.offerDeepTool && !config.keepTurnModel && deepAvailable(ready, tier)

  private fun initialTools(input: AskInput<C>, conversation: Conversation, groups: Set<AiToolGroup>, offerDeep: Boolean): List<ToolSpec> {
    // Precarica le app nominate chiaramente e comincia dagli schemi che il provider ha già visto.
    preload(groups, input, conversation)
    return continued(conversation.lastToolNames, specsFor(groups, input, offerDeep, conversation), input)
  }

  private fun historyFoldPoint(input: AskInput<C>, conversation: Conversation, ready: ReadyProvider, tier: ModelTier): Int =
    HistoryCompactor.foldPoint(
      conversation, historyBudget(ready, tier, input.fileTokens), input.language, config.historySummaryTokens,
      provider = ready.provider.id, model = ready.model(tier),
    )

  private fun initialMessages(
    input: AskInput<C>,
    conversation: Conversation,
    ready: ReadyProvider,
    tier: ModelTier,
    userTurn: UserTurn,
    frame: HistoryFrame?,
    mark: FluidUntrusted?,
  ): MutableList<Message> {
    val history = if (config.longHistory) {
      HistoryCompactor.replay(conversation, input.language, frame)
    } else {
      HistoryCompactor.compact(
        conversation, budgetTokens = legacyHistoryBudget(ready.provider.id), toolResultChars = config.historyToolResultChars,
        provider = ready.provider.id, model = ready.model(tier), frame = frame,
      )
    }
    return mutableListOf<Message>(Message.System(input.systemPrompt)).apply {
      // Uno scambio salvato prima della R39-AB puo' ancora averli.
      addAll(fit(history.withoutReasoning(), capabilities(ready, tier), input.language, mark))
      add(Message.User(userTurn.parts))
    }
  }

  private fun requestMessages(input: AskInput<C>, messages: List<Message>, forceFinal: Boolean): List<Message> =
    if (forceFinal) messages + Message.User(input.forceFinalPrompt) else messages

  private fun requestPreview(
    input: AskInput<C>,
    ready: ReadyProvider,
    model: String,
    messages: List<Message>,
    tools: List<ToolSpec>,
    questionIndex: Int,
    estimatesRouting: Boolean = false,
    estimatesSummary: Boolean = false,
  ): AiRequestPreview = AiRequestPreview(
    systemPrompt = input.systemPrompt,
    messages = messages.toList(),
    tools = tools.toList(),
    modelId = model,
    contextWindow = ready.catalogue?.chat(model)?.contextWindow?.takeIf { it > 0 },
    breakdown = estimateRequestContext(
      messages, tools, questionIndex, input.question + AiPrompts.turnContext(input.language, input.turnContext),
      ready.provider.id, model,
    ),
    estimatesRouting = estimatesRouting,
    estimatesSummary = estimatesSummary,
  )

  private suspend fun prepareUserTurn(input: AskInput<C>, ready: ReadyProvider, startTier: ModelTier): UserTurn {
    val attachments = input.attachments
    // F9.10c: il contesto della domanda in coda al suo messaggio, non nel prompt di sistema.
    val context = AiPrompts.turnContext(input.language, input.turnContext)
    if (attachments.isEmpty()) return UserTurn(listOf(ContentPart.Text(input.question + context)), startTier, listOf(ContentPart.Text(input.question)))
    var tier = startTier
    val chatCapabilities = ready.capabilities(ready.model(ModelTier.CHAT))
    val deepCapabilities = ready.capabilities(ready.model(ModelTier.DEEP))
    val deepIsDifferent = ready.model(ModelTier.DEEP) != ready.model(ModelTier.CHAT)
    if (tier == ModelTier.CHAT && deepIsDifferent && attachments.any { !chatCapabilities.accepts(it) && deepCapabilities.accepts(it) }) {
      tier = ModelTier.DEEP
    }
    val capabilities = if (tier == ModelTier.DEEP) deepCapabilities else chatCapabilities
    val parts = mutableListOf<ContentPart>()
    val notes = StringBuilder()
    // F8.123c (AI-50): in una domanda non fidata il ripiego di un allegato (nome e testo) sta nel suo blocco di dati.
    val untrusted = FluidUntrusted.current()
    attachments.forEach { part ->
      if (capabilities.accepts(part)) {
        // F8.123c: anche la foto o il PDF che il modello legge da se' arriva subito dopo il suo blocco, col nome dentro.
        if (untrusted != null) parts += ContentPart.Text(untrusted.file(part.displayName, null))
        parts += if (untrusted != null) anonymous(part) else part
      } else {
        val translated = input.attachmentFallback(part)?.takeIf { it.isNotBlank() }
        notes.append("\n\n").append(
          if (untrusted != null) {
            if (translated != null) untrusted.file(part.displayName, ToolText.limit(translated, config.attachmentTextChars))
            else untrusted.file(part.displayName, null, FluidUntrusted.FileUnreadable)
          } else if (translated != null) {
            AiPrompts.userAttachmentText(input.language, part.displayName) + "\n" + ToolText.limit(translated, config.attachmentTextChars)
          } else {
            AiPrompts.attachmentUnreadable(input.language, part.displayName)
          },
        )
      }
    }
    return UserTurn(listOf(ContentPart.Text(input.question + notes + context)) + parts, tier, listOf(ContentPart.Text(input.question + notes)) + parts)
  }

  private fun capabilities(ready: ReadyProvider, tier: ModelTier): ModelCapabilities = ready.capabilities(ready.model(tier))

  /**
   * La storia riletta per il modello di adesso: le parti che non regge (lo screenshot di prima,
   * dopo un cambio di provider) diventano una riga che dice che c'erano. Meglio di un 400.
   */
  private fun fit(messages: List<Message>, capabilities: ModelCapabilities, language: String, untrusted: FluidUntrusted? = null): List<Message> = messages.map { message ->
    if (message !is Message.User || !message.hasBinaryParts) return@map message
    if (message.parts.all { capabilities.accepts(it) }) return@map if (untrusted != null) blocked(message, untrusted) else message
    val kept = message.parts.filter { capabilities.accepts(it) }.let { if (untrusted != null) blocked(Message.User(it), untrusted).parts else it }
    val dropped = message.parts.filter { !capabilities.accepts(it) }
    // F8.123c (AI-50): in una domanda non fidata il nome del file tolto resta nel suo blocco di dati.
    val line: (ContentPart) -> String = if (untrusted != null) {
      { untrusted.file(it.displayName, null, FluidUntrusted.FileDropped) }
    } else {
      { AiPrompts.attachmentDropped(language, it.displayName) }
    }
    Message.User(kept + ContentPart.Text(dropped.joinToString("\n", transform = line)))
  }

  /**
   * F8.123d · In una domanda non fidata un PDF va al modello col nome neutro ([AnonymousPdf], [AnonymousFile]): il nome
   * vero (dato, scritto da chi ha mandato il file) sta solo nel suo blocco `<file-…>`, e non viaggia nei campi del
   * fornitore (il `filename` di OpenRouter, la riga di un modello che non legge i documenti).
   */
  private fun anonymous(part: ContentPart): ContentPart = when (part) {
    is ContentPart.Document -> ContentPart.Document(part.bytes, part.mime, if (part.mime == PdfMime) AnonymousPdf else AnonymousFile)
    else -> part
  }

  /**
   * F8.123d · Come rileggere la storia di [conversation] in una domanda non fidata ([HistoryFrame]). Il riassunto copre
   * piu' scambi, ognuno col suo sigillo: i sigilli di prima si tolgono (i loro tag non aprono ne' chiudono piu' niente) e
   * tutto il testo sta nel blocco `<history-…>` del sigillo di adesso.
   */
  private fun historyFrame(untrusted: FluidUntrusted, conversation: Conversation): HistoryFrame {
    val old = conversation.exchanges.mapNotNull { it.fence }.filter { it.isNotEmpty() && it != untrusted.fence }.toSet()
    return HistoryFrame(
      fence = untrusted.fence,
      earlier = { part -> untrusted.file(part.displayName, null, FluidUntrusted.FileEarlier) },
      summary = { text -> untrusted.history(old.fold(text) { acc, fence -> acc.replace(fence, "") }) },
    )
  }

  /**
   * F8.123c (AI-50): [message] con ogni parte binaria subito dopo un blocco `<file-…>` del sigillo di [untrusted]. Una
   * parte rimessa dalla storia senza il suo blocco (uno scambio ricostruito dall'app) lo riceve qui.
   */
  private fun blocked(message: Message.User, untrusted: FluidUntrusted): Message.User {
    val open = "<file-${untrusted.fence}>"
    val out = ArrayList<ContentPart>(message.parts.size + 2)
    message.parts.forEach { part ->
      val before = out.lastOrNull()
      if (!part.isText && !(before is ContentPart.Text && before.text.trimStart().startsWith(open))) {
        out += ContentPart.Text(untrusted.file(part.displayName, null))
      }
      out += if (part.isText) part else anonymous(part)
    }
    return Message.User(out)
  }

  /** Cosa lo stadio 1 ha aperto davvero: i gruppi detti, o quelli di partenza della categoria. */
  private fun resolve(
    verdict: RouterVerdict, input: AskInput<C>, conversation: Conversation = input.conversation,
  ): Set<AiToolGroup> {
    if (!registry.hierarchical) return verdict.groups
    val category = verdict.category
    return when {
      verdict.groups.isNotEmpty() -> {
        category?.let { conversation.loadedCategories += it }
        verdict.groups
      }
      category != null -> registry.initialGroupsOf(category).filter { input.actionsEnabled || it != registry.actionGroup }.toSet()
      else -> emptySet()
    }
  }

  /** Apre dei gruppi nella conversazione: da adesso restano, e la loro categoria con loro. */
  private fun open(conversation: Conversation, groups: Collection<AiToolGroup>, category: AiToolCategory? = null) {
    conversation.touch(groups)
    groups.forEach { group -> group.categoryOrNull()?.let { conversation.loadedCategories += it } }
    category?.let { conversation.loadedCategories += it }
  }

  private fun AiToolGroup.categoryOrNull(): AiToolCategory? = category ?: parent?.categoryOrNull()

  /**
   * I gruppi aperti che entrano nel giro: tutti, dal piu' recente, finche' i loro tool stanno nel
   * tetto; gli altri escono dalla conversazione (e si riaprono con una chiamata, se servono).
   */
  private fun activeGroups(conversation: Conversation, input: AskInput<C>): Set<AiToolGroup> {
    val visible = conversation.loadedGroups.filter { input.actionsEnabled || it != registry.actionGroup }
    val kept = mutableListOf<AiToolGroup>()
    var count = 0
    for (group in visible.asReversed()) {
      val size = registry.toolCount(setOf(group))
      if (kept.isNotEmpty() && count + size > config.maxLoadedTools) break
      kept += group
      count += size
    }
    conversation.loadedGroups.removeAll((visible - kept.toSet()).toSet())
    return kept.toSet()
  }

  private fun allGroups(input: AskInput<C>): Set<AiToolGroup> = registry.visibleGroups(input.actionsEnabled).toSet()

  private fun specsFor(
    groups: Set<AiToolGroup>, input: AskInput<C>, deep: Boolean = false, conversation: Conversation = input.conversation,
  ): List<ToolSpec> {
    val visible = groups.filter { it != registry.actionGroup || input.actionsEnabled }.toSet()
    // I tool trovati dalla ricerca (4.0, F9.2): dopo quelli dei gruppi, nell'ordine in cui sono arrivati.
    val searched = conversation.loadedTools.mapNotNull { name -> registry.find(name) }
      .filter { it.group !in visible && (it.group != registry.actionGroup || input.actionsEnabled) }
      .map { it.spec }
    val specs = registry.specsFor(visible) + searched
    val search = registry.searchTool.takeIf { registry.searchable }
    if (registry.hierarchical) {
      val loadedCategories = conversation.loadedCategories.toSet()
      val categoriesMissing = registry.categories.any { it !in loadedCategories }
      return specs + listOfNotNull(
        registry.openCategoryTool.takeIf { categoriesMissing },
        registry.openGroupTool(loadedCategories, visible, input.actionsEnabled),
        search,
        registry.deepTool.takeIf { deep },
      )
    }
    val missing = registry.visibleGroups(input.actionsEnabled).any { it !in visible }
    return specs + listOfNotNull(
      registry.moreTools.takeIf { missing },
      search,
      registry.deepTool.takeIf { deep },
    )
  }

  /**
   * Il precaricamento (4.0, F9.2, [AiOrchestratorConfig.searchPreload]): la ricerca sulla domanda, e i
   * tool dei gruppi differiti che superano la soglia entrano nella conversazione prima del primo giro.
   * Dalla F9.10f da due app ([AiOrchestratorConfig.searchPreloadApps]), la seconda solo per parole sue; e da un'app che e'
   * gia' nell'elenco solo quelli che la domanda nomina con parole loro ([dev.antigravity.fluidengine.ai.tools.ToolHit.own]).
   */
  private fun preload(groups: Set<AiToolGroup>, input: AskInput<C>, conversation: Conversation) {
    if (!registry.searchable || config.searchPreload <= 0) return
    // Quello che il modello ha gia': i gruppi di adesso, i tool cercati e (F9.10e) quelli che la domanda prima aveva mandato.
    val available = registry.tools.filter { it.group in groups }.mapTo(HashSet()) { it.name } + conversation.loadedTools + conversation.lastToolNames
    val present = available.mapNotNull { name -> registry.find(name)?.group?.categoryOrNull() }.toSet()
    val apps = config.searchPreloadApps.coerceAtLeast(1)
    val hits = registry.search.find(input.question, limit = config.searchPreload * 3 * apps, exclude = available)
      // Col router i gruppi di casa li ha gia' scelti lui: si precaricano solo le altre app. Senza router la
      // ricerca fa da router anche per casa.
      .filter { (input.skipRouter || it.tool.group in registry.deferred) && (input.actionsEnabled || it.tool.group != registry.actionGroup) }
    val top = hits.firstOrNull()?.score ?: return
    val chosen = mutableListOf<String>()
    val words = HashSet<String>()
    var taken = 0
    // Le app in ordine di punteggio: la prima e' quella del primo risultato.
    for ((app, all) in hits.groupBy { it.tool.group.categoryOrNull() }) {
      if (taken >= apps) break
      // Un'app gia' nell'elenco: la domanda che la nomina soltanto ("perche' piove?") trova tutti i suoi strumenti per le
      // parole del gruppo, e uno schema nuovo farebbe rileggere tutta la storia. Entra solo chi e' nominato con parole sue.
      val appHits = if (app != null && app in present) all.filter { it.own.isNotEmpty() } else all
      val best = appHits.firstOrNull() ?: continue
      if (best.score < config.searchPreloadMinScore || best.score < top / 2) continue
      val loaded = appHits.filter { it.score >= best.score / 2 }.take(config.searchPreload)
      // La seconda app entra solo per parole sue: il suo strumento migliore dev'essere trovato da una parola che la prima non
      // ha usato. Trovata dalle stesse parole della prima, la domanda nomina una cosa sola.
      if (taken > 0 && best.matched.none { it !in words }) continue
      chosen += loaded.map { it.tool.name }
      loaded.forEach { words += it.matched }
      taken++
    }
    if (chosen.isNotEmpty()) loadTools(conversation, chosen)
  }

  /** Mette in coda (o riporta in coda) dei tool caricati uno per uno, entro il tetto della conversazione. */
  private fun loadTools(conversation: Conversation, names: List<String>) {
    names.forEach { name ->
      conversation.loadedTools.remove(name)
      conversation.loadedTools.add(name)
    }
    while (conversation.loadedTools.size > config.maxSearchedTools.coerceAtLeast(1)) {
      conversation.loadedTools.remove(conversation.loadedTools.first())
    }
  }

  /** Da dove viene un tool, per la riga di `cerca_strumenti`: la sua app (la categoria) o il suo gruppo. */
  private fun originOf(tool: AiTool<C>): String = tool.group.categoryOrNull()?.label ?: tool.group.id

  /**
   * Gli schemi di una domanda che comincia (4.0, F9.10c): quelli di [next] che la domanda prima aveva gia' mandato, nel suo
   * ordine ([Conversation.lastToolNames]), poi i nuovi in coda. Fra due domande il prefisso resta quello di prima finche'
   * gli strumenti sono gli stessi; uno che cambia descrizione si rimanda com'e' adesso. Dalla F9.10e uno strumento dell'app
   * che non e' piu' fra quelli aperti resta lo stesso ([stillOffered]), fino al tetto [AiOrchestratorConfig.maxLoadedTools].
   */
  private fun continued(previousNames: List<String>, next: List<ToolSpec>, input: AskInput<C>): List<ToolSpec> {
    val byName = next.associateBy { it.name }
    // F9.10e: con la storia lunga dietro gli schemi, ogni schema che esce fa rileggere tutta la conversazione. Uno strumento
    // dell'app gia' mandato resta, anche se e' uscito dal tetto dei tool cercati della conversazione (maxSearchedTools), ed
    // e' chiamabile; esce se l'app non ce l'ha piu' o se le azioni sono spente. I built-in che non servono piu' escono.
    val kept = previousNames.mapNotNull { name -> byName[name] ?: stillOffered(name, input) }
    val keptNames = kept.mapTo(HashSet()) { it.name }
    val all = kept + next.filter { it.name !in keptNames }
    if (all.size <= config.maxLoadedTools + ToolRegistry.BUILT_IN.size) return all
    // Oltre il tetto degli strumenti aperti l'elenco si ricompone senza quelli usciti: la cache riparte da li', una volta.
    val current = kept.filter { it.name in byName }
    val currentNames = current.mapTo(HashSet()) { it.name }
    return current + next.filter { it.name !in currentNames }
  }

  /** Lo schema di uno strumento dell'app che la domanda prima aveva mandato, se si puo' ancora offrire (4.0, F9.10e). */
  private fun stillOffered(name: String, input: AskInput<C>): ToolSpec? =
    registry.find(name)?.takeIf { input.actionsEnabled || it.group != registry.actionGroup }?.spec

  /**
   * Dentro una domanda, finche' risponde lo stesso modello (4.0, F9.10c): ogni schema gia' mandato resta al suo posto, e i
   * nuovi di [next] vanno in coda. Uno schema che [next] non ha piu' resta com'era (e resta chiamabile); uno che [next]
   * ha cambiato (l'elenco di `apri_sottocategoria` dopo un'apertura) si rimanda aggiornato, al suo posto.
   */
  private fun grown(previous: List<ToolSpec>, next: List<ToolSpec>): List<ToolSpec> {
    val byName = next.associateBy { it.name }
    val names = previous.mapTo(HashSet()) { it.name }
    return previous.map { byName[it.name] ?: it } + next.filter { it.name !in names }
  }

  /**
   * La chiave della cache di una conversazione (4.0, F9.10c), uguale per tutte le sue domande: OpenRouter la usa come
   * `session_id` per tenere la conversazione sullo stesso fornitore, e quindi sulla sua cache. Non dice niente della
   * conversazione: e' l'impronta del suo id.
   */
  private fun cacheKeyOf(conversation: Conversation): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256").digest("fluid-engine:conversation:${conversation.id}".toByteArray())
    return "fe-" + digest.take(12).joinToString("") { "%02x".format(it) }
  }

  private fun legacyHistoryBudget(provider: ProviderId): Int = if (provider == ProviderId.GROQ) config.historyBudgetGroq else config.historyBudgetOther

  /**
   * Quanta storia puo' entrare (4.0, F9.10e): la parte della finestra del modello di questo livello
   * ([AiOrchestratorConfig.historyWindowShare]), sotto il tetto del servizio; senza la finestra nel catalogo, il tetto.
   */
  private fun historyBudget(ready: ReadyProvider, tier: ModelTier): Int {
    val cap = legacyHistoryBudget(ready.provider.id)
    val window = ready.catalogue?.chat(ready.model(tier))?.contextWindow?.takeIf { it > 0 } ?: return cap
    return minOf(cap, (window * config.historyWindowShare).toInt())
  }

  /**
   * F9.13: il tetto della storia **meno i gettoni del file** della domanda ([AskInput.fileTokens]), ma mai sotto
   * [AiOrchestratorConfig.historyMinTokens]: con un file grande la storia si riassume prima, e una richiesta non sfora.
   */
  private fun historyBudget(ready: ReadyProvider, tier: ModelTier, fileTokens: Int): Int {
    val budget = historyBudget(ready, tier)
    if (fileTokens <= 0) return budget
    return (budget - fileTokens).coerceAtLeast(config.historyMinTokens)
  }

  /**
   * Il riassunto degli scambi da [from] a [to] (4.0, F9.10e), insieme a quello di prima: una chiamata sola, col modello di
   * [AiOrchestratorConfig.historySummaryTier] dello stesso servizio. Conta fra le chiamate della domanda. Se non riesce
   * (un limite, la rete, una risposta vuota) il riassunto lo mette insieme l'engine, e la domanda va avanti lo stesso.
   */
  private suspend fun summarize(input: AskInput<C>, attempt: Attempt, conversation: Conversation, from: Int, to: Int): Pair<HistorySummary, Usage?> {
    val previous = conversation.summary?.takeIf { from > 0 }?.text
    val folded = conversation.exchanges.subList(from, to).toList()
    val ready = attempt.provider
    val tier = config.historySummaryTier
    // F9.10j: il modello del riassunto sparito in questa sessione non si richiama; senza riserva lo scrive l'engine.
    val model = serviceModel(ready, tier, attempt)
    val started = clock()
    var usage: Usage? = null
    val written = if (model == null) null else try {
      val turn = ready.provider.complete(
        ChatRequest(
          model = model,
          messages = listOf(
            Message.System(AiPrompts.summarizer(input.language, (config.historySummaryTokens * 0.6).toInt())),
            Message.User(HistoryCompactor.transcript(previous, folded, input.language)),
          ),
          reasoning = ReasoningLevel.NONE,
          maxOutputTokens = config.historySummaryTokens,
        ),
      )
      usage = turn.usage
      usageEvent(attempt, input, ready, model, tier, started, turn.usage, turn.rateLimit, servedModel = turn.servedModel)
      turn.message.text?.trim()?.takeIf { it.isNotEmpty() && turn.message.toolCalls.isEmpty() }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Throwable) {
      usageEvent(attempt, input, ready, model, tier, started, null, (e as? AiError.RateLimited)?.rateLimit ?: RateLimitInfo.EMPTY, e as? AiError)
      if (e is AiError.BadRequest && e.reason == BadReason.MODEL_UNAVAILABLE) modelGone(input, attempt, ready, tier, model)
      null
    }
    return historySummary(previous, folded, to, input.language, written) to usage
  }

  private fun historySummary(
    previous: String?,
    folded: List<Exchange>,
    to: Int,
    language: String,
    written: String? = null,
  ): HistorySummary {
    val last = folded.last()
    val text = written ?: HistoryCompactor.digest(previous, folded, language = language)
    return HistorySummary(text, to, last.atMillis, last.question, byModel = written != null)
  }

  /**
   * Lo scambio com'e' partito, per [Exchange.messages] (4.0, F9.10e): i messaggi della domanda dall'ultima richiesta (la
   * domanda col suo contesto, le chiamate, i risultati come li ha letti il modello), con gli allegati portati dai tool
   * ridotti alla loro riga (come nel traffico tool di sempre), e la risposta come l'ha scritta il modello. La frase del giro
   * forzato non c'e': non era una domanda dell'utente.
   */
  private fun sentTurn(sent: List<Message>, userTurn: UserTurn, answer: String, untrusted: FluidUntrusted? = null): List<Message> = buildList {
    sent.forEachIndexed { index, message ->
      add(
        when {
          index == 0 && !config.historyKeepsTurnContext -> Message.User(userTurn.bare)
          // F8.123d: nel blocco di un file gia' letto la nota dice "gia' letto", non "segue".
          index > 0 && message is Message.User && message.hasBinaryParts ->
            Message.User("${untrusted?.let { message.text.replace(FluidUntrusted.FileFollows, FluidUntrusted.FileRead) } ?: message.text} (contenuto già letto)")
          else -> message
        },
      )
    }
    add(Message.Assistant(text = answer))
  }

  private fun reasoningFor(level: ThinkingLevel, final: Boolean): ReasoningLevel = when (level) {
    ThinkingLevel.LOW -> if (final) ReasoningLevel.NONE else ReasoningLevel.LOW
    ThinkingLevel.MEDIUM -> if (final) ReasoningLevel.NONE else ReasoningLevel.MEDIUM
    ThinkingLevel.HIGH -> if (final) ReasoningLevel.LOW else ReasoningLevel.HIGH
  }

  private fun statusKeyFor(calls: List<ToolCall>): String {
    val first = calls.firstOrNull() ?: return "thinking"
    if (first.name == ToolRegistry.DEEP_MODEL) return "deep_model"
    if (first.name == ToolRegistry.MORE_TOOLS || first.name == ToolRegistry.OPEN_CATEGORY || first.name == ToolRegistry.OPEN_GROUP || first.name == ToolRegistry.SEARCH_TOOLS) return "more_tools"
    return registry.find(first.name)?.group?.statusKey ?: "thinking"
  }

  /** Le parti grezze appartengono al modello che le ha scritte: cambiando modello si buttano. */
  private fun neutralize(messages: MutableList<Message>) {
    for (index in messages.indices) {
      val message = messages[index]
      if (message is Message.Assistant && message.raw != null) messages[index] = message.copy(raw = null, rawProvider = null)
    }
  }

  /**
   * Una chiamata a un fornitore e' finita (bene o male): si conta nella domanda ([Attempt.calls], 4.0 F9.10a) e, se l'app
   * lo vuole, diventa un [AiUsageEvent]. Ogni chiamata passa di qui una volta sola.
   */
  private fun usageEvent(
    attempt: Attempt,
    input: AskInput<C>,
    ready: ReadyProvider,
    model: String,
    tier: ModelTier,
    startedAt: Long,
    usage: Usage?,
    rateLimit: RateLimitInfo,
    error: AiError? = null,
    firstDeltaMillis: Long? = null,
    /** Il modello che il servizio dice di aver usato (4.0, F9.10j); va nell'evento solo se e' un altro da [model]. */
    servedModel: String? = null,
  ) {
    attempt.calls++
    val sink = usageSink ?: return
    sink.onTurn(
      AiUsageEvent(
        atMillis = startedAt,
        conversationId = input.conversation.id,
        provider = ready.provider.id,
        model = model,
        tier = tier,
        usage = usage,
        rateLimit = rateLimit,
        durationMillis = clock() - startedAt,
        error = error,
        firstDeltaMillis = firstDeltaMillis,
        servedModel = servedModel?.takeIf { it != model },
      ),
    )
  }

  private suspend fun classifyWithFailover(
    input: AskInput<C>,
    attempt: Attempt,
    budget: TimeBudget,
    state: MutableStateFlow<AssistantState>,
    conversation: Conversation,
    /** Dove segnare il modello del router quando ha risposto davvero: quello chiesto, e quello che il servizio dice di aver usato. */
    used: (ProviderId, ModelTier, String, String?) -> Unit,
  ): RouterVerdict {
    while (true) {
      val ready = attempt.provider
      // Dopo un cambio di fornitore il router di quello nuovo puo' essere sparito anche lui (4.0, F9.10j).
      val model = serviceModel(ready, ModelTier.ROUTER, attempt) ?: return RouterVerdict(router.fallback(conversation.lastGroups + input.routerHint))
      val started = clock()
      try {
        val (verdict, turn) = router.classifyWithTurn(
          provider = ready.provider,
          model = model,
          question = input.question,
          previousQuestion = conversation.exchanges.lastOrNull()?.question,
          previousGroups = conversation.lastGroups,
          language = input.language,
          actionsEnabled = input.actionsEnabled,
          hint = input.routerHint,
          loadedCategories = conversation.loadedCategories.toSet(),
        )
        usageEvent(attempt, input, ready, model, ModelTier.ROUTER, started, turn.usage, turn.rateLimit, servedModel = turn.servedModel)
        used(ready.provider.id, ModelTier.ROUTER, model, turn.servedModel)
        return verdict
      } catch (e: CancellationException) {
        throw e
      } catch (e: AiError.Unauthorized) {
        usageEvent(attempt, input, ready, model, ModelTier.ROUTER, started, null, RateLimitInfo.EMPTY, e)
        throw AssistantFailure(FailureKind.UNAUTHORIZED, e, provider = ready.provider.id, switches = attempt.switches.toList())
      } catch (e: AiError.BadRequest) {
        usageEvent(attempt, input, ready, model, ModelTier.ROUTER, started, null, RateLimitInfo.EMPTY, e)
        // Un 400 del router riguarda il suo modello, non la chat dello stesso provider: nessun
        // cambio di provider per lui (2.8.0), il ripiego del router c'e' gia'. Un modello sparito
        // pero' si dice all'app, che lo toglie dalle scelte, e dalla 4.0 (F9.10j) l'engine se lo
        // ricorda: le domande dopo non lo richiamano.
        if (e.reason == BadReason.MODEL_UNAVAILABLE) modelGone(input, attempt, ready, ModelTier.ROUTER, model)
        return RouterVerdict(router.fallback(conversation.lastGroups + input.routerHint))
      } catch (e: Throwable) {
        usageEvent(attempt, input, ready, model, ModelTier.ROUTER, started, null, (e as? AiError.RateLimited)?.rateLimit ?: RateLimitInfo.EMPTY, e as? AiError)
        // Lo stadio 1 non fa fallire la domanda: si prova il prossimo provider (mai col servizio
        // fissato: un'attesa o un fallimento qui valgono come "nessun verdetto"), poi il ripiego.
        val decision = failover.decide(e, ready.provider.id, remaining(input, attempt), attempt.waits, attempt.retries, budget.remainingMillis, pinned = input.pinProvider)
        when (decision) {
          is FailoverDecision.Switch -> {
            switchTo(input, attempt, decision.to, state, SwitchReason.of(e) ?: SwitchReason.SERVER)
            if (attempt.provider.provider.id == ProviderId.OPENROUTER) {
              return if (registry.hierarchical) RouterVerdict(input.routerHint) else RouterVerdict(allGroups(input))
            }
          }
          is FailoverDecision.RetrySame -> attempt.retries++
          else -> return RouterVerdict(router.fallback(conversation.lastGroups + input.routerHint))
        }
      }
    }
  }

  /**
   * Il modello con cui chiamare [ready] per un lavoro di servizio — il router, il riassunto della storia — al livello [tier]
   * (4.0, F9.10j). E' il suo ([ReadyProvider.model]) se il fornitore non l'ha detto sparito in questa sessione
   * ([AiDiagnosticsLog.unavailableModels]). Se l'ha detto: per il router la riserva ([routerReserve]); per gli altri
   * livelli, o senza riserva, null, e il lavoro si salta (il ripiego del router, il riassunto scritto dall'engine). Il
   * modello saltato va nel registro della domanda.
   */
  private fun serviceModel(ready: ReadyProvider, tier: ModelTier, attempt: Attempt): String? {
    val own = ready.model(tier)
    if (!diagnostics.isUnavailable(ready.provider.id, own)) return own
    val reserve = if (tier == ModelTier.ROUTER) routerReserve(ready, own) else null
    attempt.noteGone(ModelGone(ready.provider.id, tier, own, reserve, discovered = false))
    return reserve
  }

  /**
   * Chi fa il router al posto di [gone] (4.0, F9.10j): il router di serie dell'engine per quel fornitore
   * ([AiDefaults.classifierModel]), se e' un altro modello, non e' sparito anche lui e il catalogo lo elenca (o il catalogo
   * non c'e'). Non la chat: il router serve a risparmiare, e su Groq la chat che fa anche da router consuma la sua quota
   * (i limiti sono per modello); il ripiego del router costa zero chiamate.
   */
  private fun routerReserve(ready: ReadyProvider, gone: String): String? {
    val id = ready.provider.id
    val reserve = AiDefaults.classifierModel(id) ?: return null
    val listed = ready.catalogue?.let { it.chat(reserve) != null } ?: true
    return reserve.takeIf { it != gone && listed && !diagnostics.isUnavailable(id, it) }
  }

  /**
   * Il fornitore ha detto che [model] non c'e' piu' (4.0, F9.10j): lo sa l'app ([AskInput.onModelUnavailable], come
   * prima), lo ricorda la sessione ([AiDiagnosticsLog.markUnavailable]) e lo scrive il registro della domanda, con chi
   * prendera' il suo posto. La domanda di adesso va avanti col ripiego, senza riprovare: le domande dopo no.
   */
  private fun modelGone(input: AskInput<C>, attempt: Attempt, ready: ReadyProvider, tier: ModelTier, model: String) {
    input.onModelUnavailable(ready.provider.id, model)
    diagnostics.markUnavailable(ready.provider.id, model)
    attempt.noteGone(ModelGone(ready.provider.id, tier, model, if (tier == ModelTier.ROUTER) routerReserve(ready, model) else null, discovered = true))
  }

  /**
   * I provider della domanda come li vede l'orchestratore: senza il modello profondo se
   * [AiOrchestratorConfig.deepTierEnabled] e' falso, cosi' `model(DEEP)` e' la chat e nessuno dei
   * controlli sul livello ha niente da guadagnare. Quelli dell'app non si toccano.
   */
  private fun providersOf(input: AskInput<C>): List<ReadyProvider> =
    if (config.deepTierEnabled) input.providers else input.providers.map { if (it.deepModel == null) it else it.copy(deepModel = null) }

  private fun remaining(input: AskInput<C>, attempt: Attempt): List<ProviderId> {
    val order = providersOf(input).map { it.provider.id }
    val index = order.indexOf(attempt.provider.provider.id)
    return if (index < 0) order else order.drop(index + 1)
  }

  private fun switchTo(input: AskInput<C>, attempt: Attempt, to: ProviderId, state: MutableStateFlow<AssistantState>, reason: SwitchReason) {
    val next = providersOf(input).first { it.provider.id == to }
    val from = attempt.provider.provider.id
    state.value = AssistantState.SwitchingProvider(input.question, from, to, reason)
    attempt.switched += to
    attempt.switches += ProviderSwitch(from, to, reason)
    attempt.provider = next
    attempt.retries = 0
    attempt.trims = 0
    attempt.emptyRetries = 0
    attempt.corrections = 0
  }

  /**
   * Un giro con il suo failover: gli errori passano da [FailoverPolicy.decide], e dalla 2.8.0 anche
   * una risposta finale vuota ([FailoverPolicy.decideEmpty]) — un giro che chiude senza tool call
   * e senza una parola non torna mai come risposta. [messages] e' la conversazione della domanda,
   * che [trim] puo' riscrivere al suo posto quando la richiesta non ci sta; [forceFinal] dice se e'
   * il giro senza strumenti, dove una tool call non vale come risposta.
   */
  private suspend fun runTurnWithFailover(
    input: AskInput<C>,
    attempt: Attempt,
    budget: TimeBudget,
    state: MutableStateFlow<AssistantState>,
    request: ChatRequest,
    messages: List<Message>,
    startTier: ModelTier,
    forceFinal: Boolean,
    trim: () -> Unit,
    /** R39 · P-94: la sequenza del ragionamento della domanda, che i pensieri di questo giro fanno crescere. */
    trail: ReasoningTrail,
    /** F9.12: il router di modelli da cui viene il modello di [request], tenuto per la domanda; null se non e' tenuto. */
    routedFrom: String? = null,
    /** F9.12: chiamata quando il modello tenuto si lascia e il giro torna al router. */
    onUnkept: () -> Unit = {},
    onWaited: (Int) -> Unit,
  ): TurnOutcome {
    var current = request
    var tier = startTier
    var backToRouter = routedFrom
    // F8.123c: con il segno di una domanda non fidata, i file tolti dalla storia restano nel loro blocco.
    val mark = FluidUntrusted.current()
    // Quanti messaggi di [current] vengono da [messages]: il resto (il prompt del giro forzato) si
    // riattacca in coda a ogni riscrittura.
    var baseSize = messages.size
    // La correzione dopo un tool_use_failed (F9.10g): vale per la riprova di questo giro, non per un altro provider.
    var correction: Message? = null
    fun extras(): List<Message> = current.messages.drop(baseSize).filterNot { it === correction }

    /**
     * [messages] piu' [extra] per il provider e il livello di adesso: le parti grezze scritte da un
     * altro provider si buttano, gli allegati che il modello non regge diventano una riga.
     */
    fun rewritten(extra: List<Message>): List<Message> {
      val own = attempt.provider.provider.id
      val capabilities = capabilities(attempt.provider, tier)
      val neutral = messages.map { if (it is Message.Assistant && it.rawProvider != null && it.rawProvider != own) it.copy(raw = null, rawProvider = null) else it }
      return fit(neutral, capabilities, input.language, mark) + fit(extra, capabilities, input.language, mark)
    }

    fun switchProvider(to: ProviderId, reason: SwitchReason) {
      val extra = extras()
      correction = null
      switchTo(input, attempt, to, state, reason)
      tier = tierAfterSwitch(input, attempt.provider, tier, messages)
      // La stessa conversazione, riscritta per il nuovo provider. Tetto di uscita e ragionamento
      // tornano quelli del giro: una riprova dopo una risposta vuota li aveva adattati al modello
      // di prima, non a questo.
      val onOpenRouter = attempt.provider.provider.id == ProviderId.OPENROUTER
      current = current.copy(
        model = attempt.provider.model(tier),
        messages = rewritten(extra),
        tools = if (onOpenRouter && !registry.hierarchical && current.tools.isNotEmpty()) specsFor(allGroups(input), input) else current.tools,
        maxOutputTokens = request.maxOutputTokens,
        reasoning = request.reasoning,
        readTimeoutMillis = config.readTimeoutFor(tier, request.reasoning, budget.remainingMillis),
        reasoningMaxTokens = reasoningReserve(attempt.provider, attempt.provider.model(tier), request.reasoning, request.maxOutputTokens),
      )
    }

    while (true) {
      val started = clock()
      val outcome: TurnOutcome? = try {
        runTurn(attempt, attempt.provider, current, input, state, tier, started, trail)
      } catch (e: CancellationException) {
        throw e
      } catch (e: AssistantFailure) {
        throw e
      } catch (e: Throwable) {
        usageEvent(attempt, input, attempt.provider, current.model, tier, started, null, (e as? AiError.RateLimited)?.rateLimit ?: RateLimitInfo.EMPTY, e as? AiError)
        // F9.12: il modello tenuto dietro il router e' al limite o sparito. Non e' una scelta dell'app (lei ha scelto il router):
        // il giro torna al router, una volta, e ne sceglie un altro. Niente avviso all'app e niente failover.
        val router = backToRouter
        if (router != null && current.model != router &&
          (e is AiError.RateLimited || (e is AiError.BadRequest && e.reason == BadReason.MODEL_UNAVAILABLE))
        ) {
          backToRouter = null
          onUnkept()
          current = current.copy(model = router, reasoningMaxTokens = reasoningReserve(attempt.provider, router, current.reasoning, request.maxOutputTokens))
          continue
        }
        if (e is AiError.BadRequest && e.reason == BadReason.MODEL_UNAVAILABLE) input.onModelUnavailable(attempt.provider.provider.id, current.model)
        // F9.10g: un tool_use_failed torna al modello come errore da correggere. La riprova (quella che prima partiva
        // identica) porta in coda la frase del servizio e la chiamata sbagliata; il conto delle riprove e' lo stesso.
        if (e is AiError.BadRequest && e.reason == BadReason.TOOL_USE_FAILED && attempt.corrections < config.toolCallCorrections &&
          attempt.retries < 1 && budget.remainingMillis > FailoverPolicy.RETRY_MIN_BUDGET_MILLIS
        ) {
          attempt.corrections++
          attempt.retries++
          val note = Message.User(AiPrompts.toolCallRejected(input.language, e.providerMessage ?: e.message.orEmpty(), e.failedGeneration))
          current = current.copy(messages = current.messages.filterNot { it === correction } + note)
          correction = note
          continue
        }
        val decision = failover.decide(
          e,
          attempt.provider.provider.id,
          remaining(input, attempt),
          attempt.waits,
          attempt.retries,
          budget.remainingMillis,
          pinned = input.pinProvider,
          trimsDone = attempt.trims,
        )
        when (decision) {
          is FailoverDecision.Wait -> {
            attempt.waits++
            onWaited(decision.seconds)
            var left = decision.seconds
            while (left > 0) {
              state.value = AssistantState.WaitingRateLimit(input.question, attempt.provider.provider.id, left)
              delay(1_000)
              left--
            }
          }
          is FailoverDecision.Switch -> switchProvider(decision.to, SwitchReason.of(e) ?: SwitchReason.BAD_REQUEST)
          FailoverDecision.RetrySame -> {
            attempt.retries++
            delay(1_500)
          }
          FailoverDecision.TrimAndRetry -> {
            attempt.trims++
            val extra = extras()
            correction = null
            trim()
            baseSize = messages.size
            current = current.copy(messages = rewritten(extra))
          }
          is FailoverDecision.Fail -> throw AssistantFailure(
            decision.kind,
            e as? AiError,
            decision.retryAfterSec,
            provider = attempt.provider.provider.id,
            reason = SwitchReason.of(e),
            switches = attempt.switches.toList(),
          )
        }
        null
      }
      if (outcome == null) continue

      // Una risposta finale vuota non e' mai un successo (2.8.0): prima diventava una bolla vuota
      // salvata come DONE, tranne sul giro forzato.
      val final = outcome.calls.isEmpty() || forceFinal
      if (!final || !outcome.text.isNullOrBlank()) {
        attempt.emptyRetries = 0
        return outcome
      }
      val decision = failover.decideEmpty(outcome.finish, attempt.provider.provider.id, remaining(input, attempt), attempt.emptyRetries, budget.remainingMillis, pinned = input.pinProvider)
      when (decision) {
        FailoverDecision.RetrySame -> {
          attempt.emptyRetries++
          current = retryAfterEmpty(current, outcome.finish, attempt.provider)
        }
        is FailoverDecision.Switch -> switchProvider(decision.to, SwitchReason.EMPTY_ANSWER)
        is FailoverDecision.Fail -> {
          // Sul giro forzato dal budget il vuoto e' il tempo che e' finito, come prima della 2.8.0.
          val kind = if (decision.kind == FailureKind.PROVIDER && forceFinal && budget.forceFinal) FailureKind.TIMEOUT else decision.kind
          throw AssistantFailure(
            kind,
            null,
            provider = attempt.provider.provider.id,
            reason = if (kind == FailureKind.BLOCKED) null else SwitchReason.EMPTY_ANSWER,
            switches = attempt.switches.toList(),
          )
        }
        is FailoverDecision.Wait, FailoverDecision.TrimAndRetry -> error("decideEmpty non aspetta e non accorcia")
      }
    }
  }

  /**
   * La riprova di una risposta vuota (2.8.0). Con la fine `LENGTH` il modello ha speso tutti i token
   * a pensare (su Gemini il thinking conta nel tetto di uscita): si triplica il tetto, fin dove il
   * catalogo dice che il modello arriva; se non si puo' salire, si pensa meno. Con `OTHER` (la
   * chiamata malformata di Gemini) o `STOP` la stessa richiesta: e' un'estrazione andata male.
   */
  private fun retryAfterEmpty(request: ChatRequest, finish: FinishReason, ready: ReadyProvider): ChatRequest {
    // F9.10c: al giro forzato gli schemi restano (per la cache), con tool_choice none. Un modello che chiama lo stesso
    // riprova senza schemi: li' non puo' che scrivere.
    if (request.toolChoice == ToolChoice.None && request.tools.isNotEmpty() && finish == FinishReason.TOOL_CALLS) return request.copy(tools = emptyList())
    if (finish != FinishReason.LENGTH) return request
    val tokens = request.maxOutputTokens ?: config.maxOutputTokens
    val ceiling = ready.catalogue?.chat(request.model)?.maxOutputTokens
    val raised = (tokens * 3).let { if (ceiling != null) minOf(it, ceiling) else it }
    return when {
      raised > tokens -> request.copy(maxOutputTokens = raised, reasoningMaxTokens = reasoningReserve(ready, request.model, request.reasoning, raised))
      request.reasoning != ReasoningLevel.NONE -> {
        val lower = if (request.reasoning == ReasoningLevel.LOW) ReasoningLevel.NONE else ReasoningLevel.LOW
        request.copy(reasoning = lower, reasoningMaxTokens = reasoningReserve(ready, request.model, lower, tokens))
      }
      else -> request
    }
  }

  /**
   * Il posto per il ragionamento sopra la risposta (4.0, F9.10d): [AiOrchestratorConfig.reasoningOutputTokens] per il
   * livello, dentro il tetto d'uscita del modello quando il catalogo lo dice. Null = niente posto (nessun ragionamento, o
   * nel tetto del modello non ci sta).
   */
  private fun reasoningReserve(ready: ReadyProvider, model: String, reasoning: ReasoningLevel, answer: Int?): Int? {
    val wanted = config.reasoningOutputTokens[reasoning]?.takeIf { it > 0 } ?: return null
    val ceiling = ready.catalogue?.chat(model)?.maxOutputTokens ?: return wanted
    return minOf(wanted, ceiling - (answer ?: 0)).takeIf { it > 0 }
  }

  /**
   * Il livello con cui la riserva riparte (1.29.0). Il profondo era una scelta sui modelli del
   * provider di prima — il router che lo giudicava necessario, i risultati lunghi, il tool
   * `modello_avanzato` — e sulla riserva il profondo e' il modello piu' grosso, quello che si trova
   * al limite per primo: ereditarlo alla cieca mandava ogni domanda complessa sul profondo di
   * OpenRouter, qualunque cosa avesse scelto l'utente. Quindi si riparte dalla chat, e le
   * escalation si rivalutano li' (i risultati lunghi e il tool si ripresentano da soli), tranne
   * quando il profondo serve per forza: l'app l'ha chiesto ([AskInput.deepRequested]), o nella
   * storia ci sono allegati che sulla riserva legge solo lui. Dalla chat non si scende comunque.
   */
  private fun tierAfterSwitch(input: AskInput<C>, next: ReadyProvider, tier: ModelTier, messages: List<Message>): ModelTier {
    if (tier != ModelTier.DEEP) return tier
    if (input.deepRequested) return ModelTier.DEEP
    val chat = next.capabilities(next.model(ModelTier.CHAT))
    val deep = next.capabilities(next.model(ModelTier.DEEP))
    val onlyDeepReads = messages.any { it is Message.User && it.hasBinaryParts && it.parts.any { part -> !chat.accepts(part) && deep.accepts(part) } }
    return if (onlyDeepReads) ModelTier.DEEP else ModelTier.CHAT
  }

  /**
   * Un giro in stream: testo (mostrato dopo 24 caratteri o 150 ms senza tool call), tool call, fine.
   * Se il flusso si spezza a meta' — la rete cade, il server chiude, un pezzo non si legge — dopo
   * aver gia' portato qualcosa, si rifa' lo stesso giro senza stream, una volta: costa una richiesta
   * e risparmia i minuti gia' spesi nei tool. Un rifiuto (chiave, 400) non si riprova.
   */
  private suspend fun runTurn(
    attempt: Attempt,
    ready: ReadyProvider,
    request: ChatRequest,
    input: AskInput<C>,
    state: MutableStateFlow<AssistantState>,
    tier: ModelTier,
    startedAt: Long,
    trail: ReasoningTrail,
  ): TurnOutcome {
    // R39 · P-94: ogni chiamata e' un giro nuovo dei pensieri, anche una riprova o un altro servizio.
    trail.breakRound()
    fun working() = AssistantState.Working.thinking(input.question, 0, config.maxRounds, ready.provider.id, tier, trail.steps())
    // Quando la sequenza e' stata mostrata l'ultima volta: i pensieri aggiornano lo stato al piu' ogni THOUGHT_PUBLISH_MILLIS.
    var thoughtShownAt: Long? = null
    val assembler = ToolCallAssembler()
    val text = StringBuilder()
    var firstTextAt = 0L
    var published = false
    var raw: JsonElement? = null
    var finish: ChatDelta.Finish? = null
    // F9.10a: il primo pezzo dello stream (quanto ha riletto il fornitore) e il primo testo mostrato (quanto ha aspettato l'utente).
    var firstDeltaAt: Long? = null
    var shownAt: Long? = null
    try {
      ready.provider.stream(request).collect { delta ->
        if (firstDeltaAt == null && delta !is ChatDelta.Finish) firstDeltaAt = clock()
        when (delta) {
          is ChatDelta.Text -> {
            if (text.isEmpty()) firstTextAt = clock()
            text.append(delta.text)
            if (assembler.isEmpty && (text.length >= config.publishMinChars || clock() - firstTextAt >= config.publishMinMillis)) {
              published = true
              if (shownAt == null) shownAt = clock()
              state.value = AssistantState.Answering(input.question, text.toString(), ready.provider.id, tier)
            }
          }
          is ChatDelta.ToolCallPart -> {
            assembler.add(delta)
            if (published) {
              // Il testo era un preambolo ("controllo..."): torna il lavoro, non la risposta.
              published = false
              shownAt = null
              state.value = working()
            }
          }
          is ChatDelta.Thinking -> {
            // R39 · P-94: il pensiero va nella sequenza, mai nel testo. Si mostra mentre si pensa (non sopra una risposta
            // gia' in arrivo), al piu' ogni THOUGHT_PUBLISH_MILLIS: uno stream manda decine di pezzi al secondo.
            trail.think(delta.text)
            val now = clock()
            if (!published && (thoughtShownAt.let { it == null || now - it >= THOUGHT_PUBLISH_MILLIS })) {
              thoughtShownAt = now
              state.value = working()
            }
          }
          is ChatDelta.Raw -> raw = delta.raw
          is ChatDelta.Finish -> finish = delta
        }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: AiError) {
      if (e is AiError.Parse && e.cause is UnconfirmedSseEnd) throw e
      val brokenMidway = (text.isNotEmpty() || !assembler.isEmpty) &&
        (e is AiError.Network || e is AiError.Timeout || e is AiError.Server || e is AiError.Parse)
      if (!brokenMidway) throw e
      usageEvent(attempt, input, ready, request.model, tier, startedAt, null, RateLimitInfo.EMPTY, e, firstDeltaAt?.let { it - startedAt })
      trail.breakRound()
      state.value = working()
      val retryStarted = clock()
      val turn = ready.provider.complete(request)
      usageEvent(attempt, input, ready, request.model, tier, retryStarted, turn.usage, turn.rateLimit, servedModel = turn.servedModel)
      val message = turn.message
      val fullText = message.text?.takeIf { it.isNotBlank() }
      val incomplete = message.toolCalls.isNotEmpty() &&
        (turn.finishReason == FinishReason.BLOCKED ||
          (turn.finishReason == FinishReason.LENGTH && request.toolChoice != ToolChoice.None))
      var retryShownAt: Long? = null
      if (!incomplete && message.toolCalls.isEmpty() && fullText != null) {
        retryShownAt = clock()
        state.value = AssistantState.Answering(input.question, fullText, ready.provider.id, tier)
      }
      return TurnOutcome(
        text = if (incomplete) null else fullText,
        calls = if (incomplete) emptyList() else message.toolCalls,
        raw = if (incomplete) null else message.raw,
        usage = turn.usage,
        rateLimit = turn.rateLimit,
        finish = turn.finishReason,
        tier = tier,
        model = request.model,
        shownAt = retryShownAt,
        served = turn.servedModel,
      )
    }
    val calls = assembler.build()
    val finishReason = finish?.reason ?: if (calls.isNotEmpty()) FinishReason.TOOL_CALLS else FinishReason.STOP
    // R39.5 · A3: le chiamate arrivate in un giro dichiarato tagliato (`LENGTH`, fuori dal giro forzato
    // `ToolChoice.None` dove gli strumenti non partono mai), bloccato (`BLOCKED`) o in errore esplicito
    // (`MALFORMED_FUNCTION_CALL` / `MALFORMED_RESPONSE` di Gemini) si scartano insieme all'eventuale preambolo prima
    // di qualunque preparazione o esecuzione di strumenti, cosi' il giro passa da `decideEmpty` / `retryAfterEmpty`.
    // Un valore di fine sconosciuto mappato in `FinishReason.OTHER` (senza `declaredError`) continua a passare.
    val incomplete = finish?.declaredError == true ||
      (calls.isNotEmpty() && (finishReason == FinishReason.BLOCKED ||
        (finishReason == FinishReason.LENGTH && request.toolChoice != ToolChoice.None)))
    if (incomplete) {
      if (published) {
        published = false
        shownAt = null
        state.value = working()
      }
    } else if (calls.isEmpty() && text.isNotEmpty() && !published) {
      if (shownAt == null) shownAt = clock()
      state.value = AssistantState.Answering(input.question, text.toString(), ready.provider.id, tier)
    }
    usageEvent(attempt, input, ready, request.model, tier, startedAt, finish?.usage, finish?.rateLimit ?: RateLimitInfo.EMPTY, firstDeltaMillis = firstDeltaAt?.let { it - startedAt }, servedModel = finish?.servedModel)
    return TurnOutcome(
      text = if (incomplete) null else text.toString().takeIf { it.isNotBlank() },
      calls = if (incomplete) emptyList() else calls,
      raw = if (incomplete) null else raw,
      usage = finish?.usage,
      rateLimit = finish?.rateLimit ?: RateLimitInfo.EMPTY,
      finish = finishReason,
      tier = tier,
      model = request.model,
      shownAt = if (incomplete) null else shownAt.takeIf { calls.isEmpty() },
      served = finish?.servedModel,
    )
  }

  /** La finestra con cui l'utente puo' rispondere a una conferma: quella del cancello, se l'app l'ha dato. */
  val confirmationWindowMillis: Long get() = gate?.timeoutMillis ?: config.confirmationTimeoutMillis

  /**
   * Quanto aspetta l'orchestratore un tool prima di rispondere al modello "non ha risposto in
   * tempo" (3.0.0). Dipende dal tool, da quanto budget resta nella domanda e da quante conferme
   * stanno nel giro:
   *
   *  - un tool che **non** aspetta conferme ha il suo tempo di lavoro (`AiTool.timeoutMillis`, di
   *    serie quello del gruppo, poi [AiOrchestratorConfig.toolTimeoutMillis]), mai oltre quello che
   *    resta del budget meno cinque secondi, mai sotto i tre;
   *  - un tool che **aspetta** una conferma ([AiTool.awaitsConfirmation]) ha il tempo di lavoro piu'
   *    la finestra del cancello ([confirmationWindowMillis]) per ognuna delle [confirmationsInRound]
   *    conferme del giro (mai meno di una: sono in fila, e l'ultima aspetta le altre), e il tetto
   *    del budget lascia la riserva per scrivere la risposta ([AiOrchestratorConfig.finalReserveMillis]).
   *
   * Il tempo di lavoro e la finestra non si sommano a mano: e' per questo che un tool da 20 secondi
   * con una conferma da 60 non si puo' dichiarare sbagliato.
   */
  fun toolTimeoutMillis(tool: AiTool<C>, budgetRemainingMillis: Long, confirmationsInRound: Int = 1): Long {
    val work = tool.timeoutMillis ?: config.toolTimeoutMillis
    if (!tool.awaitsConfirmation) return minOf(work, (budgetRemainingMillis - 5_000).coerceAtLeast(3_000))
    val waiting = confirmationWindowMillis * confirmationsInRound.coerceAtLeast(1)
    return minOf(work + waiting, (budgetRemainingMillis - config.finalReserveMillis).coerceAtLeast(3_000))
  }

  private suspend fun executeParallel(
    calls: List<ToolCall>,
    ctx: C,
    budget: TimeBudget,
    traces: MutableList<ToolTrace>,
    /** Le risposte gia' decise per le chiamate built-in (aperture di gruppi e categorie). */
    decided: Map<String, ToolOutput>,
    input: AskInput<C>,
    /** Le letture gia' fatte in questa domanda (4.0, F9.10f): la memoria della domanda. */
    reads: MutableMap<ReadKey, ToolOutput> = HashMap(),
  ): List<ToolRun> = coroutineScope {
    val semaphore = Semaphore(config.parallelTools)
    // F8.123b (P-02, M-15): una domanda non fidata di Aria. Passano solo gli strumenti che l'ospite ha ammesso per nome
    // (le letture dell'app che chiede, dal catalogo filtrato) e che leggono.
    val untrusted = FluidUntrusted.current()
    // Le conferme dello stesso giro si mettono in fila nel cancello, una finestra per volta: chi e'
    // l'ultimo aspetta tante finestre quante sono le conferme che stanno insieme a lui. Ne
    // contano al piu' [AiOrchestratorConfig.parallelTools], perche' gli altri tool non sono ancora
    // partiti (il loro tempo comincia quando prendono il posto).
    val confirming = calls.count { call -> call.id !in decided && registry.find(call.name)?.awaitsConfirmation == true }
    val confirmationsInRound = minOf(confirming, config.parallelTools)
    // F9.10f: le letture identiche. Un giro con una scrittura non usa la memoria (i tool in parallelo non hanno un ordine),
    // e dopo di lui la memoria si svuota: la stessa lettura potrebbe dire altro.
    val writes = calls.any { call -> call.id !in decided && registry.find(call.name)?.let { !isRead(it) } == true }
    val keys = calls.map { call ->
      if (!config.reuseIdenticalReads || writes || call.id in decided) null
      else registry.find(call.name)?.takeIf { isRead(it) }?.let { ReadKey(call.name, call.arguments) }
    }
    // La prima di due letture identiche nello stesso giro parte; l'altra aspetta il suo risultato.
    val firstOfKey = HashMap<ReadKey, Int>()
    keys.forEachIndexed { index, key -> if (key != null && key !in reads) firstOfKey.putIfAbsent(key, index) }
    val jobs = calls.mapIndexed { index, call ->
      val key = keys[index]
      if (key != null && (key in reads || firstOfKey[key] != index)) return@mapIndexed null
      async(Dispatchers.IO) {
        semaphore.withPermit {
          val started = clock()
          var execution: ToolExecution? = null
          val output = decided[call.id] ?: if (call.name == ToolRegistry.DEEP_MODEL) {
            if (config.offerDeepTool) {
              builtIn("ok: dal prossimo passo rispondi tu, con il modello più capace; continua da dove sei, non ricominciare", escalate = true)
            } else {
              // F9.10f: il livello e' deciso prima del primo giro; un modello che chiama lo stesso il tool non cambia modello.
              builtIn("non serve: il modello per questa domanda è già scelto; continua tu, con quello che hai")
            }
          } else {
            val tool = registry.find(call.name)
            if (tool == null) {
              registry.refusalFor(call.name) ?: ToolOutput.error("strumento sconosciuto \"${call.name}\"")
            } else if (untrusted != null && !(untrusted.admits(call.name) && admitted(untrusted, tool) && isRead(tool))) {
              // Prima di qualunque cosa dello strumento (la conferma, la chiamata): l'ospite ferma la domanda.
              untrusted.refused(if (isRead(tool)) FluidUntrusted.Use.Tool else FluidUntrusted.Use.Action, call.name)
              ToolOutput.error(UntrustedToolText)
            } else if (input.strictToolExecution && ToolArgumentValidator.error(call.arguments, tool.parameters) != null) {
              ToolOutput.error(ToolArgumentValidator.error(call.arguments, tool.parameters)!!)
            } else {
              val timeout = toolTimeoutMillis(tool, budget.remainingMillis, confirmationsInRound)
              withTimeoutOrNull(timeout) {
                runCatching {
                  val prepared = input.prepareToolExecution(call)
                  execution = prepared
                  tool.run(call.arguments, ctx, prepared)
                }.getOrElse { e ->
                  if (e is CancellationException) throw e
                  ToolOutput.error(e.message ?: e::class.simpleName ?: "errore")
                }
              } ?: if (!input.strictToolExecution) ToolOutput.error("lo strumento non ha risposto in tempo") else ToolOutput("errore: lo strumento non ha risposto in tempo", result = dev.antigravity.fluidengine.ai.tools.ToolResultDetails(
                ToolOutcome.UNCERTAIN, error = dev.antigravity.fluidengine.ai.tools.ToolError("timeout", "Tool timed out; effect unverified"),
              ))
            }
          }
          input.onToolOutput(call, execution, output)
          val limited = output.copy(text = ToolText.limit(output.text, config.toolTextChars))
          ToolRun(call, limited) to trace(call, clock() - started, limited, input)
        }
      }
    }
    val ran = jobs.map { it?.await() }
    val outcomes = calls.mapIndexed { index, call ->
      ran[index] ?: run {
        // Dalla memoria della domanda: lo strumento non riparte, il modello riceve lo stesso risultato con una riga che lo dice.
        val key = keys[index]!!
        val previous = reads[key] ?: ran[firstOfKey.getValue(key)]!!.first.output
        val served = if (reusable(previous)) {
          previous.copy(text = ToolText.limit(AiPrompts.repeatedRead(input.language) + "\n" + previous.text, config.toolTextChars))
        } else {
          previous
        }
        ToolRun(call, served) to trace(call, 0L, served, input)
      }
    }
    if (writes) {
      reads.clear()
    } else {
      ran.forEachIndexed { index, run -> val key = keys[index]; if (run != null && key != null && reusable(run.first.output)) reads[key] = run.first.output }
    }
    outcomes.forEach { traces += it.second }
    outcomes.map { it.first }
  }

  private fun trace(call: ToolCall, millis: Long, limited: ToolOutput, input: AskInput<C>): ToolTrace = ToolTrace(
    call.name,
    millis,
    limited.result?.outcome?.takeIf { input.strictToolExecution }?.let { it == ToolOutcome.COMPLETED || it == ToolOutcome.ACCEPTED } ?: !limited.text.startsWith("errore"),
    limited.text.length,
    limited.result,
  )

  /** Uno strumento che legge e basta (4.0, F9.10f): la sua lettura identica si puo' servire dalla memoria della domanda. */
  private fun isRead(tool: AiTool<C>): Boolean = !tool.isAction && !tool.needsConfirmation && !tool.longRunning && tool.group != registry.actionGroup

  /**
   * F8.123c: [tool] e' proprio lo strumento ammesso dall'ospite (per identita'), o un involucro che lo dice
   * ([AiToolWrapper]), anche a piu' strati. Un involucro muto non passa.
   */
  private fun admitted(untrusted: FluidUntrusted, tool: AiTool<*>): Boolean {
    var current: AiTool<*>? = tool
    repeat(MaxWrapperDepth) {
      val t = current ?: return false
      if (untrusted.admitsTool(t)) return true
      current = (t as? AiToolWrapper)?.wrapped
    }
    return false
  }

  /** Un risultato che si puo' ridare uguale (4.0, F9.10f): riuscito, solo testo, senza escalation. */
  private fun reusable(output: ToolOutput): Boolean =
    output.parts.isEmpty() && !output.escalate && !output.text.startsWith("errore") && output.result?.outcome != ToolOutcome.ERROR
}

/** Una lettura, per la memoria della domanda (4.0, F9.10f): lo strumento e i suoi argomenti (l'ordine delle chiavi non conta). */
private data class ReadKey(val name: String, val arguments: JsonObject)

/**
 * La risposta a una chiamata con argomenti che non sono un oggetto JSON (4.0, F9.10g): un errore che dice cosa il modello ha
 * scritto (al piu' 160 caratteri) e come correggerlo. Lo strumento non e' partito, quindi si puo' riprovare anche se scrive.
 */
private fun unreadableArguments(name: String, raw: String): ToolOutput {
  val shown = if (raw.length > 160) raw.take(160) + "\u2026" else raw
  val message = "gli argomenti di $name non sono un oggetto JSON leggibile ($shown): lo strumento non è partito; " +
    "richiamalo con un oggetto JSON valido, coi parametri del suo schema"
  return ToolOutput(
    "errore: $message",
    result = dev.antigravity.fluidengine.ai.tools.ToolResultDetails(
      ToolOutcome.ERROR,
      error = dev.antigravity.fluidengine.ai.tools.ToolError("invalid_arguments", message, retryable = true),
    ),
  )
}

/** F8.123b: cosa riceve il modello da uno strumento fermato in una domanda non fidata. */
private const val UntrustedToolText = "strumento non consentito in questa domanda"

/** F8.123c: quanti involucri ([AiToolWrapper]) si attraversano al piu' per trovare lo strumento ammesso. */
private const val MaxWrapperDepth = 8

/** F8.123d: il nome neutro di un PDF, e di un altro documento, in una domanda non fidata. */
private const val AnonymousPdf = "attachment.pdf"
private const val AnonymousFile = "attachment"
private const val PdfMime = "application/pdf"

/**
 * La risposta di un tool built-in (aperture, ricerca, modello avanzato): un esito completato (4.0, F9.2).
 * Senza esito ogni "ok: ..." portava l'intestazione dei risultati non verificati, con il suo "non dire
 * che e' fatto" che a un'apertura di categoria non serve.
 */
private fun builtIn(text: String, escalate: Boolean = false): ToolOutput =
  ToolOutput(text, escalate = escalate, result = dev.antigravity.fluidengine.ai.tools.ToolResultDetails(ToolOutcome.COMPLETED))

/** Sotto questo tetto un risultato di tool accorciato non dice piu' niente: e' il pavimento di [AiOrchestrator]'s trim. */
private const val TRIMMED_TOOL_TEXT_MIN = 400

/**
 * R39 · P-94: ogni quanto, al massimo, i pensieri del modello aggiornano [AssistantState.Working]. Uno stream ne manda
 * decine al secondo; cinque aggiornamenti al secondo bastano a vederli arrivare senza ricomporre la UI a ogni pezzo.
 */
private const val THOUGHT_PUBLISH_MILLIS = 200L

/**
 * La fine di una domanda che non ha risposta: la sessione la traduce in [AssistantState.Failed].
 * Dalla 2.8.0 dice anche chi ha fallito per ultimo ([provider]), cosa gli e' successo ([reason]:
 * un `tool_use_failed`, un modello sparito, una risposta vuota) e i cambi di servizio fatti prima
 * ([switches]), per la frase della card e per il foglio "Dettagli".
 */
class AssistantFailure(
  val kind: FailureKind,
  val error: AiError?,
  val retryAfterSec: Int? = null,
  val provider: ProviderId? = null,
  val reason: SwitchReason? = null,
  val switches: List<ProviderSwitch> = emptyList(),
) : Exception(error?.message ?: kind.name) {

  companion object {
    /**
     * Il fallimento di un errore qualunque (3.0.0), per chi non passa dall'orchestratore: la
     * trascrizione di una domanda parlata. [FailureKinds.of] sceglie la ragione ([other] per quelle
     * che non sono di chiave, di limite o di rete), l'attesa del 429 diventa secondi interi (per
     * eccesso: aspettare di meno non serve), e un [AssistantFailure] che c'e' gia' resta com'e'.
     */
    fun of(error: Throwable, other: FailureKind = FailureKind.UNKNOWN, provider: ProviderId? = null): AssistantFailure =
      error as? AssistantFailure ?: AssistantFailure(
        kind = FailureKinds.of(error, other),
        error = error as? AiError,
        retryAfterSec = (error as? AiError.RateLimited)?.retryAfterSec?.let { ceil(it).toInt() },
        provider = provider,
      )
  }
}

<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/ai.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# L'assistente IA con `engine-ai`

`engine-ai` e' il trasporto e l'orchestrazione di un assistente con strumenti, **senza dominio**:
provider a chiave dell'utente (Groq, Gemini, OpenRouter), chiavi cifrate col Keystore, stream SSE,
failover, catalogo dei modelli su tre livelli, router dei gruppi, orchestratore generico, voce.
La guida completa e' `docs/07-ai.md` nel repo dell'engine; qui c'e' quello che serve mentre si
scrive codice in un'app.

## La divisione del lavoro

| nell'engine (`dev.antigravity.fluidengine.ai`) | nell'app |
|---|---|
| `AiHttp`, `SseParser`, `AiError`, `AiErrorMapper` | — |
| `ChatProvider` + Groq / Gemini / OpenRouter, `ProviderFactory`, `ReadyProvider` | il referer e il titolo per OpenRouter |
| `Message`, `ContentPart`, `ChatRequest`, `ToolSpec`, `ModelTier`, `ModelCapabilities` | — |
| `AiKeyStore`, `AiSettingsStore`, `AiKeyVerifier`, `ModelCatalogStore` | la UI delle chiavi e dei picker |
| `AiToolGroup`, `AiTool<C>`, `ToolOutput`, `ToolRegistry<C>`, `Schema`, `Args`, `ToolText` | i gruppi (enum), il contesto `C`, i tool |
| `AiRouter`, `AiOrchestrator<C>`, `AiOrchestratorConfig`, `FailoverPolicy`, `HistoryCompactor` | il pre-router locale (facoltativo), il prompt, i chip |
| `AssistantState`, `AiConfirmationGate`, `AiDiagnosticsLog` | la UI che li osserva, le azioni vere |
| `SpeechCapture`, `Transcriber` | il TTS di sistema, il permesso microfono |

Regola 4 dell'engine, applicata: **un tool che sa cos'e' un voto non entra nell'engine.**

## Scrivere un tool

```kotlin
enum class RegistroGroup(override val id: String, override val statusKey: String, override val hint: String) : AiToolGroup {
  VOTI("voti", "grades", "voti, medie, obiettivi per materia"),
  APP("app", "app", "azioni nell'app: aprire pagine, cambiare impostazioni"),
}

class VotiMediaTool : AiTool<AssistantToolContext> {
  override val name = "voti_media"
  override val group = RegistroGroup.VOTI
  override val description = "La media dei voti di una materia, o di tutte, nel periodo scelto. Usalo per le domande " +
    "sulla media o sull'andamento («che media ho in latino?», «come sto andando questo quadrimestre?»); per l'elenco " +
    "dei singoli voti c'e' voti_elenco. Risponde con la media e il numero di voti su cui e' calcolata."
  override val parameters = Schema.obj(
    mapOf(
      "materia" to Schema.str("il nome della materia come nel registro (es. \"latino\"); vuoto per tutte"),
      "periodo" to Schema.str("il primo o il secondo quadrimestre, o l'anno intero", enum = listOf("primo", "secondo", "anno")),
    ),
    required = listOf("periodo"),
  )

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput = ToolText.output {
    val subject = args.str("materia")
    line("materia", subject ?: "tutte")
    line("media", ctx.gradeMath.average(subject, args.str("periodo")))
  }
}
```

- **La descrizione e' la parte piu' importante dello strumento** (4.0, F9.10g): e' quello che il modello
  legge per scegliere, e tutti i fornitori dicono che conta piu' di ogni altra cosa (Anthropic: «di gran
  lunga il fattore piu' importante»). Dice cosa fa, **quando** usarlo e quando no (se c'e' uno strumento
  vicino, lo nomina), cosa restituisce, e un esempio di domanda. Tre o quattro frasi vanno bene: con la
  cache dei prompt uno schema che non cambia costa poco, mentre una chiamata sbagliata costa un giro intero.
- **I parametri** hanno una descrizione con il formato e l'unita' («data, AAAA-MM-GG», «in euro»), un
  `enum` quando i valori sono pochi, e quelli senza cui lo strumento non lavora stanno in `required`. I
  campi per la macchina (cursori, impronte, id interni, «aggiorna») non si mostrano al modello se non deve
  sceglierli lui: ogni parametro in piu' e' un'occasione di sbagliare gli argomenti.
- Nomi e parametri **nella lingua dei tool** (italiano nelle app Pampa), con il prefisso dell'app o
  dell'area (`voti_media`, `meteo_domani`): il nome si legge accanto agli altri, in un elenco lungo.
- **Testi stabili**: una descrizione che cambia da una domanda all'altra (un'ora, un conteggio, una data)
  rompe la cache dei prompt di tutto quello che viene dopo. Il dato che cambia va nel risultato.
- Il risultato e' testo `chiave: valore`, mai JSON verboso, entro `ToolText.MAX_CHARS`; il tool
  taglia le sue liste prima, `ToolText.limit` e' l'ultimo argine. Dalla 4.0 (F9.10g) il segno del taglio
  che arriva al modello dice anche come avere il resto («… (altre 12 righe omesse: per il resto richiama lo
  strumento con una richiesta più stretta o, se lo permette, chiedi la parte dopo)»); un tool che pagina
  dichiara `ToolPagination(nextCursor, hasMore)`, e la riga in coda del risultato da' al modello il cursore.
- Argomenti che non sono un oggetto JSON non arrivano al tool (4.0, F9.10g): l'orchestratore risponde lui
  al modello con un errore che dice cosa ha scritto e come correggerlo.
- Un allegato si restituisce come `ToolOutput(text, parts = listOf(ContentPart.Document(...)))`:
  l'orchestratore lo passa al modello se lo regge, o lo fa tradurre in testo dall'app
  (`AskInput.attachmentFallback`).
- Le scritture chiamano `gate.ask(titolo, dettaglio)` e riportano l'esito **come testo del tool**
  ("fatto", "l'utente ha annullato", "nessuna conferma"): il prompt dice al modello di non chiedere
  conferma a parole e di non fermarsi ad aspettare.
- `Args.str/int/bool/list` leggono gli argomenti in modo tollerante: il modello scrive numeri come
  stringhe e viceversa.
- Un tool che porta roba da ragionarci sopra puo' chiedere il modello piu' capace per il resto della
  domanda: `ToolOutput(text, escalate = true)`. E' la stessa strada del tool built-in
  `modello_avanzato`, che l'orchestratore offre da se' al modello finche' si lavora col livello
  della chat e il provider ne ha davvero uno migliore. Indietro non si torna, e il lavoro gia' fatto
  resta: cambia solo chi risponde dal giro dopo. Dalla 4.0 (F9.10f) il tool si offre solo con
  `AiOrchestratorConfig.offerDeepTool = true`: di serie il livello lo decide l'app prima del primo giro
  (`AskInput.deepRequested`), e un prompt che nomina `modello_avanzato` va aggiornato.

## Il giro, e dove l'app lo orienta

`AskInput` porta i ganci senza dominio:

- `preselectedGroups`: i gruppi decisi da un pre-router locale (una tabella di parole). Se non e'
  null, lo stadio 1 non parte e si risparmia una chiamata.
- `routerHint`: i gruppi probabili, suggeriti allo stadio 1 senza vincolarlo.
- `deepRequested`: l'app sa gia' che servira' il livello profondo.
- `chipFilter`: quali chip d'azione l'app riconosce; gli altri spariscono dal testo. **Un `[[…]]` e' un chip solo se comincia con un
  tipo conosciuto e i due punti** (R38, decisione di Alessio). I tipi di serie sono `ChipParser.KnownTypes`: quelli che il prompt di
  PampAI chiede al modello (`apri`, `url`, `conversazione`, `luogo`, `impostazioni`, `promemoria`) e `segue`; `promemoria`, che non
  ha valore, vale **anche senza i due punti** (`ChipParser.ValuelessTypes`). `[[1, 2]]`, `[[x]]`, `[[nota]]`, `[[radar]]`, `[[apri]]`
  restano testo, ne' chip ne' tolti. Il tipo comincia subito dopo le parentesi (`[[ apri:x]]` e' testo) e si legge senza badare alle
  maiuscole. Un tipo che vuole un valore col valore vuoto (`[[apri:]]`, `[[apri:   ]]`) e' testo come `[[apri]]`; `[[promemoria:]]` e'
  un chip (non vuole un valore). **Solo fuori dal codice** (R38, P-60): un marcatore dentro un recinto (```` ``` ```` o `~~~`, anche non
  chiuso, anche in una citazione o in una voce d'elenco) o uno spezzone `in linea` e' codice, non un chip: resta com'e', nel testo
  salvato (`Exchange.answer`) e in quello mostrato, e il codice non si ritocca nemmeno negli spazi. I chip d'azione sono al piu' tre.
- `chipTypes` (R38): **i tipi che l'app riconosce, tutti**; di serie `ChipParser.KnownTypes`. Un'app con altri tipi (`[[radar]]`,
  `[[page:voti]]`, gli esempi di FluidWeather) li dichiara: `chipTypes = ChipParser.KnownTypes + setOf("radar", "page")`. **Un elenco
  vuoto spegne tutti i chip** d'azione (`segue` resta comunque fra i tipi tolti dal testo: lo aggiunge
  sempre `ChipParser.effectiveTypes`, C-6b3). Un tipo che **aggiunge** l'app (non
  di serie) vale con e senza i due punti (`[[radar]]`, `[[radar:Bologna]]`); un tipo di serie che l'app ripassa nell'elenco resta
  col suo comportamento (`[[apri]]` resta testo, `[[promemoria]]` vale). Quello che non e' dichiarato resta testo, anche nello
  scambio salvato. Chi disegna il testo mentre arriva passa la stessa lista a `FluidMarkdownOptions.chipTypes`
  (`FluidAssistantMarkdownOptions.copy(chipTypes = …)`): le bolle, la card e il pannello dell'engine usano quella di serie.
- `followUps` (R38, P-46): quanti suggerimenti di seguito (`[[segue:Fammi un esempio]]`) al piu', **contati a parte** dai chip
  d'azione e restituiti a parte (`AskResult.followUps`, `Exchange.followUps`, `AssistantState.Done.followUps`: chip con id `segue`
  e il suggerimento come valore). Di serie **0**: spenti; un `[[segue:…]]` fuori dal codice si toglie comunque dal
  testo salvato e mostrato e non diventa mai un chip d'azione (non passa da `chipFilter` e non conta nel massimo
  di tre, anche quando `chipTypes` non contiene `segue`, C-6b3). Valgono solo fuori dal codice e
  **alla fine della risposta**: dopo c'e' solo spazio, a capo o altri marcatori, su una riga loro o in coda all'ultima riga; uno in
  mezzo al testo non vale e sparisce. Di una riga, al piu' 60 caratteri, senza indirizzi (testo normalizzato NFKC; un `://`, uno
  schema di un elenco fisso come `javascript:`, `tel:`, `intent:`, `mailto:`, `data:`, `file:`, `sms:`, `www.`, `localhost`, un IPv4,
  un'e-mail, un dominio con etichetta finale di due o piu' lettere di Unicode o `xn--`, salvo `Node.js` e `README.md`; `std::vector` e
  `li:hover` passano) ne' caratteri invisibili o di controllo (spazi a larghezza zero, tag, direzione del testo, riempitivi come U+3164
  e U+2800, selettori di variante; l'unione U+200D solo fra due emoji, e al piu' quattro segni combinanti di seguito). **I suggerimenti li disegna l'app**, sotto la risposta (PampAI: nello slot `below` di
  `FluidAssistantBubble`): l'engine da' solo i dati, contati per tipo.
- `attachmentFallback`: come tradurre in testo una parte che il modello non regge.
- `forceFinalPrompt`: la frase dell'ultimo giro (default `AiPrompts.forceFinal(lingua)`); dalla 4.0 un messaggio in coda.
- `turnContext` (4.0, F9.10c): il contesto di questa domanda (ora, schermo, ricordi, categorie aperte), in coda al suo
  messaggio; il `systemPrompt` resta uguale fra le domande, cosi' la cache dei prompt dei fornitori lavora
  (`moduli/ai-orchestrator.md`, «Il prefisso stabile»).

`AiOrchestratorConfig` e' il posto dei numeri: giri, tool in parallelo, timeout, budget totale e
riserva finale, soglia di escalation. Il `TimeBudget` di `FailoverPolicy` vale 90 s (riserva 15 s), ma `AiOrchestratorConfig` parte da 240 s con riserva 20 s: il tetto vero di una card e' quello della configurazione (`moduli/ai-orchestrator.md`).

Dalla 4.0 (F9.10d) i parametri seguono il modello: la temperatura di serie **non parte** (`temperature = null`, vale quella
del modello; il router tiene la sua), `maxOutputTokens` e' il tetto della risposta e il ragionamento ha il suo posto sopra
(`reasoningOutputTokens`), ogni famiglia riceve i livelli di ragionamento che conosce (`ModelProfiles`: niente `minimal` ai
Gemini Pro), un campo rifiutato da un modello si ricorda (`RejectedFields`), e OpenRouter sceglie il fornitore da se' salvo
che l'utente voglia il piu' economico (`AiSettings.openRouterRouting`). Le schede sono `moduli/ai-provider.md` («I profili
dei modelli») e `moduli/ai-orchestrator.md` (`AiOrchestratorConfig`).

## Dalla 1.26.0

- `AskInput.attachments`: le parti (screenshot, foto, PDF) messe dall'utente nella domanda. Il
  livello di partenza si adegua (profondo se solo lui le vede), il resto passa da
  `attachmentFallback`. L'ultimo scambio le ricorda per il "e a destra?".
- Catalogo gerarchico: `AiToolGroup.category` (`AiToolCategory`), `parent`, `loadsWithCategory`;
  `AiRouter(..., categories = ...)`. Lo stadio 1 sceglie una categoria (o "nessuna") e le sue
  sottocategorie; il modello apre il resto con `apri_categoria`/`apri_sottocategoria`; cio' che e'
  aperto resta in `Conversation.loadedGroups` (salvarne gli id insieme alla conversazione e
  ridarli con `registry.group(id)`). Tetto `AiOrchestratorConfig.maxLoadedTools`, aperture
  `maxOpens`. Senza categorie tutto e' come prima.
- `ChatRequest.webSearch` → `ChatTurn.citations`: Google Search su Gemini, plugin `web` su
  OpenRouter, `browser_search` su Groq con `openai/gpt-oss-120b` in una chiamata dedicata (R38, da verificare sul servizio).
- `AiOrchestrator(usageSink = AiUsageSink { … })`: un `AiUsageEvent` per ogni chiamata, router e
  fallimenti compresi, per il tracker dei consumi dell'app.
- `AiTool.needsConfirmation/longRunning/isAction/describe`: metadati per chi esegue il tool da
  fuori dell'app; dentro l'app non cambiano niente.

## Le trappole

- **L'alias del Keystore.** `KeystoreCipher()` usa `fluidengine.ai`. Un'app che aveva gia' le
  chiavi sotto un altro alias (FluidWeather: `fluidweather.ai`) lo passa al costruttore, o le
  chiavi salvate non si decifrano piu' e l'utente le vede "da reinserire".
- **Le parti grezze appartengono al modello.** Cambiando modello (livello o provider) le
  `raw` dei messaggi si buttano: l'orchestratore lo fa da solo, un'app che rimonta i messaggi a
  mano deve farlo anche lei.
- **Un `ToolResult` orfano e' un 400.** `HistoryCompactor` tiene sempre insieme l'`Assistant` con le
  tool call e i suoi risultati; se si costruisce la storia a mano, stessa regola.
- **`Conversation` e' in memoria.** La cronologia su disco e' dell'app; bastano gli `Exchange`.
- **Groq non legge documenti.** `ProviderCapabilities` lo sa; un PDF su Groq passa dal
  `attachmentFallback`, o non passa.
- **`RECORD_AUDIO` lo dichiara l'app che usa la voce** (dalla F8.40, richiesta M-14 di Pampa Mail). Fino alla R14
  arrivava con `engine-ai`, quindi in ogni app con l'IA, il ponte o «Chiedi ad Aria», anche in quelle che non ascoltano
  mai. Chi usa la voce (`AndroidPcmSource`, il microfono di `engine-ai-ui` con `onVoice`) mette nel suo manifest
  `<uses-permission android:name="android.permission.RECORD_AUDIO" />`: senza, Android nega il permesso subito, senza
  chiedere, e il microfono non parte. Il permesso a runtime si chiede solo dall'onboarding, dalle impostazioni o al
  tocco del microfono, mai a sorpresa.
- **`ProviderAdmissionDenied` estende intenzionalmente `CancellationException`** (P-31c / P-37): un diniego di
  fatturazione (`key_billing`) o di selezione (`selection_changed`) non deve mai finire in un failover silenzioso verso
  altri provider cloud. Chi ha un `catch (e: CancellationException) { throw e }` e vuole gestire `key_billing`
  (chiedere lo stato della chiave o ripiegare su STT locale/Android nella dettatura breve) deve intercettare
  `ProviderAdmissionDenied` **prima** di `CancellationException`.

## Dalla 1.27.0: i tool federati (`engine-ai-bridge`)

Un'app espone i suoi tool a un assistente esterno con la stessa firma (PampAI/Aria) e li esegue nel
proprio processo. Modulo a parte, `engine-install.ps1 -Modules engine-ai-bridge` (porta con se'
`engine-ai`). La ricetta intera e' in `docs/08-ai-bridge.md`; il riassunto:

- **Ospite**: un `<provider>` con `android:authorities="${applicationId}.ai.tools"`,
  `exported="true"`, **senza `android:permission`** (dalla 3.0.0 non c'e' piu' un permesso: il provider
  controlla la firma di chi chiama), `grantUriPermissions="true"` e il
  meta-data `dev.antigravity.fluidengine.ai.TOOL_HOST=1`; una sottoclasse di
  `AiToolHostProvider<C>` che da' `registry()`, `context(call)` **con il gate pre-confermato**,
  `domain()` (il prefisso: `cv`, `meteo`, `bus`), `routerHint()`, `vocabulary()`, `ready()`,
  `partsAuthority()` (il FileProvider per screenshot e PDF, cartella `cacheDir/ai-bridge/`).
- **Cliente**: `AiToolClient(context).discover()` → `catalog(host)` → `RemoteToolSet.of(client,
  catalog, host)`: gruppi `RemoteGroup` e tool `RemoteTool<C>` con il prefisso, da fondere nel
  proprio `ToolRegistry`. `RemoteToolHost<C>` e' la parte del cliente: la conferma con il suo
  cancello, la lingua, le azioni spente, il timeout dei lavori lunghi.
- **Conferme**: le chiede il cliente prima (`describe` dell'ospite), poi chiama con
  `confirmed = true`; l'ospite rifiuta comunque un tool con `needsConfirmation` senza `confirmed`.
- **Lavori lunghi** (`longRunning`): `run` torna `{jobId}`, il cliente segue con `status` ogni
  secondo; l'ospite li tiene in `BridgeJobs`. (Il racconto dell'avanzamento da parte del tool non e' raggiungibile dal codice di oggi: `moduli/ai-bridge.md`.)
- **Trappole**: la firma, che controlla il provider (`isCallerTrusted`: una build di debug di Studio e' `NO_PERMISSION`); `call` occupa un thread
  Binder fino a `callTimeoutMillis`; il processo ospite puo' morire (client *unstable*, errore
  pulito); il cliente deve vedere i provider (`QUERY_ALL_PACKAGES` o `<queries>`).

## Dalla 3.0.0: gli adattatori delle app non servono piu'

- **Tempi**: `AiToolGroup.toolTimeoutMillis` (lavoro, senza attesa) + `awaitsConfirmation`; l'orchestratore
  somma la finestra del cancello. `AiConfirmationGate(config)` e `AiOrchestrator(..., gate = gate)`: stesso numero.
- **Conferme**: il cancello le mette in fila (`queued`); `gate.bindState(stateFlow)` scrive
  `AwaitingConfirmation` e lo rimette com'era; con `bindState(stateFlow) { previous, awaiting, current -> ... }`
  (3.0.4) l'app sceglie lo stato da scrivere alla fine (null = non toccare). La finestra di un gruppo con
  `awaitsConfirmation` va a tutti i suoi tool (meglio un tetto largo che una conferma che sparisce); un tool
  che chiede in un altro gruppo scrive `override val awaitsConfirmation = true`.
- **Preferenze**: `AiSettingsStore(context, AiSettingsDefaults(...))`; `enableIfNeverChosen()`; un file corrotto
  riparte da vuoto. Un file e' aperto una volta sola per processo: niente delegato dell'app sullo stesso file. Per
  un handle: `AiDataStores.open(file)`.
- **Profondo spento**: `AiOrchestratorConfig(deepTierEnabled = false)`, non `copy(deepModel = null)`.
- **Voce**: `AssistantFailure.of(e, other = FailureKind.TRANSCRIPTION)`; `Transcriber.hint(dominio, nomi, maxWords)`.
- **Ponte**: niente permesso `AI_TOOLS`; l'ospite toglie `android:permission` dal `<provider>`, il provider
  controlla la firma a ogni chiamata.

## Dalla 1.29.0: il servizio fissato, la lista da evitare

- `AskInput.pinProvider = true`: **nessun cambio di provider, mai**. 429 -> attesa del `retry-after`
  (due volte, entro il budget) poi `RATE_LIMITED` con `retryAfterSec`; 5xx/rete -> una riprova poi
  il fallimento; lo stadio 1 che fallisce non fa fallire la domanda (si prosegue con `routerHint` e i
  gruppi di prima). Un'app lo lega a un interruttore "riserva automatica" e lo forza a vero quando
  l'utente ha scelto un servizio per quella domanda. `FailoverPolicy.decide(..., pinned = true)` e'
  la stessa tabella.
- Quando il provider **cambia** e il livello era profondo, la riserva **riparte dalla chat**: le
  escalation si rivalutano li'. Resta profondo solo con `deepRequested` o con allegati che sulla
  riserva legge solo lui. Prima un 429 sul profondo di Gemini finiva sul profondo di OpenRouter,
  qualunque cosa avesse scelto l'utente.
- `AiDefaults.OPENROUTER_AVOID` / `AiDefaults.avoided(id)`: i modelli che non si propongono mai e
  che una scelta salvata non tiene in vita (Inkling: risponde solo in un harness agentico). Vale in
  `TierDefaults.pickDeep`, `OpenRouterCatalog.*` e in `AiKeyVerifier`, che riallinea le scelte al
  catalogo anche al rinfresco quotidiano (`reconcile`, pubblico). Un'app non deve fare niente: i
  telefoni si riparano da soli.
- `AiRequestLog.modelsUsed: List<ModelUse>`: i modelli che hanno risposto, in ordine, con provider
  e livello. `models` resta com'era.
- `OpenAiCompatProvider.optionalFields` toglie anche `temperature`, `top_p`, `tool_choice`,
  `max_completion_tokens` dopo un 400.

## Dalla 2.8.0: i 400 si leggono, il failover si vede

- `AiError.BadRequest.reason` (`BadReason`: `TOOL_USE_FAILED`, `MODEL_UNAVAILABLE`,
  `CONTEXT_TOO_LONG`, `BLOCKED`, `GENERIC`); ogni `AiError` ha `httpCode` e `providerMessage` per un
  foglio "Dettagli". `FailureKind` ha due valori nuovi in coda, `MODEL_UNAVAILABLE` e
  `CONTEXT_TOO_LONG`: **un `when` esaustivo su `FailureKind` nell'app va completato**, come uno su
  `FailoverDecision` (nuovo `TrimAndRetry`).
- `AskInput.onModelUnavailable = { p, m -> scope.launch { verifier.markUnavailable(p, m) } }`: il
  riallineamento dei modelli salvati quando un provider dice che uno non c'e' piu'.
- Una risposta vuota non e' mai `Done`: riprova, riserva, poi `AssistantFailure(PROVIDER, reason =
  EMPTY_ANSWER)`.
- La card dice chi ha risposto e perche' si e' cambiato: `AssistantState.Done.switches` (da
  `AskResult.log.switches`), `SwitchingProvider.reason`, `Failed.provider/reason` (da
  `AssistantFailure`). L'app li passa quando costruisce gli stati.
- Timeout per richiesta (`ChatRequest.readTimeoutMillis`, `AiOrchestratorConfig.readTimeoutFor`):
  120 s se il modello pensa o col profondo, 45 s altrimenti, entro il budget.
- `ProviderFactory(decorate = ...)` per un iniettore di guasti nelle build di debug.

## Dalla 4.0 (F9.2): meno gettoni in ingresso, e i connettori

- **I tool di base sono quelli dell'app da cui si parla.** Gli strumenti delle altre app (dal ponte) e dei connettori
  vanno in `ToolRegistry(..., deferred = gruppi, searchTerms = parole)`: non sono nel prompt del router, in
  `apri_categoria` ne' in `altri_tool`, e il modello li trova col tool built-in `cerca_strumenti`, che li carica uno per
  uno. Il router si costruisce con `registry.homeGroups` e `registry.categories`. Il precaricamento
  (`AiOrchestratorConfig.searchPreload`) porta subito i tool di un'altra app quando la domanda la nomina chiaramente; dalla
  F9.10f fino a due app (`searchPreloadApps`), e una lettura identica nella stessa domanda torna dalla memoria
  (`reuseIdenticalReads`).
- `AskInput.skipRouter = true` toglie la chiamata dello stadio 1.
- La storia ripropone la testa dei risultati della domanda prima (`historyToolResultChars`, 1200) e l'intestazione dei
  risultati non scrive i campi sconosciuti: meno gettoni a ogni giro, senza perdere niente. Dalla F9.10e questo vale solo
  con `longHistory = false`.
- **La conversazione lunga (4.0, F9.10e)**, di serie: il modello vede tutta la conversazione finche' sta in un terzo della
  sua finestra, ogni scambio com'e' partito (risposte e risultati interi), e la richiesta di una domanda comincia con
  l'ultima della domanda prima, che la cache dei fornitori riprende. Quello che non ci sta diventa un riassunto scritto una
  volta (`Conversation.summary`). Un'app che salva la conversazione salva anche `Exchange.messages` e `summary`
  (`moduli/ai-orchestrator.md`, «La conversazione lunga»).
- **I connettori MCP** sono il modulo opt-in `engine-ai-mcp` (`moduli/ai-mcp.md`): `McpConnectors`, `FluidConnectorsPage`,
  `registry.withConnectors(connectors.toolSets(McpToolHost.gate(gate)))`. Ogni scrittura chiede conferma.
- **La voce dal vivo** e' il modulo opt-in `engine-ai-live` (`moduli/ai-live.md`): `LiveProviders.availability` (col
  cancello DC-26), `LiveVoiceProvider.open`, `LiveSession`; i finti `FakeLiveVoiceProvider` e `FakeLiveAudioIo` nei
  testFixtures. `ProviderFactory` non cambia.
- Le misure (col tokenizer di Qwen3 sul catalogo vero di PampAI) sono nel rapporto di F9.2 e in `moduli/ai-orchestrator.md`.

## Additive typed tool contract (unreleased)

`ToolOutput(text, parts, escalate)` remains source compatible; appended `result: ToolResultDetails?`
is optional. A null result is legacy evidence, never proof of completion. `ToolOutcome` distinguishes
ACCEPTED, COMPLETED, PARTIAL, UNCERTAIN and ERROR. Details carry JSON data, entity references,
operation identity, sources/account, coverage, freshness, pagination and a typed error with explicit
retryability. Unknown metadata remains null. The model-facing text remains compact; cards should use
structured evidence rather than infer success from prose.

Dalla 4.0 (F9.10b) il testo per il modello (`ToolOutput.modelText(maxChars, write)`) non ha piu' l'intestazione inglese:
una lettura riuscita arriva com'e', una scrittura, un esito incerto o un errore hanno una riga d'esito in italiano prima del
testo (`moduli/ai-orchestrator.md`, «Il risultato come lo legge il modello»).

`ToolArgumentValidator` checks required fields, nested objects/arrays, types, enums, numeric bounds,
composition and local schema references before orchestrator dispatch and before host context creation.
It retains the numeric/boolean string tolerance of Args; unknown schema annotations are ignored.
Malformed raw arguments are rejected, including the assembler's reserved `_raw` fallback.

`AiTool.run(args, ctx, execution: ToolExecution)` defaults to the legacy run implementation.
`AskInput.prepareToolExecution` runs after validation and before dispatch: persist or reconcile the
operation and return its stable identity; throwing prevents dispatch. Hooks can run concurrently.
`AskInput.onToolOutput` receives the full output and identity before text truncation; persist the
result for cards and reconciliation here. `ToolTrace.result` preserves the typed evidence and drives
its ok flag (only accepted/completed). Application storage, authorization checks, deduplication and
reconciliation are application responsibilities; there is no durable engine ledger.

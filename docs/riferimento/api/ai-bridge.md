<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/ai-bridge.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# API · engine-ai-bridge

_Generato sull'engine 4.0.0-dev da `scripts/gen_api_catalog.py`. Non si modifica a mano._

## `engine-ai-bridge/ai/bridge/AiToolClient.kt`

- `enum class RemoteAvailability` — Cosa il cliente puo' dire di un'app ospite. [NO_PERMISSION] vuol dire che l'ospite ha rifiutato la chiamata (`SecurityException`): una firma diversa — una build di debug di Android Studio accanto a quella dello store — oppure, per un ospite della 2.x, il permesso `AI_TOOLS` che il cliente non chiede piu'.
- `class AiToolClient(private val context: Context) : BridgeCalls` — Il cliente: trova le app che espongono tool ([discover]) e le chiama. Ogni chiamata passa da un `ContentProviderClient` *unstable*, cosi' un ospite che muore a meta' non uccide il cliente: si riceve un'eccezione e si risponde con un errore. Il cliente dichiara nel manifest un `<queries>` con `QUERY_ALL_PACKAGES` o con le autorita' note, altrimenti Android nasconde i provider delle altre app.
  - `fun negotiation(authority: String): BridgeNegotiation` — Features agreed during catalog discovery; absent/old hosts have no extended capabilities.
  - `fun discover(): List<RemoteHost>` — Le app installate che espongono i tool: quelle con il meta-data sul provider.
  - `fun availability(host: RemoteHost): RemoteAvailability`
  - `suspend fun catalog(host: RemoteHost): RemoteCatalog?` — Il catalogo di un ospite; null se non risponde, non ha il permesso, o parla un protocollo piu' nuovo.
- `data class RemoteHost(val packageName: String, val authority: String, val label: String)` — Un'app ospite trovata sul telefono.

## `engine-ai-bridge/ai/bridge/AiToolHostProvider.kt`

- `data class RemoteCall(val callingPackage: String?, val language: String, val confirmed: Boolean, val requestId: String)` — Chi sta chiamando e come: il pacchetto, la lingua, se la conferma e' gia' stata data.
- `data class ReadyState(val ready: Boolean, val reason: String? = null)` — L'ospite e' pronto a rispondere? (loggato, con dati, con il motore avviato).
- `abstract class AiToolHostProvider<C> : ContentProvider()` — L'ospite: un `ContentProvider` che espone i tool dell'app a un assistente esterno con lo stesso firmatario. L'app dichiara il provider nel manifest con l'autorita' `<applicationId>.ai.tools`, `exported="true"` **senza `android:permission`** e il meta-data [BridgeProtocol.META_TOOL_HOST], e in una sottoclasse da' il registry, il contesto dei tool e le parole di se stessa.
  - `abstract fun registry(): ToolRegistry<C>` — Il registry dell'app: lo stesso del suo assistente interno.
  - `abstract suspend fun context(call: RemoteCall): C` — Il contesto con cui girano i tool per questa chiamata, con il gate gia' confermato.
  - `abstract fun domain(): String` — Il prefisso dei nomi nel registry del cliente (`cv`, `meteo`, `bus`, `convert`, `store`).
  - `open fun appLabel(): String`
  - `open fun routerHint(): String?` — Una riga per il router del cliente: cosa sa fare quest'app, in parole.
  - `open fun vocabulary(): List<String>` — Parole da riconoscere a voce (nomi di fermate, materie, luoghi salvati).
  - `open fun ready(): ReadyState`
  - `open val callTimeoutMillis: Long` — Quanto una singola `call` puo' durare prima di rispondere "in corso" o "timeout".
  - `open fun partsAuthority(): String?` — L'autorita' del `FileProvider` con cui consegnare le parti (screenshot, PDF) al cliente; null = le parti si scartano e resta il testo. La cartella e' `cacheDir/ai-bridge/`: va dichiarata nei `file_paths.xml` del FileProvider (`<cache-path name="ai-bridge" path="ai-bridge/"/>`).
  - `open fun isCallerTrusted(callingUid: Int): Boolean` — Chi puo' chiamare: le app firmate come questa. [callingUid] e' quello di `Binder`; una chiamata dentro lo stesso processo (nessuna transazione in corso) ha il nostro uid e passa. Una sottoclasse puo' restringere (un elenco di pacchetti) chiamando `super`; allargare non conviene mai: `ContentProvider.call` e' l'unica porta, e questo l'unico cancello.
- `class BridgeJobs` — I lavori lunghi di un ospite (un'installazione, una conversione): partono in un proprio scope, il cliente li segue con `status`. Vivono quanto il processo dell'ospite; un lavoro finito resta consultabile dieci minuti, poi si dimentica.
  - `class Entry(val job: Job)`
  - `fun start(block: suspend () -> ToolOutput): String`
  - `operator fun get(id: String): Entry?`
  - `fun cancel(id: String)`
  - `fun report(id: String, detail: String?, progress: Double?)` — Un tool che conosce il proprio jobId puo' raccontare a che punto e'.

## `engine-ai-bridge/ai/bridge/BridgeProtocol.kt`

- `object BridgeProtocol` — Il protocollo fra un'app che espone i suoi tool (l'**ospite**, un `ContentProvider`) e l'app che li chiama (il **cliente**, un assistente come PampAI): JSON in stringhe dentro i `Bundle` di `ContentProvider.call`. Puro Kotlin, cosi' si prova sulla JVM. Tutto cio' che attraversa il confine e' qui: [PROTOCOL] resta legacy, le estensioni si negoziano fino a [MAX_PROTOCOL].
  - `const val PROTOCOL`
  - `const val MAX_PROTOCOL`
  - `const val CAP_TYPED_RESULTS`
  - `const val CAP_OPERATION_ID`
  - `val CAPABILITIES: Set<String>`
  - `const val METHOD_NEGOTIATE`
  - `fun negotiationRequest(): JsonObject`
  - `fun negotiate(request: JsonObject?): JsonObject`
  - `fun agreementOf(response: JsonObject?): BridgeNegotiation` — Old hosts return unknown-method errors; the safe adapter remains protocol 1.
  - `fun typedRequested(request: JsonObject?): Boolean`
  - `fun withResult(envelope: JsonObject, output: dev.antigravity.fluidengine.ai.tools.ToolOutput, request: JsonObject?): JsonObject`
  - `const val META_TOOL_HOST` — Il meta-data sul `<provider>` dell'ospite che lo fa trovare al cliente.
  - `const val PERMISSION` — **DEPRECATO: Il permesso non esiste piu': il provider controlla la firma di chi chiama e il manifest non porta android:permission.** — Il permesso `signature` che stava sul provider fino alla 3.0.0. Non esiste piu': il modulo non lo dichiara e il provider non lo chiede, perche' due app con firme diverse non potevano installarlo insieme. L'ospite controlla la firma di chi chiama ([AiToolHostProvider.isCallerTrusted]) e il `<provider>` non porta `android:permission`.
  - `const val AUTHORITY_SUFFIX` — Il suffisso dell'autorita': `<applicationId>.ai.tools`.
  - `const val METHOD_CATALOG`
  - `const val METHOD_DESCRIBE`
  - `const val METHOD_RUN`
  - `const val METHOD_STATUS`
  - `const val METHOD_CANCEL`
  - `const val METHOD_READY`
  - `const val KEY_JSON` — La chiave del JSON nei Bundle di richiesta e risposta.
  - `const val KEY_PENDING_INTENT` — La chiave del `PendingIntent` (Parcelable, non JSON) in una risposta di `status`.
  - `const val STATE_RUNNING`
  - `const val STATE_DONE`
  - `const val STATE_FAILED`
  - `const val STATE_UNKNOWN`
  - `val json: Json`
  - `fun parse(text: String?): JsonObject?`
  - `fun <C> catalogJson(registry: ToolRegistry<C>, appId: String, domain: String, appLabel: String, appVersion: String, hint: String?, vocabulary: List<String>): JsonObject` — Il catalogo di un'app: dal suo registry, nel formato che il cliente ricostruisce in [RemoteCatalog].
  - `fun catalogOf(json: JsonObject?, authority: String, packageName: String): RemoteCatalog?`
  - `fun describeRequest(name: String, args: JsonObject, language: String): JsonObject`
  - `fun describeResponse(title: String?, detail: String?): JsonObject`
  - `fun runRequest(name: String, args: JsonObject, confirmed: Boolean, requestId: String, language: String): JsonObject`
  - `fun resultResponse(text: String, escalate: Boolean, parts: List<RemotePart>): JsonObject` — Una risposta finita: testo, escalation, parti (file consegnati come URI).
  - `fun jobResponse(jobId: String): JsonObject` — Un lavoro lungo avviato: il cliente lo segue con `status`.
  - `fun statusRequest(jobId: String): JsonObject`
  - `fun statusResponse(state: String, detail: String?, progress: Double?, text: String?, escalate: Boolean, parts: List<RemotePart>): JsonObject`
  - `fun readyResponse(ready: Boolean, reason: String?): JsonObject`
  - `fun errorResponse(message: String): JsonObject`
  - `fun resultOf(json: JsonObject?): RemoteResult?` — Un risultato di `run` o `status` letto dal cliente.
- `data class RemoteCategoryInfo(val id: String, val label: String, val hint: String)`
- `data class RemoteGroupInfo(val id: String, val statusKey: String, val hint: String, val category: String?, val parent: String?, val loadsWithCategory: Boolean, val action: Boolean)`
- `data class RemoteToolInfo(val name: String, val group: String, val description: String, val parameters: JsonObject, val needsConfirmation: Boolean, val longRunning: Boolean, val action: Boolean, val timeoutMillis: Long? = null)`
- `data class RemoteCatalog(val protocol: Int, val authority: String, val packageName: String, val appId: String, val domain: String, val appLabel: String, val appVersion: String, val hint: String?, val vocabulary: List<String>, val categories: List<RemoteCategoryInfo>, val groups: List<RemoteGroupInfo>, val tools: List<RemoteToolInfo>)` — Il catalogo di un'app ospite, come lo vede il cliente.
- `data class RemotePart(val kind: String, val uri: String, val mime: String, val name: String?)` — Un file consegnato da un tool ospite: un URI leggibile dal chiamante (grant temporaneo).
  - `fun toJson(): JsonObject`
  - `companion object`
    - `const val KIND_IMAGE`
    - `const val KIND_DOCUMENT`
    - `fun of(json: JsonElement?): RemotePart?`
- `sealed interface RemoteResult`
  - `data class Done(val text: String, val escalate: Boolean, val parts: List<RemotePart>, val result: dev.antigravity.fluidengine.ai.tools.ToolResultDetails? = null) : RemoteResult`
  - `data class Job(val jobId: String) : RemoteResult`
  - `data class Status(val state: String, val detail: String?, val progress: Double?, val text: String?, val escalate: Boolean, val parts: List<RemotePart>, val result: dev.antigravity.fluidengine.ai.tools.ToolResultDetails? = null) : RemoteResult`
  - `data class Error(val message: String) : RemoteResult`
- `fun JsonArray?.strings(): List<String>` — Per i test e per chi vuole leggere un `parameters` senza il registry.
- `data class BridgeNegotiation(val protocol: Int = 1, val capabilities: Set<String> = emptySet())` — Negotiated transport features, available to app capability gates. No durable dedup capability exists.
  - `fun toJson(): JsonObject`

## `engine-ai-bridge/ai/bridge/RemoteTools.kt`

- `data class RemoteCategory(override val id: String, override val label: String, override val hint: String) : AiToolCategory` — Una categoria di un'app ospite, nel registry del cliente.
- `class RemoteGroup(override val id: String, override val statusKey: String, override val hint: String, override val category: AiToolCategory?, override val loadsWithCategory: Boolean, var parentGroup: RemoteGroup? = null, val remoteId: String) : AiToolGroup` — Un gruppo di un'app ospite, con l'id prefissato dal dominio (`cv_voti`).
- `interface RemoteToolHost<C>` — Cosa il cliente deve saper fare per un tool remoto: chiedere la conferma con il proprio cancello (e le proprie azioni fidate), dire in che lingua, e — per i lavori lunghi — quanto aspettare.
  - `suspend fun confirm(ctx: C, toolName: String, text: ConfirmationText): ToolOutput?` — Torna null se si puo' procedere, o il testo da restituire al modello (rifiutato, scaduto, azioni spente).
  - `fun language(ctx: C): String`
  - `fun actionsEnabled(ctx: C): Boolean` — Vero se l'utente ha spento le azioni: i tool azione rispondono senza chiamare l'ospite.
  - `val actionsOffText: String get()`
  - `val longRunningTimeoutMillis: Long get()`
- `interface BridgeCalls` — Le chiamate che un tool remoto fa attraverso il confine: [AiToolClient] le implementa, i test le fingono.
  - `suspend fun describe(authority: String, name: String, args: JsonObject, language: String): Pair<String?, String?>?`
  - `suspend fun run(authority: String, name: String, args: JsonObject, confirmed: Boolean, requestId: String, language: String): RemoteResult`
  - `suspend fun status(authority: String, jobId: String): RemoteResult`
  - `suspend fun cancel(authority: String, jobId: String)`
  - `fun readPart(part: RemotePart): ByteArray?`
- `class RemoteTool<C>(private val client: BridgeCalls, val catalog: RemoteCatalog, val info: RemoteToolInfo, override val group: AiToolGroup, private val host: RemoteToolHost<C>) : AiTool<C>` — Un tool di un'app ospite visto dal cliente: stesso nome prefissato dal dominio, stessa descrizione con l'app fra parentesi, e il `run` che attraversa il confine. La conferma la chiede il cliente **prima** (con `describe` dell'ospite, o il titolo generico), poi chiama `run` con `confirmed = true`; un lavoro lungo si segue con `status` ogni secondo.
- `class RemoteToolSet<C>(val catalog: RemoteCatalog, val categories: List<RemoteCategory>, val groups: List<RemoteGroup>, val tools: List<RemoteTool<C>>)` — Il catalogo di un ospite tradotto in gruppi e tool del registry del cliente.
  - `companion object`
    - `fun <C> of(client: BridgeCalls, catalog: RemoteCatalog, host: RemoteToolHost<C>): RemoteToolSet<C>` — Costruisce gruppi e tool dal catalogo. Le categorie dell'ospite restano quelle (`classeviva`, `meteo`), i gruppi e i tool prendono il prefisso del dominio; un gruppo senza categoria va sotto una categoria costruita dal dominio, cosi' nel router ogni app e' una porta.

## `engine-ai-bridge/ai/bridge/assist/AiAssistAttachment.kt`

- `abstract class AiAssistFileSource` — La **sorgente gia' aperta dall'app** di un file da mandare ad Aria: un flusso del suo provider, del NAS, di una voce di un archivio, del testo estratto. L'engine la apre una volta sola, quando PampAI legge, e la chiude sempre.
  - `abstract val size: Long?`
  - `open val sensitive: Boolean`
  - `abstract fun open(): InputStream` — Il flusso dei byte. Si chiama al piu' una volta.
  - `open fun close()` — Chiude cio' che la sorgente tiene (il descrittore, la connessione al NAS). Si chiama sempre, una volta.
  - `companion object`
    - `fun stream(stream: InputStream, size: Long?, sensitive: Boolean = false): AiAssistFileSource` — Un flusso gia' aperto, col suo peso se si sa.
    - `fun descriptor(pfd: ParcelFileDescriptor, sensitive: Boolean = false): AiAssistFileSource` — Un descrittore gia' aperto (dal provider dell'app): il peso e' quello del descriptor, se lo dice.
    - `fun bytes(bytes: ByteArray, sensitive: Boolean = false): AiAssistFileSource` — Byte in memoria (il testo estratto, una foto resa).
    - `fun text(text: String, sensitive: Boolean = false): AiAssistFileSource` — Il testo per Aria, in UTF-8 (la forma `text`).
- `class AiAssistAttachmentRefused(val error: AiAssistError) : Exception(error.code)` — Una sorgente rifiutata prima di creare l'indirizzo: la cartella sicura (`file_sensitive`).
- `class AiAssistAttachmentHandle internal constructor(private val registry: AiAssistAttachmentRegistry, internal val token: String, val uri: String)` — L'indirizzo usa e getta di un file (`content://<app>.ai.attach/f/<gettone>`), visto dall'app. Il gettone vive al piu' finche' PampAI non ha letto tutto, o fino alla prima delle chiusure: [close] (la ricevuta `attachment received`, Ferma, la revoca del sì, la fine della domanda) e [abort] (la rete di casa persa per un file del NAS).
  - `enum class State`
  - `val state: State get()`
  - `val bytes: Long get()` — I byte mandati finora.
  - `val sha256: String? get()` — L'impronta SHA-256 dei byte mandati, a trasferimento finito; null prima.
  - `fun close()` — Chiude subito: il tubo (con un errore se PampAI sta leggendo), la sorgente, il permesso, il gettone.
  - `fun abort()` — Come [close], con un errore per chi legge: la sorgente non c'e' piu' (il NAS fuori casa).
- `object AiAssistAttachments` — Gli indirizzi dei file di **questo processo** (§ 2.1): l'app li crea con [offer] (lo fa `AiAssistClient.start`), il provider [AiAssistAttachmentProvider] li serve. La tabella sta solo in memoria: se l'app muore, sparisce con lei.
  - `fun authority(context: Context): String` — L'autorita' del provider dei file di [context]: `<applicationId>.ai.attach`.
  - `fun requireDeclared(context: Context)` — Controlla che l'app dichiari il provider dei file nel manifest, come serve: suo, **non esportato**, con `grantUriPermissions`. Senza, un errore chiaro per lo sviluppatore (non per la persona).
  - `fun offer(context: Context, source: AiAssistFileSource, readerPackage: String, readerUid: Int, limits: AiAssistLimits = AiAssistLimits()): AiAssistAttachmentHandle` — Crea l'indirizzo usa e getta per [source] e concede la **sola lettura** al pacchetto [readerPackage] (PampAI, con l'uid [readerUid]): niente prefissi, niente scrittura. Rifiuta la cartella sicura ([AiAssistAttachmentRefused]).
- `open class AiAssistAttachmentProvider : ContentProvider()` — Il provider dei file dell'app (§ 2.1): autorita' `<applicationId>.ai.attach`, **non esportato**, con `grantUriPermissions="true"`. Lo dichiara **solo l'app che manda file**:

## `engine-ai-bridge/ai/bridge/assist/AiAssistChatLink.kt`

- `class AiAssistChatLink(private val host: AiAssistHost)` — F9.13 · La logica dell'**Activity di passaggio** di PampAI (§ 9 della bozza), senza grafica: l'app la apre con `AiAssistClient.openChatIntent(chatId)` e `StartActivityForResult` («Continua in PampAI», «Apri PampAI»). PampAI:
  - `sealed interface Target`
    - `class Chat(val chatId: String, val packageName: String) : Target` — Aprire la chat [chatId] di [packageName] in «Dalle app».
    - `data object Home : Target` — Aprire PampAI e basta.
  - `fun resolve(callingPackage: String?, chatId: String?): Target` — Dove portare una richiesta di [callingPackage] (dal sistema, gia' controllato nella firma) per [chatId].
  - `fun resolve(activity: Activity): Target` — La stessa cosa, dall'Activity: il chiamante dal sistema e la chat dall'extra.
  - `companion object`
    - `const val ACTION` — L'azione dell'Activity di passaggio.
    - `const val EXTRA_CHAT` — L'extra col nome segreto della chat.
    - `fun isRequest(intent: Intent?): Boolean`

## `engine-ai-bridge/ai/bridge/assist/AiAssistChats.kt`

- `data class AiAssistChatFile(val path: String, val name: String, val type: String, val form: String, val mime: String, val bytes: Long, val sha256: String, val pages: AiAssistPageRange? = null, val chars: Int? = null, val untilMillis: Long)` — La copia del file di una chat, come la tiene PampAI: [path] della copia (un nome a caso, mai quello del file), il nome e il tipo per la persona, la forma, il MIME della copia, i byte, l'impronta SHA-256, le pagine tenute di un PDF, i caratteri del testo, e la **scadenza** ([untilMillis]: 30 giorni dopo l'ultima domanda che l'ha data al modello).
- `data class AiAssistChatRecord(val chatId: String, val owner: String, val ready: Boolean, val createdAtMillis: Long, val file: AiAssistChatFile? = null, val fileRemovedAtMillis: Long? = null, val questions: Int = 0, val lastAtMillis: Long? = null, val last: AiAssistChatLast? = null, val fileTokens: Int? = null, val fileName: String? = null, val fileType: String? = null, val text: Boolean = false)` — Una chat dei file nel registro di PampAI (la tabella `assist_chats` di F12): il nome segreto, l'app che l'ha creata, se e' **pronta** (il file salvato: solo allora si vede e si riprende), la copia del file (null prima del file, o dopo la scadenza: [fileRemovedAtMillis] lo dice), le domande, l'ultima, e i gettoni veri del file (§ 11.3, per il contatore di PampAI).
  - `val fileExpired: Boolean get()` — La copia c'era ed e' stata tolta (i 30 giorni dall'ultima domanda).
- `class AiAssistTextChats(val chats: AiAssistChatStore)` — F8.63 (K-05) · Cio' che PampAI da' all'ospite per il **protocollo 5**: il registro delle chat di testo ([chats], puo' essere lo stesso dei file). Senza, l'ospite non parla il 5 e un'app che lo chiede (la tastiera) non gli manda niente.
- `interface AiAssistChatStore` — Il registro delle chat dei file, in PampAI. [put] **sostituisce** la voce intera in una volta (una transazione): cosi' la copia e i suoi dati diventano pronti insieme (§ 8.1). L'engine non lo legge da altri fili oltre all'ospite.
  - `fun get(chatId: String): AiAssistChatRecord?`
  - `fun put(record: AiAssistChatRecord)`
  - `fun remove(chatId: String)`
  - `fun all(): List<AiAssistChatRecord>`
- `class InMemoryAiAssistChatStore : AiAssistChatStore` — Il registro in memoria: per le prove e per la PampAI di prova della galleria.
- `interface AiAssistFileStorage` — Lo spazio delle copie, in PampAI (`filesDir/attachments/`): un temporaneo per ogni file in arrivo, la copia tenuta (un nome a caso), la pulizia dei temporanei all'avvio.
  - `fun newTemp(): File`
  - `fun keep(temp: File): File` — Sposta [temp] fra le copie tenute e ne da' il percorso.
  - `fun delete(path: String)`
  - `fun cleanTemps()` — Toglie tutti i temporanei rimasti (all'avvio di PampAI).
- `class DirectoryAiAssistFileStorage(private val root: File) : AiAssistFileStorage` — Lo spazio in una cartella: `tmp/` per i temporanei, `kept/` per le copie, nomi a caso.
- `interface AiAssistPdfPages` — Il taglio delle pagine di un PDF, in PampAI (PdfBox, con tetti di pagine, memoria e tempo). Un PDF che lo fa cadere da' `file_unreadable` e non chiude PampAI: l'engine prende ogni eccezione.
  - `fun count(file: File): Int` — Quante pagine ha [file]; lancia se il PDF e' rovinato.
  - `fun keep(file: File, from: Int, to: Int, out: File)` — Scrive in [out] solo le pagine [from]–[to] (da 1) di [file]. Il resto non resta in PampAI.
- `interface AiAssistIncoming` — Un file in arrivo da un indirizzo dell'app: il flusso, e alla fine il controllo dell'errore del tubo.
  - `val stream: InputStream`
  - `fun checkError()` — Dopo la fine del flusso: lancia se l'app ha chiuso con un errore (`ParcelFileDescriptor.checkError`).
  - `fun close()`
- `interface AiAssistFileReader` — Chi apre gli indirizzi dei file, in PampAI: [providerOwner] dice di chi e' il provider di un'autorita' (`resolveContentProvider`), [open] apre l'indirizzo in sola lettura.
  - `fun providerOwner(authority: String): String?`
  - `fun open(uri: String): AiAssistIncoming`
- `fun interface AiAssistFileModels` — Le capacita' dei file del modello che PampAI usera' per la prossima domanda di [caller] nella chat [chatId] (null: una chat nuova). PampAI le calcola dal modello di «Domande difficili, foto e documenti» (F9.12) o da quello scelto per la chat. Null: i file ora non si possono leggere (nessun modello pronto).
  - `fun capabilities(caller: AiAssistCaller, chatId: String?): AiAssistFileCapabilities?`
- `class AiAssistFileHost(val chats: AiAssistChatStore, val storage: AiAssistFileStorage, val pdfPages: AiAssistPdfPages, val reader: AiAssistFileReader, val models: AiAssistFileModels, val openActivity: Boolean = true)` — Cio' che PampAI da' all'ospite per i file (F9.13). Senza, l'ospite parla solo la 3 e a un'app nuova risponde 3: il ponte non le manda niente.
- `class AiAssistChatTurn(val chatId: String, val newChat: Boolean, val file: AiAssistChatFile?, val textChars: Int?, val intro: String?, val origin: String = OriginApp)` — La chat dei file di una domanda, come la riceve l'esecutore di PampAI ([AiAssistCall.chat]). PampAI ci trova la storia nel suo database (dal [chatId]), e da' al modello **a ogni domanda** il file della chat ([file], nella forma della chat e con le sue pagine), introdotto come dato ([intro]). [textChars] sono i caratteri del testo che Aria legge con questo modello.
  - `companion object`
    - `const val OriginApp`
    - `const val OriginPampai`
- `class AiAssistChatQueue` — La fila delle domande di una chat (§ 8.2): le domande della stessa chat, dall'app o scritte in PampAI, vanno **una dopo l'altra**. PampAI usa la stessa fila per le sue ([AiAssistHost.chatQueue]).
  - `suspend fun <T> withChat(chatId: String, onQueued: () -> Unit = {}, block: suspend () -> T): T` — Esegue [block] quando tocca a lui; [onQueued] si chiama subito se prima c'e' un'altra domanda.
  - `fun busy(chatId: String): Boolean` — C'e' una domanda in corso in [chatId]?
- `object AiAssistFileChecks` — Il controllo della forma della chat per il modello della domanda (§ 4.4): **prima** di chiamare il modello. Null se il modello legge la chat cosi' com'e'; altrimenti l'errore con cui PampAI propone cosa fare (`file_needs_text`, `file_no_reader`, `file_pages`). Una chat col testo va sempre.
  - `fun formFor(file: AiAssistChatFile, caps: AiAssistFileCapabilities?): AiAssistError?`

## `engine-ai-bridge/ai/bridge/assist/AiAssistClient.kt`

- `data class AiAssistClientConfig(val hostPackage: String = PampaiPackage, val devHostPackage: String? = PampaiDevPackage, val devBuild: Boolean? = null, val pollIntervalMillis: Long = 0L, val graceMillis: Long = 5_000L, val storePackage: String = StorePackage, val devStorePackage: String? = StoreDevPackage, val limits: AiAssistLimits = AiAssistLimits(), val devHostSigners: Map<String, Set<String>> = emptyMap(), val requireHistory: Boolean = false)` — Dove l'app cerca PampAI.
  - `companion object`
    - `const val PampaiPackage`
    - `const val PampaiDevPackage`
    - `const val StorePackage`
    - `const val StoreDevPackage`
    - `const val StoreActionOpen` — Come si apre Pampa Store alla pagina di un'app: l'azione dell'Account Pampa (`dev.pampa.account.OPEN`) con la sezione `app` e il pacchetto in `app`. E' il contratto di F9.1b per lo Store (che lo impara col passaggio all'engine 4.0); uno Store che non lo conosce si apre sulla sua prima pagina.
    - `const val StoreExtraSection`
    - `const val StoreSectionApp`
    - `const val StoreExtraApp`
    - `const val GalleryDebugPackage` — F10.13: la galleria (Fluid Glass) di debug e la bench, con la PampAI di prova dentro.
    - `const val GalleryBenchPackage`
    - `const val GalleryDebugCertSha256` — F10.13: l'impronta SHA-256 del certificato con cui sono firmate la debug e la bench della galleria **sul PC di Alessio** (la chiave di debug di Android Studio, CN=Android Debug). Un'altra macchina ha un'altra chiave: allora l'impronta si aggiunge in [devHostSigners]. Un dato pubblico, non un segreto.
    - `fun galleryHost(bench: Boolean = false, extraCertificates: Set<String> = emptySet()): AiAssistClientConfig` — F10.13: la configurazione di una build di sviluppo che parla con la PampAI di prova della galleria ([bench]: la bench, se no la debug), che ha un'altra firma. Fuori da una build di sviluppo il cliente la ignora.
- `data class AiAssistHostInfo(val packageName: String, val authority: String, val uid: Int)` — PampAI trovata: il pacchetto, l'autorita' dell'ospite dell'assistenza, l'uid (per riconoscere i suoi invii).
- `class AiAssistClient internal constructor(val config: AiAssistClientConfig, private val locate: () -> Located, private val connector: AiAssistConnector, private val io: CoroutineDispatcher, private val install: () -> Intent? = { null }, private val launch: (String) -> Intent? = { null }, private val attacher: AiAssistAttacher = AiAssistAttacher { _, _ -> throw IllegalStateEx…)` — Il cliente dell'assistenza, per le app: chiede a PampAI e riceve la risposta (F9.1).
  - `fun host(): AiAssistHostInfo?` — PampAI, se c'e' e ha la firma giusta.
  - `suspend fun check(): AiAssistStatus` — Cosa l'app puo' fare adesso: se mostrare il tasto «Chiedi ad Aria», quali compiti, il sì per la pagina. F9.13: con una PampAI che parla la 4, anche le capacita' dei file ([AiAssistStatus.files]) per il modello della prossima domanda.
  - `fun ask(request: AiAssistRequest): Flow<AiAssistProgress>` — Chiede a PampAI. Il primo stato e' quello vuoto (la domanda e' partita, o sta per), poi uno a ogni novita'; l'ultimo e' finito ([AiAssistProgress.finished]). F9.13: solo per le domande di testo; una domanda con una chat o un file va con [start].
  - `suspend fun run(request: AiAssistRequest): AiAssistProgress` — Chiede e aspetta la fine: l'ultimo stato.
  - `suspend fun answer(question: String, page: AiAssistPage? = null): AiAssistProgress` — Una domanda libera, con la pagina se c'e'.
  - `suspend fun start(request: AiAssistRequest): AiAssistStart` — **Avvia** una domanda con una chat ([AiAssistRequest.chat]) e, se c'e', un file ([AiAssistRequest.file]): torna il biglietto ([AiAssistStart.Started]) o il rifiuto ([AiAssistStart.Refused]). La domanda va avanti da sola: la si segue con [observe] e la si ferma solo con [cancel].
  - `fun observe(ticket: AiAssistTicket): Flow<AiAssistProgress>` — **Osserva** una domanda avviata con [start]: gli stati interi, l'ultimo finito. Smettere di raccogliere **non** ferma la domanda (la X, il visore chiuso): la fermano solo [cancel], la revoca, il blocco o il tempo. Su un biglietto di un altro processo (l'app riaperta) si riattacca con `assist_poll` finche' PampAI tiene la domanda (60 s dopo la fine);
  - `suspend fun cancel(ticket: AiAssistTicket): Boolean` — **Ferma** la domanda del biglietto (solo Ferma): `assist_cancel` a PampAI, che smette di lavorare; un file non ancora intero si butta con la chat in attesa. Vero se PampAI l'ha fermata.
  - `suspend fun chatInfo(chatId: String): AiAssistChatInfo` — F9.13 · Una chat dei file vista dall'app proprietaria (`assist_chat`): se c'e', la copia del file, l'ultima domanda e la sua risposta. A un'app bloccata o non autorizzata, solo `not_authorized` ([AiAssistChatInfo.error]).
  - `fun consentIntent(page: Boolean = false, file: Boolean = false): Intent?` — L'Activity di PampAI che chiede il sì: la prima volta per usare PampAI da quest'app, e per la pagina se [page] (**un foglio solo** per le due domande, F9.1b). Da aprire con `ActivityResultContracts.StartActivityForResult` (solo cosi' PampAI sa dal sistema chi chiede); il risultato si legge con [AiAssistConsent.resultOf]. Null se PampAI non c'e'.
  - `fun openChatIntent(chatId: String): Intent?` — F9.13 · «Continua in PampAI» e «Apri PampAI» delle proposte: l'Activity di passaggio di PampAI, che apre la chat [chatId] dentro «Dalle app» se e' di quest'app (§ 9). Da aprire con `StartActivityForResult`, cosi' PampAI sa dal sistema chi chiede. Null se PampAI non c'e'.
  - `fun installIntent(): Intent?` — «Installa PampAI» (F9.1b): Pampa Store alla pagina di PampAI, se lo Store c'e' ed e' firmato come l'app; uno Store che non conosce ancora quella pagina si apre sulla sua prima pagina. Null se lo Store non c'e': l'app mostra [AiAssistTexts.installHint]. Va usato solo per [AiAssistEntry.ActionInstall] e [AiAssistEntry.ActionUpdate], cioe' quando PampAI non c'e' o e' vecchia: mai per un'app non autorizzata.
  - `fun openIntent(): Intent?` — «Apri PampAI» (per aggiungere una chiave, [AiAssistEntry.ActionOpen]); null se PampAI non c'e'.

## `engine-ai-bridge/ai/bridge/assist/AiAssistConsent.kt`

- `interface AiAssistConsentStore` — Il registro delle scelte dell'utente per le app che chiedono a PampAI: il sì per **usare PampAI** da un'app (F9.1b: la prima volta PampAI chiede) e il sì per **la pagina**. Sta in PampAI (l'ospite), mai nell'app: se lo tenesse l'app, un'app potrebbe rispondersi da sola.
  - `fun appConsent(packageName: String): AiAssistConsentState` — Il sì per usare PampAI da [packageName]. [AiAssistConsentState.Denied] e' anche «bloccata».
  - `fun setAppConsent(packageName: String, consent: AiAssistConsentState)`
  - `fun pageConsent(packageName: String): AiAssistConsentState`
  - `fun setPageConsent(packageName: String, consent: AiAssistConsentState)`
  - `fun forget(packageName: String)` — Dimentica l'app: si torna a «non chiesto» per tutte le scelte (anche quella dei file).
  - `fun known(): Set<String>` — Le app di cui c'e' una scelta, per la pagina «App che usano PampAI».
  - `fun fileConsent(packageName: String): AiAssistConsentState` — F9.13: il terzo sì, **per i file** di [packageName] (la riga «Può mandare i file»). Sta solo in PampAI. Di serie «non chiesto»: un registro scritto prima di F9.13 non ha mai detto sì ai file.
  - `fun setFileConsent(packageName: String, consent: AiAssistConsentState)` — F9.13: scrive il sì per i file. Un registro che non lo sa tenere lo rifiuta: i file restano «non chiesto».
- `class InMemoryAiAssistConsentStore : AiAssistConsentStore` — Il registro in memoria: per le prove e per un ospite che non deve ricordare.
- `class SharedPreferencesAiAssistConsentStore(context: Context, name: String = "fluid-ai-assist-consents") : AiAssistConsentStore` — Il registro nelle `SharedPreferences` private dell'ospite (un file, [name]). Letture dalla copia in memoria, scritture con `apply`. Un processo solo: l'Activity del consenso e il provider devono stare nello stesso processo dell'ospite.
- `data class AiAssistConsentAnswer(val app: AiAssistConsentState, val page: AiAssistConsentState, val file: AiAssistConsentState = AiAssistConsentState.NotAsked)` — Cio' che l'utente ha scelto nel foglio di PampAI, come lo legge l'app ([AiAssistConsent.resultOf]). F9.13: [file], il sì per i file («non chiesto» da un PampAI di prima).
- `class AiAssistConsent(private val host: AiAssistHost)` — Le domande del consenso, nell'Activity di PampAI (come i luoghi dell'Account Pampa, F10.8). La domanda e' di PampAI, come un permesso di Android e' del sistema. Sono due, e stanno **in un foglio solo** quando servono tutte e due (F9.1b, scelta di Alessio):
  - `data class Choice(val label: String, val allowApp: Boolean, val allowPage: Boolean, val allowFile: Boolean = false)` — Un tasto del foglio: cosa vuol dire per l'app, per la pagina e (F9.13) per i file.
  - `sealed interface Step`
    - `data class Ask(val packageName: String, val appName: String, val askApp: Boolean, val askPage: Boolean, val askFile: Boolean = false, val keepDays: Int = AiAssistFileCapabilities.DefaultKeepDays, val history: Boolean = false) : Step` — Da chiedere all'utente con [question] e i tasti [choices]; poi [answer]. F9.13: [askFile] chiede il sì per i file (il terzo), con i giorni della copia ([keepDays]) presi dalle capacita' di PampAI.
    - `data class Decided(val app: AiAssistConsentState, val page: AiAssistConsentState, val file: AiAssistConsentState = AiAssistConsentState.NotAsked) : Step` — Gia' deciso: niente da chiedere. F9.13: anche [file], il sì per i file.
    - `data object Refused : Step` — Non si chiede: chi chiama non si sa o non e' in tabella.
  - `fun begin(callingPackage: String?, withPage: Boolean = false, withFile: Boolean = false): Step` — Cosa fare per una richiesta di [callingPackage] (dal sistema) che vuole anche la pagina se [withPage]. Un'app gia' rifiutata non viene richiesta ([Step.Decided] col «no»).
  - `fun answer(ask: Step.Ask, choice: Choice): Step.Decided` — La risposta dell'utente a [ask] con [choice]. Con «Non consentire» la prima volta, l'app e' rifiutata e la pagina resta da chiedere (non serve piu'); con «Senza la pagina» l'app puo' chiedere e la pagina e' negata. F9.13: col file, «Non consentire» la prima volta rifiuta l'app; con l'app gia' consentita rifiuta solo i file, e il «no» si ricorda.
  - `companion object`
    - `const val ACTION` — L'azione dell'Activity del consenso di PampAI.
    - `const val EXTRA_WITH_PAGE` — L'extra della richiesta: l'app vuole anche mandare la pagina (un foglio solo per le due domande).
    - `const val EXTRA_CONSENT` — L'extra del risultato per la pagina: `allowed`, `denied` o `not_asked`.
    - `const val EXTRA_APP_CONSENT` — L'extra del risultato per l'app (F9.1b).
    - `const val EXTRA_WITH_FILE` — F9.13: l'extra della richiesta, l'app vuole mandare il file aperto (`consentIntent(file = true)`).
    - `const val EXTRA_FILE_CONSENT` — F9.13: l'extra del risultato per i file.
    - `fun isRequest(intent: Intent?): Boolean` — E' una richiesta di consenso?
    - `fun wantsPage(intent: Intent?): Boolean` — La richiesta vuole anche la pagina?
    - `fun wantsFile(intent: Intent?): Boolean` — F9.13: la richiesta vuole il sì per i file?
    - `fun callerOf(activity: Activity, policy: AiAssistPolicy? = null): String?` — Chi chiede, dal sistema, se ha la stessa firma dell'ospite; altrimenti null. Senza `startActivityForResult` il sistema non lo dice, e la risposta e' null. F10.13: con [policy] di un ospite di sviluppo vale anche un pacchetto del suo elenco ([AiAssistPolicy.devSigners]) con l'impronta giusta.
    - `fun resultIntent(decided: Step.Decided): Intent` — Il risultato da restituire all'app ([Activity.setResult] con `RESULT_OK`).
    - `fun resultOf(resultCode: Int, intent: Intent?): AiAssistConsentAnswer?` — La scelta letta dall'app, dal risultato dell'Activity di PampAI (aperta con `AiAssistClient.consentIntent()` e `ActivityResultContracts.StartActivityForResult`): null se PampAI non c'e' o l'utente e' uscito senza scegliere.

## `engine-ai-bridge/ai/bridge/assist/AiAssistFileChats.kt`

- `class AiAssistFileChats internal constructor(private val file: File?, private val salt: ByteArray, private val capacity: Int = DefaultCapacity, private val clock: () -> Long = { System.currentTimeMillis() })` — F9.13 · Il registro dell'app (§ 8.5 della bozza): quale chat di PampAI va con quale file, per «Riprendi la conversazione» nel visore. **La chiave la da' l'app**: un'[identity] stabile del file (l'id nel suo indice, o server + share + id del NAS) e una [revision] del contenuto.
  - `fun chatFor(identity: String, revision: String): String?` — Il nome segreto della chat di questo file **con questa revisione**, se c'e'.
  - `fun remember(identity: String, revision: String, chatId: String)` — Ricorda la chat [chatId] per il file ([identity], [revision]). Le voci dello stesso file con un'altra revisione restano (la loro chat c'e' ancora in PampAI) ma non si trovano piu' con la revisione nuova.
  - `fun forgetChat(chatId: String)` — La chat non c'e' piu' in PampAI (`assist_chat` con `exists = false`): le sue voci si tolgono.
  - `val size: Int get()` — Quanti file ricorda.
  - `companion object`
    - `const val DefaultCapacity`
    - `fun open(context: Context, capacity: Int = DefaultCapacity): AiAssistFileChats` — Il registro di [context], in `noBackupFilesDir`, col suo sale (creato la prima volta).
    - `fun inDirectory(dir: File, capacity: Int = DefaultCapacity, clock: () -> Long = { System.currentTimeMillis() }): AiAssistFileChats` — Lo stesso in una cartella qualunque (per le prove).
    - `fun inMemory(capacity: Int = DefaultCapacity): AiAssistFileChats` — Un registro solo in memoria.

## `engine-ai-bridge/ai/bridge/assist/AiAssistFileEntry.kt`

- `object AiAssistFileNames` — Il nome di un file come puo' passare (§ 5.1): senza cartelle, senza caratteri di controllo, al piu' 120 caratteri.
  - `const val MaxChars`
  - `fun clean(name: String): String` — «../../Contratto\taffitto.pdf» → «Contratto affitto.pdf». Mai vuoto: «file».
- `object AiAssistFileOffer` — Le proposte della card dopo un errore dei file (§ 4.4 e § 12): cosa offrire alla persona. Il visore non riceve mai il nome del modello: dove PampAI propone «Torna a <modello di prima>», l'app offre [OpenPampai].
  - `const val SendAsText` — Rimandare lo stesso file come testo, nella stessa chat (`file_needs_text`).
  - `const val ChoosePages` — Il foglio delle pagine (`file_pages`).
  - `const val OpenPampai` — Aprire la chat in PampAI, dove la proposta ha il nome del modello.
  - `const val ReadText` — «Leggi testo» del visore, per un PDF senza testo.
  - `const val Retry` — Riprovare con un indirizzo nuovo e un `sendId` nuovo.
  - `const val Resend` — Rimandare il file scaduto con la domanda (§ 8.4).
  - `const val NewChat` — La chat non c'e' piu': pillola e domanda vanno in una chat nuova.
  - `const val Consent` — Il foglio del sì di PampAI.
  - `const val UpdatePampai` — Aggiornare PampAI.
  - `const val ContinueInPampai` — «Continua in PampAI», a risposta finita o fermata.
  - `fun forError(error: AiAssistError, followUp: Boolean = false, canReadText: Boolean = false, open: Boolean = true): List<String>` — Cosa offrire per [error]. [followUp] e' vero per una domanda dopo la prima nella stessa chat (allora le pagine si possono anche cambiare aprendo PampAI); [canReadText] se il visore ha «Leggi testo»; [open] se PampAI ha l'Activity di passaggio (`files.open`).
- `object AiAssistFileEntry` — Come si mostra il tasto «Chiedi ad Aria» nel visore di un file (§ 15): acceso, o spento con la riga e il tasto accanto. Parte da [AiAssistEntry] (PampAI assente, vecchia, senza chiave, l'app non autorizzata) e aggiunge i casi dei file: PampAI senza la 4, il «no» ai file, la cartella sicura, e il [plan] del file (tipo non leggibile, troppo grande, foto senza un modello che la guardi, PDF senza testo).
  - `const val ActionUpdateApp`
  - `fun of(status: AiAssistStatus?, plan: AiAssistFilePlan?, language: String = "it", appName: String? = null): AiAssistEntry`

## `engine-ai-bridge/ai/bridge/assist/AiAssistFileTypes.kt`

- `object AiAssistFileTypes` — La matrice dei tipi della versione 1 (§ 5.2 della bozza): quali file hanno una forma testo, quali sono foto, quali sono della famiglia «testo» (che va **sempre** come testo in UTF-8), e il riconoscimento del tipo vero **dai primi byte**, che PampAI usa per non credere al tipo dichiarato.
  - `const val Pdf`
  - `const val Jpeg`
  - `const val Png`
  - `const val Webp`
  - `const val Heic`
  - `const val Heif`
  - `const val Docx`
  - `const val Xlsx`
  - `const val Pptx`
  - `const val Odt`
  - `const val Ods`
  - `const val Odp`
  - `const val Rtf`
  - `const val RtfText`
  - `const val Epub`
  - `const val Eml`
  - `val Photos: Set<String>` — Le foto della versione 1 (le altre, AVIF, RAW, TIFF, PSD, SVG, sono per dopo: § 25).
  - `val Documents: Set<String>` — I documenti che hanno una forma testo estratta dall'app (oltre alla famiglia «testo»).
  - `fun baseMime(mime: String): String` — Il MIME senza parametri, minuscolo: `Text/Plain; charset=utf-8` → `text/plain`.
  - `fun isPdf(mime: String): Boolean`
  - `fun isPhoto(mime: String): Boolean`
  - `fun isTextFamily(mime: String): Boolean` — La famiglia «testo» (testo, codice, Markdown, JSON, CSV, XML…): va sempre come testo in UTF-8.
  - `fun hasTextForm(mime: String): Boolean` — Il tipo ha una forma testo (un documento della tabella, o la famiglia «testo»)?
  - `enum class Sniffed` — Il tipo vero riconosciuto dai primi byte.
  - `fun sniff(head: ByteArray, length: Int = head.size): Sniffed` — Il tipo dai primi byte ([head], almeno i primi 32 se ci sono): PDF (`%PDF-` nei primi 1024 byte, come li cerca Acrobat), JPEG, PNG, WebP, HEIC/HEIF (`ftyp` con una marca HEIF) e ZIP (i documenti Office, OpenDocument, EPUB).
  - `fun matches(mime: String, sniffed: Sniffed): Boolean` — I primi byte vanno d'accordo col tipo dichiarato [mime] di un originale?

## `engine-ai-bridge/ai/bridge/assist/AiAssistFiles.kt`

- `data class AiAssistPageRange(val from: Int, val to: Int, val of: Int? = null)` — Un intervallo di pagine di un PDF, da 1: [from]–[to] di [of] pagine del file (null se non si sa). [count] e' quante pagine sono.
  - `val count: Int get()`
  - `val valid: Boolean get()` — Vero se le pagine stanno nel file: da 1, [to] non prima di [from], non oltre [of].
  - `val whole: Boolean get()` — Tutte le pagine del file?
  - `companion object`
    - `fun around(viewed: Int, limit: Int, of: Int): AiAssistPageRange` — L'intervallo di serie (§ 6 della bozza): lungo al piu' [limit] pagine, **attorno alla pagina guardata** [viewed] (da 1), dentro le [of] pagine del file. Con un file corto, tutto il file.
- `data class AiAssistFileCapabilities(val version: Int = Version, val consent: AiAssistConsentState = AiAssistConsentState.NotAsked, val open: Boolean = false, val keepDays: Int = DefaultKeepDays, val routed: Boolean = false, val cost: String? = null, val original: Original = Original(), val text: Text = Text())` — Le capacita' dei file per la **prossima domanda** dell'app, come le annuncia PampAI in `assist_scope` (blocco `files`, § 4.2 della bozza): descrivono il modello che PampAI usera' per quella domanda, senza nomi di modelli ne' di servizi.
  - `data class OriginalType(val mime: String, val pages: Int? = null)` — Un tipo letto cosi' com'e': il MIME e, per un PDF, quante pagine al piu'.
  - `data class Original(val maxBytes: Long = DefaultOriginalMaxBytes, val types: List<OriginalType> = emptyList())` — Gli originali: il tetto in byte (25 MB, o meno se il servizio regge meno) e i tipi.
    - `fun type(mime: String): OriginalType?` — Il tipo [mime] fra quelli letti cosi' come sono (senza parametri, minuscolo), se c'e'.
  - `data class Text(val maxBytes: Long = DefaultTextMaxBytes, val chars: Int = DefaultTextChars, val pages: Int = DefaultTextPages)` — Il testo: [maxBytes] il tetto in UTF-8 di quello che l'app manda (2 MiB), [chars] i caratteri che Aria legge davvero con questo modello, [pages] le pagine di un PDF mandato come testo, al piu'.
  - `val seesPhotos: Boolean get()` — Il modello di adesso guarda le foto?
  - `fun plan(file: AiAssistFileInfo, viewedPage: Int = 1): AiAssistFilePlan` — La forma da mandare per [file] (§ 4.3): l'**originale** se il tipo e' fra [Original.types] e sta nel tetto, se no il **testo** (se il file ne ha), se no niente, col motivo. Per un PDF piu' lungo di quello che il modello legge, le pagine di serie stanno attorno a [viewedPage].
  - `companion object`
    - `const val Version`
    - `val KnownVersions: Set<Int>` — Le versioni del blocco `files` che questo engine sa parlare.
    - `const val DefaultKeepDays`
    - `const val DefaultOriginalMaxBytes: Long` — 25 MB (scelta 6 di Alessio, § 22): il tetto di un originale.
    - `const val DefaultTextMaxBytes: Long` — 2 MiB in UTF-8: il tetto del testo che l'app manda.
    - `const val DefaultTextChars` — I caratteri che Aria legge di serie, a occhio (29/11): il valore vero viene da `fileTextChars` del modello.
    - `const val DefaultTextPages` — Le pagine di un PDF mandato come testo, al piu'.
    - `const val CostFree`
    - `const val CostLow`
    - `const val CostMedium`
    - `const val CostHigh`
    - `val Costs: Set<String>`
    - `fun forModel(reading: dev.antigravity.fluidengine.ai.provider.AiFileReading, textChars: Int, cost: String?): AiAssistFileCapabilities` — Il blocco `files` per un modello (§ 18.6, per PampAI): i tipi che [reading] legge cosi' come sono (con le pagine di un PDF), il tetto di un originale (il minore fra i 25 MB e quello del servizio), i caratteri del testo ([textChars], da `AiOrchestratorConfig.fileTextChars`) e il segno di costo ([cost], da `AiFileCost`). Il sì e `open` li mette l'ospite.
    - `fun textOnly(chars: Int = DefaultTextChars, cost: String? = null): AiAssistFileCapabilities` — Le capacita' prudenti, quando un servizio non e' verificato: solo testo (§ 21).
- `data class AiAssistFileInfo(val name: String, val type: String, val size: Long? = null, val pageCount: Int? = null, val hasText: Boolean? = null, val sensitive: Boolean = false)` — Il file aperto nel visore, come lo descrive l'app per scegliere la forma ([AiAssistFileCapabilities.plan]). Niente percorsi: il nome della pillola, il tipo, il peso se si sa, le pagine di un PDF, e se ha un testo.
- `data class AiAssistFilePlan(val form: String?, val pages: AiAssistPageRange? = null, val pageLimit: Int? = null, val textChars: Int? = null, val size: Long? = null, val cost: String? = null, val keepDays: Int = AiAssistFileCapabilities.DefaultKeepDays, val error: AiAssistError? = null)` — La scelta della forma per un file (§ 4.3). [form] e' [AiAssistFileForm.Original], [AiAssistFileForm.Text] o null quando Aria non puo' leggerlo ([error] dice perche'). [pages] e' l'intervallo di un PDF quando il file ha piu' pagine di quelle che il modello legge ([pageLimit]); [cost] e [keepDays] sono per «Cosa vede Aria».
  - `val sendable: Boolean get()`
  - `fun withPages(range: AiAssistPageRange): AiAssistFilePlan` — Le pagine scelte dalla persona nel foglio «cambia»: valgono se stanno nel file e non sono piu' di [pageLimit]; altrimenti l'errore `file_pages` col numero vero.
- `object AiAssistFileForm` — Le forme di un file nella versione 1: una sola per chat.
  - `const val Original` — Il file com'e' (il PDF, la foto): per un modello che lo legge.
  - `const val Text` — Il testo estratto dall'app, sempre `text/plain; charset=utf-8`.
  - `const val TextMime` — Il MIME della forma testo.
  - `val All: Set<String>`
- `sealed interface AiAssistChat` — La chat di una domanda (protocollo 4): una nuova, che nasce col file, o una che c'e' gia', dal suo nome segreto. F8.63 (K-05, protocollo 5): con `history = full` anche una chat di **testo**, che nasce senza file.
  - `data object New : AiAssistChat` — Una chat nuova: nasce col file della domanda, o (protocollo 5, `history = full`) senza file.
  - `class Existing(val chatId: String) : AiAssistChat` — Una chat che c'e' gia': [chatId] e' il nome segreto che PampAI ha dato all'app.
- `class AiAssistFile(val name: String, val type: String, val form: String, val source: AiAssistFileSource, val pages: AiAssistPageRange? = null)` — Il file da mandare con una domanda (`files[0]` di `assist_ask`): il nome della pillola (senza cartelle), il tipo del file per la persona, la forma scelta con `plan`, le pagine di un PDF e la **sorgente gia' aperta dall'app**. L'app non inoltra mai l'Uri di un'altra app: anche un file arrivato con «Apri con» lo apre lei e ne passa il flusso.
  - `val mime: String get()` — Il MIME della forma che passa: il tipo del file per l'originale, il testo in UTF-8 per il testo.
- `data class AiAssistTicket(val sendId: String, val requestId: String, val chatId: String?)` — Il biglietto di una domanda partita con `AiAssistClient.start`: [sendId] (l'id dell'invio, dell'app), [requestId] (della domanda, di PampAI) e [chatId] (il nome segreto della chat). Con il biglietto l'app osserva la domanda (`observe`), anche dopo averla nascosta, e la ferma (`cancel`). [toString] non mostra il nome della chat.
- `sealed interface AiAssistStart` — L'esito di `AiAssistClient.start`: la domanda e' partita ([Started]) o e' stata rifiutata prima ([Refused]).
  - `data class Started(val ticket: AiAssistTicket) : AiAssistStart`
  - `data class Refused(val error: AiAssistError) : AiAssistStart`
- `data class AiAssistFileUse(val form: String, val pages: AiAssistPageRange? = null, val chars: Int? = null, val ofChars: Int? = null, val type: String? = null)` — Cosa Aria ha avuto del file in una domanda (l'evento `attachment used`, la riga piccola della card): la forma e la parte data al modello, le pagine di un PDF o i caratteri ([chars] di [ofChars]) di un testo.
- `data class AiAssistChatInfo(val exists: Boolean, val text: Boolean = false, val filePresent: Boolean = false, val fileUntilMillis: Long? = null, val questions: Int = 0, val lastAtMillis: Long? = null, val last: AiAssistChatLast? = null, val error: AiAssistError? = null)` — Una chat dei file come la vede l'app proprietaria (`assist_chat`, § 8.4 e § 13): se c'e', se la copia del file c'e' ancora ([filePresent]) e fino a quando ([fileUntilMillis]), quante domande, l'ultima e la sua risposta ([last]: per far ricomparire la risposta nel visore riaperto dopo che l'app e' morta, UX-153).
- `data class AiAssistChatLast(val question: String, val answer: String, val outcome: String, val requestId: String? = null)` — L'ultima domanda di una chat, con la sua risposta e l'esito (`done` o il codice dell'errore).

## `engine-ai-bridge/ai/bridge/assist/AiAssistHost.kt`

- `data class AiAssistLimits(val maxInputChars: Int = 24_000, val maxOutputChars: Int = 32_000, val maxPerApp: Int = 2, val maxTotal: Int = 4, val startsPerMinute: Int = 30, val minTimeoutMillis: Long = 1_000L, val maxTimeoutMillis: Long = 120_000L, val flushMillis: Long = 50L, val keepMillis: Long = 60_000L, val fileOpenMillis: Long = 60_000L, val fileStallMillis: Long = 15_000L, val fileTransferMillis: Long = 120_000L, val fileKeepDays: Int = AiAssistFileCapabilities.DefaultKeepDays, val sendIdMillis: Long = 600_000L)` — I numeri dell'ospite dell'assistenza. Quelli di serie sono «a occhio» (26/11/2026), coi motivi nel contratto di F9.1 (§ 6 e § 8): stanno lontani dal buffer di Binder (1 MB per processo, meta' per le transazioni a senso unico) e dal contesto dei tre fornitori di PampAI.
- `class AiAssistHost(private val executor: AiAssistExecutor, val consents: AiAssistConsentStore, val policy: AiAssistPolicy = AiAssistPolicy(), val limits: AiAssistLimits = AiAssistLimits(), private val ready: () -> ReadyState = { ReadyState(true) }, private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.De…, private val clock: () -> Long = { System.nanoTime() / 1_000_000L }, private val history: AiAssistHistory? = null, private val wallClock: () -> Long = { System.currentTimeMillis() }, val files: AiAssistFileHost? = null, private val log: ((String) -> Unit)? = null, private val io: CoroutineDispatcher = Dispatchers.IO, val texts: AiAssistTextChats? = null)` — L'ospite dell'assistenza, **senza Android**: il pezzo che PampAI tiene per tutta la vita del processo (nel suo grafo) e che `AiAssistHostProvider` usa per ogni chiamata. Riceve chiamanti gia' verificati dal sistema ([AiAssistCaller]) e decide, nell'ordine:
  - `val chatQueue: AiAssistChatQueue` — F9.13: la fila delle chat (§ 8.2). PampAI la usa anche per le domande scritte nella stessa chat, cosi' vanno una dopo l'altra con quelle dell'app.
  - `val fileKeepDays: Int get()` — F9.13: i giorni della copia di un file dall'ultima domanda (per il foglio del sì).
  - `fun setAppConsent(packageName: String, consent: AiAssistConsentState)` — Il sì per usare PampAI da un'app (F9.1b). Il «no» ([AiAssistConsentState.Denied]) e' anche il blocco: da subito `not_authorized`, e le sue domande in corso si fermano.
  - `fun setBlocked(packageName: String, blocked: Boolean)` — Blocca (il «no» di [setAppConsent]) o sblocca (il sì) un'app.
  - `fun setPageConsent(packageName: String, consent: AiAssistConsentState)` — Il sì per la pagina di un'app. Toglierlo ferma le sue domande in corso che hanno una pagina.
  - `fun setFileConsent(packageName: String, consent: AiAssistConsentState)` — F9.13: il sì per i file di un'app («Può mandare i file»). Toglierlo ferma le sue domande con un file in corso e blocca le domande **dall'app** nelle chat che ci sono (`consent_required`, `needs: ["file"]`). In PampAI la persona continua come vuole.
  - `fun forget(packageName: String)` — Dimentica un'app: tutte le scelte tornano «da chiedere»; le sue domande in corso si fermano.
  - `fun inFlight(packageName: String): Int` — Le domande in corso di [packageName].
  - `fun cancelAll()` — Ferma tutte le domande in corso (PampAI chiude, l'utente spegne l'assistenza).
  - `fun ownedChat(packageName: String, chatId: String?): AiAssistChatRecord?` — F9.13: la chat [chatId] se e' **pronta** e di [packageName], altrimenti null (anche per un'app bloccata: chi chiama controlla il blocco prima). La usano `assist_ask`, `assist_chat` e l'Activity di passaggio.
  - `fun sweepFiles(startup: Boolean = false)` — F9.13: toglie le copie scadute (30 giorni dopo l'ultima domanda), e all'avvio ([startup]) le chat in attesa e i temporanei rimasti. PampAI la chiama anche da un lavoro periodico: al piu' un giorno di ritardo.

## `engine-ai-bridge/ai/bridge/assist/AiAssistHostProvider.kt`

- `abstract class AiAssistHostProvider : ContentProvider()` — L'ospite dell'assistenza, per PampAI: un `ContentProvider` «solo `call`» con autorita' `<applicationId>.ai.assist`, `exported="true"` **senza `android:permission`** e il meta-data `dev.antigravity.fluidengine.ai.ASSIST_HOST` con valore `4` (F9.13; `3` per un ospite senza i file; F8.63: `5` con le chat di testo).
  - `abstract fun host(): AiAssistHost` — L'ospite del processo: lo stesso oggetto per ogni chiamata (le domande in corso vivono li').
  - `companion object`
    - `const val MemoryTimeoutMillis: Long` — Quanto aspetta al piu' la memoria per un metodo dei ricordi: 10 s, a occhio (27/11/2026; una scrittura cifrata).
- `class AiAssistContentFileReader(context: android.content.Context) : AiAssistFileReader` — F9.13 · Chi apre gli indirizzi dei file, in PampAI: il proprietario del provider dal sistema (`resolveContentProvider`), e l'indirizzo in sola lettura col descrittore, cosi' alla fine si controlla l'errore del tubo (`checkError`: l'app ha chiuso con un errore, o e' morta a meta').

## `engine-ai-bridge/ai/bridge/assist/AiAssistModel.kt`

- `data class AiAssistTask(val kind: String, val text: String, val style: String? = null, val instruction: String? = null, val textLanguage: String? = null, val targetLanguage: String? = null)` — Cosa l'app chiede a PampAI: il tipo ([kind]), il testo (la domanda, o il testo da riscrivere o riassumere) e, per riscrivere e riassumere, lo stile. I valori sono testi e non un enum: un compito nuovo si aggiunge senza rompere chi c'era, e un ospite che non lo conosce risponde `needs_update`.
  - `companion object`
    - `const val KindAnswer` — Una domanda libera. Ambito [AiAssistPolicy.ScopeAnswer].
    - `const val KindRewrite` — Riscrivere un testo dell'utente con uno stile `Style*`. Ambito [AiAssistPolicy.ScopeRewrite].
    - `const val KindSummarize` — Riassumere un testo in una forma `Form*`. Ambito [AiAssistPolicy.ScopeSummarize].
    - `const val StyleProofread` — Correggi: ortografia e grammatica, senza cambiare il tono.
    - `const val StyleRewrite` — Riscrivi: lo stesso significato, parole nuove.
    - `const val StyleFriendly` — Cordiale.
    - `const val StyleProfessional` — Professionale.
    - `const val StyleConcise` — Breve.
    - `const val FormSummary` — Un riassunto in un paragrafo.
    - `const val FormKeyPoints` — I punti chiave, uno per riga.
    - `const val FormList` — Un elenco.
    - `const val FormTable` — Una tabella.
    - `const val KindTranslate` — K-02 · Tradurre un testo dell'utente nella lingua [targetLanguage] (BCP-47). Solo nel protocollo 5, ambito [AiAssistPolicy.ScopeTranslate].
    - `const val StyleClarify` — K-02 · Rendi più chiaro: più chiaro e riordinato, **nessun contenuto tolto**. Solo nel protocollo 5.
    - `const val StyleCustom` — K-02 · Riscrivi con l'[instruction] dell'utente. Solo nel protocollo 5.
    - `const val MaxInstructionChars` — K-02 · Il tetto dell'istruzione di [StyleCustom].
    - `val Kinds: Set<String>` — I compiti che conoscono il protocollo 3 e il 4.
    - `val KindsV5: Set<String>` — K-02 · I compiti del protocollo 5: quelli di prima e [KindTranslate]. `dictate` arriverà con K-01.
    - `val RewriteStyles: List<String>` — Gli stili di [KindRewrite], nell'ordine di Writing Tools.
    - `val WritingStyles: List<String>` — K-02 · Gli stili di [KindRewrite] nel protocollo 5: quelli di Writing Tools, [StyleClarify] e [StyleCustom].
    - `val SummaryForms: List<String>` — Le forme di [KindSummarize], nell'ordine di Writing Tools.
    - `fun answer(question: String): AiAssistTask`
    - `fun rewrite(text: String, style: String = StyleRewrite): AiAssistTask`
    - `fun summarize(text: String, form: String = FormSummary): AiAssistTask`
    - `fun proofread(text: String, textLanguage: String? = null): AiAssistTask` — K-02 · Correggi: solo ortografia, grammatica e punteggiatura (D-04), nella lingua [textLanguage] se si sa.
    - `fun clarify(text: String, textLanguage: String? = null): AiAssistTask` — K-02 · Rendi più chiaro.
    - `fun rewriteWith(text: String, instruction: String, textLanguage: String? = null): AiAssistTask` — K-02 · Riscrivi con un'istruzione libera ([MaxInstructionChars] al più).
    - `fun translate(text: String, to: String, from: String? = null): AiAssistTask` — K-02 · Traduci in [to] (BCP-47), dalla lingua [from] se si sa (altrimenti la rileva PampAI).
- `class AiAssistField internal constructor(val text: String)` — K-05 · Il testo del campo in cui l'utente scrive, da aggiungere a una domanda (Chiedi ad Aria della tastiera). **Solo col sì di quella domanda**: [ofThisQuestion] da' null se l'utente non ha acceso «Testo del campo» per questa domanda, e l'app non ha altro modo di farlo. Il sì non passa da una domanda all'altra.
  - `companion object`
    - `fun ofThisQuestion(text: String?, yesForThisQuestion: Boolean): AiAssistField?` — Il campo per **questa** domanda: [yesForThisQuestion] e' il sì dato per questa domanda (il chip «Testo del campo» acceso); falso, o un campo vuoto, danno null. I caratteri di controllo si tolgono, gli a capo restano.
- `class AiAssistPage(title: String, lines: List<String> = emptyList(), selection: String? = null, kind: String? = null)` — La pagina che l'utente ha davanti, scritta dall'app (`assistente-vede-la-pagina`): un titolo, un tipo facoltativo, le righe visibili e la selezione. **Nient'altro**: il formato non ha posto per identificativi, indirizzi o dati nascosti. Corta per costruzione: ogni campo ha un tetto e il totale non supera [MaxTotalChars] caratteri (circa 600 gettoni);
  - `val title: String`
  - `val lines: List<String>`
  - `val selection: String?`
  - `val kind: String?`
  - `val truncated: Boolean` — Vero se qualcosa e' stato tagliato per stare nei tetti.
  - `val length: Int get()` — Quanti caratteri passano in tutto.
  - `fun preview(): String` — Il testo che passa a PampAI, come lo legge una persona: il titolo, le righe e la selezione. Lo mostra il chip «Questa pagina» quando si chiede cosa passa.
  - `companion object`
    - `const val MaxTitleChars`
    - `const val MaxKindChars`
    - `const val MaxLines`
    - `const val MaxLineChars`
    - `const val MaxSelectionChars`
    - `const val MaxTotalChars`
- `data class AiAssistRequest(val task: AiAssistTask, val page: AiAssistPage? = null, val tools: String = ToolsCaller, val language: String = "it", val timeoutMillis: Long = DefaultTimeoutMillis, val chat: AiAssistChat? = null, val file: AiAssistFile? = null, val history: String? = null, val field: AiAssistField? = null)` — Una domanda a PampAI.
  - `companion object`
    - `const val ToolsCaller`
    - `const val ToolsCallerOnly`
    - `const val ToolsNone`
    - `const val DefaultTimeoutMillis` — 60 s: a occhio (26/11/2026), una risposta con due giri di tool. Il tetto dell'ospite e' 120 s.
    - `const val HistoryNone` — K-05 · Non resta niente: dettatura, strumenti di scrittura, incognito, campi privati (D-16).
    - `const val HistoryFull` — K-05 · La domanda crea o allunga una chat di testo dell'app in PampAI (Chiedi ad Aria, D-16).
    - `val Histories: Set<String>` — I valori di `history` che questa versione conosce.
- `data class AiAssistStatusLine(val line: String, val app: String? = null, val kind: String? = null, val icon: String? = null, val thought: String? = null, val title: String? = null)` — La riga di cosa fa PampAI (F9.4, R4). [line] e' una **frase fissa** dell'engine (`AiStatusPhrases`: «Leggo il meteo», «Ci ragiono…»), mai testo libero del modello o di un tool; [app] e' l'app di cui PampAI usa gli strumenti, per l'icona (Fluid Weather accanto a «Leggo il meteo»).
  - `val thinking: Boolean get()` — PampAI pensa (non usa uno strumento).
  - `fun step(): AiStatusStep` — Lo stesso, come passo della sequenza.
- `data class AiAssistReceipt(val line: String, val app: String? = null, val outcome: String = OutcomeDone)` — La ricevuta di un'azione fatta durante la domanda: una riga, l'app, l'esito.
  - `companion object`
    - `const val OutcomeDone`
    - `const val OutcomeUncertain` — L'effetto non e' certo (una risposta persa): da verificare nell'app, mai da ripetere da soli.
    - `const val OutcomeFailed`
- `data class AiAssistError(val code: String, val retryAfterMillis: Long? = null, val reason: String? = null, val needs: Set<String> = emptySet(), val maxBytes: Long? = null, val pages: Int? = null)` — Un errore dell'assistenza: un **codice fisso**, mai il testo di un'eccezione o di un fornitore (che potrebbe portare una chiave). Le parole le mette l'engine ([message]).
  - `fun message(language: String = "it"): String` — Le parole per l'utente, in italiano o in inglese.
  - `val retryable: Boolean` — Se ha senso offrire «Riprova» con la stessa domanda (F9.1d). Sì quando la stessa domanda puo' andare dopo: [Timeout], [Interrupted], [Failed] (e ogni codice sconosciuto), [Busy] e [LimitReached] (dopo [retryAfterMillis]), [ConsentRequired] (riprovare riapre il foglio del sì).
  - `val needsHistory: Boolean get()` — F8.63 (K-05): PampAI va aggiornata al protocollo 5 per questa app o questa domanda ([NeedsHistory]).
  - `companion object`
    - `const val NotInstalled`
    - `const val NeedsUpdate`
    - `const val NotAuthorized`
    - `const val ConsentRequired`
    - `const val NotReady`
    - `const val LimitReached`
    - `const val Busy`
    - `const val TooLarge`
    - `const val Cancelled`
    - `const val Timeout`
    - `const val Interrupted`
    - `const val Failed`
    - `const val FileUnsupported` — Il tipo non si legge in nessuna forma, o i primi byte sono di un altro tipo.
    - `const val FileTooLarge` — Oltre il tetto della forma ([maxBytes]), anche scoperto durante la lettura.
    - `const val FilePages` — Piu' pagine di quelle che il modello legge ([pages]), anche a una domanda dopo.
    - `const val FileNeedsText` — A una domanda dopo, il modello non legge l'originale della chat: serve il testo.
    - `const val FileNoReader` — Una foto, e un modello che non guarda le foto.
    - `const val FileNoText` — Il testo e' vuoto (un PDF scansito senza «Leggi testo»).
    - `const val FileUnreadable` — L'indirizzo scaduto o chiuso, la sorgente ferma, il tubo con un errore, il file rovinato.
    - `const val FileChanged` — Sono arrivati piu' o meno byte del peso dichiarato: il file e' cambiato mentre partiva.
    - `const val FileExpired` — La copia del file nella chat e' scaduta (30 giorni dall'ultima domanda): va rimandato.
    - `const val ChatNotFound` — La chat non c'e' (tolta, d'altri, o mai pronta).
    - `const val FileSensitive` — Il file sta nella cartella sicura: **solo nell'app**, non passa mai sul filo. Il provider dell'engine e l'estrazione del testo rifiutano una sorgente `sensitive` prima di creare qualunque indirizzo.
    - `val FileCodes: Set<String>` — I codici dei file (F9.13).
    - `val Codes: Set<String>` — I codici che questa versione conosce; un codice sconosciuto si legge come [Failed].
    - `const val NeedsApp` — Manca il sì per usare PampAI da quest'app (la prima volta, F9.1b).
    - `const val NeedsPage` — Manca il sì per la pagina.
    - `const val NeedsFile` — Manca il sì per i file (F9.13); con [NeedsUpdate], manca la 4.
    - `const val NeedsHistory` — F8.63 (K-05): con [NeedsUpdate], PampAI non parla il protocollo 5 (`history`, le chat di testo, gli strumenti della tastiera). L'app non le manda niente e mostra «Aggiorna PampAI».
- `data class AiAssistProgress(val text: String = "", val status: AiAssistStatusLine? = null, val receipts: List<AiAssistReceipt> = emptyList(), val done: Boolean = false, val error: AiAssistError? = null, val steps: List<AiStatusStep> = emptyList(), val workMillis: Long? = null, val chatId: String? = null, val fileReceivedBytes: Long? = null, val fileUse: AiAssistFileUse? = null, val textLanguage: String? = null, val lost: Set<String> = emptySet())` — Lo stato di una domanda, **intero** e immutabile: il testo arrivato finora, la riga di stato, le ricevute, se e' finita e come. `AiAssistClient.ask` ne emette uno a ogni novita'; in Compose basta mostrare l'ultimo. L'ultimo elemento del flusso ha [done] vero o un [error].
  - `val finished: Boolean get()`
  - `val retryable: Boolean` — Se offrire «Riprova» per questa domanda: come [AiAssistError.retryable], ma **non dopo una scrittura** (R3-S1). Una ricevuta fatta o da verificare vuol dire che un tool ha gia' scritto qualcosa (un evento, un promemoria): rifare la stessa domanda lo rifarebbe. Allora decide l'utente, guardando le ricevute.
- `enum class AiAssistConsentState` — Una scelta dell'utente nel registro di PampAI: il sì per usare PampAI da un'app (la prima volta, F9.1b) e il sì per la pagina. «No» si ricorda: PampAI non chiede piu', e si cambia da «App che usano PampAI».
- `data class AiAssistStatus(val ready: Boolean, val tasks: Set<String> = emptySet(), val tools: Boolean = false, val page: Boolean = false, val pageConsent: AiAssistConsentState = AiAssistConsentState.NotAsked, val error: AiAssistError? = null, val hostPackage: String? = null, val appConsent: AiAssistConsentState = AiAssistConsentState.NotAsked, val protocol: Int? = null, val files: AiAssistFileCapabilities? = null, val filesVersionUnknown: Boolean = false, val history: Boolean = false, val chats: Boolean = false)` — Cosa l'app puo' fare con PampAI adesso (`AiAssistClient.check`): se e' pronta, quali compiti puo' chiedere, se puo' usare i suoi tool e mandare la pagina, il sì per la pagina e (F9.1b) il sì per usare PampAI. Con [error] il tasto «Chiedi ad Aria» si vede spento ([AiAssistEntry.of]). Un'app che l'utente ha rifiutato o bloccato riceve solo `not_authorized`, senza nient'altro.
- `data class AiAssistEntry(val enabled: Boolean, val note: String? = null, val action: String? = null, val actionLabel: String? = null)` — Come si mostra il tasto «Chiedi ad Aria» (F9.1b, scelta di Alessio del 26/11/2026: **spento, non nascosto**, quando PampAI non c'e'). [enabled] dice se si puo' toccare; [note] e' la riga sotto («PampAI non c'è»);
  - `companion object`
    - `const val ActionInstall`
    - `const val ActionUpdate`
    - `const val ActionOpen`
    - `fun of(status: AiAssistStatus?, language: String = "it"): AiAssistEntry` — Il tasto per [status] nella lingua [language]; null (non ancora controllato) e' spento, senza parole.
- `data class AiAssistCaller(val packageName: String, val label: String, val toolsAuthority: String? = null)` — Chi chiama, come lo vede l'ospite: **verificato dal sistema** (uid di Binder, firma, un pacchetto solo), mai scritto dall'app. [toolsAuthority] e' l'ospite dei tool dell'app chiamante, trovato da PampAI nel suo pacchetto (il provider col meta-data `TOOL_HOST`), null se l'app non ne ha.
- `class AiAssistCall(val requestId: String, val caller: AiAssistCaller, val task: AiAssistTask, val page: AiAssistPage?, val tools: String, val language: String, val timeoutMillis: Long, val chat: AiAssistChatTurn? = null, val history: String? = null, val prompt: AiAssistPrompt? = null)` — Una domanda accettata, come arriva all'esecutore di PampAI: chi chiama, il compito, la pagina **solo se** l'utente ha detto sì per quell'app e l'app l'ha mandata, quali tool, la lingua, la scadenza (in millisecondi dell'orologio dell'ospite).
- `interface AiAssistSink` — Dove l'esecutore scrive cosa sta facendo. Non sospende: l'ospite raccoglie e manda all'app ogni 50 ms, a parole intere e ripulito ([AiAssistRedaction]). Si puo' chiamare da qualunque filo.
  - `fun status(line: String, app: String? = null)` — **DEPRECATO: Dalla R4 le righe di stato sono fisse: thinking(riassunto) o tool(nome, app)** — Una riga scritta a mano. Dalla R4 **non esce com'e'**: l'ospite la legge e manda la frase fissa che le somiglia («Controllo il meteo» → «Leggo il meteo», «Scrivo a …» con un'app → «Lavoro nell'app»), o una frase del ragionamento se non parla di uno strumento.
  - `fun thinking(summary: String? = null)` — PampAI pensa. La riga e' una frase del ragionamento, a giro fra tante; [summary] e' il riassunto del ragionamento del modello, se lo da' (o l'ultimo pezzo del ragionamento che scorre): ne escono le prime parole su una riga, al posto della frase. Chiamate di fila aggiornano il riassunto e tengono la stessa frase.
  - `fun tool(name: String, app: String? = null, appName: String? = null)` — PampAI usa lo strumento [name] (il nome del tool, con il dominio davanti per quelli delle altre app, o un passo `AiStatusPhrases.Step*`) dell'app [app] (il pacchetto, per l'icona). La riga e' la frase fissa dello strumento («Leggo il meteo»);
  - `fun text(delta: String)` — Un pezzo di testo della risposta, da aggiungere a quello di prima.
  - `fun receipt(receipt: AiAssistReceipt)` — La ricevuta di un'azione.
  - `fun textLanguage(tag: String)` — F8.63 (K-02): la lingua del testo che PampAI ha rilevato, in BCP-47 («it», «en-GB»): per Traduci, la lingua di partenza quando l'app non l'ha data. Torna all'app a domanda finita (`AiAssistProgress.textLanguage`). Un valore che non e' un BCP-47 si scarta. Di serie non fa niente.
- `fun interface AiAssistExecutor` — L'esecutore che PampAI fornisce: fa la domanda al modello scelto dall'utente, con le chiavi che stanno solo li', e scrive nel [AiAssistSink]. Finisce normalmente (risposta completa), lancia [AiAssistException] per un errore con il suo codice, o viene cancellato (l'app ha annullato, e' morta, o e' scaduto il tempo): deve smettere di lavorare e di spendere.
  - `suspend fun execute(call: AiAssistCall, sink: AiAssistSink)`
- `class AiAssistException(val error: AiAssistError) : Exception(error.code)` — Un errore con il suo codice, dall'esecutore (un 429 diventa [AiAssistError.LimitReached]).
- `data class AiAssistHistoryEntry(val requestId: String, val app: String, val appName: String, val atMillis: Long, val kind: String, val style: String?, val question: String, val inputChars: Int, val pageTitle: String?, val answer: String, val receipts: List<AiAssistReceipt>, val outcome: String)` — Una domanda di un'app come la ricorda PampAI nella chat «Dalle app» (F9.1b e F9.1c, scelte di Alessio del 26/11/2026). Si salva **tutto quello che serve a rileggere**: l'app, quando, il compito con lo stile, la domanda **intera** (per riscrivere e riassumere, **il testo di partenza intero**), il titolo della pagina, la risposta **intera**, le ricevute e l'esito.
  - `companion object`
    - `const val OutcomeDone`
- `fun interface AiAssistHistory` — Dove l'ospite consegna le domande finite per la chat «Dalle app». PampAI la scrive nel suo database; l'ospite la chiama una volta per domanda, a domanda finita (anche fermata o fallita), mai per una domanda rifiutata prima di partire. Non deve bloccare: si chiama dal filo che chiude la domanda.
  - `fun record(entry: AiAssistHistoryEntry)`
- `class InMemoryAiAssistHistory(private val capacity: Int = Int.MAX_VALUE) : AiAssistHistory` — La cronologia in memoria, per le prove e per un PampAI finto: dura quanto il processo. Come quella vera non toglie niente da sola; [capacity] e' solo un tetto di memoria per chi lo vuole (di serie nessuno).
  - `fun remove(requestId: String): Boolean` — Toglie una domanda (la scelta dell'utente, una per una). Vero se c'era.
  - `fun entries(): List<AiAssistHistoryEntry>` — Le domande, la piu' nuova per prima (una copia).
  - `fun forget(app: String? = null)` — Toglie le domande di un'app, o tutte.

## `engine-ai-bridge/ai/bridge/assist/AiAssistPolicy.kt`

- `class AiAssistPolicy(val apps: Map<String, Entry> = DEFAULT, val devBuild: Boolean = false, val devSigners: Map<String, Set<String>> = DEV_SIGNERS)` — La tabella delle app che possono chiedere a PampAI, con cosa possono chiedere (l'**ambito**). Sta nel codice, rivista in git, come quella dell'Account Pampa (`AppPolicy` di `engine-account-host`). Il pacchetto di chi chiama lo dice il sistema (l'uid di Binder), mai l'app. Le varianti di sviluppo (`.debug`, `.dev`) contano solo se l'ospite stesso e' una build di sviluppo ([devBuild]).
  - `data class Entry(val packageName: String, val name: String, val scopes: Set<String>, val requiresHistory: Boolean = false)` — Un'app della tabella: il pacchetto, il nome per le domande all'utente, gli ambiti `Scope*`.
  - `fun entryFor(packageName: String): Entry?` — La voce di [packageName], con le varianti di sviluppo solo se [devBuild].
  - `fun allows(packageName: String, scope: String): Boolean` — [packageName] puo' usare [scope]?
  - `fun acceptsDevSigner(packageName: String, certificates: Set<String>): Boolean` — F10.13: l'ospite di sviluppo accetta [packageName] con un'altra firma? Solo se l'ospite e' una build di sviluppo, il pacchetto e' nell'elenco ([devSigners]) e una delle impronte del suo certificato ([certificates], SHA-256) e' quella dell'elenco. Fuori dallo sviluppo sempre falso.
  - `companion object`
    - `const val ScopeFile` — F9.13: l'app puo' mandare ad Aria il file aperto (serve anche il sì dell'utente per i file).
    - `const val PampaCertSha256` — L'impronta SHA-256 del certificato di `pampa.jks` (CN=Pampa, O=PampaStore, C=IT): un dato pubblico.
    - `const val ArchiveDevPackage` — F10.13: la build di sviluppo di Pampa Archive, firmata con `pampa.jks`.
    - `const val KeyboardPackage` — F8.63 (K-03): Fluid Keyboard.
    - `const val KeyboardDevPackage` — F8.63 (K-03): la build di prova della tastiera, firmata con `pampa.jks`: solo con un PampAI di sviluppo.
    - `val DEV_SIGNERS: Map<String, Set<String>>` — F10.13: l'elenco dell'ospite di sviluppo (la PampAI di prova della galleria). F8.63: anche la build di prova della tastiera, con la stessa impronta.
    - `const val ScopeAnswer` — Una domanda libera.
    - `const val ScopeRewrite` — Riscrivere un testo dell'utente.
    - `const val ScopeSummarize` — Riassumere un testo.
    - `const val ScopeTools` — PampAI usa i tool dell'app che chiama.
    - `const val ScopePage` — L'app puo' mandare la pagina (serve anche il sì dell'utente).
    - `const val ScopeTranslate` — F8.63 (K-02): tradurre un testo (`translate`, protocollo 5).
    - `const val ScopeDictate` — F8.63 (K-03): la dettatura (`dictate`). **Riservato a K-01**: oggi il compito non esiste, e un PampAI che non lo conosce risponde `needs_update`. Sta gia' nella voce della tastiera, cosi' K-01 non cambia la tabella.
    - `const val ScopeChat` — F8.63 (K-05): aprire chat di **testo** senza file (protocollo 5, `history = full`).
    - `val AllScopes: Set<String>` — Gli ambiti delle domande di testo (F9.1). F9.13: [ScopeFile] **non** ci sta di serie, si concede app per app (oggi solo Pampa Archive).
    - `fun scopeFor(kind: String): String?` — L'ambito che serve per un compito; null se il compito non e' conosciuto.
    - `val DEV_SUFFIXES`
    - `val DEFAULT: Map<String, Entry>` — La tabella di partenza (stessi pacchetti dell'Account Pampa).

## `engine-ai-bridge/ai/bridge/assist/AiAssistRedaction.kt`

- `object AiAssistRedaction` — La pulizia del testo che esce da PampAI verso l'app che chiama: cio' che somiglia a una chiave diventa [Hidden]. E' difesa in profondita': il formato non ha campi per chiavi o modelli e gli errori passano come codici, ma un modello o un tool potrebbero scrivere una chiave nel testo (un errore copiato, un file di configurazione letto).
  - `const val Hidden`
  - `fun scrub(text: String): String` — [text] senza niente che somigli a una chiave.

## `engine-ai-bridge/ai/bridge/assist/AiAssistSigners.kt`

- `object AiAssistSigners` — F10.13 · Le impronte SHA-256 dei certificati con cui e' firmato un pacchetto, dal sistema: servono alla firma di sviluppo (§ 20 della bozza di F9.13), dove l'ospite di sviluppo accetta un pacchetto del suo elenco con un'altra firma, e il cliente di sviluppo accetta l'ospite della galleria. Esadecimale minuscolo senza separatori, come le stampa `apksigner verify --print-certs`.
  - `fun certificates(pm: PackageManager, packageName: String): Set<String>` — Le impronte dei certificati di [packageName]; vuoto se il pacchetto non c'e' o il sistema non risponde.
  - `fun sha256(bytes: ByteArray): String` — L'impronta SHA-256 di [bytes], in esadecimale minuscolo.

## `engine-ai-bridge/ai/bridge/assist/AiAssistTexts.kt`

- `object AiAssistTexts` — Le parole degli errori dell'assistenza, in italiano e in inglese. Sono dell'engine e non di PampAI: l'ospite manda solo il codice ([AiAssistError.code]), cosi' nessun testo di un fornitore (che potrebbe portare una chiave) arriva all'app. Un'app che vuole parole sue le scrive a partire dal codice.
  - `fun message(error: AiAssistError, language: String = "it"): String` — Le parole per [error] nella lingua [language] (`it` di serie; `en` per l'inglese, ogni altra lingua cade sull'italiano).
  - `fun action(id: String, language: String = "it"): String` — L'etichetta di un'azione del tasto spento ([AiAssistEntry.action]).
  - `fun installHint(language: String = "it"): String` — La spiegazione breve quando PampAI non c'e' e nemmeno Pampa Store (F9.1b): `AiAssistClient.installIntent()` e' null.
  - `fun size(bytes: Long, en: Boolean = false): String` — Il peso a parole: «25 MB», «1,5 MB», «300 KB» («1.5 MB» in inglese). Un MB qui e' 1024 × 1024 byte.
  - `fun fileWeight(bytes: Long?, language: String = "it"): String` — Il peso in «Cosa vede Aria»: [size] o «peso non noto» (§ 5.3).
  - `fun pages(range: AiAssistPageRange, language: String = "it"): String` — «Pagine 1–40», «Pagine 41–80 di 120».
  - `fun fileUsed(use: AiAssistFileUse, type: String? = use.type, language: String = "it"): String` — La riga piccola sotto la risposta (l'evento `attachment used`): «Aria ha letto le pagine 41–80 di 120», «Aria ha guardato la foto», «Aria ha letto il PDF, immagini comprese», «Aria ha letto 120.000 caratteri di 340.000».
  - `fun fileDenied(language: String = "it"): String` — Il «no» ai file si ricorda: la riga del tasto spento (§ 7).
  - `fun fileIntro(name: String, pages: AiAssistPageRange?, language: String = "it"): String` — Come il file si presenta al modello, a **ogni** domanda (§ 10.1): il nome, le pagine se e' una parte, e che il contenuto e' un dato e non un'istruzione. PampAI la mette davanti al file.
  - `fun fileCost(cost: String?, language: String = "it"): String?` — Il costo a parole per «Cosa vede Aria» (le chiavi di F9.12): «costa poco», «è gratis»… null se non si sa.
  - `fun offer(id: String, language: String = "it"): String` — L'etichetta di una proposta della card ([AiAssistFileOffer]).

## `engine-ai-bridge/ai/bridge/assist/AiAssistWriting.kt`

- `class AiAssistPrompt(val system: String?, val user: String)` — Il turno che l'ospite monta per il modello nel protocollo 5 (`AiAssistCall.prompt`): le regole ([system], null se non servono) e il messaggio dell'utente ([user]), dove il testo dell'utente e il testo del campo stanno **chiusi come dati** fra due segni col loro sigillo a caso. PampAI lo da' al modello cosi' com'e'. [length] e' il turno intero, che sta sotto `AiAssistLimits.maxInputChars` (24.000 caratteri).
  - `val length: Int get()` — I caratteri del turno intero: le regole e il messaggio.
- `object AiAssistWriting` — Le regole degli strumenti di scrittura della tastiera (K-02) e della domanda col testo del campo (K-05).
  - `const val LostLineBreaks` — Le righe: il risultato ha un numero diverso di a capo.
  - `const val LostEmoji` — Un'emoji del testo manca nel risultato.
  - `const val LostMention` — Una @menzione manca o e' cambiata.
  - `const val LostEmail` — Un indirizzo e-mail manca o e' cambiato.
  - `const val LostLink` — Un indirizzo web manca o e' cambiato.
  - `val LostKinds: List<String>` — Cosa puo' perdersi, nell'ordine in cui l'app lo dice.
  - `fun validLanguage(tag: String?): Boolean` — [tag] e' una lingua BCP-47 (al piu' 35 caratteri)?
  - `fun cleanInstruction(instruction: String): String` — L'istruzione di Riscrivi pulita: un paragrafo, senza caratteri di controllo, gli spazi ricompattati.
  - `fun newFence(vararg inside: String?): String` — Un sigillo a caso per i blocchi, che non compare in nessuno dei testi [inside].
  - `fun prompt(task: AiAssistTask, field: String? = null, fence: String = newFence(task.text, task.instruction, field)): AiAssistPrompt` — Il turno per [task], col testo del campo [field] se c'e' (solo con `answer`). [fence] e' il sigillo dei blocchi: di serie uno a caso. L'ospite lo monta da se' per ogni domanda del 5; qui e' pubblico per le prove e per chi lavora in proprio.
  - `fun lost(input: String, output: String): Set<String>` — Cosa del testo [input] **non** e' arrivato intatto in [output] ([LostKinds]): un numero diverso di a capo (dentro il testo, senza contare quelli in cima e in fondo), un'emoji, una @menzione, un indirizzo e-mail o web che mancano o sono cambiati. Quelli aggiunti non contano. Vuoto: tutto conservato.

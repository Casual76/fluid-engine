<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/viewer.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# API · engine-viewer

_Generato sull'engine 4.0.0-dev da `scripts/gen_api_catalog.py`. Non si modifica a mano._

## `engine-viewer-3d/viewer/scene/FluidSceneFamily.kt`

- `val FluidSceneViewerLicenses: List<FluidLicense>` — Licenze da aggiungere alla lista di [dev.antigravity.fluidengine.ui.fluid.fluidLicensesSection].
- `class FluidSceneFamily : FluidViewerFamily` — Famiglia opt-in dei modelli 3D, scoperta dal registro dei visori.

## `engine-viewer-3d/viewer/scene/FluidSceneModel.kt`

- `interface FluidSceneSource : FluidViewerSource` — Sorgente di un modello con file a fianco. L'app apre solo percorsi relativi nella cartella concessa.
  - `suspend fun openRelative(path: String): InputStream?`
- `data class FluidSceneStats(val triangles: Long, val vertices: Long, val materials: Int, val textures: Int, val animations: Int, val width: Double, val height: Double, val depth: Double)` — Contatori e misure del glTF preparato, nelle unità originali del modello.
- `class FluidSceneModel internal constructor(private val bytes: ByteArray, private val sidecars: Map<String, ByteArray>, val stats: FluidSceneStats, internal val animationNames: List<String?> = emptyList())` — Modello riusabile, letto senza Filament. [load] crea un'istanza per l'engine dell'app, senza applicare l'inquadratura o il piano d'ombra del visore. Funziona anche dopo la chiusura della sorgente.
  - `fun load(engine: Engine): FluidLoadedScene` — Da chiamare sul thread dell'engine. L'istanza va chiusa sullo stesso thread, prima dell'engine.
  - `companion object`
    - `const val MaxTriangles` — Tetto del visore per glTF e GLB. Si contano anche le istanze ripetute della stessa mesh.
- `class FluidLoadedScene internal constructor(val asset: FilamentAsset, private val loader: AssetLoader, private val resources: ResourceLoader, private val materials: UbershaderProvider) : Closeable` — Istanza legata a un engine Filament. L'app può usare [asset] e collegarlo a una scena qui o nel proprio renderer.
  - `fun attach(scene: Scene)`
  - `fun detach(scene: Scene)`
  - `fun updateResources(): Float` — Da chiamare a ogni fotogramma fino a 1, mentre Filament decodifica le texture.
- `suspend fun openFluidSceneModel(source: FluidViewerSource): FluidSceneModel` — Prepara GLB, glTF, OBJ o STL. Chi chiama mantiene la proprietà della sorgente e la chiude quando gli serve.

## `engine-viewer-3d/viewer/scene/FluidSceneViewerExtension.kt`

- `interface FluidSceneViewerExtension` — Optional companion mode for a 3D file, discovered once through [ServiceLoader].
  - `fun create(model: FluidSceneModel): FluidSceneViewerControls` — A separate set of controls for each opened model, with no UI side effects until composed.
- `interface FluidSceneViewerControls` — Connects a companion mode to the existing viewer toolbar and the page lifecycle.
  - `val overlayVisible: Boolean`
  - `fun actions(toolbar: FluidToolbarScope)`
  - `val showsAction: Boolean get()` — F6C.20 · Vero se [actions] mette ora un tasto nella barra (pubblicalo come stato di Compose). La barra del visore tiene tre vetri (R5 B11: «•••», il centro, condividi): quando c'è il tasto dell'estensione il centro è suo, e i comandi del modello stanno in «•••». Di serie vero, il caso prudente.
  - `@Composable fun Overlay(active: Boolean)` — [active] is false for a page that is off screen or being dismissed.

## `engine-viewer-ar/viewer/ar/FluidArSceneExtension.kt`

- `val FluidArViewerLicenses: List<FluidLicense>` — Licenze e condizioni per la sezione licenze dell'app che include questo modulo.
- `class FluidArSceneExtension : FluidSceneViewerExtension` — Provider scoperto dal visore 3D quando l'app include questo modulo.

## `engine-viewer-archive/viewer/archive/ArchiveIndex.kt`

- `data class FluidArchiveLimits(val maxEntryBytes: Long = ArchiveEntryLimit, val maxTotalBytes: Long = ArchiveTotalLimit, val maxEntries: Int = ArchiveMaxEntries, val maxRatio: Long = ExpansionRatio)` — F8.33 · I limiti di sicurezza della lettura e dell'estrazione: contro le «zip bomb» (un archivio di pochi KB che si gonfia in gigabyte, o con milioni di voci). Di serie quelli del visore: al più [maxEntryBytes] per voce (128 MiB), [maxTotalBytes] in tutto (512 MiB), [maxEntries] voci (10.000), e un rapporto fra estratto e compresso al più [maxRatio] (200:1) sopra il primo MiB.

## `engine-viewer-archive/viewer/archive/FluidArchive.kt`

- `class FluidArchiveProblem private constructor(val name: String)` — F8.33 · Perché un archivio non si apre o non si estrae. Non è un `enum` (regola 3.11). La frase per la persona è in [FluidArchiveException.phrase], dalle [FluidArchiveStrings] dell'app.
  - `companion object`
    - `val Broken: FluidArchiveProblem` — L'archivio è danneggiato o incompleto, o una voce non ha il peso che dichiara.
    - `val Limit: FluidArchiveProblem` — Supera un limite di sicurezza ([FluidArchiveLimits]): troppe voci, una voce troppo grande, si gonfia troppo.
    - `val PasswordNeeded: FluidArchiveProblem` — Serve la password, e non è stata data: si chiede (anche di nuovo, dopo una ripresa: non si salva mai).
    - `val WrongPassword: FluidArchiveProblem` — La password data non è giusta.
    - `val Changed: FluidArchiveProblem` — Il file non è più quello di prima ([FluidArchiveFingerprint]), o una voce chiesta non c'è più.
    - `val Unsafe: FluidArchiveProblem` — Una voce non si estrae in sicurezza: un percorso fuori dalla destinazione, un nome doppio, un collegamento.
    - `val Unreadable: FluidArchiveProblem` — Il file non si legge (un permesso perso, un file sparito) o la destinazione non si scrive.
    - `val RarProtected: FluidArchiveProblem` — Un RAR protetto da password: il decodificatore non è verificato per la sua cifratura, e non si estrae niente.
    - `val Conflict: FluidArchiveProblem` — Nella destinazione c'è già un elemento con quel nome e la regola ([FluidArchiveConflict]) non lo sostituisce.
- `class FluidArchiveException internal constructor(internal val reason: ArchiveProblem, val phrase: String, cause: Throwable? = null) : IOException(phrase, cause)` — F8.33 · Un'apertura o un'estrazione non riuscita. [phrase] è la frase per la persona, già nella lingua dell'app (le sue [FluidArchiveStrings]); [transferFailure] la porta nella pagina «Trasferimenti».
  - `val problem: FluidArchiveProblem get()`
  - `fun transferFailure(): FluidTransferFailure` — Lo stesso motivo per una riga della pagina «Trasferimenti» (un'estrazione dell'app), con la frase per la persona.
- `data class FluidArchiveFingerprint(val sizeBytes: Long?, val modifiedAtMillis: Long?, val revision: String?, val contents: String)` — F8.33 · **L'impronta di un archivio**: basta per dire se, a una ripresa, il file è ancora lo stesso. La revisione dell'app ([revision]: la versione di un documento nel cloud, un ETag), il peso ([sizeBytes]) e la data ([modifiedAtMillis]) quando si sanno, e sempre [contents]: un'impronta SHA-256 dell'elenco (percorsi, pesi, date e cifratura delle voci) e dei primi e degli ultimi 64 KiB del file (dove gli ZIP e i 7z te…
  - `fun matches(current: FluidArchiveFingerprint): Boolean` — Vero se [current] è lo stesso file: la stessa impronta del contenuto, e peso, data e revisione uguali quando si sanno da tutte e due le parti (un provider che non dice più la data non basta a dire che il file è cambiato).
  - `fun encode(): String` — Una riga di testo, da salvare.
  - `companion object`
    - `fun decode(text: String): FluidArchiveFingerprint?` — L'impronta salvata con [encode], o null se il testo non è un'impronta (un'altra versione, un testo rovinato).
- `class FluidArchiveConflict private constructor(val name: String)` — F8.33 · Cosa fare quando nella destinazione c'è già un elemento col nome di una voce. Non è un `enum` (regola 3.11).
  - `companion object`
    - `val Rename: FluidArchiveConflict`
    - `val Replace: FluidArchiveConflict`
    - `val Skip: FluidArchiveConflict`
- `interface FluidArchiveTarget` — F8.33 · **Dove vanno le voci estratte.** L'engine apre un'uscita per voce ([open]), la riempie e la chiude, poi dice com'è andata: [completed] quando la voce è scritta per intero e il peso torna, [abandoned] quando si è fermata a metà (un errore, un annullamento, il processo che si chiude): chi scrive toglie ciò che è stato scritto, e **mai un file rotto resta col nome giusto**.
  - `suspend fun open(entry: FluidArchiveEntry): OutputStream?` — Dove scrivere [entry], o null per saltarla (c'è già e la regola dice di lasciarla). L'engine chiude il flusso.
  - `suspend fun completed(entry: FluidArchiveEntry)` — [entry] è scritta per intero e il peso torna (il decodificatore controlla il CRC dove il formato lo porta).
  - `suspend fun abandoned(entry: FluidArchiveEntry)` — [entry] si è fermata a metà: togli ciò che è stato scritto. Si chiama anche dopo un annullamento.
  - `companion object`
    - `fun directory(directory: File, conflict: FluidArchiveConflict = FluidArchiveConflict.Rename): FluidArchiveTarget` — Le voci in [directory], ai loro percorsi relativi. Controlla di nuovo che ogni percorso resti dentro la cartella (anche attraverso un collegamento che c'era già), scrive ogni voce in un file nascosto accanto (`.nome.…part`) e lo rinomina solo alla fine, applica [conflict] a un nome già usato e rimette la data della voce.
    - `fun streams(open: suspend (FluidArchiveEntry) -> OutputStream): FluidArchiveTarget` — Un flusso dell'app per voce, come [FluidArchiveExtraction.writeFiles]: il resto (rinomini, pulizia) è suo.
- `data class FluidArchiveResult(val completed: List<FluidArchiveEntry>, val skipped: List<FluidArchiveEntry>, val writtenBytes: Long)` — F8.33 · Com'è andata un'estrazione: le voci scritte, quelle saltate ([FluidArchiveConflict.Skip]) e i byte.
- `class FluidArchive internal constructor(private val source: FluidViewerSource, private val ownsSource: Boolean, internal val format: ArchiveFormat, private val decoder: ArchiveDecoder, initial: ArchiveIndex, val fingerprint: FluidArchiveFingerprint, val limits: FluidArchiveLimits, val strings: FluidArchiveStrings) : Closeable` — F8.33 · **Un archivio aperto fuori dalla pagina** del visore: per estrarre tutto o alcune voci, anche in un Worker e dopo che il processo è stato ucciso.
  - `val name: String get()` — Il nome del file.
  - `val entries: List<FluidArchiveEntry> get()` — Le voci che si possono estrarre, nell'ordine dell'archivio.
  - `val skippedUnsafe: Int get()` — Le voci lasciate fuori perché il loro percorso non è valido o porterebbe fuori dalla destinazione.
  - `val skippedDuplicates: Int get()` — Le voci lasciate fuori perché hanno lo stesso nome di un'altra (anche solo per le maiuscole) o di una cartella.
  - `val skippedLinks: Int get()` — I collegamenti e le voci speciali: si vedono ma non si estraggono.
  - `val needsPasswordToList: Boolean get()` — Un 7z con l'elenco cifrato: senza [unlock] non si vede niente.
  - `val problem: FluidArchiveProblem?` — Perché non si estrae niente, o null: un RAR protetto ([FluidArchiveProblem.RarProtected]), un archivio letto solo in parte (danneggiato, oltre i limiti). Un elenco cifrato non è un problema: [needsPasswordToList].
  - `fun needsPassword(entries: Collection<FluidArchiveEntry> = this.entries): Boolean` — Serve una password per estrarre [entries]: chiedila prima, anche dopo una ripresa.
  - `suspend fun unlock(password: CharArray)` — Legge l'elenco cifrato di un 7z con [password]. [FluidArchiveProblem.WrongPassword] se non è giusta.
  - `suspend fun checkPassword(password: CharArray, entries: Collection<FluidArchiveEntry> = this.entries): Boolean` — Vero se [password] apre le voci cifrate di [entries] (si prova sulla più piccola, senza scrivere niente).
  - `suspend fun extract(entries: Collection<FluidArchiveEntry> = this.entries, password: CharArray? = null, target: FluidArchiveTarget, onProgress: (FluidArchiveProgress) -> Unit = {}): FluidArchiveResult` — Estrae [entries] (di serie tutte) in [target]. [onProgress] dopo ogni voce, sul dispatcher di chi chiama, con la voce appena finita in [FluidArchiveProgress.current]: è lì che un'app salva cosa resta da fare per la ripresa. Annullabile: la voce a metà si toglie. Gli errori sono [FluidArchiveException].
  - `companion object`
    - `suspend fun open(context: Context, uri: Uri, name: String, mimeType: String? = null, revision: String? = null, expected: FluidArchiveFingerprint? = null, limits: FluidArchiveLimits = FluidArchiveLimits(), strings: FluidArchiveStrings = FluidArchiveStrings()): FluidArchive` — Apre l'archivio a [uri] (`content://`, `file://`). Con [expected] (l'impronta salvata) rifiuta un altro file: [FluidArchiveProblem.Changed]. [revision] è la versione che l'app conosce (di un documento nel cloud), se c'è.
    - `suspend fun open(file: File, revision: String? = null, expected: FluidArchiveFingerprint? = null, limits: FluidArchiveLimits = FluidArchiveLimits(), strings: FluidArchiveStrings = FluidArchiveStrings()): FluidArchive` — Apre un file dell'app. Come l'altra.
    - `suspend fun open(source: FluidViewerSource, revision: String? = null, expected: FluidArchiveFingerprint? = null, limits: FluidArchiveLimits = FluidArchiveLimits(), strings: FluidArchiveStrings = FluidArchiveStrings()): FluidArchive` — Apre una sorgente qualunque; la sorgente resta di chi chiama, che la chiude. Come le altre.

## `engine-viewer-archive/viewer/archive/FluidArchiveFamily.kt`

- `data class FluidArchiveEntry(val path: String, val sizeBytes: Long?, val modifiedAtMillis: Long? = null, val encrypted: Boolean = false)` — A regular file that the archive can safely offer to the app's extraction destination. [path] is relative. F8.33: [modifiedAtMillis] the entry's date, if the archive has one; [encrypted] the entry needs the password.
- `data class FluidArchiveProgress(val completedFiles: Int, val totalFiles: Int, val writtenBytes: Long, val current: FluidArchiveEntry? = null)` — Results written so far by [FluidArchiveExtraction.writeFiles]. Totals exclude links and unsafe entries. F8.33: [current] the entry just finished (written or skipped), where an app records what is left for a resume.
- `class FluidArchiveExtraction internal constructor(val files: List<FluidArchiveEntry>, val whole: Boolean, val fingerprint: FluidArchiveFingerprint?, private val copy: suspend (FluidArchiveTarget) -> FluidArchiveResult)` — The app chooses a destination and owns its I/O policy, collision handling and rollback. Use [writeFiles] (or, F8.33, [writeTo]) once, after choosing the destination, inside the extraction callback. Each output is closed after its file. Every check that can run first runs before the first output (a protected RAR, the password, the limits, unsafe paths);
  - `suspend fun writeFiles(openOutput: suspend (FluidArchiveEntry) -> OutputStream)`
  - `suspend fun writeTo(target: FluidArchiveTarget): FluidArchiveResult` — F8.33 · Writes [files] to [target] (for instance [FluidArchiveTarget.directory]) and says how it went.
- `class FluidArchiveFamily private constructor(private val onExtractAll: (suspend (FluidArchiveExtraction) -> Unit)?, val strings: FluidArchiveStrings, private val onExtract: (suspend (FluidArchiveExtraction) -> Unit)?, private val limits: FluidArchiveLimits, @Suppress("UNUSED_PARAMETER") marker: Unit) : FluidViewerFamily` — Optional archive viewer discovered automatically by [FluidViewerRegistry]. Install a configured instance with `FluidViewerRegistry.install(FluidArchiveFamily(onExtractAll = …))` when the app offers «Estrai tutto». The callback runs on the UI dispatcher, and [FluidArchiveExtraction.writeFiles] copies on the I/O dispatcher.
- `@Composable fun FluidViewerDocument.fluidArchiveViewerInfo(): FluidViewerInfo?` — Use in `FluidViewerInfoProvider` to show the archive facts, sections, and available actions.
- `class ArchivePreviewProvider : FileProvider()` — A dedicated, non-exported FileProvider grants read access only to previews explicitly sent out of the viewer.

## `engine-viewer-archive/viewer/archive/FluidArchiveLicenses.kt`

- `val FluidArchiveLicenses: List<FluidLicense>` — Add to `FluidEngineLicenses` in `fluidLicensesSection(licences = …)` when the app includes the archive family.

## `engine-viewer-archive/viewer/archive/FluidArchiveStrings.kt`

- `data class FluidArchiveStrings(val zip: String = "Archivio ZIP", val sevenZip: String = "Archivio 7z", val rar: String = "Archivio RAR", val tar: String = "Archivio TAR", val compressedArchive: String = "Archivio compresso", val items: (count: Int, formatted: String) -> String = { count, formatted -> if (count == 1) "$formatt…, val folderItems: (formatted: String) -> String = { "$it el." }, val root: String = "Archivio", val emptyFolder: String = "Cartella vuota", val emptyFilter: String = "Nessuna voce con questo filtro", val protectedArchive: String = "Archivio protetto", val protectedArchiveDetail: String = "Puoi provare ad aprirlo con un’altra app.", val limitDetail: String = "Limite di 128 MiB per voce, 512 MiB in totale e rapporto 200:1 sopra 1 MiB.", val partialDetail: String = "Sono visibili le voci lette prima dell’errore.", val ignoredPaths: String = "Percorsi ignorati", val ignoredPathsDetail: (count: Int) -> String = { if (it == 1) "1 voce con nome o percorso non…, val openWith: String = "Apri con…", val share: String = "Condividi", val enterPassword: String = "Inserisci password", val reading: String = "Lettura in corso", val extracting: (done: Int, total: Int, size: String) -> String = { done, total, size -> "$done di $total file ·…, val passwordTitle: String = "Password dell’archivio", val password: String = "Password", val cancel: String = "Annulla", val open: String = "Apri", val more: String = "Altro", val extractAll: String = "Estrai tutto", val sortTitle: String = "Ordina per", val byName: String = "nome", val bySize: String = "dimensione", val byDate: String = "data", val filterTitle: String = "Mostra", val showAll: String = "tutto", val showFolders: String = "cartelle", val showFiles: String = "file", val showEncrypted: String = "voci cifrate", val encodingTitle: String = "Codifica dei nomi", val broken: String = "Archivio danneggiato o incompleto", val limit: String = "Superato il limite di estrazione", val locked: String = "Archivio protetto", val wrongPassword: String = "Password sbagliata", val changed: String = "L’archivio è cambiato. Riaprilo per continuare…, val unsafe: String = "Questa voce non può essere estratta in sicurez…, val unreadable: String = "Non è stato possibile leggere il file", val noApp: String = "Nessun'altra app apre questo file", val rarProtected: String = "Questo archivio RAR protetto non si apre qui", val conflict: String = "C’è già un elemento con questo nome", val changedSinceLeft: String = "L’archivio è cambiato da quando l’hai lasciato…, val select: String = "Seleziona", val done: String = "Fine", val selectAll: String = "Seleziona tutto", val deselectAll: String = "Deseleziona tutto", val selected: (count: Int) -> String = { if (it == 1) "1 voce selezionata" else "$it v…, val extractSelected: (count: Int) -> String = { if (it == 1) "Estrai 1 voce" else "Estrai $it…, val duplicatesDetail: (count: Int) -> String = { if (it == 1) "1 voce ha lo stesso nome di un’…, val link: String = "Collegamento", val special: String = "Voce speciale", val protectedEntry: String = "Protetto da password", val textFile: String = "File di testo", val jpegImage: String = "Immagine JPEG", val image: String = "Immagine", val audio: String = "Audio", val video: String = "Video", val archive: String = "Archivio", val file: String = "File", val pages: (count: Int, formatted: String, locale: Locale) -> String = { count, formatted, locale -> if (locale.langua…, val entries: String = "Voci", val entriesFact: (count: String) -> String = { if (it == "1") "1 voce" else "$it voci" }, val compression: String = "Compressione", val integrity: String = "Integrità", val readableIndex: String = "Indice leggibile", val toVerify: String = "Da verificare", val contentSection: String = "Contenuto", val folders: String = "Cartelle", val files: String = "File", val expandedSize: String = "Dimensione estratta", val unknownSize: String = "Ignorata", val largestFile: String = "File più grande", val securitySection: String = "Sicurezza", val encryption: String = "Cifratura", val noEncryption: String = "Nessuna rilevata", val passwordEntered: String = "Password inserita", val encryptedEntries: String = "Voci cifrate", val encryptedHeaders: String = "Intestazioni e contenuto protetti", val protectedRar: String = "RAR protetto", val links: String = "Collegamenti", val archiveSection: String = "Archivio", val format: String = "Formato", val compressedSize: String = "Dimensione compressa", val namesWithoutUnicode: String = "Nomi senza Unicode", val readingSection: String = "Lettura", val decoder: String = "Decoder", val encryptedSevenZip: String = "7z cifrati", val compressionPerEntry: String = "Per voce", val compressionInFormat: String = "Interna al formato", val compressionNone: String = "Nessuna", val compressedFile: String = "File compresso", val unnamedContent: String = "contenuto")` — Le parole del visore degli archivi (R4, `review/R4/w5/opus.md` D6), in italiano di serie. Come le altre `Fluid*Strings`: un'app tradotta le passa a [FluidArchiveFamily]:

## `engine-viewer-data/viewer/data/FluidDataFamily.kt`

- `class FluidDataFamily(val settings: FluidDataSettings = FluidDataSettings()) : FluidViewerFamily` — F6C.13 · La famiglia «data» dei visori: testi ricchi e dati, con una **lettura propria** sopra engine-ui (`docs/liquid-glass/ricerca/visori-2.md` §1.3). Si registra da sola con `META-INF/services`: basta la dipendenza `implementation project(':engine-viewer-data')`, o `engine-viewer-all`.
  - `companion object`
    - `const val Id: String` — L'id della famiglia, nel pannello info e in `FluidViewerType.family`.
    - `const val Markdown: String`
    - `const val Html: String`
    - `const val Csv: String`
    - `const val Tsv: String`
    - `const val Json: String`
    - `const val Ndjson: String`
    - `const val Xml: String`
    - `const val Plist: String`
    - `const val Epub: String`
    - `const val Eml: String`
    - `const val Ics: String`
    - `const val Vcf: String`

## `engine-viewer-data/viewer/data/FluidDataInfo.kt`

- `fun fluidDataViewerInfo(document: FluidViewerDocument, actions: List<FluidViewerInfoAction> = emptyList(), thumbnail: ImageBitmap? = null): FluidViewerInfo` — F6C.13 · Il pannello info (D · Mix, `visori-2.md` §5.2) di un documento aperto dal registro: i [FluidViewerDetail] della famiglia diventano un `FluidViewerInfo`. Le righe senza sezione sono i **fatti in capsule** (il loro valore), le altre le **sezioni**, nell'ordine in cui arrivano; [actions] sono quelle dell'app («Apri con…», «Condividi»).
- `fun fluidDataViewerInfo(file: FluidFileInfo, details: List<FluidViewerDetail>, label: String? = null, actions: List<FluidViewerInfoAction> = emptyList(), thumbnail: ImageBitmap? = null): FluidViewerInfo` — Lo stesso, da un [FluidFileInfo] e da una lista di dettagli (per un'app che li tiene da sé).

## `engine-viewer-data/viewer/data/FluidDataSettings.kt`

- `data class FluidDataSettings(val resources: ((source: FluidViewerSource, path: String) -> InputStream?)? = null, val remoteImages: ((Uri) -> FluidWebResponse)? = null, val openLink: ((String) -> Unit)? = null, val openFile: ((name: String, mimeType: String?, file: File) -> Unit)? = null, val strings: FluidDataStrings = FluidDataStrings())` — F6C.13 · Ciò che un'app può dare alla famiglia «data». Di serie niente: la famiglia trovata con `ServiceLoader` apre ogni file da sola, **senza rete** e senza leggere fuori dal file. Un'app che vuole di più installa un'istanza sua:
- `data class FluidDataStrings(val rendered: String = "Reso", val source: String = "Sorgente", val tree: String = "Albero", val text: String = "Testo", val find: String = "Trova", val showMore: (shown: Int, total: Int) -> String = { shown, total -> "Mostra altri ${minOf(DataPro…, val truncated: (nodes: Int) -> String = { "Il file continua: mostrati i primi ${DataTex…, val invalid: String = "Il file non è valido", val showInText: String = "Mostra nel testo", val loadImages: String = "Carica immagini", val remoteBlocked: (count: Int) -> String = { if (it == 1) "1 immagine remota bloccata" els…, val contents: String = "Indice", val previousChapter: String = "Capitolo precedente", val nextChapter: String = "Capitolo successivo", val chapter: (current: Int, count: Int, percent: Int) -> String = { current, count, percent -> "Capitolo $current…, val attachments: String = "Allegati", val backToMessage: String = "Torna al messaggio", val from: String = "Da", val to: String = "A", val cc: String = "Cc", val date: String = "Data", val noSubject: String = "(senza oggetto)", val addToCalendar: String = "Aggiungi al calendario", val addToContacts: String = "Aggiungi ai contatti", val allDay: String = "Tutto il giorno", val copied: String = "Copiato", val empty: String = "Il file è vuoto", val webFailed: String = "La pagina non si può mostrare qui", val loading: String = "Caricamento", val protectedTitle: String = "Protetto da DRM", val openWith: String = "Apri con…", val share: String = "Condividi", val more: String = "Altro", val expandAll: String = "Espandi tutto", val collapseAll: String = "Comprimi tutto", val copyText: String = "Copia il testo", val textSize: String = "Dimensione del testo", val textSizeStep: (percent: Int) -> String = { "$it%" }, val reload: String = "Ricarica", val backToStart: String = "Torna all'inizio", val allHeaders: String = "Mostra tutte le intestazioni", val fewerHeaders: String = "Mostra meno intestazioni", val copyEvents: String = "Copia gli eventi", val copyContacts: String = "Copia i contatti")` — Le parole delle pagine della famiglia «data». Come le altre `Fluid*Strings`: un'app tradotta le passa tutte.

## `engine-viewer-data/viewer/data/FluidDataText.kt`

- `object FluidDataText : FluidViewerTextExtractor` — F9.13 · Il testo per Aria di un EPUB (§ 5.2 della bozza di F9.13): i capitoli nell'ordine della spina, senza i tag, ognuno col suo titolo se l'indice lo dice. Un libro con un DRM non si legge (Damaged). Si ferma al tetto e lo dice.

## `engine-viewer-graphics/viewer/graphics/FluidGraphicsFamily.kt`

- `val FluidGraphicsViewerLicenses: List<FluidLicense>` — Licenze da aggiungere alla lista di [dev.antigravity.fluidengine.ui.fluid.fluidLicensesSection].
- `class FluidGraphicsFamily : FluidViewerFamily` — Famiglia opt-in delle immagini speciali e dei caratteri, scoperta dal registro dei visori.

## `engine-viewer-ocr/viewer/ocr/FluidLiveText.kt`

- `data class FluidLiveTextStrings(val liveText: String = "Leggi testo", val on: String = "attivo", val off: String = "spento", val copy: String = "Copia", val copyAll: String = "Copia tutto", val selectAll: String = "Seleziona tutto", val share: String = "Condividi", val showText: String = "Testo", val sheetTitle: String = "Testo trovato", val search: String = "Cerca nel testo", val noMatches: String = "Nessun risultato", val copied: String = "Copiato", val analyzing: String = "Lettura del testo…", val lines: (Int) -> String = { n -> if (n == 1) "1 riga" else "$n righe" }, val copyLine: String = "Copia la riga", val selection: (String) -> String = { text -> "Selezionato: $text" })` — Le parole di «Leggi testo», in italiano di serie.
- `object FluidLiveText` — «Leggi testo» nei visori: la configurazione del modulo. Con `engine-viewer-ocr` fra le dipendenze le foto, le schermate e i PDF aperti con `rememberFluidViewerFiles` hanno da soli il tasto di Testo attivo, la selezione col dito, la copia e la ricerca nelle parole trovate. Qui l'app cambia, se vuole, chi legge e le parole.
  - `var recognizer: (Context) -> FluidTextRecognizer` — Chi legge: di serie Tesseract con l'italiano.
  - `var strings: FluidLiveTextStrings` — Le parole.
  - `var lastError: Throwable?` — L'ultimo errore di una lettura (la foto che non si apre, il riconoscimento che manca), per i log dell'app.
  - `var enabled: Boolean` — Falso per spegnere «Leggi testo» in tutta l'app senza togliere il modulo.
  - `var straightenSheets: Boolean` — «Scansiona, poi leggi» (F8.17d): in una foto storta di un foglio si legge la pagina raddrizzata e le righe tornano sulla foto. Di serie acceso; falso per leggere sempre la foto intera.
  - `const val SettleMillis: Long` — Quanto aspetta la pagina ferma prima di leggere: 450 ms. A occhio (25/11/2026): chi sfoglia di corsa non paga letture, chi si ferma a guardare trova il tasto entro un secondo, come Foto.
  - `fun cached(key: String): FluidRecognizedText?` — Il risultato già letto per [key], o `null`.
  - `fun clearCache()` — Dimentica i risultati (le prove, un file cambiato).
  - `suspend fun read(context: Context, key: String, findSheet: Boolean = false, load: suspend () -> Bitmap?): FluidRecognizedText?` — Legge [load] per [key] (una lettura alla volta in tutto il processo: Tesseract è uno), o restituisce quella già fatta. [load] dà la bitmap, che qui si ricicla dopo la lettura. Con [findSheet] (una foto, non una pagina di un documento) e [straightenSheets], un foglio storto nella foto si legge raddrizzato.
  - `fun remember(key: String, text: FluidRecognizedText)` — Mette in memoria un risultato già noto (le prove, un'app che ha letto da sé).
- `value class FluidLiveTextStatus private constructor(private val id: Int)` — A che punto è la lettura di una pagina. Non è un `enum` di proposito (regola 3.11).
  - `companion object`
    - `val Idle: FluidLiveTextStatus`
    - `val Reading: FluidLiveTextStatus`
    - `val Ready: FluidLiveTextStatus` — Letta: [FluidLiveTextState.text] c'è (anche vuoto, se nell'immagine non c'è testo).
    - `val Unavailable: FluidLiveTextStatus` — Il riconoscimento non c'è su questo telefono, o la lettura è fallita.
- `class FluidLiveTextState(val aspect: Float = 1f)` — Lo stato di «Leggi testo» per un'immagine (o una pagina di un PDF): il testo letto, la modalità attiva (il velo sulle parti senza testo e le righe in evidenza, come il tasto di Testo attivo), la selezione in parole e la ricerca. Si legge in composizione; si scrive sul filo principale.
  - `var status by mutableStateOf(FluidLiveTextStatus.Idle)`
  - `var text by mutableStateOf<FluidRecognizedText?>(null)`
  - `var active: Boolean` — La modalità del tasto di Testo attivo.
  - `var selection by mutableStateOf<FluidTextMatch?>(null)` — La selezione: la prima e l'ultima parola (nell'ordine della lettura), o `null`.
  - `var query: String` — La ricerca nelle parole trovate e i risultati.
  - `val matches: List<FluidTextMatch> by derivedStateOf`
  - `var current by mutableIntStateOf(0)`
  - `var sheet by mutableStateOf(false)` — L'elenco delle righe (il foglio «Testo trovato») aperto.
  - `val hasText: Boolean get()` — Vero se c'è qualcosa da mostrare: la lettura è finita e ha trovato parole.
  - `val selectedText: String? get()` — Il testo selezionato, o `null`.
  - `fun selectAll()` — Seleziona tutte le parole.
  - `fun show(result: FluidRecognizedText?)` — Mette il risultato di una lettura (anche dalle prove, o da un'app che legge da sé).

## `engine-viewer-ocr/viewer/ocr/FluidLiveTextControls.kt`

- `@Composable fun FluidLiveTextControls(state: FluidLiveTextState, modifier: Modifier = Modifier, strings: FluidLiveTextStrings = FluidLiveText.strings)` — I comandi di «Leggi testo» per [state], da mettere nell'accessorio della pagina del visore (`FluidViewerPageAccessory`) o in un posto fermo dello schermo di un visore dell'app. Compaiono quando la lettura ha trovato parole (come il tasto di Testo attivo, che c'è solo se c'è testo), con la sostituzione sfocata di chi arriva da solo; col movimento ridotto subito.

## `engine-viewer-ocr/viewer/ocr/FluidLiveTextExtension.kt`

- `class FluidLiveTextExtension : FluidViewerExtension` — «Leggi testo» per i visori: le foto e le schermate (`FluidViewerContent.Image`) e i documenti a pagine (`FluidViewerContent.Pages`, i PDF scansiti) ricevono il disegno e il tasto di Testo attivo. La lettura parte quando la pagina è ferma da [FluidLiveText.SettleMillis] e si ricorda (un file riaperto è già letto).

## `engine-viewer-ocr/viewer/ocr/FluidLiveTextOverlay.kt`

- `object FluidLiveTextTags` — I tag dei test di «Leggi testo».
  - `const val Overlay`
  - `const val Button`
  - `const val CopyAll`
  - `const val ShowText`
  - `const val QuickAction`
  - `const val Menu`
  - `const val MenuCopy`
  - `const val MenuSelectAll`
  - `const val Sheet`
  - `fun line(index: Int): String`
- `@Composable fun FluidLiveTextOverlay(state: FluidLiveTextState, modifier: Modifier = Modifier, strings: FluidLiveTextStrings = FluidLiveText.strings)` — Il disegno di «Leggi testo» sopra un'immagine: va messo **dentro** il riquadro dell'immagine (lo stesso che lo zoom del visore ingrandisce), e riempie quel riquadro. Fa: - con la modalità attiva ([FluidLiveTextState.active]) il velo scuro sulle parti senza testo e le righe in evidenza, come il tasto di Testo attivo; per TalkBack ogni riga diventa un elemento, nell'ordine della lettura;

## `engine-viewer-ocr/viewer/ocr/FluidOcrLicenses.kt`

- `val FluidOcrLicenses: List<FluidLicense>` — Le librerie e i dati di terzi di `engine-viewer-ocr`: Tesseract e il modello dell'italiano, Leptonica e le sue librerie d'immagine, JavaCPP. Tutte libere e compatibili con la GPL-3.0 dell'engine.

## `engine-viewer-ocr/viewer/ocr/FluidRecognizedText.kt`

- `data class FluidTextQuad(val topLeft: Offset, val topRight: Offset, val bottomRight: Offset, val bottomLeft: Offset)` — Il quadrilatero di un pezzo di testo nell'immagine, normalizzato (0..1, origine in alto a sinistra), nell'ordine della lettura: in alto a sinistra **del testo**, poi in senso orario. Una riga storta in una foto ha un quadrilatero storto; il riconoscimento che dà solo rettangoli dà quadrilateri dritti.
  - `val bounds: Rect get()` — Il rettangolo che lo contiene.
  - `fun rotated(quarterTurns: Int): FluidTextQuad` — Lo stesso quadrilatero girato di [quarterTurns] quarti in senso orario, come l'immagine che lo contiene.
  - `fun contains(p: Offset, slop: Float = 0f): Boolean` — Vero se il punto [p] (0..1) sta dentro, con [slop] di margine in coordinate 0..1.
  - `val isUpright: Boolean get()` — Vero se è un rettangolo dritto (i lati sugli assi), come le righe di una schermata o di una pagina dritta.
  - `fun distanceTo(p: Offset): Float` — La distanza del punto [p] dal quadrilatero (0 se ci sta dentro), in coordinate 0..1: col quadrilatero storto di una riga in una foto storta conta la riga vera, non il rettangolo che la contiene (F8.17d).
  - `fun between(first: FluidTextQuad, last: FluidTextQuad): FluidTextQuad` — Il pezzo di questa riga dall'inizio della parola [first] alla fine della parola [last] (due quadrilateri dentro la riga), alto quanto la riga: è la selezione di una riga, dritta o storta come la riga.
  - `companion object`
    - `fun of(rect: Rect): FluidTextQuad` — Un rettangolo dritto.
    - `fun span(first: FluidTextQuad, last: FluidTextQuad): FluidTextQuad` — L'unione di più quadrilateri della stessa riga: dal primo angolo sinistro all'ultimo destro.
- `data class FluidRecognizedWord(val text: String, val quad: FluidTextQuad, val confidence: Float)` — Una parola riconosciuta: il testo, dove sta e la fiducia (0..1).
- `data class FluidRecognizedLine(val words: List<FluidRecognizedWord>, val quad: FluidTextQuad)` — Una riga: le parole nell'ordine della lettura.
  - `val text: String` — Il testo della riga, con uno spazio fra le parole.
  - `val confidence: Float get()`
- `data class FluidRecognizedBlock(val lines: List<FluidRecognizedLine>, val quad: FluidTextQuad)` — Un blocco (un paragrafo, una colonna, un cartello): le righe dall'alto in basso.
  - `val text: String get()`
- `class FluidRecognizedText(val blocks: List<FluidRecognizedBlock>, val width: Int, val height: Int, val language: String = "ita")` — Il testo trovato in un'immagine larga [width] × [height] pixel. Le parole hanno un numero d'ordine ([words]) che è l'ordine della lettura: blocco per blocco, riga per riga. La selezione e la copia lavorano su quell'ordine, come in Testo attivo.
  - `val lines: List<FluidRecognizedLine>` — Le righe nell'ordine della lettura.
  - `val words: List<FluidRecognizedWord>` — Le parole nell'ordine della lettura.
  - `val isEmpty: Boolean get()` — Vero se non c'è niente da leggere.
  - `val text: String get()` — Tutto il testo: righe separate da a capo, blocchi da una riga vuota.
  - `fun text(from: Int, to: Int): String` — Il testo delle parole da [from] a [to] (incluse, nell'ordine della lettura), con gli a capo fra le righe.
  - `fun search(query: String): List<FluidTextMatch>` — Dove compare [query] nelle parole: ogni risultato è la serie di parole che la contiene (anche a cavallo di più parole della stessa riga). Senza distinguere maiuscole e accenti, come la ricerca di Anteprima.
  - `companion object`
    - `val Empty: FluidRecognizedText` — Niente testo.
- `data class FluidTextMatch(val first: Int, val last: Int)` — Un risultato della ricerca: le parole da [first] a [last] (indici di [FluidRecognizedText.words]).

## `engine-viewer-ocr/viewer/ocr/FluidTextRecognizer.kt`

- `interface FluidTextRecognizer` — Chi legge il testo di un'immagine. L'engine dà [FluidTesseractRecognizer]; un'app può darne un altro (per esempio uno che usa ML Kit, se lo sceglie) con [FluidLiveText.recognizer]. Il riconoscimento avviene **sul telefono**: nessuna immagine va in rete.
  - `val available: Boolean` — Falso se sul telefono non si può (manca la libreria per l'architettura, il modello non si apre).
  - `suspend fun recognize(image: Bitmap): FluidRecognizedText` — Il testo di [image]. Gira fuori dal filo principale; non ricicla [image].
- `class FluidTesseractRecognizer(context: Context, private val languages: String = "ita", private val targetLongSide: Int = DefaultTargetLongSide) : FluidTextRecognizer` — Tesseract 5 sul telefono, col modello LSTM «fast» dell'italiano (`ita.traineddata`, Apache-2.0, 2,7 MB, negli asset del modulo): riconosce anche l'inglese e le altre lingue con l'alfabeto latino, meno bene le parole straniere. Per un'altra lingua l'app mette il suo `<lingua>.traineddata` in `assets/fluid-ocr/tessdata/` e la nomina in [languages] (per esempio `"ita+eng"`).
  - `companion object`
    - `const val DefaultTargetLongSide: Int` — Il lato lungo a cui si porta l'immagine: 2400 px. A occhio (25/11/2026): le lettere di una foto a 12 MP restano alte almeno 20 px, quanto chiede Tesseract.

## `engine-viewer-office/viewer/office/FluidOfficeFamily.kt`

- `class FluidOfficeFamily : FluidViewerFamily` — Optional offline Office readers. ServiceLoader discovers this class when the application includes the module.

## `engine-viewer-office/viewer/office/FluidOfficeText.kt`

- `object FluidOfficeText : FluidViewerTextExtractor` — F9.13 · Il testo per Aria di Word, fogli, presentazioni, OpenDocument e RTF (§ 5.2 della bozza di F9.13), letto dall'XML del pacchetto senza disegnare niente (niente Android: si prova sul PC). Word e OpenDocument testo: i paragrafi in ordine, le tabelle con le tabulazioni. Fogli: un foglio dopo l'altro, le righe con le tabulazioni. Presentazioni: una diapositiva dopo l'altra, con le note. Si ferma al tetto e lo dice.

## `engine-viewer-office/viewer/office/OfficeDocument.kt`

- `val FluidOfficeLicenses: List<FluidLicense>` — Pass FluidEngineLicenses + FluidOfficeLicenses to fluidLicensesSection when distributing Office.

## `engine-viewer-office/viewer/office/OfficeViewerInfo.kt`

- `fun FluidViewerDocument.officeInfo(): FluidViewerInfo` — Metadata for FluidViewerInfoProvider. Read it inside composition to follow progressive pagination.

## `engine-viewer-pdf/viewer/pdf/FluidPdfAriaText.kt`

- `class FluidPdfAriaText : FluidPdfTextProvider` — R6-C2 · **Il testo vero dei PDF per Aria** (l'aggancio di F9.13 a F8.31, § 13 del rapporto di F9.13): il fornitore che `FluidViewerText.pdf` trova da solo, perche' `engine-viewer-pdf` lo dichiara in `META-INF/services/dev.antigravity.fluidengine.viewer.FluidPdfTextProvider`.

## `engine-viewer-pdf/viewer/pdf/FluidPdfDocument.kt`

- `class FluidPdfDocument private constructor(context: Context, private val session: PdfSession, initial: PdfSession.Opened, private val source: Closeable?) : FluidPageSource, FluidPagePassword, FluidPageOutline, FluidPageLinks, FluidPageText, FluidPageTextSearch, Closeable` — F8.31 · Un PDF aperto con PDFium **in un processo isolato**: le pagine per il preset (coi moduli e le annotazioni come il documento li disegna, in sola lettura) e le capacità che il preset riconosce da sé:
  - `var properties: FluidPdfProperties? by mutableStateOf((initial as? PdfSession.Opened.Ok)?.properties)` — Le proprietà del documento; `null` finché è chiuso dalla password. Stato di Compose.
  - `suspend fun preview(index: Int): ImageBitmap` — L'anteprima della pagina [index] a lato lungo 256 px, per lo scorrimento e le miniature.
  - `suspend fun prefetch(index: Int)` — Preriscalda una pagina vicina a bassa risoluzione, se la memoria lo permette.
  - `suspend fun text(maxChars: Int = DefaultTextMaxChars): FluidPdfText` — Il testo del documento per l'app (per Aria): le pagine in ordine, separate da una riga vuota, fino a [maxChars] caratteri. Un documento chiuso dalla password dà un testo vuoto. Le pagine scansite non hanno testo.
  - `fun details(strings: FluidPdfStrings = FluidPdfStrings.current): List<FluidViewerDetail>` — Le righe del pannello info: i fatti in testa (pagine, versione), poi «Documento» e «Sicurezza».
  - `companion object`
    - `const val DefaultTextMaxChars: Int` — Il testo per l'app, di serie: 200.000 caratteri (come «Copia il testo» del visore).
    - `suspend fun open(context: Context, descriptor: ParcelFileDescriptor, password: String? = null, maxCopyBytes: Long = 0): FluidPdfDocument` — Apre il PDF di [descriptor], che passa al documento (lo chiude lui, anche se l'apertura fallisce). Il descrittore deve leggersi con `pread` (un file vero, o un descrittore proxy): per un `Uri` qualunque l'altro [open], che copia quando serve. Con una password che manca o è sbagliata il documento si apre chiuso ([locked]).
    - `suspend fun open(context: Context, file: File, password: String? = null): FluidPdfDocument` — Apre un PDF da un file dell'app.
    - `suspend fun open(context: Context, uri: Uri, password: String? = null, name: String = uri.lastPathSegment ?: "documento.pdf", maxCopyBytes: Long = FluidViewerSource.DefaultMaxCopyBytes): FluidPdfDocument` — Apre un PDF da un `Uri` (`content://`, `file://`); un flusso che non si sposta si copia nella cache dell'app, entro [maxCopyBytes]. F8.31c: lo stesso tetto vale per la copia privata di un descrittore che il processo isolato non legge; per un file della cassaforte 0 (mai una copia).
    - `suspend fun readText(context: Context, uri: Uri, password: String? = null, maxChars: Int = DefaultTextMaxChars): FluidPdfText` — Il testo di un PDF per l'app (per Aria) senza aprirlo nel visore: si apre nel processo isolato, si legge, si chiude. Un PDF chiuso dalla password senza la password giusta dà un testo vuoto.

## `engine-viewer-pdf/viewer/pdf/FluidPdfFamily.kt`

- `class FluidPdfFamily : FluidViewerFamily` — F8.31 · La famiglia «pdf»: i PDF dei visori con il motore isolato ([FluidPdfDocument]). Si registra da sola (`META-INF/services`) e passa **davanti** al `PdfRenderer` di serie di engine-viewer (priorità 10, come il CSV dei dati).
- `val FluidPdfLicenses: List<FluidLicense>` — Le licenze del modulo: da aggiungere a `fluidLicensesSection(licences = …)` in un'app che include engine-viewer-pdf.

## `engine-viewer-pdf/viewer/pdf/FluidPdfProperties.kt`

- `data class FluidPdfProperties(val pageCount: Int, val version: String? = null, val title: String? = null, val author: String? = null, val subject: String? = null, val keywords: String? = null, val creator: String? = null, val producer: String? = null, val createdAtMillis: Long? = null, val modifiedAtMillis: Long? = null, val encrypted: Boolean = false, val passwordProtected: Boolean = false)` — F8.31 · Le proprietà di un PDF, come le mostra «Informazioni» di Anteprima: i metadati del documento (titolo, autore, oggetto, parole chiave, l'app che l'ha creato e quella che l'ha prodotto, le date), le pagine, la versione del formato e la cifratura. I metadati sono quelli che il file dichiara (`null` se mancano): niente si inventa. Le date sono millisecondi dall'epoca, già con il fuso che il file scrive.
- `data class FluidPdfText(val text: String, val pagesRead: Int, val pageCount: Int, val truncated: Boolean)` — F8.31 · Il testo di un PDF per l'app (per Aria): le pagine in ordine, separate da una riga vuota, fino al tetto. [truncated] dice se il documento continuava oltre il tetto ([pagesRead] pagine lette di [pageCount]). Una pagina scansita non ha testo: per quella serve «Leggi testo» (`engine-viewer-ocr`).

## `engine-viewer-pdf/viewer/pdf/FluidPdfService.kt`

- `class FluidPdfService : Service()` — F8.31 · Il motore PDF nel suo processo, **isolato** (`android:isolatedProcess="true"` nel manifesto del modulo): nessun permesso, nessun file dell'app, nessuna rete; riceve il descrittore del file e risponde con le pagine, il testo, i collegamenti. Un PDF ostile che fa cadere PDFium fa cadere questo processo e basta: l'app riceve un `DeadObjectException` e mostra «Non riesco ad aprirlo».

## `engine-viewer-pdf/viewer/pdf/FluidPdfStrings.kt`

- `data class FluidPdfStrings(val cannotOpen: String = "Non riesco ad aprirlo.", val cannotRead: String = "Non riesco a leggere il file.", val needsCopy: String = "Su questo telefono il PDF si apre solo da una…, e per questo file le copie sono spente.", val tooLargeToCopy: String = "Il PDF è troppo grande per aprirlo da una copi…, val notResponding: String = "Il file non risponde. Riprova tra poco.", val tooSlow: String = "Il file arriva troppo piano. Riprova tra poco.", val pages: String = "Pagine", val version: String = "Versione", val versionValue: (String) -> String = { "PDF $it" }, val sectionDocument: String = "Documento", val title: String = "Titolo", val author: String = "Autore", val subject: String = "Oggetto", val keywords: String = "Parole chiave", val creator: String = "Creato con", val producer: String = "Prodotto da", val created: String = "Creato", val modified: String = "Modificato", val sectionSecurity: String = "Sicurezza", val encryption: String = "Cifratura", val encryptedWithPassword: String = "Sì, con password", val encryptedOpen: String = "Sì, si apre senza password", val notEncrypted: String = "No", val locked: String = "Protetto da password", val date: (Long) -> String = { millis -> DateFormat.getDateTimeInstance(Date…)` — F8.31 · Le parole del PDF fuori dal preset delle pagine: la frase del file che non si apre e le righe del pannello info. La famiglia si apre da sola (`META-INF/services`): un'app che traduce mette le sue in [current], una volta all'avvio. Le parole della richiesta della password, dell'indice e della selezione stanno in `FluidPagesPresetStrings`.
  - `companion object`
    - `var current: FluidPdfStrings` — Le parole in uso. Un'app che traduce le cambia all'avvio.
- `object FluidPdfIsolation` — F8.31 · Il processo isolato del motore PDF, visto dall'app. Il processo isolato fa girare anche l'`Application` dell'app: lì non ci sono file, rete né permessi, quindi un'`Application` che all'avvio legge un file o apre la rete esce subito:
  - `fun isIsolatedProcess(): Boolean` — Vero dentro un processo isolato (quello del motore PDF, o un altro isolato dell'app).
  - `var enabled: Boolean` — Falso spegne il motore isolato: i PDF tornano al `PdfRenderer` di serie di engine-viewer. Per le prove e per un'app che deve tornare indietro senza una build. Sulla JVM delle prove (Robolectric) il motore non c'è comunque.

## `engine-viewer/viewer/FluidDecodedImage.kt`

- `class FluidDecodedImage private constructor(val width: Int, val height: Int, val sourceWidth: Int, val sourceHeight: Int, private val bitmap: ImageBitmap?, val animation: Drawable?, private val region: (() -> ParcelFileDescriptor?)? = null)` — Un'immagine decodificata dal modulo, ferma o animata, pronta per il preset immagine.
  - `val animated: Boolean get()` — Vero se è un contenuto che si riproduce (una GIF o una WebP animata, decodificata su Android 9+).
  - `val still: ImageBitmap? get()` — La bitmap di un'immagine ferma, `null` se è animata.
  - `val aspectRatio: Float get()` — Il rapporto d'aspetto, per il telaio (limiti del pan, elemento condiviso).
  - `fun content(contentDescription: String? = null): FluidViewerContent.Image` — Il contenuto per il visore: un `FluidViewerContent.Image` col rapporto d'aspetto. Animata, passa dal preset immagine di engine-ui (`fluidAnimatedImage`: parte solo sulla pagina ferma, l'azione TalkBack «Riproduci»); ferma, il disegno di [Body].
  - `@Composable fun Body(contentDescription: String?, modifier: Modifier = Modifier)` — Disegna l'immagine adattata al posto che ha; se è animata la fa partire (salvo il movimento ridotto).
  - `companion object`
    - `const val DefaultMaxPixels: Long` — Il tetto di serie: 12 MP. Una foto di telefono normale si decodifica intera; una da 50 o 200 MP si riduce (per quelle i tasselli sono dell'app: il suo composable va come contenuto `Image`). A occhio, 22 novembre 2026.
    - `suspend fun decode(context: Context, uri: Uri, maxPixels: Long = DefaultMaxPixels, animate: Boolean = true): FluidDecodedImage` — Decodifica da un `Uri` (`content://`, `file://`, `android.resource://`).
    - `suspend fun decode(context: Context, source: FluidViewerSource, maxPixels: Long = DefaultMaxPixels, animate: Boolean = true): FluidDecodedImage` — F8.38 · Decodifica da una sorgente del registro ([FluidViewerSource]) **senza mai riaprire il descrittore per percorso** (`/proc/self/fd/N`): un descrittore proxy (il NAS o la cassaforte di un archivio, `StorageManager.openProxyFileDescriptor`) non si riapre così, e un numero già chiuso può essere di un altro file.
    - `suspend fun decode(file: File, maxPixels: Long = DefaultMaxPixels, animate: Boolean = true): FluidDecodedImage` — Decodifica da un file dell'app. F8.38: [file] è un file vero, mai un `/proc/self/fd/N` (i tasselli lo riaprono dopo, quando quel numero può essere già chiuso o di un altro file): per un descrittore, [decode] da una sorgente.

## `engine-viewer/viewer/FluidFileThumbnails.kt`

- `class FluidFileThumbnail internal constructor(val image: ImageBitmap, val fillsFrame: Boolean, val isPlaceholder: Boolean)` — F6C.17 · La miniatura di un file, come la mostra File di iOS: il contenuto in piccolo (le prime righe, la tabella, l'albero, la pagina, la copertina, l'icona dell'app, il modello) oppure, per un tipo che niente legge, l'icona del documento con l'estensione. Si chiede con [FluidFileThumbnails.load].
  - `val contentScale: ContentScale get()` — [ContentScale.Crop] per una figura, [ContentScale.Fit] per un foglio o un simbolo.
- `data class FluidThumbnailLook(val accent: Color, val accentSecondary: Color, val surface: Color, val dark: Boolean) : AbstractCoroutineContextElement(FluidThumbnailLook)` — I colori dell'app per le miniature che ne hanno (la tinta leggera dell'archivio, dei simboli): l'accento, il secondo accento, la superficie e il tema. La carta dei documenti resta bianca in tutti e due i temi.
  - `companion object Key : CoroutineContext.Key<FluidThumbnailLook>`
    - `val Light: FluidThumbnailLook get()` — Il chiaro di serie: systemBlue e systemIndigo di Apple sul grigio di sistema.
    - `val Dark: FluidThumbnailLook get()` — Lo scuro di serie.
    - `suspend fun current(): FluidThumbnailLook` — I colori del contesto, o [Light].
- `@Composable fun rememberFluidThumbnailLook(): FluidThumbnailLook` — I colori del tema Material corrente per le miniature: l'accento, il terziario, la superficie e il tema.
- `object FluidFileThumbnails` — F6C.17 · Le miniature dei file per l'app: **una chiamata, sempre un'immagine**.
  - `suspend fun read(context: Context, source: FluidViewerSource, sizePx: Int, look: FluidThumbnailLook = FluidThumbnailLook.Light, options: FluidViewerOptions = FluidViewerOptions()): FluidFileThumbnail?` — Read a content thumbnail from a source already owned by the caller, for example an item of an archive. The caller keeps the source open until the read completes. Returns null when only a placeholder is available.
  - `const val DefaultTimeoutMillis: Long` — Il tempo massimo di serie: 2,5 s. Office si dà 2 s per disegnare una pagina (F6C.15b) e un file grande deve ancora copiarsi; oltre, l'icona è meglio di una tessera vuota. A occhio, 23 novembre 2026.
  - `const val RetryAfterTimeoutMillis: Long` — Dopo quanto si riprova un file che aveva superato il tempo: 30 s, a occhio, 23 novembre 2026.
  - `const val Parallelism: Int` — Quanti file si leggono insieme: 3, come i nuclei grandi di un telefono di fascia media. A occhio, 23 novembre 2026.
  - `var memoryLimitBytes: Long` — Il tetto della cache in byte. Di serie un ottavo della memoria dell'app, al più 48 MB: una griglia di sessanta tessere da 450 px sta intera. Abbassarlo toglie subito le miniature in più.
  - `val cachedCount: Int get()` — Quante miniature e quanti byte tiene la cache adesso: per i test e per chi misura.
  - `val cachedBytes: Long get()`
  - `fun cached(file: FluidViewerFile, sizePx: Int, look: FluidThumbnailLook = FluidThumbnailLook.Light): FluidFileThumbnail?` — La miniatura già pronta, senza leggere niente: per la prima composizione di una tessera. `null` se non c'è.
  - `suspend fun load(context: Context, file: FluidViewerFile, sizePx: Int, look: FluidThumbnailLook = FluidThumbnailLook.Light, timeoutMillis: Long = DefaultTimeoutMillis, options: FluidViewerOptions = FluidViewerOptions()): FluidFileThumbnail` — La miniatura di [file], larga al più [sizePx] sul lato lungo (fra 32 e 1024), con i colori [look]. Dalla cache se c'è; altrimenti letta e disegnata fuori dal filo principale, entro [timeoutMillis]. Un file rotto, che manca o che supera il tempo dà l'icona del documento. Con quota già nulla alla prima chiamata, anche il simbolo minimo può essere rifiutato ([FluidViewerFailure.TooLarge]).
  - `suspend fun prefetch(context: Context, file: FluidViewerFile, sizePx: Int, look: FluidThumbnailLook = FluidThumbnailLook.Light)` — Prepara una tessera fuori schermo solo finché il processo permette il prefetch.
  - `fun evict(file: FluidViewerFile)` — Toglie dalla cache le miniature di [file], a ogni misura e con ogni colore.
  - `fun clear()` — Svuota la cache.
- `@Composable fun rememberFluidFileThumbnail(file: FluidViewerFile?, sizePx: Int, look: FluidThumbnailLook = rememberFluidThumbnailLook(), timeoutMillis: Long = FluidFileThumbnails.DefaultTimeoutMillis): FluidFileThumbnail?` — La miniatura di [file] in Compose: la cache alla prima composizione (la tessera che torna dal visore è già piena, e l'apertura dalla miniatura parte dalla stessa immagine), poi [FluidFileThumbnails.load]. `null` finché non c'è.
- `@Composable fun FluidFileThumbnailImage(thumbnail: FluidFileThumbnail, modifier: Modifier = Modifier.fillMaxSize(), contentDescription: String? = null)` — [thumbnail] nella sua tessera: ritagliata se è una figura, intera se è un foglio o un simbolo.

## `engine-viewer/viewer/FluidImageHeader.kt`

- `data class FluidImageHeader(val format: String, val width: Int, val height: Int, val animated: Boolean, val frameCount: Int?, val loopCount: Int?)` — Cosa dicono i primi byte di una GIF o di una WebP: misura, se è animata, quanti fotogrammi e quanti giri.
  - `val aspectRatio: Float? get()` — Il rapporto d'aspetto, `null` se la misura manca.
  - `companion object`
    - `fun read(bytes: ByteArray, length: Int = bytes.size): FluidImageHeader?` — Legge l'intestazione dai primi [length] byte, o `null` se non sono una GIF o una WebP (anche troncate). Non decodifica i pixel: segue i blocchi e conta i fotogrammi. Basta il primo mezzo megabyte per una GIF normale.

## `engine-viewer/viewer/FluidMedia3.kt`

- `class FluidMedia3Session(val player: Player) : FluidMediaSession, FluidMediaDurationLoader, FluidVideoGeometry, FluidAudioSpeed, AutoCloseable` — Il `Player` di Media3 dell'app come `FluidMediaSession` del visore. Il player resta **dell'app**: lo crea, lo prepara, sceglie il file e lo rilascia lei; la sessione lo legge e gli passa play, pausa e salto.
  - `var buffering: Boolean by mutableStateOf(false)` — Vero mentre il player carica (`STATE_BUFFERING`).
  - `var ended: Boolean by mutableStateOf(false)` — Vero quando il file è finito (`STATE_ENDED`): [play] riparte da capo.
  - `fun attach()` — Comincia ad ascoltare il player. Si chiama una volta; [close] smette.
  - `fun refresh()` — Rilegge tutto dal player. La chiamano gli eventi; serve a mano solo a chi non usa [attach].
  - `suspend fun followPosition()` — Aggiorna la posizione a ogni fotogramma mentre suona, e si ferma quando smette. Non torna mai: si annulla.
- `@Composable fun rememberFluidMedia3Session(player: Player): FluidMedia3Session` — La sessione di [player] per questa composizione: ascolta il player finché resta, e tiene la posizione al passo coi fotogrammi mentre suona. Il player non si rilascia qui: è dell'app.
- `@Composable fun FluidMedia3Video(session: FluidMedia3Session, modifier: Modifier = Modifier, surfaceView: Boolean = false)` — La superficie video di [session], centrata e col suo rapporto d'aspetto.
- `fun fluidMedia3Content(session: FluidMedia3Session, video: Boolean = true, surfaceView: Boolean = false, artwork: (@Composable () -> Unit)? = null): FluidViewerContent.Media` — Il contenuto del visore per un file che [session] riproduce: un video con la superficie ([video] vero, di serie) o un audio con la sua copertina ([artwork]). È il `FluidViewerContent.Media` che i preset video e audio leggono.

## `engine-viewer/viewer/FluidPageRenderer.kt`

- `interface FluidPageRendererBackend : Closeable` — F8.31 · Un documento a pagine che un altro modulo dei visori sa leggere (il PDF di `engine-viewer-pdf`, che lo legge da un processo isolato). Lo usa un thread solo: [FluidPageRenderer] chiama tutto in fila.
  - `val pageCount: Int`
  - `fun pageSize(index: Int): IntSize` — La pagina [index] in punti (1/72 di pollice).
  - `fun render(index: Int, target: IntSize): ImageBitmap` — La pagina [index] a [target] pixel, su fondo bianco, in una bitmap normale (non `HARDWARE`).
- `class FluidPageRenderer private constructor(private val queue: FluidPageRenderQueue<ImageBitmap>) : Closeable` — F8.31 · La coda delle pagine di engine-viewer per un documento aperto da un altro modulo: un thread solo, le cache delle pagine e delle anteprime, la memoria del visore (le quote di F7.13), la pagina per lo schermo nella memoria grafica sui dispositivi deboli (F8.18b) e la chiusura del documento quando il processo va in background.
  - `val count: Int get()` — Le pagine del documento, 0 finché [start] non è tornato.
  - `suspend fun start(): Int` — Apre il documento sul suo thread. Un errore qui chiude tutto e risale.
  - `suspend fun size(index: Int): IntSize`
  - `suspend fun render(index: Int, target: IntSize): ImageBitmap`
  - `suspend fun preview(index: Int): ImageBitmap`
  - `suspend fun prefetch(index: Int)`
  - `suspend fun <R> withDocument(block: (FluidPageRendererBackend) -> R): R` — Una domanda al documento sul suo thread, in fila con le rese.
  - `companion object`
    - `fun create(context: Context, threadName: String, open: () -> FluidPageRendererBackend, release: () -> Unit = {}): FluidPageRenderer` — Crea la coda per un documento che [open] apre; il thread si chiama [threadName].

## `engine-viewer/viewer/FluidPdfPageSource.kt`

- `class FluidPdfPageSource private constructor(private val queue: FluidPageRenderQueue<ImageBitmap>) : FluidPageSource, Closeable` — Un PDF per il preset delle pagine, con il `PdfRenderer` della piattaforma (`androidx.pdf` è in alfa e non si usa).
  - `suspend fun preview(index: Int): ImageBitmap` — L'anteprima della pagina [index], a lato lungo 256 px: quella da mostrare mentre si scorre.
  - `suspend fun prefetch(index: Int)` — Preriscalda una pagina vicina a bassa risoluzione finché la finestra ha margine.
  - `companion object`
    - `const val DefaultMaxCopyBytes: Long` — Il tetto della copia di un PDF che arriva da un `Uri` non ricercabile (un flusso, una pipe): `PdfRenderer` vuole un descrittore su cui spostarsi, quindi il file si copia nella cache dell'app. 512 MB, a occhio, 22 novembre 2026: un PDF più grande da un flusso è un caso da «Apri con…».
    - `var hardwareDisplay: Boolean?` — F8.18 · Le pagine per lo schermo nella memoria grafica (`Bitmap.Config.HARDWARE`), portate lì sul thread del PDF: il primo disegno di una pagina non carica la texture dentro il fotogramma del RenderThread. Di serie (null) **secondo la fascia del dispositivo** (F8.18b): accese sui più deboli, spente su quelli alti, con la regola di `viewerHardwarePages` di engine-ui (la riga di memoria non Piena, o il vetro sceso a Pr…
    - `suspend fun open(descriptor: ParcelFileDescriptor): FluidPdfPageSource` — Apre un PDF da un descrittore, che passa al sorgente (lo chiude lui, anche se l'apertura fallisce). Il descrittore deve essere ricercabile: per un `Uri` qualunque usare l'altro [open], che copia quando serve.
    - `suspend fun open(file: File): FluidPdfPageSource` — Apre un PDF da un file dell'app.
    - `suspend fun open(context: Context, uri: Uri, maxCopyBytes: Long = DefaultMaxCopyBytes): FluidPdfPageSource` — Apre un PDF da un `Uri` (`content://` o `file://`). Se il descrittore non è ricercabile copia il file nella cache dell'app, al più [maxCopyBytes], e cancella la copia alla chiusura. La copia si interrompe se chi chiama è annullato, e non lascia file a metà.

## `engine-viewer/viewer/FluidSyntax.kt`

- `value class FluidSyntaxRole private constructor(private val id: Int)` — Il ruolo di un pezzo di codice, da cui il preset testo sceglie il colore col tema ([fluidSyntaxAnnotated]).
  - `companion object`
    - `val Keyword: FluidSyntaxRole` — Parole riservate, letterali come `true`, `null`; nel Markdown i segni degli elenchi.
    - `val Type: FluidSyntaxRole` — Nomi di tipo (per convenzione con la maiuscola), le ancore e i tag di YAML.
    - `val String: FluidSyntaxRole` — Stringhe e caratteri, i valori fra virgolette.
    - `val Number: FluidSyntaxRole` — Numeri.
    - `val Comment: FluidSyntaxRole` — Commenti; nel Markdown le citazioni.
    - `val Tag: FluidSyntaxRole` — I tag di XML e HTML, le sezioni `[…]` di INI e TOML.
    - `val Attribute: FluidSyntaxRole` — Attributi, chiavi di JSON e YAML, annotazioni (`@Composable`), direttive (`#include`).
    - `val Heading: FluidSyntaxRole` — I titoli del Markdown.
    - `val Emphasis: FluidSyntaxRole` — Corsivo e grassetto del Markdown.
    - `val Link: FluidSyntaxRole` — I collegamenti del Markdown.
    - `val Code: FluidSyntaxRole` — Il codice dentro il Markdown (in linea e nei blocchi).
- `data class FluidSyntaxSpan(val start: Int, val end: Int, val role: FluidSyntaxRole)` — Un pezzo colorato di una riga, da [start] incluso a [end] escluso, in unità UTF-16 come `String`.
- `data class FluidSyntaxLine(val spans: List<FluidSyntaxSpan>, val endState: Int)` — I pezzi di una riga e lo stato con cui comincia la successiva (un commento a blocco aperto, una stringa lunga).
- `class FluidSyntaxHighlighter internal constructor(val language: String, private val lexer: Lexer)` — Colora una riga alla volta. Lo stato è un intero opaco: `0` è l'inizio del file, e lo stato con cui comincia una riga è l'[FluidSyntaxLine.endState] della precedente. Così un file letto a pezzi si colora a pezzi, e chi tiene gli stati all'inizio dei pezzi riparte da metà file senza ricolorare tutto.
  - `fun line(text: String, state: Int = 0): FluidSyntaxLine` — I pezzi colorati di [text], partendo da [state]. Una riga senza niente da colorare dà una lista vuota.
- `object FluidSyntax` — I colori di sintassi per poche lingue, senza librerie: lessici scritti qui, una riga alla volta, che riconoscono parole riservate, stringhe, numeri, commenti (anche a blocco su più righe), tag, attributi e i segni del Markdown. Non sono parser: un costrutto che non riconoscono resta del colore del testo, mai un errore.
  - `const val Kotlin`
  - `const val Java`
  - `const val Groovy`
  - `const val JavaScript`
  - `const val TypeScript`
  - `const val C`
  - `const val Cpp`
  - `const val CSharp`
  - `const val Swift`
  - `const val Go`
  - `const val Rust`
  - `const val Dart`
  - `const val Python`
  - `const val Json`
  - `const val Xml`
  - `const val Html`
  - `const val Markdown`
  - `const val Yaml`
  - `const val Ini`
  - `val languages: Set<String>` — Le lingue che sa colorare.
  - `fun languageFor(fileName: String, mimeType: String? = null): String?` — La lingua di un file dal nome (l'ultima estensione) e, se il nome tace, dal MIME; `null` se non la conosce.
  - `fun guessLanguage(sample: String): String?` — La lingua dal contenuto, per un testo senza nome utile: un oggetto o una lista JSON, un documento XML o HTML, uno script Python con lo shebang. Prudente: nel dubbio `null`.
  - `fun highlighter(language: String?): FluidSyntaxHighlighter?` — Il colorante di una lingua, o `null` se la lingua è `null` o sconosciuta.
  - `fun highlight(lines: List<String>, language: String?): List<List<FluidSyntaxSpan>>` — Colora righe consecutive di un file, dalla prima. Per un file letto a pezzi usare [highlighter] e gli stati.

## `engine-viewer/viewer/FluidSyntaxAnnotations.kt`

- `const val FluidSyntaxAnnotation: String` — Il tag delle annotazioni di sintassi: lo stesso che legge il preset testo di engine-ui (F6C.2, `FluidTextPresetDefaults.SyntaxAnnotation`). Il valore di ogni annotazione è il ruolo in minuscolo ([FluidSyntaxRole.annotation]: `keyword`, `type`, `string`, `number`, `comment`, `tag`, `attribute`, `heading`, `emphasis`, `link`, `code`).
- `val FluidSyntaxRole.annotation: String get()` — Il valore dell'annotazione di questo ruolo: il nome in minuscolo.
- `fun fluidSyntaxAnnotated(line: String, spans: List<FluidSyntaxSpan>): AnnotatedString` — [line] con un'annotazione [FluidSyntaxAnnotation] per ogni pezzo. Un pezzo fuori dalla riga si ignora.

## `engine-viewer/viewer/FluidTextDecoder.kt`

- `data class FluidTextCharset(val charset: Charset, val bomLength: Int, val certain: Boolean)` — Il charset con cui leggere un testo, e da dove viene.
- `object FluidTextDecoder` — Il riconoscimento del charset e la lettura di un testo con un tetto, in Kotlin puro (si prova sulla JVM).
  - `const val SampleBytes: Int` — Quanti byte guarda la stima: abbastanza per un sorgente intero, pochi per non leggere un file due volte.
  - `val Fallback: Charset by lazy` — Il ripiego per i byte che non sono UTF valido: windows-1252, o Latin-1 dove la piattaforma non lo avesse.
  - `fun detect(sample: ByteArray, length: Int = sample.size, declared: String? = null, complete: Boolean = true): FluidTextCharset` — Il charset dei primi [length] byte di [sample]. [declared] è il `charset=` del MIME (anche il MIME intero: `text/plain; charset=ISO-8859-1`). [complete] dice se [sample] è il file intero: se non lo è, una sequenza UTF-8 tagliata in fondo non conta come errore.
  - `fun looksBinary(sample: ByteArray, length: Int, charset: FluidTextCharset): Boolean` — Vero se i byte non sono un testo nel [charset] dato: un NUL dove il charset non lo prevede (in UTF-8 e nei charset a un byte), o più di un carattere di controllo su dieci (esclusi tab, a capo, ritorno, salto pagina ed escape). È la prova che separa un testo da un binario prima di mostrarlo.
  - `fun read(input: InputStream, fileName: String = "", mimeType: String? = null, totalBytes: Long? = null, limitBytes: Int = FluidTextDocument.DefaultLimitBytes, maxLineChars: Int = FluidTextDocument.DefaultMaxLineChars, language: String? = FluidSyntax.languageFor(fileName, mimeType)): FluidTextDocument?` — Legge un testo con un tetto: al più [limitBytes] byte di [input], poi il charset, i caratteri e le righe. Restituisce `null` se i byte non sono testo ([looksBinary]). Non chiude [input].
  - `fun decode(bytes: ByteArray, length: Int = bytes.size, truncated: Boolean = false, fileName: String = "", mimeType: String? = null, totalBytes: Long? = null, limitBytes: Int = FluidTextDocument.DefaultLimitBytes, maxLineChars: Int = FluidTextDocument.DefaultMaxLineChars, language: String? = FluidSyntax.languageFor(fileName, mimeType)): FluidTextDocument?` — Come [read], su byte già letti; [truncated] dice se il file continua oltre [length].
- `class FluidTextDocument internal constructor(val lines: List<String>, override val language: String?, val charset: FluidTextCharset, val truncated: Boolean, val bytesRead: Long, val totalBytes: Long?, val malformed: Boolean, val splitLines: Int, val limitBytes: Int) : dev.antigravity.fluidengine.ui.fluid.viewer.FluidStyledTextSource` — Un file di testo letto, pronto per il preset testo: tutte le righe in memoria (il tetto le tiene poche), la lingua per i colori, il charset e cosa è successo leggendo. Si crea con [FluidTextDecoder.read] o [fluidReadTextFile]; si passa al visore come `FluidViewerContent.Text(document)`.
  - `fun syntaxSpans(start: Int, count: Int): List<List<FluidSyntaxSpan>>` — I pezzi colorati delle righe da [start] per [count], o liste vuote se la lingua è assente o sconosciuta. Colora in avanti dalla prima riga non ancora vista e ricorda gli stati, così un pezzo a metà file costa solo le righe nuove.
  - `companion object`
    - `const val DefaultLimitBytes: Int` — Il tetto di serie: 4 MiB. Un sorgente o un registro normale ci sta intero; uno di centinaia di MB si apre subito e dice di essere troncato. In memoria sono al più circa 8 MB di caratteri. A occhio, 22 novembre 2026 (Universal Converter usava 256 KiB, che tagliava già un registro di un giorno).
    - `const val DefaultMaxLineChars: Int` — La riga più lunga che il preset riceve intera: oltre si spezza. A occhio, 22 novembre 2026.

## `engine-viewer/viewer/FluidThumbnailPainter.kt`

- `object FluidThumbnailPainter` — F6C.17 · Gli attrezzi con cui engine-viewer e i moduli di famiglia disegnano le miniature, nella grammatica di File e Quick Look di iOS 26 (`docs/liquid-glass/ricerca/visori-2.md` §2 e §3): - **il foglio** ([page]): la miniatura di un documento è la sua prima pagina, su carta bianca in chiaro e in scuro, come Quick Look. Testo, codice, Markdown, tabelle, alberi e mail si disegnano qui sopra;
  - `const val PageAspect: Float` — Il foglio dei documenti: 3:4, verticale, come le miniature di File per testo e codice. A occhio, 23 novembre 2026 (fiducia bassa sulle proporzioni esatte di Apple, che dipendono dal formato della pagina).
  - `const val TableAspect: Float` — Il foglio delle tabelle (CSV, TSV): 4:3, orizzontale, perché si legga «un pezzo di tabella». A occhio, 23 novembre 2026.
  - `const val MinSizePx: Int` — Il lato lungo più piccolo e più grande di una miniatura, in pixel: oltre, un'anteprima costa più di quanto mostra.
  - `const val MaxSizePx: Int`
  - `const val Paper: Int` — La carta: bianca anche nel tema scuro, come Quick Look (§2, «per i documenti è bianco»).
  - `const val Ink: Int` — L'inchiostro sulla carta, e quello attenuato (date, didascalie, intestazioni secondarie). Dai grigi di sistema di Apple.
  - `const val InkSecondary: Int`
  - `const val Rule: Int` — Le righe sottili (la griglia di una tabella, il bordo dell'icona del documento) e il fondo delle intestazioni.
  - `const val Fill: Int`
  - `const val Link: Int` — Il blu dei collegamenti sulla carta (systemBlue di Apple, chiaro).
  - `const val PageMargin: Float` — Il margine del foglio, sul lato corto: 8%, a occhio, 23 novembre 2026.
  - `const val CodeLinesPerPage: Int` — Quante righe di testo stanno nell'altezza di un foglio: 17 per il codice, 15 per la prosa. Abbastanza da «leggere le prime righe» su un tablet e da vedere la forma del testo su un telefono. A occhio, 23 novembre 2026.
  - `const val ProseLinesPerPage: Int`
  - `fun clampSize(sizePx: Int): Int` — Il lato lungo di [sizePx] riportato fra [MinSizePx] e [MaxSizePx].
  - `fun page(sizePx: Int, aspect: Float = PageAspect, clip: Boolean = true, draw: (canvas: Canvas, content: RectF, unit: Float) -> Unit): ImageBitmap` — Un foglio bianco di lato lungo [sizePx] e proporzioni [aspect] (larghezza su altezza). [draw] riceve la tela, il rettangolo dentro i margini e l'unità del testo (l'altezza di una riga di prosa). Con [clip] la tela è tagliata ai margini (il testo lungo non esce); senza, si può disegnare a vivo (una copertina).
  - `fun symbol(sizePx: Int, placeholder: Boolean = false, draw: (canvas: Canvas, size: Float) -> Unit): ImageBitmap` — Una tela quadrata trasparente di lato [sizePx] per un simbolo. [placeholder] vero: non mostra il contenuto.
  - `fun picture(bitmap: Bitmap): ImageBitmap` — [bitmap] come figura che riempie la tessera (una foto, un fotogramma, un modello disegnato).
  - `fun paint(textSize: Float, color: Int = Ink, monospace: Boolean = false, bold: Boolean = false): TextPaint` — Un pennello per il testo sulla carta.
  - `fun layout(text: CharSequence, paint: TextPaint, width: Int, wrap: Boolean = true, spacing: Float = 1.18f): StaticLayout` — Il testo [text], con i suoi span (colori, grassetto, dimensioni), largo [width]. Con [wrap] falso ogni riga resta intera e il foglio la taglia, come il codice nel visore.
  - `fun draw(canvas: Canvas, layout: StaticLayout, x: Float, y: Float): Float` — Disegna [layout] con l'angolo in alto a sinistra in ([x], [y]); dà la y sotto l'ultima riga.
  - `fun ellipsize(text: CharSequence, paint: TextPaint, width: Float): CharSequence` — [text] tagliato con «…» per stare in [width].
  - `fun syntaxColor(role: FluidSyntaxRole): Int` — Il colore di un ruolo di sintassi sulla carta: i colori di Xcode in chiaro, gli stessi della tavola D (parole chiave viola, tipi blu, stringhe rosse, numeri blu scuro, commenti grigi). Fissi, perché la carta è bianca in tutti e due i temi. A occhio, 23 novembre 2026.
  - `fun syntaxText(lines: List<String>, highlighter: FluidSyntaxHighlighter?): CharSequence` — Le righe [lines] colorate con [highlighter] (o in un colore solo, senza), una per riga, pronte per [layout].
  - `fun codePage(lines: List<String>, highlighter: FluidSyntaxHighlighter?, sizePx: Int): ImageBitmap` — Un foglio con le prime righe di codice, coi colori: carattere a spaziatura fissa, senza a capo, [CodeLinesPerPage] righe nell'altezza.
  - `fun linesPage(text: CharSequence, sizePx: Int, monospace: Boolean = true, linesPerPage: Int = CodeLinesPerPage, aspect: Float = PageAspect): ImageBitmap` — Un foglio di righe che non vanno a capo ([text], una per `\n`, coi suoi span): [linesPerPage] righe nell'altezza, a spaziatura fissa se [monospace]. Serve al codice, agli alberi di dati e ai testi strutturati.
  - `fun prosePage(text: CharSequence, sizePx: Int, aspect: Float = PageAspect): ImageBitmap` — Un foglio di prosa: [text] (anche con i suoi span) va a capo nella colonna, [ProseLinesPerPage] righe nell'altezza.
  - `fun documentIcon(extension: String, sizePx: Int): ImageBitmap` — L'icona di File per un tipo che non mostra il contenuto: un foglio bianco con l'angolo piegato, il bordo grigio e [extension] in maiuscolo sotto il centro. Uguale nei due temi, come in iOS. È un segnaposto: dice il tipo, non il contenuto. Le misure (foglio alto il 62% del lato, piega del 26%) sono a occhio, 23 novembre 2026.
  - `fun kindSymbol(glyph: ImageVector, label: String?, sizePx: Int, look: FluidThumbnailLook = FluidThumbnailLook.Light, placeholder: Boolean = false): ImageBitmap` — Il simbolo di un tipo nello stile della pagina «D · Mix»: una tessera arrotondata con la tinta leggera del file (la stessa sfumatura della pagina dell'archivio, più piena perché la tessera è piccola: [FluidThumbnailLook.accent] al 30% in alto, al 10% al centro, [FluidThumbnailLook.accentSecondary] al 30% in basso, sulla superficie; a occhio, 23 novembre 2026), il glifo nell'accento e, sotto, [label] in una capsula.
  - `fun drawGlyph(canvas: Canvas, vector: ImageVector, bounds: RectF, color: Int)` — Disegna l'icona [vector] (un `ImageVector` di `FluidIcons`) dentro [bounds], nel colore [color].
  - `fun blend(a: Int, b: Int, t: Float): Int` — [a] verso [b] di [t] (0–1), alfa compresa.

## `engine-viewer/viewer/FluidViewerException.kt`

- `value class FluidViewerFailure private constructor(private val id: Int)` — Perché un file non si è aperto. Non è un `enum` di proposito (regola 3.11): un motivo nuovo è una costante in più. Ogni motivo porta allo stesso ripiego, lo sconosciuto con «Apri con…»: il motivo serve al testo che lo spiega.
  - `companion object`
    - `val Unreadable: FluidViewerFailure` — Il file non si legge: sparito, permesso tolto, un `Uri` che non apre niente.
    - `val Corrupt: FluidViewerFailure` — I byte non sono quello che il tipo promette: un PDF rotto, un'immagine troncata.
    - `val Protected: FluidViewerFailure` — Un PDF con la password: il `PdfRenderer` della piattaforma non lo apre.
    - `val TooLarge: FluidViewerFailure` — Oltre il tetto di copia (un PDF da un `Uri` non ricercabile più grande del tetto).
    - `val Unsupported: FluidViewerFailure` — La piattaforma non sa decodificare questo tipo (un HEIF sotto Android 9, un formato sconosciuto).
- `class FluidViewerException(val failure: FluidViewerFailure, message: String, cause: Throwable? = null, val notice: String? = null) : IOException(message, cause)` — Un file che il modulo non ha potuto aprire, con il motivo.

## `engine-viewer/viewer/FluidViewerExtension.kt`

- `interface FluidViewerExtension` — F8.17 · Un'estensione dei visori: non apre un tipo nuovo (quello lo fa una [FluidViewerFamily]) ma **aggiunge qualcosa al contenuto** di un file già aperto. Il testo nelle immagini (`engine-viewer-ocr`) aggiunge «Leggi testo» a foto, schermate e PDF scansiti. Come una famiglia, si scopre da sola con `ServiceLoader` (`META-INF/services`): basta la dipendenza Gradle, e [rememberFluidViewerFiles] la usa.
  - `val id: String` — Un nome stabile e unico, per [FluidViewerExtensions.uninstall].
  - `fun decorate(context: Context, file: FluidViewerFile, content: FluidViewerContent): FluidViewerContent` — Il contenuto di [file] con l'aggiunta, o [content] com'è se non c'entra (un testo, un video). Si chiama sul filo principale, una volta per apertura e forma: per le pagine sulla sorgente che arriva (lo stesso oggetto resta), per un'immagine quando è decodificata. Deve essere veloce: il lavoro vero va fatto dopo, in sottofondo.
- `object FluidViewerExtensions` — F8.17 · Le estensioni dei visori trovate con `ServiceLoader`, più quelle installate a mano, meno quelle tolte (la scena «Senza moduli» della galleria, le prove). Un'app che apre i file da sé con [FluidViewerFile.open] chiama [decorate] sul contenuto.
  - `val extensions: List<FluidViewerExtension>` — Le estensioni attive.
  - `fun install(vararg extension: FluidViewerExtension)` — Aggiunge estensioni a mano; una con l'`id` di una trovata la sostituisce.
  - `fun uninstall(vararg id: String)` — Toglie le estensioni con questi `id`.
  - `fun restore(vararg id: String)` — Rimette le estensioni trovate e tolte (dopo [uninstall]).
  - `fun decorate(context: Context, file: FluidViewerFile, content: FluidViewerContent): FluidViewerContent` — [content] con le aggiunte di tutte le estensioni attive, nell'ordine del loro `id`.

## `engine-viewer/viewer/FluidViewerFamily.kt`

- `interface FluidViewerFamily` — F6C.8 · Una famiglia di tipi in un modulo facoltativo (`engine-viewer-office`, `-archive`, `-data`, `-graphics`, `-3d`). **Si registra da sola**: il modulo la dichiara in `META-INF/services/dev.antigravity.fluidengine.viewer.FluidViewerFamily` e [FluidViewerRegistry] la trova con `ServiceLoader` la prima volta che risolve. Basta la dipendenza Gradle;
  - `val id: String` — «office», «archive», «data», «graphics», «3d»: unico; compare nel pannello info (`FluidViewerType.family`).
  - `val types: List<FluidViewerFamilyType>` — I tipi che sa aprire, ognuno con le sue regole di riconoscimento.
  - `suspend fun open(request: FluidViewerRequest): FluidViewerOpened?` — Apre il file di [FluidViewerRequest.source] come [FluidViewerRequest.type]. `null`, oppure una [FluidViewerException], vuol dire «non questo»: il registro prova il candidato dopo, e tiene la prima eccezione come motivo. Un'altra eccezione vale come un file rotto ([FluidViewerFailure.Corrupt]). La sorgente non si chiude qui: è del documento, che la chiude con [FluidViewerOpened.close].
  - `suspend fun thumbnail(request: FluidViewerRequest, sizePx: Int): ImageBitmap?` — La miniatura per la griglia dell'app e per l'apertura (F6C.10), larga al più [sizePx]. `null`: l'icona del tipo.
- `data class FluidViewerFamilyType(val id: String, val label: String, val extensions: Set<String> = emptySet(), val mimeTypes: Set<String> = emptySet(), val signature: FluidViewerSignature? = null, val kind: FluidFileKind = FluidFileKind.Document, val priority: Int = 0, val preset: FluidViewerPreset = FluidViewerPreset.Custom)` — Un tipo di una [FluidViewerFamily] e come si riconosce. Il registro sceglie fra i candidati con quest'ordine: **la firma** ([signature], dai primi byte o da una voce del pacchetto ZIP) vale più dell'**estensione** ([extensions], senza il punto), che vale più del **MIME** ([mimeTypes]; «image/» seguito dall'asterisco vale per il gruppo);
- `class FluidViewerSignature private constructor(private val offset: Int, private val bytes: ByteArray?, private val entries: List<String>, private val alternatives: List<FluidViewerSignature>)` — Come si riconosce un tipo dai suoi byte. Due specie: - **i primi byte** ([bytes], [ascii]) a una posizione, entro i primi [HeaderBytes]; - **una voce del pacchetto** ([zipEntry]): il file è uno ZIP e il suo indice ha quella voce. Vale più dei primi byte, perché dice cosa c'è dentro: un DOCX è anche uno ZIP, e vince chi lo riconosce come Word.
  - `companion object`
    - `const val HeaderBytes: Int` — Quanti byte di testa legge il registro: le firme stanno qui dentro (il TAR, a 257, ci sta).
    - `fun bytes(vararg bytes: Int, offset: Int = 0): FluidViewerSignature` — I byte [bytes] (0–255) a partire da [offset].
    - `fun ascii(text: String, offset: Int = 0): FluidViewerSignature` — Il testo [text] in ASCII a partire da [offset] («%PDF-», «glTF», «8BPS»).
    - `fun zipEntry(vararg names: String): FluidViewerSignature` — Uno ZIP con almeno una di queste voci; un nome che finisce con «/» vale per ogni voce sotto quella cartella.
    - `fun anyOf(vararg signatures: FluidViewerSignature): FluidViewerSignature` — Una qualunque di queste: vale la più forte che si riconosce.
- `class FluidViewerRequest internal constructor(val context: Context, val source: FluidViewerSource, val type: FluidViewerFamilyType, val options: FluidViewerOptions, val openWith: (() -> Unit)?, val share: (() -> Unit)?, val media: ((FluidViewerType) -> FluidViewerContent?)?)` — Quello che una famiglia riceve per aprire un file: la [source] (che resta del documento), il [type] riconosciuto, i tetti dell'app in [options] e il suo [context] (l'applicazione). [openWith], [share] e [media] sono quelli che l'app ha dato al registro: una famiglia che apre un file dentro il suo (la voce di un archivio, un allegato) li passa a [FluidViewerRegistry.open] insieme a una nuova [FluidViewerSource].
- `class FluidViewerOpened(val content: FluidViewerContent, val details: List<FluidViewerDetail> = emptyList(), private val onClose: () -> Unit = {}) : Closeable` — Un file aperto da una famiglia: il [content] per il visore (`Pages`, `Grid`, `Text`, `Image`, `Custom`…), i [details] per il pannello info («Pagine 9», «Calibri → Carlito») e la chiusura ([onClose]), che il documento chiama una volta sola quando la pagina esce.
- `data class FluidViewerDetail(val label: String, val value: String, val section: String? = null)` — Una riga del pannello info: «Pagine» → «9». [section] le raggruppa («Documento», «Caratteri»), `null` in testa.

## `engine-viewer/viewer/FluidViewerFileCommands.kt`

- `data class FluidViewerFileCommands(val rename: ((FluidViewerFile) -> Unit)? = null, val move: ((FluidViewerFile) -> Unit)? = null, val duplicate: ((FluidViewerFile) -> Unit)? = null, val delete: ((FluidViewerFile) -> Unit)? = null, val more: ((FluidViewerFile) -> List<FluidViewerInfoAction>)? = null, val shareableUri: ((FluidViewerFile) -> Uri?)? = null, val noOtherApp: String = FluidOpenWith.NoOtherAppNotice)` — F6C.19 · Le azioni sul file che solo l'app sa fare, per il menu del nome in cima al visore ([FluidViewerFileActions]). Ognuna compare solo se l'app la dà; l'engine le chiama col file della pagina.
- `@Composable fun FluidViewerFiles.fileActions(index: Int, commands: FluidViewerFileCommands = FluidViewerFileCommands()): FluidViewerFileActions?` — F6C.19 · Le voci del menu del file per la pagina [index]: - **Condividi** e **Apri con…**: le callback di [rememberFluidViewerFiles] se l'app le dà, altrimenti l'engine col selettore di sistema (`ACTION_SEND` e `ACTION_VIEW`) sull'indirizzo che si può dare alle altre app, **senza questa app** (F8.30, E-04 di Pampa Archive: un'app che è il visore predefinito di un tipo non riapre sé stessa);

## `engine-viewer/viewer/FluidViewerFiles.kt`

- `data class FluidViewerFile(val uri: Uri, val name: String, val mimeType: String? = null, val sizeBytes: Long? = null, val modifiedAtMillis: Long? = null)` — Un file da mostrare: dove sta e cosa ne sa l'app. [sizeBytes] `null` è ignoto, zero è vuoto.
  - `val info: FluidFileInfo get()` — Le informazioni per lo sconosciuto e per il pannello: nome, MIME, dimensione e il tipo di `FluidFileKind`.
  - `val type: FluidViewerType get()` — Il tipo per il visore, da MIME e nome (senza leggere il file).
- `data class FluidViewerOptions(val textLimitBytes: Int = FluidTextDocument.DefaultLimitBytes, val textMaxLineChars: Int = FluidTextDocument.DefaultMaxLineChars, val imageMaxPixels: Long = FluidDecodedImage.DefaultMaxPixels, val animateImages: Boolean = true, val pdfMaxCopyBytes: Long = FluidPdfPageSource.DefaultMaxCopyBytes, val sourceMaxCopyBytes: Long = FluidViewerSource.DefaultMaxCopyBytes)` — I tetti con cui il modulo apre un file. I valori di serie sono quelli dei singoli decodificatori.
- `class FluidViewerDocument internal constructor(val file: FluidViewerFile, val type: FluidViewerType, val content: FluidViewerContent, val failure: FluidViewerException?, private val resource: Closeable?, val details: List<FluidViewerDetail> = emptyList()) : Closeable` — Un file aperto dal modulo: il contenuto per il visore, il tipo, e se qualcosa è andato storto il motivo. Va chiuso quando la pagina esce ([close]): libera il PDF e le sue copie. Il ripiego è sempre lo sconosciuto con «Apri con…» e «Condividi» dell'app, mai un vicolo cieco.
- `suspend fun fluidReadTextFile(context: Context, uri: Uri, fileName: String, mimeType: String? = null, sizeBytes: Long? = null, limitBytes: Int = FluidTextDocument.DefaultLimitBytes, maxLineChars: Int = FluidTextDocument.DefaultMaxLineChars): FluidTextDocument?` — Legge un file di testo da un `Uri`, con [FluidTextDecoder.read]; `null` se i byte non sono testo.
- `suspend fun FluidViewerFile.open(context: Context, options: FluidViewerOptions = FluidViewerOptions(), openWith: (() -> Unit)? = null, share: (() -> Unit)? = null, media: ((FluidViewerType) -> FluidViewerContent?)? = null): FluidViewerDocument` — Apre [FluidViewerFile] col decodificatore del suo tipo: l'immagine (anche animata), il PDF, il testo. Un video o un audio ha bisogno del player dell'app: [media] lo trasforma in contenuto (per esempio con [fluidMedia3Content]), e senza [media] il file va allo sconosciuto.
- `class FluidViewerFiles internal constructor(private val context: Context, private val scope: CoroutineScope)` — I file di un visore, aperti col modulo attorno alla pagina corrente: [content] dà il contenuto della pagina, e la prima volta comincia ad aprirla. Tiene aperti i file entro [window] pagine dall'ultima chiesta e chiude gli altri (un PDF lontano non tiene il suo renderer). Si crea con [rememberFluidViewerFiles]:
  - `val count: Int get()` — Quanti file.
  - `fun document(index: Int): FluidViewerDocument?` — Il file aperto alla pagina [index], `null` finché si apre.
  - `fun content(index: Int): FluidViewerContent` — Il contenuto della pagina [index]. La prima volta comincia ad aprire il file e chiude quelli lontani.
- `@Composable fun rememberFluidViewerFiles(files: List<FluidViewerFile>, options: FluidViewerOptions = FluidViewerOptions(), window: Int = 1, openWith: ((FluidViewerFile) -> Unit)? = null, share: ((FluidViewerFile) -> Unit)? = null, media: ((FluidViewerFile, FluidViewerType) -> FluidViewerContent?)? = null): FluidViewerFiles` — I file di [files] per il visore, aperti col modulo attorno alla pagina corrente e chiusi quando la composizione esce. [media] dà il contenuto di un video o di un audio col player dell'app (per esempio `{ _, type -> fluidMedia3Content(session, video = type.preset == FluidViewerPreset.Video) }`); senza, i video vanno allo sconosciuto. [openWith] e [share] diventano «Apri con…» e «Condividi» dello sconosciuto.

## `engine-viewer/viewer/FluidViewerLiveDetails.kt`

- `class FluidViewerLiveDetails(initial: List<FluidViewerDetail> = emptyList()) : AbstractList<FluidViewerDetail>()` — F7.20 · Le righe del pannello info che cambiano dopo l'apertura: il conto delle righe di un CSV che finisce in sottofondo, le pagine di un documento Office contate mentre si impagina. È una lista di sola lettura che è anche uno stato: chi la legge in composizione (`fluidDataViewerInfo`, `officeInfo`) si aggiorna da solo quando cambia.
  - `val current: List<FluidViewerDetail> get()` — Le righe di adesso, intere e immutabili. In composizione la lettura si iscrive ai cambi.
  - `fun replace(items: List<FluidViewerDetail>)` — Mette [items] al posto delle righe di adesso, in un passo solo. Righe uguali a quelle di adesso non cambiano niente.
  - `fun add(detail: FluidViewerDetail)` — Aggiunge [detail] in fondo.
  - `fun update(transform: (List<FluidViewerDetail>) -> List<FluidViewerDetail>)` — Cambia le righe con [transform], che riceve quelle di adesso e dà le nuove. I cambi di fili diversi passano uno alla volta, quindi [transform] vede sempre l'ultimo cambio: «aggiungi se manca» o «riempi se è vuota» sono sicuri.

## `engine-viewer/viewer/FluidViewerMemory.kt`

- `object FluidViewerRaster` — Adattatore dei moduli di famiglia per una superficie a misura riducibile e il suo scratch simultaneo.
  - `suspend fun thumbnail(context: Context, side: Int, draw: suspend (Int) -> ImageBitmap?): ImageBitmap?` — Anche le famiglie invocate direttamente usano gli stessi posti e la stessa quota delle tessere del registro.
  - `suspend fun thumbnailScratch(bytes: Long): (Long) -> Boolean` — Prenota scratch aggiuntivo di una famiglia fino al ritorno dal decoder della miniatura.
  - `fun observeCachePressure(context: Context, evict: () -> Unit): Closeable` — Invalida le cache di famiglia su trim o quando un decoder deve fare spazio al visibile.
  - `suspend fun readBytes(input: InputStream, limit: Int): ByteArray` — Copia in RAM una sorgente a lunghezza incerta. Prenota blocchi e array finale mentre entrambi esistono.
  - `suspend fun render(context: Context?, target: IntSize, bytesPerPixel: Int = 8, scratch: Long = 65536L, draw: suspend (IntSize) -> ImageBitmap?): ImageBitmap?` — Il sorgente riceve la misura ammessa prima di creare pixel. Lo scratch fisso include strisce o buffer del formato.

## `engine-viewer/viewer/FluidViewerRegistry.kt`

- `object FluidViewerRegistry` — F6C.8 · Il registro dei moduli dei visori. Un modulo di famiglia aggiunge i suoi tipi al risolutore **senza toccarlo**: basta che dichiari la sua [FluidViewerFamily] in `META-INF/services`, e il registro la trova con `ServiceLoader` la prima volta che serve. Niente App Startup, niente codice nell'`Application`.
  - `val families: List<FluidViewerFamily>` — Le famiglie trovate con `ServiceLoader` (`META-INF/services`), più quelle installate a mano con [install], meno quelle tolte con [uninstall]. Una famiglia installata con l'`id` di una trovata la sostituisce.
  - `fun install(vararg family: FluidViewerFamily)` — Aggiunge famiglie a mano: per i test, e per chi vuole un'istanza configurata al posto di quella trovata.
  - `fun uninstall(vararg id: String)` — Toglie le famiglie con questi `id`, trovate o installate: il loro tipo torna allo sconosciuto.
  - `suspend fun open(context: Context, source: FluidViewerSource, options: FluidViewerOptions = FluidViewerOptions(), openWith: (() -> Unit)? = null, share: (() -> Unit)? = null, media: ((FluidViewerType) -> FluidViewerContent?)? = null): FluidViewerDocument` — Apre [source] con il risolutore: un tipo di famiglia se un modulo lo conosce, altrimenti i preset di serie, e lo sconosciuto con «Apri con…» se niente lo apre. Serve anche ai moduli per i file dentro i file (la voce di un archivio, l'allegato di una mail): un PDF dentro uno ZIP usa il preset PDF, un DOCX allegato usa Office se c'è. Il documento **possiede** la sorgente e la chiude con sé;
  - `suspend fun thumbnail(context: Context, source: FluidViewerSource, sizePx: Int, options: FluidViewerOptions = FluidViewerOptions()): ImageBitmap?` — La miniatura del contenuto di [source], larga al più [sizePx]: quella della famiglia che lo apre, nell'ordine dei candidati, e (F6C.17) quelle di engine-viewer di serie, cioè le prime righe del testo e del codice coi colori e l'icona di un APK. `null` se niente ne dà una: per le foto e i PDF la miniatura è dell'app, e un tipo che niente legge non ha contenuto da mostrare. Non chiude [source].

## `engine-viewer/viewer/FluidViewerResumeStore.kt`

- `class FluidViewerResumeStore @VisibleForTesting internal constructor(private val file: File, val maxEntries: Int = DefaultMaxEntries, private val saveDelayMillis: Long = DefaultSaveDelayMillis, private val clock: () -> Long = System::currentTimeMillis)` — F8.18 · **Riprendi dallo stesso punto**: dove l'utente era in ogni documento e testo (la pagina e il punto della pagina, lo zoom, la riga), salvato **in modo leggero** e **cancellato quando il file non c'è più**. Un audio o un video riparte dall'inizio (F8.18b): il suo preset non legge il posto.
  - `data class Entry(val key: String, val uri: String, val revision: String?, val position: FluidViewerPosition, val savedAtMillis: Long)` — Una posizione salvata: la [key] del file, il suo indirizzo ([uri], per [prune]), la [revision] del contenuto, la [position] e quando è stata salvata. [encode] la scrive in una riga separata da tabulazioni.
    - `fun encode(): String`
    - `companion object`
  - `val all: List<Entry> get()` — Le posizioni salvate, dalla meno usata alla più usata.
  - `fun read(key: String): Entry?` — La posizione del file [key], o null.
  - `fun save(key: String, uri: String, revision: String?, position: FluidViewerPosition)` — Salva la [position] del file [key]. Una posizione all'inizio ([FluidViewerPosition.isStart]) non serve: toglie quella che c'era. La scrittura su disco arriva più tardi, tutta insieme.
  - `fun forget(key: String)` — Toglie la posizione del file [key] (l'app ha cancellato il file, o l'utente l'ha chiuso dall'inizio).
  - `fun forgetUri(uri: Uri)` — Toglie le posizioni di un indirizzo, qualunque sia la chiave.
  - `fun export(key: String): String?` — La riga della posizione di [key], per portarla su un altro dispositivo; null se non c'è.
  - `fun import(record: String): Boolean` — Prende la riga di un altro dispositivo ([export]). Vince la più recente: una riga più vecchia di quella che c'è non cambia niente. Vero se la posizione è entrata.
  - `fun observe(listener: (Entry) -> Unit): Closeable` — Avvisa [listener] a ogni posizione salvata, per l'app che la porta altrove. Chiudere per smettere.
  - `fun flush()` — Scrive subito sul disco ciò che è in memoria. Lo fa da sé quando l'app va in background.
  - `suspend fun prune(exists: suspend (Entry) -> Boolean?): Int` — Toglie le posizioni dei file che non esistono più: [exists] dice per ogni posizione se il suo file c'è ancora (vero), non c'è più (falso) o non si sa (null: la posizione resta, per esempio un provider che non risponde). Di serie si chiede all'indirizzo ([resumeTargetExists]). Restituisce quante posizioni sono uscite.
  - `suspend fun prune(context: Context): Int` — [prune] con la domanda di serie all'indirizzo di ogni file.
  - `val pruneDue: Boolean get()` — Vero se è passato un giorno dall'ultima pulizia (o non c'è mai stata).
  - `fun slot(file: FluidViewerFile, key: String = keyOf(file), revision: String? = revisionOf(file)): FluidViewerResumeSlot` — Il posto della posizione di [file] per il telaio ([FluidViewerResumeSlot]): la posizione della stessa revisione si applica, quella di un'altra si offre ([FluidViewerResumeSlot.stale]).
  - `companion object`
    - `const val DefaultMaxEntries: Int` — Le posizioni tenute: 300 file, una ventina di KB. A occhio, 25 novembre 2026.
    - `const val DefaultSaveDelayMillis: Long` — L'attesa prima di scrivere sul disco dopo l'ultima modifica: 1,5 s. A occhio, 25 novembre 2026.
    - `const val PruneIntervalMillis: Long` — Ogni quanto si cercano le posizioni dei file spariti: un giorno.
    - `fun get(context: Context): FluidViewerResumeStore` — Il negozio del processo, nel `noBackupFilesDir` dell'app. La prima volta scrive su disco quando l'app va in background e, se è passato un giorno, pulisce le posizioni dei file spariti fuori dal thread principale.
    - `fun keyOf(file: FluidViewerFile): String` — La chiave di serie di un file: il suo indirizzo. Lo stesso nome con un indirizzo diverso è un altro file.
    - `fun revisionOf(file: FluidViewerFile): String?` — La revisione di serie: peso e data, se si sanno; null se l'app non li dà (allora vale qualunque revisione).
- `fun resumeTargetExists(context: Context, uri: Uri): Boolean?` — Il file a [uri] esiste ancora? Vero, falso, o null se non si sa (un provider che non risponde, uno schema che non si può chiedere). `file://`: il disco. `content://`: una riga dal provider (nessun provider, un permesso perso o un documento sparito valgono falso). `android.resource://`: sempre vero.
- `@Composable fun rememberFluidViewerResume(files: FluidViewerFiles, store: FluidViewerResumeStore = FluidViewerResumeStore.get(LocalContext.current), key: (FluidViewerFile) -> String = FluidViewerResumeStore::keyOf, revision: (FluidViewerFile) -> String? = FluidViewerResumeStore::revisionOf): (Int) -> FluidViewerResumeSlot?` — Il posto della posizione di ogni file di [files] per [dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerResumeProvider]: `FluidViewerResumeProvider(rememberFluidViewerResume(files)) { FluidFileViewer(count = files.count, content = files::content) }`. Un file che il visore non riesce più a leggere perde la sua posizione.

## `engine-viewer/viewer/FluidViewerSource.kt`

- `interface FluidViewerSource : Closeable` — Il file da aprire con il registro (F6C.8): un `Uri` dell'app, un file suo, una voce di un archivio, un allegato. Si legge sempre dall'inizio con [open]; chi ha bisogno di spostarsi (uno ZIP, il `PdfRenderer`) chiede [seekable].
  - `val name: String` — Il nome con l'estensione vera, come lo vede chi usa l'app.
  - `val mimeType: String? get()`
  - `val sizeBytes: Long? get()` — `null` è ignoto, zero è vuoto.
  - `suspend fun modifiedAtMillis(): Long?` — F8.33 · Quando il file è stato cambiato l'ultima volta (millisecondi dal 1970), se si sa: con [sizeBytes] dice se, a una ripresa, è ancora lo stesso file (l'archivio riaperto dopo che il processo è stato ucciso). Le sorgenti di serie lo chiedono al disco (`file://`, un file dell'app) o al provider (`content://`, la colonna `last_modified` dei documenti); un flusso non lo sa. Di serie null.
  - `suspend fun open(): InputStream`
  - `suspend fun seekable(): ParcelFileDescriptor`
  - `companion object`
    - `const val DefaultMaxCopyBytes: Long` — Il tetto della copia di una sorgente che non si può spostare: 512 MB come il PDF di F6C.4, a occhio, 22 novembre 2026. Più grande, `FluidViewerFailure.TooLarge`: è un caso da «Apri con…».
    - `fun of(context: Context, uri: Uri, name: String, mimeType: String? = null, sizeBytes: Long? = null, maxCopyBytes: Long = DefaultMaxCopyBytes): FluidViewerSource` — Un `Uri` (`content://`, `file://`, `android.resource://`). [seekable] apre il descrittore del provider e, se è una pipe o un flusso, copia il file nella cache dell'app (`cacheDir/fluid-viewer`), al più [maxCopyBytes].
    - `fun of(file: File, name: String = file.name, mimeType: String? = null, deleteOnClose: Boolean = false): FluidViewerSource` — Un file dell'app. Con [deleteOnClose] il file si cancella alla chiusura (una voce estratta in cache).
    - `fun of(name: String, cacheDir: File, mimeType: String? = null, sizeBytes: Long? = null, maxCopyBytes: Long = DefaultMaxCopyBytes, read: suspend () -> InputStream): FluidViewerSource` — Un flusso che si può solo leggere dall'inizio (una voce di un archivio, un allegato decodificato): [open] lo chiede di nuovo a [read] ogni volta, [seekable] lo copia una volta in [cacheDir], al più [maxCopyBytes].

## `engine-viewer/viewer/FluidViewerText.kt`

- `data class FluidViewerTextResult(val text: String, val totalChars: Int?, val truncated: Boolean, val pages: IntRange? = null, val pageCount: Int? = null)` — Il testo di un file per Aria. [text] e' gia' tagliato a `maxChars`; [totalChars] e' quanto sarebbe stato intero (null se l'estrazione si e' fermata prima di saperlo), [truncated] dice se e' stato tagliato. Per un PDF [pages] e' l'intervallo delle pagine estratte, [pageCount] quante pagine ha il file.
- `enum class FluidViewerTextFailure` — Perche' un file non da' testo per Aria.
- `class FluidViewerTextException(val failure: FluidViewerTextFailure, message: String? = null, cause: Throwable? = null) : Exception(message ?: failure.name, cause)` — Un'estrazione rifiutata: [failure] dice perche'.
- `interface FluidPdfTextSource : java.io.Closeable` — Il testo di un PDF pagina per pagina (da 1), da chi lo sa: il testo vero del PDF (F8.31, `engine-viewer-pdf`) o le pagine lette con «Leggi testo» (OCR, `engine-viewer-ocr`). Null per una pagina senza testo. [close] lascia il documento.
  - `val pageCount: Int`
  - `suspend fun pageText(page: Int): String?`
- `interface FluidPdfTextProvider` — **L'aggancio del testo vero dei PDF** (F9.13 → F8.31): un modulo che sa leggere il testo di un PDF (`engine-viewer-pdf`, con `FluidPdfDocument`) lo dichiara in `META-INF/services/dev.antigravity.fluidengine.viewer.FluidPdfTextProvider`, e [FluidViewerText.pdf] lo trova da solo.
  - `suspend fun open(context: Context, uri: Uri, password: String? = null): FluidPdfTextSource?` — Il testo di [uri] pagina per pagina; null se il file non si apre (anche con una password che manca).
- `interface FluidViewerTextExtractor` — Un estrattore di una famiglia: dice se prende un tipo ([accepts]) e ne estrae il testo dai byte.
  - `fun accepts(mime: String, extension: String): Boolean`
  - `fun extract(bytes: ByteArray, mime: String, extension: String, maxChars: Int): FluidViewerTextResult` — Il testo di [bytes] (il file intero, gia' letto entro il tetto della sorgente), al piu' [maxChars] caratteri utili. Lancia [FluidViewerTextException] per un file rovinato o senza testo.
- `object FluidViewerText`
  - `const val DefaultSourceMaxBytes: Long` — Il tetto di serie dei byte letti dalla sorgente per estrarre il testo: 64 MB (un DOCX grande col testo piccolo passa).
  - `fun pageMark(page: Int, language: String = "it"): String` — Il segno di una pagina di un PDF nel testo per Aria.
  - `val builtIn: List<FluidViewerTextExtractor>` — Le famiglie di serie in questo modulo: la famiglia «testo» e la mail. Office ed EPUB stanno nei loro moduli.
  - `fun extract(input: InputStream, mime: String, extension: String, maxChars: Int, sensitive: Boolean = false, extractors: List<FluidViewerTextExtractor> = builtIn, sourceMaxBytes: Long = DefaultSourceMaxBytes): FluidViewerTextResult` — Il testo per Aria di un file, dai suoi byte ([input], letti al piu' fino a [sourceMaxBytes]). [mime] e [extension] dicono il tipo; [extractors] sono le famiglie (di serie [builtIn]; `engine-viewer-all` le da' tutte). [sensitive]: il file sta nella cartella sicura, e si rifiuta **prima** di leggere un byte.
  - `val pdfProviders: List<FluidPdfTextProvider> by lazy` — I fornitori del testo vero dei PDF presenti nell'app ([FluidPdfTextProvider]); di solito nessuno o uno.
  - `suspend fun pdf(context: Context, uri: Uri, pages: IntRange? = null, maxChars: Int, sensitive: Boolean = false, password: String? = null, ocr: FluidPdfTextSource? = null, providers: List<FluidPdfTextProvider> = pdfProviders, language: String = "it"): FluidViewerTextResult` — Il testo di un PDF per Aria (§ 5.2): prima il testo vero (un [FluidPdfTextProvider], F8.31), poi, se quello non c'e', le pagine di «Leggi testo» ([ocr], se il visore le ha). Col testo vero, «Leggi testo» vale **solo per le pagine che non ne hanno** (una scansione incollata in un PDF di testo, R6-C2): prima una pagina scansita restava vuota se il resto del documento aveva testo.
  - `suspend fun pdf(source: FluidPdfTextSource, pages: IntRange? = null, maxChars: Int, sensitive: Boolean = false, language: String = "it"): FluidViewerTextResult` — Il testo di un PDF per Aria, dalle pagine di [source] (il testo vero di F8.31, o «Leggi testo»): solo le [pages] scelte (di serie tutte), ognuna col suo segno («[Pagina 41]»), al piu' [maxChars]. [sensitive] rifiuta subito. Senza testo in nessuna pagina: [FluidViewerTextFailure.NoText] (il tasto propone «Leggi testo»).
  - `fun normalize(text: String): String` — A capo unici, niente caratteri di controllo (tranne a capo e tabulazione), spazi in fondo alle righe tolti.
  - `class Capped(private val max: Int)` — Un testo che cresce fino a un tetto: dopo, conta soltanto.
    - `var total`
    - `fun append(text: String)`
    - `val full: Boolean get()` — Vero quando il testo ha gia' passato il tetto: quello che segue non entra piu'.
    - `fun result(pages: IntRange? = null, pageCount: Int? = null, stoppedEarly: Boolean = false): FluidViewerTextResult`
  - `object TextFamily : FluidViewerTextExtractor` — Testo, codice, Markdown, JSON, CSV, XML…: decodificato col decodificatore dei visori ([FluidTextDecoder]: il BOM, il charset dichiarato, la stima, UTF-16 e Latin-1 compresi) e mandato in UTF-8.
  - `object Eml : FluidViewerTextExtractor` — Una mail `message/rfc822`: da, a, data, oggetto e il testo (la parte `text/plain`, o quella HTML senza i tag). Gli allegati della mail no (§ 5.2).
- `object FluidViewerTextHtml` — Le entita' HTML piu' comuni, per il testo di una pagina o di una mail HTML.
  - `fun entities(text: String): String`
  - `fun text(html: String): String` — Il testo di un XHTML (un capitolo di un EPUB): senza tag, coi paragrafi a capo.

## `engine-viewer/viewer/FluidViewerType.kt`

- `value class FluidViewerPreset private constructor(private val id: Int)` — Quale preset del visore mostra un file: [Image], [Video], [Audio], [Pages], [Text], [Grid], [Custom] o [Unknown].
  - `companion object`
    - `val Image: FluidViewerPreset` — Una foto, anche animata (GIF, WebP): `FluidViewerContent.Image`.
    - `val Video: FluidViewerPreset` — Un video: `FluidViewerContent.Media` con la superficie. Il player è dell'app.
    - `val Audio: FluidViewerPreset` — Un audio: `FluidViewerContent.Media` senza superficie.
    - `val Pages: FluidViewerPreset` — Un documento a pagine (PDF): `FluidViewerContent.Pages`.
    - `val Text: FluidViewerPreset` — Testo e codice: `FluidViewerContent.Text`.
    - `val Unknown: FluidViewerPreset` — Tutto il resto, e ogni eseguibile: `FluidViewerContent.Unknown`, con «Apri con…». Mai un vicolo cieco.
    - `val Grid: FluidViewerPreset` — F6C.8 · Un foglio di calcolo o una tabella (XLSX, ODS, CSV): `FluidViewerContent.Grid`. Lo danno le famiglie.
    - `val Custom: FluidViewerPreset` — F6C.8 · Una pagina disegnata dal modulo (archivio, albero JSON, EPUB, font, 3D): `FluidViewerContent.Custom`.
- `data class FluidViewerType(val preset: FluidViewerPreset, val kind: FluidFileKind, val mimeType: String?, val language: String?, val family: String? = null, val label: String? = null, val familyType: String? = null)` — Il tipo di un file per il visore, deciso da MIME, nome e, solo quando i due tacciono, dai primi byte.
  - `val executable: Boolean get()` — Vero se il file è un eseguibile: il preset è sempre [FluidViewerPreset.Unknown] e mostra l'avviso.
  - `companion object`
    - `fun of(mimeType: String?, fileName: String, header: ByteArray? = null): FluidViewerType` — Risolve un file. Precedenza, come in `FluidFileKind.from`: l'eseguibile vince sempre; poi l'estensione (l'ultima: `archivio.tar.gz` è `gz`), poi il MIME, poi la firma dei primi byte ([header], se c'è). Un MIME con parametri o in maiuscolo (`Text/Plain; charset=UTF-8`) vale come quello pulito; un MIME generico o malformato vale come nessun MIME. Un MIME in conflitto con l'estensione perde, salvo che sia eseguibile.
    - `val builtinTypes: List<FluidViewerBuiltinType> by lazy` — F8.36 · **I tipi che i preset di serie aprono da soli** (E-19 di Pampa Archive), senza moduli di famiglia: le immagini, i video, gli audio, il PDF, il testo e il codice. È l'elenco per i filtri «Apri con…» del manifest, lo stesso che [of] usa: ogni estensione e ogni MIME qui risolvono al loro preset (lo prova `F8p36ViewerTypesTest`), e nessun tipo che [of] apre per estensione o per MIME manca.
    - `fun typesJson(families: List<FluidViewerFamily> = FluidViewerRegistry.families): String` — F8.36 · I tipi che si aprono, in JSON, per una build o una prova: [builtinTypes] e i tipi di [families] (di serie quelle installate), sempre nello stesso ordine (le famiglie per `id`, le liste in ordine alfabetico), così due elenchi uguali sono lo stesso testo. È il formato di `engine-viewer/viewer-types.json`; un'app che installa solo alcune famiglie scrive il suo con le sue.
    - `fun sniff(header: ByteArray): FluidViewerPreset?` — Il preset dalla firma dei primi byte (almeno 12 servono a WebP e ai contenitori ISO), o `null` se non la riconosce. Serve al ripiego: un file senza estensione e senza MIME, o un `.txt` che in realtà è un PNG. Non sa riconoscere il testo (lo decide [FluidTextDecoder.looksBinary] sui byte veri).
- `data class FluidViewerBuiltinType(val id: String, val preset: FluidViewerPreset, val extensions: Set<String>, val mimeTypes: Set<String>, val excludedMimeTypes: Set<String> = emptySet(), val mimeSuffixes: Set<String> = emptySet())` — F8.36 · Un gruppo di tipi che un preset di serie apre da solo ([FluidViewerType.builtinTypes]), come `FluidViewerFamilyType` per le famiglie: [id] stabile («image», «video», «audio», «pdf», «text»), il [preset], le [extensions] (minuscole, senza punto) e i [mimeTypes]. Un MIME col jolly del genere («video/» e l'asterisco) vale per tutto il genere, come nei filtri del manifest;

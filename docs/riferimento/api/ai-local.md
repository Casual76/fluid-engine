<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/ai-local.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# API · engine-ai-local

_Generato sull'engine 4.0.0-dev da `scripts/gen_api_catalog.py`. Non si modifica a mano._

## `engine-ai-local/ai/local/LocalCtcAligner.kt`

- `class LocalCtcFrames(val frames: Int, val vocab: Int, val logProbs: FloatArray, val frameMillis: Int, val blank: Int)` — Le uscite di una testa CTC del modello per una finestra: [frames] fotogrammi da [frameMillis] ms, ognuno con i logaritmi delle probabilita' degli [vocab] gettoni del tokenizer dei tempi ([logProbs], fotogramma per fotogramma), e l'id del gettone «vuoto» ([blank]).
  - `fun at(frame: Int, token: Int): Float`
- `object LocalCtcAligner` — **L'allineamento CTC forzato** (come `torchaudio.functional.forced_align`): data la sequenza di gettoni del testo gia' scritto, trova il cammino piu' probabile nelle uscite della testa CTC e quindi in quali fotogrammi sta ogni gettone. Da li' l'inizio e la fine di ogni parola, sulla griglia dei fotogrammi.
  - `fun align(frames: LocalCtcFrames, tokens: IntArray): List<IntRange>?` — Il fotogramma di ogni gettone di [tokens] (inizio e fine, compresi), o null se il cammino non esiste (piu' gettoni che fotogrammi, o un gettone fuori dal vocabolario).
  - `fun words(frames: LocalCtcFrames, words: List<String>, tokenizer: LocalTokenizer): List<LocalWord>?` — Le parole [words] con i loro tempi in millisecondi (dall'inizio della finestra): ogni parola va dal primo fotogramma del suo primo gettone alla fine dell'ultimo. [tokenizer] da' i gettoni di ogni parola nel tokenizer dei tempi. Null se l'allineamento non riesce: allora niente tempi per parola, mai tempi inventati.

## `engine-ai-local/ai/local/LocalDeviceGate.kt`

- `class LocalSpeechRoute private constructor(val name: String)` — La strada che usa il modello: la dettatura dal vivo (P-39) o un lavoro lungo (P-36b). Non e' un `enum` (regola 3.11).
  - `companion object`
    - `val Dictation: LocalSpeechRoute`
    - `val LongJob: LocalSpeechRoute`
- `class LocalDeviceSnapshot(val batteryPercent: Int, val charging: Boolean, val powerSave: Boolean, val thermalStatus: Int, val totalMemoryBytes: Long, val abis: List<String>)` — Il telefono adesso, per il cancello: batteria, risparmio energetico, stato termico (le costanti di `PowerManager`, `THERMAL_STATUS_*`), memoria totale e ABI. [read] lo legge dal telefono; le prove lo scrivono a mano.
  - `companion object`
    - `fun read(context: Context): LocalDeviceSnapshot` — Il telefono adesso. Lo stato termico c'e' da Android 10; prima vale «normale».
- `class LocalDeviceVerdict internal constructor(val reasons: List<String>, val slow: Boolean)` — La risposta del cancello: [reasons] vuoto se si puo' partire, se no i motivi (il primo e' il piu' importante), con i nomi di P-36 § 3 e P-39 ([LocalDeviceGate.DeviceUnsupported], [LocalDeviceGate.Thermal], [LocalDeviceGate.Battery]). [slow] vero con lo stato termico `MODERATE`: si va avanti, ma piano (P-36 § 3).
  - `val ready: Boolean get()`
  - `val reason: String? get()`
- `class LocalDeviceGate(val minMemoryBytes: Long = 5_400_000_000L, val requiredAbi: String = "arm64-v8a", val batteryLowPercent: Int = 20, val batteryResumePercent: Int = 30)` — **I controlli prima di partire** (P-38 § 4): batteria, calore, memoria, ABI e la velocita' misurata. I motivi sono quelli del contratto di PampAI (P-36 § 3, P-39), cosi' PampAI li passa alle app cosi' come sono:
  - `fun check(snapshot: LocalDeviceSnapshot, route: LocalSpeechRoute, speed: LocalSpeechSpeed? = null, pausedForBattery: Boolean = false): LocalDeviceVerdict` — Il verdetto per [route] su [snapshot], con la velocita' [speed] misurata (null: non ancora misurata, non ferma).
  - `companion object`
    - `const val DeviceUnsupported: String`
    - `const val Thermal: String`
    - `const val Battery: String`
    - `const val DeviceBusy: String`
    - `const val ModelNotInstalled: String`
    - `const val ThermalModerate: Int` — `PowerManager.THERMAL_STATUS_MODERATE` e `THERMAL_STATUS_SEVERE`.
    - `const val ThermalSevere: Int`

## `engine-ai-local/ai/local/LocalModelManifest.kt`

- `class LocalSpeechMode private constructor(val name: String)` — Come il motore deve trattare un audio: [Verbatim] (di serie: tiene «ehm» e le ripetizioni) o [Clean] (le toglie: e' lo stesso modello, che non le scrive). Non e' un `enum` (regola 3.11).
  - `companion object`
    - `val Verbatim: LocalSpeechMode`
    - `val Clean: LocalSpeechMode`
    - `val all: List<LocalSpeechMode> by lazy`
    - `fun named(name: String): LocalSpeechMode?` — La modalita' col nome [name] (`verbatim`, `clean`), o null.
- `class LocalModelFile(val path: String, val sha256: String, val sizeBytes: Long, val url: String, val role: String = Data)` — Un file di un modello: dove sta nella cartella del modello ([path], anche in una sottocartella come `alignment_tokenizer/tokenizer.json`), l'impronta SHA-256, il peso, l'indirizzo a revisione fissata e a cosa serve ([role]: [Preprocessor], [Encoder], [Decoder], [Tokenizer], [AlignmentTokenizer], [Data]).
  - `val resource: FluidResourceFile` — La stessa voce per il deposito dei pacchetti di risorse (controlla percorso, impronta, peso e indirizzo).
  - `companion object`
    - `const val Preprocessor: String` — Lo spettrogramma (in ONNX): dall'audio a 16 kHz alle bande log-Mel.
    - `const val Encoder: String` — L'encoder (con le teste dei tempi).
    - `const val Decoder: String` — Il decoder.
    - `const val Tokenizer: String` — Il tokenizer del testo (`tokenizer.json`).
    - `const val AlignmentTokenizer: String` — **Il tokenizer dei tempi** (`alignment_tokenizer/tokenizer.json`): senza, niente tempi per parola ([LocalTiming.Segment]), mai tempi spostati (avvertenza di Notes, P-38 § 3).
    - `const val Data: String` — Un altro file (i pesi esterni `*.onnx.data`, la configurazione, la licenza).
- `class LocalModelManifest(val id: String, val version: Int, val title: String, val license: String, val files: List<LocalModelFile>, val languages: List<String> = emptyList(), val modes: List<LocalSpeechMode> = listOf(LocalSpeechMode.Verbatim), val windowMillis: Long = 35_000L, val maxTokensPerSecond: Double = 6.0, val licenseUrl: String? = null, val alignmentProbes: Map<String, List<Int>> = emptyMap())` — **La descrizione di un modello** (P-38 § 4): id, versione, licenza, lingue, modalita', la finestra massima e **lo SHA-256 di ogni file** (anche quelli di `alignment_tokenizer/`). I valori del nano (gli indirizzi di Hugging Face al commit fissato e le impronte) stanno nel manifesto di PampAI, non nell'engine: arrivano con un aggiornamento di PampAI.
  - `val sizeBytes: Long get()` — Il peso di tutti i file.
  - `fun file(role: String): LocalModelFile?` — Il primo file con il ruolo [role], o null.
  - `val hasAlignment: Boolean get()` — Vero se il manifesto ha il tokenizer dei tempi.
  - `fun toResourcePack(): FluidResourcePack` — Il pacchetto di risorse da scaricare col deposito di engine-transfer (`FluidResourcePacks`): id `<id>-v<versione>`.
  - `val packId: String get()` — L'id del pacchetto di risorse di questa versione.
  - `fun toJson(): String` — Lo stesso manifesto in JSON: il gestore lo salva accanto ai file, cosi' una versione installata si rilegge da sola.
  - `companion object`
    - `const val ManifestFile: String` — Il nome del manifesto salvato nella cartella di una versione installata.
    - `fun isValidId(id: String): Boolean` — Vero se [id] puo' essere l'id di un modello: minuscole, cifre, `-`, `_` e punti solo fra due pezzi (mai `.` o `..`, mai un separatore), da 2 a 48 caratteri. E' il nome della sua cartella: non deve poterne uscire (R5 della revisione).
    - `fun fromJson(text: String): LocalModelManifest` — Rilegge [toJson].

## `engine-ai-local/ai/local/LocalModelStore.kt`

- `class LocalInstalledModel internal constructor(val manifest: LocalModelManifest, val folder: File, val derived: Map<String, String> = emptyMap())` — Una versione installata di un modello: il suo manifesto e la cartella coi file. [derived] sono le impronte dei file che il gestore ha preparato al commit (il tokenizer veloce, `*.fluidtok`): chi li legge le ricontrolla prima (R4 della revisione).
  - `fun file(path: String): File` — Il file a [path] della cartella del modello.
  - `fun fileFor(role: String): File?` — Il file col ruolo [role] ([LocalModelFile.Encoder]…), o null se il manifesto non l'ha.
  - `val version: Int get()` — La versione.
  - `fun tokenizer(role: String): LocalTokenizer?` — Il tokenizer col ruolo [role] ([LocalModelFile.Tokenizer], [LocalModelFile.AlignmentTokenizer]), o null se il manifesto non l'ha: dal formato veloce se la sua impronta e' quella scritta al commit, se no dal JSON (gia' verificato).
- `class LocalModelSpace internal constructor(val neededBytes: Long, val freeBytes: Long)` — Quanto spazio serve e quanto ce n'e' per scaricare un modello: il peso che manca piu' il margine (200 MB), prima di cominciare (P-38 § 5).
  - `val enough: Boolean get()`
- `class LocalModelCommit internal constructor(val state: String, val installed: LocalInstalledModel?, val paths: List<String>)` — L'esito di [LocalModelStore.commit]. [state] e' [Committed] (la versione nuova e' quella in uso), [Incomplete] (mancano file: [paths]) o [Damaged] (file con l'impronta sbagliata, gia' tolti: [paths]). Negli ultimi due la versione di prima resta quella in uso, intatta.
  - `val committed: Boolean get()`
  - `companion object`
    - `const val Committed: String`
    - `const val Incomplete: String`
    - `const val Damaged: String`
- `class LocalModelDownload internal constructor(val refusal: String?, val space: LocalModelSpace, val install: FluidResourceInstall?)` — L'esito di [LocalModelStore.download]: rifiutato prima di cominciare ([refusal]) o affidato ai trasferimenti.
  - `val started: Boolean get()`
  - `companion object`
    - `const val Space: String` — Non c'e' spazio: il peso del modello piu' 200 MB (P-38 § 5).
    - `const val Consent: String` — Il consenso copre meno del peso da scaricare (D-76, B4).
- `class LocalModelStore(val root: File, private val freeSpace: (File) -> Long = { it.usableSpace }, val marginBytes: Long = DefaultMarginBytes, private val dispatcher: CoroutineDispatcher = Dispatchers.IO)` — **Il gestore dei modelli sul telefono** (P-38b, P-38 §§ 4–5): i modelli in una cartella dell'app (`noBackupFilesDir/models/`), **creata dall'app** (le cartelle create da `adb push` non si leggono: avvertenza del rapporto P-38a § 7), una cartella per versione:
  - `fun currentVersion(id: String): Int?` — La versione in uso del modello [id] (dal puntatore), o null. Non legge i file. Un id non valido lancia.
  - `fun installed(id: String): LocalInstalledModel?` — La versione in uso, col suo manifesto salvato, senza verificare le impronte (per lo stato della pagina); o null.
  - `suspend fun open(id: String, fullCheck: Boolean = true): LocalInstalledModel?` — **Il modello da caricare, verificato adesso** (la verifica all'uso): null se non c'e' o se un file non torna. Un file rovinato si toglie, cosi' lo stato diventa «da scaricare di nuovo». Un tokenizer veloce che non ha piu' l'impronta scritta al commit si toglie anche lui (si ricarica dal JSON e si riscrive uguale).
  - `fun space(manifest: LocalModelManifest, packs: FluidResourcePacks? = null): LocalModelSpace` — Lo spazio per scaricare [manifest]: i file che non sono gia' arrivati piu' il margine.
  - `fun download(manifest: LocalModelManifest, packs: FluidResourcePacks, consent: FluidResourceConsent): LocalModelDownload` — Fa scaricare [manifest] ai pacchetti di risorse ([packs], il cui catalogo contiene [LocalModelManifest.toResourcePack]), **col consenso** [consent]. Prima lo spazio: se non basta, [LocalModelDownload.Space] e nessuno scaricamento.
  - `suspend fun receive(manifest: LocalModelManifest, path: String, source: File): Boolean` — **Riceve** il file [path] di [manifest] da [source] (appena scaricato): lo sposta nella cartella `.staging` della versione, che crea se serve. Falso se il percorso non e' del manifesto o se il peso non torna (allora [source] resta dov'e'). L'impronta si verifica tutta al [commit].
  - `suspend fun receiveFrom(packs: FluidResourcePacks, manifest: LocalModelManifest): Boolean` — Riceve tutti i file di [manifest] dal deposito dei pacchetti di risorse ([packs]), dove i trasferimenti li hanno scaricati e verificati: li sposta (stesso disco, niente copie da 600 MB) nella cartella `.staging`. Falso se il pacchetto non e' ancora tutto arrivato.
  - `suspend fun commit(manifest: LocalModelManifest, inUse: (Int) -> Boolean = { false }): LocalModelCommit` — **Lo scambio a verifica fatta.** Controlla ogni file della versione in arrivo (peso e impronta); se tutto torna, la rende la versione in uso (la cartella prende il suo nome, poi il puntatore cambia in un colpo solo) e toglie le versioni vecchie che [inUse] non dice in uso. Se no la versione di prima resta quella in uso e i file sbagliati si tolgono.
  - `suspend fun pruneOld(id: String, inUse: (Int) -> Boolean = { false }): Unit` — Toglie le versioni che non sono quella in uso ne' in uso per [inUse], le cartelle `.old` lasciate da una reinstallazione, e le `.staging` di versioni **piu' vecchie** di quella in uso. La `.staging` della versione in uso resta: e' la sua reinstallazione (dopo un file rovinato) in arrivo, coi file gia' presi dal deposito.
  - `suspend fun discardStaging(manifest: LocalModelManifest): Unit` — Toglie la cartella `.staging` di [manifest] (un aggiornamento lasciato a meta' e annullato).
  - `suspend fun remove(id: String, inUse: (Int) -> Boolean = { false }): Boolean` — **Disinstalla** il modello [id]: libera lo spazio. Falso (e niente tolto) se [inUse] dice che la versione in uso sta lavorando: prima si ferma chi la usa.
  - `companion object`
    - `const val DefaultMarginBytes: Long` — Il margine di spazio oltre al peso del modello: 200 MB (P-38 § 5).
    - `const val DerivedFile: String` — Le impronte dei file preparati dal gestore (il tokenizer veloce), nella cartella di una versione.
    - `const val VerifiedFile: String` — Il segno dell'ultima verifica intera, nella cartella di una versione.
    - `const val Folder: String` — La cartella dei modelli dentro `noBackupFilesDir`.
    - `fun open(context: Context): LocalModelStore` — Il gestore dell'app: `noBackupFilesDir/models`, una cartella che crea l'app (fuori dal backup).

## `engine-ai-local/ai/local/LocalNanoEngine.kt`

- `class LocalNanoEngine internal constructor(private val runnerFactory: (LocalInstalledModel, LocalSpeechOptions) -> LocalNanoRunner) : LocalSpeechEngine` — **Il motore del nano** (Cohere Transcribe 2 nano, la conversione ONNX di P-38a) dietro [LocalSpeechEngine]: il nucleo Kotlin della prova sul Tab S9 (app di prova, commit 87b18ea: `NanoModel`, `Transcriber`, `Tokenizers`, `WordAligner`), portato qui.
  - `var timingProblem: String?` — Perche' non ci sono i tempi per parola, se non ci sono (dal caricamento o dalla prima finestra).
  - `companion object`
    - `const val AlignmentTokenizerMismatch: String` — Il tokenizer dei tempi non e' quello del modello (le classi della testa CTC, o una parola di prova, non tornano).

## `engine-ai-local/ai/local/LocalOnnxRuntime.kt`

- `class LocalOnnxSessions internal constructor(val environment: OrtEnvironment, val preprocessor: OrtSession?, val encoder: OrtSession, val decoder: OrtSession) : Closeable` — Le sessioni di ONNX Runtime di un modello aperte da [LocalOnnxRuntime.open]: lo spettrogramma, l'encoder e il decoder (null quelle che il manifesto non ha). Il motore del nano ([LocalSpeechEngine]) le usa; si chiudono insieme.
- `object LocalOnnxRuntime` — **ONNX Runtime per Android, come l'ha provato P-38a sul Tab S9** (rapporto § 2.4 e § 3): solo CPU (XNNPACK e' piu' lento), **4 fili**, **l'arena di memoria spenta** (accesa la memoria sale a 1,3–1,5 GB e non scende piu'), il «prepacking» lasciato acceso (spento il decoder e' 5 volte piu' lento), le ottimizzazioni del grafo tutte.
  - `fun environment(): OrtEnvironment` — L'ambiente di ONNX Runtime, con la **telemetria spenta**: il riconoscimento sul telefono non parla con nessuno (il manifesto del modulo toglie anche il `TelemetryInitializer` dell'AAR, che partirebbe a ogni avvio dell'app).
  - `fun sessionOptions(options: LocalSpeechOptions = LocalSpeechOptions()): OrtSession.SessionOptions` — Le opzioni di una sessione per [options]: fili, arena, ottimizzazioni.
  - `fun open(model: LocalInstalledModel, options: LocalSpeechOptions = LocalSpeechOptions()): LocalOnnxSessions` — Apre le sessioni di [model] (gia' verificato da [LocalModelStore.open]) con [options]. Lancia se l'encoder o il decoder mancano nel manifesto.

## `engine-ai-local/ai/local/LocalSpeechBenchmark.kt`

- `class LocalSpeechSpeed(val rtf: Double, val worstRtf: Double, val audioMillis: Long, val computeMillis: Long)` — La velocita' misurata su questo telefono: il **fattore di tempo reale** ([rtf]: secondi di calcolo per secondo di audio; 0,12 vuol dire otto volte piu' svelto del parlato) e i cancelli che ne vengono (P-38 § 4, P-39, V2-14):
  - `val dictationReady: Boolean get()`
  - `val longJobsReady: Boolean get()`
  - `val targetChunkMillis: Long`
  - `fun allows(route: LocalSpeechRoute): Boolean` — Vero se la strada [route] passa il cancello della velocita'.
  - `companion object`
    - `const val DictationMaxRtf: Double` — Il cancello della dettatura (P-39).
    - `const val LongJobMaxRtf: Double` — Il cancello dei lavori lunghi (P-36b).
    - `const val MinChunkMillis: Long`
    - `const val MaxChunkMillis: Long`
- `class LocalSpeechBenchmark(private val clock: () -> Long = { System.nanoTime() / 1_000_000L }, private val warmUp: Int = 1)` — **La misura breve dopo l'installazione** (P-38 § 4): trascrive qualche finestra vera (PampAI porta una clip italiana di circa 30 s) e misura il fattore di tempo reale su questo telefono. Prima una finestra a vuoto ([warmUp]), che non conta: il primo giro paga il caricamento delle pagine del modello.
  - `fun measure(model: LocalSpeechModel, clips: List<FloatArray>, language: String? = null): LocalSpeechSpeed` — Misura [model] (gia' caricato) sulle finestre [clips] (16 kHz, mono, ciascuna ≤ della finestra del modello).

## `engine-ai-local/ai/local/LocalSpeechCutter.kt`

- `class LocalSpeechWindow(val startSample: Int, val endSample: Int, val hardCut: Boolean = false)` — Una finestra di un audio lungo: i campioni da [startSample] (compreso) a [endSample] (escluso). [hardCut] vero se non c'era una pausa e la finestra e' stata tagliata alla lunghezza massima.
  - `val startMillis: Long get()`
  - `val endMillis: Long get()`
  - `val durationMillis: Long get()`
- `class LocalSpeechCutter(val maxWindowMillis: Long = 30_000L, val minWindowMillis: Long = 10_000L, val minPauseMillis: Long = 200L, private val options: LocalSpeechOptions = LocalSpeechOptions())` — **Il taglio di un audio lungo nelle pause** (P-36 § 3, P-38 § 4): finestre **al piu' di [maxWindowMillis]** (30 s, sotto i 35 s del nano), tagliate a meta' di una pausa. Fra le pause che cadono fra [minWindowMillis] e [maxWindowMillis] dalla fine della finestra di prima sceglie la piu' lunga (a parita', la piu' tarda); senza pause taglia netto alla lunghezza massima ([LocalSpeechWindow.hardCut]).
  - `fun cut(pcm: FloatArray): List<LocalSpeechWindow>` — Le finestre di [pcm] (16 kHz, mono), in ordine, una dopo l'altra, senza buchi e senza sovrapposizioni.

## `engine-ai-local/ai/local/LocalSpeechForeground.kt`

- `object LocalSpeechForeground` — **Il servizio in primo piano della trascrizione sul telefono**: il tipo e la notifica muta. Il servizio lo fa PampAI (avvertenza del rapporto P-38a § 2.4: dietro un'attivita' Android congela il processo); l'engine da' il tipo giusto per la versione di Android e una notifica che non suona mai (C5: l'avanzamento lo mostra l'app che chiama).
  - `const val ChannelId: String` — Il canale, silenzioso.
  - `const val NotificationId: Int` — L'id della notifica del servizio.
  - `fun serviceType(sdk: Int = Build.VERSION.SDK_INT): Int` — Il tipo del servizio in primo piano per [sdk].
  - `fun permission(sdk: Int = Build.VERSION.SDK_INT): String?` — Il permesso che il manifesto dell'app deve dichiarare per [serviceType] su [sdk] (null sotto Android 14).
  - `fun notification(context: Context, progress: Float? = null, title: CharSequence? = null, text: CharSequence? = null, contentIntent: PendingIntent? = null): Notification` — La notifica muta: il canale a importanza bassa (creato se manca), nessun suono e nessuna vibrazione, sempre li' finche' il servizio gira. [progress] fra 0 e 1, o null per la barra senza misura; [contentIntent] il tocco (di serie apre l'app).
  - `fun ensureChannel(context: Context)` — Crea il canale silenzioso, se manca.

## `engine-ai-local/ai/local/LocalSpeechModel.kt`

- `class LocalTiming private constructor(val name: String)` — Da dove vengono i tempi di un risultato. Non e' un `enum` (regola 3.11).
  - `companion object`
    - `val Word: LocalTiming`
    - `val Segment: LocalTiming`
    - `const val AlignmentTokenizerMissing: String` — Il tokenizer dei tempi non c'e' (o non si carica): niente parole, mai tempi spostati di secondi.
    - `const val NotRequested: String` — I tempi non sono stati chiesti.
    - `const val NoTimingHeads: String` — Il motore non ha dato le uscite delle teste dei tempi.
    - `const val AlignmentFailed: String` — L'allineamento non ha trovato un cammino (testo e audio non tornano).
- `class LocalWord(val text: String, val startMillis: Long, val endMillis: Long)` — Una parola col suo inizio e la sua fine, in millisecondi dall'inizio dell'audio dato a [LocalSpeechModel.transcribe].
- `class LocalTranscript(val text: String, val words: List<LocalWord>, val durationMillis: Long, val timing: LocalTiming, val timingReason: String? = null, val tokens: Int = 0, val truncated: Boolean = false, val trimmedMillis: Long = 0L)` — Il risultato di una finestra.
- `class LocalEngineOutput(val text: String, val tokens: Int, val truncated: Boolean = false, val timing: LocalCtcFrames? = null, val words: List<LocalWord>? = null, val timingReason: String? = null)` — Quello che il motore restituisce per una finestra (gia' senza il silenzio in testa). I tempi arrivano in uno dei due modi: [words] gia' fatte dal motore (il nano: CTC e confini, [LocalNanoEngine]) o le uscite grezze di una testa CTC ([timing]) che [LocalSpeechModel] allinea col tokenizer dei tempi. Con [words] nullo e [timingReason] detto, niente tempi.
- `interface LocalSpeechEngine : Closeable` — **Il motore dietro l'interfaccia** (P-38 § 3: «in tutti e due i casi il modulo nasconde il motore dietro la stessa interfaccia»): il nano con ONNX Runtime ([LocalNanoEngine]), un altro motore domani, un motore finto nelle prove. Il motore non taglia il silenzio e non controlla la finestra: lo fa [LocalSpeechModel] attorno.
  - `fun load(model: LocalInstalledModel, options: LocalSpeechOptions)` — Carica il modello [model] con [options] (fili, arena). Si chiama una volta, prima di [decode].
  - `val handlesWordTiming: Boolean get()` — Vero se il motore gestisce da se' i tempi per parola ([LocalEngineOutput.words] e [LocalEngineOutput.timingReason]), cosi' [LocalSpeechModel] non carica una seconda copia del tokenizer dei tempi. Di serie falso.
  - `val wordTimingReady: Boolean get()` — Se [handlesWordTiming] e' vero, dice se i tempi per parola sono disponibili adesso (dopo [load], o dopo una finestra che ha scoperto uno scarto sulle teste). Di serie falso.
  - `fun decode(pcm: FloatArray, language: String?, mode: LocalSpeechMode, maxTokens: Int): LocalEngineOutput` — Trascrive [pcm] (16 kHz, mono, fra -1 e 1), al piu' [maxTokens] gettoni (oltre si ferma e lo dice in [LocalEngineOutput.truncated]), nella lingua [language] (null: la sceglie il modello) e nella modalita' [mode].
  - `fun decode(pcm: FloatArray, language: String?, mode: LocalSpeechMode, maxTokens: Int, timestamps: Boolean): LocalEngineOutput` — Come [decode], dicendo se servono i tempi per parola ([timestamps]): un motore che allinea da se' ([LocalNanoEngine]) salta CTC e confini quando [timestamps] e' falso (dettatura, riscaldamento). Di serie chiama [decode] a 4 parametri.
- `class LocalSpeechOptions(val threads: Int = 4, val cpuArena: Boolean = false, val minTokens: Int = 16, val silenceFloor: Float = 0.005f, val silenceRatio: Float = 0.1f, val trimAfterMillis: Long = 300L, val keepMillis: Long = 200L)` — Le opzioni del motore. I valori di serie sono quelli della prova del nano sul Tab S9 (P-38a § 2.4):
- `class LocalSpeechException(val reason: String, message: String) : IllegalArgumentException(message)` — Un errore di [LocalSpeechModel] con un motivo leggibile da un'app ([reason]).
  - `companion object`
    - `const val WindowTooLong: String` — Una finestra piu' lunga di quella del modello (35 s per il nano).
    - `const val LanguageUnsupported: String` — Una lingua che il modello non ha (fuori dalle 14 del nano).
    - `const val ModeUnsupported: String` — Una modalita' che il modello non ha.
    - `const val NotLoaded: String` — Il modello non e' caricato.
    - `const val LanguageRequired: String` — Il motore vuole la lingua (il nano: il suo gettone nel prompt), e non e' stata data.
- `class LocalSpeechModel(val model: LocalInstalledModel, private val engine: LocalSpeechEngine, val options: LocalSpeechOptions = LocalSpeechOptions()) : Closeable` — **Il riconoscimento della voce sul telefono** (P-38 § 4): [load], [transcribe], [close], attorno a un [LocalSpeechEngine].
  - `val wordTiming: Boolean get()` — Vero se i tempi per parola sono disponibili adesso (tokenizer dei tempi caricato e verificato).
  - `fun load()` — Carica il motore e, se serve, il tokenizer dei tempi. Una volta sola; le chiamate dopo non fanno niente.
  - `fun transcribe(pcm: FloatArray, language: String? = null, mode: LocalSpeechMode = LocalSpeechMode.Verbatim, timestamps: Boolean = true): LocalTranscript` — Trascrive una finestra di [pcm] (16 kHz, mono, fra -1 e 1). Vedi la classe per le regole.
  - `fun transcribe(pcm: ShortArray, language: String? = null, mode: LocalSpeechMode = LocalSpeechMode.Verbatim, timestamps: Boolean = true): LocalTranscript` — Lo stesso, da PCM a 16 bit.
  - `companion object`
    - `const val SampleRate: Int` — La frequenza dell'audio del modello.

## `engine-ai-local/ai/local/LocalSpeechPool.kt`

- `class LocalSpeechLease internal constructor(val model: LocalSpeechModel, val route: LocalSpeechRoute, private val pool: LocalSpeechPool) : Closeable` — Un uso del modello preso da [LocalSpeechPool.acquire]: si restituisce con [close] (una volta sola).
- `class LocalSpeechPool(private val loader: suspend () -> LocalSpeechModel, private val scope: CoroutineScope, val idleMillis: Long = 60_000L)` — **Una sola copia del modello caricata** per tutto il processo (rilievo R-14 di PampAI): la sessione di dettatura e un lavoro di Notes la condividono, invece di caricarne due (oltre 1 GB). Si carica al primo [acquire] con [loader] e si libera [idleMillis] dopo l'ultimo uso (60 s); un [acquire] nel frattempo la tiene.
  - `var loads: Int` — Quante volte il modello e' stato caricato (le prove contano che sia una).
  - `val dictating: StateFlow<Boolean>` — Vero mentre una dettatura usa il modello.
  - `val isLoaded: Boolean get()` — Vero se il modello e' in memoria adesso.
  - `val activeUsers: Int get()` — Quanti usi sono aperti adesso.
  - `suspend fun acquire(route: LocalSpeechRoute): LocalSpeechLease` — Prende il modello per [route]: lo carica se non c'e' (con [loader] e [LocalSpeechModel.load], che legge centinaia di MB: si chiama fuori dal thread principale), se no da' la stessa copia. Si restituisce con [LocalSpeechLease.close].
  - `suspend fun <T> use(route: LocalSpeechRoute, block: suspend (LocalSpeechModel) -> T): T` — Fa [block] col modello per [route], e lo restituisce alla fine.
  - `fun isUsing(version: Int): Boolean` — Vero se la versione [version] e' caricata e qualcuno la sta usando, **o se una copia si sta caricando** (qualunque versione: mentre ONNX Runtime apre i file la versione non si sa ancora, e un aggiornamento non deve togliere la cartella sotto di lui).
  - `fun reloadWhenIdle()` — Dopo un aggiornamento: la copia in memoria si libera appena nessuno la usa, e il prossimo uso carica la nuova.
  - `fun close()` — Libera il modello subito (alla chiusura del servizio).

## `engine-ai-local/ai/local/LocalTokenizer.kt`

- `class LocalTokenizer internal constructor(internal val vocab: Map<String, Int>, internal val merges: Map<String, Int>, internal val added: Map<Int, Boolean>, internal val unkId: Int, private val metaspace: String?, private val byteLevel: Boolean, val sourceSha256: String)` — Un tokenizer BPE nel formato di Hugging Face (`tokenizer.json`: `model.vocab`, `model.merges`, `added_tokens`, il pre-tokenizer `Metaspace` o `ByteLevel`), per i due usi del motore locale:
  - `val size: Int get()` — Quanti id ha il vocabolario (il piu' alto piu' uno).
  - `fun id(token: String): Int?` — L'id di [token], o null.
  - `fun token(id: Int): String?` — Il pezzo con l'id [id], o null.
  - `fun encodeWord(word: String): IntArray` — Gli id di una parola (senza spazi), come il tokenizer di Hugging Face la scrive dopo uno spazio. Un carattere che il vocabolario non ha diventa `unk` se c'e', se no si salta: l'allineamento lo tratta come una parola senza tempi.
  - `fun decode(ids: IntArray, skipSpecial: Boolean = true): String` — Il testo degli id [ids]; i gettoni speciali ([skipSpecial]) si saltano.
  - `companion object`
    - `const val CacheSuffix: String` — Il suffisso del formato veloce, accanto al JSON.
    - `fun fromJson(text: String, sourceSha256: String = ""): LocalTokenizer` — Legge un `tokenizer.json` di Hugging Face (BPE).
    - `fun load(json: File, sha256: String, cacheSha256: String? = null): LocalTokenizer` — Il tokenizer di [json]: dal formato veloce accanto se c'e', se la sua impronta d'origine e' [sha256] e, quando [cacheSha256] c'e' (il gestore la scrive al commit), se **il file veloce stesso** ha quell'impronta: un formato veloce diverso, anche con l'intestazione giusta, non si usa mai (R4 della revisione).
    - `fun writeCache(json: File, sha256: String): File` — Scrive il formato veloce di [json] (con l'impronta d'origine [sha256]) accanto al JSON.
    - `fun readCache(cache: File, sha256: String): LocalTokenizer?` — Il tokenizer dal formato veloce [cache], o null se manca, e' di un'altra versione o di un altro JSON.

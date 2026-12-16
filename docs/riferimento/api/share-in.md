<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/share-in.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# API · engine-share-in

_Generato sull'engine 4.0.0-dev da `scripts/gen_api_catalog.py`. Non si modifica a mano._

## `engine-share-in/sharein/FluidIncoming.kt`

- `class FluidIncomingFile internal constructor(val uri: Uri, val mimeType: String?, val name: String?, val sizeBytes: Long?, val notGranted: Boolean, val refused: Boolean = notGranted)` — Un file arrivato, prima della copia: l'Uri dell'altra app, il tipo, il nome e il peso se l'app li dice.
- `enum class FluidShareInProblem` — Perche' qualcosa non e' arrivato o non si tiene.
- `sealed class FluidIncoming` — Cio' che e' arrivato, in una delle quattro forme in cui Android consegna (`SEND`, `SEND_MULTIPLE`, `PROCESS_TEXT`, `VIEW`): un testo, un link, dei file, o niente che si possa tenere. Lo legge [FluidShareIn.read].
  - `class Text(val text: String, val subject: String?, val selection: Boolean = false, val readOnly: Boolean = true) : FluidIncoming()` — Un testo; [selection] vero se viene dal menu del testo selezionato (`PROCESS_TEXT`), [readOnly] se non si puo' sostituire.
  - `class Link(val url: String, val title: String?) : FluidIncoming()` — Un link, col titolo che l'app di partenza gli da' (Chrome lo mette nell'oggetto).
  - `class Files(val files: List<FluidIncomingFile>, val text: String? = null, val viewed: Boolean = false) : FluidIncoming()` — Dei file, con il testo che li accompagna se c'e'. [viewed] vero per «apri con» (`VIEW`).
  - `class Unsupported(val problem: FluidShareInProblem, val detail: String = "", val names: List<String> = emptyList()) : FluidIncoming()` — Niente da tenere, e perche'. [detail] e' un'indicazione tecnica (lo schema dell'indirizzo rifiutato, l'azione sconosciuta).
- `object FluidShareIn` — Lettura e copia degli arrivi da altre app (4.0, F8.10). Il flusso di un'attivita' che riceve:
  - `val Actions: Set<String>` — Le azioni che l'engine sa leggere.
  - `const val UnknownCaller: Int` — F8.88 (E-57) · «Non si sa chi ha mandato l'intent»: `Process.INVALID_UID`.
  - `const val MaxTextChars: Int` — R38 · M-149 · Tetto di lunghezza di serie per i testi arrivati in `EXTRA_TEXT` e `EXTRA_PROCESS_TEXT` (256 KiB di caratteri): protegge l'app da testi giganti o malevoli passati da altre app.
  - `const val MaxSubjectChars: Int` — R38 · M-149 · Tetto di lunghezza di serie per `EXTRA_SUBJECT` (4 KiB di caratteri).
  - `const val MaxUrlChars: Int` — R38 · M-149 · Tetto di lunghezza di serie per un URL condiviso (`ACTION_VIEW` o link in `EXTRA_TEXT`).
  - `fun isUnsafeUri(context: Context, uri: Uri, policy: FluidShareInPolicy = FluidShareInPolicy()): Boolean` — R38 · M-149 · Vero se [uri] non va mai aperto per questa app: schema diverso da `content://` (es. `file://`), autorità mancante, o provider appartenente a questa stessa app non dichiarato in [FluidShareInPolicy.trustedAuthorities]. Comodo per chi legge [FluidIncoming.Files] e copia i file da sé invece di passare da [copy].
  - `suspend fun read(context: Context, intent: Intent?, policy: FluidShareInPolicy = FluidShareInPolicy(), callerUid: Int = fluidLaunchedFromUid(context)): FluidIncoming` — Legge [intent]. Chiede al `ContentResolver` dell'altra app il tipo, il nome e il peso di ogni file: va su `Dispatchers.IO`. Dalla [policy] prende solo le autorita' fidate dell'app stessa; i limiti li applica [copy].
- `fun fluidUnsafeUri(context: Context, policy: FluidShareInPolicy = FluidShareInPolicy()): (Uri) -> Boolean` — Gli Uri che non si leggono mai, per questa app: non `content://`, o serviti da lei e non dichiarati fidati.
- `fun fluidLaunchedFromUid(context: Context): Int` — F8.88 (E-57) · L'UID dell'app che ha lanciato l'attività che riceve: `Activity.getLaunchedFromUid()` da Android 14 (API 34), quando [context] è (o avvolge) quell'attività. [FluidShareIn.UnknownCaller] prima di Android 14, fuori da un'attività, o quando Android non lo dice (l'altra app non ha condiviso la sua identità con `ActivityOptions.setShareIdentityEnabled`).

## `engine-share-in/sharein/FluidShareInCopy.kt`

- `data class FluidShareInPolicy(val acceptedTypes: List<String> = listOf("*/*"), val maxFileBytes: Long = 100L * 1024 * 1024, val maxTotalBytes: Long = 250L * 1024 * 1024, val maxFiles: Int = 20, val acceptText: Boolean = true, val trustedAuthorities: Set<String> = emptySet(), val minFreeBytes: Long = FluidShareInFreeMarginBytes)` — Cosa l'app accetta da fuori: i tipi, i tetti di peso e di numero (4.0, F8.10). I tetti di serie sono quelli di una nota o di una mail (100 MB per file, 250 MB in tutto, 20 file); un'app che salva video sul NAS li alza.
  - `fun accepts(mimeType: String?): Boolean` — Vero se il tipo [mimeType] e' fra quelli accettati; un tipo ignoto passa solo con «* / *».
- `class FluidShareInProgress(val copiedBytes: Long, val totalBytes: Long?, val fileIndex: Int, val fileCount: Int)` — A che punto e' la copia: i byte copiati, il totale se noto, il file in corso.
  - `val fraction: Float? get()` — La frazione fatta, se il totale e' noto.
- `class FluidCopiedFile(val source: FluidIncomingFile, val file: File?, val problem: FluidShareInProblem?)` — Un file dopo la copia: la copia locale, o il motivo per cui non c'e'.
  - `val ok: Boolean get()`
- `object FluidShareInFiles` — Le copie degli arrivi stanno qui: di serie `cacheDir/fluid-share-in/<una cartella per arrivo>`.
  - `const val Folder: String`
  - `fun root(context: Context): File`
  - `fun newSession(context: Context): File`
  - `fun newSession(root: File): File` — F8.88 (E-55) · Una cartella d'arrivo nuova dentro [root], la cartella delle copie scelta dall'app.
  - `fun clean(context: Context, olderThanMillis: Long = 24L * 60 * 60 * 1000, now: Long = System.currentTimeMillis())` — Toglie gli arrivi più vecchi di [olderThanMillis], lasciando nella sessione le [copiesToReview]. Fuori dal thread principale.
  - `fun clean(root: File, olderThanMillis: Long, now: Long = System.currentTimeMillis())` — F8.88 (E-55) · Lo stesso in una cartella delle copie dell'app ([root]): toglie le cartelle d'arrivo più vecchie di [olderThanMillis]. L'engine non la chiama mai da solo: un'app che tiene i file arrivati e non salvati per 30 giorni la chiama coi suoi 30 giorni, quando vuole (all'avvio, in un lavoro periodico). Lascia nelle loro sessioni i pezzi da verificare e quelli verificati che devono ancora prendere il nome.
  - `fun completeCopies(folder: File): List<File>` — F8.100 (E-74) · Le copie **complete** della cartella d'arrivo [folder], nell'ordine della lista arrivata: quelle che l'indice dell'engine registra e che ci sono ancora, col peso di quando sono state verificate. Sono le stesse che lo stato riprende dopo una morte del processo. Una copia che l'app ha spostato o rinominato non c'è più. Non scrive niente; fuori dal thread principale.
  - `suspend fun release(folder: File, files: Collection<File>): Boolean` — F8.108 (E-79) · Le copie [files] della cartella d'arrivo [folder] **passano all'app**: l'engine le toglie dal suo indice e non tocca i file. Da qui non le riprende più come sue: un foglio ricreato dopo una morte del processo, che riceve di nuovo lo stesso arrivo, ne fa una copia sua (con «nome (2)» se il file dell'app è ancora nella cartella) oppure dice «non arrivato» se l'altra app non lo dà più.
  - `suspend fun release(folder: File, file: File): Boolean` — F8.108 (E-79) · [release] di una copia sola.
  - `fun dropNow(folder: File): Boolean` — F8.118 (E-87) · Pulizia immediata di una cartella d'arrivo [folder]. Togliere una sessione senza salvarla lascia in sede i pezzi da verificare e quelli verificati che devono ancora prendere il nome. Usare questa funzione anche per le cartelle private passate a `copiesIn`, dopo le verifiche di proprietà dell'app e a copia ferma.
  - `suspend fun copiesToReview(folder: File): List<FluidShareInReviewCopy>` — F8.118 (E-87) · I pezzi da verificare di una sessione [folder], su `Dispatchers.IO`. Possono essere l'unica copia rimasta. Si trovano anche nelle sessioni chiuse o scadute e non fanno parte di [completeCopies]. L'app legge i file per verificarli e usa i loro byte nel conto dello spazio. I file possono sparire dopo la lettura della lista se un'altra operazione li sostituisce o li scarta.
  - `suspend fun discardCopyToReview(folder: File, file: File): Boolean` — F8.118 (E-87) · Scarta il singolo [file] di [copiesToReview] dopo la scelta della persona, o dopo che l'app ha salvato e verificato altrove gli stessi byte. Vero se il pezzo è stato tolto o era già assente, falso se appartiene a un'altra cartella, è una copia attiva o già pubblicata, o la rimozione non è riuscita. Lascia intatti gli altri file. Su `Dispatchers.IO`, senza cancellazione durante lo scarto.
- `enum class FluidShareInRetryOutcome` — F8.88 (E-56) · Com'è andato «Riprova» per un file scartato con «non si legge».
- `class FluidShareInRetried(val copy: FluidCopiedFile, val outcome: FluidShareInRetryOutcome)` — F8.88 (E-56) · Un file ricopiato: la copia nuova (o il motivo, come in [FluidCopiedFile]) e com'è andata.
- `class FluidShareInRetry(val copies: List<FluidCopiedFile>, val retried: List<FluidShareInRetried>)` — F8.88 (E-56) · L'esito di «Riprova»: [copies] è la lista intera dopo il tentativo (nello stesso ordine, coi file arrivati al posto di quelli scartati), [retried] i soli file riprovati. Vuota se non c'era niente da riprovare.
  - `val recovered: List<FluidCopiedFile> get()` — I file arrivati adesso.
  - `val permissionGone: List<FluidIncomingFile> get()` — I file il cui permesso non c'è più: vanno condivisi di nuovo dall'altra app.
  - `val nothingToRetry: Boolean get()` — Vero se non c'era niente da riprovare (o se l'arrivo era occupato: una copia o un salvataggio in corso).
- `suspend fun FluidShareIn.copy(context: Context, files: List<FluidIncomingFile>, policy: FluidShareInPolicy, into: File = FluidShareInFiles.newSession(context), onProgress: (FluidShareInProgress) -> Unit = {}): List<FluidCopiedFile>` — Copia [files] in [into], uno alla volta, su `Dispatchers.IO` (mai sul thread principale).
- `suspend fun FluidShareIn.retry(context: Context, copies: List<FluidCopiedFile>, policy: FluidShareInPolicy, into: File, onProgress: (FluidShareInProgress) -> Unit = {}): FluidShareInRetry` — F8.88 (E-56) · Ricopia i file di [copies] scartati con «non si legge» ([FluidShareInProblem.Unreadable]), nella cartella dell'arrivo [into], finché il permesso dell'altra app vale ancora (di solito: finché l'attività che ha ricevuto è aperta). Gli altri motivi (tipo, peso dichiarato, numero, Uri insicuro, spazio) non cambiano riprovando e restano.
- `const val FluidShareInFreeMarginBytes: Long` — F8.88 (E-59) · Lo spazio che resta sempre libero sul telefono, di serie: sotto, la copia si ferma. A giudizio, 3 dicembre 2026. F8.97 (E-69): l'app lo cambia con [FluidShareInPolicy.minFreeBytes].
- `class FluidShareInReviewCopy internal constructor(val file: File, val bytes: Long, val expectedBytes: Long?, val position: Int?, val displayName: String? = null, val mimeType: String? = null)` — F8.118 (E-87) · Dati di un pezzo da verificare. [file] ha un nome interno nascosto: usarlo per leggere i byte, non come nome da mostrare o con cui salvare. [bytes] è lo spazio occupato dal contenuto. [expectedBytes] è il peso atteso, se noto, e [position] parte da zero nella condivisione originale, se l'indice conosce il pezzo.

## `engine-share-in/sharein/FluidShareInSheet.kt`

- `class FluidShareInDestination(val id: String, val title: String, val subtitle: String = "", val icon: ImageVector? = null)` — Dove l'app puo' mettere cio' che arriva: un quaderno, un album, una cartella del NAS.
- `class FluidShareInAction(val id: String, val title: String, val icon: ImageVector? = null, val subtitle: String = "", val onClick: suspend (FluidShareInContent) -> Unit)` — R38 · E-112 · Un'azione in più nel foglio degli arrivi (per esempio «Converti…»), mostrata sotto le destinazioni. Al tocco riceve [FluidShareInContent] (le stesse copie al sicuro, col nome finale di `editableName`, che riceve `onSave`) dentro la sessione dell'arrivo, con la fase [FluidShareInPhase.Saving] che blocca la chiusura finché l'azione non finisce.
- `class FluidShareInContent(val text: String?, val link: String?, val subject: String?, val files: List<File>, val selection: Boolean, val names: Map<File, String> = files.associateWith { it.name })` — Cio' che l'app salva: il testo o il link, e le copie locali dei file che sono arrivati bene.
  - `fun nameOf(file: File): String` — F8.97 (E-71) · Il nome finale di [file]: quello di [names], o il nome della copia.
- `enum class FluidShareInPhase` — A che punto e' l'arrivo.
- `class FluidShareInState internal constructor(val policy: FluidShareInPolicy)` — Lo stato di un arrivo (4.0, F8.10): legge l'intent e **copia subito** i file, su `Dispatchers.IO`, appena si compone ([rememberFluidShareInState]). Il foglio lo mostra; l'app lo legge per salvare.
  - `var incoming: FluidIncoming? by mutableStateOf(null)` — Cosa e' arrivato; null finche' non e' letto.
  - `var copies: List<FluidCopiedFile> by mutableStateOf(emptyList())` — I file dopo la copia (quelli arrivati e quelli scartati, col motivo).
  - `var progress: FluidShareInProgress? by mutableStateOf(null)` — L'avanzamento della copia; null fuori dalla copia.
  - `var phase: FluidShareInPhase by mutableStateOf(FluidShareInPhase.Reading)`
  - `val content: FluidShareInContent?` — Il contenuto da salvare, quando c'e' qualcosa da salvare.
  - `val rejected: List<FluidCopiedFile> get()` — I file scartati, col motivo.
  - `var folder: File? by mutableStateOf(null)` — F8.88 (E-55) · La cartella di questo arrivo, dove stanno le copie private: dentro `cacheDir/fluid-share-in` di serie, dentro il `copiesIn` dell'app se lo ha dato. Null finché non arrivano dei file.
  - `val retryable: List<FluidCopiedFile>` — F8.88 (E-56) · I file che «Riprova» può ancora ricopiare: quelli scartati con «non si legge» il cui permesso non è risultato scaduto.
  - `suspend fun receive(context: Context, intent: Intent?)` — Legge e copia. Chiamato una volta da [rememberFluidShareInState]. F8.88 (E-57): chi ha condiviso si cerca in [context], se è l'attività che riceve ([fluidLaunchedFromUid]).
  - `suspend fun retry(context: Context): FluidShareInRetry` — F8.88 (E-56) · «Riprova»: ricopia nella cartella dell'arrivo i file scartati con «non si legge» ([retryable]), finché il permesso dell'altra app vale (di solito: finché l'attività che ha ricevuto è aperta). Durante il tentativo la fase è [FluidShareInPhase.Copying], con l'avanzamento; dopo, i file arrivati sono in [copies] e in [content].
- `@Composable fun rememberFluidShareInState(intent: Intent?, policy: FluidShareInPolicy = FluidShareInPolicy(), copiesIn: File? = null, onSessionClosed: ((folder: File, saved: Boolean) -> Unit)? = null): FluidShareInState` — Lo stato dell'arrivo di [intent], che comincia subito a leggere e a copiare. La cartella delle copie si salva: dopo una rotazione l'arrivo si ricopia **nella stessa cartella** (gli stessi nomi), senza lasciare copie orfane (R2).
- `data class FluidShareInLabels(val cancel: String = "Annulla", val save: String = "Salva", val destination: String = "Dove", val reading: String = "Leggo cosa è arrivato…", val copying: String = "Copio %1\$d di %2\$d…", val saving: String = "Salvo…", val saved: String = "Salvato", val nothing: String = "Niente da salvare qui.", val textSelection: String = "Testo selezionato", val rejected: String = "Non arrivati: %s", val tooLarge: String = "troppo grande", val tooMany: String = "troppi file", val typeNotAccepted: String = "tipo non accettato", val unreadable: String = "non si legge", val unsafe: String = "non sicuro", val notAShare: String = "non è una condivisione", val empty: String = "vuoto", val failed: String = "Non si è salvato", val name: String = "Nome", val choose: String = "Scegli…", val retry: String = "Riprova", val permissionGone: String = "permesso scaduto, condividilo di nuovo", val noSpace: String = "spazio finito")` — Le parole del foglio. Di serie (F8.53) seguono la lingua del telefono: italiano se è italiano, altrimenti inglese ([of]). `FluidShareInLabels()` resta l'italiano, [english] l'inglese.
  - `companion object`
    - `fun of(language: FluidLanguage): FluidShareInLabels` — F8.53 · Le parole di una lingua: `FluidShareInLabels()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono.
    - `fun english(): FluidShareInLabels` — F8.53 · Le stesse parole in inglese.
- `object FluidShareInTags` — I tag dei test e delle riprese.
  - `const val Sheet`
  - `const val Scrim`
  - `const val Save`
  - `const val Cancel`
  - `const val Preview`
  - `const val Status`
  - `const val MoreRows` — Sfumature visibili finché resta altro da scorrere.
  - `const val MoreFiles`
  - `const val Name` — F8.88 · Il campo del nome di un file solo.
  - `const val Choose` — F8.88 · La riga «Scegli…».
  - `const val Retry` — F8.88 · Il tasto «Riprova».
  - `fun destination(id: String): String`
  - `fun action(id: String): String` — R38 · E-112 · Una riga d'azione sotto le destinazioni.
- `@Composable fun FluidShareInSheet(state: FluidShareInState, destinations: List<FluidShareInDestination>, onSave: suspend (FluidShareInDestination, FluidShareInContent) -> Unit, onClose: () -> Unit, title: String, initialDestination: String? = null, labels: FluidShareInLabels = FluidShareInLabels.of(fluidLanguage()), editableName: Boolean = false, onChooseDestination: (suspend () -> FluidShareInDestination?)? = null, showRetry: Boolean = false)` — **DEPRECATO: Firma mantenuta per la compatibilità binaria.** — Il foglio degli arrivi (4.0, F8.10, `arrivi-da-altre-app`): la Share Extension di iOS, sopra l'app di partenza. «Annulla», il titolo e «Salva» in cima; l'anteprima di cio' che arriva (il testo, il link, i file con il loro stato); l'avanzamento della copia; le destinazioni ([destinations], la scelta di partenza da una scorciatoia di condivisione).
- `@Composable fun FluidShareInSheet(state: FluidShareInState, destinations: List<FluidShareInDestination>, onSave: suspend (FluidShareInDestination, FluidShareInContent) -> Unit, onClose: () -> Unit, title: String, initialDestination: String? = null, labels: FluidShareInLabels = FluidShareInLabels.of(fluidLanguage()), editableName: Boolean = false, onChooseDestination: (suspend () -> FluidShareInDestination?)? = null, showRetry: Boolean = false, actions: List<FluidShareInAction> = emptyList())`
- `object FluidShareInWindow` — La finestra dell'attivita' che riceve (4.0, F8.10): trasparente sopra l'app di partenza, da bordo a bordo, con la sfocatura di sistema dietro (Android 12 e oltre, `FLAG_BLUR_BEHIND`) quando il dispositivo la permette. Da chiamare in `onCreate`, prima di `setContent`, in un'attivita' col tema `Theme.FluidShareIn`.
  - `const val BlurDp: Float` — Il raggio della sfocatura dietro, a occhio (24 novembre 2026): quanto basta perche' il testo dietro non si legga.
  - `fun install(activity: Activity)`
  - `fun blurAvailable(context: Context): Boolean` — Vero se Android dichiara attiva la sfocatura fra finestre (Android 12 e oltre).
- `object FluidShareInShortcuts` — Le scorciatoie di condivisione (4.0, F8.10): le ultime destinazioni scelte compaiono in alto nel foglio di Android, come i suggerimenti di iOS. L'ordine lo decide Android, non l'app. L'app dichiara in `res/xml/shortcuts.xml` un `<share-target>` con la sua attivita' e la stessa [category], e mette il meta-data `android.app.shortcuts` su un'attivita' di lancio.
  - `fun publish(context: Context, destination: FluidShareInDestination, activity: Class<out Activity>, category: String)` — Pubblica (o rinfresca) [destination] come destinazione di condivisione verso [activity].
  - `fun destinationOf(intent: Intent?): String?` — La destinazione chiesta dalla scorciatoia che ha aperto l'attivita', se e' una delle nostre.

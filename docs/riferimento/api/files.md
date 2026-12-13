<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/files.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# API · engine-files

_Generato sull'engine 4.0.0-dev da `scripts/gen_api_catalog.py`. Non si modifica a mano._

## `engine-files/files/FluidFileBrowser.kt`

- `class FluidFileBrowserStrings(val browse: String = "Sfoglia", val recents: String = "Recenti", val locations: String = "Posizioni", val addLocation: String = "Aggiungi una posizione…", val addLocationDetail: String = "Una cartella del telefono o di un'app, come Drive", val removeLocation: String = "Togli dalle posizioni", val locationsFootnote: String = "Le cartelle che aggiungi restano qui. Tieni pr…, val phone: String = "Sul telefono", val downloads: String = "Download", val media: String = "Foto e video", val folder: String = "Cartella", val more: String = "Altro", val select: String = "Seleziona", val icons: String = "Icone", val list: String = "Elenco", val name: String = "Nome", val kind: String = "Tipo", val date: String = "Data", val size: String = "Dimensione", val ascendingName: String = "Dalla A alla Z", val descendingName: String = "Dalla Z alla A", val newestFirst: String = "Prima i più recenti", val oldestFirst: String = "Prima i meno recenti", val largestFirst: String = "Prima i più grandi", val smallestFirst: String = "Prima i più piccoli", val searchIn: (String) -> String = { "Cerca" }, val items: (Int) -> String = { if (it == 1) "1 elemento" else "$it elementi"…, val loading: String = "Caricamento", val unread: (Int) -> String = { if (it == 1) "1 elemento non letto" else "$it…, val failedTitle: String = "Non riesco a leggere la cartella", val failedDetail: String = "La posizione non risponde o il permesso non c'…, val retry: String = "Riprova", val emptyTitle: String = "Cartella vuota", val emptyDetail: String = "Qui non c'è ancora niente.", val noResults: (String) -> String = { "Nessun risultato per «$it»" }, val noResultsDetail: String = "Prova con un'altra parola.", val noRecentsTitle: String = "Ancora niente", val noRecentsDetail: String = "I file che apri compaiono qui, dal più recente.", val open: String = "Apri", val share: String = "Condividi", val noOtherAppToShare: String = "Nessun'altra app riceve questi file", val scrubber: String = "Scorri la cartella", val infoFile: String = "File", val infoFolder: String = "Cartella", val infoKind: String = "Tipo", val infoSize: String = "Dimensione", val infoModified: String = "Modificato", val infoWhere: String = "Posizione", val infoDetails: String = "Dettagli", val kindName: (FluidFileKind) -> String = { kind -> when (kind) { FluidFileKind.Image ->…, val pickThisFolder: String = "Scegli questa cartella")` — Le parole dello sfoglia-file (F8.18). Di serie (F8.53) seguono la lingua del telefono: italiano se è italiano, altrimenti inglese ([of]). `FluidFileBrowserStrings()` resta l'italiano, [english] l'inglese; un'app in un'altra lingua passa le sue. I numeri sono già formattati da chi chiama.
  - `operator fun component1(): String`
  - `operator fun component2(): String`
  - `operator fun component3(): String`
  - `operator fun component4(): String`
  - `operator fun component5(): String`
  - `operator fun component6(): String`
  - `operator fun component7(): String`
  - `operator fun component8(): String`
  - `operator fun component9(): String`
  - `operator fun component10(): String`
  - `operator fun component11(): String`
  - `operator fun component12(): String`
  - `operator fun component13(): String`
  - `operator fun component14(): String`
  - `operator fun component15(): String`
  - `operator fun component16(): String`
  - `operator fun component17(): String`
  - `operator fun component18(): String`
  - `operator fun component19(): String`
  - `operator fun component20(): String`
  - `operator fun component21(): String`
  - `operator fun component22(): String`
  - `operator fun component23(): String`
  - `operator fun component24(): String`
  - `operator fun component25(): String`
  - `operator fun component26(): (String) -> String`
  - `operator fun component27(): (Int) -> String`
  - `operator fun component28(): String`
  - `operator fun component29(): (Int) -> String`
  - `operator fun component30(): String`
  - `operator fun component31(): String`
  - `operator fun component32(): String`
  - `operator fun component33(): String`
  - `operator fun component34(): String`
  - `operator fun component35(): (String) -> String`
  - `operator fun component36(): String`
  - `operator fun component37(): String`
  - `operator fun component38(): String`
  - `operator fun component39(): String`
  - `operator fun component40(): String`
  - `operator fun component41(): String`
  - `operator fun component42(): String`
  - `operator fun component43(): String`
  - `operator fun component44(): String`
  - `operator fun component45(): String`
  - `operator fun component46(): String`
  - `operator fun component47(): String`
  - `operator fun component48(): String`
  - `operator fun component49(): String`
  - `operator fun component50(): (FluidFileKind) -> String`
  - `operator fun component51(): String`
  - `fun copy(browse: String = this.browse, recents: String = this.recents, locations: String = this.locations, addLocation: String = this.addLocation, addLocationDetail: String = this.addLocationDetail, removeLocation: String = this.removeLocation, locationsFootnote: String = this.locationsFootnote, phone: String = this.phone, downloads: String = this.downloads, media: String = this.media, folder: String = this.folder, more: String = this.more, select: String = this.select, icons: String = this.icons, list: String = this.list, name: String = this.name, kind: String = this.kind, date: String = this.date, size: String = this.size, ascendingName: String = this.ascendingName, descendingName: String = this.descendingName, newestFirst: String = this.newestFirst, oldestFirst: String = this.oldestFirst, largestFirst: String = this.largestFirst, smallestFirst: String = this.smallestFirst, searchIn: (String) -> String = this.searchIn, items: (Int) -> String = this.items, loading: String = this.loading, unread: (Int) -> String = this.unread, failedTitle: String = this.failedTitle, failedDetail: String = this.failedDetail, retry: String = this.retry, emptyTitle: String = this.emptyTitle, emptyDetail: String = this.emptyDetail, noResults: (String) -> String = this.noResults, noResultsDetail: String = this.noResultsDetail, noRecentsTitle: String = this.noRecentsTitle, noRecentsDetail: String = this.noRecentsDetail, open: String = this.open, share: String = this.share, noOtherAppToShare: String = this.noOtherAppToShare, scrubber: String = this.scrubber, infoFile: String = this.infoFile, infoFolder: String = this.infoFolder, infoKind: String = this.infoKind, infoSize: String = this.infoSize, infoModified: String = this.infoModified, infoWhere: String = this.infoWhere, infoDetails: String = this.infoDetails, kindName: (FluidFileKind) -> String = this.kindName, pickThisFolder: String = this.pickThisFolder): FluidFileBrowserStrings`
  - `fun copy(browse: String = this.browse, recents: String = this.recents, locations: String = this.locations, addLocation: String = this.addLocation, addLocationDetail: String = this.addLocationDetail, removeLocation: String = this.removeLocation, locationsFootnote: String = this.locationsFootnote, phone: String = this.phone, downloads: String = this.downloads, media: String = this.media, folder: String = this.folder, more: String = this.more, select: String = this.select, icons: String = this.icons, list: String = this.list, name: String = this.name, kind: String = this.kind, date: String = this.date, size: String = this.size, ascendingName: String = this.ascendingName, descendingName: String = this.descendingName, newestFirst: String = this.newestFirst, oldestFirst: String = this.oldestFirst, largestFirst: String = this.largestFirst, smallestFirst: String = this.smallestFirst, searchIn: (String) -> String = this.searchIn, items: (Int) -> String = this.items, loading: String = this.loading, unread: (Int) -> String = this.unread, failedTitle: String = this.failedTitle, failedDetail: String = this.failedDetail, retry: String = this.retry, emptyTitle: String = this.emptyTitle, emptyDetail: String = this.emptyDetail, noResults: (String) -> String = this.noResults, noResultsDetail: String = this.noResultsDetail, noRecentsTitle: String = this.noRecentsTitle, noRecentsDetail: String = this.noRecentsDetail, open: String = this.open, share: String = this.share, noOtherAppToShare: String = this.noOtherAppToShare, scrubber: String = this.scrubber, infoFile: String = this.infoFile, infoFolder: String = this.infoFolder, infoKind: String = this.infoKind, infoSize: String = this.infoSize, infoModified: String = this.infoModified, infoWhere: String = this.infoWhere, infoDetails: String = this.infoDetails, kindName: (FluidFileKind) -> String = this.kindName): FluidFileBrowserStrings` — **DEPRECATO: Firma mantenuta per la compatibilita' binaria.** — R38 · E-118 · `copy` della R37 a 50 campi mantenuta per compatibilità binaria.
  - `companion object`
    - `fun of(language: FluidLanguage): FluidFileBrowserStrings` — F8.53 · Le parole di una lingua: `FluidFileBrowserStrings()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono.
    - `fun english(): FluidFileBrowserStrings` — F8.53 · Le stesse parole in inglese, come File di iOS in inglese.
- `class FluidFileBrowserState internal constructor(private val scope: CoroutineScope, layout: FluidFileLayout = FluidFileLayout.Grid, sort: FluidFileSort = FluidFileSort(), private val restoredQueries: MutableMap<String, String> = HashMap())` — Lo stato dello sfoglia-file: come si mostrano le cartelle ([layout]) e in che ordine ([sort]), uguali per tutte come in File, e le cartelle aperte, tenute (al più [MaxFolders]) perché tornando indietro siano ancora lì, allo stesso punto. [layout], [sort] e la ricerca di ogni cartella aperta sopravvivono alla ricreazione; le cartelle si rileggono.
  - `var layout: FluidFileLayout by mutableStateOf(layout)`
  - `var sort: FluidFileSort by mutableStateOf(sort)`
  - `fun sortBy(sort: FluidFileSort)` — Cambia l'ordine di tutte le cartelle aperte (i Recenti hanno il loro, dall'ultimo aperto, come in File).
  - `fun folder(source: FluidFileSource, folder: String?, name: String): FluidFileFolderState` — La cartella [folder] (null: la radice) di [source], aperta o ritrovata.
  - `fun openedFolder(sourceId: String, folder: String?): FluidFileFolderState?`
  - `companion object`
    - `const val MaxFolders: Int` — Le cartelle tenute aperte: 12, a occhio (25 novembre 2026).
- `@Composable fun rememberFluidFileBrowserState(layout: FluidFileLayout = FluidFileLayout.Grid, sort: FluidFileSort = FluidFileSort()): FluidFileBrowserState` — Uno stato dello sfoglia-file che sopravvive alla ricreazione (vista e ordine).
- `object FluidFileBrowserTags` — I tag delle prove (e delle riprese).
  - `const val Browse` — La scheda «Sfoglia»: le posizioni.
  - `const val Recents` — La scheda «Recenti»: i file aperti, dal più recente.
  - `const val Tabs` — Il segmentato «Recenti | Sfoglia» in cima alla prima pagina (F8.18b).
  - `const val AddLocation`
  - `const val Folder`
  - `fun location(id: String)`
  - `fun item(id: String)`
  - `const val Unread` — F8.43 (E-24): la riga dell'elenco incompleto ([FluidFileUnreadNote]).
  - `fun typeIcon(id: String)` — F8.56 (E-38): l'icona del tipo che sta al posto della miniatura che non c'è, in una tessera o in una riga.
  - `fun itemMenu(id: String)` — F8.62 (E-48): il posto del tasto del menu a fine riga ([FluidFileRow] con `menuButton`).
  - `const val PickFolder` — R38 · E-118: il tasto «Scegli questa cartella» nella modalità `pickFolder = true`.
- `@Composable fun FluidFileBrowser(modifier: Modifier = Modifier, state: FluidFileBrowserState = rememberFluidFileBrowserState(), sources: List<FluidFileSource> = emptyList(), locations: FluidFileLocations? = rememberFluidFileLocations(), recents: FluidFileRecents? = rememberFluidFileRecents(), onBack: (() -> Unit)? = null, onPick: ((List<FluidFileItem>) -> Unit)? = null, selectionActions: (FluidToolbarScope.(List<FluidFileItem>) -> Unit)? = null, openWith: ((FluidViewerFile) -> Unit)? = null, share: ((List<FluidFileItem>) -> Unit)? = null, media: ((FluidViewerFile, FluidViewerType) -> FluidViewerContent?)? = null, strings: FluidFileBrowserStrings = FluidFileBrowserStrings.of(fluidLanguage()), addLocationHint: Uri? = FluidFileLocations.PhoneHint)` — **DEPRECATO: Firma mantenuta per la compatibilita' binaria.** — **Lo sfoglia-file** (F8.18, `sfoglia-file`): la pagina di vetro per sfogliare, cercare e scegliere i file, come File di iOS 26 (`UIDocumentBrowserViewController`; per scegliere, `fileImporter` di SwiftUI). Una pagina intera con le sue rotte, da mettere dove l'app vuole (una scheda, una rotta, un foglio): tutto si muove con le pagine di `FluidNavHost`.
- `@Composable fun FluidFileBrowser(modifier: Modifier = Modifier, state: FluidFileBrowserState = rememberFluidFileBrowserState(), sources: List<FluidFileSource> = emptyList(), locations: FluidFileLocations? = rememberFluidFileLocations(), recents: FluidFileRecents? = rememberFluidFileRecents(), onBack: (() -> Unit)? = null, onPick: ((List<FluidFileItem>) -> Unit)? = null, selectionActions: (FluidToolbarScope.(List<FluidFileItem>) -> Unit)? = null, openWith: ((FluidViewerFile) -> Unit)? = null, share: ((List<FluidFileItem>) -> Unit)? = null, media: ((FluidViewerFile, FluidViewerType) -> FluidViewerContent?)? = null, strings: FluidFileBrowserStrings = FluidFileBrowserStrings.of(fluidLanguage()), addLocationHint: Uri? = FluidFileLocations.PhoneHint, pickFolder: Boolean = false)`
- `object FluidFileBrowserDefaults` — I numeri dello sfoglia-file (F8.43, E-23), per un'app che compone le sue pagine con [FluidFileTile] e [FluidFileRow] e vuole la stessa griglia.
  - `val GridCellWidth: Dp` — La tessera della griglia: almeno 112 dp, come le icone di File sull'iPhone (tre colonne a 390 pt di larghezza, viste nelle schermate di iOS 26; a occhio, 25 novembre 2026). Sul tablet le colonne crescono fino a otto.
  - `val GridSpacing: Dp` — Lo spazio fra le tessere, di lato e fra le file.
  - `val RowThumbnail: Dp` — La miniatura di una riga dell'elenco: 44 dp, il bersaglio di Apple. A occhio, 25 novembre 2026.
  - `const val MinColumns: Int` — Le colonne della griglia: almeno tre.
  - `const val MaxColumns: Int` — Le colonne della griglia: al più otto.
  - `fun gridColumns(contentWidth: Dp): Int` — Quante colonne di tessere stanno in [contentWidth], la larghezza della colonna della pagina **senza** i margini (in una `FluidScreen` di serie, la larghezza meno 32 dp).
- `@Composable fun FluidFileFolderGlyph(modifier: Modifier = Modifier)` — **La cartella disegnata** dello sfoglia-file (F8.43, E-23: prima privata): la cartella piena come quelle di File di iOS, il dorso con la linguetta e il davanti, nel colore dell'accento, il dorso più chiaro. Disegnata perché il set di icone dell'engine ha solo la cartella al tratto. Le proporzioni sono a occhio dalle schermate di iOS 26 (25 novembre 2026): larga 1, alta 0,78, linguetta al 40 %.
- `@Composable fun FluidFileTile(item: FluidFileItem, modifier: Modifier = Modifier, selecting: Boolean = false, selected: Boolean = false, thumbnail: FluidViewerThumbnail? = null, thumbnailSizePx: Int = 0, strings: FluidFileBrowserStrings = FluidFileBrowserStrings.of(fluidLanguage()), onLongClick: (() -> Unit)? = null, selectable: Boolean = !item.isFolder, menuButton: (@Composable () -> Unit)? = null, onClick: () -> Unit)` — **La tessera di un file o di una cartella** nella griglia «Icone» dello sfoglia-file (F8.43, E-23: prima privata): la miniatura vera del file (o [FluidFileFolderGlyph]), il nome su due righe col taglio in mezzo, la data e la dimensione (per una cartella quanti elementi ha). Dove la miniatura non c'è (ancora, o mai: un file senza indirizzo, una lettura che non va) c'è l'icona del tipo (F8.56, E-38;
- `@Composable fun FluidFileRow(item: FluidFileItem, modifier: Modifier = Modifier, selecting: Boolean = false, selected: Boolean = false, thumbnail: FluidViewerThumbnail? = null, thumbnailSizePx: Int = 0, strings: FluidFileBrowserStrings = FluidFileBrowserStrings.of(fluidLanguage()), contextActions: (() -> List<FluidContextAction>)? = null, onLongClick: (() -> Unit)? = null, selectable: Boolean = !item.isFolder, customActions: List<CustomAccessibilityAction> = emptyList(), subtitle: String? = null, disclosure: Boolean = item.isFolder, menuButton: (@Composable () -> Unit)? = null, onClick: () -> Unit)` — **La riga di un file o di una cartella** nella vista «Elenco» dello sfoglia-file (F8.43, E-23: prima privata): una `FluidListRow` con la miniatura da 44 dp (o [FluidFileFolderGlyph]), il nome su due righe, «data · dimensione» sotto (o il sottotitolo dell'app, F8.62), la freccia per una cartella; dove la miniatura non c'è, l'icona del tipo (F8.56); a fine riga, se c'è, il posto del tasto del menu (F8.62).
- `@Composable fun FluidFileLoadMoreRow(folder: FluidFileFolderState, strings: FluidFileBrowserStrings = FluidFileBrowserStrings.of(fluidLanguage()), modifier: Modifier = Modifier)` — **La riga «Caricamento» in fondo a una cartella a pagine** (F8.43, E-21): finché è in composizione (la lista pigra la prepara poco prima che arrivi in vista) chiede la pagina dopo **a ogni pagina che arriva** ([FluidFileFolderState.pagesRead]), anche a una fatta solo di elementi già visti; dopo un errore diventa «Riprova».
- `@Composable fun FluidFileUnreadNote(unread: FluidFileUnread, strings: FluidFileBrowserStrings = FluidFileBrowserStrings.of(fluidLanguage()), modifier: Modifier = Modifier)` — **La riga discreta di un elenco incompleto** (F8.43, E-24): «3 elementi non letti · Accesso negato», piccola e centrata, nell'inchiostro secondario, in fondo alla cartella. Lo sfoglia-file la mette da sé quando la sorgente lo dice ([FluidFilePage.unread]); un'app che compone le sue pagine la mette dove vuole.
- `fun fluidFileItemInfo(item: FluidFileItem, where: String?, strings: FluidFileBrowserStrings = FluidFileBrowserStrings.of(FluidLanguage.curren…, locale: Locale = FluidLanguage.current.formatLocale(Locale.getDe…, document: FluidViewerDocument? = null): FluidViewerInfo` — **Le informazioni di un file o di una cartella** per il pannello «Informazioni» (F8.43, E-26): quelle che lo sfoglia-file dà al visore, ora pubbliche, per aprire lo stesso pannello **fuori dal visore** (da Sfoglia, dai Recenti) col foglio `FluidFileInfoSheet` di engine-ui. Tipo, dimensione (per una cartella quanti elementi ha), data di modifica e posizione;

## `engine-files/files/FluidFileFolderState.kt`

- `value class FluidFileLayout private constructor(private val id: Int)` — Come si mostra una cartella: **Icone** (la griglia con le miniature vere) o **Elenco**, i due modi di File di iOS 26 («Colonne» è dell'iPad e non c'è). Non è un `enum` (regola 3.11).
  - `companion object`
    - `val Grid: FluidFileLayout`
    - `val List: FluidFileLayout`
- `class FluidFileFolderState internal constructor(val source: FluidFileSource, val folder: String?, val name: String, private val scope: CoroutineScope, initialSort: FluidFileSort, private val locale: Locale = Locale.getDefault(), initialQuery: String = "")` — **Una cartella aperta**: gli elementi arrivati finora dalla sua [source], pagina dopo pagina, l'ordine, la ricerca, l'errore con «Riprova». Lo tiene [FluidFileBrowserState], così tornando indietro la cartella è ancora lì, allo stesso punto ([listState]).
  - `var sort: FluidFileSort by mutableStateOf(initialSort)`
  - `var query: String by mutableStateOf(initialQuery)`
  - `var loading: Boolean by mutableStateOf(false)`
  - `var failure: Throwable? by mutableStateOf(null)`
  - `var complete: Boolean by mutableStateOf(false)`
  - `var unread: FluidFileUnread? by mutableStateOf(null)` — Gli elementi che la sorgente non è riuscita a leggere in questa lettura della cartella, sommati pagina per pagina ([FluidFilePage.unread]); null se non ne manca nessuno. Si azzera rileggendo da capo ([refresh]) e quando è la sorgente a ripartire da capo ([FluidFilePage.restarted], F8.56).
  - `var pagesRead: Int by mutableIntStateOf(0)` — Quante pagine sono arrivate dalla sorgente da quando la cartella è aperta, **comprese** quelle senza elementi nuovi (F8.43, E-21). Non torna mai indietro, nemmeno rileggendo da capo: un effetto che chiede la pagina dopo si lega a questo numero, e riparte a ogni pagina che arriva.
  - `val listState: LazyListState` — Il punto della lista, che resta quando si torna alla cartella.
  - `val items: List<FluidFileItem> get()` — Gli elementi che si vedono: nell'ordine scelto e, se c'è una ricerca, solo quelli che rispondono. La lista è immutabile: quando qualcosa cambia ne arriva un'altra, e quella di prima resta com'era.
  - `val files: List<FluidFileItem> get()` — Solo i file di [items], nello stesso ordine: le pagine del visore. Immutabile come [items].
  - `val loadedCount: Int get()` — Quanti elementi sono arrivati dalla sorgente (prima della ricerca).
  - `fun start()` — Apre la cartella: la prima pagina, se non c'è ancora niente.
  - `fun loadMore()` — La pagina dopo, se c'è e se non se ne sta già leggendo una. Dopo un errore serve [retry].
  - `fun retry()` — Riprova dopo un errore, dal punto in cui ci si era fermati.
  - `fun refresh()` — Rilegge la cartella dall'inizio (la sorgente ha avvisato che è cambiata, o è cambiato l'ordine).
  - `fun sortBy(sort: FluidFileSort)` — Cambia l'ordine. Lo stesso ordine non fa niente. Si rilegge da capo se l'ordine della sorgente cambia: verso una chiave che sa dare, o lasciandone una che sapeva dare (le pagine dopo arriverebbero in un altro ordine).
  - `fun search(query: String)` — Cerca [query] nella cartella. Una sorgente che cerca da sé si rilegge con le parole; per le altre si legge il resto della cartella (per trovare anche ciò che non è ancora arrivato) e si filtra in memoria.
  - `fun updateItem(item: FluidFileItem): Boolean` — F8.90 (E-62 di Pampa Archive) · **Cambia una voce già arrivata** con [item], che ha lo stesso [FluidFileItem.id]: per esempio un indirizzo scaduto e riemesso. La cartella non si rilegge, niente si chiede alla sorgente.
  - `fun updateItems(items: Collection<FluidFileItem>): Int` — F8.90 (E-62) · Come [updateItem] per tante voci insieme, in un cambio solo: la pagina si ridisegna una volta. Le voci non arrivate si saltano; di due con lo stesso id vale l'ultima.
  - `fun loadedItem(id: String): FluidFileItem?` — F8.90 (E-62) · La voce con questo id fra quelle arrivate, com'è adesso (anche se la ricerca non la mostra); null se non è arrivata. Per cambiarne una parte e ridarla a [updateItem].
  - `fun nearEnd(index: Int)` — La lista è a [index] di [items]: se manca poco alla fine, chiede la pagina dopo.
  - `companion object`
    - `const val MaxRestarts: Int` — Quante pagine ripartite da capo ([FluidFilePage.restarted]) si accettano di fila, senza una pagina in avanti, prima di fermarsi con «Riprova»: 8, a occhio (1 dicembre 2026).

## `engine-files/files/FluidFileLocations.kt`

- `class FluidFileLocations internal constructor(context: Context)` — F8.18 · **Le posizioni concesse**: le cartelle che l'utente ha scelto col selettore di sistema dello Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`), che restano fra un avvio e l'altro col permesso persistente.
  - `var sources: List<FluidFileSource> by mutableStateOf(emptyList())` — Le cartelle concesse, come sorgenti, in ordine di nome. Si aggiorna con [reload].
  - `var loading: Boolean by mutableStateOf(true)` — Vero finché la prima lettura non è finita.
  - `suspend fun reload()` — Rilegge i permessi persistenti e i nomi delle cartelle (fuori dal thread principale).
  - `suspend fun add(treeUri: Uri): FluidFileSource?` — Prende il permesso persistente di lettura sull'albero [treeUri] (il risultato del selettore) e lo aggiunge. Restituisce la sorgente, o null se il permesso non si può prendere (il selettore non l'ha concesso).
  - `suspend fun remove(source: FluidFileSource)` — Toglie la cartella dalle posizioni. Se il permesso l'ha preso lo sfoglia-file ([add]) e nessuno ci scrive, lo restituisce; altrimenti (la usa un'altra funzione dell'app) la nasconde soltanto. I file restano dove sono.
  - `fun owns(source: FluidFileSource): Boolean` — Vero se [source] è una cartella concessa (si può togliere).
  - `companion object`
    - `val PhoneHint: Uri` — Dove apre il selettore: la memoria interna del telefono (il documento `primary:`). È un suggerimento: l'utente può scegliere un'altra posizione o un'altra app dal menu del selettore.
    - `fun of(context: Context): FluidFileLocations` — Per le prove e per chi le crea fuori da Compose.
- `@Composable fun rememberFluidFileLocations(): FluidFileLocations` — Le posizioni concesse, lette alla prima composizione.
- `@Composable fun rememberFluidAddLocation(locations: FluidFileLocations, hint: Uri? = FluidFileLocations.PhoneHint, onAdded: (FluidFileSource) -> Unit = {}): () -> Unit` — «Aggiungi una posizione…»: la funzione apre il selettore di sistema delle cartelle (sul telefono, di serie [FluidFileLocations.PhoneHint]); la cartella scelta entra fra le posizioni col permesso persistente e arriva a [onAdded]. Se l'utente chiude il selettore non succede niente.

## `engine-files/files/FluidFileRecents.kt`

- `class FluidFileRecents @VisibleForTesting internal constructor(private val file: File, val maxEntries: Int = DefaultMaxEntries, private val clock: () -> Long = System::currentTimeMillis)` — F8.18 · **Recenti**: i file aperti di recente dallo sfoglia-file, il più recente in cima, come la scheda «Recenti» di File. Al più [maxEntries] (di serie 60); un file riaperto torna in cima, una sola volta.
  - `data class Entry(val sourceId: String, val item: FluidFileItem, val openedAtMillis: Long)` — Un file aperto: la sorgente da cui viene, l'elemento e quando è stato aperto.
  - `val entries: List<Entry> get()` — I recenti, dal più recente. Stato di Compose: chi lo legge si ricompone quando cambia.
  - `fun record(sourceId: String, item: FluidFileItem)` — Mette [item] di [sourceId] in cima ai recenti. Una cartella o un file senza indirizzo non entrano.
  - `fun forget(uri: Uri)` — Toglie il file a [uri] dai recenti (cancellato, o non più leggibile).
  - `fun clear()` — Svuota i recenti.
  - `suspend fun prune(context: Context, exists: suspend (Uri) -> Boolean? = { uri -> withContext(Dispatchers.IO) { resumeTa…): Int` — Toglie i recenti i cui file non ci sono più: [exists] risponde vero, falso o null (non si sa: il recente resta). Di serie si chiede all'indirizzo. Restituisce quanti sono usciti.
  - `val source: FluidFileSource` — La sorgente della pagina «Recenti»: i file in ordine d'apertura («Data») o nell'ordine scelto.
  - `fun sourceOf(item: FluidFileItem): String?` — Da quale sorgente viene il recente [item] (per aprirlo con le stesse regole).
  - `companion object`
    - `const val DefaultMaxEntries: Int` — I recenti tenuti: 60, a occhio (25 novembre 2026).
    - `const val SourceId: String` — L'id della sorgente virtuale dei recenti.
    - `fun get(context: Context): FluidFileRecents` — I recenti del processo, nel `noBackupFilesDir` dell'app.
- `@Composable fun rememberFluidFileRecents(): FluidFileRecents` — I recenti del processo ([FluidFileRecents.get]).

## `engine-files/files/FluidFileSource.kt`

- `data class FluidFileItem(val id: String, val name: String, val isFolder: Boolean = false, val mimeType: String? = null, val sizeBytes: Long? = null, val modifiedAtMillis: Long? = null, val uri: Uri? = null, val childCount: Int? = null, val revision: String? = null)` — Un file o una cartella di una [FluidFileSource]. [id] è stabile dentro la sorgente (l'id del documento, il percorso relativo): con l'id della sorgente identifica l'elemento nei recenti, nelle chiavi delle liste e nel viaggio d'oro. [uri] è l'indirizzo da cui il visore legge il file (null per una cartella di una sorgente virtuale); una cartella dice, se lo sa, quanti elementi contiene ([childCount]).
  - `val kind: FluidFileKind get()` — La famiglia del file, per l'icona e per TalkBack.
  - `fun viewerFile(): FluidViewerFile?` — Il file per i visori dell'engine; null per una cartella o un file senza indirizzo.
- `value class FluidFileSortKey private constructor(private val id: Int)` — Per che cosa si ordina una cartella. Non è un `enum` di proposito (regola 3.11): un ordine nuovo sarà una costante in più. Le quattro sono quelle del menu di File di iOS 26 («Nome», «Tipo», «Data», «Dimensione»; «Tag» non c'è).
  - `companion object`
    - `val Name: FluidFileSortKey`
    - `val Date: FluidFileSortKey`
    - `val Size: FluidFileSortKey`
    - `val Kind: FluidFileSortKey`
    - `val all: List<FluidFileSortKey>` — Nell'ordine del menu di File: nome, tipo, data, dimensione.
- `data class FluidFileSort(val key: FluidFileSortKey = FluidFileSortKey.Name, val descending: Boolean = false)` — L'ordine di una cartella: la chiave e il verso. Come File, la data e la dimensione partono **dalla più recente e dalla più grande** ([of]); un secondo tocco sulla voce scelta inverte il verso. Le cartelle stanno sempre prima dei file;
  - `fun reversed(): FluidFileSort` — Lo stesso ordine col verso opposto.
  - `fun comparator(locale: Locale = Locale.getDefault()): Comparator<FluidFileItem>` — Il confronto: le cartelle prima, poi la chiave nel verso scelto, poi il nome.
  - `companion object`
    - `fun of(key: FluidFileSortKey): FluidFileSort` — L'ordine di serie di una chiave, come File: dalla A alla Z, dal più recente, dal più grande.
- `data class FluidFileQuery(val folder: String?, val sort: FluidFileSort = FluidFileSort(), val cursor: String? = null, val limit: Int = DefaultLimit, val search: String? = null)` — Una richiesta a una sorgente: la [folder] (null è la radice), l'ordine, il segno dove riprendere ([cursor], quello dato dalla pagina prima; null all'inizio), quanti elementi al più ([limit]) e, per una sorgente che cerca da sé ([FluidFileSource.searches]), le parole da cercare ([search]) in tutta la cartella e sotto.
  - `companion object`
    - `const val DefaultLimit: Int` — Gli elementi per pagina: 200, a occhio (25 novembre 2026). Una cartella di migliaia di file arriva a pezzi.
- `data class FluidFileUnread(val count: Int, val reason: String? = null)` — Gli elementi che una sorgente ha visto in una cartella ma **non è riuscita a leggere** (F8.43, richiesta E-24 di Pampa Archive): un errore del disco, un accesso negato, un file che sparisce mentre si legge. L'elenco è **incompleto** e la pagina lo dice con una riga discreta in fondo ([FluidFileUnreadNote]), senza fermare niente.
  - `operator fun plus(other: FluidFileUnread?): FluidFileUnread` — Questi più [other]: i conti si sommano, il motivo resta il primo che c'è.
- `data class FluidFilePage(val items: List<FluidFileItem>, val next: String? = null, val unread: FluidFileUnread? = null, val restarted: Boolean = false)` — Una pagina di una cartella: gli elementi, il segno per la prossima ([next]; null se è l'ultima) e, se la sorgente non è riuscita a leggere qualcosa, quanti elementi mancano e perché ([unread], F8.43, E-24). Il browser somma gli [unread] di tutte le pagine della cartella ([FluidFileFolderState.unread]).
- `interface FluidFileSource` — **Il contratto di una sorgente di file** (la scheda dell'idea: «paginata, lenta, che può fallire»). Le due di serie sono la cartella dell'app ([FluidFileSources.appFolder]) e una cartella concessa dall'utente con lo Storage Access Framework ([FluidFileSources.documentTree], anche di un'app che ha un `DocumentsProvider`: Drive, MyCloud Gallery).
  - `val id: String` — L'id stabile della sorgente: entra nei recenti, nelle rotte e nelle chiavi. Senza «/».
  - `val title: String` — Il nome nella lista delle posizioni e il titolo della radice: «Su questo telefono», «Drive».
  - `val subtitle: String? get()` — La seconda riga nella lista delle posizioni: l'app che la dà, lo spazio.
  - `val icon: ImageVector? get()` — L'icona nella lista delle posizioni; null: la cartella.
  - `val sorts: Boolean get()`
  - `val sortKeys: Set<FluidFileSortKey> get()` — Le chiavi d'ordine che la sorgente rende già ordinate (F8.43, E-25), nei due versi. Per una chiave che c'è il browser si fida dell'ordine delle pagine e, cambiando ordine, rilegge da capo; per una che non c'è ordina in memoria ciò che è arrivato.
  - `val searches: Boolean get()`
  - `suspend fun list(query: FluidFileQuery): FluidFilePage`
  - `fun changes(folder: String?): Flow<Unit>`
  - `val thumbnails: FluidThumbnailSource? get()` — F8.89 (E-60) · Le miniature già fatte dei file di questa sorgente, chieste dalle tessere **prima** di farle leggendo il file (dopo la cache dell'app, `FluidFileThumbnails.appCache`). Si chiama fuori dal filo principale; null o una miniatura che non c'è: la fa l'engine, come prima. Di serie null.
  - `fun viewerOptions(item: FluidFileItem): FluidViewerOptions?` — F8.89 (E-61) · Le opzioni del visore per [item], un file di questa sorgente: per esempio `FluidViewerOptions(sourceMaxCopyBytes = 200_000_000, copyBeforeOpen = true)` per un documento del NAS che la sua famiglia legge da una copia. Null (di serie): quelle di tutto il visore.

## `engine-files/files/FluidFileSources.kt`

- `object FluidFileSources` — Le due sorgenti di serie dello sfoglia-file (F8.18).
  - `fun appFolder(root: File, id: String, title: String, subtitle: String? = null, icon: ImageVector? = null): FluidFileSource` — La cartella [root] dell'app (per esempio `filesDir/Documenti`, o i risultati di una conversione): una sorgente sul disco, senza permessi. I file nascosti (col punto davanti) non si mostrano; una cartella dice quanti elementi contiene. L'[id] dev'essere stabile fra un avvio e l'altro.
  - `fun documentTree(context: Context, treeUri: Uri, title: String, subtitle: String? = null, icon: ImageVector? = null, id: String = treeSourceId(treeUri)): FluidFileSource` — Una cartella concessa dall'utente con lo Storage Access Framework ([treeUri], da `ACTION_OPEN_DOCUMENT_TREE`: il telefono, una scheda, o un'app con un `DocumentsProvider`). Serve il permesso, persistente se la cartella deve restare fra un avvio e l'altro ([FluidFileLocations] lo prende da sé). La cartella si legge con una richiesta sola (il provider la dà intera) e si consegna a pagine;
  - `fun treeSourceId(treeUri: Uri): String` — L'id di serie di una cartella concessa: stabile, senza «/», dall'indirizzo dell'albero.

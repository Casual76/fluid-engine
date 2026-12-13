<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/files.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-files

**Lo sfoglia-file di vetro** (F8.18, idea `sfoglia-file`): la pagina per sfogliare, cercare, scegliere e aprire i file, come File di iOS 26 (`UIDocumentBrowserViewController`; per scegliere, `fileImporter` di SwiftUI). Pacchetto `dev.antigravity.fluidengine.files`, dalla 4.0.

È un **modulo opt-in**, sopra [`engine-viewer`](viewer.md) (i visori, le miniature, la ripresa dallo stesso punto) e quindi `engine-ui`: si installa con `engine-install.ps1 -Modules …,engine-files`. Nessuna libreria: lo Storage Access Framework è di Android. Con i moduli di famiglia ([`viewer-famiglie.md`](viewer-famiglie.md), o `engine-viewer-all`) apre anche Office, archivi, dati e il resto, senza codice in più.

Modello mentale: **le sorgenti danno i file, il browser li sfoglia, i visori li aprono, l'app fa il resto.** L'engine sfoglia, ordina, cerca, sceglie e apre; copiare, spostare, rinominare e cancellare restano dell'app (il confine della scheda dell'idea: non è un gestore di file completo).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| la pagina intera, con le schede Recenti e Sfoglia, le cartelle e il visore | `FluidFileBrowser(sources = listOf(…), onBack = …)` |
| la cartella dei file dell'app fra le posizioni | `FluidFileSources.appFolder(dir, id, titolo)` |
| una cartella concessa dall'utente (il telefono, Drive, un'app con un `DocumentsProvider`) | di serie: «Aggiungi una posizione…» (`rememberFluidFileLocations`, `rememberFluidAddLocation`); un albero che ho già: `FluidFileSources.documentTree(context, treeUri, titolo)` |
| un cloud, gli allegati di una casella, i file di una conversazione | una mia `FluidFileSource` (a pagine, sospendibile, che può fallire) |
| far scegliere dei file all'utente (il modo `fileImporter`) | `FluidFileBrowser(onPick = { scelti -> … })`: un tocco su un file lo sceglie, come il selettore di documenti di iOS; più file con «Seleziona» e «Apri» |
| far scegliere una cartella all'utente (R38 · E-118) | `FluidFileBrowser(onPick = { scelti -> … }, pickFolder = true)`: naviga nelle cartelle, ignora i file e mostra «Scegli questa cartella» (`FluidFileBrowserStrings.pickThisFolder`, tag `FluidFileBrowserTags.PickFolder`) |
| le mie azioni sui file scelti (Sposta, Elimina) | `selectionActions = { scelti -> button(…) }` (la DSL della toolbar) |
| i recenti fuori dal browser (la home dell'app) | `rememberFluidFileRecents().entries`; aggiungerne uno: `record(sourceId, item)` |
| griglia o elenco, l'ordine di partenza | `rememberFluidFileBrowserState(layout = FluidFileLayout.List, sort = FluidFileSort.of(FluidFileSortKey.Date))` |
| comporre le mie pagine di file (dentro una `FluidScreen` mia) con la tessera, la riga e la cartella dello sfoglia-file | `FluidFileTile`, `FluidFileRow`, `FluidFileFolderGlyph`, `FluidFileBrowserDefaults` (F8.43, [sotto](#i-pezzi-per-le-pagine-dellapp-f843)) |
| la griglia col pizzico di `FluidPreviewGrid` dentro la mia `FluidScreen` | `Modifier.fluidPinchColumns(pinch, listState)` sulla pagina e `fluidPinchRows(pinch, items) { … }` nel contenuto ([`../componenti/contenuto-righe-liste.md`](../componenti/contenuto-righe-liste.md), «Il pizzico su una pagina») |
| sapere quale fila del pizzico è in cima (il punto della lista, la bolla dello scorrimento) | `fluidPinchRowOf(item.key)` (F8.56, [`../componenti/contenuto-righe-liste.md`](../componenti/contenuto-righe-liste.md), «Il pizzico su una pagina») |
| scegliere anche le cartelle, la pressione lunga, il tasto del menu sulle mie righe e tessere | `selectable = true`, `onLongClick`, `customActions` (riga), `menuButton` (tessera) (F8.56, [sotto](#scelta-pressione-lunga-e-menu-f856)) |
| dire che una cartella non si è letta tutta | `FluidFilePage(items, next, unread = FluidFileUnread(3, "Accesso negato"))`: la riga discreta in fondo è di serie |
| dire che la mia sorgente è ripartita dalla prima pagina a metà lettura | `FluidFilePage(items, next, unread, restarted = true)`: i non letti si contano da capo (F8.56) |
| una sorgente che sa dare solo alcuni ordini | `override val sortKeys = setOf(FluidFileSortKey.Name, FluidFileSortKey.Date)` |
| il pannello «Informazioni» di un file fuori dal visore (Sfoglia, Recenti) | `FluidFileInfoSheet(fluidFileItemInfo(item, where = "…"), onDismissRequest = { … })` |
| sapere se una cartella è già aperta, senza crearla («Mostra nella cartella») | `state.openedFolder(sorgente.id, cartella)` → la cartella, o null (F8.49, [sotto](#lo-stato-di-una-cartella)) |
| le miniature già fatte dalla mia sorgente (il provider, la sua cache) prima che le faccia l'engine | `override val thumbnails = FluidThumbnailSource.Provider` nella sorgente (F8.89, E-60, [sotto](#miniature-e-visore-per-la-sorgente-f889)) |
| le opzioni del visore per un file della mia sorgente (scaricare prima un file del NAS, «solo lettura») | `override fun viewerOptions(item) = FluidViewerOptions(copyBeforeOpen = true, sourceMaxCopyBytes = …)` (F8.89, E-61) |
| la revisione di un file (l'ETag del server) nelle miniature e nella cache su disco | `FluidFileItem(…, revision = etag)` (F8.89) |
| cambiare una riga già arrivata (un indirizzo riemesso) senza rileggere la cartella | `folder.updateItem(item)`, `folder.updateItems(…)`, `folder.loadedItem(id)` (F8.90, [sotto](#cambiare-una-riga-arrivata-f890)) |

## La pagina

`FluidFileBrowser` è una pagina intera con le sue rotte (un `FluidNavHost` dentro): si mette dove l'app vuole (una scheda, una rotta, un foglio). Tutto si muove con le pagine di sempre, il back col dito compreso.

- **Recenti | Sfoglia** (F8.18b, scelta di Alessio): la prima pagina ha un segmentato sotto il titolo, come le schede di File sull'iPhone (`FluidFileBrowserTags.Tabs`). Si apre su **Recenti** se c'è almeno un file recente, se no su **Sfoglia**; la scheda scelta resta tornando da una cartella o da un file. Il titolo grande è il nome della scheda. Con `recents = null` non ci sono schede: solo Sfoglia.
- **Recenti** è una cartella come le altre (Icone o Elenco, la ricerca, «Seleziona»), con i file aperti dal più recente.
- **Sfoglia** sono le **posizioni**: le sorgenti dell'app (`sources`), le cartelle concesse (`locations`) e «Aggiungi una posizione…». Una cartella concessa si toglie tenendola premuta («Togli dalle posizioni»): il permesso torna al sistema se l'aveva preso lo sfoglia-file, i file restano dove sono.
- **Una cartella** ha il nome in alto (il titolo grande che si ritira), il campo «Cerca» sotto (R4: come File di iOS; prima «Cerca in …», che davanti a «In Fluid Glass» o «Su iPhone» ripeteva la preposizione; `FluidFileBrowserStrings.searchIn` lo cambia), il menu «•••» con «Seleziona», **Icone** e **Elenco**, e l'ordine: **Nome, Tipo, Data, Dimensione**, come il menu di File; il secondo tocco sulla voce scelta inverte il verso, la data e la dimensione partono dal più recente e dal più grande. Le cartelle stanno prima dei file.
  - **Icone**: la griglia con le **miniature vere** di `engine-viewer` (`rememberFluidFileThumbnail`), il nome su due righe, la data e il peso (o quanti elementi ha una cartella). Tre colonne sul telefono (la tessera è di almeno 112 dp), fino a otto sul tablet. Dove la miniatura non c'è (ancora, o mai: un file senza indirizzo, una lettura che non va) c'è **l'icona del tipo** (`fluidFileGlyph`, F8.56: prima un quadrato vuoto), anche nell'Elenco.
  - **Elenco**: righe raggruppate (`FluidListRow` nei gruppi a segmenti) con la miniatura da 44 dp, «data · peso» sotto il nome, la freccia sulle cartelle.
  - **Migliaia di file**: arrivano a pagine da 200 ([`FluidFileFolderState`](#lo-stato-di-una-cartella)); la pagina dopo si chiede quando la lista ci arriva vicino, a ogni pagina che arriva, anche a una fatta solo di elementi già visti (F8.43, E-21: prima la cartella si fermava a metà). Finché non è arrivato nessun elemento (una prima pagina vuota con un seguito) la chiede lo stato da sé (R7-C1: prima restava lo scheletro «Caricamento»). Una pagina costa quanto la pagina, anche con 200.000 voci già arrivate (F8.90, [sotto](#cartelle-enormi-f890)).
  - **Un elenco incompleto** (F8.43, E-24): se la sorgente dice che non è riuscita a leggere qualcosa (`FluidFilePage.unread`), in fondo alla cartella c'è una riga piccola e grigia, «3 elementi non letti · Accesso negato» (`FluidFileUnreadNote`, tag `FluidFileBrowserTags.Unread`). Da 60 elementi c'è lo **scorrimento rapido** (`FluidFastScroller`) con l'iniziale, il mese, il peso o l'estensione secondo l'ordine. Mentre aspetta, le tessere vuote (`FluidSkeletonTile`); se la posizione non risponde, «Non riesco a leggere la cartella» con «Riprova», e le righe già arrivate restano.
  - **La ricerca** non bada a maiuscole e accenti («citta» trova «Città»). Una sorgente che non cerca da sé si legge tutta e si filtra in memoria. Se ripete un cursore, la lettura si ferma e «Riprova» riparte da quella pagina. A ricerca vuota la cartella torna a leggersi a pagine.
- **Aprire un file**: si apre nei visori dell'engine **dalla sua miniatura e ci torna** (lo sfoglia-file è una griglia: tiene
  lo zoom della rotta anche dopo F8.27, che fa del foglio il modo di serie per aprire un file altrove, [`../componenti/visori.md`](../componenti/visori.md), «Il foglio») (il viaggio d'oro di F6C.10, anche chiudendo col dito), sfogliando gli altri file della cartella così come si vedono (anche filtrati dalla ricerca), col pannello info (tipo, dimensione, data, posizione e i dettagli del visore o della famiglia), «Condividi», «Apri con…», «Copia», e **riparte dal punto in cui era stato lasciato** ([`viewer.md`](viewer.md), «Riprendi dallo stesso punto»). Il file aperto entra nei recenti.
- **TalkBack**: ogni tessera e ogni riga dicono nome, tipo, data e peso («alfa.txt, Testo, 23 nov 2026, 10 B»), una cartella «Cartella, 2 elementi»; in selezione lo stato «selezionato». Lo scorrimento rapido è un cursore che salta.
- **Sul tablet il visore è a tutto schermo** (F8.57, E-33 di Pampa Archive): dentro una `FluidAdaptiveNavigation` da
  600 dp in su il file aperto copre la barra laterale (o il rail, o la tab bar in alto), come Quick Look su iPad, e la
  scopre quando lo si chiude; niente sotto si sposta, e l'app non scrive niente
  ([`../componenti/barre.md`](../componenti/barre.md), «Il visore a tutto schermo sul tablet»).
  `FluidAdaptiveNavigationOptions(fullScreenFileViewers = false)` lo spegne.
- **Scegliere una cartella (`pickFolder = true`, R38 · E-118)**: nella modalità cartella la radice mostra direttamente «Sfoglia» (niente scheda Recenti), toccare una cartella ci entra mentre i file sono attenuati e non aprono il visore né si scelgono; in ogni cartella compare il tasto di vetro prominente «Scegli questa cartella» (`FluidFileBrowserStrings.pickThisFolder`, in inglese «Choose this folder», tag `FluidFileBrowserTags.PickFolder`) che consegna a `onPick` il `FluidFileItem` della cartella corrente (anche se vuota, conservando metadati e URI per le sottocartelle navigate e per le radici note). In selezione multipla sono selezionabili solo le cartelle. Le firme JVM precedenti di `FluidFileBrowser` e `FluidFileBrowserStrings` (costruttore e `copy` a 50 campi, più `component1..51`) restano nel bytecode come `@Deprecated(level = HIDDEN)`.
- **Riduci movimento**: le pagine e il visore seguono la politica del movimento; nessuna animazione è dello sfoglia-file.

Le parole sono in `FluidFileBrowserStrings`, in italiano di serie.

## Le sorgenti

```kotlin
interface FluidFileSource {
  val id: String; val title: String
  val subtitle: String? get() = null; val icon: ImageVector? get() = null
  val sorts: Boolean get() = false        // rende già nell'ordine chiesto, qualunque sia
  val sortKeys: Set<FluidFileSortKey>     // F8.43: gli ordini che sa dare; di serie tutti se sorts, nessuno se no
  val searches: Boolean get() = false     // cerca da sé (FluidFileQuery.search)
  suspend fun list(query: FluidFileQuery): FluidFilePage   // al più query.limit, e il segno della prossima
  fun changes(folder: String?): Flow<Unit> = emptyFlow()   // la cartella è cambiata: si rilegge
  val thumbnails: FluidThumbnailSource? get() = null       // F8.89: le miniature già fatte (E-60)
  fun viewerOptions(item: FluidFileItem): FluidViewerOptions? = null   // F8.89: le opzioni del visore per un file (E-61)
}
```

- **A pagine**: `FluidFileQuery(folder, sort, cursor, limit, search)` → `FluidFilePage(items, next, unread, restarted)`. `next` null è l'ultima. Un `id` che una pagina dopo ripete (un segno a spostamento, una cartella che cambia mentre si scorre) entra una volta sola: la seconda si scarta (R3: prima due chiavi uguali facevano cadere l'elenco). Un segno ripetuto ferma la lettura con un errore.
- **Ripartita da capo** (F8.56, E-40 di Pampa Archive): quando la sorgente non può continuare dal segno chiesto (l'inventario di prima non c'è più) e rende di nuovo **la prima pagina** di una lettura nuova, mette `restarted = true`. Il browser azzera il conto dei non letti (prima sommava anche quelli della lettura di prima), dimentica i segni già usati (nella lettura nuova possono tornare, anche quello appena chiesto) e tiene le righe arrivate, senza doppioni. Per ogni altra pagina resta falso. Più di 8 pagine ripartite di fila (`FluidFileFolderState.MaxRestarts`), senza mai una in avanti, sono un errore con «Riprova».

```kotlin
val page = try {
  inventario.pagina(segno)
} catch (sparito: InventarioCambiato) {
  inventario.primaPagina().copy(restarted = true)
}
```
- **Lenta e fallibile**: `list` si chiama dal thread principale e sposta da sé il lavoro (`withContext(Dispatchers.IO)`); un'eccezione diventa «Riprova».
- **Incompleta** (F8.43, E-24 di Pampa Archive): `FluidFilePage.unread = FluidFileUnread(count, reason)` dice quanti elementi la sorgente ha visto ma non è riuscita a leggere (un errore del disco, un accesso negato) e perché, nelle parole dell'app. Lo stato della cartella somma i conti delle pagine e tiene il primo motivo (`FluidFileFolderState.unread`); rileggendo da capo, o con una pagina ripartita da capo (`restarted`, sotto), si azzera.
- **Solo alcuni ordini** (F8.43, E-25): `sortKeys` è l'insieme delle chiavi che la sorgente sa dare (una share che ordina per nome e per data ma non per tipo). Per una chiave che c'è il browser si fida delle pagine e, cambiando ordine, rilegge da capo; per una che non c'è ordina in memoria ciò che è arrivato. Anche lasciare una chiave sua per una che non sa rilegge da capo (le pagine dopo arriverebbero in un altro ordine); fra due che non sa, niente da rileggere. Di serie `sortKeys` segue `sorts`: chi oggi dice vero o falso non cambia niente, e `sorts` resta il modo corto per «tutti».
- **Gli elementi**: `FluidFileItem(id, name, isFolder, mimeType, sizeBytes, modifiedAtMillis, uri, childCount, revision)`. L'`id` è stabile nella sorgente (entra nelle chiavi, nei recenti e nel viaggio d'oro); `uri` è l'indirizzo da cui il visore legge (`viewerFile()`); `revision` (F8.89, di serie null) è la revisione del file per la sorgente e arriva al visore e alla chiave delle miniature, anche nei recenti.
- **Le due di serie** leggono la cartella intera una volta (la prima pagina, o una rilettura) e consegnano le pagine dopo dalla stessa lettura, nell'ordine chiesto (`sorts` vero): un file arrivato mentre si scorre non sposta le pagine e non fa doppioni, e si vede alla rilettura.
  - `FluidFileSources.appFolder(root, …)`: il disco dell'app, senza permessi; i file col punto davanti non si mostrano; una cartella fuori dalla radice non si legge. Da R2 tiene anche lei l'ultima lettura (prima ogni pagina rileggeva e riordinava tutta la cartella).
  - `FluidFileSources.documentTree(context, treeUri, …)`: un albero dello Storage Access Framework, con una richiesta sola per cartella (`buildChildDocumentsUriUsingTree`) e gli indirizzi dei documenti costruiti sull'albero. Un provider che carica ancora (un cloud) avvisa con `changes`. Un permesso tolto è un errore che si legge.

### Miniature e visore per la sorgente (F8.89)

Richieste E-60 ed E-61 di Pampa Archive, per il NAS. Due membri nuovi della sorgente, tutti e due null di serie (una sorgente di oggi non cambia):

- **`thumbnails`**: chi dà le miniature già fatte dei suoi file. Lo sfoglia-file la mette intorno alle tessere della cartella (`LocalFluidThumbnailSource` di engine-viewer), e le tessere la chiedono **prima** di leggere il file; se non c'è, la fa l'engine come prima. Nei Recenti ogni file la chiede alla sua sorgente. Senza, vale quella che l'app mette intorno allo sfoglia-file, se ce n'è una. Si legge fuori dal filo principale, con gli stessi posti e lo stesso tetto di memoria delle altre miniature. La cache su disco dell'app si aggancia a parte, una volta per tutto il processo: `FluidFileThumbnails.appCache` ([`viewer.md`](viewer.md#le-miniature-già-fatte-e-la-cache-dellapp-f889)).
- **`viewerOptions(item)`**: le opzioni del visore per un suo file. Lo sfoglia-file le passa a `rememberFluidViewerFiles(optionsFor = …)`; nei Recenti decide la sorgente da cui il file è stato aperto. Null: le opzioni di serie.

L'esempio di Pampa Archive:

```kotlin
class NasSource(…) : FluidFileSource {
  // Il provider dell'archivio serve le miniature dalla sua cache, legata alla revisione, con openTypedAssetFile.
  override val thumbnails = FluidThumbnailSource.Provider

  // Office e gli altri che leggono da una copia: prima si scarica, col peso e «Annulla», fino a 200 MB.
  override fun viewerOptions(item: FluidFileItem) =
    if (leggeDaUnaCopia(item)) FluidViewerOptions(sourceMaxCopyBytes = 200_000_000, copyBeforeOpen = true) else null

  override suspend fun list(query: FluidFileQuery) = … FluidFileItem(id, nome, …, uri = indirizzo, revision = etag) …
}
```

## Le posizioni concesse

`FluidFileLocations` legge le cartelle concesse dai **permessi persistenti** dell'app (`persistedUriPermissions`): una cartella il cui permesso è stato tolto (Impostazioni, un'app disinstallata) sparisce da sola. `add(treeUri)` prende il permesso di lettura, `remove(source)` lo restituisce **solo se è dello sfoglia-file** (R1): l'ha preso `add`, l'app non lo teneva già e nessuno ci scrive. Una cartella che usa anche un'altra funzione dell'app (l'export che ci scrive, un'importazione che la teneva prima) si **nasconde** soltanto, anche ai prossimi avvii, e l'altra funzione non perde l'accesso; riscelta col selettore, torna. Il nome è quello della cartella; la seconda riga dice da dove viene («Sul telefono», «Download», l'app del provider).

`rememberFluidAddLocation(locations)` apre il **selettore di sistema** (`ACTION_OPEN_DOCUMENT_TREE`), di serie sulla memoria interna (`FluidFileLocations.PhoneHint`). È l'unica porta verso le app con un `DocumentsProvider`: Android non lascia a un'app elencare i provider delle altre, li mostra solo nel suo selettore. Da Android 11 il selettore non concede la radice della memoria interna né la cartella Download intera: si sceglie una cartella dentro (è la regola della piattaforma).

## I recenti

`FluidFileRecents` tiene gli ultimi 60 file aperti, il più recente in cima, una volta sola; un file riaperto torna su. Si salvano in un file corto in `noBackupFilesDir`, scritto in sottofondo; una scrittura che il disco non prende si riprova da sé, con un'attesa che raddoppia da 1,5 s a un minuto (R2). **Un file che non c'è più esce**: alla prima apertura dello sfoglia-file si chiede a ogni indirizzo se esiste (`resumeTargetExists` di `engine-viewer`), e il visore toglie un file che non riesce più a leggere. `source` è la sorgente della scheda «Recenti» (con «Data» è l'ordine d'apertura); Nella sorgente virtuale, l'identificatore è l'URI, così restano visibili anche due file con lo stesso percorso relativo in posizioni diverse. `sourceOf(item)` dice da quale posizione veniva.

## Lo stato di una cartella

`FluidFileFolderState` è una cartella aperta: `items` (ciò che si vede, ordinato e filtrato), `files` (solo i file, per il visore), `loading`, `failure`, `complete`, `unread` (F8.43), `pagesRead` (F8.43), e `start`, `loadMore`, `retry`, `refresh`, `sortBy`, `search`. Chi chiede la pagina dopo da un effetto lo lega a **`pagesRead`**, che cresce a ogni pagina arrivata, e non a `loadedCount`, che una pagina di soli elementi già visti non cambia (E-21); lo fa da sé `FluidFileLoadMoreRow`. Finché non è arrivato nessun elemento, pagine vuote con un seguito, la pagina dopo la chiede lo stato stesso, fino al primo elemento, alla fine o a un errore (R7-C1, W1 5: non c'è ancora una riga verso cui scorrere; una sorgente che ripete il segno si ferma con «Riprova»). Lo tiene `FluidFileBrowserState` (al più 12 cartelle aperte), così tornando indietro la cartella è ancora lì, allo stesso punto. `layout` e `sort` sono uguali per tutte le cartelle, come in File, e sopravvivono alla ricreazione. Anche la ricerca di ogni cartella aperta (R4): dopo una rotazione la cartella si rilegge già filtrata e il campo mostra la domanda di prima.

### Cartelle enormi (F8.90)

Richiesta **E-62 di Pampa Archive**, per le cartelle del NAS. Prima ogni pagina ricopiava tutte le righe arrivate sul filo principale, e con l'ordine o la ricerca fatti dal browser le riordinava o rifiltrava tutte: il costo cresceva col quadrato. Ora `items` e `files` sono **liste immutabili a pezzi** di circa 256 voci:

- una pagina che arriva aggiunge in fondo (o, se l'ordine lo fa il browser, infila al suo posto) e riusa tutti i pezzi non toccati; la ricerca guarda solo i nomi nuovi. Il tempo per pagina non cresce con le voci già arrivate;
- solo un cambio d'ordine o di ricerca rifà le liste da capo, una volta;
- la lista che si è letta **non cambia mai**: a ogni cambio ne arriva un'altra. Ciò che si vede (ordine, voci doppie scartate per id, selezione, punto della lista) è quello di prima.

Il tempo di una pagina da 200 con 200.000 voci arrivate (mediana, Robolectric sul PC di prova, 3 dicembre 2026; il telefono è più lento, il rapporto resta):

| chi fa l'ordine e la ricerca | prima, 2.000–7.000 voci | prima, 200.000 | dopo, 2.000–7.000 | dopo, 200.000 |
|---|---|---|---|---|
| la sorgente ordina (il NAS) | 0,20 ms | 7,9 ms | 0,15 ms | 0,08 ms |
| l'ordine lo fa il browser | 49 ms | 3.100 ms | 5,6 ms | 10 ms |
| la ricerca la fa il browser | 1,1 ms | 51 ms | 0,17 ms | 0,13 ms |

Il tempo conta la lettura della pagina e ciò che poi si legge (`items` e `files`). Cambiare una voce con 200.000 arrivate costa meno di un millisecondo.

**Ciò che l'app fa a ogni pagina conta quanto quello dell'engine.** In una pagina dell'app, un `items.associateBy { it.id }`, un `filter` o un `map` rifatto a ogni lista nuova rimette il costo che cresce: per trovare una voce arrivata c'è `loadedItem(id)`.

### Cambiare una riga arrivata (F8.90)

`updateItem(item)` mette `item` al posto della voce arrivata con lo stesso `id`: per Pampa Archive, un indirizzo scaduto e riemesso. La cartella non si rilegge e la sorgente non viene chiamata. `updateItems(lista)` ne cambia tante in un colpo (la pagina si ridisegna una volta); `loadedItem(id)` dà la voce com'è adesso.

```kotlin
// Gli indirizzi scaduti delle righe già arrivate, riemessi.
val folder = state.openedFolder(nas.id, percorso) ?: return
folder.updateItems(scaduti.mapNotNull { id -> folder.loadedItem(id)?.let { it.copy(uri = indirizzi.riemetti(id)) } })
```

- La riga **resta al suo posto**, resta scelta e la lista non salta (l'`id` è lo stesso). Solo se l'ordine o la ricerca li fa il browser e cambia ciò che decidono (il nome, il peso), la voce va al suo posto nuovo o esce dai risultati.
- Vero (o il numero di voci trovate) se la voce era arrivata; una voce non arrivata non si aggiunge. Una voce uguale a prima non cambia niente.
- Un indirizzo nuovo fa richiedere la miniatura di quella riga (per un attimo può mostrare l'icona del tipo) e riaprire il file se è quello che il visore sta mostrando.
- Una pagina dopo che ripete lo stesso `id` non rimette i dati vecchi; `refresh()` rilegge dalla sorgente, e valgono i suoi.
- Dal filo principale, come tutto lo stato.

**Cercare una cartella aperta** (F8.49, E-36 di Pampa Archive): `folder(sorgente, cartella, nome)` crea la cartella se non c'è; `openedFolder(idSorgente, cartella)` (la radice: `null`) la rende **solo se è già fra quelle tenute**, altrimenti `null`. Non la crea, non parte nessuna lettura e non cambia niente: l'ordine, la ricerca, quali cartelle restano tenute. Per «Mostra nella cartella»: se c'è, l'app ha le righe già lette e il punto della lista (`items`, `listState`) prima di andarci.

## I pezzi per le pagine dell'app (F8.43)

Le **richieste E-21…E-26 di Pampa Archive**, che scrive le sue pagine «Sfoglia» dentro una `FluidScreen` sua invece di usare `FluidFileBrowser` intero. Sono gli stessi pezzi che lo sfoglia-file usa per sé (prima `private`), quindi la stessa faccia e lo stesso TalkBack.

| pezzo | cosa |
|---|---|
| `FluidFileTile(item, modifier, selecting, selected, thumbnail, thumbnailSizePx, strings, onLongClick, selectable, menuButton) { onClick }` | la tessera della griglia «Icone»: la miniatura vera (o la cartella disegnata, o l'icona del tipo), il nome su due righe, data e peso; in selezione il segno e, se è scelta, **il velo dell'accento** dietro tutta la tessera (F8.80); il posto del tasto del menu. Larga quanto le si dà |
| `FluidFileRow(item, modifier, selecting, selected, thumbnail, thumbnailSizePx, strings, contextActions, onLongClick, selectable, customActions, subtitle, disclosure, menuButton) { onClick }` | la riga dell'elenco, dentro un `FluidListGroup`; **scelta, in selezione, ha di serie il velo dell'accento di `FluidListRow(selected = true)` e «selezionato» per TalkBack** (F8.80); `contextActions` è il menu di `FluidListRow`, `onLongClick` e `customActions` la pressione lunga e le azioni di TalkBack; `subtitle` il sottotitolo dell'app, `disclosure` la freccia, `menuButton` il «⌄» a fine riga (F8.62) |
| `FluidFileFolderGlyph(modifier)` | la cartella piena nel colore dell'accento (prima copiata dall'archivio) |
| `FluidFileBrowserDefaults` | `GridCellWidth` (112 dp), `GridSpacing` (12 dp), `RowThumbnail` (44 dp), `gridColumns(larghezzaSenzaMargini)` (da 3 a 8) |
| `FluidFileLoadMoreRow(folder, strings)` | la riga «Caricamento» in fondo, che chiede le pagine dopo (legata a `pagesRead`) e diventa «Riprova» |
| `FluidFileUnreadNote(unread, strings)` | la riga discreta dell'elenco incompleto |
| `fluidFileItemInfo(item, where, strings, locale, document)` | le informazioni di un file o di una cartella per il pannello «Informazioni»; con `FluidFileInfoSheet` di engine-ui si apre **fuori dal visore** ([`../componenti/visori.md`](../componenti/visori.md), «Il pannello info»). La sua sezione è segnata `describesFile` (F8.96, E-66): il pannello ci aggiunge il nome e non ripete tipo e dimensione in una seconda «File»; per una cartella si chiama «Cartella» (`FluidFileBrowserStrings.infoFolder`) |

`thumbnail` è la chiave del viaggio d'oro verso il visore (`FluidViewerThumbnail(id, namespace)`); null, niente viaggio. Per l'archivio, una griglia di file in una pagina sua:

```kotlin
val pinch = rememberFluidPinchColumnsState()
val list = rememberLazyListState()
var info by remember { mutableStateOf<FluidViewerInfo?>(null) }
FluidScreen(title = cartella.nome, listState = list, itemSpacing = FluidFileBrowserDefaults.GridSpacing,
  modifier = Modifier.fluidPinchColumns(pinch, list, columns = listOf(3, 4, 6)), toolbar = { search(…) }) {
  fluidPinchRows(pinch, elementi, columns = listOf(3, 4, 6), spacing = FluidFileBrowserDefaults.GridSpacing) { item ->
    FluidFileTile(item, Modifier.fillMaxWidth(), onLongClick = { info = fluidFileItemInfo(item, where = cartella.percorso) }) {
      apri(item)
    }
  }
  if (!stato.complete) item { FluidFileLoadMoreRow(stato) }
  stato.unread?.let { item { FluidFileUnreadNote(it) } }
}
FluidFileInfoSheet(info, onDismissRequest = { info = null })
```

### Scelta, pressione lunga e menu (F8.56)

Le richieste **E-37 e E-38 di Pampa Archive**: quello che l'archivio doveva aggiungere sopra la tessera, e per cui teneva una riga sua. Tutto in coda, con valori di serie che non cambiano niente: lo sfoglia-file intero si comporta come prima.

- **Scegliere anche le cartelle** (`selectable`, di serie `!item.isFolder`): in selezione (`selecting`) l'elemento porta il segno e dice «selezionato» secondo `selected`; se no, la riga tiene lo spazio del segno vuoto. Cosa fa il tocco in selezione lo decide l'app (`onClick`).
- **Pressione lunga**: `onLongClick` sulla tessera (c'era) e ora sulla riga. Sulla riga, con `contextActions` la pressione lunga apre il menu e `onLongClick` vale se il menu non si apre (la regola di `FluidListRow`).
- **TalkBack sulla riga**: `customActions` mette le azioni sul nodo della riga, ognuna col suo nome («Seleziona», «Altre azioni»). TalkBack ha anche la sua azione di pressione lunga, senza nome: il nome lo dà un'azione personalizzata. Sulla tessera le stesse azioni si aggiungono col modificatore: `Modifier.fluidAccessibilityActions(azioni)`.
- **Il tasto del menu sulla tessera** (`menuButton`): un posto di **48 × 48 dp** nell'angolo in alto a destra della miniatura. Il contenuto lo **riempie** (il bersaglio non è mai più piccolo di un dito): la grafica, più piccola, va centrata dentro. Il suo tocco non apre l'elemento né fa la pressione lunga; per TalkBack è un elemento a parte, col **nome** che gli dà l'app (`contentDescription`). In selezione sparisce.
- **Il tasto del menu sulla riga** (`menuButton`, F8.62, E-48): un posto di **48 × 48 dp** a fine riga, dopo la freccia, con le stesse regole di quello della tessera (lo riempie, il tocco è suo, in selezione sparisce e la riga prende tutta la larghezza). Il `modifier` resta sulla riga, non sul tasto.
- **La freccia** (`disclosure`, F8.62, E-48): di serie sulle cartelle, **anche accanto al «⌄»** («›» si apre, «⌄» ha un menu). `disclosure = false` la toglie. In selezione non c'è mai.
- **Il sottotitolo dell'app** (`subtitle`, F8.62, E-49): al posto di «data · dimensione», per esempio «Download › Lavoro · 1 dic 2026» nei Recenti. TalkBack dice nome, tipo e questo sottotitolo.

```kotlin
val menu = rememberFluidContextMenu(actions = { azioni(item) })
FluidFileTile(item,
  Modifier.fillMaxWidth().fluidContextMenuAnchor(menu),
  selecting = scegliendo, selected = item.id in scelti, selectable = true,
  onLongClick = { scegli(item) },
  menuButton = {
    Box(Modifier.fluidPressable(onClick = { menu.open() }, role = Role.Button, haptic = FluidHapticEvent.Open)
      .semantics { contentDescription = "Azioni per ${item.name}" }, contentAlignment = Alignment.Center) {
      FluidIcon(FluidIcons.MoreHoriz, null)
    }
  }) { if (scegliendo) scegli(item) else apri(item) }

FluidListGroup {
  FluidFileRow(item, Modifier.fluidContextMenuAnchor(menu), selecting = scegliendo, selected = item.id in scelti,
    selectable = true,
    onLongClick = { scegli(item) },
    customActions = listOf(CustomAccessibilityAction("Altre azioni") { menu.open(); true }),
    menuButton = {
      // Per TalkBack il menu è un'azione della riga: il tasto si toglie dall'albero.
      Box(Modifier.clearAndSetSemantics {}.fluidPressable(onClick = { menu.open() }, role = Role.Button,
        haptic = FluidHapticEvent.Open), contentAlignment = Alignment.Center) {
        FluidIcon(FluidIcons.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }) {
    if (scegliendo) scegli(item) else apri(item)
  }
}

// I Recenti: la cartella d'origine e la data al posto di «data · dimensione».
FluidFileRow(item, subtitle = listOfNotNull(aperto.posto, data(aperto.quando)).joinToString(" · "),
  contextActions = { azioniDeiRecenti(aperto) }) { apri(item) }
```

**Un file scelto si vede uguale a una riga scelta (F8.80, E-53 di Pampa Archive).** `FluidFileRow` e `FluidFileTile` con `selecting`, `selectable` e `selected` hanno di serie il velo dell'accento (`FluidSelectionWashAlpha`, il 12%, la stessa dissolvenza di `FluidListRow`) e `selected` per TalkBack: l'app non disegna più un `drawBehind` suo. La riga lo prende da `FluidListRow(selected = …)`; la tessera lo disegna dietro tutta sé stessa, sporgendo di 4 dp (fra due tessere ce ne sono 12). Una cartella che non si sceglie (`selectable = false`), o un elemento fuori dalla selezione, non ha velo anche se `selected` è vero.

## Trappole

- **Un file dell'app non si condivide da sé.** Di serie «Condividi» passa al sistema solo gli indirizzi `content://`; un `file://` ha bisogno del `FileProvider` dell'app: passare `share = { scelti -> … }`.
- **«Condividi» di serie non mostra l'app stessa** (F8.30b): il foglio di Android toglie le sue attività che ricevono una condivisione (la regola di `FluidOpenWith`, come «Apri con…» del visore), anche per più file scelti; se nessun'altra app riceve i file non si apre un foglio vuoto e la notifica dell'engine dice «Nessun'altra app riceve questi file» (`FluidFileBrowserStrings.noOtherAppToShare`; senza `FluidNotificationHost`, un `Toast`). Un file solo va col suo nome e il suo tipo, più file con «3 elementi» (`items`).
- **Il permesso di una cartella concessa** è dell'app: chi prende una cartella col suo selettore e non chiama `takePersistableUriPermission` la perde al riavvio. Con `FluidFileLocations.add` lo fa l'engine.
- **`items` e `files` sono istantanee** (F8.90): chi tiene la lista (un `remember`, una variabile) continua a vederla com'era. Dopo `updateItem` o una pagina nuova si rilegge `folder.items`.
- **Una sorgente che non ordina** (`sorts` falso) riordina in memoria le pagine arrivate: una pagina nuova può inserire file sopra quelli che si vedono. Se la sorgente sa ordinare, che lo dica; se ne sa solo alcuni, con `sortKeys`.
- **La pagina dopo da un effetto mio** (una pagina composta dall'app): legarlo a `pagesRead`, non a `loadedCount` né a `items.size`. Un inventario riletto da capo, o un segno a spostamento, manda pagine di soli elementi già visti: il conto non cambia e l'effetto non riparte (E-21). `FluidFileLoadMoreRow` lo fa già. Con la cartella ancora senza elementi la pagina dopo la chiede lo stato (R7-C1): uno scheletro dell'app che la chiede anche lui non fa danni (`loadMore` durante una lettura non fa niente).
- **Una sorgente che riparte da capo e non lo dice** fa sommare due volte i non letti della parte già letta, e, se i segni sono posizioni, ferma la lettura per un segno ripetuto: va detto con `restarted = true` (F8.56).
- **Le chiavi**: l'`id` di una sorgente non deve contenere «/»; l'`id` di un elemento dev'essere stabile fra due letture, o il viaggio d'oro e i recenti non lo ritrovano.

## Cosa è verificato dai test

- `FluidFileSourcesTest` (Robolectric): l'ordine di File (cartelle prima, la lingua, i versi di serie), la ricerca senza accenti, la cartella dell'app a pagine e dentro la sua radice, un albero letto da un provider finto con gli indirizzi di Android (una richiesta sola per cartella, i documenti sull'albero, il permesso tolto), le posizioni col permesso persistente preso e restituito; R1: la cartella dell'export (lettura e scrittura) e quella che l'app teneva già, nascoste senza togliere il permesso; R2: le pagine della cartella dell'app da una lettura sola.
- `FluidFileFolderStateTest`: le pagine che arrivano, l'errore con «Riprova» dal punto giusto, la ricerca su tutta la cartella (e, R2, il ritorno alle pagine dopo la ricerca), l'ordine in memoria e quello chiesto alla sorgente, R3: le pagine sovrapposte con gli stessi id (ogni elemento una volta); i recenti in ordine, una volta sola, salvati, ripuliti dai file spariti; `FluidFileRecentsRetryTest` (R2): una scrittura fallita si riprova da sé.
- `F8p80FileSelectionTest` (F8.80, `sample`, Robolectric, sui pixel; rossa sulla base `2b68319` per la riga e per la tessera): la riga scelta ha lo stesso velo di una `FluidListRow` scelta (a un soffio) e dice «selezionato»; una cartella, o una riga fuori dalla selezione, non è velata; tolta la scelta il velo se ne va; la tessera scelta è velata dietro tutta sé stessa e una cartella no.
- `F8p90RowsTest` (F8.90, E-62): una pagina riusa i pezzi pieni di prima (anche con l'ordine fatto dal browser) e la lista di prima resta uguale, anche letta da un'istantanea di Compose; una pagina di soli id già visti non dà una lista nuova; la riga cambiata resta al suo posto e scelta senza rileggere; con l'ordine o la ricerca del browser si sposta solo se serve; dopo pagine con doppioni, cambi d'ordine, ricerche e modifiche a caso si vede quello che si vedrebbe ordinando e filtrando tutto. `F8p90FolderCostTest`: il tempo per pagina da 2.000 a 200.000 voci (rossa sulla base `54232a4`).
- Nella galleria, `F8p90FolderRowsUiTest` (F8.90): nello sfoglia-file vero, elenco e griglia, a metà cartella e con due elementi scelti, cambiare delle voci non muove niente e la selezione resta.
- `F8p89SourceHooksTest` (F8.89, E-60, E-61): la revisione dell'elemento che arriva al file del visore; una sorgente di oggi senza miniature né opzioni; la sorgente del NAS con le sue miniature e le opzioni per file; i recenti che tengono la revisione e leggono le righe di un engine di prima. Le miniature e la copia lenta sono provate in `engine-viewer` (`F8p89ThumbnailSourceTest`, `F8p89SlowFileTest`).
- `F8p49OpenedFolderTest` (F8.49): una cartella mai aperta non c'è e cercarla non la crea né legge la sorgente; una aperta si ritrova, la stessa, con le righe lette; cercarla non la salva dall'uscita quando ne arriva una tredicesima.
- `F8p43FolderStateTest` (F8.43): una pagina di elementi già visti conta in `pagesRead` (E-21), gli elementi non letti si sommano e si azzerano rileggendo (E-24), `sortKeys` di serie da `sorts` e una sorgente che sa solo nome e data (E-25), le informazioni di un file e di una cartella fuori dal visore (E-26).
- Nella galleria, `F8p43FilesUiTest` col dito vero: E-21 (rossa sulla base `9a8c4eb`: la cartella si fermava dopo la pagina ripetuta), la riga dell'elenco incompleto in fondo (E-24), tessera, riga e cartella disegnata da sole (E-23), il pizzico in una `FluidScreen` che passa a 3 colonne tenendo la cella sotto le dita e lo scorrimento a un dito che resta della pagina (E-22), il pannello «Informazioni» aperto da una riga e chiuso con la ✕ (E-26).
- `R7c1EmptyFirstPageTest` (R7-C1, W1 5, rossa sulla base `base-r28i`): due pagine vuote con un seguito portano da sole ai file, un errore dopo una pagina vuota si vede con «Riprova» e si riprende, una cartella vuota davvero finisce alla prima pagina, pagine vuote che ripetono il segno si fermano. Nella galleria, `R7c1EmptyFirstPageUiTest` col dito vero (rossa sulla base: 2 su 2): lo sfoglia-file intero passa dallo scheletro ai file, e dall'errore a «Riprova» ai file.
- `F8p56RestartTest` (F8.56, E-40, rossa sulla base `1fc4ca7`): una pagina ripartita da capo non somma di nuovo i non letti, azzera il conto se la lettura nuova non ne ha, i segni di prima tornano validi, e chi riparte sempre si ferma con «Riprova».
- Nella galleria, `F8p56FilesUiTest` col dito vero (F8.56): la riga con la pressione lunga e l'azione di TalkBack col nome, le cartelle scelte sulla riga e sulla tessera (e di serie no), il posto del tasto del menu da 48 dp che non apre l'elemento e sparisce in selezione, l'icona del tipo dove la miniatura non c'è, e le file del pizzico riconosciute dalla chiave (E-39, con `F8p56PinchRowTest` in `engine-ui`).
- Nella galleria, `F8p62FileRowTest` (F8.62, E-48 ed E-49): la freccia delle cartelle accanto al «⌄» (contata nei pixel) e tolta con `disclosure = false`, il «⌄» da 48 dp dopo la riga col suo tocco, che sparisce in selezione lasciando alla riga tutta la larghezza; il sottotitolo dell'app al posto di «data · dimensione», detto anche da TalkBack.
- Nella galleria, `F8p18FilesUiTest` col dito vero: le schede Recenti e Sfoglia (si apre su Recenti quando ce n'è uno, la scheda resta tornando indietro, un file si riapre dai Recenti), la cartella in griglia e in elenco, l'ordine, la ricerca, i nomi per TalkBack, la cartella lunga a pagine con lo scorrimento rapido, il file aperto nel visore e nei recenti, la cartella concessa col selettore di sistema simulato, «Riduci movimento». `R3m3FilesSearchTest` (R3): una sorgente con le pagine sovrapposte, in elenco, ogni file una volta e senza cadere.
- R38 (E-118): `R38E118PickFolderTest` (`engine-files`, compatibilità JVM a 13/14 parametri di `FluidFileBrowser` e a 50/51 campi con `component1..51` di `FluidFileBrowserStrings`, `pickThisFolder` italiano/inglese, regole pure della cartella corrente e della selezione) e `R38E118PickFolderUiTest` (`sample`, navigazione in sottocartelle e cartella vuota, file ignorati, consegna della cartella corrente e comportamento invariato con `pickFolder = false`).

## Dove guardare

| cosa | file |
|---|---|
| il contratto delle sorgenti, l'ordine, la ricerca | `engine-files/src/main/kotlin/dev/antigravity/fluidengine/files/FluidFileSource.kt` |
| le due sorgenti di serie | `FluidFileSources.kt` |
| le posizioni concesse e il selettore | `FluidFileLocations.kt` |
| i recenti | `FluidFileRecents.kt` |
| una cartella aperta | `FluidFileFolderState.kt`; le righe a pezzi, `FluidFileFolderRows.kt` |
| la pagina, le rotte, la griglia, l'elenco, il visore | `FluidFileBrowser.kt` |
| il modulo usato da un'app | `sample/.../novita/F8p18Scenes.kt` (la scena «Sfoglia i file») |

## Dipendenze e configurazione minima

Con lo script: `engine-install.ps1 -AppRoot . -Modules engine-ui,engine-files` (porta `engine-viewer`, `engine-ui` ed `engine-foundation`). A mano:

```groovy
// settings.gradle dell'app
include ':engine-files'
project(':engine-files').projectDir = file('engine/engine-files')

// build.gradle dell'app
implementation project(':engine-files')
// facoltativo: tutte le famiglie dei visori
implementation project(':engine-viewer-all')
```

Nessun permesso: le cartelle arrivano dal selettore di sistema. `minSdk` 26.

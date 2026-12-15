<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/visori.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Visori di file: FluidFileViewer, i preset «D · Mix» e il pannello info

Il visore a tutto schermo di un file, **che si adatta a ciò che mostra**: foto (anche animate), video, audio, documento a pagine, testo e codice, griglia (fogli e CSV), una pagina disegnata da un modulo (archivio, albero JSON, libro, font, 3D…) e il file che non sa mostrare. Il telaio e i preset stanno in `engine-ui` (`engine-ui/.../ui/fluid/viewer/`) e **non decodificano niente**; i moduli facoltativi aprono i file dal disco: `engine-viewer` per i tipi di serie e il registro, un modulo per famiglia per il resto ([`../moduli/viewer.md`](../moduli/viewer.md), [`../moduli/viewer-famiglie.md`](../moduli/viewer-famiglie.md)). Famiglia «Contenuto» ([`contenuto.md`](contenuto.md) ha l'indice; il visore di immagini di prima è in [`contenuto-testo-e-media.md`](contenuto-testo-e-media.md)). Firme complete: [`../api/contenuto.md`](../api/contenuto.md) (generato). Dalla 4.0 (fasi F6C e F6D).

**Modello mentale in una frase.** Il telaio mostra, il modulo apre, l'app possiede: il file, il player, i permessi, «Apri con…» e gli strumenti di modifica sono dell'app; il telaio dà la pagina, i gesti, la chrome, il pannello info e il posto per lo strumento.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| **aprire un file** (un allegato, un file di una chat, un documento): il foglio di serie, come Quick Look in Mail (F8.27) | `if (aperto != null) FluidFileViewer(count, initial = aperto, content = …, onDismissRequest = { aperto = null })`: sale dal basso, X in alto a sinistra, condividi a destra (sotto, «Il foglio») |
| aprire una miniatura **di una griglia** a tutto schermo (le foto, lo sfoglia-file), sfogliare, chiudere tornando alla miniatura | `fluidFileViewerRoute(...)` nel `FluidNavHost` + `FluidFileViewer(count, content = …)`; la miniatura ha `Modifier.fluidViewerThumbnail(...)` |
| mettere qualcosa **sopra il file** (la superficie «Chiedi ad Aria»), nel foglio o a tutto schermo (F9.17) | `FluidFileViewer(…, overlay = { vetro -> FluidAskAria(state, turn, vetro, onSend) })`: sopra la capsula in basso, col suo indietro per primo (sotto, «Sopra il file») |
| condividi in alto a destra nel foglio, con «Apri nell'app predefinita» | niente con `engine-viewer` (`files.fileActions(i)` dà `shareItem`); senza, `FluidViewerFileActions(shareItem = FluidShareItem.file(uri, nome, tipo))` |
| aprire file dal disco (PDF, testo, GIF, video) senza scrivere decodificatori | `rememberFluidViewerFiles(files, …)` di `engine-viewer`, e `content = files::content` |
| aprire anche DOCX, ZIP, Markdown, JSON, HEIC, SVG, font, modelli 3D | aggiungere il modulo della famiglia (o `engine-viewer-all`): si registra da solo e `rememberFluidViewerFiles` lo usa ([`../moduli/viewer-famiglie.md`](../moduli/viewer-famiglie.md)) |
| la miniatura di un file nella griglia (il contenuto in piccolo, come File di iOS) | `rememberFluidFileThumbnail(file, sizePx)` e `FluidFileThumbnailImage(it)`; fuori da Compose `FluidFileThumbnails.load(context, file, sizePx)` (cache, tempo massimo, tetto di memoria) |
| mostrare un contenuto che ho già (un painter di Coil, un mio player, un mio lettore) | `FluidViewerContent.Image`, `Media`, `Pages`, `Text`, `Grid`, `Custom`, `Unknown`: il telaio sceglie il preset |
| un foglio di calcolo o una tabella | `FluidViewerContent.Grid(source)` con un `FluidGridSource` (fogli, righe e colonne bloccate, celle a blocchi) |
| una pagina mia dentro il visore (un albero, una scheda, un provino) | `FluidViewerContent.Custom(background, find, actions) { … }`: la chrome, «Trova» e lo spazio fra le barre sono del telaio |
| un'immagine animata già decodificata | `fluidAnimatedImage(drawable, …)` (parte solo sulla pagina ferma) |
| fermare il mio video quando lo si sfoglia via | `currentFluidViewerPageActive()` dentro la superficie o il `renderContent` |
| un visore a tasselli (foto da 200 MP) dentro i gesti del telaio | il mio composable come `FluidViewerContent.Image`, e `currentFluidViewerZoom()` per scala e spostamento |
| le informazioni del file nel pannello di «D · Mix» | `FluidViewerInfoProvider(info = { i -> FluidViewerInfo(…) })` attorno al visore; per un file di famiglia `officeInfo()`, `fluidArchiveViewerInfo()`, `fluidDataViewerInfo(…)` |
| i file accanto a quello aperto (il `mtllib` di un OBJ, le texture, i `.bin` di un glTF) da un `content://` | `FluidViewerOptions(relative = { file, path -> … })`: `path` arriva già ripulito, l'app dà un flusso o `null` (F8.102, E-77; [`../moduli/viewer.md`](../moduli/viewer.md#i-file-accanto-f8102)) |
| la durata dell'audio prima di Play | una sessione che implementa `FluidMediaDurationLoader` (lo fa `FluidMedia3Session`); se la sessione non la sa, `FluidViewerContent.Media.fileDuration`, che `engine-viewer` mette da sé ai file che apre (F8.96) |
| un mio strumento (ritaglio, testo nella foto) | `tools = { tool(id, icona, etichetta, actions = { … }, onDone = { i -> salva(i) }) { i -> Editor(i) } }`: la barra in basso diventa la sua; `onDone` arriva da «Fine», non da indietro (F8.15) |
| uno strumento che può dire no alla chiusura (modifiche da confermare) | `tool(…, onDone = …, onCloseRequest = { i, motivo -> puoChiudere() })`: con `false` resta aperto, per «Fine» e per Indietro (anche il gesto predittivo), e con «Fine» `onDone` parte solo col sì (R37 · E-107) |
| aprire o chiudere lo strumento dall'app, ed essere avvisata delle chiusure forzate | `val strumenti = rememberFluidViewerToolState(onToolDismissed = { id, motivo -> … })` (nella pagina del visore) e `FluidFileViewer(…, toolState = strumenti)`: `strumenti.select(id)`, `strumenti.close()` (niente veto, niente Indietro nel dispatcher); `Forced` solo col visore in scena, e la selezione resta al visore che l'ha aperta (R37 · E-107) |
| «Modifica» per le foto (ritaglia e regola, come Foto) | `fluidImageEditTool(edit, source = { i -> … }) { i, ricetta -> … }` di `engine-editor`; per riaprire una modifica `resume = { i -> ricetta della foto i }`, per pagina come `initial` ([`../moduli/editor.md`](../moduli/editor.md)) |
| confrontare due versioni di un'immagine con la tendina, con lo zoom del visore | `FluidViewerContent.Image(ratio) { FluidBeforeAfter(before = { … }, after = { … }) }` ([`contenuto-testo-e-media.md`](contenuto-testo-e-media.md)) |
| «Leggi testo» nelle foto e nei PDF scansiti (Testo attivo: il tasto, la selezione, la copia, la ricerca) | aggiungere `engine-viewer-ocr` (o `engine-viewer-all`): si aggancia da solo ([`../moduli/viewer-famiglie.md`](../moduli/viewer-famiglie.md#engine-viewer-ocr)) |
| un comando mio fermo sullo schermo per la pagina (come il tasto di Testo attivo), che non segue lo zoom | `FluidViewerPageAccessory { … }` dentro il contenuto della pagina (sotto, «Gli agganci per i moduli») |
| disegnare sopra ogni pagina di un documento, o dare «Trova» a un PDF senza testo | la mia sorgente implementa `FluidPageOverlays` e `FluidPageTextSearch` |
| un PDF completo (testo vero, collegamenti, indice, password, moduli e annotazioni, proprietà), aperto in un processo isolato | aggiungere `engine-viewer-pdf` (o `engine-viewer-all`): si aggancia da solo ([`../moduli/viewer-pdf.md`](../moduli/viewer-pdf.md)) |
| la password, l'indice, i collegamenti o la selezione del testo per un documento a pagine mio | la mia sorgente implementa `FluidPagePassword`, `FluidPageOutline`, `FluidPageLinks`, `FluidPageText` (sotto, «Le capacità del documento») |
| comandi miei nella barra del visore | `toolbar = { i -> button(...) }` (la DSL della toolbar, [`toolbar.md`](toolbar.md)) |
| Rinomina, Sposta, Duplica, Elimina nel menu del nome in cima | `fileActions = { i -> files.fileActions(i, FluidViewerFileCommands(rename = …, delete = …)) }` (sotto, «Il titolo e il menu del file») |
| dare all'altra app il permesso di leggere un file **solo al tocco** di Condividi, Apri con… e Copia (F8.49) | `FluidViewerFileCommands(outgoing = { file, gesto -> … FluidViewerOutgoing(uri) })` (sotto, «L'indirizzo solo al tocco») |
| i visori in inglese (F8.49) | niente dalla F8.53: su un telefono che non è in italiano sono già in inglese, moduli compresi (sotto, «Le parole dei visori») |
| una voce dell'app nel menu del file con la sua icona («Converti in…») | `more = listOf(FluidViewerInfoAction("Converti in…", FluidIcons.Convert) { … })` (R37 · E-115): l'icona è facoltativa, senza la voce resta com'era; sotto, «Il titolo e il menu del file» |
| «Mostra nella cartella» nel menu del file | `more = { file -> listOf(FluidViewerInfoAction(labels.viewer.frame.showInFolder) { … }) }`; con `engine-files`, `FluidFileBrowserState.openedFolder` dice se la cartella è già aperta ([`../moduli/files.md`](../moduli/files.md)) |
| le azioni del mio tipo in «•••» (una famiglia, una pagina `Custom`) | `viewerTypeActions { listOf(FluidContextAction(…) { … }) }` nelle `actions` della pagina (sotto, «Le azioni del tipo in «•••»») |
| il visore fuori da una rotta come prima (la sovrapposizione), con la chiusura col dito | l'overload con `onDismissRequest` e `presentation = FluidViewerPresentation.Overlay` |
| un documento o un testo riaperto che torna alla pagina, allo zoom o alla riga di prima (F8.18) | `FluidViewerResumeProvider(rememberFluidViewerResume(files)) { FluidFileViewer(…) }` (sotto, «Riprendi dallo stesso punto») |
| un PDF di migliaia di pagine senza scatti (F8.18) | niente: il preset delle pagine ha il bilancio di serie (sotto, «Il bilancio dei documenti grandi») |
| sfogliare le cartelle e aprire i file da lì | `FluidFileBrowser` di `engine-files` ([`../moduli/files.md`](../moduli/files.md)) |
| il visore di immagini di prima, con la sua firma | `FluidImageViewer` ([`contenuto-testo-e-media.md`](contenuto-testo-e-media.md)): oggi usa le stesse pagine del preset immagine |

**R36 · La stampa annullata (M-145b).** Se lo spooler annulla la stampa a metà di una pagina, l'adattatore del visore finisce la pagina aperta e chiude il documento senza lanciare, e al sistema dice `onWriteCancelled`.

## Le scelte di Alessio

Non si ridiscutono; il telaio le applica di serie.

**21 novembre 2026.**
- **Una rotta** è il modo di serie: il visore è una pagina vera, con indietro, collegamenti e ripristino dopo la morte del processo. La sovrapposizione resta per chi usa `FluidImageViewer`.
- **Le barre si ritirano solo al tocco**, anche durante un video: **nessun timer** (Gallery v1 le ritirava dopo 3 s, Fluidify dopo 3,5 s).
- **Il pannello info** si apre tirando su dal contenuto e col tasto «i».
- **Lo sfondo** è nero per foto e video, del tema per documenti e testo.
- **GIF e WebP animate le decodifica `engine-viewer`**, da un file o da un `Uri`; `engine-ui` resta senza decoder (lo controlla la build: F6C-d).

**22 novembre 2026 (la seconda ondata).**
- **Il visore è universale, a moduli.** Office, archivi, testi ricchi e dati, immagini speciali e font, 3D (e l'AR) sono famiglie in moduli facoltativi che si registrano presso `engine-viewer`: un'app che non ne aggiunge uno non ne paga il peso, e quel tipo resta sconosciuto con «Apri con…».
- **L'aspetto è «D · Mix»**: la grammatica di A (Quick Look di iOS 26: il contenuto da solo, la chrome in cerchi e capsule), i tocchi di C dove non c'è niente da leggere, e il pannello info con le informazioni ricche di B (`docs/liquid-glass/ricerca/visori-2.md` §5.1–5.2).
- **Ogni file che non è foto o video si apre dalla sua miniatura** e ci torna, anche col dito; la pagina sotto si scurisce (F6D).
- **Office «a pagine come il documento»**: i documenti impaginati come in Word, i fogli in griglia, le slide una per pagina; i caratteri con le misure di Word, solo latino.
- **3D con Filament**, archivi con libarchive; **l'AR con ARCore** in un modulo a parte, che chiede la fotocamera.

**28 novembre 2026 (F8.27, il visore in un foglio).**
- **Il foglio è il modo di serie per aprire un file**, foto e video compresi, come Quick Look in Mail di iOS 26: un
  allegato, un file in PampAI, in Mail, in ClasseViva. Sale dal basso fino in cima; dietro, la pagina si scurisce. Si
  chiude con la X o tirandolo giù. Sa più di anteprima che di visualizzatore completo.
- **In alto a sinistra la X** che chiude; **in alto a destra il tasto che apre il foglio di condivisione**
  (`FluidShareSheet`), con dentro una riga nuova, **«Apri nell'app predefinita»** (l'app che Android usa per quel tipo;
  senza una scelta, Android chiede quale). «Apri con…» resta dov'era (il menu del nome, il pannello, lo sconosciuto).
  Tutte e due **non riaprono mai l'app stessa** (F8.30): se l'app che mostra il file ne è la predefinita, parte il
  selettore senza di lei, e se nessun'altra app apre il file lo dice un avviso («Nessun'altra app apre questo file»)
  invece di un selettore vuoto ([condivisione.md](condivisione.md), «Aprire in un'altra app»). L'avviso è la notifica di
  vetro dell'engine (F8.30b) se l'app monta `FluidNotificationHost`; se no, un `Toast`.
- **Gli altri comandi in basso** e negli spazi liberi della barra in cima: «i» al posto di condividi nella fila, «•••»,
  gli strumenti, «Leggi testo».
- **Le griglie tengono lo zoom dalla miniatura**: la griglia delle foto e lo sfoglia-file (`FluidFileBrowser`). L'app
  può sempre scegliere le altre forme (la rotta con lo zoom, la sovrapposizione): non si toglie niente.
- Restano le scelte del 21 e 22 novembre, dentro il foglio: barre che si ritirano solo al tocco, pannello info tirando
  su e con «i», sfondo nero per foto e video, «D · Mix».
- **I tasti agli angoli del foglio**, tenuti premuti e trascinati, restano interi dentro il foglio (e dentro lo schermo),
  anche vicino agli angoli arrotondati: crescono verso l'interno e si schiacciano contro il bordo.

## Firma essenziale

```kotlin
fun NavGraphBuilder.fluidFileViewerRoute(
  route: String, arguments: List<NamedNavArgument> = emptyList(), deepLinks: List<NavDeepLink> = emptyList(),
  initial: (NavBackStackEntry) -> Int = { 0 },                         // il file chiesto dal collegamento
  thumbnail: (NavBackStackEntry, Int) -> FluidViewerThumbnail? = { _, _ -> null },  // dove nasce e torna il file i
  content: @Composable (NavBackStackEntry) -> Unit,
)

@Composable fun FluidFileViewer(
  count: Int,
  initial: Int = /* l'indice della rotta */,
  content: (index: Int) -> FluidViewerContent,
  toolbar: FluidToolbarScope.(index: Int) -> Unit = {},
  tools: FluidViewerToolsScope.() -> Unit = {},
  info: (@Composable (index: Int) -> Unit)? = null,
  onBack: () -> Unit = /* il back dell'host */,
  modifier: Modifier = Modifier,
  onPageChange: (Int) -> Unit = {},                                    // la pagina ferma
  strings: FluidViewerStrings = LocalFluidLabels.current.viewer.frame, // «2 di 5», Informazioni, Fine… (F8.49)
  fileActions: @Composable (index: Int) -> FluidViewerFileActions? = { null },  // F6C.19: il menu del file
  renderContent: @Composable (FluidViewerContent, chromeVisible: Boolean) -> Unit = /* i preset */,
  overlay: @Composable BoxScope.(GlassBackdropState) -> Unit = {},     // F9.17: chi sta sopra il file (Aria)
)

// F8.27: fuori da una rotta, con la sua chiusura. Il foglio è di serie; `onDismissRequest` arriva a uscita finita.
@Composable fun FluidFileViewer(
  count: Int, initial: Int = 0, content: (index: Int) -> FluidViewerContent, /* …gli stessi parametri… */
  onDismissRequest: (() -> Unit)?,
  presentation: FluidViewerPresentation = FluidViewerPresentation.Sheet, // o Overlay, la sovrapposizione di prima
  overlay: @Composable BoxScope.(GlassBackdropState) -> Unit = {},     // F9.17: lo stesso slot, dentro il foglio
)

// F9.17: dentro lo slot `overlay`. Mentre `enabled` è vero il dito che torna al file chiama `onTouch`, e quel tocco non
// nasconde le barre. Fuori dallo slot di un visore non fa niente.
@Composable fun FluidViewerFileTouch(enabled: Boolean, onTouch: () -> Unit)
enum class FluidViewerPresentation { Sheet, Overlay }                  // lo zoom dalla miniatura è la rotta

data class FluidViewerFileActions(                                     // F6C.19, engine-ui: una voce c'è solo se non è null
  val share: (() -> Unit)? = null, val openWith: (() -> Unit)? = null, val copy: (() -> Unit)? = null,
  val print: (() -> Unit)? = null, val rename: (() -> Unit)? = null, val move: (() -> Unit)? = null,
  val duplicate: (() -> Unit)? = null, val delete: (() -> Unit)? = null,
  val more: List<FluidViewerInfoAction> = emptyList(),                 // le voci dell'app senza un posto fisso
  val shareItem: FluidShareItem? = null,                               // F8.27: il file per il foglio di condivisione
  val shareItemAtTap: (() -> FluidShareItem?)? = null,                 // F8.49: lo stesso, chiesto solo al tocco
)
// R37 · E-115: la voce dell'app, con l'icona facoltativa che il menu del file disegna come le altre voci con icona.
// `FluidViewerInfoAction(label, onClick)` e `copy`/`component2` della R36 restano; `icon` è il secondo campo.
data class FluidViewerInfoAction(val label: String, val icon: ImageVector? = null, val onClick: () -> Unit)

// engine-ui, F8.27: la riga «Apri nell'app predefinita» per il foglio di condivisione (`ACTION_VIEW`); F8.30: mai l'app
// stessa, e senza altre app l'avviso `noOtherApp`
FluidShareActions.openInDefaultApp(context, title = "Apri nell'app predefinita", noOtherApp = "Nessun'altra app apre questo file"): FluidShareAction

// engine-viewer: le voci che l'engine sa fare dall'indirizzo del file, più quelle dell'app legate al file della pagina
data class FluidViewerFileCommands(rename, move, duplicate, delete: ((FluidViewerFile) -> Unit)? = null,
  more: ((FluidViewerFile) -> List<FluidViewerInfoAction>)? = null, shareableUri: ((FluidViewerFile) -> Uri?)? = null,
  noOtherApp: String = FluidOpenWith.NoOtherAppNotice,  // F8.30: l'avviso di «Apri con…»; di serie, quello delle parole
  outgoing: ((file: FluidViewerFile, exit: FluidViewerExit) -> FluidViewerOutgoing?)? = null,  // F8.49: solo al tocco
  canLeave: (file: FluidViewerFile) -> Boolean = { true })             // F8.49: quali file escono con `outgoing`
class FluidViewerExit { Share, OpenWith, Copy }                        // F8.49; non un enum (regola 3.11)
class FluidViewerOutgoing(val uri: Uri, val clip: ClipData? = null)    // F8.49: ciò che esce
@Composable fun FluidViewerFiles.fileActions(index: Int, commands: FluidViewerFileCommands = FluidViewerFileCommands()): FluidViewerFileActions?

@Composable fun FluidViewerInfoProvider(info: @Composable (Int) -> FluidViewerInfo?, content: @Composable () -> Unit)
```

I contratti (in `FluidViewerContent.kt`, senza librerie):

| forma | che cosa dà l'app o il modulo | preset |
|---|---|---|
| `FluidViewerContent.Image(aspectRatio) { … }` o `Image(painter, descrizione)` | il disegno e il rapporto d'aspetto | `FluidImagePreset` |
| `FluidViewerContent.Media(session, sampleVideo, videoSurface, artwork, fileDuration)` | un `FluidMediaSession` (stato, posizione, durata, play, pausa, salto); la superficie video **o** la copertina | `FluidMediaPreset` (video se c'è la superficie, audio se no) |
| `FluidViewerContent.Pages(source)` | un `FluidPageSource`: conteggio, misura, resa sospendibile di una pagina; dalla seconda ondata anche il foglio di ogni pagina (`sheet(i)` → `FluidPageSheet`: misura in punti, margini, colore della carta) e un conteggio che cresce mentre il documento si impagina (`countFinal`) | `FluidPagesPreset` |
| `FluidViewerContent.Text(source)` | un `FluidTextSource` (righe a pezzi, lingua); `FluidStyledTextSource` per i colori | `FluidTextPreset` |
| `FluidViewerContent.Grid(source)` | un `FluidGridSource`: i fogli (`FluidGridSheet`: righe, colonne, bloccate, larghezze, unioni `FluidGridRange`, colore della scheda) e le celle a blocchi (`FluidGridCell` con `FluidGridStyle` e `FluidGridBorders`) | `FluidGridPreset` |
| `FluidViewerContent.Custom(background, find, actions, firstFrameReady) { … }` | la pagina del modulo (`FluidViewerCustomScope`: `chromeVisible`, `finding`, `active`, `contentPadding`), il fondo (`FluidViewerBackground.Theme` o `Black`), «Trova» (`FluidViewerFind`), le azioni della barra | `FluidCustomPreset` |
| `FluidViewerContent.Unknown(info, openWith, share)` | `FluidFileInfo` (nome, MIME, dimensione, `FluidFileKind`) e le due azioni | `FluidUnknownPreset` |

`FluidViewerContent` è un'interfaccia aperta: un `renderContent` proprio può disegnare un'altra forma, e chiamare i preset di serie per le altre (sono pubblici). `Grid` e `Custom` sono di F6C.8: il contratto non era ancora uscito in una versione, quindi aggiungerle non ha rotto nessuno.

## Il telaio

- **La rotta.** `fluidFileViewerRoute` registra la destinazione con lo zoom dalla miniatura (la molla critica a 0,355 s di F5B.3) e la chiusura in giù. La voce ricorda la pagina ferma: dopo uno sfoglio la chiusura torna nella miniatura del file raggiunto, e dopo la ricreazione si riparte da lì. Un collegamento (`navDeepLink`) apre senza miniatura; `initial` lo risolve in un indice (anche da un ID di file). Se la miniatura è sparita (una griglia filtrata), l'uscita è quella senza sorgente. Una lista ancora vuota (i file arrivano dopo il collegamento) mostra «Nessun file» e tiene l'indice.
- **La chrome.** In alto indietro, il nome del file **senza estensione** con «⌄» (apre il menu del file, F6C.19), «2 di 5» sotto (per un PDF le pagine, vedi sotto) e il tasto «i»; in basso «•••» con le azioni del tipo, la capsula con l'azione principale del tipo e condividi, più gli strumenti e i comandi del preset («Trova», «A capo»). **Un tocco sul file** la ritira e un altro la riporta, con la grammatica della barra che si ritira di R5 V5: titolo e tasti si sfocano e svaniscono in 200 ms, tornano nitidi in 350 ms (`ViewerChromeMotion`, fiducia media, analogia). Con loro si nascondono e tornano le barre di sistema; all'uscita tornano come erano. Il contenuto non si sposta. TalkBack ha l'azione «Mostra controlli».
- **I gesti.** A scala 1 il dito di lato è del pager e quello in giù della chiusura; lo zoom (foto e video) arriva a 4×, il doppio tocco a 2,5×, e da ingrandito il dito sposta il file fino al bordo, poi passa al pager. La chiusura col dito è quella di F6B.5a: oltre 110 dp o con una spinta, verso la miniatura; un'inversione annulla. Il pizzico che stringe a scala minima chiude come in Gallery-2 (rilascio a scala ≤ 0,85, lancio ≥ 1,6 al secondo). Un preset che scorre (testo, pagine, griglia) o un comando (lo scrubber) tiene il suo dito. Una pagina `Custom` nera (un modello 3D) non è zoomata dal telaio e tiene i suoi gesti.
- **Gli strumenti.** Scelto uno strumento, il corpo passa al compositore dell'app e la barra in basso diventa la sua: i suoi `actions` e «Fine», nella stessa capsula (il meccanismo della sostituzione di F6B.1 e F6B.2). Indietro chiude prima lo strumento; l'`id` stabile lo riapre dopo la ricreazione. Dalla F8.15 «Fine» chiama `onDone` dello strumento (lo strumento conferma: l'editor delle foto dà la ricetta), indietro no (chiude senza confermare); il primo strumento vero è «Modifica» di `engine-editor`. Uno strumento si può dichiarare solo per certe pagine: `tools` si legge in composizione, e può guardare la pagina ferma (`onPageChange`).
- **Il veto e lo strumento in mano all'app** (4.0, R37 · E-107, Pampa Archive). `tool(…, onCloseRequest = { index, reason -> … })` riceve il perché (`FluidViewerToolCloseReason.Done` da «Fine», `Back` da Indietro, compreso il gesto predittivo) e risponde se lo strumento può chiudersi: con `false` resta aperto e con «Fine» `onDone` non parte (parte solo se la chiusura è accettata); con `true`, o senza `onCloseRequest`, si chiude come prima. `rememberFluidViewerToolState(onToolDismissed = { id, reason -> … })` passato a `FluidFileViewer(toolState = …)` (anche nella forma col foglio) dà all'app lo strumento aperto (`selected`), `select(id)` e `close()`: la chiusura dall'app non chiede il veto e non manda un Indietro al dispatcher (gli altri gestori non se ne accorgono). **La regola dell'avviso** (revisione della R37, terzo giro): l'avviso e lo stato coincidono sempre. Se parte `onToolDismissed(id, Forced)` la selezione è vuota, anche quella salvata; se la selezione resta, al ritorno del **suo** visore lo strumento si riapre e nessun avviso è partito. **`Forced` parte solo col visore in composizione**, che chiude lui lo strumento senza chiedere il veto: la lista vuota (`count == 0` con lo strumento già aperto su un file), il file sotto lo strumento sparito (il visore è passato a un altro file perché la lista si è accorciata), lo strumento che l'app non offre più, l'attività che **finisce** davvero. **Il visore che esce dalla composizione non avvisa** e la selezione resta: coperto da due o più pagine (l'host tiene composte la pagina in cima e quella subito sotto, quindi con `lista → visore → A → B` il visore esce, con `lista → visore → A` no), la sua pagina tolta, il foglio chiuso, la scheda cambiata con `saveState`, l'attività rifatta (cambio di configurazione, o il sistema che la distrugge e la rifà dallo stato salvato). Se il suo visore torna (la stessa pagina, anche dopo `restoreState` o una rotazione), lo strumento si riapre come nella R36. **Mai uno strumento nel visore sbagliato**: la selezione ricorda di quale visore è (un'identità del visore, salvata con lui e con lo stato); un visore **diverso** che compone con lo stesso stato la trova scaduta, la svuota e manda `Forced` allora, in ritardo, una volta, prima di mostrare qualcosa. Un visore composto in anticipo (la pagina preparata di un host, `precomposePage`) non è in scena: non prende né fa scadere la selezione e non mostra lo strumento finché non è promosso. Una pagina tolta e rimessa con la stessa chiave è una visita nuova (perde lo stato salvato, anche dopo una rotazione): il suo visore è un altro. **Il limite**: se la pagina del visore viene tolta mentre è coperta, l'avviso arriva la prossima volta che un visore usa lo stesso stato, oppure mai (la selezione vecchia resta, ma non si vede). **L'identità del visore dipende dal posto nel codice** (è salvata dove il visore è composto): un'app che mette il visore in rami diversi secondo la larghezza della finestra, a una rotazione che cambia ramo ha un altro visore, e lo strumento si chiude con `Forced`. Tenete il visore nello stesso posto e cambiate intorno a lui. Dopo una rotazione il controllo del «file sparito» riparte dal file in vista (quello su cui lo strumento si era aperto non si salva). **Dove tenerlo**: `rememberFluidViewerToolState` **dentro la pagina del visore**, accanto a `FluidFileViewer`, a meno che l'app non debba chiamare `close()` o `select()` da fuori: lì nasce e muore con la sua pagina. Uno stato per visore. `onToolDismissed` riceve anche `Done` e `Back` delle chiusure accettate, non quelle fatte con `close()`; `close()` vuota anche la selezione già salvata. Un file tolto **prima** di quello aperto non si vede dal visore (la posizione resta la stessa): l'app, che lo sa, chiude lo strumento con `close()`. Una lista ancora vuota prima di aprire niente (un collegamento, la ricreazione) non chiude lo strumento ripreso. **Senza `toolState`** (la forma della R36) lo strumento fa come nella R36: si chiude solo quando non è più offerto; il file sotto lo strumento che sparisce lo lascia aperto sul file che va al suo posto, la lista vuota lo nasconde senza chiuderlo, e con la ricetta delle schede torna aperto. Il primo e il secondo giro della revisione decidevano «per sempre» quando il visore usciva e avvisavano allora (con le attese sulle pagine parcheggiate degli host): un avviso doppio, uno dopo `close()`, uno perso con una rotazione o un host annidato rifatto; la regola di adesso li sostituisce. Prove `R37E107ViewerToolVetoTest`, `R37E107ViewerToolSceneTest`, `R37E107ViewerToolRecreateTest` e `R37E107ViewerToolOwnerTest` (sample).
- **La scheda nascosta tiene lo strumento** (4.0, R37.1 · E-134, Pampa Archive). Dentro una scheda nascosta di `FluidTabPages` (un `FluidNavHost` per scheda) il visore tiene composto lo strumento aperto: tornando sulla scheda l'editor dell'app ritrova scorrimento, tastiera, cronologia e cursore. Intanto non decide niente: non prende la selezione, non la fa scadere, non avvisa e non chiude (i casi forzati si guardano al ritorno), e la sua capsula non prende la tab bar della scheda in vista. Solo il visore composto in anticipo da un host (`precomposePage`) non mostra lo strumento finché non è promosso, come nella R37. La R37 trattava la scheda nascosta come una pagina preparata, e lo strumento usciva di scena a ogni cambio di scheda. Prova `R371E134TabViewerToolTest` (sample).
- **L'Indietro del visore resta al suo posto** (4.0, R37.1 · E-135, Pampa Archive). Il gestore del visore (strumento o pannello info aperti) entra nella fila quando è composto e si accende col ciclo di vita, come i `BackHandler` di androidx 1.13: un `BackHandler` composto dopo di lui (l'editor in testa al corpo dello strumento, che chiede «Salvare le modifiche?») resta prima di lui anche dopo un cambio di scheda, una pagina sopra e via, l'app in sottofondo, o con il visore e lo strumento aperti mentre la loro scheda era nascosta. Fino alla R37.1 entrava a `START` e rientrava in cima a ogni avvio, e chiudeva lo strumento senza domanda. Dal primo fotogramma del ritorno su una scheda l'ordine è gestori della pagina → host → chrome ([`pagine-back-e-barra.md`](pagine-back-e-barra.md)). Prove `R371E135TabBackFirstFramesTest` e `R371HiddenTabViewerReviewTest` (sample).
- **Uno stato per visore, a maggior ragione con le schede** (R37.1). Con le schede tenute vive il visore di una scheda nascosta resta composto col suo strumento: se due schede danno lo **stesso** `toolState` ai loro visori, il visore della scheda davanti trova scaduta la selezione dell'altro e la chiude con `Forced`, e lo strumento della scheda nascosta si perde. Ogni visore il suo `rememberFluidViewerToolState`, nella sua pagina.
- **Lo sfondo** viene dal tipo: nero per `Image` e per i video, il `surface` del tema per il resto; una `Custom` lo dichiara. La chrome sul nero usa la variante scura della palette.
- **La chrome sopra un file chiaro** (F7.33). Barra in alto, tasti e fila in basso sono vetri piccoli e girano col file che hanno sotto, come le barre di Foto e di Safari in iOS 26: sopra la carta bianca di una foto o di una pagina il vetro passa al chiaro e titolo, sottotitolo e simboli al nero, anche in tema scuro e anche sulla chrome del nero delle foto. Il cambio è quello di ogni vetro piccolo (le soglie 0,45 e 0,62 con la permanenza di 1 s, il giro coi tempi di Apple, inchiostro pieno a 700 ms dalla F7.33b; scheda [`vetro.md`](vetro.md), «Il vetro che si adatta»). La riga di «Leggi testo» (azione rapida, «Testo», «Copia tutto», il tasto) è un gruppo solo e gira tutta insieme (F7.33b); a cavallo fra la carta e il tavolo di una foto resta del tema, scura in tema scuro e chiara in tema chiaro, con ogni comando leggibile (F7.33c). **Lo zoom avvisa la sonda**: il pizzico, il doppio tocco e lo spostamento cambiano solo lo strato del file, e il telaio lo dice alla sorgente a ogni passo; prima la barra restava sulla lettura di prima dello zoom (il nero sopra la foto). Il menu della selezione di «Leggi testo» gira come loro. **L'ora e le icone di sistema seguono la barra** (F7.33f, D6 di Alessio: B): scure sopra un file chiaro (la carta di una foto, una pagina bianca, anche in tema scuro), chiare sopra una foto scura, del tema dell'app quando la barra sta a cavallo; cambiano una volta per giro, quando il titolo della barra è trasparente, con la stessa sonda (anche la rilettura di F7.33e). Prima della prima lettura e senza la sonda (sotto Android 13, `Classic`) il lato di partenza di sempre (chiare sulle foto, del tema sul resto); fra due letture (lo zoom della rotta, un indietro annullato) l'ultima decisione. Vale per la barra del visore e per quella dell'host di una rotta. Le scrive il tema che governa la finestra: il visore copre la richiesta della schermata sotto (`FluidStatusBarSide.cover`) e all'uscita, con l'indietro, la chiusura o il gesto, torna lei; una rotazione o un cambio di tema col visore aperto non le rimettono del tema. **Lo stesso vale per la maniglia dei gesti** (R5, `review/R5/w2/opus.md` 6): il visore copre anche la barra di navigazione nel tema (`FluidStatusBarSide.coverNavigation`), così dopo una rotazione sopra una foto nera la maniglia resta chiara, anche nel foglio; prima il tema rimetteva la sua, scura sul nero. Senza un `FluidTheme` che governa la finestra il visore le scrive e le rimette da sé. Prove: `F7p33fStatusBarTest` (sample).
- **La fila in basso sta in fondo** (F6C.20). «•••», la capsula al centro e condividi hanno il fondo del vetro a **28 dp** dal fondo dello schermo, o 4 dp sopra la barra di navigazione se è più alta: la stessa misura della barra in basso delle pagine (`FluidBottomBarPlacement.ScreenEdgeDistance`, F6B.15; Quick Look di iOS 26: 28 pt). Lo spazio di una tab bar che l'app dichiara (`LocalFluidBottomInset`, `ProvideFluidChrome`) alza la fila sopra di lei, come per un'app che ha davvero una tab bar sotto il visore; ogni preset (pagine, foglio, audio, video, `Custom` con `contentPadding`) finisce sopra la stessa riga. **Un'app che nasconde la tab bar sopra il visore dichiara zero** in quel sottoalbero (`CompositionLocalProvider(LocalFluidBottomInset provides 0.dp)`, o `ProvideFluidChrome` con zero; la galleria: `galleryShowsTabBar`), altrimenti la fila resta ~86 dp sopra il fondo, sopra una tab bar che non c'è.

## Il foglio (F8.27)

Il modo di serie per aprire un file, come Quick Look in Mail di iOS 26 (scelta di Alessio del 28/11/2026): un foglio che
sale dal basso fino sotto la barra di stato, col visore dentro. Si chiede con la forma del visore che ha la sua chiusura:

```kotlin
var aperto by rememberSaveable { mutableStateOf<Int?>(null) }
// la riga di un allegato: onClick = { aperto = i }
aperto?.let { i ->
  val files = rememberFluidViewerFiles(allegati)                       // engine-viewer
  FluidViewerInfoProvider(info = { p -> files.document(p)?.let { FluidViewerInfo(it.file.info) } }) {
    FluidFileViewer(count = files.count, initial = i, content = files::content,
      fileActions = { p -> files.fileActions(p) },                      // dà anche `shareItem`: il tasto di condivisione
      onDismissRequest = { aperto = null })                             // arriva a uscita finita
  }
}
```

- **La forma.** È `FluidGlassSheet` al detent `Large` in una variante «pagina» (interna: `FluidGlassPageSheet`): le stesse
  molle, la stessa chiusura col dito (oltre 110 dp o con un colpo oltre 900 dp/s), il back predittivo; ma **niente
  vetro e niente scena a tutto schermo** (il visore è opaco e dipinge il suo fondo: nero per foto e video, del tema per
  il resto), niente maniglia, **a tutta larghezza** anche sul tablet, il contenuto fino al fondo dello schermo (la barra
  di navigazione è del visore). Gli angoli in alto sono quelli dei fogli (38 dp continui).
- **La pagina dietro** resta dov'è e si scurisce col velo dei fogli (23% sul chiaro, 31% sullo scuro), **in proporzione a
  quanto il foglio è in scena**: cresce con la salita come quella di Apple (WWDC25 284, f25409–f25417: 0 → 22,5% mentre il
  foglio sale), si schiarisce sotto il dito che lo tira giù, se ne va con l'uscita. La barra di stato resta dell'app,
  sopra la pagina scurita: il visore nel foglio governa solo la barra di navigazione. È la scelta di Apple (F7.33f): nel
  foglio «Sposta» di Mail di iOS 26 (WWDC25 284, f25405–f25425) la pagina dietro non si sposta e l'ora resta quella
  dell'app, nera sul chiaro scurito, per tutta la salita; sopra il foglio non c'è il file, e la pagina scurita (23% e 31%)
  tiene leggibile l'inchiostro del suo lato. L'ora segue il file solo nel visore a schermo intero, come Quick Look.
- **La chrome.** In alto a sinistra **la X** (`close` della toolbar, «Chiudi»), il nome del file con «⌄» al centro, **a
  destra condividi** (`FluidIcons.IosShare`): apre `FluidShareSheet` **dentro il foglio**, che sale dal basso (M1; il tasto
  resta al suo posto), col file di `FluidViewerFileActions.shareItem` e una riga in più, «Apri nell'app predefinita»
  (`FluidShareActions.openInDefaultApp`). **Il «Condividi» dell'app vince** (R5, `review/R5/w2/sol.md` W2-S1): quello che
  l'app mette nella fila in basso sale in alto e apre il suo, e con `engine-viewer` un `share` dato a
  `rememberFluidViewerFiles` toglie lo `shareItem` di serie (prima il foglio apriva sempre quello dell'engine col file di
  partenza, e una copia preparata dall'app, per esempio senza posizione, non partiva mai). Senza `shareItem` il tasto usa
  `FluidViewerFileActions.share`. In basso **«i» prende il posto di condividi**, a destra della
  fila; «•••», la capsula del tipo, gli strumenti, «Leggi testo» restano dov'erano. Il menu del nome non ripete
  «Condividi». La barra in cima comincia 14 dp sotto il bordo del foglio (`ViewerSheetChromeTop`, a occhio), per ogni
  tipo di file.
- **I gesti non si pestano.** Il dito in giù chiude il foglio solo quando il contenuto non lo vuole: una foto a 1× (a
  foto ingrandita il dito la sposta, e il pizzico è della foto), un documento o un testo **in cima** (scorsi, il dito li
  riporta su, e il foglio scende solo col resto del gesto, come una lista in un foglio di iOS), **nessun pannello info
  aperto** e nessuno strumento. Di lato si sfoglia; il dito in su apre il pannello info, come prima. Il pizzico che
  chiude di Gallery-2 è della rotta e della sovrapposizione, non del foglio. Col pannello info o uno strumento aperti il
  visore **tiene il foglio** (`ViewerSheetScope.holds`, letto dal foglio pagina come `FluidSheetSpec.held`): il pannello
  a metà lascia libera la foto sopra di sé, e senza questo il dito in giù su quella foto arrivava al foglio e lo
  chiudeva (la prova rossa di F8.27). Come la rotta, che col pannello aperto non si chiude dal dito.
- **I modali del visore stanno dentro il foglio**: il menu del nome, il pannello info, il foglio di condivisione hanno
  un host loro, e il loro vetro campiona il file, non la pagina scurita sotto. Il foglio di condivisione aperto **resta
  aperto quando Android rifà la pagina** (una rotazione, il tema: F8.27b, trovato da F8.29b): il visore salva il suo
  «aperto» (`rememberSaveable(index)`), e l'oggetto da condividere torna da sé dalle azioni del file. Serve che l'app
  tenga il file aperto con `rememberSaveable`, come per il foglio del visore (lo stato dei modali si salva da F8.29).
- **Il nome per TalkBack** (R5, `review/R5/w2/opus.md` 9): il riquadro del foglio si chiama col nome del file della
  pagina, senza estensione come il titolo («Lancio», «riepilogo spese €»), come Quick Look; «File» solo finché il nome
  non c'è. Il visore lo scrive dopo la composizione e solo quando cambia: la nascita del foglio non si rifà
  (`R5c1ViewerSheetTest`).
- **Chiudere.** La X, il back (dopo il pannello e lo strumento, come prima) e il dito fanno uscire il foglio; lasciato
  andare verso il basso, il foglio **parte alla velocità del dito** (non si ferma sotto il dito ad aspettare la molla
  d'uscita) e la molla d'uscita dei fogli lo porta **da dove l'ha lasciato il dito** al fondo
  (`fluidPageSheetTranslation`), in ≈250 ms come il ritorno con la X. Le due corse non si sommano: sommate, il foglio
  usciva in tre fotogrammi (la trappola di F8.27, rossa in `F8p27PageSheetTest`). `onDismissRequest` arriva **a uscita
  finita**: l'app può togliere il visore dalla composizione quando lo riceve, senza tagliare l'uscita.
- **I tasti agli angoli** (richiesta di Alessio del 28/11: «il tasto attuale di Fluid Weather» esce dallo schermo). Un
  tasto di vetro **a sé** premuto cresce (il tondo del 35%) e va verso il dito (fino alla R8 fino a tre quarti del suo
  lato, `DriftReach`, F7.23; dalla M2 come l'engine 3, che si allunga verso il dito più di quanto si sposti): a 16 dp dal
  bordo, tirato verso l'angolo per 200 dp, ne esce di qualche dp, tagliato dal foglio o dallo schermo. Un tasto **fuso** in una barra (la X, condividi, la fila in basso del visore) va verso il dito al più di
  un quarto di lato (`FusedDriftReach`), ma si allunga verso il dito: tirato **di lato**, verso il bordo, ne esce di
  ≈16 dp («i» e il tasto a sinistra della fila in basso, misurati); tirato in diagonale verso l'angolo resta dentro di
  poco (≈2,5 dp sull'arco in alto). Nel foglio il gel **resta intero** in tutti i casi: segue il dito finché c'è
  posto, poi si posa sul bordo e si schiaccia contro di lui, e cresce verso l'interno se serve, anche dentro gli angoli
  arrotondati del foglio. È la tenuta ai bordi di tutti i tasti (F7.35, F7.35b, `controlli.md`, «Ai bordi»): il foglio
  dichiara il suo ritaglio (`fluidPressClip` in `FluidGlassModalSheet`) e la pressione comune ci tiene dentro il vetro.
  Fino all'unione R8 il foglio del visore aveva un contenimento suo (F8.27, `LocalFluidPressBounds`), tolto perché
  superfluo.
- **Con la tastiera su** (un allegato toccato nel composer di Aria, in una mail che si scrive: M1b, R5 W2 Opus 1, scelta
  del 29/11) **la tastiera si chiude e il foglio sale a tutta altezza**, come Quick Look su iPhone. Il fuoco lascia il
  campo (l'host lo porta nel modale) e il foglio chiede di chiudere la tastiera; il foglio pagina non si accorcia fino a
  lei (prima si fermava sopra la tastiera, e mentre lei scendeva il visore si rimisurava a ogni fotogramma). «Trova» nel
  testo e nel PDF tiene la tastiera da sé, come nella rotta. Chiuso il foglio, la tastiera torna toccando il campo.
- **Dopo una rotazione** in un'app che si ricrea (PampAI, Pampa Mail: niente `configChanges`) il foglio è già al suo posto,
  col velo, senza rifare la salita (M1b, R5 W2 Opus 2), e così il foglio di condivisione aperto dentro di lui.
- **Senza un host dei modali** il foglio non si può aprire: il visore torna alla sovrapposizione.
- **Le prestazioni.** Il foglio non registra sorgenti di vetro: il visore ha la sua, come nella rotta. Il velo della
  pagina è il colore dello scrim dei fogli, letto nel disegno.
- **La nascita (F8.27b).** Il lavoro caro (comporre e misurare il visore, 29–35 ms sul Tab S9 con la bench) sta tutto
  nel fotogramma in cui il foglio nasce, **sotto lo schermo**; la molla parte nel fotogramma dopo, e la salita entra dal
  fondo con fotogrammi leggeri. Due cose lo tengono vero: l'host sa che è un foglio pagina **prima** di comporlo
  (`FluidGlassModalEntry.pageSheet`, scritto dal portale), quindi il primo fotogramma lo compone già senza vetro, maniglia
  e inchiostro del vetro, e il primo della salita non butta via il contenuto per ricomporlo fuori dal vetro (prima: 3,5
  ms di composizione e 9–10 di misura proprio lì); e il foglio non si disegna mai in uno strato suo grande quanto lo
  schermo (prima di F8.27b: `drawLayer [graphicsLayer] 1080 × 2245`, 17–22 ms di RenderThread nei primi fotogrammi
  visibili). Da M1b sale **opaco** (R5 W2 Opus 8): con l'opacità a ogni disegno (`CompositingStrategy.ModulateAlpha`) nel
  primo quarto della salita il fondo del foglio e quello del visore sfumavano ognuno per conto suo, e la striscia in cima
  era più scura (175 → 130 in chiaro), la X e il nome più tenui (242 → 163). L'uscita sfuma ancora nell'ultimo quarto,
  con l'opacità a ogni disegno. Il primo fotogramma resta caro (39–47 ms al filo principale sul Tab S9 con lo streaming):
  M1b l'ha misurato al PC (`M1bSheetsTest`) e non l'ha spezzato; cosa servirebbe è nel suo rapporto
  (`sessioni/movimento/m1b/rapporto.md`). Le prove: `F8p27bSheetBirthTest`, `M1bSheetsTest`.

Le chiamate dell'engine che aprono un file usano il foglio: l'**allegato di una mail** (`.eml`, la famiglia dati), il
**file dentro un archivio** (prima in una finestra a sé). Da R5 (`review/R5/w2`, Sol W2-S2 e W2-S3, Opus 3 e 5) tutti e due
hanno **condividi in alto a destra**, col file col suo nome («riepilogo spese €.csv», non la copia in cache) e con lui
«Apri nell'app predefinita» e «Salva in File»; la copia per l'altra app la fa il foglio di condivisione nella sua cartella,
quindi resta anche dopo che l'anteprima si chiude. E **restano aperti quando Android rifà l'attività**: la mail salva quale
allegato è aperto, l'archivio l'ordinale e il percorso della voce, e lo riaprono fuori dal thread UI; il foglio è nella chiave
dell'allegato, non del documento, e ritrova il suo stato. Una voce protetta da password non si riapre da sola (la password
non si salva). Gli allegati del composer nelle scene «Messaggio» e «Aria»
della galleria («Messaggio» da F8.27b: prima il tocco sull'allegato lo toglieva). Restano con lo zoom la griglia dello sfoglia-file (`FluidFileBrowser`), il selettore delle foto di
`engine-media` e la galleria «Visori» (una griglia di tessere).

**Contro Apple, fase per fase** (rapporto di F8.27, `sessioni/f8-27/rapporto.md`; le clip di F6D.0):

| fase | Apple (iOS 26) | il foglio |
|---|---|---|
| salita | il foglio dal basso al 95% a 200 ms, appena oltre verso 267–300 ms (WWDC25 219, R4 B8); il velo della pagina 0 → 22,5% in ≈270 ms con la salita (284 f25409–f25417) | la molla d'entrata dei fogli (`PopoverOpenY`, 0,74 / 260): 50% a 91 ms, 95% a 191, 99% a 198; il velo segue la corsa fino al 23% |
| assestamento | un superamento appena visibile, fermo verso 400 ms | atterra fermo in cima a 222 ms, senza superarla (`fluidPageSheetTravel`: l'ultimo quinto della corsa rallenta fino a zero; i contenitori non rimbalzano) |
| chiusura col dito | il foglio segue il dito, la pagina si schiarisce; lasciato, esce con la sua velocità | lo stesso: al pixel, il velo con lui; al rilascio parte alla velocità del dito e la molla d'uscita lo porta da lì al fondo in ≈250 ms; chiude oltre 110 dp o con un colpo oltre 900 dp/s |
| ritorno (X) | esce in basso (nessuna misura nostra di Quick Look; il foglio di Apple scende senza rimbalzo, WWDC25 219 f7422–f7434: 70% a 167 ms) | la molla d'uscita dell'host (critica, 420): 60% a 100 ms, 85% a 167, 90% a 190 ms; il velo se ne va con lui |

## Sopra il file: lo slot `overlay` (F9.17)

Il posto di chi sta **sopra il file**, per «Chiedi ad Aria» dentro i visori (la richiesta E-15 di Pampa Archive). È lo
stesso slot di `FluidScreen`: una scatola grande quanto il visore che riceve il fondale del visore (il file) per il suo
vetro. Vale nelle due forme: a tutto schermo e nel foglio (lì chi ci sta è contenuto del foglio, non della pagina sotto).

```kotlin
val aria = rememberFluidAskAriaState()
FluidFileViewer(
  count = files.count, content = files::content, onDismissRequest = { aperto = null },
  // Il posto della goccia: un tasto della barra del visore, con la Perla dentro.
  toolbar = { item("aria", "Chiedi ad Aria", onClick = { aria.onHome() }) { FluidAskAriaHomeMark(aria, announce = false) } },
  overlay = { vetro -> FluidAskAria(state = aria, turn = turn, backdrop = vetro, onSend = { … }) },
)
```

Che cosa fa il visore per chi sta nello slot:

- **Lo spazio in fondo.** La scatola finisce sulla cima della capsula in basso (gli strumenti, «•••», «i») e toglie quel
  tratto dagli inset. Chi si appoggia in fondo con `navigationBarsPadding()` e `imePadding()`, come la superficie di Aria,
  sta così a 8 dp sopra la capsula, e a 8 dp sopra la tastiera quando c'è, senza contare niente due volte. Senza capsula
  (una foto a tutto schermo senza strumenti) la scatola arriva in fondo.
- **Non salta.** Il posto della capsula resta suo anche quando le barre si nascondono al tocco: la superficie non si
  sposta.
- **Il tocco sul file.** Con `FluidViewerFileTouch(enabled) { … }` chi si è aperto sopra il file si richiude al
  **tocco** sul file (il dito che si alza senza essersi spostato), e **quel tocco non nasconde le barre** (né chiude il
  foglio o la rotta): la goccia torna al suo tasto, che resta in vista. Il tocco dopo nasconde le barre, come sempre.
  **Scorrere il file non lo richiude** (F9.16d, seguito, scelta di Alessio del 1° dicembre 2026): le pagine di un PDF, una
  foto ingrandita, lo sfoglio verso un altro file. La regola è una sola in tutto l'engine: Aria si chiude toccando fuori
  o con l'indietro, mai scorrendo. **Nemmeno il pizzico** (R7-C4): un gesto con più dita (ingrandire una foto) è un uso
  del file, e le barre restano; un tocco è solo il gesto rimasto a un dito. Prima si guardava solo il primo dito: fermo
  mentre il secondo allargava, alla sua uscita era un «tocco» e Aria tornava alla goccia. Mentre chi sta sopra è aperto,
  il dito sul file non chiude nemmeno il foglio o la rotta trascinando in giù. `FluidAskAria` la chiama da sé: in un
  visore non serve `fluidAskAriaPage`.
- **Uno strumento prende il file.** Aprire uno strumento del visore fa rientrare chi stava sopra, allo stesso modo.
- **L'indietro.** Un `BackHandler` composto dentro lo slot viene **prima** dello strumento attivo e del visore: con Aria
  aperta il primo indietro la rimpicciolisce, il secondo chiude lo strumento, il terzo il visore (o il foglio). Il
  pannello informazioni, i menu e i fogli aperti sopra restano i primi, come sempre.
- **L'accessorio della pagina** (`FluidViewerPageAccessory`, il tasto di «Leggi testo») si ritira mentre qualcuno tiene il
  file, per non stare sotto la superficie.
- **Sopra una foto lo slot è sul lato scuro**, come le barre del visore: il fondo è nero anche col tema chiaro, e il
  vetro e l'inchiostro di chi ci sta sono quelli dei tasti del visore, non quelli del tema.

Che cosa **non** fa: le file che un tipo di file mette sopra la capsula per conto suo (lo scorritore di un video, le
schede di un foglio di calcolo) restano dove sono, e una superficie aperta le copre finché è aperta. Lo slot non aggiunge
vetro: il vetro è quello di chi ci sta.

## I preset «D · Mix»

Con le informazioni di `FluidViewerInfoProvider`, le pagine di lettura usano le misure della tavola D (F6C.18).
I controlli di vetro sono da 44 dp con margine da 14 dp e la colonna di lettura arriva a 552 dp. In basso
«Altro» (le azioni del tipo, F6C.19), i comandi del tipo e «Condividi» hanno posti distinti. Registra «Condividi» nel
blocco `toolbar` come azione `BottomBar` con l'icona `FluidIcons.IosShare` o `FluidIcons.Share`.
Nel testo le due capsule di lettura e il tondo di condivisione sono al centro, come nella tavola, senza «Altro». Nell'archivio
la lente occupa il posto a destra, «Altro» tiene Ordina, Filtra e Codifica dei nomi, e la condivisione è nel menu del nome.

**La base è A**: il contenuto pulito come Quick Look, sul fondo del tema per documenti, testo, dati, griglia e slide (la carta dei documenti Office resta bianca anche in scuro). **Da C vengono i tocchi, solo dove non c'è niente da leggere:**

- **la tinta del file** su audio, eseguibile, sconosciuto e archivio, **mai** su documenti, testo, dati, griglia, slide. Il colore viene dalla copertina o dall'icona (il colore più frequente di un'immagine ridotta a 8 × 8), oppure dal tono di `FluidFileKind`. Il velo dell'audio e dello sconosciuto usa il 20% per il file e il 16% per i campi in basso (`ViewerMixProfile`). L'avviso e il pannello audio hanno una superficie piena per ogni tema, campionata dalla tavola D. Con «Riduci trasparenza» o col contrasto alto di sistema la tinta e l'alone spariscono;
- **l'alone** della copertina e dell'icona, un'ombra del loro colore;
- **il tasto Play del lettore audio non segue la sonda** (F8.60, E-42 di Pampa Archive): sta sul pannello pieno del lettore, di un colore che si sa, che gli fa da ospite fermo sul lato del tema (come un vetro annidato in un pannello). Niente lettura di cosa c'è sotto la lente, niente giro dell'inchiostro, niente dissolvenza del contenuto, e il glifo ha l'inchiostro del pannello scritto. Sul Tab S9 il tasto era un cerchio di vetro senza glifo;
- **i pannelli di vetro per i comandi**: il lettore audio, i fatti dell'eseguibile in capsule, le cartelle dell'archivio come tessere, l'avviso in vetro ambra;
- **i punti colorati**: il colore di ogni foglio nella capsula delle schede, il tipo di ogni valore nel JSON, la lingua del codice nel sottotitolo.

| tipo | cosa fa il preset (engine) | cosa resta all'app |
|---|---|---|
| **Immagine** | disegna il contenuto; zoom, pager, chiusura del telaio; un'animazione (`fluidAnimatedImage`) parte solo sulla pagina ferma, si ferma lasciandola, col movimento ridotto aspetta l'azione TalkBack «Riproduci animazione»; dietro un'immagine trasparente (`transparent`) la scacchiera chiara (F8.61, sotto) | leggere il file (o `engine-viewer`), i metadati, i tasselli, la foto in movimento |
| **Video** | un solo gruppo di comandi di vetro limpido (`Clear`, M2) sopra il video: il Play al centro compare e sparisce **per lente** (R4 B3: 430 ms in entrata, 470 in uscita), lo scrubber (`FluidScrubber`) col tempo in cifre tabulari; i comandi seguono le barre, senza timer | il player e la sua versione, la superficie (con i suoi comandi spenti), l'autoplay, **cosa fare quando lo si sfoglia via** (sotto), codec, errori, il rilascio |
| **Audio** | copertina da 280 dp con alone (F8.96: si stringe fino a 120 dp quando la finestra è bassa, in orizzontale o col testo grande, perché il lettore resti tutto in vista; sotto, la colonna scorre), titolo e artista, onda di seek da 302 × 44 dp, tempo trascorso e rimanente, play da 68 dp (col glifo Play o Pausa sempre dell'inchiostro del pannello e il nome «Riproduci»/«Pausa» per TalkBack, F8.60), salti e capitolo corrente. La durata si chiede **prima di Play** con `FluidMediaDurationLoader`; se la sessione non la sa, si legge dal file (`fileDuration`, F8.96: i metadati, senza far partire niente), e quella della sessione vince appena c'è. Senza copertina si disegna quella generata dal tema | player e copertina, forma d'onda, capitoli, `audioFormat` e `audioOutput` in `FluidViewerInfo`. Con `FluidAudioSpeed` si può cambiare la velocità. Configura i salti con `FluidMediaPresetStrings`, 15 s nella galleria e 10 s di serie |
| **Documento a pagine** | le pagine in colonna a tutta larghezza (l'ultima finisce sopra la capsula in basso, anche con una tab bar nell'app), pizzico fino a 4× sulla colonna intera, **ancorato al punto sotto le dita** come in File di iOS (R6-C1b: due dita sono dello zoom prima della lista, del testo, del pager dei file e del foglio; le due dita spostano anche la pagina), una capsula «2 di 6» che apre le miniature (le colonne dipendono solo dalla larghezza dello schermo, non dall'altezza del foglio: R6-C1b) (non con una pagina sola: «1 pagina» sotto il nome basta, come Quick Look, R5 `review/R5/w2/opus.md` 10, scelta di Alessio), «Trova» in basso se l'app dà la ricerca (`searchPages` del pannello); anteprime leggere mentre si scorre (lato lungo 384 px), nitide da fermo (2048 px), una cache di sei bitmap; F8.18: da 12 pagine la **barra di scorrimento di tutto il documento** con «Pagina 1234 di 5000», e il bilancio automatico (sotto) | la sorgente delle pagine (o `FluidPdfPageSource` di `engine-viewer`, o Office) e la ricerca |
| **Testo e codice** | monospazio e numeri di riga, lettura a pezzi da 400 righe, il punto della lingua, «a capo» (di serie sì per il testo, no per il codice), «Trova» di F6B.6 nel file intero, sopra la tastiera e sotto la barra in alto; i colori dei ruoli col tema; «Riprova» e il file vuoto | le righe e la lingua (o `FluidTextDocument` di `engine-viewer`, che riconosce il charset e colora 19 lingue) |
| **Griglia** | celle a blocchi (64 × 32, ne tiene 48), righe e colonne bloccate, celle unite, schede con il punto del colore del foglio. Le schede stanno nella capsula centrale quando entrano. Con testi grandi o molte schede scorrono in una riga sopra la barra. A fine scorrimento l'ultima riga si legge intera, lo zoom va da ½ a 4× e il pager prende il gesto ai bordi | il libro di lavoro (Office) o la tabella (CSV dei dati) |
| **Pagina del modulo** (`Custom`) | la chrome, «Trova» se la pagina lo dichiara, lo spazio fra le barre (`contentPadding`), le azioni nella barra in basso; l'ultimo preset che registra la barra vince (una mail che apre un allegato la riprende quando si chiude) | tutto il resto: la pagina la disegna il modulo con i componenti pubblici dell'engine |
| **Sconosciuto ed eseguibile** | icona da 136 dp con alone, il nome con l'estensione vera, tipo, peso e data se nota. Fatti in capsule da 26 dp, «Apri con…» e «Condividi» in tasti da 46 dp. Il tasto pieno ha testo bianco in grassetto e il suo riempimento mantiene almeno 4,5:1. L'APK con icona usa lo stesso lettore delle miniature di F6C.17. L'avviso è crema in chiaro e ambra scura in scuro. «Mostra i primi byte» compare se l'app passa `firstBytes` | il permesso di leggere il file, eventualmente `modifiedAtMillis` in `FluidViewerFile` o `FluidFileInfo`, e le azioni per aprire e condividere |

Il contatore da 34 dp apre le miniature dei documenti. `officeInfo()` attiva «Trova» sui documenti Word,
ODT e RTF e fornisce il sottotitolo del formato. PPTX e ODP hanno «Presenta», che apre le slide a schermo
pieno. Il codice mette il punto della lingua e il numero di righe nel sottotitolo e offre «Aa», a capo e ricerca.
L'albero JSON ha righe da 33 dp e la capsula «Albero | Testo». L'archivio aggiunge la ricerca per percorso. Il
comando «Estrai tutto» usa il callback di destinazione configurato dall'app in `FluidArchiveFamily`; con `onExtract`
(F8.33) in «•••» c'è anche «Seleziona»: il tocco su una riga la sceglie (il segno a sinistra, le voci che non si
estraggono attenuate), in basso «Fine» ed «Estrai 3 voci», sotto lo stato «3 voci selezionate · 4,2 MB», e il back esce
prima dalla selezione. La selezione sopravvive alla pagina ricreata se il file è lo stesso (la sua impronta), se no
cade e la pagina lo dice; un RAR protetto dice «Questo archivio RAR protetto non si apre qui»
([`../moduli/viewer-famiglie.md`](../moduli/viewer-famiglie.md), «Archivi riapribili e voci scelte»). Le righe
visibili usano le anteprime di immagini e PDF per gli archivi di dimensione contenuta. Le altre voci hanno
un'icona colorata per tipo. Il peso compresso e quello estratto condividono l'unità quando è la stessa.

Le misure della colonna (fino a 552 dp), della copertina e dell'icona stanno in `ViewerMixProfile` (`FluidViewerInfo.kt`), scelte a occhio il 22 novembre 2026.

### Il video che si sfoglia via

Il telaio non comanda il player: dice al contenuto se la sua pagina è quella ferma. Dentro la superficie video (o nella copertina, o in un `renderContent`) `currentFluidViewerPageActive()` è vero sulla pagina ferma e falso sulle vicine e quando la si lascia. Fermarsi è la regola di Gallery-2; **riprendere al ritorno è una scelta dell'app**. La galleria «Visori» lo fa così, insieme al ciclo di vita dell'attività:

```kotlin
@Composable
fun FollowPage(player: Player, resume: Boolean, memory: Memory) {
  val active = currentFluidViewerPageActive()
  LifecycleResumeEffect(active) {
    if (active && (memory.first || resume && memory.wasPlaying)) player.play()
    memory.first = false
    onPauseOrDispose { if (active) { memory.wasPlaying = player.playWhenReady; player.pause() } }
  }
}
// FluidViewerContent.Media(session, sampleVideo = true, videoSurface = { FollowPage(...); FluidMedia3Video(session) })
```

### La trasparenza: la scacchiera chiara (F8.61, E-46 di Pampa Archive)

Un PNG con la trasparenza e una scritta scura (`immagini/png-trasparente.png` del corpus dell'archivio) sul nero delle
foto non si leggeva. `FluidViewerContent.Image(…, transparent = true)` dice che l'immagine ha il canale alfa, e il telaio
le disegna dietro **una scacchiera chiara**: quadretti di 8 dp bianchi e grigio chiaro (`#FFFFFF`, `#E3E3E3`), **solo
dentro i bordi dell'immagine** e nello strato dello zoom (si ingrandisce con lei); fuori resta il nero delle foto. È la
stessa in tutti e due i temi: una scacchiera scura nasconderebbe di nuovo la scritta scura.

- **Chi lo dice.** `engine-viewer` da solo: `FluidDecodedImage.transparent` è il canale alfa della bitmap (un PNG RGBA,
  una WebP con l'alfa sì; un JPEG no), e un'animazione conta come trasparente. `engine-viewer-graphics`: ogni SVG, e le
  bitmap della famiglia (HEIC, AVIF, RAW, PSD) col loro `hasAlpha`. «Leggi testo» lo porta con sé. Un'app che disegna da
  sé le sue foto passa `transparent` quando lo sa (`FluidViewerContent.Image(ratio, transparent = true) { … }`,
  `fluidAnimatedImage(…, transparent = true)`); di serie è falso, e il visore resta com'era.
- **Perché così e non come Foto.** Foto e Quick Look di Apple non disegnano una scacchiera: mettono l'immagine sul fondo
  della pagina, bianco nel tema chiaro. Qui il visore delle foto è nero anche nel tema chiaro (come la galleria del
  telefono), quindi un fondo chiaro serve comunque; la scacchiera, come negli editor di immagini, dice in più «qui è
  trasparente» e non «qui è bianco».
- **Nelle miniature no.** La tessera di una griglia ha già il fondo del tema (chiaro nel tema chiaro), e una scacchiera
  a quella misura è solo rumore.

Prova: `F8p61TransparentImageTest` (`engine-viewer`): il PNG del corpus, la zona trasparente in alto a destra chiara e
il nero fuori dall'immagine.

## Il titolo e il menu del file (F6C.19)

Come in File e in Quick Look di iOS 26 (il fermo `ql-pdf-menu.png` e la tavola «D · Mix»), il titolo del visore è **il
nome del file senza estensione con «⌄»** (`opm71 ⌄` per `opm71.pdf`; resta intero un nome come `.gitignore`), e apre
**il menu del file**. È il titolo selettore di F6B.11 ([`toolbar.md`](toolbar.md), `title(…, menu = { … })`): il piccolo
disco con la freccia accanto al nome, il menu che nasce dal disco e ci rientra, il bersaglio di almeno 48 dp che
comprende il disco, e per TalkBack un «elenco a discesa» col nome del file e l'azione «Mostra le azioni del file».
«2 di 5» (o la lingua del codice, il formato di un documento) resta sotto il nome. **Un file solo non dice «1 di 1»**,
per tutti i tipi: né sotto il nome, né nel titolo, né per TalkBack, e senza altro da dire la seconda riga non c'è.
**Per un PDF** sotto il nome ci sono solo le pagine («6 pagine», `FluidViewerStrings.pages`; al singolare «1 pagina», come «1 riga» e «1 foglio» di `lines` e `sheets` da R5): la pagina che si legge sta
nella capsula in basso, e in una raccolta la posizione la dice TalkBack (R4, scelte di Alessio del 27/11/2026). Coi
caratteri grandi il titolo sta su una riga: «6 di 10 · nome» in una raccolta, il solo nome con un file. Tutto questo vale
in ogni preset e in ogni pagina di famiglia, dentro una rotta e fuori; il nome viene da `FluidViewerInfoProvider` (senza,
il titolo è «2 di 5», vuoto con un file solo, e non apre niente).

Le voci, nei gruppi del menu del titolo di un documento in iOS (una banda fra un gruppo e l'altro):

| gruppo | voci | chi le fa |
|---|---|---|
| l'app | Duplica, Sposta, Rinomina, le sue in più (`more`, per esempio «Salva in Download») | l'app, **solo se le dà** |
| mandare altrove | Condividi, Apri con…, Copia (il file negli appunti), Stampa | l'engine: con `engine-viewer` le prime tre da `files.fileActions(i)` (Condividi e Apri con… **senza l'app stessa** nel selettore, F8.30; Apri con… senza altre app dà l'avviso `FluidViewerFileCommands.noOtherApp`, lasciato di serie nella lingua delle parole del visore); l'indirizzo si può dare solo al tocco con `outgoing` (sotto); Stampa il visore, per un documento a pagine (PDF, Word, slide), rendendo ogni pagina a 200 dpi nel dialogo di sistema |
| | Informazioni | il visore: apre il pannello info |
| | Elimina, in rosso | l'app, solo se la dà; **la conferma la chiede l'app** |

**«•••» tiene solo le azioni del tipo** (sotto): le azioni del file stanno solo nel titolo, e il visore toglie da «•••» le
voci che il titolo ha già. Il «•••» accanto al titolo del brano nel lettore audio tiene solo le voci dell'app che il
titolo non ha, e senza sparisce. Il pannello info tiene le sue azioni in fondo, come prima, e la scheda dello sconosciuto i
suoi «Apri con…» e «Condividi»: mai un vicolo cieco.

Un'app di prima, che dava le azioni solo a `FluidViewerInfo.actions`, le ritrova nel titolo: «Apri con…» e «Condividi»
valgono come quelle dell'engine, le altre entrano nel gruppo «mandare altrove», tranne quelle che la barra in basso ha
già («Estrai tutto»).

```kotlin
val files = rememberFluidViewerFiles(lista, openWith = ::apriCon, share = ::condividi)
val commands = FluidViewerFileCommands(
  rename = { file -> rinomina = file },                                 // un FluidAlert col campo del nome
  delete = { file -> elimina = file },                                  // un FluidConfirmationDialog
  // «Copia» (e Condividi e Apri con… se l'app non le dà) vuole un indirizzo che altre app leggono, non un file://.
  // Si chiede solo al tocco (F8.49); `shareableUri`, il modo di prima, lo chiede mentre la pagina si disegna.
  outgoing = { file, _ -> FluidViewerOutgoing(FileProvider.getUriForFile(context, "$packageName.file", File(file.uri.path!!))) },
)
FluidViewerInfoProvider(info = { i -> files.document(i)?.let { Dettagli(it) } }) {
  FluidFileViewer(count = files.count, content = files::content, fileActions = { i -> files.fileActions(i, commands) })
}
```

**L'icona di una voce dell'app** (R37 · E-115, Pampa Archive). `FluidViewerInfoAction(label, icon, onClick)`: `icon` è
un `ImageVector?` facoltativo, e il menu lo disegna come quelle delle altre voci con icona (`more` e le azioni del pannello
info che entrano nel menu). Senza `icon` la voce resta com'è, senza icona. Le voci che l'engine ha già (Condividi, Apri
con…, Informazioni…) tengono la loro icona anche se l'app ne dà un'altra. Per «Converti in…» c'è `FluidIcons.Convert` (due
frecce che girano in tondo), nel set delle icone:

```kotlin
more = { file -> listOf(FluidViewerInfoAction("Converti in…", FluidIcons.Convert) { converti(file) }) }
```

La forma di prima, `FluidViewerInfoAction(label, onClick)` o con la lambda in coda, compila e vale come prima; `icon` è il
secondo campo, quindi `copy` e `componentN` della R36 restano sul JVM (`component2` dà ancora la lambda) ma una
destrutturazione `val (label, icon, onClick) = voce` ha tre campi. Prove: `R37E115ViewerActionIconTest` (engine-ui).

Senza `engine-viewer` si dà `FluidViewerFileActions(share = …, rename = …)` direttamente. Le parole sono in
`FluidViewerStrings` (`copyFile`, `print`, `rename`, `move`, `duplicate`, `delete`, `fileMenu`). Un'azione che lancia
un'eccezione non chiude l'app: sotto la barra compare «Impossibile completare l'azione».

### L'indirizzo solo al tocco (F8.49, E-35 di Pampa Archive)

Con `shareableUri` il menu del file chiede l'indirizzo **mentre disegna la pagina**, anche per le due pagine accanto e a
ogni ridisegno: un'app che insieme all'indirizzo concede il permesso di leggere lo concede senza che nessuno abbia
chiesto niente, e «Copia» non aveva un momento in cui concedere. Con `outgoing` l'engine non chiede niente finché la
persona non tocca «Condividi», «Apri con…» o «Copia» (e il tasto in alto a destra del foglio, che è un «Condividi»):

```kotlin
val commands = FluidViewerFileCommands(
  canLeave = { file -> !cassaforte.contiene(file) },    // quali file escono: sì o no, senza preparare niente
  outgoing = { file, gesto ->
    concessioni.dai(file)                               // il permesso nasce qui, al tocco
    FluidViewerOutgoing(FileProvider.getUriForFile(context, autorita, file.locale()))
  },
)
```

- Si chiama **una volta per tocco**, sul thread principale: deve essere veloce.
- Null, un'eccezione o un indirizzo che non è `content://` né `android.resource://` (un `file://`): non parte niente, e
  sotto la barra compare «Impossibile completare l'azione». Nessun ripiego sull'indirizzo del file.
- «Condividi» e «Apri con…» passano l'indirizzo col permesso di lettura e il `ClipData`, sempre senza l'app stessa.
- **Copia** mette negli appunti un `ClipData` con l'indirizzo (il nome del file, il tipo che dà il provider), o il `clip`
  dell'app. Il permesso di leggerlo a chi incolla lo dà Android, purché il provider abbia
  `android:grantUriPermissions="true"` (il `FileProvider` ce l'ha); un provider con regole sue (una concessione
  dell'app) le crea in `outgoing`.
- «Condividi» e «Apri con…» che l'app dà a `rememberFluidViewerFiles(share = …, openWith = …)` restano i primi (si
  chiamano al tocco anche loro); allora `outgoing` serve a «Copia».
- Nel foglio, il tasto in alto a destra chiede l'indirizzo col gesto «Condividi» e apre il foglio di condivisione
  dell'engine (`shareItemAtTap`): le sue azioni (Copia, «Apri nell'app predefinita») usano quello; se l'attività si
  ricrea il foglio resta, **senza chiederlo di nuovo**.
- Senza `outgoing` tutto va come prima: valgono `shareableUri` e l'indirizzo del file, preparati disegnando. Le app di
  oggi non cambiano.

## Le azioni del tipo in «•••» (F6C.19, F6C.20)

Scelta di Alessio del 23 novembre: **«•••» c'è sempre** sulle pagine della tavola «D · Mix», in basso a sinistra, e tiene
**le azioni proprie del tipo** (come Cerca, Compilazione moduli e Annotazioni in Quick Look), mai quelle del menu del nome.
Solo azioni che il visore sa fare davvero:

| tipo | voci di «•••» | da dove (iOS 26) | chi le fa |
|---|---|---|---|
| documento a pagine, Word, ODT, RTF | Vai a pagina…, Miniature (non con una pagina sola: scelta di Alessio del 29/11, come Quick Look; allora «•••» tiene «Nascondi controlli»); Adatta alla larghezza se ingrandito | Anteprima | `FluidPagesPreset` |
| slide (PPTX, ODP) | Vai alla slide…, Miniature, Note del relatore (se ci sono); Adatta alla larghezza | Keynote | `FluidPagesPreset`; le note con `FluidPageNotes` dalla sorgente (il modulo Office) |
| audio | Velocità (le velocità del tasto «1×»), Timer di spegnimento (5, 15, 30 minuti, 1 ora, fine del brano) | Musica e Podcast | `FluidMediaPreset` (la velocità con `FluidAudioSpeed`) |
| foglio (XLSX, ODS, CSV) | Vai alla cella… («B12»); Dimensioni reali se ingrandito | Numbers | `FluidGridPreset` |
| albero (JSON, XML, plist) | Espandi tutto, Comprimi tutto | gli ispettori di dati | la famiglia dati |
| archivio | Ordina, Filtra, Codifica dei nomi | File | la famiglia archivi |
| testo e codice | Vai alla riga…, Numeri di riga (spunta), Copia il testo | Xcode e gli editor | `FluidTextPreset` |
| Markdown | Indice (i titoli, rientrati; un tocco porta lì, anche dalla sorgente), Copia il testo | Quick Look, le app di note | la famiglia dati |
| HTML | Dimensione del testo (85–150 %, spunta), Ricarica, Carica immagini (se l'app le permette) | Safari («Aa») | la famiglia dati (zoom del testo della WebView) |
| EPUB | Capitolo precedente, Capitolo successivo, Torna all'inizio, Dimensione del testo | Libri | la famiglia dati; in barra resta «Indice» |
| posta (EML) | Mostra tutte le intestazioni / Mostra meno intestazioni, Allegati (un foglio; un tocco apre l'allegato) | Mail | la famiglia dati |
| calendario (ICS) | Copia gli eventi | Calendario | la famiglia dati; «Aggiungi al calendario» in barra |
| contatti (VCF) | Copia i contatti | Contatti | la famiglia dati; «Aggiungi ai contatti» in barra |
| caratteri | Testo di prova…, Testo di serie, Dimensione (tre misure o 12–96 sp, spunta) | Libro Font | la famiglia grafica (`FontSpecimenState`) |
| 3D | Inquadra, Animazioni (con ≥ 2), Rotazione automatica | AR Quick Look, `<model-viewer>` | la famiglia 3D (`SceneSpin`) |
| una pagina senza azioni del tipo | Nascondi controlli (il tocco sul file) | — | il visore |

Il **testo e il codice** (F6C.20) hanno «•••» a sinistra come gli altri tipi, con le capsule di lettura («Aa», a capo) e
«Trova» al centro e condividi a destra: **Vai alla riga…** (il riquadro col numero), **Numeri di riga** (con la spunta),
**Copia il testo** (tutto il file negli appunti, fino a `FluidTextPresetDefaults.CopyTextMaxChars` caratteri; oltre la voce
non c'è). «Copia il testo» e non «Copia»: «Copia» del menu del nome copia il file, e il visore toglie da «•••» le voci che
il nome ha già.

**Una famiglia o un'app** dà le sue voci con lo stesso meccanismo dei preset, nelle `actions` della pagina `Custom`:

```kotlin
FluidViewerContent.Custom(find = trova, actions = {
  dataModes(…)                                                        // le capsule della pagina, come prima
  viewerTypeActions {                                                 // «•••»: le azioni del tipo
    listOf(FluidContextAction("Espandi tutto") { espandi() }, FluidContextAction("Comprimi tutto") { comprimi() })
  }
}) { Pagina(this) }
```

**La barra tiene tre vetri** (R5 B11): «•••», il centro, condividi. Un tipo con più comandi al centro ne tiene uno (o un
gruppo solo) e porta gli altri in «•••»: il testo ha «Aa», «A capo» e «Trova» in un vetro; l'EPUB tiene «Indice» e porta i
capitoli in «•••»; il 3D tiene «Riproduci» (o «Inquadra», o «AR» dove c'è); Markdown, HTML e l'albero JSON nella seconda
vista hanno «Trova» accanto al tasto che torna alla prima. Il quarto vetro la barra lo manda nel trabocco, e il tasto sparisce.

Il menu si legge quando si apre (una voce con `selected`, un `subtitle` con lo stato, un sottomenu con `children`). Una
sorgente di pagine che conosce le note del relatore implementa `FluidPageNotes` (`notes(index)`, `hasNotes`). Il timer
di spegnimento vive con la pagina: lasciando il visore si spegne.

## Le parole dei visori (F8.49 e F8.52, E-34 di Pampa Archive)

I visori di `engine-ui` leggono le parole da `LocalFluidLabels.current.viewer` (`FluidViewerWords`): il telaio (`frame`),
i preset (`image`, `media`, `pages`, `text`, `unknown`, `grid`), il visualizzatore di immagini (`imageViewer`) e il foglio
di condivisione che il visore apre (`share`). Di serie leggono le [risorse Android dell'app](parole.md) (F8.119).
Le parole date con `LocalFluidLabels` o con il parametro `strings` del componente hanno la precedenza.

Le parole dei moduli stanno nel loro modulo (`engine-ui` non li conosce), ognuna col suo `english()`, e **seguono la lingua
da sole** (F8.53): la famiglia le sceglie quando un file si apre (dal `Context` della richiesta), le liste globali dalla
lingua del processo. Le righe all'avvio di F8.49 qui sotto **non servono più**: restano valide per un'app che vuole parole
sue, e allora vincono.

| modulo | elenco | parole proprie dell'app (facoltativo) |
|---|---|---|
| `engine-viewer-archive` | `FluidArchiveStrings` | `FluidViewerRegistry.install(FluidArchiveFamily(strings = FluidArchiveStrings.english()))` (con `onExtractAll` o `onExtract` se l'app li usa) |
| `engine-viewer-data` | `FluidDataStrings` (coi gruppi `typeNames`, `page`, `info`, `calendar`, `contacts`, `errors`) | `FluidViewerRegistry.install(FluidDataFamily(FluidDataSettings(strings = FluidDataStrings.english())))`; per date e numeri di un'altra Locale, `locale = …` |
| `engine-viewer-office` | `FluidOfficeStrings` (con `errors`) | `FluidOfficeStrings.current = FluidOfficeStrings.english()` prima di aprire il primo file (F8.52) |
| `engine-viewer-graphics` | `FluidGraphicsStrings` (con `fonts` ed `errors`) | `FluidGraphicsStrings.current = FluidGraphicsStrings.english()` (F8.52) |
| `engine-viewer-3d` | `FluidSceneStrings` (con `errors`) | `FluidSceneStrings.current = FluidSceneStrings.english()` (F8.52) |
| `engine-viewer` (i file che non si aprono) | `FluidViewerErrorStrings` | `FluidViewerErrorStrings.current = FluidViewerErrorStrings.english()` (F8.52) |
| `engine-viewer-pdf` | `FluidPdfStrings` | `FluidPdfStrings.current = FluidPdfStrings.english()` prima di aprire il primo file |
| `engine-viewer-ocr` | `FluidLiveTextStrings` | `FluidLiveText.strings = FluidLiveTextStrings.english()` (il modello che legge resta quello italiano) |
| `engine-viewer-ar` | risorse di Android (`values` in inglese, `values-it` in italiano) | niente: segue la lingua |

La parola «Mostra nella cartella» è in `viewer.frame.showInFolder`, per la voce che l'app mette in `more` (l'engine non
la disegna da sé). Le azioni sui dati riconosciuti in un testo (`engine-ui`, `fluid_detected_text`) sono risorse di
Android, in inglese e in italiano.

Dalla F8.53 queste righe **non servono più**: le liste globali (`…Strings.current`) seguono la lingua del processo finché
l'app non le assegna, e le famiglie scelgono le parole quando un file si apre. Restano valide: tutte insieme, per un'app
che vuole fissare l'inglese qualunque sia il telefono (`Application.onCreate`):

```kotlin
FluidViewerErrorStrings.current = FluidViewerErrorStrings.english()
FluidPdfStrings.current = FluidPdfStrings.english()
FluidLiveText.strings = FluidLiveTextStrings.english()
FluidOfficeStrings.current = FluidOfficeStrings.english()
FluidGraphicsStrings.current = FluidGraphicsStrings.english()
FluidSceneStrings.current = FluidSceneStrings.english()
FluidViewerRegistry.install(
  FluidArchiveFamily(strings = FluidArchiveStrings.english()),
  FluidDataFamily(FluidDataSettings(strings = FluidDataStrings.english())),
)
```

**La ricerca** (F8.52): il campo di «Trova» sopra un documento, e ogni campo della barra, leggono `FluidLabels.search`
(e le pillole dei filtri `FluidLabels.filters`): di serie seguono la lingua del telefono (F8.53), senza passare niente.

**Date e numeri** (F8.52): la famiglia dei dati li scrive nella Locale di `FluidDataSettings.locale`; senza, con le parole
in uso: all'italiana con le parole italiane, e con quelle inglesi nella Locale del telefono se è inglese, altrimenti in
inglese americano. Dalla F8.53 le parole di serie sono quelle della lingua del telefono, quindi su un telefono francese
date e numeri sono inglesi. Office fa la stessa scelta (`FluidOfficeStrings.formatLocale`). Il testo del file (nomi, valori,
date scritte dentro) resta com'è.

**Le licenze** (F8.52, F8.53): `FluidPdfLicenses`, `FluidOfficeLicenses` e le altre liste dei visori sono quelle della
lingua del processo; `…LicensesItalian` e `…LicensesEnglish` (`FluidPdfLicensesEnglish`, `FluidOfficeLicensesEnglish`…)
sono le due gemelle fisse, le stesse opere con le descrizioni nelle due lingue, per un'app che vuole una lingua sua
([`../moduli/viewer-famiglie.md`](../moduli/viewer-famiglie.md)).

**Resta in italiano**:

- i log e i messaggi per chi programma (precondizioni, «documento chiuso», le frasi di diagnosi dentro
  `engine-viewer-pdf`: la persona vede quelle di `FluidPdfStrings`);
- il testo che i visori danno ad Aria (`FluidViewerText`: «[Pagina 3]», «Da», «Oggetto») e gli errori di quella
  estrazione;
- fuori dai visori e dalla ricerca: le descrizioni dei crediti dell'engine (`FluidEngineLicenses`; il titolo e la nota di
  `fluidLicensesSection` seguono la lingua dalla F8.53) e le liste delle licenze dei moduli che non sono visori.

## Il pannello info

Il tasto «i» c'è in ogni pagina, e il dito che tira su dal contenuto fa lo stesso. Si chiude con ✕, tirando giù o col back.

- **Medium**, al 52% (i detent di F5B.2), sta sopra il contenuto **senza scurirlo** (`undimmedUpTo = Medium`): i documenti stanno fermi, la foto sale nello spazio libero come in Foto.
- **Large**, sotto la barra di stato con 6 dp di margine, mostra tutto, e la pagina sotto si scurisce.
- Da **840 dp** di larghezza è il pannello laterale, con lo stesso contenuto.
- **Nelle schede tenute vive** (R38, E-141 di Pampa Archive, R37.1): dentro una scheda di `FluidTabPages` il foglio
  Informazioni (sotto 840 dp) sta in un **host dei modali del visore**, disegnato dentro la sua pagina, fin
  dall'apertura. Prima si registrava nell'host dell'app (alla radice, fuori dalle schede): quando la scheda del visore si
  nascondeva (una notifica che porta a un'altra scheda) restava disegnato e attivo sopra la scheda davanti, ne prendeva i
  tocchi, si mostrava a TalkBack e prendeva Indietro. Ora si nasconde con la scheda (non posato, senza tocchi né
  semantica), esce con lei nell'animazione e torna com'era, aperto e alla sua altezza, senza una seconda apertura; il
  primo Indietro lo chiude e il file resta aperto. Gli altri modali del visore (il menu del nome, il foglio di
  condivisione, i fogli dei preset) restano nell'host di prima. Fuori da `FluidTabPages`, e nel visore presentato in un
  foglio (che ha già il suo host), come prima. **Il rimedio di Pampa Archive per la R37.1**
  (`LocalFluidGlassModalHostState provides null` attorno al `FluidFileViewer` a pagina intera) **va tenuto**: il pannello
  Informazioni non ne ha più bisogno, ma gli altri fogli del visore (il foglio «Testo» di «Leggi testo», «Indice», le
  miniature delle pagine, gli allegati della mail, il menu del nome, la condivisione) stanno ancora nell'host dell'app e,
  con la scheda nascosta, ne prendono i tocchi, Indietro e TalkBack. Si toglierà quando saranno confinati anche loro.
- **Il visore sigillato** (R38, E-139): con `FluidViewerPolicy(sealed = true)` le righe non si copiano (né la presa lunga
  né l'azione di TalkBack).
- **Fuori dal visore** (F8.43, richiesta E-26 di Pampa Archive): `FluidFileInfoSheet(info, onDismissRequest, strings, extra)` è lo stesso pannello in un foglio che sale a Medium e si tira a Large, da una pagina qualunque (Sfoglia, Recenti, i risultati di una ricerca). `info` null chiude il foglio, che scende con le ultime informazioni. A differenza del visore la pagina sotto **si scurisce subito** (niente `undimmedUpTo`): fuori dal visore non c'è un file da continuare a guardare. Vuole l'host dei modali, come ogni foglio. Le informazioni di un elemento di `engine-files`: `fluidFileItemInfo(item, where)`.
- **Una sezione «File» sola** (F8.96, richiesta E-66 di Pampa Archive). Il pannello mette di suo la sezione «File» in fondo (nome, tipo MIME, dimensione). Se fra le `sections` dell'app ce n'è una con `describesFile = true` (quella di `fluidFileItemInfo`), le sue righe vanno lì: il nome in cima, il MIME e la dimensione solo se la sezione non ha già una riga con la stessa etichetta («Tipo» col nome del tipo vince sul MIME). Per una cartella la sezione di `fluidFileItemInfo` si chiama «Cartella» («Folder»). Prima il foglio aveva due «FILE», col tipo e la dimensione ripetuti. Un'app che non segna la sua sezione vede il pannello di sempre.
- **Com'è fatto**, uguale per ogni tipo: la testa (miniatura, nome, «tipo · dimensione», ✕); una riga di fatti in capsule che scorre di lato; le sezioni in gruppi (**una pressione lunga su una riga copia il valore**: `FluidViewerInfoRow.copyValue`, il valore originale quando quello mostrato è tradotto); in fondo le azioni («Apri con…», «Condividi», «Estrai tutto» per gli archivi). Titolo e sottotitolo stanno sul vetro con il suo inchiostro adattivo e seguono il velo del pannello mentre sale. La prima capsula usa l'accento con contrasto calibrato. TalkBack legge testa, fatti e sezioni in ordine.
- **I dati sono dell'app o del modulo**: `FluidViewerInfo(file, title, subtitle, thumbnail, facts, sections, actions, audioWaveform, location, reading, searchPages, chapters)`. Una famiglia dà le sue righe con `FluidViewerOpened.details` (`FluidViewerDetail(label, value, section)`; quelle che cambiano dopo l'apertura in una `FluidViewerLiveDetails`, F7.20), e ognuna ha la sua funzione per farne un `FluidViewerInfo`: `officeInfo()` (Office), `fluidArchiveViewerInfo()` (archivi, composable), `fluidDataViewerInfo(document)` (dati; va bene per ogni famiglia che mette i fatti senza sezione e il resto in sezioni, come grafica e 3D).
- **La mappa della foto è dell'app**: l'engine non ha mappe. `FluidViewerLocation(coordinates, map, openMap)` è uno spazio per il suo composable; senza, una riga con le coordinate e «Apri in Mappe».

| tipo | fatti | sezioni |
|---|---|---|
| audio | codec, bitrate, campionamento, canali | Brano (album, traccia, anno, genere), Capitoli, File, Lettura |
| eseguibile (APK) | APK, versione, firma, installata | App (ID, versione, Android minimo e di destinazione), Firma (certificato, SHA-256, validità), Permessi, Contenuto |
| Word e gli altri documenti Office | pagine, parole, formato | Documento (titolo, autore, date, applicazione), Impaginazione (foglio, margini, **caratteri sostituiti**, parti omesse) |
| foglio | fogli, formule | Fogli (col loro colore), Calcolo (i valori salvati, niente ricalcolo) |
| archivio | elementi, compressione, metodo, integrità | Contenuto, Sicurezza (protetti, percorsi, collegamenti), Archivio (formato, versione di libarchive) |
| foto | formato, misure, spazio colore | la data come titolo, Fotocamera, il luogo |
| PDF | pagine, versione | Documento, Pagine (i formati), Impronta; con `engine-viewer-pdf` le dà la famiglia: Documento (titolo, autore, oggetto, parole chiave, creato con, prodotto da, date) e Sicurezza (cifratura) |
| testo, codice e dati | lingua, codifica, fine riga, righe; per il JSON nodi e profondità | Testo, Lettura (codifica riconosciuta, troncato o no) |
| font, 3D | famiglia, stili, assi; vertici, triangoli, materiali | Nomi e Licenza (tabella `name`); Modello (misure, animazioni) |

## A tutto schermo nella navigazione larga (F8.57)

Dentro una `FluidAdaptiveNavigation` da 600 dp in su il visore **copre la navigazione** di serie, come Quick Look su iPad:
cresce dalla miniatura fino al bordo dello schermo, sopra la barra laterale, il rail o la capsula in alto, che restano
ferme e della loro misura; a visore fermo la navigazione non è nell'albero (TalkBack non la trova); chiudendo il file rientra
nella miniatura e la navigazione si scopre, anche col dito. Le barre del visore stanno allora nel visore, dalla cima della
finestra. Vale per `FluidFileViewer` in rotta (anche quello di `FluidFileBrowser`) e per uno mostrato al posto della pagina,
non nel foglio (F8.27) e non nei pannelli di `FluidListDetailScaffold`. Si spegne con
`FluidAdaptiveNavigationOptions(fullScreenFileViewers = false)`; un'altra pagina lo chiede con
`FluidAdaptiveNavigationFullScreen { … }`. Le fasi: [`barre.md`](barre.md), «Il visore a tutto schermo sul tablet».

**Sotto i 600 dp il visore copre sempre la pillola** (F8.105, la richiesta E-78 di Pampa Archive), come Foto di iOS, che
aprendo una foto toglie la barra delle schede. Con i tasti in basso la pillola diventa la capsula del visore (F6B.2); senza
(la foto, il file sconosciuto, ogni pagina che in quel momento non ha tasti in basso) la pillola si ritira come le barre
del visore al tocco, e il file arriva al bordo. Ritirata, TalkBack non la trova e il dito arriva al file; il tocco che
nasconde e rimostra i comandi non la riporta; alla chiusura torna al suo posto. Fino alla F8.105 restava sopra la parte
bassa della foto. Le fasi: [`barre.md`](barre.md), «Il visore sul telefono copre sempre la pillola».

## L'apertura dalla miniatura (F6C.10)

Ogni file si apre dalla sua miniatura (o dall'icona, se la miniatura manca) e la chiusura ci torna: col tasto, col back predittivo, col dito oltre 110 dp. Il ritorno parte da dove il dito ha lasciato.
- Foto e video viaggiano col contenuto condiviso; gli altri preset con una copia della sorgente (`FluidTransitionSource`, la transizione di `Expand`).
- La forma segue la molla di 0,355 s; **la pagina sotto si scurisce** col velo di F6D.1 (il profilo dello zoom dell'host, al massimo 18%); il fondo pieno del visore e la tinta di «D · Mix» arrivano nell'ultimo 12% della corsa; le barre entrano sfocate e sono nitide in 350 ms. L'icona che diventa pagina entra sfocata (R7). Il pannello info aperto durante la chiusura si chiude prima. Nel ritorno la tinta va a zero.
- **Niente scatti**: il documento tiene la miniatura fino alla prima pagina, al primo blocco di testo o di celle pronto da mostrare. Una superficie che dipinge in modo asincrono dichiara `firstFrameReady = { … }` in coda a `FluidViewerContent.Custom`: una funzione che legge stato osservabile e diventa vera alla prima pittura o a un errore che il contenuto può mostrare (la pagina web la prima pittura, il 3D un fotogramma con le risorse). Senza, vale il primo layout con contenuto.
- **L'app può preparare il primo fotogramma.** La galleria apre il file scelto e lo aspetta per al più 120 ms prima di navigare (`prepareVisoriFirstContent` del sample); oltre, naviga lo stesso e il documento arriva dopo.
- **La forma che cresce è la miniatura vera** (F6C.17): la transizione registra la tessera così com'è disegnata, quindi con le miniature di sotto la sagoma cresce mostrando le prime righe, l'albero, la tabella, l'icona d'archivio che c'erano nella tessera, e ci torna. La cache le dà alla prima composizione: tornando dal visore la tessera è già piena.

## Le miniature (F6C.17)

Un modulo che possiede già una sorgente può chiamare `FluidFileThumbnails.read(context, source, sizePx)`
per leggere la miniatura senza generare un'icona sostitutiva. La sorgente resta del chiamante.

**Ogni file mostra il suo contenuto in miniatura, come in File di iOS** (scelta di Alessio del 23 novembre 2026), e l'apertura parte da lì. Una chiamata, sempre un'immagine:

```kotlin
// In una griglia: la prima composizione legge la cache, poi la miniatura arriva fuori dal filo principale.
val sizePx = with(LocalDensity.current) { 180.dp.roundToPx() }      // il lato lungo della tessera
val thumbnail = rememberFluidFileThumbnail(FluidViewerFile(uri, name, mime, size), sizePx)
Box(Modifier.size(180.dp, 120.dp).fluidViewerThumbnail(FluidViewerThumbnail(id, ns), shape).clip(shape)
  .background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
  thumbnail?.let { FluidFileThumbnailImage(it, Modifier.fillMaxSize()) }   // Crop se è una figura, Fit se no
}

// Fuori da Compose (un worker, un widget): non lancia, al peggio dà l'icona del documento.
val t: FluidFileThumbnail = FluidFileThumbnails.load(context, file, sizePx = 480, look = FluidThumbnailLook.Dark)
```

| tipo | miniatura | chi la dà |
|---|---|---|
| testo | le prime righe su un foglio bianco, che vanno a capo | `engine-viewer` |
| codice (con una lingua riconosciuta) | le prime righe a spaziatura fissa coi colori di Xcode, senza a capo | `engine-viewer` |
| APK | l'icona dell'app, letta dal pacchetto, con l'alone del suo colore; il pacchetto non si apre | `engine-viewer` |
| foto, video, audio, PDF | la foto ridotta, un fotogramma, la copertina, la prima pagina (le app che hanno già le loro possono tenerle) | `engine-viewer` (solo `FluidFileThumbnails`) |
| Word, Excel, PowerPoint e gemelli | la miniatura salvata se dice qualcosa, altrimenti la prima pagina, slide o foglio (F6C.15b) | `engine-viewer-office` |
| Markdown, HTML | resi: titoli, elenchi, codice, tabelle; l'HTML senza rete né script (`Html.fromHtml`), senza immagini | `engine-viewer-data` |
| CSV, TSV | un pezzo di tabella su un foglio orizzontale: intestazione, griglia, numeri a destra | `engine-viewer-data` |
| JSON | un pezzo dell'albero coi punti colorati dei tipi, come la pagina | `engine-viewer-data` |
| XML, plist, NDJSON | il testo coi colori; un plist binario come albero | `engine-viewer-data` |
| EML | mittente con le iniziali, data, oggetto, l'inizio del corpo | `engine-viewer-data` |
| ICS, VCF | la tessera della data del primo evento; la foto del primo contatto o le sue iniziali (con «+N») | `engine-viewer-data` |
| EPUB | la copertina; senza, una copertina col titolo e l'autore | `engine-viewer-data` |
| font | «Aa» nel carattere, l'alfabeto e il nome della famiglia | `engine-viewer-graphics` |
| HEIC, AVIF, RAW, TIFF, PSD, SVG | l'immagine | `engine-viewer-graphics` |
| GLB, OBJ, STL | **il modello disegnato** a tre quarti con l'ombra a terra; disegnato dal modulo sulla CPU, non da Filament (ripiego dichiarato: niente texture); glTF con file esterni e USDZ hanno il simbolo del 3D | `engine-viewer-3d` |
| archivi | l'icona d'archivio nello stile della pagina D (la tessera con la tinta leggera, la cartella con la cerniera, l'estensione): mai una tessera grigia | `engine-viewer-archive` |
| uno sconosciuto, un file rotto, un tipo senza il suo modulo | l'icona del documento con l'angolo piegato e l'estensione, come File | `engine-viewer` |

**Come lavora `FluidFileThumbnails.load`.**
- L'ordine è quello del registro: la famiglia che apre il file (`FluidViewerFamily.thumbnail`), poi i tipi di serie, poi l'icona del documento. Un eseguibile non arriva mai a una famiglia: di un APK si legge solo l'icona.
- **Fuori dal filo principale**: legge e disegna su `Dispatchers.IO`, al più `Parallelism` (3) file insieme.
- **Tempo massimo** `DefaultTimeoutMillis` (2,5 s): oltre, torna subito con l'icona del documento e annulla il lavoro; il file si riprova dopo `RetryAfterTimeoutMillis` (30 s).
- **Cache** in memoria con un tetto in byte, `memoryLimitBytes` (un ottavo della memoria dell'app, al più 48 MB): le meno usate escono per prime. La chiave è il file (`Uri`, nome, MIME, dimensione), il lato arrotondato a 32 px, i colori (`FluidThumbnailLook`) e i moduli presenti; due richieste uguali fanno un lavoro solo. `cached(file, sizePx)` legge senza lavorare, `evict(file)` toglie un file che è cambiato, `clear()` svuota.
- `FluidFileThumbnail` dice come sta nella tessera: `fillsFrame` (foto, fotogramma, modello: `ContentScale.Crop`) o no (foglio e simbolo: `Fit`), e `isPlaceholder` quando l'immagine dice solo il tipo.
- **I colori**: la carta dei documenti è bianca nei due temi, come Quick Look. I simboli (archivio, audio senza copertina, 3D che non si legge) prendono l'accento, il terziario e la superficie dal `FluidThumbnailLook`: `rememberFluidThumbnailLook()` li legge dal `MaterialTheme`.
- `FluidViewerRegistry.thumbnail(context, source, sizePx)` resta per chi ha già una sorgente: dà solo il contenuto (famiglie, testo, codice, APK), senza cache, e `null` per le foto, i PDF e i tipi senza contenuto.

**Per chi scrive un modulo di famiglia.** `FluidViewerFamily.thumbnail(request, sizePx)` restituisce un `ImageBitmap`; gli attrezzi di `FluidThumbnailPainter` danno la grammatica comune: `page` (il foglio, con i margini e l'unità del testo), `codePage`, `linesPage`, `prosePage`, `symbol`, `kindSymbol`, `documentIcon`, `picture`, `syntaxColor`. Un'immagine fatta con loro porta con sé come sta nella tessera; i colori dell'app arrivano col contesto (`FluidThumbnailLook.current()`), senza cambiare la firma. Un `null` o un'eccezione passano al candidato dopo.

## Il bilancio dei documenti grandi (F8.18)

La nota di Alessio sull'idea `visore-con-bilancio`: il bilancio è **automatico e invisibile**. Un PDF gigante ha la barra di scorrimento per tutto il documento, ma solo una selezione di pagine è disegnata e il resto si carica al momento; non si chiede niente all'utente, serve alle prestazioni. Il preset delle pagine lo fa di serie, per ogni `FluidPageSource` (PDF, Word, slide):

- **La barra di tutto il documento.** Da 12 pagine (`ViewerPagesBudget.ScrubberMinPages`, a occhio) c'è lo scorrimento rapido (`FluidFastScroller`) sul bordo destro, fra la barra in alto e la capsula in basso: compare mentre la colonna scorre, la maniglia porta a qualunque pagina (anche la millesima) con la bolla «Pagina 1234 di 5000», e per TalkBack è un cursore che salta («Scorri il documento», `FluidPagesPresetStrings.scrubber`). La posizione è per pagine, quindi è giusta anche con pagine di forme diverse. Il dito la muove: niente sfocatura.
- **Solo le pagine in vista.** La colonna è pigra: si compongono le pagine in vista e le due vicine. Mentre la colonna corre, una pagina chiede la resa al documento solo dopo due fotogrammi in vista (`SettleFrames`): le pagine attraversate di corsa restano fogli di carta e non occupano il thread del PDF, che resta libero per quelle su cui ci si ferma. Al riposo le pagine in vista arrivano nitide.
- **I salti della maniglia (F7.22).** Mentre la maniglia (o TalkBack) porta la colonna lontano, il preset lo sa (lo scorrimento rapido passa da un bersaglio suo, `ViewerJumpTarget`) e lo tratta come una corsa: le pagine attraversate restano fogli di carta, quella dove ci si ferma riceve **prima l'anteprima** (dopo due fotogrammi) **e poi la pagina nitida**, 150 ms dopo l'ultimo salto (`ViewerJumpSettleMillis`, a occhio). Una pagina che entra con un salto nasce già «in vista» (`viewerPageOnScreen`) e non si ricompone dopo la misura; i due segnali del processo si raccolgono una volta per il documento, non in ogni pagina; mentre la colonna corre o salta una pagina che aspetta è solo carta, senza la scritta «Caricamento», che torna a lista ferma. Il contatore in alto segue la colonna a ogni salto, anche per TalkBack («Pagina 1000 di 5000»): la sua descrizione si calcola nella composizione, non dentro il blocco `semantics`, che gira più tardi e non osserva lo stato. Dalla F7.25 la pagina la legge solo il testo del contatore: a ogni salto si ricompone il testo, non la capsula di vetro, e la descrizione per TalkBack sta sul testo, che la capsula unisce. Niente da regolare.
- **Le pagine nella memoria grafica, per fascia del dispositivo** (F8.18b, scelta di Alessio). Sui dispositivi più deboli il PDF di `engine-viewer` rende la pagina per lo schermo (`FluidPageDisplay` nel contesto) e la porta nella memoria grafica sul suo thread (`Bitmap.Config.HARDWARE`): il primo disegno non carica la texture dentro il fotogramma del RenderThread. Sui dispositivi alti no: sul Tab S9 non c'era un guadagno misurabile, e senza la copia il thread del PDF lavora meno. La fascia è quella che il vetro calcola già (F7), con una regola sola (`viewerHardwarePagesFor` in `FluidGlassResources.kt`): **accese** se la riga di memoria del processo non è Piena (RAM fino a 6 GiB, heap fino a 256 MiB, `isLowRamDevice`, una pressione vera), se il vetro è sceso a Protetto (termica severa, fotogrammi persi di fila) o (F7.26) se la GPU non è di punta: la classe che il vetro legge dal nome del SoC (scheda [`vetro.md`](vetro.md), «F7.26»), media come il Galaxy S22 (Exynos 2200 o Snapdragon 8 Gen 1), bassa come le serie A, o sconosciuta finché il vetro non arriva a Pieno coi fotogrammi misurati; **spente** altrimenti, come sul Tab S9 e sul Galaxy S25. Fino a F7.26 la fascia guardava solo la memoria e il vetro, e l'S22 contava come alto. La stampa e le immagini da condividere ricevono sempre la bitmap normale. **F7.22, la misura:** spente, sul Tab S9 ogni pagina nitida (975 × 1380) si carica dentro un fotogramma del RenderThread in 2,6–7,0 ms (i tre buffer nascondono il picco); accese, il lavoro va sul thread del PDF (2,1 ms di media). Se accenderle anche sui dispositivi alti lo decide Alessio.
- **Nessun salto della colonna.** Una pagina non ancora misurata prende la forma della prima misurata (quasi tutti i PDF hanno pagine uguali); le misure tenute sono 256, così la maniglia avanti e indietro non rimisura.
- **Il telefono debole scala da solo.** La risoluzione segue il profilo di memoria del processo (F7.10): Pieno 2048 / 384 / 192 px (lettura, anteprima, miniatura), Ridotto 1600 / 320 / 160, Protetto 1200 / 256 / 128. Sul telefono a tutta larghezza Pieno e Ridotto non cambiano niente; il tetto dei byte resta quello di F7.13 (le quote `VIEWER` e `THUMBNAILS`).

- **Le foto enormi, a tasselli.** Una foto ferma da 50 o 200 MP aperta con `engine-viewer` si decodifica ridotta a 12 MP; ingrandendola oltre quella risoluzione, **da ferma** (150 ms) si decodifica solo la parte in vista alla risoluzione dello schermo (`BitmapRegionDecoder`) e la si disegna sopra la foto ridotta, nello stesso posto: durante il pizzico resta il tassello di prima, che si muove con la foto. Come Foto di iOS, che porta i dettagli quando ci si ferma. Una foto girata dall'EXIF non ha tasselli (il decodificatore a regioni non la gira).
- **I documenti Office** a pagine (`engine-viewer-office`) passano dallo stesso preset: barra, pagine in vista e risoluzione per profilo valgono anche per loro; la memoria grafica è solo del PDF.

Non c'è niente da chiamare né da regolare. Le misure sul Tab S9 sono nei rapporti di F8.18 e F7.22. **Come si misura**
(F7.22): la presentazione vera è la fine del *display frame* di SurfaceFlinger con lo stesso `display_frame_token`, non la
fine del fotogramma dell'app in FrameTimeline: sul Tab S9 l'app è sempre in «Buffer Stuffing» e quella fine scivola di
qualche millisecondo, così il passo fra due fini va da 2 a 18 ms anche quando lo schermo cambia a ogni vsync.

## Riprendi dallo stesso punto (F8.18)

Un documento o un testo riaperto torna dove l'utente era: **la pagina, il punto della pagina e lo zoom** di un documento, **la riga** di un testo. Come i Libri e l'Anteprima, che riaprono in silenzio all'ultima pagina. **Audio e video no** (F8.18b, scelta di Alessio): ripartono dall'inizio, come un brano in Musica; il preset audio e video non legge il posto.

```kotlin
val files = rememberFluidViewerFiles(lista, media = …)
FluidViewerResumeProvider(rememberFluidViewerResume(files)) {          // engine-viewer: il negozio di serie
  FluidFileViewer(count = files.count, content = files::content)
}
```

- **Il telaio** (engine-ui) dà a ogni pagina il suo posto (`FluidViewerResumeSlot`): `position` da applicare, `stale` da offrire, `save` a riposo. I preset pagine e testo lo leggono da soli; un preset dell'app lo legge con `currentFluidViewerResume()`. La posizione è `FluidViewerPosition(page, offset, zoom)`, con la sua riga corta (`encode`, `decode`: `p=41;o=0.2500;z=1.500`); una riga scritta prima con il secondo di un audio (`m=…`) si legge lo stesso, e il secondo si ignora.
- **Si applica senza animazione**: la colonna parte già sulla pagina giusta, così il viaggio d'oro arriva sul punto giusto e non c'è un fotogramma sulla prima pagina.
- **Si salva a riposo**: a fine scorrimento, al cambio di zoom, uscendo dalla pagina. Mai a ogni fotogramma.
- **Un file cambiato** (peso o data diversi) non salta da solo: in basso compare «Riprendi da pagina 42» (o «dalla riga…»), come nella scheda dell'idea; un tocco porta lì. È vetro della barra del visore, quindi entra sfocato.
- **Il negozio di serie** (`FluidViewerResumeStore`, [`../moduli/viewer.md`](../moduli/viewer.md)) è leggero e cancella le posizioni dei file che non ci sono più.

## Gli agganci per i moduli (F8.17)

Per «Leggi testo» (`engine-viewer-ocr`) il telaio ha tre agganci piccoli, senza sapere niente del testo; li può usare
qualunque modulo o app.

- **`FluidViewerPageAccessory { … }`**: un accessorio della pagina **nello spazio dello schermo**, in basso a destra a
  14 dp dal bordo e 12 dp sopra la fila dei comandi (come il tasto di Testo attivo e le azioni rapide di VisionKit). Non
  segue lo zoom né il pager, vale per la pagina ferma, si ritira con le barre al tocco (200 ms per andare, 350 per
  tornare; subito col movimento ridotto) e non c'è mentre è aperto uno strumento o il pannello info. Lo chiama il
  contenuto della pagina, dentro `FluidViewerContent.Image.draw` o una pagina `Custom`; fuori dal visore non fa niente.
  L'accessorio riceve la larghezza dello schermo meno 14 dp per lato (e meno le barre di sistema ai lati in orizzontale),
  così una riga può adattarsi; il vetro che ci sta dentro campiona **la pagina del visore** (`LocalGlassBackdrop`), come
  i tasti delle barre, e sfoca la foto sotto (F8.17b).
- **`FluidViewerPageLayer { … }`** (F7.33d): un livello della pagina **nello spazio dello schermo**, grande quanto il
  visore, sopra la foto e **sopra il telaio** (F7.33d2: sotto, la striscia della barra in alto lo copriva fino a circa
  360 px, e sul Tab S9 il menu vicino alla barra aveva la metà alta nascosta), sotto il pannello informazioni e i
  modali; il vetro che ci sta campiona la pagina del visore, come l'accessorio. Non segue
  lo zoom e non si ritira con le barre: chi ci disegna si mette dove serve, con le coordinate del suo nodo. Restituisce
  falso fuori dal visore, dove il chiamante disegna al suo posto. Lo usa il **menu della selezione** di «Leggi testo»
  (D-1 di Alessio: A): dentro la foto il suo vetro non aveva la pagina sotto di sé (la foto è la sorgente stessa) e sul
  Tab S9 restava del tema sopra la carta bianca, voci bianche su un grigio di 188 (1,7:1); ora sta sopra la parola nel
  livello dello schermo e gira come i tasti.
- **`FluidPageOverlays`**, una capacità facoltativa di `FluidPageSource` (come `FluidPageNotes`): `PageOverlay(index,
  active)` si disegna sopra ogni pagina del preset delle pagine, nel riquadro della pagina, che cresce col pizzico.
- **`FluidPageTextSearch`**, un'altra capacità facoltativa: se l'app non dà `FluidViewerInfo.searchPages`, il preset usa
  `searchPages(query)` della sorgente e mostra «Trova» (un PDF scansito si cerca nelle parole riconosciute).

Il contenuto `Image` è già il posto giusto per un disegno allineato alla foto: sta dentro il riquadro che lo zoom del
telaio ingrandisce (`currentFluidViewerZoom()` dà la scala per tenere fermi spessori e maniglie).

## Le capacità del documento (F8.31)

Quattro capacità facoltative di `FluidPageSource` (in `FluidPageCapabilities.kt`, come `FluidPageNotes`): il preset delle
pagine le riconosce con un cast sulla sorgente e mette da sé la sua parte. Le coordinate sono **frazioni della pagina** (0–1,
in alto a sinistra, la pagina come la si vede). Le ha il PDF di `engine-viewer-pdf` ([`../moduli/viewer-pdf.md`](../moduli/viewer-pdf.md));
una sorgente dell'app o un'altra famiglia può dare le stesse.

| capacità | cosa mette il preset |
|---|---|
| `FluidPagePassword` (`locked`, `unlock(password)`) | finché il documento è chiuso, al posto delle pagine: «Documento protetto», la frase col nome del file, il campo, «Apri»; «Password non corretta. Riprova.» (anche a TalkBack) e il campo vuoto; con quella giusta le pagine al loro posto. Niente «Nessuna pagina». **Lo sfoglio passa** al file accanto anche partendo dal campo (F8.61, E-44 di Pampa Archive): finché il campo non ha il fuoco prende solo il tocco, che gli dà il fuoco e la tastiera; l'occhio resta suo; col fuoco il campo è tutto suo (cursore, incolla). Prova: `F8p61PasswordSwipeUiTest` (`engine-viewer-pdf`) |
| `FluidPageOutline` (`outline()` → `FluidPageOutlineItem`) | «Indice» in «•••» se c'è almeno una voce; il foglio con le voci rientrate e il numero della pagina; un tocco porta lì |
| `FluidPageLinks` (`links(i)` → `FluidPageLink`) | un bersaglio trasparente per collegamento sopra la pagina, con il nome per TalkBack («Vai a pagina 3», «Collegamento: esempio.it»); interno → la sua pagina (e il punto, se `top` c'è); esterno → `LocalUriHandler`, **solo** `http`, `https`, `mailto`, `tel` (`FluidPageLink.isSafeExternal`) |
| `FluidPageText` (`pageText(i)` → `FluidPageTextLayout`) | il testo della pagina per TalkBack (con «Copia il testo della pagina»); la **presa lunga** che seleziona la parola e il dito giù che allarga (a ogni zoom e larghezza della finestra); la selezione di «Leggi testo» (R6, `FluidTextSelectionMenu`): le maniglie di iOS, il menu di vetro con «Copia», «Seleziona tutto» e «Condividi» nel livello dello schermo del visore, almeno 8 dp dentro lo schermo; un tocco altrove che la toglie; «Copia il testo» in «•••» (il documento fino a `FluidTextPresetDefaults.CopyTextMaxChars`: oltre si taglia e lo dice, `copyTextTruncated`; senza testo lo dice, `copyTextNone`, con la notifica dell'engine o un `Toast`) |

- Testo e collegamenti si chiedono alla prima sosta su una pagina in vista (come la resa: le pagine attraversate di corsa
  non chiedono niente). Il tocco breve non si consuma: resta del visore (le barre).
- Il menu della selezione è **pieno** (come la barra della selezione di Android), non di vetro: dentro la colonna il vetro
  campionerebbe la sorgente stessa (la trappola di «Leggi testo», F7.33d).
- Le parole stanno in `FluidPagesPresetStrings` (`passwordTitle`, `passwordWrong`, `outline`, `linkToPage`, `copy`,
  `selectAll`, `copyText`…).
- **Lo sconosciuto con il motivo**: `FluidViewerContent.Unknown(…, notice = "Non riesco ad aprirlo.")` mostra la frase al
  posto di «Nessuna anteprima per questo tipo di file». La mette il registro quando una famiglia ferma il giro
  (`FluidViewerException.notice`, scheda [`../moduli/viewer.md`](../moduli/viewer.md)).
- **Una sorgente avvolta** (una cache, «Leggi testo») deve ripetere le capacità, o spariscono: `engine-viewer-ocr` lo fa
  (`LiveTextRichPages`), anche per `encrypted` (R38).
- **`FluidPagePassword.encrypted`** (R38, E-127 di Pampa Archive): il documento è chiuso da una password, **stabile**:
  resta vero dopo lo sblocco (`locked` torna falso) e dopo una riapertura già con la password giusta. Il PDF di
  `engine-viewer-pdf` lo dà così; di serie (un membro dell'interfaccia con l'implementazione) vale `locked`, quindi una
  sorgente di prima della R38 continua a funzionare com'è.
- **La pagina in vista** (R38, E-126): `FluidPagesPreset(…, onPageChange = { pagina -> … })` la dice all'app (da 0) la prima
  volta e a ogni cambio, anche mentre si scorre: la stessa del contatore. `FluidFileViewer(onPageChange)` resta l'indice
  del **file**. Si passa dal `renderContent` del visore.
- **Lo zoom con TalkBack** (R39, A11-E24 di Pampa Archive): ogni pagina disegnata («Pagina 2 di 9», la foglia su cui
  TalkBack si ferma) ha «Ingrandisci» e «Riduci», con le stesse regole della lista delle pagine (niente «Riduci» a 100%,
  niente «Ingrandisci» al massimo); mentre il documento è ingrandito lo zoom è la seconda parte del nome («Pagina 2 di 9,
  Zoom 250%»). Prima le azioni stavano solo sulla lista, un contenitore grande quanto la finestra su cui TalkBack non si
  ferma: con TalkBack un PDF non si ingrandiva. Lo stato «Zoom 100%» come `stateDescription` resta solo sulla lista, uno
  per documento. Nel visore dei file anche la foto ha il suo nodo raggiungibile (vedi `FluidImageViewer` in
  [`contenuto-testo-e-media.md`](contenuto-testo-e-media.md)).

### La regola del visore: sigillo e stampa (R38, E-137 ed E-139 di Pampa Archive)

`FluidViewerPolicy(sealed, print)`, data con `FluidViewerPolicyProvider(policy) { FluidFileViewer(…) }` (o con
`LocalFluidViewerPolicy`), vale per quel visore e per tutto ciò che compone (preset, pagine delle famiglie, «Leggi
testo»): due visori nella stessa app hanno ognuno la sua.

- **`print = false`** (E-137): niente «Stampa» nel menu del nome, né quella che il visore aggiunge a un documento a pagine
  né quella dell'app (`FluidViewerFileActions.print`) né quella del pannello di prima. La regola vince. Prima l'unico modo
  era non dare il nome del file.
- **`sealed = true`** (E-139): niente esce **dal contenuto**. I menu della selezione (testo vero dei PDF, «Leggi testo»)
  hanno solo «Seleziona tutto»; non c'è «Copia il testo» (testo, PDF, Markdown), né «Copia il testo della pagina» per
  TalkBack (il testo resta letto); le righe del pannello Informazioni non si copiano; i collegamenti esterni di un PDF non
  ci sono (quelli fra le pagine sì); «Leggi testo» resta, senza azioni rapide (chiama, mappa, link, mail) né «Copia tutto»
  né dati toccabili nel foglio «Testo»; nella famiglia dei dati niente «Aggiungi al calendario», «Aggiungi ai contatti»,
  copie negli appunti (eventi, contatti, valori, campi), collegamenti che portano fuori, e la pagina web (HTML, EPUB, mail)
  non si seleziona. Si legge, si cerca, si scorre e si ingrandisce come sempre.
- **La regola viaggia coi modali** (revisione B1): l'host dei modali compone i fogli dove sta lui (di solito alla radice
  dell'app), e la regola data attorno al visore non arriverebbe. `FluidGlassModalPortal` la ridà al contenuto e al piede
  di ogni modale dichiarato con una regola diversa da quella di serie: i fogli dei preset e delle famiglie, il visore
  annidato di una voce d'archivio o di un allegato, il foglio di condivisione. Nel visore sigillato la voce d'archivio e
  l'allegato della mail non hanno «Condividi» né «Apri con…» dell'engine; con `print = false` il foglio di condivisione
  del visore non ha «Stampa».
- Nel sigillo anche `FluidMarkdown` (non si seleziona, il blocco di codice non ha «Copia» né l'azione di TalkBack «Copia il
  codice») e `FluidWebContent` (la vista rifiuta il menu della selezione e le scorciatoie di copia, qualunque sia il CSS
  della pagina), anche fuori dalla famiglia dei dati, purché dentro il visore.
- **TalkBack** legge il testo anche nel visore sigillato (scelta dichiarata: chi non vede deve poter leggere il file). Un
  servizio di accessibilità riceve quindi il testo, e TalkBack sa copiare negli appunti l'ultima frase letta: il sigillo
  non copre questi due casi.
- Le voci del menu del file che l'app dà (Condividi, Apri con…, Copia) restano **dell'app**: per un file che non deve
  uscire c'è già `FluidViewerFileCommands(canLeave = …)`.
- La regola non apre niente: le opzioni dell'apertura di un visore protetto (le famiglie ammesse, niente scelta dai soli
  byte, niente file dentro i file) sono `FluidViewerOptions` ([`../moduli/viewer.md`](../moduli/viewer.md), «Il visore
  protetto»).

## Cosa fa l'engine, cosa i moduli, cosa l'app

| dell'engine (`engine-ui`) | dei moduli (facoltativi) | dell'app |
|---|---|---|
| la rotta, il pager, lo zoom, la chiusura, le barre al tocco, le barre di sistema | `engine-viewer`: il risolutore e il **registro** delle famiglie (`FluidViewerRegistry`), che non declassa mai un eseguibile | i file, la loro cartella, i permessi, l'`Uri` |
| il pannello info e il posto per lo strumento | `engine-viewer`: PDF, testo, GIF e WebP animate, l'adattatore di Media3 | il contenuto del pannello (o le funzioni delle famiglie), lo strumento e il suo compositore |
| i preset «D · Mix» e i loro comandi, la tinta, l'alone | le famiglie: Office, archivi, dati, grafica e font, 3D, AR, ognuna con le sue pagine `Custom`, `Grid` o `Pages` e il suo pannello | il player, quando suona, quando riprende |
| `currentFluidViewerPageActive()`, `currentFluidViewerZoom()` | le licenze delle loro librerie (`FluidOfficeLicenses`, `FluidArchiveLicenses`, `FluidGraphicsViewerLicenses`, `FluidSceneViewerLicenses`, `FluidArViewerLicenses`) | «Apri con…», «Condividi», «Estrai tutto», il dump esadecimale se lo vuole, la sezione delle licenze |
| il titolo col nome e «⌄», il menu del file, «Informazioni» e «Stampa» dei documenti a pagine | `engine-viewer`: «Condividi», «Apri con…» e «Copia» dall'indirizzo del file (`fileActions`) | Rinomina, Sposta, Duplica, Elimina e la sua conferma, le sue voci in più, l'indirizzo per le altre app |
| — | — | Media3 alla sua versione, la fotocamera per l'AR |

## Esempi

**Con il decodificatore** (`engine-viewer`): una lista di file del disco, il video e l'audio col player dell'app.

```kotlin
val ns = rememberFluidGlassNamespace()
FluidNavHost(nav, "album") {
  composable("album") {
    Box(Modifier.fluidViewerThumbnail(FluidViewerThumbnail(file.id, ns), shape).clickable { nav.navigate("file/$i") })
  }
  fluidFileViewerRoute("file/{index}", listOf(navArgument("index") { type = NavType.IntType }),
    deepLinks = listOf(navDeepLink { uriPattern = "app://file/{index}" }),
    initial = { it.arguments!!.getInt("index") }, thumbnail = { _, i -> FluidViewerThumbnail(files[i].id, ns) }) {
    // Il player è dell'app: lo crea, gli dà il file, lo rilascia. Uno per file da suonare (la galleria: VisoriMedia).
    val player = remember { ExoPlayer.Builder(context).build().apply { setMediaItem(MediaItem.fromUri(clip.uri)) } }
    DisposableEffect(player) { onDispose { player.release() } }
    val session = rememberFluidMedia3Session(player)
    val opened = rememberFluidViewerFiles(
      files.map { FluidViewerFile(it.uri, it.name, it.mime, it.size) },
      openWith = { apriCon(it) }, share = { condividi(it) },
      media = { file, type -> if (file.uri == clip.uri) fluidMedia3Content(session, video = type.preset == FluidViewerPreset.Video) else null },
    )
    FluidViewerInfoProvider(info = { i -> opened.document(i)?.let { Dettagli(it) } }) {
      FluidFileViewer(count = opened.count, content = opened::content, onBack = { nav.popBackStack() })
    }
  }
}
```

**I file accanto** (F8.102, la richiesta E-77 di Pampa Archive): il materiale e le texture di un OBJ aperto da un `content://`, dalla cartella del file. Senza, il modello si apre grigio.

```kotlin
// Pampa Archive: i file accanto (il cubo.mtl di un cubo.obj, le texture) dalla stessa cartella del file aperto.
val opened = rememberFluidViewerFiles(list, options = FluidViewerOptions(relative = { file, path ->
  // `path` è già ripulito: relativo alla cartella del file, con «/», mai «..», assoluto o con uno schema.
  // null se non c'è: il modello fa senza. Il flusso lo chiude chi legge.
  archivio.vicino(file.uri, path)?.let { vicino -> context.contentResolver.openInputStream(vicino) }
}))
```

**Con le famiglie**: niente codice in più per aprire, una riga per il pannello.

```kotlin
// build.gradle: implementation project(':engine-viewer-all')   // oppure solo le famiglie che servono
FluidViewerInfoProvider(info = { i ->
  val document = opened.document(i) ?: return@FluidViewerInfoProvider null
  when (document.type.family) {
    "office" -> document.officeInfo()
    "archive" -> document.fluidArchiveViewerInfo()
    null -> Dettagli(document)                         // i tipi di serie: i metadati li legge l'app
    else -> fluidDataViewerInfo(document, azioni)      // dati, grafica, 3D
  }
}) { FluidFileViewer(count = opened.count, content = opened::content) }
```

**Senza decodificatore**: i contenuti dell'app, e il telaio sceglie il preset.

```kotlin
FluidFileViewer(count = items.size, content = { i ->
  when (val item = items[i]) {
    is Foto -> FluidViewerContent.Image(item.ratio) { AsyncImage(item.url, item.nome, Modifier.fillMaxSize()) }  // Coil
    is Clip -> FluidViewerContent.Media(item.sessione, sampleVideo = true, videoSurface = { Superficie(item) })
    is Nota -> FluidViewerContent.Text(item.righe)            // un FluidTextSource dell'app
    is Tabella -> FluidViewerContent.Grid(item.griglia)       // un FluidGridSource dell'app
    else -> FluidViewerContent.Unknown(FluidFileInfo(item.nome, item.mime, item.byte), openWith = { apri(item) })
  }
})
```

**Uno strumento** che prende la barra in basso (la galleria ha «Ritaglia», finto):

```kotlin
FluidFileViewer(count, content = …, tools = {
  if (isPhoto(current)) tool("ritaglia", FluidIcons.Edit, "Ritaglia", actions = { _ ->
    button("ruota", FluidIcons.Refresh, "Ruota", { crop.rotate() })
    button("formato", FluidIcons.GridView, "Formato ${crop.format}", { crop.next() })
  }) { i -> CropEditor(files[i], crop) }    // «Fine» lo aggiunge il telaio
}, onPageChange = { current = it })
```

## La galleria «Visori» (F6C.15)

In Fluid Glass, «Da provare › Visori» o la scheda Chrome. Il codice: `sample/.../ViewerGallery.kt` e `sample/.../viewer/`.

- **Un file per tipo di ogni famiglia**, ordinati per famiglia, ognuno aperto dalla sua miniatura e col pannello della sua famiglia:
  - **di serie** (`engine-viewer`): due foto, una WebP animata, un video e un audio con ExoPlayer, un PDF di sei pagine, un testo, un file Kotlin, un `.blend` sconosciuto e un `.apk`, con lo strumento «Ritaglia», l'interruttore «Riprendi al ritorno», il collegamento `fluidglass://visori/file/7` e il ripristino;
  - **Office**: DOCX, XLSX, PPTX, ODT, ODS, ODP, RTF; **archivi**: ZIP, 7z, RAR, TAR, TGZ, GZ; **dati**: Markdown, HTML, CSV, TSV, JSON, NDJSON, XML, plist, EPUB, EML, ICS, VCF; **immagini speciali e caratteri**: HEIC, AVIF, DNG, TIFF, PSD, SVG, TTF, TTF variabile, OTF, TTC, WOFF; **3D**: GLB, OBJ, STL. Sono i corpi di prova dei moduli (F6C.11–F6C.14), copiati byte per byte in `sample/src/main/assets/visori/`.
- **Le tessere mostrano le miniature vere** (F6C.17): le foto, il video, l'audio e il PDF la copertina dell'app; tutto il resto `rememberFluidFileThumbnail`. Niente più tessere grigie con la sigla.
- **«Senza moduli»**: gli stessi file come li apre un'app con il solo `engine-viewer`. I tipi che il modulo di serie conosce (il testo, il Markdown come codice, l'HEIC col decoder di Android) si aprono; gli altri sono sconosciuti con «Apri con…» e «Condividi», mai un vicolo cieco. Ogni riga ha la sua miniatura: testo e codice le loro prime righe, i tipi delle famiglie l'icona del documento con l'estensione. La scena toglie le famiglie dal registro (`FluidViewerRegistry.uninstall`) finché è aperta e le rimette uscendo.
- **«Pesi»**: il peso di ogni modulo per architettura, con le licenze, letto da `engine-viewer/families.json` (il build lo copia negli asset).
- **«Universal Converter»**, in sola lettura con `engine-viewer-all`: i tipi delle prove di quell'app (PNG, JPEG, GIF, SVG, Markdown, HTML, XML, JSON, testo UTF-16, DOCX, PDF, MP3, WAV, MP4, ZIP, OBJ, un `.wld`, il file vuoto, il file sparito), ognuno col suo preset al posto del dump esadecimale; il dump resta a richiesta per lo sconosciuto.
- La galleria include `engine-viewer-all` **senza `engine-viewer-ar`**: l'AR chiede la fotocamera, e Fluid Glass è un'app pubblicata che non la chiede (lo controlla `checkArViewerManifests`). Il tasto «AR» si prova nell'APK di prova del modulo.

## Trappole

- **Una `Box` attorno al visore non è lo slot** (F9.17). Mettere la superficie di Aria accanto al visore, in una
  scatola dell'app con un suo `glassBackdropSource`, sembra funzionare a tutto schermo ma: il campo finisce **sopra**
  la capsula degli strumenti (si appoggia al fondo dello schermo); il tocco sul file nasconde le barre insieme alla
  goccia che ci sta dentro; l'indietro chiude lo strumento e lascia Aria aperta; e **nel foglio non funziona affatto**,
  perché il foglio lo disegna l'host dei modali alla radice e la superficie resta nella pagina sotto, coperta. In più
  il fondale dell'app registra tutto il visore una seconda volta. Si usa lo slot `overlay`.
- **Nel foglio lo slot si compone alla radice**, col foglio: come per il `content`, un `CompositionLocalProvider`
  dell'app attorno al visore non arriva a chi sta nello slot. Lo stato (`rememberFluidAskAriaState()`) si crea nella
  pagina e si passa dentro: quello arriva.
- **Il foglio senza host.** Il foglio è un portale dell'host dei modali: senza `FluidGlassModalHost` alla radice il visore
  con `onDismissRequest` torna alla sovrapposizione (non sparisce).
- **I `CompositionLocal` della pagina non arrivano nel foglio.** Il foglio lo disegna l'host alla radice: il visore porta
  con sé `FluidViewerInfoProvider`, la ripresa, le parole dell'app e il QR, ma un `CompositionLocalProvider` dell'app
  attorno al visore (un tema locale, un motore della mappa) va messo dentro il `content` o dentro le pagine.
- **`onDismissRequest` arriva tardi, apposta**: a uscita finita. Un'app che chiude il foglio da codice lo toglie dalla
  composizione (senza uscita animata) o aspetta il tocco.
- **Il dito in giù da un tasto della barra non porta giù il foglio** (M2, F7.36). Fino alla R8 i tasti delle barre non
  tenevano il dito (`clickable` e un vetro che lo seguiva senza prenderlo): tenuto premuto «i» e tirato giù, il foglio
  scendeva come da ogni altro punto. Dalla M2 il tasto tiene il dito come ogni pulsante: il foglio resta fermo, il tasto
  premuto, e al rilascio oltre 16 dp dal tasto non succede niente. Per chiudere col dito si parte fuori dai tasti.
- **Il player suona sotto un'altra pagina.** Il telaio non ferma niente da sé: senza `currentFluidViewerPageActive()` un video sfogliato via continua a suonare (e a costare). Vale anche per il ciclo di vita: la galleria pausa in `onPauseOrDispose`.
- **Un contenuto nuovo a ogni composizione.** `content(i)` si chiama spesso: un `FluidViewerContent` creato lì ogni volta fa ripartire il preset (il testo rilegge, le pagine rifanno la cache). Va ricordato per file, come fa `rememberFluidViewerFiles`.
- **La superficie con i suoi comandi.** Un `PlayerView` con il controller acceso dà due interfacce sullo stesso video (il difetto di Gallery v1): la superficie va con i comandi spenti, i comandi sono del preset.
- **`SurfaceView` sotto il vetro.** Sta in una finestra sua: i comandi di vetro non la vedono e mostrano il nero. Per il vetro che rifrange il video, `TextureView` (il default di `FluidMedia3Video`) e `sampleVideo = true`.
- **Un `.apk` col nome innocuo.** `FluidFileKind.from` non declassa mai un eseguibile, da qualunque fonte: la scheda ha l'avviso, e nessuna famiglia lo riceve. Non aggirarlo passando un `kind` a mano.
- **«Copia» che non c'è.** Un `file://` non esce dall'app: senza `outgoing` o `shareableUri` in `FluidViewerFileCommands` (o un `Uri` `content://` già nel `FluidViewerFile`) il menu del file non ha «Copia», e «Condividi» e «Apri con…» ci sono solo se l'app le dà a `rememberFluidViewerFiles`.
- **Un permesso concesso disegnando.** `shareableUri` si chiama a ogni ridisegno, anche per le pagine accanto: chi concede il permesso lì lo concede senza che nessuno abbia chiesto niente. La concessione va in `outgoing` (F8.49), che si chiama solo al tocco.
- **Il menu del file senza nome.** Il titolo apre il menu solo se è il nome di un file: senza `FluidViewerInfoProvider` il titolo è «2 di 5» e le azioni tornano nel vecchio «Altro».
- **«Apri con…» con un `file://`.** Un'altra app non può leggerlo (`FileUriExposedException`): serve un `FileProvider` o un `Uri` che l'altra app sa aprire (la galleria ha un suo provider in sola lettura, `VisoriPackageProvider`). Se l'azione lancia un'eccezione, la scheda dice «Nessuna app può aprire questo file».
- **L'app che riapre sé stessa.** Un'app che è il visore predefinito di un tipo (Pampa Archive per i PDF) e scrive il suo «Apri con…» con `Intent.createChooser` o un `ACTION_VIEW` nudo si ritrova fra le scelte, o si riapre. Le voci di serie del visore non lo fanno più (F8.30); un «Apri con…» dell'app passa da `FluidOpenWith.openWith(context, uri, tipo, nome)`.
- **La tab bar nascosta che dichiara ancora il suo spazio.** Un'app che non disegna la tab bar sopra il visore e lascia
  `LocalFluidBottomInset` a quello della tab bar tiene la fila in basso alta di ~86 dp (F6C.20, riprese del 23
  novembre): in quel sottoalbero lo spazio va a zero.
- **Una sorgente avvolta perde le capacità.** Il preset riconosce le capacità facoltative di una sorgente con un cast
  (`FluidPageNotes`): un involucro `object : FluidPageSource by source` (una cache, la prima pagina già resa) le perde, e
  «Note del relatore» sparisce. L'involucro deve implementare anche quelle della sorgente (la galleria: `VisoriWarmPage`,
  F6C.20).
- **Il pannello vuoto per un file di famiglia.** Il telaio non sa leggere `FluidViewerDocument.details`: senza `officeInfo()`, `fluidArchiveViewerInfo()` o `fluidDataViewerInfo(…)` nel `FluidViewerInfoProvider` il pannello mostra solo nome e dimensione.
- **La tinta su un documento.** La tinta di C è solo per audio, eseguibile, sconosciuto e archivio: una pagina `Custom` di lettura non la mette.
- **Robolectric non ha i decodificatori.** `PdfRenderer` (pdfium) e `ImageDecoder` non decodificano sulla JVM, e le librerie native (libarchive, Filament) non si caricano: le prove della galleria passano il contenuto di quei file o una famiglia finta con i tipi veri; quelli veri si provano sul dispositivo (`connectedDebugAndroidTest` dei moduli).

## Cosa è verificato dai test

- `F8p49FileExitTest` (engine-viewer, Robolectric col visore vero, F8.49): con `outgoing` niente si chiede disegnando,
  né sfogliando; ogni tocco su Condividi, Apri con… e Copia chiede una volta col suo gesto; l'intent porta l'indirizzo
  col permesso di lettura, e «Copia» mette negli appunti un `ClipData` col tipo del provider che chi incolla legge (e
  prima del tocco no); il tasto del foglio chiede una volta e il foglio torna dopo `recreate()` senza chiedere; un
  rifiuto, un errore e un `file://` non fanno partire niente; senza `outgoing` il modo di prima. `F8p49EnglishViewerTest`:
  con `FluidLabels.english()` il visore è in inglese senza passargli parole. `F8p49ViewerWordsTest` (engine-ui) e le
  `F8p49…EnglishTest` dei moduli: ogni parola in inglese, nessun campo rimasto italiano.
- `F9p17AriaViewerUiTest` (sample, F9.17): lo slot `overlay` con «Chiedi ad Aria», a tutto schermo e nel foglio. Il
  campo sta sopra la capsula degli strumenti e a 8 dp dalla tastiera, una volta sola; nascoste le barre non si
  sposta; un tocco sul file rimpicciolisce Aria e le barre restano, il tocco dopo le nasconde; sfogliare non la
  rimpicciolisce (F9.16d, seguito); aprire uno strumento la rimpicciolisce; l'indietro chiude prima Aria, poi lo strumento, poi il
  visore o il foglio; nel foglio la superficie è contenuto del foglio. Le stesse prove, col visore montato col ripiego
  (una `Box` attorno), sono **rosse** sul codice di prima. `F9p17AriaViewerBoardsTest` fa le catture (una foto vera,
  un PDF finto, il ripiego a confronto); `F9p17SceneUiTest` prova la scena della galleria coi file veri.
  `F9p16d2ViewerScrollTest` (sample, F9.16d, seguito): con Aria aperta le pagine di un PDF finto si scorrono e Aria resta,
  a tutto schermo e nel foglio; il foglio non si chiude; il tocco e l'indietro la chiudono. `R7c4ViewerPinchTest`
  (sample, R7-C4): il pizzico sulla foto (un dito fermo, l'altro che allarga, alzando prima l'uno o l'altro) lascia Aria
  aperta e le barre in vista, a tutto schermo e nel foglio; il tocco di un dito la chiude.
- `F8p27ViewerSheetTest` (sample, Robolectric col vetro vero e il dito vero, F8.27): il foglio di serie con la X in alto a
  sinistra, condividi a destra e «i» in basso, niente indietro, a tutta larghezza fin sotto la barra di stato; la X
  chiude e l'app lo sa a uscita finita; il dito in giù chiude una foto a 1×, non una foto ingrandita né col pannello info
  aperto; il dito in su apre il pannello; di lato si sfoglia; un testo scorso non chiude e in cima sì; condividi apre il
  foglio di condivisione con «Apri nell'app predefinita», che manda `ACTION_VIEW` sull'Uri `content://` col tipo e il
  permesso di lettura; la sovrapposizione resta; **la X e condividi tirate verso gli angoli, «i» e il tasto a sinistra
  della fila in basso tirati di lato, restano interi dentro il foglio e i suoi angoli**, e **un tasto di vetro a sé negli angoli del foglio** esce senza la
  tenuta dei bordi (la posa senza bordi di `d9a1c42`) e con la tenuta resta dentro, posato sul bordo e schiacciato. Il
  vetro premuto si misura dalla posa vera della pressione del tasto, trovata nel suo nodo `fluidPressPlacement`.
  `F8p27SheetFramesTest`: i fotogrammi a 30 al secondo della salita, della chiusura col dito e del ritorno con la X, in
  chiaro e in scuro (`sample/build/reports/f8-27`): arriva sotto la barra di stato senza superarla, il velo cresce con la
  salita fino al 23%, il dito lo porta giù e il velo si schiarisce, dopo il rilascio scende soltanto e senza salti.
  `F8p27PageSheetTest` (engine-ui, JVM): la corsa del foglio pagina che atterra senza superare la cima; l'uscita col dito che parte da dove l'ha
  lasciato il dito, alla sua velocità, senza salti (e la somma di prima, che usciva in tre fotogrammi).
  `DataTypeActionsTest` (engine-viewer-data): l'allegato di una mail si apre nel foglio sopra il messaggio, e la X torna al
  messaggio.
  `F8p27bSheetBirthTest` (sample, Robolectric, F8.27b), **con un fondale vero sotto l'host come nella galleria** (con
  `backdrop = null` il difetto non c'è): fotogramma per fotogramma, il visore nasce una volta sola e fuori dal vetro del
  foglio, sotto lo schermo; dal primo fotogramma della molla all'arrivo non si ricompone e non si rimisura; in salita è
  opaco (M1b), e quando sfuma non ha uno strato suo (`ModulateAlpha`); il primo fotogramma visibile è nel primo quarto della corsa (questa,
  al PC, è solo una guardia: l'orologio delle prove non sente il costo di un fotogramma).
  `F8p27bShareRecreateTest` (sample, F8.27b): il foglio di condivisione del visore aperto resta aperto dopo
  `ActivityScenario.recreate()`.
- R5 (`review/R5/w2`): `R5c1ViewerSheetTest` (sample: il «Condividi» dell'app dato ai file o messo nella barra è quello del
  tasto del foglio, senza resta il foglio dell'engine; il riquadro col nome del file senza rifare il visore nella salita; la
  capsula assente con una pagina e presente con tre), `R5c1MailAttachmentTest` (engine-viewer-data) e
  `R5c1ArchivePreviewTest` (engine-viewer-archive): condividi in alto a destra col nome del file, l'allegato e la voce
  aperti dopo `recreate()`, il nome per TalkBack; in `F7p33fStatusBarTest` la maniglia dei gesti dopo una rotazione.
- `PdfPagesPresetUiTest` (engine-viewer-pdf, Robolectric, F8.31, rosse sulla base `486fc43`): la password (errore, nuovo
  tentativo, pagine), «Indice» in «•••» che porta alla pagina, i collegamenti (interno, esterno, `javascript:` assente), il
  testo per TalkBack, la presa lunga e «Copia», lo sconosciuto con «Non riesco ad aprirlo». Sul dispositivo
  `FluidPdfDeviceTest` ([`../moduli/viewer-pdf.md`](../moduli/viewer-pdf.md)).
- `FluidViewerTraceTest` (engine-ui, JVM): il fondo per tipo, la soglia e l'inversione della chiusura, il pizzico di Gallery-2, i tempi delle barre, la miniatura giusta dopo uno sfoglio.
- `FluidFileViewerUiTest` (sample, Robolectric): pizzico, sfoglio e chiusura che non litigano, info dal gesto e dal tasto, lo strumento nella capsula della shell, il video che si ritira al tocco, il collegamento e la ricreazione, le liste vuote.
- `FluidViewerPresetsTest`, `FluidViewerPresetsUiTest`: immagine (zoom, animazione sulla pagina ferma), testo (pezzi, «Trova», a capo, colori), sconosciuto (eseguibile, nome tagliato, azioni che falliscono).
- `FluidMediaPagesPresetTest`, `FluidMediaPagesPresetUiTest`: video e audio (Play, seek, durata ignota, errori), pagine (cache, miniature, zoom accessibile, riprova).
- `F8p96ArchiveViewersTest` (sample, Robolectric, vetro vero, F8.96): il foglio Informazioni di un PDF con una sola «FILE» (una riga Nome, Tipo e Dimensione, niente MIME) e di una cartella con «CARTELLA»; la scheda audio sul tablet in orizzontale (1280 × 730 dp) col lettore tutto nella colonna senza scorrere; «−0:03» prima di Play da un file aperto con `rememberFluidViewerFiles` e una sessione che non sa la durata.
- `F8p60AudioPlayButtonTest` (sample, Robolectric, vetro vero, F8.60): la scheda audio com'era sul Tab S9 (tema chiaro, nessuna copertina, sessione ferma senza durata né salti); il tasto al centro è un pulsante col nome «Riproduci» e il glifo si stacca dal disco nei pixel, e dopo il tocco lo stesso con «Pausa».
- `FluidViewerFormsTest` (engine-viewer) e `FluidViewerFormsPresetTest` (engine-ui): `Pages` col foglio e il conteggio che cresce, `Grid` con fogli, unioni e blocchi, `Custom` con fondo, «Trova» e azioni; la pagina nera `Custom` non zoomata.
- `FluidViewerMixUiTest`, `FluidViewerReadingMatrixTest`, `FluidViewerInfoContrastUiTest` (sample): i preset di «D · Mix», la tinta solo dove va, il pannello a Medium, Large e laterale, il contrasto di titolo e capsule.
- `F7p33LightContentTest` (sample, Robolectric, F7.33): la chrome e il menu di «Leggi testo» sopra una foto bianca e una pagina bianca, nei due temi: ogni scritta a 4,5:1 e ogni simbolo a 3:1 contro il fondo vero, l'inchiostro scuro sopra la carta in tema scuro; la foto che si ingrandisce sotto la barra fa rileggere la sonda e girare la barra, e fotogramma per fotogramma l'inchiostro passa di lato una volta sola (i fotogrammi in `sample/build/reports/f7-33/giro`). `F7p33bGroupCoherenceTest` (F7.33b): la riga di «Leggi testo» sopra la carta e il tavolo scuro gira tutta insieme. `F7p33cStraddleTest` (F7.33c): a cavallo resta del tema, nei due temi, con ogni comando a 4,5:1 o 3:1. `F7p33dViewerGlassTest` (F7.33d, con la lettura vera della sonda): il menu della selezione sopra la carta, con la foto ingrandita, ha le voci scure a 4,5:1; la barra in alto a cavallo segue il tema dell'app. `F7p33d2MenuNearBarTest` (F7.33d2): il menu vicino alla barra si vede intero, e la striscia della barra non copre il livello dello schermo (due riquadri di prova restano visibili, sopra la riga del titolo e sotto i tasti).
- `FluidDocumentJourneyUiTest` (sample) e `F6cDocumentViewerTraceTest` (engine-ui): l'apertura dalla miniatura per ogni tipo e il ritorno, a 360 e 412 dp.
- `VisoriGalleryTest` (sample): ogni tipo di serie si apre col suo preset; **ogni file di ogni famiglia si apre dalla sua miniatura col suo modulo**; il video si ferma quando lo si sfoglia via e riprende come sceglie l'app; lo strumento prende la barra; lo sconosciuto non è mai un vicolo cieco; **«Senza moduli» non è mai un vicolo cieco** e rimette le famiglie uscendo; **la pagina «Pesi» legge `families.json`**; la rotta col collegamento e il ripristino; **i tipi di Universal Converter col loro preset**.
- `FluidFileThumbnailsTest` (engine-viewer, Robolectric): testo e codice disegnati, l'icona del documento per lo sconosciuto e l'APK illeggibile, la cache (stessa istanza, richiesta doppia, altri colori, senza moduli), il tetto di memoria, il tempo massimo con un decodificatore che si blocca, il file sparito e la famiglia che cade.
- `VisoriMiniatureTest` (sample, Robolectric): **ogni file del corpo di prova ha una miniatura non vuota e non uniforme**, in chiaro e in scuro, e i tipi con un contenuto lo mostrano; «Senza moduli» testo e codice hanno la loro e gli altri l'icona; **l'apertura dalla miniatura di un JSON e di un archivio parte dall'immagine vera e ci torna** (i fotogrammi in `sample/build/visori-apertura`). `VisoriTavolaTest`: le schermate della galleria nel formato del telefono, per la tavola prima e dopo.
- `FluidViewerTypeActionsUiTest` (sample, Robolectric, 412 e 360 dp): «•••» su PDF, slide, audio, foglio, JSON e sulle pagine vere di XLSX e PPTX della galleria, con le voci giuste e nessuna in comune col nome; «Vai a pagina…» porta alla pagina, le note sono quelle della slide, la velocità cambia il player e il timer lo mette in pausa, «Vai alla cella…» porta la riga in vista, «Espandi tutto» e «Comprimi tutto» aprono e chiudono l'albero, una pagina senza azioni ha «Nascondi controlli»; in basso «•••», l'azione del tipo e condividi in fila, nello schermo.
- `FluidViewerFileMenuTest` (engine-ui, JVM) e `FluidViewerFileMenuUiTest` (sample, Robolectric, 412 e 360 dp): il nome senza estensione; il titolo come elenco a discesa col suo nome; le voci giuste per un PDF, un audio di un'app di prima, un archivio e uno sconosciuto; quelle dell'app solo se date; Informazioni che apre il pannello; nessuna voce doppia fra il titolo e «•••»; «2 di 5» sotto il nome e nessun bersaglio della barra sopra un altro, anche con un nome lungo.
- `F8p18BudgetResumeTest` (sample, Robolectric, F8.18): un documento di 5000 pagine con le bitmap del registro della memoria vero: la barra di tutto il documento (anche il cursore di TalkBack) porta a pagina 4000 e in fondo, si rendono meno di quaranta pagine e solo vicino a dove la colonna si ferma, la memoria resta sotto il tetto, a metà documento la maniglia sta a metà; la ripresa della pagina e dello zoom e del testo dalla riga, il salvataggio a riposo, la posizione offerta quando il file è cambiato; un audio riparte dall'inizio e non salva niente (F8.18b).
- `F8p57FullScreenViewerTest` (sample, F8.57): il visore che copre la navigazione larga (barra laterale, tab bar in alto,
  rail), fuori dall'albero di TalkBack a visore fermo, senza che la miniatura o la barra si muovano in nessun fotogramma,
  col tasto Indietro sopra la colonna che risponde al dito, di ritorno alla chiusura e col dito dell'indietro predittivo,
  spento con l'opzione.
- `F8p105PhoneViewerPillTest` (sample, F8.105, 411 dp): la foto e il file sconosciuto tolgono la pillola (TalkBack, il
  dito, il pixel), che torna al suo posto alla chiusura senza sparire o ricomparire fra un fotogramma e l'altro; il tocco
  sulle barre e il gesto indietro annullato non la riportano, la chiusura col dito sì; il visore del testo tiene la
  capsula con «Trova»; le forme larghe come con F8.57 (`F8p105WideViewerTest`).
- `F6cViewerTraceTest` e le tracce `tools/glassbench/traces/f6c/` (`visore-apre`, `visore-barre-tocco`, `visore-info-su`, `visore-chiude-giu`, `visore-chiude-pizzico`, `video-comandi` contro B3, `pdf-pagine`, `testo-trova`, e le aperture dalla miniatura di F6C.10), a 120 Hz: il movimento si giudica dai fotogrammi.

## Dove guardare

| cosa | file |
|---|---|
| la rotta, il pager, i gesti, l'apertura dalla miniatura | `engine-ui/.../ui/fluid/viewer/FluidFileViewer.kt` |
| il foglio (F8.27): la forma, i `CompositionLocal` portati dentro, la chiusura a uscita finita | `FluidViewerSheet.kt`; il foglio pagina in `FluidGlassSheet.kt` (`FluidGlassPageSheet`, `fluidPageSheetTravel`) e `FluidGlassModalSheet.kt`; i tasti premuti dentro il foglio con la tenuta comune (`FluidPress.kt`, `fluidPressClip`); «Apri nell'app predefinita» in `share/FluidShareActions.kt` |
| la chrome, gli strumenti, le barre di sistema | `FluidViewerChrome.kt` |
| il titolo e il menu del file, la stampa | `FluidViewerFileMenu.kt`, `FluidViewerPrint.kt`; in `engine-viewer` `FluidViewerFileCommands.kt` e `FluidViewerExit.kt` (F8.49) |
| le parole dei visori (F8.49, F8.52) | `FluidViewerWords.kt` (il gruppo, in `FluidLabels.viewer`) e le classi `…Strings` accanto ai preset e in ogni modulo delle famiglie |
| «•••» e le azioni del tipo | `FluidViewerTypeActions.kt` (`viewerTypeActions`, `FluidPageNotes`, «Vai a…»); le voci nei preset |
| le capacità del documento (F8.31): password, indice, collegamenti, testo e selezione | `FluidPageCapabilities.kt` (i contratti), `FluidPagesFeatures.kt` (la richiesta della password, il foglio dell'indice, i bersagli, la selezione), agganciati in `FluidPagesPreset.kt` |
| i contratti | `FluidViewerContent.kt` |
| il pannello info e il profilo di «D · Mix» | `FluidViewerInfo.kt` |
| il pizzico che chiude | `FluidViewerPinch.kt` |
| i preset | `FluidImagePreset.kt`, `FluidMediaPreset.kt`, `FluidPagesPreset.kt`, `FluidTextPreset.kt`, `FluidGridPreset.kt`, `FluidCustomPreset.kt`, `FluidUnknownPreset.kt` |
| i decodificatori e il registro | `engine-viewer/` ([`../moduli/viewer.md`](../moduli/viewer.md)) |
| le miniature | `engine-viewer/.../FluidFileThumbnails.kt` (la funzione pubblica e la cache), `FluidThumbnailPainter.kt` (gli attrezzi), `FluidBuiltinThumbnails.kt` (testo, codice, APK, immagini, PDF); nelle famiglie `DataThumbnail.kt`, `FontThumbnail.kt`, `SceneThumbnail.kt`, `ArchiveThumbnail.kt`, `OfficeThumbnail.kt` |
| le famiglie | `engine-viewer-office/`, `-archive/`, `-data/`, `-graphics/`, `-3d/`, `-ar/`, `-all/` ([`../moduli/viewer-famiglie.md`](../moduli/viewer-famiglie.md)) |
| la galleria | `sample/.../ViewerGallery.kt`, `sample/.../viewer/` (`VisoriViewer.kt`, `VisoriFiles.kt`, `VisoriFamilies.kt`, `VisoriDetails.kt`, `VisoriPesi.kt`, `VisoriSenzaModuli.kt`) |

**Versione.** 4.0 (F6C): telaio F6C.1, preset F6C.2 e F6C.3, modulo F6C.4, prima galleria F6C.5; registro e forme `Grid` e `Custom` F6C.8, preset «D · Mix» e pannello info F6C.9, apertura dalla miniatura F6C.10, famiglie F6C.11–F6C.14 e F6C.16, galleria rifatta e schede F6C.15; le miniature vere F6C.17; lo scurimento F6D.1; il nome con «⌄» e il menu del file F6C.19; il foglio di serie F8.27; le
parole in inglese e l'indirizzo solo al tocco F8.49; l'inglese delle famiglie, dei dati (date e numeri nella Locale), della ricerca e delle licenze F8.52.

<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/schermata.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Schermata e scheletro

Questa famiglia e' lo scheletro di ogni pagina dell'app: la schermata che scorre (`FluidScreen`), il titolo
grande che si ritira in una barra di vetro, il bordo elastico e il «tira per aggiornare», il fondale colorato
(`FluidAmbient`) che il vetro ha da rifrangere, e tutto cio' che serve quando la finestra e' larga: colonne,
larghezza di lettura, lista+dettaglio, pannelli e barra laterale. In fondo ci sono i due strumenti per le liste
lunghe: lo scorrimento rapido e l'indice di sezione.

**Modello mentale.** Una schermata e' *una `LazyColumn` a tutto schermo*: il titolo grande e' il primo item
della lista (contenuto, non chrome) e la barra di vetro compare sopra solo quando qualcosa passa sotto la barra
di stato. Da qui discende quasi tutto: niente anello di retroazione fra altezza della barra e padding, «torna in
cima» arriva davvero in cima, e il contenuto *deve* essere un `LazyListScope` (la regola «una lista dentro una
lista non scorre»). Sullo schermo largo la schermata non sa di essere su un tablet: le dice la larghezza un solo
numero (il margine laterale), e i pannelli stanno *sopra un fondale solo*.

Le barre di navigazione e di azione (tab bar, capsula, ricerca) sono in [barre.md](barre.md); la barra di pagina
ancorata all'host delle pagine (`FluidPageChrome` e relative) e' in [pagine.md](pagine.md) e
[pagine-back-e-barra.md](pagine-back-e-barra.md): qui si cita soltanto il punto di contatto. Il materiale e i modali: [../regole.md](../regole.md), [../design-system.md](../design-system.md).
Catalogo completo delle firme: [../api/schermata.md](../api/schermata.md).

## Chi mette cosa: inset, padding, fondale (regola trasversale)

Ogni errore di layout di questa famiglia e' un'attribuzione sbagliata fra app, shell e schermata.

| spazio | lo mette | come arriva ai contenuti |
|---|---|---|
| sopra: barra di stato + riga dei controlli (46 dp) | `FluidScreen` | `contentPadding(top = topBarHeight)`; `FluidScreenDefaults.topBarHeight()` se serve saperlo |
| sopra: il velo sotto la riga (per un overlay in alto) | `FluidScreen` | `FluidScreenDefaults.topOverlayInset()` (F8.62): dove il velo finisce; un overlay in alto sta da lì in giù |
| sotto: barra di sistema | `FluidScreen` | `WindowInsets.navigationBars` dentro `bottomContentPadding` |
| sotto: la tab bar flottante | la **shell**, una volta | `ProvideFluidChrome(bottomInset = FluidFloatingTabBarDefaults.ContentInset)` → `LocalFluidBottomInset`, letto da ogni `FluidScreen` |
| sotto: una banda sopra la barra, o una capsula | la shell | `FluidFloatingTabBarDefaults.contentInsetWithAccessory(h)` / `FluidFloatingCapsuleDefaults.contentInset(placement, h)` come `bottomInset` (sono insiemi **comprensivi della barra**, non da sommare a `ContentInset`) |
| sotto: aria dopo l'ultima riga | `FluidScreen` | `ContentBottomSpacing` (28 dp) |
| sotto: altro che solo questa pagina sa | la pagina | `extraBottomPadding` |
| ai lati | `FluidScreen` | `fluidScreenPadding(...)`: 20 dp o, su schermo largo, quanto serve a tenere la colonna a `contentMaxWidth` |
| margini e `navigationBarsPadding()` **della barra** | chi posa la barra | mai la barra stessa (vedi [barre.md](barre.md)) |

`bottomContentPadding(extra) = barra di sistema + LocalFluidBottomInset + extra + 28 dp`. La barra di sistema c'e'
gia': non passarla come `extraBottomPadding` (la galleria di esempio lo fa, ed e' un doppione innocuo ma inutile).

**Il fondale e chi lo dipinge.** Una `FluidScreen` e' opaca (`colorScheme.background`) e registra due cose: il
proprio corpo (per il vetro della chrome) e, se ha `ambient`, un secondo layer col fondale. Se *qualcuno sopra di
lei* ha gia' messo un fondale (`FluidAmbientSurface`, quindi `LocalFluidCanvasBackdrop`), vince quello: la schermata
non dipinge il suo e non si rende opaca, perche' «una finestra, un fondale». E' cosi' che tre pannelli non
sembrano tre telefoni appoggiati con due cuciture.

**Una lista dentro una lista non scorre.** `FluidScreen` e' una `LazyColumn`: dentro, una seconda `LazyColumn` (o una
griglia pigra) con altezza non limitata fa sollevare un'eccezione a Compose, e con altezza limitata prende il gesto e la pagina resta ferma —
il titolo non si ritira, il bordo elastico non si sente. E' la trappola in cui si cade convertendo una schermata
esistente (`ADOZIONE.md`, fase 5). Si risolve emettendo gli elementi come item della lista della pagina:
`items(...)`, `fluidGridItems(...)` per le card in righe, `fluidColumns(...)` per sezioni brevi in colonne. Per una
pagina che *deve* tenere una griglia propria si usa il titolo che si ritira senza `FluidScreen` (sotto).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| una pagina che scorre col titolo grande e la barra di vetro | `FluidScreen(title) { item { … } }` (sotto `Liquid` il contenuto passa sotto la barra sciogliendosi nel colore del fondo: sezione «Il bordo dello scorrimento») |
| il bordo dello scorrimento su una barra mia (un overlay, una capsula, una barra in basso) | `FluidScrollEdge(backdrop, edge, height, exports = …)`, con il ripiego scelto da te dove `fluidScrollEdgeAvailable()` e' falso |
| una pagina di dettaglio (apri una riga, leggi, torna) | `FluidContainerScaffold(title, onBack, hero, secondary)` — o direttamente `FluidScreen(onBack = …)` |
| tira per aggiornare | `FluidScreen(isRefreshing, onRefresh)`; l'app deve far passare `isRefreshing` da `true` a `false` |
| aggiornare da tastiera (Ctrl+R / F5) | `FluidChromeController.refreshFront()` dal gestore dei tasti |
| titolo che si ritira + barra su una pagina che **non** puo' essere una `FluidScreen` (griglia propria, foto in testa) | `rememberFluidTitleCollapse` + `FluidCollapsingTitle` + `FluidCollapsingTopBar` + `fluidTitleCollapseOrigin` + `rememberFluidTitleSnapFling` |
| bordo elastico su una lista mia | `rememberFluidEdgeOverscroll(listState)` (o griglia, o `ScrollState`) + `fluidOverscrollEdge` + `fluidOverscrollContent`, e `overscrollEffect = null` |
| una pagina che sulla tavoletta resta una colonna di lettura | niente: `contentMaxWidth` (760 dp) e' gia' il default di `FluidScreen` |
| lo stesso, ma per un elemento fuori da `FluidScreen` (pannello, overlay, corpo di una pagina intera) | `Modifier.fluidReadingWidth(max)` |
| sezioni brevi in 1–3 colonne secondo la larghezza | `rememberFluidScreenMetrics` → `FluidScreen(metrics = …)` + `fluidColumns` |
| card dello stesso genere in righe da N, restando pigre | `fluidGridItems(items, columns = metrics.columns(...), key)` |
| quante colonne per una `LazyVerticalGrid` di tessere | `fluidGridColumns(available, minItem)` |
| elenco a sinistra e cosa scelta a destra (tablet) | `FluidListDetailScaffold` (+ `FluidDetailContent`, `FluidDetailPlaceholder`) |
| l'elenco largo finché niente è aperto, poi elenco + dettaglio che entra da destra (con la barra laterale che si ripiega) | `FluidListDetailScaffold(ambient, showDetail = aperto, …)` (F8.81; da R38 · E-121 propaga anche `LocalFluidRouteFront` a elenco e dettaglio) |
| impostazioni a due pannelli da 840 dp in su e colonna sola sotto, con stato salvato e Indietro coerente con `LocalFluidRouteFront` (R38 · E-121) | `FluidSettingsPanes(state = rememberFluidSettingsPanesState(…), list = …, detail = …)` sopra `FluidListDetailScaffold` |
| barra laterale + un pannello, rail sul tablet verticale, un pannello sul telefono | `fluidPaneLayout` + `FluidPaneScaffold` + `FluidSidebar` |
| un fondale per tutta la finestra a piu' pannelli | `FluidAmbientSurface(ambient)` (lo fa gia' `FluidListDetailScaffold`) |
| un fondale per una schermata | `FluidScreen(ambient = FluidAmbient(tone, motif))` |
| salto fra sezioni (mesi, giorni, lettere) su una lista sezionata | `FluidSectionIndex` — **non** scorre, salta |
| lista lunga da scorrere trascinando una maniglia (con bolla «Marzo 2024») | `FluidFastScroller` — **non** salta fra sezioni, la posizione del dito e' la posizione della lista |
| i tasti in alto, **anche uno solo**: un'azione, una conferma tinta, un menu, la selezione, «Altro» | `FluidScreen(toolbar = { button("aggiungi", icona, "Aggiungi", onClick = …) })`, la barra dichiarata — [toolbar.md](toolbar.md). Fra una pagina e l'altra i tasti si trasformano da soli |
| «Non così»: i tasti di una pagina nuova nello slot `actions` (`FluidBarAction`) | `toolbar`: con `actions` l'engine non sa chi è ogni tasto, e fra due pagine i tasti compaiono e spariscono. Lo slot resta per le pagine già scritte |
| «Non cosi'»: due `LazyColumn` annidate, una `Surface` attorno a una `FluidScreen`, un `Scaffold` con `bottomBar` per la tab bar | emettere item nella lista della pagina; lo `Scaffold` toglie spazio alla pagina mentre la tab bar deve galleggiare **sopra** (vedi `ADOZIONE.md`, fase 5) |
| un titolo grande su più righe (l'oggetto lungo di una mail) | `FluidScreen(…, largeTitleMaxLines = 4)` (R36): senza, due righe come sempre (`FluidScreenDefaults.LargeTitleMaxLines`) |
| una pillola nitida subito sotto i tasti, anche con la tastiera aperta | `FluidScreen(…, overlayAboveChrome = { … })` (R39, P-77) |
| il velo in alto che non copre il composer con la tastiera aperta | `FluidScreen(…, topVeilWithIme = FluidTopVeilWithIme.ControlRow)` o `controlRowWhenTight(…)` (R38, P-77): di serie il velo resta intero |

**R36 · Il bordo elastico e il dito.** Dentro `FluidScreen` il bordo che si allunga in cima o in fondo non rientra mai col dito appoggiato, nemmeno fermo (il tiro per aggiornare resta armato anche oltre 1,2 s), e rientra appena la lista si ferma quando lo scorrimento arriva senza dito e senza lancio (TalkBack, `ScrollByOffset`, la rotella; MG-02). Una pagina web che scorre dentro la lista ha la precedenza sul bordo in fondo finché ha strada (M-34, [contenuto-web.md](contenuto-web.md)).

**R36.1 · Anche fuori da `FluidScreen`.** Una lista con `rememberFluidEdgeOverscroll` e `fluidOverscrollEdge` tiene il bordo sotto il dito fermo allo stesso modo: il modificatore guarda da sé il dito appoggiato, senza consumarlo. Dopo il rilascio senza lancio, e senza dito (TalkBack, `ScrollByOffset`, la rotella), rientra dopo 160 ms di quiete (1,2 s col tiro per aggiornare caricato), come nella R36 (FY-59).

## Una schermata tipica, dalla shell al contenuto

La shell (una volta, alla radice) fornisce il registro della chrome, lo spazio della tab bar e il bus «torna in
cima»; la tab bar flottante legge il fondale della pagina davanti da `activeBackdrop`. Modello: `Gallery` in
`sample/.../GalleryActivity.kt`.

La pagina davanti è la `FluidScreen` più esterna. Una `FluidScreen` composta **dentro** un'altra, come uno schermo
d'esempio alto 320 dp in una lista, non si registra presso la stessa chrome: niente fondale, niente «davanti», niente
aggiornamento. Fino alla 4.0.0 vinceva l'elezione perché si registrava per ultima. Da quel momento modali, menu e tab bar
campionavano solo lei, e la sfocatura del vetro ne stirava i bordi su tutto lo schermo. Una chrome nuova dentro una pagina
(`ProvideFluidChrome` attorno a un host di pagine annidato) la serve invece la sua prima `FluidScreen`.

```kotlin
@Composable
fun Shell(content: @Composable () -> Unit) {
  val chrome = rememberFluidChromeController()
  val scrollToTop = remember { FluidScrollToTopBus() }
  val fallback = rememberGlassBackdrop()
  val backdrop = chrome.activeBackdrop.value ?: fallback
  val tabScroll = rememberFluidFloatingTabBarScrollConnection()

  Box(Modifier.fillMaxSize()) {
    ProvideFluidChrome(
      controller = chrome,
      bottomInset = FluidFloatingTabBarDefaults.ContentInset,
      scrollToTop = scrollToTop,
    ) {
      // La connessione sta su un antenato delle pagine: e' da qui che la barra sente scorrere. `fluidChromePages`
      // (4.0, G1) fa del contenitore delle pagine lo scrittore di riserva della chrome: vedi sotto.
      Box(Modifier.fillMaxSize().fluidChromePages().nestedScroll(tabScroll)) { content() }
    }
    Box(
      Modifier
        .align(Alignment.BottomCenter)
        .navigationBarsPadding()
        .padding(
          horizontal = FluidFloatingTabBarDefaults.HorizontalMargin,
          vertical = FluidFloatingTabBarDefaults.BottomMargin,
        ),
    ) {
      FluidFloatingTabBar(
        items = tabs, selectedRoute = route, onSelect = onSelectTab,
        onReselect = { scrollToTop.request() },
        scrollConnection = tabScroll, backdrop = backdrop,
      )
    }
  }
}
```

La pagina:

```kotlin
@Composable
fun ElementiScreen(state: ElementiUiState, onOpen: (String) -> Unit, onBack: () -> Unit) {
  FluidScreen(
    title = "Elementi",
    subtitle = "Una riga che spiega la pagina",
    onBack = onBack,
    toolbar = {                                              // i tasti in alto si dichiarano, anche uno solo
      primary("aggiungi", FluidIcons.Add, "Aggiungi", onClick = state.onAdd)
    },
    titleFacets = listOf("12 elementi", "Aggiornato ora"),   // ruotano nella barra a titolo agganciato
    isRefreshing = state.isRefreshing,
    onRefresh = state.onRefresh,
    ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary) },
  ) {
    item { FluidSectionHeader(title = "Recenti") }
    item {
      FluidListGroup {
        state.items.forEachIndexed { i, item ->
          if (i > 0) FluidListDivider()
          FluidListRow(title = item.title, onClick = { onOpen(item.id) })
        }
      }
    }
  }
}
```

(`FluidSectionHeader`, `FluidListGroup`, `FluidListRow`: [../design-system.md](../design-system.md).)

## FluidScreen

**Cos'e'.** Una schermata a tutto schermo «nella forma di quelle di Apple»: il contenuto corre per tutta l'altezza, il
titolo grande e' il primo item dello scroll, e una barra compatta di vetro si materializza sopra solo quando il
titolo e' finito sotto. Esiste con questa forma perche' un `LargeTopAppBar` cambia il padding riportato dallo
`Scaffold` mentre si chiude, e il contenuto trema sopra lo scorrimento.

**Firma essenziale.**

```kotlin
@Composable
fun FluidScreen(
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  onBack: (() -> Unit)? = null,
  actions: @Composable RowScope.() -> Unit = {},
  titleFacets: List<String> = emptyList(),
  listState: LazyListState = rememberLazyListState(),
  isRefreshing: Boolean = false,
  onRefresh: (() -> Unit)? = null,
  horizontalPadding: Dp = FluidScreenDefaults.HorizontalPadding,     // minimo: puo' crescere
  contentMaxWidth: Dp = FluidScreenDefaults.ContentMaxWidth,         // 760 dp; Dp.Infinity = tutta
  itemSpacing: Dp = FluidScreenDefaults.ItemSpacing,
  extraBottomPadding: Dp = 0.dp,
  ambient: FluidAmbient? = null,
  overlay: @Composable BoxScope.(GlassBackdropState) -> Unit = {},
  metrics: FluidScreenMetrics? = null,
  toolbar: (FluidToolbarScope.() -> Unit)? = null,                  // 4.0: la barra dichiarata
  search: FluidSearchSpec? = null,                                    // 4.0: la ricerca della pagina
  barMinimize: FluidBarMinimizeBehavior = FluidBarMinimizeBehavior.Automatic,
  barMinimizeAdjustsInsets: Boolean = true,
  largeTitleMaxLines: Int = FluidScreenDefaults.LargeTitleMaxLines,
  topVeilWithIme: FluidTopVeilWithIme = FluidTopVeilWithIme.Unchanged,
  overlayAboveChrome: (@Composable BoxScope.(GlassBackdropState) -> Unit)? = null,
  content: LazyListScope.() -> Unit,
)
```

Tutti i parametri: [../api/schermata.md](../api/schermata.md).

**La barra dichiarata (4.0, F4A.2).** `toolbar = { … }` dice i tasti della barra in alto come un modello (icone,
scritte, principale tinta, conferma, indietro e Chiudi, spaziatori, gruppi, priorità, trabocco, titolo `Large`/`Inline`/
`None` e sottotitolo agganciato) e la barra li porta sul piano flottante: ogni cambio di stato si trasforma da solo.
**Vince su `actions`**, che resta identico per chi non lo usa; con `onBack` e senza un `back` o un `close` dichiarati
l'indietro lo aggiunge la barra. `search` (o `search(spec)` nel blocco, che vince) posa il `FluidSearchField` di oggi
sotto il titolo; F4B lo porta nella barra. Tutto in [toolbar.md](toolbar.md).

**Ritiro della barra (F4A.4).** Nel ritorno la lista riserva spazio al titolo e al campo anche quando la prima riga
è già scorsa fuori dal viewport. Lo spazio segue l'altezza misurata alla scala di testo corrente.
`Automatic` lo attiva solo per `FluidSearchPlacement.Principal`. `Never` conserva
il titolo che si aggancia, `OnScrollDown` ritira verso il fondo e `OnScrollUp` verso l'inizio. La lista recupera
lo spazio liberato durante il gesto, a meno che `barMinimizeAdjustsInsets = false`. Il campo principale risale
fino alla barra di stato e resta a portata di tocco. Dentro un host di pagine (giro di correzione di F4A) si ritirano
anche l'indietro, la barra dichiarata e la riga che riporta in cima, che l'host disegna: con la barra ritirata niente
resta sopra il campo. Il titolo e le azioni seguono la loro pagina; ciò che è uno per host segue la corsa delle due pagine
mentre si muovono ([pagine.md](pagine.md), «Una barra per host»).

**Comportamento.**

- *Il titolo.* Item 0 con chiave `"fluid:large-title"`, `heading()` per TalkBack, `displayLarge` su massimo due righe. Mentre
  si ritira **e' una sola copia**: quella della barra, trasformata sull'ancora del titolo grande (la copia nella
  lista fa solo posto e semantica). Il compatto e' il grande scalato di `0,62` (da 34 sp a circa 21), stessa
  famiglia e peso: due stili che si dissolvono l'uno nell'altro si leggevano come un titolo che «cambia font».
  L'ancora grande e' *calcolata* (padding + prima linea di base), non misurata: misurarla leggerebbe anche la
  traslazione dell'elastico e il titolo viaggerebbe al doppio della velocita' del suo contenuto. Solo l'ancora
  compatta e' misurata, da uno slot non trasformato, e convertita nelle coordinate **della schermata** (un rail a
  sinistra non la sposta piu'). **Le ancore restano mentre la schermata cambia larghezza a ogni fotogramma** (F8.93: la
  lista accanto alla barra laterale del tablet che si ripiega): il margine del titolo grande, che oltre la misura di
  lettura cresce con la larghezza, si aggiorna al suo posto e lo stato delle ancore non si rifà. Prima si rifaceva a ogni
  fotogramma, e il titolo spariva: la copia della barra (ancore nuove, non ancora misurate) e quella della lista
  (ricomposta un fotogramma dopo) erano spente tutte e due. **Lo stesso per la cima** (R39, E-155 di Pampa Archive): sul
  tablet, aprendo o chiudendo la barra laterale dalla forma in alto, la fascia sopra le pagine (`LocalFluidTopChromeBand`,
  il campo della ricerca che sale nella riga della capsula) cambia a ogni fotogramma, e con lei l'altezza della barra della
  schermata. Lo stato delle ancore si rifaceva a ogni fotogramma, e dentro le pagine di un host col vetro nuovo la copia
  della barra restava sull'ancora vecchia: per una decina di fotogrammi si vedevano due «Cerca», il secondo una
  trentina di px più a destra e 17 px più in basso, sopra i chip. Ora anche la cima si aggiorna al suo posto e il titolo è
  uno solo, fermo sopra i chip. La scena è in «Elementi nuovi» → R39 · Titolo grande e fascia del tablet.
  **Anche con l'host dentro la navigazione** (R39.3, E-155): con un `FluidNavHost` dentro la `FluidAdaptiveNavigation`, per
  esempio uno per scheda, aprendo o chiudendo la barra laterale, o ruotando il tablet, il titolo restava ingrandito e fuori
  posto, o spariva, fino al cambio di scheda. Ora resta sopra il primo elemento, della sua misura, durante la corsa e da
  fermo. L'app non cambia niente.
  **In una colonna stretta con ricerca fissa** (R39.4, E-155): al termine dello scorrimento il titolo poteva restare trasparente
  nella barra anche quando aveva spazio. La copia agganciata ora osserva il progresso separatamente, con e senza host. Quando il
  titolo cede il posto di proposito (spazio finito, conteggio al centro, selettore illeggibile) è come prima. L'app non cambia niente.
- *Col telefono in orizzontale il titolo parte agganciato* (F8.107, M-111 di Pampa Mail, scelta D-92 di Alessio). Con la
  finestra **più bassa di 480 dp e più larga che alta** (il confine dell'altezza compatta: un telefono in orizzontale; il
  Tab S9 in orizzontale, alto 753 dp, e un pieghevole aperto no) il titolo grande non si mostra: il titolo sta nella barra
  dalla prima apertura, come in iOS con l'altezza compatta, e la prima riga comincia sotto la barra (14 dp, lo spazio fra
  due elementi). Di serie, per ogni `FluidScreen` col titolo grande, senza parametri. L'elemento del titolo **resta** nella
  lista, vuoto (o col solo sottotitolo, se la barra non è dichiarata: quella dichiarata lo mostra sotto il titolo
  agganciato): gli indici non cambiano, quindi ruotando a metà scorrimento la riga in vista resta dov'era, e tornando in
  verticale il titolo grande torna com'era per la posizione della lista (in cima, grande). Si legge dalla configurazione
  (`screenWidthDp`, `screenHeightDp`), non dallo spazio della schermata: la tastiera che accorcia una pagina in verticale
  non ripiega il titolo. Una testata fatta dall'app (`rememberFluidTitleCollapse`, sotto) non cambia.
- *Il titolo agganciato che al centro non ci sta* (F8.107, M-110 di Pampa Mail). Il titolo agganciato sta al centro, coi
  margini uguali ai due lati; se così non ci sta intero (un campo sempre visibile a fine riga, tre tasti da un lato) si
  sposta nello spazio libero fra i controlli, il più vicino possibile al centro, come il titolo della barra di iOS, e si
  tronca solo se non ci sta nemmeno lì. L'ancora del morph si misura da quel posto, quindi il titolo grande arriva lì. Con
  la finestra larga almeno 600 dp il campo della barra in alto gli lascia il posto: vedi [toolbar.md](toolbar.md),
  «Ricerca»; sotto (il telefono in verticale) il campo resta lungo e il titolo agganciato non gli sta accanto.
- *Il morph e' saldato allo scroll* (progresso = scostamento/corsa, nessuna molla in mezzo) e **un fling finisce sempre in una delle
  due case**: `FluidTitleSnapFlingBehavior` continua dentro il fling, scatta al piu' vicino (soglia: meta' corsa)
  con la molla critica del chrome; un nuovo tocco la interrompe. Con animazioni ridotte scatta senza molla.
- *Il morph non c'e' quando*: animazioni ridotte, `fontScale >= 1,3`, titolo su piu' di una riga, o titolo compatto
  che esce dal suo slot (`hasVisualOverflow`). Allora le due copie si dissolvono con una finestra disgiunta
  (il grande sparisce fra il 60% e il 78% della corsa, il compatto entra fra l'82% e il 100%: mai entrambi leggibili);
  con animazioni ridotte il passaggio e' secco a progresso 1.
- *Il vetro compare prima del titolo agganciato*: appena qualcosa passa sotto l'orologio. Dalla 4.0, col materiale `Liquid`, il
  «vetro» della barra e' il **bordo dello scorrimento** (sezione sotto): una striscia in cui il contenuto si scioglie nel colore
  del fondo, che sostituisce la fascia, e lo stesso in fondo sopra la tab bar. Sotto Android 13 e con `Classic` resta la fascia
  di sempre. Intensita' = max di due rampe, 8 dp di zona morta + 64 dp di rampa dallo scostamento, e il progresso del titolo
  meno il suo 16% iniziale (`GlassCollapseDeadZone`); cosi' in cima la pagina resta pulita e la striscia non disegna ne' cattura.
- *`titleFacets`*: a titolo agganciato la barra mostra a rotazione, ogni 2,4 s, il nome della pagina e poi le
  faccette (un conteggio, uno stato); il nome e' sempre il primo e quello a cui si torna, e tornando in cima si
  azzera. A faccetta attiva il titolo esce verso l'alto e la faccetta entra dal basso (una ruota sola).
- *Tocco sulla riga dei controlli* (46 dp, sotto la barra di stato): torna in cima (`animateScrollToItem(0)`), con
  nome accessibile `FluidLabels.scrollToTop`. `FluidScrollToTopBus.request()` fa lo stesso su ogni schermata
  **davanti**: e' il «riseleziona la scheda» della tab bar.
- *L'area di tocco dei controlli della barra non dichiarata* (R38, MG-10 di MyCloud Gallery). La riga è alta 46 dp (`FluidScreenDefaults.ControlRowHeight`, e non cambia), e i tasti di vetro
  hanno un'area di tocco di 48 dp: dentro la riga si fermava a 46, e l'accessibilità (ATF) misurava 92 px a 2 px/dp invece di almeno 95 per **Indietro** e per ogni `FluidBarAction`
  di `actions` (la barra dichiarata con `toolbar { }` aveva già i suoi 48 dp da F6B.8b). Ora la riga dei controlli lascia al tasto la sua altezza e lo centra nella riga da 46: l'area di tocco
  esce di 1 dp sopra e di 1 dp sotto, come quella dei tasti della barra dichiarata; il disegno e il centro dei tasti non si muovono. **Con un tetto di 48 dp**: un'azione alta (un testo al 200%) non fa crescere la riga. Prova: `R38MG10TouchTargetTest` (a 100% e a 200%,
  scuro, da destra a sinistra, barra libera e barra dichiarata).
- *Titoli e controlli*: a titolo agganciato il margine laterale e' `CompactTitleInset` (86 dp: 16 fino al vetro, 46 di vetro e 24 di respiro) o, se i controlli di
  un lato sono piu' larghi, la loro misura + 8 dp, **uguale sui due lati** perche' il titolo resta al centro (3.0.1:
  prima con tre azioni un titolo lungo correva sotto i tasti).
- *`contentMaxWidth`*: oltre quella larghezza il margine cresce e la colonna resta centrata, **titolo grande
  compreso**. Dalla R39 anche il campo in basso con gli eventuali tasti vicini rispetta questo limite (P-90).
  La barra agganciata e i due overlay restano larghi quanto lo schermo. Se la
  colonna risulta piu' larga di 760 dp (hai passato un `contentMaxWidth` piu' grande, p.es.
  `FluidColumnsDefaults.WideContentMaxWidth`) la schermata spegneva da se' il motivo del fondale
  (`FluidAmbient.showMotif = false`); dalla 4.0 (R5 C9) il motivo non c'e' piu' e la lavata resta come sempre.
- *`overlay`*: chrome flottante che deve campionare la pagina **senza farne parte** (indici, scorrimento rapido,
  capsule, controlli contestuali). Riceve il backdrop del corpo. Il contenuto normale va in `content` e resta
  solido; un indice dentro `content` campionerebbe se stesso. Dentro l'overlay `LocalFluidPageBar` e' nullo.
  **Nell'host delle pagine** l'overlay sta sotto la barra e sotto il suo velo (il bordo dello scorrimento
  che scende 1,4 × `FluidScrollEdgeDefaults.ControlHeight` sotto i tasti). Nell'host (`FluidNavHost`, `FluidPageHost`) la barra si disegna sopra le pagine. Un pezzo in alto (la
  `FluidJumpPill` «N nuove ↑») va da `FluidScreenDefaults.topOverlayInset()` in giù (F8.62, M-78 di Pampa Mail): dove
  finisce il velo, con la barra di stato, la fascia della tab bar in alto, la riga dei tasti (anche con la ricerca nella
  barra, col rail) e la coda del velo di quel materiale. Sopra quel bordo un overlay non si vede ma si tocca.
- *`topVeilWithIme`* (R38, P-77 di PampAI; `FluidTopVeilWithIme`): il velo in alto **mentre la tastiera è aperta**. Di
  serie (`Unchanged`, e tutte le firme senza il parametro) è quello di sempre. `ControlRow` accorcia la coda sotto la
  riga dei tasti a una rampa di 0,2 × `FluidScrollEdgeDefaults.ControlHeight` (9,2 dp), sia del bordo dello scorrimento
  sia della fascia di ripiego (34 dp): il composer di una chat sul telefono in orizzontale resta fuori dal velo.
  `controlRowWhenTight(roomNeeded)` lo fa solo se fra la fine del velo intero e la cima della tastiera aperta restano
  meno di `roomNeeded` (deciso con l'altezza finale della tastiera; la schermata conta alta quanto la finestra). Dietro
  la riga dei tasti velo e sfocatura restano quelli di serie (mai meno: titolo e tasti si leggono come sempre; la fascia
  di ripiego taglia la coda con una maschera in coordinate assolute, senza cambiare misura). Il passaggio segue
  l'animazione della tastiera fotogramma per fotogramma; col movimento ridotto avviene in una volta. Una tastiera già
  aperta che cambia altezza (suggerimenti, emoji) non riallunga il velo; alla soglia di `controlRowWhenTight` il velo
  passa con la tastiera. Se l'app restringe la schermata con la tastiera (`imePadding()`), `controlRowWhenTight` la conta
  due volte.
  Vale nella schermata da sola e nella barra dell'host delle pagine; `FluidScreenDefaults.topOverlayInset()` segue la
  fine vera del velo, anche a metà. Per accorciarlo usa `topVeilWithIme = FluidTopVeilWithIme.ControlRow`.
  La scelta riguarda solo la schermata che la dichiara.
- *`overlayAboveChrome`* (R39, P-77 b). Qui stanno i controlli che devono rimanere nitidi nella coda del velo,
  per esempio la pillola «Modifico il messaggio». Il riquadro comincia a `FluidScreenDefaults.topBarHeight()`
  e finisce in fondo alla schermata. Non aggiungere un secondo margine in alto. La parte che sconfina oltre
  i tasti viene tagliata. Lo slot riceve lo stesso fondale di `overlay`, si può usare anche senza accorciare
  il velo e di serie è `null`. Nell'host i tocchi restano nella pagina e la barra ridisegna sopra il velo
  solo la parte coperta.
- *TalkBack* (R39, A11-E7). Indietro e le azioni formano un gruppo che precede la lista. Il titolo si legge
  una volta sola, come intestazione della lista quando è grande e nella barra quando è agganciato. Nelle prove: quello
  della barra è un nodo solo, con testo e disposizione del testo; da agganciato è un'intestazione anche lui, quindi
  `!isHeading()` non lo distingue più da quello grande.
- *Colore del contenuto*: la schermata provvede `LocalContentColor = onBackground`, barra compresa. Senza, fuori da una
  `Surface` il testo e' nero e su AMOLED il titolo grande e' nero su nero.
- *Qualita' del vetro*: provvede `LocalFluidGlassQuality`; il vetro si assottiglia mentre la pagina corre e torna intero
  quando si ferma (`fluidGlassQualityScrollConnection` sul corpo).
- *Registro della chrome*: ogni schermata si registra presso `LocalFluidChromeController` col proprio backdrop e dichiara
  se e' **davanti** (`LocalFluidRouteFront`). La registrazione vive quanto la schermata: quando cambia solo il fondale (la
  striscia in basso che arriva o se ne va) si aggiorna al suo posto, e restano il davanti e l'ordine dell'elezione (fino a
  S4c la schermata si registrava di nuovo, perdeva il davanti e passava in fondo all'ordine: una pagina che entrava in scena
  in quel momento diventava il fondale della chrome). Durante un back predittivo restano composte tutte e due: la chrome
  rifrange la pagina che sta uscendo finche' il gesto non e' confermato. Senza host di rotte nessuno dice «dietro» e
  vale l'ultima registrata. Quando la lista torna in cima (solo se la schermata e' davanti) e quando una pagina arriva
  davvero davanti, la schermata chiama `revealBottomBar()` del controller: e' il meccanismo *storico* di
  traslazione della barra (sotto). La tab bar flottante si riapre con la **sua** regola, in [barre.md](barre.md).
- *Dentro un host di pagine* (`FluidPageHost`/`FluidNavHost`, 3.0) la barra **non si disegna qui**: la schermata ne registra la
  specifica e la disegna l'host, una per host, ferma sopra le pagine che si muovono; le ancore del titolo si misurano solo a pagina
  ferma e davanti. La copia del titolo grande si riapplica quando la pagina parte e quando si ferma (giro di correzione di
  F4A): il titolo della pagina sotto, ridisegnato mentre era coperta, mancava per tutto il gesto indietro. Vedi
  [pagine.md](pagine.md). Dentro un pannello o un foglio (cioe' dove `LocalFluidPageBar` e' nullo)
  disegna la sua come sempre; `FluidListDetailScaffold` mette quel nullo apposta sui due pannelli.
- *Con `metrics`* scrive in composizione `contentWidth` (colonna meno i margini) e `fontScale`: la lista che le legge
  ha le colonne giuste al primo fotogramma.

**Uso.** Vedi sopra «Una schermata tipica». Con indice o scorrimento rapido:

```kotlin
val listState = rememberLazyListState()
FluidScreen(
  title = "Archivio",
  listState = listState,
  overlay = { backdrop ->
    FluidFastScroller(
      state = listState,
      label = { index -> labelFor(index) },
      backdrop = backdrop,
      modifier = Modifier.padding(top = FluidScreenDefaults.topBarHeight(), bottom = 96.dp),
    )
  },
) {
  items(rows, key = { it.id }) { row -> RigaArchivio(row) }
}
```

**Trappole.**

- **Gli indici sono sfalsati di uno**: l'item 0 e' sempre il titolo. `FluidSectionAnchor.itemIndex`, `FluidFastScroller.label(index)` e
  `listState.firstVisibleItemIndex` contano anche lui; con `fluidColumns` a piu' colonne e `fluidGridItems` gli item
  diventano righe o blocchi, e gli indici non sono piu' quelli degli elementi.
- **Una lista dentro una lista** — sezione trasversale in cima.
- **`isRefreshing` deve davvero cambiare.** Il gesto chiama `onRefresh` e tiene aperti 56 dp; si richiudono quando
  `isRefreshing` torna `false` (un effetto agganciato a quella chiave). Se `onRefresh` non la porta a `true` e poi a `false`
  lo spazio resta aperto. Mentre `isRefreshing` e' `true` anche `refreshFront()` risponde `false`.
- **Animazioni ridotte spengono anche il tira-per-aggiornare col dito**: lo stato elastico non si apre affatto
  (nessun bordo che ceda), quindi la soglia non si raggiunge. `refreshFront()` resta. (Letto dal codice,
  `FluidEdgeOverscrollState.onPostScroll`; nessun test lo dice.)
- **Pagina piu' corta della vista**: il bordo *alto* cede sempre (e' da li' che si tira per aggiornare), quello
  *basso* no — una pagina corta non ha un fondo contro cui rimbalzare, e farlo spingeva il titolo oltre la barra di stato.
- **Non mettere un fondo, una `Surface` o un `Scaffold`** attorno: la schermata e' opaca da se' (a meno di un fondale
  ereditato) e dichiara il colore del contenuto.
- **`overlay` e non `content`** per cio' che campiona la pagina (`FluidFastScroller`, `FluidSectionIndex`, `FluidFloatingCapsule`).
- **`FluidBarAction(actions = …)` senza host dei modali** non apre niente: serve `LocalFluidGlassModalHostState`
  (l'host alla radice).
- **`horizontalPadding` e' un minimo**: la schermata lo allarga su schermo largo. Le ancore del titolo usano quello
  allargato; se ti costruisci la lista a mano (sotto) usa lo stesso numero.

**Non usarlo quando.** La pagina ha una griglia o una lista sua che non si puo' riscrivere a item, o e' un
visualizzatore a schermo intero (`PreviewScreen` resta su `Scaffold` in `ADOZIONE.md`): titolo che si ritira
fuori da `FluidScreen` qui sotto.

**Versione.** Dalle prime 1.x; `overlay` 1.3.0; `ambient` 1.5.0; `contentMaxWidth` 1.32.0 (760 dp); `metrics` e colonne 2.5.0; barra ancorata
all'host delle pagine 3.0.0; margine del titolo che segue i controlli 3.0.1.

## Il bordo dello scorrimento

**Cos'e'.** Sotto i tasti di una barra il contenuto che scorre non passa piu' dietro una fascia di vetro: **si scioglie nel
colore del fondo** della pagina, con una sfocatura che cresce verso il bordo dello schermo. E' `scrollEdgeEffectStyle` di
SwiftUI, nell'aspetto di iOS 26 (decisione del 2026-11-10: la fascia uniforme a taglio netto di iOS 27 non si fa). Nessuna
lastra, nessuna sagoma, nessuna lente, nessun filo: una striscia larga quanto lo schermo. Le app che usano `FluidScreen` non
scrivono niente: la barra in alto della schermata, quella che si comprime (`FluidCollapsingTopBar`), la barra ancorata
all'host delle pagine e `FluidPageChrome` lo disegnano da sole, e lo stesso fa `FluidScreen` in fondo, sopra la tab bar.

**Quando c'e'.** Solo dove `fluidScrollEdgeAvailable()` e' vero: Android 13 o piu' (AGSL), il materiale `Liquid` chiesto
(`LocalFluidGlassModel`) e un compilatore che accetta il programma della striscia **e** quelli delle lastre (un rifiuto del
corpo o della luce porta tutto il processo a `Classic`, e una striscia nuova sotto tasti di prima e' una combinazione che
nessuno ha scelto). Una scelta sola, letta nello stesso modo da tutte le barre (`fluidChromeScrollEdge()`), perche' fra una
barra e l'altra non stia mai un materiale diverso. E solo **quando serve**, come in iOS (il bordo c'e' dove un elemento
fissato copre il contenuto): in alto l'intensita' e' quella di sempre, il massimo di due rampe (8 dp di zona morta e 64 dp
di rampa dallo scostamento, e il progresso del titolo meno il suo 16% iniziale), in basso la stessa soglia e la stessa rampa
dallo scorrimento che resta verso la fine. In cima alla lista, o a fine lista in basso, l'intensita' e' zero e la striscia
**non disegna e non cattura**: una pagina ferma non paga niente.

**Com'e' fatto.** `FluidScrollEdge(backdrop, edge, height, …)` e' alto `height` (dal bordo dello schermo al bordo dei
controlli verso il contenuto: barra di stato più 46 dp in alto) piu' `FluidScrollEdgeDefaults.reach`, la coda in cui sfocatura
e velo finiscono: 64,4 dp sotto i tasti in alto (1,4 altezze di tasto, `H` = 46 dp) e 86,8 dp sopra la tab bar (1,4 volte i
suoi 62 dp). Chi lo posa gli lascia quello spazio: il riquadro della barra non sposta niente (titolo e tasti stanno nella
riga in cima, la lista ha il suo margine, e il riquadro non prende tocchi), ma impilato in una colonna spingerebbe giu' il
resto. Il profilo e' misurato su Apple in altezze di tasto dal bordo basso dei controlli: la sfocatura cresce verso il
bordo dello schermo e il velo verso il colore del fondo si spegne in 1,35 `H`, con la dissolvenza dell'alfa d'uscita fra 1,3 e 1,4 `H`. Si disegna
con **due passate** dello stesso programma (orizzontale, poi verticale con velo e dissolvenza) su una cattura a **piena
risoluzione**: la meta' resta una leva della fase di ottimizzazione, e alla densita' del tablet uscirebbe dalle tolleranze
(il 50% a 0,56 `H`). **Le due passate restano anche mentre si scorre**, con ogni qualità del vetro (F8.127): da F7.12 a
F8.127, in moto a ottica Ridotta o Protetta, la striscia faceva la sola verticale, e il velo restava intero con una sfocatura
solo in su e in giù che sul testo non si vede (il difetto «la sfocatura sparisce, resta il resto», che andava e veniva con
l'ottica). La sola verticale torna solo con la leva di misura `FluidF8127EdgeOneAxis`, spenta di serie. Il nucleo della
sfocatura viene da Haze (Apache-2.0, `LICENSES/Haze.md`, con la sua voce in
`FluidEngineLicenses`). I tasti che stanno sopra rifrangono il contenuto **gia' sciolto**: la striscia lo pubblica con
`exports` e la barra lo combina con la pagina, come faceva con la fascia.

**Gli stili.** `FluidScrollEdgeStyle.Automatic` (di serie) e' il bordo morbido in alto e il velo senza sfocatura in basso; `Soft` e'
il bordo morbido anche in basso; `Hard` e' una fascia del colore del fondo che nasconde il contenuto, con un passaggio in
meno di 0,2 `H`, per le pagine con un'intestazione fissa sotto la barra (le colonne di una tabella); `Hidden` non disegna
niente, e il contenuto passa nitido sotto i tasti (`scrollEdgeEffectHidden`).

**Barra di stato (R39, P-106).** Quando il contenuto scorre sotto la barra, dietro l'orologio e le icone di
sistema il fondo è pieno. Si raccorda gradualmente alla striscia fino al centro dei tasti. Fra quel punto e la
pagina resta il profilo morbido di sempre. La sfumatura usa il colore del lato corrente della barra e segue la
divisione fra due pagine durante il cambio. Senza barra di stato o senza scorrimento non aggiunge colore.
La regola vale per la barra in alto. Chi usa direttamente `FluidScrollEdge` mantiene il profilo descritto sotto.

**Il velo: leggero e progressivo (scelta di Alessio).** Sul tablet il primo profilo, preso dai ritagli attorno ai tasti, era
«spintissimo»: il velo verso il bianco o il nero del tema arrivava fino al 70%, un tetto che non veniva da nessuna misura di
iOS 26. Misurato su Apple nella stessa foto che sale sotto una barra chiara, il velo e' del 32–39% dietro i tasti e cala
fino al 2% a un'altezza di tasto sotto. La scelta e': **tetto 0,36 in alto e in basso** e una **curva sola, dolce, su ogni
contenuto** (anche sul testo), liscia e con pendenza zero all'attacco, perche' su una tinta unita un velo che passa da niente
a tutto in pochi pixel si vede troppo. Nodi (distanza in `H` dal bordo basso dei tasti → velo): −0,65 → 0,36, −0,4 → 0,32,
0 → 0,26, +0,2 → 0,18, +0,4 → 0,10, +0,7 → 0,05, +1 → 0,02, +1,35 → 0, con un'interpolazione cubica monotona e una grana
di mezzo livello. Misurato sul tablet su una tinta unita: 34, 26, 18, 10, 5 e 2% a −0,5, 0, +0,2, +0,4, +0,7 e +1 `H`, senza
riga dove finisce (residuo sotto 0,3 livelli). Sopra un **contenuto scuro**, in tema chiaro, la striscia **scurisce** invece
di velare di bianco (come Apple, ×0,70–0,72 dietro i tasti). **Una decisione sola per tutta la barra** (4.0, F2.3c): la
barra e' un vetro che gira come un tasto, con la sonda della striscia (legge la pagina dietro la barra) e la legge del
giro dei tasti (di serie dalla F7.33b i tempi di Apple: corpo in 300 ms, inchiostro che svanisce in 110 e risale pieno a
700; dalla 4.0 G1 alla F7.33b il giro svelto, 200, 70 e 450; le sue manopole sono quelle dei tasti). Dalla stessa lettura e nello stesso
istante la striscia scurisce col corpo del giro, il titolo e le azioni cambiano lato passando per il fotogramma trasparente
(col tema del lato: un'icona in `onSurface` segue anche lei), e i tasti della barra sono **ospitati**: niente sonda loro,
il lato e la misura dalla barra, il contenuto che svanisce con lei. Prima la striscia decideva da se' e scuriva in 800 ms,
il titolo cambiava a meta' della striscia e ogni tasto decideva con la sua sonda: sul tablet il titolo restava scuro su una
striscia gia' scura per circa 200 ms. Lo stesso vale per la barra ancorata fra due pagine: una decisione per fondale (fra
due pagine nessuna passa all'altra), e quando la barra torna sul fondale di una pagina che aveva già letto (la fine di uno
zoom, un indietro annullato) la decisione **nasce dall'ultima misura di quella pagina**, già misurata (R6-C3c). Prima
nasceva senza misura, e i tasti ospitati disegnavano l'aspetto «senza misura» finché la sonda nuova non leggeva: sul Tab
S9, chiudendo «Duna» al buio, la capsula del gruppo e la sua ombra si schiarivano di +32 livelli per ~25 ms. Una decisione
sola tenuta viva fra i fondali invece porterebbe alla pagina che torna la lettura delle due pagine insieme (le icone di
sistema dopo un indietro annullato). La decisione nata dalla memoria **continua da quanta misura mostrava quella di
prima** (R6-C3d): se la decisione della transizione non aveva ancora letto, o la sua misura stava ancora entrando, la misura
della pagina entra da lì in ~300 ms (`GlassAdaptiveState.enterFrom`); se l'altra era già misurata del tutto non cambia
niente. Passa solo quanto della misura si vedeva, non la lettura né il lato. **A cavallo di un confine**
(F7.33d: D7, D9 e D-3 di Alessio) la striscia si legge in tre parti (i tasti a sinistra, il titolo, i tasti a destra), ognuna
col suo lato con le soglie e l'isteresi del filtro: se non sono d'accordo vince il tema dell'app, anche nel visore nero,
titolo compreso (in tema scuro la barra resta scura col titolo bianco, in tema chiaro chiara col titolo scuro); se sono
d'accordo decide la striscia intera, come prima. Fino a F7.33c la barra sopra la carta e il legno girava quando la carta
passava il 60%. I tasti ospitati fanno svanire e risalire il simbolo con l'inchiostro della barra (F7.33d).
**In tema scuro lo specchio**
(4.0, G1): il lato di riposo e' lo scuro, e sopra un contenuto chiaro che riempie la barra la decisione gira verso il chiaro;
la striscia vela allora verso il fondo del tema chiaro, il titolo e le azioni prendono l'inchiostro scuro e il tema chiaro,
i tasti ospitati girano con lei. Fino a F2.3c in tema scuro la sonda non si montava: il titolo bianco restava circa 0,7 s su
una striscia gia' chiara e i tasti giravano ognuno per conto suo. Le **icone della barra di stato** seguono la barra nei due
versi (4.0, F2.3b e G1; vedi [tema.md](tema.md)): chiare dove la barra scurisce sul tema chiaro, scure dove gira verso il
chiaro sul tema scuro. **Mentre si scorre** la barra e la tab bar decidono come ogni altro vetro (la variante `live`),
con la permanenza di 1 s dopo un giro (4.0, chiusura di F2): scorrendo in fretta non girano due volte in meno di un
secondo (con 400 ms giravano a ogni riquadro scuro che passava). Le alternative sono
manopole di debug (`flipscroll=rest|ahead`, `flipby=coverage`, `flipdwell`: vedi
[vetro.md](vetro.md), «Mentre si scorre»). Lo scorrimento della lista e' un
cambio dello sfondo che la sorgente annuncia da se' (vedi [vetro.md](vetro.md), «Lo scorrimento è un cambio dello
sfondo»): `FluidScreen` aggiunge solo lo scorrimento fatto dal codice. Per riguardare il profilo sul dispositivo ci sono le
manopole di debug `edgeveil`, `edgefade`, `edgecap` e `edgecurve` (`gallery.tune`); a 1, o senza, i numeri sono quelli di serie al bit.

**In basso.** Sotto la tab bar il contenuto **sfuma senza sfocarsi**, come iOS 26 sul telefono: `Automatic` in basso e'
`FadeOnly` (scelta di Alessio del 2026-11-12), cioe' il velo e la dissolvenza senza la sfocatura; `Soft` la porterebbe, `Hidden`
la spegne. In fondo conta il controllo piu' alto: la tab bar, che la schermata conosce da `LocalFluidBottomInset`, e, nella struttura, i
controlli che si registrano (`RegisterFluidScreenBottomEdge`, pubblico dalla R38, P-69; dal seguito del bordo, F2.5b, la capsula flottante si
registra con l'altezza misurata: provato nei test, non sul tablet). Un controllo che arriva o se ne va accende e spegne il bordo con la molla con cui entra la capsula. Per iOS 26 l'unica fonte e' secondaria, e per iOS 27 nessuna: l'aspetto in basso e' da giudicare a occhio.
**R38 · P-69.** Nell'`overlay` registra il controllo per tutta la sua presenza. Se il campo si alza
insieme alla tastiera, misura il campo senza i margini e includi anche lo spazio fino alla tastiera
nel primo parametro. Per un intervallo di 8 dp usa

```kotlin
RegisterFluidScreenBottomEdge(
  inset = altezzaCampo + 8.dp,
  controlHeight = altezzaCampo,
  aboveIme = true,
)
```

`inset` si misura sopra la barra di navigazione. `aboveIme` aggiunge soltanto l'eccedenza della tastiera
rispetto alla barra, così il velo copre anche gli 8 dp liberi sotto il campo. Se l'antenato ha già
ridotto l'altezza disponibile per la tastiera lascia `aboveIme = false`. Se hai già calcolato il bordo
usa `RegisterFluidScreenBottomEdge(FluidScreenBottomEdge(inset, altezzaCampo))`. Ogni registrazione
si aggiorna alla ricomposizione e termina quando esce dalla composizione. Passa `null` alla variante
con oggetto o zero alla variante con misure per sospenderla. Vince il controllo più alto. Fuori dalla
schermata o con Classic non c'è registro. L'app riserva a parte lo spazio in fondo alla lista.

**Chiuso da F2.5b**: la tab bar rifrange il contenuto sfumato (la striscia in basso esporta, e la sonda la legge come una
sorgente che avvisa); sul tablet il vetro del tasto Home, con la tab bar piegata, sopra un riquadro rosa passa da 247/147/176
a 247/184/203. Il bordo segue la tab bar quando si piega a 52 dp (21 px, i 10 dp della piega), e la striscia della pagina
che esce resta su di lei finché esce.

**Il ripiego.** Dove il bordo non c'e' (sotto Android 13, con `FluidGlassModel.Classic`, con un compilatore che rifiuta) la
barra tiene la **fascia di vetro di sempre** (`FluidTopBarGlass`, `glassSurface(falloff = FadeDown)`, e la sua coda di 34 dp),
identica al pixel, e in basso non c'e' niente. `FluidScrollEdge` stesso, dove non puo' disegnare, **non disegna niente**: il
ripiego e' di chi lo posa.

**Deprecazioni.** `FluidScreenDefaults.ShieldDeadZone` e `ShieldRampDistance` (la barra non ha piu' uno «schermo» di vetro) sono
deprecati con un `ReplaceWith` verso `ScrollEdgeDeadZone` e `ScrollEdgeRampDistance`, **stesso valore** (8 e 64 dp): valgono
anche per la fascia di ripiego. `FluidScreenDefaults.GlassFadeTail` (34 dp) e' deprecato e resta solo per la fascia di
ripiego; sotto `Liquid` la barra lascia `FluidScrollEdgeDefaults.reach`. Il parametro `tint` di `FluidCollapsingTopBar` e' ignorato sotto `Liquid` (Kotlin non sa deprecare un parametro solo: lo dice il KDoc), perche'
la striscia non ha pellicola. Non e' ancora deprecato, perche' non e' ancora sostituito, `glassSurface(falloff = FadeDown)`.

**Se hai scritto a mano una fascia.** Un `glassSurface(falloff = FadeDown)` (o `GlassEdge`) di un'app **non cambia da solo**:
sotto il materiale nuovo resta la fascia di prima e quindi `Classic` (domanda 3 della scelta, in [vetro.md](vetro.md)).
Se vuole il bordo mette `FluidScrollEdge(backdrop, edge, height, exports = …)` con `style = Automatic`, lascia `height + reach`
di spazio e tiene la fascia come ripiego dove `fluidScrollEdgeAvailable()` e' falso; i tasti sopra la striscia campionano
`rememberCombinedGlassBackdrop(pagina, exports)`. Una app che misurava la barra con `GlassFadeTail` per il padding della lista
non deve cambiare niente: la lista ha il suo margine, e il riquadro piu' alto della barra non sposta nulla.

**Trappole.**

- **`intensity` a zero non disegna e non cattura**, nemmeno l'export: i tasti sopra non tengono una striscia vecchia, perche'
  l'effetto di quella cattura si rifa' appena l'intensita' cambia. Non usare `Modifier.alpha` per «spegnerla».
- **Il bordo non e' un vetro**: niente `GlassRole`, niente ottica, niente pellicola. Non ha senso metterci sopra un
  `glassSurface` perche' «faccia lo stesso effetto»: la sfocatura che cresce verso il bordo e' del programma.
- **Si giudica sul tablet a schermo intero**, non su un ritaglio attorno ai tasti: il velo pesante restava fuori dai ritagli
  del banco con cui il profilo era stato scelto la prima volta. La galleria ha la scena `scorrimento` della pagina «Adattivita'».

## FluidBarAction

**Cos'e'.** Un'azione della barra superiore: una *lente* sulla stessa registrazione della barra (nessun'altra
sfocatura a pagamento). Icona da 22 dp nel colore d'accento, bersaglio dei tasti di vetro, cresce sotto il dito
(`FluidPressFeedback.Expand`).

**Firma essenziale.**

```kotlin
FluidBarAction(
  icon = Icons.Rounded.MoreVert,
  contentDescription = "Altro",
  onClick = {},
  actions = { listOf(/* FluidContextAction */) },   // il menu che il tasto diventa
  opensOn = FluidMenuOpensOn.Tap,
)
```

**Comportamento.** Senza `actions` e' un tasto a un verbo. Con `actions` il **tenuto premuto** apre un menu *di cui il
tasto diventa il pannello* (stessa idea di `FluidGlassMenuButton`): il tasto si nasconde nello stesso fotogramma in
cui compare la finestra sulla sua sagoma, e il dito che ha aperto sceglie trascinando. `opensOn = Tap` fa aprire il
menu al tocco (e `onClick` non viene piu' chiamato): per l'azione il cui unico mestiere e' il menu («Ordina», tre
puntini); il tenuto premuto apre comunque e porta il dito sul menu. Apertura sincrona nel gesto, un solo `Open`
aptico. **Dalla 3.0** `opensOn`.

**Trappole.** Senza `LocalFluidGlassModalHostState` (host alla radice) il menu non si apre; con lista vuota nemmeno.
Il `contentDescription` e' anche il titolo del pannello per TalkBack: va dato.

## FluidChromeController, ProvideFluidChrome e i bus della shell

**Cos'e'.** Il registro che lega le pagine alla chrome che sta sopra l'host delle rotte (tab bar, rail, notifiche,
modali). Ogni `FluidScreen` possiede il proprio `GlassBackdropState` (un layer ha un solo scrittore: e' cio' che
rende sicuro il back predittivo con due pagine composte); la chrome rifrange **quello della pagina davanti**.

**Firma essenziale.**

```kotlin
val chrome = rememberFluidChromeController()
val scrollToTop = remember { FluidScrollToTopBus() }
ProvideFluidChrome(chrome, bottomInset = FluidFloatingTabBarDefaults.ContentInset, scrollToTop) { /* app */ }
val backdrop = chrome.activeBackdrop.value ?: fallback   // per la tab bar, i modali, le notifiche
```

**Comportamento.**

- **`ProvideFluidChrome` e' trasparente al layout**: fornisce solo i `CompositionLocal`, nessun nodo. Un `Modifier.weight`
  in una `Column` o un `matchParentSize` in un `Box` sotto di lui arrivano al genitore (`FluidChromeLayoutTest`). In F2.3c
  posava le pagine in un `Box` suo, che sovrapponeva i figli di una `Column` e poteva misurare zero; dalla 4.0 G1 non piu'.
- **Lo scrittore di riserva.** Metti `Modifier.fluidChromePages()` sul contenitore delle pagine e monta la chrome come
  sorella del contenitore. Quando manca un fondale attivo e un vetro esterno chiede uno sfondo privo di produttore,
  il modificatore registra le pagine in un layer privato. Il lettore esterno lo campiona attraverso il fondale di
  riserva della shell. La pagina e i pannelli conservano i propri layer anche quando cambiano posizione o vengono
  smontati. La posizione del lettore viene verificata a ogni cattura, perché il contenuto può spostarsi fra contenitori.
  Una `FluidScreen` Liquid aggiunge al fondale il contributo del bordo inferiore mentre il produttore è montato.
- `activeBackdrop`: l'**ultima registrazione fra quelle che si dichiarano davanti**; se nessuna lo dichiara,
  l'ultima in assoluto (anteprime, galleria, una schermata sola in un'Activity). *Davanti non e' «registrata per ultima»*:
  per tutto un back predittivo le due pagine sono composte e eleggere la piu' recente faceva rifrangere alla
  pillola la pagina in arrivo dal primo fotogramma. Funzione pura verificata (`frontMostBackdropKey`, `FluidChromeMotionTest`).
- `refreshFront()` esegue l'`onRefresh` della pagina davanti (la stessa elezione); `false` se non ne ha o e' gia' in corso.
  Nel layout a due pannelli il dettaglio non si registra (`LocalFluidChromeController = null`), quindi si aggiorna
  l'elenco, cioe' la sezione. Legalo a Ctrl+R e F5 (dalla 2.6.0).
- `FluidScrollToTopBus.request()` + `LocalFluidScrollToTop`: «riseleziona la scheda attiva» = torna in cima. Rispondono
  solo le schermate davanti.
- `LocalFluidBottomInset` e `LocalFluidItemSpacing` (quest'ultimo pubblicato da `FluidScreen`: un helper che emette
  *piu'* item che devono leggersi come *uno* — `FluidGroupSegment` — deve sapere quanta aria richiudere).
- **Meccanismo storico**: `bottomBarOffsetPx`, `updateBottomBarTravel`, `onBottomBarScroll`, `settleBottomBar`,
  `rememberFluidChromeScrollConnection` traslano una barra in basso fuori schermo scorrendo (nasconde dopo 36 dp
  nello stesso verso, rivela dopo 10, soglia di velocita' 200 dp/s). La barra flottante **non** lo usa (ha la sua
  connessione, vedi [barre.md](barre.md)); `FluidScreen` si limita a chiamare `revealBottomBar()` quando la lista e'
  in cima e quando la pagina arriva davanti.

**Trappole.** Fuori dalla shell (`LocalFluidChromeController` nullo) la schermata funziona uguale ma non c'e' nessuno a
leggerne il fondale. `bottomInset` e' lo spazio **della barra**, non quello della barra di sistema.

## Titolo che si ritira fuori da FluidScreen

**Cos'e'.** Lo stesso titolo che sale in una barra di vetro, per una pagina che ha gia' la sua lista, la sua griglia e
la sua testata. Non c'e' una seconda implementazione: chiamano esattamente cio' che chiama `FluidScreen`.

**Firma essenziale.**

```kotlin
val collapse = rememberFluidTitleCollapse(title, listState)            // o (title, scroll: FluidCollapseScroll) per una griglia
Modifier.fluidTitleCollapseOrigin(collapse)                            // sulla radice della pagina
FluidCollapsingTitle(title, collapse, subtitle = null)                 // PRIMO item della lista
FluidCollapsingTopBar(title, collapse, backdrop, onBack = …, actions = …)  // ultimo nel Box, sopra la lista
rememberFluidTitleSnapFling(collapse)                                  // flingBehavior della lista
```

**Uso.**

```kotlin
@Composable
fun PaginaPropria(rows: List<String>, onBack: () -> Unit) {
  val listState = rememberLazyListState()
  val collapse = rememberFluidTitleCollapse(title = "Elementi", listState = listState)
  val backdrop = rememberGlassBackdrop()
  Box(Modifier.fillMaxSize().fluidTitleCollapseOrigin(collapse)) {
    LazyColumn(
      state = listState,
      flingBehavior = rememberFluidTitleSnapFling(collapse),
      contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = FluidScreenDefaults.topBarHeight()),
      modifier = Modifier
        .fillMaxSize()
        .glassBackdropSource(backdrop)                 // la registrazione NON contiene la barra
        .background(MaterialTheme.colorScheme.background),   // e' opaca dove lo e' la pagina
    ) {
      item { FluidCollapsingTitle(title = "Elementi", collapse = collapse) }
      items(rows) { Text(it) }
    }
    FluidCollapsingTopBar(title = "Elementi", collapse = collapse, backdrop = backdrop, onBack = onBack)
  }
}
```

**Comportamento.** `collapse.collapseProgress` (0 titolo a riposo, 1 agganciato) serve a chi ha qualcosa di proprio da
sfumare con il passaggio (chip, avatar, testata): **leggilo in un layer o in un blocco di disegno, mai in composizione**
(cambia a ogni fotogramma). `FluidCollapseScroll` astrae «quale item e' primo, quanto dentro, c'e' qualcosa, torna in
cima» perche' `LazyListState` e `LazyGridState` rispondono alle stesse quattro domande e non hanno un supertipo in
comune (`rememberFluidCollapseScroll(state)` per l'una o l'altra). Il tocco sulla barra torna in cima
(`onTapTitle` lo sostituisce). `barTint` per una barra su una foto a tutta pagina (`GlassDefaults.darkBarTint`,
perche' la pellicola chiara della barra sopra una foto e' sbagliata). `contentTranslation` e' l'offset dell'elastico se la
lista ne ha uno: il titolo agganciato e' saldato anche al suo rimbalzo.

**Arrivo su una scheda già scorsa (R39 · AG9).** La prima voce della lista o della griglia può contenere
altro sotto il titolo. Se lo scorrimento ha già coperto tutta la distanza verticale fra le due linee di base,
il titolo entra insieme alla barra anche quando l'indice della prima voce è ancora zero. Nel passaggio fra
schede alla pari la pagina si sposta solo in orizzontale. La barra può quindi riconoscere l'aggancio completo
appena ha la misura verticale. Se manca la misura o il titolo è a metà strada, con indice zero aspetta la
posa come prima. Le ancore complete si calcolano sempre a pagina ferma e davanti. La stima si calcola sulla scheda
in arrivo. Se si cambia di nuovo scheda o si apre un dettaglio prima della posa, il titolo che esce
conserva la distanza per finire la dissolvenza (R39 · AG11). A copertura completa e durante il ritorno
la stima non si usa. Non anticipa la misura delle ancore della pagina coperta.

**Trappole.**

- `FluidCollapsingTitle` **primo e senza niente sopra**: il progresso e' derivato dalla posizione misurata di quell'item.
- `horizontalPadding` e `topBarHeight` di `rememberFluidTitleCollapse` devono essere **quelli che la tua lista usa davvero**:
  l'ancora a riposo e' calcolata da essi, non misurata. Dalla F8.93 `horizontalPadding` puo' cambiare con la larghezza
  (per esempio `fluidScreenPadding(maxWidth, …)` dentro un `BoxWithConstraints`, la colonna di lettura): si aggiorna al suo
  posto e il titolo non sparisce mentre la pagina cambia larghezza. Prima lo stato delle ancore si rifaceva a ogni cambio
  del margine, e mentre la pagina si allargava o si stringeva oltre gli 800 dp il titolo spariva. Dalla R39 (E-155) vale
  anche per `topBarHeight`: un'altezza della barra che segue la fascia sopra la pagina si aggiorna al suo posto.
- **Il controllo di debug (R39 · FY-66).** Nelle build di debug dell'app (`ApplicationInfo.FLAG_DEBUGGABLE`)
  `FluidCollapsingTitle` misura dove sta la sua copia nella lista, a lista ferma per mezzo secondo e col titolo in cima, e
  se dista più di 2 dp dall'ancora di `rememberFluidTitleCollapse` scrive **un** `Log.w` (tag `FluidCollapsingTitle`, una
  volta per titolo nel processo) con le due posizioni in dp e che cosa controllare. Il caso tipico: la lista ha
  `contentPadding(top = …)` diverso dal `topBarHeight` passato (o un margine diverso da `horizontalPadding`), oppure il
  titolo non è il primo elemento. Con la trasformazione accesa il titolo atterra fuori posto; con la trasformazione spenta
  (testo dal 130%, «Rimuovi animazioni», titolo su due righe) il titolo della lista si vede spostato. In rilascio non c'è
  niente: né il controllo né il riquadro che misura.
- Il backdrop **non deve contenere la barra** (la barra che sfoca la foto di se stessa) e deve essere opaco dove lo e' la pagina
  (sfocare trasparenza lascia un alone che l'originale nitido attraversa).
- Senza `rememberFluidTitleSnapFling` il titolo puo' fermarsi a meta' sopra la barra: lo stato piu' evidentemente non finito.
- Le intestazioni sono `heading()` per TalkBack dalla 3.0.4 (`FluidHeadingSemanticsTest`).

**Versione.** Dalla 1.15.0.

## Il bordo elastico e il tira-per-aggiornare

**Cos'e'.** `FluidEdgeOverscrollState` e' *un solo* bordo elastico per i due estremi e il gesto che aggiorna: e' stato
`NestedScrollConnection`. Sostituisce l'unione di `PullToRefreshBox` (spostava la pagina di dodici dp fissi, con
l'indicatore posato per conto suo: il bordo non cedeva e il cerchio «attraversava» il contenuto) e dell'effetto di
stiramento della piattaforma. Qui c'e' uno spostamento solo, la soglia e' un punto lungo di esso e l'indicatore vive
nello spazio che lo spostamento apre.

**Firma essenziale.**

```kotlin
val overscroll = rememberFluidEdgeOverscroll(listState)       // R39: canScroll dallo stato, come FluidScreen
// anche rememberFluidEdgeOverscroll(gridState: LazyGridState) e rememberFluidEdgeOverscroll(scrollState: ScrollState)
// la firma di prima resta: rememberFluidEdgeOverscroll(canScroll = { … }), di serie { true }
LazyColumn(
  state = listState,
  overscrollEffect = null,                                     // o la piattaforma stira sotto di noi
  modifier = Modifier.fluidOverscrollEdge(overscroll),         // nestedScroll + misura della vista + il dito giu'
)
Column(Modifier.fluidOverscrollContent(overscroll)) { … }      // SOLO cio' che deve muoversi
```

Per il tira-per-aggiornare fuori da `FluidScreen` si assegnano i campi pubblici dello stato: `refreshTriggerPx`
(0 = nessun gesto), `refreshHoldPx`, `onRefresh`; `refreshPull` (0..1) pilota l'indicatore e `endRefresh()` chiude lo
spazio a lavoro finito.

**Comportamento (numeri veri).**

- *Gomma di UIKit*: `f(x) = x·d·c / (d + c·x)` con `c = 0,55` (resistenza iniziale) e asintoto `d = 24%` dell'altezza della
  vista (`MaximumBounceFraction`): proporzionale alla superficie, mai un tetto in dp. Non c'e' un punto in cui il contenuto si
  ferma di botto.
- *Rilascio e fling*: il fling non e' tagliato ma **assorbito**: la velocita' residua (clampata a 5500 px/s) va a una molla
  criticamente smorzata (`FluidMotion.pixels(DampingChrome, ResponseStandard)`). Prima, il residuo accumulato fotogramma
  per fotogramma raggiungeva il tetto in due fotogrammi e leggeva come uno scatto.
- *Ritorno prima del movimento*: se il contenuto e' spostato, un dito in direzione opposta consuma prima lo spostamento e solo
  dopo scorre la lista: il contenuto non scorre mai mentre e' ancora fuori posto.
- *Soglia di refresh*: `RefreshTrigger` 76 dp di spostamento visivo; al rilascio oltre la soglia restano aperti
  `RefreshHold` 56 dp finche' dura il lavoro, e in quel tempo l'apertura non e' piu' dell'utente (la lista scorre
  *sotto* come sotto un inset). Con la pagina corta il bordo alto cede comunque, il basso no.
- *Solo `NestedScrollSource.UserInput`* viene intercettato; il resto passa.
- *Il dito fermo* (R36.1 · FY-59): `fluidOverscrollEdge` guarda il dito appoggiato sul contenitore nel passo `Initial`,
  senza consumarlo. Finché resta giù, anche fermo, il bordo non rientra; dopo il rilascio senza lancio rientra con la
  quiete solita (160 ms, 1,2 s col tiro per aggiornare caricato). Senza dito (TalkBack, `ScrollByOffset`, la rotella)
  rientra da solo dopo la stessa quiete. Prima, un dito fermo oltre 160 ms vedeva il contenuto tornare a 0 sotto di sé.
- *Animazioni ridotte*: nessun elastico (vedi trappola in `FluidScreen`).

**Trappole.** `overscrollEffect = null` obbligatorio. `fluidOverscrollContent` **solo** sul contenuto che si muove e mai sullo
sfondo opaco: un fondo dentro il layer che trasla trascina una banda trasparente da sotto la barra, e la barra di
vetro sfoca un buco. `canScroll` e' catturata nel `remember` (chiave: movimento ridotto): passa una lambda che *legge stato*
a ogni chiamata, non un valore catturato.

**Con lo stato dello scorrimento (R39 · FY-65).** `rememberFluidEdgeOverscroll(state)` per una `LazyColumn`/`LazyRow`
(`LazyListState`), una griglia pigra (`LazyGridState`) o una colonna con `verticalScroll` (`ScrollState`) ricava `canScroll`
come `FluidScreen`: `canScrollForward || canScrollBackward`, letto a ogni gesto. `canScroll` decide il bordo **in fondo**:
su una pagina più corta della finestra il dito che spinge in su non fa più salire il contenuto (con la firma di serie
`{ true }` sale, e porta su anche quello che ha in cima, titolo compreso); il bordo in cima cede sempre, perché è da lì che
si tira per aggiornare. Quando la lista si allunga il bordo in fondo torna senza ricomporre. Lo stato si rifà se cambia lo stato dello scorrimento o il movimento ridotto. La firma
con `canScroll` resta com'è, col suo valore di serie: chi la usa non cambia.

**Versione.** Pubblico dalla 1.14.0 (`rememberFluidEdgeOverscroll` + i due modificatori); in `FluidScreen` c'era dall'inizio.

## Fondale: FluidAmbient, FluidAmbientCanvas, FluidAmbientSurface

**Cos'e'.** Il vetro sopra una pagina grigia e' invisibile per costruzione (rifrange una pagina piatta e ne ottiene una
piatta): il fondale e' cio' che si guarda *attraverso*. `FluidAmbient(tone, intensity, urgent, live)` e' una lavata
di colore procedurale (l'anello dei toni di `FluidHero`: stessa mappa sezione→colore, quindi testata e fondale non
divergono), segue accento dinamico, AMOLED e Material You senza un asset.

**Niente disegni** (dalla 4.0, R5 C9, scelta di Alessio del 29/11: «toglierli del tutto»). Fino alla R5 sopra la lavata
c'era un motivo (`FluidHeroMotif`: puntini, barre, onde, 320×300 dp in alto a destra): stava dietro i titoli e fra le
card, e in «Liste lunghe» le barre sembravano tasti spenti o scheletri di caricamento. `motif` e `showMotif` restano nel
costruttore, **deprecati e ignorati**, perche' le chiamate di prima compilino: toglieteli. Resta lo sfondo sfumato
dell'accento.

**Firma essenziale.**

```kotlin
FluidAmbient(tone = FluidHeroTone.Tertiary, intensity = 1f)
FluidScreen(ambient = …)                       // un fondale per questa schermata
FluidAmbientSurface(ambient) { /* pannelli */ } // uno per la finestra intera
```

**Comportamento.**

- **Opaco, sempre**: l'invariante che regge le transizioni di rotta (una pagina leggibile a ogni pixel di ogni fotogramma).
  La traslucenza del disegno e' *interna* alla pagina.
- `intensity = 0` e' *esattamente* il fondo piatto di prima (`FluidAmbientTest`); sotto 1 la lavata si diluisce.
  `urgent` promuove ogni tono alla famiglia dell'errore.
- Disegno: il fondo, tre aloni radiali **fuori asse** (alto-centro `0,75` del contenitore del tono; alto-destra `0,17` dell'accento;
  sinistra a un terzo d'altezza `0,10`) — un gradiente verticale darebbe a ogni riga lo stesso colore — e nient'altro. La
  lavata resta concentrata in alto: li' sta la chrome e *non* il grosso del testo lungo (oltre `0,17` l'accento in tema
  chiaro toglie contrasto). A pagina ferma la chrome rifrange la lavata e il contenuto che le scorre sotto, come su iOS 26.
- **Cosa compra a una `FluidScreen`**: il canvas viene dipinto e registrato **prima** del corpo, in un layer suo; il corpo smette
  di essere opaco; la chrome rifrange i due impilati (ancora un'immagine opaca). Frutto: `LocalFluidCanvasBackdrop` per
  tutto il sottoalbero, quindi una card *dentro la lista* puo' essere di vetro senza campionare una registrazione che la
  contiene. Senza `ambient` le superfici di contenuto restano piene.
- `FluidAmbientSurface` registra il canvas in un layer proprio e lo offre al sottoalbero: ogni `FluidScreen` dentro
  non dipinge il suo ne' si rende opaca. `ambient = null` = comportamento di prima (ognuna il suo).
- In una barra il canvas non c'e' (la barra mette `LocalFluidCanvasBackdrop = null`): chip, segmentato, campo di ricerca e tasti di
  vetro in barra trovano il vetro della barra (3.0.1).

**Trappole.** `motif` e `showMotif` non cambiano niente (deprecati dalla R5 C9). `FluidAmbientCanvas` da solo non registra
nulla: e' il disegno. Sotto API 31 (niente `RenderEffect`) il vetro ripiega e il fondale resta una lavata.

## FluidContainerScaffold

**Cos'e'.** La destinazione opaca e delimitata per «apri una riga → dettaglio»: una `FluidScreen` con un unico gruppo contenente
`hero` e `secondary` (due `ColumnScope`, 20 dp di padding, 14 dp fra i blocchi).

```kotlin
FluidContainerScaffold(
  title = "Elemento", onBack = onBack, ambient = ambienteDellaSezione,
  hero = { Text("…") }, secondary = { /* facoltativo */ },
)
```

**Comportamento.** Su un fondale ambientale e con `RenderEffect` il gruppo e' una **lastra di vetro** (la stessa di
`FluidListGroup(glass = true)`, una per il gruppo mai una per riga, il testo sopra resta opaco); altrimenti e' il contenitore pieno
`surfaceContainerHigh` con angolo `FluidRadius.Group`. `ambient` e' il fondale della sezione da cui si arriva: senza, il dettaglio era
l'unica pagina grigia in un'app dove ogni pagina ha la sua lavata. `onBack` puo' essere `null` per un dettaglio che sta in un
pannello. La pagina e' completa al primo fotogramma (un ritardo di 170 ms sul blocco secondario e' stato tolto: si vedeva solo come
contenuto che arriva dopo che la pagina si e' posata). **Versione:** `ambient` 2.5.3, `onBack` nullo 2.5.0, lastra di vetro 3.0.0.

## Schermi larghi

Quattro livelli indipendenti, dal piu' piccolo al piu' grande. Nessuno richiede gli altri.

| livello | cosa decide | strumento |
|---|---|---|
| margine laterale | quanto e' larga la colonna di lettura | `contentMaxWidth` / `fluidScreenPadding` / `fluidReadingWidth` |
| colonne dentro la pagina | quante sezioni/card affiancate | `FluidScreenMetrics`, `fluidColumns`, `fluidGridItems`, `FluidMasonry`, `fluidGridColumns` |
| elenco + cosa scelta | due pannelli dello stesso schermo | `FluidListDetailScaffold` |
| sezioni dell'app | barra laterale o rail + un pannello | `fluidPaneLayout`, `FluidPaneScaffold`, `FluidSidebar` |

Numeri di soglia (dp) in un colpo: pagina a colonne 340 (colonna minima) × 3, massimo 1120; elenco+dettaglio ≥ 840 (360 + 480);
pannelli: 600 rail, 1000 barra laterale.

### Larghezza di lettura

`fluidScreenPadding(available, horizontalPadding, contentMaxWidth) = max(horizontalPadding, (available - contentMaxWidth)/2)`, e
`horizontalPadding` se una misura non e' finita (meglio un fotogramma da telefono che un salto). E' **l'unica riga che
distingue una pagina da telefono allargata da una da tablet** (la schermata non sa di essere su un tablet). `ContentMaxWidth`
760 dp e' una colonna di lettura comoda a `bodyLarge` (oltre 80 caratteri si legge peggio e un tablet in orizzontale ne
fa duecento); `Dp.Infinity` spegne il centraggio per una pagina che vuole tutta la larghezza.

`Modifier.fluidReadingWidth(max = ContentMaxWidth)` fa lo stesso per **un elemento qualunque** fuori da `FluidScreen`: con `layout {}` e non
`widthIn`+`align`, cosi' funziona in qualunque genitore (anche uno che non sa allineare): l'elemento continua a occupare tutta la
larghezza che riceve e mette il contenuto nel mezzo. Senza un limite di larghezza dal genitore si misura come prima.

### Colonne dentro la pagina

```kotlin
val metrics = rememberFluidScreenMetrics()
FluidScreen(
  title = "Panoramica",
  metrics = metrics,
  contentMaxWidth = FluidColumnsDefaults.WideContentMaxWidth,
) {
  fluidColumns(
    key = "sezioni",
    columns = metrics.columns(),
    sections = listOf(
      FluidColumnSection(key = "a") { SezioneA() },
      FluidColumnSection(key = "b") { SezioneB() },
    ),
  )
  fluidGridItems(items = cards, columns = metrics.columns(minColumn = FluidColumnsDefaults.MinCard), key = { it.id }) { Card(it) }
}
```

- `FluidScreenMetrics` e' il ponte perche' il contenuto e' un `LazyListScope` (non componibile, non puo' chiedere quanto e' largo): la
  schermata ci scrive `contentWidth` (margini esclusi) e `fontScale`, la lista li legge **come stato** e si ricostruisce da sola
  a ogni rotazione o finestra divisa. Senza una schermata che lo aggiorna `contentWidth` e' `Dp.Unspecified` e ogni domanda sulle
  colonne risponde **una**: la pagina del telefono.
- `columns(minColumn = 340 dp, spacing = 20 dp, maxColumns = 3)` = `fluidContentColumns(contentWidth, minColumn * max(1, fontScale), …)`:
  `((available + spacing) / (minColumn + spacing))` troncato e limitato a 1..max. **La misura minima cresce col testo**: a 1,3 tre
  colonne diventerebbero tre colonne di sillabe, quindi su un tablet in orizzontale si scende a due (2.5.1). Mai zero; larghezza non
  nota o infinita: una.
- `fluidColumns`: con **una** colonna ogni sezione e' un item come se fosse scritta a mano (sul telefono non cambia niente, nemmeno la
  composizione anticipata); con piu' colonne le sezioni stanno in **un item solo** e si dispongono a **muratura** (`FluidMasonry`: ognuna
  nella colonna piu' corta, a parita' la prima, nell'ordine scritto, quindi la lettura resta sinistra→destra, alto→basso). Per sezioni
  *brevi*: un elenco lungo in colonne non e' piu' pigro. Una griglia a righe lascerebbe buchi grandi come la differenza di altezza.
- `fluidGridItems`: con una colonna e' `items(items, key)`; con piu' colonne **ogni riga e' un item**, quindi la lista resta pigra con
  ottanta card. L'ultima riga incompleta lascia vuoto il posto, non allarga le altre; le altezze di una riga **non** si pareggiano
  (una card con una nota in piu' e' piu' alta, e va bene). Chiave di riga: `"fluid:grid-row:" + key(primo)`.
- `FluidColumnsDefaults`: `MinColumn` 340, `Spacing` 20, `GridSpacing` 14 (come `ItemSpacing`: la griglia ha un passo solo),
  `MinCard` 300, `MaxColumns` 3 («oltre tre una pagina smette di essere pagina e diventa un pannello di controllo»),
  `WideContentMaxWidth` 1120 (la misura di una pagina che si dispone in colonne; 760 lascerebbe due strisce vuote grandi come un
  telefono).
- `fluidGridColumns(available, minItem = 150 dp, spacing = 12 dp, maxColumns = 5)` e' un'altra cosa: per una `LazyVerticalGrid` di
  **tessere**, il numero discende dalla misura della tessera, non il contrario (due colonne fisse fanno tessere da mezzo schermo su un
  tablet). Mai zero, mai oltre il massimo.

**Trappole.** `FluidScreenMetrics` ha costruttore interno: si ottiene con `rememberFluidScreenMetrics()`. `fluidColumns` con piu'
colonne fa un item solo: gli indici di `FluidFastScroller`/`FluidSectionIndex` non corrispondono piu' agli elementi.

### Elenco + dettaglio: FluidListDetailScaffold

**Cos'e'.** Una pagina che elenca e ne mostra una: sul telefono l'elenco e basta, sullo schermo largo l'elenco a sinistra e la cosa scelta accanto.

```kotlin
FluidListDetailScaffold(
  ambient = ambiente,
  list = { twoPane -> Elenco(selezionaInvecDiAprire = twoPane) },
  detail = {
    val scelto = selezione
    if (scelto == null) FluidDetailPlaceholder(title = "Scegli un elemento", message = "Il dettaglio comparira' qui")
    else FluidDetailContent(item = scelto, key = { it.id }, order = { elementi.indexOf(it) }) { FluidScreen(title = it.nome, onBack = null) { … } }
  },
)
```

**Comportamento.**

- `fluidListDetailLayout(available, sizes)`: **due pannelli solo se restano quello che sono** — elenco ≥ `listMin` 360 e dettaglio ≥ `detailMin` 480,
  cioe' `available >= 840`. L'elenco e' `listFraction` 0,4 della finestra fra `listMin` 360 e `listMax` 500, e mai oltre `available - detailMin`.
  Un tablet in verticale (800) **non** ci arriva e resta una pagina sola e piu' larga (meglio che due colonne strette da telefono);
  in orizzontale ci arriva sempre. Larghezza non finita: un pannello.
- Tre decisioni: **un fondale solo** (i pannelli stanno in una `FluidAmbientSurface`); **la chrome guarda l'elenco** (il dettaglio ha
  `LocalFluidChromeController = null`, quindi non vince l'elezione e la pillola non rifrange una pagina che non ha sotto); **il
  dettaglio non esiste finche' non serve** (su un pannello solo `detail` non e' composto: la cosa scelta si apre come prima, un pop-up
  dalla riga, una pagina). Il parametro di `list` dice in quale dei due mondi si e': una riga toccata *seleziona* o *apre*.
- Ognuno dei due pannelli ha **la sua barra** (`LocalFluidPageBar = null`): due `FluidScreen` affiancate che si registrassero entrambe
  presso l'host delle pagine ne mostrerebbero una sola, larga come la finestra. Il pannello dell'elenco riceve `FluidPaneRole.List`,
  l'altro `Detail` (`LocalFluidPaneRole`).
- **L'elenco e' spostato, non ricomposto** (`movableContentOf`) quando la finestra attraversa la soglia: scritto in due punti dell'albero,
  perdeva scorrimento e scheda scelta a ogni rotazione (2.5.3).
- `FluidDetailContent`: il cambio di cosa mostrata e' un movimento fra **pari** (come le schede): niente cresce, niente arretra. Quella
  nuova arriva di `FluidMotion.PeerSlideFraction` dalla parte in cui sta nell'elenco (`order`: piu' in basso da destra, piu' in alto da
  sinistra), quella vecchia se ne va dall'altra sfumando. La nuova **non sfuma mai** ma compare `110 ms` dopo (il tempo in cui la
  vecchia se ne va), perche' dentro un fondale condiviso nessuna pagina e' opaca e le due non devono leggersi una attraverso l'altra.
  `key` decide se parte il movimento (cambia l'identita') o la pagina si aggiorna dove sta (cambia solo il dato). Chi esce si tiene
  il *suo* contenuto. Con animazioni ridotte: cambio a durata zero.
- `FluidDetailPlaceholder`: non e' un errore e non deve sembrarlo — icona velata (55%), due righe, **niente titolo grande e niente barra**
  (una pagina vuota con la chrome completa sembra non aver finito di caricare). Largo al massimo 360 dp.

**Quando il rail fa parte della soglia della finestra (F8.51).** Passa le misure ottenute con
`withWindowBreakpoint` al normale `FluidListDetailScaffold` dentro la navigazione adattiva. Dalla
soglia di finestra si tolgono la colonna del rail e il minimo dell'elenco. Il risultato è il minimo
del dettaglio.

```kotlin
val sizes = FluidListDetailSizes(listMin = 320.dp)
  .withWindowBreakpoint(twoPaneFrom = 840.dp, reservedWidth = FluidPaneSizes().rail)

FluidListDetailScaffold(ambient = ambiente, sizes = sizes, list = { twoPane -> Elenco(twoPane) },
  detail = { Dettaglio() })
```

Il rail occupa 112 dp. Allo scatto restano 728 dp per l'elenco (320 dp) e il dettaglio (408 dp).
Se usi `fluidListDetailLayout` direttamente, passagli la larghezza già disponibile nel pannello.
Per disporre direttamente i pannelli e la loro navigazione si può usare `FluidPaneScaffold`.

**Il dettaglio solo quando c'è qualcosa di aperto (F8.81, M-97 di Pampa Mail).** `FluidListDetailScaffold(ambient,
showDetail, …)`, l'overload con `showDetail` al secondo posto (obbligatorio: nessuna chiamata di prima ci arriva). Su
uno schermo largo, con `showDetail = false` l'elenco prende **tutta la larghezza** («la posta in largo»); con `true` si
stringe alla sua misura e il dettaglio entra da destra accanto a lui. È la metà della ricetta «Posta su tablet» di
[barre.md](barre.md) («La barra laterale con le sezioni»): l'app passa `showDetail` e `FluidNavigationSidebar.collapsed`
insieme, e il bordo della barra, quello dell'elenco e quello del dettaglio si muovono con la stessa molla
(`FluidMotion.DrawerTravel`).

- **Nessun salto.** L'elenco è sempre lo stesso (`movableContentOf`: si sposta, non si rifà, lo scorrimento resta). La
  sua larghezza va dalla pagina intera alla misura accanto al dettaglio calcolata sulla larghezza di adesso, quindi resta
  continua anche mentre la barra laterale cambia la pagina. Il dettaglio comincia dove l'elenco finisce, in ogni
  fotogramma, ed entra (o esce) della sua misura d'arrivo, senza andare a capo a ogni passo; se la pagina è più larga di
  quanto sarà, si allarga fino al bordo (mai un vuoto a destra). Uno o due pannelli si decidono sulla **larghezza
  d'arrivo** (dentro la navigazione con la barra laterale, quella dopo la corsa): a metà strada la scelta non cambia.
- `list` riceve `true` su uno schermo largo **anche col dettaglio chiuso**: la finestra può tenerlo accanto, quindi una
  riga toccata seleziona (l'app passa `showDetail = true`) e non apre una pagina. Su un pannello solo è l'altra firma:
  `false`, e `detail` non si compone.
- Il dettaglio resta composto mentre esce: l'app gli lascia l'ultima cosa aperta (la scena tiene `ultimaAperta`).
- **Le righe nel passaggio fra le colonne (ENG-NEW-01 di Pampa Mail, R37).** Mentre il bordo si muove l'elenco è misurato
  a ogni fotogramma alla larghezza di adesso, e una riga che va a capo in modo diverso cambia altezza. Per tutta la corsa
  del bordo, e di quella della barra laterale accanto alla pagina (anche col ☰ che la ripiega a mano), più un
  fotogramma, le righe di `fluidGroupedItems` e `fluidReorderable` lasciano la molla di posizione e vanno dritte al posto
  nuovo: niente vuoti fra le righe chiudendo una mail, niente righe coperte aprendola. L'entrata e l'uscita delle righe
  restano, e la geometria dei pannelli (larghezze, barra dell'elenco e suoi vetri, bordo col dettaglio) non cambia. Le
  righe vanno ancora a capo durante la corsa, ma sempre attaccate. Non coperti: la rotazione e la finestra divisa (la
  larghezza cambia senza una corsa dell'engine) e un `animateItem` scritto dall'app. La prova è
  `EngNew01RowsFollowEdgeTest` (sample).
- Col movimento ridotto il cambio è in un fotogramma. Il bordo destro dei due pannelli si ritaglia (senza uno strato):
  un `fluidBackgroundExtension` dell'elenco sotto la barra resta intero.
- **Le barre dei due pannelli nel passaggio** (M-147 di Pampa Mail, R37). La barra dell'elenco (campo, avatar, segno del
  sync) e quella del dettaglio («‹» e tasti) hanno vetro e contenuto in ogni fotogramma, anche quando la barra del
  dettaglio nasce in vista (i pannelli sono un posto già mostrato: un vetro che ci nasce dentro ha il suo vetro di
  nascita, vedi [piano-flottante.md](piano-flottante.md)), e col movimento ridotto la barra finale c'è dal primo fotogramma (vedi [barre.md](barre.md),
  «La barra in alto nel passaggio lista ↔ mail»). **La regola per le app: un dettaglio che carica è una `FluidScreen`
  sola.** Se il dettaglio cambia `FluidScreen` quando ha caricato (Pampa Mail: lo stato `Loading` è una `FluidScreen`
  col titolo e la «‹», senza `toolbar`; `Loaded` un'altra, con `toolbar = { … }`), la barra di prima se ne va e ne
  nasce un'altra: la «‹» del caricamento è il tasto della barra di sempre, quella caricata è un vetro del piano della
  barra dichiarata, e i tasti compaiono solo quando la mail è caricata (sul Tab S9 a +200 ms, anche col movimento
  ridotto). L'engine fa nascere la barra nuova già intera, ma non può tenere la stessa «‹» fra due schermate diverse.
  Scrivi invece una `FluidScreen` sola per il dettaglio, con la stessa `toolbar` dichiarata dal primo fotogramma (i tasti
  che aspettano i dati con `enabled = false`) e solo titolo e contenuto che cambiano:

```kotlin
FluidScreen(
  title = stato.titolo ?: anteprima.oggetto,
  onBack = chiudi,
  toolbar = {
    button(ARCHIVIA, FluidIcons.Archive, "Archivia", enabled = stato is Caricata, onClick = archivia)
    button(ELIMINA, FluidIcons.Delete, "Elimina", enabled = stato is Caricata, onClick = elimina)
    button(NON_LETTA, FluidIcons.MarkEmailUnread, "Segna come da leggere", enabled = stato is Caricata, onClick = nonLetta)
    overflow { /* … */ }
  },
) {
  when (stato) { Caricamento -> item("caricamento") { Scheletro() }; is Caricata -> messaggi(stato) }
}
```
- **Il fondale.** Dentro la navigazione con la barra laterale e il fondale della finestra
  (`FluidNavigationSidebar.ambient`), `FluidAmbientSurface` (e quindi `FluidListDetailScaffold(ambient = …)`) non ne
  dipinge un secondo: vale quello della finestra, che continua sotto la barra (un fondale solo, M-96).

```kotlin
FluidListDetailScaffold(ambient = null, showDetail = aperta != null, sizes = sizes,
  list = { dueColonne -> Posta(apreComePagina = !dueColonne) },
  detail = { Mail(ultimaAperta) })
```

### Pannelli, rail e barra laterale: fluidPaneLayout, FluidPaneScaffold, FluidSidebar

**Cos'e'.** Il livello adattivo dell'app: `fluidPaneLayout(available, sizes, hasSide, hasRail, showDetail)` e' una funzione **pura** che dice
quali pannelli stanno in scena e quanto larghi; `FluidPaneScaffold(layout, list, detail, side, rail)` li emette.

**Comportamento.**

| larghezza disponibile | cosa c'e' |
|---|---|
| `< 600` (`MediumBreakpoint`) o non finita | **un pannello** (`List`, o `Detail` se `showDetail`), niente rail: la barra in basso e' affare dell'app |
| `600 … < 1000` | un pannello + il rail (`rail` = `RailWidth` 84 + 2×`HorizontalMargin` 14 = 112) se `hasRail` |
| `>= 1000` (`ExpandedBreakpoint`) con `hasSide` | `Side` (280) + **un** pannello (`List` o `Detail`), niente rail; se `available - side < detailMin` (420) la barra laterale si sfila e torna il rail |
| `>= 1000` senza `hasSide` | un pannello + il rail |

**Due pannelli al massimo, e la barra laterale e' uno dei due**: accanto alla barra sta *o* l'elenco *o* quello che si e' aperto, mai
tutti e due (tre cose aperte insieme si leggono come tre pagine appiccicate, e con le impostazioni diventano tre livelli della stessa gerarchia
visibili in una volta). L'elenco+dettaglio **affiancati** sono `FluidListDetailScaffold`, non questo.

- `FluidPaneSizes(side 280, list 380, detailMin 420, rail 112)`: `list` serve solo a calcolare `splits`; le larghezze reali con la barra laterale
  sono `pane = available - side`. Il dettaglio non si comprime mai sotto `detailMin`: si sfila prima la barra, poi la lista.
- `FluidPaneLayout.splits` e' una **capacita'**, non cio' che si vede: «la finestra tiene l'elenco e la cosa aperta come due posti distinti»
  (`available - list >= detailMin`, solo da 1000 in su). Con `splits` il pannello fuori scena resta **composto e largo zero**: il suo `NavHost` conserva grafo e pila,
  ri-mostrarlo e' un cambio di misura; smontarlo darebbe un controller senza grafo e una rotta verso di lui che esplode. Senza `splits`
  aprire una nota la *impila* sopra l'elenco, come sul telefono.
- `FluidPaneScaffold` emette solo i pannelli di `layout.panes` (un pannello nascosto non e' largo zero, non c'e': la sua `FluidScreen` non registra un
  fondale che nessuno vede), e per ciascuno dichiara `LocalFluidPaneRole` e `LocalFluidRouteFront` (due pannelli sono davanti entrambi: senza dirlo
  la chrome eleggerebbe l'ultimo registrato in un momento qualsiasi; cosi' fra i davanti l'ultimo e' il dettaglio). I controller di navigazione stanno
  **fuori**, nella shell.
- `FluidSidebar(backdrop, header, footer) { LazyListScope }`: chrome, quindi **di vetro** (ruolo `Floating`, `GlassDefaults.floatingTint`), `Margin` 12 dp dai bordi
  e dentro gli inset di sistema; contenuto `LazyColumn` (cento voci scorrono, testa e piede stanno fermi).
  Solo dove la lista prosegue, le righe sfumano nel vetro in una fascia di 16 dp al massimo, come in
  `FluidNavigationSidebar`. La fascia si ritira con gli ultimi pixel di scorrimento, anche quando la prima o l'ultima
  voce è più bassa della fascia: la barra ricorda la loro misura dall'ultima volta che erano disposte.
  Eccezione: `LazyListLayoutInfo` non espone la misura delle voci non disposte. Con una voce di capo più bassa di
  circa 10 dp in coda, o 14 dp in testa, la profondità della fascia cambia quindi in un passo in tre casi: al primo
  arrivo in fondo, se l'ultima voce non è mai stata disposta (salto di circa 10 dp meno la sua altezza); in testa dopo
  un ripristino dello stato; in coda quando cambia il numero di voci davanti a un'ultima voce già misurata.
  Un'ultima voce misurata bassa che cresce fuori vista accorcia la fascia in anticipo, e al rientro la fascia torna
  piena in un passo. In tutti questi casi cambia solo la profondità della fascia, mai la sua presenza. Se tutto ci sta, le voci restano interamente visibili. `FluidSidebarSection(title)` titola un gruppo (maiuscolo);
  `FluidSidebarRow(label, selected, onClick, icon, tint, detail, badge, contextActions)` e' una riga da `RowHeight` 44 dp con piastrella d'icona, ruolo `Tab` e
  `selected` per TalkBack. La selezione e' **un velo dell'accento al 14%**, non una pillola di vetro: dentro una barra gia' di vetro un secondo vetro non si vede.
  Il nome della riga scelta e' **l'inchiostro delle altre righe** in SemiBold, non l'accento (F8.104, M-108 di Pampa Mail): sul vetro scuro sopra un contenuto
  chiaro (una pagina bianca, un avatar chiaro) l'accento scendeva sotto 3:1 (Iris 2,6:1 nel pannello di Mail), e il vetro tiene a 4,5:1 solo l'inchiostro del
  tema. L'accento resta sulla piastrella e sul velo. Sullo scuro il velo dell'accento schiarisce la riga e l'inchiostro va un poco oltre quello del tema, fino al
  bianco pieno col Verde e l'Arancio (`sidebarRowSelectedInk`).
  **Dalla 3.1.0 (Pampa Mail), tutto opt-in:** `FluidSidebarRow(label, selected, onClick, modifier, icon, tint, detail, badge, level = 0, leading = null, trailing = null,
  minHeight = FluidSidebarDefaults.RowHeight, contextActions = null)` è un **overload**: i parametri nuovi stanno prima di `contextActions`, che resta l'ultimo, quindi la lambda finale è il menu in
  tutte e due le firme, e la firma della 3.0 (`contextActions` nono) resta identica (con i valori di serie le due disegnano la stessa riga). `FluidSidebarSection(title, modifier, leading = null,
  detail = null, uppercase = true)` ha i parametri in coda (la sua ultima non era una lambda).
  - **`level`** annida: ogni livello sposta la riga di `FluidSidebarDefaults.IndentPerLevel` (16 dp) fino a `FluidSidebarDefaults.MaxIndentLevels` (6: oltre, le righe non si spostano più: una barra da 360 dp con una cartella a dieci
    livelli non deve lasciare al nome tre lettere). Per le cartelle dentro le cartelle. Il velo della selezione resta largo quanto la riga: è la riga a essere scelta, non il rientro. Negativo vale 0.
  - **`leading`** è un contenuto **al posto** della piastrella (un avatar, un pallino di colore, la freccia che apre un gruppo): se c'è, `icon` e `tint` non si disegnano. **`trailing`** è un contenuto **dopo** `detail` e `badge`
    (un `FluidBadge` coi non letti); non cambia la semantica della riga: **se porta un numero, la riga lo dice una volta sola** (nel nome, non anche nel badge).
  - **`label: AnnotatedString`** (R38, P-57 di PampAI): una **terza** firma, uguale a quella della 3.1.0 ma con l'etichetta che porta i suoi stili (le parole trovate di una ricerca, quelle cambiate), come
    `FluidListRow(title: AnnotatedString, …)`: `FluidSidebarRow(label = buildAnnotatedString { … withStyle(SpanStyle(background = …)) { append("in") } … }, selected, onClick)`. Gli stili si
    sommano a quelli della riga (la riga scelta è più marcata, il colore è quello del lato del vetro): uno stile con la stessa proprietà vince. TalkBack legge il testo intero. Col testo grande (la voce
    va a capo) gli stili restano. Senza stili la riga è quella con `String`, pixel per pixel; le due firme con `String` sono quelle di prima. `contextActions` resta l'ultimo parametro: la lambda finale è il menu.
    Prova: `R38P57SidebarHighlightTest`.
  - **`minHeight`**: di serie 44 dp (`RowHeight`); una riga che è il bersaglio principale di una barra usata col dito passa `FluidSidebarDefaults.ComfortableRowHeight` (48 dp, QLT-21); col testo grande la riga cresce comunque.
    `RowHeight` resta a 44 perché cambiarla sposterebbe tutte le barre che esistono. Il pannello `FluidDrawer` ([`menu-modali.md`](menu-modali.md)) usa le stesse righe.
  - **Testo grande (F8.79, M-94 di Pampa Mail)**: da 130% in su (`fontScale ≥ 1,3`, la soglia dei menu) il nome della riga va a capo **a parola intera**, fino a tre righe, come una lista di iOS, e la riga si alza; prima era `maxLines = 1`
    coi puntini e al 200% si leggeva «Posta in ar…». Se la parola più lunga non sta nella larghezza della riga («Contrassegnati»), il testo si rimpicciolisce **quanto basta** perché stia su una riga, mai sotto la taglia del 100%:
    nessuna parola spezzata a metà. Lo stesso per il titolo di una sezione; il dettaglio (`detail`) va su due righe. Sotto il 130% e al 100% la riga è identica a prima (una riga, i puntini, 44 dp).
  - **Sezione**: `leading` (l'avatar o il colore di un account, quando il gruppo è «le cartelle di questo account»; non è toccabile: un'intestazione che si apre è una `FluidSidebarRow`), `detail` (una parola o un numero a destra:
    «12», l'indirizzo), `uppercase = false` quando il titolo è un nome proprio o un indirizzo, che le maiuscole deformano.

```kotlin
FluidSidebar(backdrop = backdrop, header = { Text("Menu") }) {
  item { FluidSidebarSection("Sezioni") }
  item { FluidSidebarRow(label = "Panoramica", selected = true, onClick = {}, icon = Icons.Rounded.Home, detail = "12") }
}
```

**Trappole.** `FluidPaneScaffold` da' ai pannelli `weight(1f)`: la misura reale di un pannello e' *il resto della riga*, e `listWidth`/`detailWidth`/`railWidth`
del layout servono a chi le legge (e a `splits`). `hasRail = true` senza passare `rail =` non disegna il rail. Il `backdrop` della barra laterale e' di norma quello
della chrome (`activeBackdrop`), non uno suo. Il controller di navigazione non vive dentro il pannello: un pannello smontato lo perderebbe.

## Liste lunghe: scorrimento rapido e indice di sezione

I due componenti stanno **sopra** la lista (nello slot `overlay` di `FluidScreen`, o in un `Box` che fa da genitore) e fanno cose diverse:

| | `FluidFastScroller` | `FluidSectionIndex` |
|---|---|---|
| mestiere | **scorre**: la posizione del dito e' la posizione della lista | **salta** fra sezioni semantiche |
| unita' | elementi (frazione continua) | ancore (`FluidSectionAnchor(key, label, itemIndex)`), al piu' 8 |
| chi sposta la lista | lui (`scrollToIndex`) | **l'app**, in `onSelectSection` |
| compare | mentre la lista scorre + 1,2 s, non prende tocchi finche' non si vede | sempre (barretta a riposo) |
| presa | al contatto con la maniglia | **tenendo premuto** (pressione lunga) |
| soglia lista | `minItems` 30 | 2 ancore |

### FluidFastScroller

**Cos'e'.** Una maniglia di vetro sul bordo di una lista lunga che la porta in un colpo dove si vuole, con una bolla che dice dov'e' si e' arrivati
(«Marzo 2024», «M»). Due app se l'erano scritto, e ognuna aveva l'altra meta': una la bolla e il vetro ma la posizione in frazioni da fornire,
l'altra contava le righe ma non diceva dove si era.

```kotlin
FluidFastScroller(
  state = listState,                           // LazyListState | LazyGridState | target
  label = { index -> etichettaDi(index) },     // null o vuota: niente bolla e niente colpo
  backdrop = backdrop,                         // solo se disegnato dall'overlay di FluidScreen
  modifier = Modifier.padding(vertical = 8.dp),
)
```

**Comportamento.**

- **Posizione in elementi, non in pixel**: una lista pigra conosce l'altezza solo di cio' che e' a schermo. Con righe quasi uguali sono indistinguibili; con righe
  diverse la maniglia e' approssimata, ma **il dito resta 1:1 con la maniglia** perche' durante il gesto la maniglia non legge la lista: si sposta di quanto si sposta il dito
  (`FluidFastScroll.scrubbedFraction`, **relativa**: non salta sotto il dito alla presa, e un dito che esce dalla pista e rientra non la lascia indietro).
  `fractionalFirstIndex` conta anche la parte gia' scorsa del primo elemento (3,25) cosi' la maniglia non fa un gradino per elemento alto.
- `FluidFastScrollTarget` e' l'interfaccia (totale, visibili, primo, primo frazionario, in-scorrimento, `scrollToIndex`) per una lista, una griglia o un contenitore tuo
  (`rememberFluidFastScrollTarget`, una per stato). **Tutto cio' che si legge deve essere stato di snapshot**: si legge nel disegno, a ogni fotogramma, senza ricomporre.
- Compare quando `isScrollInProgress` o si tiene la maniglia; sparisce dopo `FluidMotion.FastScrollerHideMillis` (1,2 s). **Non prende i tocchi finche' non e' visibile
  (> 0,3)**: un dito sul bordo di una lista senza maniglia scorre la lista. Il dito che prende la maniglia e' consumato: non va alla lista ne' al back della pagina.
- Maniglia = **goccia** (`glassDrop`): piena a riposo, lente e +15% sotto il dito; senza `backdrop` o sotto API 31 e' una pastiglia dipinta. Bolla = pannello compatto
  (`panelOptics(compact = true, overSharpPage = true)`), solo durante la trascinata. Misure: 28×52 dp, 4 dp dal bordo, 10 dp alla bolla.
- Sui bersagli Compose (`LazyListState` e `LazyGridState`) il salto durante il trascinamento avviene in modo **sincrono** nello stesso fotogramma (`requestScrollToItem`, R38 · MG-17) con un solo indice (`requestedIndex`, allineato anche in fondo) e deduplicazione per evitare lavoro ripetuto; per i bersagli personalizzati e TalkBack `setProgress` resta il canale **conflated**. La posizione verticale della bolla si legge solo nel piazzamento (zero rimisure di vetro/testo per pixel, posizionata esplicitamente sul lato corretto anche in RTL) e la molla di velocità gira solo quando il vetro della goccia è attivo.
- **Una griglia tua da 10.000 celle e piu' (R39 · MG-20).** `ImmediateFluidFastScrollTarget` e' **pubblica** (stesso nome e stessi membri `scrollKey` e `requestScrollToIndex` di prima, nessun altro cambio): un bersaglio che l'app scrive per un suo contenitore salta nello stesso fotogramma del dito, come le liste e le griglie di Compose, invece di passare dal canale. Senza, il gesto su una libreria enorme resta indietro. I due bersagli di `rememberFluidFastScrollTarget` restano interni.

  ```kotlin
  class MiaGrigliaTarget(private val state: LazyGridState) : ImmediateFluidFastScrollTarget {
    override val scrollKey: Any get() = state               // chi ascolta lo scorrimento rapido (la testata sticky) si riconosce da questa chiave
    override val totalItems get() = state.layoutInfo.totalItemsCount
    override val visibleItems get() = state.layoutInfo.visibleItemsInfo.size
    override val firstIndex get() = state.firstVisibleItemIndex
    override val fractionalFirstIndex get() = firstIndex + 0f   // o FluidFastScroll.fractionalFirstIndex(...) se le celle sono alte
    override val isScrollInProgress get() = state.isScrollInProgress
    override fun requestScrollToIndex(index: Int) = state.requestScrollToItem(index)   // sincrono: niente coroutine
    override suspend fun scrollToIndex(index: Int) = state.scrollToItem(index)         // per TalkBack e `setProgress`
  }
  FluidFastScroller(target = remember(grid) { MiaGrigliaTarget(grid) }, label = { i -> mesi[i] })
  ```
- **Una lista o griglia che il vetro deve sentire senza ricomporre (R39 · MG-21).** `FluidObserveGlassScroll(state: ScrollableState)` fa sapere al vetro che quello scorre, inerzia compresa (la finestra e' in moto: la politica vota i fotogrammi e il vetro rimanda alla posa i suoi cambi, come durante ogni scorrimento), **senza** che il contenuto si ricomponga: lo stato di scorrimento si legge in un suo ambito (una funzione che non ritorna niente ha il suo, e si riavvia da sola), non nel tuo. Va chiamata una volta per lista/griglia/pager che l'app scrive per conto suo (dentro la `FluidScreen` la fa gia' la schermata). `ObserveGlassScroll(LazyListState)` resta com'era.
- **Una vibrazione per momento**: `GestureStart` alla presa, un `Tick` per ogni **etichetta** attraversata (non per pixel ne' per elemento: tre righe con la stessa etichetta fanno un colpo),
  niente al rilascio. Animazioni ridotte: niente dissolvenza.
- **TalkBack**: un cursore sempre presente (striscia di 48 dp, MG-04, senza tocchi propri) con l'etichetta come stato e `setProgress`.
- Occupa tutto il genitore e **non prende tocchi** se non quelli della maniglia: si accorcia con `Modifier.padding` (sotto una barra, sopra una tab bar).

**Trappole.** `backdrop` solo dall'overlay: dentro il corpo registrato campionerebbe se stessa. In una `FluidScreen` gli indici partono da 1 (il titolo e' l'item 0): `label(0)` deve poter dare `null`.
Sotto 30 elementi, o se tutta la lista sta a schermo, non si vede: ed e' voluto.

### FluidSectionIndex

**Cos'e'.** Un indice trascinabile per salti semantici (giorni, mesi). A riposo e' **una barretta** (nessun pannello, nessuna pillola, niente che competa con la pagina); toccato si
**dispiega nella barra di scorrimento che e'**: le stazioni si aprono su una pista di vetro a tutta altezza, una lente viaggia sotto il dito e la bolla la segue.

```kotlin
val sezioni = listOf(FluidSectionAnchor("gen", "Gen", itemIndex = 1), FluidSectionAnchor("feb", "Feb", itemIndex = 9))
val attiva = activeFluidSectionForItemIndex(sezioni, listState.firstVisibleItemIndex)?.key
FluidSectionIndex(
  sections = sezioni,
  activeSectionKey = attiva,
  onSelectSection = { anchor, motion ->
    scope.launch {
      if (motion == FluidSectionSelectionMotion.Animated) listState.animateScrollToItem(anchor.itemIndex)
      else listState.scrollToItem(anchor.itemIndex)           // mentre il dito trascina: niente movimento in coda
    }
  },
  modifier = Modifier.align(Alignment.CenterEnd),
  backdrop = backdrop,
)
```

**Comportamento (e il perche').**

- **Si prende solo tenendo premuto** (pressione lunga, `longPressTimeoutMillis`, dito entro lo slop). Prima prendeva al tocco e doveva (lo scorrevole della lista rivendica alla *sua* soglia), ma
  un controllo che rivendica al tocco rivendica anche cio' che non era per lui: sul bordo destro, all'altezza del pollice, la lista saltava a una sezione a caso circa un gesto su cinque.
  Chi vuole scorrere si muove subito, chi vuole l'indice si ferma. Il nodo condivide i puntatori con i fratelli (`sharePointerInputWithSiblings`): la lista sotto vede lo stesso gesto.
- **Il bersaglio e' la barretta e viaggia con lei**: `MinTouchWidth` 28 dp × (`RestBarHeight` 50 + `HitMargin` 16), non 48×136 appoggiati al bordo: ogni dp di quel riquadro e' un dp in cui scorrere non funziona. Una striscia da 48 dp (`TouchWidth`) e' il genitore di layout.
- Il trascinamento e' **relativo** al punto della presa: si apre dove sei e la barretta a riposo e il nastro aperto non hanno la stessa altezza, quindi mappare la y assoluta farebbe saltare la pagina senza muovere un millimetro.
  Le stazioni esistono solo da aperto (a riposo e' un indicatore: otto tacche invitano gia' al tocco mentre si scorre). Il nastro aperto e' poco piu' di meta' schermo (`ExpandedTrackFraction` 0,55, 260–460 dp), non tutto: un nastro alto come il display costringe il pollice a percorrere l'altezza del telefono.
- Il campionamento: piu' di `maxVisibleAnchors` (8) ancore → `sampleFluidSectionAnchors` tiene prima e ultima, distribuisce le altre, e **tiene l'attiva** fra le visibili.
  Meno di 2 ancore (dopo il campionamento): niente indice.
- Ingresso e uscita per **offset e alfa**, mai una scala: un layer scalato sopra un vetro rifrange cio' che non c'e' piu' (il `scaleIn(0,92)` faceva «respirare» il fondale). In RTL verso il bordo opposto.
- Aptica: `GestureStart` alla pressione lunga, un `Tick` solo per una **tacca attraversata** (il primo evento a dito fermo non lo e': non suona un secondo colpo ne' riseleziona la sezione dov'era gia').
  `FluidSectionSelectionMotion.Animated` per la selezione da TalkBack/azioni, `Immediate` mentre il dito trascina.
- TalkBack: **un solo cursore** (`progressBarRangeInfo` con i passi, `stateDescription` «posizione», azioni «sezione precedente/successiva») invece di quattro puntini sovrapposti. Rispetta gli inset dei gesti di sistema a destra.
- `backdrop`: **solo dall'overlay di `FluidScreen`** (un indice dentro il corpo registrato campionerebbe se stesso). Senza, la pista e' un riempimento `surfaceContainerHigh`.

**Trappole.** Lo scorrimento e' **dell'app** («callers own scrolling»): l'indice non conosce item statici in testa (il titolo di `FluidScreen`!). `itemIndex` deve contare tutto cio' che sta sopra. `activeFluidSectionForItemIndex` sceglie l'ancora con `itemIndex`
piu' grande non oltre il primo item visibile.

## Token, costanti, Defaults

| oggetto | valori |
|---|---|
| `FluidScreenDefaults` | `ControlRowHeight` 44, `ScrollEdgeDeadZone` 8, `ScrollEdgeRampDistance` 64 (i vecchi `ShieldDeadZone` e `ShieldRampDistance`, deprecati, hanno lo stesso valore), `GlassFadeTail` 34 (deprecato: solo per la fascia di ripiego), `CompactTitleInset` 84, `HorizontalPadding` 20, `ContentMaxWidth` 760, `ItemSpacing` 14, `TitleTopSpacing` 4, `TitleBottomSpacing` 10, `ContentBottomSpacing` 28, `RefreshTrigger` 76, `RefreshHold` 56; `topBarHeight()`, `bottomContentPadding(extra)` |
| `FluidColumnsDefaults` | `MinColumn` 340, `Spacing` 20, `GridSpacing` 14, `MinCard` 300, `MaxColumns` 3, `WideContentMaxWidth` 1120 |
| `FluidPaneDefaults` | `MediumBreakpoint` 600, `ExpandedBreakpoint` 1000; `FluidPaneSizes`: side 280, list 380, detailMin 420, rail 112 |
| `FluidListDetailSizes` | `listMin` 360, `listMax` 500, `listFraction` 0,4, `detailMin` 480 |
| `FluidSidebarDefaults` | `Margin` 12, `RowHeight` 44 |
| `FluidFastScrollerDefaults` | `MinItems` 30, `ThumbWidth` 28, `ThumbHeight` 52, `EdgeInset` 4, `BubbleGap` 10, `PressedScale` 1,15, `AccessibilityStrip` 48 (MG-04); nascondi dopo `FluidMotion.FastScrollerHideMillis` 1200 ms |
| `FluidSectionIndexDefaults` | `MaxVisibleAnchors` 8, `TouchWidth` 48, `MinTouchWidth` 28, `RestBarWidth` 5 × `RestBarHeight` 50, `HitMargin` 16, `RestTrackFraction` 0,42 (160–300 dp), `ExpandedTrackFraction` 0,55 (260–460 dp), `ExpandedTrackWidth` 20, `LensSize` 34, `MarkSize` 4, `ActiveMarkWidth` 16, `MarkSpacing` 10, `EdgePadding` 4, `ExpandedMargin` 18, `ExpandedMarkInset` 16 |
| elastico (interno, in `FluidScrollPhysics.kt`) | resistenza 0,55; tetto 24% della vista; velocita' massima 5500 px/s; morph solo se `fontScale < 1,3`; compatto = 0,62 × grande; faccette ogni 2400 ms |

## Cosa e' verificato dai test

- `FluidScrollPhysicsTest` (engine-ui, 16): progresso del titolo lineare e limitato, binario prima di misurare; **nessun punto di riposo fra le due case**; quando il morph e' sostituito
  (testo grande, a capo, animazioni ridotte); **una sola copia del titolo a ogni progresso**; copie disgiunte nel passaggio per l'accessibilita'; gomma di UIKit e sua inversa, simmetrica sui due bordi; pagina
  corta: niente bordo basso ma bordo alto aperto per il refresh; soglia asimmetrica della barra (nascondere chiede piu' che rivelare).
- `FluidChromeMotionTest` (11): intensita' del vetro (zona morta e rampa), offset e assestamento della barra storica, **elezione del fondale davanti** (davanti non e' il nuovo; passa di mano a conferma; resta a gesto annullato; ripiego).
  `FluidChromeTransitionTest` (3): durante il movimento la chrome rifrange le due pagine.
- `FluidColumnsTest` (6), `FluidGridColumnsTest` (3), `FluidReadingWidthTest` (5), `FluidListDetailLayoutTest` (5), `FluidPaneLayoutTest` (7): tutti **numeri puri** — colonne per larghezza e per scala del testo, muratura, margine di lettura, soglie dei pannelli, barra laterale che si sfila.
  `SidebarEdgesTest` (sample) misura i bordi di `FluidSidebar` sui pixel durante lo scorrimento, a fondo lista e
  quando la lista si accorcia, anche in RTL con la scala del carattere al 200% su testa e piede, e scorrendo di 1 px
  alla volta con una prima voce di 4 dp e un'ultima di 2 dp. Nessun test compone `FluidPaneScaffold` o `FluidMasonry`. `FluidListDetailScaffold` lo compongono `F8p51NavigationTest` e, dalla F8.81, `F8p81NavigationSidebarTest` (sample): elenco largo e dettaglio accanto, il passaggio fotogramma per fotogramma con la barra laterale (il bordo del dettaglio su quello dell'elenco, la prima riga ferma, il dettaglio della sua misura d'arrivo), il movimento ridotto.
- `FluidAmbientTest` (6): intensita' 0 = fondo piatto, sette toni sette colori, `urgent`, polarita' del fondo rispettata, lavata in scala, il motivo deprecato non cambia nessun colore (R5 C9). I pixel del fondale senza disegni, della card e della fascia senza figura e dei tasti a capsula li prova `C9FormeEFondaliTest` (galleria, Robolectric). `FluidFastScrollTest` (18, puri) e `MoreComponentsTest` (lista corta senza maniglia, target proprio, `minItems`).
  `FluidSectionIndexTest` (6) e, in Robolectric, `FluidMatrixTest`/`AllGlassTest`: tenere premuto apre il nastro, `GestureStart` senza `Tick`, il tick per tacca, la bolla.
- `FluidHeadingSemanticsTest`: il titolo grande e' `heading()`.
- F8.107: `F8p107TitleRoomTest` (engine-ui, 7, numeri puri: lo spazio del campo accanto al titolo, il posto del titolo che
  al centro non ci sta, quando il titolo parte agganciato, la soglia dei 600 dp, il vetro in viaggio che segue i bordi);
  nella galleria `F8p107LandscapeTitleTest` (il telefono in
  orizzontale, in chiaro, in scuro da destra a sinistra e col sottotitolo), `F8p107PortraitTitleTest` (la guardia in
  verticale), `F8p107RotationTitleTest` (la rotazione in cima e a metà scorrimento, con una pagina che la vive senza
  ricrearsi), `F8p107TabletBarTitleTest` e `F8p107PhoneLandscapeBarTitleTest` (la barra della Posta di Mail: il titolo
  intero, il campo di almeno 120 dp, niente sovrapposizioni; chiaro, scuro, da destra a sinistra, testo a 1,3 e 2, titolo
  lunghissimo), `F8p107PhoneBarTitleTest` (il telefono in verticale: il campo a 320 dp come prima, nessun titolo accanto),
  `F8p107FingerScrollTitleTest` (lo scorrimento col dito nel guscio di Mail: il titolo agganciato si vede).
- R38 · MG-16, MG-19, P-82: `R38MG16ThemeTitleColorTest` (sample: cambio tema Chiaro ↔ Scuro istantaneo sul titolo grande in `FluidScreen` e `FluidPageHost` senza residui della sonda o di `FluidBarShadeMemory`), `R38MG19RtlTitleTest` (sample: titolo grande e morph in RTL `ar-SA` ancorati al bordo destro con `TransformOrigin(1f, 0f)`, pulsanti asimmetrici, movimento ridotto e LTR `it-IT` invariato), `R38P82InlineSubtitleTest` (sample: `inlineSubtitle` e `icon` sul titolo in linea in `FluidScreen` con e senza `onBack`/menu selettore, `FluidPageHost` e `FluidPageChrome`, anche al 200% e in RTL `ar-SA`), `R38P15UiPureAndCompatTest` (engine-ui: geometria pura RTL/LTR, scala testo inline e compatibilità binaria JVM).
- Il bordo dello scorrimento: `FluidScrollEdgeTest` (la disponibilita' e il ripiego, il profilo di ogni stile, `reach`), `FluidScreenScrollEdgeTest` (17: la taglia del riquadro della barra, i nomi deprecati, l'intensita' in alto e in basso, lo scorrimento che resta, chi sta in fondo e il suo registro, il lato dalla sonda), `FluidAnchoredBarEdgeTest` (3: la barra ancorata pesa la striscia fra due pagine come pesava la fascia), `GlassScrollEdgeTest`, `GlassScrollEdgeSceneTest` e `GlassScrollEdgeTuningTest` (il profilo, il velo e le manopole sul banco), `FluidScrollEdgeLeversTest` (le passate e le leve) e `F8p127ScrollEdgeBlurTest` (sample: la catena sfoca in tutte e due le direzioni con ogni ottica, ferma e in moto, e una `FluidScreen` a ottica Ridotta sfoca anche col dito che trascina, in verticale e in orizzontale come M-127 di Pampa Mail; la leva di misura rimette il difetto). **Non provato dai test**: lo scurimento sul contenuto scuro sul dispositivo (e' provato sul banco), e il costo della striscia doppia in un lancio.
- **Non provati da test**: refresh col dito e `FluidEdgeOverscrollState` composto in una pagina vera, `FluidScreen` con `metrics`, tutti i fotogrammi del morph (da guardare sul dispositivo).

## Dove guardare

Percorsi sotto `engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/`:

- `FluidScreen.kt` — `FluidScreen`, `FluidBarAction`, `FluidChromeController`, `ProvideFluidChrome`, `FluidScrollToTopBus`, `FluidScreenDefaults`, la barra (`FluidTopBar*`, `FluidTopBarBackground`: bordo o fascia), il titolo grande (`FluidLargeTitle`), `FluidTitleMorphState`, facette, intensita' del vetro, il bordo in basso.
- `FluidScrollEdge.kt` — il bordo dello scorrimento (`FluidScrollEdge`, `FluidScrollEdgeStyle`, `FluidScrollEdgeDefaults`, `fluidScrollEdgeAvailable()`); il programma e il profilo sono in `ui/glass/field/GlassScrollEdgeShader.kt`.
- `FluidCollapsingHeader.kt` — il titolo che si ritira fuori da `FluidScreen` (`FluidTitleCollapse`, `FluidCollapseScroll`).
- `FluidScrollPhysics.kt` / `FluidOverscroll.kt` — gomma, `FluidEdgeOverscrollState`, snap del fling, regole dei due titoli; i due modificatori pubblici.
- `FluidAmbient.kt`, `FluidAmbientSurface.kt` — fondale e fondale di finestra. `FluidContainerScaffold.kt` — dettaglio opaco.
- `FluidReadingWidth.kt`, `FluidColumns.kt`, `FluidGridColumns.kt` — larghezza, colonne, muratura, tessere.
- `FluidListDetail.kt`, `FluidSettingsPanes.kt` (R38 · E-121), `FluidPaneScaffold.kt`, `FluidSidebar.kt` — schermi larghi e impostazioni a due pannelli (soglia 840 dp; prove `R38E121SettingsPanesTest` in `sample` e `R38ArchiveUiComponentsTest` in `engine-ui`).
- `FluidFastScroller.kt`, `FluidSectionIndex.kt` — liste lunghe.
- Esempi: `sample/.../GalleryActivity.kt` (shell), `catalog/AllGlassDemo.kt` (indice, rail), `catalog/MoreComponentsDemo.kt` (scorrimento rapido).

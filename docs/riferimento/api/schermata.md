<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/schermata.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# API · Schermata e scheletro

_Generato sull'engine 4.0.0-dev da `scripts/gen_api_catalog.py`. Non si modifica a mano._

## `engine-ui/ui/fluid/FluidAmbient.kt`

- `data class FluidAmbient(val tone: FluidHeroTone, @Deprecated("Il fondale non ha più disegni (4.0, R5 C9): togli motif, basta il tono.") val motif: FluidHeroMotif = FluidHeroMotif.Glow, val intensity: Float = 1f, val urgent: Boolean = false, @Deprecated("Il fondale non ha più disegni (4.0, R5 C9): showMotif non cambia niente, toglilo.") val showMotif: Boolean = true, val live: FluidLiveBackground? = null)` — Il fondale di una schermata: una lavata di colore, e nient'altro.
- `@Composable fun FluidAmbientCanvas(ambient: FluidAmbient, modifier: Modifier = Modifier)`

## `engine-ui/ui/fluid/FluidAmbientSurface.kt`

- `@Composable fun FluidAmbientSurface(ambient: FluidAmbient?, modifier: Modifier = Modifier, content: @Composable () -> Unit)` — Un fondale solo, sotto tutta la finestra.

## `engine-ui/ui/fluid/FluidChromePageWriter.kt`

- `fun Modifier.fluidChromePages(): Modifier`

## `engine-ui/ui/fluid/FluidCollapsingHeader.kt`

- `class FluidTitleCollapse internal constructor(internal val morph: FluidTitleMorphState, internal val progress: State<Float>, internal val glassIntensity: State<Float>, internal val scroll: FluidCollapseScroll)` — The large title that rises into a bar of glass, for a screen that is not a [FluidScreen].
  - `val collapseProgress: Float get()` — 0 while the large title is at rest, 1 once it has docked in the bar.
- `@Composable fun rememberFluidTitleCollapse(title: String, listState: LazyListState, horizontalPadding: Dp = FluidScreenDefaults.HorizontalPadding, topBarHeight: Dp = FluidScreenDefaults.topBarHeight()): FluidTitleCollapse` — Remembers the state the title's two homes are solved against.
- `@Composable fun rememberFluidTitleCollapse(title: String, scroll: FluidCollapseScroll, horizontalPadding: Dp = FluidScreenDefaults.HorizontalPadding, topBarHeight: Dp = FluidScreenDefaults.topBarHeight()): FluidTitleCollapse` — The same, for a list that is not a `LazyColumn`.
- `interface FluidCollapseScroll` — The four things the handover needs to know about a scrolling body.
  - `val firstVisibleItemIndex: Int`
  - `val firstVisibleItemScrollOffset: Int`
  - `val hasItems: Boolean` — False before the first layout pass, when nothing about the title's position is known yet.
  - `suspend fun scrollToTop()`
- `@Composable fun rememberFluidCollapseScroll(state: LazyListState): FluidCollapseScroll` — [FluidCollapseScroll] over a `LazyListState`.
- `@Composable fun rememberFluidCollapseScroll(state: androidx.compose.foundation.lazy.grid.LazyGridState): FluidCollapseScroll` — [FluidCollapseScroll] over a `LazyGridState`, so a grid can carry the same header as a list.
- `fun Modifier.fluidTitleCollapseOrigin(collapse: FluidTitleCollapse): Modifier` — The coordinate origin both anchors are solved in. Put it on the screen's own root.
- `@Composable fun FluidCollapsingTitle(title: String, collapse: FluidTitleCollapse, subtitle: String? = null)` — The large title, to be emitted as the **first item of the caller's list**.
- `@Composable fun FluidCollapsingTopBar(title: String, collapse: FluidTitleCollapse, backdrop: GlassBackdropState, modifier: Modifier = Modifier, barTint: GlassTint? = null, onBack: (() -> Unit)? = null, titleFacets: List<String> = emptyList(), contentTranslation: () -> Float = { 0f }, onTapTitle: (() -> Unit)? = null, toolbar: (FluidToolbarScope.() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {})` — The bar the title docks into: clear at the top of the page, glass once anything has passed under the status bar, and carrying the title itself once the heading has gone by.
- `@Composable fun rememberFluidTitleSnapFling(collapse: FluidTitleCollapse): FlingBehavior` — A fling that always finishes the handover.

## `engine-ui/ui/fluid/FluidColumns.kt`

- `class FluidScreenMetrics internal constructor()` — Quello che una [FluidScreen] sa della propria colonna, per chi costruisce la sua lista.
  - `var contentWidth: Dp by mutableStateOf(Dp.Unspecified)` — La larghezza della colonna di contenuto, margini esclusi; non specificata finche' non misurata.
  - `var fontScale: Float by mutableFloatStateOf(1f)` — La scala del testo di sistema. Una colonna larga abbastanza per una riga a testo normale non lo e' piu' a 1.3: le parole cominciano ad andare a capo a meta', e tre colonne diventano tre colonne di sillabe. La misura minima cresce con il testo, e le colonne calano da sole.
  - `fun columns(minColumn: Dp = FluidColumnsDefaults.MinColumn, spacing: Dp = FluidColumnsDefaults.Spacing, maxColumns: Int = FluidColumnsDefaults.MaxColumns): Int` — Quante colonne stanno nella colonna di contenuto, larghe almeno [minColumn] a testo normale.
- `@Composable fun rememberFluidScreenMetrics(): FluidScreenMetrics`
- `object FluidColumnsDefaults`
  - `val MinColumn: Dp` — La colonna piu' stretta che regge una sezione di pagina: un gruppo lista con icona, titolo su due righe e un valore a destra. Sotto questa misura le righe vanno a capo a ogni parola.
  - `val Spacing: Dp` — Lo spazio fra due colonne: quello fra due sezioni della stessa pagina, un po' piu' largo.
  - `val GridSpacing: Dp` — Fra due card affiancate: quello fra due card impilate, cosi' la griglia ha un passo solo.
  - `val MinCard: Dp` — La card piu' stretta che regge un voto: il numero, la materia su due righe, il tipo e la data.
  - `const val MaxColumns: Int` — Oltre tre colonne una pagina smette di essere una pagina e diventa un pannello di controllo.
  - `val WideContentMaxWidth: Dp` — La misura di una pagina che si dispone in colonne.
- `fun fluidContentColumns(available: Dp, minColumn: Dp = FluidColumnsDefaults.MinColumn, spacing: Dp = FluidColumnsDefaults.Spacing, maxColumns: Int = FluidColumnsDefaults.MaxColumns): Int` — Quante colonne stanno in [available], larghe almeno [minColumn], con [spacing] fra loro.
- `fun LazyListScope.fluidColumns(key: Any, columns: Int, sections: List<FluidColumnSection>, spacing: Dp = FluidColumnsDefaults.Spacing, verticalSpacing: Dp = FluidScreenDefaults.ItemSpacing)` — Le sezioni di una pagina, in colonne quando c'e' posto e una sotto l'altra quando non c'e'.
- `fun <T> LazyListScope.fluidGridItems(items: List<T>, columns: Int, key: (T) -> Any, spacing: Dp = FluidColumnsDefaults.GridSpacing, contentType: Any? = null, itemContent: @Composable (T) -> Unit)` — Card dello stesso genere — voti, materie, file — in righe da [columns], dentro una lista pigra.
- `class FluidColumnSection(val key: Any, val contentType: Any? = null, val content: @Composable () -> Unit)` — Una sezione per [fluidColumns]: una chiave stabile e il suo contenuto.
- `@Composable fun FluidMasonry(columns: Int, modifier: Modifier = Modifier, horizontalSpacing: Dp = FluidColumnsDefaults.Spacing, verticalSpacing: Dp = FluidScreenDefaults.ItemSpacing, content: @Composable () -> Unit)` — Figli disposti a muratura: ognuno nella colonna in quel momento piu' corta, a parita' la prima.

## `engine-ui/ui/fluid/FluidContainerScaffold.kt`

- `@Composable fun FluidContainerScaffold(title: String, onBack: (() -> Unit)?, modifier: Modifier = Modifier, hero: @Composable ColumnScope.() -> Unit, secondary: @Composable ColumnScope.() -> Unit = {}, ambient: FluidAmbient? = null)` — Opaque, bounded destination for row-to-detail navigation. On a screen with an ambient canvas the group that holds the content is a pane of glass (the material of `FluidListGroup(glass = true)`), on any other it is the solid container it has always been.

## `engine-ui/ui/fluid/FluidFastScroller.kt`

- `interface FluidFastScrollTarget` — Cio' che lo scorrimento rapido deve sapere di una lista, e saperla muovere.
  - `val totalItems: Int` — Quanti elementi ha la lista.
  - `val visibleItems: Int` — Quanti se ne vedono adesso (anche in parte).
  - `val firstIndex: Int` — L'indice del primo elemento visibile.
  - `val fractionalFirstIndex: Float` — `firstIndex` piu' la frazione (0..1) del primo elemento che e' gia' scorsa fuori: continuo, non a gradini.
  - `val isScrollInProgress: Boolean` — Vero mentre la lista si muove (un dito, uno scatto, una molla).
  - `suspend fun scrollToIndex(index: Int)` — Porta [index] in cima. Sospende; una chiamata nuova interrompe la precedente.
- `@Composable fun rememberFluidFastScrollTarget(state: LazyListState): FluidFastScrollTarget` — Un [FluidFastScrollTarget] su una `LazyColumn` o `LazyRow`. Una per stato.
- `@Composable fun rememberFluidFastScrollTarget(state: LazyGridState): FluidFastScrollTarget` — Un [FluidFastScrollTarget] su una `LazyVerticalGrid`. Una per stato.
- `interface ImmediateFluidFastScrollTarget : FluidFastScrollTarget` — R38 · MG-17 · Bersaglio che può saltare in modo sincrono nello stesso fotogramma (`requestScrollToItem`), evitando il ritardo del canale asincrono durante il trascinamento veloce su liste molto grandi.
  - `val scrollKey: Any` — La chiave di chi si muove: di serie lo stato (`LazyGridState`), così chi ascolta lo scorrimento rapido (la testata di `FluidPreviewGrid`) sa che quella griglia è in mano alla maniglia e tiene la data nitida e senza dissolvenza incrociata. Due bersagli sullo stesso contenitore danno la stessa chiave.
  - `fun requestScrollToIndex(index: Int)` — Porta [index] in cima **subito**, senza sospendere (`requestScrollToItem`): il fotogramma che segue il dito lo mostra già. Chiamato dal thread principale a ogni movimento del dito, quindi dev'essere leggero e tollerare lo stesso indice più volte.
- `object FluidFastScroll` — I conti dello scorrimento rapido, puri (`FluidFastScrollTest`): dove sta la maniglia, dove porta il dito, quando c'e'.
  - `fun maxIndex(totalItems: Int, visibleItems: Int): Int` — L'ultimo indice che puo' stare in cima: oltre, la lista e' finita e gli elementi visibili sono gli ultimi. Zero se tutta la lista sta a schermo (non c'e' niente da scorrere).
  - `fun fractionalFirstIndex(firstIndex: Int, firstOffsetPx: Int, firstSizePx: Int): Float` — L'indice del primo elemento con la parte che e' gia' scorsa: 3 elementi e un quarto sono 3,25. Il quarto e' [firstOffsetPx] su [firstSizePx], tenuto fra 0 e 1 (un elemento di altezza zero non ne ha).
  - `fun fraction(fractionalFirstIndex: Float, totalItems: Int, visibleItems: Int): Float` — Dov'e' la lista, 0 in cima e 1 in fondo. Zero se non c'e' niente da scorrere.
  - `fun indexForFraction(fraction: Float, totalItems: Int, visibleItems: Int): Int` — L'indice a cui porta una frazione: l'inversa di [fraction], arrotondata, mai oltre [maxIndex].
  - `fun requestedIndex(fraction: Float, totalItems: Int, visibleItems: Int): Int` — F7.22 · L'indice a cui porta una richiesta (il dito o TalkBack): [indexForFraction], tranne **in fondo**, dove porta all'ultimo elemento. `maxIndex` conta gli elementi che si vedono *adesso*: con elementi di altezze diverse (le righe di una griglia e la riga «Caricamento» di una cartella a pagine) l'indice `totale - visibili` lascia l'ultimo appena sotto lo schermo, e una lista che carica la pagina dopo quando quella…
  - `fun scrubbedFraction(startFraction: Float, draggedPx: Float, travelPx: Float): Float` — La frazione sotto il dito: da dov'era la maniglia quando e' stata presa, di quanto si e' mosso il dito su [travelPx] di corsa. **Relativa**, non assoluta: la maniglia non salta sotto il dito all'atto di prenderla (si prende per il bordo, e il bordo non e' il centro), e un dito che esce dalla pista e rientra non la lascia indietro.
  - `fun travel(trackPx: Float, thumbPx: Float): Float` — Quanto puo' scendere la maniglia: la pista meno lei, mai meno di un pixel.
  - `fun isScrollable(totalItems: Int, visibleItems: Int, minItems: Int): Boolean` — Se la lista e' abbastanza lunga da meritare la maniglia: scorre davvero, e ha almeno [minItems] elementi.
  - `fun labelCrossed(previous: String?, next: String?): Boolean` — Se il dito ha attraversato un'etichetta: [next] c'e' ed e' diversa da quella di prima. Cio' che suona il tick.
- `object FluidFastScrollerDefaults` — Le misure dello scorrimento rapido.
  - `const val MinItems: Int` — Sotto questo numero di elementi la lista si scorre a mano: la maniglia sarebbe arredamento.
  - `val ThumbWidth: Dp` — La maniglia: una goccia alta quanto un pollice.
  - `val ThumbHeight: Dp`
  - `val EdgeInset: Dp` — Quanto la maniglia sta lontana dal bordo.
  - `val BubbleGap: Dp` — Fra la maniglia e la bolla.
  - `const val PressedScale: Float` — Quanto la maniglia cresce sotto il dito (la goccia: scala e lente dalla ricetta).
  - `val AccessibilityStrip: Dp` — MG-04 · La striscia che lo scorrimento rapido offre a TalkBack (48 dp min touch/a11y target), sempre, anche con la maniglia nascosta.
- `@Composable fun FluidFastScroller(target: FluidFastScrollTarget, label: (index: Int) -> String?, modifier: Modifier = Modifier, backdrop: GlassBackdropState? = null, minItems: Int = FluidFastScrollerDefaults.MinItems, contentDescription: String = LocalFluidLabels.current.fastScroll)` — Lo **scorrimento rapido**: una maniglia di vetro sul bordo di una lista lunga che la porta in un colpo dove si vuole, con una bolla che dice dov'e' si e' arrivati.
- `@Composable fun FluidFastScroller(state: LazyListState, label: (index: Int) -> String?, modifier: Modifier = Modifier, backdrop: GlassBackdropState? = null, minItems: Int = FluidFastScrollerDefaults.MinItems, contentDescription: String = LocalFluidLabels.current.fastScroll)` — [FluidFastScroller] su una `LazyColumn` o `LazyRow`.
- `@Composable fun FluidFastScroller(state: LazyGridState, label: (index: Int) -> String?, modifier: Modifier = Modifier, backdrop: GlassBackdropState? = null, minItems: Int = FluidFastScrollerDefaults.MinItems, contentDescription: String = LocalFluidLabels.current.fastScroll)` — [FluidFastScroller] su una `LazyVerticalGrid`.

## `engine-ui/ui/fluid/FluidGridColumns.kt`

- `fun fluidGridColumns(available: Dp, minItem: Dp = 150.dp, spacing: Dp = 12.dp, maxColumns: Int = 5): Int` — Quante colonne stanno in [available] dp, con tessere larghe almeno [minItem].

## `engine-ui/ui/fluid/FluidListDetail.kt`

- `data class FluidListDetailSizes(val listMin: Dp = 360.dp, val listMax: Dp = 500.dp, val listFraction: Float = 0.4f, val detailMin: Dp = 480.dp)` — Le misure di una pagina elenco+dettaglio.
- `fun FluidListDetailSizes.withWindowBreakpoint(twoPaneFrom: Dp, reservedWidth: Dp): FluidListDetailSizes` — Ricava il minimo del dettaglio a partire dalla larghezza della finestra [twoPaneFrom]. [reservedWidth] è la larghezza già occupata accanto ai pannelli a quella soglia, per esempio [FluidPaneSizes.rail]. Il resto, tolto [FluidListDetailSizes.listMin], è lo spazio per il dettaglio.
- `data class FluidListDetailLayout(val twoPane: Boolean, val listWidth: Dp, val detailWidth: Dp)` — Cosa sta in scena in una pagina elenco+dettaglio: uno o due pannelli, e quanto larghi.
- `fun fluidListDetailLayout(available: Dp, sizes: FluidListDetailSizes = FluidListDetailSizes()): FluidListDetailLayout` — Quanto e' largo l'elenco in [available] dp, e se accanto c'e' posto per il dettaglio.
- `@Composable fun FluidListDetailScaffold(ambient: FluidAmbient?, modifier: Modifier = Modifier, sizes: FluidListDetailSizes = FluidListDetailSizes(), list: @Composable (twoPane: Boolean) -> Unit, detail: @Composable () -> Unit)` — Una pagina che elenca cose e ne mostra una: su un telefono l'elenco e basta, su uno schermo largo l'elenco a sinistra e la cosa scelta accanto.
- `@Composable fun FluidListDetailScaffold(ambient: FluidAmbient?, showDetail: Boolean, modifier: Modifier = Modifier, sizes: FluidListDetailSizes = FluidListDetailSizes(), list: @Composable (twoPane: Boolean) -> Unit, detail: @Composable () -> Unit)` — F8.81 (M-97, D-84 di Pampa Mail) · La pagina elenco+dettaglio **col dettaglio solo quando c'è qualcosa di aperto**: su uno schermo largo, con [showDetail] falso l'elenco prende tutta la larghezza («la posta in largo»), con [showDetail] vero si stringe alla sua misura e il dettaglio entra da destra accanto a lui.
- `@Composable fun <T> FluidDetailContent(item: T, modifier: Modifier = Modifier, key: (T) -> Any? = { it }, order: (T) -> Int? = { null }, content: @Composable (T) -> Unit)` — Il contenuto del pannello di dettaglio, che cambia quando si sceglie un'altra cosa.
- `@Composable fun FluidDetailPlaceholder(title: String, modifier: Modifier = Modifier, message: String? = null, icon: ImageVector? = null)` — Il pannello di dettaglio quando non c'e' niente di scelto.

## `engine-ui/ui/fluid/FluidOverscroll.kt`

- `@Composable fun rememberFluidEdgeOverscroll(canScroll: () -> Boolean = { true }): FluidEdgeOverscrollState` — The elastic edge, for a screen that is not a [FluidScreen].
- `@Composable fun rememberFluidEdgeOverscroll(state: LazyListState): FluidEdgeOverscrollState` — R39 · FY-65 · Il bordo elastico per una [LazyColumn][androidx.compose.foundation.lazy.LazyColumn] (o una `LazyRow`) dell'app: `canScroll` lo ricava dallo stato della lista, come fa [FluidScreen] (`canScrollForward || canScrollBackward`). Su una pagina più corta della finestra il bordo in fondo non cede (il contenuto non sale sotto il titolo) e non serve scriverlo a mano;
- `@Composable fun rememberFluidEdgeOverscroll(state: LazyGridState): FluidEdgeOverscrollState` — R39 · FY-65 · Lo stesso per una griglia pigra ([LazyGridState]): `canScroll` viene dalla griglia.
- `@Composable fun rememberFluidEdgeOverscroll(state: ScrollState): FluidEdgeOverscrollState` — R39 · FY-65 · Lo stesso per un contenitore con `Modifier.verticalScroll(state)` ([ScrollState]): `canScroll` viene dallo scorrimento (vero quando il contenuto è più alto della finestra).
- `fun Modifier.fluidOverscrollEdge(state: FluidEdgeOverscrollState): Modifier` — Put on the scrolling container: it takes what the list could not use, and learns how tall the viewport is so the give is a fraction of it rather than a fixed number of pixels.
- `fun Modifier.fluidOverscrollContent(state: FluidEdgeOverscrollState): Modifier` — Put on what should actually move — and only on that.

## `engine-ui/ui/fluid/FluidPaneScaffold.kt`

- `enum class FluidPaneRole` — Il ruolo di un pannello: chi elenca, chi mostra, chi sta di lato.
- `val LocalFluidPaneRole: ProvidableCompositionLocal<FluidPaneRole?>` — Dentro quale pannello si sta componendo, o null fuori da un [FluidPaneScaffold].
- `object FluidPaneDefaults`
  - `val MediumBreakpoint: Dp` — Da qui in su c'e' posto per il rail al fianco di una pagina.
  - `val ExpandedBreakpoint: Dp` — Da qui in su c'e' posto per due pannelli affiancati, e per la barra laterale.
- `data class FluidPaneSizes(val side: Dp = 280.dp, val list: Dp = 380.dp, val detailMin: Dp = 420.dp, val rail: Dp = FluidTabBarDefaults.RailWidth + FluidTabBarDefa…)` — Le misure dei pannelli: quelle fisse, e il minimo sotto cui il dettaglio non si comprime.
- `data class FluidPaneLayout(val panes: List<FluidPaneRole>, val showRail: Boolean, val railWidth: Dp, val sideWidth: Dp, val listWidth: Dp, val detailWidth: Dp, val splits: Boolean = false)` — Cosa sta in scena e quanto e' largo. Solo i pannelli elencati in [panes] vengono emessi: un pannello nascosto non e' un pannello largo zero, e' un pannello che non c'e', cosi' la sua `FluidScreen` non registra un fondale che nessuno vede.
  - `val showSide: Boolean get()`
  - `val showList: Boolean get()`
  - `val showDetail: Boolean get()`
- `fun fluidPaneLayout(available: Dp, sizes: FluidPaneSizes = FluidPaneSizes(), hasSide: Boolean = false, hasRail: Boolean = false, showDetail: Boolean = false): FluidPaneLayout` — Quali pannelli stanno in [available] dp, e quanto larghi.
- `@Composable fun FluidPaneScaffold(layout: FluidPaneLayout, list: @Composable () -> Unit, detail: @Composable () -> Unit, modifier: Modifier = Modifier, side: (@Composable () -> Unit)? = null, rail: (@Composable () -> Unit)? = null)` — I pannelli di una pagina larga, affiancati.

## `engine-ui/ui/fluid/FluidReadingWidth.kt`

- `fun fluidScreenPadding(available: Dp, horizontalPadding: Dp, contentMaxWidth: Dp): Dp` — Il margine laterale di una pagina, data la sua larghezza.
- `fun Modifier.fluidReadingWidth(max: Dp = FluidScreenDefaults.ContentMaxWidth): Modifier` — Tiene questo elemento alla larghezza di lettura, centrato, per chi non passa da [FluidScreen]: un overlay, un pannello, il corpo di una pagina intera.

## `engine-ui/ui/fluid/FluidScreen.kt`

- `class FluidChromeController internal constructor(private val bottomBarVelocityThresholdPx: Float, private val densityPx: Float)`
  - `val activeBackdrop: State<GlassBackdropState?>`
  - `val bottomBarOffsetPx: State<Float>`
  - `fun refreshFront(): Boolean` — Aggiorna la pagina che sta davanti, la stessa che la barra delle schede rifrange: e' quello che fa Ctrl+R su una tastiera fisica, cioe' il gesto di tirare giu' la pagina senza toccarla.
  - `fun updateBottomBarTravel(travelPx: Float)`
  - `fun onBottomBarScroll(availableY: Float)`
  - `fun revealBottomBar()`
  - `suspend fun settleBottomBar(velocityY: Float)`
- `@Composable fun rememberFluidChromeController(): FluidChromeController`
- `@Composable fun rememberFluidChromeScrollConnection(controller: FluidChromeController, enabled: Boolean): NestedScrollConnection`
- `enum class FluidBarMinimizeBehavior` — Sceglie quando far posto alla lettura ritirando la barra superiore.
- `val LocalFluidChromeController: ProvidableCompositionLocal<FluidChromeController?>`
- `class FluidScrollToTopBus` — Lets the shell ask whichever screen is on top to return to its top.
  - `fun request()`
- `val LocalFluidScrollToTop: ProvidableCompositionLocal<FluidScrollToTopBus?>`
- `val LocalFluidBottomInset: ProvidableCompositionLocal<Dp>` — Room a screen must leave at the bottom for the floating tab bar. Provided by the app shell so no screen has to know whether it is currently hosted under one.
- `val LocalFluidItemSpacing` — Quanto spazio questa schermata mette fra due item della sua lista.
- `object FluidScreenDefaults`
  - `val ControlRowHeight: Dp` — La riga dei controlli segue il diametro del vetro per tenere allineati tasti e titolo.
  - `val ScrollEdgeDeadZone: Dp` — Lo scorrimento che resta limpido prima che il bordo dello scorrimento compaia, perché un tocco appena accennato non lo faccia lampeggiare. Dalla 4.0 vale per il bordo dello scorrimento ([FluidScrollEdge]) in alto e in basso, e per la fascia di vetro dove questa resta (sotto Android 13, `FluidGlassModel.Classic`).
  - `val ScrollEdgeRampDistance: Dp` — Lo scorrimento, dopo [ScrollEdgeDeadZone], in cui il bordo dello scorrimento arriva pieno.
  - `val ShieldDeadZone: Dp` — **DEPRECATO: Dalla 4.0 la barra non ha più uno «schermo» di vetro: la soglia è quella del bordo dello scorrimento. ** — Initial travel kept optically clear, so a tiny touch does not flash the material on.
  - `val ShieldRampDistance: Dp` — **DEPRECATO: Dalla 4.0 la barra non ha più uno «schermo» di vetro: la rampa è quella del bordo dello scorrimento. ** — Travel after the dead zone over which the top material reaches full strength.
  - `val GlassFadeTail: Dp` — **DEPRECATO: Dalla 4.0, sotto il materiale Liquid, la barra lascia FluidScrollEdgeDefaults.reach sotto la riga dei tasti; ** — Soft tail below the control row, removing the hard edge of a rectangular top bar.
  - `val CompactTitleInset: Dp` — Room the docked title leaves on each side for bar buttons. Wider than a bar button because the compact title is now large enough that a near miss reads as a collision.
  - `val HorizontalPadding: Dp`
  - `val ContentMaxWidth: Dp` — Quanto puo' allargarsi il contenuto di una pagina prima che il margine cresca al posto suo.
  - `val ItemSpacing: Dp`
  - `val TitleTopSpacing: Dp`
  - `const val LargeTitleMaxLines: Int` — Le righe del titolo grande di serie (R36, richiesta di Pampa Mail): due, poi i puntini. Una pagina di lettura che non vuole troncare un titolo lungo (l'oggetto di una mail) ne chiede di più con `FluidScreen(largeTitleMaxLines = …)`.
  - `val RefreshTrigger: Dp` — How far the top edge must be pulled open before releasing it starts a refresh.
  - `val RefreshHold: Dp` — How much of that stays open while the refresh runs, holding the indicator in view.
  - `val TitleBottomSpacing: Dp`
  - `val ContentBottomSpacing: Dp`
  - `@Composable fun topBarHeight(): Dp` — Total height of the top chrome, including the status bar it sits under. Dentro [FluidAdaptiveNavigation] nella forma «tab bar in alto» comprende anche la fascia della capsula (F6B.12): la riga dei tasti sta sotto la capsula.
  - `@Composable fun topOverlayInset(): Dp` — **Dove finisce la chrome in alto, velo compreso** (F8.62, richiesta M-78 di Pampa Mail): [topBarHeight] più la coda dello sfondo della barra, cioè il velo del bordo dello scorrimento ([FluidScrollEdgeDefaults.reach] del lato alto, 1,4 × [FluidScrollEdgeDefaults.ControlHeight]) o, dove quello non c'è, la fascia di ripiego (34 dp).
  - `@Composable fun bottomContentPadding(extra: Dp = 0.dp): Dp` — Bottom padding a scrolling body needs so its last item clears the system and tab bars.
- `@Composable fun FluidScreen(title: String, modifier: Modifier = Modifier, subtitle: String? = null, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}, titleFacets: List<String> = emptyList(), listState: LazyListState = rememberLazyListState(), isRefreshing: Boolean = false, onRefresh: (() -> Unit)? = null, horizontalPadding: Dp = FluidScreenDefaults.HorizontalPadding, contentMaxWidth: Dp = FluidScreenDefaults.ContentMaxWidth, itemSpacing: Dp = FluidScreenDefaults.ItemSpacing, extraBottomPadding: Dp = 0.dp, ambient: FluidAmbient? = null, overlay: @Composable BoxScope.(GlassBackdropState) -> Unit = {}, metrics: FluidScreenMetrics? = null, toolbar: (FluidToolbarScope.() -> Unit)? = null, search: FluidSearchSpec? = null, barMinimize: FluidBarMinimizeBehavior = FluidBarMinimizeBehavior.Automatic, barMinimizeAdjustsInsets: Boolean = true, largeTitleMaxLines: Int = FluidScreenDefaults.LargeTitleMaxLines, topVeilWithIme: FluidTopVeilWithIme = FluidTopVeilWithIme.Unchanged, overlayAboveChrome: (@Composable BoxScope.(GlassBackdropState) -> Unit)? = null, content: LazyListScope.() -> Unit)` — An edge-to-edge screen in the shape Apple gives its own: content runs the full height of the display, a large title sits at the top of the scroll as ordinary content, and a compact bar of frosted glass materialises over it only once the title has scrolled underneath.
- `@Composable fun FluidScreen(title: String, modifier: Modifier, subtitle: String?, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit, titleFacets: List<String>, listState: LazyListState, isRefreshing: Boolean, onRefresh: (() -> Unit)?, horizontalPadding: Dp, contentMaxWidth: Dp, itemSpacing: Dp, extraBottomPadding: Dp, ambient: FluidAmbient?, overlay: @Composable BoxScope.(GlassBackdropState) -> Unit, metrics: FluidScreenMetrics?, toolbar: (FluidToolbarScope.() -> Unit)?, search: FluidSearchSpec?, barMinimize: FluidBarMinimizeBehavior, barMinimizeAdjustsInsets: Boolean, largeTitleMaxLines: Int, topVeilWithIme: FluidTopVeilWithIme, body: LazyListScope.() -> Unit, overlayAboveChrome: (@Composable BoxScope.(GlassBackdropState) -> Unit)? = null)`
- `@Composable fun FluidScreen(title: String, modifier: Modifier = Modifier, subtitle: String? = null, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}, titleFacets: List<String> = emptyList(), listState: LazyListState = rememberLazyListState(), isRefreshing: Boolean = false, onRefresh: (() -> Unit)? = null, horizontalPadding: Dp = FluidScreenDefaults.HorizontalPadding, contentMaxWidth: Dp = FluidScreenDefaults.ContentMaxWidth, itemSpacing: Dp = FluidScreenDefaults.ItemSpacing, extraBottomPadding: Dp = 0.dp, ambient: FluidAmbient? = null, overlay: @Composable BoxScope.(GlassBackdropState) -> Unit = {}, metrics: FluidScreenMetrics? = null, toolbar: (FluidToolbarScope.() -> Unit)? = null, search: FluidSearchSpec? = null, barMinimize: FluidBarMinimizeBehavior = FluidBarMinimizeBehavior.Automatic, barMinimizeAdjustsInsets: Boolean = true, largeTitleMaxLines: Int = FluidScreenDefaults.LargeTitleMaxLines, topVeilWithIme: FluidTopVeilWithIme, content: LazyListScope.() -> Unit)` — **DEPRECATO: Firma della R38.**
- `@Composable fun FluidScreen(title: String, modifier: Modifier = Modifier, subtitle: String? = null, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}, titleFacets: List<String> = emptyList(), listState: LazyListState = rememberLazyListState(), isRefreshing: Boolean = false, onRefresh: (() -> Unit)? = null, horizontalPadding: Dp = FluidScreenDefaults.HorizontalPadding, contentMaxWidth: Dp = FluidScreenDefaults.ContentMaxWidth, itemSpacing: Dp = FluidScreenDefaults.ItemSpacing, extraBottomPadding: Dp = 0.dp, ambient: FluidAmbient? = null, overlay: @Composable BoxScope.(GlassBackdropState) -> Unit = {}, metrics: FluidScreenMetrics? = null, toolbar: (FluidToolbarScope.() -> Unit)? = null, search: FluidSearchSpec? = null, barMinimize: FluidBarMinimizeBehavior = FluidBarMinimizeBehavior.Automatic, barMinimizeAdjustsInsets: Boolean = true, largeTitleMaxLines: Int, content: LazyListScope.() -> Unit)` — [FluidScreen] con quante righe tiene il titolo grande (R36), col velo in alto di sempre anche a tastiera aperta: la firma della R36, intera e visibile, per chi scrive `largeTitleMaxLines`. Per il velo accorciato con la tastiera, la firma con `topVeilWithIme` ([FluidTopVeilWithIme], R38 · P-77).
- `@Composable fun FluidScreen(title: String, modifier: Modifier = Modifier, subtitle: String? = null, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}, titleFacets: List<String> = emptyList(), listState: LazyListState = rememberLazyListState(), isRefreshing: Boolean = false, onRefresh: (() -> Unit)? = null, horizontalPadding: Dp = FluidScreenDefaults.HorizontalPadding, contentMaxWidth: Dp = FluidScreenDefaults.ContentMaxWidth, itemSpacing: Dp = FluidScreenDefaults.ItemSpacing, extraBottomPadding: Dp = 0.dp, ambient: FluidAmbient? = null, overlay: @Composable BoxScope.(GlassBackdropState) -> Unit = {}, metrics: FluidScreenMetrics? = null, toolbar: (FluidToolbarScope.() -> Unit)? = null, search: FluidSearchSpec? = null, barMinimize: FluidBarMinimizeBehavior = FluidBarMinimizeBehavior.Automatic, barMinimizeAdjustsInsets: Boolean = true, content: LazyListScope.() -> Unit)` — [FluidScreen] col titolo grande di sempre, su due righe al più ([FluidScreenDefaults.LargeTitleMaxLines]): la firma di prima della R36, intera e visibile, per le chiamate per nome, per posizione (anche con `content` fra le parentesi) e con la lambda in coda. Per più righe, l'altra firma con `largeTitleMaxLines`.
- `data class FluidScreenBottomEdge(val inset: Dp, val controlHeight: Dp)` — I controlli in fondo a una [FluidScreen] sotto cui il contenuto si scioglie: [inset] è dove sta il loro bordo alto, dal fondo dello schermo **sopra la barra di sistema** (come [LocalFluidBottomInset]); [controlHeight] è quanto sono alti, l'unità `H` del profilo (la tab bar 62 dp: [FluidMetrics.TabBarHeight]).
- `@Composable fun RegisterFluidScreenBottomEdge(edge: FluidScreenBottomEdge?)` — Un controllo che sta in fondo a una [FluidScreen] (nel suo `overlay`) si fa conoscere, perché il contenuto si sciolga sotto di lui come sotto la tab bar. [edge] null: c'è ma non copre niente (nascosto, posato altrove). Fuori da una [FluidScreen] col bordo in basso non fa niente.
- `@Composable fun RegisterFluidScreenBottomEdge(inset: Dp, controlHeight: Dp, aboveIme: Boolean = false)` — Nell'overlay di [FluidScreen], dichiara il bordo del campo mentre è in scena. [inset] include l'altezza del campo e lo spazio libero sotto di esso, sopra la barra di sistema. [controlHeight] è la sola altezza misurata del campo. Se il campo si alza con la tastiera, [aboveIme] aggiunge la sola parte di IME sopra la barra. Per un genitore già ridimensionato lasciarlo falso.
- `@Composable fun FluidBarAction(icon: ImageVector, contentDescription: String?, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, actions: (() -> List<FluidContextAction>)? = null, opensOn: FluidMenuOpensOn = FluidMenuOpensOn.LongPress, tint: Color = Color.Unspecified)` — An action in the top bar. It is a draw-only lens over the bar's shared backdrop, so every action gets a physical rim without paying for another blur pass.
- `object FluidBarActionDefaults` — Le misure delle azioni della barra con un contenuto proprio ([FluidBarAction] con `content`).
  - `val ContentSize: Dp` — Il lato di un avatar (o di un'immagine tonda) dentro la lente di una [FluidBarAction]: 32 dp in una lente da 46. I 7 dp di vetro per lato conservano un orlo visibile attorno alla foto.
- `@Composable fun FluidBarAction(contentDescription: String?, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, actions: (() -> List<FluidContextAction>)? = null, opensOn: FluidMenuOpensOn = FluidMenuOpensOn.LongPress, content: @Composable () -> Unit)` — Un'azione della barra con un **contenuto tuo** al posto dell'icona: l'avatar dell'utente, un mosaico di account, una foto. E' la stessa lente di vetro, la stessa pressione e lo stesso menu dell'overload con l'icona, e per il menu la stessa regola: se passi [actions], tenendo premuto (o toccando, con [FluidMenuOpensOn.Tap]) il tasto **diventa** il menu, e il menu si richiude nel tasto.
- `@Composable fun ProvideFluidChrome(controller: FluidChromeController, bottomInset: Dp, scrollToTop: FluidScrollToTopBus, content: @Composable () -> Unit)` — Provides the chrome registry, tab-bar allowance and scroll-to-top bus to every screen below.

## `engine-ui/ui/fluid/FluidScrollEdge.kt`

- `enum class FluidScrollEdgeSide` — Il lato dello schermo su cui sta un bordo dello scorrimento: in alto sotto la barra, in basso sopra la tab bar, la capsula o la barra in basso. È il `Edge` di `scrollEdgeEffectStyle(_:for:)` di SwiftUI, ridotto ai due lati che uno scorrimento verticale ha.
- `enum class FluidScrollEdgeStyle` — Come il contenuto che scorre si comporta sotto i controlli di un bordo: `ScrollEdgeEffectStyle` di SwiftUI, più `scrollEdgeEffectHidden` come valore.
- `object FluidScrollEdgeDefaults` — I valori di serie di [FluidScrollEdge].
  - `val ControlHeight: Dp` — L'altezza dei tasti della barra, `H`: l'unità del profilo (R4 misura il bordo in altezze dei tasti). 46 dp, il tasto tondo dell'engine (R6, [FluidMetrics.GlassButtonLens]). Una tab bar passa la sua altezza.
  - `fun reach(edge: FluidScrollEdgeSide, style: FluidScrollEdgeStyle = FluidScrollEdgeStyle.Automatic, controlHeight: Dp = ControlHeight): Dp` — Quanto la striscia sporge **oltre** il bordo dei controlli, verso il contenuto: dove sfocatura e velo finiscono. Zero per [FluidScrollEdgeStyle.Hidden]. Il componente è alto `height + reach`: chi lo posa gli lascia lo spazio.
- `@Composable fun fluidScrollEdgeAvailable(): Boolean` — Vero se il bordo dello scorrimento si può disegnare qui: Android 13 o più (AGSL), il materiale `Liquid` chiesto ([LocalFluidGlassModel]) e il compilatore del dispositivo che accetta il programma della striscia e quelli della lastra.
- `@Composable fun FluidScrollEdge(backdrop: GlassBackdropState, edge: FluidScrollEdgeSide, height: Dp, modifier: Modifier = Modifier, style: FluidScrollEdgeStyle = FluidScrollEdgeStyle.Automatic, exports: GlassBackdropState? = null, intensity: () -> Float = FullScrollEdgeIntensity, controlHeight: Dp = FluidScrollEdgeDefaults.ControlHeight, color: Color = Color.Unspecified, darkContent: () -> Float = NoDarkContent)` — Il bordo dello scorrimento: una **striscia** larga quanto lo schermo, sotto i controlli di una barra (o sopra quelli in basso), in cui il contenuto che scorre si scioglie nel colore del fondo con una sfocatura che cresce verso il bordo dello schermo. Prende il posto della fascia di vetro della barra (piano 3.10): nessuna lastra, nessuna sagoma, nessuna lente, nessun filo. È `scrollEdgeEffectStyle` di SwiftUI.

## `engine-ui/ui/fluid/FluidScrollPhysics.kt`

- `class FluidEdgeOverscrollState(private val reducedMotion: Boolean, private val canScroll: () -> Boolean = { true }) : NestedScrollConnection` — One elastic edge for both ends of a scrolling body, and the gesture that refreshes it.
  - `val offsetPx: Float get()` — Positive pushes content down (top edge), negative pushes it up (bottom edge).
  - `var refreshTriggerPx: Float` — Zero disables the gesture entirely, for screens that have nothing to refresh. Valori non finiti: zero.
  - `var refreshHoldPx: Float` — Quanto resta aperto durante il lavoro. Valori non finiti: zero.
  - `var onRefresh: (() -> Unit)?`
  - `val refreshPull: Float` — How close the pull is to arming a refresh, from 0 to 1. Drives the indicator's own reveal.
  - `fun updateViewport(heightPx: Float)`
  - `suspend fun endRefresh()` — Called when the work the gesture started has finished, so the opened space can close.

## `engine-ui/ui/fluid/FluidSectionIndex.kt`

- `data class FluidSectionAnchor(val key: String, val label: String, val itemIndex: Int)` — A semantic destination in a long, sectioned [androidx.compose.foundation.lazy.LazyColumn].
- `enum class FluidSectionSelectionMotion` — Whether a section selection should settle spatially or follow a finger without queueing motion.
- `@Composable fun FluidSectionIndex(sections: List<FluidSectionAnchor>, activeSectionKey: String?, onSelectSection: (FluidSectionAnchor, FluidSectionSelectionMotion) -> Unit, modifier: Modifier = Modifier, visible: Boolean = true, maxVisibleAnchors: Int = FluidSectionIndexDefaults.MaxVisibleAnchors, backdrop: GlassBackdropState? = null)` — A draggable section index for semantic jumps such as weekdays or months.
- `object FluidSectionIndexDefaults`
  - `const val MaxVisibleAnchors: Int`
  - `val TouchWidth`
  - `val MarkSize`
  - `val ActiveMarkWidth`
  - `val MarkSpacing`
  - `val RestBarWidth` — La barretta a riposo.
  - `val RestBarHeight`
  - `const val RestTrackFraction: Float` — Quanta altezza percorre la barretta a riposo, e i limiti entro cui resta leggibile.
  - `val RestTrackMinHeight`
  - `val RestTrackMaxHeight`
  - `const val ExpandedTrackFraction: Float` — Quanto si apre il nastro quando lo tieni premuto.
  - `val ExpandedTrackMinHeight`
  - `val ExpandedTrackMaxHeight`
  - `val EdgePadding`
  - `val MinTouchWidth` — Narrowest the rail's hit target may be, however thin the marks it is resting as.
  - `val HitMargin` — Quanto margine sopra e sotto la barretta e' ancora "la barretta", per un pollice.
  - `val ExpandedMargin` — How far the unfolded rail stays from the strip's vertical ends.
  - `val ExpandedMarkInset` — Inset of the first and last station inside the unfolded rail.
  - `val ExpandedTrackWidth` — Width of the unfolded rail.
  - `val LensSize` — Diameter of the lens that rides the rail.
- `fun activeFluidSectionForItemIndex(sections: List<FluidSectionAnchor>, firstVisibleItemIndex: Int): FluidSectionAnchor?`

## `engine-ui/ui/fluid/FluidSettingsPanes.kt`

- `object FluidSettingsPanesDefaults` — R38 · E-121 · Misure predefinite di [FluidSettingsPanes].
  - `val TwoPaneBreakpoint: Dp` — Soglia minima di larghezza per i due pannelli affiancati.
  - `val Sizes: FluidListDetailSizes` — Misure dei due pannelli delle impostazioni (somma dei minimi = [TwoPaneBreakpoint]).
- `object FluidSettingsPanesTags` — R38 · E-121 · Tag semantici e di test di [FluidSettingsPanes].
  - `const val Root` — Radice del guscio adattivo delle impostazioni.
  - `const val ListPane` — Pannello elenco delle sezioni.
  - `const val DetailPane` — Pannello dettaglio della sezione scelta.
- `class FluidSettingsPanesState<S : Any> internal constructor(private val selectedState: MutableState<S>, private val showingDetailState: MutableState<Boolean>)` — R38 · E-121 · Stato salvabile di [FluidSettingsPanes]: ricorda la sezione scelta ([selected]) e, su schermo stretto (< 840 dp), se il dettaglio è aperto sopra l'elenco ([showingDetail]).
  - `var selected: S` — La sezione attualmente scelta (ricordata fra telefono e tablet e dopo la rotazione).
  - `var showingDetail: Boolean` — Su schermo stretto (< 840 dp), indica se il pannello di dettaglio è aperto sopra l'elenco. Sul tablet (≥ 840 dp) entrambi i pannelli sono sempre visibili affiancati.
  - `fun select(section: S)` — Sceglie [section] e, su schermo stretto, apre il pannello dettaglio.
  - `fun backToList()` — Su schermo stretto torna all'elenco mantenendo [selected] ricordata.
- `@Composable fun <S : Any> rememberFluidSettingsPanesState(initialSection: S, saver: Saver<S, Any> = autoSaver(), initialShowingDetail: Boolean = false): FluidSettingsPanesState<S>` — R38 · E-121 · Ricorda uno stato di [FluidSettingsPanes] che sopravvive a rotazioni e ricreazione dell'attività.
- `@Composable fun <S : Any> FluidSettingsPanes(state: FluidSettingsPanesState<S>, modifier: Modifier = Modifier, ambient: FluidAmbient? = null, sizes: FluidListDetailSizes = FluidSettingsPanesDefaults.Sizes, sectionKey: (S) -> Any? = { it }, sectionOrder: (S) -> Int? = { null }, list: @Composable (twoPane: Boolean, selected: S, onSelect: (S) -> Unit) -> Unit, detail: @Composable (section: S, twoPane: Boolean, onBack: (() -> Unit)?) -> Unit)` — **Guscio adattivo a due pannelli per le impostazioni** (R38 · E-121), costruito sopra [FluidListDetailScaffold] e [FluidPageHost]:
- `@Composable fun FluidSettingsPanes(showingDetail: Boolean, onBackToList: () -> Unit, modifier: Modifier = Modifier, ambient: FluidAmbient? = null, sizes: FluidListDetailSizes = FluidSettingsPanesDefaults.Sizes, list: @Composable (twoPane: Boolean) -> Unit, detail: @Composable (twoPane: Boolean, onBack: (() -> Unit)?) -> Unit)` — R38 · E-121 · Forma essenziale senza stato tipizzato di [FluidSettingsPanes], per chiamanti che gestiscono già la sezione scelta fuori dal componente.

## `engine-ui/ui/fluid/FluidSidebar.kt`

- `object FluidSidebarDefaults`
  - `val Margin: Dp` — L'aria fra la barra e i bordi della finestra: galleggia, non e' incollata.
  - `val RowHeight: Dp`
  - `val ComfortableRowHeight: Dp` — L'altezza di una riga che deve essere un bersaglio da 48 dp (QLT-21): si passa come `minHeight` a [FluidSidebarRow]. [RowHeight] resta 44 dp, perche' cambiarla sposterebbe tutte le barre che esistono.
  - `val IndentPerLevel: Dp` — Il rientro di un livello di annidamento: 16 dp, quanto lo spazio fra la piastrella e il testo piu' un poco.
  - `const val MaxIndentLevels: Int` — Fin dove cresce il rientro: oltre il sesto livello le righe non si spostano piu'. Una barra larga 360 dp con una cartella a dieci livelli di profondita' non deve lasciare al nome tre lettere.
- `@Composable fun FluidSidebar(backdrop: GlassBackdropState, modifier: Modifier = Modifier, header: (@Composable ColumnScope.() -> Unit)? = null, footer: (@Composable ColumnScope.() -> Unit)? = null, content: LazyListScope.() -> Unit)` — La barra laterale di una pagina larga: le sezioni dell'app e le sue cose di primo livello, in una colonna di vetro.
- `@Composable fun FluidSidebarSection(title: String, modifier: Modifier = Modifier, leading: (@Composable () -> Unit)? = null, detail: String? = null, uppercase: Boolean = true)` — Il titolo di un gruppo di righe nella barra laterale: «Materie», «Altro».
- `@Composable fun FluidSidebarRow(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, tint: Color? = null, detail: String? = null, badge: String? = null, contextActions: (() -> List<FluidContextAction>)? = null)` — Una riga della barra laterale: una sezione dell'app, o una materia con la sua piastrella.
- `@Composable fun FluidSidebarRow(label: AnnotatedString, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, tint: Color? = null, detail: String? = null, badge: String? = null, level: Int = 0, leading: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null, minHeight: Dp = FluidSidebarDefaults.RowHeight, contextActions: (() -> List<FluidContextAction>)? = null)` — La riga della barra laterale con il **testo evidenziato** (R38 · P-57, PampAI): [label] porta i suoi stili (le parole trovate di una ricerca, quelle cambiate), come il titolo di `FluidListRow(title: AnnotatedString, …)`. Gli stili si aggiungono a quelli della riga (corsivo e peso della riga scelta, colore del lato del vetro): uno stile della sua stessa proprietà (un colore, un peso) vince.
- `@Composable fun FluidSidebarRow(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, tint: Color? = null, detail: String? = null, badge: String? = null, level: Int = 0, leading: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null, minHeight: Dp = FluidSidebarDefaults.RowHeight, contextActions: (() -> List<FluidContextAction>)? = null)` — La riga della barra laterale con le aggiunte della 3.1.0 (pm-f1): annidata ([level]), con un contenuto proprio prima del testo ([leading]) o in coda ([trailing]), e piu' alta ([minHeight]). Con i valori di serie e' la riga dell'altro [FluidSidebarRow], pixel per pixel.

## `engine-ui/ui/fluid/FluidTopVeilWithIme.kt`

- `class FluidTopVeilWithIme private constructor(internal val mode: Int, val roomNeeded: Dp)` — R38 · P-77 (PampAI) · Come si comporta il **velo in alto** della barra di una [FluidScreen] mentre la tastiera è aperta: il bordo dello scorrimento sotto la riga dei tasti o, dove quello non c'è, la fascia di vetro di ripiego.
  - `companion object`
    - `val Unchanged: FluidTopVeilWithIme` — Di serie: il velo resta quello di sempre, anche con la tastiera aperta.
    - `val ControlRow: FluidTopVeilWithIme` — Mentre la tastiera è aperta il velo si accorcia alla riga dei tasti, sempre.
    - `fun controlRowWhenTight(roomNeeded: Dp): FluidTopVeilWithIme` — Come [ControlRow], ma solo quando lo spazio fra la fine del velo intero ([FluidScreenDefaults.topOverlayInset] senza tastiera) e la cima della tastiera aperta è meno di [roomNeeded]: per esempio l'altezza del composer con le sue pillole. Si decide con l'altezza a cui la tastiera arriva, non a metà animazione, quindi la scelta non cambia mentre la tastiera sale.

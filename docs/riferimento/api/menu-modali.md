<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/menu-modali.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# API · Menu, pop-up, fogli, avvisi, notifiche

_Generato sull'engine 4.0.0-dev da `scripts/gen_api_catalog.py`. Non si modifica a mano._

## `engine-ui/ui/fluid/FluidBackHandler.kt`

- `@Composable fun FluidBackHandler(enabled: Boolean = true, onBack: () -> Unit)` — **Il gestore del back dell'engine** (4.0, K-07.1 della Fluid Keyboard): `BackHandler` di androidx.activity, ma senza un proprietario del back **non fa niente** invece di far cadere l'app.
- `@Composable fun FluidPredictiveBackHandler(enabled: Boolean = true, onBack: suspend (progress: Flow<BackEventCompat>) -> Unit)` — [FluidBackHandler] per il back predittivo: `PredictiveBackHandler` di androidx.activity, che senza un proprietario del back non fa niente (e lo dice nel log di debug) invece di far cadere l'app.

## `engine-ui/ui/fluid/FluidConfirmationDialog.kt`

- `@Composable fun FluidConfirmationDialog(visible: Boolean, onDismissRequest: () -> Unit, source: FluidTransitionSource? = null, title: String? = null, actions: List<FluidAlertAction>, cancelLabel: String = LocalFluidLabels.current.cancel)` — Chiede una conferma sopra l'elemento da cui parte. Con una [source] disponibile la pagina resta attiva e si annulla toccando fuori. Al centro, la conferma interrompe il compito e offre il tasto Annulla. Ogni scelta abilitata chiude la conferma e poi esegue l'azione.
- `@Composable fun <T : Any> FluidConfirmationDialog(item: T?, onDismissRequest: () -> Unit, source: FluidTransitionSource? = null, title: ((T) -> String?)? = null, cancelLabel: String = LocalFluidLabels.current.cancel, actions: (T) -> List<FluidAlertAction>)` — La conferma si apre su un [item] presente e conserva il dato durante il viaggio di ritorno.

## `engine-ui/ui/fluid/FluidContextMenu.kt`

- `class FluidContextMenuController internal constructor(private val host: FluidGlassModalHostState?, internal val entry: FluidGlassModalEntry, internal val layer: GraphicsLayer)` — A context menu that something else decides when to open.
  - `val isOpen: Boolean get()`
  - `fun open(): Boolean` — Raises the menu. Returns false when there is nothing to show, so the caller can fall through.
  - `fun dismiss()`
- `@Composable fun rememberFluidContextMenu(actions: () -> List<FluidContextAction>, tint: Color? = null, previewShape: Shape? = null, preview: (@Composable () -> Unit)? = null): FluidContextMenuController` — The state behind a context menu, so a component that owns its own gestures can raise one.
- `@Composable fun Modifier.fluidContextMenuAnchor(controller: FluidContextMenuController, press: FluidContextAnchorPress = FluidContextAnchorPress.Delayed): Modifier` — Marks the element a [FluidContextMenuController] belongs to.
- `@Composable fun Modifier.fluidContextMenuAnchor(controller: FluidContextMenuController): Modifier` — **DEPRECATO: Firma mantenuta per la compatibilita' binaria.** — La firma di prima della R39 (P-81), senza `press`: mantenuta per la compatibilita' binaria.
- `class FluidContextAnchorPress private constructor(private val name: String, internal val delayed: Boolean, internal val swells: Boolean)` — Come l'elemento di un menu contestuale risponde al dito **prima** che il menu si apra (R39 · P-81, PampAI): il punto luce sotto il dito (il bagliore) e il gonfiore del 2% che dice «sto per sollevarmi».
  - `companion object`
    - `val Delayed: FluidContextAnchorPress` — Di serie: bagliore e gonfiore partono solo dopo 80 ms di dito fermo. Un tocco rapido o uno scorrimento non li accendono mai: niente lampo e niente elemento che pulsa a ogni tocco o mentre si scorre una lista.
    - `val Immediate: FluidContextAnchorPress` — Bagliore e gonfiore partono al primo contatto, come prima della R39: per un elemento il cui tocco **apre** il menu (un tasto «Altro»), dove la risposta immediata e' il segno che il tocco e' arrivato.
    - `val GlowOnly: FluidContextAnchorPress` — Solo il bagliore, dopo gli stessi 80 ms di [Delayed], e mai il gonfiore: per un elemento che non deve cambiare misura sotto il dito (un fumetto di chat con una coda, una cella di una griglia fitta).
- `@Composable fun Modifier.fluidContextMenu(actions: () -> List<FluidContextAction>, enabled: Boolean = true, previewShape: Shape? = null, preview: (@Composable () -> Unit)? = null): Modifier` — Long-press this element to raise a menu of actions anchored to it.

## `engine-ui/ui/fluid/FluidDateTimeSheet.kt`

- `data class FluidQuickTimeOption(val label: String, val instant: Instant, val detail: String? = null)` — A caller-resolved proposal. The engine never invents domain-specific relative times.
- `data class FluidDateTimeSelection(val instant: Instant, val zone: ZoneId)` — The absolute result and the zone in which it was chosen; scheduling remains the caller's job.
- `@Composable fun FluidDateTimeSheet(visible: Boolean, onDismissRequest: () -> Unit, onConfirm: (FluidDateTimeSelection) -> Unit, quickOptions: List<FluidQuickTimeOption> = emptyList(), initialInstant: Instant? = null, minimumInstant: Instant? = null, maximumInstant: Instant? = null, zone: ZoneId = ZoneId.systemDefault(), clock: Clock = Clock.systemUTC(), locale: Locale = fluidFormatLocale(), use24Hour: Boolean = DateFormat.is24HourFormat(LocalContext.current), title: String = LocalFluidLabels.current.dateTime.title, message: String? = null)` — Generic quick proposals and calendar, presented by the existing glass Sheet portal. Keep this composable mounted while [visible] becomes false, so the host can reverse its opening. The caller closes it in [onDismissRequest] or [onConfirm]; cancellation never confirms.

## `engine-ui/ui/fluid/FluidDrawer.kt`

- `object FluidDrawerDefaults` — Le misure del pannello laterale ([FluidDrawer]).
  - `val Width: Dp` — La larghezza del pannello: 320 dp, la colonna di una barra laterale (`FluidSidebar`) col suo contenuto. Un tetto, non una promessa: vedi [MaxWidthFraction].
  - `const val MaxWidthFraction: Float` — Il pannello non supera l'85% della finestra: su un telefono da 360 dp ne restano almeno ~50 di pagina oscurata a destra, il posto dove toccare per chiuderlo e la prova che la pagina e' ancora li'.
  - `val Margin: Dp` — L'aria fra il pannello e i bordi della finestra: quella della barra laterale, cosi' le due sono la stessa colonna.
  - `val WideWindowWidth: Dp` — La larghezza di finestra da cui il pannello non serve piu': da qui in su le stesse righe stanno in una `FluidSidebar` fissa accanto alla pagina. E' un riferimento per chi decide il layout (l'app): il pannello non lo legge.
- `class FluidDrawerState(initiallyOpen: Boolean = false)` — Lo stato di un [FluidDrawer]: aperto o chiuso, e quanto e' in scena in questo momento.
  - `var isOpen: Boolean by mutableStateOf(initiallyOpen)` — Aperto o chiuso: l'obiettivo, non la posizione. Diventa falso nell'istante in cui si chiede la chiusura.
  - `val progress: Float get()` — Quanto il pannello e' in scena adesso: 0 chiuso, 1 aperto, in mezzo mentre entra, esce o e' sotto il dito. Cambia a ogni fotogramma di un movimento: va letto nel disegno o nel posizionamento, non in composizione (o la composizione ripartirebbe sessanta volte al secondo).
  - `val isOnScreen: Boolean get()` — Vero finche' qualcosa del pannello e' in scena, uscita compresa.
  - `fun open()` — Apre il pannello. Lo apre l'app, da un tasto (☰): non c'e' un gesto dal bordo (vedi [FluidDrawer]).
  - `fun close()` — Chiude il pannello: torna da dov'e' venuto. Lo chiamano anche il back, il tocco fuori e il dito.
  - `fun snapTo(open: Boolean)` — Aperto o chiuso subito, senza movimento.
  - `companion object`
    - `val Saver: Saver<FluidDrawerState, Boolean>` — Salva solo «aperto o chiuso».
- `@Composable fun rememberFluidDrawerState(initiallyOpen: Boolean = false): FluidDrawerState` — Uno stato del pannello che sopravvive alla rotazione (solo aperto o chiuso).
- `fun Modifier.fluidDrawerObscured(state: FluidDrawerState): Modifier` — Nasconde all'accessibilita' quello che sta sotto il pannello mentre e' aperto.
- `@Composable fun FluidDrawer(state: FluidDrawerState, backdrop: GlassBackdropState?, modifier: Modifier = Modifier, width: Dp = FluidDrawerDefaults.Width, paneTitle: String? = null, listState: LazyListState = rememberLazyListState(), returnFocusTo: FocusRequester? = null, header: (@Composable ColumnScope.() -> Unit)? = null, footer: (@Composable ColumnScope.() -> Unit)? = null, startInset: Dp = 0.dp, content: LazyListScope.() -> Unit)` — Il pannello laterale modale: una lastra di vetro che entra dal bordo d'inizio (da sinistra; da destra in RTL) sopra la pagina, per le cartelle, le sezioni, gli account di un'app su una finestra stretta.

## `engine-ui/ui/fluid/FluidGlassMenuButton.kt`

- `@Composable fun FluidGlassMenuButton(actions: () -> List<FluidContextAction>, onClick: () -> Unit, modifier: Modifier = Modifier, text: String? = null, icon: ImageVector? = null, contentDescription: String? = null, enabled: Boolean = true, backdrop: GlassBackdropState = currentGlassBackdrop(), shape: Shape = FluidCapsuleShape)` — **DEPRECATO: Il menù compare sopra il tasto: due superfici. FluidMorphMenuButton (con ** — A button that unfolds into its own menu, and folds back once something is chosen.

## `engine-ui/ui/fluid/FluidGlassModalHost.kt`

- `class FluidGlassModalHostState internal constructor()` — A modal that lives *inside* the app's composition.
  - `suspend fun awaitNextMenuOpeningPose()` — Attende la fine della prossima apertura, compreso l'assestamento del vetro. Per le misure: chiamare sul filo principale prima del gesto. Un solo osservatore alla volta, che il chiamante può annullare se il menu non si apre.
  - `val isPresenting: Boolean get()` — Whether anything is currently open. An app can use it to obscure the page behind.
  - `val isOnScreen: Boolean get()` — Whether anything still has pixels on screen, the exit animation included.
  - `fun dismissTop()` — Asks whatever is innermost to close. This is what back and a tap on the scrim call.
- `@Composable fun rememberFluidGlassModalHostState(): FluidGlassModalHostState`
- `val LocalFluidGlassModalHostState: ProvidableCompositionLocal<FluidGlassModalHostState?>` — Lets any feature declare a modal without owning, or duplicating, the single root host.
- `@Composable fun Modifier.fluidGlassModalObscured(): Modifier` — Hides everything under it from accessibility while a modal is open.
- `@Composable fun Modifier.fluidGlassModalObscured(descendants: Boolean): Modifier` — R39 · A11-E6 · Come [fluidGlassModalObscured], ma con [descendants] vero toglie a TalkBack **anche i figli** del contenitore finché un modale blocca la pagina (un foglio, una pagina intera, un popover modale, un avviso, un menu), e li ridà quando si chiude. Un popover parallelo non blocca la pagina e non nasconde niente.
- `@Composable fun FluidGlassModalHost(state: FluidGlassModalHostState, backdrop: GlassBackdropState?, modifier: Modifier = Modifier)` — The host. One per app, at the root, next to [FluidNotificationHost].

## `engine-ui/ui/fluid/FluidGlassModalPortal.kt`

- `enum class FluidCompactAdaptation` — Presentazione di un popover richiesto su una finestra compatta.
- `enum class FluidPresentationMode` — Un compito modale oscura e blocca la pagina. Un compito parallelo lascia la pagina attiva.
- `enum class FluidOutsideTouch` — F8.101 · Che cosa fa un gesto che comincia **fuori** dal pannello di un compito parallelo ([FluidPresentationMode.Parallel]: un popover con una sorgente, la card della pillola, la conferma sopra il comando).
- `enum class FluidGlassModalPresentation` — How a modal arranges itself once it has finished arriving.
- `class FluidContextAction(val label: String, val icon: ImageVector? = null, val destructive: Boolean = false, val enabled: Boolean = true, val startsSection: Boolean = false, val selected: Boolean = false, val subtitle: String? = null, val children: List<FluidContextAction> = emptyList(), val keepsMenuOpen: Boolean = false, val leading: FluidContextLeading? = null, val disabledReason: String? = null, val onClick: () -> Unit)` — One action in a context menu.
  - `operator fun component1(): String`
  - `operator fun component2(): ImageVector?`
  - `operator fun component3(): Boolean`
  - `operator fun component4(): Boolean`
  - `operator fun component5(): Boolean`
  - `operator fun component6(): Boolean`
  - `operator fun component7(): String?`
  - `operator fun component8(): List<FluidContextAction>`
  - `operator fun component9(): Boolean`
  - `operator fun component10(): FluidContextLeading?`
  - `operator fun component11(): () -> Unit` — [onClick], come nella data class della R38: una destrutturazione a undici resta l'azione.
  - `operator fun component12(): String?` — [disabledReason] (R39 · E-144), dopo [onClick] solo qui, per non spostare `component11`.
  - `fun copy(label: String = this.label, icon: ImageVector? = this.icon, destructive: Boolean = this.destructive, enabled: Boolean = this.enabled, startsSection: Boolean = this.startsSection, selected: Boolean = this.selected, subtitle: String? = this.subtitle, children: List<FluidContextAction> = this.children, keepsMenuOpen: Boolean = this.keepsMenuOpen, leading: FluidContextLeading? = this.leading, disabledReason: String? = this.disabledReason, onClick: () -> Unit = this.onClick): FluidContextAction` — Una copia con i campi cambiati, come la `copy` di una data class.
  - `fun copy(label: String = this.label, icon: ImageVector? = this.icon, destructive: Boolean = this.destructive, enabled: Boolean = this.enabled, startsSection: Boolean = this.startsSection, selected: Boolean = this.selected, subtitle: String? = this.subtitle, children: List<FluidContextAction> = this.children, keepsMenuOpen: Boolean = this.keepsMenuOpen, leading: FluidContextLeading? = this.leading, onClick: () -> Unit = this.onClick): FluidContextAction` — **DEPRECATO: Firma mantenuta per la compatibilita' binaria.** — La `copy` della R38, senza [disabledReason] (che resta quello di questa voce): per i binari di prima.
- `sealed interface FluidContextLeading` — Il segno a inizio riga di una voce di menu ([FluidContextAction.leading], 4.0, F8.40): sta nella colonna da 22 dp delle icone delle voci, a 16 dp dal bordo e a 12 dall'etichetta. In una voce spenta si attenua con lei.
  - `data class Icon(val icon: ImageVector, val tint: Color = Color.Unspecified) : FluidContextLeading` — Un'icona. Di serie ha l'inchiostro della voce (il rosso di una voce distruttiva); [tint] la colora, per un'icona che porta un colore suo (la cartella di un colore scelto).
  - `data class Dot(val color: Color) : FluidContextLeading` — Un pallino pieno da 12 dp del colore dato: il colore e' un dato (l'account, l'etichetta, il calendario), non un tono dell'engine. Non dice niente a TalkBack: il nome lo dice gia' l'etichetta, e il colore da solo non basta mai.
  - `data class Avatar(val name: String, val key: String = name, val color: Color = Color.Unspecified) : FluidContextLeading` — Un avatar piccolo (4.0, F8.71, richiesta M-81 di Pampa Mail): il [FluidAvatar] dell'engine alla misura della colonna (22 dp), con le iniziali di [name] sul colore che viene da [key] ([fluidIdentityColor]), lo stesso dell'avatar della persona in ogni altro posto; [color] e' un colore deciso dall'app. Un [name] vuoto o di soli simboli mostra il glifo di una persona.
- `@Composable fun FluidGlassModalPortal(visible: Boolean, onDismissRequest: () -> Unit, origin: () -> Rect? = { null }, presentation: FluidGlassModalPresentation = FluidGlassModalPresentation.Popover, paneTitle: String? = null, paneTint: Color? = null, footer: (@Composable ColumnScope.() -> Unit)? = null, pageColor: Color? = null, popoverRadius: Dp? = null, content: @Composable ColumnScope.() -> Unit)` — Declares a modal here and draws it at the root.
- `@Composable fun FluidGlassModalPortal(visible: Boolean, onDismissRequest: () -> Unit, origin: () -> Rect? = { null }, presentation: FluidGlassModalPresentation = FluidGlassModalPresentation.Popover, paneTitle: String? = null, paneTint: Color? = null, footer: (@Composable ColumnScope.() -> Unit)? = null, pageColor: Color? = null, content: @Composable ColumnScope.() -> Unit)` — **DEPRECATO: Firma mantenuta per la compatibilita' binaria.** — La firma di prima della P-71, senza `popoverRadius`: mantenuta per la compatibilità binaria. Il portale è quello di sempre.
- `@Composable fun FluidGlassModalPortal(visible: Boolean, onDismissRequest: () -> Unit, origin: () -> Rect? = { null }, presentation: FluidGlassModalPresentation = FluidGlassModalPresentation.Popover, paneTitle: String? = null, paneTint: Color? = null, footer: (@Composable ColumnScope.() -> Unit)? = null, pageColor: Color? = null, source: FluidTransitionSource? = null, compactAdaptation: FluidCompactAdaptation = FluidCompactAdaptation.Sheet, mode: FluidPresentationMode? = null, outsideTouch: FluidOutsideTouch = FluidOutsideTouch.Dismiss, popoverRadius: Dp? = null, content: @Composable ColumnScope.() -> Unit)` — Presenta un contenuto dalla [source]. Il popover prende in prestito la sorgente per tutta la corsa, ritorno compreso. In larghezza compatta si presenta come foglio di contenuto. Il popover è parallelo di serie; il foglio adattato è modale. [mode] permette di dichiarare come il compito si integra con la pagina. Un [origin] geometrico può fare da ripiego.
- `@Composable fun FluidGlassModalPortal(visible: Boolean, onDismissRequest: () -> Unit, origin: () -> Rect? = { null }, presentation: FluidGlassModalPresentation = FluidGlassModalPresentation.Popover, paneTitle: String? = null, paneTint: Color? = null, footer: (@Composable ColumnScope.() -> Unit)? = null, pageColor: Color? = null, source: FluidTransitionSource? = null, compactAdaptation: FluidCompactAdaptation = FluidCompactAdaptation.Sheet, mode: FluidPresentationMode? = null, outsideTouch: FluidOutsideTouch = FluidOutsideTouch.Dismiss, content: @Composable ColumnScope.() -> Unit)` — **DEPRECATO: Firma mantenuta per la compatibilita' binaria.** — La firma di prima della P-71, senza `popoverRadius`: mantenuta per la compatibilità binaria.
- `@Composable fun <T : Any> FluidGlassModalPortal(item: T?, onDismissRequest: () -> Unit, origin: () -> Rect? = { null }, presentation: FluidGlassModalPresentation = FluidGlassModalPresentation.Popover, paneTitle: String? = null, paneTint: Color? = null, footer: (@Composable ColumnScope.(T) -> Unit)? = null, pageColor: Color? = null, source: FluidTransitionSource? = null, compactAdaptation: FluidCompactAdaptation = FluidCompactAdaptation.Sheet, mode: FluidPresentationMode? = null, outsideTouch: FluidOutsideTouch = FluidOutsideTouch.Dismiss, popoverRadius: Dp? = null, content: @Composable ColumnScope.(T) -> Unit)` — Il popover da [source] aperto da un dato, conservato per il viaggio di ritorno.
- `@Composable fun <T : Any> FluidGlassModalPortal(item: T?, onDismissRequest: () -> Unit, origin: () -> Rect? = { null }, presentation: FluidGlassModalPresentation = FluidGlassModalPresentation.Popover, paneTitle: String? = null, paneTint: Color? = null, footer: (@Composable ColumnScope.(T) -> Unit)? = null, pageColor: Color? = null, source: FluidTransitionSource? = null, compactAdaptation: FluidCompactAdaptation = FluidCompactAdaptation.Sheet, mode: FluidPresentationMode? = null, outsideTouch: FluidOutsideTouch = FluidOutsideTouch.Dismiss, content: @Composable ColumnScope.(T) -> Unit)` — **DEPRECATO: Firma mantenuta per la compatibilita' binaria.** — La firma di prima della P-71, senza `popoverRadius`: mantenuta per la compatibilità binaria.
- `@Composable fun <T : Any> FluidGlassModalPortal(item: T?, onDismissRequest: () -> Unit, origin: () -> Rect? = { null }, presentation: FluidGlassModalPresentation = FluidGlassModalPresentation.Popover, paneTitle: String? = null, paneTint: Color? = null, footer: (@Composable ColumnScope.(T) -> Unit)? = null, pageColor: Color? = null, popoverRadius: Dp? = null, content: @Composable ColumnScope.(T) -> Unit)` — Declares a modal that presents **an item**, and stays whole while it leaves.
- `@Composable fun <T : Any> FluidGlassModalPortal(item: T?, onDismissRequest: () -> Unit, origin: () -> Rect? = { null }, presentation: FluidGlassModalPresentation = FluidGlassModalPresentation.Popover, paneTitle: String? = null, paneTint: Color? = null, footer: (@Composable ColumnScope.(T) -> Unit)? = null, pageColor: Color? = null, content: @Composable ColumnScope.(T) -> Unit)` — **DEPRECATO: Firma mantenuta per la compatibilita' binaria.** — La firma di prima della P-71, senza `popoverRadius`: mantenuta per la compatibilità binaria.
- `@Composable fun Modifier.fluidExpandOrigin(open: () -> Boolean = { false }, onMeasured: (Rect) -> Unit): Modifier` — Reports this element's bounds in root coordinates, for a modal to expand out of.

## `engine-ui/ui/fluid/FluidGlassSheet.kt`

- `sealed class FluidSheetDetent` — Un'altezza di riposo di un [FluidGlassSheet] (in SwiftUI `PresentationDetent`).
  - `data object Medium : FluidSheetDetent()` — Circa metà dello schermo: il 52% della finestra, come il foglio di Apple misurato (WWDC25 323, f12203).
  - `data object Large : FluidSheetDetent()` — Tutta l'altezza: il foglio diventa opaco e si attacca ai bordi. È il detent di serie, come in SwiftUI.
  - `data class Fraction(val fraction: Float) : FluidSheetDetent()` — Una frazione dell'altezza di [Large], fra 0 e 1.
  - `data class Height(val height: Dp) : FluidSheetDetent()` — Un'altezza fissa del foglio, dal suo bordo alto al fondo dello schermo.
  - `companion object`
    - `val Saver: Saver<FluidSheetDetent, String>` — R6-C3 · Un detent in uno stato salvabile (`rememberSaveable(stateSaver = FluidSheetDetent.Saver)`), come testo: il **tipo** e il suo valore, non la sua posizione fra i detent. La posizione cambia quando la finestra cambia forma (ruotando, `Medium` passa sotto un `Height(200.dp)`); il detent resta lui. È come il foglio stesso salva il suo detent di riposo, e come la mappa di `engine-map` salva quello del suo foglio.
- `enum class FluidSheetTransition` — Come un [FluidGlassSheet] entra e se ne va.
- `@Composable fun FluidGlassSheet(visible: Boolean, onDismissRequest: () -> Unit, detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large), selectedDetent: FluidSheetDetent? = null, onSelectedDetentChange: (FluidSheetDetent) -> Unit = {}, dragIndicator: Boolean = true, transition: FluidSheetTransition = FluidSheetTransition.Slide, paneTitle: String? = null, paneTint: Color? = null, content: @Composable ColumnScope.() -> Unit)` — Un foglio di vetro con detent, maniglia e chiusura col dito (in SwiftUI `sheet` + `presentationDetents` + `presentationDragIndicator`).
- `@Composable fun FluidGlassSheet(visible: Boolean, onDismissRequest: () -> Unit, detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large), selectedDetent: FluidSheetDetent? = null, onSelectedDetentChange: (FluidSheetDetent) -> Unit = {}, dragIndicator: Boolean = true, transition: FluidSheetTransition = FluidSheetTransition.Slide, paneTitle: String? = null, paneTint: Color? = null, @Suppress("UNUSED_PARAMETER") source: FluidTransitionSource?, content: @Composable ColumnScope.() -> Unit)` — **DEPRECATO: Un foglio sale e scende sempre dal basso: la sorgente è ignorata. Togli `source`; per un pannello che nasce dal tasto ** — Il [FluidGlassSheet] con la sorgente di F5B.3: **superato**, la sorgente è ignorata e il foglio sale dal basso.
- `@Composable fun FluidGlassSheet(visible: Boolean, onDismissRequest: () -> Unit, detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large), selectedDetent: FluidSheetDetent? = null, onSelectedDetentChange: (FluidSheetDetent) -> Unit = {}, dragIndicator: Boolean = true, transition: FluidSheetTransition = FluidSheetTransition.Slide, paneTitle: String? = null, paneTint: Color? = null, undimmedUpTo: FluidSheetDetent?, content: @Composable ColumnScope.() -> Unit)` — Lascia la pagina attiva fino a [undimmedUpTo], incluso. Sopra quella quota il foglio diventa modale e la pagina si scurisce man mano che il foglio sale verso il detent sopra, dove il velo è intero (come UIKit con `largestUndimmedDetentIdentifier`). Usalo per un lavoro che può accompagnare la pagina.
- `@Composable fun FluidGlassSheet(visible: Boolean, onDismissRequest: () -> Unit, detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large), selectedDetent: FluidSheetDetent? = null, onSelectedDetentChange: (FluidSheetDetent) -> Unit = {}, dragIndicator: Boolean = true, transition: FluidSheetTransition = FluidSheetTransition.Slide, paneTitle: String? = null, paneTint: Color? = null, @Suppress("UNUSED_PARAMETER") source: FluidTransitionSource?, undimmedUpTo: FluidSheetDetent?, content: @Composable ColumnScope.() -> Unit)` — **DEPRECATO: Un foglio sale e scende sempre dal basso: la sorgente è ignorata. Togli `source`.** — [FluidGlassSheet] con `undimmedUpTo` e la sorgente di F5B.3: **superato**, la sorgente è ignorata (vedi sopra).
- `@Composable fun <T : Any> FluidGlassSheet(item: T?, onDismissRequest: () -> Unit, detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large), selectedDetent: FluidSheetDetent? = null, onSelectedDetentChange: (FluidSheetDetent) -> Unit = {}, dragIndicator: Boolean = true, transition: FluidSheetTransition = FluidSheetTransition.Slide, paneTitle: String? = null, paneTint: Color? = null, content: @Composable ColumnScope.(T) -> Unit)` — [FluidGlassSheet] che presenta **un dato** e resta intero mentre esce: la forma a `item` del portale ([FluidGlassModalPortal]), con le stesse ragioni. Aperto quando [item] non è nullo.
- `@Composable fun <T : Any> FluidGlassSheet(item: T?, onDismissRequest: () -> Unit, detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large), selectedDetent: FluidSheetDetent? = null, onSelectedDetentChange: (FluidSheetDetent) -> Unit = {}, dragIndicator: Boolean = true, transition: FluidSheetTransition = FluidSheetTransition.Slide, paneTitle: String? = null, paneTint: Color? = null, @Suppress("UNUSED_PARAMETER") source: FluidTransitionSource?, content: @Composable ColumnScope.(T) -> Unit)` — **DEPRECATO: Un foglio sale e scende sempre dal basso: la sorgente è ignorata. Togli `source`.** — [FluidGlassSheet] di un dato con la sorgente di F5B.3: **superato**, la sorgente è ignorata (vedi sopra).
- `@Composable fun <T : Any> FluidGlassSheet(item: T?, onDismissRequest: () -> Unit, detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large), selectedDetent: FluidSheetDetent? = null, onSelectedDetentChange: (FluidSheetDetent) -> Unit = {}, dragIndicator: Boolean = true, transition: FluidSheetTransition = FluidSheetTransition.Slide, paneTitle: String? = null, paneTint: Color? = null, undimmedUpTo: FluidSheetDetent?, content: @Composable ColumnScope.(T) -> Unit)` — Foglio aperto da un dato, con la pagina attiva fino a [undimmedUpTo].
- `@Composable fun <T : Any> FluidGlassSheet(item: T?, onDismissRequest: () -> Unit, detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large), selectedDetent: FluidSheetDetent? = null, onSelectedDetentChange: (FluidSheetDetent) -> Unit = {}, dragIndicator: Boolean = true, transition: FluidSheetTransition = FluidSheetTransition.Slide, paneTitle: String? = null, paneTint: Color? = null, @Suppress("UNUSED_PARAMETER") source: FluidTransitionSource?, undimmedUpTo: FluidSheetDetent?, content: @Composable ColumnScope.(T) -> Unit)` — **DEPRECATO: Un foglio sale e scende sempre dal basso: la sorgente è ignorata. Togli `source`.** — [FluidGlassSheet] di un dato con `undimmedUpTo` e la sorgente di F5B.3: **superato**, la sorgente è ignorata.

## `engine-ui/ui/fluid/FluidMenu.kt`

- `enum class FluidMenuOpensOn` — Quale gesto apre il menu di un tasto (3.0, fase 7).
- `enum class FluidMenuOrder` — In che ordine stanno le voci quando il menu si apre verso l'alto (`menuOrder` di SwiftUI, 4.0).
- `enum class FluidMenuElementSize` — Quanto spazio prende una voce (`preferredElementSize` di UIKit, 4.0).
- `class FluidMenuActions(val order: FluidMenuOrder = FluidMenuOrder.Automatic, val elementSize: FluidMenuElementSize = FluidMenuElementSize.Large, private val content: () -> List<FluidContextAction>) : AbstractList<FluidContextAction>()` — Un menu come valore: le voci piu' come si dispongono ([order], [elementSize]). E' una `List<FluidContextAction>`, quindi va dove va una lista di voci — `contextActions = { … }`, `FluidBarAction(actions = { … })`, `action(menu = { … })`, `Modifier.fluidContextMenu(actions = { … })` — e chi non lo conosce lo legge come una lista.
  - `fun current(): List<FluidContextAction>` — Le voci di adesso: una lettura sola, da usare quando le si scorre tutte.

## `engine-ui/ui/fluid/FluidMenuJourney.kt`

- `val LocalFluidMenuPointOfLight` — Punto di luce in viaggio sui menu Liquid, acceso di serie.

## `engine-ui/ui/fluid/FluidNotification.kt`

- `enum class FluidNotificationTone`
- `enum class FluidNotificationPlacement` — F8.106 (D-90 di Alessio, M-109 di Pampa Mail) · Dove compare una [FluidNotification].
- `data class FluidNotificationAction(val label: String, val onClick: () -> Unit, val countdown: FluidNotificationCountdown? = null)` — Un'azione della notifica: in [FluidNotification.actions] compare all'apertura; in [FluidNotification.inlineActions] e' subito visibile.
- `data class FluidNotification(val id: String, val title: String, val message: String, val tone: FluidNotificationTone = FluidNotificationTone.Info, val durationMillis: Long = 6_000L, val actions: List<FluidNotificationAction> = emptyList(), val inlineActions: List<FluidNotificationAction> = emptyList(), val replaceGroup: String? = null, val source: FluidTransitionSource? = null, val placement: FluidNotificationPlacement = FluidNotificationPlacement.Automatic)` — Una notifica in-app.
  - `companion object`
    - `fun undo(title: String, seconds: Int, onUndo: () -> Unit, source: FluidTransitionSource? = null, group: String? = null, id: String = java.util.UUID.randomUUID().toString(), message: String = title, undoLabel: String = FluidLabels.of(FluidLanguage.current).undo): FluidNotification` — Avviso con un solo Annulla in linea. [seconds] misura l'anello dalla creazione del preset; l'app decide la scadenza reale e può togliere l'azione con [FluidNotificationHostState.updateCurrent]. Il tempo di lettura include quello che serve per mostrare l'esito dopo la scadenza. Per «Annulla invio» in un tasto usare invece [FluidUndoCountdown]. Questo preset è per un avviso con testo che l'app sceglie di mostrare.
    - `fun result(success: Boolean, title: String, message: String = title, source: FluidTransitionSource? = null, id: String = java.util.UUID.randomUUID().toString()): FluidNotification` — Esito positivo o negativo, con il tono corrispondente.
    - `fun reminder(action: FluidNotificationAction, title: String, message: String = title, source: FluidTransitionSource? = null, id: String = java.util.UUID.randomUUID().toString()): FluidNotification` — Promemoria con l'azione disponibile a card chiusa.
- `sealed interface FluidNotificationResult` — Esito UI, distinto dalla consegna: non autorizza ne' programma transazioni dell'app.
  - `data class ActionPerformed(val label: String) : FluidNotificationResult` — Il callback dell'azione e' stato accettato una volta sola.
  - `data object Dismissed : FluidNotificationResult` — Chiusura esplicita o rimozione di un host dopo la presentazione.
  - `data object TimedOut : FluidNotificationResult` — Budget di lettura terminato, indipendente dalle scadenze delle operazioni.
  - `data object Replaced : FluidNotificationResult` — Una richiesta piu' recente dello stesso gruppo ha preso il posto di questa.
  - `data object Rejected : FluidNotificationResult` — ID o messaggio vuoto.
- `enum class FluidNotificationDelivery` — A durable producer acknowledges only after the card has been genuinely presented.
- `class FluidNotificationHostState internal constructor()` — A small FIFO for transient, app-wide messages.
  - `val isOnScreen: Boolean` — R39 · MG-23 (MyCloud Gallery) · Un avviso è **a schermo** adesso: una scheda disegnata da un host attivo (quella che [show] conta come presentata), dal primo fotogramma fino a quando comincia a uscire (chiusa, scaduta, sostituita). Non lo è una scheda in coda, né una in scena che nessuno ha ancora visto (la finestra senza fuoco), né una che sta uscendo.
  - `suspend fun show(notification: FluidNotification): FluidNotificationDelivery` — Suspends until this ID is actually laid out by an active host. Concurrent calls for the same ID await the same delivery instead of duplicating the banner. A host lifecycle interruption transparently re-enqueues an unpresented request.
  - `suspend fun showForResult(notification: FluidNotification): FluidNotificationResult` — Attende l'esito condiviso dagli osservatori dello stesso ID. Cancellare l'attesa non ritira la card.
  - `fun updateCurrent(notification: FluidNotification): Boolean` — Aggiorna solo la card visibile con lo stesso ID/gruppo, senza riavviare il budget di lettura. Un nuovo durationMillis non modifica il timeout gia' avviato. L'app rimuove qui le azioni scadute e rivalida la propria transazione anche nel callback. Va chiamato sul thread UI, come gli altri mutatori dello stato di presentazione.
  - `fun dismissCurrent()`
  - `fun cancel(id: String): Boolean` — R39 · FY-75 (Fluidify) · Ritira la scheda [id]: un avviso diventato falso prima che tocchi a lui («Sessione scaduta», e la sessione è già rientrata) non deve lampeggiare.
- `@Composable fun rememberFluidNotificationHostState(): FluidNotificationHostState`
- `val LocalFluidNotificationHostState: ProvidableCompositionLocal<FluidNotificationHostState?>` — Lets any feature publish into the single root host without owning or duplicating its UI.
- `@Composable fun FluidNotificationHost(state: FluidNotificationHostState, modifier: Modifier = Modifier, backdrop: GlassBackdropState? = null)` — A top-of-app notice inspired by iOS banners, hosted outside navigation content.

## `engine-ui/ui/fluid/FluidNotificationPlacement.kt`

- `@Composable fun Modifier.fluidNotificationAvoidance(): Modifier` — F8.106 · Un pezzo che sta in basso e che l'avviso in basso non deve coprire: la card si posa sopra di lui. La tab bar, la barra in basso, la barra sopra la tastiera, il campo di ricerca in basso e la capsula flottante lo fanno da sé; serve a un pezzo dell'app, come un tasto flottante. Va sul pezzo visibile (il vetro), non su un contenitore largo quanto lo schermo: conta il suo bordo alto.
- `@Composable fun Modifier.fluidNotificationFocusedField(): Modifier` — F8.120 · Un campo di testo che l'avviso in basso non copre **mentre ha il fuoco**, dovunque stia: la card si posa sopra o sotto di lui, si fa compatta, o aspetta (vedi [FluidNotificationPlacement]). I campi dell'engine (`FluidTextField`, il campo di ricerca, il campo del composer) lo fanno da sé; serve al `BasicTextField` di un'app.

## `engine-ui/ui/fluid/FluidNotificationSource.kt`

- `data class FluidNotificationCountdown(val durationMillis: Long, val startedAtElapsedRealtimeMillis: Long = SystemClock.elapsedRealtime())` — Finestra mostrata dall'anello, sullo stesso orologio monotono di [SystemClock.elapsedRealtime]. L'anello non cambia né il timeout di lettura, né la disponibilità dell'azione. L'app può togliere l'azione con [FluidNotificationHostState.updateCurrent] e deve verificare la scadenza nel callback.

## `engine-ui/ui/fluid/FluidPromptAlert.kt`

- `sealed interface FluidPromptValidation` — Cosa pensa un avviso con un campo di quello che e' stato scritto.
  - `data object Valid : FluidPromptValidation` — Si puo' confermare.
  - `data object Incomplete : FluidPromptValidation` — Non ancora: il tasto resta spento e il campo tace. Il caso del campo vuoto.
  - `data class Invalid(val message: String) : FluidPromptValidation` — Scritto, ma sbagliato: il tasto resta spento e il campo mostra [message] sotto di se', in errore.
- `fun fluidPromptNotBlank(text: String): FluidPromptValidation` — La validazione di serie di [FluidPromptAlert]: basta che ci sia qualcosa che non siano spazi.
- `@Composable fun FluidPromptAlert(title: String, onDismissRequest: () -> Unit, onConfirm: (String) -> Unit, modifier: Modifier = Modifier, message: String? = null, initialValue: String = "", placeholder: String? = null, confirmLabel: String = LocalFluidLabels.current.save, cancelLabel: String = LocalFluidLabels.current.cancel, validate: (String) -> FluidPromptValidation = ::fluidPromptNotBlank, keyboardOptions: KeyboardOptions = KeyboardOptions(capitalization = KeyboardCapita…, trim: Boolean = true, selectAll: Boolean = true, singleLine: Boolean = true, initialSelection: TextRange? = null, initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.FirstControl)` — Un avviso che chiede una riga di testo: rinominare qualcosa, scrivere un valore di taratura.
- `@Composable fun FluidPromptAlert(title: String, onDismissRequest: () -> Unit, onConfirm: (String) -> Unit, modifier: Modifier = Modifier, message: String? = null, initialValue: String = "", placeholder: String? = null, confirmLabel: String = LocalFluidLabels.current.save, cancelLabel: String = LocalFluidLabels.current.cancel, validate: (String) -> FluidPromptValidation = ::fluidPromptNotBlank, keyboardOptions: KeyboardOptions = KeyboardOptions(capitalization = KeyboardCapita…, trim: Boolean = true, selectAll: Boolean = true, singleLine: Boolean = true, initialSelection: TextRange? = null)` — **DEPRECATO: Firma mantenuta per la compatibilità binaria.**

## `engine-ui/ui/fluid/FluidSearchPickerSheet.kt`

- `object FluidSearchPickerTags` — R38 · E-116 · Tag semantici e di test di [FluidSearchPickerSheet].
  - `const val Root` — Radice del contenuto del foglio di scelta.
  - `const val Search` — Campo di ricerca in cima al foglio.
  - `const val List` — Lista pigra dei gruppi e delle voci.
  - `const val Empty` — Stato vuoto annunciato da TalkBack quando la ricerca non trova nulla.
  - `fun section(id: String)` — Intestazione di una sezione ([FluidSearchPickerSection.id]).
  - `fun category(id: String)` — Chip filtro di una categoria ([FluidSearchCategory.id]).
  - `fun item(id: String)` — Riga di una voce ([FluidSearchResultItem.id]).
- `data class FluidSearchPickerSection(val id: String, val title: String, val items: List<FluidSearchResultItem>, val featured: Boolean = false, val icon: ImageVector? = null)` — R38 · E-116 · Una sezione di [FluidSearchPickerSheet] (per esempio «Consigliati» o una famiglia di formati).
- `data class FluidSearchPickerBadge(val text: String, val color: Color = Color.Unspecified, val contentDescription: String? = null)` — R38 · E-116 · Un distintivo breve mostrato a destra di una voce in [FluidSearchPickerSheet] (es. «Offline», «Leggero»).
- `@Composable fun FluidSearchPickerSheet(visible: Boolean, onDismissRequest: () -> Unit, sections: List<FluidSearchPickerSection>, query: String, onQueryChange: (String) -> Unit, onPick: (FluidSearchResultItem) -> Unit, modifier: Modifier = Modifier, badges: Map<String, FluidSearchPickerBadge> = emptyMap(), title: String? = null, placeholder: String? = null, categories: List<FluidSearchCategory> = emptyList(), selectedCategoryId: String? = null, onCategorySelect: ((String?) -> Unit)? = null, emptyMessage: String? = null, detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large), selectedDetent: FluidSheetDetent? = null, onSelectedDetentChange: (FluidSheetDetent) -> Unit = {}, autoFocus: Boolean = false, labels: FluidSearchLabels = LocalFluidLabels.current.search, paneTitle: String? = title)` — **Foglio di scelta con ricerca, gruppi e badge** (R38 · E-116): compone [FluidGlassSheet], [FluidSearchField] e i tipi di [FluidExpandableSearch] ([FluidSearchCategory], [FluidSearchResultItem]) per elenchi lunghi divisi per famiglia (per esempio 380 formati del convertitore con «Consigliati» in cima, lingue o cartelle recenti).

## `engine-ui/ui/fluid/FluidSheet.kt`

- `@Composable fun FluidSheet(onDismissRequest: () -> Unit, modifier: Modifier = Modifier, sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpa…, title: String? = null, showGrabber: Boolean = true, content: @Composable ColumnScope.() -> Unit)` — **DEPRECATO: Un pop-up in vetro deve stare dentro la composizione dell'app: usa ** — A modal sheet.
- `@Composable fun FluidGrabber(modifier: Modifier = Modifier)` — The grabber.
- `data class FluidAlertAction(val label: String, val onClick: () -> Unit, val emphasis: Emphasis = Emphasis.Normal, val enabled: Boolean = true)` — One button in a [FluidAlert].
  - `enum class Emphasis`
- `class FluidAlertInitialFocus private constructor()` — Dove entra il fuoco all'apertura di un avviso con contenuto, anche dopo una ricreazione.
  - `companion object`
    - `val Card` — L'avviso attende un tocco o il Tab. Di serie in [FluidAlert].
    - `val FirstControl` — Il primo controllo che accetta il fuoco, per esempio il campo di [FluidPromptAlert].
- `@Composable fun FluidAlert(onDismissRequest: () -> Unit, title: String, modifier: Modifier = Modifier, message: String? = null, actions: List<FluidAlertAction>, inHost: Boolean = true, content: (@Composable ColumnScope.() -> Unit)? = null, initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card, dismissOnClickOutside: Boolean = true)` — Dialogo di avviso moderno (4.0, F8.136).
- `@Composable fun FluidAlert(onDismissRequest: () -> Unit, title: String, modifier: Modifier = Modifier, message: String? = null, actions: List<FluidAlertAction>, inHost: Boolean = true, source: FluidTransitionSource?, content: (@Composable ColumnScope.() -> Unit)? = null, initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card, dismissOnClickOutside: Boolean = true)` — Un avviso che prende il posto di [source] mentre chiede una decisione e vi rientra al congedo.
- `@Composable fun FluidAlert(onDismissRequest: () -> Unit, title: String, icon: ImageVector?, modifier: Modifier = Modifier, message: String? = null, actions: List<FluidAlertAction>, inHost: Boolean = true, source: FluidTransitionSource? = null, content: (@Composable ColumnScope.() -> Unit)? = null, initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card, dismissOnClickOutside: Boolean = true)` — Un avviso moderno con icona opzionale in testa (4.0, F8.136).
- `@Composable fun <T : Any> FluidAlert(item: T?, onDismissRequest: () -> Unit, title: (T) -> String, modifier: Modifier = Modifier, message: ((T) -> String?)? = null, actions: (T) -> List<FluidAlertAction>, inHost: Boolean = true, source: FluidTransitionSource? = null, content: (@Composable ColumnScope.(T) -> Unit)? = null, initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card, dismissOnClickOutside: Boolean = true)` — L'avviso compare quando [item] è presente. Il dato mostrato resta disponibile durante l'uscita.
- `@Composable fun FluidAlert(onDismissRequest: () -> Unit, title: String, modifier: Modifier = Modifier, message: String? = null, actions: List<FluidAlertAction>, inHost: Boolean = true, source: FluidTransitionSource? = null, initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card, dismissOnClickOutside: Boolean = true, body: (@Composable ColumnScope.() -> Unit))`
- `@Composable fun FluidAlert(onDismissRequest: () -> Unit, title: String, icon: ImageVector?, modifier: Modifier = Modifier, message: String? = null, actions: List<FluidAlertAction>, inHost: Boolean = true, source: FluidTransitionSource? = null, initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card, dismissOnClickOutside: Boolean = true, body: (@Composable ColumnScope.() -> Unit))`
- `@Composable fun <T : Any> FluidAlert(item: T?, onDismissRequest: () -> Unit, title: (T) -> String, modifier: Modifier = Modifier, message: ((T) -> String?)? = null, actions: (T) -> List<FluidAlertAction>, inHost: Boolean = true, source: FluidTransitionSource? = null, initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card, dismissOnClickOutside: Boolean = true, body: (@Composable ColumnScope.(T) -> Unit))`
- `@Composable fun FluidAlert(onDismissRequest: () -> Unit, title: String, modifier: Modifier = Modifier, message: String? = null, actions: List<FluidAlertAction>, inHost: Boolean = true, content: (@Composable ColumnScope.() -> Unit)? = null, initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card)` — **DEPRECATO: Firma mantenuta per la compatibilità binaria.**
- `@Composable fun FluidAlert(onDismissRequest: () -> Unit, title: String, modifier: Modifier = Modifier, message: String? = null, actions: List<FluidAlertAction>, inHost: Boolean = true, source: FluidTransitionSource?, content: (@Composable ColumnScope.() -> Unit)? = null, initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card)` — **DEPRECATO: Firma mantenuta per la compatibilità binaria.**
- `@Composable fun FluidAlert(onDismissRequest: () -> Unit, title: String, icon: ImageVector?, modifier: Modifier = Modifier, message: String? = null, actions: List<FluidAlertAction>, inHost: Boolean = true, source: FluidTransitionSource? = null, content: (@Composable ColumnScope.() -> Unit)? = null, initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card)` — **DEPRECATO: Firma mantenuta per la compatibilità binaria.**
- `@Composable fun <T : Any> FluidAlert(item: T?, onDismissRequest: () -> Unit, title: (T) -> String, modifier: Modifier = Modifier, message: ((T) -> String?)? = null, actions: (T) -> List<FluidAlertAction>, inHost: Boolean = true, source: FluidTransitionSource? = null, content: (@Composable ColumnScope.(T) -> Unit)? = null, initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card)` — **DEPRECATO: Firma mantenuta per la compatibilità binaria.**
- `@Composable fun FluidAlert(onDismissRequest: () -> Unit, title: String, modifier: Modifier = Modifier, message: String? = null, actions: List<FluidAlertAction>, inHost: Boolean = true, source: FluidTransitionSource? = null, initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card, body: (@Composable ColumnScope.() -> Unit))` — **DEPRECATO: Firma mantenuta per la compatibilità binaria.**
- `@Composable fun FluidAlert(onDismissRequest: () -> Unit, title: String, icon: ImageVector?, modifier: Modifier = Modifier, message: String? = null, actions: List<FluidAlertAction>, inHost: Boolean = true, source: FluidTransitionSource? = null, initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card, body: (@Composable ColumnScope.() -> Unit))` — **DEPRECATO: Firma mantenuta per la compatibilità binaria.**
- `@Composable fun <T : Any> FluidAlert(item: T?, onDismissRequest: () -> Unit, title: (T) -> String, modifier: Modifier = Modifier, message: ((T) -> String?)? = null, actions: (T) -> List<FluidAlertAction>, inHost: Boolean = true, source: FluidTransitionSource? = null, initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card, body: (@Composable ColumnScope.(T) -> Unit))` — **DEPRECATO: Firma mantenuta per la compatibilità binaria.**
- `@Composable fun FluidAlert(onDismissRequest: () -> Unit, title: String, modifier: Modifier = Modifier, message: String? = null, actions: List<FluidAlertAction>, inHost: Boolean = true, content: (@Composable ColumnScope.() -> Unit)? = null)` — **DEPRECATO: Firma mantenuta per la compatibilità binaria.**
- `@Composable fun FluidAlert(onDismissRequest: () -> Unit, title: String, modifier: Modifier = Modifier, message: String? = null, actions: List<FluidAlertAction>, inHost: Boolean = true, source: FluidTransitionSource?, content: (@Composable ColumnScope.() -> Unit)? = null)` — **DEPRECATO: Firma mantenuta per la compatibilità binaria.**
- `@Composable fun FluidAlert(onDismissRequest: () -> Unit, title: String, icon: ImageVector?, modifier: Modifier = Modifier, message: String? = null, actions: List<FluidAlertAction>, inHost: Boolean = true, source: FluidTransitionSource? = null, content: (@Composable ColumnScope.() -> Unit)? = null)` — **DEPRECATO: Firma mantenuta per la compatibilità binaria.**
- `@Composable fun <T : Any> FluidAlert(item: T?, onDismissRequest: () -> Unit, title: (T) -> String, modifier: Modifier = Modifier, message: ((T) -> String?)? = null, actions: (T) -> List<FluidAlertAction>, inHost: Boolean = true, source: FluidTransitionSource? = null, content: (@Composable ColumnScope.(T) -> Unit)? = null)` — **DEPRECATO: Firma mantenuta per la compatibilità binaria.**

## `engine-ui/ui/fluid/FluidSheetPages.kt`

- `object FluidSheetPagesTags` — I tag dei test e delle riprese.
  - `const val Pages`
  - `const val Back`
  - `fun page(key: Any): String`
- `@Composable fun <T : Any> FluidSheetPages(pages: List<T>, onBack: () -> Unit, modifier: Modifier = Modifier, key: (T) -> Any = { it }, content: @Composable (T) -> Unit)` — Le pagine dentro un foglio (4.0, F8.10): la navigazione di un foglio di iOS (un `NavigationStack` dentro `.sheet`), come le «Opzioni ›» del foglio di condivisione di Foto. Il foglio resta dov'e': cambia solo cosa c'e' dentro.
- `@Composable fun FluidSheetPageBar(title: String, onBack: (() -> Unit)?, modifier: Modifier = Modifier, backLabel: String = LocalFluidLabels.current.back, trailing: @Composable RowScope.() -> Unit = {})` — La barra in cima a una pagina di [FluidSheetPages]: il tasto indietro di vetro a sinistra (lo stesso chevron delle pagine dell'engine), il titolo al centro e, a destra, [trailing] (di solito la conferma, un tasto di vetro in evidenza con la spunta, come in iOS 26). Il titolo e' un'intestazione e il nome del riquadro: TalkBack lo legge quando la pagina arriva.

## `engine-ui/ui/fluid/FluidSheetScaffold.kt`

- `object FluidSheetScaffoldDefaults` — Le misure del contenuto di un foglio di vetro.
  - `val MaxWidth: Dp` — La larghezza oltre la quale il contenuto si ferma e sta in mezzo.
  - `val ContentPadding: PaddingValues` — L'aria intorno al contenuto. In alto 16 dp: sotto il grabber di un foglio ce n'e' gia' un po', ma un pop-up non ha niente sopra e il suo angolo e' da 22 dp, e il testo non deve toccarlo.
  - `val IconTileSize: Dp` — Il lato della piastrella dell'icona: piu' grande di quella di una riga (32), perche' qui e' l'unico segno.
  - `val HeaderGap: Dp` — Fra la piastrella e il titolo.
  - `val BodyGap: Dp` — Fra le cose del corpo (la frase, un gruppo di righe, una nota).
  - `val HeaderToBody: Dp` — Fra la testata e il corpo.
  - `val BodyToActions: Dp` — Fra il corpo e i tasti.
  - `val ActionGap: Dp` — Fra un tasto e il successivo.
- `@Composable fun FluidSheetScaffold(title: String, modifier: Modifier = Modifier, message: String? = null, icon: (@Composable () -> Unit)? = null, tone: FluidTone = FluidTone.Primary, maxWidth: Dp = FluidSheetScaffoldDefaults.MaxWidth, contentPadding: PaddingValues = FluidSheetScaffoldDefaults.ContentPadding, scrollable: Boolean = true, insetBottom: Boolean = true, actions: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit = {})` — Il contenuto di un foglio o di un pop-up di vetro: una testata (con la piastrella dell'icona, se c'e'), un corpo che scorre e dei tasti che **non** scorrono.
- `@Composable fun FluidConfirmSheet(visible: Boolean, onDismissRequest: () -> Unit, title: String, onConfirm: () -> Unit, modifier: Modifier = Modifier, message: String? = null, icon: (@Composable () -> Unit)? = null, tone: FluidTone? = null, confirmLabel: String = LocalFluidLabels.current.confirm, cancelLabel: String = LocalFluidLabels.current.cancel, destructive: Boolean = false, confirmEnabled: Boolean = true, presentation: FluidGlassModalPresentation = FluidGlassModalPresentation.Sheet, origin: () -> Rect? = { null }, content: @Composable ColumnScope.() -> Unit = {})` — Un foglio di conferma: un titolo, una frase, e due tasti — **conferma** e **annulla** —, in un pop-up di vetro che sale dal basso.

## `engine-ui/ui/fluid/FluidStories.kt`

- `class FluidStory(val key: Any, val description: String, val durationMillis: Long = FluidStoriesDefaults.DurationMillis, val ground: Color? = null, val accent: Color? = null, val ink: Color? = null, val background: (@Composable FluidStoryScope.() -> Unit)? = null, val footer: (@Composable FluidStoryScope.() -> Unit)? = null, val content: @Composable FluidStoryScope.() -> Unit)` — F8.99 · Una storia di [FluidStories].
- `interface FluidStoryScope` — F8.99 · Quello che una storia sa di sé mentre si disegna: dove sta, i suoi colori, se è quella che si legge.
  - `val index: Int` — La posizione della storia, da 0.
  - `val ground: Color` — Il fondo della storia (dato, o quello del tema).
  - `val accent: Color` — L'accento della storia (dato, o il primario del tema).
  - `val ink: Color` — Il colore del testo sulla storia (dato, o quello che si legge sul fondo). È anche `LocalContentColor`.
  - `val isCurrent: Boolean` — Vero per la storia che si legge; falso per quella che entra o esce mentre scorrono.
  - `val reducedMotion: Boolean` — Il movimento ridotto: un'animazione dell'app nella storia (un numero che conta) qui va al valore finale.
- `class FluidStoriesState internal constructor(val initialIndex: Int, index: Int, paused: Boolean)` — F8.99 · Lo stato di [FluidStories]: la storia che si legge ([index]), quanto ne è passato ([progress]), la pausa del tasto ([paused]) e il dito tenuto fermo ([held]). L'app lo legge per quello che fa accanto alle storie (la musica di una storia, che si ferma con la pausa e continua sotto il dito), e lo muove con [next], [previous], [goTo], [pause], [resume]. La storia e la pausa si salvano a una rotazione;
  - `var index: Int by mutableIntStateOf(index.coerceAtLeast(0))` — La storia che si legge, da 0.
  - `var paused: Boolean by mutableStateOf(paused)` — In pausa col tasto (o da [pause]): una scelta, che vale anche per la musica di una storia.
  - `var held: Boolean by mutableStateOf(false)` — Un dito tenuto fermo sulla storia: uno sguardo, la storia aspetta.
  - `var barsHidden: Boolean by mutableStateOf(false)` — Le barre in alto nascoste, perché il dito tiene ferma la storia da più di una pressione lunga.
  - `val progress: Float get()` — Quanto è passato della storia che si legge, da 0 a 1. Cambia a ogni fotogramma: leggerlo nel disegno.
  - `fun next()` — La storia dopo; dopo l'ultima le storie si chiudono.
  - `fun previous()` — La storia prima; sulla prima, la stessa da capo.
  - `fun goTo(target: Int)` — La storia [target] (da 0), da capo.
  - `fun pause()` — Ferma la storia (come il tasto pausa).
  - `fun resume()` — Riprende la storia.
  - `companion object`
    - `val Saver: Saver<FluidStoriesState, Any>` — Salva la storia e la pausa (una rotazione, il tema, la lingua). R36 · MG-06: anche se `onFinished` è già scattato in fondo, così dopo una rotazione non scatta una seconda volta (un salvataggio di prima, senza, vale «no»).
- `@Composable fun rememberFluidStoriesState(initialIndex: Int = 0): FluidStoriesState` — F8.99 · Lo stato di [FluidStories], salvato a una rotazione; a ogni apertura si riparte da [initialIndex].
- `data class FluidStoriesLabels(val next: String = "Successiva", val previous: String = "Precedente", val pause: String = "Pausa", val resume: String = "Riprendi", val close: String = "Chiudi", val paused: String = "In pausa", val position: (index: Int, count: Int) -> String = { n, total -> "Storia $n di $total" })` — F8.99 · Le parole che il visore dice da sé: le azioni di TalkBack e i nomi dei tasti. Di serie (F8.53) quelle della lingua del telefono, italiano se è italiano e inglese negli altri casi; `FluidStoriesLabels()` è l'italiano, [english] l'inglese. Un'app in più lingue le dà dalle sue risorse.
  - `companion object`
    - `fun of(language: FluidLanguage): FluidStoriesLabels` — Le parole di una lingua: `FluidStoriesLabels()` in italiano, [english] in inglese.
    - `fun english(): FluidStoriesLabels` — Le stesse parole in inglese.
- `object FluidStoriesDefaults` — F8.99 · I numeri di [FluidStories].
  - `const val DurationMillis: Long` — Quanto resta una storia di serie: 7 s, come le storie del Wrapped di Fluidify.
  - `const val BackTapFraction: Float` — La parte dello schermo, dal lato d'inizio, dove un tocco torna indietro: un terzo. Il resto va avanti.
  - `val DismissDistance: Dp` — Il trascinamento giù che chiude: 110 dp, o una spinta da 900 dp/s, come il foglio. Meno, e la storia torna su con la molla del foglio, dalla velocità del dito.
  - `val DismissVelocity: Dp` — La spinta verso il basso che chiude anche prima di [DismissDistance].
  - `val RubberBand: Dp` — Trascinata in su, la storia cede al più di tanto (un elastico), e torna: in su non si chiude niente.
  - `val ContentMaxWidth: Dp` — La larghezza massima di barre e contenuto su uno schermo largo: il fondo resta a tutto schermo.
  - `val BarHeight: Dp` — Le barre di avanzamento: alte 3 dp, 3 dp fra l'una e l'altra, 12 dp dai lati e 8 dall'alto.
  - `val BarGap: Dp`
  - `val BarEdge: Dp`
  - `val BarTop: Dp`
  - `val ButtonSize: Dp` — I tasti tondi: 48 dp da toccare (la misura minima di Android), il tondo da 38, il simbolo da 20.
  - `val ButtonFace: Dp`
  - `val ButtonGlyph: Dp`
  - `val ChromeHeight: Dp` — Quanto è alto in tutto quello che sta sopra il contenuto: barre e riga dei tasti.
  - `const val ButtonFaceAlpha: Float` — La tinta del tondo dei tasti e il fondo delle barre, sopra l'inchiostro della storia.
  - `const val BarTrackAlpha: Float`
- `object FluidStoriesTags` — F8.99 · I tag dei test di [FluidStories].
  - `const val Root`
  - `const val Story`
  - `const val Progress`
  - `const val Chrome`
  - `const val Pause`
  - `const val Close`
  - `const val Previous`
  - `const val Next`
  - `fun page(index: Int): String` — La pagina della storia [index] (quella che scorre).
- `@Composable fun FluidStories(visible: Boolean, stories: List<FluidStory>, onDismissRequest: () -> Unit, modifier: Modifier = Modifier, state: FluidStoriesState = rememberFluidStoriesState(), title: String? = null, paneTitle: String? = title, hapticOnChange: Boolean = false, onFinished: (() -> Unit)?, labels: FluidStoriesLabels = FluidStoriesLabels.of(fluidLanguage()), actions: (@Composable RowScope.(story: FluidStoryScope) -> Unit)? = null)` — F8.99 (FY-10) · Il visore di storie: [stories] una dopo l'altra, a tutto schermo **sopra tutto** (la tab bar e il mini player compresi), senza barra in alto. Sta nell'host dei modali (`FluidGlassModalHost`): senza host non si apre, come ogni portale. Va tenuto in composizione e aperto e chiuso con [visible] (con un `if` attorno l'uscita sarebbe un taglio).
- `@Composable fun FluidStories(visible: Boolean, stories: List<FluidStory>, onDismissRequest: () -> Unit, modifier: Modifier = Modifier, state: FluidStoriesState = rememberFluidStoriesState(), title: String? = null, paneTitle: String? = title, hapticOnChange: Boolean = false, labels: FluidStoriesLabels = FluidStoriesLabels.of(fluidLanguage()), actions: (@Composable RowScope.(story: FluidStoryScope) -> Unit)? = null)` — [FluidStories] che dopo l'ultima storia si chiude ([onDismissRequest]): la firma della R35, intera e visibile (anche nel bytecode), per le chiamate per nome, per posizione (anche con [actions] fra le parentesi) e con la lambda in coda, che resta [actions]. Per restare aperti in fondo, l'altra firma con `onFinished`.

## `engine-ui/ui/fluid/FluidTransitionSource.kt`

- `class FluidTransitionSource internal constructor(private val key: FluidTransitionSourceKey)` — L'identità da passare a una presentazione perché possa ritrovare la vista che l'ha aperta. Si può conservare mentre cambia la composizione, per esempio per cercare l'origine al ritorno.
  - `fun resolve(includeCoveredPage: Boolean = false): FluidTransitionSourceGeometry?` — Legge sul thread UI la geometria disponibile adesso. È `null` se la sorgente non è posata, è uscita, è completamente fuori vista o la sua pagina ha ceduto il davanti. Per lo zoom di ritorno, [includeCoveredPage] permette di leggere anche una sorgente ancora posata nella pagina sotto.
- `data class FluidTransitionSourceGeometry(val bounds: Rect, val shape: Shape)` — La fotografia che basta a iniziare un viaggio. [bounds] è in pixel nella radice Compose della sorgente. [shape] va risolta alla taglia di [bounds], con la densità e il verso della sorgente.
- `fun Modifier.fluidTransitionSource(id: Any, namespace: FluidGlassNamespace, shape: Shape = RectangleShape): Modifier` — Dà a una vista un'origine per menu, presentazioni e zoom senza aggiungere disegno o cambiare la misura. Applica il modificatore al riquadro che deve partire e dai la sua [shape] se ha un contorno proprio. L'identità è la coppia [namespace] e [id]. Se è ripetuta, vale la prima sorgente posata ancora disponibile.
- `@Composable fun rememberFluidToolbarTransitionSource(id: Any): FluidTransitionSource` — L'origine di un elemento dichiarato nella barra, cercato per [id] nella pagina corrente (nella radice Compose fuori da un host). Chiamalo nel contesto della pagina che dichiara la barra.

## `engine-ui/ui/fluid/FluidUndoCountdown.kt`

- `class FluidUndoCountdownState internal constructor(val timing: FluidNotificationCountdown, private val clock: () -> Long, finished: Boolean = false)` — Una finestra di annullamento dell'app. Condividere lo stato fra più posti rende atomico il consumo sul thread UI. La fine del contatore cambia la faccia del controllo e non esegue operazioni dell'app.
  - `val isActive: Boolean get()` — Si legge e si modifica sul thread UI, come l'azione del tasto.
  - `fun undo(onUndo: () -> Unit): Boolean` — Accetta un solo tocco entro la finestra, anche se il disegno è rimasto un fotogramma indietro.
- `@Composable fun rememberFluidUndoCountdownState(timing: FluidNotificationCountdown): FluidUndoCountdownState` — Ricorda il consumo. L'app conserva [timing], sul clock monotono, insieme all'operazione da annullare.
- `data class FluidUndoCountdown(val state: FluidUndoCountdownState, val onUndo: () -> Unit, val label: String = FluidLabels.of(FluidLanguage.current).undo, val accessibilityLabel: String = label, val remainingLabel: (Long) -> String = { seconds -> fluidUndoSeconds(seconds, FluidLan…)` — La faccia temporanea di un tasto. Testo, lingua, azione e navigazione appartengono al chiamante. F8.53 · Di serie [label] e [remainingLabel] seguono la lingua del telefono ([FluidLanguage.current]): «Annulla» e «5 secondi» in italiano, «Undo» e «5 seconds» in inglese.

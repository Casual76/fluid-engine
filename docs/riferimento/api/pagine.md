<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/pagine.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# API · Pagine e navigazione

_Generato sull'engine 4.0.0-dev da `scripts/gen_api_catalog.py`. Non si modifica a mano._

## `engine-ui/ui/navigation/FluidAddressNavigation.kt`

- `fun Activity.takeInitialFluidAddress(allowedPackages: Set<String> = emptySet()): FluidAddressRequest?` — Consuma l'intent di lancio di un'Activity dedicata agli indirizzi, prima di installare il grafo. Navigation riceve un intent vuoto, anche per un URL rifiutato. Su Android 15+ il mittente può condividere l'identità con ActivityOptions. In assenza di identità l'ingresso è pubblico.
- `fun Activity.newFluidAddress(intent: Intent, allowedPackages: Set<String> = emptySet()): FluidAddressRequest?` — Da chiamare dentro onNewIntent. Conta esclusivamente il chiamante di questa consegna.
- `fun ContentProvider.fluidAddressFromCall(url: String, allowedPackages: Set<String>): FluidAddressRequest` — Alternativa per le app Pampa anche prima di Android 15. Dentro ContentProvider.call, sul thread Binder, Android verifica il nome contro l'UID. Consegnare l'esito all'host per un canale interno.
- `class FluidAddressNavigation<P : Any>(private val table: FluidAddressTable<P>, private val routeOf: (P) -> Any, private val missingRoute: Any, private val signInRoute: Any)` — Collega la tabella dell'app alle sue rotte in FluidNavHost. Le rotte di servizio [missingRoute] e [signInRoute] mostrano rispettivamente lo stato gentile e l'accesso forniti dall'app. Le rotte possono essere stringhe già pronte o oggetti serializzabili di Navigation.
  - `fun open(nav: NavHostController, request: FluidAddressRequest): Boolean` — Accetta il link e sostituisce la pila dopo il ritorno di eventuali modali alla radice. Un rifiuto conserva la pila.
  - `fun resumeAfterSignIn(nav: NavHostController): Boolean` — Rivaluta l'indirizzo dopo l'accesso. Indietro o un nuovo indirizzo annullano l'attesa originale.

## `engine-ui/ui/navigation/FluidNavHost.kt`

- `@Composable fun rememberFluidNavController(vararg navigators: Navigator<out NavDestination>): NavHostController` — Un `NavHostController` con il navigator delle pagine Fluid gia' dentro.
- `@Composable fun FluidNavHost(navController: NavHostController, startDestination: String, modifier: Modifier = Modifier, route: String? = null, peer: FluidPeerMove<NavBackStackEntry>? = null, state: FluidPageHostState = rememberFluidPageHostState(), pageColor: Color = MaterialTheme.colorScheme.background, builder: NavGraphBuilder.() -> Unit)` — `NavHost` con le pagine Fluid: il NavController resta quello (deep link, stato salvato, ViewModel per voce, `savedStateHandle`, `navigation { }` annidati, `dialog { }`), il movimento e' quello di [dev.antigravity.fluidengine.ui.page.FluidPageHost].
- `@Composable fun <P : Any> FluidNavHost(navController: NavHostController, startDestination: String, addresses: FluidAddressNavigation<P>, initialAddress: FluidAddressRequest?, modifier: Modifier = Modifier, state: FluidPageHostState = rememberFluidPageHostState(), builder: NavGraphBuilder.() -> Unit)` — Apre [initialAddress] prima che il motore delle pagine osservi la prima pila. Al ripristino prevale la pila salvata da Navigation, anche se l'utente era già tornato al genitore. I nuovi intent si consegnano ad [FluidAddressNavigation.open] con lo stesso controller. Un [initialAddress] nullo alla prima composizione e pronto dopo si apre quando arriva: conta il primo non nullo.
- `@Composable fun <P : Any> FluidNavHost(navController: NavHostController, graph: NavGraph, addresses: FluidAddressNavigation<P>, initialAddress: FluidAddressRequest?, modifier: Modifier = Modifier, peer: FluidPeerMove<NavBackStackEntry>? = null, state: FluidPageHostState = rememberFluidPageHostState(), pageColor: Color = MaterialTheme.colorScheme.background)` — Lo stesso ingresso per un grafo già costruito, anche con destinazione iniziale serializzabile.
- `@Composable fun FluidNavHost(navController: NavHostController, startDestination: Any, modifier: Modifier = Modifier, route: KClass<*>? = null, typeMap: Map<KType, @JvmSuppressWildcards NavType<*>> = emptyMap(), peer: FluidPeerMove<NavBackStackEntry>? = null, state: FluidPageHostState = rememberFluidPageHostState(), pageColor: Color = MaterialTheme.colorScheme.background, builder: NavGraphBuilder.() -> Unit)` — Come sopra, con rotte tipizzate.
- `@Composable fun FluidNavHost(navController: NavHostController, graph: NavGraph, modifier: Modifier = Modifier, peer: FluidPeerMove<NavBackStackEntry>? = null, state: FluidPageHostState = rememberFluidPageHostState(), pageColor: Color = MaterialTheme.colorScheme.background)` — Con un grafo gia' costruito. Il controller deve avere il navigator delle pagine prima della costruzione del grafo: [rememberFluidNavController].

## `engine-ui/ui/navigation/FluidPageNavigator.kt`

- `class FluidPageNavigator : Navigator<FluidPageNavigator.Destination>()` — Il navigator delle pagine Fluid: fa per [FluidNavHost] quello che `ComposeNavigator` fa per `NavHost`, con le stesse API pubbliche di navigation (`NavigatorState`), e niente di interno.
  - `val backStack: StateFlow<List<NavBackStackEntry>>` — Le voci di questo navigator nel back stack, dalla radice alla cima (anche nei grafi annidati).
  - `val transitionsInProgress: StateFlow<Set<NavBackStackEntry>>` — Le voci che stanno entrando o uscendo: restano vive finche' l'host non le dichiara ferme.
  - `fun prepareForTransition(entry: NavBackStackEntry)` — Un gesto comincia: le due voci restano almeno STARTED finche' il gesto non si chiude.
  - `fun onTransitionComplete(entry: NavBackStackEntry)` — L'host e' a riposo: la voce va al suo stato finale (RESUMED in cima, CREATED sotto, distrutta fuori).
  - `class Destination(@Suppress("UNUSED_PARAMETER") navigator: FluidPageNavigator, internal val content: @Composable FluidPageScope.(NavBackStackEntry) -> Unit) : NavDestination(NAME)` — Una pagina Fluid nel grafo.
    - `var transition: FluidPageTransition`
    - `var backSwipe: FluidBackSwipe`
    - `var dismiss: FluidPageDismiss`
    - `var zoomSource: ((NavBackStackEntry) -> FluidTransitionSource?)?` — La sorgente dello zoom di una voce (4.0, F5B.3): vedi `composable(zoomSource = …)`. Null: nessuna.
    - `var zoom: FluidZoomStyle?` — Il preset di «un elemento che diventa pagina» (F6B.5c): vedi `composable(zoom = …)`. Null: nessuno.
  - `companion object`
    - `const val NAME` — Il nome con cui il navigator sta nel `NavigatorProvider`.
- `class FluidPageDestinationBuilder : NavDestinationBuilder<FluidPageNavigator.Destination>` — Il builder di una pagina Fluid, per stringa o per classe (rotte tipizzate).
  - `var transition: FluidPageTransition`
  - `var backSwipe: FluidBackSwipe`
  - `var dismiss: FluidPageDismiss`
  - `var zoomSource: ((NavBackStackEntry) -> FluidTransitionSource?)?`
  - `var zoom: FluidZoomStyle?`
- `fun NavGraphBuilder.composable(route: String, arguments: List<NamedNavArgument> = emptyList(), deepLinks: List<NavDeepLink> = emptyList(), transition: FluidPageTransition = FluidPageTransition.Slide, backSwipe: FluidBackSwipe = FluidBackSwipe.EdgeOnly, zoomSource: ((NavBackStackEntry) -> FluidTransitionSource?)? = null, content: @Composable FluidPageScope.(NavBackStackEntry) -> Unit)` — Una pagina Fluid nel grafo, per rotta stringa.
- `fun NavGraphBuilder.composable(route: String, arguments: List<NamedNavArgument> = emptyList(), deepLinks: List<NavDeepLink> = emptyList(), transition: FluidPageTransition = FluidPageTransition.Slide, backSwipe: FluidBackSwipe = FluidBackSwipe.EdgeOnly, zoomSource: ((NavBackStackEntry) -> FluidTransitionSource?)? = null, dismiss: FluidPageDismiss, content: @Composable FluidPageScope.(NavBackStackEntry) -> Unit)` — Variante con chiusura verticale dichiarata sulla rotta.
- `fun NavGraphBuilder.composable(route: String, arguments: List<NamedNavArgument> = emptyList(), deepLinks: List<NavDeepLink> = emptyList(), transition: FluidPageTransition = FluidPageTransition.Expand, backSwipe: FluidBackSwipe = FluidBackSwipe.EdgeOnly, zoomSource: ((NavBackStackEntry) -> FluidTransitionSource?)? = null, zoom: FluidZoomStyle, dismiss: FluidPageDismiss = zoom.dismiss, content: @Composable FluidPageScope.(NavBackStackEntry) -> Unit)` — Una pagina che nasce da un elemento con un preset (F6B.5c): `composable(route, zoomSource = …, zoom = FluidZoomStyle.Rise)`. Di serie [transition] è [FluidPageTransition.Expand] (lo zoom) e [dismiss] quella del preset ([FluidZoomStyle.dismiss]: trascinando in giù). [zoomSource] è la sorgente da cui la voce si apre, letta dalla voce; con [FluidZoomStyle.fromToolbar] non serve.
- `fun <T : Any> NavGraphBuilder.composable(route: KClass<T>, typeMap: Map<KType, @JvmSuppressWildcards NavType<*>> = emptyMap(), deepLinks: List<NavDeepLink> = emptyList(), transition: FluidPageTransition = FluidPageTransition.Slide, backSwipe: FluidBackSwipe = FluidBackSwipe.EdgeOnly, zoomSource: ((NavBackStackEntry) -> FluidTransitionSource?)? = null, content: @Composable FluidPageScope.(NavBackStackEntry) -> Unit)` — Una pagina Fluid nel grafo, per rotta tipizzata (la classe della rotta, serializzabile).
- `fun <T : Any> NavGraphBuilder.composable(route: KClass<T>, typeMap: Map<KType, @JvmSuppressWildcards NavType<*>> = emptyMap(), deepLinks: List<NavDeepLink> = emptyList(), transition: FluidPageTransition = FluidPageTransition.Slide, backSwipe: FluidBackSwipe = FluidBackSwipe.EdgeOnly, zoomSource: ((NavBackStackEntry) -> FluidTransitionSource?)? = null, dismiss: FluidPageDismiss, content: @Composable FluidPageScope.(NavBackStackEntry) -> Unit)` — Variante tipizzata con chiusura verticale.
- `fun <T : Any> NavGraphBuilder.composable(route: KClass<T>, typeMap: Map<KType, @JvmSuppressWildcards NavType<*>> = emptyMap(), deepLinks: List<NavDeepLink> = emptyList(), transition: FluidPageTransition = FluidPageTransition.Expand, backSwipe: FluidBackSwipe = FluidBackSwipe.EdgeOnly, zoomSource: ((NavBackStackEntry) -> FluidTransitionSource?)? = null, zoom: FluidZoomStyle, dismiss: FluidPageDismiss = zoom.dismiss, content: @Composable FluidPageScope.(NavBackStackEntry) -> Unit)` — Variante tipizzata con un preset di «un elemento che diventa pagina» (F6B.5c).
- `inline fun <reified T : Any> NavGraphBuilder.composable(typeMap: Map<KType, @JvmSuppressWildcards NavType<*>> = emptyMap(), deepLinks: List<NavDeepLink> = emptyList(), transition: FluidPageTransition = FluidPageTransition.Slide, backSwipe: FluidBackSwipe = FluidBackSwipe.EdgeOnly, noinline zoomSource: ((NavBackStackEntry) -> FluidTransitionSource?)? = null, noinline content: @Composable FluidPageScope.(NavBackStackEntry) -> Unit)` — Una pagina Fluid nel grafo, per rotta tipizzata: `composable<Dettaglio> { entry -> ... }`.
- `inline fun <reified T : Any> NavGraphBuilder.composable(typeMap: Map<KType, @JvmSuppressWildcards NavType<*>> = emptyMap(), deepLinks: List<NavDeepLink> = emptyList(), transition: FluidPageTransition = FluidPageTransition.Slide, backSwipe: FluidBackSwipe = FluidBackSwipe.EdgeOnly, noinline zoomSource: ((NavBackStackEntry) -> FluidTransitionSource?)? = null, dismiss: FluidPageDismiss, noinline content: @Composable FluidPageScope.(NavBackStackEntry) -> Unit)` — Variante reified con chiusura verticale.
- `inline fun <reified T : Any> NavGraphBuilder.composable(typeMap: Map<KType, @JvmSuppressWildcards NavType<*>> = emptyMap(), deepLinks: List<NavDeepLink> = emptyList(), transition: FluidPageTransition = FluidPageTransition.Expand, backSwipe: FluidBackSwipe = FluidBackSwipe.EdgeOnly, noinline zoomSource: ((NavBackStackEntry) -> FluidTransitionSource?)? = null, zoom: FluidZoomStyle, dismiss: FluidPageDismiss = zoom.dismiss, noinline content: @Composable FluidPageScope.(NavBackStackEntry) -> Unit)` — Variante reified con un preset di «un elemento che diventa pagina» (F6B.5c).

## `engine-ui/ui/navigation/FluidPeerNavigation.kt`

- `fun NavHostController.navigateToPeer(route: String, builder: NavOptionsBuilder.() -> Unit = {})` — Passa alla scheda [route] tenendo **una pila sola** (3.0.1): dopo il passo la pila e' `[route]`, e un back da una scheda esce dall'app invece di attraversare le schede viste prima.
- `fun <T : Any> NavHostController.navigateToPeer(route: T, builder: NavOptionsBuilder.() -> Unit = {})` — Come sopra, con le rotte tipizzate (`@Serializable`).

## `engine-ui/ui/page/FluidPageAnchoredBar.kt`

- `@Composable fun FluidPageChrome(title: String, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null, backdrop: GlassBackdropState? = null, barTint: GlassTint? = null, toolbar: (FluidToolbarScope.() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {})` — La barra di una pagina che non e' una `FluidScreen` (3.0): titolo agganciato, tasto indietro, azioni, e il vetro se c'e' una registrazione da rifrangere ([backdrop]).
- `object FluidPageBarDiagnostics` — Gli interruttori delle prove della barra dell'host (la galleria, le sessioni sul tablet): **non sono API per le app**, come `FluidGlassContainerDiagnostics.fusionPreview`. Spenti di serie.
  - `var gestureFollowsFinger: Boolean by mutableStateOf(false)` — La variante del gesto indietro che **segue il dito** (R7 B.7, strada B), da mostrare ad Alessio accanto a quella di serie (D1: i tasti aspettano la conferma). Accesa, mentre il dito tiene una pagina i vetri della barra dichiarata si trasformano col progresso del gesto (una superficie di Fluid-physics fra i vetri delle due pagine, accoppiati per identità) e le icone si incrociano in dissolvenza;

## `engine-ui/ui/page/FluidPageHost.kt`

- `interface FluidPageScope` — Quello che una pagina sa di se' dentro l'host.
  - `val transition: FluidPageHostState` — Lo stato dell'host: che movimento c'e', quanto, se c'e' un dito.
  - `val isCovered: Boolean` — Questa pagina e' quella sotto, coperta, a riposo: composta ma non disegnata.
  - `val isFront: Boolean` — Questa pagina e' quella davanti adesso (passa di mano a meta' uscita).
- `val LocalFluidPageTransition: ProvidableCompositionLocal<FluidPageHostState?>` — L'host di pagine piu' vicino, o null fuori da un host.
- `@Composable fun <K : Any> FluidPageHost(stack: List<K>, onBack: () -> Unit, modifier: Modifier = Modifier, transition: (K) -> FluidPageTransition = { FluidPageTransition.Slide }, backSwipe: (K) -> FluidBackSwipe = { FluidBackSwipe.EdgeOnly }, peer: FluidPeerMove<K>? = null, onTransitionStart: (List<K>) -> Unit = {}, onSettled: () -> Unit = {}, leaving: Set<K>? = null, state: FluidPageHostState = rememberFluidPageHostState(), pageColor: Color = MaterialTheme.colorScheme.background, zoomSource: (K) -> FluidTransitionSource? = { null }, content: @Composable FluidPageScope.(K) -> Unit)` — Un host di pagine: la pila che riceve diventa due strati opachi, quello sopra e quello sotto, e ogni cambio diventa un movimento con una molla. Non sa niente di navigation: per un `NavController` c'e' `FluidNavHost`, che lo usa.
- `@Composable fun <K : Any> FluidPageHost(stack: List<K>, onBack: () -> Unit, modifier: Modifier = Modifier, transition: (K) -> FluidPageTransition = { FluidPageTransition.Slide }, backSwipe: (K) -> FluidBackSwipe = { FluidBackSwipe.EdgeOnly }, peer: FluidPeerMove<K>? = null, onTransitionStart: (List<K>) -> Unit = {}, onSettled: () -> Unit = {}, leaving: Set<K>? = null, state: FluidPageHostState = rememberFluidPageHostState(), pageColor: Color = MaterialTheme.colorScheme.background, zoomSource: (K) -> FluidTransitionSource? = { null }, precomposePage: K?, content: @Composable FluidPageScope.(K) -> Unit)` — Variante per una destinazione già nota alla pagina chiamante. A riposo l'host può comporre e misurare [precomposePage] nella sua sede definitiva prima del tocco. La pagina preparata ha ciclo di vita CREATED, resta fuori dal disegno e dai tocchi e può essere scartata se cambia la previsione. Gli effetti di composizione possono partire: riservare le azioni di apertura esplicita al davanti o al ciclo di vita.
- `@Composable fun <K : Any> FluidPageHost(stack: List<K>, onBack: () -> Unit, modifier: Modifier = Modifier, transition: (K) -> FluidPageTransition = { FluidPageTransition.Slide }, backSwipe: (K) -> FluidBackSwipe = { FluidBackSwipe.EdgeOnly }, peer: FluidPeerMove<K>? = null, onTransitionStart: (List<K>) -> Unit = {}, onSettled: () -> Unit = {}, leaving: Set<K>? = null, state: FluidPageHostState = rememberFluidPageHostState(), pageColor: Color = MaterialTheme.colorScheme.background, zoomSource: (K) -> FluidTransitionSource? = { null }, precomposePage: K? = null, dismiss: (K) -> FluidPageDismiss, content: @Composable FluidPageScope.(K) -> Unit)` — [dismiss] abilita per destinazione il trascinamento verso il basso, anche dopo una lista annidata.
- `@Composable fun <K : Any> FluidPageHost(stack: List<K>, onBack: () -> Unit, zoom: (K) -> FluidZoomStyle?, modifier: Modifier = Modifier, transition: (K) -> FluidPageTransition = { key -> if (zoom(key) != null) FluidPageTransi…, backSwipe: (K) -> FluidBackSwipe = { FluidBackSwipe.EdgeOnly }, peer: FluidPeerMove<K>? = null, onTransitionStart: (List<K>) -> Unit = {}, onSettled: () -> Unit = {}, leaving: Set<K>? = null, state: FluidPageHostState = rememberFluidPageHostState(), pageColor: Color = MaterialTheme.colorScheme.background, zoomSource: (K) -> FluidTransitionSource? = { null }, precomposePage: K? = null, dismiss: (K) -> FluidPageDismiss = { key -> zoom(key)?.dismiss ?: FluidPageDismiss…, content: @Composable FluidPageScope.(K) -> Unit)` — Con i preset di «un elemento che diventa pagina» (F6B.5c): [zoom] dà per ogni chiave il suo [FluidZoomStyle], null per le pagine che non ne hanno. Una chiave con un preset è di serie [FluidPageTransition.Expand] e si chiude anche trascinando in giù ([FluidZoomStyle.dismiss]); [transition] e [dismiss] possono dire altro.

## `engine-ui/ui/page/FluidPageHostState.kt`

- `class FluidPageHostState internal constructor()` — Lo stato di un [FluidPageHost]: cosa si sta muovendo, quanto, e se c'e' un dito.
  - `var kind: FluidPageMove by mutableStateOf(FluidPageMove.None)` — Che movimento c'e' adesso.
  - `var isInteractive: Boolean by mutableStateOf(false)` — Il dito tiene la pagina (in-app o col gesto di sistema).
  - `var from: Any? by mutableStateOf<Any?>(null)` — La pagina che sta lasciando il davanti (la chiave della pila), o null a riposo.
  - `var to: Any? by mutableStateOf<Any?>(null)` — La pagina che sta prendendo il davanti, o null a riposo.
  - `val progress: Float` — Quanto del movimento da [from] a [to] e' fatto: 0 all'inizio, 1 alla fine, 0 a riposo. Un back annullato torna verso 0.
  - `val velocity: Float get()` — La velocita' della pagina sopra lungo l'uscita, in px/s (positiva = verso fuori), mentre una molla la muove. Al primo fotogramma dopo il rilascio e' quella del dito.
  - `val isMoving: Boolean get()` — Se qualcosa si muove (un back annullato che torna compreso).
  - `fun fractionToward(isHidden: (Any?) -> Boolean): Float` — Quanto si e' andati verso le pagine per cui [isHidden] e' vero (3.0.1): 0 su una pagina dove una cosa c'e', 1 su una dove non c'e', e in mezzo mentre le pagine si muovono, al passo di [progress] — un back a dito compreso, che puo' tornare indietro.
- `@Composable fun rememberFluidPageHostState(): FluidPageHostState` — Uno stato per host, ricordato.

## `engine-ui/ui/page/FluidPageInput.kt`

- `fun Modifier.fluidOpenGesture(direction: FluidOpenDirection = FluidOpenDirection.Up, state: FluidPageHostState? = null, onOpen: () -> Unit): Modifier` — Tirando la sorgente verso l'alto, [onOpen] inserisce una volta la destinazione nella pila. Il gesto può ancora annullare quell'inserimento. Il tap e la semantica restano al controllo. La sorgente dello zoom si dichiara come per il tap. Un accessorio fuori dall'host passa [state]. Se l'app rimuove anche l'accessorio durante il push, mette [fluidOpenGestureHost] sul genitore stabile.
- `fun Modifier.fluidOpenGestureHost(state: FluidPageHostState): Modifier` — Tiene il contatto sul genitore comune quando un accessorio esterno a FluidPageHost esce dalla composizione.

## `engine-ui/ui/page/FluidPageMotion.kt`

- `data class FluidPageFrame(val translation: Float, val scale: Float)` — Dove sta la pagina sopra in un fotogramma: spostamento lungo l'uscita (px, ≥ 0) e scala.
- `data class FluidPageCorners(val topLeft: Float = 0f, val topRight: Float = 0f, val bottomRight: Float = 0f, val bottomLeft: Float = 0f)` — I raggi della carta, in px, in coordinate assolute (non start/end).
  - `val isZero: Boolean get()`
  - `companion object`
    - `val Zero`
- `enum class FluidSwipeEdge` — Da quale bordo e' partito il gesto di sistema.
- `enum class FluidStackChangeKind` — Che cosa e' cambiato fra due pile.
- `data class FluidStackChange<K>(val kind: FluidStackChangeKind, val from: K?, val to: K?, val direction: Int = 0, val skipped: Int = 0)`
- `object FluidPageMotion` — Costanti e funzioni pure delle pagine. **Un orologio solo**: `travel`, i pixel che la pagina sopra ha percorso verso l'uscita; ogni cosa che si vede e' una funzione di travel, cosi' il dito, la molla e il tasto indietro disegnano la stessa cosa nello stesso punto.
  - `const val BelowParallaxFraction: Float` — Quanto arretra la pagina sotto, in frazione della larghezza (LibrePods SwipeBack.kt:209-210).
  - `const val EdgeZoneDp: Float` — La zona del bordo che reclama il dito prima dei figli (navigazione a 3 tasti).
  - `const val CommitFraction: Float` — Oltre questa frazione della larghezza un rilascio lento conferma (LibrePods: 0,35 W).
  - `const val CommitCapDp: Float`
  - `const val FlingDpPerSecond: Float` — La spinta che decide da sola, in dp/s. LibrePods usa 1000 px/s, ≈ 380 dp/s sul suo telefono: in dp la soglia vale uguale su ogni densita'. Una spinta all'indietro della stessa forza annulla anche se la pagina e' gia' oltre la meta': il dito ha cambiato idea, e la molla gli da' ragione.
  - `const val ShrinkTravelFraction: Float` — [FluidPageTransition.ShrinkSlide]: il primo 30% della corsa rimpicciolisce e basta.
  - `const val ShrinkAmount: Float` — Quanto rimpicciolisce: fino al 90%.
  - `const val ShrinkExitFraction: Float` — Dove finisce la corsa di ShrinkSlide ed Expand, in larghezze. Rimpicciolita al 90% e spostata di 0,95 W, la pagina ha il bordo sinistro esattamente sul bordo destro dello schermo.
  - `const val ExpandInitialScale: Float` — Da dove parte [FluidPageTransition.Expand]: la stessa scala che aveva la crescita di rotta.
  - `const val CardElevationDp: Float` — L'ombra della carta (LibrePods StyledScaffold.kt:227-241).
  - `const val CardThresholdPx: Float` — Sotto mezzo pixel di corsa la pagina e' a riposo: niente angoli, niente ombra. La carta esiste solo mentre si muove, cosi' a riposo il layer non ritaglia niente.
  - `const val SystemStillPx: Float` — Il dito del gesto di sistema e' fermo se non si allontana di tanto dal punto in cui si e' fermato.
  - `const val SystemCancelFalls: Int` — Quanti eventi di fila, col dito fermo, il progresso deve scendere prima di dire "annullato" (3.0.4).
  - `const val FrontHandoff: Float` — La pagina sopra resta "davanti" (vetro, barra) fino a meta' della sua uscita.
  - `const val ResponsePageSeconds: Double` — La risposta della molla delle pagine, in secondi: fra `standard` (0,38) e `snappy` (0,30). Una pagina e' la cosa piu' grande che si muove, ma un push non deve sembrare una tenda.
  - `val ResponsePage: Float`
  - `const val VisibilityThresholdPx: Float` — Le molle lavorano in pixel: sotto mezzo pixel il movimento e' finito.
  - `fun page(): SpringSpec<Float>` — Push, pop, tap-back, conferma del dito. Criticamente smorzata: una pagina non rimbalza mai.
  - `fun pageReturn(): SpringSpec<Float>` — Il ritorno di un back annullato: piu' corto, la pagina "torna a posto".
  - `const val ResponseZoomSeconds: Double` — La risposta della molla dello zoom di UIKit, in secondi (4.0): WWDC24 10145, l'iPad della dimostrazione (iOS 18). Quel video e' **a meta' velocita'** (Apple lo dice nella trascrizione: «all the animations in this video are slowed down to half speed»), quindi un suo fotogramma a 29,97 fps vale 16,7 ms di tempo vero.
  - `val ResponseZoom: Float`
  - `fun zoom(): SpringSpec<Float>` — Lo zoom dalla sorgente, nei due versi (push, pop, conferma del dito, le inversioni), solo quando una sagoma viaggia fra la sorgente e la pagina: la molla misurata su Apple ([ResponseZoomSeconds]), critica, come in UIKit, dove apertura e ritorno sono la stessa transizione. Push, pop e conferma di `Slide`, `ShrinkSlide` e dell'`Expand` senza sorgente restano su [page], al bit.
  - `fun exitTravel(transition: FluidPageTransition, width: Float): Float` — Quanta corsa serve perche' la pagina sopra sia del tutto fuori.
  - `fun exitFraction(transition: FluidPageTransition, travel: Float, width: Float): Float` — La frazione d'uscita, 0 a riposo e 1 fuori. Larghezza zero: gia' fuori.
  - `fun inAppTravel(fingerX: Float, downX: Float, direction: Int, startTravel: Float = 0f): Float` — Il trascinamento in-app: la distanza del dito da dove si e' posato, verso l'uscita, dal fotogramma in cui supera la soglia di movimento (non da li': il dito e il bordo della pagina restano alla stessa distanza che avevano al contatto). [startTravel] e' la corsa che la pagina aveva quando il dito l'ha ripresa a meta' di un annullo.
  - `fun systemDirection(edge: FluidSwipeEdge, layoutDirection: Int): Int` — Il verso dell'uscita col gesto di sistema: quello del dito (dal bordo destro, a sinistra).
  - `fun systemAnchor(firstTouchX: Float, edge: FluidSwipeEdge, hostLeft: Float, hostRight: Float, windowWidth: Float, tolerancePx: Float = 1f): Float` — Il punto da cui si misura il dito del gesto di sistema.
  - `fun systemTravel(touchX: Float, anchor: Float, direction: Int, exitTravel: Float): Float` — La corsa dal gesto di sistema: il dito meno l'ancora, verso l'uscita, mai oltre la fine.
  - `fun inferSystemCancel(falls: Int, reach: Float, farthest: Float): Boolean` — Il sistema annulla un back con ~200 ms di ritardo: prima riporta il suo `progress` a zero con un'animazione sua, a dito gia' alzato, poi chiama l'annullo. Per non lasciare la pagina ferma un decimo di secondo e piu' l'annullo si deduce prima: il progresso e' sceso [falls] eventi di fila (almeno [SystemCancelFalls]) col dito fermo **nel punto piu' lontano del gesto** ([reach], il `touchX` nel verso dell'uscita, non so…
  - `fun backRelease(travel: Float, velocity: Float, width: Float, density: Float): Boolean` — Il rilascio del dito: confermare o tornare.
  - `fun pageFrame(transition: FluidPageTransition, travel: Float, width: Float, opening: Boolean = false): FluidPageFrame` — La pagina sopra, in funzione della corsa.
  - `fun belowParallax(exitFraction: Float, width: Float): Float` — La pagina sotto: −(W/3)·(1 − e), lungo l'uscita (il chiamante moltiplica per il verso).
  - `fun belowOffset(transition: FluidPageTransition, exitFraction: Float, width: Float): Float` — La pagina sotto per [transition]. Con [FluidPageTransition.Slide] arretra di un terzo ([belowParallax]). Quando la pagina sopra si rimpicciolisce ([FluidPageTransition.ShrinkSlide], [FluidPageTransition.Expand]) sta ferma: una pagina sopra piu' piccola dello schermo lascia scoperte due strisce, sopra e sotto, e una pagina sotto spostata di lato le lascerebbe vuote — lo sfondo nero della finestra in alto e in basso a…
  - `fun pageIsFront(exitFraction: Float, isUpper: Boolean): Boolean` — Chi e' davanti (vetro della barra, sorgente della chrome): passa di mano a meta' uscita.
  - `fun peerFrame(time: Float, eased: Float, width: Float, direction: Int): Triple<Float, Float, Float>` — Il passo fra schede, invariato: la pagina che arriva sta sopra, opaca, e percorre il 13% della larghezza; quella che esce va dall'altra parte dello stesso tanto e sfuma nei suoi 150 ms.
  - `fun pageCardRadii(hostLeft: Float, hostTop: Float, hostRight: Float, hostBottom: Float, windowWidth: Float, windowHeight: Float, display: FluidPageCorners, tolerancePx: Float = 1f): FluidPageCorners` — Gli angoli della carta: quelli del telefono, ma solo dove l'host tocca davvero un angolo dello schermo. Un pannello di dettaglio a destra ha gli angoli del telefono a destra e retti a sinistra; un host sotto una barra di sistema opaca non ne ha in alto. Senza i raggi del display (sotto API 31, o un display rettangolare) la carta ha angoli retti e resta l'ombra.
  - `fun <K> classifyStackChange(old: List<K>, new: List<K>, peer: ((K, K) -> Int)? = null): FluidStackChange<K>` — Che cosa e' successo alla pila (LibrePods SwipeBack.kt:56-60: indietro se la cima c'era gia').
  - `const val BarTitleShiftDp: Float` — Quanto si sposta di lato un titolo agganciato mentre le pagine cambiano.
  - `fun barMorph(e: Float): Float` — Il morph dei tasti di vetro della barra in funzione della frazione d'uscita [e] della pagina sopra: fermo nel primo e nell'ultimo 10% (il dito appena posato non deve gia' deformare i tasti), poi una smoothstep. 0 = i tasti della pagina sopra, 1 = quelli della pagina sotto.
  - `fun barJourneyCarries(m: Float): Boolean` — Se in questo fotogramma il vetro dei tasti lo porta la superficie che viaggia (F1B.2): solo mentre la forma si muove, cioè con [m] (il [barMorph] di adesso) **strettamente** fra i due capi.
  - `fun barIconAlpha(m: Float, ofLower: Boolean): Float` — Le icone sopra i pezzi che viaggiano: quelle della pagina sopra se ne vanno presto (1 − m/0,35), quelle della pagina sotto arrivano tardi ((m − 0,25)/0,5). Le due non sono mai leggibili insieme, in entrambi i versi del viaggio.
  - `fun barTitleFrame(e: Float, isUpper: Boolean, forward: Boolean, shiftPx: Float, direction: Int): Pair<Float, Float>` — Il titolo agganciato di una delle due pagine: (alpha, traslazione x in px).
  - `fun barPieceJourney(from: List<Rect>, to: List<Rect>, barWidth: Float, maxPieces: Int = 6): List<Pair<Rect, Rect>>?` — Le coppie dei pezzi di vetro della barra fra due pagine, nelle coordinate della barra.
  - `const val BarTitleStepDp: Float` — Il passo del titolo in linea che cambia fra due pagine (R7 26 e A9): **al più 8 dp**, nel verso della navigazione. Il titolo che arriva viene dal lato da cui arriva la sua pagina, quello che se ne va va dall'altra parte; nessun passo in un cambio di scheda (D4: come un cambio di stato). Il resto del cambio è la sfocatura dei tasti (A1), sul tempo suo, non sul progresso della pagina.
  - `fun barTitleEnterStep(u: Float): Float` — Il passo del titolo che **arriva**, in frazioni di [BarTitleStepDp] col segno del lato da cui arriva: 1 finché non si vede (prima di [GlassContentDefaults.EnterAt], dove la sua opacità è zero), poi una S fino a 0 alla fine del cambio. [u] è la frazione del tempo del cambio dello strato (quella di [GlassContentJourney]).
  - `fun barTitleExitStep(elapsed: Float, from: Float): Float` — Il passo del titolo che **se ne va**: da dove era ([from], in frazioni del passo: zero a riposo, di più se era ancora in arrivo) fino a un passo intero dall'altra parte, con una S che finisce quando l'icona che esce è sparita ([GlassContentDefaults.ExitEnd]). [elapsed] è il tempo dalla sua uscita in frazioni del tempo del cambio.
  - `fun barTitleStepSign(kind: FluidPageMove, direction: Int): Int` — Il lato da cui arriva il titolo della pagina nuova, col segno dello schermo: in un push dal lato da cui entra la pagina ([direction], il verso d'uscita della pagina sopra), in un pop o nel gesto indietro dall'altro, in un cambio di scheda e a riposo nessuno (0).
  - `fun barModelPieceJourney(from: Map<Any, Rect>, to: Map<Any, Rect>, maxPieces: Int = BarModelMaxPieces): List<Pair<Rect, Rect>>?` — Le coppie dei vetri della barra dichiarata fra due pagine **per identità** ([from] e [to]: l'identità del vetro, il suo riquadro), per la sola variante del gesto indietro che segue il dito (l'interruttore delle prove, [FluidPageBarDiagnostics.gestureFollowsFinger]): i vetri con la stessa identità si accoppiano dovunque stiano (niente accoppiamento per lato e ordine), chi c'è da una parte sola nasce o si spegne da un…
  - `const val BarModelMaxPieces: Int` — Quanti pezzi porta la superficie della variante che segue il dito: un gruppo di Fluid-physics ne ha al più otto.

## `engine-ui/ui/page/FluidPageTransition.kt`

- `enum class FluidPageTransition` — Come una pagina entra e, soprattutto, come se ne va col dito.
- `enum class FluidBackSwipe` — Da dove si puo' tirare indietro una pagina col dito, dentro l'app.
- `fun interface FluidPeerMove<in K>` — L'ordine fra pari: le schede.
  - `fun direction(from: K, to: K): Int`
- `enum class FluidPageMove` — Che movimento sta facendo l'host, adesso.
- `enum class FluidOpenDirection` — Verso del trascinamento che apre una pagina dalla sorgente.
- `enum class FluidPageDismiss` — Gesto verticale facoltativo della destinazione, indipendente dal bordo orizzontale.

## `engine-ui/ui/page/FluidSegmentedPager.kt`

- `class FluidSegmentedPagerState(val pagerState: PagerState)` — Lo stato di un [FluidSegmentedPager]: il pager ([pagerState]) e dove sta la pillola ([indicatorPosition]).
  - `val selectedPage: Int get()` — La pagina scelta: quella su cui il pager si e' fermato.
  - `val indicatorPosition: Float` — Dove sta la pillola adesso, in segmenti (0 il primo, 1,5 a meta' fra il secondo e il terzo): la posizione animata della goccia di vetro, che segue il pager mentre il dito lo trascina. Prima che la barra sia composta, la pagina.
  - `suspend fun animateScrollToPage(page: Int)` — Porta il pager a [page] con l'animazione delle pagine; la pillola ci va da sola.
- `@Composable fun rememberFluidSegmentedPagerState(initialPage: Int = 0, pageCount: () -> Int): FluidSegmentedPagerState` — Uno stato di [FluidSegmentedPager] che sopravvive alla rotazione (la pagina la salva il pager).
- `object FluidSegmentedPagerDefaults` — Le misure del [FluidSegmentedPager].
  - `val Height: Dp` — L'altezza della capsula: 48 dp. Il segmentato flottante di iOS 26 sopra le pagine (le schede di App Store, «Giorno / Settimana / Mese» di Salute) sta fra il `UISegmentedControl` grande (36 pt) e la tab bar (62,6 pt); 48 e' la riga del tocco dell'engine per un campo nella barra (F6B.8b). A occhio sulle schermate, 2026-11-24, fiducia media.
  - `val SegmentWidth: Dp` — La larghezza massima di un segmento: 112 dp (le schede si stringono uguali se lo schermo e' stretto). A occhio.
  - `val TopMargin: Dp` — Lo spazio fra il bordo alto (sotto la barra di stato) e la capsula: 8 dp.
  - `val ContentInset: Dp` — Quanto le pagine devono lasciare libero in alto **sotto la barra di stato** perche' il loro contenuto parta sotto la capsula: 64 dp. Il margine che [FluidSegmentedPager] da' alle pagine aggiunge la barra di stato (visto sul tablet il 24 novembre: senza, la foto in cima alla pagina finiva sotto la capsula).
- `@Composable fun FluidSegmentedPager(segments: List<String>, modifier: Modifier = Modifier, state: FluidSegmentedPagerState = rememberFluidSegmentedPagerState(pageCount = {…, backdrop: GlassBackdropState? = null, beyondViewportPageCount: Int = 1, page: @Composable (index: Int, contentPadding: PaddingValues) -> Unit)` — Un pager orizzontale con sopra un controllo segmentato flottante, sincronizzati (la scheda `pager-segmentato`).

## `engine-ui/ui/page/FluidSharedElement.kt`

- `fun FluidTransitionSource.growingGlass(tint: GlassTint? = null, optics: GlassOptics = GlassDefaults.buttonOptics()): FluidTransitionSource` — Fa viaggiare il vetro della pillola fino alla posa. Usare la stessa tinta e le stesse ottiche della pillola. La destinazione può avere un fondo opaco proprio.
- `@Composable fun FluidGrowingPagePill(id: Any, ns: FluidGlassNamespace, backdrop: GlassBackdropState, modifier: Modifier = Modifier, shape: Shape = FluidCapsuleShape, tint: GlassTint = GlassDefaults.controlTint(), optics: GlassOptics = GlassDefaults.buttonOptics(), content: @Composable BoxScope.() -> Unit)` — La pillola d'origine di «Cresce». La fotografia presta soltanto la faccia: il vetro, già al primo fotogramma, viene disegnato alla misura del viaggio. Passare la stessa [tint] e le stesse [optics] a [growingGlass] nella dichiarazione della destinazione.
- `fun Modifier.fluidSharedElement(key: Any, ns: FluidGlassNamespace): Modifier` — La stessa immagine in due sedi. Mettere il modifier prima del disegno in entrambe le pagine. La prima immagine nella sorgente presta la propria identità a un solo viaggio.
- `fun Modifier.fluidGrowingPageChrome(): Modifier` — I comandi in primo piano di una pagina «Cresce». Posarli insieme su un contenitore trasparente: arrivano dopo il 70% mentre il fondo, anche quando la pagina ne dipinge uno suo, resta vetro.

## `engine-ui/ui/page/FluidTabPages.kt`

- `@Composable fun <K : Any> FluidTabPages(selected: K, modifier: Modifier = Modifier, keepAlive: (K) -> Boolean = { true }, step: (from: K, to: K) -> Int = { _, _ -> 0 }, content: @Composable (K) -> Unit)` — Le pagine delle schede di una tab bar, **tenute vive** (4.0): una pagina già visitata resta composta, col suo stato e le sue liste, e tornarci non la ricostruisce. Quando [selected] cambia la pagina cambia **in un fotogramma**, come nella 3.x (F8.58): la tab bar la sceglie mentre la bolla si posa (`FluidMotion.TabPuckLeadMillis` dopo il tocco), e la pagina nuova si vede insieme al vetro della barra che la rifrange (l…

## `engine-ui/ui/page/FluidZoom.kt`

- `data class FluidZoomShape(val bounds: Rect, val corners: FluidPageCorners = FluidPageCorners.Zero)` — Una sagoma dello zoom: il riquadro, in pixel nelle coordinate di chi disegna, e i raggi dei quattro angoli (circolari, assoluti). È la cosa che viaggia: parte dalla sorgente, arriva alla pagina o al foglio, e torna.
  - `val isUsable: Boolean get()` — Una sagoma con area e numeri finiti: l'unica che si può disegnare o da cui si può partire.
  - `fun translate(offset: Offset): FluidZoomShape` — La stessa sagoma spostata (per passare dalle coordinate della radice a quelle di chi disegna).
  - `fun toRoundRect(): RoundRect` — Il contorno, con i raggi limitati a mezzo lato corto: quello che un ritaglio o un'ombra usano.
- `data class FluidZoomContent(val scale: Float, val translation: Offset)` — Dove sta il contenuto dell'arrivo (grande quanto il suo riquadro di riposo) dentro una sagoma: una scala uniforme attorno al **centro** del riquadro di riposo e uno spostamento, gli stessi numeri di un `graphicsLayer` con `TransformOrigin.Center`. Così chi già legge la geometria di una pagina (scala attorno al centro più spostamento) la legge uguale anche durante uno zoom.
  - `companion object`
    - `val Identity`
- `object FluidZoom` — Lo zoom: «una sagoma e un dito» (R8, idea 12). Funzioni pure, senza tempo: l'orologio è di chi le chiama.
  - `const val FollowShrink: Float` — Quanto si rimpicciolisce al massimo la pagina sotto il dito, in frazione: 0,4 (fino al 60% a una larghezza intera di trascinamento). Al rilascio di serie (0,35 W) la pagina è all'≈77%. A occhio: Apple non pubblica il ritorno interattivo dello zoom e nei video non c'è una clip a tempo vero (`sessioni/f5b-3/rapporto.md`).
  - `const val ArrivalDp: Float` — Entro quanto una sagoma che torna nella sorgente ci è «arrivata», in dp: 1. Lì il viaggio finisce e la sorgente rinasce, invece di aspettare la coda della molla (sotto il dp non si vede più muovere, ma la pagina in miniatura resterebbe sulla card).
  - `fun distance(a: FluidZoomShape, b: FluidZoomShape): Float` — Quanto sono lontane due sagome: lo spostamento del bordo che si sposta di più, in px.
  - `fun lerp(from: FluidZoomShape, to: FluidZoomShape, fraction: Float): FluidZoomShape` — La sagoma a [fraction] fra [from] (0) e [to] (1). Non è limitata: una molla che supera porta la sagoma appena oltre l'arrivo, come porta oltre il resto del movimento; il riquadro resta comunque dritto (destra ≥ sinistra).
  - `fun travelFraction(travel: Float, fromTravel: Float, toTravel: Float): Float` — La frazione di un viaggio su un orologio di corsa: 0 a [fromTravel], 1 a [toTravel], in linea (oltre se la molla supera). Se partenza e arrivo coincidono il viaggio è già finito: 1.
  - `fun followScale(dragPx: Float, width: Float): Float` — Quanto è grande la sagoma sotto il dito, a [dragPx] di trascinamento verso l'uscita: 1 al contatto, poi giù con una curva che rallenta, fino a `1 − FollowShrink` a una larghezza intera. Sotto zero (il dito è tornato oltre il contatto) vale 1: lì la sagoma si riapre con [follow].
  - `fun follow(base: FluidZoomShape, full: FluidZoomShape, dragPx: Float, grabTravel: Float, direction: Int, pivot: Offset, width: Float): FluidZoomShape` — La sagoma sotto il dito.
  - `fun content(shape: FluidZoomShape, target: Rect): FluidZoomContent` — Il contenuto d'arrivo, grande come [target], dentro [shape]: la scala che **copre** la sagoma (nessun vuoto ai lati, la pagina si vede intera in larghezza o in altezza) e l'ancoraggio **in alto al centro**, perché la parte di una pagina che corrisponde alla sua sorgente (la foto, il titolo) sta in cima. Lo spostamento è attorno al centro di [target] (vedi [FluidZoomContent]). Alla sagoma d'arrivo vale l'identità.
  - `fun contentClip(shape: FluidZoomShape, target: Rect, content: FluidZoomContent): FluidZoomShape` — [shape] nelle coordinate del contenuto **non scalato** (origine in alto a sinistra di [target]), con i raggi divisi per la scala: ritagliato lì e poi scalato da [content], torna esattamente [shape] sullo schermo.
  - `fun shapeOf(geometry: FluidTransitionSourceGeometry, origin: Offset, density: Density, layoutDirection: LayoutDirection): FluidZoomShape` — La sagoma di una sorgente ([FluidTransitionSourceGeometry], riquadro nella radice) nelle coordinate di chi disegna, che stanno a [origin] nella radice.
  - `fun cornersOf(shape: Shape, size: Size, density: Density, layoutDirection: LayoutDirection): FluidPageCorners` — I raggi circolari di [shape] alla taglia [size]. Una forma continua ([ContinuousCornerShape]) dà il suo raggio circolare equivalente (lo stesso che usa da piccola, 0,82 del continuo; una capsula resta mezzo lato); un'altra forma ad angoli dà i suoi; il resto ripiega sul contorno (rettangolo arrotondato o niente).

## `engine-ui/ui/page/FluidZoomPresets.kt`

- `class FluidZoomStyle private constructor(private val kind: Int, internal val glass: GrowingPageGlass?, internal val toolbarItem: Any?)` — Come un elemento diventa pagina e ci torna: lo zoom di SwiftUI (`navigationTransition(.zoom(sourceID:in:))`) nei quattro casi delle app. Si dichiara sulla rotta (`composable(route, zoom = FluidZoomStyle.Rise, …)`, oppure `FluidPageHost(zoom = { key -> … })`) e, dalla parte della sorgente, con [fluidZoomSource] o [fluidZoomOpen].
  - `val dismiss: FluidPageDismiss get()` — La chiusura di serie del preset, quella che la rotta usa se non ne dichiara una: per tutti e quattro [FluidPageDismiss.Down], come lo zoom di UIKit, il lettore di Musica e i visori, che si chiudono tirandoli giù.
  - `val opensByDragging: Boolean get()` — Se la sorgente del preset si apre anche tirandola su col dito (F6B.5a): vero per [Rise] e [Grow]. È il valore di serie di `openByDragging` in [fluidZoomSource] e [fluidZoomOpen].
  - `companion object`
    - `val Zoom: FluidZoomStyle` — Una card o una miniatura diventa la pagina, con l'elemento condiviso se c'è.
    - `val Rise: FluidZoomStyle` — Un accessorio in basso diventa la pagina intera, guidato dal dito.
    - `val Grow: FluidZoomStyle` — Una pillola di vetro diventa pagina o pannello, con la tinta dei controlli e l'ottica dei pulsanti: le stesse di serie di [FluidGrowingPagePill].
    - `val FromToolbar: FluidZoomStyle` — Un tasto della barra diventa la pagina, con la sorgente data dalla rotta: `zoomSource` restituisce quella di `rememberFluidToolbarTransitionSource(id)`, presa nella pagina che dichiara la barra. Se la rotta non sa raggiungerla, [fromToolbar] la trova da sé.
    - `fun grow(tint: GlassTint? = null, optics: GlassOptics = GlassDefaults.buttonOptics()): FluidZoomStyle` — [Grow] con tinta e ottiche proprie. Passare le stesse a [FluidGrowingPagePill]: la pillola e la lastra che cresce devono essere lo stesso vetro. [tint] null: quella dei controlli ([GlassDefaults.controlTint]).
    - `fun fromToolbar(itemId: Any): FluidZoomStyle` — Il tasto [itemId] della barra dichiarata dalla **pagina sotto** diventa la pagina: è la sorgente che la pagina sotto otterrebbe con `rememberFluidToolbarTransitionSource(itemId)`, trovata dall'host. Nessuna `zoomSource` da scrivere: `composable("scrivi", zoom = FluidZoomStyle.fromToolbar("scrivi")) { … }`. Se la rotta dà anche una `zoomSource`, vale quella.
- `@Composable fun Modifier.fluidZoomSource(id: Any, namespace: FluidGlassNamespace, style: FluidZoomStyle = FluidZoomStyle.Zoom, shape: Shape = RectangleShape, state: FluidPageHostState? = null, openByDragging: Boolean = style.opensByDragging, onOpen: () -> Unit): Modifier` — La sorgente di un preset, in una riga: marca l'elemento come sorgente dello zoom ([fluidTransitionSource] con [id], [namespace] e [shape]), lo apre al tocco con la pressione dell'engine e, se [openByDragging], anche tirandolo su col dito (`fluidOpenGesture`, F6B.5a). [onOpen] è la navigazione dell'app, chiamata una volta per apertura.
- `@Composable fun Modifier.fluidZoomOpen(style: FluidZoomStyle, state: FluidPageHostState? = null, openByDragging: Boolean = style.opensByDragging, onOpen: () -> Unit): Modifier` — L'apertura di un preset senza marcare la sorgente: il tocco, con la pressione dell'engine e il ruolo di pulsante, e, se [openByDragging], il dito che tira su. Per una sorgente che si marca da sé, come [FluidGrowingPagePill]:

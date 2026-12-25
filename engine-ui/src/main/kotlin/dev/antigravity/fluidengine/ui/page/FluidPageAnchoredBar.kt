package dev.antigravity.fluidengine.ui.page

import dev.antigravity.fluidengine.ui.glass.field.GlassScrollEdgeSplit
import android.os.Build
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import dev.antigravity.fluidengine.ui.fluid.fluidTopChromeInset
import dev.antigravity.fluidengine.ui.fluid.LocalFluidTopChromeBand
import dev.antigravity.fluidengine.ui.fluid.FluidGlassBirthRegion
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidMetrics
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidSteadyMaxStepNanos
import dev.antigravity.fluidengine.ui.fluid.GlassContentDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassContentJourney
import dev.antigravity.fluidengine.ui.fluid.GlassContentLayer
import dev.antigravity.fluidengine.ui.fluid.GlassContentRole
import dev.antigravity.fluidengine.ui.fluid.glassContentBlurRadiusPx
import dev.antigravity.fluidengine.ui.fluid.smoothStep
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.MoreHoriz
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarSearchOverlay
import dev.antigravity.fluidengine.ui.fluid.toolbar.ToolbarSearch
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidBottomBar
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarBar
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarDeclaration
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarDefaults
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarExtent
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarGlassId
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarGroupId
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarMinimizeProgress
import dev.antigravity.fluidengine.ui.fluid.toolbar.LocalFluidToolbarMinimize
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidToolbarMinimizeLayer
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarResolved
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarRole
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarScope
import dev.antigravity.fluidengine.ui.fluid.toolbar.buildFluidToolbar
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.fluid.toolbar.diffFluidToolbar
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidToolbarGlassIds
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidToolbarIconSize
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidToolbarMetrics
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidToolbarModelOf
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidToolbarTint
import dev.antigravity.fluidengine.ui.fluid.toolbar.resolveFluidToolbar
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidSelectionBackEffect
import dev.antigravity.fluidengine.ui.fluid.toolbar.buildFluidScreenToolbar
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidTitleHandoffLayer
import dev.antigravity.fluidengine.ui.fluid.toolbar.rememberFluidTitleAboveBar
import dev.antigravity.fluidengine.ui.fluid.toolbar.rememberFluidTitleHandoff
import dev.antigravity.fluidengine.ui.fluid.toolbar.rememberFluidTitleSelector
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityRetractedRing
import dev.antigravity.fluidengine.ui.fluid.activity.fluidActivityShown
import dev.antigravity.fluidengine.ui.fluid.activity.fluidToolbarWithActivity
import dev.antigravity.fluidengine.ui.fluid.toolbar.selection
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.offset
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidBackButton
import dev.antigravity.fluidengine.ui.fluid.FluidBarEdgeInset
import dev.antigravity.fluidengine.ui.fluid.FluidBarTitleMotion
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidTopBarActions
import dev.antigravity.fluidengine.ui.fluid.FluidGlassBarRow
import dev.antigravity.fluidengine.ui.fluid.FluidTopBarControls
import dev.antigravity.fluidengine.ui.fluid.FluidTopBarBackground
import dev.antigravity.fluidengine.ui.fluid.NoScrollEdgeShade
import dev.antigravity.fluidengine.ui.fluid.FluidBarShadePublish
import dev.antigravity.fluidengine.ui.fluid.LocalFluidBarShadeSink
import dev.antigravity.fluidengine.ui.fluid.FluidScrollEdgeShade
import dev.antigravity.fluidengine.ui.fluid.LocalFluidScrollEdgeShade
import dev.antigravity.fluidengine.ui.fluid.fluidScrollEdgeInk
import dev.antigravity.fluidengine.ui.fluid.rememberFluidScrollEdgeShade
import dev.antigravity.fluidengine.ui.fluid.FluidTopBarRow
import dev.antigravity.fluidengine.ui.fluid.viewer.ViewerToolbarSubtitle
import dev.antigravity.fluidengine.ui.fluid.viewer.ViewerBoardTopInset
import dev.antigravity.fluidengine.ui.fluid.viewer.LocalViewerSheet
import dev.antigravity.fluidengine.ui.fluid.viewer.viewerSize
import dev.antigravity.fluidengine.ui.fluid.fluidChromeScrollEdge
import dev.antigravity.fluidengine.ui.fluid.fluidTopBarChromeHeight
import dev.antigravity.fluidengine.ui.fluid.rememberFluidTopBarShortening
import dev.antigravity.fluidengine.ui.fluid.FluidInlineBarTitle
import dev.antigravity.fluidengine.ui.fluid.FluidTopBarTitle
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.GlassTint
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassBirthRegion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassQuality
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberCombinedGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberCompactTitleStyle
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.sanitized
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.FluidPhysicsState
import dev.antigravity.fluidengine.ui.fluidphysics.fluidPhysicsSurface
import dev.antigravity.fluidengine.ui.fluidphysics.rememberFluidPhysicsState
import dev.antigravity.fluidengine.ui.glass.field.glassTravelShadowReachDp
import dev.antigravity.fluidengine.ui.page.FluidPageHostState.PageRole
import dev.antigravity.fluidengine.ui.fluid.LocalGlassSharedHost
import dev.antigravity.fluidengine.ui.theme.LocalFluidRouteFront
import dev.antigravity.fluidengine.ui.fluid.fluidLayerFromRest
import dev.antigravity.fluidengine.ui.fluid.fluidScrollEdgeShadeOf
import dev.antigravity.fluidengine.ui.glass.field.GlassProbeGroupReading
import dev.antigravity.fluidengine.ui.glass.field.GlassProbeSamplePhase
import dev.antigravity.fluidengine.ui.glass.field.GlassProbeState
import dev.antigravity.fluidengine.ui.theme.fluidOpaqueThemeBackground
import dev.antigravity.fluidengine.ui.fluid.GlassAdaptiveState
import dev.antigravity.fluidengine.ui.fluid.GlassInk
import dev.antigravity.fluidengine.ui.fluid.GlassInkContent

/**
 * Il contesto catturato conserva gli State dei local dinamici della pagina, incluso il ViewModelStoreOwner.
 * Se lo stesso provider passa da A a B, Compose 1.10 aggiorna lo State precedente (quello di A)
 * con il valore di B. Le due pagine finirebbero nello stesso ViewModelStore durante il push.
 * Solo il provider cambia identità. Contenitore del vetro, memoria dei tasti e uscita della capsula
 * appartengono all'host e proseguono dal fotogramma corrente.
 *
 * R39.1 · PS-04 · Vale per **ogni** contesto consegnato da una pagina, anche dentro `key(page)`: con `FluidTabPages` la
 * pagina dell'host resta la stessa e il contesto passa da una scheda all'altra. Titolo, azioni e campo lo fornivano da
 * soli, e a ogni cambio la scheda che arrivava si ritrovava scritti i local di quella che usciva: era «coperta» mentre si
 * vedeva, e al livello protetto restava senza vetro.
 * La chiave è [owner] (identità stabile della schermata che ha catturato [context]), non [context]: così un cambio di
 * tema o di un `staticCompositionLocalOf` nella stessa pagina aggiorna i locali in posto senza spostare `movableContentOf`
 * (che stacca/riattacca i nodi e rompe il fuoco/i `Modifier.Node` come `TextFieldSizeNode`), mentre al cambio di pagina o
 * scheda cambia chiave e non tocca i `MutableState` dei locali dinamici della pagina precedente.
 */
@Composable
internal fun HostBarPageContext(
  context: CompositionLocalContext,
  owner: Any = context,
  content: @Composable () -> Unit,
) {
  val bar = remember { movableContentOf<@Composable () -> Unit> { draw -> draw() } }
  key(owner) { CompositionLocalProvider(context) { bar(content) } }
}

/**
 * La barra ancorata (3.0, fase 8): **una per host**, sopra le pagine e sotto la chrome dell'app.
 *
 * Le pagine descrivono la loro barra ([FluidPageBarSpec]); questa la disegna e, mentre le pagine si
 * muovono, la fa passare dall'una all'altra leggendo tutto in disegno — nessuna ricomposizione per
 * fotogramma:
 *
 *  - **il vetro** rifrange le due pagine insieme, ognuna dove sta in quel fotogramma (le
 *    registrazioni stanno al loro offset vivo), e l'intensita' passa dall'una all'altra. Lo stesso
 *    impilamento va alla chrome dell'app, cosi' la tab bar non cambia fondale di colpo a meta';
 *  - **il titolo grande** e' contenuto e viaggia con la sua pagina; **quello agganciato** e' chrome:
 *    quello che esce sfuma nella prima meta' e scivola verso l'uscita, quello che arriva compare dal
 *    40% e arriva dallo stesso lato;
 *  - **il tasto indietro** e' uno, mai ricreato: se ce l'hanno tutte e due le pagine sta fermo al
 *    pixel; fra la radice e una figlia nasce (o si spegne) da un seme di un pixel;
 *  - **i tasti di vetro** delle azioni non disegnano il loro vetro mentre la loro forma viaggia: una
 *    superficie sola di Fluid-physics porta i pezzi della pagina che esce su quelli della pagina che
 *    arriva, e le icone si incrociano sopra. Il vetro passa di mano quando la forma parte e quando si
 *    ferma, in un fotogramma solo e senza vuoti ([FluidBarJourney.active], F1B.2). Oltre sei pezzi, o con
 *    un controllo che non e' una capsula di vetro, le icone si incrociano e basta;
 *  - **i controlli restano disponibili**: durante il movimento risponde la cima della pila richiesta;
 *    la pagina uscente continua a disegnarsi senza poter eseguire azioni.
 *
 * **Dalla 4.0 (F4A.3), quando una delle pagine ha dichiarato la sua barra** (`FluidScreen(toolbar = …)`), i tasti non
 * sono più «ancorati alla pagina»: la barra è **una sola, disegnata dal modello** della pagina che le dà i tasti
 * ([fluidPageBarPage]: la cima della pila richiesta), un elemento per `id`, sul piano flottante. Quando quella pagina
 * cambia (push, pop, conferma del gesto indietro, cambio di scheda) la differenza fra i due modelli è un **cambio di
 * stato del suo contenitore**: lo stesso `id` è lo stesso vetro, che resta al suo posto (l'indietro comune fermo al
 * pixel); un'icona diversa si incrocia sfocandosi nel vetro fermo; un'icona uguale non si tocca; un tasto nuovo nasce dal
 * fianco del vicino col collo, o per lente se non ne ha uno; uno che se ne va confluisce o scompare per lente. Il tempo è
 * **quello del piano**, non il progresso della pagina: parte al push (o al rilascio che conferma) e un cambio a metà
 * riparte da dove si trova. Il gesto indietro non tocca i tasti finché non è confermato (D1); l'annullo non fa niente.
 * Il titolo agganciato si scambia sfocandosi, con un passo di 8 dp nel verso della navigazione ([FluidBarTitleSwap]).
 * Un host che non ha mai mostrato una barra dichiarata è quello di prima, identico. Da quando ne mostra una disegna dal
 * modello per sempre: una pagina con le `actions` di sempre porta nel modello solo il suo indietro, e le sue azioni
 * restano nella loro riga come prima ([FluidPageBarTargetMemory.hostModel]).
 */
@Composable
internal fun BoxScope.FluidAnchoredBar(
  state: FluidPageHostState,
  registry: FluidPageBarRegistry,
  lowerKey: Any?,
  upperKey: Any?,
  /** M3b: le pagine dell'host come stanno sullo schermo (vedi `FluidPageHost`), il fondale della barra durante uno zoom. */
  stack: GlassBackdropState? = null,
) {
  val moving = state.isMoving
  val upperSpec = upperKey?.let { registry[it]?.spec }
  val lowerSpec = if (moving) lowerKey?.let { registry[it]?.spec } else null
  // F4A.3: la pagina che dà i tasti alla barra (la cima della pila richiesta), e se la barra si disegna dal modello.
  val barPage = fluidPageBarPage(state.interactionPage, upperKey)
  val barSlot = barPage?.let { registry[it] }
  val barSpec = barSlot?.spec
  val modelMode = fluidPageBarUsesModel(listOf(upperSpec, lowerSpec, barSpec))
  // Ricordate prima di ogni uscita anticipata: la memoria della barra disegnata dal modello e lo scambio del titolo
  // sopravvivono a un fotogramma senza barra.
  val target = remember(state) { FluidPageBarTargetMemory() }
  // L'host disegna dal modello da quando ha visto la prima barra dichiarata, e da lì in poi sempre (vedi
  // [FluidPageBarTargetMemory.hostModel]): un host che non ne ha mai vista una è quello di prima, identico.
  // F6B.10: con un'attività in corso la pillola sta nella barra di ogni pagina, anche di una pagina di sempre: la barra si
  // disegna allora dal modello (una volta per host, come quando arriva la prima barra dichiarata).
  val activityShown = fluidActivityShown()
  val hostModel = target.noteModel(
    modelMode || lowerKey?.let { registry[it]?.spec?.toolbar } != null || activityShown && barSpec != null,
  )
  val registeredDeclaration = target.update(barPage, barSlot != null, barSpec, moving)
  val awaited = fluidPageBarAwaited(barPage, barSlot)
  val withdrawn = barSpec?.minimize?.hidden == true
  val declaration = if (withdrawn) FluidPageBarEmpty else registeredDeclaration
  val swap = remember(state) { FluidBarTitleSwap() }
  val birth = rememberBarBirthRegion(state, if (awaited) null else barSpec != null)
  val finger = remember(state) { FluidBarFingerMorph(state) }
  val followFinger = FluidPageBarDiagnostics.gestureFollowsFinger
  val policy = LocalFluidMotionPolicy.current
  SideEffect {
    // Il titolo agganciato cambia quando cambia la pagina della barra, sul tempo suo; nella variante che segue il dito
    // il titolo lo porta la corsa, e lo scambio arriva già fatto.
    swap.retarget(
      page = barPage,
      step = FluidPageMotion.barTitleStepSign(state.kind, state.direction),
      snap = policy.reducedMotion || (followFinger && state.kind == FluidPageMove.Back),
    )
  }
  FluidBarTitleClock(
    swap, policy.durationScale,
    steady = state.kind == FluidPageMove.Peer && !activityShown &&
      lowerSpec.hasPlainTitle() && upperSpec.hasPlainTitle(),
  )
  // F6B.1, D1: mentre un gesto indietro non è confermato la barra in basso che la shell legge
  // (`FluidChromeController.bottomReplacement`) resta quella della pagina in cima, anche quando il «davanti» del vetro
  // passa di mano a metà uscita. La tenuta finisce quando la pila cambia (conferma) o quando l'annullo si è posato.
  val replacementChrome = LocalFluidChromeController.current
  val replacementHold = remember { Any() }
  LaunchedEffect(replacementChrome, state) {
    val chrome = replacementChrome ?: return@LaunchedEffect
    try {
      snapshotFlow { fluidPageBackUnconfirmed(state) }.collect { chrome.holdBottomReplacement(replacementHold, it) }
    } finally {
      chrome.holdBottomReplacement(replacementHold, false)
    }
  }
  val density = LocalDensity.current
  val minimumTopInset = if (registeredDeclaration?.viewerLayout == true) ViewerBoardTopInset else 0.dp
  // PS-03 (Pampa Sounds, R36): una `FluidAdaptiveNavigation` dentro la pagina della barra, nella forma «tab bar in alto»,
  // occupa una fascia sotto la barra di stato (la capsula). La barra dell'host sta fuori dalla navigazione e non la
  // vedeva: la conta qui, come la conta da sé una FluidScreen fuori da un host. Zero senza navigazione nella pagina.
  val navigationBand = fluidPageBarTopBand(registry, barPage)
  val topChromeBand = LocalFluidTopChromeBand.current + navigationBand
  val statusBar = maxOf(fluidTopChromeInset() + navigationBand, minimumTopInset)
  val hasBar = upperSpec != null || lowerSpec != null
  val barBottomPx = with(density) { (statusBar + FluidScreenDefaults.ControlRowHeight).toPx() }
  SideEffect { state.barBottomPx = if (hasBar) barBottomPx else 0f }
  DisposableEffect(state) { onDispose { state.barBottomPx = 0f } }
  if (!hasBar) return

  // Le pagine che la barra mostra, dalla piu' bassa: il ruolo di ognuna si rilegge in disegno.
  val shown: List<Pair<Any, FluidPageBarSpec>> = buildList {
    if (lowerKey != null && lowerSpec != null) add(lowerKey to lowerSpec)
    if (upperKey != null && upperSpec != null) add(upperKey to upperSpec)
  }
  val shownState = rememberUpdatedState(shown)
  val currentShown by shownState
  // Il ritiro della barra (F4A.4) per ciò che è dell'host: l'indietro, la barra del modello e l'area che riporta in cima
  // (giro di correzione di F4A, B1 e C8). Null se nessuna delle pagine che la barra mostra si ritira: allora non cambia
  // niente, nemmeno l'albero.
  val minimizeReduced = shown.firstNotNullOfOrNull { it.second.minimize }?.reducedMotion
  val hostMinimize = if (minimizeReduced == null) {
    null
  } else {
    remember(state, shownState, minimizeReduced) { FluidPageBarMinimize(state, shownState, minimizeReduced) }
  }
  val barHidden by remember(hostMinimize) { derivedStateOf { hostMinimize?.hidden == true } }

  // Il vetro: le due registrazioni impilate mentre ci si muove, quella della cima a riposo.
  val upperBackdrop = upperSpec?.backdrop
  val lowerBackdrop = lowerSpec?.backdrop
  val combined = if (upperBackdrop != null && lowerBackdrop != null) {
    key(lowerBackdrop, upperBackdrop) { rememberCombinedGlassBackdrop(lowerBackdrop, upperBackdrop) }
  } else {
    null
  }
  // Lo zoom (F5B.3, M3b): la registrazione di una pagina è intera e a piena misura, mentre sullo schermo la pagina sopra
  // sta dentro la sagoma, in scala, con le facce della dissolvenza. Fino a M3 la barra sceglieva fra la pagina sotto da
  // sola e le due impilate, al passaggio della sagoma sotto i controlli (`zoomBelowBar`): con la card sotto la barra
  // («Faro») i tasti mostravano la pagina intera prima che ci fosse (un disco bianco sopra la card blu), e a metà viaggio il
  // fondale cambiava identità, e i vetri che lo seguono ricatturavano a metà della loro comparsa. Per tutto lo zoom la barra
  // rifrange ora le pagine **come stanno sullo schermo** ([stack]): un fondale solo dal primo all'ultimo fotogramma.
  val zoomStack = stack?.takeIf { moving && state.zoom != null && (upperBackdrop != null || lowerBackdrop != null) }
  val barBackdrop = zoomStack ?: combined ?: upperBackdrop ?: lowerBackdrop
  val fallbackContextOwner = remember { Any() }
  if (hostModel) {
    HostBarPageContext(target.context ?: currentCompositionLocalContext, target.contextOwner ?: fallbackContextOwner) {
      if (barSpec?.search?.occupiesBottom != true) {
        FluidBottomBar(
          registeredDeclaration,
          barBackdrop ?: currentGlassBackdrop(),
          hostMinimize,
          Modifier
            .align(Alignment.BottomCenter)
            .semantics {
              isTraversalGroup = true
              traversalIndex = 1f
            },
        )
      }
    }
  }
  val chrome = LocalFluidChromeController.current
  val owner = remember { Any() }
  DisposableEffect(chrome, combined) {
    chrome?.setTransitionBackdrop(owner, combined)
    onDispose { chrome?.setTransitionBackdrop(owner, null) }
  }
  val tint = (upperSpec ?: lowerSpec)?.barTint ?: GlassDefaults.barTint()
  // Letta in disegno: muove l'intensita' fra le due pagine, e per questo fa anche rifare la cattura
  // a ogni fotogramma del movimento (le pagine si spostano sotto un vetro che sta fermo).
  //
  // Dalla 4.0 sotto `Liquid` pesa allo stesso modo il bordo dello scorrimento (F2.5): fra una pagina in cima (niente
  // sotto la barra, zero) e una scorsa (uno) la striscia arriva e se ne va con la pagina, senza scatti, perche'
  // l'intensita' scala sfocatura e velo e non l'alfa di un'immagine.
  //
  // Dal seguito di F2.5 la striscia, mentre le pagine si muovono, non pesa più le due intensità con la corsa: ogni
  // pagina si porta la sua ([anchoredBarSplit]), dove sta in quel fotogramma. Con la corsa, la striscia della pagina che
  // esce in un ritorno si spegneva tutta nei primi fotogrammi (la molla è veloce all'inizio: metà corsa in sei), mentre
  // la pagina era ancora per metà sullo schermo. Qui l'intensità serve al cancello: c'è se una delle due ce l'ha.
  val intensity: () -> Float = remember(state) {
    {
      if (state.isMoving) {
        anchoredBarSplit(state, currentShown, null)?.let { maxOf(it.inside, it.outside) } ?: 0f
      } else {
        val e = state.frontFraction()
        var amount = 0f
        for ((page, spec) in currentShown) {
          amount += anchoredBarPageWeight(state.roleOf(page), e) * spec.glassIntensity.value
        }
        amount.coerceIn(0f, 1f)
      }
    }
  }
  val splitHolder = remember(state) { GlassScrollEdgeSplit() }
  val split: () -> GlassScrollEdgeSplit? = remember(state, splitHolder) {
    { if (state.isMoving) anchoredBarSplit(state, currentShown, splitHolder) else null }
  }
  val barGlass = rememberGlassBackdrop()
  val controlBackdrop = if (barBackdrop != null) {
    key(barBackdrop) { rememberCombinedGlassBackdrop(barBackdrop, barGlass) }
  } else {
    currentGlassBackdrop()
  }
  FluidPageBarBackdropTrace.onBackdrop?.let { trace -> SideEffect { trace(controlBackdrop, moving) } }

  val physics = rememberFluidPhysicsState(FluidForm.Slab(Rect(0f, 0f, 1f, 1f)))
  // Di quanto si allarga in alto e in basso il nodo della superficie che viaggia: fin dove arriva l'ombra di un tasto
  // (la regola della taglia non cresce sotto i 64 dp di lato corto, e i pezzi della barra sono tasti).
  val travelShadowGrowPx = with(density) {
    glassTravelShadowReachDp(GlassDefaults.buttonOptics().sanitized(), gain = 0f).dp.roundToPx()
  }
  val journey = remember(state, physics) { FluidBarJourney(state, physics) }
  journey.blendPx = with(density) { 4.dp.toPx() }
  val backKeys = buildSet {
    if (upperKey != null && upperSpec?.onBack != null) add(upperKey)
    if (lowerKey != null && lowerSpec?.onBack != null) add(lowerKey)
  }
  // M3b: le azioni di sempre (e l'indietro, in un host che non disegna dal modello) stanno sul piano flottante, una riga
  // sola per la pagina della barra ([LegacyPlaneRow]); il viaggio dei pezzi di prima resta per i confronti.
  val legacyPlane = FluidPageBarLegacyRow.onPlane
  SideEffect {
    journey.backKeys = backKeys
    journey.knownPages = shown.mapTo(HashSet()) { it.first }
    // Col modello la barra di prima non viaggia: i tasti li trasforma il piano (F4A.3). Nemmeno con la riga sul piano (M3b).
    journey.enabled = !modelMode && !legacyPlane
    // In un host che usa il modello l'indietro è del modello anche fra due pagine di sempre: la barra di prima porta solo
    // le loro azioni.
    if (hostModel) journey.backKeys = emptySet()
    journey.recompute()
  }
  val shiftPx = with(density) { FluidPageMotion.BarTitleShiftDp.dp.toPx() }
  val stepPx = with(density) { FluidPageMotion.BarTitleStepDp.dp.toPx() }
  // Quanto occupano il tasto indietro e le azioni: il titolo agganciato si ferma prima (3.0.1). Col modello lo dice la
  // misura d'arrivo dei gruppi (F4A.3): il titolo segue il bersaglio, non il vetro in volo.
  // F8.128 (M-122 di Pampa Mail): i controlli sono **della pagina** ([FluidBarPageControls]). Quelli della pagina della
  // barra seguono la misura; quelli di una pagina che non lo è più restano com'erano. Sul telefono, aprendo una mail con
  // la Posta scorsa, il titolo agganciato della Posta (che a riposo non ha posto, il campo largo 320 dp gli prende la
  // riga) prendeva lo spazio della barra della mail, che ha solo la «‹», e affiorava mentre usciva.
  val pageControls = remember(state) { FluidBarPageControls() }
  val barControls = pageControls.ofBar(barPage)
  val insets = remember(pageControls) { FluidBarInsets(barControls) }
  val legacyRows = hostModel && shown.any { it.second.toolbar == null }
  // Fra una pagina dichiarata e una di sempre il vetro di prima sosteneva quello dei gruppi finché la lente nuova era
  // opaca; sul piano (M3b) i due vetri compaiono e se ne vanno dal centro, ognuno nel suo contenitore, senza sostegno.
  val declaredPage = if (legacyRows && modelMode && !legacyPlane) shown.firstOrNull { it.second.toolbar != null }?.first else null
  SideEffect {
    // Prima di ogni misura del fotogramma: la misura della barra nuova va ai controlli della sua pagina. Una pagina che torna
    // a essere della barra ha già i suoi; i numeri in mano sono dell'altra pagina, e la misura nuova arriva col layout.
    val retargeted = insets.retarget(barControls)
    insets.model = hostModel
    insets.legacyRows = legacyRows
    if (!retargeted) insets.push()
    pageControls.keep(listOfNotNull(barPage, lowerKey, upperKey))
  }
  // In un pop upper e' la pagina uscente: non deve conservare i callback della barra.
  val activeSpec = state.interactionPage?.let { registry[it]?.spec }
  val scrollEdge = fluidChromeScrollEdge()
  // R6-C3c (il lampo del gruppo tornando da «Duna» al buio, Tab S9, R10 e R11) · Una decisione per fondale, come prima
  // (fra due pagine nessuna decisione passa all'altra: F7.33f), ma quella del fondale di una **pagina** nasce dall'ultima
  // misura di quella pagina a riposo ([FluidBarShadeMemory]), non senza misura. Alla fine dello zoom il fondale della barra
  // cambia (le pagine come stanno sullo schermo di M3b, poi le due impilate, poi la pagina sotto) e la decisione rinasceva
  // senza misura finché la sonda nuova non leggeva: i tasti della barra sono ospitati da lei (`GlassInkContent(shade.ink)`
  // → `LocalGlassAdaptiveHost`, `within.fill(out)`), e sul tablet la capsula del gruppo e la sua ombra si schiarivano di
  // +32 livelli per ~25 ms, poi tornavano. Tenere viva una sola decisione fra i fondali non va: durante un indietro
  // annullato leggerebbe le due pagine insieme e porterebbe quella lettura alla pagina che torna (le icone di sistema
  // facevano un giro, `F7p33fStatusBarTest`).
  // R38 · MG-16: la memoria del lato della barra si azzera al cambio tema Chiaro <-> Scuro, così nessuna pagina
  // eredita il lato del tema precedente dopo il passaggio.
  val darkTheme = GlassDefaults.isDarkSurface()
  val shadeMemory = remember(state, darkTheme) { FluidBarShadeMemory() }
  val restPage = shown.lastOrNull { it.second.backdrop === barBackdrop }?.first
  // R6-C3d · Quella nata dalla memoria continua da quanta misura mostrava la decisione di prima ([FluidBarShadeMemory.shown]):
  // alla fine dello zoom di «Duna» la decisione della transizione poteva non aver letto, o avere la misura ancora in entrata,
  // e i tasti ospitati cambiavano aspetto nel fotogramma del cambio.
  val seed = if (scrollEdge && restPage != null) shadeMemory.seedOf(restPage) else null
  val betweenPeers = moving && combined != null && combined === barBackdrop && state.kind == FluidPageMove.Peer
  val reading = if (scrollEdge && barBackdrop != null) {
    key(barBackdrop) {
      val next = rememberFluidScrollEdgeShade(barBackdrop, seed = seed, enterFrom = shadeMemory.shown)
      // R39-AG5 · Fra due schede i comandi restano visibili. Solo il fondale impilato
      // nasce dal tono mostrato, senza scrivere nella sonda né nella memoria delle pagine.
      // La prima lettura del nuovo fondale prende il comando con il giro di sempre.
      if (betweenPeers) {
        remember(next, shadeMemory) {
          Snapshot.withoutReadObservation {
            val from = shadeMemory.shown
            if (from != null && from !== next.host) next.host?.adopt(from, continuous = false)
          }
          next
        }
      } else next
    }
  } else {
    NoScrollEdgeShade
  }
  // R39-AG6 · Solo il primo fondale a riposo dello stesso arrivo fra pari. La pagina,
  // il suo fondale o il tema possono cambiare anche mentre si aspetta la lettura.
  val arrival = remember(shadeMemory, upperKey, upperBackdrop) { object { var trip: PeerBarReading? = null } }
  val probe = reading.probe
  val group = probe?.group
  val trip = if (betweenPeers && group != null && upperSpec?.toolbar?.viewerLayout != true && lowerSpec?.toolbar?.viewerLayout != true) {
    // Conserva il calcolo delle tre zone della striscia, anche nelle ricomposizioni.
    remember(probe, state) { PeerBarReading(state, probe, group) }.also { probe.group = it }
  } else null
  // L'ultima lettura fatta con la nuova pagina davanti vale fino alla prima
  // decisione propria. La sonda e le icone di sistema restano quelle della pagina.
  val phase = remember(arrival, reading) {
    if (!moving && restPage != null && seed == null) arrival.trip?.lastPhase else null
  }
  val shade = if (phase != null && reading.host?.appearance?.isMeasured == false) {
    // Con moto ridotto i due strati coincidono e la sonda può leggere solo
    // all'inizio della dissolvenza. In quel caso si copre la sola composizione
    // di ingresso, mai tutta l'attesa se la pagina non risponde.
    val once = if (phase == PeerBarPhase.Crossfade) remember(arrival, reading) { mutableStateOf(true) } else null
    if (once?.value == false) reading else {
      if (once != null) SideEffect { once.value = false }
      val lightVeil = if (darkTheme) fluidOpaqueThemeBackground(false, Color.Unspecified) else Color.Unspecified
      remember(arrival, reading) {
        Snapshot.withoutReadObservation { reading.untilFirstReading(arrival.trip, lightVeil) }
      }
    }
  } else reading
  SideEffect {
    arrival.trip = trip
    shadeMemory.shown = shade.host
  }
  if (restPage != null) shadeMemory.Follow(restPage, reading)
  // F7.33f: la pagina di cui la barra legge la registrazione (il visore a riposo) sa la decisione della barra, per l'ora e
  // le icone di sistema. Fra due pagine (le registrazioni impilate) nessuna: la pagina tiene l'ultima decisione.
  FluidBarShadePublish(shown.lastOrNull { it.second.backdrop === barBackdrop }?.second?.shadeSink, reading)
  FluidPageBarBackdropTrace.onShade?.let { trace -> SideEffect { trace(reading) } }
  // La variante del gesto che segue il dito (interruttore delle prove, spento di serie): solo col modello, solo mentre
  // il dito tiene la pagina, e solo fra due pagine che la barra conosce.
  val fingerLayer = followFinger && modelMode && moving && state.kind == FluidPageMove.Back &&
    upperSpec != null && lowerSpec != null && upperSpec.minimize?.hidden != true && lowerSpec.minimize?.hidden != true

  // PS-03 (R36): la striscia, la riga dei tasti e il titolo agganciato stanno sotto la fascia della navigazione della pagina
  // della barra, come in una FluidScreen fuori dall'host (i campi in alto la trovano già nel contesto della loro pagina).
  CompositionLocalProvider(LocalFluidTopChromeBand provides topChromeBand) {
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .height(fluidTopBarChromeHeight(statusBar, scrollEdge)),
  ) {
    if (barBackdrop != null) {
      // Il bordo dello scorrimento col materiale nuovo, la fascia altrove (F2.5): vedi `FluidTopBarBackground`.
      Box(Modifier.matchParentSize().drawWithContent {
        // Una pagina che si ritira ha già disegnato la striscia sotto il campo. Durante il pop
        // l'altra pagina conserva la sua parte della striscia dell'host, fino al bordo della carta.
        val ownUpper = upperSpec?.minimize != null
        val ownLower = lowerSpec?.minimize != null
        if (!ownUpper && !ownLower) drawContent()
        else if (state.isMoving && ownUpper != ownLower) {
          val (left, right) = state.barCoverage()
          clipRect(left = left, right = right, clipOp = if (ownUpper) ClipOp.Difference else ClipOp.Intersect) {
            this@drawWithContent.drawContent()
          }
        }
      }) {
        FluidTopBarBackground(
          scrollEdge = scrollEdge,
          backdrop = barBackdrop,
          tint = tint,
          intensity = intensity,
          exports = barGlass,
          split = split,
          shade = shade,
          // R38 · P-77: il velo accorciato con la tastiera aperta, come lo chiede la pagina della barra.
          shortening = rememberFluidTopBarShortening(barSpec?.topVeilShortening),
        )
      }
    }
    // Un colore di base sotto il contesto di ogni pagina (3.0.1): una registrazione che non lo dice
    // (una pagina senza `FluidScreen`, un'app senza `Surface` alla radice) ha comunque il testo del fondo,
    // non il nero di `LocalContentColor` fuori da una `Surface`. Chi lo dice vince: il suo contesto sta sopra.
    //
    // La riga dei tasti non prende la qualità ridotta delle transizioni (giro di correzione di F1B.2, riga 16 del
    // tablet): mentre due pagine si muovono `RouteMotionSignals.glassQuality` scende a `ScrollingFloor` (0,25), e la
    // superficie che viaggia catturava a un quarto della risoluzione, con il bordo speculare ridotto. Il filo di un
    // pixel e mezzo, ingrandito quattro volte, era un filo grigio sottile senza la riga chiara: «un altro bordo» per
    // tutto il viaggio, che tornava netto al passaggio ai tasti fermi. Il banco, a qualità piena, non lo vedeva. I
    // tasti sono pochi e piccoli: lo sfondo della barra sotto (`FluidTopBarBackground`) e le pagine restano al minimo.
    CompositionLocalProvider(
      LocalGlassBackdrop provides controlBackdrop,
      // Il titolo segue il lato della striscia (dal seguito di F2.5): vedi `fluidScrollEdgeInk`.
      LocalContentColor provides fluidScrollEdgeInk(MaterialTheme.colorScheme.onBackground, shade),
      LocalFluidCanvasBackdrop provides null,
      LocalFluidGlassQuality provides null,
      // F2.3c: i tasti della barra sono ospitati dalla decisione della barra (vedi `FluidScrollEdgeShade.host`).
      LocalGlassSharedHost provides shade.shared,
    ) {
      // F2.3c: il titolo e i tasti prendono il lato dalla stessa decisione della striscia, col tema del lato.
      GlassInkContent(shade.ink, LocalContentColor.current) {
      val topSearch = barSpec?.search?.takeUnless { it.atBottom }
      FluidTopBarRow(
        minimumTopInset = minimumTopInset,
        // Una barra ritirata o occupata dall'editor lascia il tocco al campo.
        onTapTitle = if (barHidden || topSearch?.takesTop == true) null
        else ({ state.interactionPage?.let { registry[it]?.spec?.onTapTitle }?.invoke() }),
        searchControls = barControls.takeIf { topSearch != null },
      ) {
        if (moving && !modelMode && !legacyPlane) {
          // Fra il vetro della barra e le icone: i pezzi che viaggiano. Composta per tutto il movimento, disegna
          // solo mentre porta il vetro.
          //
          // Chi porta il vetro (F1B.2) è UN segnale, `journey.active`, letto qui IN COMPOSIZIONE come lo leggono i
          // tasti (`glassControlSurface`, che in composizione decide se montare il proprio vetro). Le due letture
          // stanno nella stessa passata di composizione, quindi in ogni fotogramma vedono lo stesso valore: o la
          // superficie o i tasti, mai nessuno dei due, mai tutti e due. Il disegno della superficie legge il valore
          // di questa composizione (`carries`), non lo stato vivo: uno stato cambiato dopo la composizione (in un
          // `SideEffect`, al posizionamento) arriverebbe al disegno della superficie un fotogramma prima che ai
          // tasti. Fino a F1B.1 la superficie spariva con `isMoving` e i tasti riaccendevano il vetro solo alla
          // ricomposizione dopo: un fotogramma senza vetro a ogni arrivo (partenza.md, difetto 1).
          val carrying = journey.active
          val carries by rememberUpdatedState(carrying)
          Box(
            modifier = Modifier
              .matchParentSize()
              // L'ombra della superficie è nel suo corpo (F1B.2), e il layer del vetro è ritagliato sul nodo: la
              // riga è alta poco più dei tasti, quindi il nodo si allarga sopra e sotto di quanto arriva l'ombra di
              // un tasto, perché in viaggio si veda tutta, come quella dei tasti fermi. I pezzi si misurano su
              // questo nodo, quindi stanno dove stavano.
              .layout { measurable, constraints ->
                val grow = travelShadowGrowPx
                val placeable = measurable.measure(
                  Constraints.fixed(constraints.maxWidth, constraints.maxHeight + 2 * grow),
                )
                layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, -grow) }
              }
              .onGloballyPositioned { coordinates ->
                journey.node = coordinates
                journey.recompute()
              }
              // Quando non porta il vetro non disegna niente, nemmeno la cattura: è il cancello di `glassPresence`.
              .drawWithContent { if (carries) drawContent() }
              .fluidPhysicsSurface(
                state = physics,
                backdrop = controlBackdrop,
                tint = GlassDefaults.controlTint(),
                role = GlassRole.Interactive,
                optics = GlassDefaults.buttonOptics(),
                intensity = if (carrying) BarTravelFull else BarTravelOff,
              ),
          )
        }
        if (fingerLayer) {
          BarFingerMorph(
            finger = finger,
            upper = upperSpec!!,
            lower = lowerSpec!!,
            barIsLower = barPage == lowerKey,
            controlBackdrop = controlBackdrop,
            growPx = travelShadowGrowPx,
            shade = shade,
          )
        }
        for ((page, spec) in shown) {
          key(page) {
            BarTitle(
              state = state,
              page = page,
              spec = spec,
              // Una pagina di sempre non dichiara il centro: la pillola che la barra le mette prende comunque il suo titolo.
              activityTakesTitle = hostModel && activityShown && spec.toolbar == null,
              slot = registry[page],
              shiftPx = shiftPx,
              controls = pageControls.of(page),
              shade = shade,
              swap = swap.takeIf { modelMode },
              stepPx = stepPx,
              followsFinger = followFinger,
            )
          }
        }
        if (legacyPlane) {
          LegacyPlaneRow(
            state = state,
            registry = registry,
            barPage = barPage,
            barSpec = barSpec,
            hostModel = hostModel,
            hostMinimize = hostMinimize,
            context = target.context ?: currentCompositionLocalContext,
            contextOwner = target.contextOwner ?: fallbackContextOwner,
            birth = birth,
            controlBackdrop = controlBackdrop,
            shade = shade,
            insets = insets,
          )
        } else Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(modifier = Modifier.onSizeChanged { insets.rowStart(it.width) }) {
            if (!hostModel && backKeys.isNotEmpty()) {
              // L'indietro di sempre si ritira con la barra, come le azioni della pagina (C8).
              Box(
                Modifier
                  .fluidToolbarMinimizeLayer(hostMinimize)
                  .then(if (activeSpec?.onBack == null) Modifier.clearAndSetSemantics { } else Modifier),
              ) {
                BarBackButton(state, journey) { state.interactionPage?.let { registry[it]?.spec?.onBack }?.invoke() }
              }
            } else {
              Spacer(Modifier.width(FluidScreenDefaults.HorizontalPadding))
            }
          }
          Spacer(Modifier.weight(1f))
          Row(modifier = Modifier.onSizeChanged { insets.rowEnd(it.width) }, verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.CenterEnd) {
              // L'azione della destinazione corrente deve vincere anche l'hit test fra due icone.
              for ((page, spec) in shown.sortedBy { it.first == state.interactionPage }) {
                // Col modello qui restano solo le azioni delle pagine con lo slot di sempre (F4A.3), nello stesso
                // posto dell'albero: la stessa composizione prima, durante e dopo il passaggio a una pagina dichiarata.
                if (!hostModel || spec.toolbar == null) {
                  key(page) { BarActions(state, page, spec, controlBackdrop, journey, shade, swap, declaredPage) }
                }
              }
            }
            // Il vetro dell'ultima azione a 16 dp dal bordo (4.0, R6), come in `FluidScreen`.
            Spacer(Modifier.width(FluidBarEdgeInset))
          }
        }
        if (hostModel) {
          HostModelBar(
            declaration = declaration,
            // La pillola entra nella barra della pagina (F6B.10); minima per una pagina di sempre, i cui tasti il modello
            // non misura. Non in una barra ritirata.
            activity = !withdrawn && barSpec != null,
            legacyPage = barSpec?.toolbar == null,
            // L'anellino resta anche a barra ritirata del tutto, quando la barra è vuota (F6B.10).
            ringDeclaration = registeredDeclaration.takeIf { barSpec != null },
            // M-201: finché la pagina nuova non ha detto la sua barra i tasti sono quelli di prima, e il titolo con loro: col
            // titolo di un'altra pagina (o nessuno) la barra si credeva cambiata, e col movimento ridotto le due dissolvenze
            // di fila la lasciavano vuota.
            title = if (awaited) target.title else (barSpec ?: upperSpec)?.title,
            context = target.context ?: currentCompositionLocalContext,
            contextOwner = target.contextOwner ?: fallbackContextOwner,
            birth = birth,
            controlBackdrop = controlBackdrop,
            shade = shade,
            insets = insets,
            hidden = finger::overlay,
            snap = fingerLayer,
            minimize = hostMinimize,
            trailingOpacity = declaredPage?.let { { swap.alpha(it) } },
          )
        }
      }
      }
    }
  }
  }
  // F8.103b · Il campo nella barra in alto ha un contenitore del vetro suo, che posa vetro e contenuto al suo primo passo
  // d'orologio, cioè dal fotogramma dopo quello in cui nasce. Tornando da una scheda senza campo a una col campo (la Posta
  // dalla Chat di Pampa Mail, in verticale) nasceva nel fotogramma in cui la pagina compare, e campo e avatar arrivavano
  // un fotogramma dopo la pagina e la sua striscia. Comporlo in anticipo non si può: la consegna di [FluidTabPages] si
  // decide nella misura, a barra già composta. Così, mentre si vede una scheda senza campo, resta composto e nascosto
  // (misurato e non posato, come le schede nascoste) quello dell'ultima scheda viva che ne ha uno, nello stesso posto della
  // composizione: tornando a lei il suo contenitore ha già vetro e contenuto, e arrivano con la pagina.
  val keptSpec = if (barSpec?.search == null) barSlot?.kept else null
  val searchSpec = keptSpec ?: barSpec
  // F8.128 (M-122 di Pampa Mail) · Il campo in alto è **della sua pagina**, come i tasti del modello. Sul telefono una mail
  // si apre come pagina sopra le zone, nello stesso host: la pagina della barra cambia nel fotogramma del push e il campo
  // della Posta (col ☰, l'avatar e il «!» del sync, che disegna lui) spariva lì, con la lista ancora tutta davanti; tornando,
  // nasceva nel fotogramma del pop e posava il vetro al fotogramma dopo (F8.103b): un fotogramma con la barra vuota. Ora:
  // - la pagina che esce tiene il suo campo **sul tempo della barra** ([FluidBarTitleSwap], come il suo titolo agganciato:
  //   pieno al push, via a due terzi dei 300 ms), senza tocchi e fuori da TalkBack. D1: un gesto indietro non confermato non
  //   cambia la pagina della barra, e il campo della pagina sotto resta spento;
  // - la pagina sotto, coperta, tiene il suo campo **composto e nascosto** come le schede di F8.103b: tornando ha già vetro
  //   e contenuto, e c'è dal primo fotogramma del pop.
  // Solo i campi in alto e chiusi: un campo aperto, nascosto, terrebbe il fuoco e la tastiera (come in F8.103b); uno in basso
  // sta con la barra in basso, che non è di questo passo.
  val overlays = ArrayList<FluidBarSearchOverlay>(3)
  for (page in listOfNotNull(lowerKey, upperKey)) {
    if (page == barPage || overlays.any { it.page == page }) continue
    val slot = registry[page] ?: continue
    val own = slot.spec?.takeIf { it.search?.let(::fluidBarKeepsSearch) == true }
    // M-201: col movimento ridotto lo scambio è in un colpo, e il campo se ne andava un fotogramma prima che i tasti nuovi ci
    // fossero. Finché la pagina nuova non ha detto la sua barra resta quella di prima, campo compreso, com'era.
    val held = policy.reducedMotion && awaited && own != null && page == target.described
    val leaving = !held && moving && own != null && state.roleOf(page) != PageRole.Gone
    val spec = own ?: slot.kept?.takeIf { it.search?.let(::fluidBarKeepsSearch) == true } ?: continue
    overlays += FluidBarSearchOverlay(page, spec, hidden = !leaving && !held, leaving = leaving)
  }
  if (barPage != null && searchSpec?.search != null) {
    overlays += FluidBarSearchOverlay(barPage, searchSpec, hidden = keptSpec != null, leaving = false)
  }
  for (overlay in overlays) {
    // R39.1 · PS-04: chiave per pagina + schermata (senza `movableContentOf` attorno a `BasicTextField`, che su cambio
    // chiave sposterebbe il nodo causando perdita fuoco o crash `TextFieldSizeNode` al cambio tema/locale statico).
    key(overlay.page, overlay.spec.contextOwner) {
      CompositionLocalProvider(overlay.spec.context) {
        val search = overlay.spec.search!!
        // R40-B1 · M-193: parità con `FluidScreen`: ricerca in alto (-0.8) prima di titolo ritirabile (-0.5) e lista (0);
        // ricerca in basso (1) dopo la lista.
        val searchTraversal = if (search.occupiesBottom) 1f else -0.8f
        Box(
          Modifier
            .matchParentSize()
            .semantics {
              isTraversalGroup = true
              traversalIndex = searchTraversal
            },
        ) {
          // M-201: con la chiave il contenitore rinasce a ogni cambio di zona, e nasce col vetro ([rememberBarBirthRegion]).
          CompositionLocalProvider(LocalFluidGlassBirthRegion provides birth) {
            FluidToolbarSearchOverlay(
              search, overlay.spec.toolbar, controlBackdrop, hostMinimize, hidden = overlay.hidden,
              outgoing = if (overlay.leaving) remember(swap, overlay.page) { { swap.alpha(overlay.page) } } else null,
            )
          }
        }
      }
    }
  }
}

/**
 * R39.2 · M-201 · La barra dell'host è un posto **già mostrato** ([FluidGlassBirthRegion]) dal fotogramma dopo la nascita
 * dell'host. A un cambio di zona nasce un contenitore del vetro in piena vista, senza una transizione che lo copra: quello
 * del campo (uno per schermata, dalla chiave della R39.1), o quello dei tasti entrando in una zona senza ricerca. Un
 * contenitore mostra vetro e contenuto dal suo primo passo d'orologio, cioè dal fotogramma dopo: la barra restava vuota per
 * un fotogramma, avatar compreso. Col vetro di nascita di M-147 c'è tutto dal primo. La zona va data **sotto** il contesto
 * della pagina, che ne porta una sua (di solito nessuna). Costa solo alla nascita di un contenitore; da ferma niente.
 *
 * R40 · Fa eccezione la barra che **arriva con la sua pagina** dove prima non ce n'era nessuna (da «Nessuna mail aperta» alla
 * mail): la copre la transizione, e il vetro di nascita costerebbe una cattura per tasto proprio nel fotogramma
 * dell'entrata (M-147). [present]: se la pagina della barra ne ha una; null finché non l'ha ancora detto.
 */
@Composable
private fun rememberBarBirthRegion(state: FluidPageHostState, present: Boolean?): FluidGlassBirthRegion {
  val host = remember(state) { FluidGlassBirthRegion(parent = null) }
  LaunchedEffect(host) {
    withFrameNanos { }
    host.shown = true
  }
  val seen = remember(state) { FluidBarSeen() }
  LaunchedEffect(seen, present) {
    if (present == null) return@LaunchedEffect
    if (present) withFrameNanos { }
    seen.bar = present
  }
  return remember(host, seen) {
    FluidGlassBirthRegion(host, gate = { seen.bar || Snapshot.withoutReadObservation { !state.isMoving } })
  }
}

/** Se la barra dell'host era già in vista nel fotogramma prima. Non è stato: si legge una volta, quando nasce un contenitore. */
private class FluidBarSeen {
  var bar: Boolean = false
}

/** F8.128 · Un campo in alto che la barra dell'host compone: di [page], con la barra [spec]. */
private class FluidBarSearchOverlay(val page: Any, val spec: FluidPageBarSpec, val hidden: Boolean, val leaving: Boolean)

/** F8.128 · Un campo che la barra tiene per una pagina che non è la sua: in alto e chiuso. */
private fun fluidBarKeepsSearch(search: ToolbarSearch): Boolean = !search.occupiesBottom && !search.spec.active

/**
 * C'è un gesto indietro che il rilascio non ha ancora confermato (D1): il dito o il sistema tengono la pagina in cima, o
 * l'annullo la sta riportando al suo posto. La conferma toglie la pagina dalla pila richiesta, e da lì non vale più.
 * Legge stato dell'host, quindi va letta in un `snapshotFlow` o in disegno.
 */
internal fun fluidPageBackUnconfirmed(state: FluidPageHostState): Boolean {
  if (state.kind != FluidPageMove.Back) return false
  val top = state.interactionPage ?: return false
  return top == state.upper
}

/**
 * Il taglio della striscia della barra fra due pagine che si muovono (dal seguito di F2.5): la pagina sopra copre da
 * [FluidPageHostState.upperCoverage] (nelle coordinate della barra, [FluidPageHostState.barCoverage]: F8.87), e lì vale la
 * sua intensità; fuori quella della pagina sotto. Null se non c'è niente da tagliare. Scrive in [into] (riusato a ogni fotogramma), o in uno nuovo.
 */
internal fun anchoredBarSplit(
  state: FluidPageHostState,
  shown: List<Pair<Any, FluidPageBarSpec>>,
  into: GlassScrollEdgeSplit?,
): GlassScrollEdgeSplit? {
  var upper = 0f
  var lower = 0f
  var any = false
  for ((page, spec) in shown) {
    when (state.roleOf(page)) {
      PageRole.Upper -> {
        upper = spec.glassIntensity.value
        any = true
      }
      PageRole.Lower -> {
        lower = spec.glassIntensity.value
        any = true
      }
      PageRole.Gone -> Unit
    }
  }
  if (!any) return null
  val (from, to) = state.barCoverage()
  return anchoredBarSplitOf(from, to, upper, lower, into)
}

/**
 * Il ritaglio di un titolo grande dalla sagoma di uno zoom (F5B.3): dentro per la pagina sopra, fuori per quella sotto.
 * [zoom] è già nelle coordinate di chi disegna ([barTitleZoomClip]).
 */
private inline fun DrawScope.clipZoom(zoom: FluidZoomShape, inside: Boolean, block: DrawScope.() -> Unit) {
  val path = Path().apply { addRoundRect(zoom.toRoundRect()) }
  clipPath(path, if (inside) ClipOp.Intersect else ClipOp.Difference, block)
}

/**
 * La sagoma di uno zoom ([zoom], nelle coordinate dell'host) nelle coordinate del riquadro del titolo, che sta a [origin]
 * nell'host (corr-s4-zoom). Il titolo non sta nell'angolo dell'host: sta nella riga dei controlli, sotto la barra di
 * stato. Ritagliato con la sagoma dell'host, il taglio scendeva dell'altezza della barra di stato: sul Tab S9 il «Zoom»
 * della griglia restava sopra la pagina che si apriva per 27 dp sotto il bordo della sagoma (S4, apertura, fotogrammi
 * 6–8), e al ritorno sopra la pagina che rientrava.
 */
internal fun barTitleZoomClip(zoom: FluidZoomShape, origin: Offset): FluidZoomShape =
  if (origin == Offset.Zero) zoom else zoom.translate(-origin)

/** Dove sta il riquadro [box] nell'host di [state], o zero se uno dei due non è (più) nell'albero. */
private fun barTitleOrigin(state: FluidPageHostState, box: LayoutCoordinates?): Offset {
  val host = state.hostCoordinates?.takeIf { it.isAttached } ?: return Offset.Zero
  val here = box?.takeIf { it.isAttached } ?: return Offset.Zero
  return host.localPositionOf(here, Offset.Zero)
}

/** La parte pura di [anchoredBarSplit]: la pagina sopra copre da [from] a [to] px. */
internal fun anchoredBarSplitOf(
  from: Float,
  to: Float,
  upper: Float,
  lower: Float,
  into: GlassScrollEdgeSplit? = null,
): GlassScrollEdgeSplit {
  val split = into ?: GlassScrollEdgeSplit()
  split.from = from
  split.to = to
  split.inside = upper.coerceIn(0f, 1f)
  split.outside = lower.coerceIn(0f, 1f)
  return split
}

/**
 * Quanto conta l'intensità di una pagina nello sfondo della barra ancorata, a [frontFraction] del movimento: tutta
 * quella di sopra a riposo, tutta quella di sotto quando sta per tornare davanti, in mezzo in proporzione. Le due
 * somme fanno sempre uno, quindi fra una pagina in cima (zero) e una scorsa (uno) lo sfondo va e viene con la pagina,
 * senza salti: era il peso della fascia, ed è quello del bordo dello scorrimento (F2.5).
 */
internal fun anchoredBarPageWeight(role: PageRole, frontFraction: Float): Float = when (role) {
  PageRole.Upper -> 1f - frontFraction
  PageRole.Lower -> frontFraction
  PageRole.Gone -> 0f
}

/**
 * Il titolo di una pagina nella barra, con il suo moto e, per quella sotto, la parte che si vede.
 *
 * Con il modello ([swap] non null, F4A.3) il titolo **agganciato** non segue più la corsa della pagina: si scambia
 * sfocandosi sul tempo suo quando cambia la pagina della barra, con un passo di [stepPx] nel verso della navigazione
 * (R7 26, A9); la sfocatura vale quanto il titolo è agganciato (il titolo grande è contenuto e viaggia nitido con la sua
 * pagina, R7 27). Nella variante che segue il dito, mentre il dito tiene la pagina, torna il moto legato alla corsa.
 * Una barra dichiarata senza titolo (`FluidToolbarTitleMode.None`, o un elemento al centro) non ne disegna.
 */
@Composable
private fun BoxScope.BarTitle(
  state: FluidPageHostState,
  page: Any,
  spec: FluidPageBarSpec,
  shiftPx: Float,
  controls: FluidTopBarControls,
  shade: FluidScrollEdgeShade,
  swap: FluidBarTitleSwap?,
  stepPx: Float,
  followsFinger: Boolean,
  activityTakesTitle: Boolean = false,
  /** E-105 · Il posto della pagina nell'host, dove la barra scrive se ha ceduto il titolo agganciato ([FluidPageBarSlot.titleCeded]). */
  slot: FluidPageBarSlot? = null,
) {
  val toolbar = spec.toolbar
  // F6B.1: quando il centro si occupa (il conteggio di una selezione) il titolo agganciato esce sfocandosi invece di
  // sparire in un fotogramma, e torna allo stesso modo; resta composto finché non è uscito del tutto. F6B.10: così anche
  // per la pillola di attività, che sta al posto del titolo.
  val principal = fluidBarTitleCeded(toolbar, activityTakesTitle)
  // E-105 (R36): la pagina lo sa. Il suo titolo grande resta lui, visibile, finché la barra non ha la copia agganciata:
  // senza `toolbar { }` la pagina non poteva dedurlo dalla sua dichiarazione (non ne ha una), e con la pillola di attività
  // al centro le due copie del titolo grande andavano a zero insieme. Dopo la composizione e prima del disegno dello stesso
  // fotogramma, che è dove il titolo grande lo legge.
  if (slot != null) {
    SideEffect { if (slot.titleCeded != principal) slot.titleCeded = principal }
    DisposableEffect(slot) { onDispose { slot.titleCeded = false } }
  }
  val handoff = rememberFluidTitleHandoff(hidden = principal)
  val titleGone by remember(handoff) { derivedStateOf { handoff.value >= 1f } }
  // F6B.10, terzo giro: mentre cede il posto il titolo sta sopra i vetri della barra ([rememberFluidTitleAboveBar]).
  val handingOff = rememberFluidTitleAboveBar(handoff, hidden = principal)
  if (toolbar != null && (toolbar.titleMode == FluidToolbarTitleMode.None || (principal && titleGone))) return
  // Il moto legato alla corsa vale per le pagine di sempre e, nella variante delle prove, mentre il dito tiene la pagina.
  val byTravel: () -> Boolean = remember(state, swap, followsFinger) {
    { swap == null || (followsFinger && state.kind == FluidPageMove.Back) }
  }
  val motion = remember(state, page, shiftPx, swap, stepPx, byTravel) {
    FluidBarTitleMotion(
      pageX = { state.pageOffsetX(state.roleOf(page)) + state.headingCompensation(page) },
      pageScale = { state.pageScale(state.roleOf(page)) },
      pageCenter = { Offset(state.width / 2f, state.height / 2f) },
      chromeX = { if (byTravel()) barTitleChrome(state, page, shiftPx).second else swap!!.step(page) * stepPx },
      chromeAlpha = { if (byTravel()) barTitleChrome(state, page, shiftPx).first else swap!!.alpha(page) },
      pageY = { state.pageOffsetY(state.roleOf(page)) },
    )
  }
  val glyphPx = with(LocalDensity.current) { spec.compactStyle.fontSize.toPx() }
  // Il riquadro del titolo, per riportarci la sagoma dello zoom (che è nelle coordinate dell'host): vedi [barTitleZoomClip].
  val box = remember { arrayOfNulls<LayoutCoordinates>(1) }
  // Il titolo grande cade sotto la riga alta 46 dp. Il filtro richiede un layer grande
  // quanto la sagoma, nelle sue coordinate, altrimenti il RenderEffect taglia il titolo.
  val zoomLayer = if (state.zoom != null && state.upper == page && state.zoomCrossfade) rememberGraphicsLayer() else null
  HostBarPageContext(spec.context, spec.contextOwner) {
    // Il titolo segue il lato della striscia della barra anche col contesto della pagina (dal seguito di F2.5).
    CompositionLocalProvider(LocalContentColor provides fluidScrollEdgeInk(LocalContentColor.current, shade)) {
    // F6B.11: il titolo che diventa selettore, nella barra dell'host. Risponde la pagina in cima, agganciata (col titolo
    // grande in vista apre quello, nella pagina).
    val selector = rememberFluidTitleSelector(toolbar?.titleSelector, spec.title, spec.compactStyle)
    val docked by remember(spec.collapseProgress, toolbar?.titleMode) {
      derivedStateOf { toolbar?.titleMode != FluidToolbarTitleMode.Large || spec.collapseProgress.value >= 0.5f }
    }
    Box(
      modifier = Modifier
        .matchParentSize()
        .zIndex(if (handingOff) 1f else 0f)
        .onGloballyPositioned { box[0] = it }
        // F2.3c: il titolo svanisce e risale con l'inchiostro della barra quando la barra cambia lato.
        .graphicsLayer {
          val progress = spec.collapseProgress.value
          fluidLayerFromRest() // E-155: dopo lo stato derivato, o qui resta la trasformazione del titolo che sta dentro.
          alpha = shade.fade()
          // F4A.3: la sfocatura dello scambio, quanto il titolo è agganciato (è chrome solo lì).
          val sigmaPx = if (swap == null || byTravel() || !FluidBarTitleBlur) {
            0f
          } else {
            swap.blur(page) * glyphPx * smoothStep(progress.coerceIn(0f, 1f))
          }
          renderEffect = if (sigmaPx > 0.05f) {
            val radius = glassContentBlurRadiusPx(sigmaPx)
            BlurEffect(radius, radius, TileMode.Decal)
          } else {
            null
          }
          // Il titolo che lascia il centro al conteggio (F6B.1); a riposo non tocca niente.
          // E-105 (R36, review): finché questa copia è il titolo grande (trasformata sulla sua ancora, non ancora
          // agganciata) non esce sfocandosi e non rientra: il titolo grande lo disegna la sua copia nella lista
          // (`FluidLargeTitle.standsAlone`), che compare nello stesso fotogramma in cui questa si toglie, e al ritorno il
          // contrario. Le due copie stanno sullo stesso punto. Agganciata, lo scambio sfocato di F6B.1. Come la barra a sé
          // (`FluidToolbarTopRow`).
          val largeCopy = fluidBarTitleLargeCopyAlpha(principal, spec.morphState != null, progress)
          if (largeCopy != null) alpha *= largeCopy else fluidTitleHandoffLayer(handoff.value, glyphPx)
        }
        .drawWithContent {
          when (state.roleOf(page)) {
            PageRole.Gone -> Unit
            // Nello zoom (F5B.3) il titolo grande della pagina sopra si vede solo dentro la sua sagoma, e se ne va con la
            // sua pagina, sulla stessa curva (corr-s4-zoom e F6B.5b).
            PageRole.Upper -> state.zoomShape()?.let { zoom ->
              val shape = barTitleZoomClip(zoom, barTitleOrigin(state, box[0]))
              val look = if (zoomLayer != null) state.zoomFaces() else null
              clipZoom(shape, inside = true) {
                if (zoomLayer == null || look == null || look.pageAlpha >= 1f) {
                  this@drawWithContent.drawContent()
                } else if (look.pageAlpha > 0f) {
                  val bounds = shape.bounds
                  val scaledDensity = density * state.pageScale(PageRole.Upper)
                  zoomLayer.record(size = IntSize(ceil(bounds.width).toInt(), ceil(bounds.height).toInt())) {
                    translate(-bounds.left, -bounds.top) { this@drawWithContent.drawContent() }
                  }
                  zoomLayer.alpha = look.pageAlpha
                  zoomLayer.renderEffect = look.pageBlurEffect(scaledDensity)
                  translate(bounds.left, bounds.top + look.riseDp * scaledDensity) { drawLayer(zoomLayer) }
                }
              }
            } ?: drawContent()
            // Il titolo grande della pagina sotto e' suo contenuto: dove la pagina sopra la copre, lo copre anche
            // lui. Col modello il titolo agganciato invece e' della barra (F4A.3): non si taglia con la pagina.
            PageRole.Lower -> if (state.kind != FluidPageMove.None &&
              (byTravel() || smoothStep(spec.collapseProgress.value.coerceIn(0f, 1f)) < 0.5f)
            ) {
              // La barra sta sopra tutte e due, quindi il taglio lo fa qui.
              val zoom = state.zoomShape()
              val (left, right) = state.barCoverage()
              val far = size.width * 4f + size.height * 4f
              if (zoom != null) {
                // Nello zoom la pagina sopra copre un riquadro, non una striscia (F5B.3).
                clipZoom(barTitleZoomClip(zoom, barTitleOrigin(state, box[0])), inside = false) {
                  this@drawWithContent.drawContent()
                }
              } else if (left > 0.5f) {
                clipRect(left = -far, top = -far, right = left, bottom = far) {
                  this@drawWithContent.drawContent()
                }
              } else {
                clipRect(left = right, top = -far, right = far, bottom = far) {
                  this@drawWithContent.drawContent()
                }
              }
            } else if (state.kind != FluidPageMove.None) {
              drawContent()
            }
          }
        },
    ) {
      val inlineEnhanced = spec.toolbar?.titleMode == FluidToolbarTitleMode.Inline &&
        ((spec.toolbar.inlineSubtitle && spec.subtitle != null) || spec.toolbar.titleIcon != null)
      if (inlineEnhanced) {
        FluidInlineBarTitle(
          title = spec.title,
          subtitle = spec.subtitle.takeIf { spec.toolbar?.inlineSubtitle == true },
          icon = spec.toolbar?.titleIcon,
          compactStyle = spec.compactStyle,
          fontScale = spec.fontScale,
          controls = controls,
          motion = motion,
          reducedMotion = spec.reducedMotion,
          selector = selector,
          selectorEnabled = docked && state.interactionPage == page,
        )
      } else {
        val titleContent: @Composable () -> Unit = { FluidTopBarTitle(
          title = spec.title,
          collapseProgress = spec.collapseProgress,
          activeFacet = spec.activeFacet,
          morphState = spec.morphState,
          compactStyle = spec.compactStyle,
          contentTranslation = spec.contentTranslation,
          fontScale = spec.fontScale,
          reducedMotion = spec.reducedMotion,
          motion = motion,
          controls = controls,
          selector = selector,
          selectorEnabled = docked && state.interactionPage == page,
        ) }
        val subtitle = spec.subtitle
        if (subtitle == null) {
          titleContent()
        } else {
          Box(Modifier.fillMaxSize().padding(bottom = FluidToolbarDefaults.SubtitleLift)) { titleContent() }
          Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
              .layout { measurable, constraints ->
                val needed = maxOf(controls.startPx, controls.endPx) + FluidMetrics.GlassSpacing.roundToPx()
                val inset = maxOf(FluidScreenDefaults.CompactTitleInset.roundToPx(), needed)
                  .coerceAtMost(constraints.maxWidth / 2)
                val placeable = measurable.measure(constraints.offset(horizontal = -inset * 2))
                layout(constraints.maxWidth, placeable.height) { placeable.place(inset, 0) }
              }
              .graphicsLayer {
                val progress = spec.collapseProgress.value
                fluidLayerFromRest() // E-155: dopo lo stato derivato.
                alpha = smoothStep(progress.coerceIn(0f, 1f)) * motion.chromeAlpha()
                translationX = motion.chromeX()
              },
            contentAlignment = Alignment.Center,
          ) {
            if (spec.toolbar?.viewerLayout == true) ViewerToolbarSubtitle(spec.toolbar, subtitle)
            else Text(subtitle, style = MaterialTheme.typography.bodySmall,
              color = LocalContentColor.current.copy(alpha = FluidToolbarDefaults.SubtitleInk),
              maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
  }
    }
}

/**
 * F6B.1, F6B.10, E-105 · Se la barra dell'host **cede il titolo agganciato** di una pagina: al centro c'è un elemento
 * `Principal` della barra dichiarata [toolbar] (il conteggio di una selezione), o la pillola di attività che l'host mette
 * al posto del titolo di una pagina senza `toolbar { }` ([activityTakesTitle]). La stessa regola decide il titolo agganciato
 * che esce ([BarTitle]) e il titolo grande della pagina che resta ([FluidPageBarSlot.titleCeded]). Pura.
 */
internal fun fluidBarTitleCeded(toolbar: FluidToolbarDeclaration?, activityTakesTitle: Boolean): Boolean =
  toolbar?.hasPrincipal == true || activityTakesTitle

/**
 * E-105 (R36, review) · L'alfa della copia della barra del titolo **mentre è il titolo grande** (c'è la trasformazione,
 * [morphs], e il titolo non è ancora agganciato, [collapseProgress] < 1): zero se il titolo è ceduto ([ceded]), pieno se
 * no, nello stesso fotogramma in cui il titolo grande nella lista si mostra o si toglie (`FluidLargeTitle.standsAlone`).
 * Null quando la copia è agganciata: allora vale lo scambio sfocato di F6B.1 (`fluidTitleHandoffLayer`). Pura.
 */
internal fun fluidBarTitleLargeCopyAlpha(ceded: Boolean, morphs: Boolean, collapseProgress: Float): Float? =
  if (morphs && collapseProgress < 1f) (if (ceded) 0f else 1f) else null

/** La sfocatura c'è da Android 12 (`RenderEffect`); sotto resta la dissolvenza col passo. */
private val FluidBarTitleBlur: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** (alpha, traslazione x) del titolo agganciato di [page] in questo fotogramma. */
private fun barTitleChrome(state: FluidPageHostState, page: Any, shiftPx: Float): Pair<Float, Float> {
  val role = state.roleOf(page)
  if (role == PageRole.Gone) return 0f to 0f
  if (state.kind == FluidPageMove.None) return (if (role == PageRole.Upper) 1f else 0f) to 0f
  val forward = state.kind == FluidPageMove.Push || state.kind == FluidPageMove.Peer
  val direction = if (state.kind == FluidPageMove.Peer) state.peerDirection else state.direction
  return FluidPageMotion.barTitleFrame(state.frontFraction(), role == PageRole.Upper, forward, shiftPx, direction)
}

/** Le azioni di una pagina, nel contesto della pagina, iscritte al viaggio dei pezzi. */
@Composable
private fun BarActions(
  state: FluidPageHostState,
  page: Any,
  spec: FluidPageBarSpec,
  controlBackdrop: GlassBackdropState,
  journey: FluidBarJourney,
  shade: FluidScrollEdgeShade,
  swap: FluidBarTitleSwap,
  declaredPage: Any?,
) {
  val sink = remember(journey, page) {
    FluidBarPieceSink(suppressed = { journey.active }, onChanged = journey::recompute)
  }
  val mixedInk = if (declaredPage == null) Modifier else mixedActionInk(sink, swap, page)
  DisposableEffect(journey, page, sink) {
    journey.sinks[page] = sink
    journey.recompute()
    onDispose {
      if (journey.sinks[page] === sink) journey.sinks.remove(page)
      journey.recompute()
    }
  }
  HostBarPageContext(spec.context, spec.contextOwner) {
    CompositionLocalProvider(
      LocalGlassBackdrop provides controlBackdrop,
      LocalFluidBarPieceSink provides sink,
      // Il lato della striscia della barra, dopo il contesto della pagina (dal seguito di F2.5): vedi `fluidBarInk`.
      LocalFluidScrollEdgeShade provides shade,
      // F2.3c: i tasti della barra sono ospitati dalla decisione della barra.
      LocalGlassSharedHost provides shade.shared,
      // Il contesto della pagina porta il suo canvas: nella barra un controllo sta sul vetro della barra.
      LocalFluidCanvasBackdrop provides null,
      // E la sua qualità, che scende mentre le pagine si muovono: i tasti della barra restano a qualità piena come la
      // superficie che viaggia (vedi `FluidPageAnchoredBar`). Un tasto che nasce durante la transizione (il primo push
      // e il primo ritorno dopo l'avvio, i tasti di C) si disegnava a 0,25 e non si ridisegnava fino a pagina posata:
      // a +650…+720 ms il filo, la riga chiara e l'ombra comparivano a scatto (riga 18 del tablet).
      LocalFluidGlassQuality provides null,
    ) {
      FluidTopBarActions(
        actions = spec.actions,
        modifier = Modifier
          .then(if (page != state.interactionPage) Modifier.clearAndSetSemantics { } else Modifier)
          .pointerInput(state, page) {
            awaitPointerEventScope {
              while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (page != state.interactionPage) event.changes.forEach { it.consume() }
              }
            }
          }
          .graphicsLayer {
            val m = FluidPageMotion.barMorph(state.frontFraction())
            if (declaredPage != null) {
              // Il vetro di prima sostiene quello dei gruppi finché la nuova lente è opaca.
              val coverage = swap.alpha(declaredPage)
              alpha = legacyMaterialAlpha(coverage)
            } else {
              alpha = when (state.roleOf(page)) {
                PageRole.Upper -> if (state.isMoving) FluidPageMotion.barIconAlpha(m, ofLower = false) else 1f
                PageRole.Lower -> if (state.isMoving) FluidPageMotion.barIconAlpha(m, ofLower = true) else 0f
                PageRole.Gone -> 0f
              }
            }
          }.then(mixedInk),
      )
    }
  }
}

/**
 * M3b · La riga dei tasti di una pagina di sempre (`FluidScreen(actions = …)`, `FluidPageChrome(actions = …)`) dentro
 * un host, **sul piano flottante** ([FluidGlassBarRow]): il tasto indietro (se l'host non disegna dal modello, che ha già
 * il suo) e le azioni della **pagina della barra** ([fluidPageBarPage]), nel contesto di quella pagina come la barra del
 * modello ([HostBarPageContext]: il contenitore resta lo stesso quando la pagina cambia).
 *
 * Fino a M3 qui c'erano le righe delle due pagine incrociate in dissolvenza col progresso del dito e il loro vetro portato
 * da una superficie sola di Fluid-physics, coi semi di un pixel dell'engine 3 per chi non aveva un compagno: sul tablet
 * i tasti nascevano e morivano da un puntino, anche l'indietro toccato. La scelta di Alessio del 28/11 vale **in tutte le
 * barre**, e qui arriva col contenitore della barra dichiarata: cambiare pagina è cambiare i pezzi del contenitore, sul
 * tempo del piano. Chi compare cresce dal centro, chi se ne va da solo va verso il centro e svanisce, il tasto toccato che
 * se ne va esce come il «play»; l'indietro comune a due pagine resta fermo, e l'azione all'estremo di una pagina è lo
 * stesso vetro di quella all'estremo dell'altra (l'icona si incrocia sfocandosi). Il gesto indietro non tocca i tasti
 * finché non è confermato (D1), come nella barra del modello.
 */
@Composable
private fun LegacyPlaneRow(
  state: FluidPageHostState,
  registry: FluidPageBarRegistry,
  barPage: Any?,
  barSpec: FluidPageBarSpec?,
  hostModel: Boolean,
  hostMinimize: FluidPageBarMinimize?,
  context: CompositionLocalContext,
  contextOwner: Any,
  birth: FluidGlassBirthRegion,
  controlBackdrop: GlassBackdropState,
  shade: FluidScrollEdgeShade,
  insets: FluidBarInsets,
) {
  HostBarPageContext(context, contextOwner) {
    CompositionLocalProvider(
      LocalFluidGlassBirthRegion provides birth,
      LocalGlassBackdrop provides controlBackdrop,
      // L'inchiostro della striscia della barra, dopo il contesto della pagina (come la barra del modello).
      LocalContentColor provides fluidScrollEdgeInk(LocalContentColor.current, shade),
      LocalFluidScrollEdgeShade provides shade,
      LocalGlassSharedHost provides shade.shared,
      LocalFluidCanvasBackdrop provides null,
      // I tasti della barra restano a qualità piena mentre le pagine si muovono (vedi `BarActions`).
      LocalFluidGlassQuality provides null,
    ) {
      // Il ritiro dell'host (C8) su tutta la riga, contenitore compreso: vetro e icone salgono e svaniscono insieme.
      FluidGlassBarRow(Modifier.fillMaxWidth().fluidToolbarMinimizeLayer(hostMinimize)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(modifier = Modifier.onSizeChanged { insets.rowStart(it.width) }) {
            if (!hostModel && barSpec?.onBack != null) {
              FluidBackButton { state.interactionPage?.let { registry[it]?.spec?.onBack }?.invoke() }
            } else {
              Spacer(Modifier.width(FluidScreenDefaults.HorizontalPadding))
            }
          }
          Spacer(Modifier.weight(1f))
          Row(modifier = Modifier.onSizeChanged { insets.rowEnd(it.width) }, verticalAlignment = Alignment.CenterVertically) {
            if (barPage != null && barSpec != null && (!hostModel || barSpec.toolbar == null)) {
              key(barPage) { FluidTopBarActions(barSpec.actions) }
            }
            // Il vetro dell'ultima azione a 16 dp dal bordo (4.0, R6), come in `FluidScreen`.
            Spacer(Modifier.width(FluidBarEdgeInset))
          }
        }
      }
    }
  }
}

/** Il materiale uscente sostiene il tondo durante l'ingresso del gruppo dichiarato. */
internal fun legacyMaterialAlpha(modelAlpha: Float): Float = 1f - modelAlpha * modelAlpha

/** La sfocatura interessa la faccia del controllo. Il bordo e l'ombra continuano a leggere il vetro vivo. */
@Composable
private fun mixedActionInk(sink: FluidBarPieceSink, swap: FluidBarTitleSwap, page: Any): Modifier {
  val layer = rememberGraphicsLayer()
  val faces = remember { Path() }
  var row by remember { mutableStateOf<LayoutCoordinates?>(null) }
  return Modifier.onGloballyPositioned { row = it }.drawWithContent {
    val radius = glassContentBlurRadiusPx(swap.blur(page) * FluidMetrics.BarIconSize.toPx())
    val origin = row
    if (!FluidBarTitleBlur || radius <= .05f || origin == null || !origin.isAttached) {
      drawContent()
      return@drawWithContent
    }
    faces.reset()
    for (piece in sink.pieces) {
      val coordinates = piece.coordinates?.takeIf { it.isAttached } ?: continue
      val bounds = origin.localBoundingBoxOf(coordinates, clipBounds = false)
      faces.addOval(mixedActionFace(bounds, FluidMetrics.BarIconSize.toPx()))
    }
    layer.renderEffect = BlurEffect(radius, radius, TileMode.Decal)
    layer.record { this@drawWithContent.drawContent() }
    if (faces.isEmpty) drawLayer(layer) else {
      clipPath(faces, ClipOp.Difference) { this@drawWithContent.drawContent() }
      clipPath(faces) { drawLayer(layer) }
    }
  }
}

/** La mezza corona tra faccia e orlo sostiene la lente mentre l'inchiostro cambia. */
internal fun mixedActionFace(lens: Rect, iconPx: Float): Rect =
  lens.deflate((lens.minDimension - iconPx).coerceAtLeast(0f) / 4f)

/** Il tasto indietro della barra: uno per host, composto finche' una delle due pagine ce l'ha. */
@Composable
private fun BarBackButton(state: FluidPageHostState, journey: FluidBarJourney, onBack: () -> Unit) {
  val sink = remember(journey) {
    FluidBarPieceSink(suppressed = { journey.active && journey.backInJourney }, onChanged = journey::recompute)
  }
  DisposableEffect(journey, sink) {
    journey.backSink = sink
    journey.recompute()
    onDispose {
      if (journey.backSink === sink) journey.backSink = null
      journey.recompute()
    }
  }
  CompositionLocalProvider(LocalFluidBarPieceSink provides sink) {
    Box(
      modifier = Modifier.graphicsLayer {
        // Una pagina che la barra non ha ancora composto vale come l'altra (vedi `FluidBarJourney.known`): fra B e C la
        // freccia non si spegne per un fotogramma.
        val upperKnown = journey.known(state.upper)
        val lowerKnown = journey.known(state.lower)
        val upperHas = if (upperKnown || !lowerKnown) journey.hasBack(state.upper) else journey.hasBack(state.lower)
        val lowerHas = if (lowerKnown || !upperKnown) journey.hasBack(state.lower) else journey.hasBack(state.upper)
        val m = FluidPageMotion.barMorph(state.frontFraction())
        alpha = when {
          // Tutte e due lo hanno: fermo al pixel, sempre intero.
          upperHas && lowerHas -> 1f
          upperHas -> if (state.isMoving) FluidPageMotion.barIconAlpha(m, ofLower = false) else 1f
          lowerHas -> if (state.isMoving) FluidPageMotion.barIconAlpha(m, ofLower = true) else 0f
          else -> 0f
        }
      },
    ) {
      FluidBackButton(onBack)
    }
  }
}

/**
 * Il viaggio dei pezzi di vetro della barra fra due pagine: raccoglie dove stanno le lenti dei tasti
 * delle due pagine (e quella del tasto indietro, se c'e' da una parte sola), le accoppia
 * ([FluidPageMotion.barPieceJourney], i semi per chi resta solo) e guida la superficie di
 * Fluid-physics col progresso del dito ([FluidPageMotion.barMorph]).
 */
@Stable
internal class FluidBarJourney(
  private val state: FluidPageHostState,
  private val physics: FluidPhysicsState,
) {
  var node: LayoutCoordinates? = null
  val sinks = HashMap<Any, FluidBarPieceSink>()
  var backSink: FluidBarPieceSink? = null
  var backKeys: Set<Any> = emptySet()

  /**
   * Le pagine di cui la barra ha già composto la registrazione (quelle che la sua composizione ha mostrato), scritte col
   * `SideEffect` insieme a [backKeys]. Vedi [backInJourney].
   */
  var knownPages: Set<Any> = emptySet()
  var blendPx: Float = 0f

  /** Falso quando la barra si disegna dal modello (F4A.3): i tasti li trasforma il piano, e questa non viaggia. */
  var enabled: Boolean = true

  /**
   * Se i pezzi delle due pagine sono raccolti e la superficie fisica è guidata fra loro. Lo scrive [recompute], che
   * gira dopo la composizione (nel `SideEffect` della barra e al posizionamento della superficie): da solo non
   * decide niente, entra in [active].
   */
  private var ready by mutableStateOf(false)

  /**
   * Se la superficie fisica porta il vetro dei tasti in questo fotogramma (F1B.2): i pezzi sono pronti, le pagine si
   * muovono e la forma è fra i due capi ([FluidPageMotion.barJourneyCarries]). I tasti tolgono allora solo il
   * proprio materiale, e lo rimettono quando la forma arriva.
   *
   * È **il** segnale del passaggio di consegne: lo leggono in composizione la superficie (se disegnare) e i tasti
   * (se montare il proprio vetro), nella stessa passata. È uno stato derivato: si ricalcola quando la pagina si
   * muove, ma chi lo legge si ricompone solo quando il valore cambia, cioè due volte per viaggio.
   */
  private val carrying = derivedStateOf {
    ready && state.isMoving && FluidPageMotion.barJourneyCarries(FluidPageMotion.barMorph(state.frontFraction()))
  }

  val active: Boolean get() = carrying.value

  /** Il tasto indietro viaggia solo se ce l'ha una pagina sola: se ce l'hanno tutte e due sta fermo. */
  val backInJourney: Boolean
    get() = known(state.upper) && known(state.lower) && hasBack(state.upper) != hasBack(state.lower)

  /**
   * Il tasto indietro viaggia solo fra due pagine che la barra ha già composto (giro di correzione unico di F1B, rilievo 1
   * del critico D). La pila nuova arriva allo stato (`onStack`, nel `SideEffect` dell'host) dopo la composizione: per un
   * fotogramma la cima è una pagina che la barra non ha ancora visto, e [backKeys] non la contiene. Fra B e C, che hanno
   * tutte e due l'indietro, sembrava allora che l'indietro l'avesse una sola: col primo fotogramma del push lungo (la
   * pagina C si compone, ~175 ms) la forma era già in viaggio, il tasto spegneva il suo vetro per una composizione e,
   * rimontandolo, restava senza disco per 84–108 ms (sul tablet, 4 su 4 nei due temi). Una pagina non ancora composta non
   * dice ancora niente: il tasto resta dov'è finché le due pagine non sono note.
   */
  fun known(page: Any?): Boolean = page == null || page in knownPages

  fun hasBack(page: Any?): Boolean = page != null && page in backKeys

  fun recompute() {
    val node = node?.takeIf { it.isAttached }
    if (node == null || !state.isMoving || !enabled) {
      ready = false
      return
    }
    val from = ArrayList<Rect>()
    val to = ArrayList<Rect>()
    val upper = state.upper
    val lower = state.lower
    if (!collect(upper?.let(sinks::get), node, from) || !collect(lower?.let(sinks::get), node, to)) {
      ready = false
      return
    }
    if (backInJourney) {
      val back = ArrayList<Rect>()
      if (!collect(backSink, node, back) || back.isEmpty()) {
        ready = false
        return
      }
      if (hasBack(upper)) from += back.first() else to += back.first()
    }
    val pairs = FluidPageMotion.barPieceJourney(from, to, node.size.width.toFloat())
    if (pairs == null) {
      ready = false
      return
    }
    physics.driveExternally(
      from = formOf(pairs.map { it.first }),
      to = formOf(pairs.map { it.second }),
      progress = { FluidPageMotion.barMorph(state.frontFraction()) },
    )
    ready = true
  }

  private fun collect(sink: FluidBarPieceSink?, node: LayoutCoordinates, out: MutableList<Rect>): Boolean {
    sink ?: return true
    for (piece in sink.pieces) {
      // Un controllo che non e' una capsula di vetro: il campo fuso non lo sa disegnare uguale.
      if (!piece.capsule) return false
      val coordinates = piece.coordinates?.takeIf { it.isAttached } ?: continue
      out += node.localBoundingBoxOf(coordinates, clipBounds = false)
    }
    return true
  }

  private fun formOf(rects: List<Rect>): FluidForm {
    val slabs = rects.map { FluidForm.Slab(it, FluidCornerRadii.all(it.minDimension / 2f)) }
    // Un raccordo piccolo di proposito: ai due capi i pezzi devono essere i tasti, separati come a
    // riposo, e due lenti a pochi dp l'una dall'altra con il raggio di serie si fonderebbero.
    return slabs.singleOrNull() ?: FluidForm.Group(slabs, blendRadius = blendPx)
  }
}

/**
 * La barra di una pagina che non e' una `FluidScreen` (3.0): titolo agganciato, tasto indietro,
 * azioni, e il vetro se c'e' una registrazione da rifrangere ([backdrop]).
 *
 * Dentro un [FluidPageHost] si descrive e la disegna l'host, ancorata come quella di ogni altra
 * pagina; fuori si disegna qui, in cima a chi la chiama (da mettere in un `Box` sopra il contenuto).
 * Senza [backdrop] la barra e' trasparente: titolo e controlli sul contenuto.
 *
 * Dalla 4.0, col materiale `Liquid`, lo sfondo della barra e' il **bordo dello scorrimento** (F2.5): il contenuto
 * sotto i tasti si scioglie nel colore del fondo, sempre pieno perche' questa barra non sa quanto la pagina e' scorsa.
 * Il riquadro arriva 1,4 × `FluidScrollEdgeDefaults.ControlHeight` sotto la riga dei tasti invece di 34 dp
 * (`FluidScrollEdgeDefaults.reach`): sopra il contenuto non sposta niente. Sotto Android
 * 13 e con `FluidGlassModel.Classic` resta la fascia di vetro.
 *
 * [barTint] e' **deprecato dalla 4.0** (piano «iOS in Android» 3.11): col materiale `Liquid` e' ignorato (la striscia
 * non ha pellicola) e vale solo per la fascia di ripiego. Kotlin non sa deprecare un parametro solo: lo dice qui.
 *
 * [toolbar] (dalla 4.0, F4A.3) e' la barra **dichiarata**, la stessa DSL di `FluidScreen(toolbar = …)`: se c'e' vince su
 * [actions] e su [onBack] (che aggiunge l'indietro se la barra non dichiara un `back` o un `close`). Dentro un host i
 * suoi tasti restano al loro posto e si trasformano in quelli della pagina d'arrivo; fuori i gruppi stanno sul piano
 * flottante come in `FluidScreen`.
 */
@Composable
fun FluidPageChrome(
  title: String,
  modifier: Modifier = Modifier,
  onBack: (() -> Unit)? = null,
  backdrop: GlassBackdropState? = null,
  barTint: GlassTint? = null,
  toolbar: (FluidToolbarScope.() -> Unit)? = null,
  actions: @Composable RowScope.() -> Unit = {},
) {
  // Il colore del titolo e dei tasti PRIMA di registrarsi (3.0.1), come fa `FluidScreen`: l'host disegna
  // la barra nel contesto che la pagina gli consegna (`currentCompositionLocalContext`), e una pagina che
  // non e' una `FluidScreen` non ha mai detto il colore del testo: fuori da una `Surface` vale nero, e il
  // titolo agganciato era nero sul tema scuro. Il fondo sotto la barra e' quello della pagina.
  // F6B.1: in selezione la barra non aggiunge l'indietro della pagina, e il back esce dalla selezione.
  // F6B.10: con un'attività in corso la pillola entra nella barra, al posto del titolo.
  val declaration = fluidToolbarWithActivity(toolbar?.let { buildFluidScreenToolbar(onBack, it) })
  val selection = declaration?.selection
  // E-106 (Pampa Archive, R36): il back della selezione e' della pagina davanti. Una pagina coperta in `FluidNavHost`, o
  // su una scheda non attiva di `FluidTabPages`, resta composta con la sua selezione e non deve rubare il back.
  val isRouteFront by LocalFluidRouteFront.current
  if (selection != null && !LocalFluidPagePreparing.current) {
    FluidSelectionBackEffect(enabled = isRouteFront, onExit = selection.exit)
  }
  CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
    FluidPageChromeContent(title, modifier, onBack, backdrop, barTint, declaration, actions)
  }
}

@Composable
internal fun FluidPageChromeContent(
  title: String,
  modifier: Modifier,
  onBack: (() -> Unit)?,
  backdrop: GlassBackdropState?,
  barTint: GlassTint?,
  toolbar: FluidToolbarDeclaration?,
  actions: @Composable RowScope.() -> Unit,
  minimize: FluidToolbarMinimizeProgress? = null,
  /** Una ricerca dichiarata della pagina (F6C.2, «trova» del visore di testo): la disegna la barra dell'host. */
  search: ToolbarSearch? = null,
) {
  val docked: State<Float> = remember { mutableFloatStateOf(1f) }
  val glass = remember { mutableFloatStateOf(0f) }
  glass.floatValue = if (backdrop != null) 1f else 0f
  val facet: State<String?> = remember { mutableStateOf<String?>(null) }
  val standardCompactStyle = rememberCompactTitleStyle(MaterialTheme.typography.displayLarge)
  val compactStyle = if (toolbar?.viewerLayout == true) standardCompactStyle.viewerSize(16f,
    androidx.compose.ui.text.font.FontWeight.SemiBold) else standardCompactStyle
  val density = LocalDensity.current
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val slot = LocalFluidPageBar.current
  if (slot != null) {
    val contextOwner = remember { Any() }
    RegisterFluidPageBar(
      slot,
      FluidPageBarSpec(
        title = title,
        activeFacet = facet,
        onBack = onBack,
        actions = actions,
        context = currentCompositionLocalContext,
        contextOwner = contextOwner,
        collapseProgress = docked,
        glassIntensity = glass,
        morphState = null,
        compactStyle = compactStyle,
        contentTranslation = NoTranslation,
        fontScale = density.fontScale,
        reducedMotion = reducedMotion,
        onTapTitle = null,
        barTint = barTint,
        backdrop = backdrop,
        toolbar = toolbar,
        minimize = minimize,
        search = search,
        shadeSink = LocalFluidBarShadeSink.current,
      ),
    )
    return
  }

  // F8.27: nel foglio del visore la barra comincia dal bordo del foglio, per ogni tipo di file (nessun minimo della tavola).
  val minimumTopInset = if (toolbar?.viewerLayout == true && LocalViewerSheet.current == null) ViewerBoardTopInset else 0.dp
  val statusBar = maxOf(fluidTopChromeInset(), minimumTopInset)
  // F6C.19: il titolo che diventa selettore anche fuori dall'host (il nome del file con «⌄» di un visore da solo).
  val titleSelector = rememberFluidTitleSelector(toolbar?.titleSelector, title, compactStyle)
  val barGlass = rememberGlassBackdrop()
  val controlBackdrop = if (backdrop != null) {
    key(backdrop) { rememberCombinedGlassBackdrop(backdrop, barGlass) }
  } else {
    currentGlassBackdrop()
  }
  val tint = barTint ?: GlassDefaults.barTint()
  val scrollEdge = fluidChromeScrollEdge()
  val shade = if (backdrop != null && scrollEdge) key(backdrop) { rememberFluidScrollEdgeShade(backdrop) } else NoScrollEdgeShade
  // F7.33f: la pagina (il visore) sa la decisione della sua barra, per l'ora e le icone di sistema.
  FluidBarShadePublish(LocalFluidBarShadeSink.current, shade)
  Box(
    modifier = modifier
      .fillMaxWidth()
      .height(fluidTopBarChromeHeight(statusBar, scrollEdge)),
  ) {
    if (backdrop != null) {
      // Una pagina che non e' una `FluidScreen` non dice quanto e' scorsa: la barra resta piena, come la fascia.
      FluidTopBarBackground(
        scrollEdge = scrollEdge,
        backdrop = backdrop,
        tint = tint,
        intensity = FullBarIntensity,
        exports = barGlass,
        shade = shade,
      )
    }
    CompositionLocalProvider(
      LocalGlassBackdrop provides controlBackdrop,
      LocalFluidCanvasBackdrop provides null,
      // F7.33: il titolo, il sottotitolo e i tasti seguono il lato della striscia, come nella barra di una `FluidScreen` e
      // in quella dell'host. Fuori da un host (il visore nella galleria, `FluidFileViewer` da solo) il titolo restava
      // dell'inchiostro del tema: sopra la carta bianca di una foto, in tema scuro, bianco su 166 (2,4:1, R1-B sul Tab S9).
      LocalContentColor provides fluidScrollEdgeInk(LocalContentColor.current, shade),
      LocalFluidScrollEdgeShade provides shade,
      LocalGlassSharedHost provides shade.shared,
    ) {
    GlassInkContent(shade.ink, LocalContentColor.current) {
      val controls = remember { FluidTopBarControls() }
      FluidTopBarRow(onTapTitle = null, minimumTopInset = minimumTopInset) {
        val showsTitle = toolbar == null || (toolbar.titleMode != FluidToolbarTitleMode.None && !toolbar.hasPrincipal)
        if (showsTitle) {
          val inlineEnhanced = toolbar?.titleMode == FluidToolbarTitleMode.Inline &&
            ((toolbar.inlineSubtitle && !toolbar.subtitle.isNullOrBlank()) || toolbar.titleIcon != null)
          val subtitle = toolbar?.subtitle?.takeIf { toolbar.viewerLayout }
          // Svanisce e risale con l'inchiostro della barra quando la barra cambia lato (come in `FluidScreen`); senza la
          // striscia (il vetro di prima) non c'è niente da far svanire, e niente layer.
          Box(Modifier.fillMaxSize().then(if (shade === NoScrollEdgeShade) Modifier else Modifier.graphicsLayer { alpha = shade.fade() })) {
            if (inlineEnhanced) {
              FluidInlineBarTitle(
                title = title,
                subtitle = toolbar?.subtitle?.takeIf { toolbar.inlineSubtitle && it.isNotBlank() },
                icon = toolbar?.titleIcon,
                compactStyle = compactStyle,
                fontScale = density.fontScale,
                controls = controls,
                reducedMotion = reducedMotion,
                selector = titleSelector,
              )
            } else {
              Box(Modifier.fillMaxSize().padding(bottom = if (subtitle == null) 0.dp else FluidToolbarDefaults.SubtitleLift)) {
                FluidTopBarTitle(
                  title = title,
                  collapseProgress = docked,
                  activeFacet = facet,
                  morphState = null,
                  compactStyle = compactStyle,
                  contentTranslation = NoTranslation,
                  fontScale = density.fontScale,
                  reducedMotion = reducedMotion,
                  controls = controls,
                  selector = titleSelector,
                )
              }
              if (subtitle != null) Box(Modifier.align(Alignment.BottomCenter)
                .padding(horizontal = FluidScreenDefaults.CompactTitleInset)) {
                ViewerToolbarSubtitle(toolbar, subtitle)
              }
            }
          }
        }
        if (toolbar != null) {
          // La barra dichiarata (F4A.3): i gruppi sul piano flottante, gli inset del titolo dalla misura d'arrivo.
          FluidToolbarBar(
            declaration = toolbar,
            bar = FluidToolbarBar.TopOnly,
            title = title.takeIf { showsTitle },
            onExtent = { extent ->
              controls.startPx = extent.startPx
              controls.endPx = extent.endPx
            },
          )
          return@FluidTopBarRow
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(modifier = Modifier.onSizeChanged { controls.startPx = it.width }) {
            if (onBack != null) {
              FluidBackButton(onBack)
            } else {
              Spacer(Modifier.width(FluidScreenDefaults.HorizontalPadding))
            }
          }
          Spacer(Modifier.weight(1f))
          Row(modifier = Modifier.onSizeChanged { controls.endPx = it.width }, verticalAlignment = Alignment.CenterVertically) {
            FluidTopBarActions(actions)
            Spacer(Modifier.width(FluidBarEdgeInset))
          }
        }
      }
    }
    }
  }
}

private val NoTranslation: () -> Float = { 0f }

/** L'intensità dello sfondo di una [FluidPageChrome] da sola: sempre piena (una lambda stabile, non una per ricomposizione). */
private val FullBarIntensity: () -> Float = { 1f }

/** L'intensità della superficie che viaggia: piena mentre porta il vetro, zero quando lo portano i tasti. */
private val BarTravelFull: () -> Float = { 1f }
private val BarTravelOff: () -> Float = { 0f }

// ================================================================================================================
// La barra disegnata dal modello (F4A.3)
// ================================================================================================================

/**
 * Gli interruttori delle prove della barra dell'host (la galleria, le sessioni sul tablet): **non sono API per le app**,
 * come `FluidGlassContainerDiagnostics.fusionPreview`. Spenti di serie.
 */
object FluidPageBarDiagnostics {
  /**
   * La variante del gesto indietro che **segue il dito** (R7 B.7, strada B), da mostrare ad Alessio accanto a quella di
   * serie (D1: i tasti aspettano la conferma). Accesa, mentre il dito tiene una pagina i vetri della barra dichiarata si
   * trasformano col progresso del gesto (una superficie di Fluid-physics fra i vetri delle due pagine, accoppiati per
   * identità) e le icone si incrociano in dissolvenza; il rilascio finisce da dove è arrivato, l'annullo torna indietro.
   * Solo fra pagine con la barra dichiarata e con al più otto vetri; altrimenti vale quella di serie.
   */
  var gestureFollowsFinger: Boolean by mutableStateOf(false)
}

/**
 * M3b · Le azioni di sempre sul piano flottante ([LegacyPlaneRow]), di serie. Spento, la riga di prima col viaggio dei pezzi
 * (`FluidBarJourney`): per i confronti del banco e delle prove, non è API per le app.
 */
internal object FluidPageBarLegacyRow {
  var onPlane: Boolean = true
}

/**
 * M3b · Diagnostica delle prove, spenta di serie: il fondale che la barra dell'host dà ai suoi tasti
 * (`LocalGlassBackdrop`), a ogni composizione, con `isMoving` dell'host. Non è API per le app.
 */
internal object FluidPageBarBackdropTrace {
  var onBackdrop: ((GlassBackdropState, Boolean) -> Unit)? = null

  /** La decisione della sonda propria. Prima che legga, la barra può mostrare la misura del viaggio. */
  var onShade: ((dev.antigravity.fluidengine.ui.fluid.FluidScrollEdgeShade) -> Unit)? = null
}

// R39-AG8 · La sonda legge entrambe le pagine. L'istante che conta è quello
// della miniatura, anche se il risultato arriva quando la scheda è già davanti.
private enum class PeerBarPhase { Departure, Crossfade, Arrival }

private class PeerBarReading(
  private val state: FluidPageHostState,
  val probe: GlassProbeState,
  group: GlassProbeGroupReading,
) : GlassProbeSamplePhase, GlassProbeGroupReading by group {
  private var captured: PeerBarPhase? = null
  var arrivalDark: Boolean? = null
    private set
  var lastPhase: PeerBarPhase? = null
    private set

  private fun phase() = Snapshot.withoutReadObservation {
    when {
      state.kind != FluidPageMove.Peer -> PeerBarPhase.Departure
      FluidPageMotion.pageIsFront(state.frontFraction(), isUpper = true) -> PeerBarPhase.Arrival
      state.crossfading && state.progress > 0f -> PeerBarPhase.Crossfade
      else -> PeerBarPhase.Departure
    }
  }

  override fun onThumbnail(ready: Boolean) {
    captured = if (ready) phase() else null
  }

  override fun onSample(input: Float) {
    // Una lettura diretta, senza miniatura, è presa alla consegna.
    val at = captured ?: phase()
    captured = null
    // Come alla prima lettura della pagina, senza la permanenza del composito.
    arrivalDark = when {
      at == PeerBarPhase.Departure -> null
      input < probe.filter.darkBelow -> true
      input > probe.filter.lightAbove -> false
      else -> null
    }
    lastPhase = if (arrivalDark == null) null else at
  }
}

private fun FluidScrollEdgeShade.untilFirstReading(trip: PeerBarReading?, lightVeil: Color): FluidScrollEdgeShade {
  val dark = trip?.arrivalDark ?: return this
  val stats = trip.probe.stats ?: return this
  val target = trip.probe.target.copy(dark = dark)
  val visible = GlassAdaptiveState().apply {
    reset(darkTheme, flipping = true, inking = true)
    seed(target, stats, darkTheme, continuous = false)
  }
  // Il modificatore mantiene la sonda della pagina. In tema scuro il lato
  // chiaro si ottiene cambiando il velo, come in rememberFluidScrollEdgeShade.
  return FluidScrollEdgeShade(
    modifier = modifier,
    darkContent = if (darkTheme) darkContent else { { fluidScrollEdgeShadeOf(visible.sideNow) } },
    veil = if (darkTheme && !target.dark) { { lightVeil } } else veil,
    host = visible, darkTheme = darkTheme,
    ink = GlassInk(large = false).apply { bind(visible, darkTheme) },
  )
}

/**
 * R6-C3c · L'ultima misura della decisione della barra per ogni pagina letta a riposo (il lato e le statistiche della sua
 * sonda). Quando la barra torna sul fondale di una pagina (la fine di uno zoom, un indietro annullato) la decisione nuova
 * nasce da lì, già misurata, invece che senza misura: i tasti ospitati non passano dall'aspetto «senza misura» finché la
 * sonda nuova non legge. Al più [Pages] pagine, le più recenti.
 */
internal class FluidBarShadeMemory {
  private val seeds = object : LinkedHashMap<Any, dev.antigravity.fluidengine.ui.fluid.FluidBarShadeSeed>(Pages, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Any, dev.antigravity.fluidengine.ui.fluid.FluidBarShadeSeed>?) =
      size > Pages
  }

  fun seedOf(page: Any): dev.antigravity.fluidengine.ui.fluid.FluidBarShadeSeed? = seeds[page]

  /**
   * R6-C3d · La decisione che la barra ha dato ai suoi tasti nell'ultimo fotogramma composto (scritta in un `SideEffect`):
   * quella che la nata dalla memoria sostituisce sullo schermo. Un campo semplice: chi la legge è la composizione dopo.
   */
  var shown: dev.antigravity.fluidengine.ui.fluid.GlassAdaptiveState? = null

  /** Tiene la misura di [shade] per [page] finché la barra la legge a riposo. */
  @Composable
  fun Follow(page: Any, shade: dev.antigravity.fluidengine.ui.fluid.FluidScrollEdgeShade) {
    val probe = shade.probe ?: return
    LaunchedEffect(this, page, probe) {
      snapshotFlow { probe.target to probe.stats }.collect { (target, stats) ->
        if (target.measured && stats != null) seeds[page] = dev.antigravity.fluidengine.ui.fluid.FluidBarShadeSeed(target.dark, target.smoothedLuminance, stats)
      }
    }
  }

  private companion object {
    const val Pages = 16
  }
}

/**
 * Gli inset del titolo agganciato della barra dell'host: con le `actions` di sempre la misura della riga (com'era), col
 * modello la misura d'**arrivo** dei gruppi (F4A.3: il titolo segue il bersaglio, non il vetro in volo) e, fra una pagina
 * dichiarata e una di prima, il più largo dei due lati.
 */
internal class FluidBarInsets(controls: FluidTopBarControls) {
  /** F8.128: i controlli della pagina della barra, dove va la misura ([retarget]). */
  var controls: FluidTopBarControls by mutableStateOf(controls, referentialEqualityPolicy())
    private set
  val trailingWidthPx: Int get() = controls.endPx

  /**
   * F8.128: la pagina della barra è cambiata e la misura va d'ora in poi a [next]. I controlli di prima restano com'erano
   * (il titolo della pagina che esce li legge ancora). Vero se cambiano.
   */
  fun retarget(next: FluidTopBarControls): Boolean {
    if (next === controls) return false
    controls = next
    return true
  }
  var model = false
  var legacyRows = false
  private var modelStart = 0
  private var modelEnd = 0
  private var rowStart = 0
  private var rowEnd = 0

  fun modelExtent(extent: FluidToolbarExtent) {
    modelStart = extent.startPx
    modelEnd = extent.endPx
    push()
  }

  fun rowStart(px: Int) {
    rowStart = px
    push()
  }

  fun rowEnd(px: Int) {
    rowEnd = px
    push()
  }

  fun push() {
    if (model) {
      controls.startPx = modelStart
      controls.endPx = if (legacyRows) maxOf(modelEnd, rowEnd) else modelEnd
    } else {
      controls.startPx = rowStart
      controls.endPx = rowEnd
    }
  }
}

/**
 * F8.128 (M-122 di Pampa Mail) · Lo spazio dei controlli della barra ([FluidTopBarControls]) **per pagina**. Il titolo
 * agganciato di una pagina si fa posto fra i controlli della sua barra; fino a F8.128 i controlli erano uno solo per host, e
 * quando la pagina della barra cambiava il titolo della pagina che esce prendeva la misura della barra nuova mentre
 * sfumava. La pagina della barra ([of] di `barPage`) ha i controlli che seguono la misura ([FluidBarInsets.retarget]); una
 * pagina che non lo è più tiene i suoi com'erano. Una pagina vista per la prima volta parte dalla misura della pagina della
 * barra di adesso: il titolo che arriva si comporta come prima, finché la sua barra non si misura.
 */
internal class FluidBarPageControls {
  private val byPage = HashMap<Any, FluidTopBarControls>()
  private var bar: FluidTopBarControls? = null

  /** I controlli di [page]. Letti senza osservarli: copiarli non ricompone la barra. */
  fun of(page: Any?): FluidTopBarControls {
    val key = page ?: NoPage
    byPage[key]?.let { return it }
    val from = bar
    val fresh = FluidTopBarControls()
    if (from != null) {
      Snapshot.withoutReadObservation {
        fresh.startPx = from.startPx
        fresh.endPx = from.endPx
      }
    }
    byPage[key] = fresh
    return fresh
  }

  /** I controlli della pagina della barra [page] (i primi di [of]), ricordati come quelli da cui parte una pagina nuova. */
  fun ofBar(page: Any?): FluidTopBarControls = of(page).also { bar = it }

  /** Solo le pagine che la barra conosce ancora. */
  fun keep(pages: List<Any>) {
    byPage.keys.retainAll { it in pages || it === NoPage && bar === byPage[NoPage] }
  }

  private object NoPage
}

/**
 * Lo scambio del titolo agganciato fra due pagine (F4A.3, R7 26): **sfocatura uniforme** come le icone (A1, sul testo
 * per A9), un passo di al più 8 dp nel verso della navigazione, **sul tempo suo** (quello del contenuto,
 * [GlassContentTiming]: 300 ms) e non sul progresso della pagina. Parte quando cambia la pagina della barra
 * ([fluidPageBarPage]: al push, al pop col tasto, al rilascio che conferma il gesto, al cambio di scheda senza passo) e,
 * se arriva un altro cambio a metà, riparte dall'aspetto che ha ([GlassContentJourney.retarget], invariante 16).
 *
 * Il viaggio ha per chiavi le pagine: ogni titolo legge la sua parte ([alpha], [blur], [step]) in disegno.
 */
@Stable
internal class FluidBarTitleSwap(
  /** Sotto Android 12 non c'è sfocatura: lo scambio usa le curve senza sovrapposizione di [GlassContentJourney]. */
  private val blurAvailable: Boolean = FluidBarTitleBlur,
) {
  private var journey by mutableStateOf(GlassContentJourney.rest(null, blurAvailable = blurAvailable))

  /** Il tempo del viaggio, in ms: avanza solo mentre qualcosa si muove (vedi [FluidBarTitleClock]). */
  private var now by mutableDoubleStateOf(0.0)

  /** Cambia a ogni scambio che parte: l'orologio riparte con lui. */
  var generation by mutableIntStateOf(0)
    private set

  private var started = false
  private var target: Any? = null

  /** Per ogni strato: il segno del lato da cui è arrivato, il segno del passo d'uscita, il passo che aveva all'uscita. */
  private val enterSign = HashMap<Long, Float>()
  private val exitSign = HashMap<Long, Float>()
  private val exitFrom = HashMap<Long, Float>()

  val finished: Boolean get() = journey.frame(now).finished

  /**
   * La pagina della barra è [page]. [step] è il segno del lato da cui arriva il titolo nuovo (0: nessun passo).
   * [snap]: niente scambio, il titolo nuovo c'è subito (movimento ridotto, la variante che segue il dito).
   */
  fun retarget(page: Any?, step: Int, snap: Boolean) {
    if (started && page == target) return
    target = page
    if (!started || snap) {
      started = true
      journey = GlassContentJourney.rest(page, blurAvailable = blurAvailable)
      enterSign.clear()
      exitSign.clear()
      exitFrom.clear()
      generation++
      return
    }
    val current = journey.layers.lastOrNull { it.role != GlassContentRole.Exit }
    val currentStep = current?.let { stepOf(it) } ?: 0f
    journey = journey.retarget(now, page)
    if (current != null) {
      exitSign[current.id] = step.toFloat()
      exitFrom[current.id] = currentStep
    }
    val arriving = journey.layers.lastOrNull { it.role != GlassContentRole.Exit }
    if (arriving != null && arriving.key == page) enterSign[arriving.id] = step.toFloat()
    generation++
  }

  /** L'orologio avanza di [ms]. */
  fun advance(ms: Double) {
    now += ms
  }

  /**
   * R39 · AG10. Il tempo fino al massimo della sfocatura scorre per intero. Troncare anche
   * l'attesa iniziale lascerebbe il titolo invisibile a pagina già ferma. Oltre quel punto
   * limitiamo il salto a un passo dell'orologio costante. Chi rientra può partire
   * da una frazione [GlassContentLayer.fromU] già avanzata.
   */
  fun advanceAfterStall(ms: Double, maxStepMs: Double) {
    val entering = journey.layers.lastOrNull { it.role != GlassContentRole.Exit } ?: return advance(ms)
    val peak = entering.startMs + (GlassContentDefaults.PeakAt - entering.fromU) * journey.timing.durationMs
    advance(minOf(ms, maxOf(peak - now, maxStepMs)))
  }

  /** Lo scambio è finito: resta il titolo d'arrivo, fermo. */
  fun settle() {
    journey = journey.settle()
    enterSign.clear()
    exitSign.clear()
    exitFrom.clear()
  }

  private fun layerOf(page: Any): GlassContentLayer? = journey.layers.lastOrNull { it.key == page }

  /** L'opacità del titolo agganciato di [page]: 1 per la pagina della barra a riposo, 0 per chi non c'è. */
  fun alpha(page: Any): Float {
    val layer = layerOf(page) ?: return 0f
    return journey.look(layer, now).alpha
  }

  /** La σ del titolo di [page] in frazione dell'altezza del carattere. */
  fun blur(page: Any): Float {
    val layer = layerOf(page) ?: return 0f
    return journey.look(layer, now).blur
  }

  /** Il passo del titolo di [page] in frazioni di [FluidPageMotion.BarTitleStepDp], col segno. */
  fun step(page: Any): Float = layerOf(page)?.let(::stepOf) ?: 0f

  private fun stepOf(layer: GlassContentLayer): Float {
    val elapsed = ((now - layer.startMs) / journey.timing.durationMs).toFloat().coerceAtLeast(0f)
    return when (layer.role) {
      GlassContentRole.Rest -> 0f
      GlassContentRole.Exit -> {
        val sign = exitSign[layer.id] ?: 0f
        if (sign == 0f) exitFrom[layer.id] ?: 0f
        else sign * FluidPageMotion.barTitleExitStep(elapsed, (exitFrom[layer.id] ?: 0f) * sign)
      }
      GlassContentRole.Enter, GlassContentRole.Born ->
        (enterSign[layer.id] ?: 0f) * FluidPageMotion.barTitleEnterStep(layer.fromU + elapsed)
    }
  }
}

// Il tempo dello scambio serve anche alla copertura dei tasti misti e al campo in uscita.
// La protezione riguarda solo due testate dichiarate con il titolo grande senza altre funzioni.
private fun FluidPageBarSpec?.hasPlainTitle(): Boolean {
  val model = this?.toolbar ?: return false
  return morphState != null && model.titleMode == FluidToolbarTitleMode.Large &&
    search == null && model.search == null && model.titleSelector == null && subtitle == null &&
    !model.hasPrincipal && !model.viewerLayout
}

/** L'orologio di [swap]: conta i fotogrammi solo mentre uno scambio è in corso, alla scala delle animazioni. */
@Composable
private fun FluidBarTitleClock(swap: FluidBarTitleSwap, durationScale: Float, steady: Boolean) {
  val generation = swap.generation
  // La scelta vale per lo scambio che parte. La posa della pagina può cadere proprio nel
  // fotogramma lungo e non deve riavviare l'orologio. Un nuovo bersaglio cambia generation.
  LaunchedEffect(swap, generation, durationScale) {
    if (durationScale <= 0f) {
      swap.settle()
      return@LaunchedEffect
    }
    var last = -1L
    while (!swap.finished) {
      val nanos = withFrameNanos { it }
      if (last >= 0L) {
        val delta = nanos - last
        val ms = delta / 1_000_000.0 / durationScale
        if (steady && delta > FluidSteadyMaxStepNanos) {
          swap.advanceAfterStall(ms, FluidSteadyMaxStepNanos / 1_000_000.0 / durationScale)
        } else swap.advance(ms)
      }
      last = nanos
    }
    swap.settle()
  }
}

/**
 * La barra dell'host disegnata dal modello (F4A.3): la barra dichiarata di [FluidToolbarBar], **una sola**, nel contesto
 * della pagina che le dà i tasti ([context]: tema, ViewModel della voce, host dei modali) e sul vetro della barra. Il suo
 * contenitore e la sua memoria vivono quanto l'host: cambiare pagina è cambiare il suo stato, e il piano lo trasforma.
 *
 * [hidden] la nasconde mentre la variante che segue il dito porta il vetro; [snap] le toglie il viaggio (il cambio che
 * arriva mentre la variante la tiene nascosta va al posto nuovo nel fotogramma dopo). [minimize] è il ritiro dell'host
 * ([FluidPageBarMinimize]), o null se nessuna pagina si ritira.
 */
@Composable
private fun HostModelBar(
  declaration: FluidToolbarDeclaration,
  activity: Boolean,
  legacyPage: Boolean,
  ringDeclaration: FluidToolbarDeclaration?,
  title: String?,
  context: CompositionLocalContext,
  contextOwner: Any,
  birth: FluidGlassBirthRegion,
  controlBackdrop: GlassBackdropState,
  shade: FluidScrollEdgeShade,
  insets: FluidBarInsets,
  hidden: () -> Boolean,
  snap: Boolean,
  minimize: FluidToolbarMinimizeProgress?,
  trailingOpacity: (() -> Float)?,
) {
  HostBarPageContext(context, contextOwner) {
    val policy = LocalFluidMotionPolicy.current
    CompositionLocalProvider(
      LocalFluidGlassBirthRegion provides birth,
      LocalGlassBackdrop provides controlBackdrop,
      // L'inchiostro della striscia della barra, dopo il contesto della pagina (come il titolo).
      LocalContentColor provides fluidScrollEdgeInk(LocalContentColor.current, shade),
      LocalFluidScrollEdgeShade provides shade,
      LocalGlassSharedHost provides shade.shared,
      LocalFluidCanvasBackdrop provides null,
      // I tasti della barra restano a qualità piena mentre le pagine si muovono (vedi `BarActions`).
      LocalFluidGlassQuality provides null,
      LocalFluidMotionPolicy provides if (snap) FluidMotionPolicy(durationScale = 0f) else policy,
      // Il ritiro dell'host, non quello della pagina del contesto (B1): la barra è una per host, e quando la sua pagina
      // cambia fra una ritirata e una aperta i tasti seguono la corsa delle pagine invece di comparire in un fotogramma.
      LocalFluidToolbarMinimize provides minimize,
    ) {
      val paint = remember { Paint() }
      // Nel contesto della pagina: la pillola trova la sua sorgente nella pagina della barra.
      val shown = if (activity) fluidToolbarWithActivity(declaration, minimalOnly = legacyPage) ?: declaration else declaration
      FluidToolbarBar(
        declaration = shown,
        modifier = Modifier.graphicsLayer { alpha = if (hidden()) 0f else 1f }.drawWithContent {
          val amount = trailingOpacity?.invoke() ?: 1f
          if (amount >= 1f) {
            drawContent()
          } else {
            // L'indietro resta sul piano. Sul lato delle azioni il modello entra sopra il vetro
            // dello slot libero con lo stesso orologio dell'inchiostro, conservando i suoi hit test.
            val rtl = layoutDirection == LayoutDirection.Rtl
            val width = insets.trailingWidthPx.toFloat().coerceAtMost(size.width)
            val trailing = Rect(if (rtl) -size.height else size.width - width, -size.height,
              if (rtl) width else size.width + size.height, size.height * 2f)
            clipRect(trailing.left, trailing.top, trailing.right, trailing.bottom, ClipOp.Difference) {
              this@drawWithContent.drawContent()
            }
            if (amount > 0f) clipRect(trailing.left, trailing.top, trailing.right, trailing.bottom) {
              paint.alpha = amount
              drawContext.canvas.saveLayer(trailing, paint)
              this@drawWithContent.drawContent()
              drawContext.canvas.restore()
            }
          }
        },
        title = title,
        onExtent = insets::modelExtent,
      )
      // F6B.10: fuori dal livello che ritira la barra, l'anello della pillola che resta piccolo in alto.
      FluidActivityRetractedRing(minimize, ringDeclaration)
    }
  }
}

/**
 * La variante del gesto indietro che segue il dito (interruttore [FluidPageBarDiagnostics.gestureFollowsFinger]): mentre
 * il dito tiene la pagina una superficie di Fluid-physics porta i vetri della barra della pagina in cima su quelli della
 * pagina sotto col progresso del gesto ([FluidPageMotion.barMorph]), e le icone delle due si incrociano in dissolvenza
 * ([FluidPageMotion.barIconAlpha]); intanto la barra del modello è nascosta. È la barra di prima, con i vetri accoppiati
 * per identità invece che per lato.
 */
@Stable
internal class FluidBarFingerMorph(private val state: FluidPageHostState) {
  private var ready by mutableStateOf(false)

  /** La pagina della barra è già quella sotto (dopo la conferma), e la barra del modello ha avuto il tempo di arrivarci. */
  var barIsLower by mutableStateOf(false)
  internal var physics: FluidPhysicsState? = null
  internal var node: LayoutCoordinates? = null
  internal var from: Map<Any, Rect> = emptyMap()
  internal var to: Map<Any, Rect> = emptyMap()
  internal var blendPx: Float = 0f

  fun m(): Float = FluidPageMotion.barMorph(state.frontFraction())

  /** Se la superficie porta il vetro adesso (letto in disegno): il dito guida, la forma è partita e non è ancora arrivata. */
  fun overlay(): Boolean {
    if (!ready || state.kind != FluidPageMove.Back) return false
    val m = m()
    return m > 0f && !(m >= 1f && barIsLower)
  }

  fun recompute() {
    val node = node?.takeIf { it.isAttached }
    val physics = physics
    val pairs = if (node != null && physics != null) FluidPageMotion.barModelPieceJourney(from, to) else null
    if (pairs == null || physics == null) {
      ready = false
      return
    }
    physics.driveExternally(
      from = formOf(pairs.map { it.first }),
      to = formOf(pairs.map { it.second }),
      progress = { FluidPageMotion.barMorph(state.frontFraction()) },
    )
    ready = true
  }

  fun release() {
    ready = false
  }

  private fun formOf(rects: List<Rect>): FluidForm {
    val slabs = rects.map { FluidForm.Slab(it, FluidCornerRadii.all(it.minDimension / 2f)) }
    return slabs.singleOrNull() ?: FluidForm.Group(slabs, blendRadius = blendPx)
  }
}

/** I riquadri dei vetri di [resolved] nel nodo della superficie (in px, allargato di [growPx] in alto), per identità. */
private fun fingerRects(
  resolved: FluidToolbarResolved,
  ids: Map<FluidToolbarGroupId, FluidToolbarGlassId>,
  density: Float,
  growPx: Int,
  rtl: Boolean,
): Map<Any, Rect> {
  val height = FluidMetrics.GlassButtonLens.value * density
  val out = LinkedHashMap<Any, Rect>()
  for (group in resolved.groups) {
    if (!group.sharedBackground) continue
    val left = if (rtl) resolved.widthDp - group.leftDp - group.widthDp else group.leftDp
    val id = ids[group.id] ?: continue
    out[id] = Rect(left * density, growPx.toFloat(), (left + group.widthDp) * density, growPx + height)
  }
  return out
}

@Composable
private fun BoxScope.BarFingerMorph(
  finger: FluidBarFingerMorph,
  upper: FluidPageBarSpec,
  lower: FluidPageBarSpec,
  barIsLower: Boolean,
  controlBackdrop: GlassBackdropState,
  growPx: Int,
  shade: FluidScrollEdgeShade,
) {
  val density = LocalDensity.current
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val physics = rememberFluidPhysicsState(FluidForm.Slab(Rect(0f, 0f, 1f, 1f)))
  val fromDeclaration = fluidPageBarDeclaration(upper)
  val toDeclaration = fluidPageBarDeclaration(lower)
  val fromModel = fluidToolbarModelOf(fromDeclaration, upper.title)
  val toModel = fluidToolbarModelOf(toDeclaration, lower.title)
  // La conferma arriva alla barra del modello un fotogramma dopo, e il suo contenitore la posa al fotogramma dopo
  // ancora: la superficie lascia il vetro solo quando la barra è davvero arrivata.
  LaunchedEffect(finger, barIsLower) {
    if (barIsLower) repeat(2) { withFrameNanos { } }
    finger.barIsLower = barIsLower
  }
  DisposableEffect(finger, physics) {
    finger.physics = physics
    onDispose {
      finger.release()
      if (finger.physics === physics) finger.physics = null
      finger.barIsLower = false
    }
  }
  BoxWithConstraints(Modifier.matchParentSize()) {
    val width = maxWidth.value
    val metrics = fluidToolbarMetrics()
    val fromResolved = remember(fromModel, width) { resolveFluidToolbar(fromModel, width, metrics = metrics) }
    val toResolved = remember(toModel, width) { resolveFluidToolbar(toModel, width, metrics = metrics) }
    val fromIds = remember(fromResolved) { fluidToolbarGlassIds(fromResolved) }
    val toIds = remember(fromResolved, toResolved, fromIds) {
      fluidToolbarGlassIds(toResolved, fromIds, fromResolved, diffFluidToolbar(fromResolved, toResolved))
    }
    SideEffect {
      finger.from = fingerRects(fromResolved, fromIds, density.density, growPx, rtl)
      finger.to = fingerRects(toResolved, toIds, density.density, growPx, rtl)
      finger.blendPx = with(density) { 4.dp.toPx() }
      finger.recompute()
    }
    Box(
      modifier = Modifier
        .fillMaxSize()
        .layout { measurable, constraints ->
          val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, constraints.maxHeight + 2 * growPx))
          layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, -growPx) }
        }
        .onGloballyPositioned { coordinates ->
          finger.node = coordinates
          finger.recompute()
        }
        .drawWithContent { if (finger.overlay()) drawContent() }
        .fluidPhysicsSurface(
          state = physics,
          backdrop = controlBackdrop,
          tint = GlassDefaults.controlTint(),
          role = GlassRole.Interactive,
          optics = GlassDefaults.buttonOptics(),
          intensity = { if (finger.overlay()) 1f else 0f },
        ),
    )
    CompositionLocalProvider(LocalContentColor provides fluidScrollEdgeInk(LocalContentColor.current, shade)) {
      FingerFaces(fromResolved, fromDeclaration, upper.context, upper.contextOwner) {
        if (finger.overlay()) FluidPageMotion.barIconAlpha(finger.m(), ofLower = false) else 0f
      }
      FingerFaces(toResolved, toDeclaration, lower.context, lower.contextOwner) {
        if (finger.overlay()) FluidPageMotion.barIconAlpha(finger.m(), ofLower = true) else 0f
      }
    }
  }
}

/** Le icone e le scritte di una barra risolta, ferme ai loro posti, senza vetro: la variante che segue il dito. */
@Composable
private fun FingerFaces(
  resolved: FluidToolbarResolved,
  declaration: FluidToolbarDeclaration,
  context: CompositionLocalContext,
  contextOwner: Any,
  alpha: () -> Float,
) {
  val ink = LocalContentColor.current
  HostBarPageContext(context, contextOwner) {
    val scheme = MaterialTheme.colorScheme
    val textStyle = FluidToolbarDefaults.textStyle()
    Box(
      Modifier
        .fillMaxWidth()
        .height(FluidMetrics.GlassButtonLens)
        .clearAndSetSemantics { }
        .graphicsLayer { this.alpha = alpha() },
    ) {
      for (element in resolved.elements) {
        if (element.inOverflow) continue
        val item = element.item
        val entry = declaration.buttons[item.id]
        val overflow = item.role == FluidToolbarRole.Overflow
        val tint = entry?.let { fluidToolbarTint(it, scheme.primary, scheme.error) } ?: Color.Unspecified
        val color = when {
          item.selected -> scheme.primary
          tint != Color.Unspecified -> tint
          else -> ink
        }
        Box(
          Modifier
            .align(Alignment.CenterStart)
            .offset(x = element.leftDp.dp)
            .width(element.widthDp.dp)
            .height(FluidMetrics.GlassButtonLens),
          contentAlignment = Alignment.Center,
        ) {
          val icon = if (overflow) FluidIcons.MoreHoriz else entry?.icon
          when {
            entry?.custom != null -> entry.custom.invoke()
            entry?.text != null -> Text(entry.text, style = textStyle, color = color, maxLines = 1, softWrap = false)
            icon != null -> FluidIcon(icon, contentDescription = null, tint = color, size = fluidToolbarIconSize(item.role))
          }
        }
      }
    }
  }
}

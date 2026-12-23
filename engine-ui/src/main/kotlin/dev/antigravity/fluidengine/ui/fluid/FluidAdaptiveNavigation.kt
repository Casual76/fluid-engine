package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.onConsumedWindowInsetsChanged
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.util.lerp
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.GridView
import dev.antigravity.fluidengine.ui.fluid.icons.Menu
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.scrimBackdrop
import dev.antigravity.fluidengine.ui.glass.field.GlassPaintedScrim
import dev.antigravity.fluidengine.ui.page.FluidPageBarGlass
import dev.antigravity.fluidengine.ui.page.FluidPageBarNavigation
import dev.antigravity.fluidengine.ui.page.FluidPageHostState
import dev.antigravity.fluidengine.ui.page.LocalFluidPagePreparing
import dev.antigravity.fluidengine.ui.page.LocalFluidPageBar
import dev.antigravity.fluidengine.ui.page.LocalSharedPage
import dev.antigravity.fluidengine.ui.page.fluidEnclosingPageHosts
import dev.antigravity.fluidengine.ui.theme.LocalFluidRouteFront
import dev.antigravity.fluidengine.ui.theme.fluidOpaqueThemeBackground
import androidx.compose.foundation.layout.navigationBars
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Le forme della navigazione adattiva: la pillola, il rail, la tab bar in alto, la barra laterale in cui si apre, e dalla
 * F8.81 la barra laterale con le sezioni dell'app ([FluidNavigationSidebar], `Sections`).
 */
internal enum class AdaptiveForm { Bottom, Rail, Top, Sidebar, Sections }

/**
 * PS-03 (Pampa Sounds, R36) · La fascia in alto che la navigazione dice alla barra dell'host che la contiene
 * (`FluidPageBarNavigation.topBand`): [pageBand] solo nella forma «tab bar in alto» ([AdaptiveForm.Top], da 1000 dp), dove la
 * capsula sta sopra le pagine; zero nelle altre (il rail da 600 a 999 dp, anche col campo della ricerca in cima, e la barra
 * laterale), dove la barra dell'host resta com'era. Pura.
 */
internal fun fluidNavigationBarTopBand(form: AdaptiveForm, pageBand: Dp): Dp =
  if (form == AdaptiveForm.Top) pageBand.coerceAtLeast(0.dp) else 0.dp

/**
 * La forma per una finestra larga [width]. Sotto i 600 dp sempre la pillola; da 600 dp, con [sections] (l'app ha dichiarato
 * una [FluidNavigationSidebar]), la barra laterale con le sezioni, a ogni larghezza (F8.81); se no il rail, e da 1000 dp la
 * tab bar in alto o la barra laterale in cui si apre.
 */
internal fun adaptiveForm(width: Dp, sidebar: Boolean, keepRailOnWideScreens: Boolean = false, sections: Boolean = false) = when {
  width < FluidPaneDefaults.MediumBreakpoint -> AdaptiveForm.Bottom
  sections -> AdaptiveForm.Sections
  keepRailOnWideScreens || width < FluidPaneDefaults.ExpandedBreakpoint -> AdaptiveForm.Rail
  sidebar -> AdaptiveForm.Sidebar
  else -> AdaptiveForm.Top
}

// WWDC25 208. Prima il vetro si porta al fianco della pagina, poi si distende verso il basso.
// In chiusura percorre le stesse due tratte in ordine inverso.
// Bordo sinistro della prima copertina, 13 campioni da f781 a f793 dell'estratto che inizia a 138 s.
internal val AdaptiveSlide = tween<Float>(400, easing = CubicBezierEasing(.39f, .98f, .34f, .90f))
// Bordo inferiore del pannello nel medesimo filmato, da f793 a f808.
internal val AdaptiveUnfold = tween<Float>(500, easing = CubicBezierEasing(.30f, .40f, .22f, 1f))
internal val AdaptiveFold = tween<Float>(430, easing = CubicBezierEasing(.2f, .05f, .18f, 1f))
private val edge = FluidSidebarDefaults.Margin.value
private val row = FluidSidebarDefaults.ComfortableRowHeight.value
private val pad = FluidTabBarDefaults.IndicatorInset.value
internal val adaptiveTabWidth = FluidFloatingTabBarDefaults.TabWidth.value
private val SideWidth = FluidPaneSizes().side.value

/** Le tre pose, in dp dal lato di lettura. Il piano riceve solo le destinazioni. */
internal class AdaptivePoses(val width: Float, height: Float, count: Int, hasAction: Boolean = false) {
  private val leadingWidth = if (hasAction) 2 * row else row
  private val barHeight = (row + 2 * pad).coerceAtMost((height - 2 * edge).coerceAtLeast(1f))
  private val barWidth = (2 * pad + leadingWidth + adaptiveTabWidth * count).coerceAtMost(width - 2 * edge)
  val top = Rect((width - barWidth) / 2, edge, (width + barWidth) / 2, edge + barHeight)
  val bridge = Rect(edge, edge, edge + SideWidth, edge + barHeight)
  val side = bridge.copy(bottom = (height - edge).coerceAtLeast(bridge.bottom))
  fun end(sidebar: Boolean) = if (sidebar) side else top

  // Anche una barra molto affollata può partire con il bordo sinistro già al margine.
  // Il centro si sposta comunque, fino al centro della colonna.
  fun slide(r: Rect): Float = share(r.center.x, top.center.x, bridge.center.x)
  fun unfold(r: Rect): Float = share(r.height, bridge.height, side.height)
  fun inset(r: Rect) = (bridge.right + edge) * slide(r)
  fun ink(r: Rect) = (1f - slide(r) + unfold(r)).coerceIn(0f, 1f)
}

internal class AdaptiveCells(r: Rect, val unfold: Float, hasAction: Boolean = false) {
  private val actionWidth = if (hasAction) row else 0f
  val x = lerp(row + actionWidth + pad, pad, unfold)
  val y = pad + row * unfold
  val viewportWidth = (r.width - x - pad).coerceAtLeast(1f)
  val viewportHeight = (r.height - y - pad).coerceAtLeast(1f)
  val width = lerp(adaptiveTabWidth, viewportWidth, unfold)
  val stepX = adaptiveTabWidth * (1f - unfold)
  val stepY = row * unfold
  val toggleX = lerp(pad + actionWidth, r.width - row - pad, unfold)
}

/**
 * Il posto di ogni voce nella capsula in alto (F8.37): l'ordine dell'elenco, con la voce della ricerca spostata in fondo.
 * Nella colonna vale l'ordine dell'elenco. Senza ricerca è l'elenco com'è.
 */
internal fun adaptiveAcrossOrder(items: List<FluidTabItem>): IntArray {
  val search = items.indexOfFirst { it.role == FluidTabRole.Search }
  return IntArray(items.size) { i ->
    when {
      search < 0 || i < search -> i
      i == search -> items.lastIndex
      else -> i - 1
    }
  }
}

private fun share(value: Float, from: Float, to: Float) =
  if (abs(to - from) < .01f) 0f else ((value - from) / (to - from)).coerceIn(0f, 1f)

private class AdaptiveStage(
  val poses: AdaptivePoses, val density: Float, val rtl: Boolean,
  namespace: FluidGlassNamespace, initialSidebar: Boolean,
) {
  val id = FluidGlassQualifiedId(namespace, "navigation")
  var plane by mutableStateOf<FluidGlassContainerState?>(null)
  var target by mutableStateOf(poses.end(initialSidebar))
  var spec by mutableStateOf(AdaptiveSlide)

  fun current(): Rect {
    val host = plane ?: return target
    if (!host.renders) return target
    val px = host.flightOf(id)?.bounds ?: host.restFields.firstOrNull()?.node?.let(host::toBox) ?: return target
    val leading = if (rtl) poses.width - px.right / density else px.left / density
    return Rect(leading, px.top / density, leading + px.width / density, px.bottom / density)
  }

  suspend fun travel(sidebar: Boolean, animate: Boolean) {
    val end = poses.end(sidebar)
    if (!animate || plane?.renders != true) { target = end; return }
    if (target == end) return
    val here = current()
    // Un secondo tocco durante la prima tratta può tornare direttamente alla posa di partenza.
    val needsCorner = if (sidebar) poses.slide(here) < .995f else poses.unfold(here) > .005f
    if (needsCorner) {
      spec = if (sidebar) AdaptiveSlide else AdaptiveFold
      target = poses.bridge
      snapshotFlow { current() }.first {
        abs(it.left - target.left) <= 1f / density && abs(it.width - target.width) <= 1f / density &&
          abs(it.height - target.height) <= 1f / density
      }
    }
    spec = if (sidebar) AdaptiveUnfold else AdaptiveSlide
    target = end
  }
}

/**
 * Un'azione della navigazione, per esempio «Scrivi» o «Nuova nota».
 * [label] dà il nome del tasto ai servizi di accessibilità, [icon] lo rappresenta e [onClick] lo esegue.
 * La destinazione attiva resta quella scelta dall'app.
 */
@Immutable
data class FluidNavigationPrimaryAction(
  val label: String,
  val icon: ImageVector,
  val onClick: () -> Unit,
)

/**
 * Opzioni per la navigazione adattiva.
 *
 * @param keepRailOnWideScreens mantiene il rail da 600 dp in su, anche oltre i 1000 dp.
 *   Di serie, da 1000 dp la barra in alto può aprirsi nella barra laterale.
 * @param primaryAction aggiunge un tasto fisso al bordo finale della pillola, sopra le schede del rail
 *   e in testa alla barra in alto o laterale.
 * @param fullScreenFileViewers da 600 dp in su un visore dei file davanti (`FluidFileViewer`, anche quello di
 *   `FluidFileBrowser`) prende tutto lo schermo: rail, tab bar in alto e barra laterale se ne vanno e tornano quando si
 *   chiude, come Quick Look su iPad (F8.57, E-33 di Pampa Archive). `false` lascia la navigazione accanto ai visori, come
 *   prima. Non tocca le pagine che chiamano [FluidAdaptiveNavigationFullScreen].
 * @param sidebar F8.81 (M-97, D-84 di Pampa Mail): da 600 dp, al posto del rail e della tab bar in alto, **la barra
 *   laterale che unisce le zone e le sezioni dell'app** (le cartelle, le caselle), aperta accanto alla pagina o ripiegata
 *   in icone come dice l'app ([FluidNavigationSidebar.collapsed]). Vince su [keepRailOnWideScreens]. Sotto i 600 dp non
 *   cambia niente: resta la pillola. Null (di serie): le forme di prima.
 */
@Immutable
data class FluidAdaptiveNavigationOptions(
  val keepRailOnWideScreens: Boolean = false,
  val primaryAction: FluidNavigationPrimaryAction? = null,
  val fullScreenFileViewers: Boolean = true,
  val sidebar: FluidNavigationSidebar? = null,
)

/**
 * F8.79 (M-93, Pampa Mail) · Quanto spazio occupa il rail dal bordo d'inizio della finestra, con queste opzioni, in una
 * finestra larga [windowWidth]: la larghezza del rail con i suoi margini ([FluidPaneSizes.rail], 112 dp) dove la
 * navigazione adattiva e' un rail (da 600 dp; oltre i 1000 solo con [FluidAdaptiveNavigationOptions.keepRailOnWideScreens]),
 * zero altrove (la pillola del telefono, la tab bar in alto e la barra laterale di prima, quella che la capsula diventa
 * andando di lato da 1000 dp, non tolgono spazio al pannello). Per la barra laterale con le sezioni vedi sotto: 112 dp.
 * I tasti di sistema sul fianco d'inizio non ci sono: dalla R7-C3 il rail sta dopo di loro, e `FluidDrawer` con uno
 * `startInset` li conta da sé.
 *
 * E' il numero da passare a `FluidDrawer(startInset = …)` quando il pannello e' composto alla radice, fuori dalla
 * navigazione, che non lo puo' leggere da sola: l'app ha gia' la larghezza (`BoxWithConstraints`) e le opzioni.
 * Segue le stesse soglie che la navigazione usa per scegliere la forma: un solo posto, niente numeri copiati.
 *
 * F8.81: con la barra laterale delle sezioni ([FluidAdaptiveNavigationOptions.sidebar]) da 600 dp vale lo spazio della
 * barra **ripiegata**, quello del rail. Le cartelle stanno già nella barra: il pannello non serve più.
 */
fun FluidAdaptiveNavigationOptions.railInset(windowWidth: Dp): Dp =
  when (adaptiveForm(windowWidth, sidebar = false, keepRailOnWideScreens = keepRailOnWideScreens, sections = sidebar != null)) {
    AdaptiveForm.Rail, AdaptiveForm.Sections -> FluidPaneSizes().rail
    else -> 0.dp
  }

/**
 * Chi chiede tutto lo schermo alla navigazione adattiva larga (F8.57, richiesta E-33 di Pampa Archive): i visori dei file
 * di serie, le pagine che chiamano [FluidAdaptiveNavigationFullScreen]. Ogni richiesta porta l'host delle pagine e la pagina
 * da cui viene.
 *
 * Come Quick Look su iPad la pagina **copre** la navigazione, che non si sposta e non cambia misura, e niente sotto di lei
 * cambia posto (la griglia e la miniatura da cui il visore parte restano ferme):
 * - la pagina che copre ha il riquadro della navigazione intera ([coverRect], `FluidPageHostState.pageRect`): lo zoom
 *   dell'host cresce dalla miniatura fino al bordo vero dello schermo, anche oltre il bordo dell'host;
 * - quando è la pagina sopra del suo host si disegna, con l'immagine che viaggia dalla miniatura, in uno strato sopra la
 *   navigazione ([portals], [drawPortal]): la sagoma copre la barra laterale, il rail o la capsula in alto, e all'uscita li
 *   scopre;
 * - arrivata e ferma ([settled]) il contenuto diventa largo quanto la navigazione, e con lui gli host: la pagina che copre
 *   sta allora dentro genitori grandi quanto lo schermo, e i tocchi e TalkBack la trovano anche sopra la colonna. Le altre
 *   pagine e la barra dell'host spostano il loro contenuto della colonna ([insetFor], [barInset]) e restano dov'erano. Così
 *   l'host non cambia misura mentre una pagina si muove: lo zoom non viene mai rimappato a metà;
 * - coperta del tutto ([cover] = 1) la navigazione non si compone: TalkBack non la trova e il dito arriva alla pagina.
 */
@Stable
internal class AdaptiveFullScreen {
  internal class Request(val host: FluidPageHostState?, val page: Any?, val fileViewer: Boolean)

  val requests = mutableStateListOf<Request>()
  var fileViewers by mutableStateOf(true)

  /** La forma si copre (rail, tab bar in alto, barra laterale). Sotto i 600 dp no: la pillola resta com'è. */
  var wide by mutableStateOf(false)

  /** La pagina che copre è arrivata ferma almeno una volta (finché qualcuno copre): il contenuto si allarga. */
  var settled by mutableStateOf(false)

  /** La larghezza della colonna in px, letta in layout (il rail, la barra laterale; zero con la tab bar in alto). */
  var column: () -> Int = { 0 }

  /** Lo strato della pagina che copre e quello dell'immagine in viaggio, che la navigazione disegna sopra di sé. */
  var layer: GraphicsLayer? = null
  var overlayLayer: GraphicsLayer? = null

  /**
   * Dove stanno nella radice la pagina che copre, l'immagine in viaggio e chi le disegna: stati, perché il disegno della
   * navigazione le segua quando si spostano (l'host che si allarga, la pagina che esce dal suo host).
   */
  var portalAt by mutableStateOf(Offset.Unspecified)
  var overlayAt by mutableStateOf(Offset.Unspecified)
  var drawerAt by mutableStateOf(Offset.Unspecified)

  /** Il contenuto della navigazione a finestra intera: il riquadro di chi copre. */
  internal var contentCoordinates: LayoutCoordinates? = null

  // Un host dentro la pagina di un altro host non sta al bordo della navigazione: la sua richiesta non vale.
  private fun counts(request: Request) =
    wide && (fileViewers || !request.fileViewer) && request.host?.enclosingPage == null

  /** Se qualcuno copre adesso. In composizione cambia solo quando una richiesta arriva o se ne va, o con la forma. */
  fun asked(): Boolean = requests.any(::counts)

  /** Una pagina senza host copre (un visore mostrato al posto della pagina): il contenuto prende subito la navigazione. */
  private fun hostless(): Boolean = requests.any { counts(it) && it.host == null }

  /** Il contenuto è largo quanto la navigazione (vedi [settled]). Letto in layout. */
  fun widened(): Boolean = asked() && (settled || hostless())

  /** Chi copre sta fermo davanti nel suo host. */
  fun atRest(): Boolean = requests.any { request ->
    counts(request) && (request.host == null ||
      (!request.host.isMoving && request.host.upper == request.page))
  }

  /**
   * Quanto la pagina che copre è davanti: 0 la navigazione scoperta, 1 coperta. Segue l'host delle pagine
   * ([FluidPageHostState.fractionToward]): sale con lo zoom del visore, scende col dito di un indietro, torna se lo si annulla.
   * Senza host la richiesta vale subito 1. Si legge in disegno o in layout.
   */
  fun cover(): Float {
    var most = 0f
    for (request in requests) if (counts(request)) {
      most = maxOf(most, request.host?.fractionToward { it == request.page } ?: 1f)
    }
    return most
  }

  private fun takes(host: FluidPageHostState, page: Any?): Boolean =
    page != null && requests.any { counts(it) && it.host === host && it.page == page }

  /** [page] di [host] copre (in qualunque ruolo). */
  fun covering(host: FluidPageHostState, page: Any): Boolean = takes(host, page)

  /** Una pagina di [host] copre: l'host non ritaglia, perché lei può uscire dai suoi bordi. Letto in disegno. */
  fun covers(host: FluidPageHostState): Boolean = requests.any { counts(it) && it.host === host }

  /**
   * Il riquadro di [page] di [host] nelle coordinate dell'host, se copre: la navigazione intera (il contenuto a finestra
   * intera, anche sotto la barra di stato). Null per le altre pagine, che restano grandi quanto l'host. Letto in layout.
   */
  fun coverRect(host: FluidPageHostState, page: Any): Rect? {
    // Allargato il contenuto, l'host è la navigazione intera: la pagina che copre è l'host. Calcolarlo qui leggerebbe la
    // posizione dell'host di prima del suo spostamento (la misura viene prima del posizionamento).
    if (!takes(host, page) || widened()) return null
    val content = contentCoordinates ?: return null
    val at = host.hostCoordinates ?: return null
    if (!content.isAttached || !at.isAttached) return null
    val origin = content.localPositionOf(at, Offset.Zero)
    return Rect(-origin.x, -origin.y, content.size.width - origin.x, content.size.height - origin.y)
  }

  /**
   * Di quanto [page] di [host] sposta il suo contenuto: la colonna, mentre il contenuto è largo quanto la navigazione
   * ([widened]) e un'altra pagina copre; così la pagina resta dov'era. Solo negli host al bordo della navigazione: uno
   * dentro la pagina di un altro host sta già nel contenuto spostato. Letto in layout.
   */
  fun insetFor(host: FluidPageHostState, page: Any): Int =
    if (host.enclosingPage == null && widened() && !takes(host, page)) column() else 0

  /** Lo stesso per la barra dell'host, che disegna le barre delle pagine che non coprono (chi copre ha la sua). */
  fun barInset(host: FluidPageHostState): Int = if (host.enclosingPage == null && widened()) column() else 0

  /** [page] di [host] si disegna sopra la navigazione: copre ed è la pagina sopra (anche mentre esce). */
  fun portals(host: FluidPageHostState, page: Any?): Boolean =
    takes(host, page) && host.roleOf(page!!) == FluidPageHostState.PageRole.Upper

  /** Disegna sopra la navigazione la pagina che copre e l'immagine che viaggia dal suo host, se ce n'è una. */
  fun DrawScope.drawPortal() {
    val request = requests.firstOrNull { request ->
      counts(request) && request.host != null && request.page != null &&
        request.host.roleOf(request.page) == FluidPageHostState.PageRole.Upper
    } ?: return
    val host = request.host ?: return
    if (!drawerAt.isSpecified) return
    if (portalAt.isSpecified) layer?.let { (portalAt - drawerAt).let { at -> translate(at.x, at.y) { drawLayer(it) } } }
    // L'immagine in viaggio c'è solo durante lo zoom (fuori lo strato terrebbe l'ultimo fotogramma).
    if (host.zoom != null && overlayAt.isSpecified) {
      overlayLayer?.let { (overlayAt - drawerAt).let { at -> translate(at.x, at.y) { drawLayer(it) } } }
    }
  }
}

internal val LocalFluidAdaptiveFullScreen = staticCompositionLocalOf<AdaptiveFullScreen?> { null }

/**
 * La pagina di un host dentro la navigazione adattiva (F8.57): se copre, ha il riquadro della navigazione
 * ([AdaptiveFullScreen.coverRect], anche oltre i bordi dell'host) e, quando è la pagina sopra, si registra nello strato che la
 * navigazione disegna sopra di sé invece di disegnarsi qui. Le altre pagine si disegnano come sempre. Senza navigazione
 * adattiva attorno non fa niente.
 */
internal fun Modifier.adaptiveFullScreenPage(
  holder: AdaptiveFullScreen?, host: FluidPageHostState, page: Any,
): Modifier = if (holder == null) this else this
  .layout { measurable, constraints ->
    val rect = holder.coverRect(host, page)
    if (rect == null) {
      val content = measurable.measure(constraints)
      return@layout layout(content.width, content.height) { content.place(0, 0) }
    }
    val content = measurable.measure(Constraints.fixed(rect.width.roundToInt().coerceAtLeast(0),
      rect.height.roundToInt().coerceAtLeast(0)))
    layout(constraints.maxWidth, constraints.maxHeight) { content.place(rect.left.roundToInt(), rect.top.roundToInt()) }
  }
  .onGloballyPositioned {
    if (holder.covering(host, page)) it.positionInRoot().let { at -> if (holder.portalAt != at) holder.portalAt = at }
  }
  .drawWithContent {
    val layer = holder.layer
    if (layer != null && holder.portals(host, page)) layer.record { this@drawWithContent.drawContent() } else drawContent()
  }

/** Il contenuto di [page], spostato della colonna mentre un'altra pagina copre ([AdaptiveFullScreen.insetFor]). */
internal fun Modifier.adaptiveFullScreenInset(
  holder: AdaptiveFullScreen?, host: FluidPageHostState, page: Any,
): Modifier = if (holder == null) this else adaptiveInset { holder.insetFor(host, page) }

/** La barra dell'host, spostata della colonna mentre una pagina copre ([AdaptiveFullScreen.barInset]). */
internal fun Modifier.adaptiveFullScreenBar(holder: AdaptiveFullScreen, host: FluidPageHostState): Modifier =
  adaptiveInset { holder.barInset(host) }

private fun Modifier.adaptiveInset(inset: () -> Int): Modifier = layout { measurable, constraints ->
  val dx = inset().coerceIn(0, constraints.maxWidth)
  if (dx == 0) {
    val content = measurable.measure(constraints)
    return@layout layout(content.width, content.height) { content.place(0, 0) }
  }
  val content = measurable.measure(constraints.offset(horizontal = -dx))
  layout(constraints.maxWidth, content.height) { content.placeRelative(dx, 0) }
}

/** L'immagine che viaggia dalla miniatura (lo strato dello zoom dell'host): sopra la navigazione con la pagina che copre. */
internal fun Modifier.adaptiveFullScreenOverlay(holder: AdaptiveFullScreen?, host: FluidPageHostState): Modifier =
  if (holder == null) this else this
    .onGloballyPositioned {
      if (holder.covers(host)) it.positionInRoot().let { at -> if (holder.overlayAt != at) holder.overlayAt = at }
    }
    .drawWithContent {
      val layer = holder.overlayLayer
      if (layer != null && holder.portals(host, host.upper)) layer.record { this@drawWithContent.drawContent() }
      else drawContent()
    }

/**
 * Chiede alla [FluidAdaptiveNavigation] che contiene la pagina **tutto lo schermo**, come fa di serie un `FluidFileViewer`
 * (F8.57): da 600 dp in su la pagina copre il rail, la tab bar in alto o la barra laterale mentre è davanti, come Quick
 * Look su iPad, e li scopre quando la si chiude; la navigazione non si sposta e non cambia misura. Sotto i 600 dp non cambia
 * niente (la pillola resta com'è). Fuori da una navigazione adattiva, in una pagina nascosta (una scheda non scelta), in
 * un host dentro la pagina di un altro host o con [enabled] falso non fa niente.
 *
 * Va attorno al contenuto della rotta: `composable("lettore") { FluidAdaptiveNavigationFullScreen { Reader() } }`. Il
 * [content] riceve la pagina dal bordo dello schermo; le barre di `FluidScreen` non contano la fascia della capsula in alto
 * e si disegnano nella pagina (non nella barra dell'host), così coprono anche loro. Gli elementi dell'app fuori dagli host
 * delle pagine (una testata sopra un `FluidNavHost`), a pagina ferma, sono larghi quanto la navigazione.
 */
@Composable
fun FluidAdaptiveNavigationFullScreen(enabled: Boolean = true, content: @Composable () -> Unit) {
  val covers = AdaptiveFullScreenRequest(enabled, fileViewer = false)
  if (covers) AdaptiveFullScreenLocals(content) else content()
}

/** Le barre della pagina che copre: dalla cima della finestra e nella pagina, che sta sopra la navigazione. */
@Composable
internal fun AdaptiveFullScreenLocals(content: @Composable () -> Unit) =
  CompositionLocalProvider(LocalFluidTopChromeBand provides 0.dp, LocalFluidPageBar provides null, content = content)

/** La richiesta, e se adesso la pagina copre. */
@Composable
internal fun AdaptiveFullScreenRequest(enabled: Boolean, fileViewer: Boolean): Boolean {
  val holder = LocalFluidAdaptiveFullScreen.current ?: return false
  if (!enabled || LocalFluidPagePreparing.current) return false
  val space = LocalSharedPage.current
  DisposableEffect(holder, space, fileViewer) {
    val request = AdaptiveFullScreen.Request(space?.host, space?.page, fileViewer)
    holder.requests += request
    onDispose { holder.requests -= request }
  }
  return holder.wide && (holder.fileViewers || !fileViewer) && space?.host?.enclosingPage == null
}

/**
 * Mantiene una sola dichiarazione delle destinazioni quando la finestra cambia misura. La pagina resta composta,
 * la rotta appartiene all'app e la preferenza per il pannello sopravvive alla ricreazione dell'Activity.
 * Il contenuto riceve gli spazi liberi sopra e sotto e viene disposto accanto alla colonna. Su immagini e fondali
 * a tutta larghezza [fluidBackgroundExtension] continua la pagina sotto il vetro.
 * Il rail, la tab bar in alto e la barra laterale stanno sotto la barra di stato, come la barra in alto di [FluidScreen]
 * (F6B.12): la pagina resta a finestra intera e conta da sé la barra di stato. Se un antenato ha già consumato la barra di
 * stato (`safeDrawingPadding`, la regola di prima), non si conta due volte.
 * **La barra di navigazione del sistema** (F8.77, M-89 di Pampa Mail) vale lo stesso in fondo: la pillola e il rail stanno
 * sopra di lei, come `FluidBottomBar`, e la pagina resta a finestra intera e ci scorre sotto, contandola da sé come la barra
 * di stato (`FluidScreen` lo fa: l'ultima riga resta sopra la pillola). Lo spazio in fondo che il contenuto riceve è quello
 * della pillola sopra la barra di sistema, la barra esclusa, come [LocalFluidBottomInset]. Un'app che la toglie ancora al
 * contenitore (`navigationBarsPadding`) ha la pillola allo stesso posto: la parte consumata non si conta due volte.
 * **La barra di sistema ai lati** (tre tasti col telefono in orizzontale): la pillola la conta ai due fianchi (F8.77); dalla
 * R7-C3 il rail e la barra laterale con le sezioni stanno dopo quella sul fianco d'inizio (a destra in una lingua da destra
 * a sinistra), e la pagina comincia dopo di loro e dei tasti; anche qui la parte che un antenato ha già consumato non si
 * conta due volte. Fino alla R7 il rail e il ☰ finivano sotto i tasti. I tasti sul fianco opposto (sopra la pagina) e i
 * ritagli dello schermo restano com'erano: li applica l'app al contenitore. La tab bar in alto e la barra laterale di
 * prima (da 1000 dp) non cambiano.
 *
 * **Il registro della chrome** (F8.77, M-91 di Pampa Mail): le pagine dentro la navigazione si registrano in un registro
 * suo, in cui la pillola trova la capsula della selezione. La navigazione stessa si registra in quello di fuori
 * ([LocalFluidChromeController], per esempio della radice dell'app) come una pagina col fondale del suo contenuto: i modali
 * e gli avvisi montati alla radice con `activeBackdrop` di quel registro, sopra una destinazione, rifrangono lei.
 * Sul tablet il fondale esterno comprende anche il rail o la barra laterale. La barra stessa continua
 * a leggere la sola pagina.
 *
 * **In cima la pillola è aperta** (F8.77, M-90 di Pampa Mail): quando la lista della `FluidScreen` davanti torna in cima,
 * anche con un salto programmato che non passa dallo scorrimento annidato, la pillola ripiegata si riapre.
 * Dove la navigazione toglie spazio alla pagina (la colonna del rail e della barra laterale, per tutta l'altezza, barra
 * di stato compresa) mette lo sfondo del tema, `MaterialTheme.colorScheme.background`: la finestra non si vede mai
 * (scelta di Alessio del 22 novembre 2026). Un fondale che vuole continuare sotto il vetro, come su iPad, usa
 * [fluidBackgroundExtension]: la sua estensione si disegna sopra lo sfondo di serie, e vince.
 * Nella forma «tab bar in alto» le barre delle pagine stanno **sotto** la capsula, non dietro (scelta di Alessio del 22
 * novembre 2026: «le sovrapposizioni di elementi UI sono da evitare quanto più possibile»): [FluidScreen] e la barra
 * dell'host delle pagine contano la sua fascia come la barra di stato ([LocalFluidTopChromeBand]), e il contenuto ci
 * scorre sotto. Un contenuto che non è una [FluidScreen] usa `insets.top`, come prima.
 *
 * **Sotto i 600 dp la pillola si rimpicciolisce scorrendo** (F8.45, richiesta E-27 di Pampa Archive), come la barra a DSL
 * con [rememberFluidFloatingTabBarScrollConnection] e come la tab bar di iOS 26 col «minimize on scroll»: lo scorrimento
 * della pagina attiva arriva da sé alla pillola, senza niente da collegare. Si rimpicciolisce dopo 50 dp scorsi in giù,
 * torna grande dopo 8 dp in su o tirando in cima; un cambio di scheda la riapre. [tabBarInlineBehavior] `Never` la tiene
 * sempre grande, come prima della 4.0 (F8.45). Sopra i 600 dp (rail, tab bar in alto, barra laterale) non cambia niente.
 */
@Composable
fun FluidAdaptiveNavigation(
  items: List<FluidTabItem>,
  selectedRoute: String?,
  onSelect: (FluidTabItem) -> Unit,
  modifier: Modifier = Modifier,
  onReselect: (FluidTabItem) -> Unit = {},
  tabBarInlineBehavior: FluidFloatingTabBarInlineBehavior = FluidFloatingTabBarInlineBehavior.OnScrollDown,
  content: @Composable (PaddingValues) -> Unit,
) = FluidAdaptiveNavigation(items, selectedRoute, onSelect, modifier, onReselect, searchBarContent = null,
  searchActivation = FluidTabSearchActivation.Automatic, tabBarInlineBehavior = tabBarInlineBehavior, content = content)

/**
 * La navigazione adattiva **con la ricerca** (F8.37, domanda 1 di Pampa Archive): la stessa dichiarazione di sempre, più
 * una voce con [FluidTabItem.role] `FluidTabRole.Search` e il campo, scritto una volta sola per tutte le forme.
 *
 * - **Sotto i 600 dp** la voce è **il tondo della ricerca** a destra della pillola, come nella tab bar di iOS 26 (con una
 *   voce `Prominent` rientra fra le schede col suo nome). Con [searchActivation] `SearchTabSelection` e un
 *   [searchBarContent] sceglierla apre il campo nel tondo, come la barra a DSL: il gruppo si raccoglie, il campo prende il
 *   fuoco, e Indietro torna all'ultima destinazione visitata.
 * - **Sopra i 600 dp** la ricerca è **una destinazione come le altre**, come su iPadOS: una riga del rail e della barra
 *   laterale, al suo posto nell'elenco; nella tab bar in alto **la lente in fondo**, senza scritta (la ricerca «fissata»
 *   in fondo alla tab bar di iPadOS, e il tondo del telefono). Scelta, **lo stesso [searchBarContent] sta in cima alla
 *   pagina**, centrato, sotto la navigazione, in un vetro a capsula: prende il fuoco, e Indietro torna alla destinazione
 *   di prima. La pagina lo conta come la fascia della tab bar in alto: `insets.top`, e le barre di [FluidScreen] stanno
 *   sotto il campo, non dietro.
 *
 * [searchBarContent] riceve un `Modifier` che porta il vetro e il fuoco: va sul campo o su un suo antenato, come nella
 * barra. Con `Automatic` (o senza [searchBarContent]) la voce resta il tondo e una destinazione, e il campo è della pagina.
 * Un overload e non due parametri in coda: [searchActivation] non ha valore di serie, quindi nessuna chiamata di prima
 * arriva qui, e l'altra firma è questa con `Automatic` e nessun campo.
 *
 * [tabBarInlineBehavior] come nell'altra firma (F8.45): sotto i 600 dp la pillola si rimpicciolisce scorrendo in giù, e
 * `Never` la tiene grande. Col campo della ricerca aperto nel tondo la barra resta aperta, come la barra a DSL.
 */
@Composable
fun FluidAdaptiveNavigation(
  items: List<FluidTabItem>,
  selectedRoute: String?,
  onSelect: (FluidTabItem) -> Unit,
  modifier: Modifier = Modifier,
  onReselect: (FluidTabItem) -> Unit = {},
  searchBarContent: (@Composable (Modifier) -> Unit)? = null,
  searchActivation: FluidTabSearchActivation,
  tabBarInlineBehavior: FluidFloatingTabBarInlineBehavior = FluidFloatingTabBarInlineBehavior.OnScrollDown,
  content: @Composable (PaddingValues) -> Unit,
) = FluidAdaptiveNavigation(
  items, selectedRoute, onSelect, FluidAdaptiveNavigationOptions(), modifier, onReselect,
  searchBarContent, searchActivation, tabBarInlineBehavior, content,
)

/**
 * La navigazione adattiva con [options] per aggiungere un'azione primaria e tenere il rail sugli schermi larghi.
 * Nella pillola l'azione usa [FluidStandaloneAnchor.PinnedEnd]: resta al bordo finale, anche quando si ripiega.
 * Se c'è un'azione, ricerca e destinazione prominente stanno fra le schede del telefono. Con
 * [searchActivation] `SearchTabSelection`, il [searchBarContent] si apre in cima alla pagina anche sul telefono.
 * Con una lista [items] vuota viene mostrata la sola pagina.
 */
@Composable
fun FluidAdaptiveNavigation(
  items: List<FluidTabItem>,
  selectedRoute: String?,
  onSelect: (FluidTabItem) -> Unit,
  options: FluidAdaptiveNavigationOptions,
  modifier: Modifier = Modifier,
  onReselect: (FluidTabItem) -> Unit = {},
  searchBarContent: (@Composable (Modifier) -> Unit)? = null,
  searchActivation: FluidTabSearchActivation = FluidTabSearchActivation.Automatic,
  tabBarInlineBehavior: FluidFloatingTabBarInlineBehavior = FluidFloatingTabBarInlineBehavior.OnScrollDown,
  content: @Composable (PaddingValues) -> Unit,
) {
  val primaryAction = options.primaryAction
  val hasAction = primaryAction != null
  var sidebar by rememberSaveable { mutableStateOf(false) }
  // F8.81 (M-97): la barra laterale con le sezioni. La ripiega a mano ([userCollapsed]) e l'apertura sopra la pagina
  // ([overlayOpen]) sopravvivono alla rotazione; un cambio di `collapsed` dall'app le rimette come vuole lei.
  val sections = options.sidebar?.takeIf { items.isNotEmpty() }
  var userCollapsed by rememberSaveable { mutableStateOf(false) }
  var overlayOpen by rememberSaveable { mutableStateOf(false) }
  var appCollapsed by rememberSaveable { mutableStateOf(sections?.collapsed ?: false) }
  if (sections != null && sections.collapsed != appCollapsed) {
    appCollapsed = sections.collapsed
    userCollapsed = false
    overlayOpen = false
  }
  val published = rememberGlassBackdrop()
  val namespace = rememberFluidGlassNamespace()
  // La navigazione adattiva è una shell: il pannello pubblica qui la sostituzione.
  // Solo la forma Bottom monta una tab bar e la prende, anche in una galleria con una shell esterna.
  val outerChrome = LocalFluidChromeController.current
  val chrome = if (items.isEmpty()) outerChrome else rememberFluidChromeController()
  // F8.77 (M-91 di Pampa Mail): il registro suo resta (la pillola vi prende la capsula della selezione delle sue pagine),
  // ma la navigazione si registra in quello di fuori come una pagina, col fondale di tutto il suo contenuto: i modali e gli
  // avvisi montati alla radice, che leggono quel registro, sopra una destinazione rifrangono lei e non il fondale di
  // riserva. Come una FluidScreen: solo se nessuna schermata di fuori serve già lo stesso registro, e davanti quando la sua
  // pagina è davanti (una pagina di dettaglio sopra, registrata dopo, vince l'elezione).
  val publishes = items.isNotEmpty() && !LocalFluidPagePreparing.current &&
    fluidScreenServesChrome(outerChrome, LocalFluidScreenChrome.current)
  // F8.37: la ricerca. Il campo in pagina vale sopra i 600 dp; sotto lo apre la tab bar, nel tondo.
  val searchItem = items.firstOrNull { it.role == FluidTabRole.Search }
  val searching = searchItem != null && selectedRoute == searchItem.route
  val fieldWanted = searching && searchActivation == FluidTabSearchActivation.SearchTabSelection && searchBarContent != null
  // L'ultima destinazione che non è la ricerca: il ritorno di Indietro. Sopravvive alla ricreazione, come la rotta.
  var lastRoute by rememberSaveable { mutableStateOf<String?>(null) }
  if (!searching && items.any { it.route == selectedRoute }) SideEffect { lastRoute = selectedRoute }
  var fieldHeight by remember { mutableStateOf(FluidSearchFieldDefaults.Height) }
  // F8.45 (E-27 di Pampa Archive): la connessione della pillola, la stessa della barra a DSL (50 dp per rimpicciolirsi,
  // 8 dp per tornare). Sta qui fuori perché la pagina la porta nel suo `nestedScroll` e la barra la legge.
  val tabScroll = rememberFluidFloatingTabBarScrollConnection(inlineBehavior = tabBarInlineBehavior)
  if (publishes && outerChrome != null) {
    val registration = remember { Any() }
    DisposableEffect(outerChrome, registration) {
      outerChrome.registerBackdrop(registration, published)
      onDispose { outerChrome.unregisterBackdrop(registration) }
    }
    SideEffect { outerChrome.updateBackdrop(registration, published) }
    val front by LocalFluidRouteFront.current
    LaunchedEffect(outerChrome, registration, front) { outerChrome.setBackdropFront(registration, front) }
  }
  // F8.57 (E-33 di Pampa Archive): le pagine che chiedono tutto lo schermo. Una navigazione senza voci è la sola pagina:
  // lascia passare le richieste a quella di fuori.
  val outerFullScreen = LocalFluidAdaptiveFullScreen.current
  val fullScreen = if (items.isEmpty() && outerFullScreen != null) outerFullScreen else remember { AdaptiveFullScreen() }
  if (items.isNotEmpty()) fullScreen.fileViewers = options.fullScreenFileViewers
  // R7-C3 (review R7, W2 difetto 2): la barra di sistema sul fianco d'inizio (tre tasti con il telefono in orizzontale),
  // la parte che gli antenati non hanno già tolto. Il rail e la barra laterale con le sezioni stanno dopo di lei, e la
  // pagina dopo di loro. Quello che gli antenati hanno consumato lo dice `onConsumedWindowInsetsChanged`; si legge in
  // misura e in disegno, mai in composizione: un cambio sposta la colonna senza ricomporre niente.
  val consumedOutside = remember { mutableStateOf(WindowInsets(0, 0, 0, 0)) }
  val navigationKeys = WindowInsets.navigationBars
  val keysDirection = LocalLayoutDirection.current
  val keysDensity = LocalDensity.current
  val sideKeys: () -> Dp = remember(navigationKeys, consumedOutside, keysDensity, keysDirection) {
    {
      val free = navigationKeys.only(WindowInsetsSides.Start).exclude(consumedOutside.value)
      with(keysDensity) { (free.getLeft(this, keysDirection) + free.getRight(this, keysDirection)).toDp() }
    }
  }
  BoxWithConstraints(modifier.fillMaxSize().onConsumedWindowInsetsChanged {
    if (consumedOutside.value != it) consumedOutside.value = it
  }) {
   val window = maxHeight
   val form = adaptiveForm(maxWidth, sidebar, options.keepRailOnWideScreens, sections = sections != null)
   // E-177. La barra laterale legge la pagina. Chi sta sopra la navigazione legge invece la scena
   // intera, barra compresa, nelle coordinate della finestra. Si registra solo su richiesta e si
   // riproduce lo stesso disegno a schermo. La barra in basso e quella in alto usano la sola pagina.
   val separate = publishes && (form == AdaptiveForm.Rail || form == AdaptiveForm.Sections || form == AdaptiveForm.Sidebar)
   val backdrop = if (separate) rememberGlassBackdrop() else published
   val scene = if (separate) Modifier.graphicsLayer().scrimBackdrop(checkNotNull(published.layerBackdrop)) else Modifier
   // La barra di stato (scelta di Alessio del 22 novembre 2026, sulle riprese di F6B.12: il rail saliva sotto l'ora).
   // Il riquadro interno è più basso della finestra di quanto resta della barra dopo ciò che gli antenati hanno già
   // consumato: la chrome vive lì dentro, la pagina torna a finestra intera. Si legge in misura, giusto dal primo
   // fotogramma; senza barra di stato (o già consumata) tutto è com'era.
   // F8.57: dopo tutto il resto la pagina che copre la navigazione (vedi AdaptiveFullScreen.drawPortal). Si registra nel suo
   // host e si disegna qui, dove l'host l'ha posata; i tocchi e TalkBack la trovano al suo posto nel contenuto.
   BoxWithConstraints(Modifier.fillMaxSize().then(scene).windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top))
     .then(if (items.isEmpty()) Modifier else Modifier.onGloballyPositioned {
       it.positionInRoot().let { at -> if (fullScreen.drawerAt != at) fullScreen.drawerAt = at }
     }.drawWithContent {
       drawContent()
       with(fullScreen) { drawPortal() }
     })) {
    val statusTop = (window - maxHeight).value.coerceAtLeast(0f).dp
    val wide = form == AdaptiveForm.Top || form == AdaptiveForm.Sidebar
    val reduced = LocalFluidMotionPolicy.current.reducedMotion
    // F8.81: aperta accanto alla pagina se l'app la vuole aperta, se non l'hanno ripiegata a mano e se la finestra ha posto
    // (840 dp); se no ripiegata in icone. Il movimento sta qui, fuori dalla barra: una pagina che copre (F8.57) non lo azzera.
    val sectionsForm = form == AdaptiveForm.Sections && sections != null
    val docked = sectionsForm && fluidSidebarDocked(maxWidth, sections!!.collapsed || userCollapsed)
    if (overlayOpen && (!sectionsForm || docked)) overlayOpen = false
    val sideMotion = remember { AdaptiveSidebarMotion(docked) }
    if (sideMotion.docked != docked) sideMotion.docked = docked
    // ENG-NEW-01: la corsa della barra accanto alla pagina cambia la larghezza della pagina (anche col ☰ che la ripiega a
    // mano): le righe dell'engine lasciano la molla di posizione dal fotogramma della decisione a uno dopo l'arrivo. La
    // barra aperta sopra la pagina (`overlay`) non cambia la larghezza di nessuno.
    val dockResize = remember { FluidPaneResize() }
    val dockRun = remember(dockResize, docked) { dockResize.ask() }
    LaunchedEffect(sideMotion, docked, reduced) {
      val to = if (docked) 1f else 0f
      if (reduced) sideMotion.dock.snapTo(to) else sideMotion.dock.animateTo(to, FluidSidebarTravel)
      dockResize.settle(dockRun)
    }
    LaunchedEffect(sideMotion, overlayOpen, reduced) {
      val to = if (overlayOpen) 1f else 0f
      if (reduced) sideMotion.overlay.snapTo(to) else sideMotion.overlay.animateTo(to, FluidSidebarTravel)
    }
    // La finestra che cambia misura (una rotazione, la finestra divisa) porta la barra dove deve stare, senza corsa: come
    // le colonne di iPadOS, che girano con lo schermo. Composto dopo, vince sulla corsa partita nello stesso passo.
    LaunchedEffect(sideMotion, maxWidth, sectionsForm) {
      sideMotion.dock.snapTo(if (docked) 1f else 0f)
      // ENG-NEW-01: lo scatto ferma la corsa a metà (che non si spegnerebbe più): la spegne lui.
      dockResize.settle(dockRun)
    }
    val density = LocalDensity.current.density
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val stage = if (!wide || items.isEmpty()) null else remember(maxWidth, maxHeight, density, rtl, items.size, hasAction) {
      AdaptiveStage(AdaptivePoses(maxWidth.value, maxHeight.value, items.size, hasAction), density, rtl, namespace, sidebar)
    }
    val start = remember(form == AdaptiveForm.Rail, sectionsForm, items.isEmpty(), stage, sideMotion, sideKeys) {
      {
        when {
          items.isEmpty() -> 0.dp
          // F8.81: la colonna della barra laterale, letta in layout a ogni fotogramma della corsa.
          // R7-C3: dopo i tasti di sistema sul fianco d'inizio, come il rail.
          sectionsForm -> sideKeys() + sideMotion.column()
          stage != null -> stage.poses.inset(stage.current()).dp
          form == AdaptiveForm.Rail -> sideKeys() + FluidPaneSizes().rail
          else -> 0.dp
        }
      }
    }
    // F8.57 (E-33 di Pampa Archive): da 600 dp in su una pagina può coprire la navigazione, come Quick Look su iPad (vedi
    // AdaptiveFullScreen). Sotto, la pillola resta com'è. La colonna non si apre e non si chiude mai: copre la pagina.
    val portal = rememberGraphicsLayer()
    val pxDensity = LocalDensity.current
    val flight = rememberGraphicsLayer()
    if (items.isNotEmpty()) {
      val yields = form != AdaptiveForm.Bottom
      if (fullScreen.wide != yields) fullScreen.wide = yields
      fullScreen.layer = portal
      fullScreen.overlayLayer = flight
      fullScreen.column = { with(pxDensity) { start().roundToPx() } }
    }
    // F8.57: coperta del tutto, la navigazione non si compone: TalkBack non la trova e il dito arriva alla pagina che copre.
    // Mentre la pagina arriva o se ne va la navigazione c'è, intera e ferma, sotto di lei.
    val covered by remember(fullScreen) { derivedStateOf { fullScreen.wide && fullScreen.cover() >= 1f } }
    // F8.87 (M-100 di Pampa Mail): dentro la pagina di un host (il guscio di Mail ha un host solo, e la navigazione sta nella
    // sua pagina delle zone) la barra in alto di una pagina a una colonna la disegna l'host, sopra la pagina intera e quindi
    // sopra questa navigazione: la sua fascia «Torna all'inizio» prendeva il tocco della metà alta del ☰. Le si dice dove
    // finisce la colonna e quanto copre la barra laterale aperta a mano, perché non ci passi sopra né col vetro né coi tocchi
    // (vedi FluidPageBarNavigation). Sotto i 600 dp (la pillola) niente.
    val pageBar = LocalFluidPageBar.current?.host
    // PS-03 (R36): la stessa navigazione dice alla barra dell'host anche la sua fascia in alto, più sotto (dopo `pageBand`).
    var navigationForBar: FluidPageBarNavigation? = null
    if (pageBar != null && items.isNotEmpty() && form != AdaptiveForm.Bottom) {
      val toBar = remember(pageBar) { FluidPageBarNavigation() }
      navigationForBar = toBar
      toBar.column = remember(start, pxDensity) { { with(pxDensity) { start().toPx() } } }
      toBar.cover = remember(start, pxDensity, sideMotion, sectionsForm, sideKeys) {
        {
          val open = sideMotion.overlay.value
          val over = if (sectionsForm && open > 0f) {
            sideKeys() + FluidNavigationSidebarDefaults.Margin * 2 + fluidSidebarWidth(open)
          } else {
            0.dp
          }
          with(pxDensity) { maxOf(start(), over).toPx() }
        }
      }
      // F8.93 (M-104 di Pampa Mail): dove sta il vetro della barra aperta a mano (AdaptiveSectionsSidebar: sotto la barra di
      // stato, dentro il margine, largo quanto la corsa), così la barra dell'host si taglia con la sua forma e non con una
      // striscia alta quanto lei: sopra il vetro e nel margine alla sua destra la fascia della barra resta.
      toBar.glass = remember(pxDensity, sideMotion, sectionsForm, statusTop, sideKeys) {
        {
          val open = sideMotion.overlay.value
          if (!sectionsForm || open <= 0f) {
            null
          } else {
            with(pxDensity) {
              // R7-C3: il vetro sta dopo i tasti di sistema sul fianco d'inizio (AdaptiveSectionsSidebar).
              val margin = (sideKeys() + FluidNavigationSidebarDefaults.Margin).toPx()
              FluidPageBarGlass(
                start = margin,
                top = (statusTop + FluidNavigationSidebarDefaults.Margin).toPx(),
                end = margin + fluidSidebarWidth(sideMotion.reveal()).toPx(),
                shape = FluidNavigationSidebarGlassShape,
              )
            }
          }
        }
      }
      // F8.87b: aperta a mano, la barra laterale vela anche la barra dell'host, che non risponde e TalkBack non legge (come
      // su iPadOS, e come un modale dell'engine). Lo stesso velo della pagina, nella stessa proporzione della corsa.
      val veil = GlassPaintedScrim.color(GlassDefaults.isDarkSurface())
      toBar.veil = remember(sideMotion, sectionsForm, veil) {
        if (!sectionsForm) {
          { Color.Transparent }
        } else {
          { veil.copy(alpha = veil.alpha * sideMotion.overlay.value.coerceIn(0f, 1f)) }
        }
      }
      val modal = sectionsForm && overlayOpen && !covered
      SideEffect {
        toBar.modal = modal
        toBar.dismiss = { overlayOpen = false }
      }
      DisposableEffect(pageBar, toBar) {
        pageBar.navigation = toBar
        onDispose { if (pageBar.navigation === toBar) pageBar.navigation = null }
      }
    }
    val asked = items.isNotEmpty() && fullScreen.asked()
    val ground = fluidOpaqueThemeBackground()
    // La fascia in alto della capsula (F6B.12): si stringe mentre la capsula va di lato verso la barra laterale. Derivata,
    // così la pagina si ricompone solo quando la fascia cambia, non a ogni passo del piano di vetro.
    val band by remember(stage) {
      derivedStateOf { if (stage == null) 0.dp else ((stage.poses.top.bottom + edge) * (1f - stage.poses.slide(stage.current()))).dp }
    }
    // Il campo sta in cima alla pagina quando la ricerca non occupa il tondo della pillola.
    val pageField = fieldWanted && (form != AdaptiveForm.Bottom || hasAction)
    // F8.45: solo la pillola ascolta lo scorrimento. Nelle altre forme la pagina non la porta; tornando sotto i 600 dp la
    // pillola riparte grande e senza il fermo del vetro di uno scorrimento rimasto a metà.
    val pill = form == AdaptiveForm.Bottom && items.isNotEmpty()
    LaunchedEffect(tabScroll, pill) {
      if (!pill) {
        tabScroll.settle()
        tabScroll.expand()
      }
    }
    // F8.77 (M-90 di Pampa Mail): la pillola si riapre da sé quando la lista davanti torna in cima, comunque ci arrivi. Un
    // salto programmato (il secondo tocco sulla scheda, «3 nuove in alto») non passa dallo scorrimento annidato: lo dice la
    // FluidScreen davanti al suo registro, che è questo ([FluidChromeController.revealBottomBar]). Come la tab bar di iOS col
    // «minimize on scroll»: in cima è grande. Con la ricerca aperta (`locked`) la piega resta di chi la tiene.
    if (pill && tabBarInlineBehavior == FluidFloatingTabBarInlineBehavior.OnScrollDown && chrome != null) {
      LaunchedEffect(tabScroll, chrome) {
        snapshotFlow { chrome.reveals.intValue }.drop(1).collect { if (!tabScroll.locked) tabScroll.expand() }
      }
    }
    val fieldTop by remember(stage) { derivedStateOf { maxOf(band, edge.dp) } }
    val pageBand by remember(stage, pageField) {
      derivedStateOf { if (pageField) fieldTop + fieldHeight + edge.dp else band }
    }
    // PS-03 (Pampa Sounds, R36): le pagine qui dentro contano `pageBand` come la barra di stato (LocalFluidTopChromeBand,
    // sotto); la loro barra in alto, se la disegna l'host fuori dalla navigazione, la riceve da qui. Scritta in composizione,
    // come la registrazione della barra: la barra dell'host si compone dopo le pagine e la trova nello stesso fotogramma.
    navigationForBar?.let {
      val bandForBar = fluidNavigationBarTopBand(form, pageBand)
      if (it.topBand != bandForBar) it.topBand = bandForBar
    }
    // F8.57: chi copre, arrivato fermo, allarga il contenuto (vedi AdaptiveFullScreen.settled); si torna stretti quando
    // nessuno copre più, a pagina già uscita.
    if (items.isNotEmpty()) LaunchedEffect(fullScreen) {
      snapshotFlow { fullScreen.asked() to fullScreen.atRest() }.collect { (wanted, rest) ->
        if (!wanted) fullScreen.settled = false else if (rest) fullScreen.settled = true
      }
    }
    // F8.81: il fondale della finestra, sotto la barra e sotto le pagine (un fondale solo, M-96), se l'app ne dà uno.
    val windowAmbient = if (sectionsForm) sections?.ambient else null
    val windowCanvas = if (windowAmbient != null) rememberGlassBackdrop() else null
    Box(Modifier.adaptiveWindowPage(statusTop)
      .then(if (items.isEmpty()) Modifier else Modifier.onPlaced { fullScreen.contentCoordinates = it })
      // F8.81: con la barra aperta a mano sopra la pagina TalkBack non cammina nella pagina velata, come col pannello ☰.
      // F8.87b: coi discendenti. In Compose 1.10 `hideFromAccessibility()` nasconde solo il nodo che lo porta, e le righe
      // della pagina restavano raggiungibili: si tolgono, come fa `fluidGlassModalObscured` sotto un modale.
      .then(if (sectionsForm && overlayOpen) Modifier.clearAndSetSemantics { hideFromAccessibility() } else Modifier)
      .glassBackdropSource(backdrop).adaptiveColumnGround(start, ground)) {
      if (windowAmbient != null && windowCanvas != null) FluidAmbientSource(windowAmbient, windowCanvas)
      CompositionLocalProvider(
        LocalBackgroundExtensionStart provides start,
        LocalFluidChromeController provides chrome,
        LocalFluidTopChromeBand provides pageBand,
        LocalFluidAdaptiveFullScreen provides fullScreen,
        LocalFluidAdaptiveColumnDrift provides if (sectionsForm) { { sideMotion.column() - sideMotion.restColumn() } } else null,
        LocalFluidWindowAmbient provides (windowCanvas != null),
        LocalFluidCanvasBackdrop provides (windowCanvas ?: LocalFluidCanvasBackdrop.current),
        LocalFluidVividCanvas provides (windowAmbient?.live != null || LocalFluidVividCanvas.current),
        LocalFluidPaneResizing provides (LocalFluidPaneResizing.current || dockResize.resizing(dockRun)),
      ) {
        Box(Modifier.fillMaxSize().then(if (pill) Modifier.nestedScroll(tabScroll) else Modifier).layout { measurable, constraints ->
          // F8.57: con una pagina che copre, ferma, il contenuto è largo quanto la navigazione; le altre pagine e le barre
          // degli host spostano il loro contenuto della colonna da sole (AdaptiveFullScreen.insetFor), e restano dov'erano.
          val dx = if (items.isNotEmpty() && fullScreen.widened()) 0 else start().roundToPx().coerceIn(0, constraints.maxWidth)
          val page = measurable.measure(constraints.offset(horizontal = -dx))
          layout(constraints.maxWidth, page.height) { page.placeRelative(dx, 0) }
        // F8.106 · La colonna del contenuto, accanto alla barra laterale o al rail: l'avviso in basso ci sta dentro.
        }.fluidNotificationColumn()) {
          val top = if (stage != null) (stage.poses.top.bottom + edge).dp + statusTop else 0.dp
          content(PaddingValues(
            top = if (pageField) maxOf(top, statusTop + pageBand) else top,
            bottom = if (items.isNotEmpty() && form == AdaptiveForm.Bottom) FluidTabBarDefaults.ContentInset else 0.dp,
          ))
        }
      }
    }
    if (items.isEmpty()) return@BoxWithConstraints
    // Il campo della ricerca in cima alla pagina (F8.37). F8.87b: composto prima della barra laterale, quindi sotto il suo
    // velo quando è aperta a mano: velato, i tocchi li prende il velo, e TalkBack non lo trova.
    // R37 · E-108 bis: il fuoco del campo è della scelta della ricerca, non del campo che rientra dopo una pagina chiusa
    // (con la pagina aperta l'app toglie il campo: la scelta si guarda senza di lui).
    val searchFocus = rememberFluidSearchTabFocus(searching && searchActivation == FluidTabSearchActivation.SearchTabSelection)
    if (pageField && searchBarContent != null && !covered) {
      AdaptivePageSearchField(
        backdrop, start, { fieldTop }, { if (it != fieldHeight) fieldHeight = it }, searchBarContent,
        hidden = sectionsForm && overlayOpen, focusOnEntry = searchFocus,
      )
    }
    if (!covered) when (form) {
      // F8.77 (M-89 di Pampa Mail): la pillola e il rail stanno sopra la barra di navigazione del sistema, come
      // `FluidBottomBar`; la pagina resta a finestra intera e ci scorre sotto. La parte già consumata da un antenato (l'app
      // che la toglie al contenitore, la regola di prima) non si conta due volte: il posto è lo stesso nei due casi.
      AdaptiveForm.Bottom -> CompositionLocalProvider(LocalFluidChromeController provides chrome) {
        FluidFloatingTabBarFromItems(items, selectedRoute, onSelect, tabScroll, backdrop,
          Modifier.align(Alignment.BottomCenter)
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(horizontal = FluidTabBarDefaults.HorizontalMargin)
            .padding(bottom = FluidTabBarDefaults.BottomMargin), onReselect,
          searchBarContent = searchBarContent, searchActivation = searchActivation, primaryAction = primaryAction)
      }
      AdaptiveForm.Rail -> FluidTabRail(
        items, selectedRoute, onSelect, backdrop,
        header = if (primaryAction != null) {
          {
            FluidGlassIconButton(onClick = primaryAction.onClick, backdrop = backdrop) {
              FluidIcon(primaryAction.icon, primaryAction.label)
            }
          }
        } else null,
        // R7-C3 (review R7, W2 difetto 2): anche i tasti di sistema sul fianco d'inizio, come la pillola conta i suoi.
        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Start))
          .padding(FluidSidebarDefaults.Margin),
        onReselect = onReselect,
      )
      // F8.81 (M-97): la barra laterale con le zone e le sezioni, aperta o ripiegata in icone.
      AdaptiveForm.Sections -> if (sections != null) AdaptiveSectionsSidebar(
        motion = sideMotion,
        items = items,
        selectedRoute = selectedRoute,
        sidebar = sections,
        primaryAction = primaryAction,
        backdrop = backdrop,
        expanded = docked || overlayOpen,
        overlay = overlayOpen,
        statusTop = statusTop,
        onToggle = {
          when {
            docked -> userCollapsed = true
            overlayOpen -> overlayOpen = false
            // Ripiegata a mano in una finestra che la vuole aperta: torna accanto alla pagina.
            userCollapsed && !sections.collapsed && fluidSidebarDocked(maxWidth, collapsed = false) -> userCollapsed = false
            else -> overlayOpen = true
          }
        },
        onDismiss = { overlayOpen = false },
        onSelectZone = {
          overlayOpen = false
          if (it.route == selectedRoute) onReselect(it) else onSelect(it)
        },
        onSelectSection = {
          overlayOpen = false
          sections.onSelect(it)
        },
        onPrimary = {
          overlayOpen = false
          primaryAction?.onClick?.invoke()
        },
      )
      else -> if (stage != null) {
        val tint = GlassDefaults.floatingTint()
        FluidGlassContainer(Modifier.fillMaxSize(), animation = FluidGlassAnimation.Custom(stage.spec)) {
          val plane = LocalFluidGlassContainer.current
          SideEffect { stage.plane = plane }
          LaunchedEffect(stage, sidebar, reduced) { stage.travel(sidebar, !reduced) }
          val target = stage.target
          val shape = if (target == stage.poses.side) ContinuousCornerShape(FluidRadius.Group) else FluidCapsuleShape
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.align(Alignment.TopStart).offset(target.left.dp, target.top.dp).size(target.width.dp, target.height.dp)
              .fluidGlassId(stage.id.id, namespace).fluidGlassPanel(backdrop, tint, shape, large = true))
          }
          Box(Modifier.fillMaxSize().layout { measurable, constraints ->
            val r = stage.current()
            val tabs = measurable.measure(Constraints.fixed(r.width.dp.roundToPx(), r.height.dp.roundToPx()))
            layout(constraints.maxWidth, constraints.maxHeight) { tabs.placeRelative(r.left.dp.roundToPx(), r.top.dp.roundToPx()) }
          }) {
            AdaptiveSidebarLight(stage)
            AdaptiveTabs(stage, items, selectedRoute, sidebar, primaryAction, { sidebar = !sidebar }) {
              if (it.route == selectedRoute) onReselect(it) else onSelect(it)
            }
          }
        }
      }
    }
    // F8.81: Indietro richiude prima la barra aperta a mano sopra la pagina.
    // F8.87 (M-101 di Pampa Mail): composto **solo mentre è aperta a mano** (la regola dei gestori della 3.0.6, come
    // `FluidDrawer` e i modali): entra nel dispatcher quando si apre, dopo i gestori che l'app ha già composto (il «chiudi la
    // mail accanto» di Mail), e vince su di loro. Sempre composto e spento, stava sotto di loro: Indietro chiudeva la mail, e
    // con lei la barra, invece della sola barra. Un gestore che l'app compone dopo l'apertura vince ancora, come ogni ultimo.
    if (sectionsForm && overlayOpen && !covered) FluidBackHandler { overlayOpen = false }
    if (pageField && searchBarContent != null) {
      // Composto dopo la pagina: con la pagina della ricerca che nasce nello stesso passo, Indietro tocca prima a lui.
      val keyboard = LocalSoftwareKeyboardController.current
      val back = items.firstOrNull { it.route == lastRoute && it.role != FluidTabRole.Search }
        ?: items.firstOrNull { it.role != FluidTabRole.Search }
      // F8.57: con una pagina a tutto schermo davanti (un visore aperto dai risultati) Indietro chiude prima lei. R37 · E-108:
      // anche con una pagina aperta davanti (la ricerca tornata davanti con un risultato aperto): è dell'host delle pagine.
      // Revisione della R37: contano gli host sotto la navigazione, non quelli che la contengono (vedi la tab bar).
      val enclosingHosts = fluidEnclosingPageHosts()
      // R37.1 · E-135: si fa da parte nello stesso istante in cui l'host lo dice, anche nel fotogramma in cui nasce.
      if (back != null) FluidChromeReturnBack(chrome, except = enclosingHosts, enabled = !asked) {
        keyboard?.hide()
        onSelect(back)
      }
    }
   }
  }
}

/**
 * Il campo della ricerca in cima alla pagina (F8.37), sopra i 600 dp: il [content] dell'app in un vetro a capsula, largo
 * quanto la pagina meno i margini e al più [FluidFloatingCapsuleDefaults.MaxWidth], centrato sulla pagina, a [top] dal
 * bordo alto del riquadro sotto la barra di stato. Segue la pagina mentre la colonna si apre ([start], letto in misura).
 * Alto almeno [FluidSearchFieldDefaults.Height]; se il testo grande lo allunga, l'altezza vera torna con [onHeight] e la
 * pagina la conta. Compare con la pagina della ricerca, senza viaggio (su iPad il campo è della pagina), e prende il fuoco
 * quando la ricerca è appena scelta ([focusOnEntry], R37 · E-108 bis): rientrando dopo una pagina chiusa sopra la ricerca
 * resta senza fuoco e senza tastiera.
 */
@Composable
private fun AdaptivePageSearchField(
  backdrop: GlassBackdropState, start: () -> Dp, top: () -> Dp, onHeight: (Dp) -> Unit,
  content: @Composable (Modifier) -> Unit,
  hidden: Boolean = false,
  focusOnEntry: FluidSearchTabFocus,
) {
  val focus = remember { FocusRequester() }
  val keyboard = LocalSoftwareKeyboardController.current
  val ink = rememberGlassInk()
  Layout(
    // F8.87b: [hidden] sotto il velo della barra laterale aperta a mano: TalkBack non lo trova, coi discendenti.
    modifier = Modifier.fillMaxSize().then(if (hidden) Modifier.clearAndSetSemantics { hideFromAccessibility() } else Modifier),
    content = {
      GlassInkContent(ink, fluidChromeInk()) {
        // Il vetro lo porta il modificatore, come nel tondo della tab bar: il campo dell'engine non se ne fa un altro.
        // Revisione della R37: e il fuoco va al campo dell'engine anche senza il modificatore (FluidSearchTabFocus.field).
        CompositionLocalProvider(LocalFluidSearchTabSurface provides true, LocalFluidSearchTabFocus provides focusOnEntry) {
          content(Modifier.fillMaxWidth().heightIn(min = FluidSearchFieldDefaults.Height)
            .fluidFloatingGlass(backdrop = backdrop, onPhoto = false, ink = ink).focusRequester(focus))
        }
      }
    },
  ) { measurables, constraints ->
    val left = start().roundToPx().coerceIn(0, constraints.maxWidth)
    val margin = edge.dp.roundToPx()
    val room = (constraints.maxWidth - left - 2 * margin).coerceAtLeast(0)
    val width = room.coerceAtMost(FluidFloatingCapsuleDefaults.MaxWidth.roundToPx())
    val minHeight = FluidSearchFieldDefaults.Height.roundToPx().coerceAtMost(constraints.maxHeight)
    val fields = measurables.map { it.measure(Constraints(width, width, minHeight, constraints.maxHeight)) }
    val height = fields.maxOfOrNull { it.height } ?: minHeight
    onHeight(height.toDp())
    val x = left + margin + (room - width) / 2
    val y = top().roundToPx()
    layout(constraints.maxWidth, constraints.maxHeight) { fields.forEach { it.placeRelative(x, y) } }
  }
  LaunchedEffect(Unit) {
    if (focusOnEntry.grant(chromeGives = true, fallback = focus)) keyboard?.show()
  }
}

/**
 * La fascia in alto che la navigazione adattiva occupa sopra le pagine, sotto la barra di stato: nella forma «tab bar in
 * alto» la capsula con i suoi margini (F6B.12). Le barre in alto dell'engine la contano come la barra di stato
 * ([fluidTopChromeInset]): i tasti e il titolo stanno sotto la capsula, e il contenuto ci scorre sotto, col bordo dello
 * scorrimento. Mentre la capsula va di lato per diventare la barra laterale si stringe fino a zero; zero nelle altre forme.
 * I fogli la rimettono a zero, perché stanno davanti alla capsula.
 */
internal val LocalFluidTopChromeBand = compositionLocalOf { 0.dp }

/**
 * Lo spazio in alto sopra la riga dei tasti di una barra dell'engine: la barra di stato (gli inset grezzi, come sempre) più
 * la fascia della tab bar in alto ([LocalFluidTopChromeBand]). Un punto solo, per `FluidScreen` e la barra dell'host.
 */
@Composable
internal fun fluidTopChromeInset(): Dp =
  WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + LocalFluidTopChromeBand.current

/** La pagina a finestra intera dentro il riquadro sotto la barra di stato: misurata più alta di [top] e posata più su. */
private fun Modifier.adaptiveWindowPage(top: Dp): Modifier = layout { measurable, constraints ->
  val dy = top.roundToPx()
  if (dy == 0 || !constraints.hasBoundedHeight) {
    val page = measurable.measure(constraints)
    return@layout layout(page.width, page.height) { page.place(0, 0) }
  }
  val page = measurable.measure(Constraints.fixed(constraints.maxWidth, constraints.maxHeight + dy))
  layout(constraints.maxWidth, constraints.maxHeight) { page.place(0, -dy) }
}

/**
 * Lo sfondo del tema nella colonna che la navigazione toglie alla pagina: largo quanto lo spostamento della pagina (lo
 * stesso arrotondamento), alto quanto la pagina a finestra intera, cioè anche sotto la barra di stato. Sta dentro la
 * registrazione del vetro, così il rail e la barra laterale ci posano sopra come sulla pagina, e sotto la pagina, così
 * l'estensione di [fluidBackgroundExtension] lo copre. A pagina intera (forma in basso, tab bar in alto) non disegna niente.
 */
private fun Modifier.adaptiveColumnGround(start: () -> Dp, color: Color) = drawBehind {
  val width = start().roundToPx().coerceIn(0, size.width.toInt()).toFloat()
  if (width <= 0f) return@drawBehind
  val left = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - width
  drawRect(color, topLeft = Offset(left, 0f), size = Size(width, size.height))
}

/**
 * L'inchiostro delle voci della tab bar in alto e della barra laterale (scelta di Alessio del 22 novembre 2026, sulle
 * riprese di F6B.12: in scuro, senza una `Surface` sopra la navigazione, le voci uscivano nere sul vetro scuro).
 * Se l'app ha dato un colore del contenuto (una `Surface`, o `LocalContentColor` a mano) vale il suo, come prima;
 * altrimenti l'inchiostro del tema, lo stesso del rail ([fluidChromeInk], `onSurface`). Senza nessuno che lo dia,
 * `LocalContentColor` vale il suo valore di serie, `Color.Black`: quello si legge come «nessun colore dato». Un'app che
 * desse proprio `Color.Black` avrebbe `onSurface`, che in chiaro è quasi lo stesso nero (#121214).
 */
@Composable
@ReadOnlyComposable
internal fun adaptiveTabsInk(): Color = LocalContentColor.current.takeIf { it != Color.Black } ?: fluidChromeInk()

private fun Modifier.adaptiveInk(clarity: Float) = graphicsLayer {
  alpha = clarity
  val blur = (1f - clarity) * 5.dp.toPx()
  renderEffect = if (blur > .25f) BlurEffect(blur, blur) else null
}

// Il rettangolo interno segue la lastra vera anche quando un nuovo tocco inverte la corsa.
@Composable
private fun AdaptiveSidebarLight(stage: AdaptiveStage) {
  val host = LocalGlassAdaptiveHost.current
  Box(Modifier.fillMaxSize().sidebarContentLight({ host }) { stage.poses.unfold(stage.current()) })
}

private class AdaptiveSelectionTracker(
  var lastRoute: String?,
  var hadSelection: Boolean,
  var lastX: Float,
  var lastY: Float,
)

@Composable
private fun AdaptiveTabs(
  stage: AdaptiveStage, items: List<FluidTabItem>, selected: String?, sidebar: Boolean,
  primaryAction: FluidNavigationPrimaryAction?,
  toggle: () -> Unit, select: (FluidTabItem) -> Unit,
) {
  val r = stage.current()
  val u = stage.poses.unfold(r)
  val clarity = stage.poses.ink(r)
  val labels = LocalFluidLabels.current
  val ink = adaptiveTabsInk()
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val slots = AdaptiveCells(r, u, primaryAction != null)
  // F8.37: la ricerca sta in fondo alla capsula (la ricerca «fissata» di iPadOS, come il tondo del telefono) e al suo posto
  // nella colonna; nel viaggio va dall'una all'altra insieme alle altre voci.
  val across = adaptiveAcrossOrder(items)
  val selectedIndex = items.indexOfFirst { it.route == selected }
  val maxSlot = items.lastIndex.coerceAtLeast(0).toFloat()
  val targetX = if (selectedIndex >= 0) across[selectedIndex].toFloat() else -1f
  val targetY = selectedIndex.toFloat()
  val indicatorX = remember { Animatable(if (selectedIndex >= 0) targetX else 0f, visibilityThreshold = 0.002f) }
  val indicatorY = remember { Animatable(if (selectedIndex >= 0) targetY else 0f, visibilityThreshold = 0.002f) }
  val indicatorAlpha = remember { Animatable(if (selectedIndex >= 0) 1f else 0f, visibilityThreshold = 0.002f) }
  // Holder non-state: traccia rotta e posizione precedenti senza ricomposizioni extra su cambi selezione/lista.
  val tracker = remember { AdaptiveSelectionTracker(selected, selectedIndex >= 0, targetX, targetY) }
  val routeChanged = selected != tracker.lastRoute
  val shiftedSameRoute = selectedIndex >= 0 && tracker.hadSelection && !routeChanged &&
    (targetX != tracker.lastX || targetY != tracker.lastY)
  val prevRouteStillAtSameSlot = tracker.lastRoute != null &&
    items.indexOfFirst { it.route == tracker.lastRoute }.let { idx ->
      idx >= 0 && across[idx].toFloat() == tracker.lastX && idx.toFloat() == tracker.lastY
    }
  val snapHide = selectedIndex < 0 && (reduced || !prevRouteStillAtSameSlot)
  val snapPos = selectedIndex >= 0 && (reduced || !tracker.hadSelection || shiftedSameRoute)
  LaunchedEffect(targetX, targetY, selected, reduced) {
    tracker.lastRoute = selected
    tracker.hadSelection = selectedIndex >= 0
    tracker.lastX = if (selectedIndex >= 0) targetX else -1f
    tracker.lastY = if (selectedIndex >= 0) targetY else -1f
    if (selectedIndex < 0) {
      if (snapHide) {
        if (indicatorAlpha.value != 0f || indicatorAlpha.isRunning) indicatorAlpha.snapTo(0f)
      } else if (indicatorAlpha.value > 0f || indicatorAlpha.isRunning) {
        indicatorAlpha.animateTo(0f, FluidMotion.fadeOut())
      }
    } else if (snapPos) {
      if (indicatorX.value != targetX || indicatorX.isRunning) indicatorX.snapTo(targetX)
      if (indicatorY.value != targetY || indicatorY.isRunning) indicatorY.snapTo(targetY)
      if (reduced) {
        if (indicatorAlpha.value != 1f || indicatorAlpha.isRunning) indicatorAlpha.snapTo(1f)
      } else if (indicatorAlpha.value < 1f || indicatorAlpha.isRunning) {
        indicatorAlpha.animateTo(1f, FluidMotion.fadeIn())
      }
    } else {
      coroutineScope {
        if (indicatorX.value != targetX || indicatorX.isRunning) launch { indicatorX.animateTo(targetX, FluidMotion.snappy()) }
        if (indicatorY.value != targetY || indicatorY.isRunning) launch { indicatorY.animateTo(targetY, FluidMotion.snappy()) }
        if (indicatorAlpha.value < 1f) launch { indicatorAlpha.animateTo(1f, FluidMotion.fadeIn()) }
      }
    }
  }
  // Le icone e le scritte prendono l'inchiostro da qui (FluidIcon e Text leggono LocalContentColor).
  CompositionLocalProvider(LocalContentColor provides ink) {
  Box(Modifier.fillMaxSize().fluidClip(if (u == 0f) FluidCapsuleShape else ContinuousCornerShape(FluidRadius.Group))) {
    if (primaryAction != null) {
      Box(
        Modifier.offset(pad.dp, pad.dp).size(row.dp)
          .fluidPressable(onClick = primaryAction.onClick, role = Role.Button),
        contentAlignment = Alignment.Center,
      ) {
        FluidIcon(primaryAction.icon, primaryAction.label, modifier = Modifier.adaptiveInk(clarity))
      }
    }
    Box(Modifier.offset(slots.toggleX.dp, pad.dp).size(row.dp)
      .fluidPressable(onClick = toggle, role = Role.Button), contentAlignment = Alignment.Center) {
      FluidIcon(if (u > 0f) FluidIcons.GridView else FluidIcons.Menu, if (sidebar) labels.closeDrawer else labels.drawer,
        modifier = Modifier.adaptiveInk(clarity))
    }
    Box(Modifier.offset(slots.x.dp, slots.y.dp).size(slots.viewportWidth.dp, slots.viewportHeight.dp)
      .horizontalScroll(rememberScrollState()).verticalScroll(rememberScrollState()).selectableGroup()) {
      Layout(
        modifier = Modifier.drawBehind {
          if (items.isEmpty()) return@drawBehind
          val drawAlpha = when {
            snapHide -> 0f
            reduced -> if (selectedIndex >= 0) 1f else 0f
            else -> indicatorAlpha.value
          }
          val a = .085f * clarity * drawAlpha
          if (a <= 0.001f) return@drawBehind
          val w = slots.width.dp.toPx().coerceAtLeast(1f)
          val h = row.dp.toPx()
          val stepX = slots.stepX.dp.toPx()
          val stepY = slots.stepY.dp.toPx()
          val drawX = (if (reduced || snapPos) targetX else indicatorX.value).coerceIn(0f, maxSlot)
          val drawY = (if (reduced || snapPos) targetY else indicatorY.value).coerceIn(0f, maxSlot)
          val startX = drawX * stepX
          val left = if (layoutDirection == LayoutDirection.Ltr) startX else size.width - startX - w
          val top = drawY * stepY
          drawRoundRect(
            color = ink.copy(alpha = a),
            topLeft = Offset(left, top),
            size = Size(w, h),
            cornerRadius = CornerRadius(h / 2f, h / 2f),
          )
        },
        content = {
          items.forEach { item -> key(item.route) {
            val chosen = item.route == selected
            val phrase = fluidTabBadgePhrase(item.badge, labels)
            Row(Modifier.clip(FluidCapsuleShape)
              .selectable(chosen, role = Role.Tab, onClick = { select(item) })
              .then(if (phrase == null) Modifier else Modifier.semantics { stateDescription = phrase })
              .adaptiveInk(clarity).padding(horizontal = (pad + 6f * u).dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(0.dp, BiasAlignment.Horizontal(-u)),
            ) {
              // F8.37: nella capsula la ricerca è la lente, senza scritta; il nome per TalkBack sta sul glifo. Cambia al primo
              // passo della colonna, quando l'inchiostro è già sfocato e spento (ink = u alla fine della prima tratta).
              val lens = item.role == FluidTabRole.Search && u == 0f
              if (lens) {
                val glyph: @Composable () -> Unit = {
                  FluidIcon(item.barIcon, item.label, Modifier.size(FluidMetrics.BarIconSize))
                }
                if (item.badge != null) FluidTabBadgeAnchor(item.badge, glyph) else glyph()
              } else {
                if (u > 0f) FluidIcon(item.barIcon, null, Modifier.size((FluidMetrics.BarIconSize.value * u).dp))
                Box(Modifier.padding(start = (8f * u).dp)) {
                  val title: @Composable () -> Unit = {
                    FloatingTabLabel {
                      Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                    }
                  }
                  if (item.badge != null) FluidTabBadgeAnchor(item.badge, title) else title()
                }
              }
            }
          } }
        },
      ) { children, _ ->
        val w = slots.width.dp.roundToPx().coerceAtLeast(1)
        val h = row.dp.roundToPx()
        val stepX = slots.stepX.dp.toPx()
        val stepY = slots.stepY.dp.toPx()
        val cells = children.map { it.measure(Constraints.fixed(w, h)) }
        layout(w + (stepX * cells.lastIndex).roundToInt(), h + (stepY * cells.lastIndex).roundToInt()) {
          cells.forEachIndexed { i, cell -> cell.placeRelative((across[i] * stepX).roundToInt(), (i * stepY).roundToInt()) }
        }
      }
    }
  }
  }
}

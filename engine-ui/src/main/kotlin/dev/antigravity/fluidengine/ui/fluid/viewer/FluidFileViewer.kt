package dev.antigravity.fluidengine.ui.fluid.viewer

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDeepLink
import androidx.navigation.NavGraphBuilder
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidSelectionBackEffect
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarScope
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.page.*
import dev.antigravity.fluidengine.ui.theme.BlackMediaAppearance
import dev.antigravity.fluidengine.ui.theme.LocalFluidRouteFront
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.roundToInt

/** Put [fluidViewerThumbnail] before the thumbnail's drawing and clipping modifiers. */
data class FluidViewerThumbnail(val id: Any, val namespace: FluidGlassNamespace)

fun Modifier.fluidViewerThumbnail(thumbnail: FluidViewerThumbnail, shape: Shape = RectangleShape): Modifier =
  fluidTransitionSource(thumbnail.id, thumbnail.namespace, shape).fluidSharedElement(thumbnail.id, thumbnail.namespace)

private const val PageKey = "fluid.viewer.currentPage"

internal class ViewerRoute(
  val entry: NavBackStackEntry,
  val initial: Int,
  val thumbnail: (Int) -> FluidViewerThumbnail?,
)

internal val LocalViewerRoute = staticCompositionLocalOf<ViewerRoute?> { null }

/**
 * Register the destination on a FluidNavHost. [initial] resolves the file requested by a deep link.
 * Once a page settles, the entry remembers that page for both recreation and the return thumbnail.
 * The source may disappear (for instance a filtered grid). Expand then uses its normal source-free exit.
 */
fun NavGraphBuilder.fluidFileViewerRoute(
  route: String,
  arguments: List<NamedNavArgument> = emptyList(),
  deepLinks: List<NavDeepLink> = emptyList(),
  initial: (NavBackStackEntry) -> Int = { 0 },
  thumbnail: (NavBackStackEntry, Int) -> FluidViewerThumbnail? = { _, _ -> null },
  content: @Composable (NavBackStackEntry) -> Unit,
) {
  composable(route, arguments, deepLinks, transition = FluidPageTransition.Expand,
    dismiss = FluidPageDismiss.Down, zoomSource = { entry ->
      val index = entry.savedStateHandle.get<Int>(PageKey) ?: initial(entry)
      thumbnail(entry, index)?.let { FluidTransitionSource(it.id, it.namespace) }
    }) { entry ->
    val routeState = remember(entry) {
      ViewerRoute(entry, entry.savedStateHandle.get<Int>(PageKey) ?: initial(entry)) { thumbnail(entry, it) }
    }
    CompositionLocalProvider(LocalViewerRoute provides routeState) { content(entry) }
  }
}

/**
 * A full-screen file on a real route. Give the graph [fluidFileViewerRoute] for a zoom from the grid,
 * downward dismissal and a restorable deep link. [onBack] defaults to the host's back dispatcher.
 * [toolbar] uses the engine toolbar DSL. A tool owns the body and its own bottom actions until Done or Back.
 * [renderContent] is the integration point for a preset or an app renderer (tiles, PDF, player, code).
 * A renderer's controls consume their own gestures before the frame. [content] is never called with an invalid index.
 *
 * F6C.19: with a file name from [FluidViewerInfoProvider] the title is that name without its extension, with «⌄», and
 * it opens the file menu ([FluidViewerFileActions]): [fileActions] gives the page's actions (with `engine-viewer`,
 * `files.fileActions(index)`), the viewer adds «Stampa» for a paged document and «Informazioni».
 *
 * F9.17 · [overlay] è il posto di chi sta **sopra il file** (la superficie «Chiedi ad Aria»), come lo slot `overlay` di
 * `FluidScreen`: una scatola grande quanto il visore, sopra il file e il telaio e sotto il pannello informazioni, che
 * riceve il fondale del visore per il suo vetro. La scatola finisce sulla cima della capsula in basso (e toglie quel
 * tratto dagli inset), anche quando le barre sono nascoste: chi si appoggia in fondo non copre la capsula e non salta.
 * Un `BackHandler` composto lì dentro viene prima dello strumento attivo e del visore; il tocco sul file si sente con
 * [FluidViewerFileTouch] (scorrerlo no: F9.16d, seguito).
 */
@Composable
fun FluidFileViewer(
  count: Int,
  initial: Int = LocalViewerRoute.current?.initial ?: 0,
  content: (index: Int) -> FluidViewerContent,
  toolbar: FluidToolbarScope.(index: Int) -> Unit = {},
  tools: FluidViewerToolsScope.() -> Unit = {},
  info: (@Composable (index: Int) -> Unit)? = null,
  onBack: () -> Unit = viewerBackAction(),
  modifier: Modifier = Modifier,
  onPageChange: (Int) -> Unit = {},
  strings: FluidViewerStrings = LocalFluidLabels.current.viewer.frame,
  fileActions: @Composable (index: Int) -> FluidViewerFileActions? = { null },
  renderContent: @Composable (FluidViewerContent, chromeVisible: Boolean) -> Unit = { file, visible -> ViewerBody(file, visible) },
  overlay: @Composable BoxScope.(GlassBackdropState) -> Unit = {},
) = FluidFileViewerFrame(count, initial, content, toolbar, tools, info, onBack, modifier, onPageChange, strings, fileActions,
  renderContent, rememberFluidViewerToolState(), appTool = false, overlay)

/**
 * R37 · E-107 · Il visore con lo strumento in mano all'app: [toolState] ([rememberFluidViewerToolState]) dice quale
 * strumento è aperto, lo apre ([FluidViewerToolState.select]) e lo chiude ([FluidViewerToolState.close]) senza mandare un
 * Indietro al dispatcher, e riceve l'avviso delle chiusure che l'app non ha chiesto (`onToolDismissed`), comprese quelle
 * forzate. Gli altri parametri come nella firma senza [toolState]; il veto alla chiusura sta sullo strumento
 * ([FluidViewerToolsScope.tool] con `onCloseRequest`).
 */
@Composable
fun FluidFileViewer(
  count: Int,
  initial: Int = LocalViewerRoute.current?.initial ?: 0,
  content: (index: Int) -> FluidViewerContent,
  toolbar: FluidToolbarScope.(index: Int) -> Unit = {},
  tools: FluidViewerToolsScope.() -> Unit = {},
  info: (@Composable (index: Int) -> Unit)? = null,
  onBack: () -> Unit = viewerBackAction(),
  modifier: Modifier = Modifier,
  onPageChange: (Int) -> Unit = {},
  strings: FluidViewerStrings = LocalFluidLabels.current.viewer.frame,
  fileActions: @Composable (index: Int) -> FluidViewerFileActions? = { null },
  renderContent: @Composable (FluidViewerContent, chromeVisible: Boolean) -> Unit = { file, visible -> ViewerBody(file, visible) },
  toolState: FluidViewerToolState,
  overlay: @Composable BoxScope.(GlassBackdropState) -> Unit = {},
) = FluidFileViewerFrame(count, initial, content, toolbar, tools, info, onBack, modifier, onPageChange, strings, fileActions,
  renderContent, toolState, appTool = true, overlay)

@Composable
private fun FluidFileViewerFrame(
  count: Int,
  initial: Int,
  content: (index: Int) -> FluidViewerContent,
  toolbar: FluidToolbarScope.(index: Int) -> Unit,
  tools: FluidViewerToolsScope.() -> Unit,
  info: (@Composable (index: Int) -> Unit)?,
  onBack: () -> Unit,
  modifier: Modifier,
  onPageChange: (Int) -> Unit,
  strings: FluidViewerStrings,
  fileActions: @Composable (index: Int) -> FluidViewerFileActions?,
  renderContent: @Composable (FluidViewerContent, chromeVisible: Boolean) -> Unit,
  toolState: FluidViewerToolState,
  /** Revisione della R37: lo strumento è in mano all'app (`toolState` passato) e non nella forma della R36. */
  appTool: Boolean,
  overlay: @Composable BoxScope.(GlassBackdropState) -> Unit,
) {
  require(count >= 0)
  val route = LocalViewerRoute.current
  // A deep link can arrive before the app has loaded the file list.
  var lastPage by rememberSaveable { mutableIntStateOf(initial.coerceAtLeast(0)) }
  val pager = if (count > 0) rememberPagerState(initialPage = lastPage.coerceIn(0, count - 1)) { count } else null
  val index = pager?.currentPage?.coerceIn(0, count - 1) ?: 0
  val onPage by rememberUpdatedState(onPageChange)
  LaunchedEffect(pager, count, route) {
    if (pager != null) snapshotFlow { pager.settledPage }.collect { page ->
      if (page in 0 until count) {
        lastPage = page
        route?.entry?.savedStateHandle?.set(PageKey, page)
        onPage(page)
      }
    }
  }
  var chromeVisible by rememberSaveable { mutableStateOf(true) }
  var infoOpen by rememberSaveable { mutableStateOf(false) }
  // R37 · E-107, revisione (terzo giro): la selezione è **di un visore**. Questo visore ha un'identità sua, salvata con lui
  // (`rememberSaveable`): la ritrova quando torna (la sua pagina scoperta, `restoreState`, una rotazione) e la perde con
  // la sua pagina tolta o il visore tolto dall'app. Una selezione di un altro visore è scaduta: qui non si vede (nemmeno
  // nel primo fotogramma), e dopo la composizione si svuota con l'avviso `Forced`, in ritardo, una volta.
  val viewerId = rememberSaveable { java.util.UUID.randomUUID().toString() }
  // Quarto giro: un visore composto in anticipo (la pagina preparata di un host, `precomposePage`, fuori dal disegno) non
  // è in scena: non prende la selezione, non la fa scadere e non mostra lo strumento. Decide quando è promosso.
  // R37.1 · E-134: una scheda nascosta di `FluidTabPages` è «in preparazione» per la barra, la tastiera e il fondale, ma il
  // suo visore **è stato** in scena e ci torna com'era: tiene composto il suo strumento (l'editor dell'app non si stacca,
  // con lo scorrimento, la tastiera e la cronologia), e intanto non decide niente (non prende la selezione, non la fa
  // scadere, non avvisa, non chiude) finché non torna davanti. Fino alla R37.1 lo strumento spariva cambiando scheda.
  val prepared = LocalFluidPagePrecomposed.current
  val preparing = LocalFluidPagePreparing.current
  val expired = toolState.selected != null && toolState.owner.let { it != null && it != viewerId }
  val selected = if (expired || prepared) null else toolState.selected
  SideEffect {
    val owner = toolState.owner
    when {
      preparing || toolState.selected == null -> Unit
      owner != null && owner != viewerId -> toolState.dismiss(FluidViewerToolCloseReason.Forced)
      // Aperta dall'app senza un visore in scena: è del primo visore che la mostra.
      owner == null -> toolState.owner = viewerId
    }
  }
  val available = FluidViewerToolsScope().apply(tools).items
  val offered = available.firstOrNull { it.id == selected }
  val tool = offered?.takeIf { count > 0 }
  val hasInfo = count > 0
  // R37 · E-107: lo strumento è del file su cui si è aperto. Con la lista che arriva dopo (un deep link, la ricreazione)
  // il file si fissa quando c'è.
  SideEffect { if (selected != null && !preparing && toolState.openedAt < 0 && count > 0) toolState.openedAt = index }
  // R37.1 · E-134: la scheda nascosta non chiude niente; i casi forzati si guardano quando torna davanti (`preparing` fra le
  // chiavi), come nella R37, quando lo strumento ricompariva al ritorno.
  LaunchedEffect(hasInfo, selected, offered != null, count, index, preparing) {
    if (!hasInfo) infoOpen = false
    // R37 · E-107: i casi forzati chiudono lo strumento anche col veto, e l'app riceve l'avviso: la lista vuota, il file
    // sotto lo strumento sparito (il visore è passato a un altro file: un file tolto prima di lui non si vede, e l'app lo
    // chiude con `close()`), lo strumento che l'app non offre più. Una lista ancora vuota prima di aprire niente no.
    // Revisione della R37: il visore senza `toolState` (la forma della R36) fa come nella R36: chiude solo lo strumento
    // non più offerto; sul file sparito lo strumento resta aperto sul file che va al suo posto, e la lista vuota lo
    // nasconde senza chiuderlo (torna con i file). La R37 lo chiudeva anche lì, in app che non avevano cambiato niente.
    val opened = toolState.openedAt
    val forced = selected != null && !preparing && when {
      !appTool -> count > 0 && offered == null
      count == 0 -> opened >= 0
      else -> offered == null || (opened >= 0 && index != opened)
    }
    if (forced) toolState.dismiss(FluidViewerToolCloseReason.Forced)
  }
  // R37 · E-107, revisione (terzo giro): il visore che **esce** dalla composizione non avvisa e la selezione resta (coperto
  // da altre pagine, la sua pagina tolta, il foglio chiuso, la scheda cambiata con `saveState`, l'attività rifatta): se
  // torna, lo strumento si riapre come nella R36; se al suo posto compone un altro visore, la trova scaduta (qui sopra).
  // L'unica uscita che avvisa è l'attività che **finisce** davvero col visore in composizione. Il primo e il secondo giro
  // decidevano «per sempre» dopo l'uscita, con le attese sulle pagine parcheggiate degli host: un avviso doppio, uno dopo
  // `close()`, uno perso con una rotazione o un host annidato rifatto.
  val activity = LocalActivity.current
  DisposableEffect(toolState, viewerId, preparing) {
    if (!preparing) toolState.viewer = viewerId
    onDispose {
      if (toolState.viewer == viewerId) toolState.viewer = null
      val mine = toolState.owner.let { it == null || it == viewerId }
      if (appTool && !preparing && mine && activity?.isFinishing == true) toolState.dismiss(FluidViewerToolCloseReason.Forced)
    }
  }
  val openInfo = { if (hasInfo) infoOpen = true }
  val toggle = { chromeVisible = !chromeVisible }
  // F9.17: chi sta nello slot `overlay` (la superficie di Aria). Il tocco sul file che lo fa rientrare non nasconde anche
  // le barre: la goccia torna al suo tasto, che deve restare in vista. Il tocco dopo le nasconde, come sempre.
  val overlayHost = remember { ViewerOverlayHost() }
  val tapToggle = { if (!overlayHost.claimed) toggle() }
  // La capsula in basso c'è (lo dice il telaio): lo slot finisce sulla sua cima.
  val bottomBar = remember { mutableStateOf(false) }
  // F8.27: dentro il foglio (il modo di serie per aprire un file) la X e il back, finiti pannello e strumento, chiudono il
  // foglio con la sua uscita; l'app lo sa a uscita finita.
  val sheet = LocalViewerSheet.current
  // R37 · E-107: «Fine» e Indietro chiedono allo strumento se può chiudersi (`onCloseRequest`); con «Fine» il salvataggio
  // (`onDone`) parte solo col sì. Col no lo strumento resta com'è.
  val closeTool: (FluidViewerToolCloseReason) -> Unit = { reason ->
    val open = tool
    if (open != null && open.onCloseRequest?.invoke(index, reason) != false) {
      if (reason == FluidViewerToolCloseReason.Done) open.onDone?.invoke(index)
      toolState.dismiss(reason)
    }
  }
  val goBack = {
    when {
      infoOpen -> infoOpen = false
      tool != null -> closeTool(FluidViewerToolCloseReason.Back)
      sheet != null -> sheet.close()
      else -> onBack()
    }
  }
  val front by LocalFluidRouteFront.current
  // F8.57 (E-33 di Pampa Archive): dentro una FluidAdaptiveNavigation larga il visore copre la navigazione, come Quick Look
  // su iPad. Nel foglio no: il foglio sta già davanti a tutto, la navigazione resta sotto la pagina scurita.
  val coversNavigation = AdaptiveFullScreenRequest(enabled = sheet == null, fileViewer = true)
  val pageSpace = LocalSharedPage.current
  val density = LocalDensity.current.density
  val dismissState = rememberUpdatedState(infoOpen || tool != null)
  // F8.27: nel foglio, col pannello info o uno strumento aperti il dito in giu' e' loro: il foglio resta (come la rotta,
  // che col pannello aperto non si chiude dal dito).
  if (sheet != null) DisposableEffect(sheet) {
    sheet.holds.value = { dismissState.value || overlayHost.claimed }
    onDispose { sheet.holds.value = { false } }
  }
  val mediaDismiss = remember { mutableStateOf(false) }
  DisposableEffect(pageSpace, density) {
    pageSpace?.host?.verticalDismissRelease?.set(pageSpace.page) { travel, speed ->
      !dismissState.value && !overlayHost.claimed && if (mediaDismiss.value || route == null) viewerDismissRelease(travel, speed, density)
      else viewerDocumentDismissRelease(travel, speed, density)
    }
    onDispose {
      if (pageSpace != null) {
        pageSpace.host.verticalDismissRelease.remove(pageSpace.page)
        pageSpace.host.ownPageBackground.remove(pageSpace.page)
      }
    }
  }
  // F9.17: sempre composto (acceso solo con lo strumento o il pannello aperti), e prima dello slot `overlay`. Così
  // l'indietro di chi sta nello slot (Aria aperta) viene prima dello strumento, in qualunque ordine si siano aperti.
  // Prima nasceva quando si apriva lo strumento, e passava davanti a chi c'era già: l'indietro chiudeva lo strumento
  // e lasciava Aria aperta.
  FluidSelectionBackEffect(enabled = front && !LocalFluidPagePreparing.current && (infoOpen || tool != null), onExit = goBack)
  // Uno strumento prende il file: chi stava sopra rientra, come quando il dito tocca il file.
  LaunchedEffect(tool?.id) { if (tool != null) overlayHost.release() }

  val backdrop = rememberGlassBackdrop()
  val barShade = remember { FluidBarShadeSink() }
  val presetBar = remember { ViewerPresetBar() }
  // F8.17: l'accessorio della pagina (il tasto di «Leggi testo»), nello spazio dello schermo.
  val accessories = remember { ViewerAccessories() }
  // F8.27: nel foglio il visore ha il suo host, come da solo: il menu del nome, il pannello info e il foglio di
  // condivisione stanno dentro il foglio e campionano il file, non la pagina dell'app scurita sotto.
  val outerModal = LocalFluidGlassModalHostState.current.takeIf { sheet == null }
  val modal = outerModal ?: rememberFluidGlassModalHostState()
  // R38 · E-141 di Pampa Archive (R37.1): il pannello Informazioni sta **nel visore**, fin dall'apertura. Sotto 840 dp è un
  // foglio, e un foglio si registra nell'host più vicino: con l'host dell'app (un visore a pagina intera, in una scheda di
  // `FluidTabPages`) restava disegnato e attivo sopra le altre schede quando la scheda del visore si nascondeva (una
  // notifica che porta a Trasferimenti), e intercettava i tocchi della scheda davanti. Qui ha un host suo, disegnato dentro
  // la pagina del visore: si nasconde con la scheda (non posato, senza tocchi e senza TalkBack), esce con lei
  // nell'animazione, e torna com'era (aperto, alla sua altezza) senza una seconda apertura. Vale dentro una scheda di
  // `FluidTabPages`, l'unico posto dove una pagina resta composta da nascosta; fuori, come prima. Nel foglio (o senza host
  // dell'app) il visore ha già il suo host, e il pannello sta lì come prima. Gli altri modali del visore (il menu del nome,
  // il foglio di condivisione) restano nell'host di prima.
  val ownInfoModal = rememberFluidGlassModalHostState()
  val infoModal = if (outerModal != null && LocalFluidTabPage.current) ownInfoModal else modal

  // Opening a file can start asynchronous work in the owner's registry. A speculative pager
  // subcomposition may be discarded: it must not be the first caller that opens the file.
  // Resolve the visible neighbours in the frame, then the current page (the registry's centre).
  val visible by remember(pager, count) {
    derivedStateOf { pager?.layoutInfo?.visiblePagesInfo.orEmpty().map { it.index }.filter { it in 0 until count } }
  }
  val files = buildMap {
    for (page in visible) if (page != index && kotlin.math.abs(page - index) <= 1) put(page, content(page))
    if (count > 0) put(index, content(index))
  }
  val file = files[index]
  val infoSource = LocalViewerInfoSource.current
  // F8.18: il posto della posizione di ogni pagina (FluidViewerResumeProvider), letto dai preset.
  val resumeSource = LocalViewerResumeProvider.current
  val pageDetails = mutableMapOf<Int, FluidViewerInfo?>()
  for (page in files.keys) pageDetails[page] = key(page) { infoSource(page) }
  val suppliedInfo = pageDetails[index]
  // R5 (`review/R5/w2/opus.md` 9): nel foglio TalkBack chiama il riquadro col nome del file della pagina (senza
  // estensione, come il titolo), come Quick Look; prima diceva sempre «File». Scritto dopo la composizione e solo quando
  // cambia: il foglio lo legge per il suo riquadro, e il contenuto non si ricompone.
  if (sheet != null) {
    val sheetTitle = suppliedInfo?.file?.name?.let(::fluidViewerTitleName)
    SideEffect { sheet.title.value = sheetTitle }
  }
  // F6C.19: le azioni del file di ogni pagina composta, per il menu del nome e per i «•••» delle pagine.
  val pageActions = mutableMapOf<Int, FluidViewerFileActions?>()
  for (page in files.keys) pageActions[page] = key(page) { fileActions(page) }
  val printContext = LocalContext.current
  val printScope = rememberCoroutineScope()
  // R38 · E-137: con `FluidViewerPolicy(print = false)` niente «Stampa», né questa né quella dell'app.
  val policy = LocalFluidViewerPolicy.current
  val printFor: (Int) -> (() -> Unit)? = { page ->
    val source = (files[page] as? FluidViewerContent.Pages)?.source
    val name = pageDetails[page]?.file?.name
    if (!policy.print || source == null || name == null || source.count <= 0) null
    else ({ viewerPrintPages(printContext, fluidViewerTitleName(name), source, printScope, strings.printFallbackName) })
  }
  val photo = file?.blackBackground == true
  val pageColor = if (photo) Color.Black else MaterialTheme.colorScheme.surface
  val movingImage = file?.frameZoomed == true
  val documentRoute = route != null && !movingImage
  val sourcedEntrance = remember(route, pageSpace) { pageSpace?.host?.zoom != null }
  val entrance = remember(route) { ViewerEntrance() }
  val reveal = remember(entrance) { Animatable(0f) }
  val motion = LocalFluidMotionPolicy.current
  LaunchedEffect(index, route) {
    if (route != null && index != route.initial && file != null) entrance.ready = true
  }
  LaunchedEffect(entrance.ready, motion) {
    if (!entrance.ready) return@LaunchedEffect
    if (motion.reducedMotion) reveal.snapTo(1f)
    else reveal.animateTo(1f, tween((ViewerEntranceMotion.RevealMillis * motion.specScale).toInt(), easing = LinearEasing))
    entrance.revealed = true
  }
  DisposableEffect(pageSpace, documentRoute, sourcedEntrance, entrance, reveal) {
    if (documentRoute && sourcedEntrance && pageSpace != null) {
      pageSpace.host.zoomFaceOverrides[pageSpace.page] = { arrival ->
        ViewerEntranceMotion.faces(reveal.value, arrival)
      }
    }
    onDispose {
      if (documentRoute && sourcedEntrance && pageSpace != null) pageSpace.host.zoomFaceOverrides.remove(pageSpace.page)
    }
  }
  val sourceFree = remember(pageSpace) {
    derivedStateOf { pageSpace?.let { it.host.upper == it.page && it.host.isMoving && it.host.zoom == null } == true }
  }
  val fadeWithoutSource = documentRoute && sourceFree.value
  SideEffect {
    mediaDismiss.value = movingImage
    if (pageSpace != null) {
      val backgrounds = pageSpace.host.ownPageBackground
      when {
        !documentRoute -> backgrounds[pageSpace.page] = pageColor
        // A fade with no thumbnail still needs the viewer to paint its own surface.
        fadeWithoutSource -> backgrounds[pageSpace.page] = Color.Transparent
        // Expand owns the thumbnail snapshot, the R7 face exchange and the lower page's F6D veil.
        else -> backgrounds.remove(pageSpace.page)
      }
    }
  }
  // F8.57: coprendo la navigazione il telaio si disegna nel visore (che sta sopra la navigazione), non nella barra
  // dell'host, e comincia dalla cima della finestra, non sotto la capsula in alto.
  CompositionLocalProvider(LocalFluidGlassModalHostState provides modal, LocalViewerDocumentRoute provides documentRoute,
    LocalViewerAccessories provides accessories,
    LocalFluidPageBar provides (if (coversNavigation) null else LocalFluidPageBar.current),
    LocalFluidTopChromeBand provides (if (coversNavigation) 0.dp else LocalFluidTopChromeBand.current)) {
    val fade = if (documentRoute && pageSpace != null) Modifier.graphicsLayer {
      val host = pageSpace.host
      if (sourceFree.value && !host.crossfading) alpha = viewerUnanchoredOpacity(host.upperExitFraction())
    } else Modifier
    BoxWithConstraints(modifier.fillMaxSize().then(fade)) {
      val wideInspector = maxWidth >= ViewerInfoBreakpoint
      val photoSpace = viewerPhotoSpace(infoOpen && !wideInspector && file is FluidViewerContent.Image)
      val theme = MaterialTheme.colorScheme
      val ink = if (photo) Color.White else theme.onSurface
      val body = Modifier.fillMaxSize().glassBackdropSource(backdrop).viewerOverlayTouch(overlayHost)
        .then(if (pager == null || tool != null) Modifier.viewerBackdrop(pageColor, documentRoute = documentRoute) else Modifier)
        .semantics {
          customActions = buildList {
            add(CustomAccessibilityAction(if (chromeVisible) strings.hideControls else strings.showControls) { toggle(); true })
            if (hasInfo) add(CustomAccessibilityAction(strings.info) { openInfo(); true })
          }
        }
      CompositionLocalProvider(LocalContentColor provides ink) {
        Box(body, contentAlignment = Alignment.Center) {
          when {
            tool != null -> Box(Modifier.fillMaxSize().viewerVerticalInput(
              infoEnabled = false, holdDown = true, zoomed = { false }, onInfo = openInfo,
            ).viewerTap(tapToggle)) { tool.body(index) }
            pager == null -> Box(Modifier.fillMaxSize().viewerTap(tapToggle), contentAlignment = Alignment.Center) {
              Text(strings.empty)
            }
            else -> HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
              val item = files[page]
              if (item == null) {
                Spacer(Modifier.fillMaxSize())
                return@HorizontalPager
              }
              // F6C.2: la pagina del preset immagine, condivisa con FluidImageViewer, e il canale dei preset.
              val video = (item as? FluidViewerContent.Media)?.takeIf { it.videoSurface != null }
              val ratio = (item as? FluidViewerContent.Image)?.aspectRatio
                ?: (video?.session as? FluidVideoGeometry)?.videoAspectRatio
              val pageScope = rememberViewerPage(pager, page, item.frameZoomed, presetBar)
              val zoom = pageScope.zoom
              if (item.frameZoomed) ViewerZoomNotifiesGlass(zoom, backdrop)
              val gestures = Modifier.fillMaxSize().viewerPullForInfo(hasInfo && !infoOpen && !zoom.isZoomed, openInfo)
                .viewerVerticalInput(hasInfo, infoOpen, { zoom.isZoomed }, openInfo)
              val input = if (item.frameZoomed) {
                gestures.viewerPinchDismiss(pageSpace, zoom, enabled = !infoOpen)
                  .fluidZoomInput(zoom, ratio, onTap = tapToggle, immediateTap = video != null, describe = video != null)
              } else {
                gestures.viewerTap(tapToggle)
              }
              // Only a photo or a video is the same visual element at both ends of the trip.
              // Documents use the host's snapshot of the actual app thumbnail, even with a custom renderer.
              val source = if (item.frameZoomed) route?.thumbnail?.invoke(page) else null
              val shared = if (source != null) Modifier.fluidSharedElement(source.id, source.namespace) else Modifier
              val claim = remember(entrance, route, documentRoute, sourcedEntrance, item, page) {
                if (documentRoute && sourcedEntrance && page == route?.initial) ViewerEntranceClaim(entrance) else null
              }
              if (claim != null) LaunchedEffect(claim) {
                while (!entrance.ready) {
                  snapshotFlow { claim.canReveal }.first { it }
                  withFrameNanos { }
                  if (claim.canReveal) entrance.ready = true
                }
              }
              Box(input.viewerBackdrop(if (item.blackBackground) Color.Black else theme.surface,
                documentRoute = documentRoute), contentAlignment = Alignment.Center) {
                if (item is FluidViewerContent.Image) {
                  FluidZoomA11yNode(zoom, rememberImageViewerPageDescription()(page, pager.pageCount),
                    LocalFluidLabels.current.viewer.imageViewer, Modifier.matchParentSize())
                }
                val pageInfo = pageDetails[page]
                // F8.61 (E-46): un'immagine con la trasparenza ha dietro la scacchiera chiara, solo dentro i suoi bordi e
                // nello strato dello zoom (si ingrandisce con lei). Fuori resta il nero delle foto.
                val fitted = if (item is FluidViewerContent.Image) Modifier.viewerFit(ratio).then(shared).fluidZoomLayer(zoom)
                  .then(if (item.transparent && ratio != null) Modifier.viewerTransparencyBoard() else Modifier)
                  else if (video != null) Modifier.fillMaxSize() else Modifier.fillMaxSize().then(shared)
                val menuLabels = if (pageInfo == null) emptySet() else viewerFileMenuEntries(pageActions[page],
                  pageInfo.actions, printFor(page), openInfo.takeIf { hasInfo }, emptySet(), strings, policy.print)
                  .mapTo(HashSet()) { it.label }

                val resumeSlot = remember(resumeSource, page, item) { resumeSource?.invoke(page) }
                CompositionLocalProvider(LocalContentColor provides if (item.blackBackground) Color.White else theme.onSurface,
                  LocalViewerInfo provides pageInfo, LocalViewerPage provides pageScope, LocalViewerEntrance provides claim,
                  LocalVideoShared provides shared.takeIf { video != null }, LocalViewerFileMenuLabels provides menuLabels,
                  LocalViewerResumeSlot provides resumeSlot) {
                  if (item is FluidViewerContent.Image) {
                    Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().fillMaxHeight(photoSpace),
                      contentAlignment = Alignment.Center) {
                      Box(fitted, contentAlignment = Alignment.Center) { renderContent(item, chromeVisible) }
                    }
                  } else {
                    val placed = if (claim == null) Modifier else Modifier.onPlaced { claim.rendererPlaced() }
                    Box(fitted.then(placed), contentAlignment = Alignment.Center) { renderContent(item, chromeVisible) }
                  }
                }
              }
            }
          }
        }
      }
      if (pager != null) ViewerAccessory(accessories, index, chromeVisible && tool == null && !infoOpen && !overlayHost.holding, backdrop)
      // F7.33f: la barra in alto (la sua o quella dell'host) dice qui la sua decisione, per l'ora e le icone di sistema.
      BlackMediaAppearance(photo) {
        CompositionLocalProvider(LocalFluidBarShadeSink provides barShade) {
        ViewerChrome(index, count, ink, chromeVisible, backdrop, toolbar, available, tool,
        select = { id -> if (id == null) closeTool(FluidViewerToolCloseReason.Done) else toolState.select(id) },
        onBack = goBack, onInfo = openInfo.takeIf { hasInfo }, strings = strings,
          preset = presetBar.of(index), width = maxWidth, fileName = suppliedInfo?.file?.name,
          documentRoute = documentRoute, file = file, info = suppliedInfo, fileActions = pageActions[index],
          print = printFor(index), onHideControls = { chromeVisible = false }, bottomBar = bottomBar)
        }
      }
      // F7.33d: il livello dello schermo della pagina (il menu della selezione di «Leggi testo»), fuori dalla sorgente.
      // F7.33d2: sopra il telaio, sotto il pannello informazioni e i modali. Sotto il telaio la striscia della barra in alto
      // lo copriva fino a circa 360 px (sul Tab S9 il menu vicino alla barra aveva la metà alta nascosta): la striscia
      // ridisegna la pagina registrata, che il livello non ce l'ha.
      if (pager != null && tool == null) ViewerPageLayer(accessories, index, backdrop)
      // F9.17: lo slot di chi sta sopra il file. Sopra il telaio (la Perla di Aria vola dal suo tasto nella barra fino al
      // campo), sotto il pannello informazioni e i modali; il suo fondo è la cima della capsula in basso. Come le barre,
      // sopra una foto (il fondo nero) sta sul lato scuro anche col tema chiaro: il vetro e l'inchiostro di chi ci sta
      // sono quelli dei tasti del visore, non quelli del tema.
      BlackMediaAppearance(photo) { ViewerOverlaySlot(overlayHost, backdrop, bottomBar.value, overlay) }
      // R38 · E-141: il pannello (e ciò che apre) nell'host del visore, non in quello dell'app.
      if (file != null) CompositionLocalProvider(LocalFluidGlassModalHostState provides infoModal) {
        // R38 · E-139: la regola del visore arriva al foglio col modale (`FluidGlassModalPortalEntry`), ovunque si componga.
        ViewerInfo(infoOpen, wideInspector, backdrop, strings, { infoOpen = false }) {
          ViewerInfoBody(suppliedInfo ?: defaultViewerInfo(file, strings), backdrop, strings, { infoOpen = false }) {
            info?.invoke(index)
          }
        }
      }
      if (outerModal == null) FluidGlassModalHost(modal, backdrop)
      else if (infoModal !== modal) FluidGlassModalHost(infoModal, backdrop)
    }
  }
  val pagerOwnsChrome = count > 1 && (coversNavigation || LocalFluidPageBar.current == null)
  if (front && !LocalFluidPagePreparing.current) {
    ViewerSystemBars(chromeVisible, photo, sheet = sheet != null, bar = barShade.takeUnless { pagerOwnsChrome })
  }
}

/**
 * F7.33 · Lo zoom e lo spostamento di una foto o di un video cambiano solo il loro strato (`fluidZoomLayer`): la sorgente
 * del vetro del visore non si registra di nuovo, e i vetri sopra (la barra, i tasti, «Leggi testo») non rileggono lo
 * sfondo. Sul Tab S9 (R1-B) la foto della lettera aveva il nero del visore sopra e sotto; ingrandita, la carta stava
 * sotto la barra, e la barra restava scura con l'inchiostro chiaro: il titolo a 2,4:1, i tasti a 3,1:1. Qui ogni passo
 * dello zoom lo dice alla sorgente, come lo scorrimento di una lista ([GlassBackdropState.notifyChanged]): la sonda
 * raccoglie gli avvisi (al più una lettura ogni 120 ms, solo col RenderThread libero) e a zoom fermo non arriva niente.
 * Lo stato si legge in `snapshotFlow`, fuori dalla composizione: il pizzico non ricompone niente.
 */
@Composable
private fun ViewerZoomNotifiesGlass(zoom: FluidZoomState, backdrop: GlassBackdropState) {
  LaunchedEffect(zoom, backdrop) {
    var step = 0
    snapshotFlow {
      zoom.scale
      zoom.panX
      zoom.panY
      step++
    }.collect { if (it > 0) backdrop.notifyChanged() }
  }
}

internal val LocalVideoShared = staticCompositionLocalOf<Modifier?> { null }
internal val LocalViewerDocumentRoute = staticCompositionLocalOf { false }

internal fun Modifier.viewerFit(ratio: Float?): Modifier =
  if (ratio != null && ratio.isFinite() && ratio > 0f) aspectRatio(ratio) else fillMaxSize()

@Composable
internal fun Modifier.viewerBackdrop(color: Color, fullyArrivedOnly: Boolean = false, documentRoute: Boolean = false): Modifier {
  val space = LocalSharedPage.current
  return drawBehind {
    val alpha = if (space == null) 1f else {
      val host = space.host
      when {
        documentRoute && host.zoom == null -> 1f // The whole face takes part in the source-free fade.
        host.hasClosingBackdrop(space.page) -> 0f
        documentRoute || space.page in host.ownPageBackground -> host.backdropArrival(space.page)
        else -> 1f
      }
    }
    if (alpha > 0f && (!fullyArrivedOnly || alpha == 1f)) drawRect(color, alpha = alpha)
  }
}

/** F6C.10, 22 November: keep the source-free face on the same clock as the host's exit. */
internal fun viewerUnanchoredOpacity(exit: Float): Float = 1f - exit.coerceIn(0f, 1f)

/**
 * The viewer outside a route, with its own dismissal: [onDismissRequest] arrives **after the exit** (the app can then
 * remove the viewer from composition without cutting the animation). Pass null, or use the overload without the
 * callback, to leave standalone dismissal off.
 *
 * F8.27 · [presentation] chooses the form. **[FluidViewerPresentation.Sheet] is the default** (Alessio, 28/11/2026, like
 * Quick Look in Mail on iOS 26): a sheet from the bottom up to the status bar, the page behind dimmed, the X at the top
 * left, the share sheet (with «Apri nell'app predefinita») at the top right, «i» and the other commands at the bottom;
 * it closes with the X, back, or a pull down when the content does not want the finger (a photo at 1×, a document at its
 * top, no info panel open). It needs a `FluidGlassModalHost`; without one it falls back to the overlay.
 * [FluidViewerPresentation.Overlay] is the overlay of before: a downward drag or an inward pinch at 1× shrinks the media
 * into the underlying app; inside a page host its route owns dismissal. Grids that open from a thumbnail use
 * [fluidFileViewerRoute] (the zoom). [onBack] still handles the explicit back button of the overlay.
 *
 * F9.17 · [overlay] è lo stesso slot dell'altra forma, dentro il foglio o la sovrapposizione: chi ci sta (la superficie
 * «Chiedi ad Aria») è contenuto del visore, non della pagina sotto.
 */
@Composable
fun FluidFileViewer(
  count: Int,
  initial: Int = LocalViewerRoute.current?.initial ?: 0,
  content: (index: Int) -> FluidViewerContent,
  toolbar: FluidToolbarScope.(index: Int) -> Unit = {},
  tools: FluidViewerToolsScope.() -> Unit = {},
  info: (@Composable (index: Int) -> Unit)? = null,
  onBack: () -> Unit = viewerBackAction(),
  modifier: Modifier = Modifier,
  onPageChange: (Int) -> Unit = {},
  strings: FluidViewerStrings = LocalFluidLabels.current.viewer.frame,
  fileActions: @Composable (index: Int) -> FluidViewerFileActions? = { null },
  renderContent: @Composable (FluidViewerContent, chromeVisible: Boolean) -> Unit = { file, visible -> ViewerBody(file, visible) },
  onDismissRequest: (() -> Unit)?,
  presentation: FluidViewerPresentation = FluidViewerPresentation.Sheet,
  overlay: @Composable BoxScope.(GlassBackdropState) -> Unit = {},
) = FluidFileViewerPresented(count, initial, content, toolbar, tools, info, onBack, modifier, onPageChange, strings,
  fileActions, renderContent, onDismissRequest, presentation, null, overlay)

/**
 * R37 · E-107 · Il visore presentato (foglio o sovrapposizione) con lo strumento in mano all'app: [toolState] come nella
 * forma della rotta. Il foglio chiuso con lo strumento aperto non avvisa e la selezione resta; un foglio nuovo è un altro
 * visore e la trova scaduta (`Forced` allora, vedi [FluidViewerToolCloseReason.Forced]).
 */
@Composable
fun FluidFileViewer(
  count: Int,
  initial: Int = LocalViewerRoute.current?.initial ?: 0,
  content: (index: Int) -> FluidViewerContent,
  toolbar: FluidToolbarScope.(index: Int) -> Unit = {},
  tools: FluidViewerToolsScope.() -> Unit = {},
  info: (@Composable (index: Int) -> Unit)? = null,
  onBack: () -> Unit = viewerBackAction(),
  modifier: Modifier = Modifier,
  onPageChange: (Int) -> Unit = {},
  strings: FluidViewerStrings = LocalFluidLabels.current.viewer.frame,
  fileActions: @Composable (index: Int) -> FluidViewerFileActions? = { null },
  renderContent: @Composable (FluidViewerContent, chromeVisible: Boolean) -> Unit = { file, visible -> ViewerBody(file, visible) },
  onDismissRequest: (() -> Unit)?,
  presentation: FluidViewerPresentation = FluidViewerPresentation.Sheet,
  toolState: FluidViewerToolState,
  overlay: @Composable BoxScope.(GlassBackdropState) -> Unit = {},
) = FluidFileViewerPresented(count, initial, content, toolbar, tools, info, onBack, modifier, onPageChange, strings,
  fileActions, renderContent, onDismissRequest, presentation, toolState, overlay)

@Composable
private fun FluidFileViewerPresented(
  count: Int,
  initial: Int,
  content: (index: Int) -> FluidViewerContent,
  toolbar: FluidToolbarScope.(index: Int) -> Unit,
  tools: FluidViewerToolsScope.() -> Unit,
  info: (@Composable (index: Int) -> Unit)?,
  onBack: () -> Unit,
  modifier: Modifier,
  onPageChange: (Int) -> Unit,
  strings: FluidViewerStrings,
  fileActions: @Composable (index: Int) -> FluidViewerFileActions?,
  renderContent: @Composable (FluidViewerContent, chromeVisible: Boolean) -> Unit,
  onDismissRequest: (() -> Unit)?,
  presentation: FluidViewerPresentation,
  toolState: FluidViewerToolState?,
  overlay: @Composable BoxScope.(GlassBackdropState) -> Unit,
) {
  val body: @Composable (Modifier) -> Unit = { slot ->
    FluidFileViewerFrame(count, initial, content, toolbar, tools, info, onBack, slot, onPageChange, strings, fileActions,
      renderContent, toolState ?: rememberFluidViewerToolState(), appTool = toolState != null, overlay)
  }
  if (onDismissRequest != null && presentation == FluidViewerPresentation.Sheet &&
    LocalFluidGlassModalHostState.current != null) {
    ViewerSheet(onDismissRequest, paneTitle = strings.file) { body(modifier) }
    return
  }
  if (onDismissRequest == null || LocalSharedPage.current != null) {
    body(modifier)
    return
  }
  // Reuse the gesture, spring and alpha of a route without a thumbnail. The transparent lower layer
  // reveals the caller. The application keeps its Android back dispatcher, owners and inline toolbar.
  FluidPageHostImpl(stack = remember { listOf(false, true) }, onBack = onDismissRequest, modifier = modifier,
    transition = { FluidPageTransition.Expand }, backSwipe = { FluidBackSwipe.Off }, peer = null,
    onTransitionStart = {}, onSettled = {}, leaving = null, state = rememberFluidPageHostState(),
    pageColor = Color.Transparent, ownOwners = false, pageKey = { it }, dismiss = { FluidPageDismiss.Down },
    handleSystemBack = false) { file ->
    if (file) CompositionLocalProvider(LocalFluidPageBar provides null) { body(Modifier) }
  }
}

@Composable
private fun viewerBackAction(): () -> Unit {
  val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
  return remember(dispatcher) { { dispatcher?.onBackPressed() } }
}

/**
 * F8.61 · La scacchiera dietro un'immagine trasparente (E-46 di Pampa Archive): quadretti di 8 dp, bianchi e grigio
 * chiaro, in tutti e due i temi. Chiara perché una scritta scura su un PNG trasparente si legga (sul nero delle foto
 * spariva); a quadretti perché la parte trasparente si veda come tale e non come un bianco dell'immagine. Un solo
 * tassello di 2 × 2 quadretti ripetuto da uno shader: nessun disegno per quadretto.
 */
internal fun Modifier.viewerTransparencyBoard(): Modifier = drawWithCache {
  val cell = ViewerBoardCell.toPx().coerceAtLeast(1f)
  val edge = (cell * 2).roundToInt().coerceAtLeast(2)
  val tile = ImageBitmap(edge, edge)
  Canvas(tile).apply {
    val half = edge / 2f
    drawRect(0f, 0f, edge.toFloat(), edge.toFloat(), Paint().apply { color = ViewerBoardLight })
    val dark = Paint().apply { color = ViewerBoardDark }
    drawRect(half, 0f, edge.toFloat(), half, dark)
    drawRect(0f, half, half, edge.toFloat(), dark)
  }
  val brush = ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
  onDrawBehind { drawRect(brush) }
}

internal val ViewerBoardCell = 8.dp
internal val ViewerBoardLight = Color(0xFFFFFFFF)
internal val ViewerBoardDark = Color(0xFFE3E3E3)

@Composable
private fun Modifier.viewerTap(onTap: () -> Unit): Modifier {
  val current by rememberUpdatedState(onTap)
  return pointerInput(Unit) { detectTapGestures(onTap = { current() }) }
}

/** Gallery-2 opens its inspector from 840 dp of actual available width (F6C.0). */
private val ViewerInfoBreakpoint = 840.dp

/** Same slow threshold as FluidImageViewer. A deliberate upward fling cancels a long pull. */
internal fun viewerDismissRelease(travel: Float, speed: Float, density: Float): Boolean {
  val fling = FluidSheetDismissVelocity.value * density
  if (abs(speed) >= fling) return speed > 0f
  return travel > FluidSheetDismissTravel.value * density
}

/** A document closes past 110 dp. A deliberate pull back up cancels the release. */
internal fun viewerDocumentDismissRelease(travel: Float, speed: Float, density: Float): Boolean =
  travel > FluidSheetDismissTravel.value * density && speed > -FluidSheetDismissVelocity.value * density

/** At minimum zoom, lateral motion is the pager's and downward motion the page host's.
 * Observe after children. A scrubber, scrolling document or pinch keeps its whole contact. */
@Composable
private fun Modifier.viewerVerticalInput(
  infoEnabled: Boolean, holdDown: Boolean, zoomed: () -> Boolean, onInfo: () -> Unit,
): Modifier {
  val currentZoom by rememberUpdatedState(zoomed)
  val currentInfo by rememberUpdatedState(onInfo)
  return pointerInput(infoEnabled, holdDown) {
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false)
      var pinched = false
      var pulling = false
      var childOwns = false
      do {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == down.id }
        pinched = pinched || event.changes.count { it.pressed } > 1
        if (pinched) {
          event.changes.forEach { if (it.positionChanged()) it.consume() }
        } else if (change != null) {
          val distance = change.position - down.position
          if (!pulling && change.isConsumed && change.pressed && change.position != change.previousPosition) childOwns = true
          val vertical = abs(distance.y) > maxOf(abs(distance.x), viewConfiguration.touchSlop)
          if (!childOwns && vertical && !currentZoom() && change.pressed &&
            (infoEnabled && distance.y < 0f || holdDown && distance.y > 0f)) pulling = true
          if (pulling) {
            change.consume()
            if (!change.pressed && infoEnabled && distance.y < -viewConfiguration.touchSlop) currentInfo()
          }
        }
      } while (event.changes.any { it.pressed })
    }
  }
}

/** F6C.2 and F6C.3 provide the type-specific controls and readers. */
@Composable
private fun ViewerBody(file: FluidViewerContent, chromeVisible: Boolean) {
  when (file) {
    is FluidViewerContent.Image -> FluidImagePreset(file)
    is FluidViewerContent.Media -> FluidMediaPreset(file, chromeVisible)
    is FluidViewerContent.Pages -> FluidPagesPreset(file, chromeVisible)
    is FluidViewerContent.Text -> FluidTextPreset(file)
    is FluidViewerContent.Unknown -> FluidUnknownPreset(file)
    // F6C.8: le due forme nuove, con il preset minimo (quelli veri: F6C.9 e le famiglie).
    is FluidViewerContent.Grid -> FluidGridPreset(file, chromeVisible)
    is FluidViewerContent.Custom -> FluidCustomPreset(file, chromeVisible)
  }
}

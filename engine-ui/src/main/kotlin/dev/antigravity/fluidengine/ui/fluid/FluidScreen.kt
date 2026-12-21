package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.onFocusChanged
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidKeyboardBarContent
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidKeyboardBarHeight
import dev.antigravity.fluidengine.ui.fluid.toolbar.LocalFluidKeyboardDock
import dev.antigravity.fluidengine.ui.fluid.toolbar.rememberFluidKeyboardDock

import dev.antigravity.fluidengine.ui.theme.LocalRouteMotionSignals
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.isFinite
import androidx.compose.ui.util.lerp
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.background
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityRetractedRing
import dev.antigravity.fluidengine.ui.fluid.activity.fluidToolbarWithActivity
import dev.antigravity.fluidengine.ui.fluid.toolbar.LocalFluidToolbarRetraction
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidTitleSelectorState
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidTitleSpot
import dev.antigravity.fluidengine.ui.fluid.toolbar.rememberFluidTitleEllipsisWidth
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidTitleSelectorDisc
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidTitleSelectorDefaults
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidTitleSelectorReserve
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidTitleSelectorReadable
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidTitleSelectorTarget
import dev.antigravity.fluidengine.ui.fluid.toolbar.rememberFluidTitleSelector
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarBar
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidBottomBar
import dev.antigravity.fluidengine.ui.fluid.toolbar.bottomBarHeight
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidBottomBarExtraInset
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarDeclaration
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarMinimizeState
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarScope
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarSearchOverlay
import dev.antigravity.fluidengine.ui.fluid.toolbar.ToolbarSearch
import dev.antigravity.fluidengine.ui.fluid.toolbar.LocalBottomSearchWidth
import dev.antigravity.fluidengine.ui.fluid.toolbar.LocalToolbarSearch
import dev.antigravity.fluidengine.ui.fluid.toolbar.rememberOwnedSearch
import dev.antigravity.fluidengine.ui.fluid.toolbar.rememberToolbarSearch
import dev.antigravity.fluidengine.ui.fluid.toolbar.rememberToolbarSearchListRoom
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidConsumedInsets
import dev.antigravity.fluidengine.ui.fluid.toolbar.LocalPrincipalSearchActive
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidSearchLegacyActions
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarSearchSite
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarSearchSlot
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.fluid.toolbar.LocalFluidToolbarMinimize
import dev.antigravity.fluidengine.ui.fluid.toolbar.buildFluidToolbar
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidBarMinimizeDirection
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidToolbarMinimizeLayer
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidToolbarSearchGlassProgress
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidToolbarSearchItem
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidSelectionAnnouncement
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidSelectionBackEffect
import dev.antigravity.fluidengine.ui.fluid.toolbar.bottomReplacesTabBar
import dev.antigravity.fluidengine.ui.fluid.toolbar.bottomReservesSpace
import dev.antigravity.fluidengine.ui.fluid.toolbar.buildFluidScreenToolbar
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidTitleHandoffLayer
import dev.antigravity.fluidengine.ui.fluid.toolbar.rememberFluidTitleAboveBar
import dev.antigravity.fluidengine.ui.fluid.toolbar.rememberFluidTitleHandoff
import dev.antigravity.fluidengine.ui.fluid.toolbar.selection
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.unit.Velocity
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import dev.antigravity.fluidengine.ui.fluid.icons.ArrowBackIosNew
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.theme.LocalFluidRouteFront
import dev.antigravity.fluidengine.ui.page.FluidPageBarSlot
import dev.antigravity.fluidengine.ui.page.FluidPageBarSpec
import dev.antigravity.fluidengine.ui.page.FluidPageMove
import dev.antigravity.fluidengine.ui.page.LocalFluidPageBar
import dev.antigravity.fluidengine.ui.page.LocalFluidPagePreparing
import dev.antigravity.fluidengine.ui.page.LocalFluidPageTransition
import dev.antigravity.fluidengine.ui.page.RegisterFluidPageBar
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.Snapshot
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidAdaptiveMillis
import dev.antigravity.fluidengine.ui.glass.quality.android.ObserveGlassScroll
import dev.antigravity.fluidengine.ui.glass.field.glassProbe
import dev.antigravity.fluidengine.ui.glass.field.glassProbeAvailable
import dev.antigravity.fluidengine.ui.glass.field.GlassScrollEdgeSplit
import dev.antigravity.fluidengine.ui.glass.field.rememberGlassProbeState
import dev.antigravity.fluidengine.ui.theme.LocalFluidStatusBarSide
import dev.antigravity.fluidengine.ui.theme.LocalFluidThemeSides
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveFilter
import dev.antigravity.fluidengine.ui.glass.field.GlassBackdropStats
import dev.antigravity.fluidengine.ui.glass.field.GlassProbeGroupReading
import dev.antigravity.fluidengine.ui.theme.fluidOpaqueThemeBackground
import androidx.compose.ui.geometry.Rect

/**
 * Coordinates chrome that lives above the navigation host without sharing render layers between
 * destinations.
 *
 * Every [FluidScreen] owns its own [GlassBackdropState]. Screens register that state while composed,
 * and the one that is actually **in front** becomes the source sampled by the floating tab bar, so
 * no two screens ever write into the same graphics-layer instances.
 *
 * "In front" is not "registered last", and the difference is a whole gesture long. During a
 * predictive back both destinations are composed for as long as the finger stays down: electing the
 * newest registration made the bar refract the destination from the very first frame, so the pill
 * changed colour while the page underneath had not moved at all. The screen tells the controller
 * whether it is in front — see `LocalFluidRouteFront` — and the last registration wins only among
 * those that say yes. With no route host in the tree nobody says no, and the old behaviour stands.
 */
/**
 * Quale registrazione la chrome deve rifrangere: l'ultima fra quelle davanti, e se nessuna si
 * dichiara davanti l'ultima e basta.
 *
 * Funzione a se' perche' e' l'unica cosa che vale la pena verificare del registro, ed e' quella che
 * si rompe in silenzio: sbagliarla non fa fallire niente, fa solo cambiare colore alla pillola nel
 * momento sbagliato di un gesto.
 */
internal fun <K> frontMostBackdropKey(order: List<K>, front: Set<K>): K? =
  order.lastOrNull { it in front } ?: order.lastOrNull()

/**
 * La barra in basso di una [FluidScreen] come la vede la shell (piano «iOS in Android», F6B.1): una per schermata, con
 * la stessa identità per tutta la sua vita, eletta da [FluidChromeController.bottomReplacement].
 *
 * La schermata la scrive **in composizione** (come la barra dell'host delle pagine): la shell che si compone dopo le
 * pagine la legge già nello stesso passaggio. I campi sono stati separati perché chi deve sapere solo se la tab bar va
 * sostituita ([replacesTabBar], che cambia entrando e uscendo da una selezione) non ricomponga a ogni nuova
 * dichiarazione della pagina ([declaration]).
 */
@Stable
internal class FluidBottomReplacement {
  /** A full-screen route may withdraw the glass that the shell draws on its behalf. */
  var minimize: dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarMinimizeProgress? = null

  /**
   * La barra dichiarata della pagina, intera: le voci in basso sono quelle con `FluidToolbarPlacement.BottomBar`
   * ([FluidToolbarDeclaration.hasBottomBar]), la selezione si legge con `declaration.selection`. Null senza barra.
   */
  var declaration: FluidToolbarDeclaration? by mutableStateOf(null)

  /**
   * La barra in basso della pagina chiede il posto della tab bar (una selezione `ReplacingTabBar` con delle azioni, un
   * visore dei file). F8.105: senza tasti in basso nella [declaration] (il visore di una foto) al posto della tab bar non
   * c'è niente: la tab bar si ritira.
   */
  var replacesTabBar: Boolean by mutableStateOf(false)

  /**
   * Il contesto della pagina (le sue parole, la sua aptica, lo spazio dei nomi delle sorgenti), per disegnare le sue voci
   * fuori dalla pagina come fa l'host delle pagine con la barra in alto.
   */
  var context: CompositionLocalContext? = null
}

@Stable
class FluidChromeController internal constructor(
  private val bottomBarVelocityThresholdPx: Float,
  private val densityPx: Float,
) {
  private val backdrops = LinkedHashMap<Any, GlassBackdropState>()
  private val frontKeys = mutableSetOf<Any>()
  private var transitionOwner: Any? = null
  private var transitionBackdrop: GlassBackdropState? = null
  private val refreshers = HashMap<Any, () -> Unit>()
  private val _activeBackdrop = mutableStateOf<GlassBackdropState?>(null)
  private val _bottomBarOffsetPx = mutableFloatStateOf(0f)
  private var bottomBarTravelPx = 0f
  private var pendingScrollPx = 0f
  private val bottomBars = HashMap<Any, FluidBottomReplacement>()
  private val replacementHolds = HashSet<Any>()
  private var heldReplacementKey: Any? = null
  private val _bottomReplacement = mutableStateOf<FluidBottomReplacement?>(null)
  private val replacementClaims = HashSet<Any>()
  private val _bottomReplacementClaimed = mutableStateOf(false)

  val activeBackdrop: State<GlassBackdropState?> = _activeBackdrop
  val bottomBarOffsetPx: State<Float> = _bottomBarOffsetPx

  /**
   * R37 · E-108 · Gli host delle pagine davanti con una pagina da togliere (`FluidPageHost`, `FluidNavHost`). Finché ce n'è
   * uno, Indietro è delle pagine: il «torna alla scheda di prima» della ricerca nella chrome (la tab bar, la navigazione
   * adattiva) si fa da parte. Il suo gestore nasce quando si sceglie la ricerca, dopo quelli delle pagine: senza questo, una
   * scheda tornata davanti con una pagina aperta cambiava scheda al primo Indietro invece di chiudere la pagina.
   */
  private val pagesHoldingBack = mutableStateMapOf<Any, Unit>()

  /**
   * R37 · E-108 · Vero se una pagina davanti ha qualcosa da togliere con Indietro (vedi [setPageHoldsBack]). Revisione della
   * R37: senza gli host in [except], quelli che **contengono** chi chiede (la tab bar o la navigazione dentro la pagina di
   * un `FluidNavHost` di radice, `fluidEnclosingPageHosts`): una pagina da togliere ce l'hanno sotto la pagina delle schede,
   * non davanti a loro, e la R37 li contava, spegnendo per sempre il «torna alla scheda di prima» della ricerca.
   */
  internal fun pageHoldsBack(except: Collection<Any> = emptyList()): Boolean = pagesHoldingBack.keys.any { it !in except }

  /** R37.1 · E-135 · Chi vuole sapere **subito** quando cambia [pageHoldsBack]: i gestori della chrome. Non è stato. */
  private val holdsBackWatchers = mutableListOf<() -> Unit>()

  /** R37.1 · E-135 · [onChange] a ogni cambio di [pageHoldsBack], nel momento stesso; restituisce come smettere. */
  internal fun watchPageHoldsBack(onChange: () -> Unit): () -> Unit {
    holdsBackWatchers += onChange
    return { holdsBackWatchers -= onChange }
  }

  /**
   * R37 · E-108 · L'host [owner] davanti ha ([holds]) o non ha più una pagina da togliere. R37.1 · E-135: i gestori della
   * chrome lo sanno qui, subito ([watchPageHoldsBack]). Fino alla R37.1 lo leggevano alla ricomposizione dopo: nel primo
   * fotogramma del ritorno su una scheda con una pagina aperta, il «torna alla scheda di prima» appena composto era ancora
   * acceso, sopra l'host, e Indietro cambiava scheda invece di chiudere la pagina.
   */
  internal fun setPageHoldsBack(owner: Any, holds: Boolean) {
    val known = Snapshot.withoutReadObservation { owner in pagesHoldingBack }
    when {
      holds && !known -> pagesHoldingBack[owner] = Unit
      !holds && known -> pagesHoldingBack.remove(owner)
      else -> return
    }
    for (watcher in holdsBackWatchers.toList()) watcher()
  }

  /**
   * La barra in basso della pagina **davanti** (piano «iOS in Android», F6B.1): il canale da cui la tab bar legge se la
   * pagina chiede il suo posto ([FluidBottomReplacement.replacesTabBar], una selezione in
   * `FluidSelectionBarPlacement.ReplacingTabBar`) e che cosa mettere al suo posto ([FluidBottomReplacement.declaration]).
   *
   * **Si elegge come [activeBackdrop]** (l'ultima registrazione fra quelle davanti, [frontMostBackdropKey]), con una
   * differenza che è la regola D1: **durante un gesto indietro non confermato l'elezione resta ferma** sulla pagina che
   * c'era quando il gesto è cominciato ([holdBottomReplacement], che l'host delle pagine tiene finché la pila non cambia).
   * Il «davanti» del vetro passa di mano a metà uscita, ed è giusto per il vetro, che rifrange quello che si vede; la
   * barra delle azioni invece non deve cambiare finché il dito decide. Annullato il gesto, non è cambiato niente;
   * confermato, la pila cambia e l'elezione riprende.
   *
   * L'oggetto eletto è uno per schermata e non cambia identità: chi legge [State.value] ricompone quando cambia la
   * pagina davanti, chi legge i suoi campi quando cambia la dichiarazione. Null senza schermate registrate.
   *
   * Per F6B.2 (la tab bar che diventa la capsula delle azioni, un vetro solo): la tab bar legge questo canale e, quando
   * la disegna lei, lo dice con [claimBottomReplacement]; da quel momento la schermata non disegna più la sua barra in
   * basso per le selezioni che sostituiscono la tab bar, e la capsula è una sola.
   */
  internal val bottomReplacement: State<FluidBottomReplacement?> = _bottomReplacement

  /** Qualcuno (la tab bar, F6B.2) disegna la sostituzione: le schermate non disegnano la loro. */
  internal val bottomReplacementClaimed: Boolean get() = _bottomReplacementClaimed.value

  /** La barra in basso di una schermata registrata sotto [key] (vedi [bottomReplacement]); null la toglie. */
  internal fun setBottomReplacement(key: Any, replacement: FluidBottomReplacement?) {
    if (replacement == null) bottomBars.remove(key) else bottomBars[key] = replacement
    electBottomReplacement()
  }

  /**
   * Tiene ferma l'elezione di [bottomReplacement] finché almeno un [owner] la tiene (D1): l'host delle pagine la tiene
   * dall'inizio di un gesto indietro fino alla conferma (la pila cambia) o alla fine dell'annullo.
   */
  internal fun holdBottomReplacement(owner: Any, hold: Boolean) {
    val was = replacementHolds.isNotEmpty()
    if (hold) replacementHolds += owner else replacementHolds -= owner
    val now = replacementHolds.isNotEmpty()
    if (now == was) return
    heldReplacementKey = if (now) frontMostBackdropKey(backdrops.keys.toList(), frontKeys) else null
    electBottomReplacement()
  }

  /** Chi disegna [bottomReplacement] al posto della tab bar lo dice qui (F6B.2), e lo ritira quando smette. */
  internal fun claimBottomReplacement(owner: Any, claimed: Boolean) {
    if (claimed) replacementClaims += owner else replacementClaims -= owner
    _bottomReplacementClaimed.value = replacementClaims.isNotEmpty()
  }

  private fun electBottomReplacement() {
    val held = heldReplacementKey?.takeIf { replacementHolds.isNotEmpty() && it in backdrops }
    val key = held ?: frontMostBackdropKey(backdrops.keys.toList(), frontKeys)
    val elected = key?.let(bottomBars::get)
    if (_bottomReplacement.value !== elected) _bottomReplacement.value = elected
  }

  internal fun registerBackdrop(key: Any, backdrop: GlassBackdropState) {
    backdrops.remove(key)
    backdrops[key] = backdrop
    electActiveBackdrop()
  }

  /**
   * Il fondale nuovo di una schermata gia' registrata, al suo posto: lo stato «davanti» e l'ordine dell'elezione restano
   * quelli che erano. Una schermata il cui fondale cambia (la striscia in basso che arriva o se ne va) non e' una schermata
   * nuova: fino a S4c si registrava di nuovo, e la nuova registrazione perdeva il davanti (lo rimette solo l'effetto del
   * davanti, che non riparte) e passava in fondo all'ordine. Ignorata se [key] non e' registrata.
   */
  internal fun updateBackdrop(key: Any, backdrop: GlassBackdropState) {
    val was = backdrops[key] ?: return
    if (was === backdrop) return
    backdrops[key] = backdrop
    electActiveBackdrop()
  }

  /**
   * Dice se la schermata sta occupando davvero lo schermo.
   *
   * Separata dalla registrazione perche' i due momenti non coincidono: una schermata entra in
   * composizione all'inizio di una transizione e diventa davanti solo quando la transizione si
   * compie — o non lo diventa mai, se il gesto viene annullato.
   */
  internal fun setBackdropFront(key: Any, isFront: Boolean) {
    if (!backdrops.containsKey(key)) return
    val changed = if (isFront) frontKeys.add(key) else frontKeys.remove(key)
    if (changed) {
      electActiveBackdrop()
      // La barra si rivela quando una pagina arriva davvero davanti, non quando entra in scena:
      // altrimenti bastava iniziare un gesto di back per farla ricomparire.
      if (isFront) revealBottomBar()
    }
  }

  internal fun unregisterBackdrop(key: Any) {
    refreshers.remove(key)
    bottomBars.remove(key)
    backdrops.remove(key) ?: return
    frontKeys.remove(key)
    electActiveBackdrop()
  }

  /**
   * L'ultima registrazione fra quelle davanti, e se nessuna lo dichiara l'ultima e basta.
   *
   * Il ripiego tiene in piedi tutto cio' che non vive dentro un host di rotta: anteprime, la
   * gallery di esempio, una schermata sola dentro un'Activity.
   */
  private fun electActiveBackdrop() {
    val key = frontMostBackdropKey(backdrops.keys.toList(), frontKeys)
    _activeBackdrop.value = transitionBackdrop ?: key?.let(backdrops::get)
    electBottomReplacement()
  }

  /**
   * Mentre due pagine si muovono (3.0, l'host delle pagine) la chrome rifrange **tutte e due**,
   * ognuna dove sta in quel fotogramma: [backdrop] e' l'impilamento delle due registrazioni, e
   * scavalca l'elezione finche' [owner] non lo toglie (null). Senza, il vetro della tab bar cambiava
   * fondale di colpo a meta' gesto, quando il davanti passava di mano.
   */
  internal fun setTransitionBackdrop(owner: Any, backdrop: GlassBackdropState?) {
    if (backdrop != null) {
      transitionOwner = owner
      transitionBackdrop = backdrop
    } else if (transitionOwner === owner) {
      transitionOwner = null
      transitionBackdrop = null
    } else {
      return
    }
    electActiveBackdrop()
  }

  /** L'aggiornamento della pagina registrata sotto [key], o null se non ne ha (o ne ha uno in corso). */
  internal fun setRefresh(key: Any, onRefresh: (() -> Unit)?) {
    if (onRefresh == null) refreshers.remove(key) else refreshers[key] = onRefresh
  }

  /**
   * Aggiorna la pagina che sta davanti, la stessa che la barra delle schede rifrange: e' quello che
   * fa Ctrl+R su una tastiera fisica, cioe' il gesto di tirare giu' la pagina senza toccarla.
   *
   * Davanti vuol dire la stessa elezione del fondale della barra: durante un gesto di back la
   * pagina che sta uscendo resta quella davanti finche' il gesto non si chiude, e il dettaglio di
   * una pagina a due pannelli non si registra, quindi si aggiorna l'elenco — cioe' la sezione.
   *
   * @return false se la pagina davanti non si aggiorna (non ha un `onRefresh`, o lo sta gia' facendo).
   */
  fun refreshFront(): Boolean {
    val key = frontMostBackdropKey(backdrops.keys.toList(), frontKeys) ?: return false
    val refresh = refreshers[key] ?: return false
    refresh()
    return true
  }

  fun updateBottomBarTravel(travelPx: Float) {
    bottomBarTravelPx = travelPx.coerceAtLeast(0f)
    _bottomBarOffsetPx.floatValue = _bottomBarOffsetPx.floatValue
      .coerceIn(0f, bottomBarTravelPx)
  }

  fun onBottomBarScroll(availableY: Float) {
    if (bottomBarTravelPx <= 0f || availableY == 0f) return
    // A gesture has to commit to a direction before the bar answers it. Without this the bar
    // tracked every wobble of a fast, direction-changing scroll one pixel at a time, which is what
    // made it flicker in and out instead of reading as a deliberate response.
    if (pendingScrollPx != 0f && sign(pendingScrollPx) != sign(availableY)) pendingScrollPx = 0f
    pendingScrollPx += availableY
    val threshold = bottomBarCommitThresholdPx(
      hidingTravel = pendingScrollPx < 0f,
      density = densityPx,
    )
    if (abs(pendingScrollPx) < threshold) return
    val effective = pendingScrollPx - sign(pendingScrollPx) * threshold
    pendingScrollPx = sign(pendingScrollPx) * threshold
    _bottomBarOffsetPx.floatValue = calculateBottomBarOffset(
      currentOffsetPx = _bottomBarOffsetPx.floatValue,
      availableY = effective,
      travelPx = bottomBarTravelPx,
    )
  }

  fun revealBottomBar() {
    pendingScrollPx = 0f
    _bottomBarOffsetPx.floatValue = 0f
    reveals.intValue++
  }

  /**
   * Quante volte la chrome in basso è stata rivelata ([revealBottomBar]): la lista davanti tornata in cima, comunque ci sia
   * arrivata (col dito o con un salto programmato, che non passa dallo scorrimento annidato), o una pagina arrivata
   * davanti. La pillola di `FluidAdaptiveNavigation` lo segue e si riapre (F8.77, M-90 di Pampa Mail), come la tab bar
   * di iOS quando la lista torna in cima.
   */
  internal val reveals = mutableIntStateOf(0)

  suspend fun settleBottomBar(velocityY: Float) {
    pendingScrollPx = 0f
    val start = _bottomBarOffsetPx.floatValue
    val target = calculateBottomBarSettleTarget(
      currentOffsetPx = start,
      travelPx = bottomBarTravelPx,
      velocityY = velocityY,
      velocityThresholdPx = bottomBarVelocityThresholdPx,
    )
    if (start == target) return
    animate(
      initialValue = start,
      targetValue = target,
      animationSpec = FluidMotion.snappy(),
    ) { value, _ ->
      _bottomBarOffsetPx.floatValue = value.coerceIn(0f, bottomBarTravelPx)
    }
  }
}

@Composable
fun rememberFluidChromeController(): FluidChromeController {
  val density = LocalDensity.current.density
  val velocityThresholdPx = bottomBarVelocityThresholdPx(density)
  return remember(velocityThresholdPx, density) {
    FluidChromeController(
      bottomBarVelocityThresholdPx = velocityThresholdPx,
      densityPx = density,
    )
  }
}

@Composable
fun rememberFluidChromeScrollConnection(
  controller: FluidChromeController,
  enabled: Boolean,
): NestedScrollConnection = remember(controller, enabled) {
  object : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
      if (enabled) controller.onBottomBarScroll(available.y)
      return Offset.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
      if (enabled) controller.settleBottomBar(consumed.y + available.y)
      return Velocity.Zero
    }
  }
}

internal fun calculateBottomBarOffset(
  currentOffsetPx: Float,
  availableY: Float,
  travelPx: Float,
): Float {
  if (travelPx <= 0f) return 0f
  // Nested-scroll Y is negative while content moves towards the end of the list.
  return (currentOffsetPx - availableY).coerceIn(0f, travelPx)
}

internal fun calculateBottomBarSettleTarget(
  currentOffsetPx: Float,
  travelPx: Float,
  velocityY: Float,
  velocityThresholdPx: Float,
): Float {
  if (travelPx <= 0f) return 0f
  val threshold = velocityThresholdPx.coerceAtLeast(0f)
  return when {
    velocityY < -threshold -> travelPx
    velocityY > threshold -> 0f
    currentOffsetPx >= travelPx * 0.5f -> travelPx
    else -> 0f
  }
}

internal fun bottomBarVelocityThresholdPx(density: Float): Float =
  BottomBarVelocityThresholdDpPerSecond * density.coerceAtLeast(0f)

/**
 * How far a scroll must travel in one direction before the bar answers it.
 *
 * Asymmetric on purpose: getting the bar out of the way is a considered response to a deliberate
 * downward read, while getting it back is what someone does when they want to leave — so revealing
 * commits almost immediately and hiding takes real intent.
 */
internal fun bottomBarCommitThresholdPx(hidingTravel: Boolean, density: Float): Float {
  val dp = if (hidingTravel) BottomBarHideCommitDp else BottomBarRevealCommitDp
  return dp * density.coerceAtLeast(0f)
}

/**
 * Quanta parte della larghezza prende l'area viva del conteggio di una selezione: il centro della barra, fra «Seleziona
 * tutto» e «Fine». **A occhio** (F6B.1, 21 novembre 2026): conta solo che stia sul conteggio e non sui tasti.
 */
private const val FluidSelectionAnnouncementWidth = 0.4f

private const val BottomBarVelocityThresholdDpPerSecond = 200f
private const val BottomBarHideCommitDp = 36f
private const val BottomBarRevealCommitDp = 10f

/** Sceglie quando far posto alla lettura ritirando la barra superiore. */
enum class FluidBarMinimizeBehavior {
  /** Ritiro verso il fondo della lista solo se la ricerca è dichiarata [FluidSearchPlacement.Principal]. */
  Automatic,
  Never,
  /** Ritira andando verso il fondo, rivela tornando verso l'inizio. */
  OnScrollDown,
  /** Ritira andando verso l'inizio, rivela andando verso il fondo. */
  OnScrollUp,
}

/** La lista può rifrangersi nel campo fissato, ma il titolo in ritorno deve avere spazio anche a lista già scorsa. */
internal fun fluidMinimizeListClip(statusPx: Float, travelPx: Float, fieldPx: Int, progress: Float): Float =
  statusPx + travelPx * (1f - progress.coerceIn(0f, 1f)) + fieldPx * (1f - fluidToolbarSearchGlassProgress(progress))

/** La quota consumata dal ritiro coincide con quella che libera l'inset. */
@Composable
private fun rememberTopBarScrollConnection(
  minimize: FluidToolbarMinimizeState?,
  adjustsInsets: Boolean,
  list: LazyListState,
  front: State<Boolean>,
): NestedScrollConnection? {
  val scope = rememberCoroutineScope()
  val velocityThreshold = bottomBarVelocityThresholdPx(LocalDensity.current.density)
  return remember(minimize, adjustsInsets, list, front, velocityThreshold, scope) {
    if (minimize == null) return@remember null
    object : NestedScrollConnection {
      private var settling: Job? = null

      override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (!front.value || source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
        settling?.cancel()
        val canHide = if (minimize.direction < 0f) list.canScrollForward else list.canScrollBackward
        val consumed = minimize.scroll(available.y, canHide)
        return if (adjustsInsets) Offset(0f, consumed) else Offset.Zero
      }

      override suspend fun onPreFling(available: Velocity): Velocity {
        if (front.value) {
          settling?.cancel()
          settling = scope.launch { minimize.settle(available.y, velocityThreshold) }
        }
        return Velocity.Zero
      }
    }
  }
}

val LocalFluidChromeController: ProvidableCompositionLocal<FluidChromeController?> =
  staticCompositionLocalOf { null }

/**
 * La chrome che la [FluidScreen] di fuori sta gia' servendo come pagina, o null fuori da una [FluidScreen] (correzioni
 * dopo S4b). Una schermata composta dentro un'altra (lo schermo «Foto» della galleria dei menu, alto 320 dp dentro la
 * lista) non e' la pagina: se si registrasse, vincerebbe l'elezione ([frontMostBackdropKey], l'ultima registrata fra quelle
 * davanti, e il «davanti» lo eredita) e modali, menu e tab bar campionerebbero solo lei. Sul Tab S9 la sfocatura del vetro
 * ne stirava i bordi su tutto lo schermo: le bande dietro il contestuale e la pagina bianca dietro i menu dal tasto.
 */
internal val LocalFluidScreenChrome: ProvidableCompositionLocal<FluidChromeController?> =
  staticCompositionLocalOf { null }

/**
 * Se una [FluidScreen] composta con [controller] serve la chrome come pagina: no se non c'e' chrome, e no se la schermata di
 * fuori ([enclosing], [LocalFluidScreenChrome]) serve gia' la stessa. Una chrome nuova dentro una pagina (lo zoom della
 * galleria, con un suo [ProvideFluidChrome]) la serve la sua prima schermata.
 */
internal fun fluidScreenServesChrome(controller: FluidChromeController?, enclosing: FluidChromeController?): Boolean =
  controller != null && controller !== enclosing

/**
 * Lets the shell ask whichever screen is on top to return to its top.
 *
 * Re-tapping the active tab is the gesture people reach for when they want to get back to the start
 * of a long list, and its absence is felt as the list being "stuck" at the bottom.
 */
@Stable
class FluidScrollToTopBus {
  internal val signal = mutableIntStateOf(0)

  fun request() {
    signal.intValue++
  }
}

val LocalFluidScrollToTop: ProvidableCompositionLocal<FluidScrollToTopBus?> =
  staticCompositionLocalOf { null }

/**
 * Room a screen must leave at the bottom for the floating tab bar. Provided by the app shell so no
 * screen has to know whether it is currently hosted under one.
 *
 * Dalla 4.0 dice anche se in basso c'è una tab bar: sopra zero, sotto il materiale `Liquid`, la [FluidScreen] mette
 * in fondo il suo bordo dello scorrimento (vedi [FluidScreenBottomEdge]).
 */
val LocalFluidBottomInset: ProvidableCompositionLocal<Dp> = compositionLocalOf { 0.dp }

/**
 * M-34 (R36) · Il bordo elastico della [FluidScreen] che contiene il corpo, o null fuori dalla sua lista. Serve a un figlio
 * annidato che scorre per conto suo (la pagina di [FluidWebContent]) per rivendicare il resto di un post-scroll in avanti
 * ([FluidEdgeOverscrollState.nestedChildClaimsForward]): in fondo alla lista la pagina deve poter scorrere ancora.
 */
internal val LocalFluidScreenOverscroll: ProvidableCompositionLocal<FluidEdgeOverscrollState?> =
  staticCompositionLocalOf { null }

/**
 * ENG-NEW-05 (R36) · Vero dentro la lista di una [FluidScreen]: il suo `contentPadding` in basso comprende gia' la barra di
 * navigazione ([FluidScreenDefaults.bottomContentPadding]) senza consumarne l'inset. Chi altrimenti riserverebbe da se' la
 * barra gestuale (la viewport interna di [FluidWebContent]) non la conta una seconda volta.
 */
internal val LocalFluidBottomSafeAreaCovered: ProvidableCompositionLocal<Boolean> =
  staticCompositionLocalOf { false }

/**
 * MG-02 (R36) · Se c'e' un dito giu' sul contenitore della lista di [FluidScreen]. Lo aggiorna
 * [fluidScreenPointerGuard] nel passo [PointerEventPass.Initial], prima dei figli: vede anche i tocchi che cadono su una
 * `AndroidView` (la WebView di [FluidWebContent]), che poi li prende per se'. Non consuma niente.
 *
 * Un dito fermo non produce eventi di scorrimento: senza questo il rientro orfano del bordo elastico
 * ([FluidEdgeOverscrollState.isScrollInProgress]) contava solo i ritardi fissi e chiudeva un pull-to-refresh tenuto.
 */
internal class FluidScreenPointerGuard {
  var pressed: Boolean = false
    private set

  /**
   * R40-B1 · Contatore incrementato solo all'inizio di un nuovo tocco (`false -> true`): consente a
   * `FluidScreenRefreshIndicator` di riaprire la modalità pull manuale se l'utente inizia un nuovo trascinamento
   * mentre `overscroll.endRefresh()` sta ancora rientrando, senza reagire a un dito già posato durante lo scorrimento.
   */
  var pressGeneration: Int by mutableIntStateOf(0)
    private set

  /** Un evento del contenitore: giu' se almeno un puntatore e' premuto (un secondo dito che si alza non basta). */
  fun observe(event: PointerEvent) {
    val nowPressed = event.changes.fastAny { it.pressed }
    if (nowPressed && !pressed) pressGeneration++
    pressed = nowPressed
  }

  /** Il modificatore se ne va (o ricomincia): nessun dito resta giu' per sempre. */
  fun reset() {
    pressed = false
  }

  /** Il predicato da dare a [FluidEdgeOverscrollState.isScrollInProgress]: vedi [fluidScreenScrollActive]. */
  fun scrollInProgress(listScrolling: () -> Boolean): () -> Boolean =
    { fluidScreenScrollActive(listScrolling(), pressed) }
}

/** MG-02 (R36) · Lo scorrimento della schermata e' in corso finche' la lista scorre o un dito resta giu'. Pura. */
internal fun fluidScreenScrollActive(listScrolling: Boolean, pointerPressed: Boolean): Boolean =
  listScrolling || pointerPressed

/** MG-02 (R36) · Osserva i puntatori del contenitore per [guard], senza consumarli. Vedi [FluidScreenPointerGuard]. */
internal fun Modifier.fluidScreenPointerGuard(guard: FluidScreenPointerGuard): Modifier =
  pointerInput(guard) {
    try {
      awaitPointerEventScope {
        while (true) guard.observe(awaitPointerEvent(PointerEventPass.Initial))
      }
    } finally {
      guard.reset()
    }
  }

/**
 * La coda della fascia di vetro sotto la riga dei tasti, dove la fascia resta (il ripiego del bordo dello scorrimento).
 * Fuori da [FluidScreenDefaults] perché il nome pubblico ([FluidScreenDefaults.GlassFadeTail]) è deprecato, e l'engine
 * che la usa ancora per il ripiego non deve passare da lui.
 */
internal val FluidTopBarClassicFadeTail: Dp = 34.dp

/**
 * Quanto spazio questa schermata mette fra due item della sua lista.
 *
 * Pubblicato perche' un helper che emette PIU' item che devono leggersi come UNO solo non ha altro
 * modo di sapere quanta aria deve richiudere. Vedi `FluidGroupSegment`.
 */
val LocalFluidItemSpacing = compositionLocalOf { FluidScreenDefaults.ItemSpacing }

object FluidScreenDefaults {
  /** La riga dei controlli segue il diametro del vetro per tenere allineati tasti e titolo. */
  val ControlRowHeight: Dp = FluidMetrics.GlassButtonLens

  /**
   * Lo scorrimento che resta limpido prima che il bordo dello scorrimento compaia, perché un tocco appena accennato
   * non lo faccia lampeggiare. Dalla 4.0 vale per il bordo dello scorrimento ([FluidScrollEdge]) in alto e in basso, e
   * per la fascia di vetro dove questa resta (sotto Android 13, `FluidGlassModel.Classic`).
   */
  val ScrollEdgeDeadZone: Dp = 8.dp

  /** Lo scorrimento, dopo [ScrollEdgeDeadZone], in cui il bordo dello scorrimento arriva pieno. */
  val ScrollEdgeRampDistance: Dp = 64.dp

  /** Initial travel kept optically clear, so a tiny touch does not flash the material on. */
  @Deprecated(
    "Dalla 4.0 la barra non ha più uno «schermo» di vetro: la soglia è quella del bordo dello scorrimento. " +
      "Stesso valore.",
    ReplaceWith("FluidScreenDefaults.ScrollEdgeDeadZone"),
  )
  val ShieldDeadZone: Dp = ScrollEdgeDeadZone

  /** Travel after the dead zone over which the top material reaches full strength. */
  @Deprecated(
    "Dalla 4.0 la barra non ha più uno «schermo» di vetro: la rampa è quella del bordo dello scorrimento. " +
      "Stesso valore.",
    ReplaceWith("FluidScreenDefaults.ScrollEdgeRampDistance"),
  )
  val ShieldRampDistance: Dp = ScrollEdgeRampDistance

  /**
   * Soft tail below the control row, removing the hard edge of a rectangular top bar.
   *
   * Dalla 4.0 vale solo dove resta la fascia di vetro (sotto Android 13, `FluidGlassModel.Classic`, un compilatore che
   * rifiuta la striscia). Sotto il materiale `Liquid` il bordo dello scorrimento arriva più in basso, fin dove lo porta
   * il suo profilo: [FluidScrollEdgeDefaults.reach], cioè 1,4 × [FluidScrollEdgeDefaults.ControlHeight] sotto la riga
   * dei tasti.
   */
  @Deprecated(
    "Dalla 4.0, sotto il materiale Liquid, la barra lascia FluidScrollEdgeDefaults.reach sotto la riga dei tasti; " +
      "questo resta per la fascia di ripiego.",
  )
  val GlassFadeTail: Dp = FluidTopBarClassicFadeTail

  /**
   * Room the docked title leaves on each side for bar buttons. Wider than a bar button because the
   * compact title is now large enough that a near miss reads as a collision.
   *
   * 84 dp dalla 4.0 (era 76): segue i tasti, che stanno a 16 dp dal bordo invece che a 8
   * ([FluidMetrics.CompactTitleInset]). Un titolo lungo si tronca 8 dp prima per lato.
   */
  val CompactTitleInset: Dp = FluidMetrics.CompactTitleInset

  val HorizontalPadding: Dp = 20.dp

  /**
   * Quanto puo' allargarsi il contenuto di una pagina prima che il margine cresca al posto suo.
   *
   * Una riga di testo oltre gli ottanta caratteri si legge peggio, e su un tablet in orizzontale
   * una lista a tutta larghezza ne fa duecento. Il numero e' quello di una colonna di lettura comoda
   * a bodyLarge; una schermata che vuole davvero tutta la larghezza passa [Dp.Infinity].
   */
  val ContentMaxWidth: Dp = 760.dp

  val ItemSpacing: Dp = 14.dp
  val TitleTopSpacing: Dp = 4.dp

  /**
   * Le righe del titolo grande di serie (R36, richiesta di Pampa Mail): due, poi i puntini. Una pagina di lettura che non
   * vuole troncare un titolo lungo (l'oggetto di una mail) ne chiede di più con `FluidScreen(largeTitleMaxLines = …)`.
   */
  const val LargeTitleMaxLines: Int = 2

  /** How far the top edge must be pulled open before releasing it starts a refresh. */
  val RefreshTrigger: Dp = 76.dp

  /** How much of that stays open while the refresh runs, holding the indicator in view. */
  val RefreshHold: Dp = 56.dp
  val TitleBottomSpacing: Dp = 10.dp
  val ContentBottomSpacing: Dp = 28.dp

  /**
   * Total height of the top chrome, including the status bar it sits under. Dentro [FluidAdaptiveNavigation] nella forma
   * «tab bar in alto» comprende anche la fascia della capsula (F6B.12): la riga dei tasti sta sotto la capsula.
   */
  @Composable
  fun topBarHeight(): Dp =
    fluidTopChromeInset() + ControlRowHeight

  /**
   * **Dove finisce la chrome in alto, velo compreso** (F8.62, richiesta M-78 di Pampa Mail): [topBarHeight] più la coda
   * dello sfondo della barra, cioè il velo del bordo dello scorrimento ([FluidScrollEdgeDefaults.reach] del lato alto,
   * 1,4 × [FluidScrollEdgeDefaults.ControlHeight]) o, dove quello non c'è, la fascia di ripiego (34 dp). È l'altezza
   * che il velo usa davvero, nella schermata da sola e nella barra dell'host delle pagine.
   *
   * Serve a un pezzo dell'`overlay` di [FluidScreen] che sta in alto, come la [FluidJumpPill] «N nuove ↑». L'overlay sta
   * **sotto** la barra e sotto il suo velo (nell'host delle pagine la barra si disegna sopra le pagine): posato più su, non
   * si vede ma si tocca. Da qui in giù è libero. Vale col rail e la pillola delle schede, con la tab bar in alto (la sua
   * fascia è compresa) e con la ricerca nella barra (la riga è la stessa).
   *
   * ```
   * overlay = { backdrop ->
   *   FluidJumpPill(visible = nuove > 0, label = "$nuove nuove in alto", onClick = { … }, backdrop = backdrop,
   *     modifier = Modifier.align(Alignment.TopCenter).padding(top = FluidScreenDefaults.topOverlayInset()))
   * }
   * ```
   */
  @Composable
  fun topOverlayInset(): Dp =
    fluidTopBarChromeHeight(fluidTopChromeInset(), fluidChromeScrollEdge(), LocalFluidTopVeilShortening.current.value)

  /** Bottom padding a scrolling body needs so its last item clears the system and tab bars. */
  @Composable
  fun bottomContentPadding(extra: Dp = 0.dp): Dp =
    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
      LocalFluidBottomInset.current + extra + ContentBottomSpacing
}

private const val TitleItemKey = "fluid:large-title"

private val RefreshIndicatorSize: Dp = 24.dp

/**
 * Geometry shared by the large title and the compact bar, expressed so that nothing it exposes
 * changes while the list is being scrolled.
 *
 * The large title's anchor is *computed*, not measured: at rest the title item sits exactly at the
 * list's top content padding, so its baseline is that padding plus the text's own first baseline.
 * Measuring it instead would read a position that already includes the elastic edge's transform —
 * the anchor would then move with the very translation the morph adds on top of it, and the title
 * would travel at twice the speed of the content it belongs to.
 *
 * Only the compact anchor is measured, and only from an untransformed slot in the bar.
 *
 * Both anchors live in the **screen's own coordinates**, not the window's. The computed one is
 * screen-local by construction (it is made of the screen's paddings), so the measured one must be
 * converted into the same space — read it in window coordinates and any offset the app puts around
 * the screen becomes a translation error. That is not hypothetical: a tablet insets every page by
 * the width of the navigation rail, and the mismatch put the resting title a rail's width to the
 * left of its page, underneath the rail.
 */
@Stable
internal class FluidTitleMorphState(
  expandedLeftInScreen: Float,
  expandedTopInScreen: Float,
) {
  /**
   * F8.93 · Il margine sinistro del titolo grande. Cambia con la larghezza della schermata (oltre la misura di lettura il
   * margine cresce, [fluidScreenPadding]), quindi si **aggiorna al suo posto**, scritto in composizione: lo stato non si
   * rifà. Quando era una chiave dello stato, una pagina che cambia larghezza a ogni fotogramma (la lista accanto alla barra
   * laterale del tablet) rifaceva lo stato a ogni fotogramma: la copia della barra, legata allo stato nuovo e non ancora
   * misurato, si spegneva, e quella della lista, ricomposta solo al fotogramma dopo e ancora legata allo stato vecchio già
   * misurato, restava spenta. Il titolo spariva, e a fine corsa lampeggiava.
   */
  var expandedLeftInScreen by mutableFloatStateOf(expandedLeftInScreen)

  /**
   * R39 · E-155 · La cima del titolo grande a riposo: la barra in alto più [FluidScreenDefaults.TitleTopSpacing]. Come
   * [expandedLeftInScreen] si **aggiorna al suo posto**: sul tablet la fascia sopra la pagina (`LocalFluidTopChromeBand`,
   * il campo di ricerca della forma in alto) cambia a ogni fotogramma mentre la barra laterale si apre o si chiude, e
   * quando era una chiave dello stato lo stato si rifaceva a ogni fotogramma (lo stesso guasto di F8.93, in verticale):
   * dentro le pagine di un host col vetro nuovo la copia della barra restava sull'ancora vecchia, e per una decina di
   * fotogrammi si vedevano due titoli, il secondo più in basso, sopra i chip.
   */
  var expandedTopInScreen by mutableFloatStateOf(expandedTopInScreen)

  /** La prima linea di base dentro il titolo grande, dal suo layout; con [expandedTopInScreen] dà l'ancora di riposo. */
  private var expandedFirstBaseline by mutableFloatStateOf(Float.NaN)

  /** L'ancora di riposo del titolo grande: calcolata, mai misurata (vedi sopra). NaN prima del primo layout del titolo. */
  val restingBaselineInScreen: Float get() = expandedTopInScreen + expandedFirstBaseline
  var compactLeftInScreen by mutableFloatStateOf(Float.NaN)
    private set
  /** R38 · MG-19 · Larghezza della schermata in pixel, per ancorare il bordo destro (inizio) del titolo in RTL. */
  var screenWidthInScreen by mutableFloatStateOf(Float.NaN)
    private set
  /** R38 · MG-19 · Larghezza del titolo agganciato in pixel, per ancorare il bordo destro in RTL. */
  var compactWidthInScreen by mutableFloatStateOf(Float.NaN)
    private set
  var compactBaselineInScreen by mutableFloatStateOf(Float.NaN)
    private set

  /** Where the baseline sits inside the compact text node; the pivot of the whole transform. */
  var compactLocalBaseline by mutableFloatStateOf(Float.NaN)
    private set
  var expandedLineCount by mutableIntStateOf(1)
    private set
  var compactHasVisualOverflow by mutableStateOf(false)
    private set

  private var screenCoordinates: LayoutCoordinates? = null
  private var compactSlotCoordinates: LayoutCoordinates? = null
  private var compactTextSize = IntSize.Zero

  /**
   * Finche' risponde true le ancore non si rimisurano (3.0, l'host delle pagine).
   *
   * Dentro un host la barra sta nell'host, ferma, e la pagina si muove sotto: misurata mentre si
   * muove, l'ancora compatta prendeva la traslazione della pagina (o la parallasse di quella coperta)
   * e il titolo, a riposo, finiva un terzo di schermo piu' in la'. Le ancore valgono nelle coordinate
   * **non trasformate** della pagina, cioe' quelle che ha a riposo e davanti: si misurano solo li', e
   * [refresh] le rifa' appena il movimento finisce.
   */
  var frozen: () -> Boolean = { false }
  var headingCompensation: () -> Float = { 0f }

  /** Rifa' le ancore con le coordinate che ha, appena [frozen] torna false. */
  fun refresh() = rebuildCompact()

  /**
   * Letta nel blocco del layer di una copia del titolo grande: il blocco si riesegue quando la pagina comincia o smette
   * di muoversi nel suo host (giro di correzione di F4A, A3).
   *
   * Senza, il titolo grande della pagina sotto mancava per tutto il gesto indietro e compariva di colpo a riposo (D1 e
   * `pages.follow`, debug e bench, sul Tab S9 in S7 e sull'emulatore): il sottotitolo c'era, la copia del titolo aveva
   * opacità 1 e non veniva ridisegnata. Succede quando la pagina sotto non è mai stata davanti (la pila aperta all'avvio)
   * e il titolo si è ridisegnato mentre era coperta (l'arrivo del suo carattere): riapplicare il layer al primo
   * fotogramma del movimento lo fa tornare. La causa ultima, nel RenderThread, non è isolata: tenere la pagina coperta
   * nell'albero di disegno con l'opacità a zero non bastava. Costa una rilettura del blocco a ogni partenza e arrivo.
   */
  fun followPageMotion() {
    frozen()
  }

  /** Distance the title travels between its two resting places. NaN until both are measured. */
  val travelPx: Float
    get() {
      val resting = restingBaselineInScreen
      val compact = compactBaselineInScreen
      if (!resting.isFinite() || !compact.isFinite()) return Float.NaN
      return resting - compact
    }

  val isMeasured: Boolean
    get() = travelPx.isFinite() &&
      expandedLeftInScreen.isFinite() &&
      compactLeftInScreen.isFinite() &&
      screenWidthInScreen.isFinite() &&
      compactWidthInScreen.isFinite() &&
      compactLocalBaseline.isFinite()

  var peerArrival: () -> Boolean = { false }
  var peerDeparture: () -> Boolean = { false }
  private var peerBaseline by mutableFloatStateOf(Float.NaN)

  /**
   * R40-B1 · D1: dimentica la misura provvisoria del cambio scheda quando la pagina è ferma dietro a un'altra
   * (non è né in arrivo né in uscita come scheda). Scrittura sorvegliata: `Float.NaN != Float.NaN` sveglierebbe
   * comunque gli snapshot a riposo.
   */
  internal fun forgetPeer() {
    if (peerBaseline.isFinite()) peerBaseline = Float.NaN
  }

  /**
   * R39 · AG9. La prima voce può continuare sotto il titolo per centinaia di pixel. Fra schede la
   * pagina scorre solo in orizzontale, quindi la distanza verticale basta a riconoscere un titolo
   * già del tutto agganciato. Per le posizioni intermedie servono entrambe le ancore, come prima.
   */
  fun collapseProgress(scrolledPx: Float): Float {
    if (isMeasured) return titleCollapseProgress(scrolledPx, travelPx)
    if (scrolledPx == Float.POSITIVE_INFINITY) return 1f
    if (scrolledPx <= 0f || !peerBaseline.isFinite()) return 0f
    // Se un altro passaggio interrompe l'arrivo, conserva la distanza già misurata
    // solo mentre il titolo esce. La pagina coperta la ignora fino alla misura propria.
    if (frozen() && !peerArrival() && !peerDeparture()) return 0f
    val distance = restingBaselineInScreen - peerBaseline
    return if (distance.isFinite() && distance > 1f && scrolledPx >= distance) 1f else 0f
  }

  fun onExpandedTextLayout(result: TextLayoutResult) {
    expandedLineCount = result.lineCount
    expandedFirstBaseline = result.firstBaseline
  }

  /**
   * R39 · FY-66 · Dove sta [coordinates] nelle coordinate della schermata (quelle delle ancore), o null finché la
   * schermata non è posata. Per il controllo di `FluidCollapsingTitle` nelle build di debug.
   */
  fun positionInScreen(coordinates: LayoutCoordinates): Offset? {
    val screen = screenCoordinates ?: return null
    if (!screen.isAttached || !coordinates.isAttached) return null
    return screen.localPositionOf(coordinates, Offset.Zero)
  }

  fun onCompactTextLayout(result: TextLayoutResult) {
    compactLocalBaseline = result.firstBaseline
    compactTextSize = result.size
    compactHasVisualOverflow = result.hasVisualOverflow
    rebuildCompact()
  }

  fun onScreenPositioned(coordinates: LayoutCoordinates) {
    screenCoordinates = coordinates
    // L'origine viene riposizionata a ogni passo orizzontale. Durante il passo basta la prima
    // misura verticale. Se cambiano il testo o il posto nella barra, la rifanno i loro callback.
    if (!peerBaseline.isFinite() || !frozen()) rebuildCompact()
  }

  fun onCompactSlotPositioned(coordinates: LayoutCoordinates) {
    compactSlotCoordinates = coordinates
    rebuildCompact()
  }

  private fun rebuildCompact() {
    val hold = frozen()
    if (hold && (!peerArrival() || isMeasured)) return
    val coordinates = compactSlotCoordinates ?: return
    val screen = screenCoordinates ?: return
    if (!coordinates.isAttached || !screen.isAttached || compactTextSize == IntSize.Zero) return
    if (!compactLocalBaseline.isFinite()) return
    // Measured from the untransformed slot, never from the text node itself: the text carries the
    // morph's own graphics layer, so its position would include the transform being solved. And
    // converted into the screen's coordinates, so whatever the app has put around the screen — a
    // navigation rail's inset, a split-screen pane — cancels out instead of becoming a translation.
    val slotTopLeft = screen.localPositionOf(coordinates, Offset.Zero)
    val slotSize = coordinates.size
    val baseline = slotTopLeft.y + (slotSize.height - compactTextSize.height) / 2f + compactLocalBaseline
    if (hold) {
      peerBaseline = baseline
      return
    }
    screenWidthInScreen = screen.size.width.toFloat()
    compactWidthInScreen = compactTextSize.width.toFloat()
    compactLeftInScreen = slotTopLeft.x + (slotSize.width - compactTextSize.width) / 2f
    compactBaselineInScreen = baseline
    forgetPeer()
  }
}

/**
 * The compact title is the large title scaled down — same family, same weight, proportionally
 * scaled tracking — so that turning one into the other is a pure geometric transform. Two different
 * type styles cross-fading is what read as the title "changing font" partway through the scroll.
 *
 * At 0.62 the docked title lands near 21sp rather than the 17sp a navigation bar conventionally
 * uses. A bar title that is *only* legible reads as a caption for the page; this one still reads as
 * the page's name.
 */
private const val CompactTitleScale = 0.62f

/** How long each dynamic facet holds the bar before the next one takes over. */
private const val TitleFacetDwellMillis = 2_400L

/**
 * How far into the title's travel the subtitle has to be gone.
 *
 * Late, because it is no longer running from anything: the title travels at exactly the speed of the
 * page now, so the two can never meet. This is only tidiness — a second line arriving under a docked
 * title, inside the soft tail of the glass, is more material than that corner can carry.
 */
private const val SubtitleFadeFraction = 0.72f

/** A facet enters from below and the outgoing one leaves upwards: a single wheel, never a swap. */
private const val TitleFacetShiftFraction = 0.55f

@Composable
internal fun rememberCompactTitleStyle(expanded: TextStyle): TextStyle {
  val density = LocalDensity.current
  return remember(expanded, density) { fluidCompactTitleStyle(expanded, density) }
}

/**
 * Lo stile del titolo agganciato: quello del titolo grande per [CompactTitleScale]. FT-02b (Fluid Transit, R36): **la sua
 * riga sta sempre nella riga della barra** (46 dp, [FluidDockedTitleMaxLine] con l'aria sopra e sotto). Col testo
 * ingrandito oltre quella misura (al 200% col ridimensionamento lineare la riga sarebbe di 51 dp) il titolo agganciato
 * non cresce più: si ferma lì, come il titolo in linea di `UINavigationBar`, invece di uscire dalla riga, tagliarsi e
 * sfiorare la prima riga della lista sotto la barra. Il titolo grande nella lista resta del testo dell'app, intero.
 * Sotto quella misura (sempre, a `fontScale` 1) lo stile è quello di prima. Pura.
 */
internal fun fluidCompactTitleStyle(expanded: TextStyle, density: Density): TextStyle {
  val compact = expanded.copy(
    fontSize = expanded.fontSize.scaleBy(CompactTitleScale),
    lineHeight = expanded.lineHeight.scaleBy(CompactTitleScale),
    letterSpacing = expanded.letterSpacing.scaleBy(CompactTitleScale),
  )
  val lineDp = fluidStyleLineDp(compact, density)
  val scale = fluidDockedTitleScale(lineDp)
  if (scale >= 1f || !compact.fontSize.isSp) return compact
  return with(density) {
    compact.copy(
      fontSize = (compact.fontSize.toDp() * scale).toSp(),
      lineHeight = (lineDp * scale).dp.toSp(),
      letterSpacing = if (compact.letterSpacing.isSp) (compact.letterSpacing.toDp() * scale).toSp() else compact.letterSpacing,
    )
  }
}

/** L'aria fra la riga del titolo agganciato e i bordi della riga della barra (FT-02b). */
internal val FluidDockedTitleBreath: Dp = 4.dp

/** FT-02b · Quanto può essere alta la riga del titolo agganciato: la riga della barra meno l'aria sopra e sotto (38 dp). */
internal val FluidDockedTitleMaxLine: Dp = FluidScreenDefaults.ControlRowHeight - FluidDockedTitleBreath * 2

/**
 * FT-02b · Di quanto rimpicciolire il titolo agganciato perché la sua riga ([lineDp], in dp col testo dell'accessibilità)
 * stia in [maxLineDp]: 1 se ci sta già. Pura.
 */
internal fun fluidDockedTitleScale(lineDp: Float, maxLineDp: Float = FluidDockedTitleMaxLine.value): Float =
  if (lineDp <= maxLineDp || lineDp <= 0f) 1f else maxLineDp / lineDp

/**
 * L'altezza della riga di [style] in dp con [density] (che porta la scala del testo, anche non lineare): l'interlinea in sp,
 * o in em sulla taglia, o 1,2 volte la taglia. Pura.
 */
internal fun fluidStyleLineDp(style: TextStyle, density: Density): Float = with(density) {
  when {
    style.lineHeight.isSp -> style.lineHeight.toDp().value
    style.lineHeight.isEm && style.fontSize.isSp -> style.fontSize.toDp().value * style.lineHeight.value
    style.fontSize.isSp -> style.fontSize.toDp().value * 1.2f
    else -> 0f
  }
}

/**
 * MG-05 (MyCloud Gallery, R36) · Oltre questa scala del testo il sottotitolo non sta più sotto il titolo agganciato: nella
 * riga da 46 dp il sottotitolo toglieva 16 dp al titolo, che al 200% si tagliava in verticale.
 */
internal const val FluidDockedSubtitleMaxFontScale: Float = 1.25f

/**
 * MG-05 · Se il sottotitolo sta **sotto il titolo agganciato** nella riga della barra: con la scala del testo [fontScale]
 * fino a [FluidDockedSubtitleMaxFontScale] e se le due righe ([titleLineDp] e [subtitleLineDp], in dp) stanno nella riga
 * ([rowDp], 46 dp). Altrimenti la barra compatta mostra il solo titolo, centrato nella riga intera; il sottotitolo resta
 * sotto il titolo grande nella lista. A `fontScale` 1 (25,4 + 18 dp) c'è, come prima. Pura.
 */
internal fun fluidDockedSubtitleShown(
  fontScale: Float,
  titleLineDp: Float,
  subtitleLineDp: Float,
  rowDp: Float = FluidScreenDefaults.ControlRowHeight.value,
): Boolean = fontScale <= FluidDockedSubtitleMaxFontScale && titleLineDp + subtitleLineDp <= rowDp

/** MG-05 · [fluidDockedSubtitleShown] con le righe del titolo agganciato [compactStyle] e del sottotitolo della barra. */
@Composable
internal fun rememberFluidDockedSubtitleShown(compactStyle: TextStyle): Boolean {
  val density = LocalDensity.current
  val subtitleStyle = MaterialTheme.typography.bodySmall
  return remember(compactStyle, subtitleStyle, density) {
    fluidDockedSubtitleShown(density.fontScale, fluidStyleLineDp(compactStyle, density), fluidStyleLineDp(subtitleStyle, density))
  }
}

/**
 * Le righe del titolo grande ([FluidScreen] `largeTitleMaxLines`, R36): quelle chieste, almeno una. Di serie
 * [FluidScreenDefaults.LargeTitleMaxLines] (2). Pura.
 */
internal fun fluidLargeTitleMaxLines(requested: Int): Int =
  requested.coerceAtLeast(1)

/**
 * E-105 (Pampa Archive, R36) · Il titolo grande della lista **sta da solo** (`FluidLargeTitle.standsAlone`): la barra non ha
 * la copia agganciata del titolo, perché al centro c'è altro. Lo dice la barra dichiarata della pagina ([toolbar] con un
 * elemento `Principal`, F8.73) o la barra dell'host che la disegna ([pageBar]: la pillola di attività al posto del titolo
 * anche in una pagina senza `toolbar { }`, [FluidPageBarSlot.titleCeded]). Letta in disegno.
 */
internal fun fluidScreenTitleCeded(toolbar: FluidToolbarDeclaration?, pageBar: FluidPageBarSlot?): Boolean =
  toolbar?.hasPrincipal == true || pageBar?.host?.titleCeded == true

private fun TextUnit.scaleBy(factor: Float): TextUnit = if (isSpecified) this * factor else this

/**
 * An edge-to-edge screen in the shape Apple gives its own: content runs the full height of the
 * display, a large title sits at the top of the scroll as ordinary content, and a compact bar of
 * frosted glass materialises over it only once the title has scrolled underneath.
 *
 * Two things follow from the title being a list item rather than a collapsing app bar, and both are
 * the point of the design:
 *
 *  * There is no feedback loop between the bar's height and the list's content padding. A collapsing
 *    `LargeTopAppBar` changes the `Scaffold`'s reported padding as it collapses, so the content
 *    shifts on top of scrolling — the jitter that reads as "the animation is wrong".
 *  * Scrolling to the top always reaches the top. Nothing has to be dragged back open afterwards.
 *
 * Dalla 4.0, col materiale `Liquid`, la barra non ha più una fascia di vetro: il contenuto che passa sotto i tasti si
 * scioglie nel colore del fondo (il **bordo dello scorrimento**, [FluidScrollEdge], l'aspetto di iOS 26), e lo stesso
 * in fondo quando c'è una tab bar ([LocalFluidBottomInset]), dove il contenuto sfuma senza sfocarsi. Il bordo c'è solo
 * quando il contenuto passa davvero sotto un elemento fissato. Sotto Android 13 e con `FluidGlassModel.Classic` resta
 * la fascia di vetro di sempre, e in basso niente.
 */
@JvmName("FluidScreenAboveChrome")
@Composable
fun FluidScreen(
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  onBack: (() -> Unit)? = null,
  actions: @Composable RowScope.() -> Unit = {},
  /**
   * Short facts the bar cycles through once the title has docked — a month, a count, a state.
   * The page's name is always the first thing shown and always what it returns to, so the bar can
   * never be caught saying something that does not identify the screen you are on.
   */
  titleFacets: List<String> = emptyList(),
  listState: LazyListState = rememberLazyListState(),
  isRefreshing: Boolean = false,
  onRefresh: (() -> Unit)? = null,
  horizontalPadding: Dp = FluidScreenDefaults.HorizontalPadding,
  /**
   * La misura di lettura: oltre questa larghezza il contenuto resta centrato e il margine cresce.
   *
   * Vale per la lista, titolo grande compreso, perche' il titolo e' un item della lista e sta
   * allineato con quello che introduce. Vale anche per il campo in basso. La barra agganciata e l'[overlay]
   * appartengono allo schermo e non alla colonna. Vedi [fluidScreenPadding].
   */
  contentMaxWidth: Dp = FluidScreenDefaults.ContentMaxWidth,
  itemSpacing: Dp = FluidScreenDefaults.ItemSpacing,
  extraBottomPadding: Dp = 0.dp,
  /**
   * The page's own backdrop: a colour wash and a motif, painted under everything.
   *
   * Additive, and null is exactly the screen this has always drawn. When it is set, three things
   * change at once and they only make sense together:
   *
   *  * the canvas is painted and recorded *before* the body, into a second layer of its own;
   *  * the body stops painting an opaque background, so the canvas shows through it;
   *  * the chrome refracts the two stacked — canvas behind, body in front — which is still an opaque
   *    image, so nothing about route transitions or their tests changes.
   *
   * What it buys is [LocalFluidCanvasBackdrop] for the whole subtree, and with it the ability for a
   * card *inside* the list to be glass without sampling a recording that contains itself.
   */
  ambient: FluidAmbient? = null,
  /**
   * Chrome that must sample this screen without becoming part of its recorded body. Use this for
   * floating indexes, contextual controls and other true overlays; ordinary page content belongs
   * in [content] and must stay solid.
   */
  overlay: @Composable BoxScope.(GlassBackdropState) -> Unit = {},
  /**
   * Dove la schermata scrive quanto e' larga la sua colonna, per il [content] che vuole disporsi in
   * colonne ([fluidColumns]). Null — il default — e la schermata non scrive niente.
   */
  metrics: FluidScreenMetrics? = null,
  /**
   * La barra **dichiarata** (4.0, piano «iOS in Android» F4A.2): i tasti come modello e non come composable liberi
   * ([FluidToolbarScope]: icone, scritte, principale tinta, conferma, indietro e Chiudi, spaziatori, gruppi, priorità,
   * trabocco, titolo e sottotitolo). Ogni cambio di stato della pagina si trasforma da solo sul piano flottante. Se c'è,
   * **vince su [actions]**; null, la barra di sempre. Con [onBack] e senza un `back` o un `close` dichiarati, l'indietro
   * lo aggiunge la barra.
   */
  toolbar: (FluidToolbarScope.() -> Unit)? = null,
  /**
   * La ricerca segue la posizione richiesta e condivide il piano con i comandi della barra.
   * La dichiarazione di toolbar tramite `search(spec)` ha precedenza su questo parametro.
   */
  search: FluidSearchSpec? = null,
  /** Nelle pagine di lettura, libera spazio in risposta alla direzione dello scorrimento. */
  barMinimize: FluidBarMinimizeBehavior = FluidBarMinimizeBehavior.Automatic,
  /** Se false, la lista conserva il posto iniziale anche mentre la barra si ritira. */
  barMinimizeAdjustsInsets: Boolean = true,
  /**
   * R36 (Pampa Mail) · Quante righe tiene il titolo grande prima dei puntini. Una pagina di lettura (l'oggetto lungo di una
   * mail) ne chiede di più; di serie le due righe di sempre ([FluidScreenDefaults.LargeTitleMaxLines]). Con più di una
   * riga il titolo non si trasforma in quello agganciato: sfuma, come già con due.
   */
  largeTitleMaxLines: Int = FluidScreenDefaults.LargeTitleMaxLines,
  /**
   * R38 · P-77 (PampAI) · Il velo in alto della barra mentre la tastiera è aperta: di serie
   * ([FluidTopVeilWithIme.Unchanged]) quello di sempre; [FluidTopVeilWithIme.ControlRow] lo accorcia alla riga dei tasti,
   * [FluidTopVeilWithIme.controlRowWhenTight] solo quando sotto il velo non resta lo spazio chiesto. Vale anche nella
   * barra dell'host delle pagine, e [FluidScreenDefaults.topOverlayInset] lo segue.
   */
  topVeilWithIme: FluidTopVeilWithIme = FluidTopVeilWithIme.Unchanged,
  /**
   * R39 · P-77. Controlli sopra il velo, anche nell'host delle pagine. Il riquadro comincia subito sotto la
   * riga dei tasti ([FluidScreenDefaults.topBarHeight]) e arriva al fondo. Non aggiungere di nuovo il margine
   * in alto. Il disegno è ritagliato al riquadro. Null lascia solo [overlay], nella sua posizione di sempre.
   */
  overlayAboveChrome: (@Composable BoxScope.(GlassBackdropState) -> Unit)? = null,
  content: LazyListScope.() -> Unit,
) {
  // La barra si rilegge a ogni composizione, come il contenuto di un `if`: il modello che ne esce e' strutturale. In
  // selezione (F6B.1) l'indietro della schermata non si aggiunge: il back esce dalla selezione. F6B.10: con un'attività
  // in corso la pillola entra qui nella barra, al posto del titolo, già alla prima composizione.
  val declaration = fluidToolbarWithActivity(toolbar?.let { buildFluidScreenToolbar(onBack, it) })
  // La larghezza si legge qui, una volta, e diventa un margine: e' l'unica riga che distingue una
  // pagina da telefono allargata da una pagina da tablet. Tutto il resto della schermata non sa
  // di essere su un tablet, e non deve saperlo — salvo chi lo chiede con [metrics].
  BoxWithConstraints(modifier = modifier) {
    val padding = fluidScreenPadding(maxWidth, horizontalPadding, contentMaxWidth)
    if (metrics != null) {
      // Scritto in composizione e non in un effetto: la lista che lo legge si misura dopo, nello
      // stesso passaggio, e cosi' il primo fotogramma ha gia' le colonne giuste invece di
      // mostrarne una e poi saltare.
      val width = if (maxWidth.isFinite) maxWidth - padding * 2 else Dp.Unspecified
      if (metrics.contentWidth != width) metrics.contentWidth = width
      val fontScale = LocalDensity.current.fontScale
      if (metrics.fontScale != fontScale) metrics.fontScale = fontScale
    }
    val spec = rememberOwnedSearch(declaration?.search ?: search)
    // F8.107 (M-110): il campo della barra in alto lascia il posto al titolo agganciato intero.
    val dockedTitleWidth = if (spec == null) 0f else rememberFluidDockedTitleWidth(title, declaration)
    val floatingSearch = rememberToolbarSearch(spec, maxWidth, declaration != null, dockedTitleWidth)
    // R38 · P-77: sempre fornito, anche di serie, perché una schermata dentro un'altra non erediti il velo accorciato.
    val veilShortening = rememberFluidTopVeilShortening(topVeilWithIme, maxHeight)
    CompositionLocalProvider(
      LocalFluidTopVeilShortening provides veilShortening,
      LocalBottomSearchWidth provides contentMaxWidth,
    ) {
    FluidScreenLayout(
      floatingSearch = floatingSearch,
      title = title,
      subtitle = subtitle,
      onBack = onBack,
      actions = actions,
      titleFacets = titleFacets,
      listState = listState,
      isRefreshing = isRefreshing,
      onRefresh = onRefresh,
      horizontalPadding = padding,
      itemSpacing = itemSpacing,
      extraBottomPadding = extraBottomPadding,
      // Una pagina che si e' allargata oltre la misura di lettura ha il contenuto fino all'angolo
      // dove il fondale mette il suo motivo: li' c'e' gia' la fascia col proprio, e due figure
      // accostate sono un fondale doppio. La lavata resta, il motivo no. Vedi FluidAmbient.showMotif.
      ambient = ambient?.let {
        val wide = maxWidth.isFinite && maxWidth - padding * 2 > FluidScreenDefaults.ContentMaxWidth
        if (wide) it.copy(showMotif = false) else it
      },
      overlay = overlay,
      overlayAboveChrome = overlayAboveChrome,
      toolbar = declaration,
      search = spec,
      barMinimize = barMinimize,
      barMinimizeAdjustsInsets = barMinimizeAdjustsInsets,
      largeTitleMaxLines = largeTitleMaxLines,
      content = content,
    )
    }
  }
}

// Anche la chiamata R38 interamente per posizione, con il contenuto dentro le parentesi, resta valida.
// Solo qui il nuovo slot segue il corpo. Per la normale lambda in coda vale la firma documentata sopra.
@JvmName("FluidScreenAboveChrome")
@Composable
fun FluidScreen(
  title: String,
  modifier: Modifier,
  subtitle: String?,
  onBack: (() -> Unit)?,
  actions: @Composable RowScope.() -> Unit,
  titleFacets: List<String>,
  listState: LazyListState,
  isRefreshing: Boolean,
  onRefresh: (() -> Unit)?,
  horizontalPadding: Dp,
  contentMaxWidth: Dp,
  itemSpacing: Dp,
  extraBottomPadding: Dp,
  ambient: FluidAmbient?,
  overlay: @Composable BoxScope.(GlassBackdropState) -> Unit,
  metrics: FluidScreenMetrics?,
  toolbar: (FluidToolbarScope.() -> Unit)?,
  search: FluidSearchSpec?,
  barMinimize: FluidBarMinimizeBehavior,
  barMinimizeAdjustsInsets: Boolean,
  largeTitleMaxLines: Int,
  topVeilWithIme: FluidTopVeilWithIme,
  body: LazyListScope.() -> Unit,
  overlayAboveChrome: (@Composable BoxScope.(GlassBackdropState) -> Unit)? = null,
) = FluidScreen(
  title = title, modifier = modifier, subtitle = subtitle, onBack = onBack, actions = actions, titleFacets = titleFacets,
  listState = listState, isRefreshing = isRefreshing, onRefresh = onRefresh, horizontalPadding = horizontalPadding,
  contentMaxWidth = contentMaxWidth, itemSpacing = itemSpacing, extraBottomPadding = extraBottomPadding, ambient = ambient,
  overlay = overlay, metrics = metrics, toolbar = toolbar, search = search, barMinimize = barMinimize,
  barMinimizeAdjustsInsets = barMinimizeAdjustsInsets, largeTitleMaxLines = largeTitleMaxLines,
  topVeilWithIme = topVeilWithIme, overlayAboveChrome = overlayAboveChrome, content = body,
)

@Deprecated("Firma della R38.", level = DeprecationLevel.HIDDEN)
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
  horizontalPadding: Dp = FluidScreenDefaults.HorizontalPadding,
  contentMaxWidth: Dp = FluidScreenDefaults.ContentMaxWidth,
  itemSpacing: Dp = FluidScreenDefaults.ItemSpacing,
  extraBottomPadding: Dp = 0.dp,
  ambient: FluidAmbient? = null,
  overlay: @Composable BoxScope.(GlassBackdropState) -> Unit = {},
  metrics: FluidScreenMetrics? = null,
  toolbar: (FluidToolbarScope.() -> Unit)? = null,
  search: FluidSearchSpec? = null,
  barMinimize: FluidBarMinimizeBehavior = FluidBarMinimizeBehavior.Automatic,
  barMinimizeAdjustsInsets: Boolean = true,
  largeTitleMaxLines: Int = FluidScreenDefaults.LargeTitleMaxLines,
  topVeilWithIme: FluidTopVeilWithIme,
  content: LazyListScope.() -> Unit,
) = FluidScreen(
  title = title, modifier = modifier, subtitle = subtitle, onBack = onBack, actions = actions, titleFacets = titleFacets,
  listState = listState, isRefreshing = isRefreshing, onRefresh = onRefresh, horizontalPadding = horizontalPadding,
  contentMaxWidth = contentMaxWidth, itemSpacing = itemSpacing, extraBottomPadding = extraBottomPadding, ambient = ambient,
  overlay = overlay, metrics = metrics, toolbar = toolbar, search = search, barMinimize = barMinimize,
  barMinimizeAdjustsInsets = barMinimizeAdjustsInsets, largeTitleMaxLines = largeTitleMaxLines,
  topVeilWithIme = topVeilWithIme, overlayAboveChrome = null, content = content,
)

/**
 * [FluidScreen] con quante righe tiene il titolo grande (R36), col velo in alto di sempre anche a tastiera aperta: la firma
 * della R36, intera e visibile, per chi scrive `largeTitleMaxLines`. Per il velo accorciato con la tastiera, la firma con
 * `topVeilWithIme` ([FluidTopVeilWithIme], R38 · P-77).
 */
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
  horizontalPadding: Dp = FluidScreenDefaults.HorizontalPadding,
  contentMaxWidth: Dp = FluidScreenDefaults.ContentMaxWidth,
  itemSpacing: Dp = FluidScreenDefaults.ItemSpacing,
  extraBottomPadding: Dp = 0.dp,
  ambient: FluidAmbient? = null,
  overlay: @Composable BoxScope.(GlassBackdropState) -> Unit = {},
  metrics: FluidScreenMetrics? = null,
  toolbar: (FluidToolbarScope.() -> Unit)? = null,
  search: FluidSearchSpec? = null,
  barMinimize: FluidBarMinimizeBehavior = FluidBarMinimizeBehavior.Automatic,
  barMinimizeAdjustsInsets: Boolean = true,
  largeTitleMaxLines: Int,
  content: LazyListScope.() -> Unit,
) = FluidScreen(
  title = title, modifier = modifier, subtitle = subtitle, onBack = onBack, actions = actions, titleFacets = titleFacets,
  listState = listState, isRefreshing = isRefreshing, onRefresh = onRefresh, horizontalPadding = horizontalPadding,
  contentMaxWidth = contentMaxWidth, itemSpacing = itemSpacing, extraBottomPadding = extraBottomPadding, ambient = ambient,
  overlay = overlay, metrics = metrics, toolbar = toolbar, search = search, barMinimize = barMinimize,
  barMinimizeAdjustsInsets = barMinimizeAdjustsInsets, largeTitleMaxLines = largeTitleMaxLines,
  topVeilWithIme = FluidTopVeilWithIme.Unchanged, content = content,
)

/**
 * [FluidScreen] col titolo grande di sempre, su due righe al più ([FluidScreenDefaults.LargeTitleMaxLines]): la firma di
 * prima della R36, intera e visibile, per le chiamate per nome, per posizione (anche con `content` fra le parentesi) e con
 * la lambda in coda. Per più righe, l'altra firma con `largeTitleMaxLines`.
 */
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
  horizontalPadding: Dp = FluidScreenDefaults.HorizontalPadding,
  contentMaxWidth: Dp = FluidScreenDefaults.ContentMaxWidth,
  itemSpacing: Dp = FluidScreenDefaults.ItemSpacing,
  extraBottomPadding: Dp = 0.dp,
  ambient: FluidAmbient? = null,
  overlay: @Composable BoxScope.(GlassBackdropState) -> Unit = {},
  metrics: FluidScreenMetrics? = null,
  toolbar: (FluidToolbarScope.() -> Unit)? = null,
  search: FluidSearchSpec? = null,
  barMinimize: FluidBarMinimizeBehavior = FluidBarMinimizeBehavior.Automatic,
  barMinimizeAdjustsInsets: Boolean = true,
  content: LazyListScope.() -> Unit,
) = FluidScreen(
  title = title, modifier = modifier, subtitle = subtitle, onBack = onBack, actions = actions, titleFacets = titleFacets,
  listState = listState, isRefreshing = isRefreshing, onRefresh = onRefresh, horizontalPadding = horizontalPadding,
  contentMaxWidth = contentMaxWidth, itemSpacing = itemSpacing, extraBottomPadding = extraBottomPadding, ambient = ambient,
  overlay = overlay, metrics = metrics, toolbar = toolbar, search = search, barMinimize = barMinimize,
  barMinimizeAdjustsInsets = barMinimizeAdjustsInsets, largeTitleMaxLines = FluidScreenDefaults.LargeTitleMaxLines,
  topVeilWithIme = FluidTopVeilWithIme.Unchanged, content = content,
)

/**
 * F8.107 (M-110 di Pampa Mail) · Quanto è largo, intero e su una riga, il titolo agganciato della barra dichiarata
 * (lo stile di [rememberCompactTitleStyle], col testo grande dell'accessibilità; col selettore il nodo comprende il posto
 * del disco ai due lati, come in [FluidTopBarTitle]). 0 senza barra dichiarata o con una barra senza titolo, e con la
 * finestra stretta ([fluidDockedTitleHasPrecedence]): lì il campo non gli lascia posto, come prima.
 */
@Composable
private fun rememberFluidDockedTitleWidth(title: String, declaration: FluidToolbarDeclaration?): Float {
  if (declaration == null || declaration.titleMode == FluidToolbarTitleMode.None) return 0f
  if (!fluidDockedTitleHasPrecedence()) return 0f
  val style = rememberCompactTitleStyle(MaterialTheme.typography.displayLarge)
  val reserve = if (declaration.titleSelector != null) fluidTitleSelectorReserve(style) else 0.dp
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  return remember(title, style, reserve, density, measurer) {
    val text = measurer.measure(title, style, maxLines = 1, softWrap = false, density = density).size.width
    with(density) {
      val textDp = text.toDp()
      if (reserve > 0.dp) maxOf(FluidTargetMin, textDp + reserve * 2).value else textDp.value
    }
  }
}

@Composable
private fun FluidScreenLayout(
  title: String,
  subtitle: String?,
  onBack: (() -> Unit)?,
  actions: @Composable RowScope.() -> Unit,
  titleFacets: List<String>,
  listState: LazyListState,
  isRefreshing: Boolean,
  onRefresh: (() -> Unit)?,
  horizontalPadding: Dp,
  itemSpacing: Dp,
  extraBottomPadding: Dp,
  ambient: FluidAmbient?,
  overlay: @Composable BoxScope.(GlassBackdropState) -> Unit,
  overlayAboveChrome: (@Composable BoxScope.(GlassBackdropState) -> Unit)?,
  toolbar: FluidToolbarDeclaration?,
  search: FluidSearchSpec?,
  floatingSearch: ToolbarSearch?,
  barMinimize: FluidBarMinimizeBehavior,
  barMinimizeAdjustsInsets: Boolean,
  largeTitleMaxLines: Int,
  content: LazyListScope.() -> Unit,
) {
  // Il titolo grande c'e' di serie; la barra dichiarata puo' chiederlo solo agganciato, o nessuno (F4A.2).
  val titleMode = toolbar?.titleMode ?: FluidToolbarTitleMode.Large
  val largeTitle = titleMode == FluidToolbarTitleMode.Large
  // F8.107 (M-111 di Pampa Mail): col telefono in orizzontale il titolo grande parte già agganciato nella barra, come in
  // iOS con l'altezza compatta. L'elemento del titolo resta nella lista (vuoto): gli indici non cambiano, e ruotando a
  // metà scorrimento la lista resta dov'era. Vedi [fluidLargeTitleFolded].
  val largeTitleShown = largeTitle && !fluidLargeTitleFolded()
  // A render layer may have only one writer. Keeping this state local is what makes overlapping
  // NavHost destinations (including predictive back) safe: each screen records into its own layers.
  val bodyBackdrop = rememberGlassBackdrop()
  /**
   * Il fondale che qualcun altro sta gia' dipingendo, se c'e': [FluidAmbientSurface].
   *
   * Quando c'e', **vince sul proprio**, e non e' una preferenza: una finestra a piu' pannelli in cui
   * ogni pannello dipinge il suo fondale si legge come tre telefoni appoggiati uno accanto all'altro,
   * con due cuciture verticali nel mezzo. Una finestra, un fondale; i pannelli ci stanno sopra.
   */
  val inheritedCanvas = LocalFluidCanvasBackdrop.current
  val paintsOwnCanvas = ambient != null && inheritedCanvas == null
  // Only allocated when there is actually a canvas. Holding the layer unconditionally was simpler
  // and cost every screen in the family a spare `RenderNode` it would never draw into — which is
  // exactly the kind of "it is only one" that adds up to a tab switch you can see. The `key` is what
  // makes the conditional `remember` safe: turning a canvas on or off discards this slot rather than
  // shifting the composition's shape under it.
  val ownCanvas = key(paintsOwnCanvas) {
    if (paintsOwnCanvas) rememberGlassBackdrop() else null
  }
  val canvasBackdrop = ownCanvas ?: inheritedCanvas
  // Lo sfondo vivo sotto il corpo (F8.28): quello del canvas proprio, o quello che dice chi dipinge il canvas ereditato
  // (FluidAmbientSurface). Senza canvas la pagina e' opaca, e un segnale venuto da fuori non vale.
  val vividCanvas = if (ownCanvas != null) ambient?.live != null else inheritedCanvas != null && LocalFluidVividCanvas.current
  // What the *chrome* refracts. With a canvas that has to be both layers, because the body alone is
  // now transparent everywhere the content is not — and a bar blurring transparency produces a smear
  // the sharp original still shows through, which is the artefact the recording exists to avoid.
  val backdrop = key(canvasBackdrop != null) {
    if (canvasBackdrop == null) {
      bodyBackdrop
    } else {
      rememberCombinedGlassBackdrop(canvasBackdrop, bodyBackdrop)
    }
  }
  val pageChrome = if (LocalFluidPagePreparing.current) null else LocalFluidChromeController.current
  // Dentro un'altra schermata della stessa chrome non si e' la pagina: niente fondale, davanti o aggiornamento (S4b).
  val enclosingChrome = LocalFluidScreenChrome.current
  val chromeController = pageChrome.takeIf { fluidScreenServesChrome(it, enclosingChrome) }
  val chromeRegistration = remember { Any() }
  val density = LocalDensity.current
  val scope = rememberCoroutineScope()
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val expandedTitleStyle = MaterialTheme.typography.displayLarge
  val compactTitleStyle = rememberCompactTitleStyle(expandedTitleStyle)
  // F6B.11: il titolo che diventa selettore, uno per schermata (il titolo grande nella lista e quello agganciato).
  val titleSelector = rememberFluidTitleSelector(toolbar?.titleSelector, title, compactTitleStyle)

  // La selezione dichiarata (F6B.1): il back che ne esce, il conteggio annunciato, la barra in basso pubblicata alla shell.
  val selection = toolbar?.selection
  // F8.73 (M-87): il centro della barra occupato (il conteggio della selezione) prende il posto del titolo agganciato, e
  // il titolo grande resta, disegnato dalla sua copia nella lista. Letto in disegno, dalla dichiarazione di adesso.
  val currentToolbar = rememberUpdatedState(toolbar)
  // E-105 (R36): anche quando lo dice la barra dell'host, che in una pagina senza `toolbar { }` mette la pillola di attività
  // al posto del titolo agganciato (vedi [fluidScreenTitleCeded]).
  val pageBarSlot = LocalFluidPageBar.current
  val titleCeded = remember(pageBarSlot) { { fluidScreenTitleCeded(currentToolbar.value, pageBarSlot) } }
  // MG-05 (R36): col testo grande il sottotitolo non sta sotto il titolo agganciato; allora resta solo nella lista.
  val dockedSubtitleShown = rememberFluidDockedSubtitleShown(compactTitleStyle)
  val bottomReplacement = remember { FluidBottomReplacement() }
  bottomReplacement.declaration = toolbar
  bottomReplacement.replacesTabBar = toolbar?.bottomReplacesTabBar == true
  bottomReplacement.context = currentCompositionLocalContext
  // Le azioni che la tab bar ha preso (F6B.2) stanno dove sta lei, e la lista le ha già lasciato il posto; una capsula
  // che galleggia (`Floating`) non ne chiede.
  val shellDrawsBottom = toolbar?.bottomReplacesTabBar == true && chromeController?.bottomReplacementClaimed == true
  val reservesBottom = toolbar?.bottomReservesSpace == true && !shellDrawsBottom

  val topBarHeight = FluidScreenDefaults.topBarHeight()
  // F8.110 (M-119): con le scritte sotto le icone la barra in basso è alta quanto la capsula (62 dp), non 48.
  val bottomBarHeight = if (reservesBottom) toolbar?.bottomBarHeight ?: FluidFloatingCapsuleDefaults.ActionSize
  else FluidFloatingCapsuleDefaults.ActionSize
  val bottomExtra = if (reservesBottom || floatingSearch?.atBottom == true) {
    // F6B.15: la barra in basso sta a `FluidBottomBarPlacement.ScreenEdgeDistance` dal bordo; la lista le resta sopra.
    fluidBottomBarExtraInset(
      LocalFluidBottomInset.current,
      WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
      bottomBarHeight,
    )
  } else 0.dp
  val bottomPadding = FluidScreenDefaults.bottomContentPadding(extraBottomPadding) + bottomExtra
  val titleLeftPx = with(density) { horizontalPadding.toPx() }
  val titleTopPx = with(density) { (topBarHeight + FluidScreenDefaults.TitleTopSpacing).toPx() }
  val titleMorphState = remember(title, density.fontScale) {
    FluidTitleMorphState(expandedLeftInScreen = titleLeftPx, expandedTopInScreen = titleTopPx)
  }
  // F8.93: il margine segue la larghezza (la misura di lettura) senza rifare lo stato, e le ancore misurate restano. Scritto
  // in composizione: i layer del titolo lo rileggono quando la composizione si applica, prima del disegno dello stesso
  // fotogramma. R39 · E-155: lo stesso per la cima, che segue la fascia sopra la pagina (il campo della forma in alto del
  // tablet che sale o scende mentre si apre la barra laterale).
  titleMorphState.expandedLeftInScreen = titleLeftPx
  titleMorphState.expandedTopInScreen = titleTopPx

  titleMorphState.FollowPageHost()

  // Il bordo dello scorrimento in basso (F2.5): solo col materiale nuovo, e solo se in fondo c'è qualcosa (la tab bar,
  // o un controllo che si è registrato). Altrove niente, come oggi: in basso la fascia non c'è mai stata.
  val scrollEdge = fluidChromeScrollEdge()
  val bottomEdges = if (scrollEdge) remember { FluidScreenBottomEdges() } else null
  // Dal seguito di F2.5: la striscia in basso pubblica il contenuto già sfumato ([bottomGlass]), e la chrome (la tab
  // bar), la barra in alto (e quindi la barra ancorata fra due pagine) e l'`overlay` (capsule, barre in basso) rifrangono
  // la pagina con sopra quello ([chromeBackdrop]), come i tasti in alto rifrangono la striscia in alto. La striscia in
  // basso cattura la pagina e basta: niente giri. A pagina ferma l'export non si registra di nuovo e avvisa solo quando
  // lo fa (F2.3), quindi non costa niente.
  val bottomGlass = key(bottomEdges != null) { if (bottomEdges != null) rememberGlassBackdrop() else null }
  // Il bordo può restare smontato (nessun controllo in basso). Una pila con un export
  // senza produttore risulterebbe sempre impreparata anche con la pagina già posizionata.
  val visibleBottom = bottomGlass?.takeIf { it.layerBackdrop?.ownerNode != null }
  val chromeBackdrop = if (visibleBottom == null) backdrop else rememberCombinedGlassBackdrop(backdrop, visibleBottom)

  // Dal seguito di F2.5: la lista che scorre non rifà la registrazione della pagina (si sposta il layer del contenuto,
  // sotto `glassBackdropSource`, e il nodo che registra non ridisegna), quindi la pagina non avvisa e le sonde dei vetri
  // che la leggono (la barra, la tab bar, i tasti) non rileggono finché qualcosa non la ridisegna: sopra un riquadro
  // scuro arrivato scorrendo la barra restava sul lato chiaro. Lo scorrimento è un cambio dello sfondo, e lo si dice
  // qui. Lo schedulatore della sonda raccoglie gli avvisi (al più una lettura ogni 120 ms) e tace nei movimenti veloci;
  // a pagina ferma non ne parte nessuno.
  // Dalla 4.0 (F2.3b) lo scorrimento col dito lo dice già la sorgente (`GlassScrollAnnouncer`, nel modificatore di
  // `glassBackdropSource`), per ogni lista di ogni app. Questo resta per lo scorrimento fatto dal codice (la scheda
  // toccata di nuovo che torna in cima, `scrollToItem`), che non passa dallo scorrimento annidato. Col dito i due avvisi
  // cadono nello stesso fotogramma e la sonda ne fa un segnale solo: non costa una lettura in più.
  LaunchedEffect(listState, bodyBackdrop) {
    val layer = bodyBackdrop.layerBackdrop ?: return@LaunchedEffect
    var lastIndex = listState.firstVisibleItemIndex
    var lastOffset = listState.firstVisibleItemScrollOffset
    snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
      .drop(1)
      .collect { (index, offset) ->
        // G1: quanto si è spostato il contenuto, per le varianti di debug `flipscroll` (di serie nessuno lo legge). Dentro
        // lo stesso elemento è esatto; al cambio d'elemento si salta un passo.
        if (index == lastIndex) {
          layer.scrollMotion.notePosition(android.os.SystemClock.uptimeMillis(), (lastOffset - offset).toFloat())
        }
        lastIndex = index
        lastOffset = offset
        layer.bumpRevision()
      }
  }

  // La registrazione vive con la schermata; il fondale si aggiorna al suo posto (S4c): registrarla di nuovo a ogni cambio
  // del fondale le faceva perdere il davanti, e l'elezione passava a un'altra pagina.
  DisposableEffect(chromeController, chromeRegistration) {
    chromeController?.registerBackdrop(chromeRegistration, chromeBackdrop)
    // La barra in basso con la registrazione, e con lei se ne va (F6B.1).
    chromeController?.setBottomReplacement(chromeRegistration, bottomReplacement)
    onDispose { chromeController?.unregisterBackdrop(chromeRegistration) }
  }
  SideEffect { chromeController?.updateBackdrop(chromeRegistration, chromeBackdrop) }

  // Il back della selezione (F6B.1): composto quando la selezione si apre, così entra nella pila dei gestori sopra la
  // pagina e l'host, e sotto i menu che si apriranno dopo. Una pagina solo preparata non ne ha.
  val routeFront = LocalFluidRouteFront.current
  val isRouteFront by routeFront
  // E-106 (Pampa Archive, R36): il back della selezione e' della schermata davanti. Una schermata coperta in
  // `FluidNavHost`, o su una scheda non attiva di `FluidTabPages`, resta composta con la sua selezione e non deve rubare
  // il back a quella davanti.
  if (selection != null && !LocalFluidPagePreparing.current) {
    FluidSelectionBackEffect(enabled = isRouteFront, onExit = selection.exit)
  }

  // Chi e' davanti lo decide la transizione di rotta, non l'ordine di composizione: durante un back
  // predittivo questa schermata resta la sorgente del vetro finche' il gesto non e' confermato.
  val keyboard = toolbar?.keyboard?.takeIf { it.bar.buttons.isNotEmpty() }
  var keyboardOwnerFocused by remember { mutableStateOf(false) }
  val keyboardDock = if (keyboard != null && isRouteFront && !LocalFluidPagePreparing.current) {
    rememberFluidKeyboardDock(keyboard, ownerFocused = keyboardOwnerFocused || search?.active == true)
  } else {
    null
  }
  val keyboardRoom = if (keyboardDock?.visible == true) FluidKeyboardBarHeight else 0.dp
  // F6B.13: la lista sotto il campo che occupa il fondo. Il campo cresce di riga in riga (F6B.7) e sale con la tastiera
  // (F6B.9): a fine scorrimento l'ultima riga si legge sopra il suo vetro, con e senza tastiera. Lo spazio si legge
  // mentre la lista si misura, quindi la crescita e la tastiera non ricompongono la pagina.
  val searchRoom = floatingSearch?.takeIf { it.occupiesBottom }?.let { rememberToolbarSearchListRoom(it, keyboardDock) }
  // Lo spazio che la lista lascia già alla riga del campo, sopra la barra di sistema: la riga a riposo (bottomExtra),
  // la tab bar dell'app e la barra sopra la tastiera.
  val searchAssumed = LocalFluidBottomInset.current + bottomExtra + keyboardRoom
  val minimizeDirection = fluidBarMinimizeDirection(barMinimize, search?.placement)
  val minimize = remember(minimizeDirection, reducedMotion, listState) {
    minimizeDirection.takeIf { it != 0f }?.let { FluidToolbarMinimizeState(it, reducedMotion) }
  }
  val pinnedSearch = search?.takeIf { minimize != null && it.placement == FluidSearchPlacement.Principal }
  val topBarScroll = rememberTopBarScrollConnection(minimize, barMinimizeAdjustsInsets, listState, routeFront)
  val controlRowPx = with(density) { FluidScreenDefaults.ControlRowHeight.roundToPx() }
  val headerGapPx = with(density) { itemSpacing.roundToPx() }
  var headingHeightPx by remember(minimize, largeTitleShown) { mutableIntStateOf(0) }
  var searchHeightPx by remember(pinnedSearch != null, density) { mutableIntStateOf(0) }
  val titleGapPx = if (largeTitleShown) headerGapPx else 0
  val travelPx = controlRowPx + headingHeightPx + titleGapPx
  SideEffect { minimize?.measure(travelPx.toFloat()) }
  val expandedProgress = remember { mutableFloatStateOf(0f) }
  // F6B.15: la fila delle pillole sotto il campo aperto in alto (il tablet): la lista le lascia il posto, letto in misura.
  val topPills = floatingSearch?.takeIf { !it.occupiesBottom && it.spec.filters != null }?.growth
  val listPadding = remember(
    minimize, density, horizontalPadding, topBarHeight, bottomPadding, bottomExtra, barMinimizeAdjustsInsets, titleGapPx,
    headerGapPx, largeTitleShown, pinnedSearch != null, keyboardRoom, searchRoom, searchAssumed, topPills,
  ) {
    val rest = PaddingValues(start = horizontalPadding, end = horizontalPadding, top = topBarHeight, bottom = bottomPadding + keyboardRoom)
    val pillsTop: () -> Dp = { if (topPills == null) 0.dp else with(density) { topPills.pillsPx.toDp() } }
    if (minimize == null && searchRoom == null && topPills == null) rest else object : PaddingValues by rest {
      override fun calculateBottomPadding(): Dp {
        val base = if (minimize != null && barMinimizeAdjustsInsets && bottomExtra > 0.dp)
          bottomPadding + keyboardRoom - bottomExtra * minimize.progress else bottomPadding + keyboardRoom
        if (searchRoom == null) return base
        // Il campo a riposo si ritira con la barra, e il suo spazio con lui; aperto resta.
        val hidden = if (minimize != null && barMinimizeAdjustsInsets && !searchRoom.active) minimize.progress else 0f
        return base + with(density) { searchRoom.extraPx(this, searchAssumed.toPx(), hidden).toDp() }
      }

      override fun calculateTopPadding(): Dp = pillsTop() + if (minimize == null) topBarHeight else with(density) {
        val extra = headingHeightPx + titleGapPx + searchHeightPx + if (pinnedSearch != null) headerGapPx else 0
        val reduction = if (barMinimizeAdjustsInsets) minimize.offsetPx else 0f
        topBarHeight + (extra - reduction).toDp()
      }
    }
  }
  LaunchedEffect(chromeController, chromeRegistration, isRouteFront) {
    chromeController?.setBackdropFront(chromeRegistration, isRouteFront)
  }

  LaunchedEffect(chromeController, listState) {
    if (chromeController == null) return@LaunchedEffect
    // Whether the gesture is still running is part of the signal, not noise. The bar settles to
    // hidden or shown from inside the fling, so a scroll that *ends* at the top — which is what the
    // title's snap-back produces — needs a second look once the gesture is over. Watching only the
    // position left the bar parked off-screen while the list was demonstrably at its start.
    snapshotFlow {
      val isAtTop = listState.firstVisibleItemIndex == 0 &&
        listState.firstVisibleItemScrollOffset == 0
      isAtTop to listState.isScrollInProgress
    }
      .distinctUntilChanged()
      .collect { (isAtTop, _) ->
        // Solo davanti (3.0): dentro un host di pagine quella coperta resta composta, e una lista
        // coperta che arriva in cima non deve far ricomparire la barra delle schede di un'altra.
        if (isAtTop && routeFront.value) chromeController.revealBottomBar()
      }
  }

  LocalFluidScrollToTop.current?.let { bus ->
    LaunchedEffect(bus, listState) {
      snapshotFlow { bus.signal.intValue }
        .drop(1)
        // Solo la pagina davanti: riselezionare la scheda non scorre quella coperta, che resta
        // composta sotto (3.0) e non si vede.
        .collect { if (routeFront.value) listState.animateScrollToItem(0) }
    }
  }

  val scrollProgress = rememberCollapseProgress(
    listState = listState,
    titleMorphState = titleMorphState,
  )
  // Senza il titolo grande quello della barra e' sempre agganciato (F4A.2).
  val docked = remember { mutableFloatStateOf(1f) }

  // The morph is welded to the scroll, and that is the whole of its correctness.
  //
  // It used to be filtered through a spring so that a fling could not cross the handoff in two
  // frames. What that actually bought was a title moving *more slowly than the page it is part of*:
  // the heading is the first item of the list, so anything below it — the subtitle, the first card —
  // kept its own speed, caught up, and passed straight through it. Given a choice between a title
  // that always takes a readable time to travel and a title that is never in the wrong place, only
  // one of them is a title. The minimum time now comes from where it belongs: the fling snaps the
  // scroll itself to one end of the handoff or the other, so the movement is always completed, is
  // always animated when a gesture leaves it partway, and never rests in between.
  val collapseProgress: State<Float> = when {
    !largeTitleShown -> docked
    minimize != null -> expandedProgress
    else -> scrollProgress
  }
  val activeFacet = rememberTitleFacet(titleFacets, collapseProgress)
  // R38 · CV-04: il titolo agganciato è nella barra quando il titolo grande ci è passato (la stessa soglia che accende il
  // selettore del titolo): il campo di ricerca a riposo, in un pannello stretto, gli lascia il posto solo da allora.
  // Con isteresi ([fluidSearchTitleDocked]): col dito fermo a metà non va avanti e indietro.
  val titleDockedHold = remember { BooleanArray(1) }
  val titleDocked = remember(collapseProgress) {
    derivedStateOf { fluidSearchTitleDocked(collapseProgress.value, titleDockedHold[0]).also { titleDockedHold[0] = it } }
  }
  val dockingSearch = remember(floatingSearch, titleDocked) { floatingSearch?.copy(titleDocked = titleDocked) }

  // The title has two homes and no address in between. Letting a gesture stop halfway leaves the
  // type frozen at an arbitrary size over the bar, which is the most obviously unfinished state the
  // screen can be left in, so every fling ends by settling the scroll onto one of the two.
  val platformFling = ScrollableDefaults.flingBehavior()
  val flingBehavior = remember(platformFling, listState, titleMorphState, reducedMotion) {
    FluidTitleSnapFlingBehavior(
      delegate = platformFling,
      animated = !reducedMotion,
      snapDeltaPx = { titleSnapDeltaPx(listState, titleMorphState) },
    )
  }

  // The material appears as soon as anything passes under the status bar, not when the title has
  // finished leaving. Waiting for the title means a stretch of scrolling where text slides under the
  // clock with nothing behind it — the moment that makes an edge-to-edge layout look unfinished
  // rather than deliberate.
  //
  // Dalla 4.0 sotto `Liquid` il «materiale» è il bordo dello scorrimento (F2.5), e questa intensità decide quando c'è:
  // solo quando il contenuto che scorre passa sotto la barra (R1 E1).
  val shieldDeadZonePx = with(density) { FluidScreenDefaults.ScrollEdgeDeadZone.toPx() }
  val shieldRampDistancePx = with(density) { FluidScreenDefaults.ScrollEdgeRampDistance.toPx() }
  val glassIntensity = remember(
    listState,
    collapseProgress,
    minimize,
    shieldDeadZonePx,
    shieldRampDistancePx,
  ) {
    derivedStateOf {
      maxOf(minimize?.progress ?: 0f, calculateGlassIntensity(
        firstVisibleItemIndex = listState.firstVisibleItemIndex,
        firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
        // Senza titolo grande il bordo dello scorrimento segue solo lo scorrimento: il titolo agganciato non e' un moto.
        collapseProgress = if (largeTitleShown) collapseProgress.value else 0f,
        deadZonePx = shieldDeadZonePx,
        rampDistancePx = shieldRampDistancePx,
      ))
    }
  }

  // MG-02 (R36): il dito giu' sul contenitore della lista, anche fermo e anche sopra una WebView.
  val pointerGuard = remember { FluidScreenPointerGuard() }
  val refreshTriggerPx = with(density) { FluidScreenDefaults.RefreshTrigger.toPx() }
  val refreshHoldPx = with(density) { FluidScreenDefaults.RefreshHold.toPx() }
  val overscroll = remember(reducedMotion, listState) {
    FluidEdgeOverscrollState(
      reducedMotion = reducedMotion,
      canScroll = { listState.canScrollForward || listState.canScrollBackward },
    ).also {
      // Il rientro orfano aspetta la fine vera del gesto invece dei ritardi fissi: un pull-to-refresh tenuto col dito
      // fermo oltre 1,2 s restava armato solo finche' arrivavano eventi di scorrimento.
      it.isScrollInProgress = pointerGuard.scrollInProgress { listState.isScrollInProgress }
      // R40-B1: inizializza subito le soglie prima della prima composizione dell'indicatore (evita corto-circuito).
      it.refreshTriggerPx = if (onRefresh != null) refreshTriggerPx else 0f
      it.refreshHoldPx = refreshHoldPx
      it.onRefresh = onRefresh
    }
  }
  // The gesture and the work it starts are separate facts: the edge only knows how far to open and
  // what to call, and closes again when the caller says the work is done.
  SideEffect {
    overscroll.refreshTriggerPx = if (onRefresh != null) refreshTriggerPx else 0f
    overscroll.refreshHoldPx = refreshHoldPx
    overscroll.onRefresh = onRefresh
  }
  LaunchedEffect(overscroll, isRefreshing) {
    if (!isRefreshing) overscroll.endRefresh()
  }
  // Lo stesso aggiornamento, raggiungibile anche senza il dito: vedi [FluidChromeController.refreshFront].
  SideEffect { chromeController?.setRefresh(chromeRegistration, onRefresh.takeUnless { isRefreshing }) }

  // Chi dipinge il fondo dichiara anche il colore di quello che ci va sopra, **barra compresa**.
  //
  // Senza, il testo eredita LocalContentColor, che fuori da un Surface vale nero: un'app che non
  // avvolge tutto l'albero in un Surface si ritrova il titolo grande nero su fondo nero. Il primo
  // tentativo aveva avvolto solo la lista, e il titolo restava nero lo stesso: quello che si vede
  // durante il morph e' la copia della **barra**, trasformata sull'ancora del titolo grande.
  // Il vetro si assottiglia mentre la pagina corre e torna intero quando si ferma: vedi
  // [FluidGlassQuality]. Sta qui e non nelle singole superfici perché la velocità e' un fatto
  // della *pagina*, e perché cosi' ogni schermata dell'app lo eredita senza aggiungere una riga.
  // Il tetto viene dal movimento fra pagine: durante una transizione esistono due schermate intere
  // e il conto del vetro raddoppia nel fotogramma che ne ha meno.
  val routeSignals = LocalRouteMotionSignals.current
  ObserveGlassScroll(listState)
  val glassQuality = rememberFluidGlassQuality { routeSignals.glassQuality }
  // R6-C3: i timbri del movimento, perché a movimento finito il vetro risalga con la rampa (`FluidGlassQuality.routeStamps`).
  glassQuality.routeStamps = remember(routeSignals) { { routeSignals.stamps } }
  val qualityConnection = remember(glassQuality) {
    fluidGlassQualityScrollConnection(glassQuality)
  }

  // Una barra che si ritira ha già il velo nella pagina. Solo l'host col velo sopra la pagina deve
  // riportare la parte coperta dei controlli sopra la sua striscia.
  val veil = LocalFluidTopVeilShortening.current
  val hosted = if (overlayAboveChrome != null && pageBarSlot != null && minimize == null) {
    val layer = rememberGraphicsLayer()
    remember(veil, layer) { HostedScreenVeil(veil, layer) }
  } else null
  CompositionLocalProvider(
    LocalFluidTopVeilShortening provides (hosted ?: veil),
    LocalContentColor provides MaterialTheme.colorScheme.onBackground,
    LocalFluidCanvasBackdrop provides canvasBackdrop,
    LocalFluidGlassQuality provides glassQuality,
    LocalFluidScreenBottomEdges provides bottomEdges,
    // M5b: la chrome della finestra anche mentre la schermata è solo preparata (una scheda nascosta di `FluidTabPages`, la
    // pagina sotto in `FluidPageHost`): il locale è statico, e cambiarlo a ogni cambio di scheda ricomponeva da capo tutta
    // la schermata. Le schermate annidate non la servono comunque: preparate anche loro, non registrano niente.
    LocalFluidScreenChrome provides (LocalFluidChromeController.current ?: enclosingChrome),
    LocalFluidKeyboardDock provides keyboardDock,
  ) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      // R40-B1 · M-193: isola l'ordine di attraversamento della schermata autonoma (barra in alto -1 -> contenuto 0 ->
      // barra in basso/overlay 1) rispetto a eventuali pannelli fratelli. Dentro un host di pagine la barra sta nell'host
      // (A11-E7): non si chiude un gruppo qui così lista e barra dell'host restano nello stesso gruppo.
      .then(if (pageBarSlot == null) Modifier.semantics { isTraversalGroup = true } else Modifier)
      .then(if (keyboard == null) Modifier else Modifier.onFocusChanged { keyboardOwnerFocused = it.hasFocus }.focusGroup())
      // F6B.13: la tastiera che un genitore ha già tolto (imePadding) non si conta due volte nel margine della lista.
      .then(if (searchRoom == null) Modifier else Modifier.fluidConsumedInsets { searchRoom.consumed = it })
      // Opaca solo quando il fondale e' suo: dentro un pannello lo dipinge la finestra, e coprirlo
      // qui rimetterebbe la cucitura che la superficie condivisa esiste per togliere.
      .then(if (inheritedCanvas == null) Modifier.background(MaterialTheme.colorScheme.background) else Modifier)
      // The origin of the title morph's coordinate space. See [FluidTitleMorphState]: anchors are
      // screen-local, so the compact slot's measurement is converted against these coordinates.
      .onGloballyPositioned(titleMorphState::onScreenPositioned),
  ) {
    val contentTranslation: () -> Float = { overscroll.offsetPx }

    // The canvas, and its recording, come first — which is the whole of why a card in the list can
    // be glass. This layer is closed before a single item of the body is composed, so it is
    // structurally incapable of containing one.
    if (ambient != null && ownCanvas != null) {
      // F7.38: con uno sfondo vivo il vetro lo vede un passo su tre, e mentre la lista scorre non lo rilegge.
      val scrolling = remember(listState) { { listState.isScrollInProgress } }
      FluidAmbientSource(ambient, ownCanvas, held = scrolling)
    }

    val body: @Composable () -> Unit = {
      CompositionLocalProvider(
        LocalFluidItemSpacing provides itemSpacing,
        LocalFluidVividCanvas provides vividCanvas,
        // M-34 (R36): la pagina web nel corpo rivendica il resto in avanti contro questo bordo elastico.
        LocalFluidScreenOverscroll provides overscroll,
        // ENG-NEW-05 (R36): il contentPadding in basso comprende gia' la barra di navigazione.
        LocalFluidBottomSafeAreaCovered provides true,
      ) {
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .semantics {
            isTraversalGroup = true
            traversalIndex = 0f
          }
          // MG-02 (R36): solo osserva, nel passo Initial, prima della lista e dei suoi figli (AndroidView comprese).
          .fluidScreenPointerGuard(pointerGuard)
          .nestedScroll(overscroll)
          .nestedScroll(qualityConnection)
          .then(if (topBarScroll != null) Modifier.nestedScroll(topBarScroll) else Modifier)
          .onSizeChanged { overscroll.updateViewport(it.height.toFloat()) }
          // The background is painted *inside* the recorded region, not behind it. A snapshot of
          // text on transparency blurs into a faint smear that the sharp original still shows
          // through; the glass has to sample an opaque image to actually hide what is under it.
          .glassBackdropSource(bodyBackdrop)
          // Opaque ground first, elastic content second. Painting the background *outside* the
          // bouncing layer is what stops a bounce from dragging a transparent band under the bar,
          // and keeps the recorded snapshot showing exactly what the glass is meant to be hiding.
          //
          // With a canvas the opacity moves down a layer instead of disappearing: the canvas is
          // itself opaque and is recorded behind this one, so the pair is still a solid image and
          // the body is free to let it through.
          .then(
            if (canvasBackdrop != null) {
              Modifier
            } else {
              Modifier.background(MaterialTheme.colorScheme.background)
            },
          )
          .then(if (minimize == null) Modifier else Modifier.drawWithContent {
            // Il padding della LazyColumn scorre via con la prima riga. Quando la barra torna in mezzo
            // alla lista, riserva anche nel disegno la zona realmente occupata dall'intestazione.
            val statusPx = topBarHeight.toPx() - controlRowPx
            val visible = fluidMinimizeListClip(statusPx, travelPx.toFloat(), searchHeightPx, minimize.progress)
            clipRect(top = visible.coerceAtMost(size.height)) { this@drawWithContent.drawContent() }
          })
          .graphicsLayer { translationY = contentTranslation() },
        state = listState,
        flingBehavior = if (minimize == null && largeTitleShown) flingBehavior else platformFling,
        contentPadding = listPadding,
        verticalArrangement = Arrangement.spacedBy(itemSpacing),
        overscrollEffect = null,
      ) {
        if (largeTitle && minimize == null) {
          item(key = TitleItemKey, contentType = TitleItemKey) {
            if (largeTitleShown) {
              FluidLargeTitle(
                title = title,
                subtitle = toolbar?.subtitle ?: subtitle,
                style = expandedTitleStyle,
                collapseProgress = collapseProgress,
                morphState = titleMorphState,
                fontScale = density.fontScale,
                reducedMotion = reducedMotion,
                selector = titleSelector,
                // R5 (w4 opus 2): lo stesso segnale del corpo, anche sul fondale vivo di FluidAmbientSurface.
                vivid = vividCanvas,
                standsAlone = titleCeded,
                maxLines = largeTitleMaxLines,
              )
            } else {
              // F8.107 (M-111): il titolo sta nella barra; qui resta il sottotitolo di una barra non dichiarata (quella
              // dichiarata lo mostra sotto il titolo agganciato), o niente. L'elemento c'è sempre: vedi [largeTitleShown].
              // MG-05 (R36): anche quello della barra dichiarata, quando col testo grande sotto il titolo agganciato non sta.
              FluidFoldedTitleItem(
                if (toolbar == null) subtitle else (toolbar.subtitle ?: subtitle).takeUnless { dockedSubtitleShown },
                vividCanvas,
              )
            }
          }
        }
        // La ricerca della pagina, se c'e': dove la posa il suo punto unico (F4A.2: sotto il titolo).
        if (pinnedSearch == null) fluidToolbarSearchItem(search)
        content()
      }
      }
    }

    // La barra della pagina e' di questa schermata, non del suo contenuto: una FluidScreen dentro
    // (un pannello, un foglio) disegna la sua come sempre.
    CompositionLocalProvider(LocalFluidPageBar provides null) { body() }

    if (onRefresh != null) {
      FluidScreenRefreshIndicator(
        isRefreshing = isRefreshing,
        overscroll = overscroll,
        pointerGuard = pointerGuard,
        topBarHeight = topBarHeight,
        reducedMotion = reducedMotion,
      )
    }

    // Sopra la lista e sotto la barra, l'overlay e la tab bar (che sta fuori, sopra la schermata).
    if (bottomEdges != null) {
      FluidScreenBottomScrollEdge(backdrop = backdrop, edges = bottomEdges, listState = listState, exports = bottomGlass)
    }

    if (bottomExtra > 0.dp) RegisterFluidScreenBottomEdge(
      if (minimize?.hidden == true) null else FluidScreenBottomEdge(LocalFluidBottomInset.current + bottomExtra, bottomBarHeight),
    )
    if (LocalFluidPageBar.current == null && dockingSearch?.occupiesBottom != true) {
      FluidBottomBar(
        toolbar,
        chromeBackdrop,
        minimize,
        Modifier
          .align(Alignment.BottomCenter)
          .semantics {
            isTraversalGroup = true
            traversalIndex = 1f
          },
      )
    }
    val topBar: @Composable () -> Unit = {
      FluidTopBar(
        standaloneBar = FluidToolbarBar.Top,
        title = title,
        backdrop = chromeBackdrop,
        barTint = null,
        collapseProgress = collapseProgress,
        activeFacet = activeFacet,
        morphState = titleMorphState.takeIf { minimize == null && largeTitleShown },
        compactStyle = compactTitleStyle,
        contentTranslation = contentTranslation,
        fontScale = density.fontScale,
        reducedMotion = reducedMotion,
        onBack = onBack.takeUnless { toolbar == null && dockingSearch?.takesTop == true },
        actions = fluidSearchLegacyActions(dockingSearch, toolbar, actions),
        glassIntensity = glassIntensity,
        onTapTitle = {
          scope.launch { listState.animateScrollToItem(0) }
        },
        toolbar = toolbar,
        search = dockingSearch,
        subtitle = if (toolbar != null) toolbar.subtitle ?: subtitle else null,
        titleSelector = titleSelector,
      )
    }

    if (search == null) {
      CompositionLocalProvider(LocalFluidToolbarMinimize provides minimize, content = topBar)
    } else {
      CompositionLocalProvider(LocalFluidToolbarMinimize provides minimize, LocalToolbarSearch provides dockingSearch,
        LocalPrincipalSearchActive provides (search.active && dockingSearch == null), content = topBar)
    }

    // Il conteggio della selezione per TalkBack (F6B.1): un'area viva al centro della barra, dove la barra lo mostra.
    // Sta nella pagina e non nella barra, così vale anche quando la barra la disegna l'host delle pagine.
    if (selection != null) {
      FluidSelectionAnnouncement(
        text = selection.title,
        modifier = Modifier
          .align(Alignment.TopCenter)
          .padding(top = fluidTopChromeInset())
          .height(FluidScreenDefaults.ControlRowHeight)
          .fillMaxWidth(FluidSelectionAnnouncementWidth)
          .semantics { traversalIndex = -1f },
      )
    }

    if (minimize != null) {
      val statusBarHeight = fluidTopChromeInset()
      if (LocalFluidPageBar.current != null) {
        // L'host disegna i comandi sopra le pagine. La striscia che campiona il corpo deve
        // invece stare sotto l'editor fissato, come nella schermata autonoma.
        val scrollEdge = fluidChromeScrollEdge()
        val shade = if (scrollEdge) rememberFluidScrollEdgeShade(chromeBackdrop) else NoScrollEdgeShade
        Box(Modifier.fillMaxWidth().height(fluidTopBarChromeHeight(statusBarHeight, scrollEdge))) {
          FluidTopBarBackground(
            scrollEdge, chromeBackdrop, GlassDefaults.barTint(), { glassIntensity.value }, null, shade = shade,
            shortening = rememberFluidTopBarShortening(LocalFluidTopVeilShortening.current),
          )
        }
      }
      Box(
        Modifier
          .fillMaxSize()
          .padding(top = statusBarHeight)
          .clipToBounds()
          // R40-B1 · M-193: titolo grande e ricerca principale della barra ritirabile si leggono dopo i comandi della
          // barra (-1) e prima della lista (0), pur restando disegnati sopra il contenuto che scorre.
          .semantics {
            isTraversalGroup = true
            traversalIndex = -0.5f
          },
      ) {
        if (largeTitleShown) {
          val freeSpacePx = with(density) { FluidScreenDefaults.TitleBottomSpacing.toPx() } + titleGapPx
          Box(
            Modifier
              .fillMaxWidth()
              .padding(horizontal = horizontalPadding)
              .offset { IntOffset(0, controlRowPx) }
              .onSizeChanged { headingHeightPx = it.height }
              .fluidToolbarMinimizeLayer(
                minimize,
                fullTravel = true,
                reducedFadeDistancePx = freeSpacePx.takeIf { pinnedSearch != null },
              ),
          ) {
            FluidLargeTitle(
              title = title,
              subtitle = toolbar?.subtitle ?: subtitle,
              style = expandedTitleStyle,
              collapseProgress = expandedProgress,
              morphState = titleMorphState,
              fontScale = density.fontScale,
              reducedMotion = reducedMotion,
              selector = titleSelector,
              // R5 (w4 opus 2): lo stesso segnale del corpo, anche sul fondale vivo di FluidAmbientSurface.
              vivid = vividCanvas,
              standsAlone = titleCeded,
              maxLines = largeTitleMaxLines,
            )
          }
        }
        if (pinnedSearch != null) {
          FluidToolbarSearchSlot(
            spec = pinnedSearch,
            site = FluidToolbarSearchSite.PinnedPrincipal,
            modifier = Modifier
              .padding(horizontal = horizontalPadding)
              .offset { IntOffset(0, (travelPx - minimize.offsetPx).roundToInt().coerceAtLeast(0)) }
              .onSizeChanged { searchHeightPx = it.height },
            pinned = minimize,
            pinnedBackdrop = chromeBackdrop,
          )
        }
      }
    }

    if (keyboard != null && keyboardDock != null) {
      FluidKeyboardBarContent(
        keyboard,
        keyboardDock,
        chromeBackdrop,
        Modifier
          .align(Alignment.BottomCenter)
          .semantics {
            isTraversalGroup = true
            traversalIndex = 1f
          },
      )
    }
    if (dockingSearch != null && LocalFluidPageBar.current == null) {
      // R40-B1 · M-193: la ricerca ancorata in alto appartiene alla barra in alto (-0.8, prima della lista); quella
      // ancorata in basso sta nella fascia inferiore (1, dopo la lista).
      val searchTraversal = if (dockingSearch.occupiesBottom) 1f else -0.8f
      Box(
        Modifier
          .matchParentSize()
          .semantics {
            isTraversalGroup = true
            traversalIndex = searchTraversal
          },
      ) {
        FluidToolbarSearchOverlay(dockingSearch, toolbar, chromeBackdrop, minimize)
      }
    }
    CompositionLocalProvider(LocalFluidPageBar provides null) {
      Box(
        Modifier
          .matchParentSize()
          .semantics {
            isTraversalGroup = true
            traversalIndex = 1f
          },
      ) {
        overlay(chromeBackdrop)
      }
      if (overlayAboveChrome != null) {
        Box(
          Modifier
            .matchParentSize()
            .padding(top = topBarHeight)
            .clipToBounds()
            .semantics {
              isTraversalGroup = true
              traversalIndex = 1f
            }
            .then(if (hosted != null) with(hosted) { Modifier.hostedOverlay() } else Modifier),
        ) {
          overlayAboveChrome(chromeBackdrop)
        }
      }
    }
  }
  }
}

/**
 * R40-B1 · n. 13 · Rotella di aggiornamento di [FluidScreen]:
 * - Durante il pull-to-refresh manuale col dito segue direttamente [FluidEdgeOverscrollState.refreshPull] (raggio per
 *   raggio e opacità immediata, nessun ritardo e nessun buco nel passaggio da pull a `isRefreshing = true`).
 * - Quando `isRefreshing` entra o esce da codice senza gesto del dito, anima dolcemente opacità e lieve scala con
 *   [FluidMotion.crossFade] (o [snap] a movimento ridotto).
 * - A riposo (`!isRefreshing`, dissolvenza chiusa e dito fermo) non compone [FluidSpinner]: 0 fotogrammi richiesti,
 *   0 disegni e 0 ricomposizioni.
 */
@Composable
private fun BoxScope.FluidScreenRefreshIndicator(
  isRefreshing: Boolean,
  overscroll: FluidEdgeOverscrollState,
  pointerGuard: FluidScreenPointerGuard,
  topBarHeight: Dp,
  reducedMotion: Boolean,
) {
  val presence = remember { Animatable(if (isRefreshing) 1f else 0f) }
  var wasRefreshing by remember { mutableStateOf(isRefreshing) }
  var closingRefresh by remember { mutableStateOf(false) }
  var closingPressGen by remember { mutableIntStateOf(0) }

  LaunchedEffect(isRefreshing, reducedMotion) {
    val justEnded = wasRefreshing && !isRefreshing
    wasRefreshing = isRefreshing
    if (isRefreshing) {
      closingRefresh = false
      if (reducedMotion) {
        presence.snapTo(1f)
      } else {
        val pullAlpha = smoothStep((overscroll.refreshPull / 0.55f).coerceIn(0f, 1f))
        if (pullAlpha > presence.value) presence.snapTo(pullAlpha)
        if (presence.value < 1f) presence.animateTo(1f, FluidMotion.crossFade())
      }
    } else {
      if (justEnded && overscroll.offsetPx > 0f) {
        closingPressGen = pointerGuard.pressGeneration
        closingRefresh = true
      }
      if (reducedMotion) {
        presence.snapTo(0f)
      } else if (presence.value > 0f) {
        presence.animateTo(0f, FluidMotion.crossFade())
      }
    }
  }
  LaunchedEffect(closingRefresh, overscroll, pointerGuard) {
    if (!closingRefresh) return@LaunchedEffect
    // Riapre la modalità pull manuale appena la molla di `endRefresh()` torna a zero oppure inizia un nuovo tocco.
    snapshotFlow { overscroll.offsetPx <= 0f || pointerGuard.pressGeneration != closingPressGen }.first { it }
    closingRefresh = false
  }
  // Legge direttamente `overscroll.offsetPx` (stato Compose) per sottoscriversi dal primo fotogramma senza
  // dipendere dal corto-circuito su `refreshTriggerPx`. Durante `closingRefresh` non riapre la modalità pull.
  val shown by remember(overscroll, presence) {
    derivedStateOf { presence.value > 0f || (!closingRefresh && overscroll.offsetPx > 0f) }
  }
  if (!isRefreshing && !shown) return
  val spinning by remember(isRefreshing, presence) {
    derivedStateOf { isRefreshing || presence.value > 0f }
  }
  // The indicator lives in the space the pull opens, halfway down it, so it arrives *with* the
  // content rather than sliding over the top of it. No floating disc: iOS reveals the spinner's
  // spokes as the finger pulls, in place, with nothing behind it.
  FluidSpinner(
    modifier = Modifier
      .align(Alignment.TopCenter)
      .padding(top = topBarHeight)
      .graphicsLayer {
        val opened = overscroll.offsetPx.coerceAtLeast(0f)
        val pull = if (closingRefresh) 0f else overscroll.refreshPull
        val pullAlpha = smoothStep((pull / 0.55f).coerceIn(0f, 1f))
        val p = presence.value
        alpha = maxOf(p, pullAlpha)
        val scale = if (reducedMotion || pull > 0f || opened > 0f) 1f else lerp(0.85f, 1f, p)
        scaleX = scale
        scaleY = scale
        translationY = opened * 0.5f - RefreshIndicatorSize.toPx() * 0.5f
      },
    size = RefreshIndicatorSize,
    progress = if (spinning) null else {
      { overscroll.refreshPull }
    },
  )
}

/**
 * Le ancore del titolo si misurano solo a pagina ferma e davanti (3.0): vedi
 * [FluidTitleMorphState.frozen]. Fuori da un host di pagine non cambia niente.
 */
@Composable
internal fun FluidTitleMorphState.FollowPageHost() {
  val pageTransition = LocalFluidPageTransition.current
  val page = LocalFluidPageBar.current?.page
  headingCompensation = remember(pageTransition, page) {
    { if (page != null && pageTransition != null) pageTransition.headingCompensation(page) else 0f }
  }
  peerArrival = remember(pageTransition, page) {
    { page != null && pageTransition?.kind == FluidPageMove.Peer && pageTransition.to == page }
  }
  // R40-B1 · D3: in uscita conta solo `from == page`, anche su `Back` o `Pop` iniziati prima della posa.
  // Accoppiato a D1 (`forgetPeer()` sotto): una pagina coperta senza misura propria non conserva misure vecchie.
  peerDeparture = remember(pageTransition, page) {
    { page != null && pageTransition?.from == page }
  }
  val routeFront = LocalFluidRouteFront.current
  frozen = if (pageTransition == null) {
    { false }
  } else {
    { pageTransition.isMoving || !routeFront.value }
  }
  if (pageTransition != null) {
    LaunchedEffect(this, pageTransition) {
      snapshotFlow {
        val hold = frozen()
        when {
          !hold -> 0
          !peerArrival() && !peerDeparture() -> 1
          else -> 2
        }
      }.collect { state ->
        when (state) {
          0 -> refresh()
          1 -> forgetPeer()
        }
      }
    }
  }
}

/**
 * How far the compact bar has materialised, from 0 (large title fully clear of it) to 1.
 *
 * Derived from the title item's own measured position rather than from a raw scroll offset, so it
 * stays correct whatever the title's height turns out to be — one line, two lines, or with a
 * subtitle.
 */
@Composable
internal fun rememberCollapseProgress(
  listState: LazyListState,
  titleMorphState: FluidTitleMorphState,
): State<Float> = remember(listState, titleMorphState) {
  derivedStateOf {
    // Before LazyColumn's first layout there is no evidence that the title has collapsed. Reporting
    // one here made the compact title and full-strength blur flash over every entering screen.
    if (listState.layoutInfo.visibleItemsInfo.isEmpty()) return@derivedStateOf 0f
    titleMorphState.collapseProgress(listState.titleScrollOffsetPx())
  }
}

/**
 * How far the list has moved away from the top, in pixels, or [Float.POSITIVE_INFINITY] once the
 * title item itself is no longer the anchor.
 */
private fun LazyListState.titleScrollOffsetPx(): Float =
  if (firstVisibleItemIndex > 0) Float.POSITIVE_INFINITY else firstVisibleItemScrollOffset.toFloat()

/**
 * Which fact the docked bar is currently showing, or null while it is showing the page's name.
 *
 * Cycling only ever happens while the title is docked, and returning to the top resets it, so the
 * expanded state of every screen is unconditionally its own title.
 */
@Composable
internal fun rememberTitleFacet(
  facets: List<String>,
  collapseProgress: State<Float>,
): State<String?> {
  val active = remember { mutableStateOf<String?>(null) }
  val docked = remember(collapseProgress) {
    derivedStateOf { collapseProgress.value >= 0.995f }
  }
  LaunchedEffect(facets, docked, active) {
    if (facets.isEmpty()) {
      active.value = null
      return@LaunchedEffect
    }
    snapshotFlow { docked.value }.collectLatest { isDocked ->
      active.value = null
      if (!isDocked) return@collectLatest
      var index = 0
      while (true) {
        delay(TitleFacetDwellMillis)
        index = (index + 1) % (facets.size + 1)
        active.value = facets.getOrNull(index - 1)
      }
    }
  }
  return active
}

/** How far the list still has to move for the title to be all the way to one side or the other. */
internal fun titleSnapDeltaPx(
  listState: LazyListState,
  morphState: FluidTitleMorphState,
): Float {
  val travel = morphState.travelPx
  if (!travel.isFinite() || travel <= 1f) return 0f
  if (listState.firstVisibleItemIndex != 0) return 0f
  val scrolled = listState.firstVisibleItemScrollOffset.toFloat()
  if (scrolled <= 0f || scrolled >= travel) return 0f
  return titleSnapTarget(scrolled, travel) - scrolled
}

internal fun calculateGlassIntensity(
  firstVisibleItemIndex: Int,
  firstVisibleItemScrollOffset: Int,
  collapseProgress: Float,
  deadZonePx: Float,
  rampDistancePx: Float,
): Float {
  val scrollProgress = if (firstVisibleItemIndex > 0) {
    1f
  } else {
    val ramp = rampDistancePx.coerceAtLeast(1f)
    ((firstVisibleItemScrollOffset - deadZonePx) / ramp).coerceIn(0f, 1f)
  }
  // The title starts moving on the first pixel of scroll, so taking its progress raw made the
  // material begin to appear on the first pixel too. The opening of the handoff is discounted, so
  // the blur starts a little further into the gesture and the top of the page stays clear while the
  // page has barely moved.
  val fromTitle = ((collapseProgress.coerceIn(0f, 1f) - GlassCollapseDeadZone) /
    (1f - GlassCollapseDeadZone)).coerceIn(0f, 1f)
  return maxOf(smoothStep(fromTitle), smoothStep(scrollProgress))
}

/** Fraction of the title's travel that raises no material at all. */
internal const val GlassCollapseDeadZone = 0.16f

internal fun smoothStep(value: Float): Float {
  val clamped = value.coerceIn(0f, 1f)
  return clamped * clamped * (3f - 2f * clamped)
}

// ------------------------------------------------------------------------------------------------------------
// Il bordo dello scorrimento in basso (F2.5)
// ------------------------------------------------------------------------------------------------------------

/**
 * I controlli in fondo a una [FluidScreen] sotto cui il contenuto si scioglie: [inset] è dove sta il loro bordo alto,
 * dal fondo dello schermo **sopra la barra di sistema** (come [LocalFluidBottomInset]); [controlHeight] è quanto sono
 * alti, l'unità `H` del profilo (la tab bar 62 dp: [FluidMetrics.TabBarHeight]).
 */
@Immutable
data class FluidScreenBottomEdge(val inset: Dp, val controlHeight: Dp)

/**
 * Chi sta in fondo (F2.5): la tab bar, che una schermata conosce da [LocalFluidBottomInset], e i controlli che si sono
 * registrati ([RegisterFluidScreenBottomEdge]: una capsula flottante, una barra in basso). Vince quello più alto: il
 * contenuto si scioglie sotto il controllo più lontano dal bordo. Null: niente in fondo, e allora nessun bordo, come
 * in iOS (il bordo dello scorrimento c'è solo dove un elemento fissato copre il contenuto, R1 E1).
 */
internal fun fluidScreenBottomEdge(
  tabBarInset: Dp,
  registered: Collection<FluidScreenBottomEdge>,
  tabBarHeight: Dp = FluidMetrics.TabBarHeight,
): FluidScreenBottomEdge? {
  var best: FluidScreenBottomEdge? = if (tabBarInset > 0.dp) FluidScreenBottomEdge(tabBarInset, tabBarHeight) else null
  for (edge in registered) {
    if (edge.inset <= 0.dp) continue
    if (best == null || edge.inset > best.inset) best = edge
  }
  return best
}

/** I controlli in fondo che si sono registrati in una [FluidScreen]: uno stato, perché la schermata li segua. */
@Stable
internal class FluidScreenBottomEdges {
  private val entries = mutableStateMapOf<Any, FluidScreenBottomEdge>()

  val registered: Collection<FluidScreenBottomEdge> get() = entries.values

  fun set(key: Any, edge: FluidScreenBottomEdge?) {
    if (edge == null) entries.remove(key) else entries[key] = edge
  }
}

/** Il registro della [FluidScreen] più vicina, se ha il bordo in basso; null altrove (e sempre sotto `Classic`). */
internal val LocalFluidScreenBottomEdges: ProvidableCompositionLocal<FluidScreenBottomEdges?> =
  staticCompositionLocalOf { null }

/**
 * Un controllo che sta in fondo a una [FluidScreen] (nel suo `overlay`) si fa conoscere, perché il contenuto si sciolga
 * sotto di lui come sotto la tab bar. [edge] null: c'è ma non copre niente (nascosto, posato altrove). Fuori da una
 * [FluidScreen] col bordo in basso non fa niente.
 *
 * È il gancio della capsula flottante (`FluidFloatingCapsule` con un `placement` diverso da `Free`), che lo chiama
 * mentre è in scena; la schermata accende e spegne il bordo con la sua presenza, senza scatti.
 */
@Composable
fun RegisterFluidScreenBottomEdge(edge: FluidScreenBottomEdge?) {
  val edges = LocalFluidScreenBottomEdges.current ?: return
  val key = remember { Any() }
  DisposableEffect(edges, key, edge) {
    edges.set(key, edge)
    onDispose { edges.set(key, null) }
  }
}

/**
 * Nell'overlay di [FluidScreen], dichiara il bordo del campo mentre è in scena. [inset] include
 * l'altezza del campo e lo spazio libero sotto di esso, sopra la barra di sistema. [controlHeight]
 * è la sola altezza misurata del campo. Se il campo si alza con la tastiera, [aboveIme] aggiunge
 * la sola parte di IME sopra la barra. Per un genitore già ridimensionato lasciarlo falso.
 *
 * Ogni chiamata ha la propria registrazione. Aggiornare le misure in composizione, togliere la
 * chiamata quando il campo esce o passare zero per sospenderla. Non modifica il padding della lista.
 */
@Composable
fun RegisterFluidScreenBottomEdge(inset: Dp, controlHeight: Dp, aboveIme: Boolean = false) {
  val keyboard = if (aboveIme) WindowInsets.ime.asPaddingValues().calculateBottomPadding() else 0.dp
  val navigation = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
  RegisterFluidScreenBottomEdge(overlayBottomEdge(inset, controlHeight, keyboard, navigation))
}

internal fun overlayBottomEdge(inset: Dp, controlHeight: Dp, keyboard: Dp, navigation: Dp): FluidScreenBottomEdge? {
  if (!inset.value.isFinite() || !controlHeight.value.isFinite() || inset <= 0.dp || controlHeight <= 0.dp) return null
  return FluidScreenBottomEdge(inset + (keyboard - navigation).coerceAtLeast(0.dp), controlHeight)
}

/**
 * Quanto è presente il bordo in basso, dallo scorrimento che resta verso la fine: come [calculateGlassIntensity] in
 * alto, con la stessa soglia e la stessa rampa. A fine lista l'ultimo elemento sta sopra i controlli e non c'è niente
 * da sciogliere: zero. [remainingPx] infinito (l'ultimo elemento non è ancora disposto) vale pieno.
 */
internal fun calculateBottomEdgeIntensity(remainingPx: Float, deadZonePx: Float, rampDistancePx: Float): Float {
  if (remainingPx.isNaN() || remainingPx <= deadZonePx) return 0f
  val ramp = rampDistancePx.coerceAtLeast(1f)
  return smoothStep(((remainingPx - deadZonePx) / ramp).coerceIn(0f, 1f))
}

/**
 * Lo scorrimento che resta verso la fine di una lista, in px, dalle misure del suo ultimo layout: infinito se l'ultimo
 * elemento non è fra quelli disposti, zero se la lista è già in fondo (o non scorre). [lastEnd] è dove finisce l'ultimo
 * elemento disposto, [viewportEnd] e [afterContentPadding] quelli di `LazyListLayoutInfo`: in fondo l'ultimo elemento
 * finisce dove comincia il margine dopo il contenuto.
 */
internal fun bottomEdgeRemainingPx(
  lastIndex: Int,
  totalItems: Int,
  lastEnd: Int,
  viewportEnd: Int,
  afterContentPadding: Int,
): Float {
  if (lastIndex < 0 || totalItems <= 0) return 0f
  if (lastIndex < totalItems - 1) return Float.POSITIVE_INFINITY
  return (lastEnd - (viewportEnd - afterContentPadding)).toFloat().coerceAtLeast(0f)
}

private fun LazyListState.bottomEdgeRemainingPx(): Float {
  val info = layoutInfo
  val last = info.visibleItemsInfo.lastOrNull() ?: return 0f
  return bottomEdgeRemainingPx(
    lastIndex = last.index,
    totalItems = info.totalItemsCount,
    lastEnd = last.offset + last.size,
    viewportEnd = info.viewportEndOffset,
    afterContentPadding = info.afterContentPadding,
  )
}

/**
 * La striscia in fondo a una [FluidScreen] (F2.5): sopra la tab bar o un controllo registrato il contenuto **sfuma
 * senza sfocarsi** (scelta di Alessio del 2026-11-12: `Automatic` in basso è `FadeOnly`, come iOS 26).
 *
 * Esporta in [exports] (dal seguito di F2.5, ora che un export avvisa quando si registra di nuovo): la tab bar, le
 * capsule e la barra in basso rifrangono il contenuto già sfumato, non la pagina cruda.
 *
 * La tab bar si piega mentre si scorre (52 dp invece di 62, [FluidFloatingTabBarDefaults.FoldedHeight]): il bordo la
 * segue, con il tempo della piega ([FluidMotion.GooeyMillis]), invece di restare 10 dp più su ([fluidTabBarEdgeInset]).
 *
 * Un controllo registrato che arriva o se ne va accende e spegne il bordo con la sua molla ([FluidMotion.snappy], la
 * stessa con cui la capsula entra), e mentre si spegne il bordo resta dov'era: niente scatti.
 */
@Composable
private fun BoxScope.FluidScreenBottomScrollEdge(
  backdrop: GlassBackdropState,
  edges: FluidScreenBottomEdges,
  listState: LazyListState,
  exports: GlassBackdropState?,
) {
  val tabBarHeight by rememberFluidTabBarHeight()
  val edge = fluidScreenBottomEdge(
    tabBarInset = fluidTabBarEdgeInset(LocalFluidBottomInset.current, tabBarHeight),
    registered = edges.registered,
    tabBarHeight = tabBarHeight,
  )
  val last = remember { arrayOfNulls<FluidScreenBottomEdge>(1) }
  if (edge != null) last[0] = edge
  // Col movimento ridotto il bordo in basso c'è o non c'è, senza dissolvenza (G1, rilievo C-R3), come l'altezza della
  // tab bar più sotto.
  val presence = animateFloatAsState(
    targetValue = if (edge != null) 1f else 0f,
    animationSpec = if (LocalFluidMotionPolicy.current.reducedMotion) snap() else FluidMotion.snappy(),
    label = "fluidScreenBottomEdge",
  )
  val shown = remember(presence) { derivedStateOf { presence.value > 0f } }
  val geometry = last[0] ?: return
  if (edge == null && !shown.value) return
  val density = LocalDensity.current
  val deadZonePx = with(density) { FluidScreenDefaults.ScrollEdgeDeadZone.toPx() }
  val rampPx = with(density) { FluidScreenDefaults.ScrollEdgeRampDistance.toPx() }
  val scrolled = remember(listState, deadZonePx, rampPx) {
    derivedStateOf { calculateBottomEdgeIntensity(listState.bottomEdgeRemainingPx(), deadZonePx, rampPx) }
  }
  val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
  FluidScrollEdge(
    backdrop = backdrop,
    edge = FluidScrollEdgeSide.Bottom,
    height = navigationBar + geometry.inset,
    modifier = Modifier.align(Alignment.BottomCenter),
    exports = exports,
    intensity = { scrolled.value * presence.value },
    controlHeight = geometry.controlHeight,
  )
}

/**
 * Dove sta il bordo alto della tab bar, dal fondo dello schermo sopra la barra di sistema, quando è alta
 * [tabBarHeight]: lo spazio che la schermata le lascia ([LocalFluidBottomInset], misurato sulla barra aperta) meno quello
 * che la piega le toglie. Zero se la schermata non ha la tab bar.
 */
internal fun fluidTabBarEdgeInset(bottomInset: Dp, tabBarHeight: Dp): Dp =
  if (bottomInset > 0.dp) {
    (bottomInset - (FluidFloatingTabBarDefaults.OpenHeight - tabBarHeight)).coerceAtLeast(0.dp)
  } else {
    0.dp
  }

/**
 * Quanto è alta adesso la tab bar della finestra: 62 dp aperta, 52 piegata, e in mezzo mentre si piega (con il tempo
 * della piega). La barra lo dice con [FluidTabBarFold]; senza una barra che lo dica, aperta.
 */
@Composable
private fun rememberFluidTabBarHeight(): State<Dp> {
  val view = LocalView.current
  val folded = remember(view) { FluidTabBarFold.of(view) }
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  return animateDpAsState(
    targetValue = if (folded.value) FluidFloatingTabBarDefaults.FoldedHeight else FluidFloatingTabBarDefaults.OpenHeight,
    animationSpec = if (reducedMotion) snap() else tween(FluidMotion.GooeyMillis),
    label = "fluidTabBarHeight",
  )
}

/**
 * Se la barra delle schede flottante di una finestra è piegata (dal seguito di F2.5): la scrive
 * [FluidFloatingTabBar] (che sta accanto al contenuto, fuori dalle schermate), la legge il bordo dello scorrimento in
 * basso di ogni [FluidScreen] della stessa finestra. Per `View`, come [FluidRouteSignal] fa nel verso opposto. Solo dal
 * filo principale.
 */
internal object FluidTabBarFold {
  private val states = java.util.WeakHashMap<android.view.View, MutableState<Boolean>>()

  fun of(view: android.view.View): MutableState<Boolean> = states.getOrPut(view) { mutableStateOf(false) }
}

/**
 * F8.107 · Sotto questa altezza della finestra, in orizzontale, il titolo grande di [FluidScreen] parte già agganciato
 * nella barra (M-111 di Pampa Mail, scelta D-92 di Alessio del 5 dicembre 2026). È il confine dell'altezza compatta delle
 * classi di misura di Android (480 dp): un telefono in orizzontale (360–430 dp) ci sta sotto, un tablet (il Tab S9 in
 * orizzontale è alto 753 dp) e un pieghevole aperto no. Lo stesso fa iOS: con l'altezza compatta (l'iPhone in orizzontale)
 * i titoli grandi non si mostrano e il titolo sta nella barra.
 */
internal const val FluidLargeTitleMinWindowHeightDp = 480

/**
 * F8.107 (M-111) · Se il titolo grande di [FluidScreen] parte agganciato nella barra: la finestra è più bassa di
 * [FluidLargeTitleMinWindowHeightDp] **e** più larga che alta (il telefono in orizzontale). Il titolo grande prende
 * circa un terzo di quell'altezza, e alla lista ne restava poco. Si legge dalla configurazione, non dallo spazio della
 * schermata: la tastiera che accorcia la pagina in verticale non deve ripiegare il titolo. Pura.
 */
internal fun fluidLargeTitleFolded(widthDp: Int, heightDp: Int): Boolean =
  heightDp in 1 until FluidLargeTitleMinWindowHeightDp && widthDp > heightDp

/** [fluidLargeTitleFolded] per la finestra di adesso; cambia con la rotazione. */
@Composable
@ReadOnlyComposable
internal fun fluidLargeTitleFolded(): Boolean {
  val configuration = LocalConfiguration.current
  return fluidLargeTitleFolded(configuration.screenWidthDp, configuration.screenHeightDp)
}

/**
 * F8.107 (M-111) · L'elemento del titolo grande quando il titolo è agganciato nella barra (il telefono in orizzontale): il
 * sottotitolo, se la barra non lo mostra, nello stesso stile che ha sotto il titolo grande; altrimenti niente (alto zero).
 * L'elemento c'è sempre, così gli indici della lista non cambiano con la rotazione.
 */
/**
 * Seguito di F8.107 (scelta di Alessio del 5/12) · Il titolo agganciato ha la precedenza sul campo sempre visibile della
 * barra in alto **solo dove c'è spazio**: con la finestra larga almeno 600 dp (il tablet, anche nella colonna stretta della
 * lista accanto a una mail; il telefono in orizzontale, dove il titolo parte agganciato). Sotto, il telefono in verticale,
 * il campo è lungo come prima e il titolo agganciato non gli sta accanto (il titolo resta quello grande della lista). È la
 * soglia che l'engine usa già per le forme compatte: il pannello del titolo-selettore che diventa un foglio dal basso
 * ([FluidTitleSelectorDefaults.CompactWidthDp]) e i modali. Si misura la finestra, non la barra: la colonna della lista
 * del tablet è stretta quanto un telefono, ed è proprio dove il titolo intero serve. Senza misura (0) vale «larga».
 */
internal fun fluidDockedTitleHasPrecedence(windowWidthDp: Int): Boolean =
  windowWidthDp !in 1 until FluidTitleSelectorDefaults.CompactWidthDp

@Composable
@ReadOnlyComposable
internal fun fluidDockedTitleHasPrecedence(): Boolean =
  fluidDockedTitleHasPrecedence(LocalConfiguration.current.screenWidthDp)

@Composable
private fun FluidFoldedTitleItem(subtitle: String?, vivid: Boolean) {
  val text = subtitle?.takeIf { it.isNotBlank() } ?: return
  Text(
    text = text,
    modifier = Modifier.fillMaxWidth().padding(top = FluidScreenDefaults.TitleTopSpacing),
    style = MaterialTheme.typography.bodyMedium,
    color = if (vivid) MaterialTheme.colorScheme.onSurface.copy(alpha = FluidSecondaryInkOnBusy)
      else MaterialTheme.colorScheme.onSurfaceVariant,
    maxLines = 2,
    overflow = TextOverflow.Ellipsis,
  )
}

@Composable
internal fun FluidLargeTitle(
  title: String,
  subtitle: String?,
  style: TextStyle,
  collapseProgress: State<Float>,
  morphState: FluidTitleMorphState,
  fontScale: Float,
  reducedMotion: Boolean,
  /** Il titolo che diventa selettore (F6B.11): il disco con la freccia dopo l'ultima riga e il tocco che apre. */
  selector: FluidTitleSelectorState? = null,
  /**
   * R4 (W4 opus 7): sotto la testata c'e' uno sfondo vivo (`FluidAmbient.live`), non la pagina del tema. Il sottotitolo
   * prende allora l'inchiostro pieno attenuato ([FluidSecondaryInkOnBusy]): il grigio del tema sui colori dell'aurora
   * scendeva a 1,8–2:1.
   */
  vivid: Boolean = false,
  /**
   * F8.73 (M-87 di Pampa Mail) · Vero quando il centro della barra è occupato (il conteggio di una selezione,
   * `FluidToolbarDeclaration.hasPrincipal`): il titolo agganciato ha ceduto il posto, e il titolo grande lo disegna
   * questa copia, che scorre con la lista e svanisce sotto la barra senza trasformarsi. Come in iOS, dove un elemento
   * al centro della barra prende il posto del solo titolo piccolo. Letto in disegno.
   */
  standsAlone: () -> Boolean = { false },
  /** R36 · Le righe prima dei puntini ([fluidLargeTitleMaxLines]): di serie due, come sempre. */
  maxLines: Int = FluidScreenDefaults.LargeTitleMaxLines,
) {
  val largeLayout = remember { arrayOfNulls<TextLayoutResult>(1) }
  val largeFontPx = with(LocalDensity.current) { if (style.fontSize.isSpecified) style.fontSize.toPx() else 0f }
  val selectorReserve = if (selector != null) fluidTitleSelectorReserve(style) else 0.dp
  // F6B.8b: il titolo grande selettore è alto una riga (≈41 dp): il bersaglio arriva a 48 uscendo dalla scritta. Sopra ha
  // metà dell'aria fra lui e la riga della barra (i cui tasti escono di 1 dp), sotto il resto.
  val largeLine = with(LocalDensity.current) {
    when {
      style.lineHeight.isSpecified -> style.lineHeight.toDp()
      style.fontSize.isSpecified -> (style.fontSize * 1.2f).toDp()
      else -> FluidTargetMin
    }
  }
  val titleNeed = (FluidTargetMin - largeLine).coerceAtLeast(0.dp)
  val titleTop = minOf(titleNeed / 2, ((FluidScreenDefaults.TitleTopSpacing - 1.dp) / 2).coerceAtLeast(0.dp))
  val titleTarget = FluidTargetOutset(top = titleTop, bottom = titleNeed - titleTop)
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .graphicsLayer { translationX = morphState.headingCompensation() }
      .padding(
        top = FluidScreenDefaults.TitleTopSpacing,
        bottom = FluidScreenDefaults.TitleBottomSpacing,
      ),
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    Text(
      text = title,
      modifier = Modifier
        .fillMaxWidth()
        // F6B.11: col selettore il titolo è largo quanto la sua scritta (è la sorgente) e lascia lo spazio del disco.
        .then(if (selector != null) Modifier.wrapContentWidth(Alignment.Start) else Modifier)
        // Il titolo grande e' l'intestazione della pagina: TalkBack lo trova scorrendo per titoli.
        // Senza testo non c'è un'intestazione: resta solo il tasto del selettore, se c'è.
        .semantics {
          if (title.isNotBlank()) heading() else if (selector == null) hideFromAccessibility()
          if (collapseProgress.value >= 0.5f && !standsAlone()) hideFromAccessibility()
        }
        // F6B.11: il bersaglio comprende lo spazio del disco, dopo la scritta.
        .fluidTitleSelectorTarget(selector, FluidTitleSpot.Large, { largeLayout[0] }, largeFontPx, outset = titleTarget,
          nameless = title.isBlank())
        .then(if (selector != null) Modifier.padding(end = selectorReserve) else Modifier)
        .graphicsLayer {
          morphState.followPageMotion()
          val morphing = shouldMorphTitle(
            fontScale = fontScale,
            expandedLineCount = morphState.expandedLineCount,
            reducedMotion = reducedMotion,
          ) && !morphState.compactHasVisualOverflow && morphState.isMeasured
          // While morphing, this copy only reserves the space and carries the heading semantics;
          // the single visible title is the bar's, transformed onto this exact anchor.
          // F8.73 (M-87): finché il titolo agganciato ha ceduto il posto, la copia della barra non c'è e il titolo
          // grande è questo (vedi [standsAlone]).
          alpha = expandedTitleAlpha(
            progress = collapseProgress.value,
            morphing = morphing && !standsAlone(),
            reducedMotion = reducedMotion,
          )
        }
        .fluidTitleSelectorDisc(selector, FluidTitleSpot.Large, { largeLayout[0] }, largeFontPx),
      // 34sp Bold: the iOS navigation large title, exactly. Its negative tracking is what stops
      // a heading this size from looking like a banner.
      style = style,
      maxLines = fluidLargeTitleMaxLines(maxLines),
      overflow = TextOverflow.Ellipsis,
      onTextLayout = { result ->
        morphState.onExpandedTextLayout(result)
        largeLayout[0] = result
      },
    )
    subtitle?.takeIf { it.isNotBlank() }?.let {
      Text(
        text = it,
        modifier = Modifier.graphicsLayer {
          // Come il titolo: si riapplica quando la pagina parte o si ferma (A3).
          morphState.followPageMotion()
          alpha = 1f - smoothStep(
            (collapseProgress.value / SubtitleFadeFraction).coerceIn(0f, 1f),
          )
        },
        style = MaterialTheme.typography.bodyMedium,
        color = if (vivid) MaterialTheme.colorScheme.onSurface.copy(alpha = FluidSecondaryInkOnBusy)
          else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
internal fun FluidTopBar(
  title: String,
  backdrop: GlassBackdropState,
  /** What the bar is made of. Null takes the family's own; see GlassDefaults.barTint. */
  barTint: GlassTint?,
  collapseProgress: State<Float>,
  activeFacet: State<String?>,
  morphState: FluidTitleMorphState?,
  compactStyle: TextStyle,
  contentTranslation: () -> Float,
  fontScale: Float,
  reducedMotion: Boolean,
  glassIntensity: State<Float>,
  onBack: (() -> Unit)?,
  actions: @Composable RowScope.() -> Unit,
  onTapTitle: () -> Unit,
  /**
   * La barra dichiarata (F4A.2): se c'è, i suoi gruppi sul piano flottante prendono il posto dell'indietro e di
   * [actions], e il titolo segue il suo modo. Null: la barra di sempre, identica.
   */
  toolbar: FluidToolbarDeclaration? = null,
  standaloneBar: FluidToolbarBar = FluidToolbarBar.TopOnly,
  /** Il sottotitolo sotto il titolo agganciato (solo con [toolbar]): compare mentre il titolo si aggancia. */
  subtitle: String? = null,
  search: ToolbarSearch? = null,
  /** Il titolo che diventa selettore (F6B.11), della schermata: lo stesso del titolo grande. */
  titleSelector: FluidTitleSelectorState? = null,
) {
  val minimize = LocalFluidToolbarMinimize.current
  // MG-05 (MyCloud Gallery, R36): col testo grande il sottotitolo non sta sotto il titolo agganciato (gli toglieva 16 dp
  // dei 46 della riga, e al 200% il titolo si tagliava): la barra compatta mostra il solo titolo, centrato nella riga
  // intera, qui e nella barra dell'host. Il sottotitolo resta sotto il titolo grande nella lista.
  val dockedSubtitleShown = rememberFluidDockedSubtitleShown(compactStyle)
  // R38 · P-82: con `inlineSubtitle = true` sul titolo in linea il sottotitolo resta sempre visibile (anche in
  // `FluidPageHost` e col testo grande, scalato per stare nella riga). Spento di serie: invariato.
  val inlineSubtitleActive = toolbar?.inlineSubtitle == true && toolbar.titleMode == FluidToolbarTitleMode.Inline
  val resolvedInlineSubtitle = (toolbar?.subtitle ?: subtitle)?.takeIf { it.isNotBlank() }
  // R38 · P-77: il velo accorciato con la tastiera aperta, se la schermata lo chiede ([FluidTopVeilWithIme]).
  val veilShortening = LocalFluidTopVeilShortening.current
  // Dentro un host di pagine (3.0) la barra non si disegna qui: si descrive, e la disegna l'host,
  // una sola, ferma sopra le pagine che si muovono. Fuori, la barra di sempre.
  val slot = LocalFluidPageBar.current
  if (slot != null) {
    val contextOwner = remember { Any() }
    // F4A.3: la barra dichiarata arriva all'host come modello (`toolbar`), e l'host la disegna dal modello, una sola fra
    // le pagine: lo slot `actions` allora non conta. Senza `toolbar` la riga delle azioni di sempre.
    RegisterFluidPageBar(
      slot,
      FluidPageBarSpec(
        title = title,
        activeFacet = activeFacet,
        onBack = if (toolbar == null) onBack else toolbar.back?.onClick ?: onBack,
        actions = if (minimize == null) actions else ({
          Row(Modifier.fluidToolbarMinimizeLayer(minimize), content = actions)
        }),
        context = currentCompositionLocalContext,
        contextOwner = contextOwner,
        minimize = minimize,
        collapseProgress = collapseProgress,
        glassIntensity = glassIntensity,
        morphState = morphState,
        compactStyle = compactStyle,
        contentTranslation = contentTranslation,
        fontScale = fontScale,
        reducedMotion = reducedMotion,
        onTapTitle = onTapTitle,
        barTint = barTint,
        backdrop = backdrop,
        toolbar = toolbar,
        subtitle = if (inlineSubtitleActive) resolvedInlineSubtitle else toolbar?.subtitle?.takeIf { dockedSubtitleShown },
        search = search,
        topVeilShortening = veilShortening,
      ),
    )
    return
  }

  val statusBar = fluidTopChromeInset()
  val tint = barTint ?: GlassDefaults.barTint()
  // The bar publishes its own finished material so the actions standing on it refract *it* rather
  // than the page three layers down — a lens resting on frosted glass shows the frosting.
  //
  // Dalla 4.0 sotto `Liquid` ciò che la barra pubblica è il contenuto già dissolto dal bordo dello scorrimento (F2.5):
  // i tasti rifrangono quello, non la pagina cruda.
  val barGlass = rememberGlassBackdrop()
  val controlBackdrop = rememberCombinedGlassBackdrop(backdrop, barGlass)
  val scrollEdge = fluidChromeScrollEdge()
  val shade = if (scrollEdge) rememberFluidScrollEdgeShade(backdrop) else NoScrollEdgeShade
  // Le icone della barra di stato seguono la barra (4.0, F2.3b): dove la striscia scurisce sopra un contenuto scuro e
  // il titolo passa al bianco, anche orologio e icone di sistema passano al chiaro. Solo la schermata davanti.
  FluidStatusBarFollowsShade(shade)

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .height(fluidTopBarChromeHeight(statusBar, scrollEdge)),
  ) {
    FluidTopBarBackground(
      scrollEdge = scrollEdge,
      backdrop = backdrop,
      tint = tint,
      intensity = { glassIntensity.value },
      exports = barGlass,
      shade = shade,
      shortening = rememberFluidTopBarShortening(veilShortening),
    )
    CompositionLocalProvider(
      LocalGlassBackdrop provides controlBackdrop,
      // Il titolo segue il lato della striscia (dal seguito di F2.5): dove la barra scurisce sopra un contenuto scuro
      // diventa chiaro, come in Apple (`f17140`, «Thailand Trip» bianco), invece di restare scuro su scuro. Le azioni lo
      // leggono da [LocalFluidScrollEdgeShade].
      LocalContentColor provides fluidScrollEdgeInk(LocalContentColor.current, shade),
      LocalFluidScrollEdgeShade provides shade,
      // Un controllo nella barra sta sul vetro della barra, non sul canvas della pagina che la barra
      // copre (3.0.1): chi chiede prima il canvas (chip, segmentato, campo di ricerca, tasto di vetro)
      // qui trova la barra.
      LocalFluidCanvasBackdrop provides null,
      // F2.3c: i tasti della barra sono ospitati dalla barra (lato e misura dalla sua decisione) e il loro contenuto
      // svanisce e risale col suo inchiostro. Vedi [FluidScrollEdgeShade.host].
      LocalGlassSharedHost provides shade.shared,
    ) {
      // F2.3c: il titolo e i tasti prendono il lato dalla stessa decisione della striscia, nello stesso istante, col tema
      // del lato (un'icona in `onSurface` segue anche lei).
      GlassInkContent(shade.ink, LocalContentColor.current) {
      // F6B.10: l'anello della pillola di attività resta, piccolo, mentre la riga si ritira (fuori dal suo livello).
      FluidActivityRetractedRing(
        minimize,
        toolbar,
        Modifier
          .padding(top = statusBar + FluidScreenDefaults.ControlRowHeight / 2)
          .semantics { traversalIndex = -1f },
      )
      val hidden by remember(minimize) { derivedStateOf { minimize?.hidden == true } }
      if (hidden) return@GlassInkContent
      val controls = remember { FluidTopBarControls() }
      CompositionLocalProvider(LocalFluidToolbarMinimize provides null, LocalFluidToolbarRetraction provides minimize) {
      val topSearch = search?.takeUnless { it.atBottom }
      FluidTopBarRow(
        onTapTitle = onTapTitle.takeUnless { topSearch?.takesTop == true },
        modifier = Modifier.fluidToolbarMinimizeLayer(minimize),
        searchControls = controls.takeIf { topSearch != null },
      ) {
        if (toolbar != null) {
          FluidToolbarTopRow(
            bar = standaloneBar,
            toolbar = toolbar,
            title = title,
            // MG-05 (R36): solo se ci sta sotto il titolo agganciato; senza, il titolo ha la riga intera.
            // R38 · P-82: con `inlineSubtitle = true` sul titolo in linea resta sempre visibile e scalato nella riga.
            subtitle = if (inlineSubtitleActive) resolvedInlineSubtitle else subtitle?.takeIf { dockedSubtitleShown },
            collapseProgress = collapseProgress,
            activeFacet = activeFacet,
            morphState = morphState,
            compactStyle = compactStyle,
            contentTranslation = contentTranslation,
            fontScale = fontScale,
            reducedMotion = reducedMotion,
            controls = controls,
            fade = shade.fade,
            selector = titleSelector,
          )
          return@FluidTopBarRow
        }
        Box(Modifier.matchParentSize().graphicsLayer { alpha = shade.fade() }) {
          FluidTopBarTitle(
            title = title,
            collapseProgress = collapseProgress,
            activeFacet = activeFacet,
            morphState = morphState,
            compactStyle = compactStyle,
            contentTranslation = contentTranslation,
            fontScale = fontScale,
            reducedMotion = reducedMotion,
            controls = controls,
          )
        }
        Row(
          // R38 · MG-10 (MyCloud Gallery): la riga è alta 46 dp ([FluidScreenDefaults.ControlRowHeight]) e i tasti di vetro
          // hanno un'area di tocco di 48 (`FluidGlassIconTouchTargetSize`), che dentro la riga si fermava a 46: l'accessibilità
          // misurava 92 px a 2 px/dp (almeno 48 dp, 95 px). I vincoli d'altezza qui si aprono, la riga è alta quanto il suo
          // tasto più alto e si centra nella riga da 46 (1 dp fuori sopra e 1 sotto, come i bersagli della barra dichiarata,
          // F6B.8b): la riga disegnata e il centro dei tasti non si muovono.
          modifier = Modifier.fillMaxWidth().wrapContentHeight(Alignment.CenterVertically, unbounded = true)
            // Un tetto: un'azione alta (un testo al 200%) non fa crescere la riga oltre l'area di tocco di 48 dp.
            .heightIn(max = FluidTargetMin),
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
          Row(
            modifier = Modifier.onSizeChanged { controls.endPx = it.width },
            verticalAlignment = Alignment.CenterVertically,
          ) {
            FluidTopBarActions(actions)
            Spacer(Modifier.width(FluidBarEdgeInset))
          }
        }
      }
      }
      }
    }
  }
}

/**
 * Se le barre dell'engine (in alto e in fondo a una [FluidScreen], la barra che collassa, la barra ancorata e
 * `FluidPageChrome`) disegnano il bordo dello scorrimento invece della fascia di vetro (F2.5). Una scelta sola, letta
 * nello stesso modo da tutte, perché fra una barra e l'altra non possa mai stare un materiale diverso: è
 * [fluidScrollEdgeAvailable], cioè Android 13 o più, il materiale `Liquid` chiesto e i programmi accettati dal
 * compilatore.
 */
@Composable
internal fun fluidChromeScrollEdge(): Boolean = fluidScrollEdgeAvailable()

/**
 * Quanto è alto il riquadro della barra in alto: barra di stato, riga dei tasti e sotto la coda dello sfondo (F2.5).
 *
 * Col bordo dello scorrimento ([scrollEdge]) la coda è [FluidScrollEdgeDefaults.reach] del lato alto (1,4 altezze di
 * tasto, cioè 1,4 × [FluidScrollEdgeDefaults.ControlHeight]: fin dove arrivano il velo dolce e la sua dissolvenza);
 * con la fascia di ripiego resta quella di sempre ([FluidTopBarClassicFadeTail], 34 dp). Il riquadro non sposta
 * niente: titolo e tasti stanno nella riga in cima, la lista sotto ha il suo margine, e il riquadro non prende tocchi
 * (solo la riga dei tasti è toccabile).
 */
internal fun fluidTopBarChromeHeight(statusBar: Dp, scrollEdge: Boolean): Dp =
  statusBar + FluidScreenDefaults.ControlRowHeight +
    if (scrollEdge) FluidScrollEdgeDefaults.reach(FluidScrollEdgeSide.Top) else FluidTopBarClassicFadeTail

/**
 * R38 · P-77 · Dove finisce davvero il velo in alto con la coda accorciata di [shortening] ([FluidTopVeilWithIme]): a
 * zero è [fluidTopBarChromeHeight], al bit. Il riquadro della barra resta alto quanto il velo intero; questa è la misura
 * di [FluidScreenDefaults.topOverlayInset].
 */
internal fun fluidTopBarChromeHeight(statusBar: Dp, scrollEdge: Boolean, shortening: Float): Dp {
  if (!(shortening > 0f)) return fluidTopBarChromeHeight(statusBar, scrollEdge)
  val full = if (scrollEdge) FluidScrollEdgeDefaults.reach(FluidScrollEdgeSide.Top) else FluidTopBarClassicFadeTail
  return statusBar + FluidScreenDefaults.ControlRowHeight + fluidTopVeilTail(full, shortening)
}

/**
 * Lo sfondo della barra in alto (F2.5, piano 3.10): dove c'è il materiale nuovo il **bordo dello scorrimento** (il
 * contenuto che scorre si scioglie nel colore del fondo sotto i tasti, l'aspetto di iOS 26), altrove la fascia di
 * vetro di sempre ([FluidTopBarGlass]), identica. [scrollEdge] è [fluidChromeScrollEdge]: falso sotto Android 13,
 * con `FluidGlassModel.Classic` e con un compilatore che rifiuta la striscia o la lastra.
 *
 * Mai tutte e due: la scelta è una sola, in composizione, e cambia solo se cambia il modello chiesto.
 *
 * [intensity] è quella di sempre ([calculateGlassIntensity]): decide quando la striscia c'è, cioè solo quando il
 * contenuto passa sotto la barra (R1 E1). [exports] è dove la striscia pubblica il contenuto già dissolto per i tasti;
 * [tint] vale solo per la fascia: la striscia non ha pellicola. [split] è il taglio fra due pagine della barra ancorata
 * (dal seguito di F2.5): ognuna si porta la sua striscia.
 */
@Composable
internal fun BoxScope.FluidTopBarBackground(
  scrollEdge: Boolean,
  backdrop: GlassBackdropState,
  tint: GlassTint,
  intensity: () -> Float,
  exports: GlassBackdropState?,
  split: () -> GlassScrollEdgeSplit? = NoTopBarSplit,
  shade: FluidScrollEdgeShade,
  // R38 · P-77: la coda del velo accorciata con la tastiera aperta ([FluidTopVeilWithIme]), letta in disegno.
  shortening: () -> Float = NoTopBarShortening,
) {
  if (!scrollEdge) {
    FluidTopBarGlass(backdrop = backdrop, tint = tint, intensity = intensity, exports = exports, shortening = shortening)
    if (shortening is HostedScreenVeil) with(shortening) { AboveVeil() }
    return
  }
  val statusBar = fluidTopChromeInset()
  // La sonda legge solo la barra (barra di stato e riga dei tasti), non la coda della striscia sotto (dal seguito di
  // F2.5): decide il contenuto che sta dietro la barra, come in Apple, dove una foto scura che entra da sotto si vela e
  // la stessa foto che riempie la barra si scurisce (`f17058` contro `f17132`). Con la coda, il riquadro che arriva
  // dopo e il fondo chiaro ai lati tenevano sul lato chiaro una barra piena di blu.
  if (shade !== NoScrollEdgeShade) {
    Box(
      Modifier
        .align(Alignment.TopCenter)
        .fillMaxWidth()
        .height(statusBar + FluidScreenDefaults.ControlRowHeight)
        .then(shade.modifier),
    )
  }
  FluidScrollEdgeStrip(
    backdrop = backdrop,
    edge = FluidScrollEdgeSide.Top,
    height = statusBar + FluidScreenDefaults.ControlRowHeight,
    modifier = Modifier.align(Alignment.TopCenter).fluidStatusBarFade(shade, intensity, split),
    style = FluidScrollEdgeStyle.Automatic,
    exports = exports,
    intensity = intensity,
    controlHeight = FluidScrollEdgeDefaults.ControlHeight,
    color = Color.Unspecified,
    darkContent = shade.darkContent,
    split = split,
    veil = shade.veil,
    shortening = shortening,
  )
  if (shortening is HostedScreenVeil) with(shortening) { AboveVeil() }
}

/**
 * P-106. La striscia morbida da sola conserva il colore medio della pagina anche sotto l'orologio.
 * Solo la barra conosce l'inserto di sistema. Lo chiude col fondo del lato corrente e lo raccorda alla
 * striscia entro il centro dei tasti. Dal centro in giù restano il velo e la sfocatura di sempre.
 */
@Composable
private fun Modifier.fluidStatusBarFade(
  shade: FluidScrollEdgeShade,
  intensity: () -> Float,
  split: () -> GlassScrollEdgeSplit?,
): Modifier {
  val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
  if (status <= 0.dp) return this
  val ground = fluidOpaqueThemeBackground()
  val dark = fluidOpaqueThemeBackground(darkSide = true, background = Color.Unspecified)
  return drawWithCache {
    val color = shade.veil?.invoke() ?: lerp(ground, dark, shade.darkContent())
    val end = (status + FluidScreenDefaults.ControlRowHeight / 2).toPx()
    val fade = Brush.verticalGradient(
      0f to color, 0.25f to color.copy(alpha = 0.844f), 0.5f to color.copy(alpha = 0.5f),
      0.75f to color.copy(alpha = 0.156f), 1f to color.copy(alpha = 0f),
      startY = status.toPx(), endY = end,
    )
    onDrawWithContent {
      drawContent()
      // Durante il passaggio fra pagine l'intensità sui due lati segue la stessa divisione della striscia.
      fun drawRange(left: Float, right: Float, amount: Float) {
        if (right > left && amount > 0f) {
          drawRect(fade, Offset(left, 0f), Size(right - left, end), alpha = amount.coerceAtMost(1f))
        }
      }
      val cut = split()
      if (cut == null || cut.to < cut.from) {
        drawRange(0f, size.width, intensity())
      } else {
        val left = cut.from.coerceIn(0f, size.width)
        val right = cut.to.coerceIn(left, size.width)
        drawRange(0f, left, cut.outside)
        drawRange(left, right, cut.inside)
        drawRange(right, size.width, cut.outside)
      }
    }
  }
}

/**
 * P-77. Il velo della pagina viaggia già con la sua registrazione nella barra dell'host. Quando ci sono
 * controlli sopra il velo, gli associamo il loro disegno. Si compongono una sola volta nella pagina, che
 * conserva le interazioni, il fuoco e le coordinate. La barra riporta solo la parte coperta, esclusa
 * dal disegno della pagina per non raddoppiare trasparenze e ombre. Le posizioni si leggono nel disegno.
 */
private class HostedScreenVeil(
  private val shortening: State<Float>,
  private val layer: GraphicsLayer,
) : State<Float> by shortening, () -> Float {
  override fun invoke(): Float = shortening.value

  private var origin by mutableStateOf(Offset.Zero)
  private var band by mutableStateOf<Rect?>(null)

  fun Modifier.hostedOverlay(): Modifier = onGloballyPositioned { origin = it.positionInRoot() }.drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
    val covered = band
    if (covered == null) drawLayer(layer) else {
      clipRect(top = (covered.bottom - origin.y).coerceIn(0f, size.height)) { drawLayer(layer) }
    }
  }

  @Composable
  fun BoxScope.AboveVeil() {
    val row = FluidScreenDefaults.topBarHeight()
    DisposableEffect(this@HostedScreenVeil) { onDispose { band = null } }
    Box(Modifier.matchParentSize().onGloballyPositioned {
      band = Rect(it.positionInRoot(), it.size.toSize())
    }.drawWithContent {
      val target = band ?: return@drawWithContent
      val offset = origin - target.topLeft
      clipRect(top = row.toPx()) {
        translate(offset.x, offset.y) { drawLayer(layer) }
      }
    })
  }
}

private val NoTopBarSplit: () -> GlassScrollEdgeSplit? = { null }
private val NoTopBarShortening: () -> Float = { 0f }

/**
 * R38 · P-77 · L'accorciamento del velo come lo legge lo sfondo della barra, in disegno: senza accorciamento la lambda di
 * serie, la stessa di sempre (la fascia di ripiego allora non aggiunge niente al suo nodo).
 */
@Composable
internal fun rememberFluidTopBarShortening(state: State<Float>?): () -> Float =
  when {
    state == null || state === NoTopVeilShortening -> NoTopBarShortening
    state is HostedScreenVeil -> state
    else -> remember(state) { { state.value } }
  }

/**
 * Il lato della striscia in alto (F2.5): sopra un contenuto scuro, in tema chiaro, la striscia **scurisce** invece di
 * velare verso il bianco (R4 B7, fiducia bassa; `darkContent` di [FluidScrollEdge]).
 *
 * Lo decide la sonda dello sfondo di F2.1 ([glassProbe]) messa sul nodo della striscia, con lo stesso `Backdrop`: legge
 * la pagina sotto tutta la striscia e il suo filtro sceglie il lato con le due soglie e la permanenza. È una scelta di
 * tutta la barra, come in Apple (`f17058` contro `f17132`), non pixel per pixel. Il passaggio si anima in
 * [FluidScrollEdgeShadeMillis]; la prima lettura no, come per il materiale adattivo: una barra
 * che nasce sopra una foto scura non deve prima velarla di bianco.
 *
 * In tema scuro (4.0, G1, rilievi A-R2 e B-R3) la barra decide nello specchio: il lato di riposo è lo scuro (il velo va
 * verso il fondo scuro, il titolo è quello del tema), e sopra un contenuto chiaro che riempie la barra gira verso il
 * chiaro: la striscia vela verso il fondo del tema chiaro ([veil]), il titolo e le azioni prendono l'inchiostro scuro e
 * il tema chiaro, i tasti ospitati girano con lei. Fino a F2.3c sul tema scuro la sonda non si montava: il titolo bianco
 * restava sulla striscia chiara e ogni tasto girava per conto suo. La sonda non si monta solo dove non esiste (sotto
 * Android 13, ma lì non c'è nemmeno la striscia).
 */
@Stable
internal class FluidScrollEdgeShade(
  val modifier: Modifier,
  val darkContent: () -> Float,
  /**
   * La decisione della barra (4.0, F2.3c): un vetro adattivo che gira come un tasto, con la sonda della striscia. La
   * striscia scurisce col suo corpo ([darkContent]), il titolo e le azioni prendono il suo inchiostro ([ink], [fade]) e
   * i tasti della barra sono ospitati da lui ([shared]): una lettura, una decisione, lo stesso istante. Prima la
   * striscia decideva da sé (e scuriva in 800 ms), il titolo cambiava a metà della striscia e ogni tasto decideva con la
   * sua sonda: sul tablet il titolo restava scuro su una striscia già scura per circa 200 ms.
   */
  val host: GlassAdaptiveState? = null,
  /** Il patto dell'inchiostro del titolo e delle azioni, legato a [host]. */
  val ink: GlassInk = NoShadeInk,
  /** Vero se la barra è del tema scuro: il suo lato di riposo è lo scuro e gira verso il chiaro (G1). */
  val darkTheme: Boolean = false,
  /**
   * Il colore verso cui la striscia vela adesso, letto **in disegno**; null = il fondo del tema. Sul tema scuro va dal
   * fondo scuro a quello del tema chiaro col lato della barra (G1); sul tema chiaro è null e la striscia scurisce con
   * [darkContent] come prima.
   */
  val veil: (() -> Color)? = null,
  /** R6-C3c · La sonda della striscia, per chi tiene l'ultima misura di una pagina (`FluidBarShadeMemory`). */
  val probe: dev.antigravity.fluidengine.ui.glass.field.GlassProbeState? = null,
) {
  /** Da che parte sta l'inchiostro della barra: cambia una volta per attraversamento, nel fotogramma trasparente. */
  val inkOnDark: Boolean get() = host?.inkOnDark ?: false

  /** La dissolvenza dell'inchiostro della barra, **in disegno**: uno a riposo, zero quando cambia lato. */
  val fade: () -> Float = host?.let { h -> { h.inkAlpha() } } ?: NoShadeFade

  /** L'ospite dei tasti della barra (vedi [GlassSharedHost]), o null senza decisione. */
  val shared: GlassSharedHost? = host?.let { GlassSharedHost(fade) }
}

private val NoShadeInk = GlassInk()
private val NoShadeFade: () -> Float = { 1f }

internal val NoScrollEdgeShade = FluidScrollEdgeShade(Modifier, { 0f })

/**
 * L'inchiostro di ciò che sta nella barra (il titolo, le azioni) secondo il lato della striscia: [base] sul lato chiaro,
 * bianco quando la striscia scurisce sopra un contenuto scuro ([FluidScrollEdgeShade.darkContent]). Letto in
 * composizione: cambia solo mentre il lato cambia.
 *
 * Non scivola insieme allo sfondo: a metà passaggio sarebbe grigio su grigio (sul Tab S9, a metà degli 800 ms, titolo e
 * icone sparivano). Gira in fretta dove l'inchiostro scuro e il bianco danno lo stesso contrasto
 * ([fluidScrollEdgeInkFraction]), così il contrasto non scende mai a zero.
 */
@Composable
internal fun fluidScrollEdgeInk(base: Color, shade: FluidScrollEdgeShade): Color =
  // F2.3c: dalla decisione della barra, una volta per attraversamento (la dissolvenza la fa chi disegna: [FluidScrollEdgeShade.fade]).
  // G1: sul tema scuro lo specchio: il lato scuro è quello di riposo e l'inchiostro resta quello del tema; quando la
  // barra gira verso il chiaro, l'inchiostro scuro del giro (lo stesso che dà `GlassInkContent` a chi sta dentro).
  when {
    shade.darkTheme -> if (shade.host != null && !shade.inkOnDark) FluidGlassInkOnLight else base
    shade.inkOnDark -> FluidScrollEdgeDarkInk
    else -> base
  }

/**
 * Quanto bianco nell'inchiostro della barra per il lato della striscia [dark] (0 vela, 1 scurisce): zero fino a 0,3,
 * uno da 0,5, smoothstep in mezzo. Il velo chiaro della barra porta lo sfondo a circa 147 livelli e lo scurimento a 72
 * (riquadro blu, Tab S9): inchiostro scuro e bianco hanno lo stesso contrasto verso i 118 livelli, al 40% del passaggio.
 */
internal fun fluidScrollEdgeInkFraction(dark: Float): Float {
  val t = ((dark - 0.3f) / 0.2f).coerceIn(0f, 1f)
  return t * t * (3f - 2f * t)
}

/** L'inchiostro sulla striscia scurita: bianco, come il titolo di Apple su una foto che riempie la barra. */
internal val FluidScrollEdgeDarkInk: Color = Color.White

/**
 * Il lato della striscia della barra in cui sta il contenuto (dal seguito di F2.5): lo forniscono la barra in alto e
 * la barra ancorata, lo leggono le azioni della barra ([FluidBarAction]) per il loro inchiostro di serie. Null fuori
 * da una barra, o dove la striscia non c'è.
 */
internal val LocalFluidScrollEdgeShade: ProvidableCompositionLocal<FluidScrollEdgeShade?> =
  staticCompositionLocalOf { null }

/** [base] secondo il lato della striscia della barra in cui sta il contenuto ([LocalFluidScrollEdgeShade]). */
@Composable
internal fun fluidBarInk(base: Color): Color {
  val shade = LocalFluidScrollEdgeShade.current ?: return base
  return fluidScrollEdgeInk(base, shade)
}

/**
 * Le icone di sistema sopra la barra in alto (4.0, F2.3b): chiare quando la striscia scurisce sopra un contenuto scuro,
 * nello stesso punto in cui il titolo passa al bianco ([fluidScrollEdgeInkFraction] a metà, lato a 0,4). Le governa il
 * tema che possiede la finestra ([LocalFluidStatusBarSide]); senza, o senza la striscia, niente.
 */
@Composable
private fun FluidStatusBarFollowsShade(shade: FluidScrollEdgeShade) {
  if (shade === NoScrollEdgeShade) return
  val statusBar = LocalFluidStatusBarSide.current ?: return
  val front = LocalFluidRouteFront.current
  val owner = remember { Any() }
  LaunchedEffect(statusBar, shade, owner, front) {
    snapshotFlow { front.value to shade.inkOnDark }
      .distinctUntilChanged()
      .collect { (isFront, dark) -> if (isFront) statusBar.claim(owner, dark) else statusBar.release(owner) }
  }
  DisposableEffect(statusBar, owner) { onDispose { statusBar.release(owner) } }
}

/**
 * F7.33f · Dove una pagina che non è una `FluidScreen` (il visore di file) riceve la striscia della sua barra in alto, per
 * farle seguire l'ora e le icone di sistema: la scrive chi disegna la barra, la sua (`FluidPageChromeContent`) o quella
 * dell'host quando legge la registrazione della pagina. Null finché nessuna barra la legge (o fra due pagine).
 */
@Stable
internal class FluidBarShadeSink {
  var shade: FluidScrollEdgeShade? by mutableStateOf(null)

  /**
   * L'ultima decisione per le icone di sistema ([fluidStatusBarLightOver]), tenuta da chi le comanda fra due letture (una
   * striscia nuova, la pagina che passa dietro e torna davanti durante un indietro annullato). Null prima della prima.
   */
  var lastStatusLight: Boolean? = null
}

/** Vedi [FluidBarShadeSink]. Lo fornisce il visore attorno alla sua chrome; null altrove. */
internal val LocalFluidBarShadeSink = staticCompositionLocalOf<FluidBarShadeSink?> { null }

/** F7.33f · Mette [shade] in [sink] finché resta; null non fa niente. */
@Composable
internal fun FluidBarShadePublish(sink: FluidBarShadeSink?, shade: FluidScrollEdgeShade) {
  if (sink == null) return
  DisposableEffect(sink, shade) {
    sink.shade = shade
    onDispose { if (sink.shade === shade) sink.shade = null }
  }
}

/**
 * F7.33f · Le icone di sistema scure (`isAppearanceLightStatusBars`) sopra la barra [shade]: quelle del lato dove sta
 * l'inchiostro della barra, che cambia una volta per giro nel fotogramma in cui il titolo è trasparente (come in
 * [FluidStatusBarFollowsShade]). Null finché la sonda non ha letto, o senza la sonda (sotto Android 13, `Classic`): chi
 * la chiede tiene allora la decisione di prima, o il suo lato di partenza. Letta in un `snapshotFlow`, segue la decisione.
 */
internal fun fluidStatusBarLightOver(shade: FluidScrollEdgeShade?): Boolean? {
  val appearance = shade?.host?.appearance ?: return null
  return if (appearance.isMeasured) !appearance.isDark else null
}

/**
 * R6-C3c · Da dove nasce la decisione della striscia sul fondale di una pagina che la barra ha già letto a riposo: il lato
 * [dark], la media filtrata [luminance] e le statistiche [stats] della sua ultima lettura (vedi `FluidBarShadeMemory` nella barra dell'host).
 */
@Immutable
internal class FluidBarShadeSeed(val dark: Boolean, val luminance: Float, val stats: GlassBackdropStats)

@Composable
internal fun rememberFluidScrollEdgeShade(
  backdrop: GlassBackdropState,
  seed: FluidBarShadeSeed? = null,
  /**
   * R6-C3d · La decisione che questa prende il posto di (quella del fondale di prima): con [seed], la misura della nuova
   * entra da quanta ne mostrava quella (`GlassAdaptiveState.enterFrom`), invece di comparire intera nel fotogramma del
   * cambio. Null, o senza [seed], non fa niente.
   */
  enterFrom: GlassAdaptiveState? = null,
): FluidScrollEdgeShade {
  if (!glassProbeAvailable()) return NoScrollEdgeShade
  val darkTheme = GlassDefaults.isDarkSurface()
  // Sul tema scuro la striscia vela verso il fondo scuro a riposo e verso quello del tema chiaro quando la barra gira.
  val darkVeil = fluidOpaqueThemeBackground(darkSide = darkTheme)
  val lightVeil = fluidOpaqueThemeBackground(darkSide = false, background = Color.Unspecified)
  val probe = rememberGlassProbeState(initialDark = darkTheme)
  // R6-C3c: tornata sul fondale di una pagina già letta, la decisione nasce dalla sua ultima misura, prima di nascere qui
  // sotto (`seedFromProbe`): i tasti ospitati non passano dall'aspetto «senza misura» (il lampo tornando da «Duna»).
  if (seed != null) remember(probe) { probe.restore(android.os.SystemClock.uptimeMillis(), seed.dark, seed.luminance, seed.stats); true }
  // F2.3c: la barra è un vetro che gira, con la legge del giro dei tasti (i tempi sono le sue manopole): il filtro
  // della sonda decide il lato (0,45 e 0,62, la permanenza), la prima lettura decide subito, e striscia, titolo e
  // tasti si muovono da quella decisione.
  val host = rememberGlassAdaptiveState(
    probe = probe,
    role = GlassRole.Floating,
    darkSide = darkTheme,
    inkFollows = true,
    flipAllowed = true,
    large = false,
    seedFromProbe = seed != null,
  )
  // R6-C3d: tornata sul fondale di una pagina, la decisione nasce misurata (R6-C3c), ma i tasti ospitati mostravano fino al
  // fotogramma prima la decisione della transizione: senza misura (la sua sonda non aveva ancora letto) o con la misura che
  // stava entrando. La misura della pagina entra da lì, letta senza osservarla.
  // Solo alla nascita: se la memoria arriva più tardi (`seed` da null a un valore), la decisione mostrata è già questa.
  if (seed != null && enterFrom != null && enterFrom !== host) {
    remember(host) { host.enterFrom(androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { enterFrom.measureShareNow }); true }
  }
  val ink = rememberGlassInk(large = false)
  ink.bind(host, darkSide = darkTheme)
  // F7.33d (D7, D9 e D-3 di Alessio): una barra a cavallo di un confine resta del tema dell'app, anche sopra la superficie
  // nera dei media (il visore delle foto), titolo compreso.
  val stripReading = remember(probe) { FluidScrollEdgeStripReading() }
  stripReading.darkTheme = LocalFluidThemeSides.current?.isDark ?: darkTheme
  probe.group = stripReading
  val probed = backdrop.backdrop
  return remember(probe, host, ink, probed, darkTheme, darkVeil, lightVeil) {
    FluidScrollEdgeShade(
      modifier = Modifier.glassProbe(probed, probe),
      // Sul tema scuro la striscia non scurisce: cambia il colore del velo ([veil]).
      darkContent = if (darkTheme) NoShadeDarkness else { { fluidScrollEdgeShadeOf(host.sideNow) } },
      host = host,
      ink = ink,
      darkTheme = darkTheme,
      veil = if (darkTheme) {
        { fluidScrollEdgeDarkThemeVeil(lightVeil, darkVeil, host.sideNow) }
      } else {
        null
      },
      probe = probe,
    )
  }
}

private val NoShadeDarkness: () -> Float = { 0f }

/**
 * F7.33d · La lettura della striscia della barra in alto prima del filtro della sua sonda (D7, «ci sta una priorità per
 * il tema impostato, sennò il gruppo»; D9, B: il tema dell'app anche nel visore; D-3, B: anche per il titolo). La
 * striscia si legge in tre parti (i tasti a sinistra, il titolo, i tasti a destra), ognuna col suo lato, con le soglie
 * del filtro e la sua isteresi ([fluidGlassGroupSides]). Se le parti non sono d'accordo la barra è **a cavallo** e il
 * filtro riceve il capo del lato del tema dell'app ([darkTheme]), coi suoi tempi: in tema scuro resta scura col titolo
 * bianco, in tema chiaro chiara col titolo scuro. Se sono d'accordo, la luminanza di tutta la striscia, come prima. Fino
 * a F7.33c la barra decideva solo sulla media: sopra la carta da un lato e il legno dall'altro girava quando la carta
 * passava il 60%, e nel visore nero non sapeva del tema chiaro dell'app.
 */
internal class FluidScrollEdgeStripReading : GlassProbeGroupReading {
  /** Il lato del tema dell'app. Scritto in composizione. */
  var darkTheme: Boolean = false

  private var previous: List<Boolean?> = emptyList()

  override fun value(stats: GlassBackdropStats, filter: GlassAdaptiveFilter): Float {
    val cells = stats.cells?.values
    if (cells == null) {
      previous = emptyList()
      return Float.NaN
    }
    val side = kotlin.math.sqrt(cells.size.toFloat()).toInt()
    if (side * side != cells.size || side < FluidScrollEdgeStripParts.size) return Float.NaN
    val sides = fluidGlassGroupSides(
      cells, side, FluidScrollEdgeStripArea, FluidScrollEdgeStripParts,
      previous.takeIf { it.size == FluidScrollEdgeStripParts.size }.orEmpty(), filter.darkBelow, filter.lightAbove,
    )
    previous = sides.sides
    return if (sides.straddles) (if (darkTheme) 0f else 1f) else Float.NaN
  }
}

/** La striscia letta, in frazioni della miniatura della sonda. */
private val FluidScrollEdgeStripArea = Rect(0f, 0f, 1f, 1f)

/** Le tre parti della striscia: i tasti a sinistra, il titolo, i tasti a destra. */
private val FluidScrollEdgeStripParts = listOf(
  Rect(0f, 0f, 1f / 3f, 1f),
  Rect(1f / 3f, 0f, 2f / 3f, 1f),
  Rect(2f / 3f, 0f, 1f, 1f),
)

/**
 * Il velo della striscia sul tema scuro per il lato della barra [side] (il corpo del giro: 1 scuro, 0 chiaro; NaN senza
 * misura = il fondo scuro): dal fondo scuro [dark] a quello del tema chiaro [light]. Pura (G1).
 */
internal fun fluidScrollEdgeDarkThemeVeil(light: Color, dark: Color, side: Float): Color =
  if (side.isFinite()) lerp(light, dark, side.coerceIn(0f, 1f)) else dark

/** Lo scurimento della striscia per il lato della barra [side] (il corpo del giro, 0..1; NaN senza misura = 0). Pura. */
internal fun fluidScrollEdgeShadeOf(side: Float): Float = if (side.isFinite()) side.coerceIn(0f, 1f) else 0f

/**
 * Quanto dura il passaggio della striscia fra velo chiaro e scurimento (dal seguito di F2.5): 800 ms, con una curva
 * simmetrica ([FluidScrollEdgeShadeEasing]). Col tempo del corpo del vetro ([GlassLiquidAdaptiveMillis], 300 ms) sul Tab
 * S9 tutta la barra passava da 147 a 72 livelli in un terzo di secondo (10–90% in circa 140 ms), e si leggeva come un
 * lampo; la striscia è larga quanto lo schermo, il giro di un tasto no.
 */
internal const val FluidScrollEdgeShadeMillis: Int = 800

/** La curva del passaggio: ease-in-out sinusoidale, che non concentra il cambio in testa come `FastOutSlowIn`. */
internal val FluidScrollEdgeShadeEasing: Easing = CubicBezierEasing(0.37f, 0f, 0.63f, 1f)

/** Il lato della striscia per una lettura della sonda: 1 scurisce, 0 vela; null finché non c'è una lettura. */
internal fun fluidScrollEdgeShadeTarget(measured: Boolean, dark: Boolean): Float? = when {
  !measured -> null
  dark -> 1f
  else -> 0f
}

/**
 * Il vetro della barra, da solo (3.0: la barra divisa in vetro, titolo e controlli, perche' l'host
 * delle pagine ne disegna una per tutte). Clip only the sampled material: the title itself is allowed
 * to travel below this drawing region while it is still anchored to the large heading; clipping the
 * whole bar cut the lower half of the glyphs during the first third of the morph.
 *
 * Dalla 4.0 è il **ripiego** del bordo dello scorrimento ([FluidTopBarBackground]): sotto Android 13, con
 * `FluidGlassModel.Classic` e con un compilatore che rifiuta la striscia resta questa, la fascia di sempre.
 */
@Composable
internal fun BoxScope.FluidTopBarGlass(
  backdrop: GlassBackdropState,
  tint: GlassTint,
  intensity: () -> Float,
  exports: GlassBackdropState?,
  shortening: () -> Float = NoTopBarShortening,
) {
  Box(
    modifier = Modifier
      .matchParentSize()
      .then(
        if (shortening === NoTopBarShortening) Modifier
        else Modifier.fluidTopBandShortening(fluidTopChromeInset() + FluidScreenDefaults.ControlRowHeight, shortening),
      )
      .glassSurface(
        state = backdrop,
        tint = tint,
        edge = GlassEdge.None,
        falloff = GlassFalloff.FadeDown,
        intensity = intensity,
        exports = exports,
      ),
  )
}

/**
 * R38 · P-77 · La fascia di ripiego con la coda accorciata ([FluidTopVeilWithIme]). Il nodo resta alto quanto prima, con
 * la sua maschera in proporzione (vetro e tinta pieni fin dentro la coda): la coda si taglia **in coordinate assolute**,
 * con una maschera `DstIn` in un layer fuori schermo, piena fino al bordo basso della riga dei tasti ([rowBottom]) più la
 * coda accorciata meno la sua rampa, e zero alla fine della coda ([fluidTopVeilTail] di [FluidTopBarClassicFadeTail]).
 * La rampa cresce con l'accorciamento fino a [FluidTopVeilImeTail] tasti: dietro la riga dei tasti la maschera è sempre
 * piena, cioè la fascia è quella di serie al pixel. A zero non c'è maschera né layer fuori schermo. Letto al disegno
 * (dalla revisione indipendente: accorciare il nodo faceva salire la dissolvenza della fascia dentro la riga dei tasti).
 */
private fun Modifier.fluidTopBandShortening(rowBottom: Dp, shortening: () -> Float): Modifier = this
  .graphicsLayer {
    compositingStrategy = if (shortening() > 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
  }
  .drawWithContent {
    drawContent()
    val s = shortening()
    if (!(s > 0f)) return@drawWithContent
    val s1 = s.coerceAtMost(1f)
    val end = (rowBottom + fluidTopVeilTail(FluidTopBarClassicFadeTail, s1)).toPx()
    val ramp = (FluidScrollEdgeDefaults.ControlHeight * FluidTopVeilImeTail * s1).toPx()
    val start = end - ramp
    if (end >= size.height && ramp <= 0f) return@drawWithContent
    drawRect(
      brush = Brush.verticalGradient(
        0f to Color.Black,
        1f to Color.Transparent,
        startY = start,
        endY = maxOf(end, start + 0.5f),
      ),
      blendMode = BlendMode.DstIn,
    )
  }

/**
 * La riga dei controlli: sotto la barra di stato, alta 46 dp, toccata riporta in cima. Tap-the-bar-
 * to-scroll-up covers the control row only and is exposed as a named action, never as the anonymous
 * unchecked selection control that `selectable` would create.
 *
 * F8.40 (M-08, Pampa Mail): il bersaglio «Torna all'inizio» e' un **fratello** dei controlli, posato sotto di loro, e
 * non piu' il loro genitore. Da genitore, per TalkBack era un nodo solo che si prendeva il titolo e conteneva i tasti
 * («Torna all'inizio, Posta», con l'indietro e le azioni dentro). Il dito fa quello di prima: un tasto prende il suo
 * tocco, e dove non c'e' un tasto (il titolo agganciato, lo spazio fra i tasti) il tocco arriva al bersaglio sotto.
 */
@Composable
internal fun FluidTopBarRow(
  onTapTitle: (() -> Unit)?,
  modifier: Modifier = Modifier,
  minimumTopInset: Dp = 0.dp,
  searchControls: FluidTopBarControls? = null,
  content: @Composable BoxScope.() -> Unit,
) {
  val statusBar = maxOf(fluidTopChromeInset(), minimumTopInset)
  val interactionSource = remember { MutableInteractionSource() }
  val scrollToTopLabel = LocalFluidLabels.current.scrollToTop
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .height(statusBar + FluidScreenDefaults.ControlRowHeight)
      // A11-E7: un solo gruppo per tutti i tasti, fratello della lista che parte anch'essa da y = 0.
      .semantics {
        isTraversalGroup = true
        traversalIndex = -1f
      },
  ) {
    Spacer(Modifier.height(statusBar))
    Box(
      modifier = modifier
        .fillMaxWidth()
        .height(FluidScreenDefaults.ControlRowHeight),
      contentAlignment = Alignment.Center,
    ) {
      // F6B.8b: la fascia è alta 46 dp come i tasti della barra; il suo bersaglio arriva a 48 uscendo di 1 dp sopra e
      // sotto, come quello dei tasti (la riga e il suo contenuto non si muovono). Composto per primo, sta sotto i
      // controlli: il tocco lo raggiunge solo dove nessun controllo lo prende. Sempre composto, anche senza tocco (la
      // barra ritirata), perche' il contenuto dopo di lui non cambi posto nella composizione.
      Box(
        Modifier
          .matchParentSize()
          .then(
            if (onTapTitle != null) {
              Modifier
                .then(if (searchControls != null) Modifier.fluidScrollToTopSlot(searchControls) else Modifier)
                .fluidTargetOutset(TopBarRowTarget)
                .fillMaxSize()
                .clickable(
                  interactionSource = interactionSource,
                  indication = null,
                  role = Role.Button,
                  onClick = onTapTitle,
                )
                .semantics {
                  contentDescription = scrollToTopLabel
                  traversalIndex = 1f
                }
            } else {
              Modifier
            },
          ),
      )
      content()
    }
  }
}

/** Se c'è una ricerca nella barra, «Torna all'inizio» occupa solo lo spazio libero fra i controlli. */
private fun Modifier.fluidScrollToTopSlot(controls: FluidTopBarControls): Modifier = layout { measurable, constraints ->
  val width = constraints.maxWidth
  val start = controls.startPx.coerceAtMost(width)
  val end = (width - controls.endPx).coerceAtLeast(start)
  val target = measurable.measure(constraints.copy(minWidth = end - start, maxWidth = end - start))
  layout(width, target.height) {
    if (end > start) target.placeRelative(start, 0)
  }
}

/** Il bersaglio della fascia del titolo agganciato (F6B.8b): 1 dp sopra e sotto la riga da 46, fino a 48. */
private val TopBarRowTarget: FluidTargetOutset =
  FluidTargetOutset(vertical = ((FluidTargetMin - FluidScreenDefaults.ControlRowHeight) / 2).coerceAtLeast(0.dp))

/**
 * Quanto occupano i controlli di una barra, in px: il tasto indietro (o il margine) a inizio riga, le azioni
 * a fine riga. Scritto dalla misura dei controlli, letto dal layout del titolo.
 */
@Stable
internal class FluidTopBarControls {
  var startPx by mutableIntStateOf(0)
  var endPx by mutableIntStateOf(0)
}

/**
 * Il margine del titolo agganciato (3.0.1): quello di sempre ([FluidScreenDefaults.CompactTitleInset]) o, se
 * i controlli di un lato sono piu' larghi, quanto loro piu' un respiro, **uguale ai due lati** perche' il
 * titolo resta al centro. Prima il margine era fisso, e con due o tre azioni un titolo lungo correva sotto i
 * tasti invece di finire con i puntini. Letto in layout: misurare i controlli non ricompone il titolo.
 */
private fun Modifier.fluidTopBarTitleInset(controls: FluidTopBarControls?): Modifier = layout { measurable, constraints ->
  val width = constraints.maxWidth
  val gap = FluidTopBarTitleGap.roundToPx()
  val base = FluidScreenDefaults.CompactTitleInset.roundToPx()
  val needed = controls?.let { maxOf(it.startPx, it.endPx) + gap } ?: 0
  val inset = maxOf(base, needed).coerceAtMost(width / 2)
  val natural = if (controls == null || !constraints.hasBoundedWidth) 0 else measurable.maxIntrinsicWidth(constraints.maxHeight)
  if (controls == null || natural <= width - inset * 2) {
    // Ci sta al centro: com'era, uguale ai due lati.
    val placeable = measurable.measure(constraints.offset(horizontal = -inset * 2))
    return@layout layout(width, placeable.height) { placeable.place(inset, 0) }
  }
  // F8.107 (M-110 di Pampa Mail): al centro non ci sta (un campo sempre visibile a fine riga, D-82 di Mail): il titolo si
  // sposta nello spazio libero fra i controlli, il più vicino possibile al centro, come il titolo della barra di iOS.
  // Si tronca solo se non ci sta nemmeno lì. Il posto del titolo agganciato è l'ancora del morph, che si misura da qui.
  val edge = FluidMetrics.ScreenEdgeMargin.roundToPx()
  val start = maxOf(controls.startPx, edge) + gap
  val end = maxOf(controls.endPx, edge) + gap
  val slot = natural.coerceAtMost((width - start - end).coerceAtLeast(0))
  val left = fluidTopBarTitleLeft(width, slot, start, end)
  val placeable = measurable.measure(constraints.copy(minWidth = slot, maxWidth = slot))
  layout(width, placeable.height) { placeable.placeRelative(left, 0) }
}

/**
 * F8.107 · Dove comincia (dal bordo d'inizio) un titolo agganciato largo [slot] che al centro di una riga larga [width] non
 * ci sta: centrato se può, altrimenti spinto verso il bordo d'inizio fino a [start], senza passare [end] dal bordo di fine.
 * Pura.
 */
internal fun fluidTopBarTitleLeft(width: Int, slot: Int, start: Int, end: Int): Int =
  ((width - slot) / 2).coerceAtMost(width - end - slot).coerceAtLeast(start)

/** Il respiro fra il titolo agganciato e il controllo piu' vicino. */
internal val FluidTopBarTitleGap = 8.dp

/** R38 · CV-04 · Il titolo grande è passato nella barra: da qui il titolo agganciato c'è per il campo di ricerca (0,5, come il selettore del titolo). */
private const val FluidSearchTitleDockedOn: Float = 0.5f

/** R38 · CV-04 · Il titolo agganciato si stacca (il titolo grande torna) sotto 0,4: l'isteresi tiene il campo fermo col dito fermo a metà. */
private const val FluidSearchTitleDockedOff: Float = 0.4f

/**
 * R38 · CV-04 · Se il titolo agganciato è nella barra, per il campo di ricerca: si aggancia a [FluidSearchTitleDockedOn] (0,5) e
 * si stacca a [FluidSearchTitleDockedOff] (0,4), così col dito fermo a metà del passaggio il campo non va avanti e indietro.
 * [wasDocked] è la risposta di prima. Pura.
 */
internal fun fluidSearchTitleDocked(progress: Float, wasDocked: Boolean): Boolean =
  if (wasDocked) progress >= FluidSearchTitleDockedOff else progress >= FluidSearchTitleDockedOn

/**
 * Le azioni di una barra, a destra: [FluidMetrics.GlassSpacing] (8 dp) fra un vetro e l'altro, cioe' 4 dp fra i
 * riquadri da 48 ([FluidBarActionGap]). Fino alla 3.x erano 2 dp fra i riquadri, 6 fra i vetri.
 */
@Composable
internal fun FluidTopBarActions(
  actions: @Composable RowScope.() -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier,
    horizontalArrangement = Arrangement.spacedBy(FluidBarActionGap),
    verticalAlignment = Alignment.CenterVertically,
    content = actions,
  )
}

/**
 * La riga della barra **dichiarata** (F4A.2): il titolo nel suo modo, il sottotitolo sotto il titolo agganciato e i
 * gruppi sul piano flottante ([FluidToolbarBar]). Gli inset del titolo li dà la misura d'**arrivo** dei gruppi
 * ([FluidToolbarExtent]), non il vetro in volo: mentre un gruppo cambia larghezza il titolo non balla. Un elemento al
 * centro (`Principal`) prende il posto del titolo, come in SwiftUI.
 */
@Composable
private fun BoxScope.FluidToolbarTopRow(
  bar: FluidToolbarBar,
  toolbar: FluidToolbarDeclaration,
  title: String,
  subtitle: String?,
  collapseProgress: State<Float>,
  activeFacet: State<String?>,
  morphState: FluidTitleMorphState?,
  compactStyle: TextStyle,
  contentTranslation: () -> Float,
  fontScale: Float,
  reducedMotion: Boolean,
  controls: FluidTopBarControls,
  fade: () -> Float,
  selector: FluidTitleSelectorState? = null,
) {
  val namesTitle = toolbar.titleMode != FluidToolbarTitleMode.None
  // F6B.11: la copia agganciata del titolo-selettore risponde quando è agganciata (col titolo grande in vista apre lui).
  val docked by remember(collapseProgress, toolbar.titleMode) {
    derivedStateOf { toolbar.titleMode != FluidToolbarTitleMode.Large || collapseProgress.value >= 0.5f }
  }
  val showsTitle = namesTitle && !toolbar.hasPrincipal
  // F6B.1: quando il centro si occupa (il conteggio di una selezione) il titolo agganciato esce sfocandosi invece di
  // sparire in un fotogramma, e torna allo stesso modo; resta composto finché non è uscito del tutto.
  val handoff = rememberFluidTitleHandoff(hidden = !showsTitle)
  val titleGone by remember(handoff) { derivedStateOf { handoff.value >= 1f } }
  // F6B.10, terzo giro: mentre cede il posto (o lo riprende) il titolo sta sopra i vetri della barra: vedi
  // [rememberFluidTitleAboveBar]. A riposo non cambia niente.
  val handingOff = rememberFluidTitleAboveBar(handoff, hidden = !showsTitle)
  if (namesTitle && (showsTitle || !titleGone)) {
    Box(Modifier.matchParentSize().zIndex(if (handingOff) 1f else 0f).graphicsLayer {
      alpha = fade()
      // F8.73 (M-87 di Pampa Mail): finché questa copia è il titolo grande (trasformata sulla sua ancora, non ancora
      // agganciata) non esce sfocandosi e non rientra: quando il centro si occupa il titolo grande lo disegna la sua copia
      // nella lista (`FluidLargeTitle.standsAlone`) e questa si toglie nello stesso fotogramma, al ritorno si rimette.
      // Le due copie stanno sullo stesso punto: il titolo grande resta fermo. Agganciata, lo scambio di F6B.1 com'era.
      if (morphState != null && collapseProgress.value < 1f) {
        if (!showsTitle) alpha = 0f
      } else {
        fluidTitleHandoffLayer(handoff.value, if (compactStyle.fontSize.isSpecified) compactStyle.fontSize.toPx() else 0f)
      }
    }) {
      val inlineEnhanced = toolbar.titleMode == FluidToolbarTitleMode.Inline &&
        ((toolbar.inlineSubtitle && subtitle != null) || toolbar.titleIcon != null)
      if (inlineEnhanced) {
        FluidInlineBarTitle(
          title = title,
          subtitle = subtitle.takeIf { toolbar.inlineSubtitle },
          icon = toolbar.titleIcon,
          compactStyle = compactStyle,
          fontScale = fontScale,
          controls = controls,
          reducedMotion = reducedMotion,
          selector = selector,
          selectorEnabled = docked,
        )
      } else {
        // Col sottotitolo il titolo agganciato sale: l'ancora del morph si misura dal posto, che sale con lui.
        Box(Modifier.fillMaxSize().padding(bottom = if (subtitle != null) FluidToolbarSubtitleLift else 0.dp)) {
          FluidTopBarTitle(
            title = title,
            collapseProgress = collapseProgress,
            activeFacet = activeFacet,
            morphState = morphState,
            compactStyle = compactStyle,
            contentTranslation = contentTranslation,
            fontScale = fontScale,
            reducedMotion = reducedMotion,
            controls = controls,
            selector = selector,
            selectorEnabled = docked,
          )
        }
        if (subtitle != null) {
          Box(
            Modifier
              .align(Alignment.BottomCenter)
              .fluidTopBarTitleInset(controls)
              .fillMaxWidth()
              .graphicsLayer { alpha = smoothStep(collapseProgress.value.coerceIn(0f, 1f)) },
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = subtitle,
              style = MaterialTheme.typography.bodySmall,
              color = LocalContentColor.current.copy(alpha = FluidToolbarSubtitleInk),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
  FluidToolbarBar(
    declaration = toolbar,
    bar = bar,
    title = title.takeIf { showsTitle },
    onExtent = { extent ->
      controls.startPx = extent.startPx
      controls.endPx = extent.endPx
    },
  )
}

/** Quanto sale il titolo agganciato quando sotto di lui c'è il sottotitolo. */
private val FluidToolbarSubtitleLift = 16.dp

/** L'inchiostro del sottotitolo agganciato: quello della barra, attenuato come un'etichetta secondaria. */
private const val FluidToolbarSubtitleInk = 0.6f

/** R38 · P-82 · Spazio fra l'icona piccola opzionale e il titolo in linea. */
private val FluidInlineTitleIconGap = 5.dp

/** R38 · P-82 · Lato massimo dello slot piccolo dell'icona accanto al titolo in linea. */
private val FluidInlineTitleIconMax = 18.dp

/**
 * R38 · P-82 · Adatta titolo e sottotitolo in linea perché stiano insieme dentro la riga della barra ([rowDp],
 * 46 dp) su una riga ciascuno senza tagli né sovrapposizioni, anche a `fontScale = 2.0` e in arabo RTL. Quando la
 * somma delle altezze naturali entra già nella riga, i due stili restano invariati. Pura.
 */
internal fun fluidInlineTitleWithSubtitleStyles(
  compactStyle: TextStyle,
  subtitleStyle: TextStyle,
  fontScale: Float,
  rowDp: Float = FluidScreenDefaults.ControlRowHeight.value,
): Pair<TextStyle, TextStyle> {
  val scale = fontScale.coerceAtLeast(1f)
  val titleSizeSp = if (compactStyle.fontSize.isSpecified) compactStyle.fontSize.value else 20f
  val titleLineSp = if (compactStyle.lineHeight.isSpecified) compactStyle.lineHeight.value else titleSizeSp * 1.2f
  val subSizeSp = if (subtitleStyle.fontSize.isSpecified) subtitleStyle.fontSize.value else 12f
  val subLineSp = if (subtitleStyle.lineHeight.isSpecified) subtitleStyle.lineHeight.value else subSizeSp * 1.33f
  val fitsLimitDp = (rowDp - 2f).coerceAtLeast(24f)
  val neededDp = (titleLineSp + subLineSp) * scale
  if (neededDp <= fitsLimitDp || neededDp <= 0f) return compactStyle to subtitleStyle
  val targetDp = (rowDp - 6f).coerceAtLeast(24f)
  val factor = (targetDp / neededDp).coerceIn(0.42f, 1f)
  return compactStyle.copy(
    fontSize = (titleSizeSp * factor).sp,
    lineHeight = (titleLineSp * factor).sp,
  ) to subtitleStyle.copy(
    fontSize = (subSizeSp * factor).sp,
    lineHeight = (subLineSp * factor).sp,
  )
}

/**
 * R38 · P-82 · Titolo in linea con sottotitolo sempre visibile su una riga (e opzionale icona piccola accanto al titolo,
 * es. segno del ramo): centrato nella riga della barra con semantica unita (`mergeDescendants = true` + `heading()`),
 * così TalkBack legge titolo e sottotitolo insieme.
 */
@Composable
internal fun FluidInlineBarTitle(
  title: String,
  subtitle: String?,
  icon: (@Composable () -> Unit)?,
  compactStyle: TextStyle,
  fontScale: Float,
  controls: FluidTopBarControls?,
  motion: FluidBarTitleMotion? = null,
  reducedMotion: Boolean = false,
  selector: FluidTitleSelectorState? = null,
  selectorEnabled: Boolean = true,
) {
  val hasSubtitle = !subtitle.isNullOrBlank()
  val baseSubtitleStyle = MaterialTheme.typography.bodySmall
  val (titleStyle, subtitleStyle) = if (hasSubtitle) {
    fluidInlineTitleWithSubtitleStyles(compactStyle, baseSubtitleStyle, fontScale)
  } else {
    compactStyle to baseSubtitleStyle
  }
  val selectorReserve = if (selector != null) fluidTitleSelectorReserve(titleStyle) else 0.dp
  val compactLayout = remember { arrayOfNulls<TextLayoutResult>(1) }
  val compactFontPx = with(LocalDensity.current) { if (titleStyle.fontSize.isSpecified) titleStyle.fontSize.toPx() else 0f }
  val ellipsisPx = if (selector != null) rememberFluidTitleEllipsisWidth(titleStyle) else 0f
  val readable = remember { mutableStateOf(true) }
  val hidden = selector != null && !readable.value
  val stationaryChromeAlpha = if (reducedMotion && motion != null) {
    animateFloatAsState(
      targetValue = motion.chromeAlpha(),
      animationSpec = FluidMotion.crossFade(),
      label = "inline title crossfade",
    )
  } else null

  Box(
    modifier = Modifier
      .fillMaxSize()
      .fluidTopBarTitleInset(controls)
      .fluidToolbarMinimizeLayer()
      .then(
        if (motion == null) {
          Modifier
        } else {
          Modifier.graphicsLayer {
            translationX = if (reducedMotion) 0f else motion.chromeX()
            alpha = stationaryChromeAlpha?.value ?: motion.chromeAlpha()
          }
        },
      ),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier = Modifier
        // R38 · P-82 (R-5): con selettore (`menu`/`panel`) il bersaglio minimo da 48 dp sta sull'intera colonna
        // titolo+sottotitolo, mai sul solo `Text(title)` dentro la colonna (che schiacciava il sottotitolo a 0x0).
        .fluidTitleSelectorTarget(
          selector,
          FluidTitleSpot.Docked,
          { compactLayout[0] },
          compactFontPx,
          selectorEnabled && !hidden,
          nameless = title.isBlank() && !hasSubtitle,
        )
        .then(if (selector != null) Modifier.minimumInteractiveComponentSize() else Modifier)
        // Senza titolo, sottotitolo né segno non c'è niente da leggere. Il solo segno resta un'intestazione: il suo nome
        // lo dà l'app.
        .semantics(mergeDescendants = true) { if (title.isNotBlank() || hasSubtitle || icon != null) heading() }
        .graphicsLayer {
          if (selector != null && !readable.value) alpha = 0f
        },
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FluidInlineTitleIconGap),
      ) {
        if (icon != null) {
          Box(
            modifier = Modifier.sizeIn(maxWidth = FluidInlineTitleIconMax, maxHeight = FluidInlineTitleIconMax),
            contentAlignment = Alignment.Center,
          ) {
            icon()
          }
        }
        Text(
          text = title,
          modifier = Modifier
            .weight(1f, fill = false)
            .then(if (selector != null) Modifier.padding(horizontal = selectorReserve) else Modifier)
            .fluidTitleSelectorDisc(selector, FluidTitleSpot.Docked, { compactLayout[0] }, compactFontPx),
          style = titleStyle,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          onTextLayout = { result ->
            compactLayout[0] = result
            val now = selector == null || fluidTitleSelectorReadable(result, ellipsisPx, compactFontPx)
            if (readable.value != now) readable.value = now
          },
        )
      }
      if (hasSubtitle) {
        Text(
          text = subtitle!!,
          style = subtitleStyle,
          color = LocalContentColor.current.copy(alpha = FluidToolbarSubtitleInk),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

/**
 * R38 · MG-19 · Traslazione orizzontale, ascissa del perno (nelle coordinate della schermata) e origine di scala del
 * titolo che si trasforma da grande a compatto. In LTR aggancia il bordo sinistro (`0f, 0f`); in RTL aggancia il bordo
 * destro di inizio testo (`1f, 0f`), così in `ar-SA` il titolo grande parte dal bordo destro e scorre verso il centro
 * senza salti anche con pulsanti asimmetrici. Pura.
 */
internal data class FluidTitleMorphHorizontal(
  val translationX: Float,
  val pivotScreenX: Float,
  val origin: TransformOrigin,
)

internal fun fluidTitleMorphHorizontal(
  isRtl: Boolean,
  expandedStartPaddingPx: Float,
  screenWidthPx: Float,
  compactLeftPx: Float,
  compactWidthPx: Float,
  eased: Float,
): FluidTitleMorphHorizontal = if (isRtl) {
  val expandedRight = screenWidthPx - expandedStartPaddingPx
  val compactRight = compactLeftPx + compactWidthPx
  val desiredRight = lerp(expandedRight, compactRight, eased)
  FluidTitleMorphHorizontal(
    translationX = desiredRight - compactRight,
    pivotScreenX = compactRight,
    origin = TransformOrigin(1f, 0f),
  )
} else {
  val desiredLeft = lerp(expandedStartPaddingPx, compactLeftPx, eased)
  FluidTitleMorphHorizontal(
    translationX = desiredLeft - compactLeftPx,
    pivotScreenX = compactLeftPx,
    origin = TransformOrigin(0f, 0f),
  )
}

/**
 * Come si muove il titolo di una pagina mentre l'host delle pagine la cambia (3.0), letto in disegno.
 *
 * Il titolo grande e' **contenuto**: finche' non e' agganciato viaggia con la sua pagina
 * ([pageX], [pageScale] attorno a [pageCenter]). Agganciato e' **chrome**: sta nella barra e fa il
 * passo laterale e la dissolvenza del cambio di titolo ([chromeX], [chromeAlpha]). In mezzo, lerp
 * con lo stesso smoothstep del morph.
 */
internal class FluidBarTitleMotion(
  val pageX: () -> Float,
  val pageScale: () -> Float,
  val pageCenter: () -> Offset,
  val chromeX: () -> Float,
  val chromeAlpha: () -> Float,
  /** Lo spostamento verticale della pagina: zero sempre, tranne una pagina che si apre o torna con lo zoom (F5B.3). */
  val pageY: () -> Float = { 0f },
)

/** Il titolo piccolo della barra, per le prove: da agganciato è un'intestazione come quello grande. */
internal const val FluidDockedTitleTag = "fluid-titolo:agganciato"

/**
 * Il titolo della barra: quello agganciato e, mentre si trasforma, la copia che fa il titolo grande.
 * [morphState] null: una barra senza titolo grande (`FluidPageChrome`), il titolo e' solo quello
 * agganciato.
 */
@Composable
internal fun FluidTopBarTitle(
  title: String,
  collapseProgress: State<Float>,
  activeFacet: State<String?>,
  morphState: FluidTitleMorphState?,
  compactStyle: TextStyle,
  contentTranslation: () -> Float,
  fontScale: Float,
  reducedMotion: Boolean,
  motion: FluidBarTitleMotion? = null,
  /** Quanto occupano i controlli della barra ai due lati: il titolo agganciato si ferma prima (3.0.1). */
  controls: FluidTopBarControls? = null,
  /** Il titolo che diventa selettore (F6B.11): il disco con la freccia, il tocco che apre, lo spazio del disco. */
  selector: FluidTitleSelectorState? = null,
  /** Se la copia agganciata risponde al tocco (col titolo grande in vista apre lui). */
  selectorEnabled: Boolean = true,
) {
  val selectorReserve = if (selector != null) fluidTitleSelectorReserve(compactStyle) else 0.dp
  val compactLayout = remember { arrayOfNulls<TextLayoutResult>(1) }
  val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val compactFontPx = with(LocalDensity.current) { if (compactStyle.fontSize.isSpecified) compactStyle.fontSize.toPx() else 0f }
  // F8.103 (M-105 di Pampa Mail): il titolo-selettore agganciato si vede solo se mostra almeno una lettera («P…⌄»); più
  // stretto (solo «…», o niente) non si vedono né la scritta né il disco. Scritto dall'impaginazione, letto dal layer. Vale
  // solo col selettore: la barra dell'host tiene lo stesso titolo fra le pagine, e una pagina senza selettore (la Chat dopo
  // la Posta stretta) non eredita un «illeggibile» che non la riguarda.
  val ellipsisPx = if (selector != null) rememberFluidTitleEllipsisWidth(compactStyle) else 0f
  val readable = remember { mutableStateOf(true) }
  val hidden = selector != null && !readable.value
  Box(
    modifier = Modifier
      .fillMaxSize()
      .fluidTopBarTitleInset(controls)
      .fluidToolbarMinimizeLayer()
      .then(
        if (morphState != null) Modifier.onGloballyPositioned(morphState::onCompactSlotPositioned) else Modifier,
      ),
    contentAlignment = Alignment.Center,
  ) {
    // One wheel, not two labels taking turns: the title rides up and out as the fact rides in,
    // so the bar always looks like a single surface showing successive things.
    val facetVisibility = animateFloatAsState(
      targetValue = if (activeFacet.value != null) 1f else 0f,
      animationSpec = if (reducedMotion) snap() else FluidMotion.crossFade(220),
      label = "title facet handoff",
    )
    val stationaryChromeAlpha = if (reducedMotion && motion != null) {
      animateFloatAsState(
        targetValue = motion.chromeAlpha(),
        animationSpec = FluidMotion.crossFade(),
        label = "docked title crossfade",
      )
    } else null
    Text(
      text = title,
      modifier = Modifier
        .fluidTitleSelectorTarget(selector, FluidTitleSpot.Docked, { compactLayout[0] }, compactFontPx,
          selectorEnabled && !hidden, nameless = title.isBlank())
        // F6B.11: il bersaglio comprende il disco, che sta dopo la scritta; lo spazio è sui due lati, così la scritta resta
        // centrata e la trasformazione del titolo grande in quello agganciato non si sposta. La misura minima va prima
        // dello spazio: un `padding` fra lei e il bersaglio rileggerebbe l'altezza già stretta dalla riga della barra (46 dp)
        // e il bersaglio non arriverebbe a 48.
        .then(if (selector != null) Modifier.minimumInteractiveComponentSize().padding(horizontal = selectorReserve) else Modifier)
        .graphicsLayer {
        // F8.103: niente lettera, niente titolo (il disco sta in questo layer, e sparisce con lui).
        if (selector != null && !readable.value) {
          alpha = 0f
          return@graphicsLayer
        }
        val progress = collapseProgress.value.coerceIn(0f, 1f)
        val morphing = morphState != null && shouldMorphTitle(
          fontScale = fontScale,
          expandedLineCount = morphState.expandedLineCount,
          reducedMotion = reducedMotion,
        ) && !morphState.compactHasVisualOverflow && morphState.isMeasured
        val facetHandoff = facetVisibility.value
        alpha = compactTitleAlpha(
          progress = progress,
          morphing = morphing,
          reducedMotion = reducedMotion,
        ) * (1f - facetHandoff)
        val facetShiftPx = if (reducedMotion) 0f else -compactStyle.fontSize.toPx() * TitleFacetShiftFraction * facetHandoff
        if (!morphing) {
          transformOrigin = TransformOrigin.Center
          scaleX = 1f
          scaleY = 1f
          translationX = 0f
          translationY = facetShiftPx
          if (motion != null) {
            val blend = smoothStep(progress)
            translationX = lerp(motion.pageX(), if (reducedMotion) 0f else motion.chromeX(), blend)
            alpha *= lerp(1f, stationaryChromeAlpha?.value ?: motion.chromeAlpha(), blend)
          }
          return@graphicsLayer
        }

        val travel = morphState.travelPx
        val compactLeft = morphState.compactLeftInScreen
        val compactBaseline = morphState.compactBaselineInScreen
        val localBaseline = morphState.compactLocalBaseline

        // Size and horizontal glide are eased; the vertical position is not. Tying the
        // baseline directly to the scroll is what keeps the title welded to the content it
        // belongs to — an eased vertical would visibly lag the list it is sitting in.
        val eased = smoothStep(progress)
        var scale = lerp(1f / CompactTitleScale, 1f, eased)
        val horizontal = fluidTitleMorphHorizontal(
          isRtl = isRtl,
          expandedStartPaddingPx = morphState.expandedLeftInScreen,
          screenWidthPx = morphState.screenWidthInScreen,
          compactLeftPx = compactLeft,
          compactWidthPx = morphState.compactWidthInScreen,
          eased = eased,
        )
        // Never above the docked position: the title is content, and content is allowed to
        // ride an elastic edge, but nothing is allowed to ride it into the status bar.
        val desiredBaseline = (
          compactBaseline + travel * (1f - progress) + contentTranslation() * (1f - eased)
          ).coerceAtLeast(compactBaseline)

        var tx = horizontal.translationX
        var ty = desiredBaseline - compactBaseline + localBaseline * (1f - scale) + facetShiftPx
        if (motion != null) {
          // La pagina si muove sotto la barra: il titolo grande e' suo e la segue (scala attorno
          // al centro della pagina compresa), quello agganciato e' della barra e fa il passo suo.
          val pageScale = lerp(motion.pageScale(), 1f, eased)
          if (pageScale != 1f) {
            val center = motion.pageCenter()
            val originX = horizontal.pivotScreenX
            val originY = compactBaseline - localBaseline
            tx = center.x + pageScale * (originX + tx - center.x) - originX
            ty = center.y + pageScale * (originY + ty - center.y) - originY
            scale *= pageScale
          }
          tx += lerp(motion.pageX(), motion.chromeX(), eased)
          ty += motion.pageY() * (1f - eased)
          alpha *= lerp(1f, motion.chromeAlpha(), eased)
        }

        transformOrigin = horizontal.origin
        scaleX = scale
        scaleY = scale
        translationX = tx
        translationY = ty
      }.fluidTitleSelectorDisc(selector, FluidTitleSpot.Docked, { compactLayout[0] }, compactFontPx)
        // A11-E7: quando il titolo grande lascia la lista, la sua copia agganciata diventa l'intestazione. Dopo la
        // trasformazione, non prima: il nodo è uno, quello del testo, e il suo riquadro è quello della scritta che si vede.
        .semantics {
          testTag = FluidDockedTitleTag
          // Una barra senza titolo (la scheda di un file sconosciuto) non ha un'intestazione vuota da far incontrare. Il
          // selettore senza testo resta un tasto, col nome che gli dà [fluidTitleSelectorTarget].
          val named = title.isNotBlank()
          if (collapseProgress.value < 0.5f || hidden || !named && selector == null) hideFromAccessibility()
          else if (named) heading()
        },
      style = compactStyle,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      onTextLayout = { result ->
        morphState?.onCompactTextLayout(result)
        compactLayout[0] = result
        val now = selector == null || fluidTitleSelectorReadable(result, ellipsisPx, compactFontPx)
        if (readable.value != now) readable.value = now
      },
    )
    Box(
      modifier = if (motion == null) {
        Modifier
      } else {
        Modifier.graphicsLayer {
          translationX = if (reducedMotion) 0f else motion.chromeX()
          alpha = stationaryChromeAlpha?.value ?: motion.chromeAlpha()
        }
      },
    ) {
      FluidTitleFacet(
        facet = activeFacet.value,
        style = compactStyle,
        reducedMotion = reducedMotion,
      )
    }
  }
}

/** The fact currently riding in the bar, arriving from below as the previous one leaves upwards. */
@Composable
private fun FluidTitleFacet(
  facet: String?,
  style: TextStyle,
  reducedMotion: Boolean,
) {
  AnimatedContent(
    targetState = facet,
    transitionSpec = {
      if (reducedMotion) {
        fadeIn(snap()).togetherWith(fadeOut(snap()))
      } else {
        (
          slideInVertically { height -> (height * TitleFacetShiftFraction).toInt() } +
            fadeIn(FluidMotion.fadeIn(200))
          ).togetherWith(
          slideOutVertically { height -> -(height * TitleFacetShiftFraction).toInt() } +
            fadeOut(FluidMotion.fadeOut(150)),
        )
      }
    },
    label = "title facet",
  ) { value ->
    if (value == null) {
      Spacer(Modifier.height(0.dp))
    } else {
      Text(
        text = value,
        style = style,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
      )
    }
  }
}

/**
 * Il tasto indietro di una barra. Dalla 4.0 (R6, piano «iOS in Android» F1A.11): il vetro sta a 16 dp dal bordo
 * ([FluidBarEdgeInset]; era a 8), la freccia e' `arrow_back_ios_new` del set dell'engine, che a differenza della
 * `ArrowBackIos` di Material e' centrata nel suo riquadro come il chevron di Apple, a 24 dp (era 20), e
 * nell'inchiostro del testo invece che nell'accento ([fluidChromeInk]). Si gira da sola da destra a sinistra.
 */
@Composable
internal fun FluidBackButton(onBack: () -> Unit) {
  val backLabel = LocalFluidLabels.current.back
  // Come `FluidGlassIconButton`, col nome sul tasto.
  FluidGlassIconButtonCore(
    onClick = onBack,
    modifier = Modifier.padding(start = FluidBarEdgeInset),
    backdrop = currentGlassBackdrop(),
    enabled = true,
    selected = false,
    shape = FluidCapsuleShape,
    onLongClick = null,
    // I tasti della barra di sempre non seguono la taglia ne' lo stile d'ambiente (F6.4): come quelli con un menu.
    size = FluidGlassSize.Regular,
    haptic = FluidHapticEvent.Tap,
    longClickHaptic = FluidHapticEvent.GestureStart,
    press = rememberFluidPressState(FluidPressFeedback.ExpandRound),
    style = FluidGlassButtonStyle.Glass,
    // F8.48 (M-56, Pampa Mail): il nome sta sul nodo che si tocca, che è una foglia. Col nome sul glifo l'albero
    // dell'accessibilità aveva un pulsante senza nome e, dentro, un'etichetta «Indietro» che non si tocca: `agent-device`
    // lo dava come «pulsante senza nome accanto a Indietro» (TalkBack lo ricomponeva dai figli).
    accessibleName = backLabel,
  ) {
    FluidIcon(
      imageVector = FluidIcons.ArrowBackIosNew,
      contentDescription = null,
      tint = fluidChromeInk(),
      size = FluidMetrics.BackIconSize,
    )
  }
}

/**
 * An action in the top bar. It is a draw-only lens over the bar's shared backdrop, so every action
 * gets a physical rim without paying for another blur pass.
 */
@Composable
fun FluidBarAction(
  icon: ImageVector,
  contentDescription: String?,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  /**
   * Actions raised by holding the button, in a menu the button **becomes**.
   *
   * A bar has room for two or three lenses, and the app rarely has only two or three verbs — the
   * rest used to simply not exist. Held, the button steps aside and its own rectangle unfolds into
   * the menu, exactly the way [FluidGlassMenuButton] does; tapped, it stays the one-verb control it
   * always was, so nothing is taken away from the person who never discovers the menu.
   */
  actions: (() -> List<FluidContextAction>)? = null,
  /**
   * Quale gesto apre il menu di [actions]: di serie il tenuto premuto, e il tocco resta [onClick]. Con
   * [FluidMenuOpensOn.Tap] il tocco apre il menu e [onClick] non viene chiamato — per l'azione il cui
   * unico mestiere e' il menu (i tre puntini, "Ordina"). Il tenuto premuto apre in tutti e due i casi,
   * ed e' lui che porta il dito sul menu. Dalla 3.0.
   */
  opensOn: FluidMenuOpensOn = FluidMenuOpensOn.LongPress,
  /**
   * Il colore dell'icona. Di serie (`Color.Unspecified`) l'inchiostro del testo del tema, nero sul chiaro e bianco
   * sullo scuro, come le icone delle barre di Apple: fino alla 3.x era l'accento, e R6 ha misurato che un'icona
   * nell'accento su un vetro della stessa famiglia fa un terzo del contrasto (3,5-6,7:1 contro 15-17:1) e sembra
   * piu' sottile di quello che e'. Un tasto colorato resta possibile e non e' di serie: l'accento sull'azione
   * principale (`MaterialTheme.colorScheme.primary`), `error` su quella distruttiva. Dalla 4.0.
   */
  tint: Color = Color.Unspecified,
) {
  // Dal seguito di F2.5 l'inchiostro di serie segue il lato della striscia della barra, come il titolo: dove la barra
  // scurisce sopra un contenuto scuro l'icona diventa chiara (Apple, `f17140`). Un `tint` dell'app resta suo.
  val iconTint = if (tint != Color.Unspecified) tint else fluidBarInk(fluidChromeInk())
  FluidBarActionImpl(
    contentDescription = contentDescription,
    onClick = onClick,
    modifier = modifier,
    enabled = enabled,
    actions = actions,
    opensOn = opensOn,
    // 26 dp dalla 4.0 (era 22): 0,6 del vetro, la proporzione delle icone di Apple (R6). Scritta e non presa dal
    // tasto perche' la faccia del menu la disegna l'host, fuori dal tasto.
    buttonFace = {
      FluidIcon(
        imageVector = icon,
        // Il nome lo porta il tasto (F8.48): vedi `FluidBarActionImpl`.
        contentDescription = null,
        tint = iconTint,
        size = FluidMetrics.BarIconSize,
      )
    },
    menuFace = { FluidIcon(imageVector = icon, contentDescription = null, tint = iconTint, size = FluidMetrics.BarIconSize) },
  )
}

/** Le misure delle azioni della barra con un contenuto proprio ([FluidBarAction] con `content`). */
object FluidBarActionDefaults {
  /**
   * Il lato di un avatar (o di un'immagine tonda) dentro la lente di una [FluidBarAction]: 32 dp in una lente da
   * 46. I 7 dp di vetro per lato conservano un orlo visibile attorno alla foto.
   */
  val ContentSize: Dp = 32.dp
}

/**
 * Un'azione della barra con un **contenuto tuo** al posto dell'icona: l'avatar dell'utente, un mosaico
 * di account, una foto. E' la stessa lente di vetro, la stessa pressione e lo stesso menu dell'overload
 * con l'icona, e per il menu la stessa regola: se passi [actions], tenendo premuto (o toccando, con
 * [FluidMenuOpensOn.Tap]) il tasto **diventa** il menu, e il menu si richiude nel tasto.
 *
 * Il caso per cui esiste: l'avatar in alto a destra che apre il menu degli account. Per quel menu:
 * [content] e' disegnato **due volte** — nel tasto, e come faccia del tasto mentre il menu si apre e si
 * chiude (l'host lo porta lungo il primo tratto del viaggio) — quindi deve essere **solo disegno**: un
 * [FluidAvatar], un mosaico, un'immagine gia' decodificata, e nessun effetto collaterale (niente
 * `LaunchedEffect` che carica, niente stato catturato che cambi mentre il menu e' aperto).
 *
 * Misure: la lente e' quella di un tasto della barra, 46 dp, e il contenuto sta dentro con un orlo
 * di vetro attorno; [FluidBarActionDefaults.ContentSize] e' il lato giusto per un avatar. Il bersaglio
 * resta 48 dp.
 *
 * **TalkBack: il nome e' [contentDescription].** Il contenuto va **muto** (un [FluidAvatar] senza
 * `contentDescription`): il nome del tasto e' questo parametro, e un avatar che dicesse il suo nome
 * accanto produrrebbe «Alessio Pampaloni, Account, pulsante». Senza [contentDescription] il tasto non ha
 * nome, e va bene solo se e' il contenuto a darlo.
 *
 * @param content il disegno dentro la lente.
 */
@Composable
fun FluidBarAction(
  contentDescription: String?,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  actions: (() -> List<FluidContextAction>)? = null,
  opensOn: FluidMenuOpensOn = FluidMenuOpensOn.LongPress,
  content: @Composable () -> Unit,
) {
  FluidBarActionImpl(
    contentDescription = contentDescription,
    onClick = onClick,
    modifier = modifier,
    enabled = enabled,
    actions = actions,
    opensOn = opensOn,
    // Il nome lo porta il tasto (F8.48): vedi `FluidBarActionImpl`. Senza nome il contenuto resta com'era, e lo dice lui.
    buttonFace = { Box(contentAlignment = Alignment.Center) { content() } },
    // La faccia del menu la disegna l'host, fuori dal tasto: le si da' la taglia che il tasto da' alla sua icona,
    // cosi' una [FluidIcon] nel contenuto e' la stessa nei due posti.
    menuFace = { CompositionLocalProvider(LocalFluidIconSize provides FluidMetrics.BarIconSize) { content() } },
  )
}

/**
 * Il corpo di tutte e due le [FluidBarAction]: il tasto di vetro, e il menu che il tasto diventa.
 *
 * [buttonFace] sta nel tasto; [menuFace] e' la faccia che l'host porta nel viaggio del menu, e non porta nomi: il tasto
 * non c'e' piu', e due nodi con lo stesso nome sono rumore.
 *
 * F8.48 (M-56, Pampa Mail): il nome per TalkBack ([contentDescription]) sta sul **nodo che si tocca**, che diventa una
 * foglia (`accessibleName` di [FluidGlassIconButtonCore]), non sulla faccia. Sulla faccia l'albero dell'accessibilita'
 * aveva un pulsante senza nome con dentro un'etichetta che non si tocca. Senza [contentDescription] niente cambia.
 */
@Composable
private fun FluidBarActionImpl(
  contentDescription: String?,
  onClick: () -> Unit,
  modifier: Modifier,
  enabled: Boolean,
  actions: (() -> List<FluidContextAction>)?,
  opensOn: FluidMenuOpensOn,
  buttonFace: @Composable () -> Unit,
  menuFace: @Composable () -> Unit,
) {
  if (actions == null) {
    // Come `FluidGlassIconButton`, col nome sul tasto.
    FluidGlassIconButtonCore(
      onClick = onClick,
      modifier = modifier,
      backdrop = currentGlassBackdrop(),
      enabled = enabled,
      selected = false,
      shape = FluidCapsuleShape,
      onLongClick = null,
      // Come il tasto con un menu qui sotto: la barra di sempre non segue la taglia ne' lo stile d'ambiente (F6.4).
      size = FluidGlassSize.Regular,
      haptic = FluidHapticEvent.Tap,
      longClickHaptic = FluidHapticEvent.GestureStart,
      press = rememberFluidPressState(FluidPressFeedback.ExpandRound),
      style = FluidGlassButtonStyle.Glass,
      accessibleName = contentDescription,
    ) { buttonFace() }
    return
  }

  val host = LocalFluidGlassModalHostState.current
  val entry = rememberFluidGlassModalEntry()
  val haptics = LocalFluidHaptics.current
  val anchor = remember { FluidMenuAnchor() }
  val press = rememberFluidPressState(FluidPressFeedback.ExpandRound)
  val density = LocalDensity.current.density
  val tint = GlassDefaults.controlTint()
  // G1 (C-R2): nella barra il tasto prende il lato dalla barra che lo ospita; la faccia in viaggio e il pannello del
  // menu partono da lì (vedi [FluidMenuAnchor.ink]).
  val barHost = LocalGlassAdaptiveHost.current
  val faceInk = rememberGlassInk()
  if (barHost != null) faceInk.bind(barHost, GlassDefaults.isDarkSurface()) else faceInk.unbind()

  SideEffect {
    entry.presentation = FluidGlassModalPresentation.Expand
    entry.paneTitle = contentDescription
    entry.onDismissRequest = { entry.visible = false }
    entry.menuAnchor = anchor
    entry.menuHandOff = anchor.handOff
    anchor.face = menuFace
    anchor.ink = if (barHost != null) faceInk else null
    anchor.tintFrom = tint
    anchor.opticsFrom = GlassDefaults.buttonOptics()
  }

  DisposableEffect(host, entry) {
    host?.register(entry)
    onDispose {
      entry.visible = false
      anchor.hidden = false
      host?.unregister(entry)
    }
  }

  // L'apertura e' SINCRONA, nel gesto: azioni, ancora, sequenza e visibilita' nello stesso istante,
  // e il tasto si nasconde nello stesso fotogramma in cui la finestra compare sulla sua sagoma. Prima
  // passava da un LaunchedEffect (un fotogramma tardi) e il tasto sfumava con una molla sua: per un
  // attimo c'erano il tasto e la finestra, o nessuno dei due.
  val open: (Boolean) -> Boolean = open@{ withFinger ->
    if (host == null || entry.visible) return@open false
    val list = actions()
    if (list.isEmpty()) return@open false
    anchor.pressedBounds = if (withFinger) fluidPressedBounds(anchor.restBounds, press, density) else anchor.restBounds
    entry.actions = list
    entry.openedAt = host.nextSequence()
    entry.visible = true
    entry.lifted = true
    anchor.hidden = true
    entry.selection.cancel()
    if (withFinger) anchor.handOff.attach(entry.selection)
    true
  }

  val openTapped: () -> Unit = { open(false) }
  FluidGlassIconButtonCore(
    onClick = if (opensOn == FluidMenuOpensOn.Tap) openTapped else onClick,
    // Il relè in testa: vede il dito prima del tasto, e lo passa al menu quando il click lungo apre.
    modifier = modifier.fluidMenuPointerRelay(anchor.handOff),
    backdrop = currentGlassBackdrop(),
    enabled = enabled,
    selected = false,
    shape = FluidCapsuleShape,
    // Un Open solo, dal click lungo e solo se il menu si apre davvero: prima suonavano GestureStart
    // dal tasto, Open qui e Open dal layer dei modali.
    onLongClick = { if (open(true)) haptics.play(FluidHapticEvent.Open) },
    size = FluidGlassSize.Regular,
    haptic = if (opensOn == FluidMenuOpensOn.Tap) FluidHapticEvent.Open else FluidHapticEvent.Tap,
    longClickHaptic = null,
    press = press,
    accessibleName = contentDescription,
    // Il cancello sulla LENTE: si nasconde il vetro (con la sua icona), non il riquadro da 48 dp.
    lensModifier = Modifier.drawWithContent { if (!anchor.hidden) drawContent() },
    onLensPlaced = { coordinates ->
      val rect = coordinates.unclippedBoundsInRoot()
      anchor.restBounds = rect
      entry.previewSize = rect
      entry.origin = { rect }
    },
  ) { buttonFace() }
}

/**
 * Provides the chrome registry, tab-bar allowance and scroll-to-top bus to every screen below.
 *
 * Solo CompositionLocal: nessun nodo e nessun layout, il contenuto si misura e si posa come se non ci fosse (un
 * `Modifier.weight` in una `Column`, un `matchParentSize` in un `Box` arrivano al genitore). In F2.3c avvolgeva le
 * pagine in un `Box` per esserne lo **scrittore di riserva**; dalla 4.0 G1 lo scrittore è un modificatore a sé,
 * [fluidChromePages], da posare sul contenitore delle pagine: con quello, se la chrome sopra le pagine (la tab bar, i
 * modali, i menu) campiona un fondale che nessuna pagina registra (il `fallback` della shell quando la pagina davanti
 * non è una [FluidScreen]), il contenitore rende leggibile la sua registrazione privata, e la tab bar sopra una pagina qualunque
 * rifrange ciò che ha davvero dietro e gira quando cambia.
 */
@Composable
fun ProvideFluidChrome(
  controller: FluidChromeController,
  bottomInset: Dp,
  scrollToTop: FluidScrollToTopBus,
  content: @Composable () -> Unit,
) {
  CompositionLocalProvider(
    LocalFluidChromeController provides controller,
    LocalFluidBottomInset provides bottomInset,
    LocalFluidScrollToTop provides scrollToTop,
    content = content,
  )
}

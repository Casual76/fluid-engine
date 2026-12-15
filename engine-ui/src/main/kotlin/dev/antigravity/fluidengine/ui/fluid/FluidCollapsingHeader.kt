package dev.antigravity.fluidengine.ui.fluid

import dev.antigravity.fluidengine.ui.fluid.activity.fluidToolbarWithActivity
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidTitleSelectorState
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarScope
import dev.antigravity.fluidengine.ui.fluid.toolbar.rememberFluidTitleSelector
import dev.antigravity.fluidengine.ui.fluid.toolbar.buildFluidToolbar
import android.content.pm.ApplicationInfo
import android.util.Log
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.State
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * The large title that rises into a bar of glass, for a screen that is not a [FluidScreen].
 *
 * [FluidScreen] owns everything about a page: its list, its content padding, its elastic edge, its
 * backdrops, its pull to refresh. That is the right trade for a page being written now and the
 * wrong one for a page that already exists and already has all of those — an app with its own
 * shelves, its own grid, its own header art. Those pages were left with the one thing the family
 * is recognised by out of reach.
 *
 * This is that one thing, on its own. The caller keeps their list and their layout and gets:
 *
 *  * [FluidCollapsingTitle] as the first item *of their own list*, so the heading scrolls away with
 *    the content instead of being chrome bolted over it;
 *  * [FluidCollapsingTopBar] as an overlay, which stays clear until the title reaches it and then
 *    takes the title over — one piece of type travelling, never two cross-fading;
 *  * [fluidTitleCollapseOrigin] on the screen's root, which is the coordinate space both anchors
 *    are solved in.
 *
 * There is no second implementation: these call exactly what [FluidScreen] calls.
 *
 * The one thing the caller must supply that [FluidScreen] makes for itself is the [GlassBackdropState]
 * the bar refracts. It has to be a recording that does **not** contain the bar — the bar blurring a
 * picture of itself is the feedback this whole family is careful to avoid — and it has to be opaque
 * where the page is, or the blur is a smear the sharp original shows through. A recording of the
 * page's own ground plus its body is the usual answer.
 */
@Stable
class FluidTitleCollapse internal constructor(
  internal val morph: FluidTitleMorphState,
  internal val progress: State<Float>,
  internal val glassIntensity: State<Float>,
  internal val scroll: FluidCollapseScroll,
) {
  /**
   * 0 while the large title is at rest, 1 once it has docked in the bar.
   *
   * Exposed for callers that have something of their own to fade with the handover — a row of
   * chips, an avatar, a page's own artwork. Read it in a layer or a draw block, never in
   * composition: it changes on every frame of the scroll.
   */
  val collapseProgress: Float get() = progress.value

  /**
   * Il titolo che diventa selettore (F6B.11), dichiarato da `title(…, menu)` nella barra di [FluidCollapsingTopBar]: la
   * barra lo crea e lo scrive qui, e [FluidCollapsingTitle] lo legge, così il titolo grande e quello agganciato aprono lo
   * stesso menu. Null senza selettore.
   */
  internal var titleSelector: FluidTitleSelectorState? by mutableStateOf(null)
}

/**
 * Remembers the state the title's two homes are solved against.
 *
 * [title] is a key rather than a value: the anchors are measured from the type itself, so a screen
 * that changes its name has to measure again. [horizontalPadding] and [topBarHeight] must be the
 * ones the caller's own list actually uses — the resting anchor is *computed* from them rather than
 * measured, deliberately, because measuring it would read a position that already includes the
 * elastic edge's transform and the title would then travel at twice the speed of its own content.
 *
 * Dalla F8.93 [horizontalPadding] può cambiare a ogni fotogramma (un margine che segue la larghezza, come
 * [fluidScreenPadding]): si aggiorna al suo posto e le ancore misurate restano, così il titolo non sparisce mentre la
 * pagina cambia larghezza.
 */
@Composable
fun rememberFluidTitleCollapse(
  title: String,
  listState: LazyListState,
  horizontalPadding: Dp = FluidScreenDefaults.HorizontalPadding,
  topBarHeight: Dp = FluidScreenDefaults.topBarHeight(),
): FluidTitleCollapse = rememberFluidTitleCollapse(
  title = title,
  scroll = remember(listState) { LazyListCollapseScroll(listState) },
  horizontalPadding = horizontalPadding,
  topBarHeight = topBarHeight,
)

/**
 * The same, for a list that is not a `LazyColumn`.
 *
 * A grid answers all three of these questions and shares no type with a list, so the collapse is
 * defined against the questions rather than against either implementation. Everything the handover
 * needs is here: which item is first, how far into it the scroll is, whether anything has been laid
 * out yet, and how to get back to the top.
 */
@Composable
fun rememberFluidTitleCollapse(
  title: String,
  scroll: FluidCollapseScroll,
  horizontalPadding: Dp = FluidScreenDefaults.HorizontalPadding,
  topBarHeight: Dp = FluidScreenDefaults.topBarHeight(),
): FluidTitleCollapse {
  val density = LocalDensity.current
  val titleLeftPx = with(density) { horizontalPadding.toPx() }
  val titleTopPx = with(density) { (topBarHeight + FluidScreenDefaults.TitleTopSpacing).toPx() }
  val morph = remember(title, density.fontScale) {
    FluidTitleMorphState(expandedLeftInScreen = titleLeftPx, expandedTopInScreen = titleTopPx)
  }
  // F8.93: come in FluidScreen, il margine dell'app si aggiorna senza rifare lo stato delle ancore. Un margine che cambia con
  // la larghezza (una colonna di lettura centrata, la lista accanto alla barra laterale del tablet che si ripiega) lo rifaceva
  // a ogni fotogramma, e il titolo spariva: la copia della barra con le ancore nuove non misurate, quella della lista ancora
  // con le vecchie. R39 · E-155: lo stesso per la cima (un'altezza della barra che segue la fascia sopra la pagina).
  morph.expandedLeftInScreen = titleLeftPx
  morph.expandedTopInScreen = titleTopPx
  // Dentro un host di pagine (3.0) le ancore si misurano solo a pagina ferma e davanti: la barra
  // sta nell'host e la pagina si muove sotto. Vedi FluidTitleMorphState.frozen.
  morph.FollowPageHost()
  val progress = remember(scroll, morph) {
    derivedStateOf {
      // Before the first layout there is no evidence that the title has collapsed. Reporting one
      // here made the compact title and full-strength blur flash over every entering screen.
      if (!scroll.hasItems) return@derivedStateOf 0f
      if (!morph.isMeasured) {
        return@derivedStateOf if (scroll.firstVisibleItemIndex > 0) 1f else 0f
      }
      titleCollapseProgress(
        scrolledPx = if (scroll.firstVisibleItemIndex > 0) {
          Float.POSITIVE_INFINITY
        } else {
          scroll.firstVisibleItemScrollOffset.toFloat()
        },
        travelPx = morph.travelPx,
      )
    }
  }

  // Sotto `Liquid` decide quando c'è il bordo dello scorrimento (F2.5), altrove la fascia: la stessa regola.
  val deadZonePx = with(density) { FluidScreenDefaults.ScrollEdgeDeadZone.toPx() }
  val rampPx = with(density) { FluidScreenDefaults.ScrollEdgeRampDistance.toPx() }
  val glassIntensity = remember(scroll, progress, deadZonePx, rampPx) {
    derivedStateOf {
      calculateGlassIntensity(
        firstVisibleItemIndex = scroll.firstVisibleItemIndex,
        firstVisibleItemScrollOffset = scroll.firstVisibleItemScrollOffset,
        collapseProgress = progress.value,
        deadZonePx = deadZonePx,
        rampDistancePx = rampPx,
      )
    }
  }

  return remember(morph, progress, glassIntensity, scroll) {
    FluidTitleCollapse(morph, progress, glassIntensity, scroll)
  }
}

/**
 * The four things the handover needs to know about a scrolling body.
 *
 * `LazyListState` and `LazyGridState` answer all of them and share no supertype that says so, which
 * is the entire reason this exists.
 */
@Stable
interface FluidCollapseScroll {
  val firstVisibleItemIndex: Int
  val firstVisibleItemScrollOffset: Int

  /** False before the first layout pass, when nothing about the title's position is known yet. */
  val hasItems: Boolean

  suspend fun scrollToTop()
}

@Stable
private class LazyListCollapseScroll(private val state: LazyListState) : FluidCollapseScroll {
  override val firstVisibleItemIndex: Int get() = state.firstVisibleItemIndex
  override val firstVisibleItemScrollOffset: Int get() = state.firstVisibleItemScrollOffset
  override val hasItems: Boolean get() = state.layoutInfo.visibleItemsInfo.isNotEmpty()
  override suspend fun scrollToTop() {
    state.animateScrollToItem(0)
  }
}

/**
 * [FluidCollapseScroll] over a `LazyListState`.
 *
 * The [rememberFluidTitleCollapse] overload that takes a list state makes one of these for itself;
 * this is for a screen that has both a list and a grid and has to choose between them, where the
 * two have to arrive at the collapse as the same kind of thing.
 */
@Composable
fun rememberFluidCollapseScroll(state: LazyListState): FluidCollapseScroll =
  remember(state) { LazyListCollapseScroll(state) }

/** [FluidCollapseScroll] over a `LazyGridState`, so a grid can carry the same header as a list. */
@Composable
fun rememberFluidCollapseScroll(
  state: androidx.compose.foundation.lazy.grid.LazyGridState,
): FluidCollapseScroll = remember(state) {
  object : FluidCollapseScroll {
    override val firstVisibleItemIndex: Int get() = state.firstVisibleItemIndex
    override val firstVisibleItemScrollOffset: Int get() = state.firstVisibleItemScrollOffset
    override val hasItems: Boolean get() = state.layoutInfo.visibleItemsInfo.isNotEmpty()
    override suspend fun scrollToTop() {
      state.animateScrollToItem(0)
    }
  }
}

/**
 * The coordinate origin both anchors are solved in. Put it on the screen's own root.
 *
 * Screen-local, not window-local: the computed anchor is made of the screen's own paddings, so the
 * measured one has to be converted into the same space. Read in window coordinates instead, any
 * offset the app puts around the screen becomes a translation error — a tablet's navigation rail
 * put the resting title a rail's width to the left of its own page, underneath the rail.
 */
fun Modifier.fluidTitleCollapseOrigin(collapse: FluidTitleCollapse): Modifier =
  onGloballyPositioned(collapse.morph::onScreenPositioned)

/**
 * The large title, to be emitted as the **first item of the caller's list**.
 *
 * First and nothing above it: the collapse is derived from this item's own measured position, so
 * anything between it and the top of the list makes the bar arrive at the wrong moment.
 */
@Composable
fun FluidCollapsingTitle(
  title: String,
  collapse: FluidTitleCollapse,
  subtitle: String? = null,
) {
  val density = LocalDensity.current
  val context = LocalContext.current
  // R39 · FY-66: solo nelle build di debug dell'app il titolo controlla di stare sull'ancora di
  // rememberFluidTitleCollapse. In rilascio non c'è niente in più: né il riquadro né il controllo.
  val watch = remember(context) { (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0 }
  val largeTitle = @Composable {
    FluidLargeTitle(
      title = title,
      subtitle = subtitle,
      style = androidx.compose.material3.MaterialTheme.typography.displayLarge,
      collapseProgress = collapse.progress,
      morphState = collapse.morph,
      fontScale = density.fontScale,
      reducedMotion = LocalFluidMotionPolicy.current.reducedMotion,
      // F6B.11: il selettore della barra, se la barra ne dichiara uno.
      selector = collapse.titleSelector,
      // R5 (w4 opus 2): sopra lo sfondo vivo di FluidAmbientSurface il sottotitolo non resta nel grigio del tema.
      vivid = LocalFluidVividCanvas.current,
    )
  }
  if (watch) {
    Box(rememberFluidCollapsingTitleAnchorWatch(title, collapse)) { largeTitle() }
  } else {
    largeTitle()
  }
}

/**
 * R39 · FY-66 (Fluidify) · Il controllo di debug di [FluidCollapsingTitle]: la copia del titolo nella lista dell'app deve
 * stare dove [rememberFluidTitleCollapse] calcola l'ancora, cioè `horizontalPadding` a sinistra e `topBarHeight` in alto
 * (più lo scorrimento già fatto). Se l'app passa a [rememberFluidTitleCollapse] un margine o un'altezza diversi da quelli
 * della sua lista, la copia sta altrove: con la trasformazione accesa il titolo atterra fuori posto, e con la
 * trasformazione spenta (testo dal 130%, «Rimuovi animazioni», titolo su due righe) si vede il titolo della lista
 * spostato rispetto a quello della barra. Un `Log.w` lo dice, **una volta sola** per titolo nel processo.
 *
 * Si misura solo a lista ferma per [FluidCollapsingTitleAnchorSettleMillis] (il rimbalzo del bordo elastico e lo
 * scorrimento passano senza avvisi), con il titolo in cima alla lista e la pagina ferma nel suo host.
 */
@Composable
private fun rememberFluidCollapsingTitleAnchorWatch(title: String, collapse: FluidTitleCollapse): Modifier {
  val density = LocalDensity.current
  val measured = remember(collapse) { mutableStateOf<Offset?>(null) }
  val spacingPx = with(density) { FluidScreenDefaults.TitleTopSpacing.toPx() }
  val tolerancePx = with(density) { FluidCollapsingTitleAnchorTolerance.toPx() }
  LaunchedEffect(collapse, title, spacingPx, tolerancePx) {
    snapshotFlow {
      val morph = collapse.morph
      val scroll = collapse.scroll
      val at = measured.value
      if (at == null || morph.frozen() || !scroll.hasItems || scroll.firstVisibleItemIndex != 0) {
        null
      } else {
        // L'ancora del riquadro del titolo: quella del testo meno l'aria sopra (che il titolo mette dentro di sé).
        val anchor = Offset(
          morph.expandedLeftInScreen,
          morph.expandedTopInScreen - spacingPx - scroll.firstVisibleItemScrollOffset,
        )
        at to anchor
      }
    }.collectLatest { pair ->
      val (at, anchor) = pair ?: return@collectLatest
      delay(FluidCollapsingTitleAnchorSettleMillis)
      if (fluidCollapsingTitleOffAnchor(at, anchor, tolerancePx)) {
        FluidCollapsingTitleDiagnostics.warnOnce(title, fluidCollapsingTitleAnchorMessage(title, at, anchor, density.density))
      }
    }
  }
  return Modifier.onGloballyPositioned { coordinates ->
    measured.value = collapse.morph.positionInScreen(coordinates)
  }
}

/** R39 · FY-66 · Quanto la copia del titolo può stare lontana dall'ancora prima dell'avviso: oltre l'arrotondamento. */
internal val FluidCollapsingTitleAnchorTolerance: Dp = 2.dp

/** R39 · FY-66 · Quanto la lista deve restare ferma prima del controllo, perché un rimbalzo non sembri un errore. */
internal const val FluidCollapsingTitleAnchorSettleMillis: Long = 500L

/** R39 · FY-66 · Vero se la copia del titolo in [at] sta oltre [tolerancePx] dall'ancora [anchor], su un asse. Pura. */
internal fun fluidCollapsingTitleOffAnchor(at: Offset, anchor: Offset, tolerancePx: Float): Boolean =
  at.x.isFinite() && at.y.isFinite() && anchor.x.isFinite() && anchor.y.isFinite() &&
    (abs(at.x - anchor.x) > tolerancePx || abs(at.y - anchor.y) > tolerancePx)

/** R39 · FY-66 · Il testo dell'avviso, in dp: dove sta la copia, dove la vuole l'ancora e che cosa controllare. Pura. */
internal fun fluidCollapsingTitleAnchorMessage(title: String, at: Offset, anchor: Offset, density: Float): String {
  fun dp(px: Float) = (px / density).roundToInt()
  return "FluidCollapsingTitle «$title» sta a (${dp(at.x)}, ${dp(at.y)}) dp, ma l'ancora di rememberFluidTitleCollapse " +
    "è a (${dp(anchor.x)}, ${dp(anchor.y)}) dp: passa a rememberFluidTitleCollapse lo stesso horizontalPadding e lo " +
    "stesso topBarHeight della tua lista (il margine orizzontale e la cima del contentPadding), e metti il titolo come " +
    "primo elemento. Con la trasformazione spenta (testo grande, animazioni rimosse, titolo su due righe) il titolo si " +
    "vede fuori posto."
}

/**
 * R39 · FY-66 · L'avviso di [FluidCollapsingTitle], una volta sola per titolo nel processo (una pagina che si riapre non
 * lo ripete). Interno: le prove leggono [warnings] e lo azzerano.
 */
internal object FluidCollapsingTitleDiagnostics {
  const val LogTag: String = "FluidCollapsingTitle"
  private val warned = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
  private val count = java.util.concurrent.atomic.AtomicInteger()

  /** Gli avvisi scritti nel processo. */
  val warnings: Int get() = count.get()

  /** Scrive [message] se [key] non l'ha già scritto. Vero se l'ha scritto ora. */
  fun warnOnce(key: String, message: String): Boolean {
    if (!warned.add(key)) return false
    count.incrementAndGet()
    Log.w(LogTag, message)
    return true
  }

  fun resetForTesting() {
    warned.clear()
    count.set(0)
  }
}

/**
 * The bar the title docks into: clear at the top of the page, glass once anything has passed under
 * the status bar, and carrying the title itself once the heading has gone by.
 *
 * Place it last inside the screen's own top-aligned `Box`, over the list.
 *
 * Dalla 4.0, col materiale `Liquid`, al posto del vetro c'è il **bordo dello scorrimento** come in [FluidScreen]
 * (F2.5): il contenuto che passa sotto la barra si scioglie nel colore del fondo, e i tasti rifrangono quello. Il
 * riquadro della barra arriva 1,4 × [FluidScrollEdgeDefaults.ControlHeight] sotto la riga dei tasti invece di 34 dp
 * ([FluidScrollEdgeDefaults.reach]): posata sopra la lista come chiede questa pagina non sposta niente; impilata in una
 * colonna spingerebbe giù della differenza quello che le sta sotto. Sotto Android 13 e con `FluidGlassModel.Classic`
 * resta la fascia di vetro di sempre.
 *
 * `barTint` sotto `Liquid` è **ignorato** (la striscia non ha pellicola): vale solo per quella fascia di ripiego.
 */
@Composable
fun FluidCollapsingTopBar(
  title: String,
  collapse: FluidTitleCollapse,
  backdrop: GlassBackdropState,
  modifier: Modifier = Modifier,
  /**
   * **Sotto `Liquid` è ignorato**: dove c'è il bordo dello scorrimento ([fluidScrollEdgeAvailable]) la barra non ha
   * pellicola, e un `darkBarTint` passato qui non scurisce niente. Conta solo per la fascia di ripiego (sotto
   * Android 13 e con `FluidGlassModel.Classic`); sotto `Liquid` il lato della barra lo decide la sonda.
   *
   * What the bar is made of, when the family's own film is the wrong answer.
   *
   * Null is [GlassDefaults.barTint], which lightens — right over a page, wrong
   * over a full-bleed picture. See [GlassDefaults.darkBarTint].
   *
   * **Deprecato dalla 4.0** (piano «iOS in Android» 3.11): col materiale `Liquid` la barra non ha pellicola (il bordo
   * dello scorrimento si scioglie nel colore del fondo) e questo valore è ignorato. Resta per la fascia di ripiego,
   * sotto Android 13 e con `FluidGlassModel.Classic`. Kotlin non sa deprecare un parametro solo: lo dice qui.
   */
  barTint: GlassTint? = null,
  onBack: (() -> Unit)? = null,
  /** Short facts the bar cycles through once the title has docked. */
  titleFacets: List<String> = emptyList(),
  /**
   * The elastic edge's current offset, if the caller's list has one.
   *
   * The docked title is welded to the content it belongs to, which includes the content's bounce:
   * left at zero the title stands still while the page it is part of stretches past it.
   */
  contentTranslation: () -> Float = { 0f },
  onTapTitle: (() -> Unit)? = null,
  /**
   * La barra **dichiarata** (4.0, F4A.2), come quella di [FluidScreen]: se c'è vince su [actions], e il titolo segue il
   * suo modo (`Inline` e `Large` qui sono lo stesso: la piega del titolo la decide [collapse]; `None` lo toglie) col
   * sottotitolo sotto il titolo agganciato. Prima di [actions], perché la lambda in coda resti le azioni di sempre.
   */
  toolbar: (FluidToolbarScope.() -> Unit)? = null,
  actions: @Composable RowScope.() -> Unit = {},
) {
  val density = LocalDensity.current
  val scope = androidx.compose.runtime.rememberCoroutineScope()
  val activeFacet = rememberTitleFacet(titleFacets, collapse.progress)
  // F6B.10: con un'attività in corso la pillola entra nella barra dichiarata, al posto del titolo.
  val declaration = fluidToolbarWithActivity(toolbar?.let { buildFluidToolbar(onBack, it) })
  val compactStyle = rememberCompactTitleStyle(androidx.compose.material3.MaterialTheme.typography.displayLarge)
  // F6B.11: il titolo che diventa selettore, condiviso col titolo grande di [FluidCollapsingTitle] attraverso [collapse].
  val selector = rememberFluidTitleSelector(declaration?.titleSelector, title, compactStyle)
  SideEffect { collapse.titleSelector = selector }
  Box(modifier) {
    FluidTopBar(
      title = title,
      backdrop = backdrop,
      barTint = barTint,
      collapseProgress = collapse.progress,
      activeFacet = activeFacet,
      morphState = collapse.morph,
      compactStyle = compactStyle,
      contentTranslation = contentTranslation,
      fontScale = density.fontScale,
      reducedMotion = LocalFluidMotionPolicy.current.reducedMotion,
      onBack = onBack,
      actions = actions,
      glassIntensity = collapse.glassIntensity,
      onTapTitle = {
        if (onTapTitle != null) {
          onTapTitle()
        } else {
          scope.launch { collapse.scroll.scrollToTop() }
        }
      },
      toolbar = declaration,
      subtitle = declaration?.subtitle,
      titleSelector = selector,
    )
  }
}

/**
 * A fling that always finishes the handover.
 *
 * The title has two homes and no address in between: a gesture allowed to stop halfway leaves the
 * type frozen at an arbitrary size over the bar, which is the most obviously unfinished state a
 * screen can be left in. Pass this as the list's `flingBehavior`.
 */
@Composable
fun rememberFluidTitleSnapFling(collapse: FluidTitleCollapse): FlingBehavior {
  val platform = ScrollableDefaults.flingBehavior()
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  return remember(platform, collapse, reducedMotion) {
    FluidTitleSnapFlingBehavior(
      delegate = platform,
      animated = !reducedMotion,
      snapDeltaPx = {
        val travel = collapse.morph.travelPx
        val scroll = collapse.scroll
        when {
          !travel.isFinite() || travel <= 1f -> 0f
          scroll.firstVisibleItemIndex != 0 -> 0f
          else -> {
            val scrolled = scroll.firstVisibleItemScrollOffset.toFloat()
            if (scrolled <= 0f || scrolled >= travel) 0f
            else titleSnapTarget(scrolled, travel) - scrolled
          }
        }
      },
    )
  }
}

package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.UnfoldMore
import dev.antigravity.fluidengine.ui.glass.backdrop.isRenderEffectSupported
import dev.antigravity.fluidengine.ui.glass.interaction.GlassDragAnimation
import dev.antigravity.fluidengine.ui.glass.interaction.GlassDropFaces
import dev.antigravity.fluidengine.ui.glass.interaction.GlassDropLens
import dev.antigravity.fluidengine.ui.glass.interaction.GlassDropRecipe
import dev.antigravity.fluidengine.ui.glass.interaction.glassDrop
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.rememberFluidHaptics
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

// Lo scorrimento rapido (3.0, fase 12c): la maniglia lungo il bordo di una lista lunga, con la bolla che
// dice dove si e' ("Marzo 2024", "M"). Due app se l'erano scritta (`GalleryScrubber` di MyCloud,
// `LazyScrollBar` di Fluidify) e ognuna aveva l'altra meta' di quello che serve: la prima aveva la bolla e
// il vetro ma contava la posizione in frazioni che l'app doveva fornire, la seconda contava le righe da
// sola e non diceva dove si era.
//
// Non e' `FluidSectionIndex`, e la differenza e' di mestiere: l'indice salta fra **sezioni** (otto tacche
// semantiche che si aprono tenendo premuto), questa **scorre**, e la posizione del dito e' la posizione
// della lista — nessuna tacca, nessuna sezione, il dito e la lista restano 1:1 per tutto il gesto.

/**
 * Cio' che lo scorrimento rapido deve sapere di una lista, e saperla muovere.
 *
 * Un'interfaccia e non un `LazyListState` perche' una lista e una griglia (e quella di un'app che ha il
 * suo contenitore) rispondono alle stesse quattro domande: quanto e' lunga, quanto se ne vede, dove sta
 * il primo elemento visibile — con la parte che e' gia' passata, perche' la maniglia non faccia un gradino
 * per elemento quando gli elementi sono alti —, e come si porta li' un indice. Gli stati di Compose sono
 * [rememberFluidFastScrollTarget].
 *
 * Tutto cio' che si legge dev'essere **stato di snapshot** (e' cosi' per `LazyListState` e
 * `LazyGridState`): si legge nel disegno, a ogni fotogramma, e la maniglia segue la lista senza ricomporre
 * niente.
 */
@Stable
interface FluidFastScrollTarget {

  /** Quanti elementi ha la lista. */
  val totalItems: Int

  /** Quanti se ne vedono adesso (anche in parte). */
  val visibleItems: Int

  /** L'indice del primo elemento visibile. */
  val firstIndex: Int

  /** `firstIndex` piu' la frazione (0..1) del primo elemento che e' gia' scorsa fuori: continuo, non a gradini. */
  val fractionalFirstIndex: Float

  /** Vero mentre la lista si muove (un dito, uno scatto, una molla). */
  val isScrollInProgress: Boolean

  /** Porta [index] in cima. Sospende; una chiamata nuova interrompe la precedente. */
  suspend fun scrollToIndex(index: Int)
}

/** Un [FluidFastScrollTarget] su una `LazyColumn` o `LazyRow`. Una per stato. */
@Composable
fun rememberFluidFastScrollTarget(state: LazyListState): FluidFastScrollTarget =
  remember(state) { LazyListFastScrollTarget(state) }

/** Un [FluidFastScrollTarget] su una `LazyVerticalGrid`. Una per stato. */
@Composable
fun rememberFluidFastScrollTarget(state: LazyGridState): FluidFastScrollTarget =
  remember(state) { LazyGridFastScrollTarget(state) }

/**
 * R38 · MG-17 · Bersaglio che può saltare in modo sincrono nello stesso fotogramma (`requestScrollToItem`), evitando il
 * ritardo del canale asincrono durante il trascinamento veloce su liste molto grandi.
 *
 * R39 · MG-20 · **Pubblico**, per chi ha una griglia o un contenitore suo da 10.000 celle e più: un bersaglio che lo
 * implementa è mosso dal dito **nello stesso fotogramma** ([requestScrollToIndex], senza coroutine né canale), come i due di
 * Compose; uno che implementa solo [FluidFastScrollTarget] funziona lo stesso, ma salta dal canale e su una libreria enorme resta
 * indietro al dito. I due bersagli di [rememberFluidFastScrollTarget] restano interni. Stesso nome e stessi membri di prima.
 *
 * ```kotlin
 * class MiaGrigliaTarget(private val state: LazyGridState) : ImmediateFluidFastScrollTarget {
 *   override val scrollKey: Any get() = state
 *   override val totalItems get() = state.layoutInfo.totalItemsCount
 *   override val visibleItems get() = state.layoutInfo.visibleItemsInfo.size
 *   override val firstIndex get() = state.firstVisibleItemIndex
 *   override val fractionalFirstIndex get() = state.firstVisibleItemIndex.toFloat()
 *   override val isScrollInProgress get() = state.isScrollInProgress
 *   override fun requestScrollToIndex(index: Int) = state.requestScrollToItem(index)
 *   override suspend fun scrollToIndex(index: Int) = state.scrollToItem(index)
 * }
 * FluidFastScroller(target = remember(grid) { MiaGrigliaTarget(grid) }, label = { index -> mese(index) })
 * ```
 *
 * Come per [FluidFastScrollTarget], tutto ciò che si legge dev'essere stato di snapshot.
 */
@Stable
interface ImmediateFluidFastScrollTarget : FluidFastScrollTarget {
  /**
   * La chiave di chi si muove: di serie lo stato (`LazyGridState`), così chi ascolta lo scorrimento rapido (la testata di
   * `FluidPreviewGrid`) sa che quella griglia è in mano alla maniglia e tiene la data nitida e senza dissolvenza incrociata.
   * Due bersagli sullo stesso contenitore danno la stessa chiave.
   */
  val scrollKey: Any

  /**
   * Porta [index] in cima **subito**, senza sospendere (`requestScrollToItem`): il fotogramma che segue il dito lo mostra già.
   * Chiamato dal thread principale a ogni movimento del dito, quindi dev'essere leggero e tollerare lo stesso indice più volte.
   */
  fun requestScrollToIndex(index: Int)
}

/**
 * R38 · MG-17 · Traccia gli stati pigri mossi dallo scorrimento rapido, così la testata di `FluidPreviewGrid` sa
 * tenere la data nitida e senza dissolvenza incrociata anche quando lo scorrimento rapido è esterno alla griglia.
 */
internal object FluidFastScrollRegistry {
  private val active = mutableStateMapOf<Any, Int>()

  fun begin(key: Any) {
    active[key] = (active[key] ?: 0) + 1
  }

  fun end(key: Any) {
    val next = (active[key] ?: 0) - 1
    if (next <= 0) active.remove(key) else active[key] = next
  }

  fun isScrubbing(key: Any): Boolean = (active[key] ?: 0) > 0
}

private class LazyListFastScrollTarget(private val state: LazyListState) : ImmediateFluidFastScrollTarget {
  override val scrollKey: Any get() = state
  override val totalItems: Int get() = state.layoutInfo.totalItemsCount
  override val visibleItems: Int get() = state.layoutInfo.visibleItemsInfo.size
  override val firstIndex: Int get() = state.firstVisibleItemIndex
  override val fractionalFirstIndex: Float
    get() = FluidFastScroll.fractionalFirstIndex(
      firstIndex = state.firstVisibleItemIndex,
      firstOffsetPx = state.firstVisibleItemScrollOffset,
      firstSizePx = state.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0,
    )
  override val isScrollInProgress: Boolean get() = state.isScrollInProgress
  override fun requestScrollToIndex(index: Int) = state.requestScrollToItem(index)
  override suspend fun scrollToIndex(index: Int) = state.scrollToItem(index)
}

private class LazyGridFastScrollTarget(private val state: LazyGridState) : ImmediateFluidFastScrollTarget {
  override val scrollKey: Any get() = state
  override val totalItems: Int get() = state.layoutInfo.totalItemsCount
  override val visibleItems: Int get() = state.layoutInfo.visibleItemsInfo.size
  override val firstIndex: Int get() = state.firstVisibleItemIndex
  override val fractionalFirstIndex: Float
    get() {
      val first = state.layoutInfo.visibleItemsInfo.firstOrNull()
      // In una griglia la parte scorsa e' di una riga: l'altezza della riga e' quella del primo elemento.
      return FluidFastScroll.fractionalFirstIndex(
        firstIndex = state.firstVisibleItemIndex,
        firstOffsetPx = state.firstVisibleItemScrollOffset,
        firstSizePx = first?.size?.height ?: 0,
      )
    }
  override val isScrollInProgress: Boolean get() = state.isScrollInProgress
  override fun requestScrollToIndex(index: Int) = state.requestScrollToItem(index)
  override suspend fun scrollToIndex(index: Int) = state.scrollToItem(index)
}

/**
 * I conti dello scorrimento rapido, puri (`FluidFastScrollTest`): dove sta la maniglia, dove porta il
 * dito, quando c'e'.
 *
 * La posizione si misura **in elementi** e non in pixel, come aveva fatto Fluidify: una lista pigra
 * conosce l'altezza solo di quello che e' a schermo, e una posizione in pixel vorrebbe ogni riga
 * misurata in anticipo, che e' proprio cio' che una lista pigra esiste per evitare. Con righe quasi
 * uguali contare e misurare sono indistinguibili; con righe diverse la maniglia e' approssimata, e il
 * **dito resta 1:1 con la maniglia comunque**, perche' durante il gesto la maniglia non legge la lista:
 * si sposta di quanto si sposta il dito.
 */
object FluidFastScroll {

  /**
   * L'ultimo indice che puo' stare in cima: oltre, la lista e' finita e gli elementi visibili sono gli
   * ultimi. Zero se tutta la lista sta a schermo (non c'e' niente da scorrere).
   */
  fun maxIndex(totalItems: Int, visibleItems: Int): Int = (totalItems - visibleItems).coerceAtLeast(0)

  /**
   * L'indice del primo elemento con la parte che e' gia' scorsa: 3 elementi e un quarto sono 3,25. Il
   * quarto e' [firstOffsetPx] su [firstSizePx], tenuto fra 0 e 1 (un elemento di altezza zero non ne ha).
   */
  fun fractionalFirstIndex(firstIndex: Int, firstOffsetPx: Int, firstSizePx: Int): Float {
    val part = if (firstSizePx > 0) (firstOffsetPx.toFloat() / firstSizePx).coerceIn(0f, 1f) else 0f
    return firstIndex + part
  }

  /** Dov'e' la lista, 0 in cima e 1 in fondo. Zero se non c'e' niente da scorrere. */
  fun fraction(fractionalFirstIndex: Float, totalItems: Int, visibleItems: Int): Float {
    val max = maxIndex(totalItems, visibleItems)
    if (max <= 0) return 0f
    return (fractionalFirstIndex / max).coerceIn(0f, 1f)
  }

  /** L'indice a cui porta una frazione: l'inversa di [fraction], arrotondata, mai oltre [maxIndex]. */
  fun indexForFraction(fraction: Float, totalItems: Int, visibleItems: Int): Int {
    val max = maxIndex(totalItems, visibleItems)
    return (fraction.coerceIn(0f, 1f) * max).roundToInt().coerceIn(0, max)
  }

  /**
   * F7.22 · L'indice a cui porta una richiesta (il dito o TalkBack): [indexForFraction], tranne **in fondo**, dove
   * porta all'ultimo elemento. `maxIndex` conta gli elementi che si vedono *adesso*: con elementi di altezze diverse
   * (le righe di una griglia e la riga «Caricamento» di una cartella a pagine) l'indice `totale - visibili` lascia
   * l'ultimo appena sotto lo schermo, e una lista che carica la pagina dopo quando quella riga entra non la carica
   * mai: per TalkBack sembrava che il secondo salto in fondo non facesse niente (il difetto visto da F8.18). La lista
   * pigra, chiesta all'ultimo elemento, si ferma da sola alla fine vera.
   */
  fun requestedIndex(fraction: Float, totalItems: Int, visibleItems: Int): Int =
    if (fraction >= 1f && totalItems > 0) totalItems - 1 else indexForFraction(fraction, totalItems, visibleItems)

  /**
   * La frazione sotto il dito: da dov'era la maniglia quando e' stata presa, di quanto si e' mosso il
   * dito su [travelPx] di corsa. **Relativa**, non assoluta: la maniglia non salta sotto il dito all'atto
   * di prenderla (si prende per il bordo, e il bordo non e' il centro), e un dito che esce dalla pista e
   * rientra non la lascia indietro.
   */
  fun scrubbedFraction(startFraction: Float, draggedPx: Float, travelPx: Float): Float {
    if (travelPx <= 0f) return startFraction.coerceIn(0f, 1f)
    return (startFraction + draggedPx / travelPx).coerceIn(0f, 1f)
  }

  /** Quanto puo' scendere la maniglia: la pista meno lei, mai meno di un pixel. */
  fun travel(trackPx: Float, thumbPx: Float): Float = (trackPx - thumbPx).coerceAtLeast(1f)

  /** Se la lista e' abbastanza lunga da meritare la maniglia: scorre davvero, e ha almeno [minItems] elementi. */
  fun isScrollable(totalItems: Int, visibleItems: Int, minItems: Int): Boolean =
    totalItems >= minItems && maxIndex(totalItems, visibleItems) > 0

  /** Se il dito ha attraversato un'etichetta: [next] c'e' ed e' diversa da quella di prima. Cio' che suona il tick. */
  fun labelCrossed(previous: String?, next: String?): Boolean = next != null && next != previous

  /**
   * ENG-NEW-02a · Vero quando la maniglia dello scorrimento rapido deve comparire: durante uno scrub diretto,
   * oppure durante uno scorrimento reale che si e' spostato dalla cima ([fractionalFirstIndex] > 0 o gia'
   * allontanato durante lo stesso gesto). Un pull-to-refresh fermo in cima (indice 0, offset 0) non mostra
   * la maniglia.
   */
  internal fun shouldShowThumb(
    isScrollInProgress: Boolean,
    scrubbing: Boolean,
    fractionalFirstIndex: Float,
    scrolledAwayFromTop: Boolean,
  ): Boolean = scrubbing || (isScrollInProgress && (fractionalFirstIndex > 0f || scrolledAwayFromTop))

  /**
   * R36 · MG-04 · Dove il dito prende la maniglia, in pixel nel riquadro dello scorrimento rapido largo [widthPx]: **tutta**
   * la striscia di [FluidFastScrollerDefaults.AccessibilityStrip] ([stripPx]) dal bordo della fine (a sinistra se [rtl]),
   * alta quanto la maniglia e mai meno della striscia, centrata sulla maniglia che sta a [thumbTopPx] ed è alta [thumbPx].
   * Prima lo prendeva solo la goccia che si vede (28 dp, staccata 4 dp dal bordo): un bersaglio sotto i 48 dp, e la
   * striscia larga c'era solo per TalkBack. Il resto della striscia, sopra e sotto la maniglia, resta della lista.
   */
  internal fun grabZone(widthPx: Float, stripPx: Float, thumbTopPx: Float, thumbPx: Float, rtl: Boolean): Rect {
    val zoneWidth = stripPx.coerceIn(0f, widthPx.coerceAtLeast(0f))
    val zoneHeight = max(thumbPx, stripPx)
    val top = thumbTopPx + (thumbPx - zoneHeight) / 2f
    val left = if (rtl) 0f else widthPx - zoneWidth
    return Rect(left, top, left + zoneWidth, top + zoneHeight)
  }
}

/** ENG-NEW-02b · La faccia a riposo della goccia dello scorrimento rapido: segue il tema come ogni altra goccia. */
internal fun fluidFastScrollerThumbFace(dark: Boolean): Color = GlassDropFaces.forSurface(dark)

/** ENG-NEW-02b · Il ripiego opaco della maniglia senza vetro: leggibile e proporzionato al tema chiaro e scuro. */
internal fun fluidFastScrollerFallbackColor(surfaceContainerHigh: Color, dark: Boolean): Color =
  surfaceContainerHigh.copy(alpha = if (dark) 0.90f else 0.96f)

/** Le misure dello scorrimento rapido. */
object FluidFastScrollerDefaults {

  /** Sotto questo numero di elementi la lista si scorre a mano: la maniglia sarebbe arredamento. */
  const val MinItems: Int = 30

  /** La maniglia: una goccia alta quanto un pollice. */
  val ThumbWidth: Dp = 28.dp
  val ThumbHeight: Dp = 52.dp

  /** Quanto la maniglia sta lontana dal bordo. */
  val EdgeInset: Dp = 4.dp

  /** Fra la maniglia e la bolla. */
  val BubbleGap: Dp = 10.dp

  /** Quanto la maniglia cresce sotto il dito (la goccia: scala e lente dalla ricetta). */
  const val PressedScale: Float = 1.15f

  /** MG-04 · La striscia che lo scorrimento rapido offre a TalkBack (48 dp min touch/a11y target), sempre, anche con la maniglia nascosta. */
  val AccessibilityStrip: Dp = 48.dp
}

/**
 * Lo **scorrimento rapido**: una maniglia di vetro sul bordo di una lista lunga che la porta in un colpo
 * dove si vuole, con una bolla che dice dov'e' si e' arrivati.
 *
 *  - **Compare quando serve**: mentre la lista scorre e per un momento dopo, mai a lista ferma (sarebbe
 *    arredamento), e **non prende i tocchi finche' non si vede** — un dito sul bordo di una lista senza
 *    maniglia scorre la lista, e basta.
 *  - **Il dito e' 1:1**: la maniglia si sposta di quanto si sposta il dito, la lista va dove va la
 *    maniglia ([FluidFastScroll.scrubbedFraction]). Non salta sotto il dito quando la si prende.
 *  - **E' una goccia** (ricetta della goccia, `glass/interaction/GlassDrop.kt`): a riposo e' piena, sotto
 *    il dito diventa lente e cresce; senza fondale (o sotto API 31) e' una pastiglia dipinta.
 *  - **La bolla** ([label] dell'indice sotto il dito: «Marzo 2024», «M») e' un pannello flottante, con
 *    l'ottica e la pellicola di tutti (`GlassDefaults.panelOptics` / `panelTint`), accanto alla maniglia e
 *    solo mentre la si trascina.
 *  - **Un momento, un colpo**: `GestureStart` quando la si prende, un `Tick` per ogni etichetta
 *    attraversata (non per ogni pixel, non per ogni elemento: se tre righe hanno la stessa etichetta si
 *    sente una volta), niente al rilascio.
 *  - **Per TalkBack e' un cursore** sempre presente (anche a maniglia nascosta) che dice l'etichetta
 *    come stato e salta con `setProgress`.
 *
 * Va **sopra** la lista, in un `Box` che le fa da genitore (o nello slot `overlay` di `FluidScreen`): non e'
 * un modificatore, perche' ha una geometria sua. Occupa tutto il genitore e **non prende tocchi** se non
 * quelli della maniglia; si accorcia con un `Modifier.padding` (sotto una barra, sopra una tab bar). Il
 * [backdrop] va passato solo se si disegna dal `overlay` di `FluidScreen`: una maniglia dentro il corpo
 * registrato campionerebbe se stessa.
 *
 * @param target la lista ([rememberFluidFastScrollTarget]), o i due overload con lo stato; per un contenitore tuo, un
 *   [FluidFastScrollTarget] (o, se deve saltare nello stesso fotogramma del dito, un [ImmediateFluidFastScrollTarget]).
 * @param label l'etichetta di un elemento, dal suo indice: il mese, la lettera iniziale. Null o vuota: la
 *   bolla non c'e' (e non suona niente) per quel punto.
 * @param minItems sotto questa lunghezza non compare; [FluidFastScrollerDefaults.MinItems].
 * @param contentDescription il nome del cursore per TalkBack; di serie (F8.53) `FluidLabels.fastScroll` in scope
 *   («Scorrimento rapido», «Fast scroll»).
 */
@Composable
fun FluidFastScroller(
  target: FluidFastScrollTarget,
  label: (index: Int) -> String?,
  modifier: Modifier = Modifier,
  backdrop: GlassBackdropState? = null,
  minItems: Int = FluidFastScrollerDefaults.MinItems,
  contentDescription: String = LocalFluidLabels.current.fastScroll,
) {
  val enabled by remember(target, minItems) {
    derivedStateOf { FluidFastScroll.isScrollable(target.totalItems, target.visibleItems, minItems) }
  }
  if (!enabled) return

  val scope = rememberCoroutineScope()
  val haptics = rememberFluidHaptics()
  val density = LocalDensity.current
  val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val currentLabel by rememberUpdatedState(label)
  val scheme = MaterialTheme.colorScheme

  // Il dito, mentre c'e': dove sta la maniglia (frazione) e quale etichetta ha attraversato. Lo stato e' di
  // chi guida, la lista lo segue: leggere la posizione dalla lista durante il gesto farebbe correre la
  // maniglia dietro il dito di un fotogramma, e a dita veloci la si vedrebbe staccarsi.
  var scrubbing by remember { mutableStateOf(false) }
  var scrubFraction by remember { mutableFloatStateOf(0f) }
  var scrubLabel by remember { mutableStateOf<String?>(null) }
  // 0 = nascosta, 1 = tutta. Una sola dissolvenza, letta nel disegno.
  val appearance = remember { Animatable(0f) }

  // F7.25 · La bolla si compone prima che serva. Prima nasceva nel fotogramma in cui si prende la maniglia: 120 funzioni
  // composte (il vetro col suo modello e la sua sonda, la transizione, il testo misurato per la prima volta), sul Tab S9
  // 2,3 ms di ricomposizione e 1,1 ms di misura del testo in un fotogramma da 8,4 ms. Ora la sua composizione vive con lo
  // scorrimento rapido: a maniglia libera sta in un contenitore che la misura ma non la posa ([ScrubberBubbleHost]: niente
  // disegno, niente cattura, e la sonda del vetro, non posata, non si iscrive alla pagina e non chiede letture: F7.25e),
  // e quando la si prende la stessa
  // composizione si sposta dentro l'`AnimatedVisibility` di sempre (`movableContentOf`), senza ricomporsi. Nel primo
  // fotogramma si compone solo la transizione della bolla. Contenuto, tempi e animazione sono quelli di prima: chi
  // decide se la bolla si vede e' lo stesso gesto, con la stessa condizione (`scrubbing` e un'etichetta non vuota).
  // L'etichetta si legge solo nel testo ([ScrubberBubbleText]): quando cambia (a ogni salto, e al tocco) si ricompone il
  // testo, non il vetro; e [ScrubberBubble] si salta quando la transizione della bolla si ricompone.
  val bubbleState = remember { MutableTransitionState(false) }
  val bubbleLabel: () -> String? = remember { { scrubLabel } }
  val bubble = remember {
    movableContentOf { bubbleBackdrop: GlassBackdropState? -> ScrubberBubble(bubbleBackdrop, bubbleLabel) }
  }

  // La posizione della lista che si vede: dal dito mentre lo si tiene, dalla lista altrimenti.
  val listFraction = {
    FluidFastScroll.fraction(target.fractionalFirstIndex, target.totalItems, target.visibleItems)
  }
  val thumbFraction: () -> Float = { if (scrubbing) scrubFraction else listFraction() }

  // L'ultima richiesta, e basta: scorrere a ogni evento del dito in una coroutine ciascuna le metteva in
  // coda, e la lista arrivava dove il dito era mezzo secondo prima. Un canale conflated tiene l'ultima.
  val requests = remember(target) { Channel<Float>(Channel.CONFLATED) }
  LaunchedEffect(target) {
    for (fraction in requests) {
      try {
        target.scrollToIndex(FluidFastScroll.requestedIndex(fraction, target.totalItems, target.visibleItems))
      } catch (rejected: CancellationException) {
        // F7.22: uno scorrimento più importante (un dito sulla lista) ha rifiutato il salto. Il giro delle richieste
        // resta vivo: senza, ogni salto dopo questo si perdeva.
        currentCoroutineContext().ensureActive()
      }
    }
  }

  // ENG-NEW-02a · Compare quando la lista scorre davvero (o la si tiene) e mai per un pull-to-refresh fermo a 0;
  // sparisce dopo un momento di quiete, mai col dito su.
  LaunchedEffect(target, reducedMotion) {
    var scrolledAwayFromTop = false
    snapshotFlow {
      val scrolling = target.isScrollInProgress
      val position = target.fractionalFirstIndex
      if (!scrolling) {
        scrolledAwayFromTop = false
      } else if (position > 0f) {
        scrolledAwayFromTop = true
      }
      FluidFastScroll.shouldShowThumb(
        isScrollInProgress = scrolling,
        scrubbing = scrubbing,
        fractionalFirstIndex = position,
        scrolledAwayFromTop = scrolledAwayFromTop,
      )
    }.distinctUntilChanged().collectLatest { active ->
      if (active) {
        if (reducedMotion) appearance.snapTo(1f) else appearance.animateTo(1f, FluidMotion.fadeIn(160))
      } else if (appearance.value > 0f) {
        delay(FluidMotion.FastScrollerHideMillis)
        if (reducedMotion) appearance.snapTo(0f) else appearance.animateTo(0f, FluidMotion.fadeOut(300))
      }
    }
  }

  // La maniglia e' una goccia: la pressione, la scala e lo squash dalla velocita' sono le molle della
  // ricetta. La sua posizione no: quella e' del dito (o della lista) e passa dal layer, mai dalla molla.
  val drag = remember(scope) {
    GlassDragAnimation(
      animationScope = scope,
      initialValue = 0f,
      valueRange = 0f..1f,
      visibilityThreshold = 0.001f,
      initialScale = 1f,
      pressedScale = FluidFastScrollerDefaults.PressedScale,
    )
  }
  val glassThumb = backdrop != null && isRenderEffectSupported()
  val currentGlassThumb by rememberUpdatedState(glassThumb)
  val currentReducedMotion by rememberUpdatedState(reducedMotion)
  val darkSurface = GlassDefaults.isDarkSurface()

  // Si prende solo quello che si vede: a maniglia nascosta il bordo e' della lista.
  val grabbable by remember { derivedStateOf { appearance.value > GrabbableFrom } }
  // F7.25: letto cosi', prendere la maniglia (`scrubbing`) non ricompone lo scorrimento rapido: e' gia' prendibile.
  val touchable by remember { derivedStateOf { grabbable || scrubbing } }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val trackPx = constraints.maxHeight.toFloat()
    val thumbPx = with(density) { FluidFastScrollerDefaults.ThumbHeight.toPx() }
    val travel = FluidFastScroll.travel(trackPx, thumbPx)
    val slidePx = with(density) { SlideIn.toPx() }
    val stripPx = with(density) { FluidFastScrollerDefaults.AccessibilityStrip.toPx() }
    val bubbleGapPx = with(density) {
      (FluidFastScrollerDefaults.ThumbWidth + FluidFastScrollerDefaults.EdgeInset + FluidFastScrollerDefaults.BubbleGap)
        .roundToPx()
    }

    // La striscia per TalkBack: sempre li', e senza tocchi (nessun modificatore di puntatore: quelli
    // passano alla lista sotto).
    Box(
      modifier = Modifier
        .align(Alignment.CenterEnd)
        .fillMaxHeight()
        .width(FluidFastScrollerDefaults.AccessibilityStrip)
        .semantics {
          this.contentDescription = contentDescription
          stateDescription = currentLabel(target.firstIndex).orEmpty()
          progressBarRangeInfo = ProgressBarRangeInfo(thumbFraction().coerceIn(0f, 1f), 0f..1f)
          setProgress { requested ->
            requests.trySend(requested.coerceIn(0f, 1f))
            true
          }
        },
    )

    // La bolla, a sinistra della maniglia, solo mentre la si trascina. Composta prima (F7.25): qui ci arriva gia' fatta.
    ScrubberBubbleHost(bubbleState) { bubble(backdrop) }
    AnimatedVisibility(
      visibleState = bubbleState,
      modifier = Modifier
        .align(Alignment.TopEnd)
        .layout { measurable, constraints ->
          val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = Constraints.Infinity))
          // R38 · MG-17 (R-3): la posizione della maniglia si legge nel piazzamento, mai in misura; con larghezza 0
          // `placeRelative` non specchia in RTL, quindi scegliamo esplicitamente il lato dalla `layoutDirection`.
          val x = if (layoutDirection == LayoutDirection.Rtl) bubbleGapPx else -(placeable.width + bubbleGapPx)
          layout(0, placeable.height) {
            val centre = thumbFraction() * travel + thumbPx / 2f
            placeable.place(x, (centre - placeable.height / 2f).roundToInt())
          }
        },
      enter = fadeIn(FluidMotion.fadeIn(110)) + scaleIn(initialScale = 0.94f, animationSpec = FluidMotion.snappy()),
      exit = fadeOut(FluidMotion.fadeOut(100)) + scaleOut(targetScale = 0.96f, animationSpec = FluidMotion.snappy()),
    ) {
      bubble(backdrop)
    }

    // La maniglia: la traslazione nel layer, PRIMA della goccia (che ha la sua scala nel proprio
    // `layerBlock`, e un layer scalato sopra un vetro rifrange cio' che non c'e' piu').
    Box(
      modifier = Modifier
        .align(Alignment.TopEnd)
        .padding(end = FluidFastScrollerDefaults.EdgeInset)
        .graphicsLayer {
          val amount = if (scrubbing) 1f else appearance.value
          alpha = amount
          translationY = thumbFraction() * travel
          val rtlSign = if (isRtl) -1f else 1f
          translationX = (1f - amount) * slidePx * rtlSign
        }
        .then(
          if (glassThumb) {
            Modifier.glassDrop(
              backdrop = backdrop!!.backdrop,
              drag = drag,
              lensSize = GlassDropLens.Slider,
              face = fluidFastScrollerThumbFace(darkSurface),
              squashDivisor = GlassDropRecipe.SquashDivisor,
              squashSigned = false,
              reducedMotion = { reducedMotion },
              shape = FluidCapsuleShape,
            )
          } else {
            Modifier
              .graphicsLayer {
                val swell = 1f + (FluidFastScrollerDefaults.PressedScale - 1f) * drag.pressProgress
                scaleX = swell
                scaleY = swell
              }
              .clip(FluidCapsuleShape)
              .background(fluidFastScrollerFallbackColor(scheme.surfaceContainerHigh, darkSurface))
          },
        )
        .size(FluidFastScrollerDefaults.ThumbWidth, FluidFastScrollerDefaults.ThumbHeight),
      contentAlignment = Alignment.Center,
    ) {
      FluidIcon(
        imageVector = FluidIcons.UnfoldMore,
        contentDescription = null,
        modifier = Modifier.size(ThumbGlyph),
        tint = scheme.onSurface.copy(alpha = 0.72f),
      )
    }

    // R36 · MG-04 · Il posto del dito: tutta la striscia da 48 dp ([FluidFastScroll.grabZone]), alta quanto la maniglia e
    // dove sta lei, sopra la goccia. La goccia da sola (28 dp, a 4 dp dal bordo) era un bersaglio troppo stretto. La
    // posizione si legge nel piazzamento, come la traslazione della maniglia nel layer: niente ricomposizioni mentre
    // scorre. Prende i tocchi alle stesse condizioni di prima ([touchable]): a maniglia nascosta il bordo e' della lista.
    Box(
      modifier = Modifier
        .layout { measurable, constraints ->
          val rtl = layoutDirection == LayoutDirection.Rtl
          val width = if (constraints.hasBoundedWidth) constraints.maxWidth else stripPx.roundToInt()
          val height = if (constraints.hasBoundedHeight) constraints.maxHeight else 0
          val size = FluidFastScroll.grabZone(width.toFloat(), stripPx, thumbTopPx = 0f, thumbPx = thumbPx, rtl = rtl)
          val placeable = measurable.measure(Constraints.fixed(size.width.roundToInt(), size.height.roundToInt()))
          layout(width, height) {
            val zone = FluidFastScroll.grabZone(width.toFloat(), stripPx, thumbFraction() * travel, thumbPx, rtl)
            placeable.place(zone.left.roundToInt(), zone.top.roundToInt())
          }
        }
        .then(
          if (touchable) {
            Modifier.pointerInput(target, travel) {
              awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // Un dito che ha la maniglia non e' di nessun altro: ne' della lista sotto, ne' del
                // gesto "indietro" della pagina.
                down.consume()
                val start = listFraction()
                var dragged = 0f
                val immediate = target as? ImmediateFluidFastScrollTarget
                val scrollKey = immediate?.scrollKey
                val startIndex = FluidFastScroll.requestedIndex(start, target.totalItems, target.visibleItems)
                var lastTargetIndex = startIndex
                val initialLabel = currentLabel(startIndex)
                var lastHapticLabel = initialLabel
                scrubFraction = start
                scrubLabel = initialLabel
                scrubbing = true
                if (scrollKey != null) FluidFastScrollRegistry.begin(scrollKey)
                bubbleState.targetState = !initialLabel.isNullOrBlank()
                if (currentGlassThumb && !currentReducedMotion) drag.snapToValue(start)
                drag.press()
                haptics.play(FluidHapticEvent.GestureStart)
                try {
                  while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    // Il movimento prima del consumo: dopo, `positionChange()` vale zero.
                    val moved = change.positionChangeIgnoreConsumed().y
                    change.consume()
                    if (change.changedToUpIgnoreConsumed() || !change.pressed) break
                    dragged += moved
                    val fraction = FluidFastScroll.scrubbedFraction(start, dragged, travel)
                    scrubFraction = fraction
                    if (currentGlassThumb && !currentReducedMotion) drag.updateValue(fraction)
                    // R38 · MG-17: un indice solo (`requestedIndex`) guida sia il salto della lista/griglia sia la bolla,
                    // evitando disallineamenti in fondo e chiamate ripetute sullo stesso indice. Sui bersagli Compose il
                    // salto avviene nello stesso fotogramma (`requestScrollToItem`), senza ritardo del canale.
                    val targetIndex = FluidFastScroll.requestedIndex(fraction, target.totalItems, target.visibleItems)
                    if (targetIndex != lastTargetIndex) {
                      lastTargetIndex = targetIndex
                      if (immediate != null) {
                        immediate.requestScrollToIndex(targetIndex)
                      } else {
                        requests.trySend(fraction)
                      }
                      val next = currentLabel(targetIndex)
                      if (FluidFastScroll.labelCrossed(lastHapticLabel, next)) haptics.play(FluidHapticEvent.Tick)
                      lastHapticLabel = next
                      if (!next.isNullOrBlank()) {
                        scrubLabel = next
                        bubbleState.targetState = true
                      } else {
                        bubbleState.targetState = false
                      }
                    }
                  }
                } finally {
                  if (scrollKey != null) FluidFastScrollRegistry.end(scrollKey)
                  scrubbing = false
                  bubbleState.targetState = false
                  drag.release()
                }
              }
            }
          } else {
            Modifier
          },
        ),
    )
  }
}

/** [FluidFastScroller] su una `LazyColumn` o `LazyRow`. */
@Composable
fun FluidFastScroller(
  state: LazyListState,
  label: (index: Int) -> String?,
  modifier: Modifier = Modifier,
  backdrop: GlassBackdropState? = null,
  minItems: Int = FluidFastScrollerDefaults.MinItems,
  contentDescription: String = LocalFluidLabels.current.fastScroll,
) {
  FluidFastScroller(rememberFluidFastScrollTarget(state), label, modifier, backdrop, minItems, contentDescription)
}

/** [FluidFastScroller] su una `LazyVerticalGrid`. */
@Composable
fun FluidFastScroller(
  state: LazyGridState,
  label: (index: Int) -> String?,
  modifier: Modifier = Modifier,
  backdrop: GlassBackdropState? = null,
  minItems: Int = FluidFastScrollerDefaults.MinItems,
  contentDescription: String = LocalFluidLabels.current.fastScroll,
) {
  FluidFastScroller(rememberFluidFastScrollTarget(state), label, modifier, backdrop, minItems, contentDescription)
}

/**
 * F7.25 · Dove la bolla dello scorrimento rapido aspetta, gia' composta, quando non si vede: la misura (testo e caratteri
 * pronti) ma non la posa, quindi non si disegna e non cattura lo sfondo. La sonda del suo vetro non ha una posizione:
 * dalla F7.25e (review R3, difetto 1) non si iscrive alla pagina e non chiede letture finché la bolla non è posata.
 * Prima ci riprovava a ogni ridisegno della pagina, a vuoto. Fuori dall'albero di TalkBack. La tiene solo quando l'`AnimatedVisibility` della bolla non la mostra e non
 * la sta togliendo: [content] e' la stessa `movableContentOf`, e passa da un posto all'altro senza ricomporsi.
 */
@Composable
private fun ScrubberBubbleHost(state: MutableTransitionState<Boolean>, content: @Composable () -> Unit) {
  if (!state.currentState && !state.targetState) {
    Layout(content = content, modifier = Modifier.clearAndSetSemantics {}) { measurables, constraints ->
      val loose = constraints.copy(minWidth = 0, minHeight = 0, maxWidth = Constraints.Infinity)
      for (measurable in measurables) measurable.measure(loose)
      layout(0, 0) {}
    }
  }
}

/** La bolla dello scorrimento rapido: il vetro dei pannelli, compatto, con l'etichetta di [label]. */
@Composable
private fun ScrubberBubble(backdrop: GlassBackdropState?, label: () -> String?) {
  val colors = MaterialTheme.colorScheme
  val tint = GlassDefaults.panelTint()
  ScrubberBubbleText(
    label = label,
    modifier = Modifier
      .then(
        if (backdrop != null && isRenderEffectSupported()) {
          // Un pannello flottante come tutti: la pellicola e l'ottica sono quelle di ogni pannello,
          // compatto (e' una pastiglia) e sopra una pagina che nessuno scrim ha sfocato, quindi il
          // testo che passa dietro lo deve nascondere la sfocatura.
          Modifier.glassSurface(
            state = backdrop,
            tint = tint,
            shape = FluidCapsuleShape,
            role = GlassRole.Modal,
            optics = GlassDefaults.panelOptics(compact = true, overSharpPage = true),
          )
        } else {
          Modifier
            .clip(FluidCapsuleShape)
            .background(colors.surfaceContainerHigh.copy(alpha = 0.96f))
        },
      )
      .padding(horizontal = 14.dp, vertical = 8.dp),
    color = colors.onSurface,
  )
}

/** Il testo della bolla: l'unico punto che legge l'etichetta (F7.25), cosi' un'etichetta nuova non ricompone il vetro. */
@Composable
private fun ScrubberBubbleText(label: () -> String?, modifier: Modifier, color: androidx.compose.ui.graphics.Color) {
  Text(
    text = label().orEmpty(),
    modifier = modifier,
    style = MaterialTheme.typography.titleSmall,
    fontWeight = FontWeight.SemiBold,
    color = color,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
  )
}

/** Da quando la maniglia si prende: appena si vede, non a meta' dissolvenza di un'uscita. */
private const val GrabbableFrom = 0.3f

/** Di quanto la maniglia entra di lato mentre compare. */
private val SlideIn = 12.dp

/** L'icona sulla maniglia. */
private val ThumbGlyph = 22.dp

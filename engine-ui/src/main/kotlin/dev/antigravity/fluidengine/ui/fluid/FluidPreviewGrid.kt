package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.theme.LocalFluidStatusBarSide
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.ui.theme.fluidOpaqueThemeBackground
import kotlinx.coroutines.launch

/**
 * Un gruppo della [FluidPreviewGrid]: un'intestazione ([title], per esempio il mese) e i suoi elementi. [title] null:
 * nessuna intestazione (una griglia sola, gli screenshot di un'app). [key] dev'essere stabile e unica.
 */
@Immutable
class FluidPreviewGridSection<T>(
  val key: Any,
  val title: String?,
  val items: List<T>,
)

/** I numeri della griglia di anteprime (F8.4, la scheda `griglia-media`). */
object FluidPreviewGridDefaults {
  /**
   * Le densita' di serie: 3, 5 e 9 colonne, quelle di Foto su iPhone in verticale (iOS 17–26: «Tutte le foto» parte a
   * 5, si pizzica a 3 e a 9; in iOS 18 si arriva anche a 13 e a «zoom piu' lontano», che qui non c'e'). Fiducia alta
   * sui tre numeri, presi dalla guida dell'iPhone e dalle schermate.
   */
  val Columns: List<Int> = listOf(3, 5, 9)

  /** La densita' di partenza, come indice in [Columns]: 5 colonne, come Foto. */
  const val InitialDensity: Int = 1

  /**
   * Lo spazio fra le celle: 2 dp. Foto lascia ~2 pt fra le miniature a ogni densita' (misurato a occhio sulle
   * schermate di iOS 26 della guida dell'iPhone, 2026-11-24, fiducia media).
   */
  val Spacing: Dp = 2.dp

  /**
   * Il pizzico cambia densita' a meta' strada (in scala geometrica) fra una densita' e l'altra: da 5 a 3 colonne,
   * quando le dita hanno ingrandito di √(5/3) ≈ 1,29. A occhio, 2026-11-24: in Foto il cambio avviene durante il
   * pizzico, non al rilascio, e la griglia continua a seguire le dita dopo il cambio.
   */
  const val SwitchAtFraction: Float = 0.5f

  /**
   * Il ritorno della scala dopo il pizzico: smorzamento 0,86, rigidezza 380 (a occhio, 2026-11-24: in Foto la griglia
   * si assesta in ~300 ms senza rimbalzo visibile).
   */
  val Settle: SpringSpec<Float> = spring(dampingRatio = 0.86f, stiffness = 380f, visibilityThreshold = 0.001f)

  /**
   * Il velo sulle celle non scelte a tetto pieno (F8.14): il colore della pagina al 55%. A occhio, 25 novembre 2026, sul
   * selettore di foto di iOS con `selectionLimit`: le foto che non si possono piu' aggiungere restano leggibili ma spente.
   */
  const val LimitVeilAlpha: Float = 0.55f

  /**
   * Quanto il dito deve allargare o stringere prima che il pizzico sia della griglia e non uno scorrimento a due dita:
   * il 4% della distanza fra le dita. A occhio, 2026-11-24.
   */
  const val PinchSlop: Float = 0.04f
}

/**
 * Lo stato di una [FluidPreviewGrid]: dove scorre ([gridState]) e a che densita' sta ([density], un indice nelle
 * colonne della griglia). Salvabile: dopo una rotazione la griglia torna allo stesso punto e alla stessa densita'.
 */
@Stable
class FluidPreviewGridState(
  initialDensity: Int = FluidPreviewGridDefaults.InitialDensity,
  initialFirstVisibleItemIndex: Int = 0,
  initialFirstVisibleItemScrollOffset: Int = 0,
) {
  val gridState: LazyGridState = LazyGridState(initialFirstVisibleItemIndex, initialFirstVisibleItemScrollOffset)

  /** La densita' di adesso, come indice nelle colonne della griglia. La cambia il pizzico; l'app puo' scriverla. */
  var density: Int by mutableIntStateOf(initialDensity)

  /**
   * La scala che la griglia ha adesso sotto le dita (1 a riposo): legge il disegno, non la composizione. Per le prove e
   * per chi disegna qualcosa sopra la griglia che deve seguirla.
   */
  val pinchScale: Float get() = scale.value

  internal val scale = Animatable(1f)
  internal var focal by mutableStateOf(Offset.Zero)

  companion object {
    val Saver: Saver<FluidPreviewGridState, *> = listSaver(
      save = { listOf(it.density, it.gridState.firstVisibleItemIndex, it.gridState.firstVisibleItemScrollOffset) },
      restore = { FluidPreviewGridState(it[0], it[1], it[2]) },
    )
  }
}

/** Uno stato di [FluidPreviewGrid] che sopravvive alla rotazione. */
@Composable
fun rememberFluidPreviewGridState(initialDensity: Int = FluidPreviewGridDefaults.InitialDensity): FluidPreviewGridState =
  rememberSaveable(saver = FluidPreviewGridState.Saver) { FluidPreviewGridState(initialDensity) }

/**
 * R38 · MG-13 · Indice pigro delle sezioni della griglia: niente appiattimento O(N) né scansioni su [itemKey]. Con una
 * sola sezione senza testata è pura aritmetica degli indici O(1); con più sezioni o con testate tiene solo le somme
 * parziali di lunghezza S (`sections.size`) e risolve l'indice in O(log S).
 */
private class PreviewGridLayout<T>(
  val sections: List<FluidPreviewGridSection<T>>,
  val withHeaders: Boolean,
) {
  val isSingleHeaderless: Boolean = sections.size == 1 && !withHeaders
  val totalCount: Int
  private val sectionStarts: IntArray?

  init {
    if (sections.isEmpty()) {
      totalCount = 0
      sectionStarts = null
    } else if (isSingleHeaderless) {
      totalCount = sections[0].items.size
      sectionStarts = null
    } else {
      val starts = IntArray(sections.size + 1)
      var offset = 0
      for (s in sections.indices) {
        starts[s] = offset
        if (withHeaders) offset += 1
        offset += sections[s].items.size
      }
      starts[sections.size] = offset
      totalCount = offset
      sectionStarts = starts
    }
  }

  fun isHeader(index: Int): Boolean {
    if (!withHeaders || index < 0 || index >= totalCount) return false
    val starts = sectionStarts ?: return false
    val s = sectionIndexOf(starts, index)
    return index == starts[s]
  }

  fun sectionItemStart(sectionIndex: Int): Int {
    if (isSingleHeaderless) return 0
    val starts = sectionStarts ?: return 0
    return starts[sectionIndex] + if (withHeaders) 1 else 0
  }

  /**
   * R38 · MG-13 (R-4b) · Risolve la chiave dell'elemento a [index] distinguendo indici fuori gamma o intestazioni
   * (`null`) da un elemento legittimamente `null` di una `List<T?>` paginata (nessun `!!`).
   */
  fun <K : Any> keyAt(index: Int, cache: PreviewKeyCache<K>, itemKey: (T) -> K): K? {
    if (index < 0 || index >= totalCount) return null
    if (isSingleHeaderless) {
      val items = sections[0].items
      if (index >= items.size) return null
      return cache.get(index, { items[index] }, itemKey)
    }
    val starts = sectionStarts ?: return null
    val s = sectionIndexOf(starts, index)
    val local = index - starts[s] - if (withHeaders) 1 else 0
    if (local < 0) return null
    val items = sections[s].items
    if (local >= items.size) return null
    return cache.get(index, { items[local] }, itemKey)
  }

  fun dateLabelAt(index: Int, dateLabel: ((T) -> String?)?): String? {
    if (index < 0 || index >= totalCount) return null
    if (isSingleHeaderless) {
      val section = sections[0]
      return dateLabel?.invoke(section.items[index]) ?: section.title
    }
    val starts = sectionStarts ?: return null
    val s = sectionIndexOf(starts, index)
    val section = sections[s]
    val local = index - starts[s] - if (withHeaders) 1 else 0
    return if (local >= 0) {
      dateLabel?.invoke(section.items[local]) ?: section.title
    } else {
      section.items.firstOrNull()?.let { dateLabel?.invoke(it) } ?: section.title
    }
  }

  fun scrollLabelAt(
    index: Int,
    fastScrollLabel: ((T) -> String?)?,
    dateLabel: ((T) -> String?)?,
  ): String? {
    if (index < 0 || index >= totalCount) return null
    if (isSingleHeaderless) {
      val section = sections[0]
      val item = section.items[index]
      return fastScrollLabel?.invoke(item) ?: dateLabel?.invoke(item) ?: section.title
    }
    val starts = sectionStarts ?: return null
    val s = sectionIndexOf(starts, index)
    val section = sections[s]
    val local = index - starts[s] - if (withHeaders) 1 else 0
    return if (local >= 0) {
      val item = section.items[local]
      fastScrollLabel?.invoke(item) ?: dateLabel?.invoke(item) ?: section.title
    } else {
      section.title
    }
  }

  private fun sectionIndexOf(starts: IntArray, index: Int): Int {
    var lo = 0
    var hi = sections.size - 1
    while (lo <= hi) {
      val mid = (lo + hi) ushr 1
      if (starts[mid] <= index) {
        if (index < starts[mid + 1]) return mid
        lo = mid + 1
      } else {
        hi = mid - 1
      }
    }
    return (sections.size - 1).coerceAtLeast(0)
  }
}

/**
 * R38 · MG-13 / MG-17 (R-4) · Cache locale a indirizzamento diretto (1024 voci) per `itemKey`: evita di ricalcolare
 * chiavi costose (es. UUID stringa) più volte sullo stesso indice tra la mappa `NearestRangeKeyIndexMap`, la misura
 * della cella e la selezione durante il trascinamento veloce su 100.000 elementi. Legge sempre l'elemento corrente e
 * verifica `items[slot] == item`, così anche `AbstractList` paginate/reattive (es. su `SnapshotStateMap`) non ricevono
 * mai chiavi stantie pur mantenendo costo O(1) sulle celle composte.
 */
private class PreviewKeyCache<K : Any> {
  private val indices = IntArray(CacheSize) { -1 }
  private val items = Array<Any?>(CacheSize) { EmptyItem }
  private val keys = arrayOfNulls<Any>(CacheSize)

  @Suppress("UNCHECKED_CAST")
  fun <T> get(flatIndex: Int, readItem: () -> T, itemKey: (T) -> K): K {
    val slot = flatIndex and CacheMask
    val item = readItem()
    if (indices[slot] == flatIndex && items[slot] == item) {
      val cached = keys[slot]
      if (cached != null) return cached as K
    }
    val key = itemKey(item)
    indices[slot] = flatIndex
    items[slot] = item
    keys[slot] = key
    return key
  }

  private companion object {
    const val CacheSize = 1024
    const val CacheMask = CacheSize - 1
    val EmptyItem = Any()
  }
}

/**
 * Una griglia di anteprime: foto e video, ma anche file, allegati, screenshot (la scheda `griglia-media` con la nota di
 * Alessio: «più in generale una griglia di anteprime, non solo di foto e video ma anche di file, configurabile
 * all'applicazione dell'app»). Il riferimento e' la libreria di Foto.
 *
 * - **Il pizzico fra le densita'** ([columns], di serie 3, 5 e 9). Due dita che si allargano ingrandiscono la griglia
 *   attorno al punto fra le dita; a meta' strada verso la densita' vicina la griglia **cambia colonne restando sul
 *   punto**: l'elemento sotto le dita resta sotto le dita, alla stessa altezza dentro la sua cella, e la griglia
 *   continua a seguire le dita. Al rilascio torna in scala 1 con una molla. Un tic a ogni cambio. TalkBack ha le azioni
 *   «Più colonne» e «Meno colonne».
 * - **La selezione trascinando** con [selection] ([fluidDragSelection]): in modo selezione un dito che va di lato
 *   sceglie in fila, la pressione lunga entra nella selezione; un tocco in modo selezione sceglie o toglie una cella.
 *   Le celle scelte portano il segno ([FluidSelectionMark]).
 * - **La testata come Foto di iOS 26** (scelta di Alessio del 24 novembre 2026, «Come Foto»), con [title]: il titolo
 *   grande e sotto la data degli elementi in cima ([dateLabel]) stanno **sopra le foto**, che scorrono fin sotto la barra
 *   di stato; i tasti ([navigation], [actions]) sono vetro che galleggia sulle foto e le rifrange; un velo scuro che
 *   sfuma verso il basso tiene leggibile il bianco del titolo. Niente fascia ferma: i gruppi non hanno un'intestazione
 *   che resta in alto, la data in testata dice dove si e'.
 * - **La data cambia secondo chi muove la griglia** (regola di Alessio del 24 novembre 2026: ciò che muove il dito
 *   resta nitido, si sfoca solo ciò che muove l'app da sola). Col dito sulla griglia (trascinamento, pizzico,
 *   scorrimento rapido, selezione) la data nuova arriva nitida, di colpo; quando la griglia corre da sola (l'inerzia di
 *   un lancio, uno scorrimento chiesto dall'app) entra sfocata, come ogni contenuto che cambia identità (R7).
 * - **Le intestazioni dei gruppi**, se l'app le vuole ([header]), stanno nella griglia come una riga che scorre, mai
 *   ferme in alto.
 * - **Lo scorrimento rapido** ([FluidFastScroller]) con l'etichetta ([fastScrollLabel], per esempio la data); senza
 *   etichetta propria dice la data della testata, o il titolo del gruppo.
 *
 * **Cosa sceglie l'app.** Le colonne, la proporzione delle celle ([cellAspectRatio], 1 quadrata), la testata e i suoi
 * tasti, le intestazioni in linea ([header], di serie nessuna), il contenuto della cella ([cell]): la griglia non sa se e' una foto, un video o un
 * PDF. La miniatura la da' l'app: per i file, `rememberFluidFileThumbnail` di `engine-viewer`, che la carica fuori dal
 * disegno e la tiene nella sua cache a memoria limitata.
 *
 * **Memoria e costo.** La griglia non tiene immagini sue: le celle fuori dallo schermo escono dalla composizione (una
 * `LazyVerticalGrid`, senza elementi precomposti oltre quelli di Compose), quindi una miniatura vive solo finche' la
 * sua cella e' vicina alla vista, e la cache e' quella delle miniature. Scorrendo, una cella ferma non ricompone: la
 * scelta la legge solo quando cambia, la scala del pizzico solo il disegno.
 *
 * @param sections i gruppi, nell'ordine (un gruppo solo con `title` null per una griglia semplice); la chiave di un
 *   gruppo entra, come testo, nella chiave della sua intestazione.
 * @param itemKey la chiave stabile di un elemento (un id, non l'indice): come ogni chiave di una lista pigra di
 *   Android dev'essere salvabile in un `Bundle` (un numero, una stringa).
 * @param state la densita' e lo scorrimento ([rememberFluidPreviewGridState]).
 * @param columns le densita' fra cui si pizzica, dalla piu' grande alla piu' fitta.
 * @param selection la selezione, se la griglia ne ha una.
 * @param inSelectionMode il modo selezione: di serie vero quando qualcosa e' scelto; un'app col tasto «Seleziona» lo
 *   tiene vero anche con zero elementi (in modo selezione il tocco sceglie, il dito di lato sceglie in fila).
 * @param onItemClick il tocco fuori dal modo selezione (apri nel visore).
 * @param fastScrollLabel l'etichetta dello scorrimento rapido per un elemento; null: [dateLabel], o il titolo del gruppo.
 * @param header l'intestazione di un gruppo, in linea (scorre con la griglia); null, di serie: nessuna intestazione.
 *   [FluidPreviewGridHeader] e' quella pronta.
 * @param title il titolo grande della testata come Foto («Libreria», «12 selezionate»); null: nessuna testata, la
 *   griglia e' solo la griglia (dentro una pagina che ha gia' la sua barra).
 * @param dateLabel la data (o l'etichetta) degli elementi in cima, sotto il titolo; null: il titolo del gruppo in cima.
 *   Come Foto, la data media della lingua: `FluidFormat.date(giorno)` di engine-foundation («13 lug 2025», «Jul 13,
 *   2025»), dalle ICU di Android. Non `java.time` (su Android scrive «13 Lug 2025») e non un formato scritto a mano.
 * @param navigation il tasto a sinistra della testata (indietro), di solito un `FluidGlassIconButton`: con lui la riga
 *   dei tasti sta sopra il titolo, come in una pagina figlia di iOS; senza, titolo e tasti stanno sulla stessa riga, come
 *   in Foto.
 * @param actions i tasti a destra della testata («Seleziona»), di solito `FluidGlassButton`: rifrangono le foto.
 * @param titleOnPhotos vero (di serie) se sotto la testata ci sono foto: titolo e data bianchi su un velo scuro, come
 *   Foto, e le icone della barra di stato chiare finché le foto le passano sotto. Falso per una griglia su una pagina chiara (file, allegati con il nome sotto): titolo e data
 *   nell'inchiostro del tema su un velo del colore del fondo, come il bordo di scorrimento di una pagina (visto sul
 *   tablet il 24 novembre: il bianco su una pagina chiara non si leggeva).
 * @param numbered le scelte portano il loro **numero d'ordine** al posto della spunta (F8.14, la selezione ordinata del
 *   selettore di foto, come `PHPickerConfiguration.Selection.ordered` di iOS): il primo toccato e' 1. Togliendo una
 *   scelta, quelle dopo scalano di uno e il numero scorre sfocato ([FluidSelectionMark] con `number`). L'ordine e' quello
 *   di [FluidSelectionState] (la forma esplicita tiene l'ordine delle scelte).
 * @param onItemLongPress la pressione lunga su una cella (F8.14: l'anteprima a tutto schermo del selettore, come la
 *   pressione lunga del selettore di iOS). Con lei la pressione lunga non entra piu' nella selezione trascinando: si sceglie
 *   in fila col dito di lato, in modo selezione. Null, di serie: la pressione lunga e' della selezione, come prima.
 * @param cell il contenuto di una cella: riempie la cella (`fillMaxSize`), che ritaglia e porta il segno. A tetto pieno
 *   ([FluidSelectionState.atLimit], F8.14) le celle non scelte hanno sopra un velo del colore della pagina, come le foto
 *   che non si possono piu' aggiungere nel selettore di iOS.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun <T, K : Any> FluidPreviewGrid(
  sections: List<FluidPreviewGridSection<T>>,
  itemKey: (T) -> K,
  modifier: Modifier = Modifier,
  state: FluidPreviewGridState = rememberFluidPreviewGridState(),
  columns: List<Int> = FluidPreviewGridDefaults.Columns,
  cellAspectRatio: Float = 1f,
  spacing: Dp = FluidPreviewGridDefaults.Spacing,
  contentPadding: PaddingValues = PaddingValues(0.dp),
  selection: FluidSelectionState<K>? = null,
  inSelectionMode: Boolean = selection?.isActive == true,
  onItemClick: ((T) -> Unit)? = null,
  fastScrollLabel: ((T) -> String?)? = null,
  header: (@Composable (FluidPreviewGridSection<T>) -> Unit)? = null,
  labels: FluidPreviewGridLabels = FluidPreviewGridLabels.of(fluidLanguage()),
  title: String? = null,
  dateLabel: ((T) -> String?)? = null,
  navigation: (@Composable () -> Unit)? = null,
  actions: (@Composable RowScope.() -> Unit)? = null,
  titleOnPhotos: Boolean = true,
  numbered: Boolean = false,
  onItemLongPress: ((T) -> Unit)? = null,
  cell: @Composable BoxScope.(item: T, selected: Boolean) -> Unit,
) {
  require(columns.isNotEmpty()) { "FluidPreviewGrid: servono delle colonne" }
  val density = state.density.coerceIn(0, columns.size - 1)
  // Una densita' salvata che le colonne di oggi non hanno (un ripristino dopo un aggiornamento dell'app, un valore
  // scritto dall'app): la si corregge anche nello stato, perche' chi lo legge e le azioni di TalkBack contano da li' (R2).
  if (density != state.density) SideEffect { if (state.density !in columns.indices) state.density = density }
  val count = columns[density]
  val withHeaders = header != null
  // R38 · MG-13: zero lavoro O(N) sul thread principale — né lista appiattita né scansione preventiva di itemKey.
  val layout = remember(sections, withHeaders) { PreviewGridLayout(sections, withHeaders) }
  val keyCache = remember(sections, itemKey) { PreviewKeyCache<K>() }
  val currentLayout by rememberUpdatedState(layout)
  val currentKeyCache by rememberUpdatedState(keyCache)
  val currentItemKey by rememberUpdatedState(itemKey)
  val currentFastScrollLabel by rememberUpdatedState(fastScrollLabel)
  val currentColumns by rememberUpdatedState(columns)
  val currentMode by rememberUpdatedState(inSelectionMode)
  val haptics = LocalFluidHaptics.current
  val currentHaptics by rememberUpdatedState(haptics)
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val currentReduced by rememberUpdatedState(reducedMotion)
  val scope = rememberCoroutineScope()
  val layoutDirection = LocalLayoutDirection.current
  val px = LocalDensity.current
  val spacingPx = with(px) { spacing.toPx() }
  val padStartPx = with(px) { contentPadding.calculateStartPadding(layoutDirection).toPx() }
  val padEndPx = with(px) { contentPadding.calculateEndPadding(layoutDirection).toPx() }
  var size by remember { mutableStateOf(IntSize.Zero) }
  val grid = state.gridState

  /** L'altezza di una cella a [n] colonne. */
  fun cellHeight(n: Int): Float {
    val w = (size.width - padStartPx - padEndPx - spacingPx * (n - 1)) / n
    return w / cellAspectRatio
  }

  /** Cambia densita' tenendo l'elemento sotto [focal] alla stessa altezza dentro la sua cella. */
  fun switchTo(next: Int, focal: Offset) {
    val from = state.density.coerceIn(0, currentColumns.size - 1)
    if (next == from || next !in currentColumns.indices) return
    val info = grid.layoutInfo
    val shift = -info.viewportStartOffset
    val hit = info.visibleItemsInfo.firstOrNull { item ->
      val top = item.offset.y + shift
      focal.y >= top && focal.y < top + item.size.height &&
        (currentLayout.isHeader(item.index) || (focal.x >= item.offset.x && focal.x < item.offset.x + item.size.width))
    } ?: info.visibleItemsInfo.firstOrNull()
    if (hit != null) {
      val top = hit.offset.y + shift
      val fraction = if (hit.size.height > 0) ((focal.y - top) / hit.size.height).coerceIn(0f, 1f) else 0f
      val isItem = !currentLayout.isHeader(hit.index)
      val newHeight = if (isItem) cellHeight(currentColumns[next]) else hit.size.height.toFloat()
      // La riga dell'elemento in cima a dove deve stare: sopra il punto delle dita della stessa frazione della cella.
      val desiredTop = focal.y - fraction * newHeight - shift
      grid.requestScrollToItem(hit.index, -desiredTop.toInt())
    }
    state.density = next
    currentHaptics.play(FluidHapticEvent.Tick)
  }

  // F8.43: il gesto è in un punto solo (fluidPinchDensityGesture), lo stesso di fluidPinchColumns per le pagine.
  val pinch = Modifier.pointerInput(cellAspectRatio, spacingPx, padStartPx, padEndPx) {
    fluidPinchDensityGesture(
      density = { state.density },
      columns = { currentColumns },
      scale = state.scale,
      reduced = { currentReduced },
      scope = scope,
      onFocal = { state.focal = it },
      switchTo = { next, focal -> switchTo(next, focal) },
    )
  }

  val selectionModifier = if (selection != null) {
    Modifier.fluidDragSelection(
      selection = selection,
      gridState = grid,
      keyAt = { index -> currentLayout.keyAt(index, currentKeyCache, currentItemKey) },
      // F8.14: la pressione lunga che apre l'anteprima non entra anche nella selezione.
      startWithLongPress = onItemLongPress == null,
      inSelectionMode = inSelectionMode,
    )
  } else {
    Modifier
  }

  val showScroller by remember(grid) { derivedStateOf { grid.layoutInfo.totalItemsCount > 0 } }
  val currentDateLabel by rememberUpdatedState(dateLabel)
  // Chi muove la griglia: un dito giu' (trascinamento, pizzico, scorrimento rapido, selezione) o la griglia da sola.
  // Scritto solo quando cambia: due scritture per gesto.
  val finger = remember { mutableStateOf(false) }
  val fingerWatch = if (title != null) {
    Modifier.pointerInput(Unit) {
      awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        finger.value = true
        do {
          val event = awaitPointerEvent(PointerEventPass.Initial)
        } while (event.changes.any { it.pressed })
        finger.value = false
      }
    }
  } else {
    Modifier
  }
  // La data della testata: quella degli elementi in cima. Ricompone solo quando cambia.
  val topDate by remember(grid) {
    derivedStateOf {
      currentLayout.dateLabelAt(grid.firstVisibleItemIndex, currentDateLabel)
    }
  }
  val chromeBackdrop = if (title != null) rememberGlassBackdrop() else null

  // Le icone della barra di stato sopra le foto (F8.4b, dalla tavola contro Foto): chiare finché le foto passano sotto la
  // barra di stato, come in Foto, e di nuovo quelle del tema quando le foto non ci sono piu', quando la testata non e'
  // sulle foto ([titleOnPhotos] falso) o quando la griglia se ne va. La richiesta passa dal lato della barra di stato del
  // tema ([LocalFluidStatusBarSide]): lo stesso punto della barra in alto di una schermata che scurisce sopra un
  // contenuto scuro, cosi' una chiede e l'altra rende senza pestarsi i piedi.
  val statusBarSide = LocalFluidStatusBarSide.current
  if (statusBarSide != null && title != null && titleOnPhotos) {
    val statusTopPx = WindowInsets.statusBars.getTop(LocalDensity.current)
    val photosUnderStatusBar by remember(grid, statusTopPx) {
      derivedStateOf {
        val info = grid.layoutInfo
        val first = info.visibleItemsInfo.firstOrNull() ?: return@derivedStateOf false
        // In cima alla griglia, nelle coordinate del contenitore: sotto la barra di stato se parte sopra il suo bordo.
        first.offset.y - info.viewportStartOffset < maxOf(statusTopPx, 1)
      }
    }
    val owner = remember { Any() }
    DisposableEffect(statusBarSide, owner, photosUnderStatusBar) {
      if (photosUnderStatusBar) statusBarSide.claim(owner, darkUnder = true) else statusBarSide.release(owner)
      onDispose { statusBarSide.release(owner) }
    }
  }
  Box(
    modifier
      .onSizeChanged { size = it }
      .then(fingerWatch)
      .semantics {
        customActions = listOf(
          CustomAccessibilityAction(labels.fewerColumns) {
            val next = state.density - 1
            if (next >= 0) { state.density = next; true } else false
          },
          CustomAccessibilityAction(labels.moreColumns) {
            val next = state.density + 1
            if (next < currentColumns.size) { state.density = next; true } else false
          },
        )
      },
  ) {
    LazyVerticalGrid(
      columns = GridCells.Fixed(count),
      state = grid,
      contentPadding = contentPadding,
      horizontalArrangement = Arrangement.spacedBy(spacing),
      verticalArrangement = Arrangement.spacedBy(spacing),
      modifier = Modifier
        .fillMaxSize()
        .then(if (chromeBackdrop != null) Modifier.glassBackdropSource(chromeBackdrop) else Modifier)
        .then(pinch)
        .then(selectionModifier)
        .graphicsLayer {
          val s = state.scale.value
          scaleX = s
          scaleY = s
          val f = state.focal
          transformOrigin = if (size.width > 0 && size.height > 0) {
            TransformOrigin(f.x / size.width, f.y / size.height)
          } else {
            TransformOrigin.Center
          }
        },
    ) {
      val singleSection = sections.size == 1
      for ((sectionIndex, section) in sections.withIndex()) {
        if (header != null) {
          // In linea, mai ferma in alto (F8.4b, «Come Foto»): la testata dice gia' dove si e'.
          item(
            key = "fluid-preview-header:${section.key}",
            span = { GridItemSpan(maxLineSpan) },
            contentType = HeaderContentType,
          ) {
            header(section)
          }
        }
        val sectionBase = layout.sectionItemStart(sectionIndex)
        // R38 · MG-13: niente `span = { GridItemSpan(1) }` sulle celle: in Compose mantiene `hasCustomSpans = false`
        // quando non ci sono intestazioni, evitando il cammino O(N) dello span layout sui salti a 100.000 elementi.
        // Con più sezioni la chiave della griglia include `section.key` per reggere elementi ripetuti senza scansioni O(N).
        items(
          count = section.items.size,
          key = if (singleSection) {
            { i -> keyCache.get(sectionBase + i, { section.items[i] }, currentItemKey) }
          } else {
            { i -> "fluid-preview-cell:${section.key}:${keyCache.get(sectionBase + i, { section.items[i] }, currentItemKey)}" }
          },
          contentType = { CellContentType },
        ) { i ->
          val item = section.items[i]
          val selecting = selection != null && inSelectionMode
          val key = if (selection != null) {
            remember(sectionBase + i, item, keyCache, currentItemKey) {
              keyCache.get(sectionBase + i, { item }, currentItemKey)
            }
          } else {
            null
          }
          val selectedState = if (selection != null && key != null) {
            remember(key, selection) { derivedStateOf { selection.isSelected(key) } }
          } else {
            null
          }
          val selected = selectedState?.value == true
          val currentItem by rememberUpdatedState(item)
          val longPress = onItemLongPress
          val click: () -> Unit = {
            if (selection != null && key != null && currentMode) selection.toggle(key) else onItemClick?.invoke(currentItem)
          }
          Box(
            Modifier
              .fillMaxWidth()
              .aspectRatio(cellAspectRatio)
              // F7.29: il ritaglio nel disegno, non un layer: ogni cella che entra scorrendo ne creava uno in più.
              .then(FluidClipToBoundsInDraw)
              .then(
                if (longPress == null) {
                  Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = if (selecting) Role.Checkbox else null,
                    onClick = click,
                  )
                } else {
                  Modifier.combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = if (selecting) Role.Checkbox else null,
                    onLongClick = {
                      currentHaptics.play(FluidHapticEvent.GestureStart)
                      longPress(currentItem)
                    },
                    onClick = click,
                  )
                },
              )
              .then(
                // R38 · MG-11: in modo selezione ogni cella è una casella con stato (`Role.Checkbox` + `toggleableState`),
                // modello `FluidAvatar`. Fuori dal modo selezione il comportamento resta identico.
                if (selecting) {
                  Modifier.semantics {
                    role = Role.Checkbox
                    toggleableState = ToggleableState(selected)
                  }
                } else {
                  Modifier
                },
              ),
          ) {
            cell(item, selected)
            if (selecting && key != null) {
              // F8.14: a tetto pieno le celle non scelte si spengono (il velo del colore della pagina).
              val dimmed by remember(key, selection) {
                derivedStateOf { selection.atLimit && !selection.isSelected(key) }
              }
              if (dimmed) {
                Box(
                  Modifier.fillMaxSize()
                    .background(fluidOpaqueThemeBackground().copy(alpha = FluidPreviewGridDefaults.LimitVeilAlpha)),
                )
              }
              val number = if (numbered) {
                remember(key, selection) {
                  derivedStateOf {
                    (selection.mode as? FluidSelectionMode.Explicit)?.keys?.indexOf(key)?.takeIf { it >= 0 }?.plus(1)
                  }
                }.value
              } else {
                null
              }
              // Un segno che si spegne tiene il suo ultimo numero mentre il disco si svuota.
              val shownNumber = if (numbered) rememberLastNumber(number) else null
              FluidSelectionMark(
                selected = selected,
                onPhoto = true,
                modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp),
                // R38 · MG-11 (R-2): la cella espone già Role.Checkbox + ToggleableState sul nodo unito; il segno
                // resta muto salvo sulle celle scelte numerate dove porta il numero d'ordine (F8.14), evitando doppia lettura.
                contentDescription = if (selected && number != null) {
                  FluidSelectionMarkDefaults.description(LocalFluidLabels.current, true, number)
                } else {
                  null
                },
                number = shownNumber,
              )
            }
          }
        }
      }
    }
    if (showScroller) {
      FluidFastScroller(
        state = grid,
        label = { index -> currentLayout.scrollLabelAt(index, currentFastScrollLabel, currentDateLabel) },
        modifier = Modifier.align(Alignment.CenterEnd),
      )
    }
    if (title != null && chromeBackdrop != null) {
      // R38 · MG-17: lo scorrimento rapido (interno o esterno) tiene nitida la data senza dissolvenza incrociata.
      val scrubbingGrid = FluidFastScrollRegistry.isScrubbing(grid)
      FluidPreviewGridChrome(
        title = title,
        date = topDate,
        fingerDown = finger.value || scrubbingGrid,
        navigation = navigation,
        actions = actions,
        backdrop = chromeBackdrop,
        onPhotos = titleOnPhotos,
        modifier = Modifier.align(Alignment.TopCenter),
      )
    }
  }
}

/** L'ultimo numero non nullo: il segno che si spegne lo tiene mentre il disco si svuota (F8.14). */
@Composable
private fun rememberLastNumber(number: Int?): Int {
  val last = remember { mutableIntStateOf(1) }
  if (number != null && last.intValue != number) last.intValue = number
  return number ?: last.intValue
}

/** I numeri della testata come Foto ([FluidPreviewGrid] con `title`). */
internal object FluidPreviewGridChromeLook {
  /**
   * Il velo sotto la testata sulle foto: nero al 58% sul bordo dello schermo, al 34% a meta', trasparente in fondo. A
   * occhio, 24 novembre 2026, sulla libreria di Foto di iOS 26 (guida dell'iPhone) e sul tablet: col 50/22 della prima
   * versione «Libreria» bianca non si leggeva su una foto chiara (la pagina di un quaderno).
   */
  const val VeilTop: Float = 0.58f
  const val VeilMiddle: Float = 0.34f

  /** L'ombra del titolo e della data sulle foto: nera al 35%, sfocata 6 dp. Aiuta il bianco dove il velo sfuma. */
  const val InkShadowAlpha: Float = 0.35f
  val InkShadowBlur: Dp = 6.dp

  /**
   * Il velo sotto la testata su una pagina chiara: il colore del fondo al 92% sul bordo, al 72% a meta', trasparente in
   * fondo (come il velo del bordo di scorrimento delle pagine). A occhio, 24 novembre 2026.
   */
  const val PageVeilTop: Float = 0.92f
  const val PageVeilMiddle: Float = 0.72f

  /** Lo spazio sotto la data prima che il velo finisca: 28 dp, a occhio sulla stessa schermata. */
  val VeilTail: Dp = 28.dp

  /** Il margine laterale della testata: 16 dp, quello di un titolo grande di iOS. */
  val SideMargin: Dp = 16.dp

  /** Quanto e' sfocata la data che entra quando la griglia corre da sola: la sagoma di riferimento e' la riga, 22 dp. */
  val DateBlurReference: Dp = 22.dp
}

/**
 * Vero se la data nuova della testata entra sfocata: solo quando la griglia corre da sola (nessun dito giu') e il
 * movimento non e' ridotto. Ciò che muove il dito resta nitido (regola di Alessio, 24 novembre 2026).
 */
internal fun previewGridDateBlurs(fingerDown: Boolean, reducedMotion: Boolean): Boolean = !fingerDown && !reducedMotion

/**
 * La testata come Foto: il velo, i tasti di vetro che galleggiano, il titolo grande e la data. Il titolo e la data sono
 * bianchi sul velo scuro in tutti e due i temi, come in Foto.
 */
@Composable
private fun FluidPreviewGridChrome(
  title: String,
  date: String?,
  fingerDown: Boolean,
  navigation: (@Composable () -> Unit)?,
  actions: (@Composable RowScope.() -> Unit)?,
  backdrop: GlassBackdropState,
  onPhotos: Boolean,
  modifier: Modifier = Modifier,
) {
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val blurs = previewGridDateBlurs(fingerDown, reducedMotion)
  val veil = if (onPhotos) Color.Black else fluidOpaqueThemeBackground()
  val top = if (onPhotos) FluidPreviewGridChromeLook.VeilTop else FluidPreviewGridChromeLook.PageVeilTop
  val middle = if (onPhotos) FluidPreviewGridChromeLook.VeilMiddle else FluidPreviewGridChromeLook.PageVeilMiddle
  val ink = if (onPhotos) Color.White else MaterialTheme.colorScheme.onSurface
  Box(
    modifier
      .fillMaxWidth()
      .drawBehind {
        drawRect(
          Brush.verticalGradient(
            0f to veil.copy(alpha = top),
            0.55f to veil.copy(alpha = middle),
            1f to veil.copy(alpha = 0f),
          ),
        )
      },
  ) {
    CompositionLocalProvider(
      LocalGlassBackdrop provides backdrop,
      LocalFluidCanvasBackdrop provides null,
    ) {
      // F8.62 (secondo giro, lo stesso difetto di E-47): la testata comincia dove comincia la riga della barra di una
      // `FluidScreen` (la barra di stato e la fascia della tab bar in alto), non dove finisce la barra di stato ancora da
      // consumare: dentro `FluidAdaptiveNavigation`, che la consuma per la sua colonna e rimette la pagina a finestra
      // intera, `statusBarsPadding()` valeva zero e la testata saliva sotto l'ora.
      Column(
        Modifier
          .padding(top = fluidTopChromeInset())
          .padding(
            start = FluidPreviewGridChromeLook.SideMargin,
            end = FluidPreviewGridChromeLook.SideMargin,
            top = 6.dp,
            bottom = FluidPreviewGridChromeLook.VeilTail,
          ),
      ) {
        if (navigation != null) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            navigation()
            Spacer(Modifier.weight(1f))
            if (actions != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
          }
          Spacer(Modifier.height(8.dp))
          PreviewGridTitle(title, date, blurs, ink, onPhotos)
        } else {
          Row(verticalAlignment = Alignment.Top) {
            PreviewGridTitle(title, date, blurs, ink, onPhotos, Modifier.weight(1f))
            if (actions != null) {
              Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PreviewGridTitle(
  title: String,
  date: String?,
  blurs: Boolean,
  ink: Color,
  onPhotos: Boolean,
  modifier: Modifier = Modifier,
) {
  val shadow = if (onPhotos) {
    val blur = with(LocalDensity.current) { FluidPreviewGridChromeLook.InkShadowBlur.toPx() }
    Shadow(Color.Black.copy(alpha = FluidPreviewGridChromeLook.InkShadowAlpha), Offset.Zero, blur)
  } else {
    null
  }
  Column(modifier) {
    Text(
      text = title,
      style = MaterialTheme.typography.displaySmall.copy(shadow = shadow),
      color = ink,
      maxLines = 1,
      modifier = Modifier.semantics { heading() },
    )
    if (date != null) {
      val style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold, shadow = shadow)
      if (blurs) {
        // La griglia corre da sola: la data nuova entra sfocata (R7), come ogni contenuto che cambia identita'.
        FluidGlassContentTransition(
          targetState = date,
          blurReference = FluidPreviewGridChromeLook.DateBlurReference,
          contentAlignment = Alignment.CenterStart,
        ) { shown -> Text(shown, style = style, color = ink, maxLines = 1) }
      } else {
        // Col dito giu' la data e' del dito: nitida, di colpo.
        Text(date, style = style, color = ink, maxLines = 1)
      }
    }
  }
}

/**
 * Le parole della griglia per TalkBack: le due azioni che fanno cio' che fa il pizzico. Di serie (F8.53) seguono la lingua
 * del telefono: italiano se e' italiano, altrimenti inglese; `FluidPreviewGridLabels()` resta l'italiano, [english]
 * l'inglese.
 */
@Immutable
data class FluidPreviewGridLabels(
  val fewerColumns: String = "Meno colonne",
  val moreColumns: String = "Più colonne",
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidPreviewGridLabels() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidPreviewGridLabels()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidPreviewGridLabels = ByLanguage.of(language)

    fun english() = FluidPreviewGridLabels(fewerColumns = "Fewer columns", moreColumns = "More columns")
  }
}

/**
 * Un'intestazione pronta per i gruppi ([FluidPreviewGrid] `header`): il titolo del gruppo in grassetto, in linea, che
 * scorre con la griglia (mai ferma in alto: la testata come Foto dice gia' dove si e').
 */
@Composable
fun FluidPreviewGridHeader(title: String, modifier: Modifier = Modifier) {
  Text(
    text = title,
    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    color = MaterialTheme.colorScheme.onSurface,
    modifier = modifier
      .fillMaxWidth()
      .padding(start = 4.dp, end = 4.dp, top = 14.dp, bottom = 6.dp)
      .semantics { heading() },
  )
}

private object HeaderContentType
private object CellContentType

package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * **Il pizzico fra le densità** di [FluidPreviewGrid] (F8.4), qui in un punto solo: lo usano la griglia e
 * [fluidPinchColumns] (F8.43), così le soglie ([FluidPreviewGridDefaults.SwitchAtFraction],
 * [FluidPreviewGridDefaults.PinchSlop]), l'elastico oltre le densità estreme e la molla del ritorno sono le stesse per
 * costruzione.
 *
 * Due dita che si allargano ingrandiscono attorno al punto fra le dita; a metà strada (in scala geometrica) verso la
 * densità vicina si chiama [switchTo], e la scala continua a seguire le dita da lì. Al rilascio torna a 1 con
 * [FluidPreviewGridDefaults.Settle] (di colpo col movimento ridotto). Gli eventi si leggono nel passaggio `Initial` e si
 * consumano solo da quando il pizzico è della griglia: prima uno scorrimento a due dita resta della lista.
 */
internal suspend fun PointerInputScope.fluidPinchDensityGesture(
  density: () -> Int,
  columns: () -> List<Int>,
  scale: Animatable<Float, AnimationVector1D>,
  reduced: () -> Boolean,
  scope: CoroutineScope,
  onFocal: (Offset) -> Unit,
  switchTo: (next: Int, focal: Offset) -> Unit,
) {
  awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    var startSpan = 0f
    var zoom = 1f
    var pinching = false
    // La scala di partenza: quella che la griglia aveva (un pizzico che riprende mentre torna).
    var base = 1f
    while (true) {
      val event = awaitPointerEvent(PointerEventPass.Initial)
      val pressed = event.changes.filter { it.pressed }
      if (pressed.size < 2) {
        if (pressed.isEmpty() || pinching) break
        continue
      }
      val a = pressed[0].position
      val b = pressed[1].position
      val span = (a - b).getDistance()
      val focal = (a + b) / 2f
      if (startSpan == 0f) {
        startSpan = span
        base = scale.value
        continue
      }
      if (startSpan <= 0f) continue
      zoom = span / startSpan
      if (!pinching && abs(zoom - 1f) > FluidPreviewGridDefaults.PinchSlop) pinching = true
      if (!pinching) continue
      event.changes.forEach(PointerInputChange::consume)
      onFocal(focal)
      var visual = base * zoom
      val all = columns()
      val now = density().coerceIn(0, all.size - 1)
      val cols = all[now]
      // Ingrandire porta a meno colonne (indice piu' basso), rimpicciolire a piu' colonne.
      val fewer = now - 1
      val more = now + 1
      if (fewer >= 0) {
        val ratio = cols.toFloat() / all[fewer]
        if (visual >= ratio.pinchPow(FluidPreviewGridDefaults.SwitchAtFraction)) {
          switchTo(fewer, focal)
          base /= ratio
          visual /= ratio
        }
      }
      if (more < all.size) {
        val ratio = cols.toFloat() / all[more]
        if (visual <= ratio.pinchPow(FluidPreviewGridDefaults.SwitchAtFraction)) {
          switchTo(more, focal)
          base /= ratio
          visual /= ratio
        }
      }
      // Oltre la densita' estrema la griglia cede poco: un elastico, non uno zoom libero.
      val atMost = if (density() <= 0) 1f + (visual - 1f).coerceAtLeast(0f) * 0.25f else visual
      val bounded = if (density() >= all.size - 1 && atMost < 1f) 1f - (1f - atMost) * 0.25f else atMost
      scope.launch { scale.snapTo(if (reduced()) 1f else bounded) }
    }
    if (pinching) {
      scope.launch {
        if (reduced()) scale.snapTo(1f) else scale.animateTo(1f, FluidPreviewGridDefaults.Settle)
      }
    }
  }
}

private fun Float.pinchPow(e: Float): Float = Math.pow(this.toDouble(), e.toDouble()).toFloat()

/** Dove sta una fila di [fluidPinchRows] sullo schermo (coordinate della radice), per tenere l'elemento sotto le dita. */
internal class PinchRowPlace(val top: Float, val left: Float, val width: Float, val height: Float)

/**
 * **Una fila di una griglia col pizzico** ([fluidPinchRows]), riconosciuta dalla chiave di un item della lista della
 * pagina con [fluidPinchRowOf] (F8.56, richiesta E-39 di Pampa Archive): quante colonne ha e che fila è, da 0.
 */
@Immutable
data class FluidPinchRow(val columns: Int, val row: Int) {
  /** Il posto, nella lista data a [fluidPinchRows], del primo elemento della fila. */
  val firstIndex: Int get() = row * columns
}

/**
 * La fila di [fluidPinchRows] che ha la chiave [key] di un item della lista (`LazyListItemInfo.key`); null per gli altri
 * item della pagina (il titolo, il campo, «Caricamento», le righe dell'app). La chiave in sé è un dettaglio dell'engine e
 * può cambiare: si legge solo di qui (F8.56, E-39). Per tenere il punto della lista, per la bolla dello scorrimento
 * rapido e per ogni cosa che dalla lista vuole risalire agli elementi:
 *
 * ```
 * val inCima = listState.layoutInfo.visibleItemsInfo.firstNotNullOfOrNull { fluidPinchRowOf(it.key) }
 * val primo = inCima?.let { foto.getOrNull(it.firstIndex) }
 * ```
 */
fun fluidPinchRowOf(key: Any?): FluidPinchRow? =
  FluidPinchColumnsState.parseRowKey(key)?.let { (columns, row) -> FluidPinchRow(columns, row) }

/**
 * Lo stato del pizzico di una pagina ([fluidPinchColumns], F8.43, richiesta E-22 di Pampa Archive): la densità di adesso
 * ([density], un indice nelle colonne) e la scala sotto le dita ([pinchScale]). Salvabile: dopo una rotazione la pagina
 * torna alla stessa densità (il punto della lista lo salva la sua `LazyListState`).
 */
@Stable
class FluidPinchColumnsState(initialDensity: Int = FluidPreviewGridDefaults.InitialDensity) {
  /** La densità di adesso, come indice nelle colonne. La cambia il pizzico; l'app può scriverla. */
  var density: Int by mutableIntStateOf(initialDensity)

  /** La scala che le file hanno adesso sotto le dita (1 a riposo): per le prove e per chi disegna sopra le file. */
  val pinchScale: Float get() = scale.value

  internal val scale = Animatable(1f)
  /** Il punto fra le dita, nelle coordinate della radice. */
  internal var focal by mutableStateOf(Offset.Zero)
  /** Le file in vista, per chiave (non è stato: si legge solo al cambio di densità). */
  internal val places = HashMap<String, PinchRowPlace>()
  /** L'altezza dell'ultima fila vista per numero di colonne: la fila nuova, dopo un cambio, ha già la sua misura. */
  internal val rowHeights = HashMap<Int, Float>()
  /** Quanti elementi hanno le file (lo scrive [fluidPinchRows]). */
  internal var itemCount = 0

  companion object {
    val Saver: Saver<FluidPinchColumnsState, *> = listSaver(
      save = { listOf(it.density) },
      restore = { FluidPinchColumnsState(it[0]) },
    )

    /** La chiave della fila [row] a [columns] colonne: dice a [fluidPinchColumns] quali item della lista sono file. */
    internal fun rowKey(columns: Int, row: Int): String = "$RowKeyPrefix$columns:$row"

    /** Le colonne e la fila di una chiave di [rowKey]; null per gli altri item della pagina. */
    internal fun parseRowKey(key: Any?): Pair<Int, Int>? {
      val text = key as? String ?: return null
      if (!text.startsWith(RowKeyPrefix)) return null
      val parts = text.removePrefix(RowKeyPrefix).split(':')
      if (parts.size != 2) return null
      val columns = parts[0].toIntOrNull()?.takeIf { it > 0 } ?: return null
      val row = parts[1].toIntOrNull()?.takeIf { it >= 0 } ?: return null
      return columns to row
    }

    private const val RowKeyPrefix = "fluid-pinch-row:"
  }
}

/** Uno stato del pizzico di una pagina che sopravvive alla rotazione. */
@Composable
fun rememberFluidPinchColumnsState(initialDensity: Int = FluidPreviewGridDefaults.InitialDensity): FluidPinchColumnsState =
  rememberSaveable(saver = FluidPinchColumnsState.Saver) { FluidPinchColumnsState(initialDensity) }

/**
 * **Il pizzico di [FluidPreviewGrid] su una pagina qualunque** (F8.43, richiesta E-22 di Pampa Archive): una griglia di
 * anteprime che sta **dentro una `FluidScreen`**, con la sua barra, la ricerca e il titolo, invece di essere una lista a
 * sé. Le stesse densità di serie (3, 5, 9 colonne), le stesse soglie, lo stesso elastico, la stessa molla, il tic a ogni
 * cambio e le azioni «Più colonne» e «Meno colonne» di TalkBack: il gesto è lo stesso codice della griglia
 * ([fluidPinchDensityGesture]).
 *
 * **Perché un modificatore e non la griglia dentro la pagina.** Il contenuto di una `FluidScreen` è già una lista pigra
 * (il titolo grande, la barra che si ritira, il bordo sfumato, il vetro della barra la leggono): una
 * `LazyVerticalGrid` dentro non scorrerebbe insieme e non sarebbe più pigra. Così le file restano item della lista della
 * pagina ([fluidPinchRows]), e il pizzico si aggiunge alla pagina.
 *
 * Due pezzi, sempre insieme:
 * - questo modificatore sulla `FluidScreen` (il suo `modifier`), con la stessa `listState` della pagina: legge le dita
 *   e, al cambio di densità, **tiene l'elemento sotto le dita sotto le dita**, alla stessa altezza dentro la sua fila;
 * - le file con [fluidPinchRows] nel contenuto della pagina: seguono le dita (la scala attorno al punto fra le dita,
 *   solo nel disegno) e dicono dove sono.
 *
 * ```
 * val pinch = rememberFluidPinchColumnsState()
 * val list = rememberLazyListState()
 * FluidScreen(title = "Foto", listState = list, itemSpacing = 2.dp,
 *   modifier = Modifier.fluidPinchColumns(pinch, list), toolbar = { search(…) }) {
 *   fluidPinchRows(pinch, photos, spacing = 2.dp) { photo -> Thumbnail(photo, Modifier.fillMaxSize()) }
 * }
 * ```
 *
 * Il titolo, la barra e gli item della pagina che non sono file non si ingrandiscono: si ingrandiscono solo le file.
 *
 * @param columns le densità fra cui si pizzica, dalla più grande alla più fitta: le stesse di [fluidPinchRows].
 * @param labels le parole delle due azioni di TalkBack.
 */
@Composable
fun Modifier.fluidPinchColumns(
  state: FluidPinchColumnsState,
  listState: LazyListState,
  columns: List<Int> = FluidPreviewGridDefaults.Columns,
  labels: FluidPreviewGridLabels = FluidPreviewGridLabels.of(fluidLanguage()),
): Modifier {
  require(columns.isNotEmpty()) { "fluidPinchColumns: servono delle colonne" }
  val currentColumns by rememberUpdatedState(columns)
  val haptics = LocalFluidHaptics.current
  val currentHaptics by rememberUpdatedState(haptics)
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val currentReduced by rememberUpdatedState(reducedMotion)
  val scope = rememberCoroutineScope()
  // Dov'è la pagina nella radice: le dita arrivano nelle sue coordinate, le file dicono le loro in quelle della radice.
  val origin = remember { floatArrayOf(0f, 0f) }

  /** Cambia densità tenendo l'elemento sotto [focal] (radice) alla stessa altezza dentro la sua fila. */
  fun switchTo(next: Int, focal: Offset) {
    val all = currentColumns
    val from = state.density.coerceIn(0, all.size - 1)
    if (next == from || next !in all.indices) return
    val fromColumns = all[from]
    val toColumns = all[next]
    val rows = listState.layoutInfo.visibleItemsInfo.mapNotNull { item ->
      val (cols, row) = FluidPinchColumnsState.parseRowKey(item.key) ?: return@mapNotNull null
      val place = state.places[item.key as String] ?: return@mapNotNull null
      if (cols == fromColumns) Triple(item, row, place) else null
    }
    val hit = rows.firstOrNull { (_, _, place) -> focal.y >= place.top && focal.y < place.top + place.height }
      ?: rows.firstOrNull()
    if (hit != null) {
      val (info, row, place) = hit
      val fraction = if (place.height > 0f) ((focal.y - place.top) / place.height).coerceIn(0f, 1f) else 0f
      val column = if (place.width > 0f) ((focal.x - place.left) / place.width * fromColumns).toInt()
        .coerceIn(0, fromColumns - 1) else 0
      val index = (row * fromColumns + column).coerceIn(0, (state.itemCount - 1).coerceAtLeast(0))
      val newRow = index / toColumns
      val newHeight = state.rowHeights[toColumns] ?: (place.height * fromColumns / toColumns)
      // La fila nuova si mette sopra il punto delle dita della stessa frazione della sua altezza. Le file sono item di
      // fila nella lista: quella nuova sta allo stesso scarto da quella colpita.
      val desiredTop = focal.y - fraction * newHeight
      val listTop = place.top - info.offset
      listState.requestScrollToItem(info.index - row + newRow, -(desiredTop - listTop).roundToInt())
    }
    state.density = next
    currentHaptics.play(FluidHapticEvent.Tick)
  }

  return this
    .onPlaced { coordinates ->
      val at = coordinates.positionInRoot()
      origin[0] = at.x
      origin[1] = at.y
    }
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
    }
    .pointerInput(state, listState) {
      fluidPinchDensityGesture(
        density = { state.density },
        columns = { currentColumns },
        scale = state.scale,
        reduced = { currentReduced },
        scope = scope,
        onFocal = { local -> state.focal = Offset(local.x + origin[0], local.y + origin[1]) },
        switchTo = { next, local -> switchTo(next, Offset(local.x + origin[0], local.y + origin[1])) },
      )
    }
}

/**
 * **Le file di una griglia col pizzico** dentro una `FluidScreen` (F8.43, E-22), con [fluidPinchColumns] sulla pagina:
 * gli [items] a `columns[state.density]` per fila, uno spazio di [spacing] fra le celle, ogni fila un item della lista
 * della pagina (pigra come le altre). Per lo stesso spazio fra le file, la pagina usa `itemSpacing = spacing`. Un item
 * della lista si riconosce come fila di qui con [fluidPinchRowOf] (F8.56).
 *
 * Ogni cella è una scatola larga una colonna, alta quanto il suo contenuto ([cell]): per una miniatura quadrata,
 * `Modifier.fillMaxWidth().aspectRatio(1f)`; per una tessera dei file, `FluidFileTile(item, Modifier.fillMaxWidth())`.
 */
fun <T> LazyListScope.fluidPinchRows(
  state: FluidPinchColumnsState,
  items: List<T>,
  columns: List<Int> = FluidPreviewGridDefaults.Columns,
  spacing: Dp = FluidPreviewGridDefaults.Spacing,
  cell: @Composable BoxScope.(item: T) -> Unit,
) {
  require(columns.isNotEmpty()) { "fluidPinchRows: servono delle colonne" }
  val count = columns[state.density.coerceIn(0, columns.size - 1)]
  state.itemCount = items.size
  val rows = (items.size + count - 1) / count
  this.items(rows, key = { row -> FluidPinchColumnsState.rowKey(count, row) }, contentType = { "fluid-pinch-row" }) { row ->
    val key = FluidPinchColumnsState.rowKey(count, row)
    Row(
      Modifier.fillMaxWidth().fluidPinchRow(state, key, count),
      horizontalArrangement = Arrangement.spacedBy(spacing),
    ) {
      for (column in 0 until count) {
        val item = items.getOrNull(row * count + column)
        if (item == null) Spacer(Modifier.weight(1f)) else Box(Modifier.weight(1f)) { cell(item) }
      }
    }
  }
}

/**
 * Una fila che segue le dita: la scala del pizzico attorno al punto fra le dita (nel disegno, la fila non si rimisura),
 * come se si ingrandisse tutta la griglia; e dice dove sta, per il cambio di densità.
 */
@Composable
private fun Modifier.fluidPinchRow(state: FluidPinchColumnsState, key: String, columns: Int): Modifier {
  val at = remember { floatArrayOf(0f, 0f) }
  DisposableEffect(state, key) { onDispose { state.places.remove(key) } }
  return this
    .onPlaced { coordinates ->
      val position = coordinates.positionInRoot()
      at[0] = position.x
      at[1] = position.y
      val size = coordinates.size
      state.places[key] = PinchRowPlace(position.y, position.x, size.width.toFloat(), size.height.toFloat())
      if (size.height > 0) state.rowHeights[columns] = size.height.toFloat()
    }
    .graphicsLayer {
      val s = state.scale.value
      scaleX = s
      scaleY = s
      if (s != 1f && size.width > 0f && size.height > 0f) {
        val focal = state.focal
        // Lo stesso punto fisso per ogni fila: le file insieme si ingrandiscono come un pezzo solo.
        transformOrigin = TransformOrigin((focal.x - at[0]) / size.width, (focal.y - at[1]) / size.height)
      }
    }
}

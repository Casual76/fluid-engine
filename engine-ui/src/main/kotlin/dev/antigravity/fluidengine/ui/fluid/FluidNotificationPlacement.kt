package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.page.LocalFluidPagePreparing
import dev.antigravity.fluidengine.ui.theme.LocalFluidRouteFront
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// -------------------------------------------------------------------------------------------------------------------
// F8.106 · L'avviso con «Annulla» in basso (D-90 di Alessio, M-109 di Pampa Mail)
// -------------------------------------------------------------------------------------------------------------------
//
// L'host degli avvisi sta alla radice dell'app, fuori dalla navigazione: non vede la pillola delle schede, la barra in
// basso di una pagina, la capsula di una selezione. Per stare **sopra** di loro senza coprirli, sono loro a farsi
// conoscere: ognuno dice dove sta, nelle coordinate della finestra, allo stato dell'host che la radice offre già
// (`LocalFluidNotificationHostState`). Lo fanno da sé la tab bar (col mini player che porta sopra), la barra in basso
// e quella sopra la tastiera, il campo di ricerca in basso e la capsula flottante; un'app che ha un suo pezzo in basso
// (un tasto flottante) lo dice con [fluidNotificationAvoidance]. La navigazione adattiva dice dov'è la colonna del
// contenuto: sul tablet con la barra laterale l'avviso sta in basso **in quella colonna**.
//
// Le regole (pure, provate a numeri in `FluidNotificationPlacementTest`):
//  * il fondo della card sta 8 dp sopra il pezzo più alto fra quelli in basso che si trovano sotto di lei (in larghezza);
//  * mai più in basso di 16 dp sopra i tasti di sistema (dove si posa una capsula) né di 8 dp sopra la tastiera o un
//    bordo sicuro;
//  * un pezzo nella metà alta dello schermo non conta (non sta «in basso»); uno vuoto, fuori dalla card o più alto di
//    mezza finestra nemmeno;
//  * se sopra quello che c'è in basso non c'è posto per la card (un telefono in orizzontale con la tastiera), la card
//    scende quanto serve per restare sotto la barra di stato: copre piuttosto che uscire dallo schermo.

/** F8.106 · Che cosa dice un pezzo all'host degli avvisi. */
internal enum class FluidNotificationAreaKind {
  /** Un pezzo in basso che la card non deve coprire. */
  Avoid,

  /** La colonna del contenuto (la navigazione adattiva): la card in basso ci sta dentro, in larghezza. */
  Column,
}

/** F8.106 · Un pezzo e il suo riquadro nella finestra, in px. */
@Immutable
internal data class FluidNotificationArea(val kind: FluidNotificationAreaKind, val rect: Rect)

/** Fra il pezzo in basso più alto e il fondo della card: la distanza fra la tab bar e una capsula sopra di lei. */
internal val NotificationAvoidGap = 8.dp

/** Fra i tasti di sistema e il fondo della card senza niente in basso: il margine basso della capsula e della tab bar. */
internal val NotificationSystemGap = 16.dp

/** Fra la tastiera (o un bordo sicuro) e il fondo della card. */
internal val NotificationKeyboardGap = 8.dp

/** Ai lati della card, oltre ai bordi sicuri: quelli della card in alto. */
internal val NotificationSideMargin = 12.dp

/** Sotto la barra di stato, il minimo che la card lascia quando deve salire molto: quello della card in alto. */
internal val NotificationTopMargin = 8.dp

/** Una colonna più stretta di così non è una colonna in cui stare: si usa la finestra intera. */
internal val NotificationMinColumn = 280.dp

/**
 * Quanto spazio lasciare sotto il fondo della card, in px dal fondo dell'host (che va da [hostTop] a [hostBottom] nella
 * finestra). [systemRoomPx] è il minimo dei tasti di sistema e della tastiera; ogni pezzo di [avoided] che sta nella
 * metà bassa e sotto la card in larghezza (da [cardLeft] a [cardRight]) lo alza fino a [gapPx] sopra il suo bordo alto.
 * Pura.
 */
internal fun fluidNotificationBottomRoom(
  hostTop: Float,
  hostBottom: Float,
  cardLeft: Float,
  cardRight: Float,
  avoided: Iterable<Rect>,
  systemRoomPx: Float,
  gapPx: Float,
): Float {
  var room = systemRoomPx
  val middle = (hostTop + hostBottom) / 2f
  for (rect in avoided) {
    if (rect.width <= 0f || rect.height <= 0f) continue
    if (rect.right <= cardLeft || rect.left >= cardRight) continue
    if (rect.center.y < middle || rect.top >= hostBottom) continue
    // Un contenitore alto quanto mezza finestra non è un pezzo in basso: è un modificatore messo nel posto sbagliato.
    if (rect.height > (hostBottom - hostTop) / 2f) continue
    room = max(room, hostBottom - rect.top + gapPx)
  }
  return room
}

/**
 * La colonna in cui sta la card in basso, in px dal bordo sinistro dell'host (largo [hostWidth], a [hostLeft] nella
 * finestra): l'intersezione delle colonne dette, o tutta la finestra se non ce ne sono o se resta più stretta di
 * [minWidthPx]. Pura.
 */
internal fun fluidNotificationColumnSpan(
  columns: Iterable<Rect>,
  hostLeft: Float,
  hostWidth: Int,
  minWidthPx: Int,
): Pair<Int, Int> {
  var start = 0
  var end = hostWidth
  for (rect in columns) {
    if (rect.width <= 0f || rect.height <= 0f) continue
    start = max(start, (rect.left - hostLeft).roundToInt())
    end = min(end, (rect.right - hostLeft).roundToInt())
  }
  return if (end - start < minWidthPx) 0 to hostWidth else start to end
}

/**
 * F8.106 · Un pezzo che sta in basso e che l'avviso in basso non deve coprire: la card si posa sopra di lui. La tab bar,
 * la barra in basso, la barra sopra la tastiera, il campo di ricerca in basso e la capsula flottante lo fanno da sé; serve
 * a un pezzo dell'app, come un tasto flottante. Va sul pezzo visibile (il vetro), non su un contenitore largo quanto lo
 * schermo: conta il suo bordo alto. Un pezzo nella metà alta dello schermo è ignorato.
 *
 * Fuori da un host degli avvisi (`LocalFluidNotificationHostState` nullo), in una pagina preparata o nascosta, o in una
 * pagina che non è davanti, non fa niente.
 */
@Composable
fun Modifier.fluidNotificationAvoidance(): Modifier = fluidNotificationArea(FluidNotificationAreaKind.Avoid)

/** F8.106 · La colonna del contenuto (la navigazione adattiva): la card in basso ci sta dentro. */
@Composable
internal fun Modifier.fluidNotificationColumn(): Modifier = fluidNotificationArea(FluidNotificationAreaKind.Column)

@Composable
private fun Modifier.fluidNotificationArea(kind: FluidNotificationAreaKind): Modifier {
  val host = LocalFluidNotificationHostState.current ?: return this
  // Una pagina misurata fuori dalla pila o una scheda nascosta (misurata e non posata: il suo ultimo riquadro sarebbe
  // vecchio) non dice niente; una pagina che sta andando sotto un'altra nemmeno.
  if (LocalFluidPagePreparing.current) return this
  val front by LocalFluidRouteFront.current
  if (!front) return this
  return this then FluidNotificationAreaElement(host, kind)
}

private class FluidNotificationAreaElement(
  private val host: FluidNotificationHostState,
  private val kind: FluidNotificationAreaKind,
) : ModifierNodeElement<FluidNotificationAreaNode>() {
  override fun create() = FluidNotificationAreaNode(host, kind)

  override fun update(node: FluidNotificationAreaNode) = node.retarget(host, kind)

  override fun equals(other: Any?): Boolean =
    other is FluidNotificationAreaElement && other.host === host && other.kind == kind

  override fun hashCode(): Int = 31 * System.identityHashCode(host) + kind.hashCode()

  override fun InspectorInfo.inspectableProperties() {
    name = "fluidNotificationArea"
    properties["kind"] = kind
  }
}

/** Dice all'host il proprio riquadro a ogni posa, e se ne va quando il pezzo esce dalla composizione. */
private class FluidNotificationAreaNode(
  private var host: FluidNotificationHostState,
  private var kind: FluidNotificationAreaKind,
) : Modifier.Node(), GlobalPositionAwareModifierNode {
  private val key = Any()

  fun retarget(host: FluidNotificationHostState, kind: FluidNotificationAreaKind) {
    if (host === this.host && kind == this.kind) return
    this.host.forgetArea(key)
    this.host = host
    this.kind = kind
  }

  override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
    if (!isAttached || !coordinates.isAttached) return
    host.reportArea(key, FluidNotificationArea(kind, coordinates.boundsInWindow()))
  }

  override fun onDetach() {
    host.forgetArea(key)
  }
}

/** Dove sta l'host nella finestra: uno stato, letto nel layout della card in basso. */
@Stable
private class FluidNotificationHostOrigin {
  var offset by mutableStateOf(Offset.Zero)
}

/**
 * F8.106 · Il posto della card in basso: a tutta finestra, e dentro la card nella colonna del contenuto, sopra i pezzi in
 * basso, i tasti di sistema e la tastiera ([fluidNotificationBottomRoom]). Tutto si legge nel layout: una tab bar che si
 * piega o una tastiera che sale spostano la card senza ricomporre niente.
 */
@Composable
internal fun Modifier.fluidNotificationBottomArea(state: FluidNotificationHostState): Modifier {
  val navigation = WindowInsets.navigationBars
  val safe = WindowInsets.safeDrawing
  val status = WindowInsets.statusBars
  val origin = remember { FluidNotificationHostOrigin() }
  return this
    .fillMaxSize()
    .onGloballyPositioned { origin.offset = it.positionInWindow() }
    .layout { measurable, constraints ->
      if (!constraints.hasBoundedWidth || !constraints.hasBoundedHeight) {
        val placeable = measurable.measure(constraints)
        return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
      }
      val width = constraints.maxWidth
      val height = constraints.maxHeight
      val at = origin.offset
      val areas = state.reportedAreas
      val (columnStart, columnEnd) = fluidNotificationColumnSpan(
        areas.filter { it.kind == FluidNotificationAreaKind.Column }.map { it.rect },
        hostLeft = at.x, hostWidth = width, minWidthPx = NotificationMinColumn.roundToPx(),
      )
      val margin = NotificationSideMargin.roundToPx()
      val start = max(columnStart, safe.getLeft(this, LayoutDirection.Ltr)) + margin
      val end = min(columnEnd, width - safe.getRight(this, LayoutDirection.Ltr)) - margin
      val innerWidth = (end - start).coerceAtLeast(0)
      val cardWidth = min(innerWidth, FluidNotificationMaxWidth.roundToPx())
      val cardLeft = at.x + start + (innerWidth - cardWidth) / 2f
      val systemRoom = max(
        navigation.getBottom(this) + NotificationSystemGap.roundToPx(),
        safe.getBottom(this) + NotificationKeyboardGap.roundToPx(),
      )
      val room = fluidNotificationBottomRoom(
        hostTop = at.y, hostBottom = at.y + height, cardLeft = cardLeft, cardRight = cardLeft + cardWidth,
        avoided = areas.filter { it.kind == FluidNotificationAreaKind.Avoid }.map { it.rect },
        systemRoomPx = systemRoom.toFloat(), gapPx = NotificationAvoidGap.toPx(),
      ).roundToInt()
      val top = status.getTop(this) + NotificationTopMargin.roundToPx()
      val maxHeight = (height - top - systemRoom).coerceAtLeast(0)
      val placeable = measurable.measure(Constraints(minWidth = innerWidth, maxWidth = innerWidth, minHeight = 0, maxHeight = maxHeight))
      // Sopra quello che c'è in basso; se non c'è posto, sotto la barra di stato, ma mai sotto la tastiera.
      val y = min(max(height - room - placeable.height, top), height - systemRoom - placeable.height)
      layout(width, height) { placeable.place(start, y) }
    }
}

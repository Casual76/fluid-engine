package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.ime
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
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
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
//
// F8.120 (W3 di Fluidify sul Tab S9) · Con la tastiera aperta:
//  * «in basso» vuol dire nella metà bassa della fascia **sopra la tastiera**, non della finestra. In orizzontale la
//    tastiera è alta quasi metà schermo, e la barra di ricerca agganciata sopra di lei stava nella metà alta della finestra:
//    la card la ignorava e la copriva. Un pezzo che sta tutto dietro la tastiera non conta;
//  * il campo con il fuoco ([fluidNotificationFocusedField]: i campi dell'engine lo fanno da sé) non si copre mai: la card
//    si posa nel posto libero più basso fra la barra di stato e i pezzi in basso, saltando il campo;
//  * se la card piena prende più di un terzo di quel posto (o non ci sta), la card diventa **compatta**: una riga sola,
//    col testo, «Annulla» e la ×, come i banner di iOS sopra la tastiera;
//  * se non c'è posto nemmeno per la riga compatta, la card **aspetta**: non si posa (niente da vedere né da toccare), il
//    suo tempo di lettura si ferma, e compare appena c'è posto (la tastiera che scende, lo schermo che gira). È la via meno
//    dannosa: coprire il campo che si sta usando è escluso, e coprire la barra agganciata vuol dire coprire il campo;
//  * una card aperta a mano (tirata su) resta piena: se non ci sta, sale fino alla barra di stato, come in F8.106.

/** F8.106 · Che cosa dice un pezzo all'host degli avvisi. */
internal enum class FluidNotificationAreaKind {
  /** Un pezzo in basso che la card non deve coprire. */
  Avoid,

  /** La colonna del contenuto (la navigazione adattiva): le card ci stanno dentro, in larghezza. */
  Column,

  /** F8.120 · Un campo con il fuoco (si dice solo finché ce l'ha): la card non lo copre mai, dovunque stia. */
  Field,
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

/** F8.120 · Quanto della fascia libera la card piena può prendere a tastiera aperta, prima di farsi compatta. */
internal const val NotificationKeyboardShare = 1f / 3f

/** F8.120 · L'altezza della card piena e di quella compatta prima di averle misurate (testo di una riga, un'azione). */
internal val NotificationFullEstimate = 136.dp
internal val NotificationCompactEstimate = 64.dp

/**
 * Quanto spazio lasciare sotto il fondo della card, in px dal fondo dell'host (che va da [hostTop] a [hostBottom] nella
 * finestra). [systemRoomPx] è il minimo dei tasti di sistema e della tastiera; ogni pezzo di [avoided] che sta nella
 * metà bassa e sotto la card in larghezza (da [cardLeft] a [cardRight]) lo alza fino a [gapPx] sopra il suo bordo alto.
 *
 * F8.120 · La metà bassa è quella della fascia sopra la tastiera, che finisce a [visibleBottom] (nella finestra; senza
 * tastiera il fondo dell'host): la barra agganciata sopra una tastiera alta mezzo schermo è in basso anche se sta nella
 * metà alta della finestra. Un pezzo tutto dietro la tastiera non conta. Pura.
 */
internal fun fluidNotificationBottomRoom(
  hostTop: Float,
  hostBottom: Float,
  cardLeft: Float,
  cardRight: Float,
  avoided: Iterable<Rect>,
  systemRoomPx: Float,
  gapPx: Float,
  visibleBottom: Float = hostBottom,
): Float {
  var room = systemRoomPx
  val bottom = min(visibleBottom, hostBottom)
  val middle = (hostTop + bottom) / 2f
  for (rect in avoided) {
    if (rect.width <= 0f || rect.height <= 0f) continue
    if (rect.right <= cardLeft || rect.left >= cardRight) continue
    if (rect.center.y < middle || rect.top >= bottom) continue
    // Un contenitore alto quanto mezza finestra non è un pezzo in basso: è un modificatore messo nel posto sbagliato. Mezza
    // finestra e non mezza fascia: sopra una tastiera alta, in orizzontale, la barra vera è più alta di mezza fascia.
    if (rect.height > (hostBottom - hostTop) / 2f) continue
    room = max(room, hostBottom - rect.top + gapPx)
  }
  return room
}

/** F8.120 · La forma della card in basso: piena (due righe), compatta (una riga) o in attesa di un posto. */
internal enum class FluidNotificationForm { Full, Compact, Waiting }

/** F8.120 · Dove va la card: la forma e il fondo, in px dall'alto dell'host. */
@Immutable
internal data class FluidNotificationSlot(val form: FluidNotificationForm, val bottom: Float)

/**
 * F8.120 · Il posto della card in basso fra [top] (il suo bordo alto non sale oltre) e [floor] (il suo fondo non scende
 * oltre: sopra i pezzi in basso e la tastiera), in px dall'alto dell'host. I [fields] (i campi con il fuoco, da dove a dove
 * in verticale) non si coprono: lasciano liberi i tratti sopra e sotto di loro, a [gapPx] di distanza.
 *
 * Dal tratto libero più basso in su: la card piena se ci sta (e, a tastiera aperta, se non prende più di
 * [NotificationKeyboardShare] del tratto), altrimenti quella compatta se ci sta; poi il tratto sopra. Se non c'è posto
 * per nessuna delle due, [FluidNotificationForm.Waiting]. Pura.
 */
internal fun fluidNotificationBottomSlot(
  top: Float,
  floor: Float,
  fields: Iterable<ClosedFloatingPointRange<Float>>,
  gapPx: Float,
  fullHeight: Float,
  compactHeight: Float,
  keyboardOpen: Boolean,
): FluidNotificationSlot {
  // I tratti occupati dai campi (col loro margine), uniti; i tratti liberi sono quello che resta fra [top] e [floor].
  val blocked = fields.map { (it.start - gapPx) to (it.endInclusive + gapPx) }.sortedBy { it.first }
  val free = ArrayList<Pair<Float, Float>>()
  var cursor = top
  for ((start, end) in blocked) {
    if (end <= cursor) continue
    if (start > cursor) free += cursor to min(start, floor)
    cursor = max(cursor, end)
    if (cursor >= floor) break
  }
  if (cursor < floor) free += cursor to floor
  for ((from, to) in free.asReversed()) {
    val room = to - from
    if (room <= 0f) continue
    val fullFits = room >= fullHeight && !(keyboardOpen && fullHeight > room * NotificationKeyboardShare)
    if (fullFits) return FluidNotificationSlot(FluidNotificationForm.Full, to)
    if (room >= compactHeight) return FluidNotificationSlot(FluidNotificationForm.Compact, to)
  }
  return FluidNotificationSlot(FluidNotificationForm.Waiting, floor)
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

/** La colonna del contenuto (la navigazione adattiva): gli avvisi ci stanno dentro. */
@Composable
internal fun Modifier.fluidNotificationColumn(): Modifier = fluidNotificationArea(FluidNotificationAreaKind.Column)

/**
 * F8.120 · Un campo di testo che l'avviso in basso non copre **mentre ha il fuoco**, dovunque stia: la card si posa sopra
 * o sotto di lui, si fa compatta, o aspetta (vedi [FluidNotificationPlacement]). I campi dell'engine (`FluidTextField`,
 * il campo di ricerca, il campo del composer) lo fanno da sé; serve al `BasicTextField` di un'app. Va sul campo, non su
 * un contenitore: un campo più alto di mezza finestra (un editor a tutta pagina) non conta, e la card ne copre la parte
 * bassa come prima.
 *
 * Fuori da un host degli avvisi, in una pagina preparata o nascosta, o in una pagina che non è davanti, non fa niente.
 */
@Composable
fun Modifier.fluidNotificationFocusedField(): Modifier {
  val host = fluidNotificationReportingHost() ?: return this
  return this then FluidNotificationFieldElement(host)
}

@Composable
private fun Modifier.fluidNotificationArea(kind: FluidNotificationAreaKind): Modifier {
  val host = fluidNotificationReportingHost() ?: return this
  return this then FluidNotificationAreaElement(host, kind)
}

/** L'host a cui un pezzo si fa conoscere, o null se non deve dire niente. */
@Composable
private fun fluidNotificationReportingHost(): FluidNotificationHostState? {
  val host = LocalFluidNotificationHostState.current ?: return null
  // Una pagina misurata fuori dalla pila o una scheda nascosta (misurata e non posata: il suo ultimo riquadro sarebbe
  // vecchio) non dice niente; una pagina che sta andando sotto un'altra nemmeno.
  if (LocalFluidPagePreparing.current) return null
  val front by LocalFluidRouteFront.current
  if (!front) return null
  return host
}

private class FluidNotificationFieldElement(
  private val host: FluidNotificationHostState,
) : ModifierNodeElement<FluidNotificationFieldNode>() {
  override fun create() = FluidNotificationFieldNode(host)

  override fun update(node: FluidNotificationFieldNode) = node.retarget(host)

  override fun equals(other: Any?): Boolean = other is FluidNotificationFieldElement && other.host === host

  override fun hashCode(): Int = System.identityHashCode(host)

  override fun InspectorInfo.inspectableProperties() {
    name = "fluidNotificationFocusedField"
  }
}

/** Il campo dice il suo riquadro solo finché lui (o un suo figlio) ha il fuoco; poi se ne va. */
private class FluidNotificationFieldNode(
  private var host: FluidNotificationHostState,
) : Modifier.Node(), FocusEventModifierNode, GlobalPositionAwareModifierNode {
  private val key = Any()
  private var focused = false
  private var bounds: Rect? = null

  fun retarget(host: FluidNotificationHostState) {
    if (host === this.host) return
    this.host.forgetArea(key)
    this.host = host
    publish()
  }

  override fun onFocusEvent(focusState: FocusState) {
    focused = focusState.hasFocus
    publish()
  }

  override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
    if (!isAttached || !coordinates.isAttached) return
    bounds = coordinates.boundsInWindow()
    if (focused) publish()
  }

  private fun publish() {
    val rect = bounds
    if (isAttached && focused && rect != null) {
      host.reportArea(key, FluidNotificationArea(FluidNotificationAreaKind.Field, rect))
    } else {
      host.forgetArea(key)
    }
  }

  override fun onDetach() {
    host.forgetArea(key)
  }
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
 * F8.120 · La forma della card in basso, fra il layout dell'host (che la decide) e la card (che la compone e ne misura
 * l'altezza naturale, prima della molla di `animateContentSize`).
 *
 * [compact] è uno stato, letto dal corpo dell'host e passato alla card. Il layout dell'host, quando il posto cambia, chiede
 * la forma nuova con [wanted] (un flusso: la misura non scrive stati) e l'host la porta in [compact] da un effetto, al
 * fotogramma dopo. Le altezze sono numeri semplici, scritti
 * dalla misura della card dentro la misura dell'host, nello stesso passaggio.
 */
@Stable
internal class FluidNotificationBottomForm {
  /** La forma che la card compone: compatta (una riga) o piena. La scrive solo l'host, dalla richiesta [wanted]. */
  var compact by mutableStateOf(false)

  /** La forma che il layout dell'host chiede. */
  val wanted = MutableStateFlow(false)

  /** La card di cui sono le altezze: un'altra card le misura da capo. */
  var notificationId: String? = null

  /** Le altezze naturali, in px, delle due forme della card in scena; -1 finché non sono state misurate. */
  var fullHeight = -1
  var compactHeight = -1

  /** La card è aperta a mano: resta piena, e le sue regole sono quelle di F8.106. */
  var expanded = false

  /** La misura della card: quale forma ha composto e quanto è alta senza la molla. */
  fun measured(notificationId: String, compact: Boolean, expanded: Boolean, height: Int) {
    if (this.notificationId != notificationId) {
      this.notificationId = notificationId
      fullHeight = -1
      compactHeight = -1
    }
    this.expanded = expanded
    when {
      expanded -> Unit
      compact -> compactHeight = height
      else -> fullHeight = height
    }
  }
}

/** Larghezza e posizione della card nella stessa colonna, indipendentemente dal bordo a cui si appoggia. */
private fun Density.fluidNotificationCardSpan(
  areas: Collection<FluidNotificationArea>,
  hostLeft: Float,
  width: Int,
  safe: WindowInsets,
): Pair<Int, Int> {
  val (columnStart, columnEnd) = fluidNotificationColumnSpan(
    areas.filter { it.kind == FluidNotificationAreaKind.Column }.map { it.rect },
    hostLeft = hostLeft, hostWidth = width, minWidthPx = NotificationMinColumn.roundToPx(),
  )
  val margin = NotificationSideMargin.roundToPx()
  val start = max(columnStart, safe.getLeft(this, LayoutDirection.Ltr)) + margin
  val end = min(columnEnd, width - safe.getRight(this, LayoutDirection.Ltr)) - margin
  val innerWidth = (end - start).coerceAtLeast(0)
  val cardWidth = min(innerWidth, FluidNotificationMaxWidth.roundToPx())
  return start + (innerWidth - cardWidth) / 2 to cardWidth
}

@Composable
internal fun Modifier.fluidNotificationTopArea(state: FluidNotificationHostState): Modifier {
  val safe = WindowInsets.safeDrawing
  val origin = remember { FluidNotificationHostOrigin() }
  return this
    .fillMaxWidth()
    .statusBarsPadding()
    .padding(vertical = NotificationTopMargin)
    .onGloballyPositioned { origin.offset = it.positionInWindow() }
    .layout { measurable, constraints ->
      if (!constraints.hasBoundedWidth) {
        val placeable = measurable.measure(constraints)
        return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
      }
      val width = constraints.maxWidth
      val (start, cardWidth) = fluidNotificationCardSpan(state.reportedAreas, origin.offset.x, width, safe)
      val placeable = measurable.measure(constraints.copy(minWidth = cardWidth, maxWidth = cardWidth))
      layout(width, placeable.height) { placeable.place(start, 0) }
    }
}

/**
 * F8.106 · Il posto della card in basso: a tutta finestra, e dentro la card nella colonna del contenuto, sopra i pezzi in
 * basso, i tasti di sistema e la tastiera ([fluidNotificationBottomRoom]). Tutto si legge nel layout: una tab bar che si
 * piega o una tastiera che sale spostano la card senza ricomporre niente.
 *
 * F8.120 · Anche la forma si decide qui ([fluidNotificationBottomSlot]): il campo con il fuoco non si copre, con poco
 * posto la card si fa compatta ([form]), e senza posto aspetta, non posata e col tempo fermo.
 */
@Composable
internal fun Modifier.fluidNotificationBottomArea(state: FluidNotificationHostState, form: FluidNotificationBottomForm): Modifier {
  val navigation = WindowInsets.navigationBars
  val safe = WindowInsets.safeDrawing
  val status = WindowInsets.statusBars
  val ime = WindowInsets.ime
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
      val (cardStart, cardWidth) = fluidNotificationCardSpan(areas, at.x, width, safe)
      val cardLeft = at.x + cardStart
      val cardRight = cardLeft + cardWidth
      val systemRoom = max(
        navigation.getBottom(this) + NotificationSystemGap.roundToPx(),
        safe.getBottom(this) + NotificationKeyboardGap.roundToPx(),
      )
      val keyboard = ime.getBottom(this)
      val visibleBottom = at.y + height - keyboard
      val room = fluidNotificationBottomRoom(
        hostTop = at.y, hostBottom = at.y + height, cardLeft = cardLeft, cardRight = cardRight,
        avoided = areas.filter { it.kind == FluidNotificationAreaKind.Avoid }.map { it.rect },
        systemRoomPx = systemRoom.toFloat(), gapPx = NotificationAvoidGap.toPx(), visibleBottom = visibleBottom,
      ).roundToInt()
      val top = status.getTop(this) + NotificationTopMargin.roundToPx()
      val floor = height - room
      // I campi con il fuoco sotto la card in larghezza, sopra la tastiera; un editor alto più di mezza finestra no.
      val fields = areas.asSequence()
        .filter { it.kind == FluidNotificationAreaKind.Field }
        .map { it.rect }
        .filter { it.width > 0f && it.height > 0f && it.right > cardLeft && it.left < cardRight }
        .filter { it.top < visibleBottom && it.height <= height / 2f }
        .map { (it.top - at.y)..(it.bottom - at.y) }
        .toList()
      val maxHeight = (height - top - systemRoom).coerceAtLeast(0)
      val placeable = measurable.measure(Constraints.fixedWidth(cardWidth).copy(maxHeight = maxHeight))
      val gap = NotificationAvoidGap.toPx()
      val h = placeable.height
      if (form.expanded) {
        // Aperta a mano: piena, nel primo posto in cui ci sta; se non c'è, come in F8.106: sale fino alla barra di stato,
        // ma mai sotto la tastiera.
        val opened = fluidNotificationBottomSlot(top.toFloat(), floor.toFloat(), fields, gap, h.toFloat(), Float.MAX_VALUE, false)
        val y = if (opened.form != FluidNotificationForm.Waiting) opened.bottom.roundToInt() - h
        else min(max(floor - h, top), height - systemRoom - h)
        Snapshot.withoutReadObservation { state.presentation.notification?.id }?.let { state.setWaiting(it, false) }
        return@layout layout(width, height) { placeable.place(cardStart, y) }
      }
      val slot = fluidNotificationBottomSlot(
        top.toFloat(), floor.toFloat(), fields, gap,
        fullHeight = form.fullHeight.takeIf { it >= 0 }?.toFloat() ?: NotificationFullEstimate.toPx(),
        compactHeight = form.compactHeight.takeIf { it >= 0 }?.toFloat() ?: NotificationCompactEstimate.toPx(),
        keyboardOpen = keyboard > 0,
      )
      // La forma da comporre: la card la legge nella composizione, e il cambio arriva al fotogramma dopo. Senza posto si
      // prepara la compatta, la prima che ci starà.
      val compact = slot.form != FluidNotificationForm.Full
      form.wanted.value = compact
      val waiting = slot.form == FluidNotificationForm.Waiting
      Snapshot.withoutReadObservation { state.presentation.notification?.id }?.let { state.setWaiting(it, waiting) }
      layout(width, height) {
        // In attesa la card non si posa: niente da vedere, da toccare o da leggere con TalkBack finché non ha un posto.
        // Mentre cambia forma la molla dell'altezza la porta alla misura giusta col fondo già al suo posto: se per qualche
        // fotogramma è più alta del tratto, esce in cima, mai sopra il campo.
        if (!waiting) placeable.place(cardStart, slot.bottom.roundToInt() - h)
      }
    }
}

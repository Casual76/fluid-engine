/*
 * Chi muove le pagine: il dito dentro l'app, uno scorrimento che passa la mano, il back di sistema.
 *
 * Il trascinamento "ovunque" e la sua regola di rilascio vengono da LibrePods, **GPL-3.0**:
 *
 *   me.kavishdevar.librepods.presentation.navigation.SwipeBack.kt
 *     righe 152-182 (il back predittivo: segue, poi conferma o annulla)
 *     righe 184-196 e 226-257 (`draggable` orizzontale sulla pagina, i figli che consumano vincono)
 *   https://github.com/librepods-org/librepods, branch `android/rewrite`, commit 3d4d270.
 *
 * Licenza: GPL-3.0, https://www.gnu.org/licenses/gpl-3.0.html; vedi LICENSES/LibrePods.md.
 *
 * **Cosa abbiamo cambiato.**
 *   - il riconoscitore sta sull'host, non sulla pagina che si muove: le posizioni del dito dentro un
 *     layer traslato sono relative al layer, e una pagina che insegue il dito vedrebbe il dito fermo;
 *   - la corsa e' `dito − contatto` dal fotogramma che supera la soglia (LibrePods accumula i delta di
 *     `draggable` dopo la soglia: la pagina restava indietro di una soglia rispetto al dito);
 *   - i primi 20 dp del bordo reclamano il dito *prima* dei figli; un primo movimento contro
 *     l'uscita abbandona; uno scorrimento orizzontale al suo inizio passa la mano;
 *   - il back di sistema arriva dal dispatcher di navigationevent con `touchX` (non
 *     `PredictiveBackHandler` col `progress`), cosi' i gestori interni dell'app restano prima di noi;
 *   - il dito dentro l'app, quando conferma, non toglie la pagina: manda al dispatcher lo stesso
 *     "indietro" completato del sistema, e se un `BackHandler` della pagina risponde per primo la
 *     pagina torna sotto il dito e il gestore decide (LibrePods non ha `BackHandler` da rispettare);
 *   - la velocita' e' misurata e passa alla molla; nessuna vibrazione durante il gesto.
 */
package dev.antigravity.fluidengine.ui.page

import android.os.Build
import android.os.SystemClock
import android.view.RoundedCorner
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.VelocityTracker1D
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import kotlin.math.abs

/**
 * Tirando la sorgente verso l'alto, [onOpen] inserisce una volta la destinazione nella pila. Il
 * gesto può ancora annullare quell'inserimento. Il tap e la semantica restano al controllo.
 * La sorgente dello zoom si dichiara come per il tap. Un accessorio fuori dall'host passa [state].
 * Se l'app rimuove anche l'accessorio durante il push, mette [fluidOpenGestureHost] sul genitore stabile.
 */
fun Modifier.fluidOpenGesture(
  direction: FluidOpenDirection = FluidOpenDirection.Up,
  state: FluidPageHostState? = null,
  onOpen: () -> Unit,
): Modifier = composed {
  val enclosing = LocalFluidPageTransition.current
  val host = state ?: enclosing ?: return@composed this
  val open = rememberUpdatedState(onOpen)
  if (host === enclosing) {
    // Il dito resta sull'host fermo anche se la sorgente si sposta o esce dalla composizione.
    pointerInput(host, direction) {
      awaitEachGesture {
        val down = awaitFirstDown(false, PointerEventPass.Initial)
        host.markOpenContact(down, open.value)
      }
    }
  } else {
    verticalPageInput(host, externalOpen = { open.value }, dismiss = false)
  }
}

/** Tiene il contatto sul genitore comune quando un accessorio esterno a FluidPageHost esce dalla composizione. */
fun Modifier.fluidOpenGestureHost(state: FluidPageHostState): Modifier = composed {
  verticalPageInput(state, dismiss = false)
}

/** Il figlio ha già consumato quanto poteva. Si accetta solo il residuo del dito nel verso richiesto. */
internal class VerticalPageHandoff(var sign: Int = 0) : NestedScrollConnection {
  private var pending = 0f
  var dragging = false

  override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
    if (source != NestedScrollSource.UserInput || sign == 0 || abs(available.y) <= abs(available.x)) return Offset.Zero
    if (!dragging && available.y * sign <= 0f) return Offset.Zero
    pending += available.y
    return Offset(0f, available.y)
  }

  override suspend fun onPreFling(available: Velocity): Velocity =
    if (dragging) Velocity(0f, available.y) else Velocity.Zero

  fun take(): Float = pending.also { pending = 0f }
}

@Composable
internal fun Modifier.verticalPageInput(
  state: FluidPageHostState,
  externalOpen: (() -> (() -> Unit))? = null,
  dismiss: Boolean = true,
): Modifier {
  val handoff = remember(state) { VerticalPageHandoff() }
  val current = rememberUpdatedState(externalOpen)
  return nestedScroll(handoff).pointerInput(state, dismiss) {
    awaitEachGesture {
      val down = awaitFirstDown(false, PointerEventPass.Initial)
      val external = current.value?.invoke()
      if (external != null && state.observesContact(down)) {
        state.markOpenContact(down, external)
        return@awaitEachGesture
      }
      if (external == null) state.observeContact(down)
      awaitPointerEvent(PointerEventPass.Main)
      val open = external ?: state.takeOpenContact(down)
      val retake = state.canRetakeVertical
      if (open == null && (!dismiss || !state.canDismissDown || down.position.y < state.barBottomPx)) return@awaitEachGesture
      handoff.sign = if (open != null) -1 else 1
      val tracker = VelocityTracker()
      tracker.addPointerInputChange(down)
      var token: Int? = if (retake) state.beginVertical(null) else null
      var childOwns = false
      try {
        if (token != null) {
          handoff.dragging = true
          down.consume()
        }
        while (true) {
          val pass = if (token == null) PointerEventPass.Main else PointerEventPass.Initial
          val event = awaitPointerEvent(pass)
          // Cancel a one-finger close if a second finger arrives, before consuming its motion.
          if (open == null && event.changes.count { it.pressed } > 1) break
          val change = event.changes.firstOrNull { it.id == down.id } ?: break
          tracker.addPointerInputChange(change)
          val speed = tracker.calculateVelocity().y
          if (!change.pressed) {
            token?.let { state.releaseVertical(it, speed); change.consume() }
            token = null
            break
          }
          var delta = change.position.y - change.previousPosition.y
          if (token == null) {
            val total = change.position - down.position
            if (abs(total.x) > viewConfiguration.touchSlop && abs(total.x) > abs(total.y) && !childOwns) break
            val residual = handoff.take()
            childOwns = childOwns || change.isConsumed
            if (residual != 0f) {
              delta = residual
            } else {
              if (childOwns || total.y * handoff.sign <= viewConfiguration.touchSlop || abs(total.x) >= abs(total.y)) continue
              delta = total.y
            }
            val resume = state.isMoving
            token = state.beginVertical(open) ?: break
            if (resume) delta = 0f
            handoff.dragging = true
          }
          change.consume()
          if (delta != 0f) state.moveVertical(token, delta, speed)
        }
      } finally {
        token?.let { state.releaseVertical(it, 0f, cancelled = true) }
        handoff.sign = 0
        handoff.dragging = false
        handoff.take()
      }
    }
  }
}

/**
 * Il riconoscitore del trascinamento indietro, sull'host (mai sulla pagina che si muove).
 *
 * - **Bordo** (i primi [FluidPageMotion.EdgeZoneDp] dp del lato d'ingresso): decide nel passaggio
 *   `Initial`, prima dei figli. Con la navigazione a gesti quei tocchi li prende il sistema; conta
 *   coi 3 tasti.
 * - **Ovunque**: decide nel passaggio `Main`, dopo i figli. Se un figlio ha consumato (cursore,
 *   interruttore, una lista che scorre, un pager) il dito e' suo; il riconoscitore resta a guardare,
 *   e se uno scorrimento orizzontale arriva al suo inizio e offre il resto ([FluidPageNestedScroll])
 *   prende la pagina da li'.
 * - Il primo superamento della soglia contro l'uscita, o in verticale, abbandona.
 * - Preso il dito, consuma tutto nel passaggio `Initial`: i figli vedono il gesto consumato e lasciano.
 */
internal fun Modifier.fluidPageBackSwipe(state: FluidPageHostState): Modifier =
  pointerInput(state) {
    val slop = viewConfiguration.touchSlop
    val edgePx = FluidPageMotion.EdgeZoneDp.dp.toPx()
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      state.recordDown(down.position, size)
      // La riga dei controlli della barra ancorata non e' pagina: un gesto che parte li' e' dei suoi
      // tasti (come in LibrePods, dove il contenitore del tasto indietro beve il dito). Conta anche
      // per il menu delle azioni, che dal click lungo si sceglie trascinando il dito di lato. Il
      // resto della pagina e' "ovunque" solo con `Anywhere` (di serie, dalla 3.0.3, e' `EdgeOnly`), con la
      // regola del Main qui sotto: **chi consuma vince**.
      // I tasti tengono il dito (3.0, `FluidPressGrip.HoldsFinger`: consumano gli spostamenti, e
      // `clickable` il contatto), quindi un trascinamento partito su un tasto della pagina non porta
      // indietro; e nemmeno uno partito su una riga, una card o un messaggio cliccabile (`clickable`
      // consuma il contatto) o sul segmentato (3.0.1). Il back «ovunque» parte dove nessuno prende
      // il dito, e sempre dal bordo. (Fino alla 3.0.0 questa nota diceva che i tasti non consumano:
      // era la regola della beta 1, cambiata dopo la beta 2.)
      if (down.position.y < state.barBottomPx) return@awaitEachGesture
      val dir = state.layoutDirectionSign

      // Una pagina che sta tornando a posto si riprende al volo, dal punto in cui e'.
      if (state.canGrab()) {
        val token = state.beginDrag(state.direction)
        if (token != null) {
          down.consume()
          trackDrag(state, token, down.id, down.position.x, state.travelPx, state.direction, null)
          return@awaitEachGesture
        }
      }

      val mode = state.swipeMode() ?: return@awaitEachGesture
      if (mode == FluidBackSwipe.Off) return@awaitEachGesture
      val fromEdge = if (dir > 0) down.position.x else size.width - down.position.x
      val inEdge = fromEdge <= edgePx
      if (!inEdge && mode == FluidBackSwipe.EdgeOnly) return@awaitEachGesture
      val pass = if (inEdge) PointerEventPass.Initial else PointerEventPass.Main

      var watching = false
      var lastX = down.position.x
      try {
        while (true) {
          val event = awaitPointerEvent(if (watching) PointerEventPass.Main else pass)
          val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
          if (!change.pressed) return@awaitEachGesture

          if (watching) {
            val handed = state.takeHandoff()
            if (handed > 0f) {
              // Lo scorrimento e' arrivato al suo inizio: il resto del dito e' della pagina, che
              // parte gia' spostata di quel resto e da qui segue il dito pixel per pixel.
              val resumed = state.resumesTravelOnDrag()
              val token = state.beginDrag(dir) ?: return@awaitEachGesture
              // Il push continua fino alla presa: aggiungergli anche il tratto gia' percorso dal
              // dito farebbe un salto. Un gesto nuovo conserva invece il resto offerto dal figlio.
              val anchorX = if (resumed) change.position.x else lastX - handed * state.direction
              change.consume()
              trackDrag(state, token, down.id, anchorX, state.travelPx, state.direction, change)
              return@awaitEachGesture
            }
            lastX = change.position.x
            continue
          }

          if (!inEdge && change.isConsumed) {
            // Un figlio si e' preso il dito: si guarda, nel caso passi la mano.
            watching = true
            state.handoffWatcher = mode == FluidBackSwipe.Anywhere
            lastX = change.position.x
            continue
          }

          val dx = change.position.x - down.position.x
          val dy = change.position.y - down.position.y
          val abandoned = when {
            abs(dx) > slop && abs(dx) > abs(dy) -> {
              if (dx * dir > 0f) {
                val resumed = state.resumesTravelOnDrag()
                val token = state.beginDrag(dir) ?: return@awaitEachGesture
                val anchorX = if (resumed) change.position.x else down.position.x
                change.consume()
                trackDrag(state, token, down.id, anchorX, state.travelPx, state.direction, change)
                return@awaitEachGesture
              }
              true
            }
            abs(dy) > slop -> true
            else -> false
          }
          if (abandoned) {
            if (inEdge || mode != FluidBackSwipe.Anywhere) return@awaitEachGesture
            // Contro l'uscita o in verticale: non e' un back. Ma un pager o una riga che scorre
            // potrebbero tornare al loro inizio e passare la mano, quindi si resta a guardare.
            watching = true
            state.handoffWatcher = true
            lastX = change.position.x
          }
        }
      } finally {
        state.handoffWatcher = false
        state.takeHandoff()
      }
    }
  }

/**
 * Il dito tiene la pagina: corsa = dito − ancora, snap sincrono a ogni evento, velocita' misurata
 * e passata alla molla al rilascio. Tutto consumato in `Initial`.
 *
 * La velocita' si misura come la misura `draggable` (`addPointerInputChange`: anche i campioni
 * storici di un evento che ne raccoglie piu' d'uno), nelle coordinate dell'host, che non si muove.
 */
private suspend fun AwaitPointerEventScope.trackDrag(
  state: FluidPageHostState,
  token: Int,
  pointer: PointerId,
  anchorX: Float,
  startTravel: Float,
  dir: Int,
  first: PointerInputChange?,
) {
  val tracker = VelocityTracker()
  if (first != null) {
    tracker.addPointerInputChange(first)
    state.dragTo(token, FluidPageMotion.inAppTravel(first.position.x, anchorX, dir, startTravel))
  }
  var released = false
  try {
    while (true) {
      val event = awaitPointerEvent(PointerEventPass.Initial)
      val change = event.changes.firstOrNull { it.id == pointer } ?: break
      // Compose consegna ACTION_CANCEL come un alzato sintetico già consumato.
      // Leggerlo prima del nostro consume evita un pop spurio oltre la soglia.
      val cancelled = !change.pressed && change.isConsumed
      change.consume()
      if (!state.isDragging(token)) {
        // La pila e' cambiata sotto il dito: la pagina e' andata, il resto del gesto si beve.
        if (!change.pressed) {
          released = true
          return
        }
        continue
      }
      tracker.addPointerInputChange(change)
      if (!change.pressed) {
        released = true
        if (cancelled) state.release(token, 0f, decided = false)
        else state.release(token, tracker.calculateVelocity().x * dir)
        return
      }
      state.dragTo(token, FluidPageMotion.inAppTravel(change.position.x, anchorX, dir, startTravel))
    }
  } finally {
    // Il puntatore sparito o un host smontato non hanno confermato un back.
    if (!released) state.release(token, 0f, decided = false)
  }
}

/**
 * Il passaggio di mano da uno scorrimento orizzontale: quando una riga che scorre (o un pager) e'
 * al suo inizio e il dito continua verso l'uscita, il resto che nessuno ha consumato va alla pagina.
 * Mentre la pagina e' del dito, il resto orizzontale si beve: niente stiramento di overscroll sotto
 * una pagina che si sposta, niente lancio della riga quando la pagina la lascia.
 */
internal class FluidPageNestedScroll(private val state: FluidPageHostState) : NestedScrollConnection {

  override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
    if (source != NestedScrollSource.UserInput) return Offset.Zero
    if (state.isHorizontalDrag) return Offset(available.x, 0f)
    val towardExit = available.x * state.layoutDirectionSign
    if (towardExit > 0f && abs(available.x) > abs(available.y) && state.offerHandoff(towardExit)) {
      return Offset(available.x, 0f)
    }
    return Offset.Zero
  }

  override suspend fun onPreFling(available: Velocity): Velocity =
    if (state.isHorizontalDrag) Velocity(available.x, 0f) else Velocity.Zero
}

/** L'informazione che l'host pubblica al dispatcher: nessuna, il back e' tutto quello che fa. */
internal object FluidPageBackInfo : NavigationEventInfo()

/**
 * Il back di sistema, dal dispatcher di navigationevent.
 *
 * Con la navigazione a gesti (Android 14+) arrivano inizio, avanzamenti e fine: la pagina segue
 * `touchX`, il dito vero, e il `progress` del sistema (smussato da una sua molla e scalato su una
 * sua distanza) serve solo a capire in anticipo un annullo. Coi 3 tasti, o fino ad Android 13, arriva
 * solo la fine: e' un tap-back, l'app toglie la pagina e la molla l'accompagna fuori.
 *
 * Registrato sullo stesso dispatcher dei `BackHandler` dell'app *prima* delle pagine: chi si
 * registra dopo (un modale, una selezione) passa davanti, come deve.
 *
 * **Un dito, un pilota (3.0.4).** Con la navigazione a gesti l'app vede il dito che parte dal bordo
 * finche' il sistema non se lo prende (riceve un annullo del puntatore), e il riconoscitore del bordo
 * puo' aver gia' cominciato a tirare la pagina. Il sistema allora la prende *da dov'e'*: l'ancora si
 * sposta perche' il primo evento dia la corsa che la pagina ha gia', invece di farla saltare sotto il
 * dito (fino a 20 dp). Vale anche per una pagina che sta tornando a posto, come la ripresa a dito.
 */
internal class FluidPageBackHandler(private val state: FluidPageHostState) :
  NavigationEventHandler<FluidPageBackInfo>(FluidPageBackInfo, false) {

  private var token: Int? = null

  /** Un gesto di sistema è cominciato qui e non è ancora finito: vedi [FluidPageHostState.refreshBackEnabled]. */
  var inHand = false
    private set

  /** [FluidPageHostState.arrivals] quando il gesto è cominciato. */
  private var arrivals = 0
  private var anchor = 0f
  private var direction = 1
  private var lastTouchX = 0f
  private var lastProgress = 0f
  private var cancelInferred = false

  /** Dove il dito sta fermo, e per quanti eventi di fila da allora il progresso e' sceso. */
  private var stillTouchX = 0f
  private var stillFalls = 0

  /** Il punto piu' lontano dal bordo che il dito ha toccato in questo gesto (`touchX` per il verso). */
  private var farthest = Float.NEGATIVE_INFINITY
  private val tracker = VelocityTracker1D(isDataDifferential = false)

  override fun onBackStarted(event: NavigationEvent) {
    reset()
    inHand = true
    arrivals = state.arrivals
    val edge = when (event.swipeEdge) {
      NavigationEvent.EDGE_LEFT -> FluidSwipeEdge.Left
      NavigationEvent.EDGE_RIGHT -> FluidSwipeEdge.Right
      else -> FluidSwipeEdge.None
    }
    // Anche il push riprendibile conserva il fotogramma. Expand resta un gesto nuovo, col ripiego.
    val resumed = state.resumesTravelOnDrag()
    val requestedDirection = FluidPageMotion.systemDirection(edge, state.layoutDirectionSign)
    val started = state.beginDrag(requestedDirection, takeOver = true) ?: return
    // Il bordo opposto non cambia il verso di una corsa che lo stato ha conservato.
    direction = state.direction
    token = started
    anchor = if (resumed) {
      event.touchX - state.travelPx * direction
    } else {
      FluidPageMotion.systemAnchor(
        firstTouchX = event.touchX,
        edge = edge,
        hostLeft = state.hostLeftInWindow,
        hostRight = state.hostRightInWindow,
        windowWidth = state.windowWidth,
      )
    }
    restartStill(event)
    farthest = event.touchX * direction
    follow(started, event)
  }

  override fun onBackProgressed(event: NavigationEvent) {
    val current = token ?: return
    // Annullato perché sotto è cambiata la pagina: il resto del gesto si beve, anche se il dito c'è ancora.
    if (!state.isCurrent(current)) return
    if (cancelInferred) {
      if (abs(event.touchX - lastTouchX) < FluidPageMotion.SystemStillPx) {
        lastProgress = event.progress
        return
      }
      // Il dito c'era ancora: si riprende la pagina da dove la molla l'ha portata, e da li' la si
      // muove quanto il dito. Rimetterla sotto il punto di prima era un salto in avanti.
      val again = state.beginDrag(direction, takeOver = true) ?: return
      direction = state.direction
      token = again
      cancelInferred = false
      anchor = event.touchX - state.travelPx * direction
      restartStill(event)
      follow(again, event)
      return
    }
    // Il dito fermo si misura dal punto in cui si e' fermato, non dall'evento prima: un dito che va
    // piano (meno di mezzo pixel per evento) si sta muovendo.
    if (abs(event.touchX - stillTouchX) >= FluidPageMotion.SystemStillPx || event.progress >= lastProgress) {
      restartStill(event)
    } else {
      stillFalls++
    }
    val reach = event.touchX * direction
    farthest = maxOf(farthest, reach)
    if (FluidPageMotion.inferSystemCancel(stillFalls, reach, farthest)) {
      cancelInferred = true
      lastProgress = event.progress
      state.release(current, 0f, decided = false)
      return
    }
    follow(current, event)
  }

  private fun restartStill(event: NavigationEvent) {
    stillTouchX = event.touchX
    stillFalls = 0
  }

  override fun onBackCompleted() {
    val current = token
    if (current == null) {
      // Un gesto che l'host non ha potuto prendere vale come il tasto, ma non per una pagina aperta dopo il suo inizio.
      if (!inHand || arrivals == state.arrivals) state.requestBack()
    } else {
      val velocity = tracker.calculateVelocity() * direction
      if (cancelInferred) state.systemCommit(current, velocity) else state.release(current, velocity, decided = true)
    }
    finish()
  }

  override fun onBackCancelled() {
    val current = token
    if (current != null && !cancelInferred) {
      state.release(current, tracker.calculateVelocity() * direction, decided = false)
    }
    finish()
  }

  private fun finish() {
    reset()
    inHand = false
    state.refreshBackEnabled()
  }

  private fun follow(current: Int, event: NavigationEvent) {
    lastTouchX = event.touchX
    lastProgress = event.progress
    val time = if (event.frameTimeMillis > 0L) event.frameTimeMillis else SystemClock.uptimeMillis()
    tracker.addDataPoint(time, event.touchX)
    state.dragTo(
      current,
      FluidPageMotion.systemTravel(event.touchX, anchor, direction, state.exitTravel()),
    )
  }

  private fun reset() {
    token = null
    cancelInferred = false
    stillFalls = 0
    farthest = Float.NEGATIVE_INFINITY
    tracker.resetTracking()
  }
}

/** I raggi degli angoli del display (API 31+), 0 dove non ci sono o prima. */
internal fun displayCornerRadii(view: View): FluidPageCorners =
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) displayCornerRadii31(view) else FluidPageCorners.Zero

@RequiresApi(Build.VERSION_CODES.S)
private fun displayCornerRadii31(view: View): FluidPageCorners {
  val insets = view.rootWindowInsets ?: return FluidPageCorners.Zero
  fun radius(position: Int): Float = insets.getRoundedCorner(position)?.radius?.toFloat() ?: 0f
  return FluidPageCorners(
    topLeft = radius(RoundedCorner.POSITION_TOP_LEFT),
    topRight = radius(RoundedCorner.POSITION_TOP_RIGHT),
    bottomRight = radius(RoundedCorner.POSITION_BOTTOM_RIGHT),
    bottomLeft = radius(RoundedCorner.POSITION_BOTTOM_LEFT),
  )
}

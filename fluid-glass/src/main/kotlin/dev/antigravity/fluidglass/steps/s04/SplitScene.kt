package dev.antigravity.fluidglass.steps.s04

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.NoOpFluidHaptics
import dev.antigravity.fluidengine.ui.haptics.rememberFluidHaptics
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.GuideSpring
import dev.antigravity.fluidglass.contract.InviteGesture
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScene
import dev.antigravity.fluidglass.contract.StepScope
import dev.antigravity.fluidglass.guide.Bridges
import dev.antigravity.fluidglass.guide.RealGlass
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Passo 4, «Stacca una goccia». Cinque gocce fuse: se ne tira una, il ponte si allunga e si rompe. Le altre le vanno un po' dietro, come fa
 * l'acqua, e quando il ponte cede tornano indietro. Una goccia lasciata vicino si riattacca da sola: il ponte lo decide la distanza.
 *
 * Si possono tirare due gocce insieme, una per dito.
 */
internal class SplitScene : StepScene {
  override val step = Step.Split

  /** Dove sono le gocce che qualcuno ha spostato, in parti di finestra: cosi' girando il tablet restano dalla loro parte. */
  private val moved = arrayOfNulls<Offset>(Drops.size)
  private var gesture: InviteGesture? = null
  /** Il grappolo dell'ultima finestra chiesta: mentre si tira serve a ogni movimento. */
  private var cluster: GuidePose? = null; private var clusterOn: Stage? = null

  override fun pose(stage: Stage): GuidePose = cluster?.takeIf { clusterOn === stage } ?: clusterOf(stage).also { cluster = it; clusterOn = stage }

  private fun clusterOf(stage: Stage): GuidePose {
    // In una finestra bassa il grappolo si stringe, gocce, distanze e ponti insieme: deve restare posto per tirarne via una.
    val tight = min(1f, stage.free(step).height / stage.px(Room * stage.dropScale))
    val k = stage.dropScale * tight; val x = stage.width / 2f; val y = stage.height * if (stage.landscape) .45f else .40f
    // Senza il vetro vero non ci sono ponti, e fra tre gocce resterebbe un buchino di sabbia: li' stanno un po' piu' strette.
    val apart = k * if (RealGlass) 1.02f else .93f
    return stage.fit(step, GuidePose(Drops.map { (dx, dy, r) -> stage.circle(x + dx * apart, y + dy * apart, r * k) }, blend = (Blend * tight).dp))
  }

  override fun poseNow(stage: Stage): GuidePose {
    val rest = pose(stage)
    if (moved.all { it == null }) return rest
    return rest.copy(pieces = rest.pieces.mapIndexed { i, s -> moved[i]?.let { resting(stage, s.at(Offset(it.x * stage.size.width, it.y * stage.size.height))) } ?: s })
  }

  /**
   * Solo per scegliere in mano: a quanti dp di dito si stacca la goccia tirata come fa l'invito; zero, la strada di sempre. Il ponte non cambia: e' la
   * goccia che va un po' piu' avanti del dito finche' non si stacca, e poi resta avanti di quel tanto.
   */
  internal var tearAt = 0f
  private fun ahead(drag: Offset, stage: Stage): Offset {
    val far = drag.getDistance(); if (tearAt <= 0f || far <= 0f) return Offset.Zero
    return drag * (min(far, stage.px(tearAt)) / far * max(0f, Natural / tearAt - 1f))
  }

  /** Dove si ferma una goccia lasciata li': tutta in vista, e non sopra una scritta o un tasto. */
  private fun resting(stage: Stage, drop: FluidForm.Slab): FluidForm.Slab =
    stage.fit(step, GuidePose(listOf(drop.at(stage.inside(drop.frame.center, drop.frame.size))))).pieces.single()

  /** Dove va una goccia staccata senza dito: la prima in alto a destra, l'altra in basso a sinistra. Se li' c'e' una scritta si scosta come le altre. */
  private fun aside(stage: Stage, piece: Int): Offset = when {
    piece == Puller -> stage.at(stage.width * .80f, stage.height * .20f)
    stage.landscape -> stage.at(stage.width / 2f - 270f, stage.height * .45f + 90f)
    else -> stage.at(stage.width * .26f, stage.height * .59f)
  }

  /**
   * La seconda goccia se ne va in alto a destra, dove la porta anche [help]. Si legge dove sta mentre si disegna, non quando si compone. Il tratto e' lungo
   * apposta: chi lo copia si ferma prima, e la goccia deve staccarsi lo stesso.
   */
  override fun invite(scope: StepScope): InviteGesture = gesture ?: InviteGesture(accompanies = false) { u ->
    val s = scope.stage; val from = scope.guide.pieces.getOrNull(Puller)?.frame?.center ?: Offset.Zero
    val aim = if (s.landscape) s.at(s.width / 2f + 260f, s.height * .45f - 70f) else s.at(s.width * .80f, max(s.height * .20f, s.free(step).top / s.unit))
    lerp(from, reach(s, from, aim), u)
  }.also { gesture = it }

  /**
   * Dove finisce davvero il tratto che va da [from] verso [aim]: abbastanza lontano perche' ne bastino tre quarti. La goccia si stacca a una distanza che
   * cresce con le gocce, e in una finestra bassa come mezzo telefono [aim] da solo e' troppo vicino. Il dito resta sotto i tasti e il contatore, e
   * lontano dai lati, dove Android ascolta il gesto Indietro: se in alto non c'e' posto, la strada che manca la fa di fianco.
   */
  private fun reach(stage: Stage, from: Offset, aim: Offset): Offset {
    val drop = pose(stage).pieces[Puller].frame.width / (2f * Drops[Puller].third); val far = (aim - from).getDistance()
    if (far <= 0f) return aim
    val long = max(far, drop * Natural * Copied); val end = from + (aim - from) * (long / far)
    val y = max(end.y, min(stage.free(step).top, from.y)); val up = y - from.y; val beside = sqrt(max(0f, long * long - up * up))
    val x = if (y == end.y) end.x else if (aim.x < from.x) from.x - beside else from.x + beside
    val side = min(stage.px(Side), stage.size.width / 2f)
    return Offset(x.coerceIn(side, stage.size.width - side), y)
  }

  @Composable
  override fun Content(scope: StepScope) = with(scope) {
    val hands = remember(scope) { Hands(scope) }
    val haptics = rememberFluidHaptics(); val still = LocalFluidMotionPolicy.current.reducedMotion
    SideEffect { hands.haptics = haptics; hands.still = still }
    Box(Modifier.fillMaxSize().pointerInput(hands, stage.size, stage.density) { hands.listen(this) })
    // Un ponte si rompe anche dopo, mentre la goccia lasciata scivola via: si guarda a ogni fotogramma in cui il vetro si muove, e da fermo mai.
    LaunchedEffect(hands, isActive) { if (isActive) snapshotFlow { guide.pieces }.collect { hands.look() } else hands.forget() }
    Box(Modifier.onPiece(Puller).action(stringResource(R.string.action_split)) { hands.help() })
  }

  private class Hand(val id: PointerId, val piece: Int, val grip: Offset, val down: Offset, var center: Offset) {
    val tracker = VelocityTracker(); var travel = 0f
  }

  /** Le dita sulle gocce, e quello che le gocce fanno. */
  private inner class Hands(private val scope: StepScope) {
    var haptics: FluidHaptics = NoOpFluidHaptics
    var still = false
    private val hands = ArrayList<Hand>(2)
    private val bridges = Bridges()
    /** Chi e' stato preso almeno una volta: solo i suoi ponti contano. Quelli che si rompono arrivando qui no. */
    private val touched = BooleanArray(Drops.size)
    private val free = BooleanArray(Drops.size)
    /** A che distanza dalla piu' vicina si e' rotto l'ultimo ponte. */
    private val brokeAt = FloatArray(Drops.size)
    /** Di quanto le altre si sporgono verso chi tira: l'ultima meta' data al vetro, e quella nuova. */
    private val leanX = FloatArray(Drops.size); private val leanY = FloatArray(Drops.size); private val nextX = FloatArray(Drops.size); private val nextY = FloatArray(Drops.size)

    private val stage get() = scope.stage
    private val guide get() = scope.guide

    suspend fun listen(input: PointerInputScope) = input.awaitPointerEventScope {
      try {
        while (true) {
          val changes = awaitPointerEvent().changes
          for (i in changes.indices) {
            val c = changes[i]
            if (c.changedToDown()) { grab(c); continue }
            val hand = hands.firstOrNull { it.id == c.id } ?: continue
            // Anche il dito che si alza passa dalla misura: se prima era fermo, la goccia non parte con la velocita' di prima.
            if (!c.pressed) { hand.tracker.addPointerInputChange(c); release(hand, cancelled = c.isConsumed) } else if (c.position != c.previousPosition) { pull(hand, c); c.consume() }
          }
        }
      } finally { while (hands.isNotEmpty()) release(hands.last(), cancelled = true) }
    }

    /**
     * Il passo non e' piu' questo: un dito rimasto giu' non ha piu' niente in mano. E se ci si ripensa, le gocce che tornano ai loro posti si
     * staccano da sole: non e' un gesto, e non si deve sentire.
     */
    fun forget() {
      for (i in hands.indices) { guide.press(hands[i].piece, false); if (hands[i].travel > stage.px(Tap)) leave(hands[i].piece, hands[i].center) }
      hands.clear(); leanX.fill(0f); leanY.fill(0f); touched.fill(false); free.fill(false)
    }

    private fun grab(c: PointerInputChange) {
      if (!scope.isActive) return
      val piece = guide.pieceAt(c.position, stage.px(16f))
      if (piece !in Drops.indices || hands.any { it.piece == piece }) return
      // Presa al volo: resta dov'e', anche se stava andando da qualche parte.
      val center = guide.pieces.getOrNull(piece)?.frame?.center ?: return
      hands += Hand(c.id, piece, center - c.position, c.position, center).also { it.tracker.addPointerInputChange(c) }
      touched[piece] = true
      guide.press(piece, true); guide.hold(piece, center)
      c.consume()
    }

    private fun pull(hand: Hand, c: PointerInputChange) {
      hand.tracker.addPointerInputChange(c); hand.travel = max(hand.travel, (c.position - hand.down).getDistance())
      hand.center = stage.inside(c.position + hand.grip + ahead(c.position - hand.down, stage), sizeOf(hand.piece))
      guide.hold(hand.piece, hand.center)
      look()
    }

    private fun release(hand: Hand, cancelled: Boolean) {
      hands.remove(hand); guide.press(hand.piece, false)
      leanX.fill(0f); leanY.fill(0f)
      var push = Offset.Zero
      // Un tocco non la sposta: ha ceduto sotto il dito e torna dov'era.
      if (hand.travel > stage.px(Tap)) {
        val v = if (cancelled) Offset.Zero else hand.tracker.calculateVelocity().let { Offset(it.x, it.y) }
        val far = v * .1f; val end = resting(stage, pose(stage).pieces[hand.piece].at(hand.center + far)).frame.center; val way = end - hand.center
        // Se il bordo la ferma prima, parte piu' piano: non esce e non rimbalza. Se deve scostarsi da una scritta, parte da ferma.
        val share = if (far == Offset.Zero) 1f else ((way.x * far.x + way.y * far.y) / far.getDistanceSquared()).coerceIn(0f, 1f)
        push = v * (.5f * share)
        leave(hand.piece, end)
      }
      guide.steer(poseNow(stage), push, GuideSpring.Release, release = hand.piece)
    }

    /** Da adesso il posto di [piece] e' questo. */
    private fun leave(piece: Int, at: Offset) { moved[piece] = Offset(at.x / stage.size.width, at.y / stage.size.height) }

    /** Il gesto senza dito: una goccia in alto a destra, e la volta dopo un'altra in basso a sinistra. */
    fun help() {
      val piece = if (moved[Puller] == null) Puller else Second
      leave(piece, aside(stage, piece)); touched[piece] = true
      guide.steer(poseNow(stage), Offset.Zero, GuideSpring.Release, release = piece)
      scope.done()
    }

    fun look() {
      val pieces = guide.pieces
      if (!scope.isActive || pieces.size != Drops.size) return
      bridges.read(pieces, if (RealGlass) blend else 0f)
      for (i in Drops.indices) {
        if (!touched[i]) continue
        val alone = bridges.isAlone(i)
        // Sul punto di rompersi mezzo dp basta a rifare il ponte per un fotogramma: si e' riattaccata solo quando e' tornata un po' indietro.
        if (!free[i]) { if (alone) { free[i] = true; brokeAt[i] = nearest(i); broken(i, pieces) } }
        else if (!alone && nearest(i) < brokeAt[i] - stage.px(Regain)) free[i] = false
      }
      lean(pieces)
    }

    /** Il ponte ha ceduto: un colpo solo, nella mano e nel vetro. Tirata per il lungo, la goccia si ritira per il lungo. */
    private fun broken(piece: Int, pieces: List<FluidForm.Slab>) {
      haptics.play(FluidHapticEvent.Threshold); scope.done()
      var other = -1
      for (j in pieces.indices) if (j != piece && (other < 0 || bridges.gap(piece, j) < bridges.gap(piece, other))) other = j
      val d = pieces[piece].frame.center - pieces[other].frame.center; val long = d.getDistanceSquared(); if (long <= 0f) return
      val across = (d.x * d.x - d.y * d.y) / long; val hit = stage.px(Recoil) * across
      guide.bump(piece, Offset(-hit, hit)); guide.bump(other, Offset(-hit, hit) * .5f)
    }

    /** Finche' il ponte tiene, le altre si sporgono verso la goccia tirata: la piu' vicina di piu', le grandi di meno. */
    private fun lean(pieces: List<FluidForm.Slab>) {
      nextX.fill(0f); nextY.fill(0f)
      if (!still) for (n in hands.indices) {
        val h = hands[n].piece; if (free[h]) continue
        val near = nearest(h)
        val stretch = (near / (blend * 1.5f)).coerceIn(0f, 1f)
        if (stretch <= 0f) continue
        val at = pieces[h].frame.center
        for (j in pieces.indices) {
          if (hands.any { it.piece == j }) continue
          val d = at - pieces[j].frame.center; val far = d.getDistance(); if (far <= 0f) continue
          val pull = stage.px(Lean * stage.dropScale) * stretch * exp(-(bridges.gap(h, j) - near) / stage.px(18f)) * sqrt(Drops[Second].third / Drops[j].third)
          nextX[j] += d.x / far * pull; nextY[j] += d.y / far * pull
        }
      }
      var change = 0f
      for (j in Drops.indices) change = max(change, max(abs(nextX[j] - leanX[j]), abs(nextY[j] - leanY[j])))
      // Sotto mezzo dp non si vede: la meta' resta quella, e il vetro puo' fermarsi.
      if (change < stage.px(.5f)) return
      nextX.copyInto(leanX); nextY.copyInto(leanY)
      val base = poseNow(stage)
      guide.steer(
        base.copy(pieces = base.pieces.mapIndexed { j, s -> s.copy(frame = s.frame.translate(leanX[j], leanY[j])) }),
        Offset.Zero, if (hands.any { !free[it.piece] }) Follow else GuideSpring.Release, release = Nobody,
      )
    }

    /** Quanta sabbia c'e' fra la goccia [piece] e la piu' vicina. */
    private fun nearest(piece: Int): Float { var near = Float.MAX_VALUE; for (j in Drops.indices) if (j != piece) near = minOf(near, bridges.gap(piece, j)); return near }

    private fun sizeOf(piece: Int): Size = pose(stage).pieces[piece].frame.size
    /** Il raggio del ponte in questa finestra, in pixel. */
    private val blend: Float get() = stage.px(pose(stage).blend.value)
  }

  internal companion object {
    /** Centro rispetto al mezzo del grappolo e raggio, in dp della sabbia: `posa` della pagina. */
    val Drops = listOf(Triple(-34f, -26f, 56f), Triple(42f, -14f, 44f), Triple(14f, 46f, 35f), Triple(-46f, 40f, 27f), Triple(54f, 40f, 30f))
    /** Il raggio del ponte, in dp: quello di serie di [GuidePose]. */
    private const val Blend = 22f
    /** Quanto spazio in altezza vuole il grappolo, in dp: e' alto 164, e in quello che avanza una goccia deve potersi staccare. */
    private const val Room = 230f
    /** A quanti dp si stacca la seconda goccia, tirata come fa l'invito. */
    private const val Natural = 106f
    /** Quanto e' piu' lungo il tratto dell'invito: copiato per tre quarti, passa lo strappo con un po' di margine. */
    private const val Copied = 1.42f
    /** Quanto sta lontano dai lati il dito mostrato, in dp: la fascia del gesto Indietro ne prende 24. */
    private const val Side = 28f
    /** Quanto si sporgono al massimo le altre gocce, in dp. */
    const val Lean = 9f
    /** Il contraccolpo della rottura, in dp al secondo. */
    const val Recoil = 200f
    /** Di quanto deve riavvicinarsi, in dp, una goccia staccata per dirsi di nuovo attaccata. */
    private const val Regain = 4f
    /** Un dito che si sposta meno di cosi', in dp, ha solo toccato. */
    private const val Tap = 6f
    /** Quando cambia la meta e nessun dito si alza: un numero che nessuna goccia ha. */
    private const val Nobody = 5
    /** Le due gocce dell'azione senza dito e dell'invito. */
    private const val Puller = 1
    private const val Second = 3
    private val Follow = GuideSpring(.24f, .78f)
  }
}

private fun FluidForm.Slab.at(center: Offset): FluidForm.Slab = copy(frame = frame.translate(center - frame.center))

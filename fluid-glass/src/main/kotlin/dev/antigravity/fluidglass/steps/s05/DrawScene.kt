package dev.antigravity.fluidglass.steps.s05

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerInputScope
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
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * Passo 5, «Disegna con il dito». Si puo' cominciare ovunque: il vetro arriva sotto il dito e scava. La testa sta sotto il dito e basta, senza
 * ritardo; il peso ce l'hanno i quattro pezzi che la inseguono lungo la strada fatta. Alzando il dito rientrano, e il solco resta.
 */
internal class DrawScene : StepScene {
  override val step = Step.Draw

  private var groove: Groove? = null
  /** Dove si e' fermata la punta, in dp della finestra [drawnOn]. */
  private var tip: Offset? = null
  private var drawnOn: Stage? = null
  private var gesture: InviteGesture? = null

  override fun pose(stage: Stage): GuidePose = alone(stage, stage.width * .24f, stage.height * if (stage.landscape) .52f else .50f)

  override fun poseNow(stage: Stage): GuidePose {
    val at = tip ?: return pose(stage); val from = drawnOn ?: stage
    val p = if (from.sameWindow(stage)) at else Fit(from, stage)(at.x, at.y).within(stage.room())
    return alone(stage, p.x, p.y)
  }

  /** La goccia da sola. Si ferma sulla punta del disegno; se li' c'e' una scritta o un tasto, si scosta quanto basta e il solco resta dov'e'. */
  private fun alone(stage: Stage, x: Float, y: Float) = stage.fit(step, GuidePose(listOf(stage.circle(x, y, Head * sizeOf(stage))), blend = Bridge.dp))

  override fun invite(scope: StepScope): InviteGesture = gesture ?: InviteGesture(accompanies = false) { u -> sample(scope.stage, u, 0).let { scope.stage.at(it.x, it.y) } }.also { gesture = it }

  @Composable
  override fun Content(scope: StepScope) = with(scope) {
    val run = rememberCoroutineScope(); val hand = remember(scope) { Hand(scope, run) }
    val haptics = rememberFluidHaptics(); val still = LocalFluidMotionPolicy.current.reducedMotion
    val window = stage
    SideEffect { hand.haptics = haptics; hand.still = still; hand.resize(window) }
    Box(Modifier.fillMaxSize().pointerInput(hand, stage.size, stage.density) { hand.listen(this) })
    LaunchedEffect(hand) { for (x in hand.crowded) groove?.refill(hand.still) { if (isActive) input.trace = it } }
    LaunchedEffect(hand, isActive) { if (!isActive) hand.forget() }
    Box(Modifier.onPiece(0).action(stringResource(R.string.action_draw)) { hand.help() })
  }

  private inner class Hand(private val scope: StepScope, private val run: CoroutineScope) {
    var haptics: FluidHaptics = NoOpFluidHaptics
    var still = false
    /** Ci sono piu' di sei tratti: il piu' vecchio si richiude. */
    val crowded = Channel<Unit>(Channel.CONFLATED)

    /** Dove deve stare la punta, in dp, e quanto le manca ancora ad arrivarci. */
    private var x = 0f; private var y = 0f; private var gapX = 0f; private var gapY = 0f
    /** Fin dove si puo' disegnare in questa finestra. */
    private var room = Rect.Zero
    private var drawing = false
    private var travel = 0f; private var sinceTick = 0f; private var helps = 0
    private var reach: Job? = null; private var helping: Job? = null

    private val stage get() = scope.stage
    private val guide get() = scope.guide

    suspend fun listen(input: PointerInputScope) = input.awaitEachGesture {
      val down = awaitFirstDown(); if (!scope.isActive) return@awaitEachGesture
      down.consume(); stopHelping()
      val s = stage; val first = down.position / s.unit; val tracker = VelocityTracker().also { it.addPointerInputChange(down) }
      // Dal bordo puo' essere il gesto Indietro di Android: finche' non e' chiaro non si scava e il vetro non si muove.
      val atEdge = first.x < Edge || first.x > s.width - Edge
      if (!atEdge) start(first.x, first.y)
      try {
        while (true) {
          val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
          if (c == null || !c.pressed) {
            val lifted = c != null && !c.isConsumed
            if (c != null) tracker.addPointerInputChange(c)
            if (!drawing && lifted) start(first.x, first.y)
            if (drawing) finish(if (lifted) tracker.calculateVelocity().let { Offset(it.x, it.y) } else Offset.Zero)
            break
          }
          if (!scope.isActive) break
          if (c.position == c.previousPosition) continue
          tracker.addPointerInputChange(c)
          if (!drawing) { if ((c.position / s.unit - first).getDistance() < Doubt) continue; start(first.x, first.y) }
          val passed = c.historical
          for (i in passed.indices) carve(passed[i].position.x / s.unit, passed[i].position.y / s.unit)
          carve(c.position.x / s.unit, c.position.y / s.unit); follow()
          c.consume()
        }
      } finally { if (drawing) finish(Offset.Zero) }
    }

    fun resize(to: Stage) {
      val from = drawnOn ?: return; if (from.sameWindow(to)) return
      room = to.room(); val fit = Fit(from, to); fun moved(at: Offset) = fit(at.x, at.y).within(room)
      tip = tip?.let(::moved); moved(Offset(x, y)).let { x = it.x; y = it.y }; drawnOn = to
      groove?.let { it.resize(from, to); scope.input.trace = it.image }
    }

    private fun start(fromX: Float, fromY: Float) {
      val s = stage; drawnOn = s; room = s.room(); drawing = true
      Offset(fromX, fromY).within(room).let { x = it.x; y = it.y }; sinceTick = 0f
      val g = groove ?: Groove(s).also { groove = it }
      g.begin(x, y); scope.input.trace = g.image
      if (g.isCrowded) crowded.trySend(Unit)
      val now = guide.pieces.firstOrNull()?.frame?.center ?: s.at(x, y)
      gapX = now.x / s.unit - x; gapY = now.y / s.unit - y
      if (still) { gapX = 0f; gapY = 0f }
      follow()
      // Il vetro arriva sotto il dito in un quinto di secondo, partendo da fermo. Poi ci sta incollato, e da fermo non si disegna niente.
      reach?.cancel(); reach = if (still) null else run.launch {
        val fromGapX = gapX; val fromGapY = gapY; var t = 0f; var before = 0L
        while (drawing && t < ReachTime) {
          withFrameNanos { now -> t += if (before == 0L) FirstFrame else (now - before) / 1e9f; before = now }
          if (!drawing || !scope.isActive) break
          val left = if (t >= ReachTime) 0f else (1f + ReachPace * t) * exp(-ReachPace * t)
          gapX = fromGapX * left; gapY = fromGapY * left; head()
        }
      }
    }

    private fun carve(toX: Float, toY: Float) {
      Offset(toX, toY).within(room).let { x = it.x; y = it.y }
      val far = groove?.add(x, y) ?: 0f; if (far == 0f) return
      travel += far; sinceTick += far
      if (sinceTick >= TickEvery) { sinceTick = 0f; haptics.play(FluidHapticEvent.FrequentTick) }
      if (travel > Enough) scope.done()
      scope.input.trace = groove?.image
    }

    /** La testa dove deve stare, senza molle. */
    private fun head() = guide.hold(0, stage.at(x + gapX, y + gapY))

    /** La coda lungo la strada fatta: quattro pezzi a passi uguali, sempre piu' piccoli. */
    private fun follow() {
      val s = stage; val k = sizeOf(s)
      if (!still) {
        val pieces = ArrayList<FluidForm.Slab>(1 + Tail); pieces += s.circle(x + gapX, y + gapY, Head * k)
        for (i in 1..Tail) { val p = groove?.behind(x, y, Pace * k * i) ?: break; pieces += s.circle(p.x, p.y, (TailHead - Taper * i) * k) }
        // Senza coda la meta' e' la testa, che e' gia' in mano: ridirla farebbe sembrare fermo il vetro per un attimo, a ogni movimento.
        if (pieces.size > 1) guide.steer(GuidePose(pieces, blend = Bridge.dp), Offset.Zero, Chase)
      }
      head()
    }

    private fun finish(velocity: Offset) {
      drawing = false; reach?.cancel(); groove?.end(); scope.input.trace = groove?.image
      tip = Offset(x, y)
      // Un filo di slancio: la goccia si assesta sulla punta invece di fermarsi di colpo.
      val most = stage.px(MostPush); val push = velocity * .15f; val fast = push.getDistance()
      guide.steer(poseNow(stage), if (fast > most) push * (most / fast) else push, GuideSpring.Release)
    }

    /** Il passo non e' piu' questo. */
    fun forget() { stopHelping(); if (drawing) { drawing = false; reach?.cancel(); groove?.end(); tip = Offset(x, y) } }
    private fun stopHelping() { helping?.cancel(); helping = null; if (drawing) finish(Offset.Zero) }

    /** Il gesto senza dito: la stessa linea dell'invito, disegnata davvero. */
    fun help() {
      stopHelping(); val turn = helps++
      sample(stage, 0f, turn).let { start(it.x, it.y) }
      if (still) { for (i in 1..HelpSteps) sample(stage, i / HelpSteps.toFloat(), turn).let { carve(it.x, it.y) }; finish(Offset.Zero); return }
      helping = run.launch {
        var t = 0f; var before = 0L
        while (t < HelpTime && drawing) {
          withFrameNanos { now -> if (before != 0L) t += ((now - before) / 1e9f).coerceAtMost(.05f); before = now }
          if (!drawing) return@launch
          val u = (t / HelpTime).coerceAtMost(1f); val e = u * u * (3f - 2f * u)
          sample(stage, e, turn).let { carve(it.x, it.y) }; follow()
        }
        if (drawing) finish(Offset.Zero)
      }
    }
  }

  internal companion object {
    /** Raggi in dp: la testa, piu' larga del solco perche' la punta resti limpida, poi la coda che si assottiglia. */
    const val Head = 48f
    const val Tail = 4
    private const val TailHead = 30f
    private const val Taper = 4.5f
    /** Ogni quanti dp di strada sta un pezzo della coda. */
    private const val Pace = 24f
    const val Bridge = 24f
    /** Quanta strada basta perche' il gesto sia riuscito, in dp. */
    const val Enough = 170f
    private const val TickEvery = 20f
    /** Da quanto vicino al bordo il gesto e' in dubbio, e quanta strada toglie il dubbio, in dp. */
    private const val Edge = 32f
    private const val Doubt = 16f
    private const val MostPush = 260f
    private const val ReachTime = .34f
    private const val ReachPace = 26f
    private const val FirstFrame = 1f / 120f
    private const val HelpTime = 1.5f
    private const val HelpSteps = 60
    private val Chase = GuideSpring(.20f, .80f)

    fun sizeOf(stage: Stage): Float = if (stage.landscape) 56f / 48f else if (stage.dropScale > 1f) 1.2f else 1f

    /** Fin dove si puo' disegnare, in dp: sotto la barra di stato e sopra la frase, quante righe siano. */
    private fun Stage.room(): Rect {
      val top = max(52f, insets.top / unit + 8f)
      return Rect(30f, top, max(30f, width - 30f), max(top, if (landscape) height - 40f else min(height - 138f, free(Step.Draw).bottom / unit - 7f)))
    }
    private fun Offset.within(r: Rect) = Offset(x.coerceIn(r.left, r.right), y.coerceIn(r.top, r.bottom))

    /** La linea dell'invito: un'onda intera che sale verso destra. La volta dopo ([turn] dispari) e' la sua immagine allo specchio. */
    fun sample(stage: Stage, u: Float, turn: Int): Offset {
      val wave = sin(u * PI.toFloat() * 1.95f) * stage.height * (if (stage.landscape) .22f else .155f) * if (turn % 2 == 0) 1f else -1f
      return Offset(
        stage.width * .24f + u * stage.width * (if (stage.landscape) .50f else .54f),
        stage.height * (if (stage.landscape) .52f else .50f) - wave - u * if (stage.landscape) 20f else stage.height * .055f,
      )
    }
  }
}

private fun Stage.sameWindow(other: Stage) = size == other.size && density == other.density

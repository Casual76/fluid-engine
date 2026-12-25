package dev.antigravity.fluidglass.steps.s06

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.rememberFluidHaptics
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.GuideMaterial
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.InviteGesture
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScene
import dev.antigravity.fluidglass.contract.StepScope
import kotlin.coroutines.coroutineContext
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.channels.Channel

/**
 * Passo 6, «Lancia la goccia» (design 3.2). La goccia parte con la velocita' del dito, rimbalza, si schiaccia, manda un'onda e un colpo a ogni
 * urto, si porta dietro cinque pezzi di scia e si puo' riprendere al volo. Riuscito sopra 260 dp al secondo. La fisica e' [Flight].
 *
 * Mentre vola non si ricompone niente: a ogni fotogramma si riscrive solo la forma del vetro-guida, e la legge chi disegna e chi posiziona.
 * Da ferma l'orologio di questa scena dorme.
 */
internal class ThrowScene : StepScene {
  override val step = Step.Throw

  private val flight = Flight()
  /** Vero dopo il primo tocco: da li' in poi la goccia sta dove l'ha portata la fisica, non alla posa. */
  private var moved = false
  /** In mano o in volo: l'invito aspetta, e Indietro prima la ferma. Cambia solo quando si comincia e quando si smette. */
  private var busy by mutableStateOf(false)
  /** Un dito e' giu', anche sulla sabbia: l'invito non si mostra. L'invito non puo' saperlo da se' (vedi `Invite`). */
  private var touching by mutableStateOf(false)
  private val wake = Channel<Unit>(Channel.CONFLATED)
  private var framed: Stage? = null

  // Una lista e una posa sole, riscritte a ogni fotogramma: `hold` non le trattiene. Le lastre invece sono nuove, perche' l'engine le vuole
  // immutabili (vedi le richieste nel rapporto).
  private val slabs = ArrayList<FluidForm.Slab>(1 + ThrowFeel.TailPieces)
  private var live: GuidePose? = null

  // --- le pose

  override fun pose(stage: Stage): GuidePose {
    val radius = radiusOf(stage); val box = boxOf(stage, radius)
    val x = (stage.width / 2f).coerceIn(min(box.left, box.right), max(box.left, box.right))
    val y = (stage.height * if (stage.landscape) .56f else .55f).coerceIn(min(box.top, box.bottom), max(box.top, box.bottom))
    return stage.fit(step, GuidePose(listOf(stage.circle(x, y, radius)), blend = Blend))
  }

  override fun poseNow(stage: Stage): GuidePose {
    if (!moved) return pose(stage)
    fit(stage)
    return GuidePose(listOf(slabOf(stage, flight.x, flight.y, flight.w, flight.h)), blend = Blend)
  }

  private fun radiusOf(stage: Stage): Float {
    val wanted = (if (stage.landscape) 64f else 54f) * if (!stage.landscape && stage.dropScale > 1f) 1.2f else 1f
    // In una finestra minuscola la goccia si fa piccola, invece di toccare quello che le sta attorno.
    val free = stage.free(step)
    return min(wanted, max(MinRadius, min(free.width, free.height) / stage.unit / 2f))
  }

  /**
   * Dove puo' stare il centro, in dp della sabbia: fra i comandi in alto e la frase e la freccia in basso, largo quanto la finestra. La goccia non
   * li tocca ne' ferma ne' in volo: rimbalza li'.
   */
  private fun boxOf(stage: Stage, radius: Float): Rect {
    val free = stage.free(step); val unit = stage.unit
    return Rect(free.left / unit + radius, free.top / unit + radius, free.right / unit - radius, free.bottom / unit - radius)
  }

  private fun fit(stage: Stage) {
    if (framed === stage) return
    framed = stage
    val radius = radiusOf(stage); val box = boxOf(stage, radius)
    flight.frame(stage.width, stage.height, box.left, box.top, box.right, box.bottom, radius)
  }

  override fun arrive(scope: StepScope) {
    framed = null; moved = false; busy = false; touching = false
    fit(scope.stage)
    val start = pose(scope.stage).pieces.first().frame.center
    flight.place(start.x / scope.stage.unit, start.y / scope.stage.unit)
    // «Avanti» a goccia in volo la ferma dov'e', se no lo slancio la porterebbe fuori dallo schermo durante il passaggio.
    scope.onNext { if (busy) brake(scope); false }
  }

  // --- la scena

  @Composable
  override fun Content(scope: StepScope) = with(scope) {
    val haptics = rememberFluidHaptics()
    val still by rememberUpdatedState(LocalFluidMotionPolicy.current.reducedMotion)
    val active = isActive
    LaunchedEffect(active) {
      // Andando altrove (o sbirciando il passo prima) il volo si ferma li': se ci si ripensa, il vetro torna senza saltare.
      if (!active) { flight.stop(); busy = false; touching = false; return@LaunchedEffect }
      for (kick in wake) fly(this@with, haptics)
    }
    // Indietro a goccia in volo: prima si ferma, poi si va. Fuori dal volo resta il gesto di Android, con l'anteprima.
    FluidBackHandler(enabled = active && busy) { brake(this); step.before?.let { goTo(it) } }

    Box(Modifier.fillMaxSize().pointerInput(this) { awaitEachGesture { try { gesture(this@with, haptics) { still } } finally { touching = false } } })

    // Il bersaglio del lettore di schermo e della tastiera segue la goccia: si misura una volta, poi si sposta soltanto.
    val label = stringResource(R.string.action_throw)
    Box(
      Modifier.layout { measurable, _ ->
        val side = max(48.dp.roundToPx(), stage.px(2f * radiusOf(stage)).roundToInt())
        val placeable = measurable.measure(Constraints.fixed(side, side))
        layout(0, 0) { guide.pieces.firstOrNull()?.frame?.center?.let { placeable.place((it.x - side / 2f).roundToInt(), (it.y - side / 2f).roundToInt()) } }
      }.action(label) { toss(this, haptics, still) },
    )
  }

  private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.gesture(scope: StepScope, haptics: FluidHaptics, still: () -> Boolean) {
    val down = awaitFirstDown()
    if (!scope.isActive) return
    touching = true
    val stage = scope.stage
    // Al volo si prende anche un po' di lato, e anche dalla scia.
    if (scope.guide.pieceAt(down.position, stage.px(if (flight.isFlying) FlyingSlop else Slop)) < 0) {
      scope.input.ripple(down.position, TouchRipple)
      // Finche' il dito resta sulla sabbia l'invito aspetta.
      do { val event = awaitPointerEvent() } while (event.changes.any { it.pressed })
      return
    }
    down.consume()
    fit(stage); moved = true; busy = true
    flight.catchAt(down.position.x / stage.unit, down.position.y / stage.unit)
    scope.guide.press(0, true)
    write(scope); wake.trySend(Unit)
    val tracker = VelocityTracker(); tracker.addPointerInputChange(down)
    var movedAt = down.uptimeMillis; var speed = Offset.Zero; var far = 0f
    try {
      while (true) {
        val event = awaitPointerEvent(); val change = event.changes.firstOrNull { it.id == down.id } ?: break
        tracker.addPointerInputChange(change)
        if (!change.pressed) {
          // Un dito fermo da un po' non lancia: posa.
          if (change.uptimeMillis - movedAt <= StoppedAfter) tracker.calculateVelocity().let { speed = Offset(it.x, it.y) / scope.stage.unit }
          change.consume()
          break
        }
        if (change.positionChanged()) {
          movedAt = change.uptimeMillis; far = max(far, (change.position - down.position).getDistance()); change.consume()
          val unit = scope.stage.unit
          flight.drag(change.position.x / unit, change.position.y / unit)
          write(scope)
          if (flight.needsFrames) wake.trySend(Unit)
        }
      }
    } finally {
      scope.guide.press(0, false)
      if (scope.isActive) {
        // Un tocco senza strada non e' un lancio, qualunque cosa dica il misuratore.
        if (far <= scope.stage.px(Slop / 2f)) speed = Offset.Zero
        if (hypot(speed.x, speed.y) > ThrowFeel.Thrown) scope.done()
        send(scope, haptics, speed.x * ThrowFeel.Gain, speed.y * ThrowFeel.Gain, still())
      } else {
        flight.stop(); busy = false
      }
    }
  }

  /** Il lancio fatto al posto di chi non puo' trascinare: in su e verso destra, come nella pagina. */
  private fun toss(scope: StepScope, haptics: FluidHaptics, still: Boolean) {
    fit(scope.stage); moved = true
    send(scope, haptics, TossX, TossY, still)
    scope.done()
  }

  private fun send(scope: StepScope, haptics: FluidHaptics, vx: Float, vy: Float, still: Boolean) {
    flight.release(vx, vy)
    if (still) {
      // Movimento ridotto: la goccia e' subito dove si sarebbe fermata, niente volo, scia o onde. Il colpo resta: il lancio si e' sentito.
      val thrown = flight.isFlying
      flight.rest()
      write(scope); settle(scope)
      if (thrown) haptics.play(FluidHapticEvent.Tap)
      return
    }
    busy = true
    write(scope); wake.trySend(Unit)
  }

  /** L'orologio del volo: va a fotogrammi solo finche' c'e' qualcosa che si muove. */
  private suspend fun fly(scope: StepScope, haptics: FluidHaptics) {
    var last = 0L
    val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    // Fatta una volta per volo, non a ogni fotogramma.
    val frame: (Long) -> Unit = { now ->
      val dt = if (last == 0L) FirstStep else ((now - last) / 1e9f).coerceIn(0f, LongestStep)
      last = now
      tick(scope, haptics, if (scale > 0f) dt / scale else dt)
    }
    while (flight.needsFrames && scope.isActive) withFrameNanos(frame)
    if (scope.isActive) settle(scope)
  }

  private fun tick(scope: StepScope, haptics: FluidHaptics, dt: Float) {
    if (!scope.isActive) return
    fit(scope.stage)
    flight.advance(dt)
    write(scope)
    val unit = scope.stage.unit
    for (i in 0 until flight.hits) {
      scope.input.ripple(Offset(flight.hitX[i] * unit, flight.hitY[i] * unit), flight.hitStrength[i])
      haptics.play(FluidHapticEvent.Tap)
    }
  }

  /** Fermi: il vetro non e' piu' «in mano», e la guida puo' dirsi a riposo. */
  private fun settle(scope: StepScope) {
    if (flight.isHeld) return
    scope.guide.steer(poseNow(scope.stage), Offset.Zero)
    busy = false
  }

  private fun brake(scope: StepScope) {
    flight.stop()
    fit(scope.stage)
    scope.guide.steer(poseNow(scope.stage), Offset.Zero)
    busy = false
  }

  // --- il vetro

  private fun write(scope: StepScope) {
    val stage = scope.stage
    slabs.clear()
    slabs.add(slabOf(stage, flight.x, flight.y, flight.w, flight.h))
    if (flight.tailShare > TailGone) for (i in 1..ThrowFeel.TailPieces) {
      val d = 2f * flight.tailRadius(i)
      slabs.add(slabOf(stage, flight.tailX(i), flight.tailY(i), d, d))
    }
    val pose = live ?: GuidePose(slabs, GuideMaterial.Drop, Blend).also { live = it }
    scope.guide.hold(pose)
  }

  /** Un pezzo tondo (o appena ovale, se schiacciato) con il centro in dp della sabbia, sempre tutto dentro lo schermo. */
  private fun slabOf(stage: Stage, x: Float, y: Float, width: Float, height: Float): FluidForm.Slab {
    val unit = stage.unit
    val w = stage.px(width); val h = stage.px(height)
    // Il vetro premuto si allarga dell'8%: il conto lascia il posto anche a quello.
    val halfW = w * Pressed / 2f; val halfH = h * Pressed / 2f
    val cx = (x * unit).coerceIn(min(halfW, stage.size.width / 2f), max(stage.size.width - halfW, stage.size.width / 2f))
    val cy = (y * unit).coerceIn(min(halfH, stage.size.height / 2f), max(stage.size.height - halfH, stage.size.height / 2f))
    return FluidForm.Slab(Rect(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f), FluidCornerRadii.all(min(w, h) / 2f), 0f)
  }

  // --- l'invito

  /** Un colpetto dalla goccia verso l'alto, di lato dove c'e' piu' posto: parte piano e accelera, come un lancio. */
  override fun invite(scope: StepScope): InviteGesture? {
    if (busy || touching) return null
    val stage = scope.stage
    // Si calcola una volta per invito, non a ogni fotogramma del dito. Il dito non va sopra i tasti e la frase.
    val free = stage.free(step).deflate(stage.px(FingerRadius))
    return InviteGesture(accompanies = false) { t ->
      val from = scope.guide.pieces.firstOrNull()?.frame?.center ?: pose(stage).pieces.first().frame.center
      val dx = if (stage.landscape) stage.px(230f) else stage.size.width * .29f
      val dy = stage.size.height * if (stage.landscape) .18f else .15f
      val to = Offset(
        (from.x + if (from.x <= stage.size.width / 2f + 1f) dx else -dx).coerceIn(min(free.left, free.right), max(free.left, free.right)),
        (from.y + if (from.y > stage.size.height * .35f) -dy else dy).coerceIn(min(free.top, free.bottom), max(free.top, free.bottom)),
      )
      lerp(from, to, t * t)
    }
  }

  private companion object {
    /** Il raccordo fra testa e scia, come nella pagina. */
    val Blend = 18.dp
    const val MinRadius = 20f
    /** Il raggio del dito dell'invito, per tenerlo nello spazio libero. */
    const val FingerRadius = 21f
    const val Pressed = 1.08f
    const val TailGone = .02f
    const val Slop = 16f
    const val FlyingSlop = 36f
    /** La forza dell'onda di un tocco sulla sabbia. */
    const val TouchRipple = .7f
    /** Millisecondi senza movimento oltre i quali il dito si considera fermo. */
    const val StoppedAfter = 80L
    const val TossX = 700f
    const val TossY = -1100f
    const val FirstStep = 1f / 120f
    const val LongestStep = .05f
  }
}

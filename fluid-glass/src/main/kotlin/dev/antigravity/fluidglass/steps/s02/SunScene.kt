package dev.antigravity.fluidglass.steps.s02

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.rememberFluidHaptics
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.GuideSpring
import dev.antigravity.fluidglass.contract.InviteGesture
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScene
import dev.antigravity.fluidglass.contract.StepScope
import dev.antigravity.fluidglass.contract.Story
import dev.antigravity.fluidglass.control.clockText
import dev.antigravity.fluidglass.guide.DarkInk
import dev.antigravity.fluidglass.guide.LightInk
import dev.antigravity.fluidglass.guide.SandInk
import dev.antigravity.fluidglass.guide.StepIcons
import dev.antigravity.fluidglass.guide.stiffnessOf
import dev.antigravity.fluidglass.world.SandLayout
import dev.antigravity.fluidglass.world.SandPalette
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.channels.Channel

/**
 * Passo 2, «Trascina il sole» (design 3.1). La goccia sta sulla pista, il sole dentro: un giro e' un giorno, la luce arriva dalla goccia
 * (la sabbia la prende dal primo pezzo di vetro) e sabbia, cifra e scritte cambiano con l'ora.
 *
 * Il sole si muove con una molla sull'angolo ([SunTrack]); a ogni fotogramma il suo punto va al vetro con `hold` e la sua ora alla sabbia. Niente
 * si ricompone mentre si trascina: chi legge l'ora e' la sabbia, in fase di disegno. Fermo, l'orologio della scena dorme.
 */
internal class SunScene : StepScene {
  override val step = Step.Sun
  /** Solo per le prove del contrasto: spento, del sole sul vetro si disegna solo il contorno, che e' il suo fondo. */
  var icon by mutableStateOf(true)

  private val sun = SunTrack(Morning)
  /** Ore di strada: quattro sono il gesto riuscito. */
  private var road = 0f
  private var finger = false
  /** Il vetro lo tiene questa scena: a sole fermo e senza dito lo lascia. */
  private var inHand = false
  private var still = false
  private var haptics: FluidHaptics? = null
  private val wake = Channel<Unit>(Channel.CONFLATED)
  /** L'ora che decide sole o luna. */
  private var shownHour by mutableFloatStateOf(Morning)
  /** L'ora che si legge: si aggiorna al rilascio, non a ogni fotogramma. */
  private var spokenHour by mutableFloatStateOf(Morning)
  private var gesture: InviteGesture? = null

  override fun startHour(story: Story): Float = sun.hour
  override fun pose(stage: Stage): GuidePose = at(stage, Morning)
  override fun poseNow(stage: Stage): GuidePose = at(stage, sun.hour)

  private fun at(stage: Stage, hour: Float): GuidePose = stage.sand.let { s ->
    val a = SunTrack.angleOf(hour)
    GuidePose(listOf(stage.circle(s.orbitX + kotlin.math.cos(a) * s.orbitA, s.orbitY + kotlin.math.sin(a) * s.orbitB, s.sunRadius)))
  }

  @Composable
  override fun Content(scope: StepScope) = with(scope) {
    val played = rememberFluidHaptics(); val reduced = LocalFluidMotionPolicy.current.reducedMotion
    SideEffect { haptics = played; still = reduced }
    val active = isActive
    LaunchedEffect(active, reduced) {
      // Chi se ne va lascia il sole dov'e'; chi torna lo ritrova li', e la sabbia con la sua ora.
      if (!active) { finger = false; inHand = false; sun.stop(); shownHour = sun.hour; spokenHour = sun.hour; return@LaunchedEffect }
      input.hour = sun.hour; shownHour = sun.hour; spokenHour = sun.hour
      follow()
    }
    LaunchedEffect(stage.size) { sun.forgetOffset() }
    Box(Modifier.fillMaxSize().pointerInput(stage) { drags(scope) })
    Slider(scope)
    SunMark(reduced)
  }

  // --- il tempo

  private suspend fun StepScope.follow() {
    val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    while (true) {
      wake.receive()
      var last = 0L
      val frame: (Long) -> Boolean = { now ->
        val dt = if (last == 0L) FirstStep else ((now - last) / 1e9f).coerceIn(0f, .05f)
        last = now
        if (scale > 0f) tick(dt / scale) else { sun.finish(); tick(0f) }
      }
      while (withFrameNanos(frame)) Unit
    }
  }

  /** Un fotogramma. Vero se ne serve un altro. */
  private fun StepScope.tick(dt: Float): Boolean {
    if (!isActive) return false
    sun.advance(dt)
    show()
    if (!sun.resting) return true
    if (!finger && inHand) release()
    return false
  }

  /** Vetro e sabbia prendono il sole di adesso, insieme. */
  private fun StepScope.show() {
    val hour = sun.hour
    input.hour = hour; shownHour = hour
    if (inHand) guide.hold(0, centre(stage))
    // Un tick a ogni ora, solo andando piano (design 3.1).
    if (sun.crossedHour() && sun.speed < TickBelow) haptics?.play(FluidHapticEvent.Tick)
  }

  private fun StepScope.release() {
    inHand = false
    // Sulla pista si resta dove si e': niente slancio.
    guide.steer(at(stage, sun.hour), Offset.Zero, GuideSpring.Release)
    spokenHour = sun.hour
  }

  private fun centre(stage: Stage): Offset {
    val s: SandLayout = stage.sand
    return Offset(sun.x(s) * stage.unit + sun.offsetX, sun.y(s) * stage.unit + sun.offsetY)
  }

  private fun StepScope.moved(walked: Float) {
    road += walked
    if (road > Road) done()
    if (still) { sun.finish(); show() }
    wake.trySend(Unit)
  }

  // --- il dito

  private suspend fun PointerInputScope.drags(scope: StepScope) = awaitEachGesture {
    val down = awaitFirstDown()
    val drop = scope.guide.pieces.firstOrNull()?.frame?.center ?: return@awaitEachGesture
    if (!onSun(down.position, drop, scope.stage)) return@awaitEachGesture
    down.consume()
    scope.take(down.position, drop)
    try {
      while (true) {
        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
        if (!c.pressed) break
        if (c.positionChanged()) { scope.drag(c.position); c.consume() }
      }
    } finally {
      scope.letGo()
    }
  }

  private fun StepScope.take(at: Offset, drop: Offset) {
    val on = Offset(sun.x(stage.sand) * stage.unit, sun.y(stage.sand) * stage.unit)
    sun.take(drop.x - on.x, drop.y - on.y)
    finger = true; inHand = true
    guide.press(0, true)
    // Il sole va sotto il dito, ma quel salto non e' strada: toccare la pista dall'altra parte non fa riuscire niente.
    aim(at)
    moved(0f)
  }

  private fun StepScope.drag(at: Offset) = moved(aim(at))

  private fun StepScope.aim(at: Offset): Float = sun.aimAt(at.x / stage.unit, at.y / stage.unit, stage.sand)

  private fun StepScope.letGo() {
    finger = false
    guide.press(0, false)
    wake.trySend(Unit)
  }

  // --- tastiera e lettore di schermo

  private fun StepScope.turn(hours: Float) {
    if (!isActive) return
    inHand = true; sun.turnBy(hours); moved(abs(hours)); spokenHour = sun.goal
  }

  private fun StepScope.seek(hour: Float) {
    if (!isActive) return
    inHand = true; moved(sun.seek(hour)); spokenHour = sun.goal
  }

  @Composable
  private fun Slider(scope: StepScope): Unit = with(scope) {
    val label = stringResource(R.string.action_sun)
    val value = spokenHour
    Box(
      Modifier.onPiece(0)
        .onKeyEvent { e ->
          val hours = when (e.key) { Key.DirectionRight, Key.DirectionUp -> 1f; Key.DirectionLeft, Key.DirectionDown -> -1f; else -> return@onKeyEvent false }
          if (e.type == KeyEventType.KeyDown) scope.turn(hours)
          true
        }
        .action(label) { scope.turn(1f) }
        .semantics {
          progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..24f, 23)
          stateDescription = clockText(value)
          setProgress { scope.seek(it); true }
        },
    )
  }

  // --- quello che si vede sul vetro

  /**
   * Il sole di giorno, la luna di notte: si scambiano girando, e da fermo non si muove niente.
   *
   * Non passa da `OnGlass`: la goccia limpida non ha un corpo suo, sotto il simbolo si vede la sabbia. L'engine tiene l'inchiostro di prima finche'
   * lo sfondo non passa la sua seconda soglia (alle 7 il sole era bianco sul corallo chiaro, 1,7:1) e nel giro lo fa svanire. Qui il colore e'
   * quello che la sabbia da' alle scritte, come la frase e il numero: chiaro sulla sabbia scura, scuro su quella chiara.
   *
   * Sotto la goccia passa sempre il filo della pista, che certe ore e' chiarissimo su sabbia scura (5:30) o scuro su sabbia chiara (18:24):
   * nessun inchiostro da solo ci arriva a 3:1. Un contorno sottile del colore opposto lo stacca dal filo, e altrove non si nota.
   */
  @Composable
  private fun StepScope.SunMark(reduced: Boolean) {
    val night by remember { derivedStateOf { !SandPalette.isDay(shownHour) } }
    val light by remember { derivedStateOf { LightByMinute[(SandPalette.wrap(shownHour) * 60f).toInt().coerceIn(0, LightByMinute.lastIndex)] } }
    val turn = remember { Animatable(if (night) 1f else 0f) }
    val tone = remember { Animatable(if (light) 1f else 0f) }
    LaunchedEffect(night, reduced) {
      val to = if (night) 1f else 0f
      if (reduced) turn.snapTo(to) else turn.animateTo(to, spring(.7f, 380f))
    }
    LaunchedEffect(light, reduced) {
      val to = if (light) 1f else 0f
      if (reduced) tone.snapTo(to) else tone.animateTo(to, spring(1f, stiffnessOf(.24f)))
    }
    val sunny = rememberVectorPainter(StepIcons.Sun); val moon = rememberVectorPainter(StepIcons.Moon)
    val side = with(stage.density) { stage.px(stage.sand.sunRadius * .92f).toDp() }
    Box(Modifier.onPiece(0).arriving(), Alignment.Center) {
      Spacer(
        Modifier.size(side).drawBehind {
          val t = turn.value; val k = tone.value.coerceIn(0f, 1f); val wide = stage.px(HaloWidth)
          val halo = ColorFilter.tint(lerp(LightInk, DarkInk, k))
          for (i in HaloAt.indices step 2) translate(HaloAt[i] * wide, HaloAt[i + 1] * wide) { mark(sunny, moon, t, halo, HaloAlpha) }
          if (icon) mark(sunny, moon, t, ColorFilter.tint(lerp(DarkInk, LightInk, k)), 1f)
        },
      )
    }
  }

  /** Il sole che diventa luna: [t] da 0 a 1. */
  private fun DrawScope.mark(sunny: Painter, moon: Painter, t: Float, filter: ColorFilter, strength: Float) {
    if (t < 1f) rotate(t * 90f) { scale(1f - .4f * t) { with(sunny) { draw(size, strength * (1f - t).coerceIn(0f, 1f), filter) } } }
    if (t > 0f) rotate((t - 1f) * 90f) { scale(.6f + .4f * t) { with(moon) { draw(size, strength * t.coerceIn(0f, 1f), filter) } } }
  }

  // --- l'invito

  /** Il dito segue la pista per un quinto di giorno abbondante, partendo da dov'e' il sole (`gesti()` della pagina). */
  override fun invite(scope: StepScope): InviteGesture = gesture ?: InviteGesture(accompanies = false) { u ->
    val stage = scope.stage; val s = stage.sand
    val a = SunTrack.angleOf(sun.hour) + u * InviteTurn
    Offset((s.orbitX + kotlin.math.cos(a) * s.orbitA) * stage.unit, (s.orbitY + kotlin.math.sin(a) * s.orbitB) * stage.unit)
  }.also { gesture = it }

  internal companion object {
    /** A quali minuti del giorno la sabbia e' scura, e il simbolo chiaro: contati una volta, non a ogni fotogramma. */
    private val LightByMinute by lazy { BooleanArray(24 * 60) { SandInk.of(Step.Sun, it / 60f).phrase } }
    /** Il contorno del simbolo: largo un punto e mezzo, fatto di otto copie spostate, ognuna leggera. */
    private const val HaloWidth = 1.5f
    private const val HaloAlpha = .22f
    private val HaloAt = floatArrayOf(1f, 0f, .707f, .707f, 0f, 1f, -.707f, .707f, -1f, 0f, -.707f, -.707f, 0f, -1f, .707f, -.707f)
    /** Si parte dalle 7 e 30, sul corallo: cosi' il passo 3 arriva con un colore diverso. */
    const val Morning = 7.5f
    /** Dopo quattro ore di strada il gesto e' riuscito. */
    const val Road = 4f
    /** Sopra queste ore al secondo i tick tacciono. */
    const val TickBelow = 8f
    /** Quanto gira il dito dell'invito, in radianti. */
    const val InviteTurn = 3.55f
    private const val FirstStep = 1f / 120f
    /** Quanto lontano dalla goccia e dalla pista il dito vale ancora, in dp della sabbia. */
    private const val DropReach = 70f
    private const val TrackReach = 30f

    /** Risponde solo chi tocca la goccia o la pista, non tutto lo schermo (piano, SO1). */
    fun onSun(point: Offset, drop: Offset, stage: Stage): Boolean {
      if ((point - drop).getDistance() < stage.px(DropReach)) return true
      val s = stage.sand
      val l = hypot((point.x / stage.unit - s.orbitX) / s.orbitA, (point.y / stage.unit - s.orbitY) / s.orbitB)
      return abs(l - 1f) * minOf(s.orbitA, s.orbitB) < TrackReach
    }
  }
}

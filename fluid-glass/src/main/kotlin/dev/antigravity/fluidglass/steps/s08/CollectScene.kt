package dev.antigravity.fluidglass.steps.s08

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.rememberFluidHaptics
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.GuideSpring
import dev.antigravity.fluidglass.contract.InviteGesture
import dev.antigravity.fluidglass.contract.PlaceFrame
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScene
import dev.antigravity.fluidglass.contract.StepScope
import dev.antigravity.fluidglass.contract.Story
import dev.antigravity.fluidglass.control.HourControl
import dev.antigravity.fluidglass.guide.Spring
import dev.antigravity.fluidglass.guide.StepIcons
import dev.antigravity.fluidglass.guide.smooth
import dev.antigravity.fluidglass.places.PlaceLight
import dev.antigravity.fluidglass.places.Ticker
import dev.antigravity.fluidglass.places.openPlace
import dev.antigravity.fluidglass.places.placeVeil
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Passo 8, «Trascina giu' e raccoglilo». Il luogo aperto si stringe sotto il dito; al rilascio diventa una goccia grande, e **sopra il
 * paesaggio** nasce il comando, che da subito cambia la luce del luogo e il colore della sabbia.
 *
 * Il gesto si puo' prendere e lasciare quante volte si vuole: riprendendolo a meta' del ritorno il luogo e' dov'era, e lasciandolo riparte con
 * la velocita' che aveva, misure comprese. Una volta raccolto non si torna indietro: un altro trascinamento muove solo il comando, e sulla
 * sabbia fa un'onda.
 */
internal class CollectScene : StepScene {
  override val step = Step.Collect

  private var collected by mutableStateOf(false)
  private var light = PlaceLight(12f)
  private val ticker = Ticker()

  // Il comando che nasce, il velo che passa dalle scritte al comando, la maniglia sotto il dito.
  private val birth = Spring(0f, .002f, Birth); private val closing = Spring(0f, .002f, Closing); private val gripping = Spring(0f, .004f, Press)
  private var born by mutableFloatStateOf(0f); private var closed by mutableFloatStateOf(0f); private var grip by mutableFloatStateOf(0f)
  /** I cenni della freccia, all'arrivo: secondi da quando il passo e' di scena. */
  private var nodding by mutableFloatStateOf(0f)

  override fun startHour(story: Story) = story.hour
  override fun pose(stage: Stage) = openPlace(stage)
  override fun poseNow(stage: Stage) = if (collected) CollectShape.pose(CollectShape(stage).small) else pose(stage)

  override fun arrive(scope: StepScope) = with(scope) {
    light = PlaceLight(story.hour)
    lightInk(true)
    input.showPlaces { frame() }
  }

  private fun StepScope.frame(): PlaceFrame? = guide.pieces.firstOrNull()?.let { PlaceFrame(light.views(it, story.place, placeVeil(stage, it, smooth(.2f, .9f, closed)))) }

  // --- quello che succede

  private fun StepScope.collect(said: String, feel: (FluidHapticEvent) -> Unit, speed: SlabSpeed? = null) {
    if (!isActive || collected) return
    collected = true
    guide.steer(poseNow(stage), speed?.center ?: Offset.Unspecified, Collecting)
    speed?.let { guide.bump(0, it.size) }
    birth.aim(1f); closing.aim(1f); ticker.awake()
    phrase(said); done(); feel(FluidHapticEvent.Confirm)
  }

  private fun StepScope.advance(dt: Float, still: Boolean): Boolean {
    if (still) { birth.snap(birth.target); closing.snap(closing.target); gripping.snap(0f); light.finish(); nodding = NodEnd }
    else { birth.advance(dt); closing.advance(dt); gripping.advance(dt); light.advance(dt); if (isActive && nodding < NodEnd) nodding = min(NodEnd, nodding + dt) }
    born = birth.value; closed = closing.value; grip = gripping.value
    if (isActive) input.hour = light.hour
    return !birth.isResting || !closing.isResting || !gripping.isResting || light.isMoving || isActive && nodding < NodEnd
  }

  private fun StepScope.turnTo(hour: Float) { story.hour = hour; light.aim(hour); ticker.awake() }

  // --- quello che si tocca

  @Composable
  override fun Content(scope: StepScope) = with(scope) {
    val still = LocalFluidMotionPolicy.current.reducedMotion; val haptics = rememberFluidHaptics(); val feel = haptics::play
    val s = stage; val shape = remember(s) { CollectShape(s) }; val said = stringResource(R.string.step_collected)

    LaunchedEffect(this@CollectScene, still) { ticker.awake(); ticker.run { advance(it, still) } }
    // Avanti, qui, prima raccoglie; solo dopo va oltre.
    DisposableEffect(isActive, said) { if (isActive) onNext { if (collected) false else { collect(said, feel); true } }; onDispose {} }
    LaunchedEffect(isActive, shape) {
      if (!isActive) return@LaunchedEffect
      // Chi ci ripensa a meta' del passaggio verso la fine ritrova il suo luogo, col suo velo.
      input.showPlaces { frame() }; ticker.awake()
      // Le scritte sono chiare finche' hanno sotto il luogo. Poi seguono la sabbia di quell'ora.
      snapshotFlow { guide.pieces.firstOrNull()?.let(shape::coversWords) ?: false }.distinctUntilChanged().collect { lightInk(if (it) true else null) }
    }

    Box(Modifier.fillMaxSize().pointerInput(shape) {
      awaitEachGesture {
        val down = awaitFirstDown()
        if (!isActive) return@awaitEachGesture
        down.consume()
        if (collected) { input.ripple(down.position, .7f); return@awaitEachGesture }
        pull(scope, down, shape, said, feel, still)
      }
    })
    Handle(shape)
    // L'azione al posto del gesto. Tutto lo schermo, com'e' tutto lo schermo per il dito; un po' dentro, cosi' l'anello della tastiera si vede.
    if (!collected) Box(Modifier.fillMaxSize().padding(8.dp).action(stringResource(R.string.action_collect)) { collect(said, feel) })

    // Il comando c'e' gia', composto e misurato, da quando si prepara il passo: nel momento in cui nasce non si compone niente.
    val size = remember(shape) { controlSize(s, shape) }
    HourControl(
      hour = { story.hour }, onHourChange = { if (isActive) turnTo(it) },
      // Finche' non e' nato non c'e' per nessuno, nemmeno per il lettore di schermo.
      modifier = (if (collected) Modifier else Modifier.clearAndSetSemantics {}).layout { m, c ->
        val p = m.measure(Constraints.fixed(size.width.roundToInt(), size.height.roundToInt()))
        layout(c.maxWidth, c.maxHeight) {
          val f = guide.pieces.firstOrNull()?.frame
          if (collected && f != null) p.place((f.center.x - p.width / 2f).roundToInt(), (controlY(f) - p.height / 2f).roundToInt())
        }
        // Andando via svanisce dov'e', senza rimpicciolirsi: nella fine il suo gemello compare nello stesso punto e grande uguale, e i due sembrano uno.
      }.arriving().then(if (collected) Modifier.apart() else Modifier),
      // Non piu' grande della goccia che lo porta: mentre lei cresce lui cresce con lei.
      born = { val f = guide.pieces.firstOrNull()?.frame; if (f == null || !collected) 0f else born * min(1f, min(f.width, f.height) / shape.small.frame.width) },
    )
  }

  /** Un trascinamento, dal dito che si posa a quello che si alza. */
  private suspend fun AwaitPointerEventScope.pull(scope: StepScope, down: PointerInputChange, shape: CollectShape, said: String, feel: (FluidHapticEvent) -> Unit, still: Boolean) { with(scope) {
    val hand = shape.grab(guide.pieces.firstOrNull() ?: return, down.position); val speed = SlabSpeed(); val finger = VelocityTracker()
    finger.addPosition(down.uptimeMillis, down.position); speed.seen(guide.pieces.first(), down.uptimeMillis)
    // Chi lo prende mentre torna su lo ferma.
    if (!guide.isResting) guide.hold(CollectShape.pose(guide.pieces.first()))
    if (!still) { gripping.aim(1f); ticker.awake() }
    var kept = false
    while (true) {
      val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
      // Compose consegna un gesto annullato come un dito che si alza, gia' consumato.
      if (!c.pressed && c.isConsumed) break
      if (!c.pressed) {
        speed.released(c.uptimeMillis, stage.px(1600f)); c.consume()
        val falling = finger.calculateVelocity().y / stage.unit
        kept = falling > -Flick && (hand.pull > Commit || falling > Flick && hand.pull > .04f)
        break
      }
      if (collected || !isActive) break
      if (c.positionChanged()) {
        finger.addPosition(c.uptimeMillis, c.position)
        val piece = hand.moveTo(c.position); speed.seen(piece, c.uptimeMillis); guide.hold(CollectShape.pose(piece)); c.consume()
      }
    }
    gripping.aim(0f); ticker.awake()
    // Intanto puo' aver raccolto qualcun altro: il tasto avanti, il lettore di schermo.
    if (collected || !isActive) return
    if (kept) collect(said, feel, speed) else { guide.steer(pose(stage), speed.center, GuideSpring.Release); guide.bump(0, speed.size) }
} }

  /** La maniglia: una barretta bianca e una freccia che scende, attaccate al bordo alto del luogo. Tirando se ne vanno. */
  @Composable
  private fun StepScope.Handle(shape: CollectShape) {
    val s = stage; val arrow = rememberVectorPainter(StepIcons.Down); val tint = remember { ColorFilter.tint(Color.White) }
    val top = max(if (s.landscape) 72f else 74f, s.insets.top / s.unit + 22f)
    Spacer(Modifier.fillMaxSize().drawBehind {
      val f = guide.pieces.firstOrNull()?.frame ?: return@drawBehind
      val a = presence * (1f - smooth(.01f, .24f, shape.shrunk(f.width))) * if (collected) 1f - smooth(0f, .3f, closed) else 1f
      if (a <= .01f) return@drawBehind
      val w = s.px(72f + 12f * grip); val h = s.px(7f + 2f * grip); val x = f.center.x; val y = s.px(top) + (f.top - shape.open.frame.top)
      drawRoundRect(Color.White, Offset(x - w / 2f, y + s.px(3.5f) - h / 2f), Size(w, h), CornerRadius(h / 2f), alpha = a)
      val side = s.px(42f); val nod = s.px(7f) * sin(PI.toFloat() * ((nodding - NodStart) / NodLength).coerceIn(0f, Nods)).let { it * it } + s.px(6f) * grip
      translate(x - side / 2f, y + s.px(30f) + nod - side / 2f) { with(arrow) { draw(Size(side, side), a, tint) } }
    })
  }

  override fun invite(scope: StepScope): InviteGesture? {
    if (collected) return null
    val s = scope.stage; val from = s.at(s.width / 2f, if (s.landscape) 96f else 106f); val to = s.at(s.width / 2f + 4f, s.height * .74f)
    return InviteGesture { u -> from + (to - from) * u }
  }

  internal companion object {
    /** Quanto si deve tirare per raccogliere: due quinti della strada, cioe' 138 dp su un telefono. */
    const val Commit = .42f
    /** Uno strappo piu' veloce di cosi', in dp al secondo, decide da solo: in giu' raccoglie, in su lascia. */
    const val Flick = 700f
    val Collecting = GuideSpring(.56f, .80f)
    private val Birth = GuideSpring(.595f, .80f)
    private val Closing = GuideSpring(.50f, .86f)
    private val Press = GuideSpring(.30f, .62f)

    /** Quanto sotto il centro della goccia sta il comando, e quanto e' grande: in raggi della goccia. */
    const val ControlDown = .44f
    private const val ControlWidth = 1.40f
    private const val ControlHeight = .36f

    fun controlSize(stage: Stage, shape: CollectShape): Size =
      Size(stage.px(shape.radius * ControlWidth), max(stage.px(shape.radius * ControlHeight), 48f * stage.density.density))
    /** Il mezzo del comando, sulla goccia [f]. */
    private fun controlY(f: Rect): Float = f.center.y + min(f.width, f.height) / 2f * ControlDown

    /** Dove sta il comando a luogo raccolto e goccia ferma, in pixel della finestra: da qui parte quello della fine. */
    fun controlAtRest(stage: Stage): Rect {
      val shape = CollectShape(stage); val f = shape.small.frame; val size = controlSize(stage, shape)
      return Rect(Offset(f.center.x - size.width / 2f, controlY(f) - size.height / 2f), size)
    }

    private const val NodStart = .35f
    private const val NodLength = .60f
    private const val Nods = 2f
    private const val NodEnd = NodStart + NodLength * Nods
  }
}

package dev.antigravity.fluidglass.steps.s01

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.em
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.NoOpFluidHaptics
import dev.antigravity.fluidengine.ui.haptics.rememberFluidHaptics
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.GuideMaterial
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.GuideSpring
import dev.antigravity.fluidglass.contract.InviteGesture
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScene
import dev.antigravity.fluidglass.contract.StepScope
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Passo 1, «Tocca la goccia». Il primo fotogramma dell'app: sabbia, nome, goccia e frase ci sono gia' tutti. Poi la goccia rotola una volta lungo la
 * parola e si ferma sulle due s. Trascinarla fa leggere quello che c'e' sotto; toccarla manda avanti, dal punto toccato.
 */
internal class DropScene : StepScene {
  override val step = Step.Drop

  /** Dove l'ha lasciata chi l'ha trascinata, in dp, e in quale finestra. In un'altra il nome e' altrove e li' potrebbe esserci una scritta: ci torna sopra. */
  private var moved: Offset? = null; private var movedOn: Stage? = null
  /** La goccia aspetta all'inizio della parola: parte quando la si vede, non mentre Android mostra ancora la schermata d'avvio. */
  private var waiting = false
  private var gesture: InviteGesture? = null

  /** Sulla fine di «Glass»: dentro si leggono le due s. */
  override fun pose(stage: Stage): GuidePose = at(stage, restOf(stage))

  override fun poseNow(stage: Stage): GuidePose = moved?.takeIf { movedOn?.size == stage.size && movedOn?.density == stage.density }?.let { at(stage, it) } ?: pose(stage)

  private fun at(stage: Stage, center: Offset) = GuidePose(listOf(stage.circle(center.x, center.y, radius(stage))), GuideMaterial.Letters)

  override fun arrive(scope: StepScope) {
    // Aprendo l'app non c'e' nessun passaggio: solo allora rotola. Tornando qui dal passo 2 la goccia arriva e basta.
    if (scope.sinceArrival < StepScope.Settled) return
    waiting = true
    scope.guide.hold(0, startOf(scope.stage).let { scope.stage.at(it.x, it.y) })
  }

  /** Il dito dell'invito si posa sulla goccia, e lei trema: si capisce che si puo' toccare. */
  override fun invite(scope: StepScope): InviteGesture = gesture ?: InviteGesture(
    // Prima la molla del dito: aprendo l'app c'e' ancora quella della corsa, lunga, e la goccia invece di tremare si gonfierebbe piano.
    onTouch = { val s = scope.stage; scope.guide.steer(poseNow(s)); scope.guide.bump(0, Offset(s.px(Quiver), -s.px(Quiver))) },
  ) { scope.guide.pieces.firstOrNull()?.frame?.center ?: Offset.Zero }.also { gesture = it }

  @Composable
  override fun Content(scope: StepScope) = with(scope) {
    val hand = remember(scope) { Hand(scope) }; val run = rememberCoroutineScope()
    val haptics = rememberFluidHaptics(); val still = LocalFluidMotionPolicy.current.reducedMotion
    SideEffect {
      hand.haptics = haptics
      // Senza movimento la goccia e' gia' al suo posto nel primo fotogramma.
      if (still) roll(scope)
    }
    Box(Modifier.fillMaxSize().drawBehind { if (waiting) run.launch { roll(scope) } }.pointerInput(hand, stage.size, stage.density) { hand.listen(this) })
    Box(Modifier.onPiece(0).action(stringResource(R.string.action_drop)) { hand.open(null) })
    Line(scope)
  }

  /** La corsa lungo la parola: un secondo e mezzo, una volta sola. */
  private fun roll(scope: StepScope) {
    if (!waiting) return
    waiting = false
    scope.guide.steer(pose(scope.stage), Offset.Zero, Roll)
  }

  private inner class Hand(private val scope: StepScope) {
    var haptics: FluidHaptics = NoOpFluidHaptics
    private val stage get() = scope.stage
    private val guide get() = scope.guide

    suspend fun listen(input: PointerInputScope) = input.awaitEachGesture {
      val down = awaitFirstDown(); if (!scope.isActive) return@awaitEachGesture
      down.consume()
      if (guide.pieceAt(down.position, stage.px(44f)) != 0) { scope.input.ripple(down.position, .7f); return@awaitEachGesture }
      waiting = false
      // Presa al volo, anche mentre rotola.
      var center = guide.pieces.first().frame.center; var grip = Offset.Unspecified; var tapped = false
      guide.press(0, true); guide.hold(0, center)
      val tracker = VelocityTracker().also { it.addPointerInputChange(down) }
      try {
        while (true) {
          val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
          if (c == null || !c.pressed) {
            tapped = c != null && !c.isConsumed && grip == Offset.Unspecified
            // Anche il dito che si alza passa dalla misura: se prima era fermo, la goccia resta li'.
            if (c == null || c.isConsumed) tracker.resetTracking() else tracker.addPointerInputChange(c)
            break
          }
          if (c.position == c.previousPosition) continue
          tracker.addPointerInputChange(c)
          // Oltre la soglia si trascina. La goccia resta indietro della soglia e basta: recuperarla in un colpo sarebbe un salto.
          if (grip == Offset.Unspecified) {
            val way = c.position - down.position; val far = way.getDistance(); if (far < stage.px(Slop)) continue
            grip = center - down.position - way * (stage.px(Slop) / far)
          }
          center = inside(stage, (c.position + grip) / stage.unit).let { stage.at(it.x, it.y) }
          guide.hold(0, center); c.consume()
        }
      } finally {
        guide.press(0, false)
        if (tapped) open(down.position) else if (grip == Offset.Unspecified) guide.steer(poseNow(stage), Offset.Zero)
        else {
          val v = tracker.calculateVelocity().let { Offset(it.x, it.y) }; val far = v * .08f
          val end = inside(stage, (center + far) / stage.unit).let { stage.at(it.x, it.y) }
          // Se il bordo la ferma prima, parte piu' piano.
          val share = if (far == Offset.Zero) 1f else ((end - center).getDistance() / far.getDistance()).coerceIn(0f, 1f)
          moved = end / stage.unit; movedOn = stage
          guide.steer(poseNow(stage), v * (.3f * share))
        }
      }
    }

    /** La goccia cede e il colore nuovo parte: tutto nello stesso fotogramma del dito che si alza. */
    fun open(from: Offset?) {
      if (!scope.isActive) return
      waiting = false
      haptics.play(FluidHapticEvent.Success)
      // Cede dov'e', con la molla del dito. Con quella della corsa, se il passo dopo non e' ancora pronto, diventerebbe una pillola larga il doppio.
      guide.steer(at(stage, guide.pieces.first().frame.center / stage.unit), Offset.Zero)
      guide.bump(0, Offset(stage.px(Give), -stage.px(Give)))
      scope.input.ripple(from ?: guide.pieces.first().frame.center, .55f)
      scope.next(from)
    }
  }

  /** «Il vetro di Fluid Engine, per le app Android.», sotto il nome. Dove finirebbe sulla frase sale a ridosso della goccia; se non basta, non c'e'. */
  @Composable
  private fun Line(scope: StepScope) = with(scope) {
    val s = stage; val line = stringResource(R.string.drop_line); val size = s.type(if (s.landscape) 27f else 17f)
    BasicText(
      // Sul telefono va a capo dopo la virgola, non dove capita.
      if (s.landscape || s.largeText) line else line.replaceFirst(", ", ",\n"),
      Modifier.layout { m, _ ->
        val width = if (s.landscape || s.largeText) s.width - 2 * s.margin else max(s.width * if (s.width > 480f) .37f else .58f, 1f)
        val p = m.measure(Constraints(maxWidth = s.px(width).roundToInt()))
        val y = s.sand.titleBaseline + if (s.landscape) s.height * .085f else if (s.largeText) 112f else 62f
        val drop = pose(s).pieces.single().frame; val left = s.px(s.margin); val close = drop.bottom + s.px(6f); val low = s.free(step).bottom
        var top = s.px(y) - p[FirstBaseline]
        if (left + p.width + s.px(6f) > drop.left) top = max(top, close)
        if (top + p.height > low) top = min(top, close)
        layout(0, 0) { if (top + p.height <= low) p.place(left.roundToInt(), top.roundToInt()) }
      }.apart().arriving(),
      TextStyle(LineInk, size, FontWeight.SemiBold, fontFamily = MaterialTheme.typography.bodyLarge.fontFamily, letterSpacing = (-.012f).em, lineHeight = 1.36f.em),
    )
  }

  internal companion object {
    /** Il colore della riga nella pagina. */
    private val LineInk = Color(0xFF3A1D10)
    /** Lunga e quasi senza rimbalzo: rotola e si posa. */
    private val Roll = GuideSpring(1.9f, .92f)
    /** Quanto si puo' muovere il dito, in dp, perche' sia ancora un tocco. */
    private const val Slop = 10f
    /** Quanto cede la goccia toccata, in dp al secondo: si allarga e si schiaccia. */
    private const val Give = 900f
    /** Quanto trema quando la tocca il dito dell'invito, in dp al secondo. */
    private const val Quiver = 260f

    fun radius(stage: Stage): Float = stage.sand.titleSize * if (stage.landscape) .56f else .485f

    fun restOf(stage: Stage): Offset = stage.sand.let { t ->
      val x = t.titleEnd - t.titleSize * if (stage.landscape) .40f else .365f; val y = t.titleBaseline - t.titleSize * if (stage.landscape) .235f else .225f
      Offset(min(x, stage.width - radius(stage) - 8f), y)
    }

    /** Da dove parte la corsa: sulla prima lettera della riga. */
    fun startOf(stage: Stage): Offset = Offset(stage.margin + radius(stage) * .7f, restOf(stage).y)

    /** Puo' uscire un poco dallo schermo, per leggere anche le lettere sul bordo. */
    fun inside(stage: Stage, center: Offset): Offset = radius(stage).let { r ->
      Offset(center.x.coerceIn(r * .8f, max(r * .8f, stage.width - r * .8f)), center.y.coerceIn(r * .9f, max(r * .9f, stage.height - r * .9f)))
    }
  }
}

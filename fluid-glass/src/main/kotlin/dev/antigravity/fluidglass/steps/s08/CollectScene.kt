package dev.antigravity.fluidglass.steps.s08

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.GuideMaterial
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.PlaceFrame
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScene
import dev.antigravity.fluidglass.contract.StepScope
import dev.antigravity.fluidglass.contract.Story
import dev.antigravity.fluidglass.control.HourControl
import dev.antigravity.fluidglass.places.placeIn
import dev.antigravity.fluidglass.steps.s07.PlaceScene
import kotlin.math.min
import kotlin.math.roundToInt

/** Passo 8, «Trascina giu' e raccoglilo». SEGNAPOSTO di OP1, lo riscrive OP4. Manca: la maniglia, il velo sotto le scritte, il comando che nasce, il tatto. */
internal class CollectScene : StepScene {
  override val step = Step.Collect
  private var collected by mutableStateOf(false)

  override fun startHour(story: Story) = story.hour
  override fun pose(stage: Stage) = PlaceScene.open(stage)
  override fun poseNow(stage: Stage) = if (collected) small(stage) else pose(stage)
  override fun arrive(scope: StepScope) = with(scope) {
    lightInk(true)
    input.showPlaces { guide.pieces.firstOrNull()?.let { PlaceFrame(listOf(placeIn(it, story.place, story.hour))) } }
  }

  private fun radius(stage: Stage) = if (stage.landscape) stage.height * .27f else min(stage.width * .434f, stage.height * .235f)
  private fun centerY(stage: Stage) = stage.height * if (stage.landscape) .375f else .415f
  private fun small(stage: Stage) = stage.fit(step, GuidePose(listOf(stage.circle(stage.width / 2f, centerY(stage), radius(stage))), GuideMaterial.Place, blend = 0.dp))

  /** Fra il luogo aperto (0) e la goccia (1). */
  private fun between(stage: Stage, u: Float): GuidePose {
    val a = pose(stage).pieces.first(); val b = small(stage).pieces.first(); val r = a.cornerRadii.topLeft + (b.cornerRadii.topLeft - a.cornerRadii.topLeft) * u
    return small(stage).copy(pieces = listOf(FluidForm.Slab(lerp(a.frame, b.frame, u), FluidCornerRadii.all(r), 0f)))
  }

  @Composable
  override fun Content(scope: StepScope) = with(scope) {
    fun collect() { collected = true; lightInk(null); guide.steer(small(stage)); done() }
    // Avanti, qui, raccoglie; solo dopo va oltre.
    DisposableEffect(isActive) { if (isActive) onNext { if (collected) false else { collect(); true } }; onDispose {} }
    val said = stringResource(R.string.step_collected)
    if (collected) DisposableEffect(Unit) { phrase(said); onDispose {} }
    Box(Modifier.fillMaxSize().pointerInput(stage, collected) {
      if (collected) return@pointerInput
      var far = 0f
      detectVerticalDragGestures(
        onDragStart = { far = 0f },
        onDragEnd = { if (far > stage.height * stage.unit * .42f * .42f) collect() else guide.steer(pose(stage)) },
        onDragCancel = { guide.steer(pose(stage)) },
      ) { c, by -> c.consume(); far += by; guide.hold(between(stage, (far / (stage.height * stage.unit * .42f)).coerceIn(0f, 1f))) }
    })
    if (!collected) Box(Modifier.onPiece(0).action(stringResource(R.string.action_collect)) { collect() })
    else {
      val s = stage; val drop = remember(s) { small(s).pieces.single().frame }; val r = drop.width / 2f / s.unit
      HourControl(story.hour, { story.hour = it; input.hour = it }, Modifier.layout { m, _ ->
        val p = m.measure(Constraints.fixed(s.px(r * 1.51f).roundToInt(), s.px(maxOf(48f, r * .385f)).roundToInt()))
        layout(0, 0) { p.place((s.size.width - p.width) / 2, (drop.center.y + s.px(r * .54f) - p.height / 2f).roundToInt()) }
      })
    }
  }
}

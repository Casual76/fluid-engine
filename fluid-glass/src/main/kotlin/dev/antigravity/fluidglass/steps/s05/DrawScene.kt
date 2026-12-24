package dev.antigravity.fluidglass.steps.s05

import androidx.compose.ui.unit.dp
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScope
import dev.antigravity.fluidglass.steps.Segnaposto

/** Passo 5, «Disegna con il dito». SEGNAPOSTO di OP1, lo riscrive OP2. Manca: il solco (`input.trace`), i quattro pezzi che inseguono, il tatto. */
internal class DrawScene : Segnaposto(R.string.action_draw) {
  override val step = Step.Draw
  override fun pose(stage: Stage) = stage.fit(step, GuidePose(
    listOf(stage.circle(stage.width * .24f, stage.height * if (stage.landscape) .52f else .50f, (if (stage.landscape) 56f else 48f) * if (!stage.landscape && stage.dropScale > 1f) 1.2f else 1f)),
    blend = 24.dp,
  ))
  override fun StepScope.dragged(distance: Float, speed: Float?) = distance > stage.px(170f)
}

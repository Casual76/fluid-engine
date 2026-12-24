package dev.antigravity.fluidglass.steps.s06

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScope
import dev.antigravity.fluidglass.steps.Segnaposto

/** Passo 6, «Lancia la goccia». SEGNAPOSTO di OP1, lo riscrive SO2. Manca: la fisica del lancio, gli urti, la scia, il tatto. */
internal class ThrowScene : Segnaposto(R.string.action_throw) {
  override val step = Step.Throw
  override fun pose(stage: Stage) = stage.fit(step, GuidePose(
    listOf(stage.circle(stage.width / 2f, stage.height * if (stage.landscape) .56f else .55f, (if (stage.landscape) 64f else 54f) * if (!stage.landscape && stage.dropScale > 1f) 1.2f else 1f)),
    blend = 20.dp,
  ))
  override fun StepScope.dragged(distance: Float, speed: Float?): Boolean {
    if (speed == null || speed <= stage.px(260f)) return false
    input.ripple(guide.pieces.first().frame.center); return true
  }
  override fun StepScope.helped() { input.ripple(Offset(stage.size.width / 2f, stage.size.height * .5f)); done() }
}

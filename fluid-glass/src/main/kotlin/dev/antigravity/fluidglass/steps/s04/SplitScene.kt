package dev.antigravity.fluidglass.steps.s04

import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScope
import dev.antigravity.fluidglass.steps.Segnaposto

/** Passo 4, «Stacca una goccia». SEGNAPOSTO di OP1, lo riscrive OP2. Manca: il tatto alla rottura del ponte, i limiti del dito. */
internal class SplitScene : Segnaposto(R.string.action_split) {
  override val step = Step.Split

  override fun pose(stage: Stage): GuidePose {
    val k = stage.dropScale; val x = stage.width / 2f; val y = stage.height * if (stage.landscape) .45f else .40f
    return stage.fit(step, GuidePose(Drops.map { (dx, dy, r) -> stage.circle(x + dx * k * 1.02f, y + dy * k * 1.02f, r * k) }))
  }

  override fun StepScope.helped() {
    val far = stage.fit(step, GuidePose(listOf(stage.circle(stage.width * .80f, stage.height * .20f, Drops[1].third * stage.dropScale)))).pieces.single()
    moveTo(pose(stage).let { it.copy(pieces = it.pieces.toMutableList().also { p -> p[1] = far }) }); done()
  }

  private companion object { val Drops = listOf(Triple(-34f, -26f, 56f), Triple(42f, -14f, 44f), Triple(14f, 46f, 35f), Triple(-46f, 40f, 27f), Triple(54f, 40f, 30f)) }
}

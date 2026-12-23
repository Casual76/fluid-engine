package dev.antigravity.fluidglass.steps.s02

import androidx.compose.ui.geometry.Offset
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScope
import dev.antigravity.fluidglass.contract.Story
import dev.antigravity.fluidglass.steps.Segnaposto
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Passo 2, «Trascina il sole». SEGNAPOSTO di OP1, lo riscrive SO1. Manca: il simbolo sul vetro, la molla del giro, il tatto, il cursore del lettore di schermo. */
internal class SunScene : Segnaposto(R.string.action_sun) {
  override val step = Step.Sun
  private var hour = Morning
  private var travelled = 0f
  override val onRail get() = true

  override fun startHour(story: Story) = Morning
  override fun pose(stage: Stage) = at(stage, Morning)
  override fun poseNow(stage: Stage) = at(stage, hour)

  private fun at(stage: Stage, hour: Float): GuidePose = stage.sand.let { s ->
    val a = s.sunAngle(hour); GuidePose(listOf(stage.circle(s.orbitX + cos(a) * s.orbitA, s.orbitY + sin(a) * s.orbitB, s.sunRadius)))
  }

  override fun StepScope.path(piece: Int, at: Offset): Offset {
    val s = stage.sand; val a = atan2((at.y / stage.unit - s.orbitY) / s.orbitB, (at.x / stage.unit - s.orbitX) / s.orbitA)
    val to = ((a + PI.toFloat() / 2f) / (2f * PI.toFloat()) * 24f + 36f) % 24f
    travelled += abs(((to - hour + 36f) % 24f) - 12f); hour = to; input.hour = to
    return at(stage, to).pieces.first().frame.center
  }

  override fun StepScope.dragged(distance: Float, speed: Float?) = travelled > 4f
  override fun StepScope.helped() { hour = (hour + 1f) % 24f; travelled += 1f; input.hour = hour; guide.steer(at(stage, hour)); if (travelled > 4f) done() }

  private companion object { const val Morning = 7.5f }
}

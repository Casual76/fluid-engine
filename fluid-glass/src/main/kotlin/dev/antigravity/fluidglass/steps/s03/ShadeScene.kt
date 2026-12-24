package dev.antigravity.fluidglass.steps.s03

import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.GuideMaterial
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScope
import dev.antigravity.fluidglass.guide.Gabarito
import dev.antigravity.fluidglass.steps.Segnaposto

/** Passo 3, «Trascinalo all'ombra». SEGNAPOSTO di OP1, lo riscrive SO1. Manca: il simbolo, il tatto, i limiti del dito. */
internal class ShadeScene : Segnaposto(R.string.action_shade) {
  override val step = Step.Shade

  override fun pose(stage: Stage) = stage.fit(step, at(stage, if (stage.landscape) .27f else .255f), stage.sunny)
  private fun at(stage: Stage, y: Float): GuidePose {
    val h = if (stage.landscape) 96f else 80f
    return GuidePose(listOf(stage.slab(stage.width / 2f, stage.height * y, if (stage.landscape) 300f else 236f, h, h / 2f)), GuideMaterial.Plate)
  }

  override fun StepScope.dragged(distance: Float, speed: Float?) = false
  override fun StepScope.helped() = moveTo(stage.fit(step, at(stage, if (stage.landscape) .72f else .64f), stage.shady))

  @Composable
  override fun Extra(scope: StepScope) = with(scope) {
    var sunny by remember { mutableStateOf(false) }; val dark = guide.isOnDark
    // Riuscito al primo giro: prima deve essere stata chiara.
    LaunchedEffect(isActive, dark) { if (isActive) { if (!dark) sunny = true else if (sunny) done() } }
    OnGlass(0, Modifier) {
      BasicText(stringResource(if (dark) R.string.shade_shade else R.string.shade_sun), style = TextStyle(LocalContentColor.current, stage.type(if (stage.landscape) 33f else 27f), fontFamily = Gabarito))
    }
  }
}

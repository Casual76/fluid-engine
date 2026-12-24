package dev.antigravity.fluidglass.engine

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.GuideMaterial
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.PlaceFrame
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScene
import dev.antigravity.fluidglass.contract.StepScope
import dev.antigravity.fluidglass.guide.DarkInk
import dev.antigravity.fluidglass.guide.Gabarito
import dev.antigravity.fluidglass.guide.nameOf
import dev.antigravity.fluidglass.places.placeIn
import kotlin.math.roundToInt

/** La fine. SEGNAPOSTO di OP1, la riscrive SO3: la scheda col luogo scelto e otto nomi per tornare a un passo. */
internal class EngineScene : StepScene {
  override val step = Step.Engine

  override fun pose(stage: Stage): GuidePose = stage.fit(step, GuidePose(
    listOf(
      if (stage.landscape) stage.slab(stage.width * .2823f, stage.height * .383f, stage.width * .4717f, stage.height * .40f, 30f)
      else (stage.width - 2 * stage.margin).let { w -> stage.slab(stage.width / 2f, stage.height * .406f, w, minOf(w * .80f, stage.height * .47f), 30f) },
    ),
    GuideMaterial.Place, blend = 0.dp,
  ))

  override fun arrive(scope: StepScope) = with(scope) {
    input.showPlaces { guide.pieces.firstOrNull()?.let { PlaceFrame(listOf(placeIn(it, story.place, story.hour))) } }
  }

  @Composable
  override fun Content(scope: StepScope) = with(scope) {
    val s = stage; val card = pose(s).pieces.first().frame
    val left = if (s.landscape) card.right + s.px(44f) else s.px(s.margin); val top = if (s.landscape) card.top else card.bottom + s.px(16f)
    Column(Modifier.layout { m, _ ->
      val p = m.measure(Constraints(maxWidth = (s.size.width - left - s.px(s.margin)).roundToInt().coerceAtLeast(0), maxHeight = (s.size.height - top).roundToInt().coerceAtLeast(0)))
      layout(0, 0) { p.place(left.roundToInt(), top.roundToInt()) }
    }.arriving().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
      Step.entries.dropLast(1).forEach { to ->
        BasicText(stringResource(nameOf(to)), Modifier.clickable(role = Role.Button) { goTo(to) }.heightIn(min = 48.dp).wrapContentHeight(), TextStyle(DarkInk, s.type(24f), fontFamily = Gabarito))
      }
      BasicText(stringResource(R.string.app_name), Modifier.clickable(role = Role.Button) { openAppearance() }.heightIn(min = 48.dp).wrapContentHeight(), TextStyle(DarkInk, s.type(16f)))
    }
  }
}

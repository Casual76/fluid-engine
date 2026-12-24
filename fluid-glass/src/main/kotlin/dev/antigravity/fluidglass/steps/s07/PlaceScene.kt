package dev.antigravity.fluidglass.steps.s07

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.GuideMaterial
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.GuideSpring
import dev.antigravity.fluidglass.contract.PlaceFrame
import dev.antigravity.fluidglass.contract.PlaceKeys
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScene
import dev.antigravity.fluidglass.contract.StepScope
import dev.antigravity.fluidglass.guide.Gabarito
import dev.antigravity.fluidglass.guide.smooth
import dev.antigravity.fluidglass.places.placeIn
import dev.antigravity.fluidglass.places.placeName
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Passo 7, «Scegli un luogo». SEGNAPOSTO di OP1, lo riscrive OP4. Manca: la luce che attraversa il luogo, indietro dal luogo aperto, il tatto. */
internal class PlaceScene : StepScene {
  override val step = Step.Place
  private var chosen by mutableIntStateOf(-1)
  /** Quale luogo c'e' in ogni pezzo: scegliendone uno, quello diventa il primo. */
  private var order = listOf(0, 1, 2)

  override fun pose(stage: Stage): GuidePose {
    val w = stage.width; val h = stage.height; val m = stage.margin
    val drops = if (stage.landscape) (-1..1).map { stage.circle(w / 2f + it * w * .292f, h * .42f, h * .205f) }
    else min(92f * w / 360f, h * .125f).let { r -> listOf(stage.circle(m + r, h * .252f, r), stage.circle(w - m - r, h * .474f, r), stage.circle(m + r * .94f, h * .690f, r * .94f)) }
    return stage.fit(step, GuidePose(drops, GuideMaterial.Place, blend = 0.dp))
  }

  override fun poseNow(stage: Stage) = if (chosen >= 0) open(stage) else pose(stage)
  override fun arrive(scope: StepScope) = with(scope) {
    input.showPlaces { PlaceFrame(guide.pieces.take(3).mapIndexed { i, p -> placeIn(p, PlaceKeys[order[i]], if (i == 0 && chosen >= 0) story.hour else 13f, if (isActive) smooth(.12f, .55f, sinceArrival) else presence) }) }
  }

  @Composable
  override fun Content(scope: StepScope) = with(scope) {
    val run = rememberCoroutineScope(); val goals = remember(stage) { pose(stage).pieces }
    Box(Modifier.fillMaxSize()) {
      PlaceKeys.forEachIndexed { i, key ->
        val name = stringResource(placeName(key)); val said = stringResource(R.string.action_place, name); val f = goals[i].frame; val s = stage
        Box(Modifier.layout { m, _ -> val p = m.measure(Constraints.fixed(f.width.roundToInt(), f.height.roundToInt())); layout(p.width, p.height) { p.place(f.left.roundToInt(), f.top.roundToInt()) } }
          .clickable(remember { MutableInteractionSource() }, null, enabled = isActive && chosen < 0, onClickLabel = said, role = Role.Button) {
            chosen = i; story.place = key; guide.lead(i); order = order.toMutableList().also { it[0] = i; if (i > 0) it[i] = 0 }
            run.launch { guide.settle(open(stage), spring = Opening); if (chosen >= 0) next(seamless = true) }
          }.semantics { contentDescription = name })
        if (chosen < 0) BasicText(name, Modifier.layout { m, _ ->
          val p = m.measure(Constraints()); layout(0, 0) {
            val x = if (s.landscape) f.center.x - p.width / 2f else if (i == 1) f.left - s.px(16f) - p.width else f.right + s.px(16f)
            p.place(x.roundToInt(), (if (s.landscape) f.bottom + s.px(16f) else f.center.y - p.height / 2f).roundToInt())
          }
        }.apart().clearAndSetSemantics {}.arriving(), TextStyle(Color.White, s.type(if (s.landscape) 40f else 34f), fontFamily = Gabarito))
      }
    }
  }

  companion object {
    private val Opening = GuideSpring(.62f, .80f)
    /** Il luogo a tutto schermo: il vetro e' piu' grande della finestra, e svanisce. */
    fun open(stage: Stage) = GuidePose(listOf(stage.slab(stage.width / 2f, stage.height / 2f, stage.width + 170f, stage.height + 170f, 120f)), GuideMaterial.Place, blend = 0.dp)
  }
}

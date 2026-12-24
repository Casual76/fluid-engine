package dev.antigravity.fluidglass.steps.s01

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.GuideMaterial
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScope
import dev.antigravity.fluidglass.steps.Segnaposto
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Passo 1, «Tocca la goccia». SEGNAPOSTO di OP1, lo riscrive OP2. Manca: la goccia che rotola all'arrivo, l'onda, il tatto. */
internal class DropScene : Segnaposto(R.string.action_drop) {
  override val step = Step.Drop

  /** Sulla fine di «Glass»: dentro si leggono le due s. */
  override fun pose(stage: Stage): GuidePose {
    val t = stage.sand; val r = t.titleSize * if (stage.landscape) .56f else .485f
    val x = t.titleEnd - t.titleSize * if (stage.landscape) .40f else .365f; val y = t.titleBaseline - t.titleSize * if (stage.landscape) .235f else .225f
    return GuidePose(listOf(stage.circle(min(x, stage.width - r - 8f), y, r)), GuideMaterial.Letters)
  }

  override fun StepScope.dragged(distance: Float, speed: Float?) = false
  override fun StepScope.tapped(piece: Int, at: Offset) = next(guide.pieces[piece].frame.center)
  override fun StepScope.helped() = next()

  @Composable
  override fun Extra(scope: StepScope) = with(scope) {
    val s = stage
    BasicText(
      stringResource(R.string.drop_line),
      Modifier.fillMaxSize().wrapContentSize(Alignment.TopStart).layout { m, _ ->
        val p = m.measure(Constraints(maxWidth = s.px(if (s.landscape) s.width - 2 * s.margin else s.width * if (s.largeText) .86f else .58f).roundToInt()))
        val drop = pose(s).pieces.single().frame; val under = if (s.px(s.margin) + p.width > drop.left) drop.bottom + s.px(6f) else 0f
        val top = max(under, s.px(s.sand.titleBaseline + if (s.landscape) s.height * .085f - 20f else 48f)).roundToInt()
        // Dove non ci sta senza toccare la frase, non c'e'.
        layout(p.width, p.height) { if (top + p.height <= s.free(step).bottom) p.place(s.px(s.margin).roundToInt(), top) }
      }.apart().arriving(),
      MaterialTheme.typography.bodyLarge.copy(color = Color(0xFF3A1D10), fontWeight = FontWeight.SemiBold, fontSize = s.type(if (s.landscape) 27f else 17f), lineHeight = s.type(if (s.landscape) 27f else 17f) * 1.36f),
    )
  }
}

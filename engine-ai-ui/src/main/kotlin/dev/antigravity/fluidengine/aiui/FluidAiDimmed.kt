package dev.antigravity.fluidengine.aiui

import androidx.compose.animation.core.animate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * F8.85 · La sfumatura di un controllo disattivato senza un livello di disegno suo: la stessa di `fluidDimmed` di
 * engine-ui (che è interna al suo modulo). Con `Modifier.alpha`, dentro una `FluidScreen`, il controllo spariva per un
 * fotogramma nel disattivarsi. Dalla R40 arriva e se ne va con la stessa dissolvenza breve, letta solo in disegno; al primo
 * disegno e col movimento ridotto è subito quella d'arrivo.
 */
internal fun Modifier.fluidAiDimmed(enabled: Boolean, disabledAlpha: Float): Modifier =
  this then FluidAiDimmedElement(enabled, disabledAlpha)

/** Quanto dura la dissolvenza, in millisecondi: come in engine-ui (`FluidDimMillis`). */
private const val EnabledFadeMillis = 150

private data class FluidAiDimmedElement(val enabled: Boolean, val disabledAlpha: Float) : ModifierNodeElement<FluidAiDimmedNode>() {
  override fun create() = FluidAiDimmedNode(enabled, disabledAlpha)

  override fun update(node: FluidAiDimmedNode) = node.update(enabled, disabledAlpha)

  override fun InspectorInfo.inspectableProperties() {
    name = "fluidAiDimmed"
    properties["enabled"] = enabled
    properties["disabledAlpha"] = disabledAlpha
  }
}

private class FluidAiDimmedNode(private var enabled: Boolean, private var disabledAlpha: Float) :
  Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
  private var on by mutableFloatStateOf(if (enabled) 1f else 0f)
  private val paint = Paint()
  private var job: Job? = null

  fun update(enabled: Boolean, disabledAlpha: Float) {
    this.disabledAlpha = disabledAlpha
    if (this.enabled == enabled) return
    this.enabled = enabled
    job?.cancel()
    val end = if (enabled) 1f else 0f
    if (!isAttached || currentValueOf(LocalFluidMotionPolicy).reducedMotion) {
      on = end
    } else {
      job = coroutineScope.launch { animate(on, end, animationSpec = FluidMotion.fadeOut(EnabledFadeMillis)) { value, _ -> on = value } }
    }
  }

  override fun onDetach() {
    on = if (enabled) 1f else 0f
  }

  override fun ContentDrawScope.draw() {
    val now = on
    if (now >= 1f) {
      drawContent()
      return
    }
    paint.alpha = disabledAlpha + (1f - disabledAlpha) * now
    drawIntoCanvas { canvas ->
      canvas.saveLayer(size.toRect(), paint)
      try {
        drawContent()
      } finally {
        canvas.restore()
      }
    }
  }
}

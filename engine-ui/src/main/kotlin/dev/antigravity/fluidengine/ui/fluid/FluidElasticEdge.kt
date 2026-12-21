package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.animate
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * R40-B1 · La fisica del bordo elastico e basta: dov'è il contenuto, quanto cede al dito, la molla che lo riporta.
 * Non sa niente dell'aggiornamento: chi lo usa ([FluidEdgeOverscrollState]) decide *dove* deve fermarsi.
 *
 * C'è un numero solo, [offsetPx]. La distanza grezza del dito si ricava da lì a ogni movimento, sulla curva di adesso:
 * una molla interrotta o una finestra che cambia altezza non possono quindi lasciare due posizioni in disaccordo.
 *
 * Un padrone alla volta: il dito ([pull], [giveBack]) ferma la molla, e una molla nuova ferma quella di prima.
 */
@Stable
internal class FluidElasticEdge {

  /** Positivo: il contenuto scende (bordo in cima). Negativo: sale (bordo in fondo). Sempre finito. */
  var offsetPx by mutableFloatStateOf(0f)
    private set

  /** L'asintoto della gomma: una frazione dell'altezza della vista. Zero finché la vista non è misurata. */
  var limitPx = 0f
    private set

  private var spring: Job? = null
  private var springVelocity = 0f

  val springing: Boolean get() = spring?.isActive == true

  fun resize(viewportPx: Float) {
    limitPx = if (viewportPx.isFinite()) (viewportPx * MaximumBounceFraction).coerceAtLeast(0f) else 0f
  }

  /** Il dito tira verso fuori di [deltaPx]: il contenuto segue con la resistenza della gomma. */
  fun pull(deltaPx: Float) {
    stop()
    val outward = deltaPx - giveBack(deltaPx)
    // Al limite (un lancio che ci è arrivato, o la vista che si è accorciata) non c'è altra corsa: si resta dov'è.
    if (outward == 0f || abs(offsetPx) >= limitPx) return
    val raw = signedInverseRubberBandTranslation(offsetPx, limitPx) + outward
    offsetPx = signedRubberBandTranslation(raw, limitPx)
  }

  /** Il dito torna verso il riposo: uno a uno, e mai oltre lo zero. Rende quanto si è preso di [deltaPx]. */
  fun giveBack(deltaPx: Float): Float {
    val offset = offsetPx
    val taken = when {
      offset > 0f && deltaPx < 0f -> max(deltaPx, -offset)
      offset < 0f && deltaPx > 0f -> min(deltaPx, -offset)
      else -> return 0f
    }
    stop()
    offsetPx = offset + taken
    return taken
  }

  /** Senza movimento: animazioni ridotte, pagina che non si vede. */
  fun place(targetPx: Float) {
    stop()
    offsetPx = targetPx
  }

  fun stop() {
    spring?.cancel()
    spring = null
    springVelocity = 0f
  }

  /**
   * La molla verso [targetPx], in [scope]: chi la chiede può essere annullato senza lasciare il contenuto a mezz'aria.
   * Se una molla è già in corsa la nuova parte dalla sua velocità, più [velocityPxPerSecond]. [onRest] solo se arriva.
   */
  fun springTo(scope: CoroutineScope, targetPx: Float, velocityPxPerSecond: Float, onRest: () -> Unit): Job? {
    val velocity = (springVelocity + velocityPxPerSecond)
      .coerceIn(-MaximumBounceVelocityPxPerSecond, MaximumBounceVelocityPxPerSecond)
    stop()
    if (limitPx <= 0f || (offsetPx == targetPx && velocity == 0f)) {
      offsetPx = targetPx
      onRest()
      return null
    }
    // Il tetto taglia solo il lancio: una partenza o un arrivo già oltre (finestra bassa) non fanno uno scatto.
    val ceiling = maxOf(limitPx, abs(offsetPx), abs(targetPx))
    return scope.launch {
      animate(
        initialValue = offsetPx,
        targetValue = targetPx,
        initialVelocity = velocity,
        animationSpec = FluidMotion.pixels(FluidMotion.DampingChrome, FluidMotion.ResponseStandard),
      ) { value, speed ->
        // Annullata nello stesso fotogramma: il contenuto è già del dito.
        if (!this@launch.isActive) throw CancellationException()
        offsetPx = value.coerceIn(-ceiling, ceiling)
        springVelocity = speed
      }
      offsetPx = targetPx
      spring = null
      springVelocity = 0f
      onRest()
    }.also { spring = it }
  }
}

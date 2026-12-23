package dev.antigravity.fluidengine.wear

import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy

/** Quanto dura la dissolvenza di un controllo che si spegne o si accende: come in tutto l'engine (`FluidDimMillis`). */
private const val EnabledFadeMillis = 150

/** Quanto è acceso un controllo dell'orologio, uno o zero con la dissolvenza breve in mezzo. Al primo disegno è già lì. */
@Composable
internal fun fluidWearLit(enabled: Boolean): State<Float> {
  val still = LocalFluidMotionPolicy.current.reducedMotion
  val goal = if (enabled) 1f else 0f
  val lit = remember { mutableFloatStateOf(goal) }
  // Il movimento ridotto acceso a metà chiude anche la dissolvenza già partita: è il valore che arriva, non solo quello
  // mostrato, così se il movimento torna subito dopo non c'è niente da riprendere.
  if (still) lit.floatValue = goal
  LaunchedEffect(goal, still) {
    if (!still && lit.floatValue != goal) {
      animate(lit.floatValue, goal, animationSpec = FluidMotion.fadeOut(EnabledFadeMillis)) { value, _ -> lit.floatValue = value }
    }
  }
  return lit
}

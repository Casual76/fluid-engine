package dev.antigravity.fluidengine.ui.fluidphysics

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassInk
import dev.antigravity.fluidengine.ui.fluid.GlassInkContent
import dev.antigravity.fluidengine.ui.fluid.glassContentFade

/**
 * R40 · E1 · L'inchiostro automatico di un vetro che viaggia: il patto fra un [fluidPhysicsSurface] e le scritte che gli
 * stanno sopra. Il vetro legge lo sfondo sotto la sua sagoma, decide se stare sul lato chiaro o su quello scuro, e le
 * scritte passano dall'altra parte insieme a lui.
 *
 * ```
 * val ink = rememberFluidPhysicsInk()
 * Box(Modifier.fluidPhysicsSurface(state, backdrop, GlassDefaults.controlTint(), glass = goccia, ink = ink)) {
 *   FluidPhysicsInkContent(ink, Modifier.fluidPhysicsContent(state)) { Text("All'ombra") }
 * }
 * ```
 *
 * Un inchiostro vale per **una** superficie, e la superficie si compone prima del contenuto (dichiarala sopra, o sul
 * genitore). Si crea con [rememberFluidPhysicsInk].
 */
@Stable
class FluidPhysicsInk internal constructor(internal val glass: GlassInk) {
  /**
   * Vero se adesso il vetro sta sul lato scuro, cioè se le scritte sono chiare. Finché lo sfondo non è letto, e dove il
   * vetro non lo legge, è il lato del tema. Cambia una volta per giro: serve a cambiare un'icona o una parola insieme
   * all'inchiostro.
   */
  val isOnDark: Boolean get() = glass.state?.inkOnDark ?: themeDark

  /** Il lato di chi lo ha creato, scritto in composizione da [rememberFluidPhysicsInk]. */
  internal var themeDark: Boolean by mutableStateOf(false)
}

/** Un [FluidPhysicsInk] che vive quanto il componente. Da dare a [fluidPhysicsSurface] e a [FluidPhysicsInkContent]. */
@Composable
fun rememberFluidPhysicsInk(): FluidPhysicsInk {
  val dark = GlassDefaults.isDarkSurface()
  val ink = remember { FluidPhysicsInk(GlassInk()) }
  if (ink.themeDark != dark) ink.themeDark = dark
  return ink
}

/**
 * R40 · E1 · Il contenuto che segue [ink]: `LocalContentColor` e il tema sono quelli del lato del vetro, e il passaggio
 * da scuro a chiaro è una dissolvenza che fa lui (l'app non moltiplica nessuna trasparenza). Un colore scritto dall'app
 * resta quello dell'app.
 *
 * Gira solo se la superficie può leggere lo sfondo: non dentro un altro vetro che ha già il suo inchiostro, non con una
 * pellicola fissa (`GlassTintMode.Fixed`), non col vetro di prima né su Android 12 e precedenti. Lì il contenuto resta
 * quello del tema.
 *
 * @param modifier del riquadro che contiene [content]: qui va `Modifier.fluidPhysicsContent(state)`, se serve.
 */
@Composable
fun FluidPhysicsInkContent(
  ink: FluidPhysicsInk,
  modifier: Modifier = Modifier,
  contentAlignment: Alignment = Alignment.TopStart,
  content: @Composable BoxScope.() -> Unit,
) {
  Box(modifier.glassContentFade { ink.glass.state?.inkAlpha() ?: 1f }, contentAlignment = contentAlignment) {
    GlassInkContent(ink.glass, LocalContentColor.current) { content() }
  }
}

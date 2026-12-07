package dev.antigravity.fluidengine.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.glass.field.GlassPaintedPage

/**
 * Il fondo di riferimento per veli, vetro dipinto e contrasto. Quando il fondo della pagina
 * lascia vedere ciò che sta sotto, questi calcoli hanno comunque bisogno di un colore pieno.
 * Per il lato opposto si può passare [Color.Unspecified] come [background].
 */
@Composable
internal fun fluidOpaqueThemeBackground(
  darkSide: Boolean? = null,
  background: Color = MaterialTheme.colorScheme.background,
): Color {
  if (background.alpha >= 1f) return background
  val side = darkSide ?: GlassDefaults.isDarkSurface()
  return LocalFluidThemeSides.current?.scheme(side)?.background?.takeIf { it.alpha >= 1f }
    ?: GlassPaintedPage.of(side)
}

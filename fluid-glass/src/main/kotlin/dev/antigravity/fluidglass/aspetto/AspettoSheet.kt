package dev.antigravity.fluidglass.aspetto

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidglass.R

/**
 * Il foglio Aspetto: tema, accento, tatto, trasparenza, licenze, aggiornamento. SEGNAPOSTO di OP1, lo riscrive SO3: la firma resta.
 * Si apre con `StepScope.openAppearance()`; l'host dei fogli c'e' gia', nel guscio.
 */
@Composable
internal fun AspettoSheet(visible: Boolean, onDismiss: () -> Unit, settings: EngineSettings, onSettingsChange: (EngineSettings) -> Unit) =
  FluidGlassSheet(visible, onDismiss) { Text(stringResource(R.string.app_name)) }

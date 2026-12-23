package dev.antigravity.fluidglass.control

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidGlass
import dev.antigravity.fluidengine.ui.fluid.FluidSlider
import dev.antigravity.fluidengine.ui.fluid.fluidGlass
import dev.antigravity.fluidglass.R
import java.util.Locale

// SEGNAPOSTO di OP1: la cartella e' di OP4. Le due firme le usano il passo 8 e la fine (SO3), che lavorano insieme: restano queste.

/**
 * Il comando: un cursore dell'engine con l'ora scritta, in vetro limpido. Sta **tutto sopra il paesaggio**. La misura la da' [modifier].
 * @param hour 0..24.
 */
@Composable
fun HourControl(hour: Float, onHourChange: (Float) -> Unit, modifier: Modifier = Modifier) = Row(
  modifier.fluidGlass(FluidGlass.Clear).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically,
) {
  FluidSlider(hour, onHourChange, Modifier.weight(1f), 0f..LastMinute, contentDescription = stringResource(R.string.action_hour), stateDescription = clockText(hour))
  Text(clockText(hour), Modifier.padding(start = 14.dp), Color.White, fontWeight = FontWeight.Bold)
}

/** «13:06». */
fun clockText(hour: Float): String { val minutes = (((hour % 24f) + 24f) % 24f * 60f + 1e-4f).toInt(); return String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60) }

/** Il cursore si ferma un minuto prima di mezzanotte: 24 e 0 sono la stessa ora, e l'ultimo punto salterebbe indietro. */
private const val LastMinute = 23.98f

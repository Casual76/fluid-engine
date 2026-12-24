// Il frammento della scheda «Codice» (design 4). La fine mostra e fa copiare **questo file**: `fine.gradle` ne prende gli
// import e tutto quello che viene dopo, quindi quello che si legge e' quello che compila. E' la stessa barra di
// `control/HourControl.kt`: vetro limpido attorno a un FluidSlider e all'ora. Righe corte: si leggono su un telefono.
// Sopra gli import non va copiato niente, quindi le note stanno qui.
package dev.antigravity.fluidglass.engine.frammento

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.*

@Composable
fun BarraOra() {
  var ora by remember {
    mutableFloatStateOf(17.4f)
  }
  val barra = Modifier
    .fluidGlass(FluidGlass.Clear)
    .padding(horizontal = 20.dp)
  Row(
    barra,
    verticalAlignment =
      Alignment.CenterVertically,
  ) {
    FluidSlider(ora, { ora = it },
      Modifier.weight(1f),
      valueRange = 0f..23.98f)
    Text(
      orario(ora),
      Modifier.padding(
        start = 14.dp),
      Color.White,
      fontWeight =
        FontWeight.Bold,
    )
  }
}

private fun orario(
  h: Float,
): String {
  val m = (h * 60 + .01f).toInt()
  return "%02d:%02d"
    .format(m / 60, m % 60)
}

package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidAvatar
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWave
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWavePalette
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWaveState
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWaveStyle
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWaveType
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.fluid.FluidSlider
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.fluidDistortionWaveSource
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.icons.ArrowBack
import dev.antigravity.fluidengine.ui.fluid.icons.ArrowForward
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDistortionWaveState
import kotlin.math.roundToInt

/** Una cartolina con due facce. Le orbite e la data danno riferimenti fermi per seguire la lente. */
@Composable
internal fun DistortionWaveDemo() {
  var type by remember { mutableStateOf(FluidDistortionWaveType.Vertical) }
  var pulse by remember { mutableStateOf(false) }
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    FluidSectionHeader("Onde di distorsione", detail = "Tocca il controllo nella cartolina. Toccalo di nuovo per tornare indietro.")
    FluidSegmentedControl(
      options = FluidDistortionWaveType.entries, selected = type, onSelect = { type = it },
      label = { when (it) {
        FluidDistortionWaveType.Vertical -> "Tasto"
        FluidDistortionWaveType.Horizontal -> "Scheda"
        FluidDistortionWaveType.Radial -> "Avatar"
      } },
    )
    key(type, pulse) {
      val state = rememberFluidDistortionWaveState()
      val style = remember {
        val defaults = FluidDistortionWaveStyle(type)
        if (type == FluidDistortionWaveType.Horizontal) defaults.copy(palette = FluidDistortionWavePalette.Ocean) else defaults
      }
      val title = when {
        pulse -> "Impulso"
        state.targetRevealed -> "Torna"
        !state.isRunning && state.progress > 0f -> "Riprendi"
        else -> "Apri invito"
      }
      val tap: () -> Unit = { if (pulse) state.play() else state.toggle() }
      val scheme = MaterialTheme.colorScheme
      val height = (338 * LocalDensity.current.fontScale.coerceAtLeast(1f)).dp
      FluidDistortionWave(
        state, Modifier.fillMaxWidth().height(height).testTag("waves:card"),
        style = style, cornerRadius = FluidRadius.Group,
        revealedContent = if (pulse) null else ({ Invitation(type, true) }),
        overlay = {
          val source = Modifier.fluidDistortionWaveSource(state).testTag("waves:source")
          when (type) {
            FluidDistortionWaveType.Vertical -> FluidButton(
              title, onClick = tap, fillWidth = true,
              modifier = Modifier.align(Alignment.BottomCenter).padding(20.dp).then(source),
            )
            FluidDistortionWaveType.Horizontal -> Box(
              Modifier.align(Alignment.CenterStart).padding(start = 12.dp).then(source).width(48.dp).height(174.dp)
                .fluidPressable(onClick = tap, role = Role.Button)
                .background(scheme.primary, FluidCapsuleShape),
              contentAlignment = Alignment.Center,
            ) {
              FluidIcon(if (state.targetRevealed && !pulse) FluidIcons.ArrowBack else FluidIcons.ArrowForward,
                title, tint = scheme.onPrimary)
            }
            FluidDistortionWaveType.Radial -> FluidAvatar(
              name = "Lina Riva", size = 80.dp, modifier = Modifier.align(Alignment.Center).then(source),
              onClick = tap, contentDescription = title,
            )
          }
        },
      ) { Invitation(type, false) }
      WavePosition(state)
    }
    FluidToggleRow("Impulso su una sola vista", checked = pulse, onCheckedChange = { pulse = it })
  }
}

@Composable
private fun WavePosition(state: FluidDistortionWaveState) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    FluidSlider(value = state.progress, onValueChange = state::seekTo, modifier = Modifier.weight(1f),
      contentDescription = "Posizione dell’onda")
    Text("${(100 * state.progress).roundToInt()}%", Modifier.width(64.dp), textAlign = TextAlign.End,
      style = MaterialTheme.typography.labelLarge)
  }
}

@Composable
private fun Invitation(type: FluidDistortionWaveType, open: Boolean) {
  val scheme = MaterialTheme.colorScheme
  val secondaryInk = scheme.onSurface.copy(alpha = 0.36f).compositeOver(scheme.onSurfaceVariant)
  val accent = if (open) scheme.tertiary else scheme.primary
  val radial = type == FluidDistortionWaveType.Radial
  Box(Modifier.fillMaxSize().background(scheme.surfaceContainer)) {
    Canvas(Modifier.fillMaxSize()) {
      val center = if (open) Offset(size.width * 0.84f, size.height * 0.18f)
        else Offset(size.width * 0.12f, size.height * 0.8f)
      drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.24f), accent.copy(alpha = 0f)), center, size.width),
        radius = size.width, center = center)
      repeat(8) {
        drawCircle(accent.copy(alpha = 0.14f), size.minDimension * (0.12f + it * 0.115f), center,
          style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
      }
    }
    Column(
      Modifier.align(Alignment.Center).fillMaxWidth()
        .padding(start = if (type == FluidDistortionWaveType.Horizontal) 68.dp else 16.dp, end = 16.dp,
          bottom = if (type == FluidDistortionWaveType.Vertical) 60.dp else 0.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(if (open) "IL TUO PASS" else "UN INVITO", style = MaterialTheme.typography.labelMedium,
        color = secondaryInk)
      Text(if (open) "Fila 3 · 12" else "Notturno", style = MaterialTheme.typography.headlineLarge,
        color = scheme.onSurface, textAlign = TextAlign.Center)
      if (radial) androidx.compose.foundation.layout.Spacer(Modifier.height(94.dp))
      Text(if (open) "Sala Luna" else "Lina Riva", style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
      Text(if (open) "Ingresso dalle 20" else "14 giugno · 20.30", style = MaterialTheme.typography.bodyMedium,
        color = secondaryInk)
    }
  }
}

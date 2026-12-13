package dev.antigravity.fluidengine.sample.novita

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.voice.FluidDictationGlow
import dev.antigravity.fluidengine.aiui.voice.FluidDictationGlowColours
import dev.antigravity.fluidengine.aiui.voice.FluidDictationGlowDefaults
import dev.antigravity.fluidengine.aiui.voice.FluidDictationGlowEdge
import dev.antigravity.fluidengine.aiui.voice.FluidDictationGlowLayer
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.fluid.FluidSliderRow
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowStyle
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.fluidColorScheme
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

// K-12 della Fluid Keyboard e P-78 di PampAI: «Il fascio della voce» (FluidDictationGlow di engine-ai-ui). Una zona dei
// tasti finta, una pillola e il fondo di uno schermo; il livello da un cursore o da un segnale finto che respira, letto
// solo dall'orologio del fascio. Serve a vederlo sul tablet: `--es novita.scene voice-beam`.

internal val K12VoiceBeamScene = NewElementScene(
  "voice-beam", "Il fascio della voce",
  "La dettatura della tastiera e del pop-up di Aria: livello, elaborazione, colori, bordo, temi e movimento ridotto.",
) { K12VoiceBeamPage(it) }

private enum class BeamMode(val label: String) { Listen("Voce"), Think("Elabora"), Off("Spento") }

// I valori di serie D-109: la tastiera e lo schermo col preset mobile, la pillola con quello del campo.
private enum class BeamHost(val label: String, val style: FluidVoiceGlowStyle, val height: Dp, val radius: Dp) {
  Keys("Tastiera", FluidDictationGlowDefaults.Style, 280.dp, FluidRadius.Group),
  Pill("Pillola", FluidDictationGlowDefaults.FieldStyle, 44.dp, Dp.Unspecified),
  Screen("Schermo", FluidDictationGlowDefaults.Style, 420.dp, 0.dp),
}

private val BeamEdgeLabels = mapOf(
  FluidDictationGlowEdge.Bottom to "Basso", FluidDictationGlowEdge.Top to "Alto",
  FluidDictationGlowEdge.Start to "Inizio", FluidDictationGlowEdge.End to "Fine",
)

/** Una voce finta che respira: sillabe su un respiro di 4 s, dal tempo del sistema, senza un orologio suo. */
internal fun k12BreathingLevel(millis: Long): Float {
  val t = millis / 1000.0
  val breath = .5 + .5 * sin(2 * PI * t / 4.0)
  val syllables = max(0.0, sin(2 * PI * t * 2.3)) * max(0.0, sin(2 * PI * t * .37 + 1))
  return (.12 + .55 * breath * syllables + .2 * breath).toFloat().coerceIn(0f, 1f)
}

@Composable
private fun K12VoiceBeamPage(onBack: () -> Unit) {
  var mode by rememberSaveable { mutableStateOf(BeamMode.Listen) }
  var host by rememberSaveable { mutableStateOf(BeamHost.Keys) }
  var edge by rememberSaveable { mutableStateOf(FluidDictationGlowEdge.Bottom) }
  var colours by rememberSaveable { mutableIntStateOf(0) }
  var breathing by rememberSaveable { mutableStateOf(true) }
  var paused by rememberSaveable { mutableStateOf(false) }
  var reduced by rememberSaveable { mutableStateOf(false) }
  var dark by rememberSaveable { mutableStateOf(true) }
  // Letto solo dal fascio, nel suo orologio: muovere il cursore non ricompone il fascio.
  var manual by remember { mutableFloatStateOf(.6f) }
  val presets = remember { listOf(FluidDictationGlowColours.Aria) + FluidDictationGlowColours.Originals }
  val names = remember { listOf("Aurora di Aria") + FluidDictationGlowColours.Originals.map { it.palette.name } }
  val scheme = remember(dark) { fluidColorScheme(EngineSettings(), isDark = dark) }
  val still = reduced || LocalFluidMotionPolicy.current.reducedMotion
  FluidScreen(title = "Il fascio della voce", subtitle = "K-12 e P-78 · segnale finto, senza microfono", onBack = onBack) {
    item(key = "stato") {
      FluidSegmentedControl(
        options = BeamMode.entries, selected = mode, label = { it.label }, modifier = Modifier.fillMaxWidth(),
        onSelect = { mode = it; paused = false },
      )
    }
    item(key = "fascio") {
      Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
        val shape = if (host == BeamHost.Pill) FluidCapsuleShape else ContinuousCornerShape(host.radius.takeIf { it != Dp.Unspecified } ?: FluidRadius.Group)
        val bounds = when (host) {
          BeamHost.Pill -> Modifier.width(150.dp)
          else -> Modifier.widthIn(max = 720.dp).fillMaxWidth()
        }
        FluidDictationGlow(
          level = { if (breathing) k12BreathingLevel(SystemClock.uptimeMillis()) else manual },
          modifier = bounds.height(host.height).clip(shape).background(scheme.surfaceContainerLowest).testTag("voice-beam-stage"),
          processing = mode == BeamMode.Think, active = mode != BeamMode.Off, paused = paused,
          colours = presets[colours], edge = edge, layer = FluidDictationGlowLayer.Under, darkTheme = dark,
          reducedMotion = still,
          style = host.style.copy(cornerRadius = host.radius),
        ) {
          if (host != BeamHost.Pill) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(if (host == BeamHost.Keys) "Dettatura" else "Aria", style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
              Text(
                when {
                  paused -> "In pausa"
                  mode == BeamMode.Think -> "Aria sta elaborando…"
                  mode == BeamMode.Off -> "Spento"
                  else -> "Ti ascolto"
                },
                style = MaterialTheme.typography.headlineSmall, color = scheme.onSurface,
              )
            }
          } else {
            Text(mode.label, Modifier.align(Alignment.Center), style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
          }
        }
      }
    }
    item(key = "forma") {
      FluidSegmentedControl(
        options = BeamHost.entries, selected = host, label = { it.label }, modifier = Modifier.fillMaxWidth(),
        onSelect = { host = it },
      )
    }
    item(key = "bordo") {
      FluidSegmentedControl(
        options = FluidDictationGlowEdge.entries, selected = edge, label = { BeamEdgeLabels.getValue(it) },
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp), onSelect = { edge = it },
      )
    }
    item(key = "comandi") {
      FluidListGroup {
        FluidToggleRow(title = "Segnale finto che respira", checked = breathing, onCheckedChange = { breathing = it })
        FluidListDivider()
        FluidSliderRow(
          title = "Livello", value = manual, onValueChange = { manual = it }, enabled = !breathing,
          valueLabel = "${(manual * 100).toInt()}%",
        )
        FluidListDivider()
        FluidListRow(title = "Cambia colori", subtitle = names[colours], onClick = { colours = (colours + 1) % presets.size })
        FluidListDivider()
        FluidToggleRow(title = "Tema scuro", checked = dark, onCheckedChange = { dark = it })
        FluidListDivider()
        FluidToggleRow(title = "Pausa", checked = paused, onCheckedChange = { paused = it })
        FluidListDivider()
        FluidToggleRow(title = "Riduci movimento", checked = reduced, onCheckedChange = { reduced = it })
      }
      FluidSectionFootnote(
        "Con «Elabora» la luce si raccoglie in un fascio che va da un lato all'altro. Con «Riduci movimento» resta una " +
          "posa ferma e centrata. Spento, in pausa o fuori dallo schermo il fascio non chiede fotogrammi.",
      )
    }
  }
}

package dev.antigravity.fluidengine.sample.novita

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlow
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowLook
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowPalette
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowPreset
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowStyle
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.GraphicEq
import dev.antigravity.fluidengine.ui.fluid.icons.Mic
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.fluidColorScheme

internal val VoiceGlowSection = NewElementSection(
  pack = "Voice",
  title = "Luce della voce",
  scenes = listOf(
    NewElementScene("voice-glow", "Voice Glow", "La stessa frase simulata in un campo, una pillola e a fondo schermo.") {
      VoiceGlowScene(it)
    },
    K12VoiceBeamScene,
  ),
)

private enum class VoiceMode(val label: String) { Listen("Voce"), Think("Elabora"), Off("Spento") }

// Una battuta di sei secondi, identica a ogni giro. Nessuno stato Compose letto durante la battuta.
private class VoiceSignal {
  private val syllables = floatArrayOf(0f, .15f, .9f, .56f, .82f, .1f, 0f, .24f, .98f, .75f, .02f, .4f,
    .95f, .45f, .11f, 0f, .22f, .88f, .36f, 0f, 0f, 0f, 0f, 0f)
  var seconds = 0.0
  fun read(): Float {
    val p = (seconds * 4 % syllables.size).toFloat()
    val i = p.toInt().coerceAtMost(syllables.lastIndex)
    return syllables[i] + (syllables[(i + 1) % syllables.size] - syllables[i]) * (p - i)
  }
}

@Composable
private fun VoiceGlowScene(onBack: () -> Unit) {
  var mode by rememberSaveable { mutableStateOf(VoiceMode.Listen) }
  var palette by rememberSaveable { mutableStateOf(FluidVoiceGlowPalette.Colorful) }
  var paused by rememberSaveable { mutableStateOf(false) }
  var reduced by rememberSaveable { mutableStateOf(false) }
  var dither by rememberSaveable { mutableStateOf(false) }
  var dark by rememberSaveable { mutableStateOf(true) }
  var take by remember { mutableIntStateOf(0) }
  val still = reduced || LocalFluidMotionPolicy.current.reducedMotion
  FluidScreen(title = "Voice Glow", subtitle = "Segnale simulato, senza microfono", onBack = onBack) {
    item(key = "stato") {
      FluidSegmentedControl(
        options = VoiceMode.entries, selected = mode, label = { it.label }, modifier = Modifier.fillMaxWidth(),
        onSelect = { mode = it; paused = false },
      )
    }
    item(key = "campioni") {
      key(take) {
        val signal = remember { VoiceSignal() }
        var visible by remember { mutableStateOf(false) }
        val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
        val playing = visible && state.isAtLeast(Lifecycle.State.STARTED) && mode == VoiceMode.Listen && !paused && !still
        LaunchedEffect(playing) {
          if (!playing) return@LaunchedEffect
          var prev = withFrameNanos { it }
          while (true) {
            val now = withFrameNanos { it }
            signal.seconds += (now - prev).coerceIn(0L, 50_000_000L) * 1e-9
            prev = now
          }
        }
        Column(
          Modifier.fillMaxWidth().padding(vertical = 14.dp).onVisibilityChanged(minFractionVisible = .01f) { visible = it },
          horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          for (preset in FluidVoiceGlowPreset.entries) {
            val night = if (preset == FluidVoiceGlowPreset.Field) !dark else dark
            val scheme = remember(night) { fluidColorScheme(EngineSettings(), isDark = night) }
            val bounds = when (preset) {
              FluidVoiceGlowPreset.Field -> Modifier.widthIn(max = 350.dp).fillMaxWidth().height(108.dp)
              FluidVoiceGlowPreset.Pill -> Modifier.width(150.dp).height(44.dp)
              FluidVoiceGlowPreset.Mobile -> Modifier.widthIn(max = 393.dp).fillMaxWidth().height(240.dp)
            }
            VoiceGlowStage(
              surface = scheme.surfaceContainerLowest,
              level = { if (still) .58f else signal.read() }, active = mode != VoiceMode.Off,
              processing = mode == VoiceMode.Think, paused = paused, reducedMotion = still, darkTheme = night,
              style = FluidVoiceGlowStyle(
                preset = preset, palette = palette, look = if (dither) FluidVoiceGlowLook.Dither else FluidVoiceGlowLook.Glow,
                cornerRadius = if (preset == FluidVoiceGlowPreset.Pill) androidx.compose.ui.unit.Dp.Unspecified else FluidRadius.Group,
              ),
              modifier = bounds.testTag("voice-glow-$preset"),
              outline = scheme.outlineVariant,
            ) {
              VoiceGlowStageContent(preset, scheme, if (paused) "Pausa" else mode.label)
            }
          }
        }
      }
    }
    item(key = "comandi") {
      FluidListGroup {
        FluidToggleRow(title = "Pausa", checked = paused, onCheckedChange = { paused = it })
        FluidListDivider()
        FluidListRow(title = "Ricomincia la frase", subtitle = "Sei secondi in ciclo", onClick = {
          take++
          mode = VoiceMode.Listen
          paused = false
        })
        FluidListDivider()
        FluidListRow(title = "Cambia palette", subtitle = palette.name, onClick = {
          palette = FluidVoiceGlowPalette.entries[(palette.ordinal + 1) % FluidVoiceGlowPalette.entries.size]
        })
        FluidListDivider()
        FluidToggleRow(title = "Inverti chiaro e scuro", checked = !dark, onCheckedChange = { dark = !it })
        FluidListDivider()
        FluidToggleRow(title = "Retino", checked = dither, onCheckedChange = { dither = it })
        FluidListDivider()
        FluidToggleRow(title = "Riduci movimento", checked = reduced, onCheckedChange = { reduced = it })
      }
      FluidSectionFootnote("Con «Elabora» la luce si raccoglie e viaggia lungo il bordo. Torna a «Voce» per interromperla.")
    }
  }
}

/** Il fondo opaco ospita la luce. Il velo usa il colore di quel fondo solo nella zona
 * di lettura e si apre prima del filo. Il contenuto rimane in primo piano anche col retino. */
@Composable
internal fun VoiceGlowStage(
  surface: Color,
  level: () -> Float,
  modifier: Modifier,
  style: FluidVoiceGlowStyle,
  darkTheme: Boolean,
  active: Boolean,
  processing: Boolean,
  paused: Boolean,
  reducedMotion: Boolean,
  outline: Color? = null,
  content: @Composable BoxScope.() -> Unit,
) {
  val shade = remember(surface, style.preset, darkTheme) {
    val inkArea = surface.copy(alpha = if (darkTheme) .68f else .58f)
    val clear = surface.copy(alpha = 0f)
    when (style.preset) {
      FluidVoiceGlowPreset.Pill -> Brush.verticalGradient(
        0f to inkArea, .74f to inkArea, .97f to clear,
      )
      FluidVoiceGlowPreset.Field -> Brush.verticalGradient(0f to inkArea, .39f to inkArea, .64f to clear)
      FluidVoiceGlowPreset.Mobile -> Brush.verticalGradient(0f to inkArea, .46f to inkArea, .72f to clear)
    }
  }
  val shape = if (style.preset == FluidVoiceGlowPreset.Pill) FluidCapsuleShape else ContinuousCornerShape(FluidRadius.Group)
  Box(modifier.clip(shape).background(surface)) {
    // A densità 1 il contorno da mezzo dp occupa l'intero pixel del filo.
    // Sul fondo, prima della luce, resta visibile anche a effetto spento.
    if (outline != null) Box(Modifier.matchParentSize().border(.5.dp, outline, shape))
    FluidVoiceGlow(
      level = level, modifier = Modifier.matchParentSize(), style = style, darkTheme = darkTheme,
      active = active, processing = processing, paused = paused, reducedMotion = reducedMotion,
    ) {}
    Box(Modifier.matchParentSize().background(shade))
    content()
  }
}

@Composable
internal fun BoxScope.VoiceGlowStageContent(preset: FluidVoiceGlowPreset, scheme: ColorScheme, label: String) {
  when (preset) {
    FluidVoiceGlowPreset.Field -> Row(
      Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text("Ricordami di…", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
      FluidIcon(FluidIcons.Mic, null, tint = scheme.onSurface)
    }
    FluidVoiceGlowPreset.Pill -> VoiceGlowPillLabel(label, scheme.onSurface)
    FluidVoiceGlowPreset.Mobile -> {
      Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Promemoria", style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
        Text("Ritirare le stampe", style = MaterialTheme.typography.headlineSmall, color = scheme.onSurface)
        Text("Domani alle 9", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
      }
      VoiceGlowHandle(scheme.surfaceContainerLowest, scheme.onSurface)
    }
  }
}

/** Il sostegno segue solo la barretta, lasciando intatta la fascia luminosa sul bordo. */
@Composable
internal fun BoxScope.VoiceGlowHandle(surface: Color, ink: Color) {
  Box(
    Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
      .background(surface.copy(alpha = .64f), FluidCapsuleShape).padding(2.dp),
  ) {
    Box(Modifier.width(90.dp).height(4.dp).background(ink, FluidCapsuleShape))
  }
}

@Composable
internal fun VoiceGlowPillLabel(label: String, ink: Color) {
  Row(
    Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
  ) {
    FluidIcon(FluidIcons.GraphicEq, null, tint = ink)
    Text(label, style = MaterialTheme.typography.titleSmall, color = ink)
  }
}

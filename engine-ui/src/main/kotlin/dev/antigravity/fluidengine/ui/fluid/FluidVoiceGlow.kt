package dev.antigravity.fluidengine.ui.fluid

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.antigravity.fluidengine.ui.glass.field.GlassWarmFamily
import dev.antigravity.fluidengine.ui.glass.field.GlassWarmUp
import kotlinx.coroutines.delay

/**
 * Luce sul bordo inferiore del contenuto. [level] è un'ampiezza normalizzata fra 0 e 1,
 * letta sul thread principale a ogni fotogramma di ascolto. Non acquisisce audio.
 *
 * [processing] raccoglie la luce e la fa oscillare. [paused] congela la posa, [active] a
 * false la spegne e rilascia il pennello. [reducedMotion] può solo ridurre il moto concesso
 * dal tema. Il contenuto conserva misure, gesti, semantica e ritaglio propri.
 * La luce è sopra il contenuto, anche se opaco. Per sovrapporre scritte e icone leggibili, usa
 * un Box con la luce come primo figlio e proteggi la zona sotto il testo con il colore del fondo.
 */
@Composable
fun FluidVoiceGlow(
  level: () -> Float,
  modifier: Modifier = Modifier,
  active: Boolean = true,
  processing: Boolean = false,
  paused: Boolean = false,
  style: FluidVoiceGlowStyle = FluidVoiceGlowStyle(),
  darkTheme: Boolean = MaterialTheme.colorScheme.surface.luminance() < .5f,
  reducedMotion: Boolean = false,
  content: @Composable BoxScope.() -> Unit,
) {
  VoiceGlowBox(level, null, modifier, active, processing, paused, style, darkTheme, reducedMotion, content)
}

/** Livello già disponibile in composizione. Per un misuratore continuo preferire la lambda. */
@Composable
fun FluidVoiceGlow(
  level: Float,
  modifier: Modifier = Modifier,
  active: Boolean = true,
  processing: Boolean = false,
  paused: Boolean = false,
  style: FluidVoiceGlowStyle = FluidVoiceGlowStyle(),
  darkTheme: Boolean = MaterialTheme.colorScheme.surface.luminance() < .5f,
  reducedMotion: Boolean = false,
  content: @Composable BoxScope.() -> Unit,
) {
  VoiceGlowBox({ level }, level, modifier, active, processing, paused, style, darkTheme, reducedMotion, content)
}

@Composable
private fun VoiceGlowBox(
  level: () -> Float,
  fixed: Float?,
  modifier: Modifier,
  active: Boolean,
  processing: Boolean,
  paused: Boolean,
  style: FluidVoiceGlowStyle,
  darkTheme: Boolean,
  reducedMotion: Boolean,
  content: @Composable BoxScope.() -> Unit,
) {
  Box(modifier) {
    content()
    VoiceGlowOverlay(level, fixed, active, processing, paused, style, darkTheme, reducedMotion)
  }
}

// Confine di ricomposizione distinto dal contenuto anche per visibilità, ciclo di vita e qualità.
@Composable
private fun BoxScope.VoiceGlowOverlay(
  level: () -> Float,
  fixed: Float?,
  active: Boolean,
  processing: Boolean,
  paused: Boolean,
  style: FluidVoiceGlowStyle,
  darkTheme: Boolean,
  reducedMotion: Boolean,
) {
  if (style.strength.voiceValue(1f) <= 0f) return
  var retained by remember { mutableStateOf(false) }
  if (active || retained) {
    val spec = remember(style, darkTheme) { VoiceGlowSpec(style, darkTheme) }
    val policy = LocalFluidMotionPolicy.current
    val reduced = reducedMotion || policy.reducedMotion
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    var visible by remember { mutableStateOf(false) }
    val running = visible && lifecycle.isAtLeast(Lifecycle.State.STARTED)
    if (active && running && !paused && Build.VERSION.SDK_INT >= 33) {
      val view = LocalView.current
      LaunchedEffect(view) {
        if (view.isHardwareAccelerated) GlassWarmUp.request(GlassWarmFamily.VoiceGlow, view)
      }
    }
    val motion = remember { VoiceGlowMotion() }
    val frame = remember { VoiceGlowFrame() }
    val painter = remember { VoiceGlowPainter() }
    val latest by rememberUpdatedState(level)
    val tick = remember { mutableIntStateOf(0) }
    val ambient = if (!reduced && !paused && running && active && !processing && spec.idle > 0f) {
      rememberFluidGlassAmbient()
    } else null
    val breath = ambient?.allowed == true
    val quiet = fixed != null && fixed.voiceValue(0f).coerceIn(0f, 1f) * spec.gain <= spec.gate * .6f

    LaunchedEffect(active, paused, processing, running, spec, reduced, policy.durationScale, breath, quiet,
      if (reduced) fixed else null) {
      retained = active || (running && !paused && !reduced && motion.presence > 0f)
      if (!running || paused) return@LaunchedEffect
      if (reduced) {
        if (active) {
          motion.step(0.0, if (processing) 0f else latest(), spec, processing = processing, reduced = true)
          tick.intValue++
        }
        return@LaunchedEffect
      }
      var previous = 0L
      var slow = false
      while (active || motion.presence > 0f) {
        // Un valore costante in silenzio può dormire. Un lettore, invece, può ripartire
        // senza una ricomposizione e viene campionato anche quando il pennello è fermo.
        if (slow && fixed != null) delay(24)
        val now = withFrameNanos { it }
        val input = if (active && !processing) latest() else 0f
        val silent = active && !processing && motion.settled &&
          input.voiceValue(0f).coerceIn(0f, 1f) * spec.gain <= spec.gate * .6f
        slow = silent && breath
        if (silent && !breath) {
          if (fixed != null) break
          previous = now
          continue
        }
        if (slow && previous != 0L && now - previous < 33_000_000L) continue
        val dt = if (previous == 0L) 1.0 / 60 else (now - previous) * 1e-9
        previous = now
        motion.step(dt / policy.durationScale, input, spec, active, processing)
        if (slow) ambient?.markFrame(now)
        tick.intValue++
      }
      if (!active) retained = false
    }

    Canvas(
      Modifier.matchParentSize()
        .onVisibilityChanged(minFractionVisible = .01f) { visible = it }
        .graphicsLayer(),
    ) {
      tick.intValue
      if (motion.presence > 0f && !size.isEmpty()) {
        frame.update(spec, motion, size.width / density, size.height / density, density)
        painter.draw(drawContext.canvas.nativeCanvas, frame, density)
      }
    }
  }
}

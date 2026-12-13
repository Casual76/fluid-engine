// Comportamento e misure da Voice Glow di Libraries.dev (packages/voice-glow 0.5.0, commit 5dce6211 e 9194b0e2, stesso
// albero), Copyright (c) 2026 Jakub Antalik, licenza MIT: testo e note in LICENSES/LibrariesDev-VoiceGlow.md.
package dev.antigravity.fluidengine.ui.fluid

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.drawscope.DrawScope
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

/**
 * K-12 e P-78 · La stessa luce come pennello, per chi disegna in un `DrawScope` suo e non può avvolgere il contenuto:
 * l'alone del campo di un composer (`FluidComposerHalo`), che la barra chiama con la sagoma del vetro dov'è adesso.
 * Moto, misure, AGSL e ripiego sono quelli di [FluidVoiceGlow]; cambia solo chi decide dove disegnare.
 *
 * Il disegno legge il proprio contatore, quindi chi chiama [draw] si ridisegna da solo a ogni passo dell'orologio.
 * L'orologio sa se il disegno arriva: dopo tre passi chiesti e non disegnati (la superficie nascosta o tolta) si ferma
 * e non chiede più fotogrammi; il primo [draw] che arriva lo riaccende. Spento, in pausa o sotto `STARTED` è fermo come
 * la luce composta.
 */
@Stable
class FluidVoiceGlowBrush internal constructor() {
  internal var driver by mutableStateOf<VoiceGlowDriver?>(null)

  /** I disegni fatti: un contatore non osservato, che l'orologio confronta coi passi chiesti. */
  internal var drawn = 0
    private set

  /** Falso dopo tre passi senza disegno; il disegno lo rimette a vero. */
  internal var seen by mutableStateOf(true)

  /**
   * Disegna la luce dentro [bounds], in px dello `scope`, dal bordo basso. La maschera segue il raggio dell'angolo in
   * alto a sinistra: una capsula, un campo su più righe che cresce. Va chiamata dal disegno, mai in composizione.
   */
  fun draw(scope: DrawScope, bounds: RoundRect) {
    val d = driver ?: return
    d.tick.intValue
    drawn++
    if (!seen) seen = true
    if (d.motion.presence <= 0f || bounds.width <= 0f || bounds.height <= 0f) return
    val density = scope.density
    val canvas = scope.drawContext.canvas.nativeCanvas
    val save = canvas.save()
    try {
      canvas.translate(bounds.left, bounds.top)
      d.paint(canvas, d.spec, bounds.width, bounds.height, density, bounds.topLeftCornerRadius.x / density)
    } finally {
      canvas.restoreToCount(save)
    }
  }
}

/**
 * Il pennello di [FluidVoiceGlowBrush], con gli stessi parametri e gli stessi valori di serie di [FluidVoiceGlow].
 * [level] si legge solo nell'orologio, mai in composizione. Spento e finita l'uscita, pennello, lettore e orologio
 * spariscono come nella luce composta.
 */
@Composable
fun rememberFluidVoiceGlowBrush(
  level: () -> Float,
  active: Boolean = true,
  processing: Boolean = false,
  paused: Boolean = false,
  style: FluidVoiceGlowStyle = FluidVoiceGlowStyle(),
  darkTheme: Boolean = MaterialTheme.colorScheme.surface.luminance() < .5f,
  reducedMotion: Boolean = false,
): FluidVoiceGlowBrush {
  val brush = remember { FluidVoiceGlowBrush() }
  val retained = remember { mutableStateOf(false) }
  if (style.strength.voiceValue(1f) > 0f && (active || retained.value)) {
    val driver = rememberVoiceGlowDriver(
      level, null, active, processing, paused, style, darkTheme, reducedMotion, brush.seen, retained,
      drawn = { brush.drawn }, unseen = { brush.seen = false },
    )
    SideEffect { brush.driver = driver }
  } else {
    SideEffect { brush.driver = null }
  }
  return brush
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
  val retained = remember { mutableStateOf(false) }
  if (active || retained.value) {
    var visible by remember { mutableStateOf(false) }
    val driver = rememberVoiceGlowDriver(level, fixed, active, processing, paused, style, darkTheme, reducedMotion, visible, retained)
    Canvas(
      Modifier.matchParentSize()
        .onVisibilityChanged(minFractionVisible = .01f) { visible = it }
        .graphicsLayer(),
    ) {
      driver.tick.intValue
      if (driver.motion.presence > 0f && !size.isEmpty()) {
        driver.paint(drawContext.canvas.nativeCanvas, driver.spec, size.width, size.height, density)
      }
    }
  }
}

/**
 * Lo stato di una luce: moto, fotogramma, pennello e il contatore che il disegno legge. Lo condividono la luce
 * composta ([FluidVoiceGlow]) e il pennello per i disegni altrui ([FluidVoiceGlowBrush]). Il moto sopravvive a un
 * cambio di stile o di tema: cambiano solo le misure.
 */
internal class VoiceGlowDriver(initial: VoiceGlowSpec) {
  var spec by mutableStateOf(initial)
  val motion = VoiceGlowMotion()
  val frame = VoiceGlowFrame()
  val painter = VoiceGlowPainter()
  val tick = mutableIntStateOf(0)
  fun paint(
    canvas: android.graphics.Canvas,
    s: VoiceGlowSpec,
    width: Float,
    height: Float,
    density: Float,
    radius: Float = s.radius,
  ) {
    frame.update(s, motion, width / density, height / density, density, radius)
    painter.draw(canvas, frame, density)
  }
}

/**
 * L'orologio della luce. Gira solo se la luce è accesa o sta uscendo, [visible], in primo piano e non in pausa;
 * con il movimento ridotto prende una posa e si ferma. [retained] resta vero finché l'uscita non è finita.
 * Con [drawn] (il pennello) l'orologio confronta i passi chiesti coi disegni fatti: dopo tre passi senza disegno chiama
 * [unseen] ed esce. Senza, come la luce composta, si affida a [visible].
 */
@Composable
internal fun rememberVoiceGlowDriver(
  level: () -> Float,
  fixed: Float?,
  active: Boolean,
  processing: Boolean,
  paused: Boolean,
  style: FluidVoiceGlowStyle,
  darkTheme: Boolean,
  reducedMotion: Boolean,
  visible: Boolean,
  retained: MutableState<Boolean>,
  drawn: (() -> Int)? = null,
  unseen: () -> Unit = {},
): VoiceGlowDriver {
  val spec = remember(style, darkTheme) { VoiceGlowSpec(style, darkTheme) }
  val driver = remember { VoiceGlowDriver(spec) }
  SideEffect { driver.spec = spec }
  val policy = LocalFluidMotionPolicy.current
  val reduced = reducedMotion || policy.reducedMotion
  val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
  val running = visible && lifecycle.isAtLeast(Lifecycle.State.STARTED)
  if (active && running && !paused && Build.VERSION.SDK_INT >= 33) {
    val view = LocalView.current
    LaunchedEffect(view) {
      if (view.isHardwareAccelerated) GlassWarmUp.request(GlassWarmFamily.VoiceGlow, view)
    }
  }
  val motion = driver.motion
  val latest by rememberUpdatedState(level)
  val tick = driver.tick
  val ambient = if (!reduced && !paused && running && active && !processing && spec.idle > 0f) {
    rememberFluidGlassAmbient()
  } else null
  val breath = ambient?.allowed == true
  val quiet = fixed != null && fixed.voiceValue(0f).coerceIn(0f, 1f) * spec.gain <= spec.gate * .6f

  LaunchedEffect(active, paused, processing, running, spec, reduced, policy.durationScale, breath, quiet,
    if (reduced) fixed else null) {
    retained.value = active || (running && !paused && !reduced && motion.presence > 0f)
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
    var lastDrawn = drawn?.invoke() ?: 0
    var undrawn = 0
    var hush = 0
    while (active || motion.presence > 0f) {
      if (drawn != null) {
        val count = drawn()
        if (count != lastDrawn) {
          lastDrawn = count
          undrawn = 0
        } else if (undrawn >= 3) {
          unseen()
          return@LaunchedEffect
        }
      }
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
        // Il pennello in silenzio chiede un disegno ogni mezzo secondo: se non arriva, la superficie non c'è.
        if (drawn != null && ++hush % 30 == 0) {
          tick.intValue++
          undrawn++
        }
        continue
      }
      if (slow && previous != 0L && now - previous < 33_000_000L) continue
      val dt = if (previous == 0L) 1.0 / 60 else (now - previous) * 1e-9
      previous = now
      motion.step(dt / policy.durationScale, input, spec, active, processing)
      if (slow) ambient?.markFrame(now)
      tick.intValue++
      undrawn++
    }
    if (!active) retained.value = false
  }
  return driver
}

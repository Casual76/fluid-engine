// Modello nativo di Distortion Waves, Jakub Antalik (MIT). Vedi LICENSES/LibrariesDev-DistortionWaves.md.
package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

internal fun waveRamp(start: Float, end: Float, at: Float): Float {
  val v = ((at - start) / (end - start)).coerceIn(0f, 1f)
  return v * v * (3 - 2 * v)
}

// Invertiamo l'ascissa in double. Sul tratto ripido un piccolo errore diventa uno scarto di pixel
// moltiplicato per tutta la diagonale. Le ordinate dei due profili sono (1,1) e (0,1).
internal fun waveCurve(x: Float, edge: Boolean = false): Float {
  if (x <= 0f || x >= 1f) return x.coerceIn(0f, 1f)
  val a = if (edge) 0.42 else 0.22
  val b = if (edge) 0.58 else 0.36
  var u = 0.0
  var step = 0.5
  repeat(24) {
    val t = u + step
    val r = 1 - t
    if (t * (t * t + 3 * r * (a * r + b * t)) < x) u = t
    step *= 0.5
  }
  u += step
  val v = 1 - u
  return (if (edge) u * u * (3 - 2 * u) else 1 - v * v * v).toFloat()
}

internal const val DistortionWaveCover = 60f

/** Tutta la geometria in punti, tranne [unit] (pixel per punto). La conversione avviene una sola volta. */
internal class DistortionWaveGeometry(
  val style: FluidDistortionWaveStyle,
  pixels: Size,
  density: Float,
  sourcePx: Rect?,
  focusPx: Offset?,
  cornerPx: Float,
  val light: Boolean,
) {
  val scale = (sqrt(pixels.width * pixels.height / (393f * 852f)) / density).coerceIn(0.6f, 2.2f)
  val unit = density * scale
  val size = pixels / unit
  private val small = pixels.maxDimension < ContinuousCornerShape.SmallShapeCutoffPx
  val smoothing = if (small) 0f else ContinuousCornerShape.IosSmoothing
  val corner = ((if (small) ContinuousCornerShape.roundedEquivalent(cornerPx, pixels).x else cornerPx) / unit)
    .coerceIn(0f, size.minDimension / 2)
  val thin = sqrt(scale)
  val intensity = if (light) 0.6f else 1f
  val ring = style.type.radial
  val horizontal = style.type == FluidDistortionWaveType.Horizontal
  val source = sourcePx?.takeIf {
    it.isFinite && !it.isEmpty && it.left >= -pixels.width && it.right <= 2 * pixels.width &&
      it.top >= -pixels.height && it.bottom <= 2 * pixels.height
  }?.let {
    Rect(it.topLeft / unit, it.size / unit)
  } ?: when (style.type) {
    FluidDistortionWaveType.Vertical -> {
      val width = (size.width - 48f).coerceIn(min(1f, size.width), 345f)
      Rect((size.width - width) / 2, max(0f, size.height - 82f), (size.width + width) / 2, max(1f, size.height - 24f))
    }
    FluidDistortionWaveType.Horizontal -> {
      val half = min(size.height / 4, 120f)
      Rect(-20f, size.height / 2 - half, 20f, size.height / 2 + half)
    }
    FluidDistortionWaveType.Radial -> Rect(size.center, min(29f, size.minDimension / 2))
  }
  val center = source.center
  val edge = source.size.minDimension / 2
  val half = (if (horizontal) source.height else source.width) / 2
  private val base = if (horizontal) (PI / 2).toFloat() else 0f
  private val aim = focusPx?.takeIf { !ring && it.x.isFinite() && it.y.isFinite() }?.let {
    val delta = it / unit - center
    ((if (horizontal) delta.y else delta.x) / max(half, 1f)).coerceIn(-1f, 1f) * style.orientation
  } ?: 0f
  private val shift = if (horizontal) Offset(0f, half * aim) else Offset(half * aim, 0f)
  private val squash = if (ring) 1f else 1.4f
  private val reach: Float
  private val crossing: Float
  private val launchRadius = edge + style.launchGap

  init {
    // Misurare la diagonale in coordinate inclinate: la distanza euclidea lascia scoperto un angolo.
    val axis = base + aim * 0.45f
    val c = cos(axis)
    val s = sin(axis)
    fun distance(x: Float, y: Float): Float {
      val dx = x - center.x - shift.x
      val dy = y - center.y - shift.y
      return hypot((dx * c + dy * s) * squash, dy * c - dx * s)
    }
    reach = maxOf(distance(0f, 0f), distance(size.width, 0f), distance(0f, size.height), distance(size.width, size.height))
    crossing = reach + (style.swell + DistortionWaveCover) * squash
  }

  fun frame(progress: Float): DistortionWaveFrame {
    val p = progress.coerceIn(0f, 1f)
    val ms = p * style.durationMillis
    val flight = ms - style.anticipationMillis
    val x = (flight / style.travelMillis).coerceIn(0f, 1f)
    val gather = waveRamp(0f, max(1, style.anticipationMillis).toFloat(), ms)
    val travel = waveCurve(x)
    val turn = waveRamp(0f, 0.1f, travel)
    val remaining = 1f - waveRamp(0.2f, 0.55f, x)
    val radius = if (flight < 0f) launchRadius + style.inhale * (1f - gather)
      else launchRadius + (crossing + 100f - launchRadius) * travel
    val start = edge - style.rimSoftness
    val sweep = reach + (style.rimSoftness + style.swell) * squash - start
    val wipe = flight - style.lingerMillis
    val prelight = 0.5f * style.gatherGlow * intensity
    return DistortionWaveFrame(
      this, ms * 0.001f, max(0f, flight * 0.001f), center + shift * turn, base + 0.45f * aim * turn,
      if (ring) 0f else (half - edge) * (1f - waveRamp(0f, 0.45f, travel)),
      radius, travel, 1f + (squash - 1f) * waveRamp(0f, 0.5f, travel),
      waveRamp(0f, 0.05f, x) * remaining, style.swell * waveRamp(0f, 0.3f, travel),
      style.pull * gather * (1f - waveRamp(0f, 220f, flight)),
      if (flight < 0f) prelight * gather else (prelight + (1f - prelight) * waveRamp(0f, 0.07f, x)) * remaining,
      start + sweep * waveCurve(wipe / max(10, style.rimFadeMillis), edge = true),
      start + sweep * waveCurve((wipe - style.hairlineLingerMillis) / max(10, style.hairlineFadeMillis), edge = true),
      style.rimStrength * intensity * waveRamp(0f, 0.1f, x) * (1f - waveRamp(0.9f, 1f, p)),
      flight > 0f && radius > crossing,
    )
  }
}

/** Il tempo è l'unico ingresso variabile. Anche a ritroso o col cursore la scia ha la stessa età. */
internal class DistortionWaveFrame(
  val geometry: DistortionWaveGeometry, val seconds: Float, val flying: Float,
  val origin: Offset, val tilt: Float, val spine: Float, val radius: Float, val travel: Float,
  val squash: Float, val energy: Float, val swell: Float, val gravity: Float, val glow: Float,
  val clear: Float, val hairClear: Float, val rim: Float, val cleared: Boolean,
) {
  val cosTilt = cos(tilt)
  val sinTilt = sin(tilt)
}

// Distribuzioni di Distortion Waves, Jakub Antalik (MIT). Vedi LICENSES/LibrariesDev-DistortionWaves.md.
package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

private fun fraction(n: Double) = n - floor(n)
private fun noise(seed: Double) = fraction(43758.5453 * sin(seed))

/** Sette zone più spesse scorrono sul perimetro. I semi non cambiano con l'area o il verso del viaggio. */
internal class DistortionWaveRim(geometry: DistortionWaveGeometry) {
  private val pulse = geometry.style.rimPulse.toDouble()
  private val pitch = (2 * (geometry.size.width + geometry.size.height) + (2 * PI - 8) * geometry.corner) / 7
  private val data = FloatArray(21)

  fun at(time: Float): FloatArray {
    for (i in 0..6) {
      val a = noise(1.3 + i * 12.9898)
      val b = noise(4.1 + i * 78.233)
      val phase = i * 2.4 + (1.1 + 1.2 * a) * (1 + pulse) * time
      data[3 * i] = (pitch * (i + 0.35 * a) + (44 * b - 22) * (1 + 2 * pulse) * time).toFloat()
      data[3 * i + 1] = (pitch * (0.2 + 0.25 * noise(2.7 + i * 39.425))).toFloat()
      data[3 * i + 2] = ((0.2 + 2.6 * b) * (1 + (0.25 + 0.3 * pulse) * sin(phase))).toFloat()
    }
    return data
  }
}

/** Una sola allocazione per punto all'inizio. Nessun generatore casuale e nessuna integrazione nel tempo. */
internal class DistortionWaveParticle(private val index: Int, private val g: DistortionWaveGeometry) {
  private fun sequence(step: Double) = fraction(step * index).toFloat()
  private val style = g.style
  private val seed = sequence(0.7548776662)
  private val column = (seed * 2 - 1) * 0.92f
  private val heading = Offset(cos(2 * PI * seed).toFloat(), sin(2 * PI * seed).toFloat())
  private val speed = 0.35f + 0.72f * sqrt(sequence(0.8191725134))
  private val drift = 15 + 50 * sequence(0.6710436067)
  private val sway = 3 + 11 * sequence(0.4142135624)
  private val frequency = 2.5f + 3.5f * sequence(0.7320508076)
  private val flash = 8 + 12 * sequence(0.2360679775)
  private val phase = (2 * PI * sequence(0.6180339887)).toFloat()
  private val life = style.particleLifeMillis * 0.001f * (0.4f + 0.6f * sequence(0.6457513111))
  private val brightness = 0.3f + 0.7f * sequence(0.6055512755)
  private val period = 0.16f + 0.14f * sequence(0.1231056256)
  private val delay = sequence(0.472135955)
  val radiusPx = style.particleSize * g.unit / (2 * g.thin) * sequence(0.5497004779).let { 0.55f + 0.45f * it * it }
  var position = Offset.Zero
    private set

  /** Aggiorna [position] in punti e restituisce l'opacità. */
  fun place(frame: DistortionWaveFrame): Float {
    val t = frame.seconds
    val age = frame.flying
    val light = brightness * (0.85f + 0.15f * sin(t * flash + phase))
    if (age <= 0f) {
      val span = max(0.001f, style.anticipationMillis * 0.001f)
      val cycles = t / period + delay
      val step = floor(cycles)
      val u = cycles - step
      approach(index * 12.9898 + step * 78.233, style.particleFlight * u * u)
      val birth = waveRamp(0f, 0.35f * span, t) * (1f - waveRamp(0.75f * span, span, t))
      return light * style.gatherDots * birth * waveRamp(0f, 0.25f, u) * (1f - waveRamp(0.55f, 1f, u))
    }
    val wave = (frame.radius - g.edge) * speed * style.particleSpread
    val extra = age * drift * style.particleSpread
    val wiggle = sway * sin(age * frequency + phase) * minOf(1f, 4 * age)
    position = if (g.ring) {
      frame.origin + heading * (g.edge + wave + extra) + Offset(-heading.y, heading.x) * wiggle
    } else {
      val along = g.half * column * (1f + 0.22f * frame.travel * speed * style.particleSpread) + wiggle
      val away = (g.edge + wave) * (1f - 0.3f * column * column) + extra
      frame.origin + Offset(along * frame.cosTilt + away * frame.sinTilt, along * frame.sinTilt - away * frame.cosTilt)
    }
    return light * (1f - waveRamp(life * 0.55f, life, age))
  }

  private fun approach(key: Double, distance: Float) {
    val lane = noise(key + 37.719)
    val minRange = style.particleGap + style.particleFlight + if (g.ring) g.edge else 0f
    val range = minRange + max(0f, style.particleReach - minRange) * noise(key + 75.438).toFloat()
    if (g.ring) {
      val angle = 2 * PI * lane
      position = g.center + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * (range - distance)
      return
    }
    val along = (2 * lane - 1).toFloat() * (g.half + 24f)
    val end = g.half - g.edge
    val depth = (if (g.horizontal) g.source.width else g.source.height) / 2
    val inward = Offset(along.coerceIn(-end, end) - along, range)
    val local = Offset(along, -depth - range) + inward * (distance / max(1f, inward.getDistance()))
    position = g.center + if (g.horizontal) Offset(-local.y, local.x) else local
  }
}

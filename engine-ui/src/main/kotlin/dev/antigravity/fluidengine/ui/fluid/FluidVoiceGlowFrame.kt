package dev.antigravity.fluidengine.ui.fluid

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Un solo insieme di misure per AGSL e Canvas. Coordinate in dp, ordinate positive verso
 * l'alto dal fondo. Si riempiono gli stessi buffer a ogni disegno, anche quando cambia la taglia.
 */
internal class VoiceGlowFrame {
  val host = FloatArray(4)       // larghezza, altezza, raggio, pixel
  val beam = FloatArray(4)       // centro, quota, raggi della maschera
  val bloom = FloatArray(4)      // raggi, ammorbidimento, tema scuro
  val opacity = FloatArray(4)    // luce interna, filo, diffusione, presenza
  val spot = FloatArray(4)       // raggi del riflesso e del centro bianco
  val band = FloatArray(4)       // apice, base, spessore, intensità
  val profile = FloatArray(4)    // esponente, apertura, asimmetria, raccolta
  val hook = FloatArray(4)       // rialzo, punto di partenza, curva, eccedenza
  val fringe = FloatArray(4)     // separazione x/y, scala, passo retino
  val warp = FloatArray(4)       // spostamento, fase x/y, sfumatura degli angoli
  val lobes = FloatArray(7 * 4)  // centro x/y e raggi della luce interna
  val radii = FloatArray(7 * 4)  // raggi del filo e del bagliore
  val ink = FloatArray(11 * 4)   // RGBA dei sette lobi e della cresta
  var canvasStroke = 0f
    private set
  var depth = 0f
    private set

  inline fun uniforms(put: (String, FloatArray) -> Unit) {
    put("host", host)
    put("beam", beam)
    put("bloom", bloom)
    put("opacity", opacity)
    put("spot", spot)
    put("band", band)
    put("profile", profile)
    put("hook", hook)
    put("fringe", fringe)
    put("warp", warp)
    put("lobes", lobes)
    put("radii", radii)
    put("ink", ink)
  }

  /** [radius] in dp: di serie quello dello stile; il pennello passa quello della sagoma, senza un nuovo stile. */
  fun update(s: VoiceGlowSpec, m: VoiceGlowMotion, width: Float, height: Float, density: Float, radius: Float = s.radius) {
    val r = radius.coerceIn(0f, min(width, height) * .5f)
    host.set4(width, height, r, 1f / density)
    val g = m.gather
    val scale = s.scale
    val w = (.85f + s.spread * m.energy) * (1f + .3f * m.stretch)
    val h = .5f + s.reach * m.energy
    val lift = s.bend * m.energy
    val run = min(width * .405f, s.span * .5f * w)
    val center = width * .5f + run * m.offset
    val arc = corner(center, 42f * scale * w) * g
    val rx = s.rangeX * w * (1f - .45f * g)
    val ry = s.rangeY * h
    beam.set4(center, arc, 170f * rx, 64f * ry + lift)
    bloom.set4(200f * rx, 130f * ry + lift, scale * (if (s.pill) 9.5f else 10f), if (s.dark) 1f else 0f)
    val value = .15f + .85f * m.energy
    val alpha = value * if (s.mono) .6f else 1f
    opacity.set4(
      alpha * (if (s.dark) .47f else .85f) * (if (s.pill) .85f else 1f),
      min(1f, alpha * (if (s.dark) 1.16f else 1.2f) * (if (s.pill) 1.2f else 1f)) * s.strokeGain,
      alpha * (if (s.dark) .89f else .5f),
      m.presence * s.strength * (if (s.idle == 0f) voiceEase(m.energy * 40f) else 1f),
    )
    // Canvas compone ogni lobo già attenuato anziché l'intera corona in una passata.
    canvasStroke = opacity[1] * when {
      s.mobile -> 1.05f
      s.dark -> 1f
      s.pill -> .78f
      else -> 1f - .22f * voiceEase(m.energy)
    }
    val core = scale * if (s.pill) .25f else 1f
    spot.set4((if (s.dark) 30f else 40f) * core * w, 30f * core * h, 148.8f * scale * w, 86.8f * scale * h + lift)
    val peak = min(.82f * height * min(1f, scale), beam[3] * s.bandPosition)
    val intensity = if (s.bend == 0f) 0f else min(1f, .6f * s.bandStrength * m.energy)
    band.set4(peak, s.bandOffset, 14f * s.bandWidth * (1f + .35f * m.level), intensity * if (s.dark) .42f else .4f)
    profile.set4(s.bandCurve, s.bandSpread, if (s.dither) 0f else .12f, g)
    val tail = (1f - voiceEase(g * 4f)) * if (s.pill) 0f else if (s.mobile) .62f else .59f
    hook.set4(tail, if (!s.mobile) .67f else if (s.dither) .21f else .42f, if (s.mobile) 2.7f else 2.4f,
      if (s.pill) 0f else (if (s.mobile) 22f else 15f) * scale)
    val split = .89f * (.35f + .65f * m.level)
    val pitch = if (s.dither) max(1f, 3.2f * sqrt(scale) * (if (s.pill || s.mobile) 1f else .85f)) else 0f
    fringe.set4(4f * split * scale, (4f + 12f * split) * scale, scale, pitch)
    if (s.dither) {
      // Il retino usa il campo di luce prima della sfocatura e non ha distorsione.
      warp.set4(min(1f, 1.15f * value), if (s.mobile) 1.32f else 0f, s.fade, .85f * intensity)
    } else {
      warp.set4((if (s.pill) .45f else .62f) * 120f * scale * value * m.warp,
        m.driftX * 8f * scale, m.driftY * 4f * scale, 28f * scale)
    }

    var highest = 0f
    for (i in 0..6) {
      val pair = (i + 1) / 2
      val side = if (i % 2 == 0) pair else -pair
      val t = m.phase + side / 7f
      val dx = (t - floor(t + .5f)) * s.span
      val x = center + dx * (1f - .6f * g) * w
      val y = corner(x, 30f * scale * w) * g
      val edge = dx / (s.span * .5f + 4f)
      val energy = m.bands[if (pair == 3) 1 else pair]
      // La coda residua dell'inviluppo si spegne negli ultimi punti del giro. Neppure
      // una capsula con flusso personalizzato può accendere un pixel sul lato opposto.
      val falloff = (1f - edge * edge) * voiceEase((.5f - abs(dx) / s.span) * 50f)
      val amp = h * (.6f + .7f * energy) * falloff
      val a = widths[pair] * s.glowX
      val b = heights[pair] * s.glowY
      val inner = if (s.pill) .855f else .9f
      val stroke = if (s.pill) 1.25f else 1f
      val diffuse = if (s.pill) 1.05f else 1f
      val rise = if (s.dither) { if (s.mobile) .3f else if (s.pill) .788f else .35f } else if (s.pill) 2.25f else 1f
      lobes.set4(x, y, (a * inner).roundToInt() * w * s.fade, (b * inner).roundToInt() * amp * s.fade, i * 4)
      radii.set4((a * stroke).roundToInt() * w * s.fade, (b * stroke).roundToInt() * amp * s.fade,
        (a * 1.15f * diffuse).roundToInt() * w * (s.fade + .02f),
        (b * 1.5f * diffuse * rise).roundToInt() * amp * (s.fade + .02f), i * 4)
      highest = max(highest, y + max(lobes[i * 4 + 3], radii[i * 4 + 3] + 3f * bloom[2]))
    }
    // Si disegna solo la fascia illuminata, anche per un contenuto a schermo intero.
    depth = min(height, max(highest, peak * (1f + tail) - band[1] + r * g + band[2] * 2f + fringe[1]) + 2f)
    filter(s, m.hue(s))
  }

  fun corner(x: Float, inset: Float = 0f): Float {
    val r = host[2]
    val side = min(x, host[0] - x)
    // La cresta aderisce all'arco esatto. La maschera e i lobi, estesi, lo
    // incontrano gradualmente: la tangente verticale darebbe un salto al bordo.
    if (inset > 0f && r > 0f) return r * voiceEase((inset - side + 1.3f * r) / (1.9f * r))
    val d = (r - side).coerceIn(0f, r)
    return r - sqrt(max(0f, r * r - d * d))
  }

  /** Quota della cresta per il tracciato Canvas e per i campioni di parità. */
  fun ridge(x: Float): Float {
    val dx = x - beam[0]
    val sigma = profile[1] * (1f + if (dx < 0f) -profile[2] else profile[2])
    val end = exp(-(1f / sigma).pow(profile[0]))
    val bell = max(0f, (exp(-(abs(dx) / (beam[2] * sigma)).pow(profile[0])) - end) / (1f - end))
    val edge = (if (dx < 0f) beam[0] else host[0] - beam[0]) + hook[3]
    val u = ((abs(dx) / max(.001f, edge) - hook[1]) / (1f - hook[1])).coerceIn(0f, 1f)
    return band[0] * (bell + hook[0] * u.pow(hook[2])) - band[1] + corner(x) * profile[3]
  }

  // Rotazione CSS sull'asse della luminanza, poi luminosità e saturazione in sRGB.
  private fun filter(s: VoiceGlowSpec, degrees: Float) {
    val angle = degrees * PI / 180.0
    val c = cos(angle).toFloat()
    val k = sin(angle).toFloat()
    for (i in s.tones.indices) {
      val argb = s.tones[i]
      val r = (argb shr 16 and 255) / 255f
      val g = (argb shr 8 and 255) / 255f
      val b = (argb and 255) / 255f
      val y = .213f * r + .715f * g + .072f * b
      val a = y + c * (r - y) + k * (b - y)
      val v = y + c * (g - y) + k * (.143f * r + .14f * g - .283f * b)
      val z = y + c * (b - y) + k * (y - r)
      val grey = .213f * a + .715f * v + .072f * z
      fun tone(channel: Float) = ((grey + s.saturation * (channel - grey)) * s.brightness).coerceIn(0f, 1f)
      ink.set4(tone(a), tone(v), tone(z), (argb ushr 24) / 255f, i * 4)
    }
  }

  private companion object {
    val widths = intArrayOf(74, 54, 48, 42)
    val heights = intArrayOf(46, 40, 32, 26)
  }
}

private fun FloatArray.set4(a: Float, b: Float, c: Float, d: Float, at: Int = 0) {
  this[at] = a
  this[at + 1] = b
  this[at + 2] = c
  this[at + 3] = d
}

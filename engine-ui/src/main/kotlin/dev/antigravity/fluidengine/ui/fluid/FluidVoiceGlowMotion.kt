// Comportamento e misure da Voice Glow di Libraries.dev (packages/voice-glow 0.5.0, commit 5dce6211 e 9194b0e2, stesso
// albero), Copyright (c) 2026 Jakub Antalik, licenza MIT: testo e note in LICENSES/LibrariesDev-VoiceGlow.md.
package dev.antigravity.fluidengine.ui.fluid

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal fun voiceEase(value: Float): Float {
  val x = value.coerceIn(0f, 1f)
  return x * x * (3f - 2f * x)
}

/** La curva che rallenta alla fine: cubica, come un ease-out CSS. */
internal fun voiceEaseOut(value: Float): Float {
  val x = 1f - value.coerceIn(0f, 1f)
  return 1f - x * x * x
}

private fun cbrt(value: Float): Float = Math.cbrt(value.coerceIn(0f, 1f).toDouble()).toFloat()

/**
 * Orologio locale in secondi. Nessun tempo di parete, neppure per il colore. Cambiare direzione
 * riprende dalla posa in corso. Il ciclo di vita, la pausa e la scala competono a chi dà i passi.
 */
internal class VoiceGlowMotion {
  private var time = 0.0
  private var entrance = 0f
  private var gathering = 0f
  private var travel = 0.0
  private var turn = 0.0
  // Il fascio di FluidVoiceGlowSweep: la curva che rallenta alla fine e l'ampiezza del viaggio.
  private var easeOut = false
  private var falling = false
  private var reach = 1f
  val bands = FloatArray(3)
  var level = 0f
    private set
  var energy = 0f
    private set
  var warp = 1f
    private set
  var still = false
    private set
  val presence get() = voiceEase(entrance)
  // Col fascio del prototipo la curva rallenta alla fine in entrambi i versi: all'andata 1 − (1 − x)³, al ritorno x³
  // con x che scende nel tempo. Al cambio di verso x si rimappa, così la posa non salta.
  val gather get() = when {
    !easeOut -> voiceEase(gathering)
    falling -> gathering * gathering * gathering
    else -> voiceEaseOut(gathering)
  }
  val offset get() = if (still) 0f else sin(travel).toFloat() * gather * reach
  val stretch get() = if (still) 0f else abs(cos(travel)).toFloat() * gather
  val phase get() = turn.toFloat()
  val settled get() = entrance == 1f && gathering == 0f && level < .0005f && bands.all { it < .001f }
  val driftX get() = sin(time * .9).toFloat()
  val driftY get() = sin(time * .6 + 1.3).toFloat()

  fun hue(s: VoiceGlowSpec): Float {
    val base = if (s.dark) 0f else 5f
    if (s.mono || s.style.staticColors || still) return base
    return base - (if (s.dark) 24f else 40f) * cos(2 * PI * time / (if (s.dark) 12.0 else 8.5)).toFloat()
  }

  fun step(
    seconds: Double,
    input: Float,
    s: VoiceGlowSpec,
    active: Boolean = true,
    processing: Boolean = false,
    reduced: Boolean = false,
  ) {
    still = reduced
    val dt = if (reduced) 0.0 else seconds.coerceIn(0.0, .05)
    time += dt
    entrance = when {
      reduced -> if (active) 1f else 0f
      active -> min(1f, entrance + (dt / .6).toFloat())
      else -> max(0f, entrance - (dt / .5).toFloat())
    }
    val raw = if (active && !processing) input.voiceValue(0f).coerceIn(0f, 1f) * s.gain else 0f
    val attack = response(dt, s.style.attackMillis * .001)
    val release = response(dt, s.style.releaseMillis * .001)
    val bandRelease = response(dt, s.style.releaseMillis * .00115)
    level = follow(level, shape(raw, s.gate), attack, release)
    for (i in bands.indices) {
      val weight = when (i) {
        0 -> 1f
        1 -> .72f + if (reduced) 0f else .28f * sin(9.1 * time).toFloat()
        else -> .6f + if (reduced) 0f else .4f * sin(13.7 * time + 2).toFloat()
      }
      bands[i] = follow(bands[i], shape(raw * weight, s.gate * .6f), attack, bandRelease)
    }

    // Regia propria sul contratto pubblico VoiceMotion. Un secondo da un estremo all'altro,
    // partenza al centro. Senza azzerare la fase se l'app interrompe e riprende la raccolta.
    easeOut = s.sweep != null
    reach = s.travel
    val down = !processing
    if (easeOut && down != falling) {
      val shown = gather
      falling = down
      gathering = if (falling) cbrt(shown) else 1f - cbrt(1f - shown)
    }
    gathering = when {
      reduced -> if (processing) 1f else 0f
      processing -> min(1f, gathering + (dt / s.gatherSeconds).toFloat())
      else -> max(0f, gathering - (dt / s.gatherSeconds).toFloat())
    }
    val g = gather
    travel = when {
      g == 0f || reduced -> 0.0
      // Il prototipo: il tempo del fascio corre a velocità piena da quando parte la raccolta.
      s.sweep != null -> (travel + 2 * PI * dt / s.cycleSeconds) % (2 * PI)
      else -> (travel + PI * dt * g) % (2 * PI)
    }
    val breath = .5f + if (reduced) 0f else .5f * sin(2 * PI * time / 5.2).toFloat()
    energy = max(level + (1f - level) * s.idle * breath, s.held * voiceEase((g - .25f) / .75f))
    if (reduced && s.sweep != null) {
      // D-109: col movimento ridotto una posa fissa e leggibile al livello tenuto, che non dipende dal primo campione.
      level = s.held
      bands.fill(s.held)
      energy = s.held
    }
    if (reduced) {
      turn = 0.0
      warp = 0f
    } else {
      turn += dt * s.flow * energy / s.span
      turn -= floor(turn)
      warp = follow(warp, if (g > .02f) 0f else 1f, response(dt, .35), response(dt, .06))
    }
  }

  private fun response(dt: Double, tau: Double) = if (still) 1f else -Math.expm1(-dt / max(.001, tau)).toFloat()

  private fun follow(current: Float, target: Float, up: Float, down: Float) =
    current + (target - current) * (if (target > current) up else down)

  private fun shape(raw: Float, gate: Float): Float = when {
    raw <= gate -> 0f
    raw >= 1f -> 1f
    else -> ((1.0 - exp(-3.0 * (raw - gate) / (1.0 - gate))) / (1.0 - exp(-3.0))).toFloat()
  }
}

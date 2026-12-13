package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp

/** Proporzioni per un campo largo circa 350 dp, una capsula da 150 × 44 dp o il fondo di uno schermo. */
enum class FluidVoiceGlowPreset { Field, Pill, Mobile }

/** Luce continua oppure celle a retino ordinato. */
enum class FluidVoiceGlowLook { Glow, Dither }

/** Ciascuna palette ha sette tinte per tema. Mono esclude anche la rotazione della tinta. */
enum class FluidVoiceGlowPalette { Colorful, Mono, Ocean, Sunset, Forest, Candy, Ice, Gold }

/**
 * I colori non specificati vengono dalla palette. Le coppie partono dal centro e si allargano
 * verso i lati. [core] e le tre frange definiscono la cresta sopra i lobi.
 * L'alfa di ogni tinta regola il suo contributo. I riflessi neutri della luce continua restano autonomi.
 */
@Immutable
data class FluidVoiceGlowColors(
  val center: Color = Color.Unspecified,
  val left: Color = Color.Unspecified,
  val right: Color = Color.Unspecified,
  val outerLeft: Color = Color.Unspecified,
  val outerRight: Color = Color.Unspecified,
  val farLeft: Color = Color.Unspecified,
  val farRight: Color = Color.Unspecified,
  val core: Color = Color.Unspecified,
  val above: Color = Color.Unspecified,
  val mid: Color = Color.Unspecified,
  val below: Color = Color.Unspecified,
)

/**
 * [sensitivity] moltiplica l'ingresso normalizzato prima di [threshold]. Attacco e rilascio
 * sono costanti di tempo in ms. [idle] regola il respiro nel silenzio, [strength] l'opacità.
 * [scale] moltiplica le misure del preset. [reach] e [spread] regolano crescita e apertura,
 * [flow] la deriva in dp/s (anche negativa) e [bend] il sollevamento in dp prima della scala.
 * I parametri nulli seguono taglia e tema. [cornerRadius] riguarda solo la luce.
 * [sweep] sceglie il moto dell'elaborazione; null tiene quello di sempre.
 */
@Immutable
data class FluidVoiceGlowStyle(
  val preset: FluidVoiceGlowPreset = FluidVoiceGlowPreset.Field,
  val palette: FluidVoiceGlowPalette = FluidVoiceGlowPalette.Colorful,
  val colors: FluidVoiceGlowColors = FluidVoiceGlowColors(),
  val look: FluidVoiceGlowLook = FluidVoiceGlowLook.Glow,
  val cornerRadius: Dp = Dp.Unspecified,
  val sensitivity: Float = 1f,
  val threshold: Float = .015f,
  val attackMillis: Int = 325,
  val releaseMillis: Int = 860,
  val idle: Float = .18f,
  val strength: Float? = null,
  val scale: Float = 1f,
  val reach: Float? = null,
  val spread: Float? = null,
  val flow: Float? = null,
  val bend: Float? = null,
  val staticColors: Boolean = false,
  val sweep: FluidVoiceGlowSweep? = null,
) {
  /** Il costruttore senza [sweep], quello della 3.1.3: mantenuto per la compatibilità binaria. */
  @Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    preset: FluidVoiceGlowPreset = FluidVoiceGlowPreset.Field,
    palette: FluidVoiceGlowPalette = FluidVoiceGlowPalette.Colorful,
    colors: FluidVoiceGlowColors = FluidVoiceGlowColors(),
    look: FluidVoiceGlowLook = FluidVoiceGlowLook.Glow,
    cornerRadius: Dp = Dp.Unspecified,
    sensitivity: Float = 1f,
    threshold: Float = .015f,
    attackMillis: Int = 325,
    releaseMillis: Int = 860,
    idle: Float = .18f,
    strength: Float? = null,
    scale: Float = 1f,
    reach: Float? = null,
    spread: Float? = null,
    flow: Float? = null,
    bend: Float? = null,
    staticColors: Boolean = false,
  ) : this(
    preset, palette, colors, look, cornerRadius, sensitivity, threshold, attackMillis, releaseMillis, idle, strength,
    scale, reach, spread, flow, bend, staticColors, sweep = null,
  )

  /** Il `copy` senza [sweep], quello della 3.1.3: tiene il fascio di adesso. Mantenuto per la compatibilità binaria. */
  @Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(
    preset: FluidVoiceGlowPreset = this.preset,
    palette: FluidVoiceGlowPalette = this.palette,
    colors: FluidVoiceGlowColors = this.colors,
    look: FluidVoiceGlowLook = this.look,
    cornerRadius: Dp = this.cornerRadius,
    sensitivity: Float = this.sensitivity,
    threshold: Float = this.threshold,
    attackMillis: Int = this.attackMillis,
    releaseMillis: Int = this.releaseMillis,
    idle: Float = this.idle,
    strength: Float? = this.strength,
    scale: Float = this.scale,
    reach: Float? = this.reach,
    spread: Float? = this.spread,
    flow: Float? = this.flow,
    bend: Float? = this.bend,
    staticColors: Boolean = this.staticColors,
  ): FluidVoiceGlowStyle = FluidVoiceGlowStyle(
    preset, palette, colors, look, cornerRadius, sensitivity, threshold, attackMillis, releaseMillis, idle, strength,
    scale, reach, spread, flow, bend, staticColors, sweep,
  )
}

/**
 * K-12 · Il fascio dell'elaborazione sul contratto `motion` dell'originale, come l'ha scritto il prototipo della Fluid
 * Keyboard (D-109, T14.2). I colori si raccolgono in un fascio stretto in [gatherMillis], con una curva che rallenta
 * alla fine; poi il fascio va da un lato all'altro, un giro completo in [cycleMillis], con lo scostamento
 * `travel × sin(tempo)` e l'allungamento che vale 1 al centro e 0 ai lati. Intanto tiene il livello [heldLevel]; finita
 * l'elaborazione torna al livello vero con la stessa curva, che anche al ritorno rallenta alla fine. Con il movimento
 * ridotto la luce resta ferma al centro al livello [heldLevel], qualunque sia il livello letto; in elaborazione è un
 * fascio stretto, fermo. Senza questo stile [FluidVoiceGlow] tiene la propria regia: 600 ms, un giro in 2 s, livello 0,78.
 */
@Immutable
data class FluidVoiceGlowSweep(
  val gatherMillis: Int = 450,
  val cycleMillis: Int = 1800,
  val travel: Float = .78f,
  val heldLevel: Float = .62f,
)

internal fun Float?.voiceValue(default: Float): Float = if (this != null && isFinite()) this else default

// Tarature pubbliche di voice-glow 0.5.0. Fonte e licenza in LICENSES/LibrariesDev-VoiceGlow.md.
// Le lunghezze restano in dp fino al disegno. La scala entra una sola volta.
internal class VoiceGlowSpec(val style: FluidVoiceGlowStyle, val dark: Boolean) {
  val pill = style.preset == FluidVoiceGlowPreset.Pill
  val mobile = style.preset == FluidVoiceGlowPreset.Mobile
  val dither = style.look == FluidVoiceGlowLook.Dither
  val radius = style.cornerRadius.value.let { radius ->
    if (!radius.isNaN()) radius else if (pill) Float.POSITIVE_INFINITY else if (mobile) 0f else FluidRadius.Group.value
  }
  val mono = style.palette == FluidVoiceGlowPalette.Mono
  val gain = style.sensitivity.voiceValue(1f).coerceIn(0f, 100f)
  val gate = style.threshold.voiceValue(.015f).coerceIn(0f, .95f)
  val idle = style.idle.voiceValue(.18f).coerceIn(0f, 1f)
  val strength = style.strength.voiceValue(if (dark || mobile) 1f else .8f).coerceIn(0f, 1f)
  private fun bySize(field: Float, capsule: Float, screen: Float) = if (pill) capsule else if (mobile) screen else field
  private fun tuned(continuous: Float, dots: Float) = if (dither) dots else continuous
  val scale = style.scale.voiceValue(1f).coerceIn(.05f, 5f) * bySize(tuned(1f, .84f), tuned(.45f, .378f), tuned(1.25f, 1f))
  val reach = style.reach.voiceValue(bySize(if (dark) 1.2f else 1.8f, 1.35f, 3f)).coerceIn(0f, 8f)
  val spread = style.spread.voiceValue(
    bySize(if (dark) tuned(1.05f, 1.4f) else tuned(.8f, 1.067f), tuned(1.1f, 1.467f), tuned(.45f, .9f))
  ).coerceIn(0f, 5f)
  val flow = style.flow.voiceValue(bySize(48f, 0f, tuned(60f, 56f))).coerceIn(-500f, 500f) * scale
  val bend = style.bend.voiceValue(
    bySize(tuned(60f, 58.286f), tuned(23f, 22.343f), tuned(70f, 19f))
  ).coerceIn(0f, 300f) * scale
  val spacing = bySize(.85f, .45f, tuned(1.35f, 1.2f)) * scale
  val span = 252f * spacing
  val rangeX = bySize(.75f, .8f, 1.25f) * scale
  val rangeY = bySize(tuned(1f, .708f), tuned(.7f, .496f), tuned(1.2f, .85f)) * scale
  val glowX = (if (mobile) tuned(1.15f, 1.6f) else tuned(.65f, .678f)) * scale
  val glowY = bySize(1.25f, .95f, tuned(2.1f, 3f)) * scale
  val fade = bySize(tuned(.75f, .74f), tuned(.62f, .61f), tuned(.77f, .59f))
  val bandPosition = tuned(.35f, if (mobile) .5f else .44f)
  val bandOffset = bySize(27f, 16f, 50f) * scale
  val bandCurve = bySize(1.75f, 1.95f, 1.55f)
  val bandSpread = bySize(.87f, .38f, .9f)
  val bandWidth = bySize(tuned(2.15f, 2.195f), tuned(1.85f, 1.889f), tuned(2.4f, 3f)) * scale
  val bandStrength = if (dark) bySize(tuned(1.55f, 1.119f), tuned(1.55f, 1.119f), tuned(1.8f, 1.05f))
    else bySize(tuned(1.7f, 1.228f), tuned(2f, 1.444f), tuned(1.7f, 1.05f))
  // Prima si limita l'opacità del tratto. Poi il guadagno recupera la luce persa
  // nella diffusione. La maschera per pixel limita il prodotto finale, anche sui lati.
  val strokeGain = if (dark) bySize(1.035f, 1.11f, 1.035f) else bySize(1.13f, 1.47f, .9f)
  val brightness = if (dark) bySize(1.15f, 1.35f, 1.2f) else .95f
  val saturation = if (dark) bySize(1.2f, 1.5f, 1.5f) else 1.6f
  val tones = voiceGlowTones(style, dark)
  val sweep = style.sweep
  val gatherSeconds = sweep?.gatherMillis?.let { it.coerceIn(1, 60_000) * .001 } ?: .6
  val cycleSeconds = sweep?.cycleMillis?.let { it.coerceIn(100, 600_000) * .001 } ?: 2.0
  val travel = sweep?.travel.voiceValue(1f).coerceIn(0f, 1f)
  val held = sweep?.heldLevel.voiceValue(.78f).coerceIn(0f, 1f)
}

private fun voiceGlowTones(style: FluidVoiceGlowStyle, dark: Boolean): IntArray {
  val base = when (style.palette) {
    FluidVoiceGlowPalette.Colorful -> if (dark) intArrayOf(0xff4678, 0x3cbeff, 0xaf46ff, 0x3cdc82, 0xff9628, 0x5a64ff, 0x28c8be)
      else intArrayOf(0xffc915, 0x7ec4ff, 0xb428e6, 0xeb64a0, 0xffb07a, 0x9aa0ff, 0x7fd9ee)
    FluidVoiceGlowPalette.Mono -> if (dark) intArrayOf(0xd7d7d7, 0xb4b4b4, 0xbebebe, 0xa0a0a0, 0xaaaaaa, 0x969696, 0x9b9b9b)
      else intArrayOf(0x3c3c3c, 0x5a5a5a, 0x555555, 0x6e6e6e, 0x696969, 0x7d7d7d, 0x787878)
    FluidVoiceGlowPalette.Ocean -> if (dark) intArrayOf(0x508cff, 0x28c8e6, 0x785aff, 0x1eaad2, 0xa050f0, 0x3c6eff, 0x28beb4)
      else intArrayOf(0x2864f0, 0x14a0c8, 0x5a3ce6, 0x1482b4, 0x8232dc, 0x2850e6, 0x149696)
    FluidVoiceGlowPalette.Sunset -> if (dark) intArrayOf(0xff6e3c, 0xffb428, 0xff3c5a, 0xffd250, 0xf0468c, 0xff8c32, 0xe6326e)
      else intArrayOf(0xeb501e, 0xe6960a, 0xe61e46, 0xe1af1e, 0xd7286e, 0xeb6e14, 0xcd1e5a)
    FluidVoiceGlowPalette.Forest -> if (dark) intArrayOf(0x46dc78, 0x28c8b4, 0x8ce650, 0x1eaa8c, 0xbeeb46, 0x32be6e, 0x1e9678)
      else intArrayOf(0x1eaa50, 0x149682, 0x5ab41e, 0x148264, 0x82b414, 0x1e9650, 0x14785a)
    FluidVoiceGlowPalette.Candy -> if (dark) intArrayOf(0xff5aaa, 0xff78dc, 0xd250ff, 0xff96be, 0xb46eff, 0xff468c, 0xe664f0)
      else intArrayOf(0xeb288c, 0xe646be, 0xb428e6, 0xeb64a0, 0x9646e6, 0xe61e6e, 0xc83cd2)
    FluidVoiceGlowPalette.Ice -> if (dark) intArrayOf(0x96e6ff, 0x5ac8ff, 0xbef0ff, 0x78beff, 0xa0dcfa, 0x50aaff, 0xc8ebff)
      else intArrayOf(0x1ea0dc, 0x1482d2, 0x3cb4e6, 0x2878dc, 0x32a0dc, 0x146edc, 0x46aae6)
    FluidVoiceGlowPalette.Gold -> if (dark) intArrayOf(0xffc846, 0xffaa28, 0xffdc6e, 0xf0961e, 0xffeb8c, 0xe6a028, 0xfad25a)
      else intArrayOf(0xc88c0a, 0xbe7800, 0xd2a01e, 0xb46e00, 0xcdaa28, 0xaf7305, 0xc39614)
  }
  val rim = if (dark) intArrayOf(0xffffff, 0xff4650, 0x5aff96, 0x508cff)
    else intArrayOf(0xc58bff, 0xff7ab6, 0x7ec4ff, 0x2dffab)
  val custom = with(style.colors) { arrayOf(center, left, right, outerLeft, outerRight, farLeft, farRight, core, above, mid, below) }
  return IntArray(11) { i ->
    if (custom[i].isSpecified) custom[i].toArgb()
    else 0xff000000.toInt() or (if (i < 7) base[i] else rim[i - 7])
  }
}

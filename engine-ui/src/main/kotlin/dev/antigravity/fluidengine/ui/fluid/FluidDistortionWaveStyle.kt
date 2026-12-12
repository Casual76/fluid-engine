// Parametri di Distortion Waves, Jakub Antalik (MIT). Vedi LICENSES/LibrariesDev-DistortionWaves.md.
package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp

/** La verticale sale da un tasto, l'orizzontale parte da sinistra, la radiale tiene nitida l'origine. */
enum class FluidDistortionWaveType { Vertical, Horizontal, Radial }

/** Auto legge il tono della superficie del tema. Per una foto o una scheda con fondo proprio usare Light o Dark. */
enum class FluidDistortionWaveAppearance { Auto, Light, Dark }

/** Anello di colori e frange davanti e dietro la cresta. Interpolazione in Oklab, anche fra ultimo e primo. */
@Immutable
class FluidDistortionWavePalette private constructor(
  private val dark: FloatArray,
  private val light: FloatArray,
) {
  internal fun colors(onLight: Boolean) = if (onLight) light else dark
  internal val count get() = dark.size / 3 - 2

  companion object {
    private fun pack(colors: List<Color>): FloatArray {
      require(colors.size in 3..11 && colors.all { it.isSpecified })
      val values = FloatArray(colors.size * 3)
      colors.forEachIndexed { index, color ->
        val lab = color.convert(ColorSpaces.Oklab)
        values[index * 3] = lab.red
        values[index * 3 + 1] = lab.green
        values[index * 3 + 2] = lab.blue
      }
      return values
    }

    private fun preset(vararg rgb: Int): FluidDistortionWavePalette {
      val pair = rgb.map { Color(it or 0xff000000.toInt()) }.chunked(9)
      return FluidDistortionWavePalette(pack(pair.first()), pack(pair.last()))
    }

    val Colorful = preset(
      0xffc915, 0x7ec4ff, 0xb428e6, 0xeb64a0, 0xffb07a, 0x9aa0ff, 0x7fd9ee, 0xff7ab6, 0x5abeff,
      0xffba00, 0x46a0ff, 0xb428e6, 0xeb5a96, 0xff8c50, 0x786eff, 0x28bedc, 0xeb5a96, 0x46a0ff,
    )
    val Green = preset(
      0x35ba00, 0x8ceb5a, 0x00c46e, 0xbefa82, 0x28a03c, 0x6ee1a0, 0x5ad228, 0xc4ff78, 0x009646,
      0x35ba00, 0x28a03c, 0x00c46e, 0x5ad228, 0x009646, 0x3cc878, 0x46b414, 0x35ba00, 0x009646,
    )
    val Ocean = preset(
      0x2878ff, 0x5ac8ff, 0x1450c8, 0x78e6f0, 0x3c96ff, 0x96b4ff, 0x00b4dc, 0x96e6ff, 0x1e46dc,
      0x2878ff, 0x1450c8, 0x3c96ff, 0x008cdc, 0x1e46dc, 0x5a82ff, 0x00a0e6, 0x3c96ff, 0x1e46dc,
    )
    val Sunset = preset(
      0xff8c3c, 0xff5a78, 0xffc850, 0xf0465a, 0xffaa78, 0xdc5ac8, 0xff7850, 0xffdc78, 0xc83ca0,
      0xff8c3c, 0xff5a78, 0xf09628, 0xf0465a, 0xff7850, 0xdc5ac8, 0xeb643c, 0xff8c3c, 0xc83ca0,
    )
    val Mono = preset(
      0xf0f0f5, 0xc8cdd7, 0xffffff, 0xaaafbe, 0xe1e4eb, 0xbec3cd, 0xf5f5fa, 0xffffff, 0xa0a5b4,
      0x969aa2, 0x787c86, 0xafb2ba, 0x696d76, 0x8c9098, 0xa5a8b0, 0x80848c, 0xafb2ba, 0x646870,
    )

    /** Un colore d'accento con frange più chiare e più scure. */
    fun single(color: Color): FluidDistortionWavePalette {
      require(color.isSpecified)
      fun shades(tint: Float, front: Float) = pack(listOf(
        color, lerp(color, Color.White, tint), color, lerp(color, Color.Black, 0.15f),
        lerp(color, Color.White, front), lerp(color, Color.Black, 0.3f),
      ))
      return FluidDistortionWavePalette(shades(0.25f, 0.45f), shades(0.1f, 0f))
    }

    /** Da uno a nove colori, copiati subito. La trasparenza dipende dall'intensità dello stile. */
    fun custom(colors: List<Color>, ahead: Color, behind: Color): FluidDistortionWavePalette {
      val packed = pack(colors + ahead + behind)
      return FluidDistortionWavePalette(packed, packed)
    }
  }
}

/**
 * Profilo di un'onda, con le tarature distinte della radiale. Le lunghezze sono punti di una superficie
 * 393 × 852, adattati all'area in dp. La durata include coda del bordo, filetto e ultima particella.
 * Costruire col [type] desiderato prima di usare copy per le regolazioni.
 */
@Immutable
data class FluidDistortionWaveStyle(
  val type: FluidDistortionWaveType = FluidDistortionWaveType.Vertical,
  val palette: FluidDistortionWavePalette = if (type.radial) FluidDistortionWavePalette.Green else FluidDistortionWavePalette.Colorful,
  val appearance: FluidDistortionWaveAppearance = FluidDistortionWaveAppearance.Auto,
  val anticipationMillis: Int = if (type.radial) 250 else 500,
  val travelMillis: Int = if (type.radial) 3430 else 2280,
  val returnSpeed: Float = 1.45f,
  val orientation: Float = 0.5f,
  val pull: Float = if (type.radial) 14.4f else 24f,
  val inhale: Float = if (type.radial) 33.6f else 56f,
  val launchGap: Float = 0f,
  val gatherGlow: Float = if (type.radial) 0f else 0.33f,
  val amplitude: Float = if (type.radial) 20.4f else 34f,
  val lensWidth: Float = if (type.radial) 90f else 150f,
  val aberration: Float = if (type.radial) 0f else 0.78f,
  val swell: Float = if (type.radial) 13.2f else 22f,
  val blur: Float = if (type.radial) 10.8f else 18f,
  val blurAhead: Float = if (type.radial) 54f else 90f,
  val blurBehind: Float = if (type.radial) 144f else 240f,
  val lead: Float = if (type.radial) 78f else 130f,
  val tail: Float = if (type.radial) 180f else 300f,
  val strength: Float = if (type.radial) 0.6f else 0.92f,
  val rimStrength: Float = if (type.radial) 0.6f else 0.82f,
  val rimWidth: Float = 14f,
  val rimSoftness: Float = if (type.radial) 205.8f else 343f,
  val rimUnevenness: Float = 1f,
  val rimPulse: Float = 0.6f,
  val lingerMillis: Int = -350,
  val rimFadeMillis: Int = if (type.radial) 2510 else 3030,
  val hairlineWidth: Float = 1.5f,
  val hairlineOpacity: Float = 0.9f,
  val hairlineWhite: Float = 0.95f,
  val hairlineLingerMillis: Int = if (type.radial) 960 else 470,
  val hairlineFadeMillis: Int = 3000,
  val particleCount: Int = if (type.radial) 89 else 64,
  val particleLifeMillis: Int = if (type.radial) 3930 else 2190,
  val particleSize: Float = 1.8f,
  val particleSpread: Float = if (type.radial) 0.64f else 1f,
  val particleReach: Float = if (type.radial) 90f else 150f,
  val particleFlight: Float = if (type.radial) 18f else 30f,
  val particleGap: Float = if (type.radial) 11f else 24f,
  val gatherDots: Float = if (type.radial) 0f else 1f,
) {
  init {
    require(returnSpeed in 0.05f..20f && particleCount in 0..256 && blur in 0f..64f)
    require(anticipationMillis in 0..60000 && lingerMillis in -60000..60000 && hairlineLingerMillis in 0..60000)
    require(travelMillis in 1..60000 && particleLifeMillis in 1..60000 && rimFadeMillis in 1..60000 && hairlineFadeMillis in 1..60000)
    require(listOf(orientation, gatherGlow, strength, rimStrength, rimPulse, hairlineOpacity, hairlineWhite,
      particleSpread, gatherDots).all { it in 0f..1f })
    require(listOf(pull, inhale, launchGap, amplitude, swell, rimWidth, hairlineWidth, particleSize, particleReach,
      particleFlight, particleGap).all { it in 0f..4096f })
    require(listOf(lensWidth, blurAhead, blurBehind, lead, tail, rimSoftness).all { it in 0.01f..4096f })
    require(aberration in 0f..4f && rimUnevenness in 0f..4f)
  }

  val durationMillis: Int get() = anticipationMillis + maxOf(
    (travelMillis * 0.6f).toInt().coerceAtLeast(1), lingerMillis + rimFadeMillis,
    lingerMillis + hairlineLingerMillis + hairlineFadeMillis, particleLifeMillis,
  )
}

internal val FluidDistortionWaveType.radial get() = this == FluidDistortionWaveType.Radial

package dev.antigravity.fluidglass.world

import androidx.compose.runtime.Immutable
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.PI

/** Un riquadro in dp della sabbia. */
@Immutable
data class SandBox(val left: Float, val top: Float, val width: Float, val height: Float)

/** Una riga del titolo: contorno a 1000 unita' per em, inizio, linea di base e corpo in dp. */
internal class TitleLine(val path: String, val x: Float, val baseline: Float, val size: Float)

/**
 * Dove stanno le cose scavate nella sabbia. E' `misure()` di `app.js`: chi costruisce un passo prende da qui pista, cifre e duna, cosi'
 * il vetro cade dove la sabbia lo aspetta.
 *
 * Tutto e' in **dp della sabbia**: pixel divisi per [pxPerDp]. Sul tablet in piedi un dp della sabbia ne vale 1,3 (design 7).
 */
@Immutable
class SandLayout internal constructor(widthPx: Int, heightPx: Int, density: Float, val largeText: Boolean) {
  private val upright = heightPx > widthPx && widthPx / density >= 600f
  val pxPerDp: Float = if (upright) density * 1.3f else density
  val width: Float = widthPx / pxPerDp
  val height: Float = heightPx / pxPerDp
  /** Il tablet sdraiato: titolo su una riga, luoghi affiancati. */
  val landscape: Boolean = widthPx > heightPx && width >= 600f

  /** Il margine della griglia unica. */
  val margin: Float = if (landscape) 56f else 24f
  private val zoom = if (landscape) 1f else min(width / 360f, 1.5f)
  private val phrase = (if (landscape) 56f else 44f).let { if (largeText) 38f + (it - 30f) * 62f / 70f else it }
  private val phraseY = if (landscape) height - 58f else height - (if (largeText) 124f else 46f)

  /** La pista del sole: centro e semiassi. */
  val orbitX = if (landscape) width * .53f else width / 2f
  val orbitY = if (landscape) height * .48f else height * .425f
  val orbitA = if (landscape) height * .50f else min(width / 2f - 46f * zoom, height * .30f)
  val orbitB = if (landscape) height * .375f else height * .245f
  val sunRadius = if (landscape) 48f else 33f * zoom

  /** L'angolo del sole a quell'ora: mezzogiorno in alto, un giro al giorno. */
  fun sunAngle(hour: Float): Float = ((hour - 12f) / 24f * 2f * PI - PI / 2f).toFloat()

  internal val clockScale = if (landscape) height / 753f * 1.52f else .68f * min(width / 360f, height / 780f * 1.2f)
  internal val clockGap = if (landscape) 14f else 12f
  /** Le cifre si scostano dal sole che passa di lato, cosi' non si toccano mai. */
  internal fun clockX(hour: Float): Float = orbitX - (if (landscape) 0f else 14f * zoom * cos(sunAngle(hour)))

  /** La duna: altezza media, ampiezza, frequenza, fase. Il confine e' `y = media + ampiezza * sin(x * frequenza + fase)`. */
  val dune: FloatArray = if (landscape) floatArrayOf(height * .55f, height * .10f, .0052f, 2.4f) else floatArrayOf(height * .50f, height * .074f, .0125f * 360f / width, 3.1f)

  /** Corpo del titolo, linea di base dell'ultima riga e dove finisce: la goccia del passo 1 sta li'. */
  val titleSize = if (landscape) min((width - 2 * margin) / 4.444f, height * .42f) else (width - 2 * margin) / 2.249f
  val titleBaseline = when {
    landscape -> height * .46f
    width > 480f -> height * .565f
    else -> height * .492f - if (largeText) titleSize * .5f else 0f
  }
  val titleEnd = if (landscape) margin + 4.444f * titleSize else width - margin
  internal val titleBox = SandBox(0f, 0f, width, titleBaseline + if (landscape) height * .2f else 90f)
  internal val titleLines: List<TitleLine> =
    if (landscape) listOf(TitleLine(TitleFluidGlassPath, margin - .04f * titleSize, titleBaseline, titleSize))
    else listOf(
      TitleLine(TitleFluidPath, margin - .04f * titleSize, titleBaseline - titleSize * .90f, titleSize),
      TitleLine(TitleGlassPath, margin - .01f * titleSize, titleBaseline, titleSize),
    )

  /** Sotto le scritte e in alto solchi, grana e luci si abbassano: centro e mezza larghezza della sfumatura. */
  internal val calmBelow = floatArrayOf(phraseY - phrase * 2.25f, 34f)
  internal val calmAbove = floatArrayOf(if (landscape) 96f else 108f, 16f)
  internal val glowX = width * .3f
  internal val glowY = height * .24f
  internal val glowRadius = max(width, height) * 1.05f
  internal val ringScale = if (landscape) 1.2f else 1f

  internal fun sameAs(widthPx: Int, heightPx: Int, density: Float, large: Boolean): Boolean =
    this.widthPx == widthPx && this.heightPx == heightPx && this.density == density && largeText == large
  internal val widthPx: Int = widthPx
  internal val heightPx: Int = heightPx
  private val density: Float = density
}

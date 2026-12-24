package dev.antigravity.fluidglass.world

import androidx.compose.runtime.Immutable
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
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
  /** Una finestra bassa come mezzo telefono. */
  private val low = !landscape && height < 480f
  /** La frase sta sopra la freccia, su tutta la riga: col testo grande, se c'e' altezza. In una finestra bassa le resta accanto. */
  val raised: Boolean = largeText && !low
  private val phrase = (if (landscape) 56f else 44f).let { if (!largeText) it else if (low) 36f else 38f + (it - 30f) * 62f / 70f }
  private val phraseY = if (landscape) height - 58f else height - (if (raised) 124f else 46f)

  // Nelle finestre basse (schermo diviso) pista, cifre e duna si stringono fra i tasti in alto e la frase, contata a stima: la sabbia non legge le scritte.
  // Dove ci stanno gia', i numeri sono quelli della pagina.
  private val roomTop = 110f
  private fun roomBottom(lines: Int) = phraseY - (lines - .24f) * phrase - 6f

  /** La pista del sole: centro e semiassi. */
  val orbitX = if (landscape) width * .53f else width / 2f
  private val room = roomBottom(2) - roomTop
  private val tight = !landscape && sunHits(height * .425f, min(width / 2f - 46f * zoom, height * .30f), height * .245f, 33f * zoom)
  val orbitY = if (landscape) height * .48f else if (tight) roomTop + room / 2f else height * .425f
  val orbitA = if (landscape) height * .50f else if (tight) width / 2f - 46f * zoom else min(width / 2f - 46f * zoom, height * .30f)
  val sunRadius = if (landscape) 48f else if (tight) min(33f * zoom, max(24f, room * .17f)) else 33f * zoom
  val orbitB = if (landscape) height * .375f else if (tight) max(12f, room / 2f - sunRadius) else height * .245f

  /** Se girando il sole toccherebbe indietro, il numero o la frase. */
  private fun sunHits(y: Float, a: Float, b: Float, r: Float): Boolean = y + b + r > roomBottom(2) || (0 until 72).any {
    val t = it * PI.toFloat() / 36f; val sx = width / 2f + cos(t) * a; val sy = y + sin(t) * b; val count = if (largeText) 110f else 62f
    hypot(sx - margin - 28f, sy - 76f) < r + 36f || hypot(max(0f, width - margin - count - sx), max(0f, sy - 88f)) < r + 8f
  }

  /** L'angolo del sole a quell'ora: mezzogiorno in alto, un giro al giorno. */
  fun sunAngle(hour: Float): Float = ((hour - 12f) / 24f * 2f * PI - PI / 2f).toFloat()

  internal val clockScale = if (landscape) height / 753f * 1.52f else min(.68f * min(width / 360f, height / 780f * 1.2f), if (tight) max(.1f, (orbitB - 10f) / 105f) else Float.MAX_VALUE)
  internal val clockGap = if (landscape) 14f else 12f
  /** Le cifre si scostano dal sole che passa di lato, cosi' non si toccano mai. */
  internal fun clockX(hour: Float): Float = orbitX - (if (landscape) 0f else 14f * zoom * cos(sunAngle(hour)))

  /** La duna: altezza media, ampiezza, frequenza, fase. Il confine e' `y = media + ampiezza * sin(x * frequenza + fase)`. */
  val dune: FloatArray = if (landscape) floatArrayOf(height * .55f, height * .10f, .0052f, 2.4f) else {
    val bottom = roomBottom(if (largeText) 3 else 2); val wave = height * .074f
    // Al sole e all'ombra deve starci la targa.
    val small = height * .50f - wave - roomTop < 56f || bottom - height * .50f - wave < 56f
    floatArrayOf(if (small) (roomTop + bottom) / 2f else height * .50f, if (small) min(wave, (bottom - roomTop) * .08f) else wave, .0125f * 360f / width, 3.1f)
  }

  /** Corpo del titolo, linea di base dell'ultima riga e dove finisce: la goccia del passo 1 sta li'. */
  // Nelle finestre basse (schermo diviso) comanda l'altezza: due righe intere sotto le barre, e sotto il titolo il posto per la riga piccola e la frase.
  private val titleLine = if (landscape) height * .46f else if (width > 480f) height * .565f else if (raised) height * .492f else min(height * .492f, phraseY - 193f)
  private val titleLift = if (raised && !landscape && width <= 480f) .5f else 0f
  val titleSize = if (landscape) min((width - 2 * margin) / 4.444f, height * .42f) else min((width - 2 * margin) / 2.249f, (titleLine - 40f) / (1.59f + titleLift))
  val titleBaseline = titleLine - titleSize * titleLift
  val titleEnd = margin + titleSize * if (landscape) 4.444f else 2.249f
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

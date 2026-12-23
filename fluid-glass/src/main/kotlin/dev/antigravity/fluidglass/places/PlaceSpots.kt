package dev.antigravity.fluidglass.places

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntRect
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.guide.ChromePlaces
import kotlin.math.max
import kotlin.math.min

/**
 * Dove stanno le tre gocce del passo 7, i loro nomi e i loro bersagli. Solo geometria: stessa finestra, stessi numeri.
 *
 * Sul telefono e sul tablet sono le misure della pagina: a zig-zag in piedi, in fila da sdraiato. Dove la finestra e' piu' bassa (testo al 200%,
 * schermo diviso, telefono sdraiato) le gocce si stringono fra il tasto Indietro e la frase: non si toccano mai, ne' fra loro ne' con le scritte.
 */
@Immutable
internal class PlaceSpots(private val stage: Stage) {
  /** Il nome sta sotto la goccia (in fila) o di fianco. */
  val below: Boolean
  /** Centro e raggio di ogni goccia, in dp della sabbia: x, y, r. */
  private val circles: List<FloatArray>
  /** Il corpo dei nomi, in dp della sabbia, prima di guardare se ci stanno. */
  private val wanted: Float
  /** Quanto sta sotto la goccia la linea di base del nome: 54 dp nella pagina, o quanto serve al suo corpo. */
  private val drop: Float?

  init {
    val w = stage.width; val h = stage.height; val m = stage.margin
    val bare = stage.copy(insets = IntRect.Zero); val words = wordsTop(stage)
    val back = ChromePlaces(bare).backY + ChromePlaces.Radius
    fun row(left: Float, right: Float, top: Float, bottom: Float, gap: Float, share: Float): List<FloatArray> {
      // Il nome sotto prende poco piu' di mezzo raggio.
      val r = min((right - left - 2 * gap) / 6f, (bottom - top) / (2f + share)).coerceAtLeast(12f); val step = (right - left - 2 * r) / 2f; val y = top + (bottom - top - (2f + share) * r) / 2f + r
      return List(3) { floatArrayOf(left + r + it * step, y, r) }
    }
    if (stage.landscape) {
      val name = Stage.scaledType(40f, stage.density.fontScale); val r = h * .205f; val y = h * .42f
      below = true
      if (y + r + 16f + name + 10f <= words) { circles = List(3) { floatArrayOf(w / 2f + (it - 1) * w * .292f, y, r) }; wanted = name; drop = 54f }
      // Un telefono sdraiato: la frase prende la parte sinistra, le gocce il resto.
      else { circles = row(m + stage.phraseSize * 4.6f, w - m, max(back, 100f) + 4f, h - 24f, 24f, .8f); wanted = circles[0][2] * .5f; drop = null }
    } else {
      val r = min(92f * w / 360f, h * .125f); val top = h * .252f - r; val bottom = h * .690f + r * .94f
      drop = null
      val from = max(top, back); val to = min(bottom, words - 10f); val k = min(1f, (to - from) / (bottom - top))
      if (r * k >= SmallestDrop) {
        below = false; wanted = Stage.scaledType(34f * min(w / 360f, 1.3f), stage.density.fontScale)
        val s = r * k; fun y(at: Float) = from + (at * h - top) * k
        circles = listOf(floatArrayOf(m + s, y(.252f), s), floatArrayOf(w - m - s, y(.474f), s), floatArrayOf(m + s * .94f, y(.690f), s * .94f))
      } else {
        // In mezzo schermo col testo grande c'e' piu' posto sotto la frase che sopra: qui la freccia non c'e'.
        below = true; circles = maxOf(row(m, w - m, back + 8f, words - 10f, 20f, .8f), row(m, w - m, bare.phraseY + 12f, h - 34f, 20f, .8f), compareBy<List<FloatArray>> { it[0][2] }); wanted = circles[0][2] * .5f
      }
    }
  }

  val drops: List<FluidForm.Slab> = circles.map { (x, y, r) -> stage.circle(x, y, r) }
  /** Quanto e' larga la goccia piu' larga, in pixel. */
  val widest: Float = drops.maxOf { it.frame.width }

  /**
   * Il corpo dei nomi in pixel: quello voluto, o quello che ci sta. [widest] e' quanto sarebbe largo il nome piu' lungo a un corpo di un pixel.
   */
  fun nameSize(widest: Float): Float {
    val r = circles.maxOf { it[2] }
    val room = if (below) circles[1][0] - circles[0][0] - 8f else stage.width - 2 * stage.margin - 2 * r - NameGap
    return min(stage.px(wanted), stage.px(room) / widest)
  }

  /** Dove comincia la linea di base del nome [i], largo [width] pixel, col corpo [size]. */
  fun nameAt(i: Int, width: Float, size: Float): Offset {
    val (x, y, r) = circles[i]
    if (below) return Offset(stage.px(x) - width / 2f, stage.px(y + r) + (drop?.let(stage::px) ?: (size * 1.15f)))
    return Offset(if (i == 1) stage.px(x - r - NameGap) - width else stage.px(x + r + NameGap), stage.px(y) + size * .33f)
  }

  /** Il bersaglio: la goccia col suo nome, in pixel. Uno solo, per il dito, per la tastiera e per il lettore di schermo. */
  fun target(i: Int, name: Size, size: Float): Rect {
    val (x, y, r) = circles[i]; val at = nameAt(i, name.width, size); val pad = stage.px(8f)
    val drop = Rect(stage.px(x - r), stage.px(y - r), stage.px(x + r), stage.px(y + r))
    return if (below) Rect(min(drop.left, at.x - pad), drop.top, max(drop.right, at.x + name.width + pad), at.y + size * .3f + pad)
    else Rect(min(drop.left, at.x - pad), drop.top, max(drop.right, at.x + name.width + pad), drop.bottom)
  }

  /** Quale luogo c'e' sotto [point]: prima chi ha la goccia piu' vicina, poi chi ha li' il nome. -1 nessuno. */
  fun at(point: Offset, targets: List<Rect>): Int {
    val near = drops.indices.minBy { distanceTo(drops[it], point.x, point.y) }
    if (distanceTo(drops[near], point.x, point.y) <= 0f) return near
    val named = targets.indices.filter { targets[it].contains(point) }
    return if (named.isNotEmpty()) named.minBy { distanceTo(drops[it], point.x, point.y) } else if (distanceTo(drops[near], point.x, point.y) <= stage.px(8f)) near else -1
  }

  internal companion object {
    /**
     * Dove comincia, dall'alto, il posto della frase: due righe, in dp della sabbia. Le barre di sistema spostano scritte e tasti, non il vetro:
     * si conta sempre la barra dei tre tasti, che alza la frase di 20 dp.
     */
    fun wordsTop(stage: Stage): Float = stage.copy(insets = IntRect.Zero).let { it.phraseY - 20f - 1.74f * it.phraseSize }
    private const val NameGap = 16f
    /** Sotto questo raggio il luogo non si riconosce: meglio in fila. */
    private const val SmallestDrop = 56f
  }
}

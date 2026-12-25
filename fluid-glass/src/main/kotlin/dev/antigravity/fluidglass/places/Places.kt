package dev.antigravity.fluidglass.places

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.GuideMaterial
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.PlaceKeys
import dev.antigravity.fluidglass.contract.PlaceVeil
import dev.antigravity.fluidglass.contract.PlaceView
import dev.antigravity.fluidglass.contract.Stage
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

// I luoghi come li usano i passi 7 e 8 e la fine: i nomi, il luogo dentro un pezzo di vetro, il luogo aperto, il velo sotto le scritte.

/** Come si chiama un luogo dei [PlaceKeys]. */
fun placeName(key: String): Int = when (key) { PlaceKeys[0] -> R.string.place_dune; PlaceKeys[1] -> R.string.place_crater; else -> R.string.place_coast }

/** Il luogo [key] dentro un pezzo di vetro: stesso riquadro, stesso angolo. */
fun placeIn(piece: FluidForm.Slab, key: String, hour: Float, alpha: Float = 1f): PlaceView = placeIn(piece, key, hour, alpha, null)

internal fun placeIn(piece: FluidForm.Slab, key: String, hour: Float, alpha: Float, veil: PlaceVeil?): PlaceView =
  PlaceView(key, hour, Rect(piece.frame.left, piece.frame.top, piece.frame.right, piece.frame.bottom), piece.cornerRadii.topLeft, alpha, veil = veil)

/**
 * Un posto vuoto nell'elenco dei luoghi. La sabbia da' a ogni posto un'immagine, e la rifa' grande quanto la finestra quando il suo luogo
 * cresce: il luogo scelto tiene **sempre l'ultimo**, cosi' fra il passo 7 e l'8 non si rifa' niente. L'ultimo e' anche quello che sta sopra.
 */
internal val NoPlace = PlaceView(PlaceKeys[0], 12f, Rect.Zero, 0f, alpha = 0f)

/** Il luogo a tutto schermo: 85 dp piu' in la' di ogni bordo, cosi' il vetro e' uscito e resta il luogo. E' `w + 170` della pagina. */
internal fun openPlace(stage: Stage) = GuidePose(
  listOf(stage.slab(stage.width / 2f, stage.height / 2f, stage.width + Beyond, stage.height + Beyond, 120f)), GuideMaterial.Place, blend = 0.dp,
)

/**
 * Quanto un luogo e' aperto, per le scritte che ci stanno sopra: 0 una goccia, 1 tutta la finestra. Sul tablet sdraiato si stringono prima i
 * lati, e la frase ha ancora sotto il luogo quando e' largo due terzi: li' il velo dura di piu'.
 */
internal fun openness(stage: Stage, piece: FluidForm.Slab): Float =
  (piece.frame.width / stage.size.width).let { if (stage.landscape) (it - .62f) / .30f else (it - .72f) / .28f }.coerceIn(0f, 1f)

/**
 * Il velo del colore dell'ombra, solo dove passano le scritte: in alto e in basso sul luogo aperto, sotto il comando quando il luogo e'
 * raccolto ([collected] da 0 a 1). In mezzo si passa da uno all'altro senza scalini.
 */
internal fun placeVeil(stage: Stage, piece: FluidForm.Slab, collected: Float = 0f): PlaceVeil? {
  val open = openness(stage, piece)
  if (open <= 0f && collected <= 0f) return null
  val f = piece.frame
  // La frase sale col testo grande e con la barra dei tre tasti: il velo la segue.
  val lifted = stage.height - (if (stage.landscape) 58f else 46f) - stage.phraseY
  val top = stage.px(if (stage.landscape) 250f else 222f) + max(0f, -f.top)
  val bottom = stage.px((if (stage.landscape) 300f else 330f) + lifted) + max(0f, f.bottom - stage.size.height)
  return PlaceVeil(
    top, .88f * open * (1f - collected),
    bottom + (f.height * CollectedVeil - bottom) * collected, .90f * open + (.60f - .90f * open) * collected,
  )
}

/** Quanto spazio c'e' fra due pezzi, in pixel: negativo se si coprono. Il secondo conta come un cerchio. */
internal fun gapBetween(a: FluidForm.Slab, b: FluidForm.Slab): Float = distanceTo(a, b.frame.center.x, b.frame.center.y) - min(b.frame.width, b.frame.height) / 2f

/** Quanto un punto e' lontano dal bordo di un pezzo, in pixel: negativo se e' dentro. */
internal fun distanceTo(piece: FluidForm.Slab, x: Float, y: Float): Float {
  val f = piece.frame; val r = min(piece.cornerRadii.topLeft, min(f.width, f.height) / 2f)
  val dx = abs(x - f.center.x) - (f.width / 2f - r); val dy = abs(y - f.center.y) - (f.height / 2f - r)
  return hypot(max(dx, 0f), max(dy, 0f)) + min(max(dx, dy), 0f) - r
}

private const val Beyond = 170f
/** Quanta parte della goccia raccolta sta sotto il velo: un po' piu' che nella pagina, perche' il comando sta un po' piu' su. */
private const val CollectedVeil = .52f

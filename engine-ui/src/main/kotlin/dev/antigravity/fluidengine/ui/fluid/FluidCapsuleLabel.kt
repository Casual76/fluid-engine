/*
 * L'etichetta dentro una capsula (4.0, R10-A, turno A sul Tab S9 del 29/11).
 *
 * Con C9 i tasti pieni, tinti e rossi sono capsule in ogni taglia. Il margine laterale dell'etichetta era però quello dei
 * rettangoli: 6 dp nel tasto con l'icona sopra e l'etichetta sotto ([FluidButtonLabelPlacement.Below]), dove la riga del
 * testo sta in basso, proprio dove la curva entra di più. Col testo di sistema al 200% «Indicazioni» e «Condividi» nella
 * scheda di un luogo toccavano la curva. Qui il margine si conta dalla curva vera, all'altezza vera della capsula.
 */
package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Quanto la curva di una capsula alta [height] e larga [width] entra dai lati all'altezza di un contenuto alto
 * [contentHeight] centrato in verticale: `r − √(r² − d²)`, con raggio reale `r = min(height, width) / 2` e
 * `d = max(0, contentHeight / 2 − (height / 2 − r))`.
 *
 * - Quando `width >= height` (o non limitata, `Float.POSITIVE_INFINITY`) il raggio è `height / 2` e la fascia diritta
 *   verticale è zero: risultato identico al pixel a prima.
 * - **R40 · FW-28:** quando `height > width` (una capsula stretta che cresce su più righe), il raggio della capsula è
 *   metà della **larghezza**, non metà dell'altezza: senza, il raggio cresceva con le righe finché il margine laterale
 *   strozzava il testo a una lettera per riga.
 *
 * Pura, in qualunque unità.
 */
@JvmOverloads
internal fun capsuleCurveInset(
  height: Float,
  contentHeight: Float,
  width: Float = Float.POSITIVE_INFINITY,
): Float {
  if (height <= 0f || width <= 0f) return 0f
  val r = min(height, width) / 2f
  val straight = height / 2f - r
  val d = (contentHeight / 2f - straight).coerceIn(0f, r)
  return r - sqrt(r * r - d * d)
}

/**
 * Lo spazio fra la riga del testo e la curva della capsula: 2 dp. La riga ha già un po' d'aria sopra e sotto le lettere
 * (la sua altezza è quella della riga, non quella delle lettere), quindi le lettere restano a 4–6 dp dalla curva.
 */
internal val FluidCapsuleCurveClearance: Dp = 2.dp

/**
 * Il margine laterale più piccolo che tiene un contenuto alto [contentHeight] fuori dalla curva di una capsula alta
 * [height]: la curva ([capsuleCurveInset]) più [FluidCapsuleCurveClearance]. Pura.
 */
internal fun capsuleSafePadding(height: Dp, contentHeight: Dp): Dp =
  capsuleCurveInset(height.value, contentHeight.value).dp + FluidCapsuleCurveClearance

/**
 * Quanto stanno le lettere dentro la loro riga, in frazione dell'altezza di riga: la cima delle ascendenti della prima riga
 * sta circa a un quarto dell'altezza di riga sotto la cima della riga (Inter, 17/23 sp e 34/46 sp: 0,24), e cosi' la linea
 * di base dell'ultima dal fondo. Un po' meno, per stare dalla parte sicura. Per [capsuleWrappedPadding].
 */
internal const val FluidCapsuleGlyphInset: Float = 0.2f

/**
 * Il margine laterale che tiene fuori dalla curva le lettere di un'etichetta **su più righe** alta [contentHeight] (righe
 * alte [line]) in una capsula alta [height] e larga [width] (R6, w4 opus 1; R40 · FW-28): la curva all'altezza della cima
 * delle lettere della prima riga e della base dell'ultima ([FluidCapsuleGlyphInset] dentro la riga), più
 * [FluidCapsuleCurveClearance]. Non la riga intera, come per una riga sola ([capsuleSafePadding]): con più righe il testo è
 * alto quasi quanto la capsula, e l'angolo della riga starebbe sempre sul raggio pieno. Pura, in qualunque unità (la
 * distanza in più nella stessa).
 */
@JvmOverloads
internal fun capsuleWrappedPadding(
  height: Float,
  contentHeight: Float,
  line: Float,
  clearance: Float,
  width: Float = Float.POSITIVE_INFINITY,
): Float =
  capsuleCurveInset(height, (contentHeight - 2f * FluidCapsuleGlyphInset * line).coerceAtLeast(0f), width) + clearance

/**
 * L'altezza di una riga di testo dello stile [style]: la sua altezza di riga, o 1,3 volte il corpo se non la dice. Per la
 * stima di [fluidCapsuleLabelPadding] prima della misura.
 */
internal fun Density.fluidTextLine(style: TextStyle): Dp {
  val line = when {
    style.lineHeight.isSp -> style.lineHeight
    style.fontSize.isSp -> style.fontSize * 1.3f
    else -> 24.sp
  }
  return line.toDp()
}

/**
 * Il margine laterale dell'etichetta di un tasto a capsula (R10-A), al posto di `heightIn(min) + padding(…)`.
 *
 * - **C'è posto**: il margine è [comfortable], come sempre (18 dp in un tasto medio, 20 in un tasto di vetro): a 100% il
 *   tasto è quello di prima, al pixel.
 * - **L'etichetta non ci sta**: il margine cede, fino a quello che tiene la riga del testo fuori dalla curva
 *   ([capsuleSafePadding], all'altezza vera della capsula). Solo dopo l'etichetta si rimpicciolisce, va a capo o prende i
 *   puntini, secondo il tasto. In «Stili dei tasti» il tasto di vetro Large «Evidenza» diventava «Eviden…» per 8 dp che il
 *   margine da 24 dp poteva dare.
 * - **La curva chiede di più** (un tasto alto con l'etichetta in fondo, [FluidButtonLabelPlacement.Below]): vince la curva.
 *
 * - **L'etichetta va a capo** (R6, w4 opus 1): il margine non cede. Cedere serve a tenerla su una riga; a capo il testo
 *   prende tutta la larghezza che gli si dà, e con il margine di una riga (circa 5 dp in un tasto da 48) la prima lettera
 *   di ogni riga stava sulla curva, che a quell'altezza entra di 8–10 dp. Su più righe il margine è [comfortable], com'era
 *   prima di R10-A, o quello che tiene la cima della prima riga e la base dell'ultima fuori dalla curva
 *   ([capsuleWrappedPadding]) se è di più (il testo grande).
 *
 * Il contenuto si misura una volta: [singleLine] è la sua altezza su una riga (l'icona e la riga del testo), che decide la
 * curva prima della misura. Se su una riga non entra, le misure intrinseche dicono prima della misura se andrà a capo e
 * quanto sarà alto. Se il contenuto viene più alto per altro (un'icona grande), la curva si riconta con l'altezza vera e il
 * margine cresce dove c'è posto. Il contenuto sta al centro, in orizzontale e in verticale. [minHeight] è l'altezza minima
 * della capsula; [vertical] il margine sopra e sotto.
 *
 * - **A capo, il margine verticale della taglia** (R39 · P-84 di PampAI). Fino alla R38 il margine sopra e sotto era
 *   [vertical] anche su più righe, cioè 0 dp nei tasti a capsula: al 200% su 320 dp la capsula era alta quanto il testo e
 *   le righe toccavano il bordo. Ora, quando l'etichetta va a capo, la capsula tiene sopra e sotto il margine che la sua
 *   taglia ha attorno a una riga col testo di serie ([capsuleSizeVertical]: 12,5 dp in un tasto da 48 col corpo da 23,
 *   9,5 in uno da 40, 15,5 in uno da 54), o [vertical] se è di più; il testo resta al centro. Su una riga non cambia
 *   niente, al pixel: la riga sta già in [minHeight] con quel margine, e col testo grande su una riga resta [vertical].
 */
internal fun Modifier.fluidCapsuleLabelPadding(
  comfortable: Dp,
  minHeight: Dp,
  singleLine: Dp,
  vertical: Dp = 0.dp,
): Modifier = layout { measurable, constraints ->
  val v = vertical.roundToPx()
  val minH = max(minHeight.roundToPx(), constraints.minHeight)
  val clearance = FluidCapsuleCurveClearance.toPx()
  val estimate = singleLine.toPx()
  val bounded = constraints.hasBoundedWidth
  val maxW = if (bounded) constraints.maxWidth.toFloat() else Float.POSITIVE_INFINITY
  val estimatedHeight = max(minH.toFloat(), estimate + 2f * v)
  var floor = ceil(capsuleCurveInset(estimatedHeight, estimate, maxW) + clearance).toInt()
  val comfy = max(comfortable.roundToPx(), floor)
  // R39 · P-84: il margine sopra e sotto quando l'etichetta va a capo, quello della taglia (mai meno di [vertical]).
  val wrappedV = max(v, capsuleSizeVertical(minHeight.toPx(), singleLine.toSp().value.dp.toPx()).toInt())
  val wrap = if (bounded) {
    measurable.wrappedSide(constraints.maxWidth, floor, comfy, minH, wrappedV, estimate, clearance)
  } else {
    WrappedSide(floor, wraps = false, known = true)
  }
  val side = wrap.side
  floor = max(floor, side)
  val inner = Constraints(
    minWidth = 0,
    maxWidth = if (bounded) (constraints.maxWidth - 2 * side).coerceAtLeast(0) else Constraints.Infinity,
    minHeight = 0,
    maxHeight = if (constraints.hasBoundedHeight) {
      (constraints.maxHeight - 2 * (if (wrap.wraps) wrappedV else v)).coerceAtLeast(0)
    } else {
      Constraints.Infinity
    },
  )
  val placeable = measurable.measure(inner)
  // A capo lo dicono le misure intrinseche; un contenuto che non le sa dare va a capo se viene alto almeno una riga e mezza.
  val wrapped = wrap.wraps || (!wrap.known && placeable.height > estimate * 1.5f)
  val vUsed = if (wrapped) wrappedV else v
  if (placeable.height > estimate + 1f) {
    // Più alto della stima (due righe, un'icona grande): la curva all'altezza vera (R40 · FW-28: col limite di larghezza).
    val height = max(minH, placeable.height + 2 * vUsed)
    floor = max(floor, ceil(capsuleCurveInset(height.toFloat(), placeable.height.toFloat(), maxW) + clearance).toInt())
  }
  val spare = if (bounded) ((constraints.maxWidth - placeable.width) / 2).coerceAtLeast(0) else Int.MAX_VALUE
  val pad = min(max(comfy, floor), spare)
  val width = (placeable.width + 2 * pad).coerceIn(constraints.minWidth, constraints.maxWidth)
  val height = max(minH, placeable.height + 2 * vUsed).coerceIn(constraints.minHeight, constraints.maxHeight)
  layout(width, height) {
    placeable.place((width - placeable.width) / 2, (height - placeable.height) / 2)
  }
}

/**
 * R39 · P-84 · Il margine verticale di una taglia di capsula: quello che una capsula alta [minHeight] lascia sopra e sotto
 * una riga alta [referenceLine] **col testo di serie**, `(minHeight − riga) / 2`, mai negativo. È il margine che
 * [fluidCapsuleLabelPadding] tiene quando l'etichetta va a capo. Col testo grande la riga si riporta alla scala di serie
 * prima del conto (`toSp`), così al 200% il margine resta quello della taglia e non si annulla. Pura, in qualunque unità.
 */
internal fun capsuleSizeVertical(minHeight: Float, referenceLine: Float): Float =
  ((minHeight - referenceLine) / 2f).coerceAtLeast(0f)

/**
 * Il margine laterale con cui misurare il contenuto di [fluidCapsuleLabelPadding] ([side]), se andrà a capo ([wraps]) e se
 * le misure intrinseche l'hanno potuto dire ([known]).
 */
private class WrappedSide(val side: Int, val wraps: Boolean, val known: Boolean)

/**
 * Il margine con cui misurare il contenuto di [fluidCapsuleLabelPadding] largo al più [maxWidth]: [floor] (quello di una
 * riga) se il contenuto ci sta su una riga o prende i puntini; se andrà a capo, [comfy] o quello di
 * [capsuleWrappedPadding], ricontato due volte perché un margine più largo può portare una riga in più. Lo dicono le misure
 * intrinseche; un contenuto che non le sa dare (una `SubcomposeLayout` dell'app) resta col margine di una riga, com'era.
 * [vertical] è il margine sopra e sotto della capsula a capo (R39 · P-84: quello della taglia).
 */
private fun IntrinsicMeasurable.wrappedSide(
  maxWidth: Int,
  floor: Int,
  comfy: Int,
  minHeight: Int,
  vertical: Int,
  line: Float,
  clearance: Float,
): WrappedSide = try {
  if (maxIntrinsicWidth(Constraints.Infinity) <= maxWidth - 2 * floor) {
    WrappedSide(floor, wraps = false, known = true)
  } else {
    var side = floor
    var tall = minIntrinsicHeight((maxWidth - 2 * comfy).coerceAtLeast(0))
    val wraps = tall > line + 1f
    if (wraps) {
      side = comfy
      var rounds = 2
      while (rounds-- > 0) {
        val capsule = max(minHeight, tall + 2 * vertical).toFloat()
        val need = ceil(capsuleWrappedPadding(capsule, tall.toFloat(), line, clearance, maxWidth.toFloat())).toInt()
        if (need <= side) break
        side = need
        tall = minIntrinsicHeight((maxWidth - 2 * side).coerceAtLeast(0))
      }
    }
    WrappedSide(side, wraps, known = true)
  }
} catch (_: IllegalStateException) {
  WrappedSide(floor, wraps = false, known = false)
}

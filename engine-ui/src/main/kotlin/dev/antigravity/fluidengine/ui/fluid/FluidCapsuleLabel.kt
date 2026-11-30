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
 * Quanto la curva di una capsula alta [height] entra dai lati all'altezza di un contenuto alto [contentHeight] centrato in
 * verticale: `r − √(r² − d²)`, con `r` metà dell'altezza della capsula e `d` metà del contenuto. Zero per un contenuto
 * che sta tutto nella fascia diritta; il raggio intero per un contenuto alto quanto la capsula. Pura, in qualunque unità.
 */
internal fun capsuleCurveInset(height: Float, contentHeight: Float): Float {
  if (height <= 0f) return 0f
  val r = height / 2f
  val d = (contentHeight / 2f).coerceIn(0f, r)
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
 * Il contenuto si misura una volta: [singleLine] è la sua altezza su una riga (l'icona e la riga del testo), che decide la
 * curva prima della misura. Se il contenuto viene più alto (un'etichetta su due righe), la curva si riconta con l'altezza
 * vera e il margine cresce dove c'è posto. Il contenuto sta al centro, in orizzontale e in verticale. [minHeight] è
 * l'altezza minima della capsula; [vertical] il margine sopra e sotto.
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
  val estimatedHeight = max(minH.toFloat(), estimate + 2f * v)
  var floor = ceil(capsuleCurveInset(estimatedHeight, estimate) + clearance).toInt()
  val comfy = max(comfortable.roundToPx(), floor)
  val bounded = constraints.hasBoundedWidth
  val inner = Constraints(
    minWidth = 0,
    maxWidth = if (bounded) (constraints.maxWidth - 2 * floor).coerceAtLeast(0) else Constraints.Infinity,
    minHeight = 0,
    maxHeight = if (constraints.hasBoundedHeight) (constraints.maxHeight - 2 * v).coerceAtLeast(0) else Constraints.Infinity,
  )
  val placeable = measurable.measure(inner)
  if (placeable.height > estimate + 1f) {
    // Più alto della stima (due righe, un'icona grande): la curva all'altezza vera.
    val height = max(minH, placeable.height + 2 * v)
    floor = max(floor, ceil(capsuleCurveInset(height.toFloat(), placeable.height.toFloat()) + clearance).toInt())
  }
  val spare = if (bounded) ((constraints.maxWidth - placeable.width) / 2).coerceAtLeast(0) else Int.MAX_VALUE
  val pad = min(max(comfy, floor), spare)
  val width = (placeable.width + 2 * pad).coerceIn(constraints.minWidth, constraints.maxWidth)
  val height = max(minH, placeable.height + 2 * v).coerceIn(constraints.minHeight, constraints.maxHeight)
  layout(width, height) {
    placeable.place((width - placeable.width) / 2, (height - placeable.height) / 2)
  }
}

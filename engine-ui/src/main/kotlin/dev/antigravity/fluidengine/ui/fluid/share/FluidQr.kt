package dev.antigravity.fluidengine.ui.fluid.share

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import kotlin.math.floor

/**
 * Un codice QR gia' calcolato: [size] × [size] moduli, scuri dove [get] e' vero, senza la zona vuota intorno (la aggiunge
 * chi lo disegna, [FluidQrCode]). Lo produce un [FluidQrEncoder]; l'engine non porta un codificatore in `engine-ui`.
 */
@Immutable
class FluidQrMatrix(val size: Int, private val dark: BooleanArray) {
  init {
    require(size > 0 && dark.size == size * size) { "Una matrice QR e' quadrata: ${dark.size} moduli per lato $size" }
  }

  /** Vero se il modulo in colonna [x] e riga [y] e' scuro. */
  operator fun get(x: Int, y: Int): Boolean = dark[y * size + x]
}

/**
 * Chi trasforma un testo in un QR. `engine-ui` non lo porta: lo da' il modulo facoltativo `engine-qr` (ZXing core,
 * Apache-2.0), che l'app include se vuole «Mostra come QR». Senza codificatore il foglio non mostra quell'azione.
 */
fun interface FluidQrEncoder {
  /** Il QR di [text], o null se il testo non entra in un codice. */
  fun encode(text: String): FluidQrMatrix?
}

/** Il codificatore dei QR della composizione; null (di serie) toglie «Mostra come QR» dal foglio. */
val LocalFluidQrEncoder: ProvidableCompositionLocal<FluidQrEncoder?> = staticCompositionLocalOf { null }

/**
 * Un QR disegnato: moduli [color] su [background], con la zona vuota di 4 moduli che i lettori chiedono (ISO/IEC 18004)
 * e angoli esterni continui leggermente arrotondati ([cornerRadius], di serie [FluidRadius.Control]).
 * Il raggio effettivo viene sempre limitato da [fluidQrCornerRadiusPx] affinché il raccordo continuo non invada mai
 * la zona vuota obbligatoria di 4 moduli attorno al pattern del QR, preservando la leggibilità al 100% da qualunque
 * fotocamera. Il codice si fa bitmap una volta sola, un pixel per modulo, e si ingrandisce senza filtro: i bordi restano
 * netti a ogni taglia, e un ridisegno non ricalcola niente. Il contrasto è quello dell'app: [color] scuro su [background]
 * chiaro, mai il contrario (molti lettori non leggono un QR invertito).
 */
@Composable
fun FluidQrCode(
  matrix: FluidQrMatrix,
  contentDescription: String?,
  modifier: Modifier = Modifier,
  color: Color = Color.Black,
  background: Color = Color.White,
  cornerRadius: Dp = FluidRadius.Control,
) {
  val quiet = FluidQrQuietZone
  val image = remember(matrix, color, background) {
    val side = matrix.size + quiet * 2
    val pixels = IntArray(side * side) { background.toArgb() }
    val ink = color.toArgb()
    for (y in 0 until matrix.size) for (x in 0 until matrix.size) {
      if (matrix[x, y]) pixels[(y + quiet) * side + x + quiet] = ink
    }
    Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888).asImageBitmap()
  }
  val described = if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier
  Box(
    modifier
      .aspectRatio(1f)
      .then(described)
      .drawWithCache {
        val side = minOf(size.width, size.height).toInt()
        val left = ((size.width - side) / 2f).toInt()
        val top = ((size.height - side) / 2f).toInt()
        val radiusPx = fluidQrCornerRadiusPx(side.toFloat(), matrix.size, cornerRadius.toPx())
        val clipPath = if (side > 0 && radiusPx > 0f) {
          val outline = ContinuousCornerShape(radiusPx.toDp()).createOutline(
            Size(side.toFloat(), side.toFloat()),
            layoutDirection,
            this,
          )
          Path().apply { addOutline(outline) }
        } else {
          null
        }
        onDrawBehind {
          if (side <= 0) return@onDrawBehind
          if (clipPath != null) {
            translate(left.toFloat(), top.toFloat()) {
              clipPath(clipPath) {
                drawImage(
                  image = image,
                  srcOffset = IntOffset.Zero,
                  srcSize = IntSize(image.width, image.height),
                  dstOffset = IntOffset.Zero,
                  dstSize = IntSize(side, side),
                  filterQuality = FilterQuality.None,
                )
              }
            }
          } else {
            drawImage(
              image = image,
              srcOffset = IntOffset.Zero,
              srcSize = IntSize(image.width, image.height),
              dstOffset = IntOffset(left, top),
              dstSize = IntSize(side, side),
              filterQuality = FilterQuality.None,
            )
          }
        }
      },
  )
}

/** La firma precedente a R40 · ST-03, senza `cornerRadius`: mantenuta per la compatibilità binaria. */
@Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidQrCode(
  matrix: FluidQrMatrix,
  contentDescription: String?,
  modifier: Modifier = Modifier,
  color: Color = Color.Black,
  background: Color = Color.White,
) = FluidQrCode(matrix, contentDescription, modifier, color, background, cornerRadius = FluidRadius.Control)

/**
 * ST-03 · Il raggio continuo effettivo degli angoli esterni del QR, in pixel: limita [requestedRadiusPx] in modo che
 * l'estensione del raccordo continuo lungo ciascun lato (`(1 + IosSmoothing) * r`) resti rigorosamente dentro il
 * quadrato d'angolo esterno e non invada mai la zona vuota obbligatoria di [FluidQrQuietZone] moduli adiacente ai
 * moduli scuri del QR. Pura.
 */
internal fun fluidQrCornerRadiusPx(sidePx: Float, matrixSize: Int, requestedRadiusPx: Float): Float {
  if (!sidePx.isFinite() || sidePx <= 0f || matrixSize <= 0 || requestedRadiusPx.isNaN() || requestedRadiusPx <= 0f) return 0f
  val totalModules = matrixSize + FluidQrQuietZone * 2
  val safeQuietPx = (floor(FluidQrQuietZone * sidePx / totalModules.toDouble()).toFloat() - 1f).coerceAtLeast(0f)
  val maxRadiusPx = safeQuietPx / (1f + ContinuousCornerShape.IosSmoothing)
  return requestedRadiusPx.coerceIn(0f, maxRadiusPx)
}

/** La zona vuota attorno al codice, in moduli: 4, il minimo della norma. */
internal const val FluidQrQuietZone: Int = 4

package dev.antigravity.fluidglass.contract

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidglass.world.SandLayout
import kotlin.math.max

/**
 * La finestra, con le misure della pagina di riferimento.
 *
 * Le misure della pagina sono **dp della sabbia**: un telefono da 360 x 780, un tablet sdraiato da 1205 x 753. Un dp della sabbia vale
 * [unit] pixel; sul tablet in piedi e' 1,3 volte quello di Android (design 7). Chi scrive un passo ragiona in quei dp e converte qui:
 * [at], [circle], [slab]. Pista, cifre, duna e titolo si leggono da [sand]: non si ricalcolano.
 *
 * Due finestre uguali danno due [Stage] uguali, quindi `pose(stage)` e' una funzione pura.
 *
 * @param insets quanto prendono in pixel barra di stato, barra di navigazione e ritaglio della fotocamera, lato per lato.
 */
@Immutable
data class Stage(val size: IntSize, val density: Density, val insets: IntRect = IntRect.Zero) {
  val sand: SandLayout = SandLayout(size.width, size.height, density.density, largeText(density.fontScale))

  /** Pixel per dp della sabbia. */
  val unit: Float get() = sand.pxPerDp
  /** La finestra in dp della sabbia. */
  val width: Float get() = sand.width
  val height: Float get() = sand.height
  /** Il tablet sdraiato: titolo su una riga, luoghi affiancati, fine su due colonne. */
  val landscape: Boolean get() = sand.landscape
  /** Il testo di sistema e' cosi' grande che la frase sale e lascia il posto alla freccia. */
  val largeText: Boolean get() = sand.largeText
  /** La griglia unica, in dp della sabbia: nome, frasi, freccia, contatore, schede e pannelli stanno tutti li'. */
  val margin: Float get() = sand.margin

  /** Le gocce crescono con la finestra: 1 sul telefono, 1,2 sul tablet sdraiato, 1,35 oltre 468 dp di larghezza. */
  val dropScale: Float get() = if (landscape) 1.2f else if (width / 360f > 1.3f) 1.35f else 1f

  /** Quanto si sale, in dp della sabbia, quando la barra di navigazione e' piu' alta di quella dei gesti. */
  internal val lift: Float get() = max(0f, insets.bottom / unit - 28f)
  /** La linea di base dell'ultima riga della frase, e il corpo della frase, in dp della sabbia. */
  val phraseY: Float get() = height - lift - if (landscape) 58f else if (largeText) 124f else 46f
  val phraseSize: Float get() = scaledType(if (landscape) 56f else 44f, density.fontScale)

  /**
   * Il punto piu' vicino a [center] dove un pezzo grande [piece] sta tutto in vista: sotto la barra di stato e sopra la frase. Per chi
   * trascina; tutto in pixel. Un pezzo piu' grande dello spazio resta in mezzo.
   */
  fun inside(center: Offset, piece: Size): Offset {
    fun within(v: Float, low: Float, high: Float) = if (low > high) (low + high) / 2f else v.coerceIn(low, high)
    val bottom = if (landscape) size.height - max(px(40f), insets.bottom.toFloat()) else px(phraseY - phraseSize * 2f)
    return Offset(
      within(center.x, insets.left + px(6f) + piece.width / 2f, size.width - insets.right - px(6f) - piece.width / 2f),
      within(center.y, max(px(44f), insets.top.toFloat()) + piece.height / 2f, bottom - piece.height / 2f),
    )
  }

  fun px(dp: Float): Float = dp * unit
  fun at(x: Float, y: Float): Offset = Offset(x * unit, y * unit)

  /** Una goccia: centro e raggio in dp della sabbia. */
  fun circle(x: Float, y: Float, radius: Float): FluidForm.Slab = FluidForm.circle(at(x, y), px(radius))

  /** Un pezzo rettangolare: centro, misure e angolo in dp della sabbia. Un angolo a mezzo lato e' una capsula. */
  fun slab(x: Float, y: Float, width: Float, height: Float, corner: Float): FluidForm.Slab {
    val round = corner >= minOf(width, height) / 2f - .01f
    return FluidForm.Slab(
      Rect(px(x - width / 2f), px(y - height / 2f), px(x + width / 2f), px(y + height / 2f)),
      FluidCornerRadii.all(px(corner)), if (round) 0f else CardSmoothing,
    )
  }

  /**
   * Il corpo di una scritta che nella pagina misura [dp]. Segue il testo di sistema con la curva di Android 14, la stessa su ogni versione:
   * prima, al 200%, una frase da 44 diventerebbe da 88 e non starebbe in nessuno schermo.
   */
  fun type(dp: Float): TextUnit = with(density) { (scaledType(dp, fontScale) * unit).toSp() }

  companion object {
    private const val CardSmoothing = .6f

    /** Da quale grandezza del testo la frase sale. Vale anche per la sabbia, che le lascia il posto. */
    fun largeText(fontScale: Float): Boolean = fontScale >= 1.3f

    /** Quanto misura una scritta da [dp] col testo di sistema a [fontScale]: al 200% e' la tabella di Android, in mezzo una via dritta. */
    internal fun scaledType(dp: Float, fontScale: Float): Float {
      if (fontScale <= 1f) return dp * fontScale.coerceAtLeast(.85f)
      val double = when {
        dp <= Table.first().first -> dp * 2f
        else -> Table.zipWithNext().firstOrNull { (_, b) -> dp <= b.first }
          ?.let { (a, b) -> a.second + (b.second - a.second) * (dp - a.first) / (b.first - a.first) } ?: dp
      }
      return dp + (double - dp) * (fontScale - 1f).coerceAtMost(1f)
    }

    private val Table = listOf(8f to 16f, 10f to 20f, 12f to 24f, 14f to 26f, 18f to 30f, 20f to 34f, 24f to 36f, 30f to 38f, 100f to 100f)
  }
}

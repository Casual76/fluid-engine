package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.IntSize
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/**
 * CV-20 · Di quanto un contenitore si è spostato **sulla pagina** in un layout, perché è cresciuto o si è stretto.
 *
 * Il piano flottante misura i pezzi nel contenitore, e il contenitore non sta fermo: se fascia una riga ancorata alla fine,
 * al centro o in basso, quando cresce si sposta lui. Per chi guarda il riferimento fermo è la pagina, cioè il **primo
 * antenato che in questo layout non ha cambiato misura**: la crescita del contenitore si propaga in su solo attraverso chi
 * lo fascia, e si ferma lì. Tutto ciò che sta sopra quell'antenato (la pagina che scorre, entra, è in scala o specchiata)
 * non entra nel conto, perché sposta tutti e due.
 *
 * Il prima si legge **nella misura** ([remember]), quando le posizioni sono ancora quelle dell'ultimo layout; il dopo nella
 * posa ([shift]). Così il prima non è mai vecchio, e a chi non viene rimisurato (da fermo, scorrendo) non costa niente. Le
 * liste e gli `scroll` si escludono da soli (`includeMotionFrameOfReference = false`).
 */
internal class FluidGlassPageAnchor {
  private val ancestors = ArrayList<LayoutCoordinates>()
  private val sizes = ArrayList<IntSize>()
  private val points = ArrayList<Offset>()
  private var boxSize = IntSize.Zero

  /** Vero fra la misura e la posa dello stesso layout. */
  var armed: Boolean = false
    private set

  /** Dove sono gli antenati di [box] adesso, prima che questo layout li sposti. La prima misura del layout vale per tutte. */
  fun remember(box: LayoutCoordinates) {
    if (armed) return
    forget()
    boxSize = box.size
    var up = box.parentLayoutCoordinates
    while (up != null) {
      ancestors += up
      sizes += up.size
      points += box.localPositionOf(up, Offset.Zero, includeMotionFrameOfReference = false)
      up = up.parentLayoutCoordinates
    }
    armed = true
  }

  fun forget() {
    armed = false
    ancestors.clear()
    sizes.clear()
    points.clear()
  }

  /** Vero se il contenitore ha cambiato misura rispetto a [remember]: se no, non può essersi spostato per colpa sua. */
  fun resizedTo(size: IntSize): Boolean = armed && size != boxSize

  /** Di quanto un punto fermo della pagina si è spostato nelle coordinate di [box], adesso grande [size]. */
  fun shift(box: LayoutCoordinates, size: IntSize): Offset {
    for (i in ancestors.indices) {
      val page = ancestors[i]
      if (!page.isAttached || page.size != sizes[i]) continue
      val now = box.localPositionOf(page, Offset.Zero, includeMotionFrameOfReference = false)
      return fluidGlassPageShift(now - points[i], boxSize, size)
    }
    return Offset.Zero
  }
}

/**
 * La parte di [moved] (di quanto la pagina si è spostata nel contenitore) che il contenitore deve alla **propria** misura,
 * passata da [before] a [after]: su ogni asse fra zero e il cambio di misura, a pixel interi. Il resto è un contenitore che
 * qualcuno ha spostato: i vetri vanno con lui. Pura.
 */
internal fun fluidGlassPageShift(moved: Offset, before: IntSize, after: IntSize): Offset {
  fun axis(moved: Float, grown: Int): Float =
    if (!moved.isFinite()) 0f else round(moved.coerceIn(min(0f, grown.toFloat()), max(0f, grown.toFloat())))
  return Offset(axis(moved.x, after.width - before.width), axis(moved.y, after.height - before.height))
}

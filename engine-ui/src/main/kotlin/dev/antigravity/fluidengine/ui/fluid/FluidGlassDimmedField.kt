package dev.antigravity.fluidengine.ui.fluid

import android.graphics.BlurMaskFilter
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.FluidGlassTouchShape
import dev.antigravity.fluidengine.ui.fluidphysics.FluidPhysicsState
import kotlin.math.max

/**
 * FW-27 · Quanto è accesa ogni lastra di un campo del contenitore in un fotogramma: [on] (uno acceso, zero spento) e
 * [alpha] (la sua opacità), nell'ordine delle lastre. Riusata fra un fotogramma e l'altro.
 */
internal class FluidGlassSlabDims {
  val on = FloatArray(FluidForm.Group.MaxPieces)
  val alpha = FloatArray(FluidForm.Group.MaxPieces)
  var count = 0
    private set

  fun clear() {
    count = 0
  }

  fun add(on: Float, alpha: Float) {
    if (count >= this.on.size) return
    this.on[count] = on
    this.alpha[count] = alpha
    count++
  }

  /** Vero se qualche lastra non è accesa del tutto: solo allora serve uno strato. */
  val any: Boolean
    get() {
      for (i in 0 until count) if (on[i] < 1f) return true
      return false
    }

  /** Quanto è accesa la lastra più accesa, e la sua opacità: il campo intero non sta mai sotto. */
  val topOn: Float
    get() {
      var most = 0f
      for (i in 0 until count) most = max(most, on[i])
      return most
    }
  val topAlpha: Float
    get() {
      var most = 0f
      for (i in 0 until count) most = max(most, alpha[i])
      return most
    }
}

/** Quanto è lungo il passaggio dall'opacità di una lastra spenta a quella della vicina accesa, nel collo che le unisce. */
private val DimNeckBlend = 4.dp

/** Fin dove l'ombra di una lastra spenta accanto a una accesa si toglie, sfumando: la sua, non quella della vicina. */
private val DimHaloReach = 12.dp

/**
 * FW-27 · Un campo del contenitore (un grappolo fermo o un campo del palco) con qualche lastra **spenta**. Il vetro di
 * più pezzi è una superficie sola: qui si disegna in uno strato e si toglie, lastra per lastra, ciò che manca alla sua
 * opacità. Costa uno strato solo finché c'è uno spento; nessuna superficie e nessuna cattura in più, quindi un tasto si
 * spegne e si accende senza che il vetro cambi di mano.
 *
 * Fuori dalla sagoma vale la regola di [fluidDimmedInShape]: un vetro spento non ha ombra. Se nel campo ce n'è uno
 * acceso l'ombra di quello spento si toglie sfumando, senza toccare il corpo di nessuno.
 */
internal class FluidGlassDimmedField {
  private val outline = Path()
  private val touch = FluidGlassTouchShape()
  private val paths = Array(FluidForm.Group.MaxPieces) { Path() }
  private val halo = Path()
  private val layer = Paint()
  private var blurPaint: Paint? = null
  private var blurRadius = 0f

  fun ContentDrawScope.draw(physics: FluidPhysicsState, slabs: List<FluidForm.Slab>, dims: FluidGlassSlabDims) {
    val count = minOf(dims.count, slabs.size)
    val bounds = size.toRect()
    val topOn = dims.topOn
    val topAlpha = dims.topAlpha
    for (i in 0 until count) paths[i].slab(slabs[i], 0f)
    outline.rewind()
    // La sagoma vera del campo, coi colli: fra due lastre che si toccano non c'è un fuori.
    outline.addOutline(touch.resolve(physics.ensurePlan(), physics.liquidBody, physics.maskInShader)
      .createOutline(size, layoutDirection, this))
    layer.alpha = topAlpha
    drawIntoCanvas { canvas ->
      canvas.saveLayer(bounds, layer)
      try {
        drawContent()
        for (i in 0 until count) {
          if (dims.alpha[i] >= topAlpha) continue
          canvas.save()
          // Dove due lastre si sovrappongono vince la più accesa; fra due uguali si toglie una volta sola.
          for (j in 0 until count) {
            if (j != i && (dims.alpha[j] > dims.alpha[i] || dims.alpha[j] == dims.alpha[i] && j < i)) {
              canvas.clipPath(paths[j], ClipOp.Difference)
            }
          }
          canvas.drawPath(paths[i], fluidDimEraser(1f - dims.alpha[i] / topAlpha))
          canvas.restore()
          // Il collo verso una vicina accesa (in viaggio): comincia spento come lei e si accende andando di là, senza un taglio.
          canvas.save()
          canvas.clipPath(outline, ClipOp.Intersect)
          for (j in 0 until count) canvas.clipPath(paths[j], ClipOp.Difference)
          val blend = DimNeckBlend.toPx()
          halo.slab(slabs[i], blend)
          canvas.drawPath(halo, haloEraser(1f - dims.alpha[i] / topAlpha, blend))
          canvas.restore()
        }
        canvas.save()
        canvas.clipPath(outline, ClipOp.Difference)
        if (topOn < 1f) canvas.drawRect(bounds, fluidDimEraser(1f - topOn))
        if (topOn > 0f) for (i in 0 until count) {
          if (dims.on[i] >= topOn) continue
          val reach = DimHaloReach.toPx()
          halo.slab(slabs[i], reach)
          canvas.drawPath(halo, haloEraser(1f - dims.on[i] / topOn, reach))
        }
        canvas.restore()
      } finally {
        canvas.restore()
      }
    }
  }

  private fun haloEraser(amount: Float, reach: Float): Paint {
    val paint = blurPaint ?: fluidDimEraser(amount).also { blurPaint = it }
    if (blurRadius != reach) {
      blurRadius = reach
      paint.asFrameworkPaint().maskFilter = BlurMaskFilter(reach, BlurMaskFilter.Blur.NORMAL)
    }
    paint.alpha = amount.coerceIn(0f, 1f)
    return paint
  }

  private fun Path.slab(slab: FluidForm.Slab, grow: Float) {
    rewind()
    val r = slab.cornerRadii
    addRoundRect(
      RoundRect(
        rect = slab.frame.inflate(grow),
        topLeft = CornerRadius(r.topLeft + grow),
        topRight = CornerRadius(r.topRight + grow),
        bottomRight = CornerRadius(r.bottomRight + grow),
        bottomLeft = CornerRadius(r.bottomLeft + grow),
      ),
    )
  }
}

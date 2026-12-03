package dev.antigravity.fluidengine.aiui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas

/**
 * F8.85 · La sfumatura di un controllo disattivato senza un livello di disegno suo: la stessa di `fluidDimmed` di
 * engine-ui (che è interna al suo modulo). Con `Modifier.alpha`, dentro una `FluidScreen`, il controllo spariva per un
 * fotogramma nel disattivarsi.
 */
internal fun Modifier.fluidAiDimmed(enabled: Boolean, disabledAlpha: Float): Modifier =
  if (enabled) {
    this
  } else {
    drawWithCache {
      val bounds = size.toRect()
      val paint = Paint().apply { alpha = disabledAlpha }
      onDrawWithContent {
        drawIntoCanvas { canvas ->
          canvas.saveLayer(bounds, paint)
          drawContent()
          canvas.restore()
        }
      }
    }
  }

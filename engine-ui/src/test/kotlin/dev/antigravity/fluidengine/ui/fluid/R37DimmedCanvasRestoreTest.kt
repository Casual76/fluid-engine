package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R37 · punto 1 della review R36 · [drawDimmedInOutline] rimette a posto la tela anche quando il contenuto lancia.
 *
 * Il disegno apre un ritaglio e uno strato (`save`, `clipPath`, `saveLayer`) e li chiude a fine funzione. Se il
 * contenuto lancia una eccezione nel mezzo, senza `try/finally` i due `restore` non girano: la tela resta con lo strato e
 * il ritaglio aperti, e ogni disegno dopo (il resto della finestra, sulla stessa tela) esce ritagliato e sbiadito.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R37DimmedCanvasRestoreTest {

  private val side = 48

  /** Quanti `save` sono aperti sulla tela vera (`Canvas.getSaveCount`): ogni `save` e ogni `saveLayer` ne aggiunge uno. */
  private fun DrawScope.saveCount(): Int {
    var count = 0
    drawIntoCanvas { count = it.nativeCanvas.saveCount }
    return count
  }

  @Test
  fun `se il contenuto lancia, il ritaglio e lo strato si chiudono lo stesso`() {
    val bitmap = ImageBitmap(side, side)
    val size = Size(side.toFloat(), side.toFloat())
    val density = Density(1f)
    val outline = CircleShape.createOutline(size, LayoutDirection.Ltr, density)
    val clip = Path().apply { addOutline(outline) }
    val paint = Paint().apply { alpha = FluidGlassButtonDisabledAlpha }

    var thrown: Throwable? = null
    var before = -1
    var after = -1
    CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bitmap), size) {
      before = saveCount()
      thrown = runCatching {
        drawDimmedInOutline(clip, outline.bounds, paint) { error("contenuto rotto") }
      }.exceptionOrNull()
      after = saveCount()
      // Quello che si disegna dopo, fuori dal cerchio, deve arrivare a pieno: niente ritaglio rimasto aperto.
      drawRect(Color.Black, topLeft = Offset.Zero, size = Size(4f, 4f))
    }

    assertNotNull("l'eccezione del contenuto arriva a chi disegna", thrown)
    assertEquals("contenuto rotto", thrown!!.message)
    assertEquals("la tela ha gli stessi livelli di prima", before, after)
    // L'angolo (1, 1) sta fuori dal cerchio: col ritaglio rimasto aperto non si disegnava niente.
    assertEquals("dopo l'errore la tela non e' piu' ritagliata", 1f, bitmap.toPixelMap()[1, 1].alpha, 0.01f)
  }

  @Test
  fun `se il contenuto non lancia, la tela torna com'era e il disegno e' quello di sempre`() {
    val bitmap = ImageBitmap(side, side)
    val size = Size(side.toFloat(), side.toFloat())
    val density = Density(1f)
    val outline = CircleShape.createOutline(size, LayoutDirection.Ltr, density)
    val clip = Path().apply { addOutline(outline) }
    val paint = Paint().apply { alpha = FluidGlassButtonDisabledAlpha }

    var before = -1
    var after = -1
    CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bitmap), size) {
      before = saveCount()
      drawDimmedInOutline(clip, outline.bounds, paint) {
        drawRect(Color.Black, topLeft = Offset(-10f, -10f), size = Size(side + 20f, side + 20f))
      }
      after = saveCount()
    }
    assertEquals(before, after)
    val pixels = bitmap.toPixelMap()
    assertEquals("fuori dal cerchio niente", 0f, pixels[0, 0].alpha, 0.01f)
    assertEquals("dentro il 38%", FluidGlassButtonDisabledAlpha, pixels[side / 2, side / 2].alpha, 0.02f)
  }
}

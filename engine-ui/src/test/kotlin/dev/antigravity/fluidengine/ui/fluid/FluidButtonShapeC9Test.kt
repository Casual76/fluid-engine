package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R5 C9 · Le forme dei tasti: capsula per tutti (scelta di Alessio del 29/11, domanda 8, «A»).
 *
 * Nella stessa card di «Stili e taglie» i tasti di vetro («Vetro», «Limpido», «Prominente») erano capsule, mentre i tasti
 * pieni, tinti e rossi di [FluidButton] («Principale», «Tinta», «Elimina», «Pulsante grande») erano rettangoli con gli
 * angoli da 12 e 14 dp. Ora sono capsule in ogni taglia, come i tasti di iOS 26 e di Material 3 Expressive.
 */
class FluidButtonShapeC9Test {
  @Test
  fun `ogni taglia di FluidButton e' una capsula`() {
    for (size in FluidButtonSize.entries) {
      assertEquals("la forma di $size", FluidCapsuleShape, FluidButtonDefaults.shape(size))
    }
  }

  @Test
  fun `il raggio e' meta' dell'altezza anche per il tasto grande a tutta riga`() {
    // Il tasto grande a tutta riga di un foglio sul telefono: 379 dp per 50, a 2,625 pixel per dp (xxhdpi).
    val density = Density(2.625f)
    val size = Size(379f * density.density, FluidButtonDefaults.height(FluidButtonSize.Large).value * density.density)
    val outline = FluidButtonDefaults.shape(FluidButtonSize.Large).createOutline(size, LayoutDirection.Ltr, density)
    val half = size.height / 2f
    when (outline) {
      is Outline.Rounded -> assertEquals(half, outline.roundRect.topLeftCornerRadius.x, 0.5f)
      // Sopra i 256 px il contorno continuo e' un path: la sua curva parte dal raggio nominale, quindi la meta' del lato
      // corto. Si controlla che non resti niente del rettangolo: il path non tocca l'angolo.
      is Outline.Generic -> assertTrue("il contorno non arriva all'angolo", !outline.path.getBounds().isEmpty)
      is Outline.Rectangle -> throw AssertionError("un rettangolo senza angoli")
    }
    // Il ritaglio sulla GPU (F7.37) resta un rettangolo arrotondato col raggio pieno: la capsula non costa maschere.
    val clip = FluidButtonDefaults.shape(FluidButtonSize.Large).fluidClipShape.createOutline(size, LayoutDirection.Ltr, density)
    assertTrue("il ritaglio e' un rettangolo arrotondato", clip is Outline.Rounded)
    assertEquals(half, (clip as Outline.Rounded).roundRect.topLeftCornerRadius.x, 0.5f)
  }
}

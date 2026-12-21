package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R36 · PN-02b (Pampa Notes) · Un tasto di vetro spento si sbiadisce **dentro la sagoma del vetro**, non nel riquadro
 * rettangolare del tocco.
 *
 * Prima `fluidDimmed(enabled, 0.38f)` stava sul `Layout` esterno di `FluidGlassIconButtonCore` (il riquadro da 48 dp,
 * senza ritaglio): il suo `saveLayer` rettangolare tagliava l'ombra del vetro (che con `RenderEffect`, API 31+, esce dalla
 * sagoma) sul bordo del riquadro, e intorno al tasto tondo spento compariva un alone quadrato. Qui si prova:
 *  - il disegno ([drawDimmedInOutline]): con la sagoma tonda, fuori dal cerchio non resta niente, dentro resta il 38%;
 *  - il posto: nel sorgente la sfumatura non e' piu' sul riquadro del tocco, ma sulla lente, prima del vetro.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R36CloseL2GlassDimTest {

  private val side = 48

  /** Disegna un contenuto che deborda dal riquadro (come l'ombra del vetro) dentro la sfumatura di [shape]. */
  private fun dimmedPixels(shape: androidx.compose.ui.graphics.Shape): androidx.compose.ui.graphics.PixelMap {
    val bitmap = ImageBitmap(side, side)
    val size = Size(side.toFloat(), side.toFloat())
    val density = Density(1f)
    val outline = shape.createOutline(size, LayoutDirection.Ltr, density)
    val clip = Path().apply { addOutline(outline) }
    val paint = Paint().apply { alpha = FluidGlassButtonDisabledAlpha }
    CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bitmap), size) {
      drawDimmedInOutline(clip, outline.bounds, paint) {
        // Piu' largo del riquadro di 10 px per lato: l'ombra che esce dalla sagoma.
        drawRect(Color.Black, topLeft = Offset(-10f, -10f), size = Size(side + 20f, side + 20f))
      }
    }
    return bitmap.toPixelMap()
  }

  @Test
  fun `PN-02b l'opacita' da spento e' quella di sempre, 0,38`() {
    assertEquals(0.38f, FluidGlassButtonDisabledAlpha, 0f)
  }

  @Test
  fun `PN-02b fuori dalla sagoma tonda la sfumatura non lascia niente, niente alone quadrato`() {
    val pixels = dimmedPixels(CircleShape)
    // Gli angoli del riquadro stanno fuori dal cerchio: col saveLayer rettangolare di prima erano al 38%.
    for ((x, y) in listOf(0 to 0, side - 1 to 0, 0 to side - 1, side - 1 to side - 1, 3 to 3)) {
      assertEquals("angolo ($x, $y) fuori dal cerchio", 0f, pixels[x, y].alpha, 0.01f)
    }
    // Il centro e' il contenuto pieno sbiadito al 38%, come prima.
    assertEquals("centro", 0.38f, pixels[side / 2, side / 2].alpha, 0.02f)
  }

  @Test
  fun `PN-02b con una sagoma rettangolare la sfumatura copre il riquadro come fluidDimmed`() {
    val pixels = dimmedPixels(RectangleShape)
    assertEquals(0.38f, pixels[0, 0].alpha, 0.02f)
    assertEquals(0.38f, pixels[side / 2, side / 2].alpha, 0.02f)
  }

  // --- Il posto della sfumatura, nel sorgente ---------------------------------------------------------------------

  private val root: File = listOf(File(".."), File(".")).first { File(it, "settings.gradle").isFile || File(it, "settings.gradle.kts").isFile }

  private val controls: String by lazy {
    File(root, "engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/FluidGlassControls.kt")
      .readText()
      .replace("\r\n", "\n")
      .replace("\r", "\n")
  }

  /** Il corpo di una funzione: dalla firma alla prima riga che chiude un blocco al margine. */
  private fun body(signature: String): String {
    val start = controls.indexOf(signature)
    assertTrue("manca $signature", start >= 0)
    val end = controls.indexOf("\n}\n", start)
    return controls.substring(start, end)
  }

  @Test
  fun `PN-02b nel tasto tondo la sfumatura sta sulla lente e non sul riquadro del tocco`() {
    val core = body("internal fun FluidGlassIconButtonCore(")
    val outer = core.substring(core.indexOf("Layout("), core.indexOf("content = {"))
    assertFalse("il riquadro del tocco non si sbiadisce piu'", outer.contains("fluidDimmed"))
    val lens = core.substring(core.indexOf("content = {"))
    val dim = lens.indexOf("fluidDimmedInShape(enabled, FluidGlassButtonDisabledAlpha, shape)")
    assertTrue("la lente si sbiadisce nella sua sagoma", dim >= 0)
    assertTrue("prima del vetro, che resta dentro", dim < lens.indexOf("glassButtonSurface("))
    assertTrue("prima del colore pieno, che resta dentro", dim < lens.indexOf("filledButtonFill("))
  }

  @Test
  fun `PN-02b nel tasto con il testo la sfumatura sta sul vetro, dentro il riquadro del tocco`() {
    val button = body("fun FluidGlassButton(")
    assertFalse("niente fluidDimmed sul riquadro", Regex("""\.fluidDimmed\(""").containsMatchIn(button))
    val touch = button.indexOf(".fluidTouchTarget(press)")
    val dim = button.indexOf(".fluidDimmedInShape(enabled, FluidGlassButtonDisabledAlpha, shape)")
    assertTrue("il tasto con il testo si sbiadisce nella sua sagoma", dim >= 0)
    assertTrue("dopo il riquadro del tocco: la misura e' quella del vetro", touch in 0 until dim)
    assertTrue("prima del vetro", dim < button.indexOf("glassButtonSurface("))
  }
}

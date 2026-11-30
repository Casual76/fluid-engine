package dev.antigravity.fluidengine.ui.fluid.toolbar

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidComposerTray
import dev.antigravity.fluidengine.ui.fluid.FluidSearchFieldDefaults
import kotlin.math.ceil
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.34 · La geometria del campo che cresce, pura: il raggio della capsula e la riga del testo. Le stesse cose sui pixel
 * stanno in `F8p34ComposerFieldPixelsTest` (sample).
 */
internal class F8p34ComposerFieldGeometryTest {
  @Test fun theFieldKeepsTheCornersOfTheOneLineCapsule() {
    // Metà del campo a una riga: su una riga una capsula vera, e gli stessi angoli quando cresce.
    assertEquals(FluidSearchFieldDefaults.BarFieldHeight / 2, FluidComposerTray.FieldRadius)
    assertEquals(26f, FluidComposerTray.FieldRadius.value, 0f)
  }

  /** Le densità dei telefoni e del PC: a 1× e a 3× il mezzo pixel dei 14,5 dp faceva crescere il campo di un pixel. */
  private val densities = listOf(1f, 1.5f, 2f, 2.625f, 2.75f, 3f, 3.5f, 4f)

  @Test fun theTextLineSitsOnTheLineOfTheKeysWithoutGrowingTheField() {
    for (d in densities) {
      val density = Density(d)
      // `bodyLarge`: 23 dp di riga nel campo da 52; chiuso in lente, 46; un testo grande, 40.
      for ((height, line) in listOf(52f to 23f, 46f to 23f, 52f to 40f)) {
        val text = toolbarSearchTextLine(height.dp, line.dp, density)
        val rowPx = (text.row.value * d).roundToInt() // come `Dp.roundToPx`
        val linePx = ceil(line * d).toInt()
        val padPx = (text.padding.value * d).roundToInt()
        val content = 2 * padPx + linePx
        // Il contenuto di una riga non supera mai la riga (il campo non cresce comparendo), e ne manca al più un pixel.
        assertTrue("$d×, $height/$line: contenuto $content px, riga $rowPx px", content <= rowPx && content >= rowPx - 1)
        // Il centro della riga del testo sta entro mezzo pixel dal centro della riga dei tasti.
        assertEquals("$d×, $height/$line: centro", rowPx / 2f, padPx + linePx / 2f, 0.5f + 1e-3f)
      }
      // La riga dei tasti è il campo, o la riga di testo grande con 8 dp sopra e sotto.
      assertEquals(52f, toolbarSearchTextLine(52.dp, 23.dp, density).row.value, 0f)
      assertEquals(56f, toolbarSearchTextLine(52.dp, 40.dp, density).row.value, 1e-4f)
    }
    // A 2×: (104 − 46) / 2 = 29 px, cioè 14,5 dp.
    assertEquals(14.5f, toolbarSearchTextLine(52.dp, 23.dp, Density(2f)).padding.value, 1e-4f)
  }
}

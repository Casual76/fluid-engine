package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R7-C4 (review R7, W4 6; FY-51 di Fluidify) · L'inchiostro di serie delle storie è quello col contrasto più alto sul fondo,
 * e le icone di sistema seguono l'inchiostro. Fino alla R7 una soglia di luminanza a 0,5 sceglieva il bianco sui fondi
 * intermedi: 3,54:1 su `#888888` (il nero 5,92:1), 1,92:1 sul verde `#1ED760`, 2,62:1 su `#A0A0A0`.
 */
class R7c4StoriesInkTest {
  private val dark = Color.Black.copy(alpha = 0.87f)

  /** Il contrasto che si vede: l'inchiostro fuso col fondo. */
  private fun seen(ink: Color, ground: Color): Float = fluidContrastRatio(ink.compositeOver(ground), ground)

  @Test
  fun `sul grigio 888888 il nero, non il bianco`() {
    val ground = Color(0xFF888888)
    assertEquals(3.54f, fluidContrastRatio(Color.White, ground), 0.01f)
    assertEquals(dark, fluidStoryInkOn(ground))
    assertTrue("il nero all'87% si legge meglio (${seen(dark, ground)}:1)", seen(dark, ground) > 4.5f)
  }

  @Test
  fun `sui fondi intermedi della revisione il nero`() {
    for (ground in listOf(Color(0xFF1ED760), Color(0xFFA0A0A0), Color(0xFF888888))) {
      assertEquals("$ground", dark, fluidStoryInkOn(ground))
    }
  }

  @Test
  fun `l'inchiostro scelto non si legge mai peggio dell'altro`() {
    // Una scala di grigi e qualche tinta: dove sceglie, sceglie il migliore dei due.
    val grounds = (0..255 step 5).map { Color(it, it, it) } + listOf(
      Color(0xFF1ED760), Color(0xFF0B1E3F), Color(0xFFFFD6E3), Color(0xFFE53935), Color(0xFF1E88E5), Color(0xFFFFC107),
    )
    for (ground in grounds) {
      val ink = fluidStoryInkOn(ground)
      val other = if (ink == Color.White) dark else Color.White
      assertTrue("$ground: ${seen(ink, ground)} contro ${seen(other, ground)}", seen(ink, ground) >= seen(other, ground))
    }
  }

  @Test
  fun `sui fondi chiari e scuri di sempre non cambia niente`() {
    assertEquals(Color.White, fluidStoryInkOn(Color(0xFF0B1E3F)))
    assertEquals(Color.White, fluidStoryInkOn(Color(0xFF121212)))
    assertEquals(dark, fluidStoryInkOn(Color(0xFFFFD6E3)))
    assertEquals(dark, fluidStoryInkOn(Color.White))
  }

  @Test
  fun `le icone di sistema seguono l'inchiostro`() {
    // Chiaro: icone chiare (sotto è scuro). Scuro, anche all'87%: icone scure.
    assertTrue(fluidStoryInkIsLight(Color.White))
    assertTrue(fluidStoryInkIsLight(Color(0xFFF2F2F7)))
    assertFalse(fluidStoryInkIsLight(dark))
    assertFalse(fluidStoryInkIsLight(Color.Black))
    // L'inchiostro di serie su ogni fondo dice il lato giusto.
    assertFalse(fluidStoryInkIsLight(fluidStoryInkOn(Color(0xFF1ED760))))
    assertTrue(fluidStoryInkIsLight(fluidStoryInkOn(Color(0xFF0B1E3F))))
  }
}

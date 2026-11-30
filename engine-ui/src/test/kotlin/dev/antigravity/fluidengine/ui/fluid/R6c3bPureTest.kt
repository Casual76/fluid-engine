package dev.antigravity.fluidengine.ui.fluid

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * R6-C3b (review R6 W3, Opus 3) · Quanto velo resta col foglio tirato giù dal dito oltre il detent più basso: la parte del
 * foglio ancora in scena ([fluidSheetFingerVeil]).
 */
class R6c3bPureTest {
  @Test fun `il velo e la parte del foglio ancora in scena`() {
    assertEquals(1f, fluidSheetFingerVeil(0f, 800f), 0f)
    assertEquals(0.75f, fluidSheetFingerVeil(200f, 800f), 0.0001f)
    assertEquals(0.5f, fluidSheetFingerVeil(400f, 800f), 0.0001f)
    assertEquals(0f, fluidSheetFingerVeil(800f, 800f), 0f)
    assertEquals("oltre la sua altezza non c'è più", 0f, fluidSheetFingerVeil(1200f, 800f), 0f)
  }

  @Test fun `un foglio senza misura o un numero rotto lasciano il velo intero`() {
    assertEquals(1f, fluidSheetFingerVeil(100f, 0f), 0f)
    assertEquals(1f, fluidSheetFingerVeil(Float.NaN, 800f), 0f)
    assertEquals("sopra il detent più basso il dito non schiarisce", 1f, fluidSheetFingerVeil(-50f, 800f), 0f)
  }
}

package dev.antigravity.fluidengine.ui.fluid.toolbar

import org.junit.Assert.assertEquals
import org.junit.Test

/** R39-AC · Quanto puo' essere alto il campo in basso: lo spazio sotto il velo, ma mai meno di una riga intera. */
class R39AcFieldRoomTest {
  @Test fun `con lo spazio il campo resta sotto il velo, come prima`() {
    assertEquals(300, toolbarSearchFieldRoom(underVeilPx = 300, rowPx = 52, windowPx = 420))
    assertEquals(52, toolbarSearchFieldRoom(underVeilPx = 52, rowPx = 52, windowPx = 172))
  }

  @Test fun `senza posto per una riga vince la riga, anche col testo grande`() {
    for (veil in listOf(48, 16, 0, -40)) {
      assertEquals(52, toolbarSearchFieldRoom(veil, 52, 120))
      assertEquals(56, toolbarSearchFieldRoom(veil, 56, 120))
    }
  }

  @Test fun `mai oltre la finestra sopra la tastiera`() {
    assertEquals(40, toolbarSearchFieldRoom(-60, 52, 40))
    assertEquals(0, toolbarSearchFieldRoom(-60, 52, -10))
  }
}

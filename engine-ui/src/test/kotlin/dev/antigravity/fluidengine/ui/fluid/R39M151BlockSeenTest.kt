package dev.antigravity.fluidengine.ui.fluid

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · M-151. Quando un blocco del foglio data/ora (il calendario, la ruota dell'ora) conta come «comparso sullo schermo»:
 * quando la parte che se ne vede copre il suo mezzo, con un margine. Per la ruota il mezzo e' la fascia del valore scelto.
 */
class R39M151BlockSeenTest {
  private val margin = 32f

  @Test fun `un blocco tutto in vista e' visto`() {
    assertTrue(fluidDateTimeBlockSeen(top = 100f, bottom = 316f, visibleTop = 100f, visibleBottom = 316f, margin = margin))
    assertTrue(fluidDateTimeBlockSeen(top = 100f, bottom = 316f, visibleTop = 0f, visibleBottom = 700f, margin = margin))
  }

  @Test fun `un blocco tagliato sotto prima del mezzo non e' visto, e dal mezzo in poi si`() {
    // Ruota da 216: il mezzo e' a 108 dal bordo alto, cioe' a 208; serve la parte fino a 240.
    assertFalse(fluidDateTimeBlockSeen(top = 100f, bottom = 316f, visibleTop = 0f, visibleBottom = 150f, margin = margin))
    assertFalse(fluidDateTimeBlockSeen(top = 100f, bottom = 316f, visibleTop = 0f, visibleBottom = 239f, margin = margin))
    assertTrue(fluidDateTimeBlockSeen(top = 100f, bottom = 316f, visibleTop = 0f, visibleBottom = 240f, margin = margin))
  }

  @Test fun `un blocco tagliato sopra segue la stessa regola`() {
    // Il mezzo e' fuori vista (a -42): non visto. Il mezzo c'e' ma non il suo margine (8 contro 32): non visto. Il mezzo e il margine: visto.
    assertFalse(fluidDateTimeBlockSeen(top = -150f, bottom = 66f, visibleTop = 0f, visibleBottom = 66f, margin = margin))
    assertFalse(fluidDateTimeBlockSeen(top = -100f, bottom = 116f, visibleTop = 0f, visibleBottom = 116f, margin = margin))
    assertTrue(fluidDateTimeBlockSeen(top = -20f, bottom = 196f, visibleTop = 0f, visibleBottom = 196f, margin = margin))
  }

  @Test fun `un blocco piu' basso di due margini deve vedersi tutto`() {
    assertTrue(fluidDateTimeBlockSeen(top = 0f, bottom = 40f, visibleTop = 0f, visibleBottom = 40f, margin = margin))
    assertFalse(fluidDateTimeBlockSeen(top = 0f, bottom = 40f, visibleTop = 0f, visibleBottom = 39f, margin = margin))
    assertFalse(fluidDateTimeBlockSeen(top = 0f, bottom = 40f, visibleTop = 1f, visibleBottom = 40f, margin = margin))
  }

  @Test fun `un blocco del tutto fuori vista, o senza altezza, non e' visto`() {
    assertFalse(fluidDateTimeBlockSeen(top = 500f, bottom = 716f, visibleTop = 0f, visibleBottom = 0f, margin = margin))
    assertFalse(fluidDateTimeBlockSeen(top = 100f, bottom = 100f, visibleTop = 100f, visibleBottom = 100f, margin = margin))
    assertFalse(fluidDateTimeBlockSeen(top = 100f, bottom = 316f, visibleTop = 316f, visibleBottom = 100f, margin = margin))
  }
}

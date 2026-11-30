package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * R6-C3 (review R6 W3) · Le due parti pure delle correzioni: il detent come testo per lo stato salvato (Sol 3: il tipo e il
 * valore, non la posizione fra i detent) e i tratti visivi dei caratteri di una riga mista (Sol 2).
 */
class R6c3PureTest {
  @Test fun `ogni detent torna uguale dal suo testo`() {
    val detents = listOf(
      FluidSheetDetent.Medium,
      FluidSheetDetent.Large,
      FluidSheetDetent.Fraction(0.35f),
      FluidSheetDetent.Height(200.dp),
      FluidSheetDetent.Height(96.5.dp),
    )
    for (d in detents) assertEquals(d, fluidSheetDetentOfKey(fluidSheetDetentKey(d)))
    // Il saver pubblico dice la stessa cosa.
    for (d in detents) {
      val saved = with(FluidSheetDetent.Saver) { androidx.compose.runtime.saveable.SaverScope { true }.save(d) }!!
      assertEquals(d, FluidSheetDetent.Saver.restore(saved))
    }
  }

  @Test fun `un testo che non e' un detent non diventa un detent`() {
    assertNull(fluidSheetDetentOfKey(""))
    assertNull(fluidSheetDetentOfKey("1"))
    assertNull(fluidSheetDetentOfKey("height:alto"))
    assertNull(fluidSheetDetentOfKey("fraction:"))
  }

  @Test fun `i tratti visivi di un tratto rovesciato sono i riquadri dei caratteri uniti dove si toccano`() {
    // «ABC אבג» in un paragrafo da sinistra a destra: A B C e lo spazio da 0 a 60, poi il tratto ebraico ג ב א da destra.
    val boxes = floatArrayOf(
      0f, 15f, // A
      15f, 30f, // B
      30f, 45f, // C
      45f, 60f, // spazio
      90f, 105f, // א (il primo del tratto, a destra)
      75f, 90f, // ב
      60f, 75f, // ג
    )
    // Il testo vero con il fronte su ב: i caratteri prima, cioè A B C, lo spazio e א; il buco di ג ב resta fuori.
    assertArrayEquals(floatArrayOf(0f, 60f, 90f, 105f), revealMergeSpans(boxes, 0, 5), 0f)
    // ב e ג insieme sono un tratto solo, da 60 a 90.
    assertArrayEquals(floatArrayOf(60f, 90f), revealMergeSpans(boxes, 5, 7), 0f)
    // Tutta la riga: un tratto.
    assertArrayEquals(floatArrayOf(0f, 105f), revealMergeSpans(boxes, 0, 7), 0f)
  }

  @Test fun `i riquadri vuoti non fanno tratto e niente da unire da niente`() {
    val boxes = floatArrayOf(0f, 10f, 10f, 10f, 30f, 40f)
    assertArrayEquals(floatArrayOf(0f, 10f, 30f, 40f), revealMergeSpans(boxes, 0, 3), 0f)
    assertSame(EmptySpans, revealMergeSpans(boxes, 1, 2))
    assertSame(EmptySpans, revealMergeSpans(boxes, 2, 2))
  }
}

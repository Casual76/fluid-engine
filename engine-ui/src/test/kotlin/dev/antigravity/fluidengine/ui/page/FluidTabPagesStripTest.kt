package dev.antigravity.fluidengine.ui.page

import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * M5b · La striscia della pagina che esce col passo laterale di [FluidTabPages]: è la parte che la pagina in arrivo
 * (opaca, sopra) non copre ancora, ed è la sola che si disegna. Si controlla, fotogramma per fotogramma del passo, che la
 * striscia messa nello schermo sia esattamente la parte scoperta: non un pixel della pagina che esce sparisce dove si
 * vede, e niente si disegna dove è coperta.
 */
class FluidTabPagesStripTest {

  private val width = 1080f

  private fun check(direction: Int) {
    for (step in 0..28) {
      val time = step / 28f
      val (arriving, departing, _) = FluidPageMotion.peerFrame(time, FluidMotion.EaseEmphasized.transform(time), width, direction)
      val (left, right) = tabPagesLeavingStrip(width, arriving, departing, direction)
      // Nello schermo: la pagina che esce sta spostata di `departing`.
      val screenLeft = left + departing
      val screenRight = right + departing
      // Scoperto: da 0 a `arriving` se quella in arrivo viene da destra, da `width + arriving` a `width` se da sinistra.
      val uncoveredLeft = if (direction > 0) 0f else width + arriving
      val uncoveredRight = if (direction > 0) arriving else width
      assertEquals("verso $direction, t=$time: bordo sinistro", uncoveredLeft, screenLeft, 0.01f)
      assertEquals("verso $direction, t=$time: bordo destro", uncoveredRight, screenRight, 0.01f)
    }
  }

  @Test fun `la pagina in arrivo da destra lascia scoperta la striscia di sinistra`() = check(1)

  @Test fun `la pagina in arrivo da sinistra lascia scoperta la striscia di destra`() = check(-1)

  @Test fun `all'inizio la striscia è il 13 per cento, alla fine niente`() {
    val (a0, d0, _) = FluidPageMotion.peerFrame(0f, 0f, width, 1)
    val (l0, r0) = tabPagesLeavingStrip(width, a0, d0, 1)
    assertEquals(FluidMotion.PeerSlideFraction * width, r0 - l0, 0.01f)
    val (a1, d1, _) = FluidPageMotion.peerFrame(1f, 1f, width, 1)
    val (l1, r1) = tabPagesLeavingStrip(width, a1, d1, 1)
    assertEquals(0f, r1 - l1, 0.01f)
  }
}

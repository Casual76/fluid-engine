package dev.antigravity.fluidengine.ui.fluid

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToLong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R2, il minore di F8.11: il tempo degli sfondi vivi ricomincia da zero ogni [FluidLiveBackgroundDefaults.WrapSeconds].
 * Perché il salto non si veda, in quel tempo ogni onda deve fare un numero intero di giri. Le frequenze sono quelle del
 * disegno ([FluidLiveRates], che `CanvasLive` usa): aloni (x e y), creste e loro increspatura, stelle.
 */
class F8p11LiveBackgroundWrapTest {
  @Test
  fun `al ritorno a zero ogni onda ha fatto giri interi`() {
    val wrap = FluidLiveBackgroundDefaults.WrapSeconds.toDouble()
    val frequencies = FluidLiveRates.all()
    // Tre aloni (x e y) e tre creste, l'increspatura, sette ritmi di stelle.
    assertEquals(17, frequencies.size)
    for (f in frequencies) {
      val turns = f * wrap / (2 * PI)
      // Un millesimo di giro: sotto il decimo di pixel anche per l'alone più largo (14% della pagina).
      assertTrue("$f rad/s in $wrap s: $turns giri", abs(turns - turns.roundToLong()) < 1e-3)
    }
  }
}

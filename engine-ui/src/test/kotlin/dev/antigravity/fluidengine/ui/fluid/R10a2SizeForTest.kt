package dev.antigravity.fluidengine.ui.fluid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R10-A2 · Una scala sola: la taglia d'ambiente dei tasti ([LocalFluidGlassSize]) diventa quella del tasto pieno con
 * [FluidButtonDefaults.sizeFor]. Regular resta il medio di sempre: dove nessuno dà una taglia, niente cambia.
 */
class R10a2SizeForTest {
  @Test fun laTagliaDAmbienteDiventaQuellaDelTastoPieno() {
    assertEquals(FluidButtonSize.Small, FluidButtonDefaults.sizeFor(FluidGlassSize.Compact))
    assertEquals(FluidButtonSize.Medium, FluidButtonDefaults.sizeFor(FluidGlassSize.Regular))
    assertEquals(FluidButtonSize.Large, FluidButtonDefaults.sizeFor(FluidGlassSize.Large))
  }

  @Test fun laScalaVaNelloStessoVersoDelVetro() {
    val heights = FluidGlassSize.entries.map { FluidButtonDefaults.height(FluidButtonDefaults.sizeFor(it)).value }
    assertTrue("$heights", heights.zipWithNext().all { (a, b) -> a < b })
  }
}

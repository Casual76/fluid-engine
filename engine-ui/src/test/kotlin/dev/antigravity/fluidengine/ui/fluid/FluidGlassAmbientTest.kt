package dev.antigravity.fluidengine.ui.fluid

import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics as ResourceOptics
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * F9.15c · La regola della vita d'ambiente ([FluidGlassAmbient.allowed]): solo sul gradino più alto della scala
 * automatica del vetro. È il permesso con cui la Perla di Aria respira a riposo anche da media e da piccola (scelta di
 * Alessio del 30 novembre 2026). Il risparmio energetico non si guarda qui: fa già scendere il vetro a `Ridotto`
 * (`GlassQualityPolicy`), e lo provano le prove della politica.
 */
class FluidGlassAmbientTest {
  @Test
  fun `la vita d'ambiente c'e solo sul gradino Pieno del vetro`() {
    for (optics in ResourceOptics.entries) {
      assertEquals("gradino $optics", optics == ResourceOptics.Full, glassAmbientAllowed(optics))
    }
  }

  @Test
  fun `i gradini bassi non la concedono mai`() {
    assertEquals(false, glassAmbientAllowed(ResourceOptics.Reduced))
    assertEquals(false, glassAmbientAllowed(ResourceOptics.Protected))
    assertEquals(true, glassAmbientAllowed(ResourceOptics.Full))
  }
}

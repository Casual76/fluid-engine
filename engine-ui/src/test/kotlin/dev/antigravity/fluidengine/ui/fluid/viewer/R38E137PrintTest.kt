package dev.antigravity.fluidengine.ui.fluid.viewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · E-137 di Pampa Archive · **«Stampa» spegnibile per visore.** Fino alla R37 l'unico modo era non dare il nome del
 * file (senza nome il visore non aggiunge la sua stampa); e la stampa dell'app (`FluidViewerFileActions.print`) o quella
 * del pannello di prima restavano. Con `FluidViewerPolicy(print = false)` la regola vince su tutte e tre. Lato puro; il
 * visore intero è in `sample` (`R38E137E139ViewerPolicyTest`).
 *
 * Rossa sulla base `cf4862a0` per compilazione (`printAllowed` non c'era).
 */
class R38E137PrintTest {
  private val strings = FluidViewerStrings()
  private val noop: () -> Unit = {}
  private fun labels(entries: List<ViewerFileEntry>) = entries.map { it.label }

  @Test fun `di serie la stampa del visore e quella dell'app ci sono, come prima`() {
    val viewer = viewerFileMenuEntries(FluidViewerFileActions(share = noop), emptyList(), print = noop, onInfo = noop,
      dockLabels = emptySet(), strings = strings)
    assertTrue("Stampa" in labels(viewer))
    val app = viewerFileMenuEntries(FluidViewerFileActions(print = noop), emptyList(), print = null, onInfo = noop,
      dockLabels = emptySet(), strings = strings)
    assertTrue("Stampa" in labels(app))
  }

  @Test fun `con la stampa spenta non c'e' ne' quella del visore, ne' quella dell'app, ne' quella del pannello di prima`() {
    val entries = viewerFileMenuEntries(FluidViewerFileActions(share = noop, print = noop),
      legacy = listOf(FluidViewerInfoAction("Stampa", noop), FluidViewerInfoAction("Salva in Download", noop)),
      print = noop, onInfo = noop, dockLabels = emptySet(), strings = strings, printAllowed = false)
    assertEquals(listOf("Condividi", "Salva in Download", "Informazioni"), labels(entries))
  }

  @Test fun `la regola del visore - di serie stampa e non sigilla, e due regole uguali sono uguali`() {
    val default = FluidViewerPolicy()
    assertTrue(default.print)
    assertFalse(default.sealed)
    assertEquals(FluidViewerPolicy.Default, default)
    assertEquals(FluidViewerPolicy(sealed = true, print = false), FluidViewerPolicy(sealed = true, print = false))
    assertEquals(FluidViewerPolicy(sealed = true, print = false).hashCode(), FluidViewerPolicy(sealed = true, print = false).hashCode())
    assertEquals("FluidViewerPolicy(sealed=true, print=false)", FluidViewerPolicy(sealed = true, print = false).toString())
  }
}

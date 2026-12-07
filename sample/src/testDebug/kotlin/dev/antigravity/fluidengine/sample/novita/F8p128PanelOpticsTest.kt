@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassPanelTextFrostMax
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.glassPanelOpticsForText
import dev.antigravity.fluidengine.ui.fluid.glassSizedOptics
import dev.antigravity.fluidengine.ui.glass.field.glassRecipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.128 · M-125: l'ottica del pannello che segue il testo di sistema ([glassPanelOpticsForText]), nei numeri. Il pannello
 * vero, col corpo del vetro che la riceve, è [F8p128PanelTextFrostTest].
 *
 * Non compila sulla base (la funzione è nuova): il rosso sulla base lo dà [F8p128PanelTextFrostTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p128PanelOpticsTest {
  @Test fun `l'ottica del pannello segue il testo solo sopra il 100 per cento, e solo nella sfocatura`() {
    val stock = GlassDefaults.panelOptics(overSharpPage = true)
    for (scale in floatArrayOf(Float.NaN, Float.POSITIVE_INFINITY, 0.5f, 0.85f, 1f)) {
      assertSame("testo ${scale}: l'ottica di serie, la stessa", stock, glassPanelOpticsForText(stock, scale))
    }
    val doubled = glassPanelOpticsForText(stock, 2f)
    assertEquals(stock.blurScale * 2f, doubled.blurScale, 1e-5f)
    assertEquals("solo la sfocatura cambia", stock.copy(blurScale = doubled.blurScale), doubled)
    assertEquals(stock.blurScale * GlassPanelTextFrostMax, glassPanelOpticsForText(stock, 3f).blurScale, 1e-5f)

    // Liquid: la ricetta del pannello Cartelle (300 × 780 dp) raddoppia la smerigliatura, il velo resta.
    val liquid1 = glassRecipe(GlassRole.Modal, 300f, 780f, darkSide = false, optics = stock)
    val liquid2 = glassRecipe(GlassRole.Modal, 300f, 780f, darkSide = false, optics = doubled)
    assertEquals("Liquid, smerigliatura doppia", liquid1.blurDp * 2f, liquid2.blurDp, liquid1.blurDp * 1e-3f)
    assertEquals("Liquid, il velo resta", liquid1.veilColor, liquid2.veilColor)
    assertEquals("Liquid, la mescola resta", liquid1.mix, liquid2.mix, 1e-6f)
    assertTrue("Liquid, la cattura non sale di risoluzione (${liquid1.captureScale} → ${liquid2.captureScale})",
      liquid2.captureScale <= liquid1.captureScale)

    // Il vetro di prima (Classic): il raggio di partenza raddoppia. La regola della taglia lo allarga poi fin dove la lente
    // lo copre (il margine della cattura resta fermo): a testo di serie il pannello largo è già sopra il suo raggio di
    // partenza, e il doppio non è il doppio del raggio finale. Mai più piccolo, e almeno il doppio di quello di partenza.
    val density = 2.625f
    val base = 2.5f * density
    val classic1 = glassSizedOptics(stock, base, 1f, 1f, 300f * density, density)
    val classic2 = glassSizedOptics(doubled, base, 1f, 1f, 300f * density, density)
    assertTrue("Classic, il raggio non cala col testo (${classic1.blurPx} → ${classic2.blurPx})",
      classic2.blurPx >= classic1.blurPx)
    assertTrue("Classic, almeno il doppio del raggio di partenza (${base * stock.blurScale} → ${classic2.blurPx})",
      classic2.blurPx >= base * stock.blurScale * 2f - 1e-3f)
    println(
      "F8p128PanelTextFrost ricetta | Liquid ${liquid1.blurDp} → ${liquid2.blurDp} dp, velo ${liquid1.veilColor}, " +
        "cattura ${liquid1.captureScale} → ${liquid2.captureScale}, margine ${liquid1.paddingDp} → ${liquid2.paddingDp} dp | " +
        "Classic ${classic1.blurPx / density} → ${classic2.blurPx / density} dp",
    )
  }
}

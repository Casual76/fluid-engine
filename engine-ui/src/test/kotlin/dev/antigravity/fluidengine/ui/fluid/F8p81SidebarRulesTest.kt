package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.81 (M-97, D-84 di Pampa Mail) · Le regole pure della barra laterale con le sezioni: le soglie (da 600 dp al posto
 * della pillola, da 840 dp aperta accanto alla pagina), le misure del vetro e della colonna, i nomi che compaiono solo
 * quando il vetro ha fatto posto, e il numero per `FluidDrawer(startInset)`.
 */
internal class F8p81SidebarRulesTest {
  @Test fun sottoI600dpRestaLaPillolaDa600LaBarraAOgniLarghezza() {
    for (keepRail in listOf(false, true)) {
      assertEquals(AdaptiveForm.Bottom, adaptiveForm(599.dp, sidebar = false, keepRail, sections = true))
      assertEquals(AdaptiveForm.Sections, adaptiveForm(600.dp, sidebar = false, keepRail, sections = true))
      assertEquals(AdaptiveForm.Sections, adaptiveForm(999.dp, sidebar = true, keepRail, sections = true))
      assertEquals(AdaptiveForm.Sections, adaptiveForm(1400.dp, sidebar = true, keepRail, sections = true))
    }
    // Senza la barra dichiarata le forme di prima, tali e quali.
    assertEquals(AdaptiveForm.Rail, adaptiveForm(700.dp, sidebar = false))
    assertEquals(AdaptiveForm.Top, adaptiveForm(1200.dp, sidebar = false))
    assertEquals(AdaptiveForm.Rail, adaptiveForm(1200.dp, sidebar = false, keepRailOnWideScreens = true))
  }

  @Test fun apertaAccantoAllaPaginaDa840dpSeLAppNonLaRipiega() {
    assertFalse(fluidSidebarDocked(839.dp, collapsed = false))
    assertTrue(fluidSidebarDocked(840.dp, collapsed = false))
    assertTrue(fluidSidebarDocked(1205.dp, collapsed = false))
    assertFalse(fluidSidebarDocked(1205.dp, collapsed = true))
    assertEquals(840.dp, FluidNavigationSidebarDefaults.DockedFrom)
    assertEquals(FluidPaneDefaults.MediumBreakpoint, FluidNavigationSidebarDefaults.From)
  }

  @Test fun ilVetroELaColonnaVannoDalRailAllaBarraAperta() {
    // Ripiegata è il rail: 84 dp di vetro, 112 di colonna. Aperta è la barra laterale: 280 di vetro, 304 di colonna.
    assertEquals(84f, fluidSidebarWidth(0f).value, .01f)
    assertEquals(280f, fluidSidebarWidth(1f).value, .01f)
    assertEquals(FluidPaneSizes().rail.value, fluidSidebarColumn(0f).value, .01f)
    assertEquals(304f, fluidSidebarColumn(1f).value, .01f)
    // A metà corsa, a metà strada; fuori scala si ferma ai bordi.
    assertEquals(182f, fluidSidebarWidth(.5f).value, .01f)
    assertEquals(208f, fluidSidebarColumn(.5f).value, .01f)
    assertEquals(84f, fluidSidebarWidth(-1f).value, .01f)
    assertEquals(304f, fluidSidebarColumn(2f).value, .01f)
    // La colonna resta sempre più larga del vetro col suo margine: la pagina non passa mai sotto la barra accanto.
    for (i in 0..20) {
      val t = i / 20f
      assertTrue(fluidSidebarColumn(t) >= fluidSidebarWidth(t) + FluidNavigationSidebarDefaults.Margin * 2)
    }
  }

  @Test fun iNomiArrivanoQuandoIlVetroHaFattoPosto() {
    assertEquals(0f, fluidSidebarInk(0f), 0f)
    assertEquals(0f, fluidSidebarInk(.4f), 0f)
    assertEquals(.5f, fluidSidebarInk(.7f), .001f)
    assertEquals(1f, fluidSidebarInk(1f), 0f)
    var last = 0f
    for (i in 0..100) {
      val ink = fluidSidebarInk(i / 100f)
      assertTrue(ink >= last)
      last = ink
    }
  }

  @Test fun ilPannelloAccantoAllaBarraCominciaDopoLaBarraRipiegata() {
    val options = FluidAdaptiveNavigationOptions(sidebar = FluidNavigationSidebar())
    assertEquals(0.dp, options.railInset(599.dp))
    assertEquals(FluidPaneSizes().rail, options.railInset(600.dp))
    assertEquals(FluidPaneSizes().rail, options.railInset(1300.dp))
    // Senza la barra, come prima: il rail fino a 999 dp, niente oltre.
    assertEquals(FluidPaneSizes().rail, FluidAdaptiveNavigationOptions().railInset(999.dp))
    assertEquals(0.dp, FluidAdaptiveNavigationOptions().railInset(1000.dp))
  }

  @Test fun laMollaEQuellaDelPannelloEDellePagine() {
    assertEquals(FluidMotion.DrawerTravel, FluidSidebarTravel)
  }
}

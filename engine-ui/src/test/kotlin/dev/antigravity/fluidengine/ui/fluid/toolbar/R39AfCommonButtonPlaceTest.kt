package dev.antigravity.fluidengine.ui.fluid.toolbar

import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.fluid.icons.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39-AF · Quando un tasto comune a due pagine resta lo stesso tasto, e quando esce e rinasce: la tabellina di
 * `toolbar.md`, «Stesso `id` non basta». Lo stesso `id` è metà della condizione: conta anche dove lo si dichiara.
 */
class R39AfCommonButtonPlaceTest {
  private val noop: () -> Unit = {}

  private fun row(vararg ids: String): FluidToolbarResolved {
    val bar = buildFluidToolbar(null) {
      for (id in ids) when {
        id == "nuovo" -> primary(id, FluidIcons.Add, id, onClick = noop)
        id.startsWith("inizio:") -> button(id.removePrefix("inizio:"), FluidIcons.Check, id, onClick = noop,
          placement = FluidToolbarPlacement.Leading)
        else -> button(id, FluidIcons.Search, id, onClick = noop)
      }
    }
    val model = fluidToolbarModel(bar, textWidthDp = { 0f }, tintOf = { fluidToolbarTint(it, Color.Blue, Color.Red) })
    return resolveFluidToolbar(model, 400f, metrics = fluidToolbarMetrics())
  }

  private fun refresh(from: FluidToolbarResolved, to: FluidToolbarResolved) =
    diffFluidToolbar(from, to).elements.filter { (it.to ?: it.from)!!.item.id == "aggiorna" }

  private fun stays(from: FluidToolbarResolved, to: FluidToolbarResolved): Boolean =
    refresh(from, to).singleOrNull()?.change == FluidToolbarElementChange.Matched

  @Test fun `dichiarato per ultimo resta fermo, quanti che siano i tasti nuovi`() {
    val from = row("aggiorna")
    val to = row("cerca", "filtra", "aggiorna")
    assertTrue(stays(from, to))
    assertEquals("fermo al suo posto", from.element("aggiorna")!!.leftDp, to.element("aggiorna")!!.leftDp, 0.01f)
  }

  @Test fun `dichiarato in testa, con due tasti nuovi dopo di lui, esce e rinasce`() {
    val change = refresh(row("aggiorna"), row("aggiorna", "cerca", "filtra"))
    assertEquals(setOf(FluidToolbarElementChange.Dematerialize, FluidToolbarElementChange.Materialize),
      change.map { it.change }.toSet())
  }

  @Test fun `con un tasto solo dopo di lui scivola, e anche col piu tinto`() {
    for (to in listOf(row("aggiorna", "cerca"), row("aggiorna", "nuovo"))) {
      assertTrue(stays(row("aggiorna"), to))
      assertTrue(refresh(row("aggiorna"), to).single().moved)
    }
  }

  @Test fun `due tasti comuni che si scambiano l'ordine escono e rinascono`() {
    assertFalse(stays(row("cerca", "aggiorna"), row("aggiorna", "cerca")))
    assertTrue(stays(row("cerca", "aggiorna"), row("cerca", "aggiorna")))
  }

  @Test fun `da un lato all'altro della barra non è lo stesso tasto`() {
    assertFalse(stays(row("aggiorna"), row("inizio:aggiorna")))
  }

  @Test fun `la distanza che fa rinascere è una volta e mezza un tasto, 69 dp`() {
    assertEquals(69f, fluidToolbarMetrics().buttonWidthDp * 1.5f, 0.01f)
  }
}

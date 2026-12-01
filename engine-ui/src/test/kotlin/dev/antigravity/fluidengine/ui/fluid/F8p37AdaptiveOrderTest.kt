package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import org.junit.Assert.assertArrayEquals
import org.junit.Test

/**
 * F8.37 · Il posto delle voci nella capsula della tab bar in alto: la ricerca in fondo (la ricerca «fissata» di iPadOS),
 * le altre nell'ordine dell'elenco. Nella colonna resta l'ordine dell'elenco.
 */
class F8p37AdaptiveOrderTest {
  private fun item(route: String, role: FluidTabRole = FluidTabRole.Standard) = FluidTabItem(route, route, Icons.Rounded.Home, role = role)

  @Test fun `senza ricerca e' l'elenco com'e'`() {
    assertArrayEquals(intArrayOf(0, 1, 2), adaptiveAcrossOrder(listOf(item("a"), item("b"), item("c"))))
    assertArrayEquals(intArrayOf(), adaptiveAcrossOrder(emptyList()))
  }

  @Test fun `la ricerca va in fondo, le altre scorrono di un posto`() {
    val search = item("cerca", FluidTabRole.Search)
    assertArrayEquals(intArrayOf(2, 0, 1), adaptiveAcrossOrder(listOf(search, item("a"), item("b"))))
    assertArrayEquals(intArrayOf(0, 2, 1), adaptiveAcrossOrder(listOf(item("a"), search, item("b"))))
    assertArrayEquals(intArrayOf(0, 1, 2), adaptiveAcrossOrder(listOf(item("a"), item("b"), search)))
    // La prominente non si sposta: nella capsula in alto è una voce come le altre.
    assertArrayEquals(intArrayOf(2, 0, 1), adaptiveAcrossOrder(listOf(search, item("p", FluidTabRole.Prominent), item("b"))))
  }
}

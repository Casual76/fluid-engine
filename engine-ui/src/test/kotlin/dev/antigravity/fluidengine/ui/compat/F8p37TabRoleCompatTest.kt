package dev.antigravity.fluidengine.ui.compat

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.antigravity.fluidengine.ui.fluid.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/*
 * F8.37 · Il ruolo delle voci (`FluidTabItem.role`) e la ricerca nella navigazione adattiva e nella tab bar a elenco.
 * Le firme di prima restano quelle: `FluidTabItem` per posizione con tre, quattro e cinque argomenti, la scomposizione in
 * quattro, `FluidAdaptiveNavigation(items, route, onSelect, modifier, onReselect) { … }` e la tab bar a elenco per
 * posizione. Le firme nuove si raggiungono solo con `searchActivation` (senza valore di serie), per nome.
 */

@Composable
internal fun AdaptiveCallsAsBeforeF8p37(items: List<FluidTabItem>, scroll: FluidFloatingTabBarScrollConnection, log: MutableList<String>) {
  FluidAdaptiveNavigation(items, "home", {}) { Box(Modifier) }
  FluidAdaptiveNavigation(items, "home", { log += it.route }, Modifier, { log += "re:" + it.route }) { Box(Modifier) }
  FluidAdaptiveNavigation(items = items, selectedRoute = null, onSelect = {}, content = { Text("pagina") })
  FluidFloatingTabBar(items, "home", {}, scroll)
  FluidFloatingTabBar(items, "home", {}, scroll, null, Modifier, { log += "re" })
}

@Composable
internal fun AdaptiveCallsWithSearchF8p37(items: List<FluidTabItem>, scroll: FluidFloatingTabBarScrollConnection) {
  FluidAdaptiveNavigation(
    items, "home", {},
    searchActivation = FluidTabSearchActivation.SearchTabSelection,
    searchBarContent = { field -> Box(field) },
  ) { Box(Modifier) }
  FluidAdaptiveNavigation(items, "home", {}, searchActivation = FluidTabSearchActivation.Automatic) { Box(Modifier) }
  FluidFloatingTabBar(items, "home", {}, scroll, searchActivation = FluidTabSearchActivation.SearchTabSelection,
    searchBarContent = { field -> Box(field) })
}

class F8p37TabRoleCompatTest {

  @Test
  fun `FluidTabItem - il ruolo in coda, normale di serie`() {
    val three = FluidTabItem("home", "Home", Icons.Rounded.Home)
    val five = FluidTabItem("home", "Home", Icons.Rounded.Home, null, null)
    assertEquals(FluidTabRole.Standard, three.role)
    assertEquals(three, five)
    val search = FluidTabItem("cerca", "Cerca", Icons.Rounded.Search, role = FluidTabRole.Search)
    assertEquals(FluidTabRole.Search, search.role)
    assertEquals(search, FluidTabItem("cerca", "Cerca", Icons.Rounded.Search, null, null, FluidTabRole.Search))
    assertEquals(FluidTabRole.Standard, search.copy(role = FluidTabRole.Standard).role)
    // La scomposizione di prima (quattro componenti) resta quella.
    val (route, label, icon, badge) = search
    assertEquals(listOf("cerca", "Cerca", Icons.Rounded.Search), listOf(route, label, icon))
    assertNull(badge)
  }
}

package dev.antigravity.fluidengine.sample.novita

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabRole
import dev.antigravity.fluidengine.ui.fluid.FluidTabSearchActivation
import dev.antigravity.fluidengine.ui.fluid.fluidChromePages
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.History
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow

// R39 · E-155 (Pampa Archive, 14/12) · La scheda «Cerca» di un archivio sul tablet in orizzontale: la navigazione adattiva con
// la ricerca (`searchBarContent` e `FluidTabSearchActivation.SearchTabSelection`), le pagine delle schede tenute vive
// (`FluidTabPages`) e una `FluidScreen(title = "Cerca", search = null)` con una fila di chip in cima. Il tasto ☰ della capsula
// in alto apre la barra laterale: la fascia sopra le pagine si stringe (la capsula va di lato) mentre la colonna della pagina
// si restringe. Il titolo grande «Cerca» deve restare fermo rispetto ai chip, durante la corsa e dopo, allineato a sinistra
// con lo spazio di serie fra titolo e chip. La scena c'è due volte: la pagina da sola, e dentro una pagina di un host
// (`FluidNavHost`), dove la barra in alto e la copia del titolo le disegna l'host (come il guscio di Pampa Mail).

internal val R39TitleBandSection = NewElementSection(
  pack = "R39",
  title = "Titolo grande e fascia del tablet",
  scenes = listOf(
    NewElementScene(
      "titolo-fascia-tablet", "Cerca su tablet, barra laterale",
      "Pampa Archive (E-155) · Sul tablet in orizzontale tocca ☰ nella capsula in alto: la barra laterale si apre, la fascia " +
        "si stringe e il titolo «Cerca» resta fermo sopra i chip, allineato a sinistra",
    ) { onBack -> R39TabletSearchScene(onBack) },
    NewElementScene(
      "titolo-fascia-tablet-host", "Cerca su tablet, dentro un host",
      "Pampa Archive (E-155) · La stessa scheda dentro una pagina di un host, che disegna la barra in alto: il titolo resta " +
        "fermo sopra i chip anche lì",
    ) { onBack -> R39TabletSearchScene(onBack, inHost = true) },
  ),
  detail = "Il titolo grande che resta al suo posto mentre la fascia in alto del tablet cambia",
)

/** I tag delle prove. */
internal object R39TitleBandTags {
  const val Chips = "r39-e155:chip"
  const val Navigation = "r39-e155:navigazione"
}

private val R39Destinations = listOf(
  FluidTabItem("cerca", "Cerca", FluidIcons.Search, filledIcon = FluidIcons.Filled.Search, role = FluidTabRole.Search),
  FluidTabItem("recenti", "Recenti", FluidIcons.History, filledIcon = FluidIcons.Filled.History),
  FluidTabItem("sfoglia", "Sfoglia", FluidIcons.Folder),
)

private val R39Filters = listOf("Documenti", "Foto", "PDF", "Ricevute", "Lavoro", "Casa")

/** La scena: [inHost] mette la navigazione dentro la pagina di un host, come il guscio di un'app con un host solo. */
@Composable
internal fun R39TabletSearchScene(onBack: () -> Unit, inHost: Boolean = false, initialRoute: String = "cerca") {
  if (!inHost) {
    R39TabletArchive(onBack, initialRoute)
    return
  }
  val controller = rememberFluidNavController()
  FluidNavHost(controller, "zone") {
    composable("zone") { R39TabletArchive(onBack, initialRoute) }
  }
}

@Composable
private fun R39TabletArchive(onBack: () -> Unit, initialRoute: String) {
  var route by rememberSaveable { mutableStateOf(initialRoute) }
  var query by rememberSaveable { mutableStateOf("") }
  FluidAdaptiveNavigation(
    items = R39Destinations,
    selectedRoute = route,
    onSelect = { route = it.route },
    modifier = Modifier.background(MaterialTheme.colorScheme.background).navigationBarsPadding()
      .testTag(R39TitleBandTags.Navigation),
    searchActivation = FluidTabSearchActivation.SearchTabSelection,
    searchBarContent = { field ->
      FluidSearchField(query, { query = it }, field, placeholder = "Cerca nell'archivio", autoFocus = false)
    },
  ) { _ ->
    FluidTabPages(selected = route, modifier = Modifier.fluidChromePages()) { key ->
      when (key) {
        "cerca" -> R39SearchTab(onBack)
        "sfoglia" -> FluidScreen(title = "Sfoglia", onBack = onBack) {
          item(key = "cartelle") {
            R39Rows(listOf("Casa" to "12 file", "Salute" to "8 file", "Lavoro" to "31 file", "Documenti" to "20 file"))
          }
        }
        else -> FluidScreen(title = "Recenti", onBack = onBack) {
          item(key = "file") {
            R39Rows(listOf("Fattura luce.pdf" to "Ieri", "Referto analisi.pdf" to "Lunedì", "Busta paga.pdf" to "1 dicembre"))
          }
        }
      }
    }
  }
}

/** La scheda «Cerca» vuota: la fila dei chip in cima, sotto il titolo grande, e una nota. */
@Composable
private fun R39SearchTab(onBack: () -> Unit) {
  var chosen by rememberSaveable { mutableStateOf<String?>(null) }
  FluidScreen(title = "Cerca", onBack = onBack, search = null) {
    item(key = "chip") {
      Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag(R39TitleBandTags.Chips),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        for (filter in R39Filters) FluidChip(filter, chosen == filter, { chosen = if (chosen == filter) null else filter })
      }
    }
    item(key = "nota") {
      FluidSectionFootnote(
        text = "Scrivi nel campo in alto. Tocca ☰ nella capsula: la barra laterale si apre e il titolo resta sopra i chip.",
      )
    }
  }
}

@Composable
private fun R39Rows(rows: List<Pair<String, String>>) {
  FluidListGroup {
    rows.forEachIndexed { index, (title, subtitle) ->
      if (index > 0) FluidListDivider()
      FluidListRow(title = title, subtitle = subtitle, onClick = {})
    }
  }
}

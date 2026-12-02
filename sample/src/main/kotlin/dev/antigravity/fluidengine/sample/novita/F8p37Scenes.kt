package dev.antigravity.fluidengine.sample.novita

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabRole
import dev.antigravity.fluidengine.ui.fluid.FluidTabSearchActivation
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.History
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow

// F8.37 · Il tondo della ricerca nella navigazione adattiva (domanda 1 di Pampa Archive). Un archivio con tre voci,
// «Recenti», «Sfoglia» e «Cerca», dichiarate una volta sola con `FluidAdaptiveNavigation`: sul telefono la ricerca è il
// tondo a destra della pillola e si allunga nel campo; sul tablet è una riga del rail e della barra laterale, la lente in
// fondo alla tab bar in alto, e il campo sta in cima alla pagina. F8.45 (E-27): sul telefono, scorrendo «Recenti» in giù
// la pillola si rimpicciolisce da sé, come la barra a DSL; l'app non collega niente.

internal val F8p37Section = NewElementSection(
  pack = "F8.37",
  title = "Ricerca nella navigazione adattiva",
  scenes = listOf(
    NewElementScene(
      "ricerca-adattiva", "Archivio con la ricerca",
      "Pampa Archive · Sul telefono il tondo della ricerca accanto alla pillola, che si allunga nel campo; sul tablet la " +
        "lente in fondo alla tab bar in alto, una riga del rail e della barra laterale, e il campo in cima alla pagina. " +
        "Scorrendo in giù la pillola si rimpicciolisce, e torna grande in su o in cima",
    ) { onBack -> F8p37AdaptiveSearchScene(onBack) },
  ),
  detail = "Il tondo della ricerca anche con la navigazione che si adatta a telefono e tablet",
)

/** I tag delle prove. */
internal object F8p37Tags {
  const val Navigation = "f8-37:navigazione"

  fun file(name: String): String = "f8-37:file:$name"
}

// «Cerca» per prima, come la ricerca in cima alla barra laterale delle app Apple su iPad: sul telefono resta il tondo a
// destra e nella tab bar in alto la lente in fondo, perché il posto lo decide il ruolo.
private val F8p37Destinations = listOf(
  FluidTabItem("cerca", "Cerca", FluidIcons.Search, filledIcon = FluidIcons.Filled.Search, role = FluidTabRole.Search),
  FluidTabItem("recenti", "Recenti", FluidIcons.History, filledIcon = FluidIcons.Filled.History),
  FluidTabItem("sfoglia", "Sfoglia", FluidIcons.Folder),
)

private class ArchiveFile(val name: String, val folder: String, val date: String)

private val ArchiveFiles = listOf(
  ArchiveFile("Fattura luce novembre.pdf", "Casa", "28 nov"),
  ArchiveFile("Contratto d'affitto.pdf", "Casa", "21 nov"),
  ArchiveFile("Referto analisi.pdf", "Salute", "19 nov"),
  ArchiveFile("Foto del passaporto.jpg", "Documenti", "14 nov"),
  ArchiveFile("Ricevuta farmacia.png", "Salute", "9 nov"),
  ArchiveFile("Bolletta gas ottobre.pdf", "Casa", "3 nov"),
  ArchiveFile("Garanzia lavatrice.pdf", "Casa", "27 ott"),
  ArchiveFile("Busta paga ottobre.pdf", "Lavoro", "25 ott"),
  // F8.45 (E-27 di Pampa Archive): abbastanza documenti perché «Recenti» scorra anche su un telefono alto, e si veda la
  // pillola che si rimpicciolisce scorrendo in giù e torna grande in su.
  ArchiveFile("Libretto dell'auto.pdf", "Documenti", "20 ott"),
  ArchiveFile("Polizza casa 2026.pdf", "Casa", "16 ott"),
  ArchiveFile("Certificato vaccinale.pdf", "Salute", "11 ott"),
  ArchiveFile("Busta paga settembre.pdf", "Lavoro", "25 set"),
  ArchiveFile("Scontrino occhiali.jpg", "Salute", "18 set"),
  ArchiveFile("Bolletta acqua estate.pdf", "Casa", "12 set"),
  ArchiveFile("Carta d'identità.jpg", "Documenti", "2 set"),
  ArchiveFile("Iscrizione palestra.pdf", "Salute", "28 ago"),
  ArchiveFile("Modello 730.pdf", "Lavoro", "30 lug"),
  ArchiveFile("Ricevuta condominio.pdf", "Casa", "15 lug"),
)

@Composable
internal fun F8p37AdaptiveSearchScene(onBack: () -> Unit) {
  var route by rememberSaveable { mutableStateOf("recenti") }
  var query by rememberSaveable { mutableStateOf("") }
  FluidAdaptiveNavigation(
    items = F8p37Destinations,
    selectedRoute = route,
    onSelect = { route = it.route },
    // Lo sfondo prima del margine della barra di navigazione, come nella posta di «Elementi dinamici».
    modifier = Modifier.background(MaterialTheme.colorScheme.background).navigationBarsPadding()
      .testTag(F8p37Tags.Navigation),
    searchActivation = FluidTabSearchActivation.SearchTabSelection,
    searchBarContent = { field ->
      FluidSearchField(query, { query = it }, field, placeholder = "Cerca nell'archivio", autoFocus = false)
    },
  ) { _ ->
    when (route) {
      "cerca" -> ArchiveSearch(query, onBack)
      "sfoglia" -> ArchiveFolders(onBack)
      else -> ArchiveRecent(onBack)
    }
  }
}

@Composable
private fun ArchiveRecent(onBack: () -> Unit) {
  FluidScreen(title = "Recenti", onBack = onBack) {
    item(key = "file") { ArchiveGroup(ArchiveFiles) }
    item(key = "nota") {
      FluidSectionFootnote(
        text = "Tocca la lente: sul telefono il tondo si allunga nel campo e Indietro torna qui. Scorrendo in giù la pillola " +
          "si rimpicciolisce, e torna grande in su o in cima. Sul tablet la lente sta in fondo alla tab bar in alto e il " +
          "campo compare in cima alla pagina; aprendo la barra laterale la ricerca è una riga.",
      )
    }
  }
}

@Composable
private fun ArchiveFolders(onBack: () -> Unit) {
  FluidScreen(title = "Sfoglia", onBack = onBack) {
    item(key = "cartelle") {
      FluidListGroup {
        ArchiveFiles.map { it.folder }.distinct().forEachIndexed { index, folder ->
          if (index > 0) FluidListDivider()
          val count = ArchiveFiles.count { it.folder == folder }
          FluidListRow(title = folder, subtitle = if (count == 1) "1 documento" else "$count documenti", onClick = {})
        }
      }
    }
  }
}

@Composable
private fun ArchiveSearch(query: String, onBack: () -> Unit) {
  val words = query.trim()
  val found = if (words.isEmpty()) ArchiveFiles.take(3) else ArchiveFiles.filter { words.lowercase() in it.name.lowercase() }
  FluidScreen(title = "Ricerca", onBack = onBack) {
    item(key = "risultati") {
      if (found.isEmpty()) FluidSectionFootnote(text = "Nessun documento per «$words».")
      else ArchiveGroup(found)
    }
    item(key = "nota") {
      FluidSectionFootnote(text = if (words.isEmpty()) "Suggeriti: gli ultimi documenti aperti." else "${found.size} risultati.")
    }
  }
}

@Composable
private fun ArchiveGroup(files: List<ArchiveFile>) {
  FluidListGroup {
    files.forEachIndexed { index, file ->
      if (index > 0) FluidListDivider()
      FluidListRow(
        title = file.name,
        subtitle = "${file.folder} · ${file.date}",
        modifier = Modifier.testTag(F8p37Tags.file(file.name)),
        onClick = {},
      )
    }
  }
}

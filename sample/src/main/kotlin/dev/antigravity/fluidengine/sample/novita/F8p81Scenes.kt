package dev.antigravity.fluidengine.sample.novita

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailSizes
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationPrimaryAction
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationSidebar
import dev.antigravity.fluidengine.ui.fluid.FluidPaneSizes
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabBadge
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.icons.Archive
import dev.antigravity.fluidengine.ui.fluid.icons.Delete
import dev.antigravity.fluidengine.ui.fluid.icons.Drafts
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Layers
import dev.antigravity.fluidengine.ui.fluid.icons.Send
import dev.antigravity.fluidengine.ui.fluid.withWindowBreakpoint
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow

// F8.81 (M-97, D-84 di Pampa Mail) · «Posta su tablet»: la barra laterale che unisce le zone (Posta, Raccolte, Chat) e le
// cartelle delle caselle, aperta accanto alla posta in largo e ripiegata in icone quando un messaggio si apre accanto alla
// lista. La ricetta di barre.md, «Posta su tablet», è questa scena.

internal val F8p81Section = NewElementSection(
  pack = "F8.81",
  title = "Posta su tablet",
  scenes = listOf(
    NewElementScene(
      "posta-su-tablet", "Posta su tablet",
      "Su un tablet in orizzontale la barra laterale è aperta accanto alla posta in largo. Apri un messaggio: la barra si " +
        "ripiega in icone e il messaggio entra accanto alla lista. Il tasto ☰ la riapre sopra la pagina. Sul telefono resta " +
        "la pillola.",
    ) { onBack -> F8p81TabletMailScene(onBack) },
  ),
  detail = "La barra laterale che unisce zone e cartelle, aperta o ripiegata in icone",
)

private val Zones = listOf(
  FluidTabItem("posta", "Posta", FluidIcons.Inbox),
  FluidTabItem("raccolte", "Raccolte", FluidIcons.Layers),
  FluidTabItem("chat", "Chat", FluidIcons.Forum, badge = FluidTabBadge.Dot),
)

/** I colori delle due caselle: arancio e blu, lontani fra loro (le riprese di F3.1: arancio e oliva si somigliavano). */
private val Work = Color(0xFFE0782B)
private val Home = Color(0xFF3A7BD5)

internal val F8p81Folders = listOf(
  FluidSidebarGroup("Tutte le caselle", listOf(FluidSidebarItem("tutte", "Posta in arrivo", FluidIcons.Inbox, detail = "12"))),
  FluidSidebarGroup(
    "Lavoro",
    listOf(
      FluidSidebarItem("lavoro", "Posta in arrivo", FluidIcons.Inbox, tint = Work, detail = "8"),
      FluidSidebarItem("lavoro-inviata", "Inviata", FluidIcons.Send, tint = Work),
      FluidSidebarItem("lavoro-archivio", "Archivio", FluidIcons.Archive, tint = Work),
    ),
    color = Work,
  ),
  FluidSidebarGroup(
    "Personale",
    listOf(
      FluidSidebarItem("personale", "Posta in arrivo", FluidIcons.Inbox, tint = Home, detail = "4"),
      FluidSidebarItem("personale-bozze", "Bozze", FluidIcons.Drafts, tint = Home),
      FluidSidebarItem("personale-cestino", "Cestino", FluidIcons.Delete, tint = Home),
    ),
    color = Home,
  ),
)

/** Lista e messaggio affiancati da 840 dp di finestra, come Pampa Mail (lista almeno 320 dp, il rail riservato). */
private val TabletMailSizes = FluidListDetailSizes(listMin = 320.dp)
  .withWindowBreakpoint(twoPaneFrom = 840.dp, reservedWidth = FluidPaneSizes().rail)

private val Subjects = listOf(
  "Biglietti per il treno", "Invito a cena", "Programma del concerto", "Ritiro del pacco", "Conferma del viaggio",
  "Orari della biblioteca", "Prenotazione del ristorante", "Rinnovo dell'abbonamento", "Appuntamento in officina",
  "Foto del fine settimana", "Preventivo per la bici", "Appunti della riunione", "Iscrizione al corso",
  "Libri da restituire", "Orari di dicembre", "Ricevuta del pagamento",
)

private fun folderTitle(key: String): String = when (key) {
  "tutte" -> "Posta in arrivo"
  else -> F8p81Folders.flatMap { group -> group.items.map { group to it } }.firstOrNull { it.second.key == key }
    ?.let { (group, item) -> "${item.label} · ${group.title}" } ?: "Posta in arrivo"
}

@Composable
private fun F8p81TabletMailScene(onBack: () -> Unit) {
  var route by rememberSaveable { mutableStateOf("posta") }
  var folder by rememberSaveable { mutableStateOf("tutte") }
  var selected by rememberSaveable { mutableStateOf<String?>(null) }
  var writing by rememberSaveable { mutableStateOf(false) }
  var subject by rememberSaveable { mutableStateOf("") }
  var draft by rememberSaveable { mutableStateOf("") }
  // L'ultimo messaggio aperto: resta nel pannello mentre esce, dopo «Indietro».
  var shown by remember { mutableStateOf<String?>(null) }
  selected?.let { if (shown != it) shown = it }
  val homeModifier = Modifier.background(MaterialTheme.colorScheme.background).navigationBarsPadding()
  if (writing) {
    FluidScreen(title = "Nuovo messaggio", onBack = { writing = false }, modifier = homeModifier) {
      item { FluidTextField(subject, { subject = it }, label = "Oggetto") }
      item { FluidTextField(draft, { draft = it }, label = "Messaggio", singleLine = false, minLines = 4) }
    }
    return
  }
  val ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary) }
  FluidAdaptiveNavigation(
    items = Zones,
    selectedRoute = route,
    onSelect = {
      route = it.route
      selected = null
    },
    modifier = homeModifier,
    options = FluidAdaptiveNavigationOptions(
      primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit) { writing = true },
      sidebar = FluidNavigationSidebar(
        groups = if (route == "posta") F8p81Folders else emptyList(),
        selectedKey = folder.takeIf { route == "posta" },
        onSelect = {
          folder = it.key
          route = "posta"
          selected = null
        },
        // La scelta di Alessio (D-84): con un messaggio aperto la barra si ripiega in icone.
        collapsed = selected != null,
        title = "Cartelle",
        ambient = ambient,
      ),
    ),
  ) { _ ->
    if (route != "posta") {
      val title = Zones.first { it.route == route }.label
      FluidScreen(title = title, onBack = onBack) {
        item { Text("Qui ci sono le $title.") }
      }
      return@FluidAdaptiveNavigation
    }
    // Indietro chiude prima il messaggio aperto accanto alla lista (la barra torna aperta), poi la scena.
    FluidBackHandler(enabled = selected != null) { selected = null }
    FluidListDetailScaffold(
      ambient = null,
      showDetail = selected != null,
      sizes = TabletMailSizes,
      list = { twoPane ->
        val message = selected
        if (!twoPane && message != null) {
          F8p81Message(message, onBack = { selected = null })
        } else {
          FluidScreen(title = folderTitle(folder), onBack = onBack) {
            item {
              FluidListGroup {
                val subjects = if (folder == "tutte") Subjects else Subjects.drop(folder.length % 5).take(9)
                subjects.forEachIndexed { index, subject ->
                  if (index > 0) FluidListDivider()
                  FluidListRow(
                    title = subject,
                    subtitle = "Ti mando un promemoria per la settimana prossima.",
                    selected = selected == subject,
                    onClick = { selected = subject },
                  )
                }
              }
            }
          }
        }
      },
      detail = {
        val message = shown
        if (message != null) F8p81Message(message, onBack = { selected = null })
      },
    )
  }
}

@Composable
private fun F8p81Message(subject: String, onBack: () -> Unit) {
  FluidScreen(title = subject, onBack = onBack) {
    item { Text("Ciao! Ti mando un promemoria per la settimana prossima. A presto.") }
  }
}

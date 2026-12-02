package dev.antigravity.fluidengine.sample.novita

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidDetailPlaceholder
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailSizes
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationPrimaryAction
import dev.antigravity.fluidengine.ui.fluid.FluidPaneSizes
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.withWindowBreakpoint
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow

internal val F8p51Section = NewElementSection(
  pack = "F8.51",
  title = "Navigazione della posta",
  scenes = listOf(
    NewElementScene(
      "posta-con-scrivi", "Posta con Scrivi",
      "Scorri sul telefono per vedere Scrivi restare fermo. Da 600 dp compare il rail e da 840 dp anche il messaggio. " +
        "Con il testo di sistema al 200% si legge per intero «Cartelle archiviate».",
    ) { onBack -> F8p51MailScene(onBack) },
  ),
  detail = "La pillola con Scrivi, il rail sugli schermi larghi e i messaggi affiancati",
)

private val MailTabs = listOf(
  FluidTabItem("posta", "Posta", FluidIcons.Inbox),
  FluidTabItem("cartelle", "Cartelle archiviate", FluidIcons.Folder),
)

private val MailSizes = FluidListDetailSizes(listMin = 320.dp)
  .withWindowBreakpoint(twoPaneFrom = 840.dp, reservedWidth = FluidPaneSizes().rail)

private val Subjects = listOf(
  "Biglietti per il treno", "Invito a cena", "Programma del concerto", "Ritiro del pacco", "Conferma del viaggio",
  "Orari della biblioteca", "Prenotazione del ristorante", "Rinnovo dell'abbonamento", "Appuntamento in officina",
  "Foto del fine settimana", "Preventivo per la bici", "Appunti della riunione", "Iscrizione al corso",
  "Libri da restituire", "Orari di dicembre", "Ricevuta del pagamento",
)

@Composable
private fun F8p51MailScene(onBack: () -> Unit) {
  var route by rememberSaveable { mutableStateOf("posta") }
  var selected by rememberSaveable { mutableStateOf<String?>(null) }
  var writing by rememberSaveable { mutableStateOf(false) }
  var subject by rememberSaveable { mutableStateOf("") }
  var draft by rememberSaveable { mutableStateOf("") }
  val tab = MailTabs.first { it.route == route }
  val homeModifier = Modifier.background(MaterialTheme.colorScheme.background).navigationBarsPadding()
  if (writing) {
    FluidScreen(title = "Nuovo messaggio", onBack = { writing = false }, modifier = homeModifier) {
      item { FluidTextField(subject, { subject = it }, label = "Oggetto") }
      item { FluidTextField(draft, { draft = it }, label = "Messaggio", singleLine = false, minLines = 4) }
    }
    return
  }
  FluidAdaptiveNavigation(
    items = MailTabs,
    selectedRoute = route,
    onSelect = {
      route = it.route
      selected = null
    },
    modifier = homeModifier,
    options = FluidAdaptiveNavigationOptions(
      keepRailOnWideScreens = true,
      primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit) { writing = true },
    ),
  ) { _ ->
    FluidListDetailScaffold(
      ambient = null,
      sizes = MailSizes,
      list = { twoPane ->
        val message = selected
        if (!twoPane && message != null) {
          F8p51Message(message, onBack = { selected = null })
        } else {
          FluidScreen(title = tab.label, onBack = onBack) {
            item {
              FluidListGroup {
                val subjects = if (route == "posta") Subjects else Subjects.takeLast(4)
                subjects.forEachIndexed { index, subject ->
                  if (index > 0) FluidListDivider()
                  FluidListRow(
                    title = subject,
                    subtitle = "Ti mando un promemoria.",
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
        val message = selected
        if (message == null) {
          FluidDetailPlaceholder(title = "Scegli un messaggio", message = "Il messaggio si apre qui.")
        } else {
          F8p51Message(message)
        }
      },
    )
  }
}

@Composable
private fun F8p51Message(subject: String, onBack: (() -> Unit)? = null) {
  FluidScreen(title = subject, onBack = onBack) {
    item { Text("Ciao! Ti mando un promemoria. A presto.") }
  }
}

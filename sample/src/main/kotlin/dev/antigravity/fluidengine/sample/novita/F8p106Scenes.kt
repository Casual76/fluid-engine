package dev.antigravity.fluidengine.sample.novita

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationAction
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import kotlinx.coroutines.launch

// F8.106 · L'avviso con «Annulla» in basso (D-90 di Alessio, M-109 di Pampa Mail), nella pagina «Elementi nuovi»: una
// posta finta con la pillola delle schede e un mini player sopra di lei, come Fluidify. «Archivia» pubblica l'avviso
// «Archiviata · Annulla», che compare in basso sopra il mini player; «Avviso senza azione» resta in alto come sempre;
// «Due di fila» mostra la seconda archiviazione che prende il posto della prima; il campo apre la tastiera, e l'avviso le
// sta sopra. La lista scorre sotto: la pillola si piega e l'avviso la segue.

internal val F8p106Section = NewElementSection(
  pack = "F8.106",
  title = "Avvisi in basso",
  scenes = listOf(
    NewElementScene(
      "avviso-in-basso", "Avviso con Annulla in basso",
      "Una posta finta con la pillola e un mini player. «Archivia» mostra «Archiviata · Annulla» in basso, vicino al " +
        "pollice, sopra il mini player; «Avviso senza azione» resta in alto. Scorri la lista o apri il campo: l'avviso " +
        "resta sopra la pillola e sopra la tastiera.",
    ) { onBack -> F8p106NoticeScene(onBack) },
  ),
  detail = "L'avviso con «Annulla» vicino al pollice, sopra la pillola, il mini player e la tastiera",
)

/** I tag delle prove della scena. */
internal object F8p106Tags {
  const val Pill = "f8p106:pillola"
  const val MiniPlayer = "f8p106:mini-player"
  const val Field = "f8p106:campo"
}

/** Le parole della scena, uguali nelle prove. */
internal object F8p106Words {
  const val Archive = "Archivia"
  const val Archived = "Archiviata"
  const val Undo = "Annulla"
  const val Restored = "Ripristinata"
  const val Plain = "Avviso senza azione"
  const val Synced = "Posta aggiornata"
  const val Twice = "Due di fila"
}

@Composable
internal fun F8p106NoticeScene(onBack: () -> Unit) {
  val host = LocalFluidNotificationHostState.current
  val scope = rememberCoroutineScope()
  val tabScroll = rememberFluidFloatingTabBarScrollConnection()
  var tab by remember { mutableStateOf("posta") }
  var archived by remember { mutableIntStateOf(0) }
  var restored by remember { mutableIntStateOf(0) }
  var draft by remember { mutableStateOf("") }
  fun archive() {
    val n = ++archived
    scope.launch {
      host?.show(
        FluidNotification(
          id = "f8p106-archivia-$n", title = "", message = F8p106Words.Archived, tone = FluidNotificationTone.Success,
          replaceGroup = "f8p106-archivia",
          inlineActions = listOf(FluidNotificationAction(F8p106Words.Undo) { restored++ }),
        ),
      )
    }
  }
  Box(Modifier.fillMaxSize().nestedScroll(tabScroll)) {
    FluidScreen(
      title = "Posta",
      subtitle = if (restored > 0) "${F8p106Words.Restored}: $restored" else "Archiviate: $archived",
      onBack = onBack,
      extraBottomPadding = FluidFloatingTabBarDefaults.contentInsetWithAccessory(MiniPlayerHeight),
    ) {
      item(key = "azioni") {
        FluidListGroup {
          FluidListRow(title = F8p106Words.Archive, subtitle = "«Archiviata · Annulla» compare in basso", onClick = ::archive)
          FluidListDivider()
          FluidListRow(
            title = F8p106Words.Plain, subtitle = "Informa e basta: resta in alto, come sempre",
            onClick = {
              scope.launch {
                host?.show(FluidNotification(id = "f8p106-info-${System.nanoTime()}", title = "Posta", message = F8p106Words.Synced))
              }
            },
          )
          FluidListDivider()
          FluidListRow(title = F8p106Words.Twice, subtitle = "La seconda archiviazione prende il posto della prima", onClick = {
            archive()
            archive()
          })
        }
      }
      item(key = "campo") {
        FluidTextField(value = draft, onValueChange = { draft = it }, placeholder = "Scrivi qui: la tastiera sale", modifier = Modifier.fillMaxWidth().testTag(F8p106Tags.Field))
      }
      item(key = "nota") {
        FluidSectionFootnote("Con «Riduci movimento» l'avviso compare al suo posto senza viaggio. Tirato su si apre, spinto giù se ne va.")
      }
      item(key = "intestazione") { FluidSectionHeader(title = "Messaggi") }
      items(30, key = { "riga-$it" }) { index ->
        FluidListGroup {
          FluidListRow(title = "Messaggio ${index + 1}", subtitle = "Una riga per scorrere sotto l'avviso")
        }
      }
    }
    FluidFloatingTabBar(
      selectedTabKey = tab,
      scrollConnection = tabScroll,
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .navigationBarsPadding()
        .padding(horizontal = FluidFloatingTabBarDefaults.HorizontalMargin)
        .padding(bottom = FluidFloatingTabBarDefaults.BottomMargin)
        .testTag(F8p106Tags.Pill),
      expandedAccessory = { modifier, _ -> MiniPlayer(modifier) },
      inlineAccessory = { modifier, _ -> MiniPlayer(modifier) },
    ) {
      tab(key = "posta", title = { Text("Posta") }, icon = { FluidIcon(FluidIcons.Inbox, null) }, onClick = { tab = "posta" })
      tab(key = "impostazioni", title = { Text("Impostazioni") }, icon = { FluidIcon(FluidIcons.Settings, null) }, onClick = { tab = "impostazioni" })
    }
  }
}

private val MiniPlayerHeight = 48.dp

/** Il mini player finto sopra la pillola: un titolo, come quello di Fluidify. */
@Composable
private fun MiniPlayer(modifier: Modifier) {
  Box(modifier.fillMaxWidth().height(MiniPlayerHeight).testTag(F8p106Tags.MiniPlayer), contentAlignment = Alignment.CenterStart) {
    Text("In riproduzione · Canzone finta", modifier = Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelLarge)
  }
}

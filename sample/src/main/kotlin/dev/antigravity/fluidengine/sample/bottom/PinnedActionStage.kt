package dev.antigravity.fluidengine.sample.bottom

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidStandaloneAnchor
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop

/** Il tag del palco, per le prove. */
internal const val PinnedActionStageTag = "bottom-pinned-stage"

/**
 * Il tasto azione fermo accanto alla pillola (F8.39, richiesta M-04 di Pampa Mail): tre zone come in una casella di posta
 * (Posta, Cerca, Chat) e «Scrivi» al bordo finale.
 *
 * Con «Scrivi fermo» il tasto resta nello stesso posto e alla stessa taglia (62 dp) a barra aperta e ripiegata, come
 * «Scrivi» nella Mail di iOS 26 mentre la barra si ripiega; la scheda ripiegata va verso l'inizio. Con «Scrivi segue la
 * barra» e' il tasto di sempre, che a barra ripiegata si stringe accanto alla scheda e passa a 52 dp: il confronto.
 * La barra si ripiega col tasto o scorrendo l'elenco del palco. Le parole dei tasti sono diverse da quelle del palco
 * della tab bar ([TabBarStage]), perche' le prove della pagina le cercano per testo.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PinnedActionStage() {
  var selected by rememberSaveable { mutableStateOf("Posta") }
  var pinned by rememberSaveable { mutableStateOf(true) }
  var writes by rememberSaveable { mutableIntStateOf(0) }
  val scroll = rememberFluidFloatingTabBarScrollConnection()
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      FluidButton(text = if (scroll.isInline) "Riapri la barra di Posta" else "Ripiega la barra di Posta",
        onClick = { if (scroll.isInline) scroll.expand() else scroll.inline() })
      FluidButton(text = if (pinned) "Scrivi segue la barra" else "Scrivi fermo", onClick = { pinned = !pinned })
    }
    val backdrop = rememberGlassBackdrop()
    Box(
      Modifier.fillMaxWidth().height(320.dp).clip(ContinuousCornerShape(FluidRadius.Group))
        .consumeWindowInsets(WindowInsets.safeDrawing).testTag(PinnedActionStageTag),
    ) {
      Box(
        Modifier.fillMaxSize().glassBackdropSource(backdrop).drawBehind {
          // Lo stesso fondale colorato del palco della tab bar: il vetro deve avere qualcosa da rifrangere.
          drawRect(Brush.linearGradient(listOf(Color(0xFF2E8B57), Color(0xFF3A7BD5), Color(0xFFE96443), Color(0xFFF5C451)),
            Offset.Zero, Offset(900f, 900f)))
        },
      ) {
        // Scorrendo verso il basso la barra si ripiega, risalendo si riapre: «Scrivi» non si muove.
        LazyColumn(
          Modifier.fillMaxSize().nestedScroll(scroll),
          contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 140.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          items(30) { i ->
            Text("Mail ${i + 1} — scorri per ripiegare la barra", color = Color.White, maxLines = 1,
              overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
          }
        }
      }
      FluidFloatingTabBar(
        selectedTabKey = selected, scrollConnection = scroll, backdrop = backdrop,
        modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = 432.dp).padding(horizontal = 14.dp, vertical = 16.dp),
      ) {
        tab("Posta", { Text("Posta") }, { FluidIcon(FluidIcons.Filled.Inbox, null) }, { selected = "Posta" })
        tab("Cerca", { Text("Cerca") }, { FluidIcon(FluidIcons.Search, null) }, { selected = "Cerca" })
        tab("Chat", { Text("Chat") }, { FluidIcon(FluidIcons.Filled.Forum, null) }, { selected = "Chat" })
        val write: () -> Unit = { writes++ }
        if (pinned) {
          standaloneTab(key = "Scrivi", icon = { FluidIcon(FluidIcons.Edit, "Scrivi") },
            anchor = FluidStandaloneAnchor.PinnedEnd, onClick = write)
        } else {
          standaloneTab(key = "Scrivi", icon = { FluidIcon(FluidIcons.Edit, "Scrivi") }, onClick = write)
        }
      }
    }
    Text("Zona · $selected · Scrivi toccato $writes volte", style = MaterialTheme.typography.labelLarge)
  }
}

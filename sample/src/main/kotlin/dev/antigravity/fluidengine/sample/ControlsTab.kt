package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidCheckbox
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidGlassTabs
import dev.antigravity.fluidengine.ui.fluid.FluidGlassTabsSize
import dev.antigravity.fluidengine.ui.fluid.FluidHeroMotif
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionMarkShape
import dev.antigravity.fluidengine.ui.fluid.FluidSwitch
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.Archive
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.CalendarMonth
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidMetricTile
import dev.antigravity.fluidengine.ui.theme.FluidTone
import androidx.compose.runtime.CompositionLocalProvider

/** Il laboratorio del tocco apre la scheda, seguito dalle prove dei singoli componenti. */
@Composable
internal fun ControlsTab(bottomInset: Dp) {
  val touchLab = remember { TouchLabState() }
  var segment by remember { mutableStateOf("Mese") }
  var adaptivePeriod by remember { mutableStateOf("Trimestre") }
  var adaptiveFilter by remember { mutableStateOf("Recenti") }
  var checkSync by remember { mutableStateOf(true) }
  var checkDigest by remember { mutableStateOf(false) }
  var checkPartial by remember { mutableStateOf(true) }
  var checkCircle by remember { mutableStateOf(true) }
  var chip by remember { mutableStateOf("Tutti") }
  var query by remember { mutableStateOf("") }

  FluidScreen(
    title = "Controlli",
    subtitle = "Dal tasto premuto ai controlli a gesto, alla luce e all’accessibilità del vetro.",
    extraBottomPadding = bottomInset,
    ambient = remember {
      FluidAmbient(tone = FluidHeroTone.Secondary, motif = FluidHeroMotif.Dots)
    },
  ) {
    touchLabItems(touchLab)

    hapticLabItems()
    item(key = "distortion-wave") { DistortionWaveDemo() }

    item(key = "segments-header") { FluidSectionHeader(title = "Segmenti") }
    item(key = "segments") {
      FluidCard(glass = true) {
        FluidSegmentedControl(
          options = listOf("Giorno", "Settimana", "Mese"),
          selected = segment,
          onSelect = { segment = it },
          label = { it },
        )
        Text(
          text = "Trascina la pastiglia per cambiare segmento.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    item(key = "glass-tabs-header") {
      FluidSectionHeader(
        title = "Tab adattivi",
        detail = "Si adatta al contenuto: la lente cambia larghezza fra parole corte e lunghe.",
      )
    }
    item(key = "glass-tabs") {
      val stageBackdrop = rememberGlassBackdrop()
      val stageBrush = remember {
        Brush.linearGradient(
          colors = listOf(Color(0xFF3A7BD5), Color(0xFFE96443), Color(0xFFF5C451), Color(0xFF2E8B57)),
          start = Offset.Zero,
          end = Offset(900f, 360f),
        )
      }
      FluidCard(glass = true) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          FluidGlassTabs(
            options = listOf("Oggi", "Trimestre", "Semestre", "Anno"),
            selected = adaptivePeriod,
            onSelect = { adaptivePeriod = it },
            label = { it },
          )
          FluidGlassTabs(
            options = listOf("Recenti", "In evidenza", "Archivio"),
            selected = adaptiveFilter,
            onSelect = { adaptiveFilter = it },
            size = FluidGlassTabsSize.Compact,
            icon = { option, _ ->
              FluidIcon(
                imageVector = when (option) {
                  "Recenti" -> FluidIcons.CalendarMonth
                  "In evidenza" -> FluidIcons.AutoAwesome
                  else -> FluidIcons.Archive
                },
                contentDescription = null,
              )
            },
            label = { it },
          )
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(76.dp)
              .clip(ContinuousCornerShape(FluidRadius.Card)),
            contentAlignment = Alignment.Center,
          ) {
            Box(
              modifier = Modifier
                .fillMaxSize()
                .glassBackdropSource(stageBackdrop)
                .drawBehind { drawRect(stageBrush) },
            )
            CompositionLocalProvider(LocalGlassBackdrop provides stageBackdrop) {
              FluidGlassTabs(
                options = listOf("Oggi", "Trimestre", "Anno"),
                selected = if (adaptivePeriod == "Semestre") "Trimestre" else adaptivePeriod,
                onSelect = { adaptivePeriod = it },
                label = { it },
              )
            }
          }
          Text(
            text = "Non a tutta larghezza: tocca o trascina la lente per vederla allargarsi e stringersi.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    item(key = "checkbox-header") {
      FluidSectionHeader(
        title = "Caselle di spunta",
        detail = "Pozzetto incassato, cappuccio di vetro calibrato e spunta disegnata fluida.",
      )
    }
    item(key = "checkbox") {
      FluidCard(glass = true) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          FluidCheckbox(
            checked = checkSync,
            onCheckedChange = { checkSync = it },
            label = "Sincronizza automaticamente",
            description = "Cappuccio di vetro calibrato e spunta progressiva.",
          )
          FluidCheckbox(
            checked = checkDigest,
            onCheckedChange = { checkDigest = it },
            label = "Riepilogo settimanale",
          )
          FluidCheckbox(
            checked = false,
            indeterminate = checkPartial,
            onCheckedChange = { checkPartial = !checkPartial },
            label = "Selezione parziale",
            description = "Tocca per passare fra indeterminato e spento.",
          )
          Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            FluidCheckbox(
              checked = checkCircle,
              onCheckedChange = { checkCircle = it },
              shape = FluidSelectionMarkShape.Circle,
              label = "Circolare",
            )
            FluidCheckbox(
              checked = true,
              onCheckedChange = {},
              enabled = false,
              label = "Disabilitata",
            )
          }
        }
      }
    }

    item(key = "chips-header") { FluidSectionHeader(title = "Pillole") }
    item(key = "chips") {
      FluidCard(glass = true) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("Tutti", "Letti", "Da leggere").forEach { option ->
            FluidChip(label = option, selected = chip == option, onClick = { chip = option })
          }
        }
      }
    }

    item(key = "field-header") { FluidSectionHeader(title = "Campo di testo") }
    item(key = "field") {
      FluidCard(glass = true) {
        FluidTextField(
          value = query,
          onValueChange = { query = it },
          placeholder = "Cerca",
        )
      }
    }

    item(key = "tiles-header") { FluidSectionHeader(title = "Piastrelle") }
    item(key = "tiles") {
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FluidMetricTile(
          label = "Media",
          value = "7,4",
          detail = "in salita",
          tone = FluidTone.Success,
          glass = true,
          modifier = Modifier.weight(1f),
        )
        FluidMetricTile(
          label = "Assenze",
          value = "3",
          detail = "da giustificare",
          tone = FluidTone.Warning,
          glass = true,
          modifier = Modifier.weight(1f),
        )
      }
    }

    // I buchi che le app dichiaravano (fase 12a): taglie dei tasti di vetro, messaggio toccabile,
    // campo segreto, barre leggibili, piastrella, stato vuoto, pannelli di vetro, aptica a viste.
    gapsDemoItems()
  }
}

@Composable
internal fun SwitchRow(
  label: String,
  checked: Boolean,
  enabled: Boolean = true,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      modifier = Modifier.weight(1f),
      style = MaterialTheme.typography.bodyLarge,
    )
    FluidSwitch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
  }
}

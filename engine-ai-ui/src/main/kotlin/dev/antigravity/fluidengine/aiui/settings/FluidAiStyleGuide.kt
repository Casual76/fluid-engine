package dev.antigravity.fluidengine.aiui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.keys.AiModelStyle
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiModelStyles
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import dev.antigravity.fluidengine.aiui.strings.fluidFormat
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.Bolt
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Mic
import dev.antigravity.fluidengine.ui.fluid.icons.Psychology
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow

/**
 * La scelta guidata (4.0, F9.12; strada B, scelta di Alessio del 29/11): **tre domande, poi Aria sceglie**. Prima lo stile
 * (Svelta, Equilibrata consigliata, Accurata), «Mando spesso foto e documenti» e «Solo modelli gratuiti»; poi il riepilogo
 * con i modelli di ogni compito sul servizio della chiave, «Va bene» o «Cambia qualcosa».
 *
 * La prima volta l'app la mette **dopo la chiave e il consenso**, come pagina della sua prima volta (con [showTitle] falso,
 * se la pagina ha gia' il titolo «Come vuoi Aria?»); nelle impostazioni la apre «Rifai la scelta guidata», in un foglio dal
 * basso. Non salva niente da se': [onDone] riceve la scelta con [AiModelStyleChoice.chosenAtMillis], e l'app la applica con
 * `AiSettingsStore.applyModelStyle` (i modelli di ogni servizio verificato, il ragionamento, la scelta). [onManual]
 * («Scelgo io i modelli») porta l'app alla pagina dei modelli.
 *
 * @param provider il servizio di tutti i compiti (di solito il primo verificato, [fluidAiPrimaryService]).
 * @param dictation la riga della dettatura nel riepilogo («Whisper Large v3 · Groq»); null non la mostra.
 */
@Composable
fun FluidAiStyleGuide(
  provider: ProviderId,
  catalogue: ModelCatalogue?,
  initial: AiModelStyleChoice,
  onDone: (AiModelStyleChoice) -> Unit,
  onManual: () -> Unit,
  modifier: Modifier = Modifier,
  strings: FluidAiSettingsStrings = FluidAiSettingsStrings(),
  glass: Boolean = true,
  dictation: String? = null,
  showTitle: Boolean = true,
  clock: () -> Long = System::currentTimeMillis,
) {
  // Come i fogli delle impostazioni (R5): la scelta a meta' e il passo tornano dopo una ricreazione.
  var choice by rememberSaveable(stateSaver = AiModelStyleChoiceSaver) { mutableStateOf(initial) }
  var summary by rememberSaveable { mutableStateOf(false) }
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    if (!summary) {
      if (showTitle) Heading(strings.guideTitle, strings.guideSubtitle)
      FluidListGroup(glass = glass) {
        AiModelStyle.entries.forEachIndexed { index, style ->
          if (index > 0) FluidListDivider()
          StyleRow(
            icon = when (style) {
              AiModelStyle.FAST -> FluidIcons.Bolt
              AiModelStyle.BALANCED -> FluidIcons.AutoAwesome
              AiModelStyle.ACCURATE -> FluidIcons.Psychology
            },
            title = FluidModelWords.style(style, strings),
            subtitle = FluidModelWords.styleDetail(style, strings),
            selected = choice.style == style,
            tag = if (style == AiModelStyle.BALANCED) strings.styleRecommended else null,
            strings = strings,
          ) { choice = choice.copy(style = style) }
        }
      }
      FluidSectionHeader(title = strings.guideMore)
      FluidListGroup(glass = glass) {
        FluidToggleRow(title = strings.mediaTitle, subtitle = strings.mediaDetail, checked = choice.mediaOften, onCheckedChange = { choice = choice.copy(mediaOften = it) })
        FluidListDivider()
        FluidToggleRow(title = strings.freeOnlyTitle, subtitle = strings.freeOnlyDetail, checked = choice.freeOnly, onCheckedChange = { choice = choice.copy(freeOnly = it) })
      }
      Buttons(strings.guideContinue, strings.guideManual, onPrimary = { summary = true }, onSecondary = onManual)
    } else {
      val plan = AiModelStyles.plan(provider, catalogue, choice)
      val free = if (choice.freeOnly) " · ${strings.freeOnlyTitle.lowercase()}" else ""
      Heading(strings.summaryTitle, FluidModelWords.style(choice.style, strings) + free)
      Text(
        fluidFormat(strings.summaryService, provider.label),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp),
      )
      FluidListGroup(glass = glass) {
        SummaryRow(FluidIcons.Forum, strings.taskChat, plan.chat, provider, catalogue, strings)
        FluidListDivider()
        SummaryRow(FluidIcons.Psychology, strings.taskDeep, plan.deep ?: plan.chat, provider, catalogue, strings)
        if (dictation != null) {
          FluidListDivider()
          FluidListRow(title = strings.taskStt, subtitle = dictation, disclosure = false, leading = { FluidIcon(FluidIcons.Mic, contentDescription = null) })
        }
      }
      Buttons(strings.summaryOk, strings.summaryChange, onPrimary = { onDone(choice.copy(chosenAtMillis = clock())) }, onSecondary = { summary = false })
    }
  }
}

/** La scelta in un `Bundle`: lo stile per nome, i due interruttori, quando, il consiglio. */
internal val AiModelStyleChoiceSaver: Saver<AiModelStyleChoice, Any> = listSaver<AiModelStyleChoice, Any>(
  save = { listOf<Any>(it.style.name, it.freeOnly, it.mediaOften, it.chosenAtMillis ?: -1L, it.tipShown) },
  restore = { saved ->
    AiModelStyleChoice(
      style = AiModelStyle.valueOf(saved[0] as String),
      freeOnly = saved[1] as Boolean,
      mediaOften = saved[2] as Boolean,
      chosenAtMillis = (saved[3] as Long).takeIf { it >= 0L },
      tipShown = saved[4] as Boolean,
    )
  },
)

@Composable
private fun Heading(title: String, subtitle: String) {
  Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

@Composable
private fun StyleRow(icon: ImageVector, title: String, subtitle: String, selected: Boolean, tag: String?, strings: FluidAiSettingsStrings, onClick: () -> Unit) {
  FluidListRow(
    title = title,
    subtitle = subtitle,
    onClick = onClick,
    disclosure = false,
    selected = selected,
    leading = { FluidIcon(icon, contentDescription = null) },
    labels = if (tag == null) null else ({ FluidModelTag(tag, accent = true) }),
    badge = if (selected) ({ FluidIcon(FluidIcons.Check, contentDescription = strings.chosen, tint = MaterialTheme.colorScheme.primary) }) else null,
  )
}

@Composable
private fun SummaryRow(icon: ImageVector, task: String, model: String?, provider: ProviderId, catalogue: ModelCatalogue?, strings: FluidAiSettingsStrings) {
  val info = model?.let { id -> catalogue?.chat?.firstOrNull { it.id == id } }
  val traits = info?.let { FluidModelWords.traits(provider, it, strings) }.orEmpty()
  FluidListRow(
    title = task,
    subtitle = model?.let { "${FluidModelWords.name(provider, it, catalogue, strings)} · ${FluidModelWords.cost(info, null, strings)}" } ?: strings.modelAsChat,
    disclosure = false,
    leading = { FluidIcon(icon, contentDescription = null) },
    labels = if (traits.isEmpty()) null else ({ traits.forEach { FluidModelTag(it) } }),
  )
}

@Composable
private fun Buttons(primary: String, secondary: String, onPrimary: () -> Unit, onSecondary: () -> Unit) {
  Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    FluidButton(text = primary, onClick = onPrimary, fillWidth = true)
    FluidButton(text = secondary, onClick = onSecondary, style = FluidButtonStyle.Plain, fillWidth = true)
  }
}

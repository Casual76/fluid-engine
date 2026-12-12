package dev.antigravity.fluidengine.aiui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import dev.antigravity.fluidengine.ui.fluid.FluidSheetScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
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
 * **In un foglio dal basso** ([inSheet], R6-C2): la scelta si dispone da se' con `FluidSheetScaffold`, coi margini dei
 * fogli, lo spazio della barra di sistema, il corpo che scorre e i due tasti fermi in fondo, interi anche col testo al
 * 130%. Va passato vero dentro `FluidGlassModalPortal` (le impostazioni lo fanno; il consiglio in chat di un'app pure);
 * il foglio del portale consegna il pannello e basta.
 *
 * @param provider il servizio di tutti i compiti (di solito il primo verificato, [fluidAiPrimaryService]).
 * @param dictation la riga della dettatura nel riepilogo («Whisper Large v3 · Groq»); si omette se cambia il filtro o se è null.
 * @param inSheet vero dentro un foglio dal basso: il titolo, i margini, lo scorrimento e i tasti fermi li mette la scelta.
 */
@Composable
fun FluidAiStyleGuide(
  provider: ProviderId,
  catalogue: ModelCatalogue?,
  initial: AiModelStyleChoice,
  onDone: (AiModelStyleChoice) -> Unit,
  onManual: () -> Unit,
  modifier: Modifier = Modifier,
  strings: FluidAiSettingsStrings = FluidAiSettingsStrings.of(fluidLanguage()),
  glass: Boolean = true,
  dictation: String? = null,
  showTitle: Boolean = true,
  clock: () -> Long = System::currentTimeMillis,
  inSheet: Boolean = false,
) {
  // Una didascalia fissa non può conoscere il prezzo dopo un cambio del filtro.
  StyleGuideContent(provider, catalogue, initial, onDone, onManual, modifier, strings, glass,
    { draft -> dictation.takeIf { draft.freeOnly == initial.freeOnly } }, showTitle, clock, inSheet)
}

@Composable
internal fun StyleGuideContent(
  provider: ProviderId,
  catalogue: ModelCatalogue?,
  initial: AiModelStyleChoice,
  onDone: (AiModelStyleChoice) -> Unit,
  onManual: () -> Unit,
  modifier: Modifier = Modifier,
  strings: FluidAiSettingsStrings = FluidAiSettingsStrings.of(fluidLanguage()),
  glass: Boolean = true,
  dictation: @Composable (AiModelStyleChoice) -> String?,
  showTitle: Boolean = true,
  clock: () -> Long = System::currentTimeMillis,
  inSheet: Boolean = false,
) {
  // Come i fogli delle impostazioni (R5): la scelta a meta' e il passo tornano dopo una ricreazione.
  var choice by rememberSaveable(stateSaver = AiModelStyleChoiceSaver) { mutableStateOf(initial) }
  var summary by rememberSaveable { mutableStateOf(false) }
  val title = if (summary) strings.summaryTitle else strings.guideTitle
  val subtitle = if (summary) styleLine(choice, strings) else strings.guideSubtitle
  val body: @Composable ColumnScope.() -> Unit = {
    if (!summary) {
      StyleStep(choice, strings, glass) { choice = it }
    } else {
      SummaryStep(provider, catalogue, choice, strings, glass, dictation(choice))
    }
  }
  val buttons: @Composable ColumnScope.() -> Unit = {
    if (!summary) {
      FluidButton(text = strings.guideContinue, onClick = { summary = true }, fillWidth = true)
      FluidButton(text = strings.guideManual, onClick = onManual, style = FluidButtonStyle.Plain, fillWidth = true)
    } else {
      FluidButton(text = strings.summaryOk, onClick = { onDone(choice.copy(chosenAtMillis = clock())) }, fillWidth = true)
      FluidButton(text = strings.summaryChange, onClick = { summary = false }, style = FluidButtonStyle.Plain, fillWidth = true)
    }
  }
  if (inSheet) {
    // R6-C2 (review R6, W2 Opus 1): nel foglio dal basso i margini e la barra di sistema del foglio, il corpo che scorre e i
    // due tasti fermi in fondo. Prima il foglio, alto al piu' 640 dp e senza scorrimento, lasciava «Scelgo io i modelli»
    // sotto il fondo e «Continua» sotto la barra dei gesti; col testo al 130% la scelta non si poteva finire.
    FluidSheetScaffold(title = title, modifier = modifier, message = subtitle, actions = buttons, content = body)
  } else {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      if (summary || showTitle) Heading(title, subtitle)
      body()
      Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = buttons)
    }
  }
}

/** «Accurata · solo modelli gratuiti»: la riga sotto il titolo del riepilogo. */
private fun styleLine(choice: AiModelStyleChoice, strings: FluidAiSettingsStrings): String =
  FluidModelWords.style(choice.style, strings) + if (choice.freeOnly) " · ${strings.freeOnlyTitle.lowercase()}" else ""

/** Il primo passo: i tre stili con la spunta, poi i due interruttori nell'ordine delle impostazioni (prima i gratuiti). */
@Composable
private fun ColumnScope.StyleStep(choice: AiModelStyleChoice, strings: FluidAiSettingsStrings, glass: Boolean, onChoice: (AiModelStyleChoice) -> Unit) {
  FluidListGroup(glass = glass) {
    AiModelStyle.entries.forEachIndexed { index, style ->
      if (index > 0) FluidListDivider()
      // R6-C2b: la stessa riga delle impostazioni (icona, nome, frase, «Consigliata», la spunta nel suo posto).
      FluidStyleRow(style, selected = choice.style == style, strings = strings) { onChoice(choice.copy(style = style)) }
    }
  }
  FluidSectionHeader(title = strings.guideMore)
  FluidListGroup(glass = glass) {
    // R6-C2 (Opus 6): lo stesso ordine delle impostazioni, prima i gratuiti, che valgono per tutti i servizi.
    FluidToggleRow(title = strings.freeOnlyTitle, subtitle = strings.freeOnlyDetail, checked = choice.freeOnly, onCheckedChange = { onChoice(choice.copy(freeOnly = it)) })
    FluidListDivider()
    FluidToggleRow(title = strings.mediaTitle, subtitle = strings.mediaDetail, checked = choice.mediaOften, onCheckedChange = { onChoice(choice.copy(mediaOften = it)) })
  }
}

/** Il riepilogo: il servizio della chiave e i modelli di ogni compito, col costo a parole. */
@Composable
private fun ColumnScope.SummaryStep(provider: ProviderId, catalogue: ModelCatalogue?, choice: AiModelStyleChoice, strings: FluidAiSettingsStrings, glass: Boolean, dictation: String?) {
  val plan = AiModelStyles.plan(provider, catalogue, choice)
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

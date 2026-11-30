package dev.antigravity.fluidengine.aiui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.keys.AiModelStyle
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiModelStyles
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelRouting
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import dev.antigravity.fluidengine.aiui.strings.fluidFormat
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.Cloud
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Mic
import dev.antigravity.fluidengine.ui.fluid.icons.Psychology
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.Tune
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import java.text.DateFormat
import java.util.Date

/**
 * Il servizio di tutti i compiti (4.0, F9.12; Alessio, domanda 3: «un servizio per tutti i compiti»): il primo verificato
 * dell'ordine della chat. Null senza chiavi verificate.
 */
fun fluidAiPrimaryService(state: FluidAiSettingsState): ProviderId? =
  state.settings.chatOrder.firstOrNull { it in state.verified } ?: state.verified.minByOrNull { it.ordinal }

/** Un segmento del controllo dello stile: i tre stili, e «Su misura» solo quando i modelli non seguono nessuno dei tre. */
internal enum class FluidStyleOption(val style: AiModelStyle?) {
  Fast(AiModelStyle.FAST),
  Balanced(AiModelStyle.BALANCED),
  Accurate(AiModelStyle.ACCURATE),
  Custom(null),
  ;

  companion object {
    fun of(style: AiModelStyle?): FluidStyleOption = entries.first { it.style == style }

    /** I segmenti da mostrare: «Su misura» compare solo quando e' lo stato di adesso. */
    fun shown(current: AiModelStyle?): List<FluidStyleOption> = if (current == null) entries else entries.filter { it != Custom }
  }
}

/** Il foglio aperto dalla sezione: un compito, il servizio, o la scelta guidata. */
internal enum class FluidAiTask { Chat, Deep, Stt, Router, Service, Guide }

/** Un'etichetta bassa a capsula accanto al titolo di una riga: «Consigliata», «Vede le foto». */
@Composable
internal fun FluidModelTag(text: String, accent: Boolean = false) {
  val scheme = MaterialTheme.colorScheme
  val tint = if (accent) scheme.primary else scheme.onSurfaceVariant
  Text(
    text,
    style = MaterialTheme.typography.labelMedium,
    color = tint,
    modifier = Modifier.background(tint.copy(alpha = if (accent) 0.14f else 0.10f), FluidCapsuleShape).padding(horizontal = 8.dp, vertical = 2.dp),
  )
}

/**
 * I modelli di Aria (4.0, F9.12; scelte di Alessio del 29/11, strada B): lo **stile** in cima (Svelta, Equilibrata, Accurata,
 * e «Su misura» quando un compito e' stato cambiato a mano), «Solo modelli gratuiti» e «Mando spesso foto e documenti»;
 * sotto, **cosa usa ogni compito** sul servizio di tutti i compiti (conversare; domande difficili, foto e documenti;
 * dettatura; e le righe dell'app, come la voce); in «Avanzate» **dietro le quinte**, su «Automatico» di serie; in fondo
 * «Rifai la scelta guidata». Ogni riga si apre in un foglio dal basso con tre modelli consigliati e poi tutto il catalogo.
 * Costi e quote a parole ([FluidModelWords]).
 */
@Composable
internal fun FluidAiModelStyleSection(
  state: FluidAiSettingsState,
  actions: FluidAiSettingsActions,
  strings: FluidAiSettingsStrings,
  options: FluidAiSettingsOptions,
  glass: Boolean,
  tasks: (@Composable ColumnScope.() -> Unit)?,
  clock: () -> Long = System::currentTimeMillis,
) {
  val primary = fluidAiPrimaryService(state) ?: return
  val settings = state.settings
  val catalogue = state.catalogues[primary]
  val choice = settings.modelStyle
  val current = AiModelStyles.current(settings, primary, catalogue)
  // R5 (Opus W3 4), come il picker di prima: il foglio aperto si salva e torna aperto dopo una ricreazione.
  var sheet by rememberSaveable { mutableStateOf<FluidAiTask?>(null) }
  fun applyStyle(next: AiModelStyleChoice) = actions.applyModelStyle(next.copy(chosenAtMillis = clock()))
  // Uno scelto a mano: lo stile resta quello che era, la persona ha scelto (niente consiglio in chat).
  fun chosenByHand() {
    if (!choice.chosen) actions.saveModelStyle(choice.copy(chosenAtMillis = clock()))
  }

  val chatId = settings.chatModel(primary)
  val deepId = settings.deepModel(primary) ?: chatId
  val sttProvider = settings.sttOrder.firstOrNull { it in state.verified } ?: primary
  val sttId = settings.sttModel(sttProvider)

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    FluidListGroup(glass = glass) {
      Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp)) {
        FluidSegmentedControl(
          options = FluidStyleOption.shown(current),
          selected = FluidStyleOption.of(current),
          onSelect = { option -> option.style?.let { style -> applyStyle(choice.copy(style = style)) } },
          label = { FluidModelWords.style(it.style, strings) },
        )
      }
      Text(
        FluidModelWords.styleDetail(current, strings),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
      )
      FluidListDivider()
      FluidToggleRow(
        title = strings.freeOnlyTitle,
        subtitle = strings.freeOnlyDetail,
        checked = choice.freeOnly,
        onCheckedChange = { applyStyle(choice.copy(style = current ?: choice.style, freeOnly = it)) },
      )
      if (options.tiers) {
        FluidListDivider()
        FluidToggleRow(
          title = strings.mediaTitle,
          subtitle = strings.mediaDetail,
          checked = choice.mediaOften,
          onCheckedChange = { applyStyle(choice.copy(style = current ?: choice.style, mediaOften = it)) },
        )
      }
    }

    FluidSectionHeader(title = strings.tasksTitle, detail = fluidFormat(strings.tasksDetail, primary.label))
    FluidListGroup(glass = glass) {
      if (state.verified.size > 1) {
        TaskRow(FluidIcons.Cloud, strings.serviceTitle, primary.label) { sheet = FluidAiTask.Service }
        FluidListDivider()
      }
      TaskRow(FluidIcons.Forum, strings.taskChat, modelLine(state, primary, chatId, catalogue, strings)) { sheet = FluidAiTask.Chat }
      if (options.tiers) {
        FluidListDivider()
        TaskRow(FluidIcons.Psychology, strings.taskDeep, modelLine(state, primary, deepId, catalogue, strings)) { sheet = FluidAiTask.Deep }
      }
      if (options.transcription) {
        FluidListDivider()
        val sttName = FluidModelWords.name(sttProvider, sttId, state.catalogues[sttProvider], strings)
        TaskRow(FluidIcons.Mic, strings.taskStt, "$sttName · ${sttProvider.label}") { sheet = FluidAiTask.Stt }
      }
      tasks?.invoke(this)
    }

    if (options.tiers) FluidSectionHeader(title = strings.advancedTitle)
    FluidListGroup(glass = glass) {
      if (options.tiers) {
        val automatic = AiModelStyles.routerIsAutomatic(settings, primary, catalogue)
        val routerId = settings.classifierModel(primary)
        val subtitle = if (automatic || routerId == null) {
          "${strings.automatic} · ${strings.taskRouterHint}"
        } else {
          fluidFormat(strings.chosenByYou, FluidModelWords.name(primary, routerId, catalogue, strings))
        }
        TaskRow(FluidIcons.Tune, strings.taskRouter, subtitle) { sheet = FluidAiTask.Router }
        FluidListDivider()
      }
      val refreshedAt = settings.modelsRefreshedAt[primary]
      TaskRow(
        FluidIcons.Refresh,
        strings.modelsRefresh,
        if (refreshedAt != null) {
          fluidFormat(strings.modelsRefreshedAt, DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(refreshedAt)))
        } else {
          strings.modelsNeverRead
        },
      ) { actions.refreshCatalogue(primary) }
    }

    if (options.styleGuide) {
      FluidListGroup(glass = glass) {
        FluidListRow(title = strings.guideAgain, subtitle = strings.guideAgainDetail, onClick = { sheet = FluidAiTask.Guide })
      }
    }
  }

  // Dichiarato sempre, mai dentro un `let`: smontarlo alla chiusura toglie l'animazione di uscita.
  FluidGlassModalPortal(
    item = sheet,
    onDismissRequest = { sheet = null },
    presentation = FluidGlassModalPresentation.Sheet,
    paneTitle = sheet?.let { sheetTitle(it, strings) },
  ) { task ->
    when (task) {
      FluidAiTask.Guide -> {
        FluidAiStyleGuide(
          provider = primary,
          catalogue = catalogue,
          initial = choice.copy(style = current ?: choice.style),
          onDone = { done -> actions.applyModelStyle(done); sheet = null },
          onManual = { sheet = null },
          strings = strings,
          glass = false,
          dictation = "${FluidModelWords.name(sttProvider, sttId, state.catalogues[sttProvider], strings)} · ${sttProvider.label}",
          clock = clock,
        )
        Spacer(Modifier.height(16.dp))
      }
      FluidAiTask.Service -> ServiceSheet(state, primary, strings) { chosen ->
        actions.setChatOrder(listOf(chosen) + settings.chatOrder.filter { it != chosen })
        // Il servizio nuovo segue lo stesso stile di prima.
        if (current != null && choice.chosen) actions.applyModelStyle(choice.copy(style = current))
        sheet = null
      }
      else -> TaskSheet(
        task = task,
        state = state,
        provider = if (task == FluidAiTask.Stt) sttProvider else primary,
        choice = choice,
        strings = strings,
        actions = actions,
        onPicked = { sheet = null; chosenByHand() },
      )
    }
  }
}

private fun sheetTitle(task: FluidAiTask, strings: FluidAiSettingsStrings): String = when (task) {
  FluidAiTask.Chat -> strings.sheetChatTitle
  FluidAiTask.Deep -> strings.sheetDeepTitle
  FluidAiTask.Stt -> strings.sheetSttTitle
  FluidAiTask.Router -> strings.taskRouter
  FluidAiTask.Service -> strings.serviceTitle
  FluidAiTask.Guide -> strings.guideTitle
}

/** «Qwen 3.8 27B · Gratis · oggi 12 di 1.000»: il nome e il costo a parole. */
private fun modelLine(state: FluidAiSettingsState, provider: ProviderId, id: String?, catalogue: ModelCatalogue?, strings: FluidAiSettingsStrings): String {
  if (id == null) return strings.modelAsChat
  val info = catalogue?.chat?.firstOrNull { it.id == id }
  return "${FluidModelWords.name(provider, id, catalogue, strings)} · ${FluidModelWords.cost(info, FluidModelWords.quota(state, provider, id), strings)}"
}

@Composable
private fun TaskRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
  FluidListRow(title = title, subtitle = subtitle, onClick = onClick, leading = { FluidIcon(icon, contentDescription = null) })
}

/** Il foglio del servizio: tutti i compiti usano lo stesso, gli altri fanno da riserva. */
@Composable
private fun ServiceSheet(state: FluidAiSettingsState, primary: ProviderId, strings: FluidAiSettingsStrings, onChoose: (ProviderId) -> Unit) {
  SheetHeading(strings.serviceTitle, strings.serviceDetail)
  FluidListGroup {
    val services = state.settings.chatOrder.filter { it in state.verified }
    services.forEachIndexed { index, provider ->
      if (index > 0) FluidListDivider()
      FluidListRow(
        title = provider.label,
        subtitle = state.catalogues[provider]?.let { FluidModelWords.name(provider, state.settings.chatModel(provider) ?: "", it, strings) } ?: "",
        onClick = { onChoose(provider) },
        disclosure = false,
        badge = if (provider == primary) ({ FluidIcon(FluidIcons.Check, contentDescription = strings.chosen, tint = MaterialTheme.colorScheme.primary) }) else null,
      )
    }
  }
  Spacer(Modifier.height(16.dp))
}

@Composable
private fun SheetHeading(title: String, detail: String) {
  Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
  Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
  Spacer(Modifier.height(8.dp))
}

/** Il foglio di un compito: tre consigliati per il servizio, poi tutto il catalogo con ricerca e filtri. */
@Composable
private fun TaskSheet(
  task: FluidAiTask,
  state: FluidAiSettingsState,
  provider: ProviderId,
  choice: AiModelStyleChoice,
  strings: FluidAiSettingsStrings,
  actions: FluidAiSettingsActions,
  onPicked: () -> Unit,
) {
  val settings = state.settings
  val catalogue = state.catalogues[provider]
  val tier = when (task) {
    FluidAiTask.Deep -> ModelTier.DEEP
    FluidAiTask.Router -> ModelTier.ROUTER
    else -> ModelTier.CHAT
  }
  val stt = task == FluidAiTask.Stt
  val selected = when (task) {
    FluidAiTask.Stt -> settings.sttModel(provider)
    FluidAiTask.Deep -> settings.deepModel(provider) ?: settings.chatModel(provider)
    else -> settings.model(provider, tier)
  }
  fun pick(id: String) {
    if (stt) actions.setSttModel(provider, id) else actions.setModel(provider, tier, id)
    onPicked()
  }
  val (title, detail) = when (task) {
    FluidAiTask.Chat -> strings.sheetChatTitle to strings.sheetChatDetail
    FluidAiTask.Deep -> strings.sheetDeepTitle to strings.sheetDeepDetail
    FluidAiTask.Stt -> strings.sheetSttTitle to strings.sheetSttDetail
    else -> strings.taskRouter to strings.sheetRouterDetail
  }
  SheetHeading(title, detail)
  var all by rememberSaveable(task) { mutableStateOf(false) }
  val models: List<ModelInfo> = if (stt) catalogue?.stt.orEmpty() else catalogue?.chat.orEmpty()
  if (!all) {
    val recommended = if (stt) models.take(3) else AiModelStyles.recommended(provider, catalogue, tier, choice)
    FluidSectionHeader(title = strings.recommendedForYou)
    FluidListGroup {
      if (task == FluidAiTask.Router) {
        val automatic = AiModelStyles.plan(provider, catalogue, choice).router
        FluidListRow(
          title = strings.automatic,
          subtitle = automatic?.let { FluidModelWords.name(provider, it, catalogue, strings) } ?: strings.taskRouterHint,
          onClick = { if (automatic != null) pick(automatic) },
          disclosure = false,
          badge = if (AiModelStyles.routerIsAutomatic(settings, provider, catalogue)) ({ Chosen(strings) }) else null,
        )
      }
      recommended.forEachIndexed { index, model ->
        if (index > 0 || task == FluidAiTask.Router) FluidListDivider()
        PickRow(state, provider, model, catalogue, selected = model.id == selected && task != FluidAiTask.Router, strings = strings) { pick(model.id) }
      }
    }
    if (models.size > recommended.size) {
      Spacer(Modifier.height(12.dp))
      FluidListGroup {
        FluidListRow(title = strings.allModels, subtitle = fluidFormat(strings.allModelsCount, models.size), onClick = { all = true })
      }
    }
  } else {
    FluidListGroup {
      FluidListRow(title = strings.backToRecommended, subtitle = "", onClick = { all = false }, disclosure = false)
    }
    Spacer(Modifier.height(8.dp))
    if (provider == ProviderId.OPENROUTER && !stt && catalogue != null) {
      FluidOpenRouterList(
        catalogue = catalogue,
        primary = selected,
        fallbacks = if (task == FluidAiTask.Chat) settings.openRouterFallbacks else emptyList(),
        withFallbacks = task == FluidAiTask.Chat,
        onPrimary = { id ->
          if (id in settings.openRouterFallbacks) actions.setOpenRouterFallbacks(FluidModelPicker.afterChoosingPrimary(settings.openRouterFallbacks, id))
          pick(id)
        },
        onFallbacks = actions.setOpenRouterFallbacks,
        strings = strings,
      )
    } else {
      FluidSimpleModelList(models = models, selected = selected, onSelect = { pick(it) }, strings = strings)
    }
  }
  Spacer(Modifier.height(16.dp))
}

@Composable
private fun Chosen(strings: FluidAiSettingsStrings) {
  FluidIcon(FluidIcons.Check, contentDescription = strings.chosen, tint = MaterialTheme.colorScheme.primary)
}

/** Un modello consigliato: il nome umano, cosa sa fare a etichette, il costo a parole; la spunta se e' quello di adesso. */
@Composable
private fun PickRow(
  state: FluidAiSettingsState,
  provider: ProviderId,
  model: ModelInfo,
  catalogue: ModelCatalogue?,
  selected: Boolean,
  strings: FluidAiSettingsStrings,
  onClick: () -> Unit,
) {
  val traits = FluidModelWords.traits(provider, model, strings)
  val cost = FluidModelWords.cost(model, FluidModelWords.quota(state, provider, model.id), strings)
  FluidListRow(
    title = FluidModelWords.name(provider, model.id, catalogue, strings),
    subtitle = if (ModelRouting.isRouter(provider, model.id)) "$cost · ${strings.freeRouterDetail}" else cost,
    onClick = onClick,
    disclosure = false,
    labels = if (traits.isEmpty()) null else ({ traits.forEach { FluidModelTag(it) } }),
    badge = if (selected) ({ Chosen(strings) }) else null,
  )
}

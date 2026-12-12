package dev.antigravity.fluidengine.aiui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.content.res.Configuration
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.aiui.R
import dev.antigravity.fluidengine.ai.provider.ModelKind
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.keys.AiModelFix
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
import dev.antigravity.fluidengine.ui.fluid.FluidSheetScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.fluidFormatLocale
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.Bolt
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
  state.settings.chatOrder.firstOrNull { it in state.chatServices } ?: state.chatServices.minByOrNull { it.ordinal }

/** L'icona di uno stile, la stessa nella scelta guidata e nelle impostazioni. */
internal fun fluidStyleIcon(style: AiModelStyle?): ImageVector = when (style) {
  AiModelStyle.FAST -> FluidIcons.Bolt
  AiModelStyle.BALANCED -> FluidIcons.AutoAwesome
  AiModelStyle.ACCURATE -> FluidIcons.Psychology
  null -> FluidIcons.Tune
}

/**
 * Una riga dello stile (R6-C2b, scelta di Alessio del 30/11): l'icona, il nome, la frase, «Consigliata» su Equilibrata e la
 * spunta nel suo posto fisso; la stessa nella scelta guidata e nelle impostazioni, come le righe con la spunta delle
 * Impostazioni di iOS. [onClick] null per «Su misura», che non si sceglie: e' lo stato quando i modelli sono scelti a mano.
 */
@Composable
internal fun FluidStyleRow(style: AiModelStyle?, selected: Boolean, strings: FluidAiSettingsStrings, onClick: (() -> Unit)?) {
  FluidListRow(
    title = FluidModelWords.style(style, strings),
    subtitle = FluidModelWords.styleDetail(style, strings),
    onClick = onClick,
    disclosure = false,
    selected = selected,
    leading = { FluidIcon(fluidStyleIcon(style), contentDescription = null) },
    labels = if (style == AiModelStyle.BALANCED) ({ FluidModelTag(strings.styleRecommended, accent = true) }) else null,
    badge = { FluidCheckSlot(selected, strings) },
  )
}

/**
 * La spunta di una riga di scelta in un posto fisso (R6-C2, review R6 W2 Opus 7): ogni riga del gruppo ha lo stesso posto
 * in fondo, piena o vuota, cosi' le etichette («Pensa», «Consigliata») stanno in colonna e non saltano quando la scelta
 * cambia. Prima la spunta prendeva 40 dp solo nella riga scelta e spingeva le etichette di quella riga.
 */
@Composable
internal fun FluidCheckSlot(selected: Boolean, strings: FluidAiSettingsStrings) {
  Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
    if (selected) FluidIcon(FluidIcons.Check, contentDescription = strings.chosen, tint = MaterialTheme.colorScheme.primary)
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
  /** P-72 · I marchi dell'app (servizio e modello) nelle righe dei compiti e nei fogli; di serie nessuno. */
  brands: FluidAiBrands = FluidAiBrands.None,
) {
  val primary = fluidAiPrimaryService(state)
  if (primary == null) {
    if (options.transcription) VoiceOnlySection(state, actions, strings, glass, clock, brands)
    return
  }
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
  // R6-C2b: la frase breve di «Su misura» dopo un interruttore (cosa e' rimasto, cosa e' cambiato). Resta anche se dopo il
  // cambio i modelli tornano quelli di uno stile (la riga scelta cambia, e la frase dice perche'); se ne va toccando uno stile
  // o un interruttore con uno stile scelto.
  var customNote by rememberSaveable { mutableStateOf<String?>(null) }
  /**
   * Un interruttore della scelta (scelta di Alessio del 30/11). Con uno stile riapplica lo stile, come prima. In «Su misura»
   * tiene i modelli scelti a mano e cambia solo quelli che non rispettano piu' la scelta ([AiModelStyles.customFixes]), su
   * ogni servizio verificato; poi salva la scelta e lo dice.
   */
  fun switchChanged(next: AiModelStyleChoice) {
    if (current != null) {
      customNote = null
      applyStyle(next.copy(style = current))
      return
    }
    var said: List<AiModelFix> = emptyList()
    for (provider in state.chatServices) {
      val fixes = AiModelStyles.customFixes(provider, state.catalogues[provider], settings, next)
      fixes.forEach { actions.setModel(provider, it.tier, it.to) }
      if (provider == primary) said = fixes
    }
    actions.saveModelStyle(next.copy(chosenAtMillis = choice.chosenAtMillis ?: clock()))
    customNote = FluidModelWords.customNote(said, primary, catalogue, strings)
  }

  fun displayId(model: String?) = if (primary == ProviderId.GEMINI) model?.removePrefix("models/") else model
  val chatId = displayId(settings.chatModel(primary))
  val deepId = displayId(settings.deepModel(primary)) ?: chatId
  val sttProvider = state.voiceProvider() ?: primary
  val sttLabel = voiceLabel(state, sttProvider, strings)

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    // R6-C2b (scelta di Alessio del 30/11, review R6 W2 Opus 3): lo stile sono righe con la spunta, come nella scelta
    // guidata, al posto del segmentato a quattro voci lunghe (in una card, a 360 dp, «Equilibrata» prendeva i puntini).
    // «Su misura» e' una quarta riga che compare solo quando i modelli sono scelti a mano.
    FluidListGroup(glass = glass) {
      AiModelStyle.entries.forEachIndexed { index, style ->
        if (index > 0) FluidListDivider()
        FluidStyleRow(style, selected = current == style, strings = strings) {
          customNote = null
          applyStyle(choice.copy(style = style))
        }
      }
      if (current == null) {
        FluidListDivider()
        FluidStyleRow(null, selected = true, strings = strings, onClick = null)
      }
    }
    FluidListGroup(glass = glass) {
      FluidToggleRow(
        title = strings.freeOnlyTitle,
        subtitle = strings.freeOnlyDetail,
        checked = choice.freeOnly,
        onCheckedChange = { switchChanged(choice.copy(freeOnly = it)) },
      )
      if (options.tiers) {
        FluidListDivider()
        FluidToggleRow(
          title = strings.mediaTitle,
          subtitle = strings.mediaDetail,
          checked = choice.mediaOften,
          onCheckedChange = { switchChanged(choice.copy(mediaOften = it)) },
        )
      }
    }
    val note = customNote
    if (note != null) {
      // Come il piede di un gruppo delle Impostazioni di iOS; TalkBack lo dice quando cambia.
      Text(
        note,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
      )
    }

    FluidSectionHeader(title = strings.tasksTitle, detail = fluidFormat(strings.tasksDetail, primary.label))
    FluidListGroup(glass = glass) {
      if (state.chatServices.size > 1) {
        TaskRow(FluidIcons.Cloud, strings.serviceTitle, primary.label, brand = brands.service(primary)) { sheet = FluidAiTask.Service }
        FluidListDivider()
      }
      // P-72: il marchio del modello in uso, in coda alla riga del compito (gli id del catalogo, non quelli da mostrare).
      val chatModel = settings.chatModel(primary)
      TaskRow(FluidIcons.Forum, strings.taskChat, modelLine(state, primary, chatId, catalogue, strings), brand = chatModel?.let { brands.model(primary, it) }) { sheet = FluidAiTask.Chat }
      if (options.tiers) {
        FluidListDivider()
        val deepModel = settings.deepModel(primary) ?: chatModel
        TaskRow(FluidIcons.Psychology, strings.taskDeep, modelLine(state, primary, deepId, catalogue, strings), brand = deepModel?.let { brands.model(primary, it) }) { sheet = FluidAiTask.Deep }
      }
      if (options.transcription) {
        FluidListDivider()
        TaskRow(FluidIcons.Mic, strings.taskStt, sttLabel, brand = state.voiceModel(sttProvider)?.let { brands.model(sttProvider, it) }) { sheet = FluidAiTask.Stt }
      }
      tasks?.invoke(this)
    }

    if (options.tiers) FluidSectionHeader(title = strings.advancedTitle)
    FluidListGroup(glass = glass) {
      if (options.tiers) {
        val automatic = AiModelStyles.routerIsAutomatic(settings, primary, catalogue)
        val routerId = displayId(settings.classifierModel(primary))
        val subtitle = when {
          automatic || routerId == null -> "${strings.automatic} · ${strings.taskRouterHint}"
          // I vecchi file non dicono se l'ID fosse stato scelto dalla persona o dal motore.
          primary == ProviderId.GEMINI && settings.geminiRouterAutomatic == null ->
            FluidModelWords.name(primary, routerId, catalogue, strings)
          else -> fluidFormat(strings.chosenByYou, FluidModelWords.name(primary, routerId, catalogue, strings))
        }
        TaskRow(FluidIcons.Tune, strings.taskRouter, subtitle) { sheet = FluidAiTask.Router }
        FluidListDivider()
      }
      val refreshedAt = settings.modelsRefreshedAt[primary]
      TaskRow(
        FluidIcons.Refresh,
        strings.modelsRefresh,
        if (refreshedAt != null) {
          // F8.53: la data con la Locale delle frasi dell'engine, non quella del processo.
          fluidFormat(strings.modelsRefreshedAt, DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, fluidFormatLocale()).format(Date(refreshedAt)))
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
        StyleGuideContent(
          provider = primary,
          catalogue = catalogue,
          initial = choice.copy(style = current ?: choice.style),
          onDone = { done -> actions.applyModelStyle(done); sheet = null },
          onManual = { sheet = null },
          strings = strings,
          glass = false,
          dictation = { draft ->
            val preview = state.copy(settings = settings.copy(modelStyle = draft))
            if (options.transcription) preview.voiceProvider()?.let { voiceLabel(preview, it, strings) } else null
          },
          clock = clock,
          // R6-C2: i margini, la barra di sistema, lo scorrimento e i tasti fermi del foglio.
          inSheet = true,
        )
      }
      FluidAiTask.Service -> ServiceSheet(state, primary, strings, brands) { chosen ->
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
        brands = brands,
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
private fun TaskRow(icon: ImageVector, title: String, subtitle: String, brand: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
  FluidListRow(
    title = title, subtitle = subtitle, onClick = onClick, leading = { FluidIcon(icon, contentDescription = null) },
    // P-72: il marchio del modello o del servizio in coda, alla misura della spunta; la riga resta del compito.
    badge = brand?.let { { FluidAiBrandTile(it, size = FluidAiBrandTrailingSize) } },
  )
}

/** Il foglio del servizio: tutti i compiti usano lo stesso, gli altri fanno da riserva. */
@Composable
private fun ServiceSheet(state: FluidAiSettingsState, primary: ProviderId, strings: FluidAiSettingsStrings, brands: FluidAiBrands, onChoose: (ProviderId) -> Unit) {
  // R6-C2 (Opus 1): il contenuto dei fogli dentro FluidSheetScaffold, coi margini e la barra di sistema dei fogli.
  FluidSheetScaffold(title = strings.serviceTitle, message = strings.serviceDetail) {
    FluidListGroup {
      val services = state.settings.chatOrder.filter { it in state.chatServices }
      services.forEachIndexed { index, provider ->
        if (index > 0) FluidListDivider()
        val brand = brands.service(provider)
        FluidListRow(
          title = provider.label,
          subtitle = state.catalogues[provider]?.let { FluidModelWords.name(provider, state.settings.chatModel(provider) ?: "", it, strings) } ?: "",
          onClick = { onChoose(provider) },
          disclosure = false,
          badge = { FluidCheckSlot(provider == primary, strings) },
          leading = brand?.let { { FluidAiBrandTile(it) } },
          leadingTile = brand == null,
        )
      }
    }
  }
}

/**
 * Il foglio di un compito: tre consigliati per il servizio, poi tutto il catalogo con ricerca e filtri. Per la dettatura (P-73)
 * in testa la scelta del servizio, e senza modelli lo stato vuoto con «Aggiorna il catalogo», che chiama
 * [FluidAiSettingsActions.refreshCatalogue] dell'app: senza rete, o se l'app non lo collega, il foglio resta com'e'.
 */
@Composable
private fun TaskSheet(
  task: FluidAiTask,
  state: FluidAiSettingsState,
  provider: ProviderId,
  choice: AiModelStyleChoice,
  strings: FluidAiSettingsStrings,
  actions: FluidAiSettingsActions,
  onPicked: () -> Unit,
  brands: FluidAiBrands = FluidAiBrands.None,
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
    FluidAiTask.Stt -> state.voiceModel(provider)
    FluidAiTask.Deep -> settings.deepModel(provider) ?: settings.chatModel(provider)
    else -> settings.model(provider, tier)
  }?.let { if (!stt && provider == ProviderId.GEMINI) it.removePrefix("models/") else it }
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
  var all by rememberSaveable(task) { mutableStateOf(false) }
  val models: List<ModelInfo> = if (stt) state.voiceModels(provider) else catalogue?.chat.orEmpty()
  // R6-C2 (Opus 1): il foglio coi margini, la barra di sistema e il corpo che scorre. In «Tutti i modelli» il corpo non
  // scorre: la lista prende l'altezza che resta nel foglio, cosi' sta tutta nella parte visibile e gli ultimi modelli si
  // raggiungono scorrendo lei (prima la lista da 440 dp usciva dal foglio alto al piu' 640).
  FluidSheetScaffold(title = title, message = detail, scrollable = !all) {
    // P-73: la dettatura si sceglie anche qui, come il servizio della chat, fra i servizi verificati che trascrivono.
    val services = if (stt && !all) state.voiceServices(provider) else emptyList()
    if (services.size > 1) {
      FluidSectionHeader(title = voiceString(R.string.fluid_stt_service))
      FluidListGroup {
        services.forEachIndexed { index, service ->
          if (index > 0) FluidListDivider()
          val brand = brands.service(service)
          // D3 (riesame): un servizio che col filtro di adesso non diventerebbe quello in uso resta in lista, spento e col
          // perche', e non scrive `sttOrder`. TalkBack legge nome, perche' e «disattivato» in un nodo solo.
          val choosable = state.voiceChoosable(service, provider)
          FluidListRow(
            title = service.label,
            subtitle = if (!choosable) {
              voiceString(state.voiceBlockedReason(service))
            } else {
              state.voiceModel(service)?.let { FluidModelWords.name(service, it, state.catalogues[service], strings) }
                ?: voiceString(R.string.fluid_stt_unavailable)
            },
            modifier = if (choosable) Modifier else Modifier.alpha(VoiceServiceDisabledAlpha).semantics(mergeDescendants = true) { disabled() },
            onClick = if (choosable) {
              { if (service != provider) actions.setSttOrder(fluidSttOrderWith(settings.sttOrder, service)) }
            } else {
              null
            },
            disclosure = false,
            badge = { FluidCheckSlot(service == provider, strings) },
            leading = brand?.let { { FluidAiBrandTile(it) } },
            leadingTile = brand == null,
          )
        }
      }
    }
    if (stt && models.isEmpty()) {
      // P-73: lo stato vuoto dice perche' e cosa fare, invece di lasciare la sola intestazione.
      val freeOnlyHides = choice.freeOnly && catalogue?.stt?.isNotEmpty() == true
      FluidListGroup {
        FluidListRow(
          title = voiceString(R.string.fluid_stt_unavailable),
          subtitle = when {
            freeOnlyHides -> voiceString(R.string.fluid_stt_empty_free_only, provider.label, strings.freeOnlyTitle)
            services.size > 1 -> voiceString(R.string.fluid_stt_empty_detail, provider.label)
            else -> voiceString(R.string.fluid_stt_empty_detail_single, provider.label)
          },
          disclosure = false,
        )
        FluidListDivider()
        FluidListRow(
          title = strings.modelsRefresh,
          subtitle = provider.label,
          onClick = { actions.refreshCatalogue(provider) },
          leading = { FluidIcon(FluidIcons.Refresh, contentDescription = null) },
        )
      }
    } else if (!all) {
      val recommended = if (stt) models.take(3) else AiModelStyles.recommended(provider, catalogue, tier, choice)
      FluidSectionHeader(title = strings.recommendedForYou)
      FluidListGroup {
        if (task == FluidAiTask.Router) {
          val automatic = AiModelStyles.automaticRouter(settings, provider, catalogue)
          FluidListRow(
            title = strings.automatic,
            subtitle = automatic?.let { FluidModelWords.name(provider, it, catalogue, strings) } ?: strings.taskRouterHint,
            // Il setter del deposito rimuove la preferenza con una stringa vuota.
            onClick = { if (automatic != null) pick(if (provider == ProviderId.GEMINI) "" else automatic) },
            disclosure = false,
            badge = { FluidCheckSlot(AiModelStyles.routerIsAutomatic(settings, provider, catalogue), strings) },
          )
        }
        recommended.forEachIndexed { index, model ->
          if (index > 0 || task == FluidAiTask.Router) FluidListDivider()
          PickRow(state, provider, model, catalogue, selected = model.id == selected && task != FluidAiTask.Router, strings = strings, brand = brands.model(provider, model.id)) { pick(model.id) }
        }
      }
      if (models.size > recommended.size) {
        FluidListGroup {
          FluidListRow(title = strings.allModels, subtitle = fluidFormat(strings.allModelsCount, models.size), onClick = { all = true })
        }
      }
    } else {
      FluidListGroup {
        FluidListRow(title = strings.backToRecommended, subtitle = "", onClick = { all = false }, disclosure = false)
      }
      if (provider == ProviderId.OPENROUTER && !stt && catalogue != null) {
        FluidOpenRouterList(
          modifier = Modifier.weight(1f, fill = false),
          fillHeight = true,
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
          brands = brands,
          provider = provider,
        )
      } else {
        SimpleModelRows(models, selected, { pick(it) }, Modifier.weight(1f, fill = false), strings, brands, provider) {
          if (stt) voiceString(state.voiceCost(provider, it.id)) else null
        }
      }
    }
  }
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
  brand: (@Composable () -> Unit)? = null,
  onClick: () -> Unit,
) {
  val traits = FluidModelWords.traits(provider, model, strings)
  val cost = if (model.kind == ModelKind.STT) voiceString(state.voiceCost(provider, model.id))
    else FluidModelWords.cost(model, FluidModelWords.quota(state, provider, model.id), strings)
  FluidListRow(
    title = FluidModelWords.name(provider, model.id, catalogue, strings),
    subtitle = if (ModelRouting.isRouter(provider, model.id)) "$cost · ${strings.freeRouterDetail}" else cost,
    onClick = onClick,
    disclosure = false,
    labels = if (traits.isEmpty()) null else ({ traits.forEach { FluidModelTag(it) } }),
    badge = { FluidCheckSlot(selected, strings) },
    leading = brand?.let { { FluidAiBrandTile(it) } },
    leadingTile = brand == null,
  )
}

/** Un servizio della dettatura che col filtro di adesso non si puo' scegliere: l'opacita' delle righe spente delle impostazioni. */
private const val VoiceServiceDisabledAlpha = 0.5f

/** Le risorse della voce seguono la lingua scelta dall'ospite anche dentro il portale del foglio. */
@Composable
private fun voiceString(id: Int, vararg args: Any): String {
  val context = LocalContext.current
  val configuration = LocalConfiguration.current
  val language = fluidLanguage()
  val resources = remember(context, configuration, language) {
    val localized = Configuration(configuration).apply { setLocale(language.locale) }
    context.createConfigurationContext(localized).resources
  }
  return if (args.isEmpty()) resources.getString(id) else resources.getString(id, *args)
}

@Composable
private fun voiceLabel(state: FluidAiSettingsState, provider: ProviderId, strings: FluidAiSettingsStrings): String {
  val id = state.voiceModel(provider)
  if (id == null) return voiceString(if (state.voiceModels(provider).isEmpty()) R.string.fluid_stt_unavailable else R.string.fluid_stt_select)
  val name = FluidModelWords.name(provider, id, state.catalogues[provider], strings)
  return "$name · ${provider.label} · ${voiceString(state.voiceCost(provider, id))}"
}

@Composable
private fun VoiceOnlySection(
  state: FluidAiSettingsState,
  actions: FluidAiSettingsActions,
  strings: FluidAiSettingsStrings,
  glass: Boolean,
  clock: () -> Long,
  brands: FluidAiBrands = FluidAiBrands.None,
) {
  val provider = state.voiceProvider() ?: return
  val choice = state.settings.modelStyle
  var sheet by rememberSaveable { mutableStateOf<FluidAiTask?>(null) }
  FluidListGroup(glass = glass) {
    FluidToggleRow(
      title = strings.freeOnlyTitle,
      subtitle = strings.freeOnlyDetail,
      checked = choice.freeOnly,
      onCheckedChange = { actions.saveModelStyle(choice.copy(freeOnly = it, chosenAtMillis = clock())) },
    )
    FluidListDivider()
    TaskRow(FluidIcons.Mic, strings.taskStt, voiceLabel(state, provider, strings), brand = state.voiceModel(provider)?.let { brands.model(provider, it) }) { sheet = FluidAiTask.Stt }
    FluidListDivider()
    TaskRow(FluidIcons.Refresh, strings.modelsRefresh, provider.label) { actions.refreshCatalogue(provider) }
  }
  FluidGlassModalPortal(item = sheet, onDismissRequest = { sheet = null },
    presentation = FluidGlassModalPresentation.Sheet, paneTitle = strings.sheetSttTitle) { task ->
    TaskSheet(task, state, provider, choice, strings, actions, onPicked = { sheet = null }, brands = brands)
  }
}

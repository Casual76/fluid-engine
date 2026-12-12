package dev.antigravity.fluidengine.sample.novita

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiModelStyles
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.keys.VerifyResult
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.orchestrator.AiRequestLog
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.chat.FluidAssistantBubble
import dev.antigravity.fluidengine.aiui.chat.FluidComposer
import dev.antigravity.fluidengine.aiui.chat.FluidComposerChip
import dev.antigravity.fluidengine.aiui.chat.FluidModelTip
import dev.antigravity.fluidengine.aiui.chat.FluidModelTipCard
import dev.antigravity.fluidengine.aiui.chat.FluidUserBubble
import dev.antigravity.fluidengine.aiui.chat.fluidComposerAction
import dev.antigravity.fluidengine.aiui.settings.FluidAiSettingsActions
import dev.antigravity.fluidengine.aiui.settings.FluidAiSettingsPart
import dev.antigravity.fluidengine.aiui.settings.FluidAiSettingsSlots
import dev.antigravity.fluidengine.aiui.settings.FluidAiSettingsState
import dev.antigravity.fluidengine.aiui.settings.FluidAiStyleGuide
import dev.antigravity.fluidengine.aiui.settings.FluidModelWords
import dev.antigravity.fluidengine.aiui.settings.FluidOpenRouterQuota
import dev.antigravity.fluidengine.aiui.settings.fluidAiSettingsSection
import dev.antigravity.fluidengine.sample.GalleryPage
import dev.antigravity.fluidengine.sample.TryArea
import dev.antigravity.fluidengine.sample.TryItem
import dev.antigravity.fluidengine.sample.TryTarget
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.VolumeUp
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListRow

// F9.12 · «Scegliere i modelli di Aria» (scelte di Alessio del 29/11, strada B): lo stile in cima, i compiti sotto, la scelta
// guidata la prima volta, il consiglio in chat una volta e il chip col nome umano. Dati finti: cataloghi del 29/11 ridotti,
// nessuna chiave, nessuna rete. Le scene rispondono ai tocchi come l'app: lo stile riscrive i modelli col piano di
// `AiModelStyles`, un modello scelto a mano fa «Su misura».

/** Le tre scene di F9.12. */
internal val F9p12Section = NewElementSection(
  pack = "F9.12",
  title = "I modelli di Aria",
  detail = "Lo stile di Aria (Svelta, Equilibrata, Accurata) decide i modelli di tutti i compiti; la scelta guidata la prima volta",
  scenes = listOf(
    NewElementScene(
      "modelli-impostazioni", "I modelli di Aria",
      "Impostazioni › Modelli: lo stile, solo gratuiti, foto spesso; cosa usa ogni compito con il costo a parole; dietro le " +
        "quinte in Avanzate; ogni riga apre un foglio con tre consigliati e tutto il catalogo",
    ) { F9p12SettingsScene(it) },
    NewElementScene(
      "modelli-prima-volta", "Come vuoi Aria?",
      "La scelta guidata dopo la chiave: tre stili, foto e gratuiti, poi il riepilogo dei modelli di ogni compito",
    ) { F9p12GuideScene(it) },
    NewElementScene(
      "modelli-chat", "Un consiglio in chat",
      "Dopo cinque risposte coi gratuiti a rotazione, una volta sola: «Vuoi sceglierne uno fisso?»; il chip col nome umano",
    ) { F9p12ChatScene(it) },
  ),
)

/** Le voci da provare a mano (in coda a `ToTry.kt`). */
internal val F9p12TryItems: List<TryItem> = listOf(
  TryItem(
    "f9-12-stile", TryArea.AppParts, "Lo stile di Aria",
    "Apri «I modelli di Aria», passa da Equilibrata a Svelta e ad Accurata e guarda i modelli dei compiti cambiare, poi " +
      "scegli a mano un modello in «Conversare» e guarda lo stile diventare «Su misura».",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › I modelli di Aria"),
  ),
  TryItem(
    "f9-12-guida", TryArea.AppParts, "La scelta guidata",
    "Apri «Come vuoi Aria?», scegli uno stile, accendi «Mando spesso foto e documenti», tocca «Continua» e leggi il " +
      "riepilogo con i modelli e il costo a parole.",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › Come vuoi Aria?"),
  ),
  TryItem(
    "f9-12-consiglio", TryArea.AppParts, "Il consiglio in chat",
    "Apri «Un consiglio in chat», tocca «Scegli» nel consiglio sotto le risposte e fai la scelta guidata nel foglio che " +
      "sale dal basso; il chip del modello cambia nome.",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › Un consiglio in chat"),
  ),
)

/** I tag delle prove e delle catture. */
internal object F9p12Tags {
  const val Settings = "f9p12:impostazioni"
  const val Guide = "f9p12:guida"
  const val Chat = "f9p12:chat"
  const val Tip = "f9p12:consiglio"
  const val Chip = "f9p12:chip"
}

/** I dati finti: i cataloghi dei tre servizi (29/11, ridotti), le chiavi verificate, una quota di Groq e di OpenRouter. */
internal object F9p12Data {
  private fun chat(id: String, name: String = id, ctx: Int = 131_072, reasons: Boolean = true, sees: Boolean = false, docs: Boolean = false, free: Boolean = false, price: Double? = null, out: Double? = price) =
    ModelInfo(id, name, ModelKind.CHAT, contextWindow = ctx, supportsReasoning = reasons, supportsVision = sees, supportsDocuments = docs, free = free, pricePromptPerM = price, priceCompletionPerM = out)

  val groq = ModelCatalogue(
    chat = listOf(chat("qwen/qwen3.8-27b"), chat("openai/gpt-oss-120b"), chat("openai/gpt-oss-20b")),
    stt = listOf(ModelInfo("whisper-large-v3", "whisper-large-v3", ModelKind.STT), ModelInfo("whisper-large-v3-turbo", "whisper-large-v3-turbo", ModelKind.STT)),
  )
  val gemini = ModelCatalogue(
    chat = listOf(
      chat("gemini-3.6-flash", "Gemini 3.6 Flash", 1_048_576, sees = true, docs = true),
      chat("gemini-3.6-pro", "Gemini 3.6 Pro", 1_048_576, sees = true, docs = true),
      chat("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite", 1_048_576, reasons = false, sees = true, docs = true),
    ),
    stt = listOf(ModelInfo("gemini-3.5-transcribe", "Gemini 3.5 Transcribe", ModelKind.STT)),
  )
  val openRouter = ModelCatalogue(
    chat = listOf(
      chat(AiDefaults.OPENROUTER_FREE_ROUTER, "Free Models Router", 200_000, reasons = false, sees = true, free = true),
      chat("nvidia/nemotron-3.5-lightning:free", "NVIDIA: Nemotron 3.5 Lightning (free)", free = true),
      chat("nvidia/nemotron-3-ultra-550b-a55b:free", "NVIDIA: Nemotron 3 Ultra (free)", 1_000_000, free = true),
      chat("nvidia/nemotron-3.5-super-vl:free", "NVIDIA: Nemotron 3.5 Super VL (free)", 1_000_000, sees = true, free = true),
      chat("google/gemma-4-26b-a4b-it:free", "Google: Gemma 4 26B A4B (free)", 262_144, reasons = false, sees = true, free = true),
      chat("minimax/minimax-m3", "MiniMax: MiniMax M3", 1_000_000, price = 0.30, out = 1.20),
      chat("google/gemini-3.6-flash", "Google: Gemini 3.6 Flash", 1_048_576, sees = true, docs = true, price = 0.30, out = 2.50),
    ),
    stt = listOf(ModelInfo("openai/whisper-large-v3", "OpenAI: Whisper Large v3", ModelKind.STT)),
  )
  val catalogues = mapOf(ProviderId.GROQ to groq, ProviderId.GEMINI to gemini, ProviderId.OPENROUTER to openRouter)
  private const val Read = 1_764_403_920_000L

  /** I modelli di serie, come dopo la verifica delle tre chiavi: Equilibrata, mai scelto. */
  fun settings(order: List<ProviderId> = listOf(ProviderId.GROQ, ProviderId.GEMINI, ProviderId.OPENROUTER)): AiSettings =
    styled(AiSettings(enabled = true, consentAcceptedAtMillis = Read, chatOrder = order, modelsRefreshedAt = catalogues.keys.associateWith { Read }), AiModelStyleChoice())

  /** Lo stile applicato, come `AiSettingsStore.applyModelStyle` ma in memoria. */
  fun styled(settings: AiSettings, choice: AiModelStyleChoice): AiSettings {
    var next = settings
    for ((provider, catalogue) in catalogues) {
      val plan = AiModelStyles.plan(provider, catalogue, choice)
      val chat = plan.chat ?: continue
      next = next.copy(
        chatModels = next.chatModels + (provider to chat),
        deepModels = next.deepModels + (provider to (plan.deep ?: chat)),
        classifierModels = plan.router?.let { next.classifierModels + (provider to it) } ?: next.classifierModels,
      )
    }
    return next.copy(thinking = AiModelStyles.thinking(choice.style), modelStyle = choice)
  }

  fun withModel(settings: AiSettings, provider: ProviderId, tier: ModelTier, id: String): AiSettings = when (tier) {
    ModelTier.CHAT -> settings.copy(chatModels = settings.chatModels + (provider to id))
    ModelTier.DEEP -> settings.copy(deepModels = settings.deepModels + (provider to id))
    ModelTier.ROUTER -> {
      val models = settings.classifierModels
      // «Automatico» rimuove la scelta come nel deposito delle impostazioni.
      settings.copy(classifierModels = if (provider == ProviderId.GEMINI && id.isEmpty()) models - provider else models + (provider to id))
    }
  }

  /** Lo stato della sezione: le tre chiavi, i cataloghi, la quota di oggi di Groq (12 di 1.000) e dei gratuiti (8 di 50). */
  fun state(settings: AiSettings): FluidAiSettingsState = FluidAiSettingsState(
    settings = settings,
    keys = catalogues.keys.associateWith { KeyState(present = true, verifiedAtMillis = Read) },
    catalogues = catalogues,
    recent = listOf(
      AiRequestLog(
        startedAtMillis = Read, question = "che tempo fa?", mode = AskMode.TEXT, provider = ProviderId.GROQ, model = "qwen/qwen3.8-27b",
        switchedTo = emptyList(), groups = emptyList(), classifierUsed = false, tools = emptyList(), steps = 1, usage = null,
        durationMillis = 900, outcome = "ok", error = null, rateLimit = RateLimitInfo(limitRequests = 1000, remainingRequests = 988), waitedSeconds = 0,
      ),
    ),
    openRouterQuota = FluidOpenRouterQuota(used = 8, cap = 50),
  )
}

/** Le azioni della sezione sopra lo stato in memoria della scena. */
private fun f9p12Actions(get: () -> AiSettings, set: (AiSettings) -> Unit) = FluidAiSettingsActions(
  saveAndVerify = { _, _ -> VerifyResult.Invalid },
  removeKey = {},
  setEnabled = {},
  setChatOrder = { order -> set(get().copy(chatOrder = order)) },
  setModel = { provider, tier, id -> set(F9p12Data.withModel(get(), provider, tier, id)) },
  setSttModel = { provider, id -> set(get().copy(sttModels = get().sttModels + (provider to id))) },
  setOpenRouterFallbacks = { set(get().copy(openRouterFallbacks = it)) },
  applyModelStyle = { choice -> set(F9p12Data.styled(get(), choice)) },
  saveModelStyle = { choice -> set(get().copy(modelStyle = choice)) },
)

@Composable
internal fun F9p12SettingsScene(onBack: () -> Unit) {
  var settings by remember { mutableStateOf(F9p12Data.settings()) }
  val actions = remember { f9p12Actions({ settings }, { settings = it }) }
  FluidScreen(title = "Modelli", subtitle = "F9.12 · AI e modelli di PampAI, dati finti", onBack = onBack, itemSpacing = 12.dp, modifier = Modifier.testTag(F9p12Tags.Settings)) {
    fluidAiSettingsSection(
      state = F9p12Data.state(settings),
      actions = actions,
      parts = setOf(FluidAiSettingsPart.Models),
      keyPrefix = "f9p12",
      slots = FluidAiSettingsSlots(
        tasks = {
          FluidListDivider()
          FluidListRow(title = "Voce di Aria", subtitle = "Voce del telefono · legge le risposte", onClick = {}, leading = { FluidIcon(FluidIcons.VolumeUp, contentDescription = null) })
        },
      ),
    )
  }
}

@Composable
internal fun F9p12GuideScene(onBack: () -> Unit) {
  var done by remember { mutableStateOf<AiModelStyleChoice?>(null) }
  FluidScreen(title = "Come vuoi Aria?", subtitle = "Si cambia quando vuoi, in Impostazioni.", onBack = onBack, itemSpacing = 12.dp, modifier = Modifier.testTag(F9p12Tags.Guide)) {
    item(key = "guida") {
      FluidAiStyleGuide(
        provider = ProviderId.GROQ,
        catalogue = F9p12Data.groq,
        initial = AiModelStyleChoice(),
        onDone = { done = it },
        onManual = {},
        dictation = "Whisper Large v3 · Groq",
        showTitle = false,
      )
    }
    done?.let { choice ->
      item(key = "fatto") {
        Text(
          "Fatto: ${FluidModelWords.style(choice.style)}. L'app ora applica lo stile ai modelli di ogni servizio.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 4.dp),
        )
      }
    }
  }
}

@Composable
internal fun F9p12ChatScene(onBack: () -> Unit) {
  var settings by remember { mutableStateOf(F9p12Data.settings(order = listOf(ProviderId.OPENROUTER, ProviderId.GROQ, ProviderId.GEMINI))) }
  var guide by remember { mutableStateOf<Unit?>(null) }
  val provider = ProviderId.OPENROUTER
  val chatModel = settings.chatModel(provider)
  val tip = FluidModelTip.shouldShow(settings.modelStyle, answers = 5)
  FluidScreen(
    title = "Aria",
    subtitle = "F9.12 · il consiglio dopo cinque risposte",
    onBack = onBack,
    itemSpacing = 16.dp,
    modifier = Modifier.testTag(F9p12Tags.Chat),
    overlay = { backdrop ->
      FluidComposer(
        value = "",
        onValueChange = {},
        backdrop = backdrop,
        action = fluidComposerAction(hasInput = false, busy = false, listening = false, speaking = false),
        onSend = {},
        chips = {
          FluidComposerChip(
            label = chatModel?.let { FluidModelWords.name(provider, it, F9p12Data.openRouter) } ?: "",
            onClick = { guide = Unit },
            modifier = Modifier.testTag(F9p12Tags.Chip),
          )
        },
        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
      )
    },
  ) {
    item { FluidUserBubble(text = "Che tempo fa domattina?") }
    item { FluidAssistantBubble(text = "Domattina a Firenze sereno, 9 °C alle 8, poi fino a 15 °C. Niente pioggia.") }
    item { FluidUserBubble(text = "E a che ora passa il 14 sotto casa?") }
    item { FluidAssistantBubble(text = "Il prossimo 14 da Piazza Dalmazia passa alle 7:52, poi alle 8:04.") }
    if (tip) {
      item(key = "consiglio") {
        FluidModelTipCard(
          rotating = FluidModelTip.rotating(provider, chatModel),
          onChoose = { guide = Unit },
          onDismiss = { settings = settings.copy(modelStyle = settings.modelStyle.copy(tipShown = true)) },
          modifier = Modifier.testTag(F9p12Tags.Tip),
        )
      }
    }
    item { Spacer(Modifier.height(160.dp)) }
  }
  // Il consiglio porta alla scelta guidata, in un foglio dal basso.
  FluidGlassModalPortal(
    item = guide,
    onDismissRequest = { guide = null },
    presentation = FluidGlassModalPresentation.Sheet,
    paneTitle = "Come vuoi Aria?",
  ) {
    FluidAiStyleGuide(
      provider = provider,
      catalogue = F9p12Data.openRouter,
      initial = settings.modelStyle,
      onDone = { choice ->
        settings = F9p12Data.styled(settings, choice.copy(tipShown = true))
        guide = null
      },
      onManual = { guide = null },
      glass = false,
      dictation = "Whisper Large v3 · OpenRouter",
      // R6-C2: nel foglio la scelta mette da se' i margini, la barra di sistema, lo scorrimento e i tasti fermi.
      inSheet = true,
    )
  }
}

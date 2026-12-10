package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.AiFileTokens
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.ToolChoice
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolCategory
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** I gruppi di un'app finta: l'engine non li conosce, il test si'. */
private enum class G(override val id: String, override val statusKey: String, override val hint: String) : AiToolGroup {
  HOURLY("orario", "hourly", "ora per ora"),
  SKY("cielo", "sky", "sole e luna"),
  DOCS("documenti", "docs", "allegati"),
  APP("app", "app", "azioni nell'app"),
}

/** Il contesto dei tool dell'app finta: qui non serve niente. */
private class Ctx

/** Un turno recitato: testo, tool call, un errore da lanciare prima di rispondere, o un flusso che si spezza. */
private sealed interface Scripted {
  data class Text(val text: String) : Scripted
  data class Calls(val calls: List<Pair<String, JsonObject>>, val preamble: String? = null) : Scripted
  data class Fail(val error: Throwable) : Scripted
  data class Broken(val prefix: String, val error: Throwable) : Scripted
}

private class FakeProvider(
  override val id: ProviderId,
  turns: List<Scripted>,
  private val classifier: String = """{"gruppi":["orario"],"profondo":false}""",
  completes: List<String> = emptyList(),
  /** Se c'e', lo stadio 1 fallisce cosi' invece di rispondere. */
  private val classifierError: Throwable? = null,
) : ChatProvider {
  private val queue = ArrayDeque(turns)
  private val completeQueue = ArrayDeque(completes)
  val requests = mutableListOf<ChatRequest>()
  val streamed = mutableListOf<ChatRequest>()

  override suspend fun complete(request: ChatRequest): ChatTurn {
    requests += request
    if (request.jsonSchema != null) {
      classifierError?.let { throw it }
      return ChatTurn(Message.Assistant(classifier), FinishReason.STOP, null, RateLimitInfo.EMPTY)
    }
    val text = completeQueue.removeFirstOrNull() ?: error("complete() non previsto nel giro dei tool")
    return ChatTurn(Message.Assistant(text), FinishReason.STOP, null, RateLimitInfo.EMPTY)
  }

  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    streamed += request
    when (val turn = queue.removeFirstOrNull() ?: Scripted.Text("(fine copione)")) {
      is Scripted.Fail -> throw turn.error
      is Scripted.Broken -> {
        emit(ChatDelta.Text(turn.prefix))
        throw turn.error
      }
      is Scripted.Text -> {
        turn.text.chunked(7).forEach { emit(ChatDelta.Text(it)); delay(5) }
        emit(ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY))
      }
      is Scripted.Calls -> {
        turn.preamble?.let { emit(ChatDelta.Text(it)) }
        turn.calls.forEachIndexed { index, (name, args) ->
          emit(ChatDelta.ToolCallPart(index, "call_$index", name, null))
          emit(ChatDelta.ToolCallPart(index, null, null, args.toString()))
        }
        emit(ChatDelta.Finish(FinishReason.TOOL_CALLS, null, RateLimitInfo.EMPTY))
      }
    }
  }

  override suspend fun listModels(): ModelCatalogue = ModelCatalogue(emptyList(), emptyList())
  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = Transcript("", null)
}

private class EchoTool(override val name: String, override val group: AiToolGroup, private val slowMillis: Long = 0) : AiTool<Ctx> {
  override val description = "eco"
  override val parameters = Schema.obj(mapOf("x" to Schema.str("x")))
  val calls = mutableListOf<JsonObject>()
  override suspend fun run(args: JsonObject, ctx: Ctx): ToolOutput {
    calls += args
    if (slowMillis > 0) delay(slowMillis)
    return ToolOutput("$name ha ricevuto ${args["x"]?.let { (it as JsonPrimitive).content } ?: "-"}")
  }
}

/** Un tool che porta un allegato: un PDF finto di pochi byte. */
private class AttachmentTool : AiTool<Ctx> {
  override val name = "allegato"
  override val group: AiToolGroup = G.DOCS
  override val description = "porta un pdf"
  override val parameters = Schema.obj(emptyMap())
  override suspend fun run(args: JsonObject, ctx: Ctx): ToolOutput =
    ToolOutput("allegato: circolare.pdf (1 pagina)", listOf(ContentPart.Document(byteArrayOf(1, 2, 3), "application/pdf", "circolare.pdf")))
}

class AiOrchestratorTest {

  private val now = EchoTool("adesso", G.HOURLY)
  private val sun = EchoTool("sole", G.SKY)
  private val attachment = AttachmentTool()
  private val registry = ToolRegistry(listOf(now, sun, attachment), G.entries, actionGroup = G.APP)
  private val router = AiRouter(G.entries, G.APP, "un test", defaultGroups = listOf(G.HOURLY))
  private val diagnostics = AiDiagnosticsLog()

  // F9.12: keepTurnModel spento solo per le prove del passaggio al profondo a meta' domanda, il comportamento di prima.
  private fun orchestrator(maxRounds: Int = 6, offerDeepTool: Boolean = false, keepTurnModel: Boolean = true) =
    AiOrchestrator(registry, router, diagnostics, config = AiOrchestratorConfig(maxRounds = maxRounds, offerDeepTool = offerDeepTool, keepTurnModel = keepTurnModel))

  private fun ready(provider: FakeProvider) =
    ReadyProvider(provider, "modello-${provider.id.id}", "stt", "piccolo", deepModel = "profondo-${provider.id.id}")

  private fun input(
    question: String,
    vararg providers: FakeProvider,
    conversation: Conversation = Conversation(1L, 0L),
    preselected: Set<AiToolGroup>? = null,
    hint: Set<AiToolGroup> = emptySet(),
    fallback: suspend (ContentPart) -> String? = { null },
    actions: Boolean = false,
    deep: Boolean = false,
    pin: Boolean = false,
    prepareParts: suspend (List<ContentPart>) -> List<ContentPart> = { it },
    strict: Boolean = false,
    readyProviders: List<ReadyProvider> = providers.map { ready(it) },
    attachments: List<ContentPart> = emptyList(),
    turnContext: String = "",
    fileTokens: Int = 0,
  ) = AskInput(
    question = question,
    mode = AskMode.TEXT,
    language = "it",
    settings = AiSettings(),
    providers = readyProviders,
    toolContext = Ctx(),
    systemPrompt = "sei un assistente",
    conversation = conversation,
    actionsEnabled = actions,
    preselectedGroups = preselected,
    routerHint = hint,
    attachmentFallback = fallback,
    deepRequested = deep,
    pinProvider = pin,
    prepareToolParts = prepareParts,
    strictToolExecution = strict,
    attachments = attachments,
    turnContext = turnContext,
    fileTokens = fileTokens,
  )

  @Test fun `request preview matches the first payload with long and legacy history`() = runBlocking {
    val deferred = EchoTool("leggi_archivio", G.DOCS)
    val deferredRegistry = ToolRegistry(listOf(now, sun, deferred), G.entries, deferred = setOf(G.DOCS))
    val image = ContentPart.Image(byteArrayOf(1, 2), "image/png")
    val pdf = ContentPart.Document("/Type /Page\n/Type /Page".toByteArray(), "application/pdf", "guida.pdf")
    for (longHistory in listOf(true, false)) {
      val provider = FakeProvider(ProviderId.GEMINI, listOf(Scripted.Text("Una risposta")))
      val ready = ready(provider).let {
        it.copy(catalogue = ModelCatalogue(listOf(ModelInfo(
          it.chatModel, "Chat", ModelKind.CHAT, contextWindow = 48_000, supportsVision = true,
          supportsDocuments = true, visionVerified = true,
        )), emptyList()))
      }
      val conversation = Conversation(99, 0).apply {
        exchanges += Exchange("Vecchia domanda", "Vecchia risposta", emptyList(), provider.id, 1)
        exchanges += Exchange("Ultima domanda", "Ultima risposta", emptyList(), provider.id, 2, listOf(image))
        summary = HistorySummary("Una sintesi salvata", 1, 1, "Vecchia domanda")
        loadedTools += deferred.name
        lastToolNames = listOf(deferred.name, now.name)
      }
      val orchestrator = AiOrchestrator(deferredRegistry, router, diagnostics, config =
        AiOrchestratorConfig(longHistory = longHistory, searchPreload = 0))
      val input = input(
        "Leggi questi allegati", provider, conversation = conversation, preselected = setOf(G.HOURLY),
        readyProviders = listOf(ready), turnContext = "contesto corrente", attachments = listOf(pdf, image),
      )
      val preview = orchestrator.previewRequest(input)
      assertTrue(provider.requests.isEmpty())
      assertTrue(provider.streamed.isEmpty())
      assertTrue(conversation.lastGroups.isEmpty())
      assertEquals(listOf(deferred.name), conversation.loadedTools.toList())
      orchestrator.ask(input, MutableStateFlow(AssistantState.Idle))
      val sent = provider.streamed.first()
      assertEquals(sent.messages, preview.messages)
      assertEquals(sent.tools, preview.tools)
      assertEquals(sent.model, preview.modelId)
      assertEquals(48_000, preview.contextWindow)
      assertEquals(input.systemPrompt, preview.systemPrompt)
      assertEquals(longHistory, preview.messages.any { it is Message.User && "Una sintesi salvata" in it.text })
      assertTrue("contesto corrente" in (preview.messages.last() as Message.User).text)
      assertEquals(deferred.name, preview.tools.first().name)
      assertTrue(preview.tools.any { it.name == ToolRegistry.SEARCH_TOOLS })
      assertFalse(preview.tools.any { it.name == sun.name })
      val photoTokens = AiFileTokens.part(image, provider.id, sent.model)
      assertEquals(photoTokens, preview.breakdown.historyAttachments)
      assertEquals(photoTokens + AiFileTokens.part(pdf, provider.id, sent.model), preview.breakdown.newAttachments)
      assertFalse(preview.estimatesRouting)
      assertFalse(preview.estimatesSummary)
    }
  }

  @Test fun remoteRoutingAndNewSummaryAreEstimatedLocallyThenReportedAsSent() = runBlocking {
    val provider = FakeProvider(
      ProviderId.GEMINI, listOf(Scripted.Text("Una risposta")),
      classifier = """{"gruppi":["cielo"],"profondo":false}""",
      completes = listOf("Il riassunto scritto dal modello"),
    )
    val ready = ready(provider).let {
      it.copy(catalogue = ModelCatalogue(listOf(ModelInfo(
        it.chatModel, "Chat", ModelKind.CHAT, contextWindow = 3_000,
      )), emptyList()))
    }
    val conversation = Conversation(100, 0).apply {
      for (index in 1L..4L) {
        exchanges += Exchange("Domanda $index", "Risposta lunga ".repeat(120), emptyList(), provider.id, index)
      }
    }
    val input = input(
      "Ultima domanda", provider, conversation = conversation, readyProviders = listOf(ready), fileTokens = 300,
    )
    val orchestrator = AiOrchestrator(registry, router, diagnostics)
    val preview = orchestrator.previewRequest(input)
    assertTrue(preview.estimatesRouting)
    assertTrue(preview.estimatesSummary)
    assertTrue(preview.tools.any { it.name == now.name })
    assertFalse(preview.tools.any { it.name == sun.name })
    assertNull(conversation.summary)
    assertTrue(provider.requests.isEmpty())
    assertTrue(provider.streamed.isEmpty())

    val prepared = mutableListOf<AiRequestPreview>()
    orchestrator.askWithRequestPreview(input, MutableStateFlow(AssistantState.Idle)) {
      assertTrue(provider.streamed.isEmpty())
      prepared += it
    }
    val actual = prepared.single()
    val sent = provider.streamed.first()
    assertEquals(sent.messages, actual.messages)
    assertEquals(sent.tools, actual.tools)
    assertEquals(sent.model, actual.modelId)
    assertTrue(actual.tools.any { it.name == sun.name })
    assertTrue(actual.messages.any { it is Message.User && "Il riassunto scritto dal modello" in it.text })
    assertFalse(actual.estimatesRouting)
    assertFalse(actual.estimatesSummary)
  }

  @Test fun previewCountsTheTextOfUnsupportedAttachmentsAndTheForcedFinalPrompt() = runBlocking {
    val provider = FakeProvider(ProviderId.GROQ, listOf(Scripted.Text("Una risposta")))
    val pdf = ContentPart.Document(byteArrayOf(1), "application/pdf", "appunti.pdf")
    val orchestrator = AiOrchestrator(registry, router, diagnostics, config = AiOrchestratorConfig(maxRounds = 1))
    val draft = input(
      "Leggi gli appunti", provider, preselected = setOf(G.HOURLY),
      fallback = {
        assertTrue(it === pdf)
        "Testo estratto dal documento"
      },
      attachments = listOf(pdf), turnContext = "Qui e adesso",
    )
    val preview = orchestrator.previewRequest(draft)
    orchestrator.ask(draft, MutableStateFlow(AssistantState.Idle))
    val sent = provider.streamed.single()
    assertEquals(sent.messages, preview.messages)
    assertEquals(sent.tools, preview.tools)
    assertEquals(ToolChoice.None, sent.toolChoice)
    assertEquals(Message.User(draft.forceFinalPrompt), preview.messages.last())
    assertTrue("Testo estratto dal documento" in (preview.messages[1] as Message.User).text)
    assertTrue(preview.breakdown.newAttachments > 0)
    assertEquals(0, preview.breakdown.historyAttachments)
  }

  @Test fun previewUsesTheSameLoadedGroupLimitWithoutEvictingGroupsFromTheConversation() = runBlocking {
    val home = object : AiToolCategory {
      override val id = "casa"
      override val label = "Casa"
      override val hint = "Strumenti di casa"
    }
    fun group(key: String) = object : AiToolGroup {
      override val id = key
      override val statusKey = key
      override val hint = key
      override val category = home
    }
    val old = group("vecchio")
    val recent = group("recente")
    val deferred = group("archivio")
    val tool = EchoTool("leggi_archivio", deferred)
    val oldTools = List(40) { EchoTool("vecchio_$it", old) }
    val recentTools = List(41) { EchoTool("recente_$it", recent) }
    val registry = ToolRegistry(oldTools + recentTools + tool, listOf(old, recent, deferred), deferred = setOf(deferred))
    val orchestrator = AiOrchestrator(registry, router, diagnostics, config = AiOrchestratorConfig(searchPreload = 0))
    val provider = FakeProvider(ProviderId.GEMINI, listOf(Scripted.Text("Una risposta")))
    val conversation = Conversation(101, 0).apply {
      loadedGroups += listOf(old, recent)
      loadedTools += tool.name
    }
    val draft = input("Una domanda", provider, conversation = conversation, preselected = setOf(recent))
    val preview = orchestrator.previewRequest(draft)
    assertEquals(listOf(old, recent), conversation.loadedGroups.toList())
    assertTrue(conversation.loadedCategories.isEmpty())
    orchestrator.ask(draft, MutableStateFlow(AssistantState.Idle))
    assertEquals(provider.streamed.single().tools, preview.tools)
    assertEquals(listOf(recent), conversation.loadedGroups.toList())
    val names = preview.tools.map { it.name }
    assertTrue(names.containsAll(recentTools.map { it.name }))
    assertFalse(names.any { it.startsWith("vecchio_") })
    assertTrue(ToolRegistry.SEARCH_TOOLS in names)
    assertTrue(tool.name in names)
  }

  private fun args(x: String) = buildJsonObject { put("x", JsonPrimitive(x)) }

  // F9.10b: una lettura arriva com'e', senza l'intestazione di prima (la prosa di una scrittura non certifica niente:
  // AiToolResultTextTest e ModelToolTextTest).
  @Test fun `legacy success prose of a read reaches the next provider as it is`() = runBlocking {
    val groq = FakeProvider(ProviderId.GROQ, listOf(Scripted.Calls(listOf("adesso" to args("created done"))), Scripted.Text("Unverified.")))
    orchestrator().ask(input("read", groq, preselected = setOf(G.HOURLY)), MutableStateFlow(AssistantState.Idle))
    val results = groq.streamed.last().messages.filterIsInstance<Message.ToolResult>()
    assertEquals("adesso ha ricevuto created done", results.single().content)
    assertEquals(1, now.calls.size)
  }

  @Test fun `dynamic part hook runs before model sees tool image`() = runBlocking {
    val groq = FakeProvider(ProviderId.GROQ, listOf(Scripted.Calls(listOf("screenshot" to buildJsonObject {})), Scripted.Text("Description.")))
    val screenshot = object : AiTool<Ctx> {
      override val name = "screenshot"
      override val group = G.DOCS
      override val description = "dynamic screen"
      override val parameters = Schema.obj(emptyMap())
      override suspend fun run(args: JsonObject, ctx: Ctx) = ToolOutput("screen", listOf(ContentPart.Image(byteArrayOf(1), "image/jpeg")))
    }
    val engine = AiOrchestrator(ToolRegistry(listOf(screenshot), G.entries), router, diagnostics)
    var images = 0
    val request = input("look", groq, preselected = setOf(G.DOCS), prepareParts = { parts ->
      images += parts.filterIsInstance<ContentPart.Image>().size
      listOf(ContentPart.Text("Declared helper interpretation"))
    })
    engine.ask(request, MutableStateFlow(AssistantState.Idle))
    assertEquals(1, images)
    assertTrue(groq.streamed.last().messages.filterIsInstance<Message.User>().any { it.toString().contains("Declared helper") })
    assertFalse(groq.streamed.last().messages.filterIsInstance<Message.User>().any { it.parts.any { part -> part is ContentPart.Image } })
  }

  @Test
  fun `typed outcome overrides prose and persistence receives untruncated output`() = runBlocking {
    val evidence = dev.antigravity.fluidengine.ai.tools.ToolResultDetails(dev.antigravity.fluidengine.ai.tools.ToolOutcome.COMPLETED)
    val fullText = "errore is a quoted word: " + "x".repeat(5000)
    var prepared = false
    var seen: ToolOutput? = null
    val tool = object : AiTool<Ctx> {
      override val name = "typed"
      override val group = G.HOURLY
      override val description = "typed"
      override val parameters = Schema.obj(mapOf("id" to Schema.str("id")), listOf("id"))
      override suspend fun run(args: JsonObject, ctx: Ctx): ToolOutput = error("identity overload required")
      override suspend fun run(args: JsonObject, ctx: Ctx, execution: dev.antigravity.fluidengine.ai.tools.ToolExecution): ToolOutput {
        assertTrue(prepared)
        assertEquals("persisted", execution.operationId)
        return ToolOutput(fullText, result = evidence)
      }
    }
    val groq = FakeProvider(ProviderId.GROQ, listOf(Scripted.Calls(listOf("typed" to buildJsonObject { put("id", JsonPrimitive("42")) })), Scripted.Text("Done.")))
    val orchestrator = AiOrchestrator(ToolRegistry(listOf(tool), G.entries), router, diagnostics)
    val request = AskInput(question = "execute", mode = AskMode.TEXT, language = "it", settings = AiSettings(),
      providers = listOf(ready(groq)), toolContext = Ctx(), systemPrompt = "assistant", conversation = Conversation(1, 0),
      actionsEnabled = true, preselectedGroups = setOf(G.HOURLY), strictToolExecution = true,
      prepareToolExecution = { prepared = true; dev.antigravity.fluidengine.ai.tools.ToolExecution("persisted") },
      onToolOutput = { _, identity, output -> assertEquals("persisted", identity?.operationId); seen = output })
    val result = orchestrator.ask(request, MutableStateFlow(AssistantState.Idle))
    assertTrue(result.log.tools.single().ok)
    assertEquals(evidence, result.log.tools.single().result)
    assertEquals(fullText, seen?.text)
    assertTrue(result.log.tools.single().chars <= dev.antigravity.fluidengine.ai.tools.ToolText.MAX_CHARS)
  }

  @Test
  fun `malformed arguments never dispatch even an empty schema tool`() = runBlocking {
    val groq = FakeProvider(ProviderId.GROQ, listOf(
      Scripted.Calls(listOf("adesso" to dev.antigravity.fluidengine.ai.provider.ToolCallAssembler.parseArguments("{"))),
      Scripted.Text("Argomenti non validi."),
    ))
    val result = orchestrator().ask(input("execute", groq, preselected = setOf(G.HOURLY), strict = true), MutableStateFlow(AssistantState.Idle))
    assertTrue(now.calls.isEmpty())
    assertFalse(result.log.tools.single().ok)
  }

  @Test
  fun `il tool del modello avanzato porta il resto del giro sul livello profondo`() = runBlocking {
    val groq = FakeProvider(
      ProviderId.GROQ,
      listOf(
        Scripted.Calls(listOf(ToolRegistry.DEEP_MODEL to buildJsonObject { put("motivo", JsonPrimitive("tanti dati")) })),
        Scripted.Calls(listOf("adesso" to args("a"))),
        Scripted.Text("Fatto."),
      ),
    )
    // Dalla 4.0 (F9.10f) il tool c'e' solo se l'app lo chiede: di serie il livello si decide prima del primo giro.
    val result = orchestrator(offerDeepTool = true, keepTurnModel = false).ask(input("una domanda difficile", groq), MutableStateFlow(AssistantState.Idle))

    assertEquals("Fatto.", result.answer)
    assertEquals(ModelTier.DEEP, result.tierReached)
    // Il primo giro col modello della chat, i successivi con quello profondo.
    assertEquals("modello-groq", groq.streamed.first().model)
    assertEquals("profondo-groq", groq.streamed.last().model)
    // E il tool si offre una volta sola: dal livello profondo non ha piu' senso.
    assertTrue(groq.streamed.first().tools.any { it.name == ToolRegistry.DEEP_MODEL })
    assertFalse(groq.streamed.last().tools.any { it.name == ToolRegistry.DEEP_MODEL })
    // Il lavoro continua: il tool del giro dopo e' stato eseguito lo stesso.
    assertEquals(listOf(args("a")), now.calls)
    // I modelli che hanno risposto, in ordine, senza ripetere il profondo che ha fatto due giri.
    assertEquals(
      listOf(ModelUse(ProviderId.GROQ, ModelTier.ROUTER, "piccolo"), ModelUse(ProviderId.GROQ, ModelTier.CHAT, "modello-groq"), ModelUse(ProviderId.GROQ, ModelTier.DEEP, "profondo-groq")),
      result.log.modelsUsed,
    )
  }

  @Test
  fun `due giri con chiamate parallele, poi la risposta in streaming, con gli stati in ordine`() = runBlocking {
    val groq = FakeProvider(
      ProviderId.GROQ,
      listOf(
        Scripted.Calls(listOf("adesso" to args("a"), "sole" to args("b")), preamble = "Controllo"),
        Scripted.Text("Piove alle 18. [[apri:Radar]]"),
      ),
      classifier = """{"gruppi":["orario","cielo"],"profondo":false}""",
    )
    val states = mutableListOf<AssistantState>()
    val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val collector = launch(Dispatchers.Unconfined) { state.collect { states += it } }
    val result = orchestrator().ask(input("piove?", groq), state)
    collector.cancel()

    assertEquals("Piove alle 18.", result.answer)
    assertEquals(listOf(AnswerChip("apri", "Radar")), result.chips)
    assertEquals(listOf("adesso", "sole"), result.toolsUsed)
    assertEquals(listOf(args("a")), now.calls)
    assertEquals(listOf(args("b")), sun.calls)
    assertEquals(ModelTier.CHAT, result.tierReached)
    // Lo stadio 1 e' andato sul modello piccolo con lo schema; il giro dei tool aveva i tool dei due gruppi.
    assertEquals("piccolo", groq.requests.single().model)
    assertTrue(groq.streamed.first().tools.map { it.name }.containsAll(listOf("adesso", "sole", ToolRegistry.MORE_TOOLS)))
    // Il secondo giro porta la risposta dei tool nell'ordine delle chiamate.
    val second = groq.streamed[1].messages
    val results = second.filterIsInstance<Message.ToolResult>()
    assertEquals(listOf("call_0", "call_1"), results.map { it.callId })
    assertEquals("adesso ha ricevuto a", results[0].content)
    // Il preambolo prima delle tool call non e' mai diventato una risposta.
    assertTrue(states.none { it is AssistantState.Answering && it.partial == "Controllo" })
    assertTrue(states.any { it is AssistantState.Classifying })
    assertTrue(states.any { it is AssistantState.Working && it.statusKey == G.HOURLY.statusKey && it.statusExtra == 1 })
    assertTrue(states.any { it is AssistantState.Answering })
    assertEquals(1, diagnostics.entries.value.size)
    assertEquals(listOf("orario", "cielo"), diagnostics.entries.value.first().groups)
    assertEquals(mapOf(ModelTier.ROUTER to "piccolo", ModelTier.CHAT to "modello-groq"), diagnostics.entries.value.first().models)
  }

  @Test
  fun `il pre-router dell'app salta lo stadio 1, il suggerimento arriva al router`() = runBlocking {
    val groq = FakeProvider(ProviderId.GROQ, listOf(Scripted.Text("Sereno.")))
    val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
    orchestrator().ask(input("?", groq, preselected = setOf(G.SKY)), state)
    assertTrue(groq.requests.isEmpty())
    assertTrue(groq.streamed.single().tools.any { it.name == "sole" })
    assertTrue(groq.streamed.single().tools.none { it.name == "adesso" })

    val hinted = FakeProvider(ProviderId.GROQ, listOf(Scripted.Text("Sereno.")))
    orchestrator().ask(input("?", hinted, hint = setOf(G.SKY)), state)
    val routerMessage = hinted.requests.single().messages.filterIsInstance<Message.User>().single().text
    assertTrue(routerMessage.contains("Gruppi probabili: cielo"))
  }

  @Test
  fun `il router che dice profondo fa partire il giro sul modello profondo`() = runBlocking {
    val groq = FakeProvider(ProviderId.GROQ, listOf(Scripted.Text("Ecco.")), classifier = """{"gruppi":["documenti"],"profondo":true}""")
    val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val result = orchestrator().ask(input("cosa dice la circolare?", groq), state)
    assertEquals("profondo-groq", groq.streamed.single().model)
    assertEquals(ModelTier.DEEP, result.tierReached)
  }

  @Test
  fun `un allegato che il modello profondo regge entra come parte e alza il livello`() = runBlocking {
    val gemini = FakeProvider(
      ProviderId.GEMINI,
      listOf(Scripted.Calls(listOf("allegato" to JsonObject(emptyMap()))), Scripted.Text("La gita e' il 12.")),
      classifier = """{"gruppi":["documenti"],"profondo":false}""",
    )
    val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val result = orchestrator(keepTurnModel = false).ask(input("cosa dice l'allegato?", gemini), state)
    assertEquals("La gita e' il 12.", result.answer)
    assertEquals("modello-gemini", gemini.streamed[0].model)
    assertEquals("profondo-gemini", gemini.streamed[1].model)
    val withParts = gemini.streamed[1].messages.filterIsInstance<Message.User>().last()
    assertTrue(withParts.hasBinaryParts)
    assertTrue(withParts.text.contains("circolare.pdf"))
    assertEquals(ModelTier.DEEP, result.tierReached)
    assertEquals("profondo-gemini", diagnostics.entries.value.first().models[ModelTier.DEEP])
  }

  @Test
  fun `un allegato che il modello non regge passa dalla traduzione dell'app`() = runBlocking {
    val groq = FakeProvider(
      ProviderId.GROQ,
      listOf(Scripted.Calls(listOf("allegato" to JsonObject(emptyMap()))), Scripted.Text("Dice che la gita e' il 12.")),
      classifier = """{"gruppi":["documenti"],"profondo":false}""",
    )
    val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val result = orchestrator().ask(input("?", groq, fallback = { "TESTO ESTRATTO: gita il 12" }), state)
    assertEquals("Dice che la gita e' il 12.", result.answer)
    val user = groq.streamed[1].messages.filterIsInstance<Message.User>().last()
    assertFalse(user.hasBinaryParts)
    assertTrue(user.text.contains("TESTO ESTRATTO"))
    assertEquals(ModelTier.CHAT, result.tierReached)
  }

  @Test
  fun `un flusso che si spezza dopo del testo si rifa' senza stream`() = runBlocking {
    val groq = FakeProvider(
      ProviderId.GROQ,
      listOf(Scripted.Broken("Piove al", AiError.Network("connessione caduta"))),
      completes = listOf("Piove alle 18, poi smette."),
    )
    val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val result = orchestrator().ask(input("piove?", groq), state)
    assertEquals("Piove alle 18, poi smette.", result.answer)
    // Una richiesta senza schema: la riprova non-stream, con lo stesso modello del giro.
    val retry = groq.requests.single { it.jsonSchema == null }
    assertEquals("modello-groq", retry.model)
    assertEquals(1, groq.streamed.size)
  }

  @Test
  fun `un flusso che si spezza prima di dire qualcosa segue il failover`() = runBlocking {
    val groq = FakeProvider(ProviderId.GROQ, listOf(Scripted.Fail(AiError.Network("giu'")), Scripted.Text("Ora va.")))
    val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val result = orchestrator().ask(input("?", groq), state)
    assertEquals("Ora va.", result.answer)
    assertTrue(groq.requests.none { it.jsonSchema == null })
    assertEquals(2, groq.streamed.size)
  }

  @Test
  fun `un 429 su Groq passa a Gemini con la stessa conversazione`() = runBlocking {
    val groq = FakeProvider(ProviderId.GROQ, listOf(Scripted.Fail(AiError.RateLimited(3.0, RateLimitInfo.EMPTY, message = "429"))))
    val gemini = FakeProvider(ProviderId.GEMINI, listOf(Scripted.Text("Da Gemini: sereno.")))
    val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val result = orchestrator().ask(input("che tempo fa?", groq, gemini), state)
    assertEquals("Da Gemini: sereno.", result.answer)
    assertEquals(ProviderId.GEMINI, result.provider)
    assertEquals("modello-gemini", gemini.streamed.single().model)
    assertEquals(listOf(ProviderId.GEMINI), result.log.switchedTo)
    assertTrue(gemini.streamed.single().messages.any { it is Message.User && it.text == "che tempo fa?" })
  }

  @Test
  fun `un 429 senza riserve aspetta il retry-after con il conto alla rovescia`() = runBlocking {
    val groq = FakeProvider(
      ProviderId.GROQ,
      listOf(Scripted.Fail(AiError.RateLimited(1.0, RateLimitInfo.EMPTY, message = "429")), Scripted.Text("Ora va.")),
    )
    val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val seen = mutableListOf<AssistantState>()
    val collector = launch(Dispatchers.Unconfined) { state.collect { seen += it } }
    val result = orchestrator().ask(input("?", groq), state)
    collector.cancel()
    assertEquals("Ora va.", result.answer)
    assertTrue(seen.any { it is AssistantState.WaitingRateLimit && it.secondsLeft == 1 })
    assertEquals(1, result.log.waitedSeconds)
  }

  @Test
  fun `dopo sei giri di tool si forza la risposta, con gli strumenti e tool_choice none`() = runBlocking {
    val loops = (1..5).map { Scripted.Calls(listOf("adesso" to args("$it"))) } + Scripted.Text("Basta cosi'.") + Scripted.Text("mai")
    val groq = FakeProvider(ProviderId.GROQ, loops)
    val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val result = orchestrator(maxRounds = 6).ask(input("?", groq), state)
    // 5 giri con tool + il sesto forzato = 6 stream; il settimo copione non parte.
    assertEquals(6, groq.streamed.size)
    val last = groq.streamed.last()
    // F9.10c: gli schemi restano (la cache dei prompt li riusa), con tool_choice none, e la frase va in coda come
    // messaggio: prima era un messaggio di sistema senza schemi.
    assertEquals(groq.streamed[4].tools, last.tools)
    assertEquals(ToolChoice.None, last.toolChoice)
    assertTrue(last.messages.last().let { it is Message.User && it.text == AiPrompts.forceFinal("it") })
    assertEquals("Basta cosi'.", result.answer)
    assertEquals(5, now.calls.size)
  }

  @Test
  fun `una tool call al giro forzato si ignora e vale il testo`() = runBlocking {
    val loops = (1..5).map { Scripted.Calls(listOf("adesso" to args("$it"))) } + Scripted.Calls(listOf("adesso" to args("6")), preamble = "Riassumo.")
    val groq = FakeProvider(ProviderId.GROQ, loops)
    val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val result = orchestrator(maxRounds = 6).ask(input("?", groq), state)
    assertEquals("Riassumo.", result.answer)
    assertEquals(5, now.calls.size)
  }

  @Test
  fun `altri_tool aggiunge un gruppo al giro dopo, ma mai le azioni se sono spente`() = runBlocking {
    val groq = FakeProvider(
      ProviderId.GROQ,
      listOf(
        Scripted.Calls(listOf(ToolRegistry.MORE_TOOLS to buildJsonObject { put("gruppo", JsonPrimitive("cielo")) })),
        Scripted.Calls(listOf(ToolRegistry.MORE_TOOLS to buildJsonObject { put("gruppo", JsonPrimitive("app")) })),
        Scripted.Calls(listOf("sole" to args("z"))),
        Scripted.Text("Tramonta alle 20."),
      ),
    )
    val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val result = orchestrator().ask(input("quando tramonta?", groq), state)
    assertEquals("Tramonta alle 20.", result.answer)
    assertTrue(groq.streamed[0].tools.none { it.name == "sole" })
    assertTrue(groq.streamed[1].tools.any { it.name == "sole" })
    assertEquals(listOf(args("z")), sun.calls)
    assertEquals(listOf("orario", "cielo"), diagnostics.entries.value.first().groups)
  }

  @Test
  fun `la cancellazione a meta' stream non tocca la conversazione`() = runBlocking {
    val groq = FakeProvider(ProviderId.GROQ, listOf(Scripted.Text("Una risposta lunga che non finira' mai perche' verra' fermata prima.")))
    val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val conversation = Conversation(1L, 0L)
    val job = launch {
      runCatching { orchestrator().ask(input("?", groq, conversation = conversation), state) }
    }
    while (state.value !is AssistantState.Answering) delay(2)
    job.cancel(CancellationException("stop"))
    job.join()
    assertTrue(conversation.exchanges.isEmpty())
  }

  @Test
  fun `senza provider la domanda fallisce con NO_KEYS`() = runBlocking {
    val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val error = runCatching { orchestrator().ask(input("?"), state) }.exceptionOrNull()
    assertTrue(error is AssistantFailure && (error as AssistantFailure).kind == FailureKind.NO_KEYS)
  }

  @Test
  fun `su OpenRouter lo stadio 1 si salta e il catalogo parte intero`() = runBlocking {
    val openRouter = FakeProvider(ProviderId.OPENROUTER, listOf(Scripted.Text("Tutto sereno.")))
    val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
    orchestrator().ask(input("?", openRouter), state)
    assertTrue(openRouter.requests.isEmpty())
    val tools = openRouter.streamed.single().tools.map { it.name }
    assertTrue(tools.containsAll(listOf("adesso", "sole", "allegato")))
    assertTrue(tools.none { it == ToolRegistry.MORE_TOOLS })
  }

  @Test
  fun `col servizio fissato un 429 aspetta anche se c'e' una riserva, e non si cambia mai provider`() = runBlocking {
    val groq = FakeProvider(ProviderId.GROQ, listOf(Scripted.Fail(AiError.RateLimited(1.0, RateLimitInfo.EMPTY, message = "429")), Scripted.Text("Ora va.")))
    val gemini = FakeProvider(ProviderId.GEMINI, listOf(Scripted.Text("mai")))
    val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val seen = mutableListOf<AssistantState>()
    val collector = launch(Dispatchers.Unconfined) { state.collect { seen += it } }
    val result = orchestrator().ask(input("?", groq, gemini, pin = true), state)
    collector.cancel()
    assertEquals("Ora va.", result.answer)
    assertEquals(ProviderId.GROQ, result.provider)
    assertTrue(result.log.switchedTo.isEmpty())
    assertTrue(seen.any { it is AssistantState.WaitingRateLimit })
    assertTrue(seen.none { it is AssistantState.SwitchingProvider })
    assertTrue(gemini.streamed.isEmpty() && gemini.requests.isEmpty())
    assertEquals(listOf(ModelUse(ProviderId.GROQ, ModelTier.ROUTER, "piccolo"), ModelUse(ProviderId.GROQ, ModelTier.CHAT, "modello-groq")), result.log.modelsUsed)
  }

  @Test
  fun `col servizio fissato un 429 che non passa fallisce con RATE_LIMITED senza toccare la riserva`() = runBlocking {
    val groq = FakeProvider(ProviderId.GROQ, listOf(Scripted.Fail(AiError.RateLimited(70.0, RateLimitInfo.EMPTY, message = "429"))))
    val gemini = FakeProvider(ProviderId.GEMINI, listOf(Scripted.Text("mai")))
    val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val error = runCatching { orchestrator().ask(input("?", groq, gemini, pin = true), state) }.exceptionOrNull()
    assertTrue(error is AssistantFailure && (error as AssistantFailure).kind == FailureKind.RATE_LIMITED)
    assertEquals(70, (error as AssistantFailure).retryAfterSec)
    assertTrue(gemini.streamed.isEmpty())
  }

  @Test
  fun `col servizio fissato lo stadio 1 che fallisce non fa fallire la domanda`() = runBlocking {
    val groq = FakeProvider(ProviderId.GROQ, listOf(Scripted.Text("Sereno.")), classifierError = AiError.Server(503, "down"))
    val gemini = FakeProvider(ProviderId.GEMINI, listOf(Scripted.Text("mai")))
    val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val result = orchestrator().ask(input("quando tramonta?", groq, gemini, hint = setOf(G.SKY), pin = true), state)
    assertEquals("Sereno.", result.answer)
    assertEquals(ProviderId.GROQ, result.provider)
    assertTrue(gemini.requests.isEmpty() && gemini.streamed.isEmpty())
    // Una riprova sul router, poi il ripiego: i gruppi di default e il suggerimento dell'app.
    assertEquals(2, groq.requests.count { it.jsonSchema != null })
    val tools = groq.streamed.single().tools.map { it.name }
    assertTrue(tools.containsAll(listOf("adesso", "sole")))
    assertTrue(result.log.classifierUsed)
    assertTrue(result.log.modelsUsed.none { it.tier == ModelTier.ROUTER })
  }

  @Test
  fun `la riserva riparte dalla chat, non dal profondo del provider di prima`() = runBlocking {
    val groq = FakeProvider(ProviderId.GROQ, listOf(Scripted.Fail(AiError.RateLimited(3.0, RateLimitInfo.EMPTY, message = "429"))), classifier = """{"gruppi":["orario"],"profondo":true}""")
    val gemini = FakeProvider(ProviderId.GEMINI, listOf(Scripted.Text("Da Gemini.")))
    val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val result = orchestrator().ask(input("una domanda difficile", groq, gemini), state)
    assertEquals("profondo-groq", groq.streamed.single().model)
    assertEquals("modello-gemini", gemini.streamed.single().model)
    assertEquals(ModelTier.CHAT, result.tierReached)
    assertEquals(listOf(ModelUse(ProviderId.GROQ, ModelTier.ROUTER, "piccolo"), ModelUse(ProviderId.GEMINI, ModelTier.CHAT, "modello-gemini")), result.log.modelsUsed)
    assertEquals("modello-gemini", result.log.models[ModelTier.CHAT])
    assertNull(result.log.models[ModelTier.DEEP])

    // Se invece il profondo l'ha chiesto l'app, sulla riserva resta il profondo.
    val groq2 = FakeProvider(ProviderId.GROQ, listOf(Scripted.Fail(AiError.RateLimited(3.0, RateLimitInfo.EMPTY, message = "429"))))
    val gemini2 = FakeProvider(ProviderId.GEMINI, listOf(Scripted.Text("Da Gemini, a fondo.")))
    val deep = orchestrator().ask(input("?", groq2, gemini2, deep = true), state)
    assertEquals("profondo-gemini", gemini2.streamed.single().model)
    assertEquals(ModelTier.DEEP, deep.tierReached)
  }
}

package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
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
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.antigravity.fluidengine.ai.provider.Usage
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/* F9.10e - La storia lunga, le sue parti una per una: dove si riassume, quando un riassunto non vale piu', gli allegati, le opzioni. */

private enum class HrGroup(override val id: String, override val statusKey: String, override val hint: String) : AiToolGroup {
  G("g", "g", "g"),
}

private class HrTool : AiTool<Unit> {
  override val name = "leggi"
  override val group: AiToolGroup = HrGroup.G
  override val description = "Legge"
  override val parameters: JsonObject = Schema.obj(emptyMap())
  override suspend fun run(args: JsonObject, ctx: Unit): ToolOutput = ToolOutput("letto")
}

private class HrProvider : ChatProvider {
  override val id: ProviderId = ProviderId.OPENROUTER
  val streamed = mutableListOf<ChatRequest>()
  val completed = mutableListOf<ChatRequest>()
  override suspend fun complete(request: ChatRequest): ChatTurn {
    completed += request
    return ChatTurn(Message.Assistant("in breve: domande vecchie"), FinishReason.STOP, Usage(900, 40, 940), RateLimitInfo.EMPTY)
  }
  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    streamed += request.copy(messages = request.messages.toList())
    emit(ChatDelta.Text("risposta " + "x".repeat(3_500)))
    emit(ChatDelta.Finish(FinishReason.STOP, Usage(1_000, 10, 1_010), RateLimitInfo.EMPTY))
  }
  override suspend fun listModels(): ModelCatalogue = ModelCatalogue(emptyList(), emptyList())
  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = Transcript("", null)
}

class HistoryReplayTest {

  private val registry = ToolRegistry(listOf(HrTool()), HrGroup.entries)
  private val router = AiRouter(HrGroup.entries, null, "un test", defaultGroups = listOf(HrGroup.G))

  private fun exchange(i: Int, answerChars: Int = 3_500, attachments: List<ContentPart> = emptyList(), messages: List<Message> = emptyList()) =
    Exchange("domanda $i", "risposta $i " + "x".repeat(answerChars), emptyList(), ProviderId.GROQ, i.toLong(), attachments, messages)

  private fun ask(
    provider: HrProvider,
    conversation: Conversation,
    question: String,
    config: AiOrchestratorConfig = AiOrchestratorConfig(),
    context: String = "",
    window: Int? = null,
    attachments: List<ContentPart> = emptyList(),
  ): AskResult = runBlocking {
    val catalogue = window?.let { ModelCatalogue(listOf(ModelInfo("chat", "chat", ModelKind.CHAT, contextWindow = it, supportsVision = true)), emptyList()) }
    AiOrchestrator(registry, router, AiDiagnosticsLog(), config = config).ask(
      AskInput(
        question = question, mode = AskMode.TEXT, language = "it", settings = AiSettings(),
        providers = listOf(ReadyProvider(provider, "chat", "stt", "piccolo", catalogue = catalogue)), toolContext = Unit,
        systemPrompt = "sei un assistente", conversation = conversation, actionsEnabled = true,
        preselectedGroups = setOf(HrGroup.G), turnContext = context, attachments = attachments,
      ),
      MutableStateFlow(AssistantState.Idle),
    )
  }

  @Test
  fun `si riassume solo quando la storia non ci sta, mai l'ultimo scambio, e fino a meta' del budget`() {
    val conversation = Conversation(1L, 0L)
    (1..4).forEach { conversation.exchanges += exchange(it) }
    // ~1.000 gettoni per scambio: 4.000 stanno in 5.000, non in 3.000.
    assertEquals(0, HistoryCompactor.foldPoint(conversation, budgetTokens = 5_000))
    val fold = HistoryCompactor.foldPoint(conversation, budgetTokens = 3_000)
    // Resta quello che sta in 1.500 col posto del riassunto (700): un solo scambio, l'ultimo.
    assertEquals(3, fold)
    // Anche con un budget minuscolo l'ultimo non si riassume.
    assertEquals(3, HistoryCompactor.foldPoint(conversation, budgetTokens = 10))
  }

  @Test
  fun `un riassunto vale solo per gli scambi che ha riassunto`() {
    val conversation = Conversation(1L, 0L)
    (1..4).forEach { conversation.exchanges += exchange(it) }
    conversation.summary = HistorySummary("riassunto", 2, lastAtMillis = 2L, lastQuestion = "domanda 2")
    assertEquals(2, HistoryCompactor.covered(conversation))
    val replay = HistoryCompactor.replay(conversation)
    assertTrue((replay.first() as Message.User).text.startsWith("Riassunto delle prime 2 domande"))
    assertEquals("domanda 3", (replay[1] as Message.User).text)
    // La conversazione ricostruita dall'app con altri scambi: il riassunto non vale, la storia torna intera.
    val rebuilt = Conversation(1L, 0L)
    (5..8).forEach { rebuilt.exchanges += exchange(it) }
    rebuilt.summary = conversation.summary
    assertEquals(0, HistoryCompactor.covered(rebuilt))
    assertEquals("domanda 5", (HistoryCompactor.replay(rebuilt).first() as Message.User).text)
  }

  @Test
  fun `gli allegati dell'utente tornano interi solo con l'ultimo scambio, poi una riga`() {
    val image = ContentPart.Image(byteArrayOf(1, 2, 3), "image/png")
    val sent = listOf(Message.User(listOf(ContentPart.Text("cosa vedi?"), image)), Message.Assistant(text = "Un gatto."))
    val first = exchange(1, attachments = listOf(image), messages = sent)
    assertEquals(sent, HistoryCompactor.replayOf(first, last = true))
    val older = HistoryCompactor.replayOf(first, last = false).first() as Message.User
    assertFalse(older.hasBinaryParts)
    assertEquals("cosa vedi?\n(qui c'era un allegato (immagine), gia' letto in quella domanda)", older.text)
  }

  @Test
  fun `con historyKeepsTurnContext spento la domanda torna senza il suo contesto`() {
    val provider = HrProvider()
    val conversation = Conversation(1L, 0L)
    val config = AiOrchestratorConfig(historyKeepsTurnContext = false)
    ask(provider, conversation, "che ore sono?", config, context = "Adesso: ore 17:40")
    ask(provider, conversation, "e domani?", config, context = "Adesso: ore 17:43")
    assertEquals("che ore sono?", (provider.streamed[1].messages[1] as Message.User).text)
    assertTrue((provider.streamed[1].messages.last() as Message.User).text.endsWith("ore 17:43"))
  }

  @Test
  fun `con longHistory spento la storia e' quella di prima della 4_0`() {
    val provider = HrProvider()
    val conversation = Conversation(1L, 0L)
    (1..9).forEach { conversation.exchanges += exchange(it, answerChars = 1_000) }
    ask(provider, conversation, "ancora", AiOrchestratorConfig(longHistory = false), window = 12_000)
    val history = provider.streamed.single().messages.drop(1).dropLast(1)
    assertEquals(HistoryCompactor.MAX_PAIRS * 2, history.size)
    assertEquals(HistoryCompactor.OLD_ANSWER_CHARS, (history[1] as Message.Assistant).text!!.length)
    assertTrue(provider.completed.isEmpty())
    assertNull(conversation.summary)
  }

  @Test
  fun `il riassunto conta fra le chiamate e nei gettoni, e il log lo dice`() {
    val provider = HrProvider()
    val conversation = Conversation(1L, 0L)
    (1..4).forEach { conversation.exchanges += exchange(it) }
    val result = ask(provider, conversation, "domanda 5", window = 12_000)
    assertEquals(3, result.log.summarized)
    assertEquals(2, result.log.calls)
    assertEquals(1_900, result.usage?.promptTokens)
    val summary = conversation.summary!!
    assertEquals("in breve: domande vecchie", summary.text)
    assertEquals(3, summary.exchanges)
    assertTrue(summary.byModel)
    // La chiamata del riassunto: il modello piccolo, senza ragionamento, col tetto del riassunto.
    val request = provider.completed.single()
    assertEquals("piccolo", request.model)
    assertEquals(700, request.maxOutputTokens)
    // Lo scambio nuovo e' salvato com'e' partito: la domanda, la risposta.
    val saved = conversation.exchanges.last().messages
    assertEquals(listOf("domanda 5"), saved.filterIsInstance<Message.User>().map { it.text })
    assertTrue((saved.last() as Message.Assistant).text!!.startsWith("risposta "))
  }

  @Test
  fun `la storia lunga non supera la finestra di un modello piccolo, anche senza tetto del servizio`() {
    // OpenRouter con un modello da 16.000: prima la storia poteva arrivare a 60.000 gettoni, oltre la finestra.
    val provider = HrProvider()
    val conversation = Conversation(1L, 0L)
    (1..12).forEach { conversation.exchanges += exchange(it) }
    ask(provider, conversation, "ancora", window = 16_000)
    val history = provider.streamed.single().messages.drop(1).dropLast(1)
    assertTrue(HistoryCompactor.estimateTokens(history) <= 16_000 / 3)
  }
}

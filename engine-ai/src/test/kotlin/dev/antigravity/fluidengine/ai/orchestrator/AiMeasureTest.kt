package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.GeminiCodec
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.OpenAiCompatCodec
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/*
 * F9.10a - Misurare. I fornitori dicono quanti gettoni d'ingresso hanno ripreso dalla cache e quanti ne ha spesi il
 * ragionamento; prima l'engine li buttava. E una domanda deve dire quante chiamate ha fatto in fila e quanto si e'
 * aspettato il primo pezzo: e' cio' che l'utente sente come attesa.
 */

private enum class F10aGroup(override val id: String, override val statusKey: String, override val hint: String) : AiToolGroup {
  METEO("meteo", "weather", "il meteo"),
}

private class F10aTool : AiTool<Unit> {
  override val name = "meteo_domani"
  override val group: AiToolGroup = F10aGroup.METEO
  override val description = "il meteo di domani"
  override val parameters = Schema.obj(emptyMap())
  override suspend fun run(args: JsonObject, ctx: Unit): ToolOutput = ToolOutput("domani: sole, 12 gradi")
}

/** Un giro di copione: le parti che arrivano, in ordine, e l'uso che il fornitore dichiara alla fine. */
private class F10aProvider(private val turns: List<Pair<List<ChatDelta>, Usage?>>) : ChatProvider {
  override val id: ProviderId = ProviderId.GEMINI
  private var next = 0
  override suspend fun complete(request: ChatRequest): ChatTurn =
    ChatTurn(Message.Assistant("""{"gruppi":["meteo"],"profondo":false}"""), FinishReason.STOP, Usage(300, 10, 310, cachedPromptTokens = 0), RateLimitInfo.EMPTY)

  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    val (deltas, usage) = turns[next++]
    deltas.forEach { emit(it) }
    val finish = if (deltas.any { it is ChatDelta.ToolCallPart }) FinishReason.TOOL_CALLS else FinishReason.STOP
    emit(ChatDelta.Finish(finish, usage, RateLimitInfo.EMPTY))
  }

  override suspend fun listModels(): ModelCatalogue = ModelCatalogue(emptyList(), emptyList())
  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = Transcript("", null)
}

class AiMeasureTest {

  @Test
  fun `l'uso del dialetto OpenAI tiene i gettoni in cache e quelli del ragionamento`() {
    // Groq e OpenRouter: prompt_tokens_details.cached_tokens, completion_tokens_details.reasoning_tokens.
    val body = Json.parseToJsonElement(
      """{"prompt_tokens":4200,"completion_tokens":180,"total_tokens":4380,
        "prompt_tokens_details":{"cached_tokens":3584},"completion_tokens_details":{"reasoning_tokens":120},"cost":0.0012}""",
    )
    val usage = OpenAiCompatCodec.usage(body)!!
    assertEquals(4200, usage.promptTokens)
    assertEquals(3584, usage.cachedPromptTokens)
    assertEquals(120, usage.reasoningTokens)
    assertEquals(0.0012, usage.costUsd!!, 1e-9)
    assertEquals(3584.0 / 4200.0, usage.cachedShare!!, 1e-9)
    // Chi non lo dice resta "non detto", non zero.
    val plain = OpenAiCompatCodec.usage(Json.parseToJsonElement("""{"prompt_tokens":10,"completion_tokens":2,"total_tokens":12}"""))!!
    assertNull(plain.cachedPromptTokens)
    assertNull(plain.cachedShare)
  }

  @Test
  fun `l'uso dentro lo stream, anche quello di Groq in x_groq, porta la cache`() {
    val state = OpenAiCompatCodec.StreamState()
    OpenAiCompatCodec.parseStreamChunk(
      """{"choices":[{"delta":{},"finish_reason":"stop"}],"x_groq":{"usage":{"prompt_tokens":5000,"completion_tokens":40,"total_tokens":5040,"prompt_tokens_details":{"cached_tokens":4096}}}}""",
      state,
    )
    assertEquals(4096, state.usage?.cachedPromptTokens)
  }

  @Test
  fun `l'uso di Gemini tiene i gettoni in cache e i pensieri a parte`() {
    val usage = GeminiCodec.usage(
      Json.parseToJsonElement("""{"promptTokenCount":6000,"candidatesTokenCount":200,"thoughtsTokenCount":350,"cachedContentTokenCount":4100,"totalTokenCount":6550}"""),
    )!!
    assertEquals(6000, usage.promptTokens)
    // I pensieri restano dentro l'uscita, come prima, e in piu' si sanno da soli.
    assertEquals(550, usage.completionTokens)
    assertEquals(350, usage.reasoningTokens)
    assertEquals(4100, usage.cachedPromptTokens)
  }

  @Test
  fun `la somma degli usi somma la cache, e due non detti restano non detti`() {
    val a = Usage(100, 10, 110, cachedPromptTokens = 60, reasoningTokens = 4)
    val b = Usage(200, 20, 220)
    assertEquals(60, (a + b).cachedPromptTokens)
    assertEquals(4, (a + b).reasoningTokens)
    assertNull((b + b).cachedPromptTokens)
    assertNull((b + b).reasoningTokens)
  }

  @Test
  fun `una domanda dice quante chiamate ha fatto in fila, quanto ha aspettato il primo pezzo, e la cache di tutti i giri`() = runBlocking {
    var now = 0L
    // Ogni lettura dell'orologio va avanti di 10 ms: i tempi sono numeri veri, non zero.
    val clock = { now += 10; now }
    val provider = F10aProvider(
      listOf(
        listOf<ChatDelta>(ChatDelta.ToolCallPart(0, "c1", "meteo_domani", "{}")) to Usage(4000, 20, 4020, cachedPromptTokens = 0),
        listOf<ChatDelta>(ChatDelta.Text("Domani "), ChatDelta.Text("c'e' il sole, con dodici gradi.")) to Usage(4100, 30, 4130, cachedPromptTokens = 3900),
      ),
    )
    val events = mutableListOf<AiUsageEvent>()
    val registry = ToolRegistry(listOf(F10aTool()), F10aGroup.entries)
    val orchestrator = AiOrchestrator(
      registry, AiRouter(F10aGroup.entries, null, "un test", defaultGroups = listOf(F10aGroup.METEO)), AiDiagnosticsLog(),
      clock = clock, usageSink = { events += it },
    )
    val result = orchestrator.ask(
      AskInput(
        question = "che tempo fa domani?",
        mode = AskMode.TEXT,
        language = "it",
        settings = AiSettings(),
        providers = listOf(ReadyProvider(provider, "chat", "stt", "piccolo")),
        toolContext = Unit,
        systemPrompt = "sei un assistente",
        conversation = Conversation(1L, 0L),
        actionsEnabled = true,
      ),
      MutableStateFlow(AssistantState.Idle),
    )
    // Il router e i due giri: tre chiamate in fila.
    assertEquals(3, result.log.calls)
    assertEquals(listOf(ModelTier.ROUTER, ModelTier.CHAT, ModelTier.CHAT), events.map { it.tier })
    // Il router non e' in stream: niente primo pezzo. I giri si'.
    assertNull(events[0].firstDeltaMillis)
    assertTrue(events.drop(1).all { (it.firstDeltaMillis ?: -1) > 0 })
    // Il primo testo della risposta e' arrivato, e dopo l'inizio della domanda.
    assertNotNull(result.log.firstTextMillis)
    assertTrue(result.log.firstTextMillis!! in 1..result.log.durationMillis)
    // La cache dei giri si somma nell'uso della domanda.
    assertEquals(3900, result.log.usage?.cachedPromptTokens)
  }
}

package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.GeminiCodec
import dev.antigravity.fluidengine.ai.provider.GeminiProvider
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.OpenAiCompatCodec
import dev.antigravity.fluidengine.ai.provider.OpenAiCompatProvider
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private enum class A3Group(override val id: String, override val statusKey: String, override val hint: String) : AiToolGroup {
  AZIONI("azioni", "actions", "azioni"),
}

private class A3ActionTool(override val name: String = "segna_lette") : AiTool<Unit> {
  val runs = AtomicInteger()
  val seenArgs = mutableListOf<JsonObject>()
  override val group: AiToolGroup = A3Group.AZIONI
  override val description = "Segna come letta una circolare"
  override val isAction = true
  override val parameters = Schema.obj(mapOf("id" to Schema.str("id della circolare")))
  override suspend fun run(args: JsonObject, ctx: Unit): ToolOutput {
    runs.incrementAndGet()
    seenArgs += args
    return ToolOutput("fatto")
  }
}

private sealed interface A3Turn {
  data class Stream(val deltas: List<ChatDelta>) : A3Turn
  data class Broken(val prefix: String, val error: AiError) : A3Turn
}

private class A3FakeProvider(
  override val id: ProviderId,
  turns: List<A3Turn>,
  completes: List<ChatTurn> = emptyList(),
) : ChatProvider {
  private val streamQueue = ArrayDeque(turns)
  private val completeQueue = ArrayDeque(completes)
  val streamed = mutableListOf<ChatRequest>()
  val completed = mutableListOf<ChatRequest>()

  override suspend fun complete(request: ChatRequest): ChatTurn {
    completed += request.copy(messages = request.messages.toList())
    return completeQueue.removeFirstOrNull() ?: error("complete() non previsto")
  }

  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    streamed += request.copy(messages = request.messages.toList())
    when (val turn = streamQueue.removeFirstOrNull() ?: error("stream() oltre il copione")) {
      is A3Turn.Stream -> turn.deltas.forEach { emit(it) }
      is A3Turn.Broken -> {
        emit(ChatDelta.Text(turn.prefix))
        throw turn.error
      }
    }
  }

  override suspend fun listModels(): ModelCatalogue = ModelCatalogue(emptyList(), emptyList())
  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = Transcript("", null)
}

/**
 * R39.5 · A3: una risposta dichiarata tagliata (`LENGTH`), bloccata (`BLOCKED`) o in errore esplicito
 * (`MALFORMED_FUNCTION_CALL` di Gemini, `"error"` OpenAI-compat) non esegue le chiamate a strumenti raccolte;
 * passa dal percorso gia' esistente (`decideEmpty` / `retryAfterEmpty`) senza duplicare testo o azioni ne'
 * lasciare chiamate orfane nella conversazione. Un valore di fine sconosciuto mappato in `FinishReason.OTHER`
 * continua invece a lasciar passare le chiamate valide.
 */
class R395A3IncompleteTurnTest {

  private fun router() = AiRouter(A3Group.entries, null, "test", defaultGroups = listOf(A3Group.AZIONI))

  private fun ready(provider: ChatProvider, model: String = "modello-${provider.id.id}") =
    ReadyProvider(provider, model, "stt", null)

  private fun askInput(
    vararg providers: ReadyProvider,
    conversation: Conversation = Conversation(1L, 0L),
    pin: Boolean = true,
    prepared: AtomicInteger = AtomicInteger(),
  ) = AskInput(
    question = "Segna letta la circolare 42",
    mode = AskMode.TEXT,
    language = "it",
    settings = AiSettings(),
    providers = providers.toList(),
    toolContext = Unit,
    systemPrompt = "sei un assistente",
    conversation = conversation,
    actionsEnabled = true,
    preselectedGroups = setOf(A3Group.AZIONI),
    pinProvider = pin,
    strictToolExecution = true,
    prepareToolExecution = {
      prepared.incrementAndGet()
      ToolExecution("op-${prepared.get()}")
    },
  )

  private fun localCompat(server: TinyHttpServer, id: ProviderId = ProviderId.OPENROUTER) =
    object : OpenAiCompatProvider(AiHttp("test"), server.base, "k") {
      override val id: ProviderId = id
      override fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>) = Unit
      override suspend fun listModels(): ModelCatalogue = error("non previsto")
      override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = error("non previsto")
    }

  private fun sse(response: TinyHttpServer.Response, wire: String) {
    response.begin(200, mapOf("Content-Type" to "text/event-stream"))
    response.write(wire)
  }

  private fun event(data: String): String = "data: $data\n\n"

  @Test
  fun `LENGTH con chiamate scarta il giro, riprova con piu token, non ripete azioni ne testo ne lascia chiamate orfane`() = runBlocking {
    val tool = A3ActionTool()
    val prepared = AtomicInteger()
    val preamble = "Sto controllando la circolare scolastica numero 42 per segnarla letta."
    val provider = A3FakeProvider(
      ProviderId.GROQ,
      listOf(
        A3Turn.Stream(
          listOf(
            ChatDelta.Text(preamble),
            ChatDelta.ToolCallPart(0, "call_tronca", "segna_lette", """{"id":"42"}"""),
            ChatDelta.Finish(FinishReason.LENGTH, null, RateLimitInfo.EMPTY),
          ),
        ),
        A3Turn.Stream(
          listOf(
            ChatDelta.ToolCallPart(0, "call_buona", "segna_lette", """{"id":"42"}"""),
            ChatDelta.Finish(FinishReason.TOOL_CALLS, null, RateLimitInfo.EMPTY),
          ),
        ),
        A3Turn.Stream(
          listOf(
            ChatDelta.Text("Circolare 42 segnata come letta."),
            ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY),
          ),
        ),
      ),
    )
    val conversation = Conversation(1L, 0L)
    val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
    val seen = mutableListOf<AssistantState>()
    val collector = launch(Dispatchers.Unconfined) { state.collect { seen += it } }
    val orchestrator = AiOrchestrator(ToolRegistry(listOf(tool), A3Group.entries), router(), AiDiagnosticsLog())

    val result = orchestrator.ask(askInput(ready(provider), conversation = conversation, prepared = prepared), state)
    collector.cancel()

    assertEquals("Circolare 42 segnata come letta.", result.answer)
    assertFalse("il preambolo scartato non deve finire nella risposta", preamble in result.answer)
    assertEquals("nessuna azione deve partire due volte", 1, tool.runs.get())
    assertEquals("nessuna preparazione sul giro scartato", 1, prepared.get())
    assertEquals(listOf(1_500, 4_500, 1_500), provider.streamed.map { it.maxOutputTokens })
    // La riprova non porta nessuna chiamata orfana del giro scartato.
    assertTrue(provider.streamed[1].messages.none { it is Message.Assistant && it.toolCalls.isNotEmpty() })
    assertTrue(provider.streamed[1].messages.none { it is Message.ToolResult })
    // Nella cronologia salvata ogni chiamata ha il suo risultato, e call_tronca non c'e'.
    val saved = conversation.exchanges.single().messages
    val callIds = saved.filterIsInstance<Message.Assistant>().flatMap { it.toolCalls }.map { it.id }
    val resultIds = saved.filterIsInstance<Message.ToolResult>().map { it.callId }
    assertEquals(listOf("call_buona"), callIds)
    assertEquals(callIds, resultIds)
    // Lo stato finale in streaming non ha mai fuso preambolo e risposta.
    val lastAnswering = seen.filterIsInstance<AssistantState.Answering>().last()
    assertEquals("Circolare 42 segnata come letta.", lastAnswering.partial)
  }

  @Test
  fun `due giri LENGTH separati da un azione riuscita riprovano entrambi nella stessa domanda`() = runBlocking {
    val tool = A3ActionTool()
    val provider = A3FakeProvider(
      ProviderId.GROQ,
      listOf(
        A3Turn.Stream(
          listOf(
            ChatDelta.ToolCallPart(0, "c1_tronca", "segna_lette", """{"id":"41"}"""),
            ChatDelta.Finish(FinishReason.LENGTH, null, RateLimitInfo.EMPTY),
          ),
        ),
        A3Turn.Stream(
          listOf(
            ChatDelta.ToolCallPart(0, "c1_ok", "segna_lette", """{"id":"41"}"""),
            ChatDelta.Finish(FinishReason.TOOL_CALLS, null, RateLimitInfo.EMPTY),
          ),
        ),
        A3Turn.Stream(
          listOf(
            ChatDelta.ToolCallPart(0, "c2_tronca", "segna_lette", """{"id":"42"}"""),
            ChatDelta.Finish(FinishReason.LENGTH, null, RateLimitInfo.EMPTY),
          ),
        ),
        A3Turn.Stream(
          listOf(
            ChatDelta.ToolCallPart(0, "c2_ok", "segna_lette", """{"id":"42"}"""),
            ChatDelta.Finish(FinishReason.TOOL_CALLS, null, RateLimitInfo.EMPTY),
          ),
        ),
        A3Turn.Stream(
          listOf(
            ChatDelta.Text("Segnate 41 e 42."),
            ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY),
          ),
        ),
      ),
    )
    val orchestrator = AiOrchestrator(ToolRegistry(listOf(tool), A3Group.entries), router(), AiDiagnosticsLog())
    val result = orchestrator.ask(askInput(ready(provider), pin = true), MutableStateFlow(AssistantState.Idle))

    assertEquals("Segnate 41 e 42.", result.answer)
    assertEquals(2, tool.runs.get())
    assertEquals(listOf(1_500, 4_500, 1_500, 4_500, 1_500), provider.streamed.map { it.maxOutputTokens })
  }

  @Test
  fun `secondo LENGTH di fila con chiamate fallisce con PROVIDER ed EMPTY_ANSWER senza loop ne azioni`() = runBlocking {
    val tool = A3ActionTool()
    val prepared = AtomicInteger()
    val truncated = A3Turn.Stream(
      listOf(
        ChatDelta.ToolCallPart(0, "c1", "segna_lette", """{"id":"42"}"""),
        ChatDelta.Finish(FinishReason.LENGTH, null, RateLimitInfo.EMPTY),
      ),
    )
    val groq = A3FakeProvider(ProviderId.GROQ, listOf(truncated, truncated))
    val gemini = A3FakeProvider(ProviderId.GEMINI, listOf(A3Turn.Stream(listOf(ChatDelta.Text("mai"), ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY)))))
    val conversation = Conversation(2L, 0L)
    val orchestrator = AiOrchestrator(ToolRegistry(listOf(tool), A3Group.entries), router(), AiDiagnosticsLog())

    val failure = runCatching {
      orchestrator.ask(askInput(ready(groq), ready(gemini), conversation = conversation, pin = true, prepared = prepared), MutableStateFlow(AssistantState.Idle))
    }.exceptionOrNull() as? AssistantFailure

    assertTrue("atteso AssistantFailure", failure != null)
    assertEquals(FailureKind.PROVIDER, failure!!.kind)
    assertEquals(SwitchReason.EMPTY_ANSWER, failure.reason)
    assertEquals(ProviderId.GROQ, failure.provider)
    assertNull(failure.error)
    assertEquals(listOf(1_500, 4_500), groq.streamed.map { it.maxOutputTokens })
    assertTrue("con provider fissato la riserva non parte", gemini.streamed.isEmpty())
    assertEquals(0, tool.runs.get())
    assertEquals(0, prepared.get())
    assertTrue(conversation.exchanges.isEmpty())
    assertTrue(conversation.lastToolRound.isEmpty())
  }

  @Test
  fun `BLOCKED con chiamate non esegue lo strumento, non riprova e fallisce con BLOCKED`() = runBlocking {
    val tool = A3ActionTool()
    val prepared = AtomicInteger()
    val groq = A3FakeProvider(
      ProviderId.GROQ,
      listOf(
        A3Turn.Stream(
          listOf(
            ChatDelta.Text("Preambolo abbastanza lungo da superare i ventiquattro caratteri."),
            ChatDelta.ToolCallPart(0, "c1", "segna_lette", """{"id":"42"}"""),
            ChatDelta.Finish(FinishReason.BLOCKED, null, RateLimitInfo.EMPTY),
          ),
        ),
      ),
    )
    val gemini = A3FakeProvider(ProviderId.GEMINI, listOf(A3Turn.Stream(listOf(ChatDelta.Text("mai"), ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY)))))
    val conversation = Conversation(3L, 0L)
    val orchestrator = AiOrchestrator(ToolRegistry(listOf(tool), A3Group.entries), router(), AiDiagnosticsLog())

    val failure = runCatching {
      orchestrator.ask(askInput(ready(groq), ready(gemini), conversation = conversation, pin = false, prepared = prepared), MutableStateFlow(AssistantState.Idle))
    }.exceptionOrNull() as? AssistantFailure

    assertTrue("atteso AssistantFailure", failure != null)
    assertEquals(FailureKind.BLOCKED, failure!!.kind)
    assertNull(failure.reason)
    assertEquals(ProviderId.GROQ, failure.provider)
    assertEquals(1, groq.streamed.size)
    assertTrue(gemini.streamed.isEmpty())
    assertEquals(0, tool.runs.get())
    assertEquals(0, prepared.get())
    assertTrue(conversation.exchanges.isEmpty())
  }

  @Test
  fun `al giro forzato con LENGTH il testo resta la risposta senza eseguire lo strumento, e senza testo resta TIMEOUT`() = runBlocking {
    val tool = A3ActionTool()
    val expectedText = "Testo utile sul giro forzato nonostante la chiamata finale tagliata."
    val providerWithText = A3FakeProvider(
      ProviderId.GROQ,
      listOf(
        A3Turn.Stream(
          listOf(
            ChatDelta.Text(expectedText),
            ChatDelta.ToolCallPart(0, "c1", "segna_lette", """{"id":"42"}"""),
            ChatDelta.Finish(FinishReason.LENGTH, null, RateLimitInfo.EMPTY),
          ),
        ),
      ),
    )
    // Resta meno della riserva finale (15 s < 20 s): giro forzato (ToolChoice.None), lo strumento non parte mai e vale il testo.
    val shortBudget = AiOrchestrator(
      ToolRegistry(listOf(tool), A3Group.entries),
      router(),
      AiDiagnosticsLog(),
      config = AiOrchestratorConfig(totalBudgetMillis = 15_000L, finalReserveMillis = 20_000L),
      clock = { 0L },
    )
    val result = shortBudget.ask(askInput(ready(providerWithText), conversation = Conversation(4L, 0L), pin = true), MutableStateFlow(AssistantState.Idle))
    assertEquals(expectedText, result.answer)
    assertEquals(1, providerWithText.streamed.size)
    assertEquals(0, tool.runs.get())

    // Senza testo sul giro forzato a budget finito resta TIMEOUT + EMPTY_ANSWER.
    val providerEmpty = A3FakeProvider(
      ProviderId.GROQ,
      listOf(
        A3Turn.Stream(
          listOf(
            ChatDelta.ToolCallPart(0, "c2", "segna_lette", """{"id":"42"}"""),
            ChatDelta.Finish(FinishReason.LENGTH, null, RateLimitInfo.EMPTY),
          ),
        ),
      ),
    )
    val emptyConversation = Conversation(40L, 0L)
    val failure = runCatching {
      shortBudget.ask(askInput(ready(providerEmpty), conversation = emptyConversation, pin = true), MutableStateFlow(AssistantState.Idle))
    }.exceptionOrNull() as? AssistantFailure

    assertTrue("atteso AssistantFailure", failure != null)
    assertEquals(FailureKind.TIMEOUT, failure!!.kind)
    assertEquals(SwitchReason.EMPTY_ANSWER, failure.reason)
    assertEquals(1, providerEmpty.streamed.size)
    assertEquals(0, tool.runs.get())
    assertTrue(emptyConversation.exchanges.isEmpty())
  }

  @Test
  fun `al giro forzato una chiamata con BLOCKED scarta il preambolo e fallisce con BLOCKED`() = runBlocking {
    val tool = A3ActionTool()
    val provider = A3FakeProvider(
      ProviderId.GROQ,
      listOf(
        A3Turn.Stream(
          listOf(
            ChatDelta.Text("Preambolo bloccato al giro forzato."),
            ChatDelta.ToolCallPart(0, "c1", "segna_lette", """{"id":"42"}"""),
            ChatDelta.Finish(FinishReason.BLOCKED, null, RateLimitInfo.EMPTY),
          ),
        ),
      ),
    )
    val orchestrator = AiOrchestrator(
      ToolRegistry(listOf(tool), A3Group.entries),
      router(),
      AiDiagnosticsLog(),
      config = AiOrchestratorConfig(maxRounds = 1),
    )
    val failure = runCatching {
      orchestrator.ask(askInput(ready(provider), pin = true), MutableStateFlow(AssistantState.Idle))
    }.exceptionOrNull() as? AssistantFailure

    assertTrue("atteso AssistantFailure", failure != null)
    assertEquals(FailureKind.BLOCKED, failure!!.kind)
    assertEquals(0, tool.runs.get())
  }

  @Test
  fun `Gemini MALFORMED_FUNCTION_CALL in streaming scarta chiamate e testo gia emessi e riprova`() = runBlocking {
    val tool = A3ActionTool()
    val prepared = AtomicInteger()
    val preamble = "Sto per eseguire subito la chiamata richiesta sulla bacheca scolastica."
    TinyHttpServer().use { server ->
      val hits = AtomicInteger()
      server.handle("/models/gemini-3.6-flash:streamGenerateContent") { _, response ->
        if (hits.incrementAndGet() == 1) {
          sse(
            response,
            event("""{"candidates":[{"content":{"role":"model","parts":[{"text":"$preamble"},{"functionCall":{"id":"g1","name":"segna_lette","args":{"id":"42"}},"thoughtSignature":"sig1"}]}}]}""") +
              event("""{"candidates":[{"content":{"role":"model","parts":[]},"finishReason":"MALFORMED_FUNCTION_CALL"}]}"""),
          )
        } else {
          sse(
            response,
            event("""{"candidates":[{"content":{"role":"model","parts":[{"text":"Fatto dopo la riprova."}]},"finishReason":"STOP"}]}"""),
          )
        }
      }
      val gemini = GeminiProvider(AiHttp("test"), "k", baseUrl = server.base)
      val conversation = Conversation(5L, 0L)
      val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
      val seen = mutableListOf<AssistantState>()
      val collector = launch(Dispatchers.Unconfined) { state.collect { seen += it } }
      val orchestrator = AiOrchestrator(ToolRegistry(listOf(tool), A3Group.entries), router(), AiDiagnosticsLog())

      val result = orchestrator.ask(askInput(ready(gemini, "gemini-3.6-flash"), conversation = conversation, prepared = prepared), state)
      collector.cancel()

      assertEquals("Fatto dopo la riprova.", result.answer)
      assertFalse(preamble in result.answer)
      assertEquals(2, hits.get())
      assertEquals(0, tool.runs.get())
      assertEquals(0, prepared.get())
      val saved = conversation.exchanges.single().messages
      assertTrue(saved.filterIsInstance<Message.Assistant>().all { it.toolCalls.isEmpty() })
      assertEquals("Fatto dopo la riprova.", seen.filterIsInstance<AssistantState.Answering>().last().partial)
    }

    // Anche nel caso di un solo pezzo con functionCall e MALFORMED_FUNCTION_CALL insieme, e nel percorso non-streaming.
    val singleChunkState = GeminiCodec.StreamState()
    val singleDeltas = GeminiCodec.parseStreamChunk(
      """{"candidates":[{"content":{"role":"model","parts":[{"text":"x"},{"functionCall":{"id":"g2","name":"segna_lette","args":{}}}]},"finishReason":"MALFORMED_FUNCTION_CALL"}]}""",
      singleChunkState,
    )
    assertTrue("nessuna chiamata o testo emessi sul pezzo malformato: $singleDeltas", singleDeltas.isEmpty())
    assertNull(singleChunkState.raw())
    assertEquals(FinishReason.OTHER, singleChunkState.finish)

    val nonStream = GeminiCodec.parseResponse(
      Json.parseToJsonElement("""{"candidates":[{"content":{"role":"model","parts":[{"text":"x"},{"functionCall":{"id":"g3","name":"segna_lette","args":{}}}]},"finishReason":"MALFORMED_FUNCTION_CALL"}]}"""),
      RateLimitInfo.EMPTY,
    )
    assertNull(nonStream.message.text)
    assertTrue(nonStream.message.toolCalls.isEmpty())
    assertEquals(FinishReason.OTHER, nonStream.finishReason)
  }

  @Test
  fun `Gemini MALFORMED_FUNCTION_CALL dopo solo testo in streaming azzera lo stato e non raddoppia il testo`() = runBlocking {
    val tool = A3ActionTool()
    val preamble = "Ecco un testo iniziale abbastanza lungo da finire subito in Answering."
    TinyHttpServer().use { server ->
      val hits = AtomicInteger()
      server.handle("/models/gemini-3.6-flash:streamGenerateContent") { _, response ->
        if (hits.incrementAndGet() == 1) {
          sse(
            response,
            event("""{"candidates":[{"content":{"role":"model","parts":[{"text":"$preamble"}]}}]}""") +
              event("""{"candidates":[{"content":{"role":"model","parts":[]},"finishReason":"MALFORMED_FUNCTION_CALL"}]}"""),
          )
        } else {
          sse(
            response,
            event("""{"candidates":[{"content":{"role":"model","parts":[{"text":"Risposta pulita."}]},"finishReason":"STOP"}]}"""),
          )
        }
      }
      val gemini = GeminiProvider(AiHttp("test"), "k", baseUrl = server.base)
      val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
      val seen = mutableListOf<AssistantState>()
      val collector = launch(Dispatchers.Unconfined) { state.collect { seen += it } }
      val orchestrator = AiOrchestrator(ToolRegistry(listOf(tool), A3Group.entries), router(), AiDiagnosticsLog())

      val result = orchestrator.ask(askInput(ready(gemini, "gemini-3.6-flash")), state)
      collector.cancel()

      assertEquals("Risposta pulita.", result.answer)
      assertEquals(2, hits.get())
      val firstAnswering = seen.indexOfFirst { it is AssistantState.Answering && it.partial == preamble }
      val resetWorking = seen.drop(firstAnswering + 1).indexOfFirst { it is AssistantState.Working }
      assertTrue("dopo lo scarto lo stato torna a Working prima della riprova: $seen", firstAnswering >= 0 && resetWorking >= 0)
      assertEquals("Risposta pulita.", seen.filterIsInstance<AssistantState.Answering>().last().partial)
    }
  }

  @Test
  fun `OpenAI-compat finish_reason error non esegue la chiamata nemmeno nel percorso non in streaming`() = runBlocking {
    val body = Json.parseToJsonElement(
      """{"choices":[{"message":{"role":"assistant","content":null,"tool_calls":[{"id":"c1","type":"function","function":{"name":"segna_lette","arguments":"{}"}}]},"finish_reason":"error"}]}""",
    )
    val directError = runCatching { OpenAiCompatCodec.parseCompletion(body, RateLimitInfo.EMPTY, ProviderId.OPENROUTER) }.exceptionOrNull()
    assertTrue("parseCompletion con finish_reason=error deve fallire come AiError, avuto $directError", directError is AiError)

    val tool = A3ActionTool()
    val now = AtomicLong(0L)
    TinyHttpServer().use { server ->
      val hits = AtomicInteger()
      server.handle("/chat/completions") { request, response ->
        hits.incrementAndGet()
        val streaming = String(request.body, Charsets.UTF_8).contains("\"stream\":true")
        if (streaming) {
          sse(
            response,
            event("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","type":"function","function":{"name":"segna_lette","arguments":"{}"}}]}}]}""") +
              event("""{"choices":[{"delta":{},"finish_reason":"error"}]}""") +
              event("[DONE]"),
          )
        } else {
          // Avanza l'orologio cosi' dopo la riprova non-stream fallita non ci sono attese di retry.
          now.set(10_000L)
          response.reply(200, body.toString())
        }
      }
      val provider = localCompat(server)
      val orchestrator = AiOrchestrator(
        ToolRegistry(listOf(tool), A3Group.entries),
        router(),
        AiDiagnosticsLog(),
        config = AiOrchestratorConfig(totalBudgetMillis = 25_000L, finalReserveMillis = 20_000L),
        clock = { now.get() },
      )
      val failure = runCatching {
        orchestrator.ask(askInput(ready(provider), pin = true), MutableStateFlow(AssistantState.Idle))
      }.exceptionOrNull() as? AssistantFailure

      assertTrue("atteso AssistantFailure", failure != null)
      assertEquals(FailureKind.PROVIDER, failure!!.kind)
      assertEquals(SwitchReason.SERVER, failure.reason)
      assertEquals(0, tool.runs.get())
      assertEquals(2, hits.get())
    }
  }

  @Test
  fun `riprova senza stream dopo rottura con fine LENGTH scarta le chiamate`() = runBlocking {
    val tool = A3ActionTool()
    val provider = A3FakeProvider(
      ProviderId.GROQ,
      turns = listOf(
        A3Turn.Broken("Preambolo", AiError.Network("caduta")),
        A3Turn.Stream(listOf(ChatDelta.Text("Riuscito al giro dopo."), ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY))),
      ),
      completes = listOf(
        ChatTurn(
          Message.Assistant(null, listOf(ToolCall("c1", "segna_lette", JsonObject(emptyMap())))),
          FinishReason.LENGTH,
          null,
          RateLimitInfo.EMPTY,
        ),
      ),
    )
    val orchestrator = AiOrchestrator(ToolRegistry(listOf(tool), A3Group.entries), router(), AiDiagnosticsLog())
    val result = orchestrator.ask(askInput(ready(provider), pin = true), MutableStateFlow(AssistantState.Idle))

    assertEquals("Riuscito al giro dopo.", result.answer)
    assertEquals(0, tool.runs.get())
    assertEquals(1, provider.completed.size)
    assertEquals(listOf(1_500, 4_500), provider.streamed.map { it.maxOutputTokens })
  }

  @Test
  fun `valore di fine sconosciuto in FinishReason OTHER lascia passare una chiamata valida`() = runBlocking {
    // OpenAI-compat / OpenRouter con parola di fine non prevista (es. "end_turn" -> FinishReason.OTHER).
    val tool = A3ActionTool()
    TinyHttpServer().use { server ->
      val hits = AtomicInteger()
      server.handle("/chat/completions") { _, response ->
        if (hits.incrementAndGet() == 1) {
          sse(
            response,
            event("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","type":"function","function":{"name":"segna_lette","arguments":"{\"id\":\"42\"}"}}]}}]}""") +
              event("""{"choices":[{"delta":{},"finish_reason":"end_turn"}]}""") +
              event("[DONE]"),
          )
        } else {
          sse(
            response,
            event("""{"choices":[{"delta":{"content":"Fatto."},"finish_reason":"stop"}]}""") + event("[DONE]"),
          )
        }
      }
      val provider = localCompat(server)
      val orchestrator = AiOrchestrator(ToolRegistry(listOf(tool), A3Group.entries), router(), AiDiagnosticsLog())
      val result = orchestrator.ask(askInput(ready(provider)), MutableStateFlow(AssistantState.Idle))
      assertEquals("Fatto.", result.answer)
      assertEquals(1, tool.runs.get())
    }

    // Gemini con finishReason sconosciuto diverso da MALFORMED_FUNCTION_CALL.
    val geminiTool = A3ActionTool()
    TinyHttpServer().use { server ->
      val hits = AtomicInteger()
      server.handle("/models/gemini-3.6-flash:streamGenerateContent") { _, response ->
        if (hits.incrementAndGet() == 1) {
          sse(
            response,
            event("""{"candidates":[{"content":{"role":"model","parts":[{"functionCall":{"id":"g1","name":"segna_lette","args":{"id":"7"}}}]},"finishReason":"VENDOR_CUSTOM_END"}]}"""),
          )
        } else {
          sse(
            response,
            event("""{"candidates":[{"content":{"role":"model","parts":[{"text":"Ok da Gemini."}]},"finishReason":"STOP"}]}"""),
          )
        }
      }
      val gemini = GeminiProvider(AiHttp("test"), "k", baseUrl = server.base)
      val orchestrator = AiOrchestrator(ToolRegistry(listOf(geminiTool), A3Group.entries), router(), AiDiagnosticsLog())
      val result = orchestrator.ask(askInput(ready(gemini, "gemini-3.6-flash")), MutableStateFlow(AssistantState.Idle))
      assertEquals("Ok da Gemini.", result.answer)
      assertEquals(1, geminiTool.runs.get())
    }
  }
}

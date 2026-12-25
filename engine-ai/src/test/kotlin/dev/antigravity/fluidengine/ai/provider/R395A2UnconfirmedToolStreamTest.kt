package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import dev.antigravity.fluidengine.ai.net.UnconfirmedSseEnd
import dev.antigravity.fluidengine.ai.orchestrator.AiDiagnosticsLog
import dev.antigravity.fluidengine.ai.orchestrator.AiOrchestrator
import dev.antigravity.fluidengine.ai.orchestrator.AiRouter
import dev.antigravity.fluidengine.ai.orchestrator.AskInput
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantFailure
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.Conversation
import dev.antigravity.fluidengine.ai.orchestrator.FailureKind
import dev.antigravity.fluidengine.ai.orchestrator.SwitchReason
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private enum class A2Group(override val id: String, override val statusKey: String, override val hint: String) : AiToolGroup {
  AZIONI("azioni", "actions", "azioni"),
}

private class A2OptionalArgAction : AiTool<Unit> {
  val runs = AtomicInteger()
  val seenArgs = mutableListOf<JsonObject>()
  override val name = "cv_bacheca_segna_lette"
  override val group: AiToolGroup = A2Group.AZIONI
  override val description = "Segna come letta una circolare (o tutte se id manca)"
  override val isAction = true
  override val parameters = Schema.obj(mapOf("id" to Schema.str("id della circolare")))
  override suspend fun run(args: JsonObject, ctx: Unit): ToolOutput {
    runs.incrementAndGet()
    seenArgs += args
    return ToolOutput("segnate")
  }
}

private class A2ZeroArgTool : AiTool<Unit> {
  val runs = AtomicInteger()
  override val name = "ora_attuale"
  override val group: AiToolGroup = A2Group.AZIONI
  override val description = "Restituisce l'ora attuale"
  override val parameters = Schema.obj(emptyMap())
  override suspend fun run(args: JsonObject, ctx: Unit): ToolOutput {
    runs.incrementAndGet()
    return ToolOutput("10:00")
  }
}

private class A2CountingFallback(override val id: ProviderId = ProviderId.GROQ) : ChatProvider {
  val calls = AtomicInteger()
  override suspend fun complete(request: ChatRequest): ChatTurn {
    calls.incrementAndGet()
    return ChatTurn(Message.Assistant("mai"), FinishReason.STOP, null, RateLimitInfo.EMPTY)
  }
  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    calls.incrementAndGet()
    emit(ChatDelta.Text("mai"))
    emit(ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY))
  }
  override suspend fun listModels(): ModelCatalogue = ModelCatalogue(emptyList(), emptyList())
  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = Transcript("", null)
}

/**
 * R39.5 · A2: se uno stream SSE OpenAI-compat termina senza `finish_reason` (a EOF o anche dopo `[DONE]`) dopo
 * il nome di uno strumento che dichiara parametri ma senza alcun frammento di argomenti, deve fallire
 * (`AiError.Parse` con `UnconfirmedSseEnd`) senza eseguire lo strumento coi valori predefiniti. Invece argomenti
 * JSON completi (incluso `{}` scritto dal modello), argomenti tronchi (gestiti da `_raw`), strumenti senza
 * parametri e chiamate intere di Gemini chiuse senza `finishReason` continuano a funzionare.
 */
class R395A2UnconfirmedToolStreamTest {

  private fun router() = AiRouter(A2Group.entries, null, "test", defaultGroups = listOf(A2Group.AZIONI))

  private fun compat(server: TinyHttpServer) = object : OpenAiCompatProvider(AiHttp("test"), server.base, "k") {
    override val id = ProviderId.OPENROUTER
    override fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>) = Unit
    override suspend fun listModels(): ModelCatalogue = error("non previsto")
    override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = error("non previsto")
  }

  private fun sse(response: TinyHttpServer.Response, wire: String) {
    response.begin(200, mapOf("Content-Type" to "text/event-stream"))
    response.write(wire)
  }

  private fun event(data: String): String = "data: $data\n\n"

  private fun askInput(
    primary: ReadyProvider,
    fallback: ReadyProvider? = null,
    conversation: Conversation = Conversation(1L, 0L),
    strict: Boolean = true,
  ) = AskInput(
    question = "Segna letta la circolare 42",
    mode = AskMode.TEXT,
    language = "it",
    settings = AiSettings(),
    providers = listOfNotNull(primary, fallback),
    toolContext = Unit,
    systemPrompt = "sei un assistente",
    conversation = conversation,
    actionsEnabled = true,
    preselectedGroups = setOf(A2Group.AZIONI),
    pinProvider = false,
    strictToolExecution = strict,
  )

  @Test
  fun `flusso OpenAI-compat chiuso dopo il nome senza argomenti ne finish_reason non esegue lo strumento`() = runBlocking {
    val preamble = "Controllo subito la circolare richiesta nella tua bacheca scolastica."
    val cases = listOf(
      "nome senza campo arguments a EOF" to
        event("""{"choices":[{"delta":{"content":"$preamble"}}]}""") +
        event("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","type":"function","function":{"name":"cv_bacheca_segna_lette"}}]}}]}"""),
      "nome con arguments stringa vuota a EOF" to
        event("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","type":"function","function":{"name":"cv_bacheca_segna_lette","arguments":""}}]}}]}"""),
      "nome senza argomenti seguito da DONE senza finish_reason" to
        event("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","type":"function","function":{"name":"cv_bacheca_segna_lette","arguments":""}}]}}]}""") +
        event("[DONE]"),
      "nome seguito solo da usage senza finish_reason ne DONE" to
        event("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","type":"function","function":{"name":"cv_bacheca_segna_lette","arguments":""}}]}}]}""") +
        event("""{"choices":[],"usage":{"prompt_tokens":10,"completion_tokens":4,"total_tokens":14}}"""),
    )
    for (strict in listOf(true, false)) {
      for ((label, wire) in cases) {
        val action = A2OptionalArgAction()
        val fallback = A2CountingFallback()
        TinyHttpServer().use { server ->
          val requests = AtomicInteger()
          server.handle("/chat/completions") { _, response ->
            if (requests.incrementAndGet() == 1) sse(response, wire)
            else sse(response, event("""{"choices":[{"delta":{"content":"Fatto."},"finish_reason":"stop"}]}""") + event("[DONE]"))
          }
          val conversation = Conversation(1L, 0L)
          val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
          val seen = mutableListOf<AssistantState>()
          val collector = launch(Dispatchers.Unconfined) { state.collect { seen += it } }
          val orchestrator = AiOrchestrator(ToolRegistry(listOf(action), A2Group.entries), router(), AiDiagnosticsLog())

          val failure = runCatching {
            orchestrator.ask(
              askInput(ReadyProvider(compat(server), "m", "stt", null), ReadyProvider(fallback, "m", "stt", null), conversation, strict),
              state,
            )
          }.exceptionOrNull() as? AssistantFailure
          collector.cancel()

          assertTrue("strict=$strict, $label: atteso AssistantFailure, avuto $failure", failure != null)
          assertEquals("strict=$strict, $label", FailureKind.PROVIDER, failure!!.kind)
          assertEquals("strict=$strict, $label", SwitchReason.PARSE, failure.reason)
          assertTrue("strict=$strict, $label: atteso AiError.Parse", failure.error is AiError.Parse)
          assertTrue("strict=$strict, $label: atteso UnconfirmedSseEnd", failure.error?.cause is UnconfirmedSseEnd)
          assertNull("strict=$strict, $label", failure.error?.httpCode)
          assertEquals("strict=$strict, $label: lo strumento non deve partire", 0, action.runs.get())
          assertEquals("strict=$strict, $label: nessuna seconda richiesta HTTP", 1, requests.get())
          assertEquals("strict=$strict, $label: nessun cambio di provider", 0, fallback.calls.get())
          assertTrue("strict=$strict, $label: conversazione intatta", conversation.exchanges.isEmpty())
          assertTrue("strict=$strict, $label: ultimo stato non e' Answering", seen.lastOrNull() !is AssistantState.Answering)
        }
      }
    }
  }

  @Test
  fun `flusso OpenAI-compat chiuso senza conferma con argomenti completi esegue lo strumento e con JSON a meta corregge via _raw`() = runBlocking {
    // 1. Argomenti JSON completi e leggibili chiusi a EOF senza [DONE] ne' finish_reason: l'azione buona parte.
    val actionWithId = A2OptionalArgAction()
    TinyHttpServer().use { server ->
      val requests = AtomicInteger()
      server.handle("/chat/completions") { _, response ->
        if (requests.incrementAndGet() == 1) {
          sse(
            response,
            event("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","type":"function","function":{"name":"cv_bacheca_segna_lette","arguments":""}}]}}]}""") +
              event("""{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"{\"id\":\"42\"}"}}]}}]}"""),
          )
        } else {
          sse(response, event("""{"choices":[{"delta":{"content":"Circolare 42 segnata."},"finish_reason":"stop"}]}""") + event("[DONE]"))
        }
      }
      val orchestrator = AiOrchestrator(ToolRegistry(listOf(actionWithId), A2Group.entries), router(), AiDiagnosticsLog())
      val result = orchestrator.ask(askInput(ReadyProvider(compat(server), "m", "stt", null)), MutableStateFlow(AssistantState.Idle))
      assertEquals("Circolare 42 segnata.", result.answer)
      assertEquals(1, actionWithId.runs.get())
      assertEquals("\"42\"", actionWithId.seenArgs.single()["id"]?.toString())
    }

    // 2. Oggetto vuoto `{}` scritto esplicitamente dal modello chiuso a EOF: legittimo per parametri facoltativi.
    val actionExplicitEmpty = A2OptionalArgAction()
    TinyHttpServer().use { server ->
      val requests = AtomicInteger()
      server.handle("/chat/completions") { _, response ->
        if (requests.incrementAndGet() == 1) {
          sse(
            response,
            event("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","type":"function","function":{"name":"cv_bacheca_segna_lette","arguments":"{}"}}]}}]}"""),
          )
        } else {
          sse(response, event("""{"choices":[{"delta":{"content":"Fatto."},"finish_reason":"stop"}]}""") + event("[DONE]"))
        }
      }
      val orchestrator = AiOrchestrator(ToolRegistry(listOf(actionExplicitEmpty), A2Group.entries), router(), AiDiagnosticsLog())
      val result = orchestrator.ask(askInput(ReadyProvider(compat(server), "m", "stt", null)), MutableStateFlow(AssistantState.Idle))
      assertEquals("Fatto.", result.answer)
      assertEquals(1, actionExplicitEmpty.runs.get())
      assertEquals(JsonObject(emptyMap()), actionExplicitEmpty.seenArgs.single())
    }

    // 3. Argomenti JSON tagliati a meta' a EOF: non rompe la domanda con UnconfirmedSseEnd, lo strumento non parte
    // (_raw) e il modello puo' correggere al giro dopo.
    val actionTruncatedJson = A2OptionalArgAction()
    TinyHttpServer().use { server ->
      val requests = AtomicInteger()
      server.handle("/chat/completions") { _, response ->
        when (requests.incrementAndGet()) {
          1 -> sse(
            response,
            event("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","type":"function","function":{"name":"cv_bacheca_segna_lette","arguments":"{\"id\":\"4"}}]}}]}"""),
          )
          2 -> sse(
            response,
            event("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c2","type":"function","function":{"name":"cv_bacheca_segna_lette","arguments":"{\"id\":\"42\"}"}}]}}]}""") +
              event("""{"choices":[{"delta":{},"finish_reason":"tool_calls"}]}""") +
              event("[DONE]"),
          )
          else -> sse(response, event("""{"choices":[{"delta":{"content":"Corretta e segnata."},"finish_reason":"stop"}]}""") + event("[DONE]"))
        }
      }
      val orchestrator = AiOrchestrator(ToolRegistry(listOf(actionTruncatedJson), A2Group.entries), router(), AiDiagnosticsLog())
      val result = orchestrator.ask(askInput(ReadyProvider(compat(server), "m", "stt", null)), MutableStateFlow(AssistantState.Idle))
      assertEquals("Corretta e segnata.", result.answer)
      assertEquals(1, actionTruncatedJson.runs.get())
      assertEquals("\"42\"", actionTruncatedJson.seenArgs.single()["id"]?.toString())
    }
  }

  @Test
  fun `strumento senza parametri parte anche senza frammenti di argomenti`() = runBlocking {
    val wires = listOf(
      "finish_reason senza DONE e senza campo arguments" to
        event("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","type":"function","function":{"name":"ora_attuale"}}]}}]}""") +
        event("""{"choices":[{"delta":{},"finish_reason":"tool_calls"}]}"""),
      "DONE senza finish_reason e con arguments stringa vuota" to
        event("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","type":"function","function":{"name":"ora_attuale","arguments":""}}]}}]}""") +
        event("[DONE]"),
      "EOF senza finish_reason ne DONE e senza campo arguments" to
        event("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","type":"function","function":{"name":"ora_attuale"}}]}}]}"""),
      "finish_reason e DONE con arguments oggetto vuoto" to
        event("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","type":"function","function":{"name":"ora_attuale","arguments":"{}"}}]}}]}""") +
        event("""{"choices":[{"delta":{},"finish_reason":"tool_calls"}]}""") +
        event("[DONE]"),
    )
    for ((label, firstWire) in wires) {
      val tool = A2ZeroArgTool()
      TinyHttpServer().use { server ->
        val requests = AtomicInteger()
        server.handle("/chat/completions") { _, response ->
          if (requests.incrementAndGet() == 1) sse(response, firstWire)
          else sse(response, event("""{"choices":[{"delta":{"content":"Sono le 10."},"finish_reason":"stop"}]}""") + event("[DONE]"))
        }
        val orchestrator = AiOrchestrator(ToolRegistry(listOf(tool), A2Group.entries), router(), AiDiagnosticsLog())
        val result = orchestrator.ask(askInput(ReadyProvider(compat(server), "m", "stt", null)), MutableStateFlow(AssistantState.Idle))
        assertEquals(label, "Sono le 10.", result.answer)
        assertEquals(label, 1, tool.runs.get())
      }
    }
  }

  @Test
  fun `flusso Gemini con functionCall intera chiusa senza finishReason esegue lo strumento`() = runBlocking {
    val action = A2OptionalArgAction()
    TinyHttpServer().use { server ->
      val requests = AtomicInteger()
      server.handle("/models/gemini-3.6-flash:streamGenerateContent") { _, response ->
        if (requests.incrementAndGet() == 1) {
          sse(
            response,
            event("""{"candidates":[{"content":{"role":"model","parts":[{"functionCall":{"id":"g1","name":"cv_bacheca_segna_lette","args":{"id":"42"}}}]}}]}"""),
          )
        } else {
          sse(
            response,
            event("""{"candidates":[{"content":{"role":"model","parts":[{"text":"Circolare 42 segnata."}]},"finishReason":"STOP"}]}"""),
          )
        }
      }
      val gemini = GeminiProvider(AiHttp("test"), "k", baseUrl = server.base)
      val orchestrator = AiOrchestrator(ToolRegistry(listOf(action), A2Group.entries), router(), AiDiagnosticsLog())
      val result = orchestrator.ask(
        askInput(ReadyProvider(gemini, "gemini-3.6-flash", "stt", null)),
        MutableStateFlow(AssistantState.Idle),
      )

      assertEquals("Circolare 42 segnata.", result.answer)
      assertEquals(1, action.runs.get())
      assertEquals("\"42\"", action.seenArgs.single()["id"]?.toString())
      assertEquals(2, requests.get())
    }

    // Controllo positivo Gemini: strumento senza parametri (args omesso) con finishReason STOP parte normalmente.
    val zeroArg = A2ZeroArgTool()
    TinyHttpServer().use { server ->
      val requests = AtomicInteger()
      server.handle("/models/gemini-3.6-flash:streamGenerateContent") { _, response ->
        if (requests.incrementAndGet() == 1) {
          sse(
            response,
            event("""{"candidates":[{"content":{"role":"model","parts":[{"functionCall":{"id":"g2","name":"ora_attuale"}}]},"finishReason":"STOP"}]}"""),
          )
        } else {
          sse(
            response,
            event("""{"candidates":[{"content":{"role":"model","parts":[{"text":"Sono le 10."}]},"finishReason":"STOP"}]}"""),
          )
        }
      }
      val gemini = GeminiProvider(AiHttp("test"), "k", baseUrl = server.base)
      val orchestrator = AiOrchestrator(ToolRegistry(listOf(zeroArg), A2Group.entries), router(), AiDiagnosticsLog())
      val result = orchestrator.ask(askInput(ReadyProvider(gemini, "gemini-3.6-flash", "stt", null)), MutableStateFlow(AssistantState.Idle))
      assertEquals("Sono le 10.", result.answer)
      assertEquals(1, zeroArg.runs.get())
    }
  }

  @Test
  fun `percorso non in streaming tronca sul parser JSON e accetta chiamate intere senza parametri`() = runBlocking {
    TinyHttpServer().use { server ->
      server.handle("/chat/completions") { _, response ->
        response.begin(200, mapOf("Content-Type" to "application/json"))
        response.write("""{"choices":[{"message":{"role":"assistant","tool_calls":[{"id":"c1","type":"function","function":{"name":"cv_bacheca_segna_lette","arguments":""")
      }
      val error = runCatching { compat(server).complete(ChatRequest("m", listOf(Message.User("q")))) }.exceptionOrNull()
      assertTrue("JSON troncato in complete() deve dare AiError.Parse, avuto $error", error is AiError.Parse)
    }

    TinyHttpServer().use { server ->
      server.handle("/chat/completions") { _, response ->
        response.reply(
          200,
          """{"choices":[{"message":{"role":"assistant","content":null,"tool_calls":[{"id":"c1","type":"function","function":{"name":"ora_attuale","arguments":""}}]},"finish_reason":"tool_calls"}]}""",
        )
      }
      val turn = compat(server).complete(ChatRequest("m", listOf(Message.User("q"))))
      assertEquals("ora_attuale", turn.message.toolCalls.single().name)
      assertEquals(JsonObject(emptyMap()), turn.message.toolCalls.single().arguments)
    }

    TinyHttpServer().use { server ->
      server.handle("/models/gemini-3.6-flash:generateContent") { _, response ->
        response.begin(200, mapOf("Content-Type" to "application/json"))
        response.write("""{"candidates":[{"content":{"parts":[{"functionCall":{"name":"cv_bacheca_segna_lette","args":""")
      }
      val gemini = GeminiProvider(AiHttp("test"), "k", baseUrl = server.base)
      val error = runCatching { gemini.complete(ChatRequest("gemini-3.6-flash", listOf(Message.User("q")))) }.exceptionOrNull()
      assertTrue("JSON troncato su Gemini complete() deve dare AiError.Parse, avuto $error", error is AiError.Parse)
    }
  }
}

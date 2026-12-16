package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.OpenAiCompatCodec
import dev.antigravity.fluidengine.ai.provider.OpenRouterProvider
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.localHttp
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import java.util.Collections
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39-AB · 2 e 3. Il vero [OpenRouterProvider] su un servizio finto, con una domanda che usa uno strumento. Lo scambio segue
 * la documentazione di OpenRouter («Reasoning Tokens»): i blocchi arrivano a pezzi in `delta.reasoning_details` e tornano
 * interi, nello stesso ordine, con la firma attaccata al suo testo. Finita la domanda, i pensieri non restano da nessuna parte.
 */
class R39ABReasoningWireTest {
  private val sentinel = "SEGNALINO-PENSIERO-39AB"

  private enum class Group(override val id: String, override val statusKey: String, override val hint: String) : AiToolGroup {
    READ("voti", "grades", "i voti"),
    APP("app", "app", "azioni"),
  }

  private class Grades : AiTool<Unit> {
    override val name = "leggi_voti"
    override val group: AiToolGroup = Group.READ
    override val description = "legge i voti"
    override val parameters = Schema.obj(emptyMap())
    override suspend fun run(args: JsonObject, ctx: Unit): ToolOutput = ToolOutput("voti: 6, 7, 8")
  }

  private fun event(data: String) = "data: $data\n\n"
  private fun details(vararg parts: String) =
    parts.joinToString("") { event("""{"choices":[{"delta":{"reasoning_details":[$it]}}]}""") }

  private val call =
    event("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c0","type":"function","function":{"name":"leggi_voti","arguments":"{}"}}]}}]}""") +
      event("""{"choices":[{"delta":{},"finish_reason":"tool_calls"}]}""") + event("[DONE]")

  /** Claude: testo, testo, firma, un secondo blocco firmato con lo stesso `index`, poi un blocco cifrato. */
  private val claude = details(
    """{"type":"reasoning.text","text":"Cerco i ","signature":null,"id":null,"format":"anthropic-claude-v1","index":0}""",
    """{"type":"reasoning.text","text":"voti $sentinel.","format":"anthropic-claude-v1","index":0}""",
    """{"type":"reasoning.text","signature":"FIRMA-1","format":"anthropic-claude-v1","index":0}""",
    """{"type":"reasoning.text","text":"Poi la media.","format":"anthropic-claude-v1","index":0}""",
    """{"type":"reasoning.text","text":"","signature":"FIRMA-2","format":"anthropic-claude-v1","index":0}""",
    """{"type":"reasoning.encrypted","data":"opaco","id":"r-1","format":"anthropic-claude-v1","index":1}""",
  ) + call

  private val answer = event("""{"choices":[{"delta":{"content":"La media e' 7."}}]}""") +
    event("""{"choices":[{"delta":{},"finish_reason":"stop"}]}""") + event("[DONE]")

  private val conversation = Conversation(1L, 0L)

  private fun ask(first: String, questions: Int = 1): Pair<List<JsonElement>, AskResult> = runBlocking {
    TinyHttpServer().use { server ->
      val bodies = Collections.synchronizedList(mutableListOf<JsonElement>())
      server.handle("/api/v1/chat/completions") { request, response ->
        val body = Json.parseToJsonElement(request.body.decodeToString())
        bodies += body
        response.begin(200, mapOf("Content-Type" to "text/event-stream"))
        response.write(if (bodies.size == 1) first else answer)
      }
      val provider = OpenRouterProvider(server.localHttp(), "", "https://example.test", "Test")
      val orchestrator = AiOrchestrator<Unit>(
        ToolRegistry<Unit>(listOf(Grades()), Group.entries, actionGroup = Group.APP),
        AiRouter(Group.entries, Group.APP, "un test", defaultGroups = listOf(Group.READ)), AiDiagnosticsLog(),
      )
      var result: AskResult? = null
      repeat(questions) { n ->
        result = orchestrator.ask(
          AskInput(
            question = if (n == 0) "che media ho?" else "e in storia?", mode = AskMode.TEXT, language = "it", settings = AiSettings(),
            providers = listOf(ReadyProvider(provider, "anthropic/claude-fixture", "stt", "piccolo")), toolContext = Unit,
            systemPrompt = "sei un assistente", conversation = conversation, actionsEnabled = false,
            preselectedGroups = setOf(Group.READ),
          ),
          MutableStateFlow<AssistantState>(AssistantState.Idle),
        )
      }
      bodies.toList() to result!!
    }
  }

  private fun returned(body: JsonElement): JsonArray? =
    (body["messages"] as JsonArray).last { it["role"].string() == "assistant" }["reasoning_details"] as? JsonArray

  @Test fun `fra uno strumento e l'altro torna la sequenza ricomposta, con la firma attaccata al suo testo`() {
    val (bodies, result) = ask(claude)
    assertEquals("lo strumento ha girato", listOf("leggi_voti"), result.toolsUsed)
    assertEquals("La media e' 7.", result.answer)
    assertEquals(2, bodies.size)
    assertEquals(
      Json.parseToJsonElement(
        """[
          {"type":"reasoning.text","text":"Cerco i voti $sentinel.","signature":"FIRMA-1","id":null,"format":"anthropic-claude-v1","index":0},
          {"type":"reasoning.text","text":"Poi la media.","signature":"FIRMA-2","format":"anthropic-claude-v1","index":0},
          {"type":"reasoning.encrypted","data":"opaco","id":"r-1","format":"anthropic-claude-v1","index":1}
        ]""",
      ),
      returned(bodies[1]),
    )
  }

  @Test fun `i riassunti di OpenAI si uniscono e il blocco cifrato resta intero al suo posto`() {
    val (bodies, _) = ask(
      details(
        """{"type":"reasoning.summary","summary":"**Pia","format":"openai-responses-v1","index":0}""",
        """{"type":"reasoning.summary","summary":"no**","id":"rs_1","format":"openai-responses-v1","index":0}""",
        """{"type":"reasoning.encrypted","data":"uno","id":"rs_1","format":"openai-responses-v1","index":0}""",
        """{"type":"reasoning.encrypted","data":"due","id":"rs_2","format":"openai-responses-v1","index":0}""",
        """{"type":"reasoning.summary","summary":"Altro","format":"openai-responses-v1","index":1}""",
        """{"type":"reasoning.summary","summary":"Terzo","format":"openai-responses-v1","index":2}""",
      ) + call,
    )
    assertEquals(
      Json.parseToJsonElement(
        """[
          {"type":"reasoning.summary","summary":"**Piano**","format":"openai-responses-v1","index":0,"id":"rs_1"},
          {"type":"reasoning.encrypted","data":"uno","id":"rs_1","format":"openai-responses-v1","index":0},
          {"type":"reasoning.encrypted","data":"due","id":"rs_2","format":"openai-responses-v1","index":0},
          {"type":"reasoning.summary","summary":"Altro","format":"openai-responses-v1","index":1},
          {"type":"reasoning.summary","summary":"Terzo","format":"openai-responses-v1","index":2}
        ]""",
      ),
      returned(bodies[1]),
    )
  }

  @Test fun `un tipo sconosciuto passa com'e', e una risposta gia' intera non cambia`() {
    val whole = """{"type":"reasoning.text","text":"Intero.","signature":"F","format":"anthropic-claude-v1","index":0}"""
    val odd = """{"type":"reasoning.futuro","x":[1,2]}"""
    val state = OpenAiCompatCodec.StreamState()
    OpenAiCompatCodec.parseStreamChunk("""{"choices":[{"delta":{"reasoning_details":[$whole,$odd,7]}}]}""", state)
    assertEquals(Json.parseToJsonElement("[$whole,$odd,7]"), OpenAiCompatCodec.rawFromStream(state)!!["reasoning_details"])
  }

  @Test fun `finita la domanda i pensieri non sono in cio' che l'app salva`() {
    val (_, result) = ask(claude)
    assertTrue("la persona li ha visti", result.reasoning.any { it.text?.contains(sentinel) == true })
    val exchange = conversation.exchanges.single()
    val tool = exchange.messages.filterIsInstance<Message.Assistant>().first()
    assertEquals("la chiamata resta", "leggi_voti", tool.toolCalls.single().name)
    for (message in exchange.messages + conversation.lastToolRound) {
      if (message is Message.Assistant) {
        assertNull(message.raw)
        assertNull(message.rawProvider)
      }
    }
  }

  @Test fun `la domanda dopo non li rimanda al servizio, nemmeno da uno scambio salvato prima`() {
    val (bodies, _) = ask(claude, questions = 2)
    assertEquals(3, bodies.size)
    assertTrue("lo strumento della domanda prima c'e' ancora", bodies[2].toString().contains("voti: 6, 7, 8"))
    assertFalse(bodies[2].toString().contains(sentinel))
    assertFalse(bodies[2].toString().contains("reasoning_details"))

    val raw = Json.parseToJsonElement("""{"reasoning_details":[{"type":"reasoning.text","text":"$sentinel"}]}""")
    val old = conversation.exchanges.map { e ->
      e.copy(messages = e.messages.map { if (it is Message.Assistant) it.copy(raw = raw, rawProvider = ProviderId.OPENROUTER) else it })
    }
    conversation.exchanges.clear()
    conversation.exchanges += old
    conversation.lastToolRound = emptyList()
    val (again, _) = ask(answer)
    assertFalse(again.single().toString().contains(sentinel))
  }

  @Test fun `le firme di Gemini restano nello scambio`() {
    val raw = Json.parseToJsonElement("""[{"text":"ciao","thoughtSignature":"abc"}]""")
    val message = Message.Assistant("ciao", raw = raw, rawProvider = ProviderId.GEMINI)
    assertEquals(listOf(message), listOf<Message>(message).withoutReasoning())
  }

  @Test fun `le parti grezze non escono dai toString`() {
    val raw = Json.parseToJsonElement("""{"reasoning_details":[{"type":"reasoning.text","text":"$sentinel"}]}""")
    assertFalse(ChatDelta.Raw(raw).toString().contains(sentinel))
    assertFalse(Message.Assistant("ok", raw = raw, rawProvider = ProviderId.OPENROUTER).toString().contains(sentinel))
  }
}

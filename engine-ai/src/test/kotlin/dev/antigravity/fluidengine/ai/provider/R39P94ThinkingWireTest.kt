package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import java.io.File
import java.util.Collections
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObjectBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · P-94 (PampAI, 15/12). I pensieri veri dei servizi arrivano come `ChatDelta.Thinking`, a parte dalla risposta.
 *
 * Prima l'engine li spegneva o li buttava: OpenRouter con `reasoning.exclude`, Groq con `reasoning_format: "hidden"` e
 * `include_reasoning: false`, Gemini senza `includeThoughts` e scartando le parti `thought: true`. Qui, con stream finti e
 * registrati a mano (niente rete, niente chiavi vere), ogni servizio:
 * - chiede i pensieri **solo nello stream** (la chiamata senza stream resta com'era);
 * - li manda come `Thinking`, mai come `Text`, e mai due volte (OpenRouter li ripete in `reasoning` e `reasoning_details`);
 * - non li mette nelle parti grezze di Gemini da rimandare;
 * - e un servizio che non manda pensieri da' gli stessi pezzi di prima.
 */
class R39P94ThinkingWireTest {

  private val sentinel = "SEGNALINO-PENSIERO-39"

  private fun chat(model: String, reasoning: ReasoningLevel = ReasoningLevel.MEDIUM) =
    ChatRequest(model = model, messages = listOf(Message.User("quanto fa la media?")), reasoning = reasoning, maxOutputTokens = 1_500)

  private fun event(data: String) = "data: $data\n\n"

  private fun sse(response: TinyHttpServer.Response, wire: String) {
    response.begin(200, mapOf("Content-Type" to "text/event-stream"))
    response.write(wire)
  }

  private fun List<ChatDelta>.thinking() = filterIsInstance<ChatDelta.Thinking>()
  private fun List<ChatDelta>.text() = filterIsInstance<ChatDelta.Text>().joinToString("") { it.text }

  // --- OpenRouter ----------------------------------------------------------------------------------------------------

  /** Claude dietro OpenRouter: la traccia in `reasoning` e, uguale, in `reasoning_details` (`reasoning.text`), poi una firma cifrata. */
  private val openRouterClaude =
    event("""{"id":"gen-1","model":"anthropic/claude-fixture","choices":[{"delta":{"role":"assistant","content":"","reasoning":"**Leggo la domanda**\n\n","reasoning_details":[{"type":"reasoning.text","text":"**Leggo la domanda**\n\n","format":"anthropic-claude-v1","index":0}]}}]}""") +
      event("""{"choices":[{"delta":{"content":"","reasoning":"Cerco i voti $sentinel.","reasoning_details":[{"type":"reasoning.text","text":"Cerco i voti $sentinel.","index":0}]}}]}""") +
      event("""{"choices":[{"delta":{"reasoning_details":[{"type":"reasoning.encrypted","data":"opaco","index":1}]}}]}""") +
      event("""{"choices":[{"delta":{"content":"La media e' 7."}}]}""") +
      event("""{"choices":[{"delta":{},"finish_reason":"stop"}],"usage":{"prompt_tokens":3,"completion_tokens":2}}""") +
      event("[DONE]")

  @Test fun `OpenRouter chiede i pensieri solo nello stream e li manda come Thinking, una volta sola`() = runBlocking {
    TinyHttpServer().use { s ->
      val bodies = Collections.synchronizedList(mutableListOf<JsonElement>())
      s.handle("/api/v1/chat/completions") { req, r ->
        val body = Json.parseToJsonElement(req.body.decodeToString())
        bodies += body
        if (body["stream"].string() == "true") sse(r, openRouterClaude)
        else r.reply(200, """{"choices":[{"message":{"content":"ok"}}]}""")
      }
      val client = OpenRouterProvider(s.localHttp(), "", "https://example.test", "Test")
      val deltas = client.stream(chat("anthropic/claude-fixture")).toList()
      client.complete(chat("anthropic/claude-fixture"))

      val (stream, complete) = bodies.partition { it["stream"].string() == "true" }
      assertNull("nello stream il ragionamento torna", stream.single()["reasoning"]["exclude"])
      assertEquals("medium", stream.single()["reasoning"]["effort"].string())
      assertEquals("senza stream resta escluso come prima", "true", complete.single()["reasoning"]["exclude"].toString())

      assertEquals(listOf("**Leggo la domanda**\n\n", "Cerco i voti $sentinel."), deltas.thinking().map { it.text })
      assertTrue("una traccia non e' un riassunto", deltas.thinking().none { it.summary })
      assertEquals("La media e' 7.", deltas.text())
      assertFalse("i pensieri non entrano mai nel testo", deltas.text().contains(sentinel))
      assertTrue(deltas.last() is ChatDelta.Finish)
    }
  }

  @Test fun `i riassunti di OpenAI dietro OpenRouter sono Thinking con summary, e la firma cifrata non si legge`() {
    val state = OpenAiCompatCodec.StreamState()
    val summary = OpenAiCompatCodec.parseStreamChunk(
      """{"choices":[{"delta":{"reasoning":"**Piano**\n\nDivido $sentinel.","reasoning_details":[{"type":"reasoning.summary","summary":"**Piano**\n\nDivido $sentinel.","index":0}]}}]}""",
      state,
    )
    assertEquals(listOf(ChatDelta.Thinking("**Piano**\n\nDivido $sentinel.", summary = true)), summary)
    val encrypted = OpenAiCompatCodec.parseStreamChunk("""{"choices":[{"delta":{"reasoning_details":[{"type":"reasoning.encrypted","data":"opaco"}]}}]}""", state)
    assertTrue("una voce cifrata non e' un pensiero da mostrare", encrypted.isEmpty())
    // Le voci restano per essere rimandate a OpenRouter (le firme di Claude e OpenAI), come prima.
    assertEquals(2, OpenAiCompatCodec.rawFromStream(state)!!["reasoning_details"]!!.let { it as kotlinx.serialization.json.JsonArray }.size)
  }

  // --- Groq ------------------------------------------------------------------------------------------------------------

  @Test fun `Groq chiede il ragionamento a parte nello stream e il campo reasoning diventa Thinking`() = runBlocking {
    TinyHttpServer().use { s ->
      val bodies = Collections.synchronizedList(mutableListOf<JsonElement>())
      s.handle("/openai/v1/chat/completions") { req, r ->
        val body = Json.parseToJsonElement(req.body.decodeToString())
        bodies += body
        if (body["stream"].string() == "true") {
          sse(
            r,
            event("""{"choices":[{"delta":{"role":"assistant","reasoning":"Conto i voti "}}]}""") +
              event("""{"choices":[{"delta":{"reasoning":"$sentinel."}}]}""") +
              event("""{"choices":[{"delta":{"content":"Sette."},"finish_reason":"stop"}],"x_groq":{"usage":{"prompt_tokens":3,"completion_tokens":1}}}""") +
              event("[DONE]"),
          )
        } else r.reply(200, """{"choices":[{"message":{"content":"ok"}}]}""")
      }
      val client = GroqProvider(s.localHttp(), "")
      val qwen = client.stream(chat("qwen/qwen3.8-27b")).toList()
      val gptOss = client.stream(chat("openai/gpt-oss-120b")).toList()
      client.complete(chat("qwen/qwen3.8-27b"))
      client.complete(chat("openai/gpt-oss-120b"))

      assertEquals(listOf("Conto i voti ", "$sentinel."), qwen.thinking().map { it.text })
      assertEquals("Sette.", qwen.text())
      assertEquals("Sette.", gptOss.text())
      assertEquals(2, gptOss.thinking().size)

      val (stream, complete) = bodies.partition { it["stream"].string() == "true" }
      assertEquals("parsed", stream[0]["reasoning_format"].string())
      assertEquals("true", stream[1]["include_reasoning"].toString())
      assertEquals("hidden", complete[0]["reasoning_format"].string())
      assertEquals("false", complete[1]["include_reasoning"].toString())
    }
  }

  // --- DeepSeek, Qwen e i servizi col loro formato (`reasoning_content`) ---------------------------------------------------

  @Test fun `reasoning_content diventa Thinking e un servizio che non pensa da' i pezzi di prima`() = runBlocking {
    TinyHttpServer().use { s ->
      var thinks = true
      s.handle("/chat/completions") { _, r ->
        val thought = if (thinks) event("""{"choices":[{"delta":{"role":"assistant","content":null,"reasoning_content":"Rileggo $sentinel."}}]}""") else ""
        sse(r, thought + event("""{"choices":[{"delta":{"content":"Fatto."},"finish_reason":"stop"}]}""") + event("[DONE]"))
      }
      val client = object : OpenAiCompatProvider(AiHttp("fixture"), s.base, "fixture") {
        override val id = ProviderId.OPENROUTER
        override fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>) = Unit
        override suspend fun listModels(): ModelCatalogue = error("non previsto")
        override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = error("non previsto")
      }
      val with = client.stream(chat("deepseek/fixture")).toList()
      assertEquals(listOf(ChatDelta.Thinking("Rileggo $sentinel.")), with.thinking())
      assertEquals("Fatto.", with.text())

      thinks = false
      val without = client.stream(chat("deepseek/fixture")).toList()
      assertTrue(without.thinking().isEmpty())
      // Senza pensieri, gli stessi pezzi di sempre: il testo e la fine.
      assertEquals(listOf(ChatDelta.Text("Fatto.")), without.filterNot { it is ChatDelta.Finish })
      assertEquals(with.filterNot { it is ChatDelta.Thinking }, without)
    }
  }

  // --- Gemini ---------------------------------------------------------------------------------------------------------

  private val geminiStream =
    event("""{"candidates":[{"content":{"role":"model","parts":[{"text":"**Valuto i voti**\n\nPeso le verifiche $sentinel.","thought":true}]}}]}""") +
      event("""{"candidates":[{"content":{"role":"model","parts":[{"text":"La media e' 7.","thoughtSignature":"Zmlyb2E="}]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":3,"candidatesTokenCount":2,"totalTokenCount":5}}""")

  @Test fun `Gemini chiede includeThoughts solo nello stream, e le parti thought sono Thinking fuori da testo e parti grezze`() = runBlocking {
    TinyHttpServer().use { s ->
      val bodies = Collections.synchronizedMap(linkedMapOf<String, MutableList<JsonElement>>())
      for (model in listOf("gemini-3.6-flash", "gemini-2.5-flash")) {
        s.handle("/v1beta/models/$model:streamGenerateContent") { req, r ->
          bodies.getOrPut("$model stream") { mutableListOf() } += Json.parseToJsonElement(req.body.decodeToString())
          sse(r, geminiStream)
        }
        s.handle("/v1beta/models/$model:generateContent") { req, r ->
          bodies.getOrPut("$model complete") { mutableListOf() } += Json.parseToJsonElement(req.body.decodeToString())
          r.reply(200, """{"candidates":[{"content":{"parts":[{"text":"ok"}]},"finishReason":"STOP"}]}""")
        }
      }
      val client = GeminiProvider(s.localHttp(), "")
      val deltas = client.stream(chat("gemini-3.6-flash")).toList()
      client.complete(chat("gemini-3.6-flash"))
      client.stream(chat("gemini-2.5-flash")).toList()
      client.stream(chat("gemini-2.5-flash", ReasoningLevel.NONE)).toList()

      fun thinking(key: String, i: Int = 0) = bodies.getValue(key)[i]["generationConfig"]["thinkingConfig"]
      assertEquals("true", thinking("gemini-3.6-flash stream")["includeThoughts"].toString())
      assertEquals("medium", thinking("gemini-3.6-flash stream")["thinkingLevel"].string())
      assertNull("senza stream nessuno li legge", thinking("gemini-3.6-flash complete")["includeThoughts"])
      assertEquals("true", thinking("gemini-2.5-flash stream")["includeThoughts"].toString())
      assertNull("un budget 0 non pensa: niente pensieri da chiedere", thinking("gemini-2.5-flash stream", 1)["includeThoughts"])
      assertEquals("0", thinking("gemini-2.5-flash stream", 1)["thinkingBudget"].toString())

      assertEquals(listOf(ChatDelta.Thinking("**Valuto i voti**\n\nPeso le verifiche $sentinel.", summary = true)), deltas.thinking())
      assertEquals("La media e' 7.", deltas.text())
      val raw = deltas.filterIsInstance<ChatDelta.Raw>().single().raw.toString()
      assertFalse("i pensieri non tornano a Gemini come parti da rimandare", raw.contains(sentinel))
      assertTrue("la firma della risposta resta", raw.contains("Zmlyb2E="))
    }
  }

  @Test fun `un Gemini che rifiuta includeThoughts riprova senza, e il pensiero resta chiesto`() = runBlocking {
    TinyHttpServer().use { s ->
      val bodies = Collections.synchronizedList(mutableListOf<JsonElement>())
      s.handle("/v1beta/models/gemini-3.6-flash:streamGenerateContent") { req, r ->
        val body = Json.parseToJsonElement(req.body.decodeToString())
        bodies += body
        if (body["generationConfig"]["thinkingConfig"]["includeThoughts"] != null) {
          r.reply(400, """{"error":{"code":400,"message":"Invalid JSON payload received. Unknown name \"includeThoughts\" at 'generation_config.thinking_config': Cannot find field.","status":"INVALID_ARGUMENT"}}""")
        } else sse(r, event("""{"candidates":[{"content":{"parts":[{"text":"ok"}]},"finishReason":"STOP"}]}"""))
      }
      val deltas = GeminiProvider(s.localHttp(), "").stream(chat("gemini-3.6-flash")).toList()
      assertEquals("ok", deltas.text())
      assertEquals(2, bodies.size)
      assertNull(bodies[1]["generationConfig"]["thinkingConfig"]["includeThoughts"])
      assertEquals("il livello del pensiero non si tocca", "medium", bodies[1]["generationConfig"]["thinkingConfig"]["thinkingLevel"].string())
    }
  }

  @Test fun `il toString di un pensiero non porta il testo`() {
    val thought = ChatDelta.Thinking("Penso a $sentinel", summary = true)
    assertFalse(thought.toString().contains(sentinel))
    assertTrue(thought.toString().contains("summary=true"))
  }
}

package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.net.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.*
import org.junit.Test

class R38P41BrowserSearchTest {
  // Sintetica, secondo i tipi di groq-python. La guida pubblica solo il testo finale.
  private val sources = """{"executed_tools":[{"type":"browser_search","browser_results":[
    {"url":"https://example.org/a","title":"A","content":"Estratto"},{"url":"https://example.org/a"},{"url":""}],
    "search_results":{"results":[{"url":"https://example.org/b","title":"B"}]}}]}"""

  @Test fun browserResultsAlsoInStream() {
    val state = OpenAiCompatCodec.StreamState()
    OpenAiCompatCodec.parseStreamChunk("""{"choices":[{"delta":$sources}]}""", state)
    assertEquals(listOf("https://example.org/a", "https://example.org/b"), state.citations.keys.toList())
  }

  @Test fun searchUsesOnlyTheHostedToolAndBillsTheActualModel() = runBlocking {
    TinyHttpServer().use { server ->
      var payload = ""
      server.handle("/openai/v1/chat/completions") { request, response ->
        payload = request.body.decodeToString()
        response.reply(200, """{"choices":[{"message":$sources,"finish_reason":"stop"}]}""")
      }
      val calls = R38Calls()
      val request = ChatRequest("unused", listOf(Message.User("ora")), tools = listOf(ToolSpec("x", "x", buildJsonObject {})),
        webSearch = true, jsonSchema = buildJsonObject {}, lifecycle = calls)
      val turn = GroqProvider(server.localHttp(), "").complete(request)
      val body = Json.parseToJsonElement(payload)
      assertEquals("openai/gpt-oss-120b", body["model"].string())
      assertEquals("browser_search", body["tools"].asArray().single()["type"].string())
      assertEquals("required", body["tool_choice"].string())
      assertNull(body["response_format"])
      assertEquals(Citation("https://example.org/a", "A", "Estratto"), turn.citations.first())
      val attempt = calls.attempts.single()
      assertEquals(body["model"].string(), attempt.dispatch.model)
      assertTrue(attempt.webSearch)
      assertEquals(1, attempt.toolCount)
    }
  }

  @Test fun toolCountStillCountsGeminiFunctionsInsideOneContainer() = runBlocking {
    TinyHttpServer().use { server ->
      server.handle("/v1beta/models/model:generateContent") { _, r ->
        r.reply(200, """{"candidates":[{"content":{"parts":[{"text":"ok"}]}}]}""")
      }
      val calls = R38Calls()
      val tools = listOf("first", "second").map { ToolSpec(it, it, buildJsonObject {}) }
      GeminiProvider(server.localHttp(), "").complete(ChatRequest("model", listOf(Message.User("ora")), tools, lifecycle = calls))
      assertEquals(2, calls.attempts.single().toolCount)
    }
  }
}

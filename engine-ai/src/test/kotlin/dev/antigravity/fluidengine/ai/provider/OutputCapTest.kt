package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import dev.antigravity.fluidengine.ai.net.get
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Test

/*
 * F9.10d - Il tetto d'uscita separato: `ChatRequest.maxOutputTokens` resta per la risposta, `reasoningMaxTokens` e' il
 * posto in piu' per il ragionamento. Ogni adattatore li somma come vuole il suo servizio, e solo quando il ragionamento
 * c'e' davvero.
 */
class OutputCapTest {

  private fun request(model: String, reasoning: ReasoningLevel) = ChatRequest(
    model = model,
    messages = listOf(Message.User("ciao")),
    reasoning = reasoning,
    maxOutputTokens = 1_500,
    reasoningMaxTokens = 2_048,
  )

  @Test
  fun `su Gemini il pensiero sta dentro maxOutputTokens, quindi si somma`() = runBlocking {
    TinyHttpServer().use { server ->
      val bodies = mutableMapOf<String, JsonElement>()
      listOf("gemini-3.6-flash", "gemini-2.5-flash").forEach { model ->
        server.handle("/models/$model:generateContent") { req, res ->
          bodies[model] = Json.parseToJsonElement(String(req.body))
          res.reply(200, """{"candidates":[{"content":{"parts":[{"text":"ok"}]},"finishReason":"STOP"}]}""")
        }
      }
      val gemini = GeminiProvider(AiHttp("test"), "k", baseUrl = server.base)
      gemini.complete(request("gemini-3.6-flash", ReasoningLevel.MEDIUM))
      assertEquals("3548", bodies["gemini-3.6-flash"]["generationConfig"]["maxOutputTokens"].toString())
      // Un 2.5 Flash col budget a zero non pensa: il tetto e' quello della risposta.
      gemini.complete(request("gemini-2.5-flash", ReasoningLevel.NONE))
      assertEquals("1500", bodies["gemini-2.5-flash"]["generationConfig"]["maxOutputTokens"].toString())
    }
  }

  @Test
  fun `su Groq si somma solo se il modello ragiona`() {
    val probe = object : GroqProvider(AiHttp("test"), "k") {
      fun wire(request: ChatRequest) = body(request, stream = true, dropped = emptySet())
    }
    assertEquals("3548", probe.wire(request("openai/gpt-oss-120b", ReasoningLevel.MEDIUM))["max_completion_tokens"].toString())
    // Un Llama non ragiona: il posto del ragionamento non serve.
    assertEquals("1500", probe.wire(request("llama-3.3-70b-versatile", ReasoningLevel.MEDIUM))["max_completion_tokens"].toString())
    assertEquals("1500", probe.wire(request("qwen/qwen3.8-27b", ReasoningLevel.NONE))["max_completion_tokens"].toString())
  }
}

package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import java.io.File
import java.util.Collections
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Un servizio del dialetto OpenAI su un server locale. Ogni istanza e' quella che la ProviderFactory rifa' a ogni domanda,
 * col client [AiHttp] che resta lo stesso per tutta l'app.
 */
private class FieldsProbe(http: AiHttp, base: String) : OpenAiCompatProvider(http, base, "fixture") {
  override val id = ProviderId.GROQ
  override fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>) {
    if ("reasoning_effort" !in dropped) put("reasoning_effort", "medium")
  }
  override suspend fun listModels() = ModelCatalogue(emptyList(), emptyList())
  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = error("non serve")
}

/*
 * F9.10d - Un campo rifiutato si ricorda, per servizio e modello. Prima l'adattatore toglieva il campo e riprovava, ma
 * non se lo ricordava: la domanda dopo (un provider nuovo, costruito a ogni domanda) mandava di nuovo lo stesso campo,
 * riceveva lo stesso 400 e pagava una chiamata in piu'. Col router di Groq succedeva a ogni domanda.
 */
class RejectedFieldsMemoryTest {

  private fun request(model: String) = ChatRequest(model = model, messages = listOf(Message.User("ciao")), reasoning = ReasoningLevel.MEDIUM)

  @Test
  fun `il campo rifiutato non riparte alla domanda dopo, ne' in stream`() = runBlocking {
    val http = AiHttp("fixture")
    TinyHttpServer().use { server ->
      val bodies = Collections.synchronizedList(mutableListOf<String>())
      server.handle("/chat/completions") { req, res ->
        val body = String(req.body)
        bodies += body
        when {
          "\"reasoning_effort\"" in body -> res.reply(400, """{"error":{"message":"`reasoning_effort` is not supported with this model","type":"invalid_request_error"}}""")
          "\"stream\":true" in body -> {
            res.begin(200, mapOf("Content-Type" to "text/event-stream"))
            res.write("data: {\"choices\":[{\"delta\":{\"content\":\"ok\"},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n")
          }
          else -> res.reply(200, """{"choices":[{"message":{"role":"assistant","content":"ok"},"finish_reason":"stop"}]}""")
        }
      }
      // La prima domanda: il 400, poi la riprova senza il campo.
      assertEquals("ok", FieldsProbe(http, server.base).complete(request("llama-x")).message.text)
      assertEquals(2, bodies.size)
      // La seconda, con un provider nuovo: parte gia' senza.
      assertEquals("ok", FieldsProbe(http, server.base).complete(request("llama-x")).message.text)
      assertEquals("una sola richiesta, senza 400", 3, bodies.size)
      assertFalse(bodies.last().contains("reasoning_effort"))
      // In stream vale lo stesso.
      FieldsProbe(http, server.base).stream(request("llama-x")).toList()
      assertEquals(4, bodies.size)
      // Un altro modello dello stesso servizio non eredita niente: per lui il campo parte, e il 400 arriva.
      FieldsProbe(http, server.base).complete(request("qwen-y"))
      assertEquals(6, bodies.size)
      assertTrue(bodies[4].contains("reasoning_effort"))
      // Un'altra app (un altro client) non eredita niente: la memoria e' del client, cioe' dell'app.
      FieldsProbe(AiHttp("altra"), server.base).complete(request("llama-x"))
      assertEquals(8, bodies.size)
    }
  }

  @Test
  fun `Gemini ricorda il ripiego del ragionamento per quel modello`() = runBlocking {
    val http = AiHttp("fixture")
    TinyHttpServer().use { server ->
      val bodies = Collections.synchronizedList(mutableListOf<String>())
      server.handle("/models/gemini-strano:generateContent") { req, res ->
        val body = String(req.body)
        bodies += body
        if ("thinkingConfig" in body) {
          res.reply(400, """{"error":{"code":400,"message":"Thinking is not supported for this model.","status":"INVALID_ARGUMENT"}}""")
        } else {
          res.reply(200, """{"candidates":[{"content":{"parts":[{"text":"ok"}]},"finishReason":"STOP"}]}""")
        }
      }
      // Due 400 (il livello, poi il livello basso) e la riprova senza ragionamento.
      assertEquals("ok", GeminiProvider(http, "k", baseUrl = server.base).complete(request("gemini-strano")).message.text)
      assertEquals(3, bodies.size)
      assertEquals("ok", GeminiProvider(http, "k", baseUrl = server.base).complete(request("gemini-strano")).message.text)
      assertEquals("la domanda dopo parte gia' senza ragionamento", 4, bodies.size)
      assertFalse(bodies.last().contains("thinkingConfig"))
    }
  }
}

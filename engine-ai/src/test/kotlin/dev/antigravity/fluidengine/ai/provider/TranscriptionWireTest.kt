package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TranscriptionWireTest {
  @get:Rule val folder = TemporaryFolder()

  @Test fun openRouterForwardsOnlyNonBlankPrompts() = runBlocking {
    TinyHttpServer().use { server ->
      val bodies = CopyOnWriteArrayList<String>()
      server.handle("/api/v1/audio/transcriptions") { request, response ->
        bodies += request.body.toString(Charsets.UTF_8)
        response.reply(200, """{"text":"transcript"}""")
      }
      val provider = OpenRouterProvider(loopback(server), "", "https://example.invalid", "Test")
      val audio = folder.newFile("sample.wav").apply { writeBytes(byteArrayOf(1, 2, 3)) }
      val prompt = "Names: Ada and Lin"
      for (hint in listOf(prompt, " \t", null)) {
        assertEquals("transcript", provider.transcribe(audio, "audio/wav", TranscribeOptions("whisper", "en", hint)).text)
      }
      val payloads = bodies.map { Json.parseToJsonElement(it).jsonObject }
      assertEquals(prompt, payloads[0]["prompt"]?.jsonPrimitive?.content)
      assertNull(payloads[1]["prompt"])
      assertNull(payloads[2]["prompt"])
    }
  }

  /** R36 · come Groq, OpenRouter manda al piu' [GroqProvider.PROMPT_MAX_CHARS] caratteri di suggerimento. */
  @Test fun openRouterCapsThePromptLikeGroq() = runBlocking {
    TinyHttpServer().use { server ->
      val bodies = CopyOnWriteArrayList<String>()
      server.handle("/api/v1/audio/transcriptions") { request, response ->
        bodies += request.body.toString(Charsets.UTF_8)
        response.reply(200, """{"text":"transcript"}""")
      }
      val provider = OpenRouterProvider(loopback(server), "", "https://example.invalid", "Test")
      val audio = folder.newFile("long.wav").apply { writeBytes(byteArrayOf(1, 2, 3)) }
      val long = "Ada, Lin; ".repeat(200)
      assertTrue(long.length > GroqProvider.PROMPT_MAX_CHARS)
      provider.transcribe(audio, "audio/wav", TranscribeOptions("whisper", "en", long))
      val sentPrompt = Json.parseToJsonElement(bodies.single()).jsonObject["prompt"]?.jsonPrimitive?.content
      assertEquals(long.take(GroqProvider.PROMPT_MAX_CHARS), sentPrompt)
    }
  }

  @Test fun geminiDoesNotSendFallbackWhenItExceedsAttemptBudget() = geminiTranscription(1)

  @Test fun geminiSettlesTheFirstAttemptAndTheAllowedFallbackSeparately() = geminiTranscription(2)

  private fun geminiTranscription(cap: Int) = runBlocking {
    TinyHttpServer().use { server ->
      val sent = CopyOnWriteArrayList<String>()
      val fallback = GeminiProvider.FALLBACK_TRANSCRIBE_MODEL
      server.handle("/models/primary:generateContent") { request, response ->
        sent += request.path
        response.reply(400, """{"error":{"message":"unsupported model"}}""")
      }
      server.handle("/models/$fallback:generateContent") { request, response ->
        sent += request.path
        response.reply(200, """{"candidates":[{"content":{"parts":[{"text":"transcript"}]}}]}""")
      }
      val audio = folder.newFile("sample.wav").apply { writeBytes(byteArrayOf(1, 2, 3)) }
      val budget = Budget(cap)
      val provider = GeminiProvider(AiHttp("test"), "", server.base)
      val result = runCatching {
        withContext(ProviderExecutionContext("dictation", "transcribe", budget)) {
          provider.transcribe(audio, "audio/wav", TranscribeOptions("primary", "en", null))
        }
      }

      assertEquals(listOf("primary", fallback), budget.attempts.map { it.dispatch.model })
      assertEquals(List(2) { 3L }, budget.attempts.map { it.binaryInputBytes })
      assertEquals(List(2) { "dictation" }, budget.attempts.map { it.executionId })
      assertEquals(cap, sent.size)
      assertEquals(cap, budget.settlements.size)
      assertEquals(400, budget.settlements[0].httpStatus)
      assertEquals(ProviderAttemptOutcome.FAILED, budget.settlements[0].outcome)
      if (cap == 1) {
        val denied = result.exceptionOrNull()
        assertTrue(denied is ProviderAdmissionDenied)
        // R36: il 400 del primo modello non si perde dietro il no del budget.
        assertTrue(denied!!.suppressed.any { it is AiError.BadRequest })
      } else {
        assertEquals("transcript", result.getOrThrow().text)
        assertEquals(ProviderAttemptOutcome.SUCCESS, budget.settlements[1].outcome)
        assertEquals(200, budget.settlements[1].httpStatus)
      }
    }
  }

  @Test fun groqAndOpenRouterHonorAdmissionBeforeSendingAudio() = runBlocking {
    TinyHttpServer().use { server ->
      val sent = CopyOnWriteArrayList<String>()
      for (path in listOf("/openai/v1/audio/transcriptions", "/api/v1/audio/transcriptions")) {
        server.handle(path) { request, response ->
          sent += request.path
          response.reply(200, """{"text":"transcript"}""")
        }
      }
      val audio = folder.newFile("sample.wav").apply { writeBytes(byteArrayOf(1, 2, 3)) }
      val http = loopback(server)
      val providers = listOf(GroqProvider(http, ""), OpenRouterProvider(http, "", "https://example.invalid", "Test"))
      for (provider in providers) {
        val budget = Budget(0)
        val failure = runCatching {
          withContext(ProviderExecutionContext("dictation", "transcribe", budget)) {
            provider.transcribe(audio, "audio/wav", TranscribeOptions("whisper", "en", null))
          }
        }.exceptionOrNull()
        assertTrue(failure is ProviderAdmissionDenied)
        assertEquals(provider.id, budget.attempts.single().dispatch.provider)
      }
      assertTrue(sent.isEmpty())
    }
  }

  private fun loopback(server: TinyHttpServer) = AiHttp("test", 2_000, 2_000, 2_000, Dispatchers.IO) {
    URL(server.base + it.file).openConnection() as HttpURLConnection
  }

  private class Budget(private val limit: Int) : ProviderAttemptLifecycle {
    val attempts = mutableListOf<ProviderAttempt>()
    val settlements = mutableListOf<ProviderSettlement>()

    override suspend fun beforeAttempt(attempt: ProviderAttempt) {
      attempts += attempt
      if (attempts.size > limit) throw ProviderAdmissionDenied("Attempt budget reached")
    }

    override suspend fun afterAttempt(settlement: ProviderSettlement) {
      settlements += settlement
    }
  }
}

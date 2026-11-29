package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private class CacheProbe : OpenRouterProvider(AiHttp("test"), "k", "https://example.test", "Test") {
  fun wire(request: ChatRequest, dropped: Set<String> = emptySet()): JsonObject = body(request, stream = true, dropped = dropped)
}

private class GroqCacheProbe : GroqProvider(AiHttp("test"), "k") {
  fun wire(request: ChatRequest): JsonObject = body(request, stream = true, dropped = emptySet())
}

/**
 * F9.10c - OpenRouter tiene una conversazione sullo stesso fornitore (e quindi sulla sua cache dei prompt) se la richiesta
 * porta un `session_id`; i Claude vogliono la cache chiesta con `cache_control`. Groq non li conosce e non li riceve.
 */
class PromptCacheFieldsTest {

  private val request = ChatRequest(model = "minimax/minimax-m3:free", messages = listOf(Message.User("ciao")), cacheKey = "fe-0123456789abcdef01234567")

  @Test
  fun `OpenRouter manda la chiave della conversazione come session_id`() {
    assertEquals("fe-0123456789abcdef01234567", CacheProbe().wire(request)["session_id"].string())
    // Niente chiave, niente campo; e un 400 che lo nomina lo toglie, come gli altri campi facoltativi.
    assertNull(CacheProbe().wire(request.copy(cacheKey = null))["session_id"])
    assertNull(CacheProbe().wire(request, dropped = setOf("session_id"))["session_id"])
    // Al piu' 256 caratteri.
    assertEquals(256, CacheProbe().wire(request.copy(cacheKey = "x".repeat(400)))["session_id"].string()?.length)
  }

  @Test
  fun `solo un Claude chiede la cache con cache_control`() {
    assertNull(CacheProbe().wire(request)["cache_control"])
    val claude = CacheProbe().wire(request.copy(model = "anthropic/claude-sonnet-5.5"))
    assertEquals("ephemeral", claude["cache_control"]["type"].string())
  }

  @Test
  fun `Groq non riceve i campi della cache di OpenRouter`() {
    val body = GroqCacheProbe().wire(request.copy(model = "qwen/qwen3.8-27b"))
    assertNull(body["session_id"])
    assertNull(body["cache_control"])
  }
}

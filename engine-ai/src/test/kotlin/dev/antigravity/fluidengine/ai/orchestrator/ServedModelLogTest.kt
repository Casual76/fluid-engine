package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.OpenAiCompatCodec
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import java.util.Collections
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * F9.10j - Le parti nuove per il modello che ha risposto davvero: [ModelUse.requested], [AiUsageEvent.servedModel] e il
 * `model` letto dalla risposta intera. Il comportamento e' in [ServedModelTest]; queste girano solo con la correzione.
 */
class ServedModelLogTest {

  private val gemma = "google/gemma-4-31b-it:free"
  private val nemotron = "nvidia/nemotron-3.5-super-vl:free"

  @Test
  fun `il registro tiene anche il router chiesto, e ogni evento d'uso il modello vero`() {
    val events = Collections.synchronizedList(mutableListOf<AiUsageEvent>())
    SmService(served = listOf(gemma, nemotron), toolFirst = true).use { service ->
      val result = smAsk(ReadyProvider(service.provider(), AiDefaults.OPENROUTER_FREE_ROUTER, "stt", null), usageSink = { events += it })

      assertEquals(
        listOf(
          ModelUse(ProviderId.OPENROUTER, ModelTier.CHAT, gemma, requested = "openrouter/free"),
          ModelUse(ProviderId.OPENROUTER, ModelTier.CHAT, nemotron, requested = "openrouter/free"),
        ),
        result.log.modelsUsed,
      )
      // Il modello di ogni livello resta quello chiesto: e' l'impostazione, non chi ha risposto.
      assertEquals("openrouter/free", result.log.models[ModelTier.CHAT])
      assertEquals(listOf("openrouter/free", "openrouter/free"), events.map { it.model })
      assertEquals(listOf(gemma, nemotron), events.map { it.servedModel })
    }
  }

  @Test
  fun `senza router l'evento non ripete il modello e il registro non ha un richiesto`() {
    val events = Collections.synchronizedList(mutableListOf<AiUsageEvent>())
    SmService(served = listOf("qwen/qwen3.8-27b")).use { service ->
      val result = smAsk(ReadyProvider(service.provider(ProviderId.GROQ), "qwen/qwen3.8-27b", "stt", null), usageSink = { events += it })
      assertEquals(listOf(ModelUse(ProviderId.GROQ, ModelTier.CHAT, "qwen/qwen3.8-27b")), result.log.modelsUsed)
      assertNull(events.single().servedModel)
    }
  }

  @Test
  fun `la risposta intera dice il modello vero come lo stream`() {
    val body = Json.parseToJsonElement(
      """{"id":"gen-1","model":"$gemma","choices":[{"message":{"role":"assistant","content":"ok"},"finish_reason":"stop"}]}""",
    )
    assertEquals(gemma, OpenAiCompatCodec.parseCompletion(body, RateLimitInfo.EMPTY, ProviderId.OPENROUTER).servedModel)
    val without = Json.parseToJsonElement("""{"choices":[{"message":{"role":"assistant","content":"ok"},"finish_reason":"stop"}]}""")
    assertNull(OpenAiCompatCodec.parseCompletion(without, RateLimitInfo.EMPTY, ProviderId.GROQ).servedModel)
  }
}

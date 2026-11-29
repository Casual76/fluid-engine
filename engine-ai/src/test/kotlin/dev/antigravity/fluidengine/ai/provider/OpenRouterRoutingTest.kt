package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.AiSettingsDefaults
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private class RoutingProbe(routing: OpenRouterRouting, policy: OpenRouterDataPolicy = OpenRouterDataPolicy.ACCOUNT) :
  OpenRouterProvider(AiHttp("test"), "k", "https://example.test", "Test", dataPolicy = policy, routing = routing) {
  fun wire(request: ChatRequest): JsonObject = body(request, stream = true, dropped = emptySet())
}

/*
 * F9.10d - L'interruttore di OpenRouter (scelta di Alessio 4 B): «piu' affidabile» (di serie) lascia scegliere a OpenRouter,
 * che per le chiamate agli strumenti ordina i fornitori per qualita' (Auto Exacto); «piu' economico» chiede il prezzo piu'
 * basso, come faceva sempre l'engine prima della 4.0.
 */
class OpenRouterRoutingTest {

  private val request = ChatRequest(model = "minimax/minimax-m3:free", messages = listOf(Message.User("ciao")), maxOutputTokens = 1_500)

  @Test
  fun `di serie e' il piu' affidabile, nelle impostazioni e sul filo`() {
    assertEquals(OpenRouterRouting.RELIABLE, AiSettings().openRouterRouting)
    assertEquals(OpenRouterRouting.RELIABLE, AiSettingsDefaults().openRouterRouting)
    assertEquals(OpenRouterRouting.RELIABLE, OpenRouterRouting.entries.first())
    // Niente da chiedere: niente oggetto provider.
    assertNull(RoutingProbe(OpenRouterRouting.RELIABLE).wire(request)["provider"])
  }

  @Test
  fun `il piu' economico chiede il prezzo, e la politica sui dati resta accanto`() {
    assertEquals("price", RoutingProbe(OpenRouterRouting.CHEAPEST).wire(request)["provider"]["sort"].string())
    val both = RoutingProbe(OpenRouterRouting.CHEAPEST, OpenRouterDataPolicy.DENY).wire(request)["provider"]
    assertEquals("price", both["sort"].string())
    assertEquals("deny", both["data_collection"].string())
    val strict = RoutingProbe(OpenRouterRouting.RELIABLE, OpenRouterDataPolicy.DENY).wire(request)["provider"]
    assertEquals("deny", strict["data_collection"].string())
    assertNull(strict["sort"])
  }

  @Test
  fun `il ragionamento di OpenRouter ha posto per la risposta anche allo sforzo alto`() {
    // OpenRouter da' al ragionamento l'80% di max_tokens con lo sforzo alto: il tetto deve lasciare i 1.500 della risposta.
    val high = RoutingProbe(OpenRouterRouting.RELIABLE).wire(request.copy(reasoning = ReasoningLevel.HIGH, reasoningMaxTokens = 4_096))
    assertEquals("7500", high["max_completion_tokens"].toString())
    val medium = RoutingProbe(OpenRouterRouting.RELIABLE).wire(request.copy(reasoning = ReasoningLevel.MEDIUM, reasoningMaxTokens = 2_048))
    assertEquals("3548", medium["max_completion_tokens"].toString())
    val none = RoutingProbe(OpenRouterRouting.RELIABLE).wire(request.copy(reasoning = ReasoningLevel.NONE, reasoningMaxTokens = 2_048))
    assertEquals("1500", none["max_completion_tokens"].toString())
  }
}

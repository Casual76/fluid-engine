package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.net.asArray
import dev.antigravity.fluidengine.ai.net.at
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/*
 * F9.10g - Gemini 3 da' un `id` a ogni chiamata, e la documentazione chiede di rimandarlo nella `functionResponse`. Prima
 * la risposta portava il solo nome: con due chiamate parallele allo stesso strumento (il meteo di due citta') le risposte
 * si appaiavano solo per ordine. Altri SDK hanno avuto proprio questo difetto.
 */
class GeminiCallIdTest {

  private fun call(id: String, city: String) = ToolCall(id, "meteo", JsonObject(mapOf("citta" to JsonPrimitive(city))))

  @Test
  fun `la risposta a una chiamata di Gemini porta il suo id`() {
    val raw = Json.parseToJsonElement(
      """[{"functionCall":{"id":"fc-roma","name":"meteo","args":{"citta":"Roma"}},"thoughtSignature":"s1"},
          {"functionCall":{"id":"fc-milano","name":"meteo","args":{"citta":"Milano"}}}]""",
    )
    val assistant = Message.Assistant(null, listOf(call("fc-roma", "Roma"), call("fc-milano", "Milano")), raw = raw, rawProvider = ProviderId.GEMINI)
    val contents = GeminiCodec.contents(
      listOf(
        Message.User("che tempo fa a Roma e a Milano?"),
        assistant,
        // L'ordine delle risposte non e' quello delle chiamate: l'id le tiene insieme.
        Message.ToolResult("fc-milano", "meteo", "Milano: nebbia"),
        Message.ToolResult("fc-roma", "meteo", "Roma: sole"),
      ),
    )
    val responses = contents.at(2)["parts"].asArray().map { it["functionResponse"] }
    assertEquals(listOf("fc-milano", "fc-roma"), responses.map { it["id"].string() })
    assertEquals("Milano: nebbia", responses[0]["response"]["content"].string())
  }

  @Test
  fun `una chiamata nata altrove non manda a Gemini un id che non conosce`() {
    // Dopo un cambio di servizio la chiamata e' ricostruita senza id: anche la risposta resta senza.
    val fromGroq = Message.Assistant(null, listOf(call("call_abc123", "Roma")))
    val contents = GeminiCodec.contents(listOf(Message.User("?"), fromGroq, Message.ToolResult("call_abc123", "meteo", "Roma: sole")))
    assertNull(contents.at(1)["parts"].at(0)["functionCall"]["id"])
    assertNull(contents.at(2)["parts"].at(0)["functionResponse"]["id"])
    // E una chiamata di Gemini 2.5, che l'id non lo dava, nemmeno.
    val old = Message.Assistant(null, listOf(call("call_local", "Roma")),
      raw = Json.parseToJsonElement("""[{"functionCall":{"name":"meteo","args":{"citta":"Roma"}}}]"""), rawProvider = ProviderId.GEMINI)
    val oldContents = GeminiCodec.contents(listOf(Message.User("?"), old, Message.ToolResult("call_local", "meteo", "Roma: sole")))
    assertNull(oldContents.at(2)["parts"].at(0)["functionResponse"]["id"])
  }
}

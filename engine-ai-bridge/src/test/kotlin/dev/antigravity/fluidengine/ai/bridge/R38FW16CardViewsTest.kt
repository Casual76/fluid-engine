package dev.antigravity.fluidengine.ai.bridge

import dev.antigravity.fluidengine.ai.tools.ToolCard
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · FW-16 (1) e (3) · Capacita' `card_views` in [BridgeProtocol] (viste e destinazioni `open` derivate da
 * [ToolCard.supportedCapabilities], fail-closed su payload malformati, piena retrocompatibilita' con ospiti e clienti
 * vecchi) e `placeId=gps` sul filo tipizzato.
 */
class R38FW16CardViewsTest {

  private fun obj(raw: String): JsonObject = Json.parseToJsonElement(raw) as JsonObject

  @Test
  fun negotiationAdvertisesAndDecodesCardViewsAndOpenTargets() {
    val request = BridgeProtocol.negotiationRequest()
    val reqCaps = (request["capabilities"] as? JsonArray).strings()
    assertTrue("negotiationRequest deve dichiarare card_views: $reqCaps", BridgeProtocol.CAP_CARD_VIEWS in reqCaps)

    val response = BridgeProtocol.negotiate(request)
    assertEquals(JsonPrimitive(2), response["protocol"])
    val respCaps = (response["capabilities"] as? JsonArray).strings()
    assertTrue("negotiate deve concordare card_views: $respCaps", BridgeProtocol.CAP_CARD_VIEWS in respCaps)

    val cardViewsJson = response[BridgeProtocol.CAP_CARD_VIEWS] as? JsonObject
    assertNotNull("negotiate deve includere l'oggetto card_views", cardViewsJson)

    val agreed = BridgeProtocol.agreementOf(response)
    assertEquals(2, agreed.protocol)
    assertEquals(BridgeProtocol.CAPABILITIES, agreed.capabilities)
    assertTrue(agreed.hasCardViews)
    assertEquals(ToolCard.supportedCapabilities, agreed.cardViews)

    val cardViews = agreed.cardViews!!
    for (weatherView in listOf("day", "week", "now", "hours", "alert", "window", "trip", "nowcast")) {
      assertTrue("vista weather/$weatherView presente", cardViews.supportsView("weather", weatherView))
      assertTrue("open weather/$weatherView presente", cardViews.supportsOpen("weather", weatherView, "fluidweather://open/"))
    }
    assertTrue(cardViews.supportsOpen("bus", "departures", "fluidtransit://stop/"))
    assertTrue(cardViews.supportsOpen("gallery", "media", "mycloudgallery://media/"))
    assertTrue(cardViews.supportsView("places", "place"))
    assertFalse(cardViews.supportsOpen("places", "place"))
  }

  @Test
  fun oldClientAndOldHostRemainBackwardCompatible() {
    // Cliente pre-R38: chiede solo typed_results e operation_identity, senza card_views.
    val oldClientReq = obj("""{"versions":[1,2],"capabilities":["typed_results","operation_identity"]}""")
    val hostReplyToOld = BridgeProtocol.negotiate(oldClientReq)
    assertEquals(JsonPrimitive(2), hostReplyToOld["protocol"])
    val capsForOld = (hostReplyToOld["capabilities"] as? JsonArray).strings().toSet()
    assertEquals(setOf("typed_results", "operation_identity"), capsForOld)
    assertNull("a un cliente vecchio non si manda card_views", hostReplyToOld[BridgeProtocol.CAP_CARD_VIEWS])

    // Ospite pre-R38 (protocollo 2 senza card_views): agreementOf resta protocollo 2 senza card_views.
    val oldHostReply = obj("""{"protocol":2,"capabilities":["typed_results","operation_identity"]}""")
    val agreedOld = BridgeProtocol.agreementOf(oldHostReply)
    assertEquals(2, agreedOld.protocol)
    assertEquals(setOf(BridgeProtocol.CAP_TYPED_RESULTS, BridgeProtocol.CAP_OPERATION_ID), agreedOld.capabilities)
    assertFalse(agreedOld.hasCardViews)
    assertNull(agreedOld.cardViews)

    // Ospite v1: protocollo 1, nessuna capacita' estesa.
    val v1Reply = BridgeProtocol.negotiate(obj("""{"versions":[1],"capabilities":["typed_results","card_views"]}"""))
    assertEquals(JsonPrimitive(1), v1Reply["protocol"])
    assertNull(v1Reply[BridgeProtocol.CAP_CARD_VIEWS])

    // Ospite pre-v2: errore metodo sconosciuto -> protocollo 1 vuoto.
    assertEquals(BridgeNegotiation(), BridgeProtocol.agreementOf(BridgeProtocol.errorResponse("metodo sconosciuto: negotiate")))
  }

  @Test
  fun malformedOrMissingCardViewsPayloadFailsClosed() {
    val malformed = listOf(
      """{"protocol":2,"capabilities":["typed_results","card_views"]}""",
      """{"protocol":2,"capabilities":["typed_results","card_views"],"card_views":123}""",
      """{"protocol":2,"capabilities":["typed_results","card_views"],"card_views":{"views":"weather/day"}}""",
      """{"protocol":2,"capabilities":["typed_results","card_views"],"card_views":{"views":["INVALID"]}}""",
      """{"protocol":2,"capabilities":["typed_results","card_views"],"card_views":{"views":["weather/day"],"open":"bad"}}""",
      """{"protocol":2,"capabilities":["typed_results","card_views"],"card_views":{"views":["weather/day"],"open":{"weather/day":42}}}""",
    )
    for (raw in malformed) {
      val agreed = BridgeProtocol.agreementOf(obj(raw))
      assertEquals(2, agreed.protocol)
      assertTrue(BridgeProtocol.CAP_TYPED_RESULTS in agreed.capabilities)
      assertFalse("payload malformato deve spegnere card_views: $raw", BridgeProtocol.CAP_CARD_VIEWS in agreed.capabilities)
      assertFalse(agreed.hasCardViews)
      assertNull(agreed.cardViews)
    }

    // Chiavi open che puntano a viste non elencate in views vengono ignorate.
    val filtered = BridgeProtocol.agreementOf(
      obj("""{"protocol":2,"capabilities":["typed_results","card_views"],"card_views":{"views":["weather/day"],"open":{"weather/day":"fluidweather://open/","bus/departures":"fluidtransit://stop/"}}}"""),
    )
    assertTrue(filtered.hasCardViews)
    assertTrue(filtered.cardViews!!.supportsOpen("weather", "day", "fluidweather://open/"))
    assertFalse(filtered.cardViews!!.supportsOpen("bus", "departures"))
  }

  @Test
  fun weatherCardWithGpsPlaceIdRoundTripsOverBridgeWire() {
    val card = ToolCard(
      domain = "weather",
      view = "nowcast",
      version = 1,
      fields = obj("""{"place":"Posizione attuale","from":"10:05","stepMinutes":5,"rainMmH":[0,0.6,1.2]}"""),
      open = "fluidweather://open/nowcast?placeId=gps",
    )
    assertTrue("La scheda con placeId=gps deve essere valida", card.validate())
    val agreement = BridgeProtocol.negotiate(BridgeProtocol.negotiationRequest())
    val details = ToolResultDetails(ToolOutcome.COMPLETED, card = card)
    val output = ToolOutput("Pioggia leggera fra 5 minuti.", result = details)
    val wire = BridgeProtocol.withResult(BridgeProtocol.resultResponse(output.text, false, emptyList()), output, agreement).toString()
    val parsed = BridgeProtocol.resultOf(BridgeProtocol.parse(wire)) as RemoteResult.Done
    assertEquals(details, parsed.result)
    assertEquals("fluidweather://open/nowcast?placeId=gps", parsed.result?.card?.open)
  }

  @Test
  fun bridgeNegotiationPreservesLegacyBinarySignatures() {
    val cls = BridgeNegotiation::class.java
    // Costruttore senza argomenti, costruttore a 2 argomenti e copy a 2 argomenti.
    assertNotNull(cls.getConstructor())
    assertNotNull(cls.getConstructor(Int::class.javaPrimitiveType, Set::class.java))
    assertNotNull(cls.getMethod("copy", Int::class.javaPrimitiveType, Set::class.java))
  }
}

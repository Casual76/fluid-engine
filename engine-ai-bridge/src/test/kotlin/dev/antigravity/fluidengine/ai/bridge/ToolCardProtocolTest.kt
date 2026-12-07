package dev.antigravity.fluidengine.ai.bridge

import dev.antigravity.fluidengine.ai.tools.ToolCard
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.foundation.FluidAddressPage
import dev.antigravity.fluidengine.foundation.FluidAddressParameters
import dev.antigravity.fluidengine.foundation.FluidAddressTable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class ToolCardRoundTripTest(private val complete: ToolCard, private val required: Set<String>) {
  @Test fun roundTripWithOptionalFields() {
    val result = ToolResultDetails(ToolOutcome.COMPLETED, card = complete)
    assertTrue(complete.validate())
    val wire = TypedResultCodec.encode(result).toString()
    assertEquals(result, TypedResultCodec.decode(objectOf(wire)))
  }

  @Test fun requiredFieldsAreSufficientAndEveryOneIsNeeded() {
    val minimal = complete.copy(fields = JsonObject(complete.fields.filterKeys { it in required }), open = null)
    assertTrue(minimal.validate())
    val result = ToolResultDetails(ToolOutcome.PARTIAL, card = minimal)
    assertEquals(result, TypedResultCodec.decode(TypedResultCodec.encode(result)))
    required.forEach { key ->
      assertFalse("$key is required", minimal.copy(fields = JsonObject(minimal.fields - key)).validate())
      assertFalse("$key cannot be null", minimal.change(key, JsonNull).validate())
    }
  }

  companion object {
    @JvmStatic
    @Parameterized.Parameters(name = "{index}: {0}")
    fun cases(): List<Array<Any>> = listOf(
      arrayOf(weather.change("minC", JsonPrimitive(4.5)).change("maxC", JsonPrimitive(16))
        .change("rainProbability", JsonPrimitive(25)), setOf("place", "date", "condition")),
      arrayOf(card("school", "grade", """{"subject":"Storia","date":"2026-03-14","valueLabel":"7+","numericValue":7.25,"description":"Verifica"}"""),
        setOf("subject", "date", "valueLabel")),
      arrayOf(bus.copy(open = "fluidtransit://stop/ab"), setOf("stopName", "departures")),
      arrayOf(card("calendar", "event", """{"title":"Visita","date":"2026-12-10","time":"09:20","place":"Centro","id":"evento-1"}"""),
        setOf("title", "date")),
      arrayOf(card("clock", "alarm", """{"date":"2026-12-10","time":"06:30","label":"Sveglia"}"""),
        setOf("date", "time")),
      arrayOf(card("music", "track", """{"name":"Brano","artists":["Ada","Sandro"],"album":"Concerto","durationMs":221000}"""),
        setOf("name", "artists")),
      arrayOf(places.change("region", JsonPrimitive("Toscana")), setOf("name", "latitude", "longitude")),
      arrayOf(card("file", "converted", """{"name":"foto.webp","format":"WebP","sizeBytes":25100,"operationId":"conversione-1"}"""),
        setOf("name", "format")),
      arrayOf(card("store", "app", """{"name":"Meteo","packageName":"dev.example.weather","version":"2.4","channel":"stable","state":"Installata"}"""),
        setOf("name", "packageName", "version")),
    )
  }
}

class ToolCardProtocolTest {
  private val legacy = objectOf("""
    {"outcome":"partial","data":{"count":3},"entities":[{"source":"app","type":"item","id":"42","uri":"content://app/42"}],"operation":{"id":"op","source":"app"},"sources":[{"id":"app","uri":"content://app","account":"profilo"}],"coverage":{"complete":false,"from":"start","to":"end"},"freshness":{"observedAtMillis":10,"syncedAtMillis":5,"stale":true},"pagination":{"nextCursor":"next","hasMore":true,"total":20},"error":{"code":"incomplete","message":"Altri risultati","retryable":true}}
  """.trimIndent())
  private val legacyResult = requireNotNull(TypedResultCodec.decode(legacy))

  @Test fun noCardUsesExactlyThePreviousWireAndThePreviousReaderIgnoresCard() {
    assertNull(legacyResult.card)
    assertEquals(legacy.toString(), TypedResultCodec.encode(legacyResult).toString())
    assertEquals(legacyResult, PreviousTypedResultCodec.decode(legacy))
    val withCard = TypedResultCodec.encode(legacyResult.copy(card = weather))
    assertEquals(legacyResult, PreviousTypedResultCodec.decode(withCard))
    assertEquals(legacyResult.copy(card = weather), TypedResultCodec.decode(withCard))
  }

  @Test fun negotiatedTransportKeepsCardForDoneAndStatusWhileLegacyTransportKeepsText() {
    val agreement = BridgeProtocol.negotiate(BridgeProtocol.negotiationRequest())
    val typed = legacyResult.copy(card = weather)
    val output = ToolOutput("Previsione", result = typed)
    val bare = BridgeProtocol.resultResponse(output.text, false, emptyList())
    val done = BridgeProtocol.withResult(bare, output, agreement)
    val status = BridgeProtocol.withResult(
      BridgeProtocol.statusResponse("done", null, 1.0, output.text, false, emptyList()), output, agreement,
    )
    assertEquals(typed, (BridgeProtocol.resultOf(BridgeProtocol.parse(done.toString())) as RemoteResult.Done).result)
    assertEquals(typed, (BridgeProtocol.resultOf(BridgeProtocol.parse(status.toString())) as RemoteResult.Status).result)
    assertEquals(bare, BridgeProtocol.withResult(bare, output, null))
    assertEquals(output.text, (BridgeProtocol.resultOf(bare) as RemoteResult.Done).text)
  }

  @Test fun invalidCardsAreDroppedOnTheWayOutAndTheWayIn() {
    val invalid = listOf(
      weather.change("place", JsonPrimitive("x".repeat(121))),
      weather.change("place", JsonPrimitive(" ")),
      weather.change("place", JsonPrimitive("A\nB")),
      weather.change("place", JsonPrimitive("\uD800")),
      weather.change("date", JsonPrimitive("2026-02-29")),
      weather.change("date", JsonPrimitive("0000-01-01")),
      weather.change("minC", JsonPrimitive(-101)),
      weather.change("minC", JsonPrimitive(21)).change("maxC", JsonPrimitive(20)),
      weather.change("rainProbability", JsonPrimitive(101)),
      weather.change("rainProbability", JsonPrimitive(1.5)),
      weather.change("rainProbability", JsonPrimitive("30")),
      weather.change("arbitrary", JsonPrimitive("extra")),
      weather.copy(view = "week"),
      weather.copy(version = 2),
      weather.copy(domain = "unknown"),
      places.change("latitude", JsonPrimitive(91)),
      places.change("latitude", objectOf("""{"x":0}""")),
      places.change("longitude", JsonPrimitive(Double.NaN)),
      card("file", "converted", """{"name":"foto.webp","format":"WebP","sizeBytes":9007199254740992}"""),
      card("clock", "alarm", """{"date":"2026-12-10","time":"24:00"}"""),
      card("store", "app", """{"name":"Meteo","version":"2.4","packageName":"../app"}"""),
      bus.change("departures", JsonArray(emptyList())),
      bus.change("departures", JsonArray(List(9) { departure })),
      bus.change("departures", JsonArray(listOf(JsonObject(departure - "line")))),
      bus.change("departures", JsonArray(listOf(JsonObject(departure + ("minutes" to JsonPrimitive(-1)))))),
    )
    val encodedExample = requireNotNull(TypedResultCodec.encode(legacyResult.copy(card = weather))["card"]) as JsonObject
    invalid.forEach { bad ->
      assertFalse(bad.toString(), bad.validate())
      assertEquals(legacy, TypedResultCodec.encode(legacyResult.copy(card = bad)))
      // NaN and a lone surrogate are constructible in memory; their input check is covered directly.
      if (bad.fields["longitude"] != JsonPrimitive(Double.NaN) && bad.fields["place"] != JsonPrimitive("\uD800")) {
        assertOnlyCardDisappears(JsonObject(encodedExample + mapOf(
          "domain" to JsonPrimitive(bad.domain), "view" to JsonPrimitive(bad.view),
          "version" to JsonPrimitive(bad.version), "fields" to bad.fields,
        )))
      }
    }
  }

  @Test fun boundaryNumbersAndLeapDayAreAccepted() {
    val edgeWeather = weather.change("date", JsonPrimitive("2028-02-29"))
      .change("place", JsonPrimitive("A".repeat(120)))
      .change("minC", JsonPrimitive(-100)).change("maxC", JsonPrimitive(70))
      .change("rainProbability", JsonPrimitive(100))
    assertTrue(edgeWeather.validate())
    assertTrue(places.change("latitude", JsonPrimitive(-90)).change("longitude", JsonPrimitive(180)).validate())
    assertFalse(places.change("latitude", Json.parseToJsonElement("90.000000000000001")).validate())
    assertTrue(card("file", "converted", """{"name":"foto.webp","format":"WebP","sizeBytes":9007199254740991}""").validate())
    assertTrue(bus.change("departures", JsonArray(List(8) { departure })).validate())
  }

  @Test fun onlyCanonicalFluidStopAddressIsAllowedForTheBusView() {
    data class Stop(val id: String)
    val table = FluidAddressTable("fluidtransit", listOf(FluidAddressPage(
      type = Stop::class, name = "stop",
      decode = { params -> params.segments.singleOrNull()?.let(::Stop) },
      encode = { stop -> FluidAddressParameters(listOf(stop.id)) },
      parent = { null }, public = true,
    )))
    val open = table.addressOf(Stop("abcd0123456789ef"))
    assertTrue(bus.copy(open = open).validate())
    assertFalse(weather.copy(open = open).validate())
    val badAddresses = listOf(
      "https://example.test/stop/ab", "content://app/ab", "intent://stop/ab", "fluidtransit://route/ab",
      "fluidtransit://stop/", "fluidtransit://stop/AB", "fluidtransit://stop/%61b", "fluidtransit://stop/ab/",
      "fluidtransit://stop/ab?name=Centro", "fluidtransit://stop/ab#other", "fluidtransit://stop@else/ab",
      "fluidtransit://stop/ab/cd", "fluidtransit://stop/1234567890abcdef0",
    )
    val sample = TypedResultCodec.encode(legacyResult.copy(card = bus))["card"] as JsonObject
    badAddresses.forEach { address ->
      assertFalse(address, bus.copy(open = address).validate())
      assertOnlyCardDisappears(JsonObject(sample + ("open" to JsonPrimitive(address))))
    }
  }

  @Test fun malformedWireTypesAndTwoCardsKeepTextAndOtherEvidence() {
    val sample = TypedResultCodec.encode(legacyResult.copy(card = weather))["card"] as JsonObject
    listOf(
      JsonNull, JsonArray(listOf(sample)), JsonArray(listOf(sample, sample)),
      JsonObject(sample - "view"), JsonObject(sample + ("version" to JsonPrimitive("1"))),
      JsonObject(sample + ("version" to JsonPrimitive(1.5))),
      JsonObject(sample + ("domain" to JsonPrimitive(1))),
      JsonObject(sample + ("fields" to JsonArray(emptyList()))),
      JsonObject(sample + ("open" to JsonNull)),
      JsonObject(sample + ("cards" to JsonArray(listOf(sample)))),
    ).forEach(::assertOnlyCardDisappears)
    val evidence = legacy.toString().dropLast(1)
    val raw = """{"text":"Resta leggibile","result":$evidence,"card":$sample,"card":$sample}}"""
    val escapedName = raw.replaceFirst("\"card\"", "\"\\u0063ard\"")
    val duplicates = listOf(raw, escapedName,
      """{"text":"Resta leggibile","result":$legacy,"result":$evidence,"card":$sample}}""")
    duplicates.forEach { assertFallback(it) }
  }

  private fun assertOnlyCardDisappears(card: JsonElement) {
    val wire = """{"text":"Resta leggibile","result":${JsonObject(legacy + ("card" to card))}}"""
    assertFallback(wire)
  }

  private fun assertFallback(wire: String) {
    val done = BridgeProtocol.resultOf(BridgeProtocol.parse(wire)) as RemoteResult.Done
    assertEquals("Resta leggibile", done.text)
    assertEquals(legacyResult, done.result)
  }
}

private fun objectOf(raw: String): JsonObject = Json.parseToJsonElement(raw) as JsonObject

private fun card(domain: String, view: String, fields: String): ToolCard = ToolCard(domain, view, 1, objectOf(fields))
private fun ToolCard.change(name: String, value: JsonElement): ToolCard = copy(fields = JsonObject(fields + (name to value)))

private val weather = card("weather", "day", """{"place":"Firenze","date":"2026-12-10","condition":"Nuvoloso"}""")
private val places = card("places", "place", """{"name":"Firenze","latitude":43.77,"longitude":11.25}""")
private val departure = objectOf("""{"line":"6","destination":"Centro","minutes":3,"source":"live"}""")
private val bus = card("bus", "departures", """{"stopName":"Stazione","departures":[$departure]}""")

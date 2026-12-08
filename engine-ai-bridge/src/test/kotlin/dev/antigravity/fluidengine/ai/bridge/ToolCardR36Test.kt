package dev.antigravity.fluidengine.ai.bridge

import dev.antigravity.fluidengine.ai.tools.ToolCard
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R36 · FW-05, FW-06, MG-09 · Le schede nuove e le loro aperture: l'indirizzo canonico F8.12 di FluidWeather
 * (`fluidweather://open/<id>[?placeId=<Long>]`) per tutte le viste meteo (`weather/…`), le viste `weather/window` (la finestra
 * per un'attivita', i «Momenti»), `weather/trip` (le tappe di un viaggio) e `weather/nowcast` (la pioggia minuto per
 * minuto), e `gallery/media` di MyCloud Gallery con `mycloudgallery://media/<id>`. Ogni scheda passa anche dal codec del
 * ponte: una fuori regola sparisce e resta il resto del risultato.
 */
class ToolCardR36Test {

  // ── FW-05 · l'apertura delle schede meteo ──────────────────────────────────────────────────────────────

  @Test fun everyWeatherViewAcceptsTheCanonicalFluidWeatherAddress() {
    for (card in weatherCards) {
      for (id in weatherPages) {
        assertAccepted(card.copy(open = "fluidweather://open/$id"))
        assertAccepted(card.copy(open = "fluidweather://open/$id?placeId=42"))
      }
      assertAccepted(card.copy(open = "fluidweather://open/home?placeId=1"))
      assertAccepted(card.copy(open = "fluidweather://open/radar?placeId=9223372036854775807"))
    }
  }

  @Test fun weatherAddressesOutsideTheCanonicalFormAreRejected() {
    val bad = listOf(
      // schema, host, forma dell'autorita'
      "https://open/home", "http://open/home", "intent://open/home", "content://open/home", "fluidtransit://stop/ab",
      "FLUIDWEATHER://open/home", "Fluidweather://open/home", "fluidweather://OPEN/home", "fluidweather://other/home",
      "fluidweather:/open/home", "fluidweather:open/home", "fluidweather:///open/home", "fluidweather://open",
      "fluidweather://user@open/home", "fluidweather://open@evil/home", "fluidweather://open:80/home",
      "fluidweather://open:/home",
      // percorso
      "fluidweather://open/", "fluidweather://open//home", "fluidweather://open/home/", "fluidweather://open/home/details",
      "fluidweather://open/Home", "fluidweather://open/HOME", "fluidweather://open/unknown", "fluidweather://open/air_quality",
      "fluidweather://open/settings-ai-x", "fluidweather://open/settings-", "fluidweather://open/../home",
      "fluidweather://open/./home", "fluidweather://open/home/..", "fluidweather://open/%68ome", "fluidweather://open/home%2F..",
      "fluidweather://open/%2e%2e/home", "fluidweather://open/home\\..", "fluidweather://open/home;x=1",
      // interrogazione e frammento
      "fluidweather://open/home?", "fluidweather://open/home?placeId=", "fluidweather://open/home?placeId=0",
      "fluidweather://open/home?placeId=-1", "fluidweather://open/home?placeId=+1", "fluidweather://open/home?placeId=01",
      "fluidweather://open/home?placeId=1.0", "fluidweather://open/home?placeId=1e3", "fluidweather://open/home?placeId=%31",
      "fluidweather://open/home?placeId=9223372036854775808", "fluidweather://open/home?placeId=99999999999999999999",
      "fluidweather://open/home?placeid=1", "fluidweather://open/home?place=1", "fluidweather://open/home?x=1",
      "fluidweather://open/home?placeId=1&x=2", "fluidweather://open/home?x=2&placeId=1",
      "fluidweather://open/home?placeId=1&placeId=2", "fluidweather://open/home?placeId=1?placeId=2",
      "fluidweather://open/home#radar", "fluidweather://open/home?placeId=1#x", "fluidweather://open/home#",
      // spazi e controlli
      " fluidweather://open/home", "fluidweather://open/home ", "fluidweather://open/home\n", "fluidweather://open/ho me",
      "fluidweather://open/home\u0000",
    )
    for (card in weatherCards) {
      bad.forEach { address -> assertRejected(address, card.copy(open = address)) }
    }
  }

  @Test fun eachAddressBelongsOnlyToItsViews() {
    assertRejected("weather on bus", bus.copy(open = "fluidweather://open/home"))
    assertRejected("weather on gallery", media.copy(open = "fluidweather://open/home"))
    assertRejected("gallery on weather", weatherDay.copy(open = "mycloudgallery://media/42"))
    assertRejected("bus on weather", weatherDay.copy(open = "fluidtransit://stop/ab"))
    assertRejected("gallery on bus", bus.copy(open = "mycloudgallery://media/42"))
    assertRejected("weather on places", card("places", "place", """{"name":"Firenze","latitude":43.77,"longitude":11.25}""")
      .copy(open = "fluidweather://open/home"))
    assertAccepted(bus.copy(open = "fluidtransit://stop/ab"))
  }

  // ── FW-06 · le tre viste meteo nuove ───────────────────────────────────────────────────────────────────

  @Test fun windowCarriesTheActivityAndItsSpan() {
    assertAccepted(window)
    assertAccepted(window.minimal("place", "activity", "date", "from", "to"))
    assertRequired(window, "place", "activity", "date", "from", "to")
    assertRejected("to before from", window.change("from", "\"18:00\"").change("to", "\"17:00\""))
    assertRejected("empty span", window.change("from", "\"17:00\"").change("to", "\"17:00\""))
    // Una finestra che passa la mezzanotte dice il giorno in cui finisce.
    assertAccepted(window.change("from", "\"22:30\"").change("to", "\"01:00\"").change("endDate", "\"2026-12-11\""))
    assertRejected("endDate before date", window.change("endDate", "\"2026-12-09\""))
    assertRejected("bad code", window.change("conditionCode", "\"sunny\""))
    assertRejected("activity too long", window.change("activity", JsonPrimitive("a".repeat(81))))
    assertAccepted(window.change("activity", JsonPrimitive("a".repeat(80))))
    assertRejected("bad time", window.change("from", "\"7:00\""))
    assertRejected("rain", window.change("rainProbability", "101"))
    assertRejected("unknown field", window.change("score", "9"))
  }

  @Test fun tripCarriesLegsWithTimeAndCondition() {
    assertAccepted(trip)
    assertAccepted(trip.minimal("legs"))
    assertRequired(trip, "legs")
    val leg = (trip.fields.getValue("legs") as JsonArray).first() as JsonObject
    listOf("place", "time", "conditionCode").forEach { key ->
      assertRejected("leg.$key", trip.withLegs(listOf(JsonObject(leg - key), leg)))
      assertRejected("leg.$key null", trip.withLegs(listOf(JsonObject(leg + (key to JsonNull)), leg)))
    }
    assertRejected("one leg", trip.withLegs(listOf(leg)))
    assertAccepted(trip.withLegs(List(12) { leg }))
    assertRejected("thirteen legs", trip.withLegs(List(13) { leg }))
    assertRejected("leg time", trip.withLegs(listOf(JsonObject(leg + ("time" to JsonPrimitive("25:00"))), leg)))
    assertRejected("leg temperature", trip.withLegs(listOf(JsonObject(leg + ("temperatureC" to JsonPrimitive(71))), leg)))
    assertRejected("leg extra", trip.withLegs(listOf(JsonObject(leg + ("road" to JsonPrimitive("A1"))), leg)))
  }

  @Test fun nowcastCarriesMinuteByMinuteRain() {
    assertAccepted(nowcast)
    assertAccepted(nowcast.minimal("place", "from", "stepMinutes", "rainMmH"))
    assertRequired(nowcast, "place", "from", "stepMinutes", "rainMmH")
    assertAccepted(nowcast.change("rainMmH", JsonArray(List(180) { JsonPrimitive(0) }).toString()))
    assertRejected("one value", nowcast.change("rainMmH", "[0.4]"))
    assertRejected("181 values", nowcast.change("rainMmH", JsonArray(List(181) { JsonPrimitive(0) }).toString()))
    assertRejected("over three hours", nowcast.change("stepMinutes", "5").change("rainMmH", JsonArray(List(38) { JsonPrimitive(0) }).toString()))
    assertAccepted(nowcast.change("stepMinutes", "5").change("rainMmH", JsonArray(List(37) { JsonPrimitive(0) }).toString()))
    assertRejected("negative rain", nowcast.change("rainMmH", "[0, -0.1]"))
    assertRejected("absurd rain", nowcast.change("rainMmH", "[0, 501]"))
    assertRejected("string rain", nowcast.change("rainMmH", "[0, \"1\"]"))
    assertRejected("step zero", nowcast.change("stepMinutes", "0"))
    assertRejected("step 16", nowcast.change("stepMinutes", "16"))
    assertRejected("step decimal", nowcast.change("stepMinutes", "1.5"))
  }

  // ── MG-09 · la foto di MyCloud Gallery ─────────────────────────────────────────────────────────────────

  @Test fun galleryMediaCarriesThePreviewAndASafeOpen() {
    assertAccepted(media)
    assertAccepted(media.minimal("name", "kind"))
    assertRequired(media, "name", "kind")
    assertAccepted(media.change("kind", "\"video\"").change("durationMs", "12000"))
    assertRejected("duration of a photo", media.change("durationMs", "12000"))
    assertRejected("kind", media.change("kind", "\"document\""))
    assertRejected("width", media.change("width", "0"))
    assertRejected("takenAt without offset", media.change("takenAt", "\"2026-12-08T09:00\""))
    assertRejected("favorite", media.change("favorite", "\"yes\""))
    assertRejected("remote preview", media.change("thumbnailUrl", "\"https://example.test/a.jpg\""))
    listOf("42", "a1B2-c_3", "IMG_2041.jpg", "0f3c9a.v2", "a".repeat(128)).forEach { id ->
      assertAccepted(media.copy(open = "mycloudgallery://media/$id"))
    }
    listOf(
      "mycloudgallery://media/", "mycloudgallery://media/.", "mycloudgallery://media/..", "mycloudgallery://media/../secret",
      "mycloudgallery://media/a/../b", "mycloudgallery://media/a/b", "mycloudgallery://media/a/", "mycloudgallery://media//a",
      "mycloudgallery://media/a%2Fb", "mycloudgallery://media/%2e%2e", "mycloudgallery://media/%41", "mycloudgallery://media/a b",
      "mycloudgallery://media/a+b", "mycloudgallery://media/a..b", "mycloudgallery://media/.hidden", "mycloudgallery://media/a.",
      "mycloudgallery://media/a\\b", "mycloudgallery://media/à", "mycloudgallery://media/a?x=1", "mycloudgallery://media/a#f",
      "mycloudgallery://media/a?", "mycloudgallery://user@media/a", "mycloudgallery://media:1/a", "mycloudgallery://album/a",
      "mycloudgallery:/media/a", "MYCLOUDGALLERY://media/a", "mycloudgallery://MEDIA/a", "https://media/a",
      "content://media/a", "mycloudgallery://media/" + "a".repeat(129), " mycloudgallery://media/a",
      "mycloudgallery://media/a\n", "mycloudgallery://media/a;b",
    ).forEach { address -> assertRejected(address, media.copy(open = address)) }
  }

  @Test fun newViewsTravelOnTheWireWithTheirAddress() {
    listOf(
      window.copy(open = "fluidweather://open/details?placeId=7"), trip.copy(open = "fluidweather://open/hourly"),
      nowcast.copy(open = "fluidweather://open/nowcast?placeId=7"), media.copy(open = "mycloudgallery://media/42"),
    ).forEach(::assertAccepted)
  }
}

private val weatherPages = listOf(
  "home", "nowcast", "hourly", "daily", "precipitation", "pressure", "air-quality", "sun", "moon", "details", "radar",
  "benchmark", "report", "settings", "settings-ai", "settings-engine",
)

private fun objectOf(raw: String): JsonObject = Json.parseToJsonElement(raw) as JsonObject

private fun card(domain: String, view: String, fields: String): ToolCard = ToolCard(domain, view, 1, objectOf(fields))

private fun ToolCard.change(name: String, json: String): ToolCard = change(name, Json.parseToJsonElement(json))

private fun ToolCard.change(name: String, value: JsonElement): ToolCard = copy(fields = JsonObject(fields + (name to value)))

private fun ToolCard.minimal(vararg keep: String): ToolCard = copy(fields = JsonObject(fields.filterKeys { it in keep }))

private fun ToolCard.withLegs(legs: List<JsonObject>): ToolCard = copy(fields = JsonObject(fields + ("legs" to JsonArray(legs))))

private val weatherDay = card("weather", "day", """{"place":"Firenze","date":"2026-12-10","condition":"Nuvoloso"}""")

private val window = card("weather", "window", """
  {"place":"Firenze","activity":"Corsa","date":"2026-12-10","from":"16:00","to":"17:30","condition":"Sereno",
    "conditionCode":"clear","temperatureC":9.5,"rainProbability":5,"note":"Poco vento"}
""")

private val trip = card("weather", "trip", """
  {"title":"Firenze - Bologna","date":"2026-12-10","legs":[
    {"place":"Firenze","time":"08:00","conditionCode":"cloudy","condition":"Nuvoloso","temperatureC":6,"rainProbability":20},
    {"place":"Barberino","time":"08:40","conditionCode":"fog"},
    {"place":"Bologna","time":"09:30","conditionCode":"rain","temperatureC":4.5}
  ]}
""")

private val nowcast = card("weather", "nowcast", """
  {"place":"Firenze","from":"10:05","stepMinutes":1,"rainMmH":[0,0,0.2,0.8,1.5,0.4],"summary":"Pioggia fra due minuti"}
""")

private val media = card("gallery", "media", """
  {"name":"IMG_2041.jpg","kind":"photo","takenAt":"2026-08-14T18:22:05+02:00","width":4032,"height":3024,
    "place":"Lucca","album":"Estate","favorite":true,"sizeBytes":3145728}
""")

private val bus = card("bus", "departures", """{"stopName":"Stazione","departures":[{"line":"6","destination":"Centro","minutes":3}]}""")

private val weatherCards = listOf(
  weatherDay,
  card("weather", "week", """{"place":"Firenze","days":[
    {"date":"2026-12-08","condition":"Pioggia","conditionCode":"rain","minC":5,"maxC":9},
    {"date":"2026-12-09","condition":"Nuvoloso","conditionCode":"cloudy","minC":4,"maxC":11}]}"""),
  card("weather", "now", """{"place":"Firenze","condition":"Sereno","conditionCode":"clear","temperatureC":12,"observedAt":"10:05"}"""),
  card("weather", "hours", """{"place":"Firenze","hours":[
    {"time":"08:00","conditionCode":"fog","temperatureC":2},{"time":"09:00","conditionCode":"sleet","temperatureC":3.5}]}"""),
  card("weather", "alert", """{"place":"Firenze","event":"Piogge intense","severity":"severe","source":"Meteoalarm"}"""),
  window, trip, nowcast,
)

private fun assertRequired(card: ToolCard, vararg keys: String) {
  keys.forEach { key ->
    assertRejected("$key is required", card.copy(fields = JsonObject(card.fields - key)))
    assertRejected("$key cannot be null", card.change(key, JsonNull))
  }
}

private fun assertAccepted(card: ToolCard) {
  assertTrue(card.toString(), card.validate())
  assertEquals(card, card.validated())
  val result = ToolResultDetails(ToolOutcome.COMPLETED, card = card)
  assertEquals(result, TypedResultCodec.decode(Json.parseToJsonElement(TypedResultCodec.encode(result).toString()) as JsonObject))
}

private fun assertRejected(what: String, card: ToolCard) {
  assertFalse("$what: $card", card.validate())
  assertEquals(null, card.validated())
  val result = ToolResultDetails(ToolOutcome.COMPLETED)
  val legacy = TypedResultCodec.encode(result)
  assertEquals(legacy, TypedResultCodec.encode(result.copy(card = card)))
  val wire = buildMap<String, JsonElement> {
    put("domain", JsonPrimitive(card.domain))
    put("view", JsonPrimitive(card.view))
    put("version", JsonPrimitive(card.version))
    put("fields", card.fields)
    card.open?.let { put("open", JsonPrimitive(it)) }
  }
  assertEquals(result, TypedResultCodec.decode(JsonObject(legacy + ("card" to JsonObject(wire)))))
}

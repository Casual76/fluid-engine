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
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class ToolCardFollowupRoundTripTest(private val example: CardExample) {
  @Test fun writesAndReadsEachNewView() {
    val result = ToolResultDetails(ToolOutcome.COMPLETED, card = example.card)
    assertTrue(example.card.validate())
    val wire = TypedResultCodec.encode(result).toString()
    assertEquals(result, TypedResultCodec.decode(jsonObject(wire)))
  }

  @Test fun everyRequiredFieldIsNeeded() {
    example.required.forEach { path ->
      assertRejected(path, example.card.change(path, null))
      assertRejected(path, example.card.change(path, JsonNull))
    }
  }

  @Test fun wrongFixedValuesOrFieldTypesAreRejected() {
    example.wrong.forEach { (path, replacement) ->
      assertRejected(path, example.card.change(path, Json.parseToJsonElement(replacement)))
    }
    assertRejected("domain/view", example.card.copy(view = "unlisted"))
    assertRejected("version", example.card.copy(version = 3))
  }

  companion object {
    @JvmStatic
    @Parameterized.Parameters(name = "{0}")
    fun views(): List<CardExample> = listOf(
      example("weather/week", """
        {"place":"Firenze","days":[
          {"date":"2026-12-08","condition":"Pioggia","conditionCode":"rain","minC":5,"maxC":9,"rainProbability":55},
          {"date":"2026-12-09","condition":"Nuvoloso","conditionCode":"cloudy","minC":4,"maxC":11}
        ]}
      """, listOf("place", "days", "days.date", "days.condition", "days.conditionCode", "days.minC", "days.maxC"),
        "days.conditionCode" to "\"raining\"", "days.minC" to "10", "days.date" to "\"2026-02-29\"",
        "days.rainProbability" to "101"),
      example("weather/now", """
        {"place":"Firenze","condition":"Sereno","conditionCode":"clear","temperatureC":12,"observedAt":"10:05",
          "feelsLikeC":11.5,"rainProbability":0}
      """, listOf("place", "condition", "conditionCode", "temperatureC", "observedAt"),
        "conditionCode" to "\"CLEAR\"", "temperatureC" to "71", "observedAt" to "\"25:00\""),
      example("weather/hours", """
        {"place":"Firenze","hours":[
          {"time":"08:00","conditionCode":"fog","temperatureC":2,"rainProbability":0},
          {"time":"09:00","conditionCode":"sleet","temperatureC":3.5}
        ]}
      """, listOf("place", "hours", "hours.time", "hours.conditionCode", "hours.temperatureC"),
        "hours.conditionCode" to "\"broken\"", "hours.time" to "\"8:00\"", "hours.temperatureC" to "\"2\""),
      example("weather/alert", """
        {"place":"Firenze","event":"Piogge intense","severity":"severe","source":"Meteoalarm",
          "from":"2026-12-08T09:00:00+01:00","to":"2026-12-08T20:00Z","area":"Centro"}
      """, listOf("place", "event", "severity", "source"),
        "severity" to "\"red\"", "from" to "\"2026-12-08T09:00\"", "to" to "\"2026-02-29T20:00Z\""),
      example("school/average", """{"subject":"Storia","average":7.25,"period":"Primo periodo","gradesCount":4}""",
        listOf("subject", "average"), "average" to "10.1", "gradesCount" to "20001", "period" to "1"),
      example("school/agenda", """
        {"date":"2026-12-08","items":[{"title":"Verifica","kind":"test","subject":"Storia","time":"09:10"}]}
      """, listOf("date", "items", "items.title", "items.kind"),
        "items.kind" to "\"assessment\"", "items.time" to "\"09:75\""),
      example("school/notice", """{"title":"Incontro","date":"2026-12-08","sender":"Segreteria","hasAttachment":true,"read":false}""",
        listOf("title", "date"), "hasAttachment" to "\"true\"", "read" to "1", "date" to "\"2026-02-30\""),
      example("calendar/day", """
        {"date":"2026-12-08","events":[{"title":"Visita","time":"10:10","endTime":"10:40","place":"Centro"}]}
      """, listOf("date", "events", "events.title"), "events.endTime" to "\"24:00\"", "events.title" to "2"),
      example("clock/timer", """{"durationSeconds":600,"label":"Pasta"}""",
        listOf("durationSeconds"), "durationSeconds" to "0", "durationSeconds" to "86401", "durationSeconds" to "1.5"),
      example("music/queue", """
        {"nowPlaying":{"name":"A","artists":["Ada"],"album":"Concerto","durationMs":221000},
          "next":[{"name":"B","artists":["Sandro","Ada"]}]}
      """, listOf("nowPlaying", "nowPlaying.name", "nowPlaying.artists", "next", "next.name", "next.artists"),
        "nowPlaying.durationMs" to "0", "next.artists" to "[]", "next.name" to "true"),
      example("music/playlist", """{"name":"Concerto","trackCount":24,"owner":"Ada"}""",
        listOf("name", "trackCount"), "trackCount" to "-1", "trackCount" to "2147483648", "owner" to "true"),
    )
  }
}

class ToolCardFollowupValidationTest {
  @Test fun earlierCardsStillWorkWithOrWithoutTheNewOptionalFields() {
    val pairs = listOf(
      fixture("weather/day", """{"place":"Firenze","date":"2026-12-08","condition":"Nuvoloso"}""") to
        mapOf("conditionCode" to "\"cloudy\""),
      fixture("school/grade", """{"subject":"Storia","date":"2026-12-08","valueLabel":"7"}""") to
        mapOf("kind" to "\"written\"", "countsInAverage" to "true"),
      fixture("bus/departures", """{"stopName":"Stazione","departures":[{"line":"6","destination":"Centro","minutes":3}]}""") to
        mapOf("departures.lineColor" to "\"#1a2B3c\"", "departures.delayMinutes" to "-2"),
      fixture("calendar/event", """{"title":"Viaggio","date":"2026-12-08"}""") to
        mapOf("endDate" to "\"2026-12-09\"", "endTime" to "\"00:20\""),
      fixture("clock/alarm", """{"date":"2026-12-08","time":"07:00"}""") to
        mapOf("repeatDays" to """["monday","friday"]"""),
      fixture("store/app", """{"name":"Meteo","packageName":"dev.example.weather","version":"2.4","state":"Download"}""") to
        mapOf("status" to "\"downloading\"", "progress" to "42.5"),
    )
    pairs.forEach { (base, fields) ->
      assertRoundTrip(base)
      assertRoundTrip(fields.entries.fold(base) { card, (path, value) ->
        card.change(path, Json.parseToJsonElement(value))
      })
    }
  }

  @Test fun existingViewsRejectBadValuesInTheNewFields() {
    val fixtures = listOf(
      fixture("weather/day", """{"place":"Firenze","date":"2026-12-08","condition":"Nuvoloso"}""") to
        listOf("conditionCode" to "\"overcast\""),
      fixture("school/grade", """{"subject":"Storia","date":"2026-12-08","valueLabel":"7"}""") to
        listOf("kind" to "\"verifica\"", "countsInAverage" to "\"yes\""),
      fixture("bus/departures", """{"stopName":"Stazione","departures":[{"line":"6","destination":"Centro","minutes":3}]}""") to
        listOf("departures.lineColor" to "\"#abc\"", "departures.lineColor" to "\"#FF00AA00\"", "departures.delayMinutes" to "1441"),
      fixture("calendar/event", """{"title":"Visita","date":"2026-12-08"}""") to
        listOf("endTime" to "\"10:90\"", "endDate" to "\"09-12-2026\""),
      fixture("clock/alarm", """{"date":"2026-12-08","time":"07:00"}""") to
        listOf("repeatDays" to "[]", "repeatDays" to """["someday"]""", "repeatDays" to """["monday","monday"]"""),
      fixture("store/app", """{"name":"Meteo","packageName":"dev.example.weather","version":"2.4"}""") to
        listOf("status" to "\"updated\"", "progress" to "100.1"),
    )
    fixtures.forEach { (base, wrong) ->
      wrong.forEach { (path, value) -> assertRejected(path, base.change(path, Json.parseToJsonElement(value))) }
    }
  }

  @Test fun collectionLimitsAcceptOnlyTheRangeForEachView() {
    val cases = listOf(
      collection("weather/week", """{"place":"Firenze"}""", "days",
        """{"date":"2026-12-08","condition":"Pioggia","conditionCode":"rain","minC":5,"maxC":9}""", 2..10),
      collection("weather/hours", """{"place":"Firenze"}""", "hours",
        """{"time":"10:00","conditionCode":"rain","temperatureC":12}""", 2..24),
      collection("school/agenda", """{"date":"2026-12-08"}""", "items", """{"title":"Compito","kind":"homework"}""", 1..12),
      collection("calendar/day", """{"date":"2026-12-08"}""", "events", """{"title":"Visita"}""", 0..12),
      collection("music/queue", """{"nowPlaying":{"name":"A","artists":["Ada"]}}""", "next", """{"name":"B","artists":["Sandro"]}""", 0..8),
    )
    for ((card, field, row, count) in cases) {
      assertRoundTrip(card.change(field, JsonArray(List(count.first) { row })))
      assertRoundTrip(card.change(field, JsonArray(List(count.last) { row })))
      if (count.first > 0) assertRejected(field, card.change(field, JsonArray(List(count.first - 1) { row })))
      assertRejected(field, card.change(field, JsonArray(List(count.last + 1) { row })))
    }
  }

  @Test fun unverifiedInputsCannotBecomeCardsOrArtworkReferences() {
    val timetable = fixture("school/timetable", """{"date":"2026-12-08","lessons":[{"hour":1,"subject":"Storia"}]}""")
    assertRejected("timetable", timetable)
    val remoteArt = fixture("music/track", """{"name":"A","artists":["Ada"],"artworkPart":"https://example.test/a.jpg"}""")
    assertRejected("artworkPart", remoteArt)
    val timer = fixture("clock/timer", """{"durationSeconds":600,"endsAt":"12:30"}""")
    assertRejected("endsAt", timer)
  }
}

data class CardExample(val card: ToolCard, val required: List<String>, val wrong: List<Pair<String, String>>) {
  override fun toString(): String = "${card.domain}/${card.view}"
}

private data class CollectionExample(val card: ToolCard, val field: String, val row: JsonObject, val count: IntRange)

private fun collection(view: String, fields: String, field: String, row: String, count: IntRange): CollectionExample =
  CollectionExample(fixture(view, fields), field, jsonObject(row), count)

private fun example(view: String, fields: String, required: List<String>, vararg wrong: Pair<String, String>): CardExample =
  CardExample(fixture(view, fields), required, wrong.toList())

private fun fixture(view: String, fields: String): ToolCard =
  ToolCard(view.substringBefore('/'), view.substringAfter('/'), 1, jsonObject(fields))

private fun jsonObject(json: String): JsonObject = Json.parseToJsonElement(json) as JsonObject

private fun ToolCard.change(path: String, value: JsonElement?): ToolCard = copy(fields = fields.change(path, value))

private fun JsonObject.change(path: String, value: JsonElement?): JsonObject {
  val key = path.substringBefore('.')
  val rest = path.substringAfter('.', "")
  if (rest.isEmpty()) return JsonObject(if (value == null) this - key else this + (key to value))
  val changed = when (val item = getValue(key)) {
    is JsonObject -> item.change(rest, value)
    is JsonArray -> JsonArray(listOf((item.first() as JsonObject).change(rest, value)) + item.drop(1))
    else -> error("Field $key cannot contain $rest")
  }
  return JsonObject(this + (key to changed))
}

private fun assertRoundTrip(card: ToolCard) {
  assertTrue(card.toString(), card.validate())
  val result = ToolResultDetails(ToolOutcome.COMPLETED, card = card)
  assertEquals(result, TypedResultCodec.decode(TypedResultCodec.encode(result)))
}

private fun assertRejected(field: String, card: ToolCard) {
  assertFalse("$field in $card", card.validate())
  val result = ToolResultDetails(ToolOutcome.COMPLETED)
  val legacy = TypedResultCodec.encode(result)
  assertEquals(legacy, TypedResultCodec.encode(result.copy(card = card)))
  val invalid = JsonObject(mapOf(
    "domain" to JsonPrimitive(card.domain), "view" to JsonPrimitive(card.view),
    "version" to JsonPrimitive(card.version), "fields" to card.fields,
  ))
  assertEquals(result, TypedResultCodec.decode(JsonObject(legacy + ("card" to invalid))))
}

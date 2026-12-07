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

class ToolCardTimetableArtworkTest {
  private val firstLesson = objectOf("""{"time":"08:45","subject":"Storia","teacher":"Rossi","room":"Aula 2","planned":false}""")
  private val secondLesson = objectOf("""{"time":"10:05","subject":"Matematica","planned":true}""")
  private val track = ToolCard("music", "track", 1, objectOf("""{"name":"Brano","artists":["Ada"],"durationMs":221000}"""))

  @Test fun timetableWithNoLessonNumberRoundTripsInStartTimeOrder() {
    val card = timetable(firstLesson, secondLesson)
    assertTrue(card.validate())
    assertEquals(card, card.validated())
    assertEquals(result(card), TypedResultCodec.decode(TypedResultCodec.encode(result(card))))
  }

  @Test fun onlyStartTimeDeterminesTimetableOrder() {
    val firstWithNumber = JsonObject(firstLesson + ("hour" to JsonPrimitive(12)))
    val secondWithNumber = JsonObject(secondLesson + ("hour" to JsonPrimitive(1)))
    val card = timetable(firstWithNumber, secondWithNumber)
    assertTrue(card.validate())
    assertTrue(timetable(firstLesson, JsonObject(secondLesson + ("time" to JsonPrimitive("08:45")))).validate())
    assertRejected(timetable(secondLesson, firstLesson))
  }

  @Test fun timetableRequiresAnActualStartTimeAndKnownOptionalTypes() {
    val invalid = listOf(
      JsonObject(firstLesson - "time"),
      JsonObject(firstLesson - "subject"),
      JsonObject(firstLesson + ("time" to JsonPrimitive("24:00"))),
      JsonObject(firstLesson + ("time" to JsonPrimitive("8:45"))),
      JsonObject(firstLesson + ("time" to JsonPrimitive("08:45:00"))),
      JsonObject(firstLesson + ("hour" to JsonPrimitive(0))),
      JsonObject(firstLesson + ("hour" to JsonPrimitive(13))),
      JsonObject(firstLesson + ("planned" to JsonPrimitive("false"))),
    )
    invalid.forEach { assertRejected(timetable(it, secondLesson)) }
    assertRejected(timetable())
    assertRejected(timetable(*Array(11) { firstLesson }))
    assertRejected(timetable(firstLesson).copy(fields = JsonObject(timetable(firstLesson).fields - "date")))
  }

  @Test fun onlyNamedHttpsHostsKeepArtworkOnSendAndReceive() {
    listOf(
      "https://i.scdn.co/image/sample",
      "https://mosaic.scdn.co/640/sample",
      "https://I.SCDN.CO:443/image/sample",
    ).forEach { url ->
      val card = track.withArtwork(JsonPrimitive(url))
      assertTrue(url, card.validate())
      assertEquals(card, card.validated())
      val details = result(card)
      assertEquals(details, TypedResultCodec.decode(TypedResultCodec.encode(details)))
      assertEquals(result(card), decodeRaw(track, card))
      assertFalse(card.copy(open = url).validate())
    }
  }

  @Test fun badArtworkDisappearsWhileTheTrackAndItsEvidenceSurvive() {
    val bad = listOf(
      "http://i.scdn.co/image/sample",
      "https://example.test/image/sample",
      "https://i.scdn.co.example.test/image/sample",
      "https://i.scdn.co@example.test/image/sample",
      "https://user@i.scdn.co/image/sample",
      "https://i.scdn.co:444/image/sample",
      "//i.scdn.co/image/sample",
      "https://i.scdn.co./image/sample",
      "https://i.scdn.co/image/with space",
      "https://i.scdn.co/image/" + "a".repeat(2_048),
    ).map(::JsonPrimitive) + listOf(JsonNull, JsonArray(emptyList()))
    bad.forEach { artwork ->
      val raw = track.withArtwork(artwork)
      assertFalse(artwork.toString(), raw.validate())
      assertEquals(track, raw.validated())
      assertEquals(artwork, raw.fields["artworkUrl"])
      assertEquals(TypedResultCodec.encode(result(track)), TypedResultCodec.encode(result(raw)))
      assertEquals(result(track), decodeRaw(track, raw))
    }
  }

  @Test fun currentTrackKeepsOnlyAllowedArtworkInsideQueue() {
    val queue = ToolCard("music", "queue", 1, JsonObject(mapOf(
      "nowPlaying" to track.fields, "next" to JsonArray(emptyList()),
    )))
    val raw = queue.copy(fields = JsonObject(queue.fields + ("nowPlaying" to
      track.withArtwork(JsonPrimitive("http://i.scdn.co/image/sample")).fields)))
    assertFalse(raw.validate())
    assertEquals(queue, raw.validated())
    assertEquals(result(queue), decodeRaw(queue, raw))
    assertEquals(TypedResultCodec.encode(result(queue)), TypedResultCodec.encode(result(raw)))

    val allowed = queue.copy(fields = JsonObject(queue.fields + ("nowPlaying" to
      track.withArtwork(JsonPrimitive("https://mosaic.scdn.co/640/sample")).fields)))
    assertTrue(allowed.validate())
    assertEquals(result(allowed), decodeRaw(queue, allowed))
    assertEquals(result(allowed), TypedResultCodec.decode(TypedResultCodec.encode(result(allowed))))
  }

  @Test fun cleaningArtworkCannotRescueAnInvalidTrack() {
    val incomplete = track.withArtwork(JsonPrimitive("http://i.scdn.co/image/sample"))
    assertRejected(incomplete.copy(fields = JsonObject(incomplete.fields - "name")), track)
  }

  private fun timetable(vararg lessons: JsonObject): ToolCard =
    ToolCard("school", "timetable", 1, JsonObject(mapOf(
      "date" to JsonPrimitive("2026-12-10"), "lessons" to JsonArray(lessons.toList()),
    )))

  private fun assertRejected(card: ToolCard, schemaSample: ToolCard = timetable(firstLesson)) {
    assertFalse(card.toString(), card.validate())
    assertNull(card.validated())
    assertEquals(result(null), TypedResultCodec.decode(TypedResultCodec.encode(result(card))))
    assertEquals(result(null), decodeRaw(schemaSample, card))
  }

  private fun decodeRaw(schemaSample: ToolCard, incoming: ToolCard): ToolResultDetails? {
    val valid = TypedResultCodec.encode(result(schemaSample))
    val metadata = valid.getValue("card") as JsonObject
    val card = JsonObject(metadata + ("fields" to incoming.fields))
    val envelope = """{"text":"Risultato disponibile","result":${JsonObject(valid + ("card" to card))}}"""
    val done = BridgeProtocol.resultOf(BridgeProtocol.parse(envelope)) as RemoteResult.Done
    assertEquals("Risultato disponibile", done.text)
    return done.result
  }

  private fun result(card: ToolCard?): ToolResultDetails =
    ToolResultDetails(ToolOutcome.COMPLETED, data = objectOf("""{"count":3}"""), card = card)

  private fun ToolCard.withArtwork(value: JsonElement): ToolCard =
    copy(fields = JsonObject(fields + ("artworkUrl" to value)))

  private fun objectOf(raw: String): JsonObject = Json.parseToJsonElement(raw) as JsonObject
}

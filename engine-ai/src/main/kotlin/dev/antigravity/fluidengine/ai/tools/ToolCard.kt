package dev.antigravity.fluidengine.ai.tools

import java.net.URI
import java.net.URISyntaxException
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * Una scheda proposta dallo strumento. La vista sceglie come leggere [fields], secondo [version].
 * [open] è l'indirizzo canonico F8.12 della pagina, se ammesso per questa vista.
 */
data class ToolCard(
  val domain: String,
  val view: String,
  val version: Int,
  val fields: JsonObject,
  val open: String? = null,
) {
  /** Controlla forma, limiti e destinazione prima di mostrare la scheda. */
  fun validate(): Boolean {
    if (version != 1) return false
    val key = domain to view
    if (cardFields[key]?.invoke(fields) != true) return false
    return open == null || (
      key == busDepartures && open.length <= 36 && transitStop.matches(open)
    )
  }

  /** Restituisce la scheda valida da mostrare, con l'eventuale copertina fuori regola omessa. */
  fun validated(): ToolCard? {
    val cleaned = when (domain to view) {
      musicTrack -> fields.withoutInvalidArtwork()
      musicQueue -> {
        val nowPlaying = fields["nowPlaying"] as? JsonObject
        val track = nowPlaying?.withoutInvalidArtwork()
        if (track != null && track !== nowPlaying) JsonObject(fields + ("nowPlaying" to track)) else fields
      }
      else -> fields
    }
    val card = if (cleaned === fields) this else copy(fields = cleaned)
    return card.takeIf(ToolCard::validate)
  }
}

private typealias FieldCheck = (JsonElement) -> Boolean

private val busDepartures = "bus" to "departures"
private val musicTrack = "music" to "track"
private val musicQueue = "music" to "queue"
private val artworkHosts = setOf("i.scdn.co", "mosaic.scdn.co")
private val transitStop = Regex("fluidtransit://stop/[0-9a-f]{1,16}")
private val datePattern = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
private val timePattern = Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]")
private val timestampPattern =
  Regex("""[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}(?::[0-9]{2}(?:\.[0-9]{1,9})?)?(?:Z|[+-][0-9]{2}:[0-9]{2})""")
private val rgbPattern = Regex("#[0-9a-fA-F]{6}")
private val packagePattern = Regex("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)+")
private val numberPattern = Regex("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?")
private val integerPattern = Regex("-?(?:0|[1-9][0-9]*)")

private val date: FieldCheck = { value ->
  val raw = value.text()
  if (raw?.length == 10 && datePattern.matches(raw)) {
    try {
      LocalDate.parse(raw).year >= 1
    } catch (_: DateTimeParseException) {
      false
    }
  } else {
    false
  }
}
private val time: FieldCheck = { value -> value.text()?.let { it.length == 5 && timePattern.matches(it) } == true }
private val timestamp: FieldCheck = { value ->
  val raw = value.text()
  raw != null && raw.length in 17..35 && timestampPattern.matches(raw) &&
    try {
      OffsetDateTime.parse(raw).year >= 1
    } catch (_: DateTimeParseException) {
      false
    }
}
private val boolean: FieldCheck = { value ->
  (value as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull != null
}
private val rgb: FieldCheck = { value -> value.text()?.let { it.length == 7 && rgbPattern.matches(it) } == true }
private val packageName: FieldCheck = { value ->
  value.text()?.let { it.length <= 255 && packagePattern.matches(it) } == true
}

private val place = text(120)
private val condition = text(80)
private val conditionCode = oneOf(
  "clear", "partly_cloudy", "cloudy", "fog", "drizzle", "rain", "heavy_rain", "snow", "sleet", "thunderstorm", "wind",
)
private val temperature = decimal(-100, 70)
private val rainProbability = integer(0L..100L)
private val subject = text(120)
private val gradeValue = decimal(0, 10)
private val trackName = text(160)
private val artists = items(1..8, text(120))
private val trackRequired = mapOf("name" to trackName, "artists" to artists)
private val artworkUrl: FieldCheck = { value ->
  val raw = value.text()
  raw != null && raw.length in 1..2_048 && allowedArtworkUrl(raw)
}
private val track = objectFields(
  required = trackRequired,
  optional = mapOf("album" to text(160), "durationMs" to integer(1L..86_400_000L), "artworkUrl" to artworkUrl),
)
private val weekday = oneOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
private val repeatDays: FieldCheck = { value ->
  value is JsonArray && value.size in 1..7 && value.all(weekday) && value.toSet().size == value.size
}

private val cardFields: Map<Pair<String, String>, FieldCheck> = mapOf(
  ("weather" to "day") to objectFields(
    required = mapOf("place" to place, "date" to date, "condition" to condition),
    optional = mapOf("conditionCode" to conditionCode, "minC" to temperature, "maxC" to temperature, "rainProbability" to rainProbability),
    consistent = ::orderedTemperatures,
  ),
  ("weather" to "week") to objectFields(
    required = mapOf("place" to place, "days" to items(2..10, objectFields(
      required = mapOf("date" to date, "condition" to condition, "conditionCode" to conditionCode, "minC" to temperature, "maxC" to temperature),
      optional = mapOf("rainProbability" to rainProbability),
      consistent = ::orderedTemperatures,
    ))),
  ),
  ("weather" to "now") to objectFields(
    required = mapOf("place" to place, "condition" to condition, "conditionCode" to conditionCode,
      "temperatureC" to temperature, "observedAt" to time),
    optional = mapOf("feelsLikeC" to temperature, "rainProbability" to rainProbability),
  ),
  ("weather" to "hours") to objectFields(
    required = mapOf("place" to place, "hours" to items(2..24, objectFields(
      required = mapOf("time" to time, "conditionCode" to conditionCode, "temperatureC" to temperature),
      optional = mapOf("rainProbability" to rainProbability),
    ))),
  ),
  ("weather" to "alert") to objectFields(
    required = mapOf("place" to place, "event" to text(160),
      "severity" to oneOf("minor", "moderate", "severe", "extreme"), "source" to text(120)),
    optional = mapOf("from" to timestamp, "to" to timestamp, "area" to text(160)),
  ),
  ("school" to "grade") to objectFields(
    required = mapOf("subject" to subject, "date" to date, "valueLabel" to text(24)),
    optional = mapOf("numericValue" to gradeValue, "description" to text(240),
      "kind" to oneOf("written", "oral", "practical", "other"), "countsInAverage" to boolean),
  ),
  ("school" to "average") to objectFields(
    required = mapOf("subject" to subject, "average" to gradeValue),
    optional = mapOf("period" to text(60), "gradesCount" to integer(0L..20_000L)),
  ),
  ("school" to "agenda") to objectFields(
    required = mapOf("date" to date, "items" to items(1..12, objectFields(
      required = mapOf("title" to text(160), "kind" to oneOf("homework", "test", "event", "other")),
      optional = mapOf("subject" to subject, "time" to time),
    ))),
  ),
  ("school" to "timetable") to objectFields(
    required = mapOf("date" to date, "lessons" to items(1..10, objectFields(
      required = mapOf("time" to time, "subject" to subject),
      optional = mapOf("teacher" to text(120), "room" to text(80), "planned" to boolean, "hour" to integer(1L..12L)),
    ))),
    consistent = { fields ->
      val lessons = fields.getValue("lessons") as JsonArray
      val times = lessons.map { ((it as JsonObject).getValue("time") as JsonPrimitive).content }
      times.zipWithNext().all { (first, next) -> first <= next }
    },
  ),
  ("school" to "notice") to objectFields(
    required = mapOf("title" to text(240), "date" to date),
    optional = mapOf("sender" to text(120), "hasAttachment" to boolean, "read" to boolean),
  ),
  busDepartures to objectFields(
    required = mapOf("stopName" to text(120), "departures" to items(1..8, objectFields(
      required = mapOf("line" to text(24), "destination" to text(120), "minutes" to integer(0L..180L)),
      optional = mapOf("source" to oneOf("live", "estimated", "scheduled"),
        "lineColor" to rgb, "delayMinutes" to integer(-1_440L..1_440L)),
    ))),
  ),
  ("calendar" to "event") to objectFields(
    required = mapOf("title" to text(160), "date" to date),
    optional = mapOf("time" to time, "endTime" to time, "endDate" to date, "place" to text(160), "id" to text(120)),
  ),
  ("calendar" to "day") to objectFields(
    required = mapOf("date" to date, "events" to items(0..12, objectFields(
      required = mapOf("title" to text(160)),
      optional = mapOf("time" to time, "endTime" to time, "place" to text(160)),
    ))),
  ),
  ("clock" to "alarm") to objectFields(
    required = mapOf("date" to date, "time" to time),
    optional = mapOf("label" to text(120), "repeatDays" to repeatDays),
  ),
  ("clock" to "timer") to objectFields(
    required = mapOf("durationSeconds" to integer(1L..86_400L)),
    optional = mapOf("label" to text(120)),
  ),
  musicTrack to track,
  musicQueue to objectFields(
    required = mapOf("nowPlaying" to track, "next" to items(0..8, objectFields(trackRequired))),
  ),
  ("music" to "playlist") to objectFields(
    required = mapOf("name" to text(160), "trackCount" to integer(0L..Int.MAX_VALUE.toLong())),
    optional = mapOf("owner" to text(120)),
  ),
  ("places" to "place") to objectFields(
    required = mapOf("name" to text(120), "latitude" to decimal(-90, 90), "longitude" to decimal(-180, 180)),
    optional = mapOf("region" to text(120)),
  ),
  ("file" to "converted") to objectFields(
    required = mapOf("name" to text(255), "format" to text(40)),
    optional = mapOf("sizeBytes" to integer(0L..9_007_199_254_740_991L), "operationId" to text(120)),
  ),
  ("store" to "app") to objectFields(
    required = mapOf("name" to text(120), "packageName" to packageName, "version" to text(64)),
    optional = mapOf("channel" to oneOf("stable", "beta"), "state" to text(120), "progress" to decimal(0, 100),
      "status" to oneOf("installed", "update_available", "downloading", "installing", "failed", "not_installed")),
  ),
)

private fun objectFields(
  required: Map<String, FieldCheck>,
  optional: Map<String, FieldCheck> = emptyMap(),
  consistent: (JsonObject) -> Boolean = { true },
): FieldCheck = { value ->
  value is JsonObject && value.size <= required.size + optional.size &&
    value.keys.containsAll(required.keys) &&
    value.all { (key, field) -> (required[key] ?: optional[key])?.invoke(field) == true } && consistent(value)
}

private fun items(count: IntRange, check: FieldCheck): FieldCheck = { value ->
  value is JsonArray && value.size in count && value.all(check)
}

private fun orderedTemperatures(fields: JsonObject): Boolean {
  val min = fields["minC"].number()
  val max = fields["maxC"].number()
  return min == null || max == null || min <= max
}

private fun allowedArtworkUrl(raw: String): Boolean {
  val uri = try {
    URI(raw)
  } catch (_: URISyntaxException) {
    return false
  }
  val host = uri.host?.lowercase() ?: return false
  if (!uri.scheme.equals("https", ignoreCase = true) || host !in artworkHosts) return false
  return uri.rawAuthority.equals(host, ignoreCase = true) ||
    uri.rawAuthority.equals("$host:443", ignoreCase = true)
}

private fun JsonObject.withoutInvalidArtwork(): JsonObject {
  val value = get("artworkUrl") ?: return this
  return if (artworkUrl(value)) this else JsonObject(this - "artworkUrl")
}

private fun text(max: Int): FieldCheck = { value ->
  value.text()?.let {
    it.length in 1..max && it.isNotBlank() && it.none(Char::isISOControl) &&
      Charsets.UTF_8.newEncoder().canEncode(it)
  } == true
}

private fun oneOf(vararg labels: String): FieldCheck = { value -> value.text() in labels }

private fun integer(range: LongRange): FieldCheck = { value ->
  val raw = value.numberText()
  raw != null && integerPattern.matches(raw) && raw.toLongOrNull()?.let { it in range } == true
}

private fun decimal(min: Int, max: Int): FieldCheck {
  val range = min.toBigDecimal()..max.toBigDecimal()
  return { value -> value.number()?.let { it in range } == true }
}

private fun JsonElement.text(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonElement?.numberText(): String? =
  (this as? JsonPrimitive)?.takeUnless { it.isString }?.content?.takeIf { it.length <= 32 }

private fun JsonElement?.number() = numberText()?.takeIf(numberPattern::matches)?.toBigDecimalOrNull()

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
 * [open] è l'indirizzo canonico F8.12 della pagina, se ammesso per questa vista: `fluidtransit://stop/<hash>` per le
 * partenze del bus; R36 (FW-05) + R38 (FW-16) `fluidweather://open/<id>[?placeId=<n>|gps]` per le viste meteo;
 * R36 (MG-09) `mycloudgallery://media/<id>` per la foto di MyCloud Gallery. Solo nella forma esatta, senza altro.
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
    return open == null || opens(key, open)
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

  companion object {
    /** R38 · FW-16 (3) · Il valore riservato di `placeId` per la posizione attuale (`fluidweather://open/<id>?placeId=gps`). */
    const val WEATHER_PLACE_GPS: String = "gps"

    /**
     * R38 · FW-16 (1) · Le viste (`<domain>/<view>`) e le destinazioni `open` ammesse da questa versione di [ToolCard],
     * ricavate direttamente da `cardFields` e dalle regole di apertura.
     */
    val supportedCapabilities: ToolCardCapabilities by lazy {
      val views = LinkedHashSet<String>(cardFields.size)
      val openTargets = LinkedHashMap<String, String>()
      for (key in cardFields.keys) {
        val id = "${key.first}/${key.second}"
        views += id
        openTargetPrefix(key)?.let { openTargets[id] = it }
      }
      ToolCardCapabilities(views = views, openTargets = openTargets)
    }
  }
}

/**
 * R38 · FW-16 (1) · Elenco delle viste [ToolCard] e delle destinazioni `open` ammesse da un'istanza del ponte
 * (`card_views`).
 *
 * @param views identificatori `<domain>/<view>` riconosciuti (es. `"weather/window"`, `"bus/departures"`).
 * @param openTargets per ogni vista che ammette [ToolCard.open], il prefisso canonico della destinazione
 *   (es. `"weather/day" -> "fluidweather://open/"`, `"bus/departures" -> "fluidtransit://stop/"`,
 *   `"gallery/media" -> "mycloudgallery://media/"`). Le viste senza `open` non compaiono nella mappa.
 */
data class ToolCardCapabilities(
  val views: Set<String>,
  val openTargets: Map<String, String> = emptyMap(),
) {
  /** Vero se la vista `<domain>/<view>` e' supportata. */
  fun supportsView(domain: String, view: String): Boolean = "$domain/$view" in views

  /** Vero se la vista `<domain>/<view>` ammette `open` (e, se indicato, con prefisso [targetPrefix]). */
  fun supportsOpen(domain: String, view: String, targetPrefix: String? = null): Boolean {
    val allowed = openTargets["$domain/$view"] ?: return false
    return targetPrefix == null || allowed == targetPrefix
  }
}

private typealias FieldCheck = (JsonElement) -> Boolean

private val busDepartures = "bus" to "departures"
private val musicTrack = "music" to "track"
private val musicQueue = "music" to "queue"
private val galleryMedia = "gallery" to "media"
private val artworkHosts = setOf("i.scdn.co", "mosaic.scdn.co")
private const val TRANSIT_PREFIX = "fluidtransit://stop/"
private const val WEATHER_PREFIX = "fluidweather://open/"
private val transitStop = Regex("${Regex.escape(TRANSIT_PREFIX)}[0-9a-f]{1,16}")

/**
 * R36 · FW-05 + R38 · FW-16 (3) · L'indirizzo canonico F8.12 di FluidWeather: schema e host fissi, una delle sue
 * pagine in minuscolo, e al piu' `placeId` con un intero positivo scritto senza zeri davanti (che stia in un `Long` lo
 * controlla [opens]) oppure il valore riservato `gps` (posizione attuale, tutto minuscolo). Niente altre chiavi,
 * frammenti, credenziali, porte o codifiche: il confronto e' sul testo intero.
 */
private val weatherPage = Regex(
  "${Regex.escape(WEATHER_PREFIX)}(?:home|nowcast|hourly|daily|precipitation|pressure|air-quality|sun|moon|details|radar|benchmark" +
    "|report|settings|settings-ai|settings-engine)(?:\\?placeId=(gps|[1-9][0-9]{0,18}))?",
)
private const val WEATHER_OPEN_MAX = 64

/**
 * R36 · MG-09 · L'indirizzo di una foto o di un video di MyCloud Gallery: lettere ASCII, cifre, `-` e `_`, con un punto
 * solo fra due di questi (niente `.`, `..`, punti in testa o in coda), niente barre, spazi o codifiche percentuali.
 */
private const val GALLERY_PREFIX = "mycloudgallery://media/"
private val galleryItem = Regex("${Regex.escape(GALLERY_PREFIX)}[A-Za-z0-9_-]+(?:\\.[A-Za-z0-9_-]+)*")
private const val GALLERY_ID_MAX = 128

/** I minuti coperti al piu' dalla pioggia minuto per minuto (`weather/nowcast`): tre ore. */
private const val NOWCAST_SPAN_MINUTES = 180L

/** R38 · FW-16 (1) · Il prefisso canonico `open` ammesso per la vista [key], o null se la vista non ha `open`. */
private fun openTargetPrefix(key: Pair<String, String>): String? = when {
  key == busDepartures -> TRANSIT_PREFIX
  key.first == "weather" -> WEATHER_PREFIX
  key == galleryMedia -> GALLERY_PREFIX
  else -> null
}

/** L'indirizzo [open] e' ammesso per la vista [key]? Ogni vista ha la sua destinazione, nella sua forma esatta. */
private fun opens(key: Pair<String, String>, open: String): Boolean = when {
  key == busDepartures -> open.length <= 36 && transitStop.matches(open)
  // R36 · FW-05 + R38 · FW-16 (3): tutte le viste meteo aprono la pagina di FluidWeather (placeId numerico o `gps`).
  key.first == "weather" -> open.length <= WEATHER_OPEN_MAX &&
    weatherPage.matchEntire(open)?.groupValues?.get(1)?.let { place ->
      place.isEmpty() || place == ToolCard.WEATHER_PLACE_GPS || place.toLongOrNull() != null
    } == true
  key == galleryMedia -> open.length <= GALLERY_PREFIX.length + GALLERY_ID_MAX && galleryItem.matches(open)
  else -> false
}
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
  // R36 · FW-06 · La finestra per un'attivita' (i «Momenti» di FluidWeather): da `from` a `to` del giorno `date`, o fino a
  // `endDate` quando passa la mezzanotte.
  ("weather" to "window") to objectFields(
    required = mapOf("place" to place, "activity" to text(80), "date" to date, "from" to time, "to" to time),
    optional = mapOf("endDate" to date, "condition" to condition, "conditionCode" to conditionCode,
      "temperatureC" to temperature, "rainProbability" to rainProbability, "note" to text(160)),
    consistent = ::orderedWindow,
  ),
  // R36 · FW-06 · Il meteo lungo un viaggio: le tappe nell'ordine del percorso, con l'ora di passaggio e la condizione.
  ("weather" to "trip") to objectFields(
    required = mapOf("legs" to items(2..12, objectFields(
      required = mapOf("place" to place, "time" to time, "conditionCode" to conditionCode),
      optional = mapOf("condition" to condition, "temperatureC" to temperature, "rainProbability" to rainProbability),
    ))),
    optional = mapOf("title" to text(120), "date" to date),
  ),
  // R36 · FW-06 · La pioggia minuto per minuto: le intensita' in mm/h ogni `stepMinutes` da `from`, al piu' tre ore.
  ("weather" to "nowcast") to objectFields(
    required = mapOf("place" to place, "from" to time, "stepMinutes" to integer(1L..15L),
      "rainMmH" to items(2..180, decimal(0, 500))),
    optional = mapOf("summary" to text(160)),
    consistent = { fields ->
      val step = fields.getValue("stepMinutes").numberText()!!.toLong()
      step * ((fields.getValue("rainMmH") as JsonArray).size - 1) <= NOWCAST_SPAN_MINUTES
    },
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
  // R36 · MG-09 · Una foto o un video di MyCloud Gallery. L'anteprima arriva fra le parti del risultato, mai come indirizzo
  // remoto nella scheda; la durata solo per un video.
  galleryMedia to objectFields(
    required = mapOf("name" to text(255), "kind" to oneOf("photo", "video")),
    optional = mapOf("takenAt" to timestamp, "width" to integer(1L..100_000L), "height" to integer(1L..100_000L),
      "durationMs" to integer(1L..86_400_000L), "place" to text(120), "album" to text(160), "favorite" to boolean,
      "sizeBytes" to integer(0L..9_007_199_254_740_991L)),
    consistent = { fields -> "durationMs" !in fields || fields.getValue("kind").text() == "video" },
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

/** R36 · FW-06 · La finestra finisce dopo l'inizio: nello stesso giorno `from` < `to`, o `endDate` dopo `date`. */
private fun orderedWindow(fields: JsonObject): Boolean {
  val start = fields.getValue("date").text() ?: return false
  val end = fields["endDate"]?.text() ?: start
  val from = fields.getValue("from").text() ?: return false
  val to = fields.getValue("to").text() ?: return false
  // Date `AAAA-MM-GG` e ore `HH:mm` gia' controllate: l'ordine del testo e' quello del tempo.
  return end > start || (end == start && from < to)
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

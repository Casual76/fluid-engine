package dev.antigravity.fluidengine.ai.tools

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · FW-16 (1) e (3) · Prove per `placeId=gps` nelle aperture canoniche `fluidweather://open/<id>?placeId=gps`
 * e per [ToolCard.supportedCapabilities] derivato da `cardFields` e dalle regole di apertura.
 */
class R38FW16ToolCardTest {

  private val weatherPages = listOf(
    "home", "nowcast", "hourly", "daily", "precipitation", "pressure", "air-quality", "sun", "moon", "details", "radar",
    "benchmark", "report", "settings", "settings-ai", "settings-engine",
  )

  private fun obj(raw: String): JsonObject = Json.parseToJsonElement(raw) as JsonObject

  private val weatherCards = listOf(
    ToolCard("weather", "day", 1, obj("""{"place":"Firenze","date":"2026-12-10","condition":"Nuvoloso"}""")),
    ToolCard(
      "weather", "week", 1,
      obj(
        """{"place":"Firenze","days":[
          {"date":"2026-12-08","condition":"Pioggia","conditionCode":"rain","minC":5,"maxC":9},
          {"date":"2026-12-09","condition":"Nuvoloso","conditionCode":"cloudy","minC":4,"maxC":11}]}""",
      ),
    ),
    ToolCard("weather", "now", 1, obj("""{"place":"Firenze","condition":"Sereno","conditionCode":"clear","temperatureC":12,"observedAt":"10:05"}""")),
    ToolCard(
      "weather", "hours", 1,
      obj("""{"place":"Firenze","hours":[{"time":"08:00","conditionCode":"fog","temperatureC":2},{"time":"09:00","conditionCode":"sleet","temperatureC":3.5}]}"""),
    ),
    ToolCard("weather", "alert", 1, obj("""{"place":"Firenze","event":"Piogge intense","severity":"severe","source":"Meteoalarm"}""")),
    ToolCard("weather", "window", 1, obj("""{"place":"Firenze","activity":"Corsa","date":"2026-12-10","from":"16:00","to":"17:30"}""")),
    ToolCard(
      "weather", "trip", 1,
      obj("""{"legs":[{"place":"Firenze","time":"08:00","conditionCode":"cloudy"},{"place":"Bologna","time":"09:30","conditionCode":"rain"}]}"""),
    ),
    ToolCard("weather", "nowcast", 1, obj("""{"place":"Firenze","from":"10:05","stepMinutes":1,"rainMmH":[0,0.4]}""")),
  )

  @Test
  fun weatherViewsAcceptReservedPlaceIdGps() {
    for (card in weatherCards) {
      for (page in weatherPages) {
        val withGps = card.copy(open = "fluidweather://open/$page?placeId=${ToolCard.WEATHER_PLACE_GPS}")
        assertTrue("Atteso valido: ${withGps.open} per ${card.domain}/${card.view}", withGps.validate())
        assertEquals(withGps, withGps.validated())
      }
    }
  }

  @Test
  fun malformedOrNonLowercaseGpsPlaceIdIsRejected() {
    val invalid = listOf(
      "fluidweather://open/home?placeId=GPS",
      "fluidweather://open/home?placeId=Gps",
      "fluidweather://open/home?placeId=gps1",
      "fluidweather://open/home?placeId=gps-1",
      "fluidweather://open/home?placeId=gps/",
      "fluidweather://open/home?placeId=gps&x=1",
      "fluidweather://open/home?placeId=gps#radar",
      "fluidweather://open/home?placeId=gps%20",
      "fluidweather://open/home?placeId=current",
      "fluidweather://open/home?placeId=auto",
      "fluidweather://open/unknown?placeId=gps",
      "fluidweather://open/home?placeid=gps",
    )
    for (card in weatherCards) {
      for (address in invalid) {
        val candidate = card.copy(open = address)
        assertFalse("Atteso rifiutato: $address", candidate.validate())
        assertNull("Atteso null da validated(): $address", candidate.validated())
      }
    }
  }

  @Test
  fun reservedGpsOpenAddressIsRejectedOnNonWeatherViews() {
    val bus = ToolCard("bus", "departures", 1, obj("""{"stopName":"Stazione","departures":[{"line":"6","destination":"Centro","minutes":3}]}"""))
    val gallery = ToolCard("gallery", "media", 1, obj("""{"name":"IMG_1.jpg","kind":"photo"}"""))
    val place = ToolCard("places", "place", 1, obj("""{"name":"Firenze","latitude":43.77,"longitude":11.25}"""))
    for (card in listOf(bus, gallery, place)) {
      val withGps = card.copy(open = "fluidweather://open/home?placeId=gps")
      assertFalse("${card.domain}/${card.view} non deve accettare fluidweather://open/...?placeId=gps", withGps.validate())
    }
  }

  @Test
  fun supportedCapabilitiesReflectsCardFieldsAndOpenTargets() {
    val caps = ToolCard.supportedCapabilities
    for (card in weatherCards) {
      assertTrue(caps.supportsView(card.domain, card.view))
      assertTrue(caps.supportsOpen(card.domain, card.view, "fluidweather://open/"))
    }
    assertTrue(caps.supportsView("bus", "departures"))
    assertTrue(caps.supportsOpen("bus", "departures", "fluidtransit://stop/"))
    assertTrue(caps.supportsView("gallery", "media"))
    assertTrue(caps.supportsOpen("gallery", "media", "mycloudgallery://media/"))
    assertTrue(caps.supportsView("places", "place"))
    assertFalse(caps.supportsOpen("places", "place"))
    assertFalse(caps.supportsView("weather", "pollen"))
    assertTrue("ogni chiave open deve essere in views", caps.views.containsAll(caps.openTargets.keys))
  }
}

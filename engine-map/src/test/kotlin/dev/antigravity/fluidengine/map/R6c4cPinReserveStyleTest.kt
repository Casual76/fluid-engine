package dev.antigravity.fluidengine.map

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * R6-C4c · Il posto del segnaposto della cartolina (R10-A) scritto dentro lo stile in linea.
 *
 * Sul Tab S9 (R13) le cartoline di Firenze uscivano vuote: lo stile scaricato va a MapLibre come testo, MapLibre lo legge
 * dentro il costruttore della fotografia, e la sorgente e lo strato del posto, aggiunti allo `Style.Builder`, arrivavano
 * prima che la fotografia esistesse («invalid native peer»). Ora stanno nel testo dello stile, che MapLibre legge col
 * resto. La fotografia vera si prova sul dispositivo (`R6c4cPostcardDeviceTest`); qui il testo.
 */
class R6c4cPinReserveStyleTest {
  private val id = "fluid-postcard-pin"

  private val style = """
    {
      "version": 8,
      "name": "Prova",
      "sources": {"openmaptiles": {"type": "vector", "url": "https://tiles.openfreemap.org/planet"}},
      "sprite": "https://tiles.openfreemap.org/sprites/ofm_f384/ofm",
      "glyphs": "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
      "layers": [
        {"id": "background", "type": "background", "paint": {"background-color": "#f8f4f0"}},
        {"id": "label_city", "type": "symbol", "source": "openmaptiles", "source-layer": "place",
          "layout": {"text-field": ["coalesce", ["get", "name:it"], ["get", "name"]]}}
      ]
    }
  """.trimIndent()

  private fun parse(json: String?): JsonObject = JsonParser.parseString(assertNotNullAndGet(json)).asJsonObject

  private fun assertNotNullAndGet(json: String?): String {
    assertNotNull("lo stile col posto del segnaposto non c'e'", json)
    return json!!
  }

  @Test
  fun ilPostoDelSegnapostoStaInCimaAgliStratiColSuoPunto() {
    val out = parse(FluidMapStyleLoader.withPinReserve(style, id, 11.25581, 43.76956))
    val layers = out.getAsJsonArray("layers")
    assertEquals("gli strati di prima restano, e il posto si aggiunge", 3, layers.size())
    assertEquals("background", layers[0].asJsonObject.get("id").asString)
    assertEquals("label_city", layers[1].asJsonObject.get("id").asString)
    // In cima: MapLibre piazza per primi i simboli degli strati più in alto, e le scritte gli fanno posto.
    val pin = layers[2].asJsonObject
    assertEquals(id, pin.get("id").asString)
    assertEquals("symbol", pin.get("type").asString)
    assertEquals(id, pin.get("source").asString)
    val layout = pin.getAsJsonObject("layout")
    assertEquals(id, layout.get("icon-image").asString)
    assertEquals("appoggiato sulla punta, come il segnaposto", "bottom", layout.get("icon-anchor").asString)
    assertEquals("sempre piazzato", true, layout.get("icon-allow-overlap").asBoolean)
    assertEquals("d'ingombro per le scritte", false, layout.get("icon-ignore-placement").asBoolean)

    val sources = out.getAsJsonObject("sources")
    assertNotNull("la sorgente dello stile resta", sources.get("openmaptiles"))
    val source = sources.getAsJsonObject(id)
    assertEquals("geojson", source.get("type").asString)
    val coordinates = source.getAsJsonObject("data").getAsJsonObject("geometry").getAsJsonArray("coordinates")
    assertEquals("Point", source.getAsJsonObject("data").getAsJsonObject("geometry").get("type").asString)
    assertEquals(11.25581, coordinates[0].asDouble, 1e-9)
    assertEquals(43.76956, coordinates[1].asDouble, 1e-9)

    // Il resto dello stile com'era: le scritte in italiano (R4), lo sprite e i glifi.
    assertEquals(JsonParser.parseString(style).asJsonObject.getAsJsonArray("layers")[1], layers[1])
    assertEquals("https://tiles.openfreemap.org/sprites/ofm_f384/ofm", out.get("sprite").asString)
    assertEquals("https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf", out.get("glyphs").asString)
  }

  @Test
  fun dueVolteNonFannoDueStrati() {
    val once = FluidMapStyleLoader.withPinReserve(style, id, 11.25581, 43.76956)!!
    val twice = parse(FluidMapStyleLoader.withPinReserve(once, id, 11.2484, 43.7625))
    val layers = twice.getAsJsonArray("layers")
    assertEquals("MapLibre non vuole due strati con lo stesso nome", 1, layers.count { it.asJsonObject.get("id").asString == id })
    assertEquals(id, layers.last().asJsonObject.get("id").asString)
    val coordinates = twice.getAsJsonObject("sources").getAsJsonObject(id).getAsJsonObject("data")
      .getAsJsonObject("geometry").getAsJsonArray("coordinates")
    assertEquals("il punto è quello nuovo (Boboli)", 11.2484, coordinates[0].asDouble, 1e-9)
  }

  @Test
  fun unoStileSenzaSorgentiLeRiceve() {
    val out = parse(FluidMapStyleLoader.withPinReserve("""{"version": 8, "layers": []}""", id, 0.0, 0.0))
    assertNotNull(out.getAsJsonObject("sources").get(id))
    assertEquals(1, out.getAsJsonArray("layers").size())
  }

  @Test
  fun quelloCheNonEUnoStileNonSiTocca() {
    assertNull(FluidMapStyleLoader.withPinReserve("non è json {", id, 0.0, 0.0))
    assertNull(FluidMapStyleLoader.withPinReserve("[1, 2]", id, 0.0, 0.0))
    assertNull("senza strati non è uno stile", FluidMapStyleLoader.withPinReserve("""{"version": 8}""", id, 0.0, 0.0))
  }
}

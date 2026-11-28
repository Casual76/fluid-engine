package dev.antigravity.fluidengine.map

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.nio.file.Files
import java.util.Locale
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * R4 (W4 opus, difetto 2) · Le scritte della mappa nella lingua del telefono, col nome locale dove manca, come Mappe
 * (scelta A di Alessio, 27/11/2026). Prima la mappa dava a MapLibre gli stili di OpenFreeMap così come sono, e quegli
 * stili scrivono il nome inglese (`name_en`): su un telefono italiano «Florence» e «Upper Botanical Garden».
 *
 * Lo stile qui sotto ha le scritte com'erano il 27/11/2026 nei cinque stili di OpenFreeMap (liberty, positron, bright,
 * dark, fiord: 13–20 livelli col nome, tutti con una di queste due espressioni, e i cartelli delle strade col `ref`).
 * Le tessere di OpenFreeMap hanno `name:it` («Firenze»: tessera 10/544/373 dello stesso giorno).
 */
class FluidMapR4LanguageTest {
  private val uri = "https://tiles.openfreemap.org/styles/liberty"

  private val style = """
    {
      "version": 8,
      "name": "Prova",
      "sources": {
        "openmaptiles": {"type": "vector", "url": "https://tiles.openfreemap.org/planet"},
        "ne2_shaded": {"type": "raster", "tiles": ["https://tiles.openfreemap.org/natural_earth/ne2sr/{z}/{x}/{y}.png"]}
      },
      "sprite": "https://tiles.openfreemap.org/sprites/ofm_f384/ofm",
      "glyphs": "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
      "layers": [
        {"id": "background", "type": "background", "paint": {"background-color": "#f8f4f0"}},
        {"id": "label_city", "type": "symbol", "source": "openmaptiles", "source-layer": "place",
          "layout": {"text-field": ["case", ["has", "name:nonlatin"],
            ["concat", ["get", "name:latin"], "\n", ["get", "name:nonlatin"]],
            ["coalesce", ["get", "name_en"], ["get", "name"]]], "text-size": 16}},
        {"id": "poi_r1", "type": "symbol", "source": "openmaptiles", "source-layer": "poi",
          "layout": {"text-field": ["case", ["has", "name:nonlatin"],
            ["concat", ["get", "name:latin"], " ", ["get", "name:nonlatin"]],
            ["coalesce", ["get", "name_en"], ["get", "name"]]]}},
        {"id": "road_shield", "type": "symbol", "source": "openmaptiles", "source-layer": "transportation_name",
          "layout": {"text-field": ["to-string", ["get", "ref"]]}}
      ]
    }
  """.trimIndent()

  private fun layers(json: String?): Map<String, JsonObject> {
    assertNotNull("lo stile e' dato a MapLibre per intero, non per indirizzo", json)
    return JsonParser.parseString(json).asJsonObject.getAsJsonArray("layers")
      .associate { it.asJsonObject["id"].asString to it.asJsonObject }
  }

  private fun field(layer: JsonObject) = layer.getAsJsonObject("layout")["text-field"]

  private fun localized(language: String): JsonArray =
    JsonParser.parseString("""["coalesce", ["get", "name:$language"], ["get", "name"]]""").asJsonArray

  @Test fun `su un telefono italiano i nomi sono in italiano e dove manca c'e' il nome locale`() = runTest {
    val language = FluidMapStyleLoader.language(Locale.ITALY)
    val builder = FluidMapStyleLoader.builder(uri, language, Files.createTempDirectory("mappa").toFile()) { style }
    val layers = layers(builder.json)
    assertEquals(localized("it"), field(layers.getValue("label_city")))
    assertEquals(localized("it"), field(layers.getValue("poi_r1")))
    // I cartelli delle strade restano il numero della strada.
    assertEquals(JsonParser.parseString("""["to-string", ["get", "ref"]]"""), field(layers.getValue("road_shield")))
  }

  @Test fun `su un telefono inglese i nomi sono in inglese, col nome locale dove manca`() = runTest {
    val language = FluidMapStyleLoader.language(Locale.UK)
    val builder = FluidMapStyleLoader.builder(uri, language, Files.createTempDirectory("mappa").toFile()) { style }
    val layers = layers(builder.json)
    assertEquals(localized("en"), field(layers.getValue("label_city")))
    assertEquals(localized("en"), field(layers.getValue("poi_r1")))
  }

  @Test fun `la lingua viene dal telefono, senza il paese, coi codici di oggi`() {
    assertEquals("it", FluidMapStyleLoader.language(Locale.ITALY))
    assertEquals("en", FluidMapStyleLoader.language(Locale.US))
    assertEquals("pt", FluidMapStyleLoader.language(Locale.forLanguageTag("pt-BR")))
    assertEquals("he", FluidMapStyleLoader.language(Locale("iw")))
    assertEquals("no", FluidMapStyleLoader.language(Locale.forLanguageTag("nb-NO")))
    // Senza una lingua resta il nome locale.
    assertEquals(JsonParser.parseString("""["get", "name"]"""), FluidMapStyleLoader.labelExpression(FluidMapStyleLoader.language(Locale.ROOT)))
  }

  @Test fun `il nome accanto a un altro dato cambia lingua e il dato resta`() {
    val peak = """
      {"version": 8, "sources": {}, "layers": [
        {"id": "mountain_peak", "type": "symbol",
          "layout": {"text-field": ["concat", ["coalesce", ["get", "name_en"], ["get", "name"]], "
", ["to-string", ["get", "ele"]], " m"]}},
        {"id": "legacy", "type": "symbol", "layout": {"text-field": "{name:latin}
{name:nonlatin}"}},
        {"id": "number", "type": "symbol", "layout": {"text-field": "{housenumber}"}},
        {"id": "upper", "type": "symbol", "layout": {"text-field": ["upcase", ["get", "name_en"]]}}
      ]}
    """.trimIndent()
    val layers = layers(FluidMapStyleLoader.localize(peak, "it"))
    assertEquals(JsonParser.parseString("""["concat", ["coalesce", ["get", "name:it"], ["get", "name"]], "
", ["to-string", ["get", "ele"]], " m"]"""),
      field(layers.getValue("mountain_peak")))
    assertEquals(localized("it"), field(layers.getValue("legacy")))
    assertEquals(JsonParser.parseString("\"{housenumber}\""), field(layers.getValue("number")))
    assertEquals(JsonParser.parseString("""["upcase", ["coalesce", ["get", "name:it"], ["get", "name"]]]"""), field(layers.getValue("upper")))
  }

  @Test fun `senza rete resta l'ultima copia, e senza copia lo stile va per indirizzo come prima`() = runTest {
    val cache = Files.createTempDirectory("mappa").toFile()
    val other = "https://tiles.openfreemap.org/styles/positron"
    // La prima volta lo stile arriva e si tiene.
    assertNotNull(FluidMapStyleLoader.builder(other, "it", cache) { style }.json)
    // Un'altra lingua, la rete che manca: la copia tenuta, riscritta nella lingua nuova.
    val offline = FluidMapStyleLoader.builder(other, "de", cache) { throw java.io.IOException("niente rete") }
    assertEquals(localized("de"), field(layers(offline.json).getValue("label_city")))
    // Niente copia e niente rete: per indirizzo, le scritte dello stile.
    val bare = FluidMapStyleLoader.builder("https://example.org/styles/a", "it", Files.createTempDirectory("vuota").toFile()) { null }
    assertNull(bare.json)
    assertEquals("https://example.org/styles/a", bare.uri)
  }

  @Test fun `uno stile con indirizzi relativi va per indirizzo, perche' MapLibre non saprebbe risolverli`() = runTest {
    val relative = style.replace("https://tiles.openfreemap.org/sprites/ofm_f384/ofm", "sprites/ofm")
    assertNull(FluidMapStyleLoader.localize(relative, "it"))
    val builder = FluidMapStyleLoader.builder("https://example.org/styles/relativo", "it", null) { relative }
    assertNull(builder.json)
    assertEquals("https://example.org/styles/relativo", builder.uri)
    // Un file dell'app (asset://) non si scarica: va per indirizzo.
    assertEquals("asset://stile.json", FluidMapStyleLoader.builder("asset://stile.json", "it", null) { style }.uri)
  }
}

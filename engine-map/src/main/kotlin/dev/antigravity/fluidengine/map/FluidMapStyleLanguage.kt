/*
 * engine-map (R4): la lingua delle scritte della mappa. Codice del Fluid Engine.
 */
package dev.antigravity.fluidengine.map

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.maplibre.android.maps.Style

/**
 * R4 · Le scritte della mappa nella lingua del telefono, e il nome locale dove manca, come Mappe (scelta A di Alessio,
 * 27/11/2026; review R4, W4 opus 2). Gli stili di OpenFreeMap scrivono il nome inglese (`name_en`, poi `name`): su un
 * telefono italiano la cartolina di Firenze diceva «Florence». Le tessere di OpenMapTiles portano i nomi di
 * OpenStreetMap per lingua (`name:it`, `name:en`, …) e il nome locale (`name`, «Firenze»).
 *
 * Lo stile si scarica una volta per processo, sul filo della rete, si riscrive e si da' a MapLibre per intero, alla mappa
 * viva e alla cartolina. Ogni scritta che sceglie un nome diventa `["coalesce", ["get", "name:<lingua>"], ["get",
 * "name"]]`; il resto resta com'e' (i cartelli col numero della strada, un'altezza accanto al nome). Uno stile che non
 * arriva, che non si legge o con indirizzi relativi va a MapLibre per indirizzo, come prima: le scritte restano quelle
 * dello stile. L'ultima copia scaricata resta nella cache dell'app, per quando la rete manca.
 */
internal object FluidMapStyleLoader {
  /** Lo stile piu' grande che si scarica: quelli di OpenFreeMap stanno sotto i 50 KB. */
  private const val MaxBytes = 2 * 1024 * 1024

  private const val TimeoutMillis = 10_000

  private val gson = GsonBuilder().disableHtmlEscaping().create()

  /** Gli stili gia' riscritti in questo processo, per lingua e indirizzo. */
  private val memory = ConcurrentHashMap<String, String>()

  /**
   * La lingua delle scritte per [locale], come la scrivono le tessere di OpenMapTiles (`name:it`): la lingua senza il
   * paese; i codici vecchi di Java nella forma di oggi (`iw` → `he`); il norvegese `no`. Vuota se il telefono non la dice.
   */
  fun language(locale: Locale): String {
    val code = locale.toLanguageTag().substringBefore('-').lowercase(Locale.ROOT)
    return when (code) {
      "", "und" -> ""
      "nb", "nn" -> "no"
      else -> code
    }
  }

  /**
   * La lingua delle scritte della cartolina, dalla lingua di serie del processo (Android la prende dalla configurazione
   * dell'app, anche quando l'app sceglie la sua): la stessa per la chiave della cache e per il disegno.
   */
  fun labelLanguage(): String = language(Locale.getDefault())

  /** La scritta di un nome: il nome nella lingua [language], o il nome locale dove manca. */
  fun labelExpression(language: String): JsonElement {
    val local = JsonArray().apply { add("get"); add("name") }
    if (language.isBlank()) return local
    return JsonArray().apply {
      add("coalesce")
      add(JsonArray().apply { add("get"); add("name:$language") })
      add(local)
    }
  }

  /**
   * Lo stile di MapLibre per [uri] con le scritte nella lingua [language]: riscritto da [localize] se lo stile arriva
   * ([fetch], sul filo della rete; se no l'ultima copia in [cacheDir]), altrimenti per indirizzo.
   */
  suspend fun builder(uri: String, language: String, cacheDir: File?, fetch: suspend (String) -> String?): Style.Builder {
    val key = "$language $uri"
    memory[key]?.let { return Style.Builder().fromJson(it) }
    if (!uri.startsWith("https://") && !uri.startsWith("http://")) return Style.Builder().fromUri(uri)
    val file = cacheDir?.let { File(File(it, "fluid-map-styles"), digest(uri) + ".json") }
    val fresh = try {
      withContext(Dispatchers.IO) { fetch(uri) }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      null
    }
    val freshLocalized = fresh?.let { withContext(Dispatchers.Default) { localize(it, language) } }
    if (freshLocalized != null) {
      memory[key] = freshLocalized
      if (file != null) withContext(Dispatchers.IO) { save(file, fresh) }
      return Style.Builder().fromJson(freshLocalized)
    }
    // La rete manca: l'ultima copia scaricata, se c'e'.
    val stored = file?.let { withContext(Dispatchers.IO) { runCatching { it.takeIf { f -> f.isFile }?.readText() }.getOrNull() } }
    val storedLocalized = stored?.let { withContext(Dispatchers.Default) { localize(it, language) } }
    return if (storedLocalized != null) Style.Builder().fromJson(storedLocalized) else Style.Builder().fromUri(uri)
  }

  /**
   * Lo stile [json] con le scritte dei nomi nella lingua [language] ([labelExpression]), o null se non e' uno stile di
   * MapLibre o se ha indirizzi relativi (dato per testo, MapLibre non saprebbe da dove risolverli).
   */
  fun localize(json: String, language: String): String? {
    val root = try {
      JsonParser.parseString(json)
    } catch (e: Exception) {
      return null
    }
    if (!root.isJsonObject) return null
    val style = root.asJsonObject
    if (!absoluteResources(style)) return null
    val layers = style.get("layers")?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
    val label = labelExpression(language)
    for (layer in layers) {
      if (!layer.isJsonObject) continue
      val o = layer.asJsonObject
      if (o.get("type")?.stringOrNull() != "symbol") continue
      val layout = o.get("layout")?.takeIf { it.isJsonObject }?.asJsonObject ?: continue
      val field = layout.get("text-field") ?: continue
      layout.add("text-field", relabel(field, label))
    }
    return gson.toJson(style)
  }

  /**
   * R6-C4c · Lo stile [json] col posto del segnaposto della cartolina (R10-A) **scritto dentro**: una sorgente GeoJSON
   * [id] col punto [longitude], [latitude] e, in cima agli strati, uno strato di simboli [id] che usa l'immagine [id]
   * appoggiata sulla punta, sempre piazzato e d'ingombro per gli altri simboli. Null se [json] non e' uno stile con gli
   * strati. Puro.
   *
   * Con lo stile in linea le aggiunte dello `Style.Builder` arrivano a MapLibre dentro il costruttore della fotografia, prima
   * che esista, e la fotografia lancia («invalid native peer», Tab S9, R13): scritte nello stile, MapLibre le legge col
   * resto. L'immagine non sta nel testo: la da' il motore alla fotografia costruita (`FluidMapLibreEngine`).
   */
  fun withPinReserve(json: String, id: String, longitude: Double, latitude: Double): String? {
    val root = try {
      JsonParser.parseString(json)
    } catch (e: Exception) {
      return null
    }
    if (!root.isJsonObject) return null
    val style = root.asJsonObject
    val layers = style.get("layers")?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
    val sources = style.get("sources")?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject().also { style.add("sources", it) }
    sources.add(id, JsonObject().apply {
      addProperty("type", "geojson")
      add("data", JsonObject().apply {
        addProperty("type", "Feature")
        add("properties", JsonObject())
        add("geometry", JsonObject().apply {
          addProperty("type", "Point")
          add("coordinates", JsonArray().apply { add(longitude); add(latitude) })
        })
      })
    })
    // Uno strato con lo stesso nome (uno stile gia' passato di qui) va via: MapLibre non ne vuole due.
    val kept = JsonArray()
    for (layer in layers) if (!(layer.isJsonObject && layer.asJsonObject.get("id")?.stringOrNull() == id)) kept.add(layer)
    kept.add(JsonObject().apply {
      addProperty("id", id)
      addProperty("type", "symbol")
      addProperty("source", id)
      add("layout", JsonObject().apply {
        addProperty("icon-image", id)
        addProperty("icon-anchor", "bottom")
        addProperty("icon-allow-overlap", true)
        addProperty("icon-ignore-placement", false)
      })
    })
    style.add("layers", kept)
    return gson.toJson(style)
  }

  /** [field] con ogni scelta del nome al posto di [label]; il resto com'e'. */
  private fun relabel(field: JsonElement, label: JsonElement): JsonElement {
    if (choosesName(field) || namesOnly(field)) return label.deepCopy()
    if (!field.isJsonArray) return field
    val a = field.asJsonArray
    // Un valore fisso dentro l'espressione non si tocca.
    if (a.size() == 0 || a[0].stringOrNull() == null || a[0].stringOrNull() == "literal") return field
    val out = JsonArray()
    for ((i, child) in a.withIndex()) out.add(if (i == 0 || !child.isJsonArray) child else relabel(child, label))
    return out
  }

  private val ChooserOps = setOf("coalesce", "case", "concat", "to-string", "string")

  private fun isNameKey(key: String?): Boolean = key != null && (key == "name" || key.startsWith("name:") || key.startsWith("name_"))

  private fun nameAccess(e: JsonElement, op: String): Boolean =
    e.isJsonArray && e.asJsonArray.size() == 2 && e.asJsonArray[0].stringOrNull() == op && isNameKey(e.asJsonArray[1].stringOrNull())

  /**
   * Vero se [e] sceglie soltanto un nome: un `get` di un nome, o un `coalesce`, `case`, `concat` fatto solo di nomi, di
   * prove sui nomi (`has`) e di testo fisso. Gli stili di OpenFreeMap: `case` sul nome non latino, poi `name_en`, `name`.
   */
  private fun choosesName(e: JsonElement): Boolean {
    if (nameAccess(e, "get")) return true
    if (!e.isJsonArray) return false
    val a = e.asJsonArray
    if (a.size() < 2 || a[0].stringOrNull()?.let { it in ChooserOps } != true) return false
    var names = false
    for (i in 1 until a.size()) {
      val child = a[i]
      when {
        child.isJsonPrimitive -> Unit
        nameAccess(child, "has") -> Unit
        choosesName(child) -> names = true
        else -> return false
      }
    }
    return names
  }

  private val Token = Regex("""\{([^{}]+)\}""")

  /** Il testo coi segnaposto di una volta («{name:latin}\n{name:nonlatin}») fatto solo di nomi. */
  private fun namesOnly(e: JsonElement): Boolean {
    val text = (e as? JsonPrimitive)?.takeIf { it.isString }?.asString ?: return false
    val tokens = Token.findAll(text).map { it.groupValues[1] }.toList()
    return tokens.isNotEmpty() && tokens.all { isNameKey(it) } && Token.replace(text, "").isBlank()
  }

  private val Scheme = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")

  /** Vero se ogni risorsa dello stile (sprite, glifi, sorgenti) ha un indirizzo intero. */
  private fun absoluteResources(style: JsonObject): Boolean {
    fun ok(e: JsonElement?): Boolean = when {
      e == null || e.isJsonNull -> true
      e.isJsonPrimitive -> e.stringOrNull()?.let { Scheme.containsMatchIn(it) } ?: true
      e.isJsonArray -> e.asJsonArray.all { item -> if (item.isJsonObject) ok(item.asJsonObject.get("url")) else ok(item) }
      else -> true
    }
    if (!ok(style.get("sprite")) || !ok(style.get("glyphs"))) return false
    val sources = style.get("sources")?.takeIf { it.isJsonObject }?.asJsonObject ?: return true
    for ((_, source) in sources.entrySet()) {
      if (!source.isJsonObject) continue
      val s = source.asJsonObject
      if (!ok(s.get("url")) || !ok(s.get("tiles")) || !ok(s.get("urls"))) return false
      // `data` di una GeoJSON: un indirizzo, o i dati scritti nello stile.
      if (s.get("data")?.isJsonPrimitive == true && !ok(s.get("data"))) return false
    }
    return true
  }

  private fun JsonElement.stringOrNull(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.asString

  /** Lo stile da [uri], col nome dell'app per il servizio (le regole di OpenFreeMap): sul filo della rete. */
  fun download(uri: String, userAgent: String): String? {
    val connection = URL(uri).openConnection() as HttpURLConnection
    try {
      connection.connectTimeout = TimeoutMillis
      connection.readTimeout = TimeoutMillis
      connection.setRequestProperty("User-Agent", userAgent)
      connection.setRequestProperty("Accept", "application/json")
      if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
      val out = ByteArrayOutputStream()
      connection.inputStream.use { input ->
        val buffer = ByteArray(16 * 1024)
        while (true) {
          val n = input.read(buffer)
          if (n < 0) break
          out.write(buffer, 0, n)
          if (out.size() > MaxBytes) return null
        }
      }
      return out.toString(Charsets.UTF_8.name())
    } finally {
      connection.disconnect()
    }
  }

  private fun save(file: File, json: String) {
    runCatching {
      file.parentFile?.mkdirs()
      val temp = File(file.parentFile, file.name + ".tmp")
      temp.writeText(json)
      if (!temp.renameTo(file)) {
        file.delete()
        temp.renameTo(file)
      }
    }
  }

  private fun digest(text: String): String =
    MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}

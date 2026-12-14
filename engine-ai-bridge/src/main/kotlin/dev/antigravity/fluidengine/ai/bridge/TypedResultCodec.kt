package dev.antigravity.fluidengine.ai.bridge

import dev.antigravity.fluidengine.ai.tools.*
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.descriptors.element
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.decodeStructure
import kotlinx.serialization.json.*

/** Wire codec kept separate from the legacy text/parts envelope. Unknown outcomes fail closed. */
internal object TypedResultCodec {
  fun encode(r: ToolResultDetails): JsonObject = buildJsonObject {
    put("outcome", r.outcome.name.lowercase())
    r.data?.let { put("data", it) }
    put("entities", buildJsonArray { r.entities.forEach { e -> add(buildJsonObject { put("source", e.source); put("type", e.type); put("id", e.id); e.uri?.let { put("uri", it) } }) } })
    r.operation?.let { o -> put("operation", buildJsonObject { put("id", o.id); o.source?.let { put("source", it) } }) }
    put("sources", buildJsonArray { r.sources.forEach { s -> add(buildJsonObject { put("id", s.id); s.uri?.let { put("uri", it) }; s.account?.let { put("account", it) } }) } })
    r.coverage?.let { c -> put("coverage", buildJsonObject { c.complete?.let { put("complete", it) }; c.from?.let { put("from", it) }; c.to?.let { put("to", it) } }) }
    r.freshness?.let { f -> put("freshness", buildJsonObject { f.observedAtMillis?.let { put("observedAtMillis", it) }; f.syncedAtMillis?.let { put("syncedAtMillis", it) }; f.stale?.let { put("stale", it) } }) }
    r.pagination?.let { p -> put("pagination", buildJsonObject { p.nextCursor?.let { put("nextCursor", it) }; p.hasMore?.let { put("hasMore", it) }; p.total?.let { put("total", it) } }) }
    r.error?.let { e -> put("error", buildJsonObject { put("code", e.code); put("message", e.message); put("retryable", e.retryable) }) }
    r.card?.validated()?.let { card ->
      put("card", buildJsonObject {
        put("domain", card.domain)
        put("view", card.view)
        put("version", card.version)
        put("fields", card.fields)
        card.open?.let { put("open", it) }
      })
    }
  }
  fun decode(j: JsonObject?): ToolResultDetails? {
    j ?: return null
    val outcome = ToolOutcome.entries.firstOrNull { it.name.equals(j.s("outcome"), true) } ?: ToolOutcome.UNCERTAIN
    return ToolResultDetails(outcome, j["data"] as? JsonObject,
      (j["entities"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let { e -> ToolEntityRef(e.s("source") ?: return@mapNotNull null, e.s("type") ?: return@mapNotNull null, e.s("id") ?: return@mapNotNull null, e.s("uri")) } },
      (j["operation"] as? JsonObject)?.let { ToolOperationRef(it.s("id") ?: return@let null, it.s("source")) },
      (j["sources"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let { s -> ToolSourceRef(s.s("id") ?: return@mapNotNull null, s.s("uri"), s.s("account")) } },
      (j["coverage"] as? JsonObject)?.let { ToolCoverage(it.b("complete"), it.s("from"), it.s("to")) },
      (j["freshness"] as? JsonObject)?.let { ToolFreshness(it.l("observedAtMillis"), it.l("syncedAtMillis"), it.b("stale")) },
      (j["pagination"] as? JsonObject)?.let { ToolPagination(it.s("nextCursor"), it.b("hasMore"), it.l("total")) },
      (j["error"] as? JsonObject)?.let { ToolError(it.s("code") ?: "unknown", it.s("message") ?: "", it.b("retryable") ?: false) },
      card = decodeCard(j["card"] as? JsonObject))
  }

  private fun decodeCard(json: JsonObject?): ToolCard? {
    json ?: return null
    if (json.keys.any { it !in cardKeys }) return null
    val domain = json.string("domain") ?: return null
    val view = json.string("view") ?: return null
    val rawVersion = (json["version"] as? JsonPrimitive)?.takeUnless { it.isString }?.content ?: return null
    val version = rawVersion.toIntOrNull()?.takeIf { it.toString() == rawVersion } ?: return null
    val fields = json["fields"] as? JsonObject ?: return null
    val open = if ("open" in json) json.string("open") ?: return null else null
    return ToolCard(domain, view, version, fields, open).validated()
  }

  // JsonObject accorpa le chiavi duplicate. Rileggiamo solo il percorso result.card sul filo.
  fun keepUniqueCard(wire: String, envelope: JsonObject): JsonObject {
    val result = envelope["result"] as? JsonObject ?: return envelope
    if ("card" !in result) return envelope
    val unique = runCatching { BridgeProtocol.json.decodeFromString(uniqueResultCard, wire) }.getOrDefault(false)
    return if (unique) envelope else JsonObject(envelope + ("result" to JsonObject(result - "card")))
  }

  /**
   * R38 · FW-16 (1) · Codifica le viste [ToolCard] e le destinazioni `open` ammesse dall'ospite per la capacita'
   * `card_views` di [BridgeProtocol.negotiate].
   */
  fun encodeCardViews(capabilities: ToolCardCapabilities): JsonObject = buildJsonObject {
    put("views", buildJsonArray { capabilities.views.forEach { add(JsonPrimitive(it)) } })
    put("open", buildJsonObject { capabilities.openTargets.forEach { (view, target) -> put(view, target) } })
  }

  /**
   * R38 · FW-16 (1) · Decodifica `card_views` dalla risposta di [BridgeProtocol.negotiate] in modo fail-closed:
   * richiede un oggetto JSON con `views` (array di identificatori `<domain>/<view>`) e un'eventuale mappa `open`
   * (vista ammessa -> prefisso di destinazione valido). Restituisce null se la forma e' rotta.
   */
  fun decodeCardViews(json: JsonObject?): ToolCardCapabilities? {
    json ?: return null
    val rawViews = json["views"] as? JsonArray ?: return null
    val views = LinkedHashSet<String>(rawViews.size)
    for (element in rawViews) {
      val id = (element as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
      if (id.length > MAX_CARD_VIEW_LEN || !cardViewIdPattern.matches(id)) return null
      views += id
    }
    val openTargets = LinkedHashMap<String, String>()
    if ("open" in json) {
      val rawOpen = json["open"] as? JsonObject ?: return null
      for ((view, element) in rawOpen) {
        val target = (element as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        if (target.isBlank() || target.length > MAX_OPEN_TARGET_LEN || target.any(Char::isISOControl)) return null
        if (view in views) openTargets[view] = target
      }
    }
    return ToolCardCapabilities(views = views, openTargets = openTargets)
  }

  private const val MAX_CARD_VIEW_LEN = 128
  private const val MAX_OPEN_TARGET_LEN = 128
  private val cardViewIdPattern = Regex("[a-z][a-z0-9_-]*/[a-z][a-z0-9_-]*")

  private val cardKeys = setOf("domain", "view", "version", "fields", "open")
  private val uniqueCard = SingleField("card", JsonElement.serializer()) { it is JsonObject }
  private val uniqueResultCard = SingleField("result", uniqueCard) { it }

  private class SingleField<T>(
    field: String,
    private val reader: DeserializationStrategy<T>,
    private val matches: (T) -> Boolean,
  ) : DeserializationStrategy<Boolean> {
    override val descriptor = buildClassSerialDescriptor("ToolCardWire.$field") {
      element(field, reader.descriptor)
    }

    override fun deserialize(decoder: Decoder): Boolean = decoder.decodeStructure(descriptor) {
      var count = 0
      var valid = false
      while (decodeElementIndex(descriptor) != CompositeDecoder.DECODE_DONE) {
        valid = matches(decodeSerializableElement(descriptor, 0, reader))
        count++
      }
      count == 1 && valid
    }
  }

  private fun JsonObject.string(k: String) = (get(k) as? JsonPrimitive)?.takeIf { it.isString }?.content
  private fun JsonObject.s(k: String) = (get(k) as? JsonPrimitive)?.contentOrNull
  private fun JsonObject.b(k: String) = (get(k) as? JsonPrimitive)?.booleanOrNull
  private fun JsonObject.l(k: String) = (get(k) as? JsonPrimitive)?.longOrNull
}

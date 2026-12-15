package dev.antigravity.fluidengine.ai.bridge

import dev.antigravity.fluidengine.ai.net.asArray
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.ToolCard
import dev.antigravity.fluidengine.ai.tools.ToolCardCapabilities
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.antigravity.fluidengine.ai.tools.resolvedCategory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

/**
 * Il protocollo fra un'app che espone i suoi tool (l'**ospite**, un `ContentProvider`) e l'app
 * che li chiama (il **cliente**, un assistente come PampAI): JSON in stringhe dentro i `Bundle`
 * di `ContentProvider.call`. Puro Kotlin, cosi' si prova sulla JVM. Tutto cio' che attraversa il
 * confine e' qui: [PROTOCOL] resta legacy, le estensioni si negoziano fino a [MAX_PROTOCOL].
 *
 * Metodi: `catalog` (cosa c'e'), `describe` (le parole della conferma), `run` (esegui, o avvia un
 * lavoro lungo), `status` (com'e' il lavoro), `cancel`, `ready` (l'app e' in grado di rispondere?).
 */
object BridgeProtocol {
  const val PROTOCOL = 1 // Legacy catalog version MUST stay 1.
  const val MAX_PROTOCOL = 2
  const val CAP_TYPED_RESULTS = "typed_results"
  const val CAP_OPERATION_ID = "operation_identity"
  /** R38 · FW-16 (1) · Capacita' del ponte che elenca le viste [ToolCard] e le destinazioni `open` ammesse dall'ospite. */
  const val CAP_CARD_VIEWS = "card_views"
  val CAPABILITIES: Set<String> = setOf(CAP_TYPED_RESULTS, CAP_OPERATION_ID, CAP_CARD_VIEWS)
  const val METHOD_NEGOTIATE = "negotiate"

  fun negotiationRequest(): JsonObject = buildJsonObject {
    put("versions", buildJsonArray { add(JsonPrimitive(1)); add(JsonPrimitive(2)) })
    put("capabilities", buildJsonArray { CAPABILITIES.forEach { add(JsonPrimitive(it)) } })
  }

  fun negotiate(request: JsonObject?): JsonObject = buildJsonObject {
    val versions = (request?.get("versions") as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content?.toIntOrNull() }
    val version = versions.filter { it in 1..MAX_PROTOCOL }.maxOrNull()
    if (version == null) put("error", "no common protocol") else {
      put("protocol", version)
      val requested = (request?.get("capabilities") as? JsonArray).strings()
      val agreed = if (version >= 2) CAPABILITIES.intersect(requested.toSet()) else emptySet()
      put("capabilities", buildJsonArray { agreed.forEach { add(JsonPrimitive(it)) } })
      if (CAP_CARD_VIEWS in agreed) {
        put(CAP_CARD_VIEWS, TypedResultCodec.encodeCardViews(ToolCard.supportedCapabilities))
      }
    }
  }

  /** Old hosts return unknown-method errors; the safe adapter remains protocol 1. */
  fun agreementOf(response: JsonObject?): BridgeNegotiation {
    if (response?.get("error") != null) return BridgeNegotiation()
    val version = (response?.get("protocol") as? JsonPrimitive)?.content?.toIntOrNull()
    if (version != 2) return BridgeNegotiation()
    val rawCaps = (response["capabilities"] as? JsonArray).strings().toSet().intersect(CAPABILITIES)
    if (CAP_CARD_VIEWS !in rawCaps) return BridgeNegotiation(version, rawCaps, null)
    val cardViews = TypedResultCodec.decodeCardViews(response[CAP_CARD_VIEWS] as? JsonObject)
    return if (cardViews != null) {
      BridgeNegotiation(version, rawCaps, cardViews)
    } else {
      BridgeNegotiation(version, rawCaps - CAP_CARD_VIEWS, null)
    }
  }

  // FW-23. In run e status il cliente rimanda solo i nomi concordati, senza la tabella card_views dell'ospite.
  internal fun clientCapabilities(request: JsonObject?): Set<String> {
    if (request?.get("protocol") != JsonPrimitive(2)) return emptySet()
    val values = request["capabilities"] as? JsonArray ?: return emptySet()
    return buildSet {
      for (value in values) {
        if (value !is JsonPrimitive || !value.isString || value.content.isBlank()) return emptySet()
        if (value.content in CAPABILITIES) add(value.content)
      }
    }
  }

  fun typedRequested(request: JsonObject?): Boolean = CAP_TYPED_RESULTS in clientCapabilities(request)

  fun withResult(envelope: JsonObject, output: dev.antigravity.fluidengine.ai.tools.ToolOutput, request: JsonObject?): JsonObject =
    if (typedRequested(request) && output.result != null) JsonObject(envelope + ("result" to TypedResultCodec.encode(output.result!!))) else envelope


  /** Il meta-data sul `<provider>` dell'ospite che lo fa trovare al cliente. */
  const val META_TOOL_HOST = "dev.antigravity.fluidengine.ai.TOOL_HOST"

  /**
   * Il permesso `signature` che stava sul provider fino alla 3.0.0. Non esiste piu': il modulo non
   * lo dichiara e il provider non lo chiede, perche' due app con firme diverse non potevano
   * installarlo insieme. L'ospite controlla la firma di chi chiama
   * ([AiToolHostProvider.isCallerTrusted]) e il `<provider>` non porta `android:permission`.
   */
  @Deprecated("Il permesso non esiste piu': il provider controlla la firma di chi chiama e il manifest non porta android:permission.")
  const val PERMISSION = "dev.antigravity.fluidengine.permission.AI_TOOLS"

  /** Il suffisso dell'autorita': `<applicationId>.ai.tools`. */
  const val AUTHORITY_SUFFIX = ".ai.tools"

  const val METHOD_CATALOG = "catalog"
  const val METHOD_DESCRIBE = "describe"
  const val METHOD_RUN = "run"
  const val METHOD_STATUS = "status"
  const val METHOD_CANCEL = "cancel"
  const val METHOD_READY = "ready"

  /** La chiave del JSON nei Bundle di richiesta e risposta. */
  const val KEY_JSON = "json"

  /** La chiave del `PendingIntent` (Parcelable, non JSON) in una risposta di `status`. */
  const val KEY_PENDING_INTENT = "pendingIntent"

  const val STATE_RUNNING = "running"
  const val STATE_DONE = "done"
  const val STATE_FAILED = "failed"
  const val STATE_UNKNOWN = "unknown"

  val json: Json = Json { ignoreUnknownKeys = true; isLenient = false }

  fun parse(text: String?): JsonObject? = text?.let { wire ->
    val envelope = runCatching { json.parseToJsonElement(wire) as? JsonObject }.getOrNull()
    envelope?.let { TypedResultCodec.keepUniqueCard(wire, it) }
  }

  /** Il catalogo di un'app: dal suo registry, nel formato che il cliente ricostruisce in [RemoteCatalog]. */
  fun <C> catalogJson(
    registry: ToolRegistry<C>,
    appId: String,
    domain: String,
    appLabel: String,
    appVersion: String,
    hint: String?,
    vocabulary: List<String>,
  ): JsonObject = buildJsonObject {
    put("protocol", PROTOCOL)
    put("appId", appId)
    put("domain", domain)
    put("appLabel", appLabel)
    put("appVersion", appVersion)
    hint?.let { put("hint", it) }
    put("vocabulary", buildJsonArray { vocabulary.forEach { add(JsonPrimitive(it)) } })
    put(
      "categories",
      buildJsonArray {
        registry.categories.forEach { category ->
          add(buildJsonObject { put("id", category.id); put("label", category.label); put("hint", category.hint) })
        }
      },
    )
    put(
      "groups",
      buildJsonArray {
        registry.groups.forEach { group ->
          add(
            buildJsonObject {
              put("id", group.id)
              put("statusKey", group.statusKey)
              put("hint", group.hint)
              group.resolvedCategory?.let { put("category", it.id) }
              group.parent?.let { put("parent", it.id) }
              put("default", group.loadsWithCategory)
              put("action", group == registry.actionGroup)
            },
          )
        }
      },
    )
    put(
      "tools",
      buildJsonArray {
        registry.tools.forEach { tool ->
          add(
            buildJsonObject {
              put("name", tool.name)
              put("group", tool.group.id)
              put("description", tool.description)
              put("parameters", tool.parameters)
              put("needsConfirmation", tool.needsConfirmation)
              put("longRunning", tool.longRunning)
              put("action", tool.isAction)
              tool.timeoutMillis?.let { put("timeoutMillis", it) }
            },
          )
        }
      },
    )
  }

  fun catalogOf(json: JsonObject?, authority: String, packageName: String): RemoteCatalog? {
    json ?: return null
    val protocol = json["protocol"].int() ?: return null
    val categories = json["categories"].asArray().mapNotNull { c ->
      RemoteCategoryInfo(c["id"].string() ?: return@mapNotNull null, c["label"].string() ?: "", c["hint"].string() ?: "")
    }
    val groups = json["groups"].asArray().mapNotNull { g ->
      val action = g["action"]
      RemoteGroupInfo(
        id = g["id"].string() ?: return@mapNotNull null,
        statusKey = g["statusKey"].string() ?: "thinking",
        hint = g["hint"].string() ?: "",
        category = g["category"].string(),
        parent = g["parent"].string(),
        loadsWithCategory = g["default"].bool() ?: false,
        action = action.bool() ?: false,
        hasActionFlag = action.isBooleanFlag(),
      )
    }
    val tools = json["tools"].asArray().mapNotNull { t ->
      val confirmation = t["needsConfirmation"]
      val action = t["action"]
      RemoteToolInfo(
        name = t["name"].string() ?: return@mapNotNull null,
        group = t["group"].string() ?: return@mapNotNull null,
        description = t["description"].string() ?: "",
        parameters = (t["parameters"] as? JsonObject) ?: buildJsonObject { put("type", "object") },
        needsConfirmation = confirmation.bool() ?: false,
        longRunning = t["longRunning"].bool() ?: false,
        action = action.bool() ?: false,
        timeoutMillis = (t["timeoutMillis"] as? JsonPrimitive)?.content?.toLongOrNull(),
        hasActionFlag = action.isBooleanFlag(),
        hasConfirmationFlag = confirmation.isBooleanFlag(),
      )
    }
    return RemoteCatalog(
      protocol = protocol,
      authority = authority,
      packageName = packageName,
      appId = json["appId"].string() ?: packageName,
      domain = json["domain"].string() ?: json["appId"].string() ?: "app",
      appLabel = json["appLabel"].string() ?: packageName,
      appVersion = json["appVersion"].string() ?: "",
      hint = json["hint"].string(),
      vocabulary = json["vocabulary"].asArray().mapNotNull { it.string() },
      categories = categories,
      groups = groups,
      tools = tools,
    )
  }

  fun describeRequest(name: String, args: JsonObject, language: String): JsonObject = buildJsonObject {
    put("name", name)
    put("args", args)
    put("lang", language)
  }

  fun describeResponse(title: String?, detail: String?): JsonObject = buildJsonObject {
    title?.let { put("title", it) }
    detail?.let { put("detail", it) }
  }

  fun runRequest(name: String, args: JsonObject, confirmed: Boolean, requestId: String, language: String): JsonObject = buildJsonObject {
    put("name", name)
    put("args", args)
    put("confirmed", confirmed)
    put("requestId", requestId)
    put("lang", language)
  }

  /** Una risposta finita: testo, escalation, parti (file consegnati come URI). */
  fun resultResponse(text: String, escalate: Boolean, parts: List<RemotePart>): JsonObject = buildJsonObject {
    put("text", text)
    put("escalate", escalate)
    put("parts", buildJsonArray { parts.forEach { add(it.toJson()) } })
  }

  /** Un lavoro lungo avviato: il cliente lo segue con `status`. */
  fun jobResponse(jobId: String): JsonObject = buildJsonObject { put("jobId", jobId) }

  fun statusRequest(jobId: String): JsonObject = buildJsonObject { put("jobId", jobId) }

  fun statusResponse(state: String, detail: String?, progress: Double?, text: String?, escalate: Boolean, parts: List<RemotePart>): JsonObject = buildJsonObject {
    put("state", state)
    detail?.let { put("detail", it) }
    progress?.let { put("progress", it) }
    text?.let { put("text", it) }
    put("escalate", escalate)
    put("parts", buildJsonArray { parts.forEach { add(it.toJson()) } })
  }

  fun readyResponse(ready: Boolean, reason: String?): JsonObject = buildJsonObject {
    put("ready", ready)
    reason?.let { put("reason", it) }
  }

  fun errorResponse(message: String): JsonObject = buildJsonObject { put("error", message) }

  /** Un risultato di `run` o `status` letto dal cliente. */
  fun resultOf(json: JsonObject?): RemoteResult? {
    json ?: return null
    json["error"].string()?.let { return RemoteResult.Error(it) }
    json["jobId"].string()?.let { return RemoteResult.Job(it) }
    val state = json["state"].string()
    val parts = json["parts"].asArray().mapNotNull { RemotePart.of(it) }
    if (state != null) {
      return RemoteResult.Status(state, json["detail"].string(), json["progress"].double(), json["text"].string(), json["escalate"].bool() ?: false, parts, TypedResultCodec.decode(json["result"] as? JsonObject))
    }
    val text = json["text"].string() ?: return null
    return RemoteResult.Done(text, json["escalate"].bool() ?: false, parts, TypedResultCodec.decode(json["result"] as? JsonObject))
  }

  private fun JsonElement?.int(): Int? = (this as? JsonPrimitive)?.let { it.doubleOrNull?.toInt() ?: it.contentOrNull?.toIntOrNull() }
  private fun JsonElement?.isBooleanFlag(): Boolean = this is JsonPrimitive && !isString && booleanOrNull != null

  private fun JsonElement?.bool(): Boolean? = (this as? JsonPrimitive)?.let { it.booleanOrNull ?: it.contentOrNull?.toBooleanStrictOrNull() }
  private fun JsonElement?.double(): Double? = (this as? JsonPrimitive)?.doubleOrNull
  private val JsonPrimitive.contentOrNull: String? get() = if (isString || content.isNotEmpty()) content else null
}

data class RemoteCategoryInfo(val id: String, val label: String, val hint: String)

data class RemoteGroupInfo(
  val id: String,
  val statusKey: String,
  val hint: String,
  val category: String?,
  val parent: String?,
  val loadsWithCategory: Boolean,
  val action: Boolean,
  /** Il catalogo ha dichiarato [action] con un booleano JSON. */
  val hasActionFlag: Boolean,
) {
  constructor(
    id: String,
    statusKey: String,
    hint: String,
    category: String?,
    parent: String?,
    loadsWithCategory: Boolean,
    action: Boolean,
  ) : this(id, statusKey, hint, category, parent, loadsWithCategory, action, hasActionFlag = true)

  @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
  fun copy(
    id: String = this.id,
    statusKey: String = this.statusKey,
    hint: String = this.hint,
    category: String? = this.category,
    parent: String? = this.parent,
    loadsWithCategory: Boolean = this.loadsWithCategory,
    action: Boolean = this.action,
  ): RemoteGroupInfo = RemoteGroupInfo(id, statusKey, hint, category, parent, loadsWithCategory, action, hasActionFlag)
}

data class RemoteToolInfo(
  val name: String,
  val group: String,
  val description: String,
  val parameters: JsonObject,
  val needsConfirmation: Boolean,
  val longRunning: Boolean,
  val action: Boolean,
  val timeoutMillis: Long? = null,
  /** Il catalogo ha dichiarato [action] con un booleano JSON. */
  val hasActionFlag: Boolean,
  /** Il catalogo ha dichiarato [needsConfirmation] con un booleano JSON. */
  val hasConfirmationFlag: Boolean,
) {
  constructor(
    name: String,
    group: String,
    description: String,
    parameters: JsonObject,
    needsConfirmation: Boolean,
    longRunning: Boolean,
    action: Boolean,
    timeoutMillis: Long? = null,
  ) : this(name, group, description, parameters, needsConfirmation, longRunning, action, timeoutMillis,
    hasActionFlag = true, hasConfirmationFlag = true)

  @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
  fun copy(
    name: String = this.name,
    group: String = this.group,
    description: String = this.description,
    parameters: JsonObject = this.parameters,
    needsConfirmation: Boolean = this.needsConfirmation,
    longRunning: Boolean = this.longRunning,
    action: Boolean = this.action,
    timeoutMillis: Long? = this.timeoutMillis,
  ): RemoteToolInfo = RemoteToolInfo(name, group, description, parameters, needsConfirmation, longRunning, action,
    timeoutMillis, hasActionFlag, hasConfirmationFlag)
}

/** Il catalogo di un'app ospite, come lo vede il cliente. */
data class RemoteCatalog(
  val protocol: Int,
  val authority: String,
  val packageName: String,
  val appId: String,
  /** Il prefisso dei nomi dei tool e dei gruppi nel registry del cliente (`cv`, `meteo`, `bus`). */
  val domain: String,
  val appLabel: String,
  val appVersion: String,
  val hint: String?,
  val vocabulary: List<String>,
  val categories: List<RemoteCategoryInfo>,
  val groups: List<RemoteGroupInfo>,
  val tools: List<RemoteToolInfo>,
)

/** Un file consegnato da un tool ospite: un URI leggibile dal chiamante (grant temporaneo). */
data class RemotePart(val kind: String, val uri: String, val mime: String, val name: String?) {
  fun toJson(): JsonObject = buildJsonObject {
    put("kind", kind)
    put("uri", uri)
    put("mime", mime)
    name?.let { put("name", it) }
  }

  companion object {
    const val KIND_IMAGE = "image"
    const val KIND_DOCUMENT = "document"

    fun of(json: JsonElement?): RemotePart? {
      val kind = json["kind"].string() ?: return null
      val uri = json["uri"].string() ?: return null
      return RemotePart(kind, uri, json["mime"].string() ?: "application/octet-stream", json["name"].string())
    }
  }
}

sealed interface RemoteResult {
  data class Done(val text: String, val escalate: Boolean, val parts: List<RemotePart>, val result: dev.antigravity.fluidengine.ai.tools.ToolResultDetails? = null) : RemoteResult
  data class Job(val jobId: String) : RemoteResult
  data class Status(val state: String, val detail: String?, val progress: Double?, val text: String?, val escalate: Boolean, val parts: List<RemotePart>, val result: dev.antigravity.fluidengine.ai.tools.ToolResultDetails? = null) : RemoteResult
  data class Error(val message: String) : RemoteResult
}

/** Per i test e per chi vuole leggere un `parameters` senza il registry. */
fun JsonArray?.strings(): List<String> = this?.mapNotNull { (it as? JsonPrimitive)?.content } ?: emptyList()

@Suppress("unused")
private fun <C> keepAiToolImport(tool: AiTool<C>) = tool.name

/**
 * Negotiated transport features, available to app capability gates. No durable dedup capability exists.
 * R38 · FW-16 (1): [cardViews] elenca le viste [ToolCard] e le destinazioni `open` dichiarate dall'ospite quando la
 * capacita' [BridgeProtocol.CAP_CARD_VIEWS] e' stata negoziata; null per ospiti pre-R38.
 */
data class BridgeNegotiation(
  val protocol: Int = 1,
  val capabilities: Set<String> = emptySet(),
  val cardViews: ToolCardCapabilities? = null,
) {
  @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
  constructor(
    protocol: Int = 1,
    capabilities: Set<String> = emptySet(),
  ) : this(protocol, capabilities, cardViews = null)

  @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
  fun copy(
    protocol: Int = this.protocol,
    capabilities: Set<String> = this.capabilities,
  ): BridgeNegotiation = BridgeNegotiation(protocol, capabilities, cardViews)

  /** Vero se l'ospite ha negoziato [BridgeProtocol.CAP_CARD_VIEWS] con un elenco valido di viste. */
  val hasCardViews: Boolean get() = BridgeProtocol.CAP_CARD_VIEWS in capabilities && cardViews != null

  fun toJson(): JsonObject = buildJsonObject {
    put("protocol", protocol)
    put("capabilities", buildJsonArray { capabilities.forEach { add(JsonPrimitive(it)) } })
  }
}

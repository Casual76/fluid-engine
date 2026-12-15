package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.serialization.json.*

internal object AiAssistTranscribeWire {
  fun capabilities(c: AiAssistTranscribeCapabilities) = buildJsonObject {
    put("version", 1); put("ready", c.ready); put("reason", c.reason); put("currency", c.currency)
    put("where", JsonArray(c.where.map(::JsonPrimitive)))
    put("formats", JsonArray(c.formats.map(::JsonPrimitive)))
    put("maxBytes", c.maxBytes); put("maxDurationMillis", c.maxDurationMillis)
    put("queue", buildJsonObject {
      put("running", c.running); put("waiting", c.waiting); put("maxPerApp", AiAssistTranscribe.MaxWaiting)
    })
    put("cloud", buildJsonObject {
      put("ready", c.cloudReady); put("reason", c.cloudReason); put("freeOnly", c.freeOnly)
      put("timestamps", JsonArray(c.timestamps.map(::JsonPrimitive)))
      put("services", buildJsonArray {
        c.services.forEach { s -> add(buildJsonObject {
          put("service", s.service); put("model", s.model); put("timing", s.timing)
          put("cost", when {
            s.effectiveCost == "free" -> "free"
            s.price(1) == null -> "unknown"
            else -> "paid"
          })
          put("vocabulary", s.vocabulary); put("auto", s.auto)
        }) }
      })
    })
    c.device?.let { d ->
      put("device", buildJsonObject {
        put("ready", d.ready)
        put("reason", d.reason)
        d.install?.let { put("install", it) }
        put("model", d.model)
        put("languages", JsonArray(d.languages.map(::JsonPrimitive)))
        put("timing", d.timing)
        put("modes", JsonArray(d.modes.map(::JsonPrimitive)))
        put("auto", d.auto)
      })
    }
  }

  fun capabilitiesOf(o: JsonObject): AiAssistTranscribeCapabilities? = runCatching {
    val cloud = o.getValue("cloud").jsonObject
    val queue = o.getValue("queue").jsonObject
    val where = o.strings("where")
    require(AiAssistTranscribe.WhereCloud in where)
    val services = cloud.getValue("services").jsonArray.map { it.jsonObject.run {
      AiAssistTranscribeService(string("service")!!, string("model")!!, string("timing")!!, string("cost")!!,
        flag("vocabulary") == true, flag("auto") == true)
    } }
    val cloudReady = cloud.flag("ready") == true
    val cloudReason = cloud.string("reason")
    val device = if (AiAssistTranscribe.WhereDevice in where) {
      (o["device"] as? JsonObject)?.run {
        AiAssistTranscribeDeviceCapabilities(
          ready = flag("ready") == true,
          reason = string("reason"),
          install = string("install"),
          model = string("model") ?: AiAssistTranscribe.DefaultNanoModel,
          languages = if ("languages" in this) strings("languages") else AiAssistTranscribe.NanoLanguages,
          timing = string("timing") ?: "word",
          modes = if ("modes" in this) strings("modes") else listOf("verbatim", "clean"),
          auto = flag("auto") != false,
        )
      }
    } else null
    val ready = if ("ready" in o) o.flag("ready") == true else cloudReady
    val reason = if ("ready" in o) o.string("reason") else cloudReason
    AiAssistTranscribeCapabilities(
      services, o.string("currency")!!, cloud.flag("freeOnly") != false,
      ready, reason, queue.number("running")!!.toInt(), queue.number("waiting")!!.toInt(),
      device = device, cloudReady = cloudReady, cloudReason = cloudReason,
    )
  }.getOrNull()

  fun request(r: AiAssistTranscribeRequest, a: AiAssistTranscribeAudio) = buildJsonObject {
    put("protocol", 5); put("jobId", r.jobId); put("where", r.where)
    put("language", r.language); put("mode", r.mode); put("uiLanguage", r.uiLanguage)
    put("timestamps", r.timestamps); put("onWordsQuota", r.onWordsQuota)
    put("vocabulary", JsonArray(r.vocabulary.map(::JsonPrimitive)))
    put("audio", buildJsonObject {
      put("uri", a.uri); put("mime", r.mime); put("bytes", a.bytes)
      a.fingerprint?.let { put("fingerprint", it) }; r.durationMillis?.let { put("durationMillis", it) }
    })
    put("budget", buildJsonObject {
      r.budget.key?.let { put("key", it) }; r.budget.label?.let { put("label", it) }
      r.budget.maxMicros?.let { put("maxMicros", it) }; r.budget.currency?.let { put("currency", it) }
      put("onUnknownCharge", r.budget.onUnknownCharge)
    })
    put("ui", buildJsonObject { put("choices", r.ui.choices); put("bell", r.ui.bell) })
  }

  fun requestOf(pkg: String, o: JsonObject): Pair<AiAssistTranscribeRequest, AiAssistTranscribeAudio> {
    if (o.toString().length > 60_000) assistFail("too_large")
    val where = if ("where" in o) o.string("where") ?: assistFail("failed") else AiAssistTranscribe.WhereCloud
    if (where !in setOf(AiAssistTranscribe.WhereCloud, AiAssistTranscribe.WhereDevice)) assistFail("not_ready")
    val a = o["audio"] as? JsonObject ?: assistFail("audio_unreadable")
    val budget = o["budget"] as? JsonObject ?: if ("budget" in o) assistFail("budget_invalid") else JsonObject(emptyMap())
    val ui = o["ui"] as? JsonObject
    val bytes = a.number("bytes") ?: assistFail("audio_unreadable")
    if (bytes <= 0) assistFail("audio_unreadable")
    if (bytes > AiAssistTranscribe.MaxBytes) assistFail("audio_too_large")
    val uri = a.string("uri").orEmpty()
    AiAssistTranscribe.checkUri(pkg, uri)
    if ("durationMillis" in a && a.number("durationMillis") == null) assistFail("audio_unreadable")
    val fingerprint = a.string("fingerprint")
    if ("fingerprint" in a && fingerprint?.matches(Regex("[a-f0-9]{64}")) != true) assistFail("audio_unreadable")
    if (("maxMicros" in budget && budget.number("maxMicros") == null) ||
      ("key" in budget && budget.string("key").isNullOrBlank()) ||
      ("currency" in budget && budget.string("currency") == null)) assistFail("budget_invalid")
    val r = AiAssistTranscribeRequest(
      o.string("jobId").orEmpty(), a.string("mime").orEmpty(), a.number("durationMillis"),
      o.string("language") ?: "auto", o.string("mode") ?: "verbatim", vocabularyChecked(o.strings("vocabulary")),
      o.string("timestamps") ?: "word", o.string("onWordsQuota") ?: "ask",
      AiAssistTranscribeBudget(budget.string("key"), budget.string("label"), budget.number("maxMicros"),
        budget.string("currency"), budget.string("onUnknownCharge") ?: "stop"),
      AiAssistTranscribeUi(ui?.string("choices") ?: "pampai", ui?.flag("bell") == true), o.string("uiLanguage") ?: "en",
      where = where,
    )
    r.check()
    return r to AiAssistTranscribeAudio(uri, bytes, fingerprint)
  }

  fun status(s: AiAssistTranscriptionStatus, result: JsonObject? = null) = buildJsonObject {
    put("jobId", s.jobId); put("state", s.state); put("expiresAt", s.expiresAt); put("position", s.position)
    put("preparedMillis", s.preparedMillis); put("durationMillis", s.durationMillis)
    put("chunksDone", s.chunksDone); put("chunksTotal", s.chunksTotal); put("coveredMillis", s.coveredMillis)
    put("audioReleased", s.audioReleased); put("needsChoice", s.needsChoice); put("resultGone", s.resultGone)
    if (s.reason == "key_billing") s.service?.let { put("service", it) }
    s.estimatedMicros?.let { put("estimatedMicros", it) }
    s.decisionId?.let { put("decisionId", it) }
    s.reason?.let { put("reason", it) }; s.action?.let { put("action", it) }
    s.eligibleAt?.let { put("eligibleAt", it) }; s.answerIn?.let { put("answerIn", it) }
    s.confirmUri?.let { put("confirmUri", it) }; s.fallback?.let { put("fallback", it) }
    s.install?.let { put("install", it) }
    if (s.where != AiAssistTranscribe.WhereCloud) put("where", s.where)
    if (s.needsChoice) put("choices", JsonArray(s.choices.map(::JsonPrimitive)))
    result?.let { put("result", it) }
    s.receipt?.let { r ->
      val amounts = buildJsonObject {
        put("spentMicros", r.spentMicros); put("uncertainMicros", r.uncertainMicros)
        put("reservedMicros", r.reservedMicros); put("currency", r.currency); put("uncertainChunks", r.uncertainChunks)
      }
      amounts.forEach { (k, v) -> put(k, v) }
      put("receipt", buildJsonObject {
        amounts.forEach { (k, v) -> put(k, v) }; put("spent", r.spent); put("cost", r.cost); put("chunks", r.chunks); put("skippedChunks", r.skippedChunks)
      })
    }
  }

  fun statusOf(id: String, o: JsonObject): AiAssistTranscriptionStatus {
    AiAssistProtocol.errorOf(o)?.let {
      return AiAssistTranscriptionStatus(
        id, "refused", error = it.forTranscription(), expectedCurrency = o.string("expectedCurrency"),
        install = o.string("install"), where = o.string("where") ?: AiAssistTranscribe.WhereCloud,
      )
    }
    if (id != o.string("jobId")) assistFail("failed")
    val r = (o["receipt"] as? JsonObject)?.run {
      AiAssistTranscriptionReceipt(string("currency") ?: assistFail("failed"), number("spentMicros") ?: 0,
        number("reservedMicros") ?: 0, number("uncertainMicros") ?: 0, number("uncertainChunks")?.toInt() ?: 0,
        number("skippedChunks")?.toInt() ?: 0, number("chunks")?.toInt() ?: 0, flag("spent") == true, string("cost") ?: "unknown")
    }
    return AiAssistTranscriptionStatus(id, o.string("state") ?: assistFail("failed"), o.string("reason"),
      o.number("position")?.toInt(), o.number("preparedMillis") ?: 0, o.number("durationMillis"),
      o.number("chunksDone")?.toInt() ?: 0, o.number("chunksTotal")?.toInt() ?: 0, o.number("coveredMillis") ?: 0,
      o.flag("audioReleased") == true, o.number("eligibleAt"), o.number("expiresAt") ?: 0,
      o.strings("choices"), o.string("answerIn"), o.string("confirmUri"), o.string("fallback"), r,
      AiAssistResultRef.of(o["result"] as? JsonObject), o.flag("resultGone") == true, decisionId = o.string("decisionId"),
      estimatedMicros = o.number("estimatedMicros"), install = o.string("install"),
      where = o.string("where") ?: AiAssistTranscribe.WhereCloud,
      service = o.string("service")?.takeIf { o.string("reason") == "key_billing" && it.length in 1..64 })
  }
}

val AiAssistStatus.transcription: AiAssistTranscribeCapabilities?
  get() = blocks["transcribe"]?.let { AiAssistTranscribeWire.capabilitiesOf(it.content) }

val AiAssistStatus.correctionAvailable: Boolean get() = blocks["correct"]?.ready == true

package dev.antigravity.fluidengine.ai.bridge.assist

import java.util.TreeMap
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * R38 · P-39 · Codec JSON del filo per `assist_dictate_chunks`: blocco `dictateChunks` in `assist_scope`,
 * i 5 metodi (`dictate_session_open`, `_chunk`, `_close`, `_cancel`, `_status`) e gli eventi della sessione.
 */
internal object AiAssistDictateChunksWire {
  const val TYPE_CHUNK = "chunk"
  const val TYPE_BEHIND = "behind"
  const val TYPE_STYLED = "styled"
  const val TYPE_SESSION_DONE = "session_done"
  const val TYPE_FAILED = "failed"

  const val STATE_RECEIVED = "received"
  const val STATE_RAW = "raw"
  const val STATE_CLEAN = "clean"
  const val STATE_FIXED = "fixed"
  const val STATE_FAILED = "failed"

  // ── assist_scope.dictateChunks ───────────────────────────────────────────────────────────────────────────

  fun capabilitiesJson(c: AiAssistDictateChunksCapabilities): JsonObject = buildJsonObject {
    put("version", c.version)
    put("ready", c.ready)
    put("reason", c.reason)
    c.install?.let { put("install", it) }
    put("model", c.model)
    put("clean", c.clean)
    c.rtf?.takeIf { it.isFinite() }?.let { put("rtf", it) }
    put("languages", buildJsonArray { c.languages.forEach { add(JsonPrimitive(it)) } })
    put("auto", c.auto)
  }

  fun capabilitiesOf(o: JsonObject?): AiAssistDictateChunksCapabilities? {
    o ?: return null
    val version = o.intNumber("version") ?: return null
    if (version !in AiAssistDictateChunks.KnownVersions) return null
    val rtf = (o["rtf"] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull
    val languages = (o["languages"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
      ?: AiAssistTranscribe.NanoLanguages
    return AiAssistDictateChunksCapabilities(
      version = version,
      ready = o.flag("ready") == true,
      reason = o.string("reason")?.take(AiAssistProtocol.MaxReasonChars),
      install = o.string("install")?.take(AiAssistProtocol.MaxUriChars),
      model = o.string("model")?.take(200) ?: AiAssistTranscribe.DefaultNanoModel,
      clean = o.flag("clean") != false,
      rtf = rtf,
      languages = languages,
      auto = o.flag("auto") != false,
    )
  }

  // ── dictate_session_open ─────────────────────────────────────────────────────────────────────────────────

  fun openRequest(r: AiAssistDictateChunksOpenRequest): JsonObject = buildJsonObject {
    put("protocol", AiAssistProtocol.PROTOCOL_HISTORY)
    put("sessionId", r.sessionId)
    put("history", AiAssistRequest.HistoryNone)
    put("lang", r.uiLanguage)
    put(AiAssistDictateChunks.Block, buildJsonObject {
      put("language", r.language)
      put("style", r.style)
      r.instruction?.let { put("instruction", it) }
      put("raw", r.raw)
      if (r.vocabulary.isNotEmpty()) put("vocabulary", buildJsonArray { r.vocabulary.forEach { add(JsonPrimitive(it)) } })
      r.context?.let { ctx ->
        put("context", buildJsonObject {
          put("text", ctx.text)
          put("yes", AiAssistDictationProtocol.CONTEXT_YES)
        })
      }
    })
  }

  class OpenIn(
    val protocol: Int,
    val sessionId: String,
    val history: String?,
    val uiLanguage: String,
    val language: String?,
    val style: String?,
    val instruction: String?,
    val raw: Boolean,
    val vocabularySent: Boolean,
    val vocabulary: List<String>?,
    val contextSent: Boolean,
    val contextText: String?,
    val contextYes: String?,
  )

  fun openOf(json: JsonObject?): OpenIn? {
    json ?: return null
    val sessionId = json.string("sessionId") ?: return null
    val body = json[AiAssistDictateChunks.Block] as? JsonObject ?: return null
    val vocabElem = body["vocabulary"]
    val vocab = if (vocabElem == null) emptyList() else {
      val arr = vocabElem as? JsonArray
      if (arr != null && arr.all { it is JsonPrimitive && it.isString }) arr.map { it.jsonPrimitive.content } else null
    }
    val ctxElem = body["context"]
    val ctx = ctxElem as? JsonObject
    val proto = if (json["protocol"] == null) 0 else (json.intNumber("protocol") ?: return null)
    return OpenIn(
      protocol = proto,
      sessionId = sessionId,
      history = json.string("history"),
      uiLanguage = json.string("lang") ?: "en",
      language = body.string("language"),
      style = body.string("style") ?: AiAssistDictation.StyleClean,
      instruction = body.string("instruction"),
      raw = body.flag("raw") == true,
      vocabularySent = vocabElem != null,
      vocabulary = vocab,
      contextSent = ctxElem != null,
      contextText = ctx?.string("text"),
      contextYes = ctx?.string("yes"),
    )
  }

  fun openResponse(requestId: String, sessionId: String, device: AiAssistDictateChunksDeviceInfo): JsonObject = buildJsonObject {
    put("requestId", requestId)
    put("sessionId", sessionId)
    put("device", buildJsonObject {
      put("model", device.model)
      device.rtf?.takeIf { it.isFinite() }?.let { put("rtf", it) }
      put("clean", device.clean)
      put("targetMillis", device.targetMillis)
      put("maxMillis", device.maxMillis)
      put("minMillis", device.minMillis)
    })
  }

  class OpenOut(val requestId: String, val sessionId: String, val device: AiAssistDictateChunksDeviceInfo)

  fun openResponseOf(json: JsonObject?): OpenOut? {
    json ?: return null
    val requestId = json.string("requestId") ?: return null
    val sessionId = json.string("sessionId") ?: return null
    val dev = json["device"] as? JsonObject ?: return null
    val model = dev.string("model") ?: AiAssistTranscribe.DefaultNanoModel
    val rtf = (dev["rtf"] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull
    val clean = dev.flag("clean") != false
    val targetMillis = dev.number("targetMillis") ?: AiAssistDictateChunks.DefaultTargetMillis
    val maxMillis = dev.number("maxMillis") ?: AiAssistDictateChunks.MaxChunkMillis
    val minMillis = dev.number("minMillis") ?: AiAssistDictateChunks.MinChunkMillis
    return OpenOut(requestId, sessionId, AiAssistDictateChunksDeviceInfo(model, rtf, clean, targetMillis, maxMillis, minMillis))
  }

  // ── dictate_session_chunk / close / cancel / status ──────────────────────────────────────────────────────

  fun chunkRequest(
    sessionId: String,
    index: Int,
    startMillis: Long,
    endMillis: Long,
    last: Boolean,
    uri: String,
    mime: String,
    size: Long,
  ): JsonObject = buildJsonObject {
    put("protocol", AiAssistProtocol.PROTOCOL_HISTORY)
    put("sessionId", sessionId)
    put("index", index)
    put("startMillis", startMillis)
    put("endMillis", endMillis)
    put("last", last)
    put("audio", buildJsonObject {
      put("uri", uri)
      put("mime", mime)
      put("size", size)
    })
  }

  class ChunkIn(
    val protocol: Int,
    val sessionId: String,
    val index: Int,
    val startMillis: Long,
    val endMillis: Long,
    val last: Boolean,
    val uri: String,
    val mime: String,
    val size: Long,
  )

  fun chunkOf(json: JsonObject?): ChunkIn? {
    json ?: return null
    val sessionId = json.string("sessionId") ?: return null
    val index = json.intNumber("index") ?: return null
    val startMillis = json.number("startMillis") ?: return null
    val endMillis = json.number("endMillis") ?: return null
    val audio = json["audio"] as? JsonObject ?: return null
    val uri = audio.string("uri")?.take(AiAssistProtocol.MaxUriChars) ?: return null
    val mime = audio.string("mime")?.take(120) ?: return null
    val size = audio.number("size") ?: return null
    val proto = if (json["protocol"] == null) AiAssistProtocol.PROTOCOL_HISTORY else (json.intNumber("protocol") ?: return null)
    return ChunkIn(
      protocol = proto,
      sessionId = sessionId,
      index = index,
      startMillis = startMillis,
      endMillis = endMillis,
      last = json.flag("last") == true,
      uri = uri,
      mime = mime,
      size = size,
    )
  }

  fun closeRequest(sessionId: String): JsonObject = buildJsonObject {
    put("protocol", AiAssistProtocol.PROTOCOL_HISTORY)
    put("sessionId", sessionId)
  }

  fun cancelRequest(sessionId: String): JsonObject = buildJsonObject {
    put("protocol", AiAssistProtocol.PROTOCOL_HISTORY)
    put("sessionId", sessionId)
  }

  fun statusRequest(sessionId: String, after: Long = 0L): JsonObject = buildJsonObject {
    put("protocol", AiAssistProtocol.PROTOCOL_HISTORY)
    put("sessionId", sessionId)
    put("after", after)
  }

  // ── eventi della sessione ────────────────────────────────────────────────────────────────────────────────

  fun wordsJson(words: List<AiAssistTimedWord>): JsonArray = buildJsonArray {
    words.forEach { w ->
      add(buildJsonObject {
        put("text", w.text)
        put("startMillis", w.startMillis)
        put("endMillis", w.endMillis)
        w.confidence?.let { put("confidence", it) }
      })
    }
  }

  fun wordsOf(array: JsonArray?): List<AiAssistTimedWord> = array.orEmpty().mapNotNull { elem ->
    val o = elem as? JsonObject ?: return@mapNotNull null
    val text = o.string("text") ?: return@mapNotNull null
    val start = o.number("startMillis") ?: return@mapNotNull null
    val end = o.number("endMillis") ?: return@mapNotNull null
    val conf = (o["confidence"] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull
    if (start < 0L || end < start) return@mapNotNull null
    AiAssistTimedWord(text, start, end, conf?.takeIf { it in 0.0..1.0 })
  }

  fun batch(requestId: String, sessionId: String, events: List<AiAssistDictateChunksEvent>): String = buildJsonObject {
    put("requestId", requestId)
    put("sessionId", sessionId)
    put("events", buildJsonArray { events.forEach { add(it.toJson()) } })
  }.toString()

  class Batch(val requestId: String, val sessionId: String, val events: List<AiAssistDictateChunksEvent>)

  fun batchOf(text: String?): Batch? {
    val json = AiAssistProtocol.parse(text) ?: return null
    val reqId = json.string("requestId") ?: return null
    val sid = json.string("sessionId") ?: return null
    val arr = json["events"] as? JsonArray ?: return null
    return Batch(reqId, sid, eventsOf(arr))
  }

  fun eventsOf(array: JsonArray?): List<AiAssistDictateChunksEvent> =
    array.orEmpty().mapNotNull { AiAssistDictateChunksEvent.of(it as? JsonObject) }
}

/** Evento della sessione `assist_dictate_chunks` numerato da `seq` (da 1, senza buchi). */
internal data class AiAssistDictateChunksEvent(
  val seq: Long,
  val type: String,
  val state: String? = null,
  val index: Int? = null,
  val bytes: Long? = null,
  val startMillis: Long? = null,
  val endMillis: Long? = null,
  val text: String? = null,
  val words: List<AiAssistTimedWord> = emptyList(),
  val empty: Boolean? = null,
  val code: String? = null,
  val waiting: Int? = null,
  val chunks: Int? = null,
  val failed: List<Int> = emptyList(),
  val rtf: Double? = null,
) {
  val terminal: Boolean get() = type == AiAssistDictateChunksWire.TYPE_SESSION_DONE || type == AiAssistDictateChunksWire.TYPE_FAILED

  fun toJson(): JsonObject = buildJsonObject {
    put("seq", seq)
    put("type", type)
    state?.let { put("state", it) }
    index?.let { put("index", it) }
    bytes?.let { put("bytes", it) }
    startMillis?.let { put("startMillis", it) }
    endMillis?.let { put("endMillis", it) }
    text?.let { put("text", it) }
    if (type == AiAssistDictateChunksWire.TYPE_CHUNK && (state == AiAssistDictateChunksWire.STATE_CLEAN || state == AiAssistDictateChunksWire.STATE_FIXED)) {
      put("words", AiAssistDictateChunksWire.wordsJson(words))
    }
    empty?.let { put("empty", it) }
    code?.let { put("code", it) }
    waiting?.let { put("waiting", it) }
    chunks?.let { put("chunks", it) }
    if (type == AiAssistDictateChunksWire.TYPE_SESSION_DONE) {
      put("failed", buildJsonArray { failed.forEach { add(JsonPrimitive(it)) } })
      rtf?.takeIf { it.isFinite() }?.let { put("rtf", it) }
    }
  }

  override fun toString(): String = "AiAssistDictateChunksEvent(seq=$seq, type=$type, state=$state, index=$index)"

  companion object {
    fun of(json: JsonObject?): AiAssistDictateChunksEvent? {
      json ?: return null
      val seq = json.number("seq") ?: return null
      val type = json.string("type") ?: return null
      val failed = (json["failed"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.intOrNull }
      val rtf = (json["rtf"] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull
      return AiAssistDictateChunksEvent(
        seq = seq,
        type = type,
        state = json.string("state"),
        index = json.intNumber("index"),
        bytes = json.number("bytes"),
        startMillis = json.number("startMillis"),
        endMillis = json.number("endMillis"),
        text = json.string("text"),
        words = AiAssistDictateChunksWire.wordsOf(json["words"] as? JsonArray),
        empty = json.flag("empty"),
        code = json.string("code"),
        waiting = json.intNumber("waiting"),
        chunks = json.intNumber("chunks"),
        failed = failed,
        rtf = rtf,
      )
    }
  }
}

/** Lettura di un intero JSON senza troncamento silenzioso Int64 -> Int32 (rifiuta valori fuori range Int). */
internal fun JsonObject.intNumber(key: String): Int? =
  number(key)?.takeIf { it in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong() }?.toInt()

/** Ricompone gli eventi `assist_dictate_chunks` in ordine di `seq`, scartando i doppioni. */
internal class AiAssistDictateChunksAssembler(
  sessionId: String,
  initialLast: Long = 0L,
) {
  var progress: AiAssistDictateChunksProgress = AiAssistDictateChunksProgress(sessionId)
    private set

  var last: Long = initialLast.coerceAtLeast(0L)
    private set

  val finished: Boolean get() = progress.finished

  private val waiting = TreeMap<Long, AiAssistDictateChunksEvent>()
  private val chunksByIndex = TreeMap<Int, AiAssistDictateChunksChunkResult>()

  fun add(
    events: List<AiAssistDictateChunksEvent>,
    onApplied: ((AiAssistDictateChunksEvent) -> Unit)? = null,
  ): Boolean {
    var changed = false
    for (e in events) if (e.seq > last) waiting[e.seq] = e
    while (true) {
      val next = waiting.remove(last + 1) ?: break
      last = next.seq
      if (!progress.finished) {
        progress = apply(progress, next)
        onApplied?.invoke(next)
        changed = true
      }
    }
    return changed
  }

  fun markDone(chunks: Int? = null): Boolean {
    if (progress.finished) return false
    progress = progress.copy(
      totalChunks = chunks ?: progress.totalChunks,
      done = true,
    )
    return true
  }

  fun fail(error: AiAssistError): Boolean {
    if (progress.finished) return false
    progress = progress.copy(error = error)
    return true
  }

  fun cancel(): Boolean {
    if (progress.finished) return false
    progress = progress.copy(cancelled = true)
    return true
  }

  private fun apply(p: AiAssistDictateChunksProgress, e: AiAssistDictateChunksEvent): AiAssistDictateChunksProgress = when (e.type) {
    AiAssistDictateChunksWire.TYPE_CHUNK -> {
      val idx = e.index ?: return p
      val cur = chunksByIndex[idx] ?: AiAssistDictateChunksChunkResult(idx)
      val updated = when (e.state) {
        AiAssistDictateChunksWire.STATE_RECEIVED -> cur.copy(receivedBytes = e.bytes ?: 0L)
        AiAssistDictateChunksWire.STATE_RAW -> cur.copy(rawText = e.text)
        AiAssistDictateChunksWire.STATE_CLEAN -> cur.copy(
          startMillis = e.startMillis ?: cur.startMillis,
          endMillis = e.endMillis ?: cur.endMillis,
          text = e.text.orEmpty(),
          words = e.words,
          empty = e.empty == true,
        )
        AiAssistDictateChunksWire.STATE_FIXED -> cur.copy(
          startMillis = e.startMillis ?: cur.startMillis,
          endMillis = e.endMillis ?: cur.endMillis,
          text = e.text ?: cur.text,
          words = e.words,
          fixed = true,
        )
        AiAssistDictateChunksWire.STATE_FAILED -> cur.copy(
          startMillis = e.startMillis ?: cur.startMillis,
          endMillis = e.endMillis ?: cur.endMillis,
          failedCode = e.code?.takeIf { it in AiAssistError.Codes } ?: AiAssistError.Failed,
        )
        else -> cur
      }
      chunksByIndex[idx] = updated
      p.copy(chunks = chunksByIndex.values.toList())
    }
    AiAssistDictateChunksWire.TYPE_BEHIND -> p.copy(waitingBehind = e.waiting)
    AiAssistDictateChunksWire.TYPE_STYLED -> p.copy(styledText = e.text)
    AiAssistDictateChunksWire.TYPE_SESSION_DONE -> p.copy(
      totalChunks = e.chunks ?: chunksByIndex.size,
      failedIndices = e.failed,
      rtf = e.rtf,
      done = true,
    )
    AiAssistDictateChunksWire.TYPE_FAILED -> {
      val code = e.code?.takeIf { it in AiAssistError.Codes && it != AiAssistError.FileSensitive } ?: AiAssistError.Failed
      if (code == AiAssistError.Cancelled) p.copy(cancelled = true)
      else p.copy(error = AiAssistError(code))
    }
    else -> p
  }
}

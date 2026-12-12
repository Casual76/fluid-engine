package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiErrorMapper
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.MultipartBody
import dev.antigravity.fluidengine.ai.net.asArray
import dev.antigravity.fluidengine.ai.net.double
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import java.io.File
import java.util.Base64
import java.util.Locale
import kotlin.math.roundToLong
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Il trasporto ha già registrato lo stato HTTP e i consumi. Un errore nel corpo ha un codice distinto. */
internal fun checkMediaError(body: JsonElement?, headers: Map<String, String>, fallback: String) {
  val error = body["error"]?.takeUnless { it is JsonNull } ?: return
  val code = error["code"].string()?.toIntOrNull()
  if (code != null && code in 400..599) {
    throw AiErrorMapper.map(code, headers.mapValues { listOf(it.value) }, body.toString())
  }
  throw AiErrorMapper.inBandError(error, fallback)
}

/** Il rifiuto della lingua deve arrivare all’ospite senza diventare un ripiego automatico. */
internal suspend fun ProviderWireAttempt.transcription(block: suspend ProviderWireAttempt.() -> Transcript): Transcript =
  execute {
    try {
      block()
    } catch (e: AiError.BadRequest) {
      val detail = e.message.orEmpty().lowercase()
      if (e.code in setOf(400, 422) && "language" in detail &&
        listOf("unsupported", "not supported", "invalid", "not available").any { it in detail }) {
        throw AiError.BadRequest(e.code, "language_unsupported", providerMessage = null)
      }
      throw e
    }
  }

/** Multipart OpenAI per Groq e OpenRouter. Voxtral 3 ammette solo segmenti, anche se si chiedono parole. */
internal suspend fun AiHttp.transcribeMultipart(
  id: ProviderId,
  base: String,
  headers: Map<String, String>,
  audio: File,
  mime: String,
  options: TranscribeOptions,
  keywords: List<String>? = null,
): Transcript {
  val timed = options.timestamps != TranscriptionTiming.NONE
  val fields = buildList {
    add("model" to options.model)
    options.languageHint()?.let { add("language" to it.substringBefore('-')) }
    val hint = options.prompt?.takeIf { it.isNotBlank() }?.take(GroqProvider.PROMPT_MAX_CHARS)
    if (id == ProviderId.MISTRAL) {
      if (options.languageHint() == null) add("return_language" to "true")
      if (timed) add("timestamp_granularities" to "segment")
      hint?.let { add("context_bias" to it) }
    } else {
      add("temperature" to "0")
      add("response_format" to if (timed) "verbose_json" else "json")
      if (timed) {
        if (options.timestamps == TranscriptionTiming.WORD) add("timestamp_granularities[]" to "word")
        if (id == ProviderId.GROQ || options.timestamps == TranscriptionTiming.SEGMENT) add("timestamp_granularities[]" to "segment")
      }
      if (keywords != null) keywords.forEach { add("keyterms[]" to it) }
      else hint?.let { add("prompt" to it) }
    }
  }
  val parts = MultipartBody.build(fields, "file", audio.name, mime)
  val bytes = audio.length()
  return ProviderWireAttempt.beginTranscription(id, options.model, parts.contentLength(bytes), bytes).transcription {
    val result = postMultipart("$base/audio/transcriptions", headers, parts, audio, bytes, onResponse = this::response,
      onErrorBody = { usage = OpenAiCompatCodec.usage(it["usage"]) })
    usage = OpenAiCompatCodec.usage(result.body["usage"])
    TranscriptionCodec.parse(result.body, options, usage, id, result.headers)
  }
}

internal fun TranscribeOptions.languageHint() = language?.trim()?.replace('_', '-')?.takeUnless { it.isEmpty() || it == "auto" }

internal fun JsonElement?.textValue(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

internal object TranscriptionCodec {
  /** Whisper può restituire il nome inglese. La lingua chiesta non è mai una prova di quella rilevata. */
  private val languages by lazy {
    Locale.getISOLanguages().associateBy { Locale.forLanguageTag(it).getDisplayLanguage(Locale.ENGLISH).lowercase(Locale.ROOT) }
  }

  private fun language(raw: String?): String? {
    val tag = raw?.trim()?.lowercase(Locale.ROOT)?.replace('_', '-') ?: return null
    languages[tag]?.let { return it }
    if (tag == "auto" || tag.substringBefore('-').length !in 2..3) return null
    return runCatching { Locale.Builder().setLanguageTag(tag).build().toLanguageTag() }.getOrNull()?.takeUnless { it == "und" }
  }

  private fun millis(value: JsonElement?): Long? = value.string()?.removeSuffix("s")?.toDoubleOrNull()
    ?.takeIf { it.isFinite() && it >= 0 && it < Long.MAX_VALUE / 1000.0 }?.let { (it * 1000).roundToLong() }

  private fun word(item: JsonElement, utf8: ByteArray? = null): TranscriptWord? {
    // Gli indici di word_info sono byte UTF-8. Gli indici di una String Kotlin sarebbero unità UTF-16.
    val raw = item["word"].textValue() ?: item["text"].textValue() ?: utf8?.let {
      val begin = item["start_index"].string()?.toIntOrNull() ?: return null
      val end = item["end_index"].string()?.toIntOrNull() ?: return null
      if (begin < 0 || end <= begin || end > it.size) return null
      it.decodeToString(begin, end)
    }
    val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val start = millis(item["start"] ?: item["start_offset"]) ?: return null
    val end = millis(item["end"] ?: item["end_offset"]) ?: return null
    return if (end < start) null else TranscriptWord(text, start, end)
  }

  private fun fromWords(text: String, words: List<TranscriptWord>) =
    TranscriptSegment(text, words.minOf { it.startMillis }, words.maxOf { it.endMillis }, words)

  fun parse(body: JsonElement?, options: TranscribeOptions, usage: Usage?, provider: ProviderId? = null): Transcript =
    parse(body, options, usage, provider, emptyMap())

  fun parse(body: JsonElement?, options: TranscribeOptions, usage: Usage?, provider: ProviderId?, headers: Map<String, String>): Transcript {
    checkMediaError(body, headers, "transcription_error")
    val text = body["text"].textValue()?.trim() ?: throw AiError.Parse("transcription_no_text")
    val words = body["words"].asArray().mapNotNull { word(it) }
    val segments = body["segments"].asArray().mapNotNull { item ->
      val start = millis(item["start"]) ?: return@mapNotNull null
      val end = millis(item["end"]) ?: return@mapNotNull null
      if (end < start) return@mapNotNull null
      TranscriptSegment(item["text"].textValue().orEmpty().trim(), start, end, item["words"].asArray().mapNotNull { word(it) })
    }
    // I due elenchi hanno arrotondamenti diversi. Ogni parola appartiene a un solo segmento, anche al confine.
    val timed = when {
      words.isEmpty() -> segments
      segments.isEmpty() -> listOf(fromWords(text, words))
      else -> {
        val groups = List(segments.size) { mutableListOf<TranscriptWord>() }
        var first = 0
        var left = -1
        for (word in words.sortedBy { it.startMillis }) {
          // Il precedente resta candidato anche nel silenzio. Un estremo coincidente è ancora in gara.
          while (first < segments.size && segments[first].endMillis < word.startMillis) {
            if (left < 0 || segments[first].endMillis > segments[left].endMillis) left = first
            first++
          }
          var best = left
          var overlap = if (left < 0) Long.MIN_VALUE else segments[left].endMillis - word.startMillis
          // Intersezione positiva oppure distanza negativa. A parità vince il primo, anche per un istante.
          for (index in first..segments.lastIndex) {
            val segment = segments[index]
            val shared = minOf(segment.endMillis, word.endMillis) - maxOf(segment.startMillis, word.startMillis)
            if (shared > overlap) {
              best = index
              overlap = shared
            }
            if (segment.startMillis >= word.endMillis) break
          }
          groups[best].add(word)
        }
        segments.mapIndexed { i, segment -> segment.copy(words = groups[i].ifEmpty { segment.words }) }
      }
    }
    val hint = language(options.languageHint())?.substringBefore('-')
    val reported = language(body["language"].textValue())
    val detected = reported?.takeUnless { provider == ProviderId.OPENROUTER && it.substringBefore('-') == hint }
    return Transcript(text, options.language, timed,
      millis(body["duration"]) ?: millis(body["usage"]["seconds"]) ?: millis(body["usage"]["prompt_audio_seconds"]),
      detected, OpenAiCompatCodec.servedModel(body), usage)
  }

  fun geminiBody(audio: ByteArray, mime: String, options: TranscribeOptions) = buildJsonObject {
    put("model", options.model.removePrefix("models/"))
    put("store", false)
    put("input", buildJsonArray {
      add(buildJsonObject {
        put("type", "audio")
        put("mime_type", mime)
        put("data", Base64.getEncoder().encodeToString(audio))
      })
    })
    put("generation_config", buildJsonObject {
      put("transcription_config", buildJsonObject {
        options.languageHint()?.let { put("language_codes", buildJsonArray { add(it) }) }
        val timed = options.timestamps != TranscriptionTiming.NONE
        put("mode", buildJsonObject {
          put("type", "verbatim")
          if (timed) put("timestamp_granularities", buildJsonArray { add("word") })
        })
        if (!timed) {
          val terms = options.prompt.orEmpty().split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.take(1000)
          if (terms.isNotEmpty()) put("custom_vocabulary", buildJsonArray { terms.forEach { add(it) } })
        }
      })
    })
  }

  fun geminiUsage(node: JsonElement?): Usage? {
    val input = node["total_input_tokens"].double()?.toInt()
    val output = node["total_output_tokens"].double()?.toInt()
    val total = node["total_tokens"].double()?.toInt()
    val cost = node["cost"].double()?.takeIf { it.isFinite() && it >= 0.0 }
    if (input == null && output == null && total == null && cost == null) return null
    return Usage(input ?: 0, output ?: 0, total ?: ((input ?: 0) + (output ?: 0)), costUsd = cost)
  }

  fun gemini(body: JsonElement?, options: TranscribeOptions, usage: Usage?): Transcript =
    gemini(body, options, usage, emptyMap())

  fun gemini(body: JsonElement?, options: TranscribeOptions, usage: Usage?, headers: Map<String, String>): Transcript {
    checkMediaError(body, headers, "transcription_error")
    if (body["status"].string()?.let { it != "completed" } == true) throw AiError.Parse("transcription_incomplete")
    val outputs = body["steps"].asArray().filter { it["type"].string() == "model_output" }
      .flatMap { it["content"].asArray() }.ifEmpty { body["outputs"].asArray() }
      .filter { it["type"].string() == "text" }
    if (outputs.isEmpty() || outputs.any { it["text"].textValue() == null }) throw AiError.Parse("transcription_no_text")
    var detected: String? = null
    val segments = outputs.mapNotNull { output ->
      val annotations = output["annotations"].asArray().filter { it["type"].string() == "word_info" }
      if (detected == null) detected = annotations.firstNotNullOfOrNull { language(it["language_code"].string()) }
      val bytes = output["text"].string().orEmpty().toByteArray()
      val words = annotations.mapNotNull { word(it, bytes) }
      if (words.isEmpty()) null else fromWords(output["text"].string().orEmpty(), words)
    }
    return Transcript(outputs.joinToString("") { it["text"].string().orEmpty() }.trim(), options.language, segments,
      millis(body["duration"]), detected, OpenAiCompatCodec.servedModel(body), usage)
  }
}

package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

data class AiAssistTimedWord(val text: String, val startMillis: Long, val endMillis: Long, val confidence: Double? = null) {
  init { require(startMillis in 0..endMillis && (confidence == null || confidence in 0.0..1.0)) }
  override fun toString() = "AiAssistTimedWord()"
}

data class AiAssistTimedSegment(
  val startMillis: Long,
  val endMillis: Long,
  val text: String,
  val words: List<AiAssistTimedWord> = emptyList(),
  val noSpeechProb: Double? = null,
  val avgLogProb: Double? = null,
  val chunk: Int = 0,
) {
  init {
    require(startMillis in 0..endMillis && (noSpeechProb == null || noSpeechProb in 0.0..1.0))
    require(avgLogProb == null || avgLogProb.isFinite())
  }
  override fun toString() = "AiAssistTimedSegment(words=${words.size})"
}

data class AiAssistTranscriptionChunk(
  val index: Int, val startMillis: Long, val endMillis: Long, val status: String,
  val service: String? = null, val model: String? = null, val timing: String? = null, val text: String? = null,
) {
  init {
    require(index >= 0 && startMillis in 0 until endMillis && status in setOf("done", "skipped", "unresolved", "missing"))
    require(status != "done" || (text != null && timing in AiAssistTranscribe.Timings))
  }
  override fun toString() = "AiAssistTranscriptionChunk(index=$index)"
}

/** Il testo attestato non viene ricostruito dalle parole. I tempi sono assoluti, mai interpolati. */
class AiAssistTranscriptionResult(
  val jobId: String,
  val complete: Boolean,
  val durationMillis: Long,
  val language: String?,
  val languageSource: String,
  val chunks: List<AiAssistTranscriptionChunk>,
  val segments: List<AiAssistTimedSegment>,
) {
  val languageDetected get() = languageSource == "service"
  val timing = chunks.mapNotNull { it.timing }.minByOrNull { AiAssistTranscribe.Timings.indexOf(it) } ?: "none"
  val text = chunks.mapNotNull { it.text }.joinToString("\n\n")
  val noSpeech = complete && chunks.all { it.status == "done" && it.text.isNullOrBlank() } && segments.isEmpty()
  init {
    require(AiAssistDictation.validOpId(jobId) && durationMillis in (if (complete) 1L else 0L)..AiAssistTranscribe.MaxDurationMillis)
    require(languageSource in setOf("service", "requested", "detected_text", "unknown"))
    require(language == null || AiAssistWriting.validLanguage(language))
    require(chunks.all { it.endMillis <= durationMillis } && chunks.zipWithNext().all { (a,b) -> a.index < b.index && a.endMillis <= b.startMillis })
    val done = chunks.filter { it.status == "done" }.mapTo(hashSetOf()) { it.index }
    require(segments.all { it.chunk in done } && segments.zipWithNext().all { (a,b) -> a.startMillis <= b.startMillis })
  }

  fun json(): String = buildJsonObject {
    put("version", 1); put("jobId", jobId); put("complete", complete); put("durationMillis", durationMillis)
    put("language", language); put("languageSource", languageSource); put("languageDetected", languageDetected)
    put("noSpeech", noSpeech); put("timing", timing); put("text", text)
    put("chunks", buildJsonArray {
      chunks.forEach { c -> add(buildJsonObject {
        put("index", c.index); put("startMillis", c.startMillis); put("endMillis", c.endMillis); put("status", c.status)
        c.service?.let { put("service", it) }; c.model?.let { put("model", it) }
        c.timing?.let { put("timing", it) }; c.text?.let { put("text", it) }
      }) }
    })
    put("segments", buildJsonArray {
      segments.forEach { s -> add(buildJsonObject {
        put("chunk", s.chunk); put("startMillis", s.startMillis); put("endMillis", s.endMillis); put("text", s.text)
        s.noSpeechProb?.let { put("noSpeechProb", it) }; s.avgLogProb?.let { put("avgLogProb", it) }
        put("words", buildJsonArray {
          s.words.forEach { w -> add(buildJsonObject {
            put("startMillis", w.startMillis); put("endMillis", w.endMillis); put("text", w.text)
            w.confidence?.let { put("confidence", it) }
          }) }
        })
      }) }
    })
  }.toString()

  override fun toString() = "AiAssistTranscriptionResult(complete=$complete)"
  companion object {
    /** Una versione diversa, tempi errati o un contenuto incoerente non entrano nella trascrizione. */
    fun parse(json: String): AiAssistTranscriptionResult = try {
      val o = Json.parseToJsonElement(json).jsonObject
      require(o.number("version") == 1L)
      fun JsonObject.decimal(key: String) = get(key)?.jsonPrimitive?.doubleOrNull
      fun JsonObject.index(key: String) = getValue(key).jsonPrimitive.int
      val chunks = o.getValue("chunks").jsonArray.map { it.jsonObject.run {
        AiAssistTranscriptionChunk(index("index"), number("startMillis")!!, number("endMillis")!!, string("status")!!,
          string("service"), string("model"), string("timing"), string("text"))
      } }
      val segments = o.getValue("segments").jsonArray.map { it.jsonObject.run {
        val words = getValue("words").jsonArray.map { it.jsonObject.run {
          AiAssistTimedWord(string("text")!!, number("startMillis")!!, number("endMillis")!!, decimal("confidence"))
        } }
        AiAssistTimedSegment(number("startMillis")!!, number("endMillis")!!, string("text")!!, words,
          decimal("noSpeechProb"), decimal("avgLogProb"), index("chunk"))
      } }
      AiAssistTranscriptionResult(o.string("jobId")!!, o.flag("complete")!!, o.number("durationMillis")!!,
        o.string("language"), o.string("languageSource")!!, chunks, segments).also {
        require(it.text == o.string("text") && it.timing == o.string("timing"))
      }
    } catch (_: Exception) { assistFail(AiAssistError.InvalidOutput) }
  }
}

/** Il lettore P-31a verifica proprietario, lunghezza e SHA-256 prima del parser. */
suspend fun AiAssistResultReader.readTranscription(status: AiAssistTranscriptionStatus, directory: File): AiAssistTranscriptionResult =
  withContext(Dispatchers.IO) {
    val ref = status.result ?: assistFail(AiAssistError.ResultGone)
    if (ref.kind != AiAssistResult.KindTranscript || ref.mime != "application/json") assistFail(AiAssistError.InvalidOutput)
    val file = File.createTempFile("transcript-", ".json", directory)
    try {
      copyTo(ref, file)?.let { throw AiAssistException(it) }
      AiAssistTranscriptionResult.parse(file.readText()).also { if (it.jobId != status.jobId) assistFail(AiAssistError.FileChanged) }
    } finally { file.delete() }
  }

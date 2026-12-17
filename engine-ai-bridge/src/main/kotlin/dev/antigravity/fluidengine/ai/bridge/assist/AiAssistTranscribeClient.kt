package dev.antigravity.fluidengine.ai.bridge.assist

import android.content.Context
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.*

/** Il rifiuto esplicito chiude soltanto il gettone creato per questa richiesta. */
private class FileRequest(
  val onRefused: () -> Unit,
  val build: (AiAssistHostInfo) -> JsonObject,
) : (AiAssistHostInfo) -> JsonObject by build

private suspend fun AiAssistClient.jobCall(
  id: String,
  method: String,
  event: ((String) -> Unit)? = null,
  request: (AiAssistHostInfo) -> JsonObject,
): AiAssistTranscriptionStatus = try {
  withFeature(AiAssistFeatures.Transcribe) { host, connection ->
    val answer = connection.call(method, request(host), event)
    if (answer === AiAssistReply.Denied && request is FileRequest) request.onRefused()
    val json = (answer as? AiAssistReply.Ok)?.json ?: throw AiAssistException(answer.error())
    if (request is FileRequest && (json.string("type") == "refused" || json.string("error") in setOf(
        "too_large", "job_conflict", "audio_unreadable", "audio_changed", "audio_too_large", "audio_too_long",
        "not_ready", "consent_required", "not_authorized", "queue_full", "budget_invalid", "price_unknown_with_cap",
        "no_space", "language_unsupported", "needs_update",
        AiAssistError.ModelNotInstalled, AiAssistError.DeviceUnsupported, AiAssistError.ForegroundNotAllowed,
      ))) request.onRefused()
    AiAssistTranscribeWire.statusOf(id, json)
  }
} catch (e: AiAssistException) {
  AiAssistTranscriptionStatus(id, "refused", error = e.error.forTranscription())
} catch (e: AiAssistAttachmentRefused) {
  AiAssistTranscriptionStatus(id, "refused", error = e.error.forTranscription())
}

/** L'URI nasce dopo la negoziazione. Se il trasporto si interrompe interrogare lo stato con lo stesso jobId. */
suspend fun AiAssistClient.transcribe(
  context: Context, file: File, request: AiAssistTranscribeRequest, onEvent: ((String) -> Unit)? = null,
): AiAssistTranscriptionStatus {
  var offer: AiAssistAudioOffer? = null
  val fileRequest = FileRequest(onRefused = {
    offer?.onRefused?.invoke()
  }) { host ->
    request.check()
    // Stessa lunghezza del gettone a 128 bit e dello SHA-256. Contare anche le sequenze di escape JSON.
    val uri = "content://" + AiAssistAttachments.authority(context) + "/j/" + "a".repeat(22)
    val sample = AiAssistTranscribeAudio(uri, file.length(), "0".repeat(64))
    AiAssistTranscribeWire.requestOf(context.packageName, AiAssistTranscribeWire.request(request, sample))
    val handle = AiAssistAttachments.offerFile(context, file, request.jobId, host.packageName)
    offer = handle
    AiAssistTranscribeWire.request(request, AiAssistTranscribeAudio(handle.uri, handle.bytes, handle.fingerprint))
  }
  val result = jobCall(request.jobId, "transcribe", onEvent, fileRequest)
  if (result.audioReleased) offer?.close()
  return result
}

suspend fun AiAssistClient.transcribe(
  request: AiAssistTranscribeRequest, audio: AiAssistTranscribeAudio, onEvent: ((String) -> Unit)? = null,
): AiAssistTranscriptionStatus = jobCall(request.jobId, "transcribe", onEvent) {
  request.check()
  AiAssistTranscribeWire.request(request, audio)
}

private fun jobRequest(id: String, extra: JsonObjectBuilder.() -> Unit = {}) = buildJsonObject {
  put("protocol", 5); put("jobId", id); extra()
}

suspend fun AiAssistClient.transcriptionStatus(jobId: String, partial: Boolean = false) =
  jobCall(jobId, "transcribe_status") { jobRequest(jobId) { put("partial", partial) } }

/**
 * Il campanello è un invito a rileggere. Anche senza callback, dopo la morte di un processo, lo stato è durevole.
 *
 * Il flusso si chiude solo con un esito: il lavoro finito, o un rifiuto che rileggere non cambia (consenso tolto, risultato
 * scaduto, PampAI da aggiornare). R39-AB · Se PampAI sta ancora aprendo i suoi archivi, o il suo processo cade durante la
 * lettura, il lavoro è ancora vivo: il flusso non emette niente, aspetta e rilegge, ogni volta più di rado (da un secondo a
 * trenta). Se PampAI non si trova ([AiAssistError.NotInstalled], anche mentre si aggiorna) o sbaglia una lettura
 * ([AiAssistError.Failed]) fa lo stesso, e si chiude con quel rifiuto solo quando è confermato: almeno tre letture di fila
 * con lo stesso errore, in almeno dieci secondi. Per sapere subito perché non arriva niente c'è [transcriptionStatus].
 */
fun AiAssistClient.observeTranscription(jobId: String): Flow<AiAssistTranscriptionStatus> = flow {
  var wait = FirstReadMillis
  var away = false
  var doubt: String? = null
  var doubts = 0
  var doubtMillis = 0L
  while (true) {
    val state = transcriptionStatus(jobId)
    val code = state.doubt
    if (code != doubt) { doubt = code; doubts = 0; doubtMillis = 0 }
    if (code != null) doubts++
    val confirmed = code != null && doubts >= ConfirmReads && doubtMillis >= ConfirmMillis
    if (state.away || code != null && !confirmed) {
      away = true
      val pause = maxOf(wait, state.error?.retryAfterMillis ?: 0)
      doubtMillis += pause
      delay(pause)
    } else {
      if (away) wait = FirstReadMillis
      away = false
      emit(state)
      if (state.finished) break
      delay(wait)
    }
    wait = (wait * 2).coerceAtMost(30_000)
  }
}

private const val FirstReadMillis = 1_000L

/** Quante letture uguali, e in quanto tempo, perché un'assenza o un errore di PampAI non siano di un momento. */
private const val ConfirmReads = 3
private const val ConfirmMillis = 10_000L

/** PampAI non ha potuto dire com'è il lavoro: si sta avviando, o la chiamata è caduta. Non è un esito. */
private val AiAssistTranscriptionStatus.away: Boolean
  get() = starting || state == "refused" && error?.code == AiAssistError.Interrupted

/** Un rifiuto che può essere di un momento: PampAI non trovata (si aggiorna) o un suo errore di lettura. Va confermato. */
private val AiAssistTranscriptionStatus.doubt: String?
  get() = error?.code?.takeIf { state == "refused" && (it == AiAssistError.NotInstalled || it == AiAssistError.Failed) }

@Deprecated("Firma R38 precedente.", level = DeprecationLevel.HIDDEN)
suspend fun AiAssistClient.resumeTranscription(jobId: String, uri: String? = null, uncertain: String? = null, words: String? = null) =
  resumeTranscription(jobId, uri, uncertain, words, null, false)

@Deprecated("Firma R38 precedente.", level = DeprecationLevel.HIDDEN)
suspend fun AiAssistClient.resumeTranscription(
  jobId: String, uri: String? = null, uncertain: String? = null, words: String? = null, decisionId: String? = null,
) = resumeTranscription(jobId, uri, uncertain, words, decisionId, false)

/** Per una spesa incerta o una ripresa dispositivo usare il decisionId della pausa mostrata, anche dopo un riavvio. */
suspend fun AiAssistClient.resumeTranscription(
  jobId: String, uri: String? = null, uncertain: String? = null, words: String? = null, decisionId: String? = null,
  resume: Boolean = false,
) = jobCall(jobId, "transcribe_resume") {
    jobRequest(jobId) {
      decisionId?.let { put("decisionId", it) }
      uri?.let { put("uri", it) }; uncertain?.let { put("uncertain", it) }; words?.let { put("words", it) }
      if (resume) put("resume", true)
    }
  }

suspend fun AiAssistClient.cancelTranscription(jobId: String) =
  jobCall(jobId, "transcribe_cancel") { jobRequest(jobId) }

suspend fun AiAssistClient.releaseTranscription(jobId: String) =
  jobCall(jobId, "transcribe_release") { jobRequest(jobId) }

suspend fun AiAssistClient.transcriptions(): List<AiAssistTranscriptionSummary> =
  withFeature(AiAssistFeatures.Transcribe) { _, connection ->
    val rows = connection.call("transcribe_list", buildJsonObject { put("protocol", 5) }).checked()["jobs"] as? JsonArray
      ?: assistFail("failed")
    rows.map {
      val j = it as? JsonObject ?: assistFail("failed")
      AiAssistTranscriptionSummary(j.string("jobId") ?: assistFail("failed"), j.string("state") ?: assistFail("failed"),
        j.number("createdAt") ?: assistFail("failed"), j.number("expiresAt") ?: assistFail("failed"))
    }
  }

@Deprecated("Firma R38 precedente.", level = DeprecationLevel.HIDDEN)
suspend fun AiAssistClient.transcriptionEstimate(durationMillis: Long, timestamps: String = "word"): AiAssistTranscriptionEstimate =
  transcriptionEstimate(durationMillis, timestamps, AiAssistTranscribe.WhereCloud)

suspend fun AiAssistClient.transcriptionEstimate(
  durationMillis: Long, timestamps: String = "word", where: String = AiAssistTranscribe.WhereCloud,
): AiAssistTranscriptionEstimate =
  withFeature(AiAssistFeatures.Transcribe) { _, connection ->
    val reply = try {
      connection.call("transcribe_estimate", buildJsonObject {
        put("protocol", 5); put("durationMillis", durationMillis); put("where", where); put("timestamps", timestamps)
      }).checked()
    } catch (e: AiAssistException) { throw AiAssistException(e.error.forTranscription()) }
    AiAssistTranscriptionEstimate(reply.number("minMicros"), reply.number("maxMicros"), reply.flag("unknown") != false,
      reply.string("currency") ?: assistFail("failed"), reply.string("service"))
  }

suspend fun AiAssistClient.budgetStatus(key: String? = null, kind: String = "transcribe"): AiAssistBudgetStatus =
  withFeature(if (kind == "correct") AiAssistFeatures.Correct else AiAssistFeatures.Transcribe) { _, connection ->
    val reply = connection.call("budget_status", buildJsonObject {
      put("protocol", 5); put("kind", kind); key?.let { put("key", it) }
    }).checked()
    AiAssistBudgetStatus(reply.number("spentMicros") ?: assistFail("failed"), reply.number("capMicros"),
      reply.string("currency") ?: assistFail("failed"))
  }

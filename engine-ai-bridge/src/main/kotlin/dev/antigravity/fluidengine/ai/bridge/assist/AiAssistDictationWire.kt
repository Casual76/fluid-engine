package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.foundation.FluidLanguage
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

// Le letture tolleranti del filo, come quelle di AiAssistProtocol.
private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonElement?.long(): Long? = (this as? JsonPrimitive)?.let { it.longOrNull ?: it.content.toDoubleOrNull()?.toLong() }

private fun JsonElement?.bool(): Boolean? = (this as? JsonPrimitive)?.booleanOrNull

/**
 * F8.64 · La dettatura sul filo (K-01): i tre metodi `dictate`, `dictate_status` e `dictate_cancel`, il blocco `dictate`
 * della negoziazione e di `assist_scope`, gli eventi dei passi. Gira **dentro il protocollo 5** e solo con la capacita'
 * `assist_dictate` concordata (`AiAssistProtocol.CAP_DICTATE`): senza, l'app non crea l'indirizzo dell'audio e non manda
 * niente.
 *
 * `dictate` (con il canale di ritorno, come `assist_ask`):
 * ```json
 * {"protocol":5, "opId":"…", "history":"none", "lang":"it",
 *  "dictate":{"language":"it", "style":"clean", "instruction":"…", "vocabulary":["…"], "context":{"text":"…","yes":"dictation"},
 *             "audio":{"uri":"content://<app>.ai.attach/f/…","mime":"audio/wav","size":123456}   // oppure
 *             "text":"il testo del riconoscitore del telefono"}}
 * ```
 * Risposta: `{requestId, opId}`; un doppione ancora tenuto `{requestId, opId, duplicate: true}`; un doppione di cui resta
 * solo la ricevuta `{opId, duplicate: true, status: {…}}`; o `{error}`.
 *
 * Gli eventi: `phase` (`state`: `accepted`, `receiving`, `transcribing`, `cleaning`; `spent` quando il servizio sta per
 * essere chiamato), `audio` (`state`: `received` coi `bytes`, poi `deleted`), `raw` (`text`: il testo grezzo, prima della
 * pulizia), `text` (i pezzi del ripulito), `done` (`text`, `outcome`: `clean` o `raw` con `code` della pulizia fallita,
 * `textLang`), `failed` (`code`, `phase`, `accepted`, `spent`).
 */
internal object AiAssistDictationProtocol {
  /** Il sì del testo prima del cursore, per questa dettatura e basta. */
  const val CONTEXT_YES = "dictation"

  // ── dictate ──────────────────────────────────────────────────────────────────────────────────────────────────

  fun dictateRequest(request: AiAssistDictationRequest, uri: String?): JsonObject = buildJsonObject {
    put("protocol", AiAssistProtocol.PROTOCOL_HISTORY)
    put("opId", request.opId)
    put("history", AiAssistRequest.HistoryNone)
    put("lang", request.uiLanguage)
    put("dictate", buildJsonObject {
      put("language", request.language)
      put("style", request.style)
      request.instruction?.let { put("instruction", it) }
      put("vocabulary", buildJsonArray { request.vocabulary.forEach { add(JsonPrimitive(it)) } })
      request.context?.let { c -> put("context", buildJsonObject { put("text", c.text); put("yes", CONTEXT_YES) }) }
      request.audio?.let { a ->
        put("audio", buildJsonObject {
          uri?.let { put("uri", it) }
          put("mime", a.mime)
          a.size?.let { put("size", it) }
        })
      }
      request.text?.let { put("text", it) }
    })
  }

  /** La dettatura letta dall'ospite: niente e' ancora creduto. Null se non e' un oggetto con `dictate`. */
  class DictateIn(
    val protocol: Int,
    val opId: String?,
    val history: String?,
    val language: String,
    val spokenLanguage: String?,
    val style: String?,
    val instruction: String?,
    val vocabularySent: Boolean,
    val vocabulary: List<String>?,
    val contextSent: Boolean,
    val contextText: String?,
    val contextYes: String?,
    val audioSent: Boolean,
    val uri: String?,
    val mime: String?,
    val size: Long?,
    val textSent: Boolean,
    val text: String?,
  )

  fun dictateOf(json: JsonObject?): DictateIn? {
    json ?: return null
    val d = json["dictate"] as? JsonObject ?: return null
    val audio = d["audio"] as? JsonObject
    val context = d["context"] as? JsonObject
    val vocabulary = d["vocabulary"]
    return DictateIn(
      protocol = json["protocol"].long()?.toInt() ?: AiAssistProtocol.PROTOCOL,
      opId = json["opId"].str()?.take(AiAssistProtocol.MaxIdChars + 1),
      history = json["history"].str()?.take(32),
      // F8.86: ogni app dell'engine scrive `lang`; senza, la lingua del telefono (quella di PampAI), non l'italiano fisso.
      language = json["lang"].str()?.take(16) ?: FluidLanguage.current.tag,
      spokenLanguage = d["language"].str()?.take(40),
      style = d["style"].str()?.take(40),
      instruction = d["instruction"].str(),
      vocabularySent = vocabulary != null,
      // Un elemento che non e' un testo rende il vocabolario illeggibile (null): l'ospite rifiuta.
      vocabulary = (vocabulary as? JsonArray)?.let { arr ->
        val words = arr.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
        words.takeIf { it.size == arr.size }
      },
      contextSent = d["context"] != null,
      contextText = context?.get("text").str(),
      contextYes = context?.get("yes").str(),
      audioSent = d["audio"] != null,
      uri = audio?.get("uri").str()?.take(AiAssistProtocol.MaxUriChars),
      mime = audio?.get("mime").str()?.take(200),
      size = audio?.get("size").long(),
      textSent = d["text"] != null,
      text = d["text"].str(),
    )
  }

  fun dictateResponse(requestId: String, opId: String, duplicate: Boolean = false): JsonObject = buildJsonObject {
    put("requestId", requestId)
    put("opId", opId)
    if (duplicate) put("duplicate", true)
  }

  /** Un doppione di cui PampAI tiene solo la ricevuta: niente lavoro nuovo, lo stato dalla ricevuta. */
  fun duplicateResponse(opId: String, receipt: AiAssistDictationReceipt): JsonObject = buildJsonObject {
    put("opId", opId)
    put("duplicate", true)
    put("status", receiptStatus(opId, receipt.accepted, receipt.finished, receipt.outcome, receipt.spent))
  }

  // ── dictate_status ───────────────────────────────────────────────────────────────────────────────────────────

  fun statusRequest(opId: String, after: Long = 0L): JsonObject = buildJsonObject { put("opId", opId); put("after", after) }

  fun opIdOf(json: JsonObject?): String? = json?.get("opId").str()

  /** Una dettatura che l'ospite tiene ancora: il passo, e gli eventi dopo `after` (per riagganciarsi). */
  fun liveStatus(requestId: String, opId: String, phase: String, finished: Boolean, spent: Boolean, events: List<AiAssistWireEvent>): JsonObject = buildJsonObject {
    put("known", true)
    put("opId", opId)
    put("requestId", requestId)
    put("phase", phase)
    put("accepted", true)
    put("finished", finished)
    put("spent", spent)
    put("events", AiAssistProtocol.eventsJson(events))
  }

  /** Una dettatura di cui resta solo la ricevuta, senza contenuto (`textGone`). */
  fun receiptStatus(opId: String, accepted: Boolean, finished: Boolean, outcome: String?, spent: Boolean): JsonObject = buildJsonObject {
    put("known", true)
    put("opId", opId)
    put("accepted", accepted)
    // Presa e mai finita, senza la sessione: PampAI si e' riavviata a meta' (interrotta).
    put("finished", true)
    put("outcome", if (finished) outcome ?: AiAssistError.Interrupted else AiAssistError.Interrupted)
    put("spent", spent || (accepted && !finished))
    put("textGone", true)
  }

  fun unknownStatus(opId: String): JsonObject = buildJsonObject { put("known", false); put("opId", opId) }

  /** Lo stato letto dall'app: gli eventi di una dettatura tenuta ([Live]), o la fine dalla ricevuta ([Final]). */
  sealed interface Status {
    class Live(val requestId: String?, val finished: Boolean, val events: List<AiAssistWireEvent>) : Status
    class Final(val progress: AiAssistDictationProgress) : Status
  }

  fun statusOf(opId: String, json: JsonObject?): Status {
    json ?: return Status.Final(AiAssistDictationProgress(opId, error = AiAssistError(AiAssistError.Failed)))
    AiAssistProtocol.errorOf(json)?.let { return Status.Final(AiAssistDictationProgress(opId, error = it)) }
    if (json["known"].bool() != true) {
      // PampAI non l'ha mai presa: niente speso.
      return Status.Final(AiAssistDictationProgress(opId, error = AiAssistError(AiAssistError.Interrupted), known = false))
    }
    val events = json["events"] as? JsonArray
    if (events != null) return Status.Live(json["requestId"].str(), json["finished"].bool() == true, AiAssistProtocol.eventsOf(events))
    return Status.Final(progressOfReceipt(opId, json))
  }

  /** La fine di una dettatura dalla sua ricevuta: l'esito, se era stata presa, se e' costata; il testo non c'e' piu'. */
  fun progressOfReceipt(opId: String, json: JsonObject): AiAssistDictationProgress {
    val outcome = json["outcome"].str() ?: AiAssistError.Interrupted
    val accepted = json["accepted"].bool() == true
    val spent = json["spent"].bool() == true
    return when (outcome) {
      AiAssistDictation.OutcomeClean, AiAssistDictation.OutcomeRaw ->
        AiAssistDictationProgress(opId, accepted = true, done = true, cleaned = outcome == AiAssistDictation.OutcomeClean, spent = spent, textGone = true)
      else -> AiAssistDictationProgress(
        opId,
        accepted = accepted,
        error = AiAssistError(outcome.takeIf { it in AiAssistError.Codes && it != AiAssistError.FileSensitive } ?: AiAssistError.Failed),
        spent = spent,
        textGone = true,
      )
    }
  }

  // ── dictate_cancel ───────────────────────────────────────────────────────────────────────────────────────────

  fun cancelRequest(opId: String): JsonObject = buildJsonObject { put("opId", opId) }

  fun cancelResponse(cancelled: Boolean, accepted: Boolean): JsonObject = buildJsonObject {
    put("cancelled", cancelled)
    put("accepted", accepted)
  }

  // ── le capacita' (il blocco `dictate`) ──────────────────────────────────────────────────────────────────────

  fun capabilitiesJson(caps: AiAssistDictationCapabilities): JsonObject = buildJsonObject {
    put("version", caps.version)
    put("audio", caps.audio)
    put("formats", buildJsonArray { caps.formats.forEach { add(JsonPrimitive(it)) } })
    put("maxBytes", caps.maxBytes)
    put("languages", buildJsonArray { caps.languages.forEach { add(JsonPrimitive(it)) } })
    put("auto", caps.auto)
    put("vocabularyTokens", caps.vocabularyTokens)
    put("text", caps.text)
    put("styles", buildJsonArray { AiAssistDictation.Styles.forEach { add(JsonPrimitive(it)) } })
    put("contextChars", AiAssistDictation.MaxContextChars)
    put("instructionChars", AiAssistDictation.MaxInstructionChars)
    put("phases", buildJsonObject {
      put("transferMillis", caps.transferMillis)
      put("transcribeMillis", caps.transcribeMillis)
      put("cleanMillis", caps.cleanMillis)
    })
  }

  /** Il blocco letto dall'app; null se manca o e' di una versione che questo engine non conosce. */
  fun capabilitiesOf(json: JsonObject?): AiAssistDictationCapabilities? {
    json ?: return null
    val version = json["version"].long()?.toInt() ?: return null
    if (version !in AiAssistDictationCapabilities.KnownVersions) return null
    val phases = json["phases"] as? JsonObject
    fun strings(key: String): List<String> = (json[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.take(64) }
    return AiAssistDictationCapabilities(
      version = version,
      audio = json["audio"].bool() ?: false,
      formats = (strings("formats").map { AiAssistDictation.mime(it) } + AiAssistDictation.Wav).distinct(),
      maxBytes = json["maxBytes"].long()?.coerceIn(0L, AiAssistDictation.MaxWavBytes) ?: AiAssistDictation.MaxWavBytes,
      languages = strings("languages").filter { AiAssistWriting.validLanguage(it) },
      auto = json["auto"].bool() ?: false,
      vocabularyTokens = json["vocabularyTokens"].long()?.toInt()?.coerceIn(0, 10_000) ?: AiAssistDictation.DefaultVocabularyTokens,
      text = json["text"].bool() ?: false,
      transferMillis = phases?.get("transferMillis").long()?.coerceAtLeast(0L) ?: 60_000L,
      transcribeMillis = phases?.get("transcribeMillis").long()?.coerceAtLeast(0L) ?: 60_000L,
      cleanMillis = phases?.get("cleanMillis").long()?.coerceAtLeast(0L) ?: 30_000L,
    )
  }
}

/**
 * Mette insieme gli eventi di una dettatura in un [AiAssistDictationProgress], nell'ordine di [AiAssistWireEvent.seq]
 * (come [AiAssistAssembler]): un doppione si scarta, un evento dopo un buco aspetta. I tipi che non conosce li salta.
 */
internal class AiAssistDictationAssembler(opId: String) : AiAssistEventAssembler<AiAssistDictationProgress> {
  override var progress: AiAssistDictationProgress = AiAssistDictationProgress(opId)
    private set

  override var last: Long = 0L
    private set

  private val waiting = java.util.TreeMap<Long, AiAssistWireEvent>()

  override val finished: Boolean get() = progress.finished

  override val missingAfter: Long? get() = if (waiting.isNotEmpty()) last else null

  override fun add(events: List<AiAssistWireEvent>): Boolean {
    var changed = false
    for (e in events) if (e.seq > last) waiting[e.seq] = e
    while (true) {
      val next = waiting.remove(last + 1) ?: break
      last = next.seq
      if (!progress.finished) { progress = apply(progress, next); changed = true }
    }
    return changed
  }

  override fun fail(error: AiAssistError): Boolean {
    if (progress.finished) return false
    progress = progress.copy(error = error, failedPhase = progress.phase)
    return true
  }

  private fun apply(p: AiAssistDictationProgress, e: AiAssistWireEvent): AiAssistDictationProgress = when (e.type) {
    AiAssistProtocol.TYPE_PHASE -> e.state?.takeIf { it in AiAssistDictation.Phases }?.let { phase ->
      p.copy(phase = phase, accepted = true, spent = p.spent || e.spent == true)
    } ?: p
    AiAssistProtocol.TYPE_AUDIO -> when (e.state) {
      AiAssistProtocol.AUDIO_RECEIVED -> p.copy(audioReceivedBytes = e.bytes ?: 0L)
      AiAssistProtocol.AUDIO_DELETED -> p.copy(audioDeleted = true)
      else -> p
    }
    AiAssistProtocol.TYPE_RAW -> p.copy(raw = e.text.orEmpty())
    AiAssistProtocol.TYPE_TEXT -> p.copy(text = p.text + (e.delta ?: ""))
    AiAssistProtocol.TYPE_DONE -> {
      val cleaned = e.outcome == AiAssistDictation.OutcomeClean
      p.copy(
        done = true,
        text = e.text ?: p.text,
        cleaned = cleaned,
        cleanError = if (cleaned) null else AiAssistError(e.code?.takeIf { it in AiAssistError.Codes && it != AiAssistError.FileSensitive } ?: AiAssistError.Failed),
        textLanguage = e.textLanguage,
        accepted = true,
        spent = true,
      )
    }
    AiAssistProtocol.TYPE_FAILED -> p.copy(
      error = AiAssistError(
        code = e.code?.takeIf { it in AiAssistError.Codes && it != AiAssistError.FileSensitive } ?: AiAssistError.Failed,
        retryAfterMillis = e.retryAfterMillis,
        reason = e.reason?.take(AiAssistProtocol.MaxReasonChars),
        needs = e.needs,
      ),
      failedPhase = e.phase?.takeIf { it in AiAssistDictation.Phases } ?: p.phase,
      accepted = e.accepted ?: p.accepted,
      spent = p.spent || e.spent == true,
    )
    else -> p // i passi del ragionamento del modello, un tipo futuro: si ignorano
  }
}

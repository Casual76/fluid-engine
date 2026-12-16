package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistProtocol.bool
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistProtocol.long
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistProtocol.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * R38 · P-32 · Il formato di `assist_image_edit` sul filo (Allegato A § 3.3–3.7, proposta P-32 § 3): la richiesta di
 * `image_edit`, il blocco `imageEdit` di `assist_scope`, gli eventi del canale di ritorno, lo stato di `image_edit_status`.
 * **Nessun byte di immagine** passa mai di qui: solo indirizzi, misure, codici.
 */
internal object AiAssistImageEditWire {

  /** Una richiesta letta dall'ospite (gia' controllata nella forma; i controlli veri li fa il pezzo). */
  class Parsed(
    val opId: String,
    val protocol: Long?,
    val history: String?,
    val language: String,
    val untrusted: Boolean,
    val origin: String,
    instruction: String?,
    image: File?,
    mask: File?,
    val maskOrigin: String?,
    val output: String,
    val sourceKey: String?,
  ) {
    var instruction = instruction
      private set
    var image = image
      private set
    var mask = mask
      private set

    fun forgetInputs() {
      instruction = null
      image = null
      mask = null
    }

    override fun toString(): String = "Parsed(mask=${mask != null})"
  }

  /** Un file della richiesta, sul filo: l'indirizzo usa e getta e cio' che l'app dichiara. */
  class File(val uri: String, val mime: String, val size: Long, val width: Int, val height: Int) {
    override fun toString(): String = "File(size=$size)"
  }

  // ── la richiesta ───────────────────────────────────────────────────────────────────────────────────────────

  fun request(r: AiAssistImageEditRequest, imageUri: String, maskUri: String?): JsonObject = buildJsonObject {
    put("protocol", AiAssistProtocol.PROTOCOL_HISTORY)
    put("opId", r.opId)
    put("history", AiAssistRequest.HistoryNone)
    put("lang", r.language)
    put("untrusted", r.untrusted)
    r.declaredOrigin?.let { put("origin", it) }
    put("imageEdit", buildJsonObject {
      put("instruction", r.instruction)
      put("image", file(imageUri, r.image))
      if (r.mask != null) put("mask", buildJsonObject {
        val uri = maskUri?.takeIf(::validAddress) ?: invalidMask()
        file(uri, r.mask).forEach { (k, v) -> put(k, v) }
        put("origin", r.maskOrigin)
      })
      put("output", buildJsonObject { put("mime", r.output) })
    })
  }

  private fun file(uri: String, f: AiAssistImageEditInput) = buildJsonObject {
    put("uri", uri); put("mime", f.mime); put("size", f.size); put("width", f.width); put("height", f.height)
  }

  private fun invalidMask(): Nothing =
    throw AiAssistException(AiAssistError(AiAssistError.FileUnsupported, reason = AiAssistImageEdit.ReasonMask))

  private fun validAddress(uri: String) = uri.length <= AiAssistProtocol.MaxUriChars &&
    uri.startsWith("content://") && uri.removePrefix("content://").substringBefore('/').isNotBlank() &&
    uri.none { it.isWhitespace() || it.isISOControl() }

  /**
   * L'origine di una richiesta: quella dichiarata; **senza** un `origin` esplicito, per la tastiera ([keyboard]) vale
   * secondo piano (V2-10: e' sempre «in sottofondo» se non nasce da un tocco), per le altre app primo piano come oggi.
   */
  fun originOf(json: JsonObject, keyboard: Boolean): String = when (json["origin"].str()) {
    AiAssistOrigin.Background -> AiAssistOrigin.Background
    AiAssistOrigin.Foreground -> AiAssistOrigin.Foreground
    else -> if (keyboard) AiAssistOrigin.Background else AiAssistOrigin.Foreground
  }

  fun parse(json: JsonObject?, keyboard: Boolean): Parsed? {
    json ?: return null
    val opId = json["opId"].str()?.takeIf { AiAssistDictation.validOpId(it) } ?: return null
    val edit = json["imageEdit"] as? JsonObject
    val source = edit?.get("source") as? JsonObject
    // Anche JsonNull è una chiave presente. Mai degradare una maschera illeggibile a modifica della foto intera.
    val mask = edit?.get("mask")?.let { value ->
      val obj = value as? JsonObject ?: invalidMask()
      fun number(key: String) = (obj[key] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull ?: invalidMask()
      if (keyboard || number("size") <= 0 || number("width") !in 1L..Int.MAX_VALUE.toLong() ||
        number("height") !in 1L..Int.MAX_VALUE.toLong()) invalidMask()
      fileOf(obj)?.takeIf { validAddress(it.uri) && AiAssistFileTypes.baseMime(it.mime) == AiAssistFileTypes.Png }
        ?: invalidMask()
    }
    return Parsed(
      opId = opId,
      protocol = json["protocol"].long(),
      history = json["history"].str(),
      language = json["lang"].str()?.take(35) ?: dev.antigravity.fluidengine.foundation.FluidLanguage.current.tag,
      untrusted = json["untrusted"].bool() == true,
      origin = originOf(json, keyboard),
      instruction = edit?.get("instruction").str(),
      image = fileOf(edit?.get("image") as? JsonObject),
      mask = mask,
      maskOrigin = (edit?.get("mask") as? JsonObject)?.get("origin").str()?.take(16),
      output = (edit?.get("output") as? JsonObject)?.get("mime").str() ?: AiAssistImageEdit.OutputSame,
      sourceKey = sourceKeyOf(source),
    )
  }

  private fun fileOf(o: JsonObject?): File? {
    o ?: return null
    val uri = o["uri"].str()?.takeIf { it.length <= AiAssistProtocol.MaxUriChars && it.startsWith("content://") } ?: return null
    return File(
      uri = uri,
      mime = o["mime"].str()?.take(120) ?: return null,
      size = o["size"].long()?.takeIf { it >= 0 } ?: return null,
      width = o["width"].long()?.toInt()?.coerceAtLeast(0) ?: 0,
      height = o["height"].long()?.toInt()?.coerceAtLeast(0) ?: 0,
    )
  }

  /** La chiave di un'immagine d'origine `{resultId, itemId}` (la tastiera, P-35 § 6): un'impronta, mai i due id in chiaro. */
  fun sourceKeyOf(o: JsonObject?): String? {
    o ?: return null
    val result = o["resultId"].str()?.take(64) ?: return null
    val item = o["itemId"].str()?.take(64) ?: return null
    return sourceKeyOf(result, item)
  }

  fun sourceKeyOf(resultId: String, itemId: String): String =
    AiAssistDictation.receiptKey("image_edit_source|${resultId.take(64)}", itemId.take(64))

  fun statusRequest(opId: String): JsonObject = buildJsonObject { put("protocol", AiAssistProtocol.PROTOCOL_HISTORY); put("opId", opId) }

  /** R38 · P-35 § 6 (V2-3): `image_edit_status` con `{resultId, itemId}` per ritrovare la modifica senza `edit_started`. */
  fun statusRequestForSource(resultId: String, itemId: String): JsonObject = buildJsonObject {
    put("protocol", AiAssistProtocol.PROTOCOL_HISTORY)
    put("resultId", resultId.take(64))
    put("itemId", itemId.take(64))
  }

  // ── il blocco di assist_scope ──────────────────────────────────────────────────────────────────────────────

  @Deprecated("Firma R38 mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
  fun scope(caps: AiAssistImageEditCapabilities, consent: AiAssistConsentState, limits: AiAssistImageEditLimits, reason: String?): JsonObject =
    scope(caps, consent, limits, reason, maskAllowed = true)

  fun scope(caps: AiAssistImageEditCapabilities, consent: AiAssistConsentState, limits: AiAssistImageEditLimits, reason: String?, maskAllowed: Boolean = true): JsonObject = buildJsonObject {
    put("version", AiAssistImageEdit.Version)
    put("ready", caps.ready)
    put("reason", reason)
    put("code", if (caps.ready) null else caps.refusal ?: AiAssistError.NotReady)
    put("consent", when (consent) {
      AiAssistConsentState.Allowed -> "allowed"
      AiAssistConsentState.Denied -> "denied"
      AiAssistConsentState.NotAsked -> "ask"
    })
    put("input", buildJsonObject {
      put("types", strings(AiAssistFileTypes.Photos.sorted()))
      put("maxBytes", limits.maxBytes)
      put("maxPixels", limits.maxPixels)
    })
    put("output", buildJsonObject {
      put("types", strings(listOf(AiAssistFileTypes.Png, AiAssistFileTypes.Jpeg)))
      put("maxBytes", limits.outputMaxBytes)
      put("longSide", caps.longSide)
      put("maxOutputPixels", limits.maxOutputPixels)
    })
    put("mask", buildJsonObject { put("accepted", maskAllowed); put("native", maskAllowed && caps.nativeMask); put("maxBytes", limits.maskMaxBytes) })
    put("cost", caps.cost)
    caps.service?.let { put("service", it.take(80)) }
    caps.model?.let { put("model", it.take(80)) }
    put("phases", buildJsonObject {
      put("transferMillis", limits.transferMillis); put("editMillis", limits.editMillis); put("deliverMillis", limits.deliverMillis)
    })
  }

  private fun strings(list: List<String>) = buildJsonArray { list.forEach { add(JsonPrimitive(it)) } }

  fun scopeOf(o: JsonObject): AiAssistImageEditScope? {
    val version = o["version"].long()?.toInt() ?: return null
    if (version !in AiAssistFeatures.ImageEdit.knownVersions) return null
    val input = o["input"] as? JsonObject
    val output = o["output"] as? JsonObject
    val mask = o["mask"] as? JsonObject
    val phases = o["phases"] as? JsonObject
    fun list(a: JsonObject?, k: String) = (a?.get(k) as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
    return AiAssistImageEditScope(
      version = version,
      ready = o["ready"].bool() == true,
      reason = o["reason"].str()?.take(AiAssistProtocol.MaxReasonChars),
      code = o["code"].str()?.takeIf { it in AiAssistError.Codes },
      consent = when (o["consent"].str()) {
        "allowed" -> AiAssistConsentState.Allowed
        "denied" -> AiAssistConsentState.Denied
        else -> AiAssistConsentState.NotAsked
      },
      inputTypes = list(input, "types"),
      maxBytes = input?.get("maxBytes").long() ?: 0,
      maxPixels = input?.get("maxPixels").long() ?: 0,
      outputTypes = list(output, "types"),
      outputMaxBytes = output?.get("maxBytes").long() ?: 0,
      longSide = output?.get("longSide").long()?.toInt() ?: 0,
      maxOutputPixels = output?.get("maxOutputPixels").long() ?: 0,
      maskAccepted = mask?.get("accepted").bool() == true,
      maskNative = mask?.get("native").bool() == true,
      maskMaxBytes = mask?.get("maxBytes").long() ?: 0,
      cost = o["cost"].str()?.takeIf { it in Costs } ?: AiAssistImageEdit.CostUnknown,
      service = o["service"].str()?.take(80),
      model = o["model"].str()?.take(80),
      transferMillis = phases?.get("transferMillis").long() ?: 0,
      editMillis = phases?.get("editMillis").long() ?: 0,
      deliverMillis = phases?.get("deliverMillis").long() ?: 0,
    )
  }

  private val Costs = setOf(AiAssistImageEdit.CostFree, AiAssistImageEdit.CostPaid, AiAssistImageEdit.CostUnknown)

  // ── gli eventi e lo stato ──────────────────────────────────────────────────────────────────────────────────

  /** Il risultato sul filo: il riferimento di P-31a, la misura, la frase, la ricevuta (senza cifre) e `editItem` (P-35 V3-15). */
  fun done(
    result: AiAssistResult,
    nowMillis: Long,
    width: Int,
    height: Int,
    text: String?,
    service: String?,
    model: String?,
    cost: String,
    mask: String?,
    recompressed: Boolean,
    editItem: AiAssistImageContext? = null,
  ): JsonObject = buildJsonObject {
    put("result", JsonObject(result.json(nowMillis) + mapOf("width" to JsonPrimitive(width), "height" to JsonPrimitive(height))))
    text?.let { put("text", it) }
    editItem?.let { item ->
      put("editItem", buildJsonObject {
        put("resultId", item.resultId)
        put("itemId", item.itemId)
      })
    }
    put("receipt", buildJsonObject {
      service?.let { put("service", it) }
      model?.let { put("model", it) }
      put("cost", cost)
      put("spent", true)
      put("mask", mask)
      put("output", buildJsonObject { put("mime", result.mime); put("recompressed", recompressed) })
    })
  }

  fun error(e: AiAssistError): JsonObject = AiAssistProtocol.errorResponse(e)

  /** Lo stato intero di una modifica (`image_edit_status`, e la risposta dei doppioni e dell'annullamento). */
  fun status(
    opId: String,
    known: Boolean,
    phase: String?,
    accepted: Boolean,
    spent: Boolean,
    awaiting: Boolean = false,
    position: Int? = null,
    receivedBytes: Long? = null,
    width: Int? = null,
    height: Int? = null,
    imageDeleted: Boolean = false,
    done: JsonObject? = null,
    error: AiAssistError? = null,
  ): JsonObject = buildJsonObject {
    put("opId", opId)
    put("known", known)
    phase?.let { put("phase", it) }
    put("accepted", accepted)
    put("spent", spent)
    if (awaiting) put("awaitingConfirmation", true)
    position?.let { put("position", it) }
    receivedBytes?.let { put("received", buildJsonObject { put("bytes", it); width?.let { w -> put("width", w) }; height?.let { h -> put("height", h) } }) }
    if (imageDeleted) put("imageDeleted", true)
    done?.let { put("done", it) }
    error?.let { put("failure", error(it)) }
  }

  /** Lo stato letto dall'app. */
  fun progressOf(opId: String, o: JsonObject?): AiAssistImageEditProgress {
    o ?: return AiAssistImageEditProgress(opId, known = false, error = AiAssistError(AiAssistError.Failed))
    val id = o["opId"].str()?.takeIf { it.isNotEmpty() } ?: opId
    AiAssistProtocol.errorOf(o)?.let { return AiAssistImageEditProgress(id, error = it) }
    val received = o["received"] as? JsonObject
    val waiting = o["awaitingConfirmation"].bool() == true && "done" !in o && "failure" !in o
    return AiAssistImageEditProgress(
      opId = id,
      known = o["known"].bool() != false,
      phase = o["phase"].str(),
      accepted = o["accepted"].bool() == true,
      spent = o["spent"].bool() == true,
      awaitingConfirmation = waiting,
      confirmUri = if (waiting) AiAssistImageEdit.validConfirmUri(o["confirmUri"].str()) else null,
      position = o["position"].long()?.toInt(),
      receivedBytes = received?.get("bytes").long(),
      width = received?.get("width").long()?.toInt(),
      height = received?.get("height").long()?.toInt(),
      imageDeleted = o["imageDeleted"].bool() == true,
      result = (o["done"] as? JsonObject)?.let(::resultOf),
      error = (o["failure"] as? JsonObject)?.let { AiAssistProtocol.errorOf(it) },
    )
  }

  fun resultOf(done: JsonObject): AiAssistImageEditResult? {
    val r = done["result"] as? JsonObject ?: return null
    val ref = AiAssistResultRef.of(r)?.takeIf { it.kind == AiAssistResult.KindEdit } ?: return null
    val receipt = done["receipt"] as? JsonObject
    val output = receipt?.get("output") as? JsonObject
    val editItem = (done["editItem"] as? JsonObject)?.let { ei ->
      val resId = ei["resultId"].str()?.take(AiAssistProtocol.MaxIdChars)?.takeIf { it.isNotEmpty() }
      val itId = ei["itemId"].str()?.take(AiAssistProtocol.MaxIdChars)?.takeIf { it.isNotEmpty() }
      if (resId != null && itId != null) AiAssistImageContext(resId, itId) else null
    }
    return AiAssistImageEditResult(
      ref = ref,
      width = r["width"].long()?.toInt() ?: 0,
      height = r["height"].long()?.toInt() ?: 0,
      text = done["text"].str()?.take(AiAssistImageEditHost.MaxTextChars),
      service = receipt?.get("service").str()?.take(80),
      model = receipt?.get("model").str()?.take(80),
      cost = receipt?.get("cost").str()?.takeIf { it in Costs } ?: AiAssistImageEdit.CostUnknown,
      spent = receipt?.get("spent").bool() != false,
      mask = receipt?.get("mask").str()?.takeIf { it == AiAssistImageEdit.MaskNative || it == AiAssistImageEdit.MaskComposited },
      recompressed = output?.get("recompressed").bool() == true,
      editItem = editItem,
    )
  }

  /** Un evento del canale di ritorno ([seq], [type]: `phase`, `image`, `confirm`, `done`, `failed`). */
  fun event(seq: Long, type: String, fields: Map<String, Any?> = emptyMap()): JsonObject = buildJsonObject {
    put("seq", seq)
    put("type", type)
    for ((k, v) in fields) when (v) {
      null -> Unit
      is kotlinx.serialization.json.JsonElement -> put(k, v)
      is String -> put(k, v)
      is Boolean -> put(k, v)
      is Number -> put(k, v)
      else -> put(k, v.toString())
    }
  }

  /** L'evento `failed`: il codice e i numeri dell'errore, la fase, se presa e se spesa. */
  fun failed(seq: Long, error: AiAssistError, phase: String?, spent: Boolean): JsonObject = JsonObject(
    AiAssistProtocol.errorResponse(error) + buildJsonObject {
      put("seq", seq); put("type", AiAssistProtocol.TYPE_FAILED); put("phase", phase); put("accepted", true); put("spent", spent)
    },
  )

  fun batch(requestId: String, event: JsonObject): String = buildJsonObject {
    put("requestId", requestId)
    put("events", buildJsonArray { add(event) })
  }.toString()

  /** Un invio del canale di ritorno, applicato allo stato dell'app. Gli invii di un'altra richiesta si scartano. */
  fun fold(state: AiAssistImageEditProgress, batch: String): AiAssistImageEditProgress {
    val json = AiAssistProtocol.parse(batch) ?: return state
    val events = (json["events"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
    var s = state
    for (e in events) {
      if (s.finished) break
      s = when (e["type"].str()) {
        AiAssistProtocol.TYPE_PHASE -> {
          val phase = e["phase"].str()
          s.copy(
            phase = phase, accepted = true, spent = s.spent || e["spent"].bool() == true, awaitingConfirmation = false, confirmUri = null,
            position = if (phase == AiAssistImageEdit.PhaseQueued) e["position"].long()?.toInt() else null,
          )
        }
        AiAssistProtocol.TYPE_CONFIRM -> {
          val waiting = e["state"].str() == AiAssistProtocol.CONFIRM_WAITING
          s.copy(awaitingConfirmation = waiting, confirmUri = if (waiting) AiAssistImageEdit.validConfirmUri(e["confirmUri"].str()) else null)
        }
        TypeImage -> when (e["state"].str()) {
          ImageReceived -> s.copy(receivedBytes = e["bytes"].long(), width = e["width"].long()?.toInt(), height = e["height"].long()?.toInt())
          ImageDeleted -> s.copy(imageDeleted = true)
          else -> s
        }
        AiAssistProtocol.TYPE_DONE -> s.copy(result = resultOf(e), phase = AiAssistImageEdit.PhaseDelivering, spent = true, awaitingConfirmation = false, confirmUri = null)
        AiAssistProtocol.TYPE_FAILED -> s.copy(
          error = AiAssistProtocol.errorOf(e) ?: AiAssistError(AiAssistError.Failed),
          accepted = e["accepted"].bool() ?: s.accepted, spent = e["spent"].bool() ?: s.spent, awaitingConfirmation = false, confirmUri = null,
        )
        else -> s
      }
    }
    return s
  }

  const val TypeImage = "image"
  const val ImageReceived = "received"
  const val ImageDeleted = "deleted"
}

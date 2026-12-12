package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.net.asArray
import dev.antigravity.fluidengine.ai.net.double
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Dai cataloghi dei servizi agli elenchi che la persona sfoglia: chat,
 * trascrizione e modifica immagini. Embedding, voci e guardie restano fuori. Le regole
 * sono per sottostringa perche' e' l'unica cosa che i cataloghi promettono; i test le fissano su
 * elenchi veri salvati.
 */
object ModelCatalog {

  private val groqNotChat = listOf("tts", "orpheus", "playai", "guard", "safeguard", "embed", "compound", "moderation")
  private val geminiNotChat = listOf("embedding", "imagen", "image", "tts", "veo", "robotics", "computer-use", "gemma", "transcribe", "live", "native-audio", "aqa")
  private val openRouterNotChat = listOf("embedding", "embed", "imagen", "image", "tts", "veo", "guard", "moderation", "rerank", "whisper", "transcribe", "-stt")

  fun groq(body: JsonElement?): ModelCatalogue {
    val entries = body["data"].asArray()
    val chat = mutableListOf<ModelInfo>()
    val stt = mutableListOf<ModelInfo>()
    entries.forEach { entry ->
      val id = entry["id"].string()?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
      if (entry["active"].string()?.toBooleanStrictOrNull() == false) return@forEach
      val lower = id.lowercase()
      when {
        "whisper" in lower -> stt += ModelInfo(id, id, ModelKind.STT, supportsTools = false, timing = TranscriptionTiming.WORD, vocabulary = true)
        groqNotChat.any { it in lower } -> Unit
        else -> chat += ModelInfo(
          id = id,
          displayName = id,
          kind = ModelKind.CHAT,
          contextWindow = entry["context_window"].double()?.toInt(),
          maxOutputTokens = entry["max_completion_tokens"].double()?.toInt(),
          supportsTools = true,
          supportsReasoning = "qwen" in lower || "gpt-oss" in lower || "deepseek" in lower || "r1" in lower,
          supportsVision = ProviderCapabilities.guess(ProviderId.GROQ, id).vision,
          supportsDocuments = false,
        )
      }
    }
    return ModelCatalogue(
      chat = preferredFirst(chat, AiDefaults.GROQ_CHAT),
      stt = preferredFirst(stt, AiDefaults.GROQ_STT),
    )
  }

  /** Una preferenza storica può avere un prefisso. Un secondo prefisso non identifica un modello. */
  internal fun geminiId(raw: String): String? =
    raw.takeUnless { it.startsWith("models/models/") }?.removePrefix("models/")

  internal fun geminiImage(id: String): Boolean {
    val lower = id.trim().lowercase().removePrefix("models/")
    return lower.startsWith("gemini-") && ("-image" in lower || "nano-banana" in lower)
  }

  /** Per una scelta certamente incompatibile serve una chat realmente presente, anche senza Flash. */
  internal fun geminiChat(catalogue: ModelCatalogue?): String? {
    val ids = catalogue?.chat.orEmpty().map { it.id }.filterNot { geminiImage(it) || AiDefaults.avoided(it) }
    return AiDefaults.latestGemini(ids, "flash") ?: AiDefaults.latestGemini(ids, "pro") ?: ids.firstOrNull()
  }

  fun gemini(models: JsonElement?): ModelCatalogue {
    val chat = mutableListOf<ModelInfo>()
    val stt = mutableListOf<ModelInfo>()
    val image = mutableListOf<ModelInfo>()
    models.asArray().forEach { entry ->
      val id = entry["name"].string()?.trim()?.let(::geminiId)?.takeIf { it.isNotEmpty() } ?: return@forEach
      val lower = id.lowercase()
      val methods = entry["supportedGenerationMethods"].asArray().mapNotNull { it.string() }
      val info = ModelInfo(
        id = id,
        displayName = entry["displayName"].string() ?: id,
        kind = ModelKind.OTHER,
        contextWindow = entry["inputTokenLimit"].double()?.toInt(),
        maxOutputTokens = entry["outputTokenLimit"].double()?.toInt(),
        supportsReasoning = entry["thinking"].string()?.toBooleanStrictOrNull() ?: ("gemini-3" in lower || "2.5" in lower),
        audioInput = true,
        // I Gemini di chat sono multimodali per intero: immagini e PDF entrano in linea.
        supportsVision = true,
        supportsDocuments = true,
      )
      when {
        "transcribe" in lower && "live" !in lower -> stt += info.copy(
          kind = ModelKind.STT, supportsTools = false, supportsVision = false, supportsDocuments = false,
          timing = TranscriptionTiming.WORD, vocabulary = true,
        )
        "generateContent" !in methods -> Unit
        geminiImage(id) -> image += info.copy(
          kind = ModelKind.IMAGE, supportsTools = false, audioInput = false, supportsDocuments = false,
          free = id in AiDefaults.GEMINI_FREE_IMAGES,
        )
        geminiNotChat.any { it in lower } -> Unit
        else -> chat += info.copy(kind = ModelKind.CHAT)
      }
    }
    // I flash sanno trascrivere anche loro, con l'audio inline: in coda, dichiarati come ripiego.
    val flashFallbacks = chat.filter { "flash" in it.id.lowercase() && "lite" !in it.id.lowercase() }
      .map { it.copy(kind = ModelKind.STT, displayName = "${it.displayName} (audio inline)") }
    return ModelCatalogue(
      chat = preferredFirst(chat, AiDefaults.GEMINI_CHAT),
      stt = preferredFirst(stt, AiDefaults.GEMINI_STT) + flashFallbacks,
      image = image.distinctBy { it.id },
    )
  }

  fun openRouter(body: JsonElement?, includeModelsWithoutTools: Boolean = false): ModelCatalogue {
    val chat = mutableListOf<ModelInfo>()
    val stt = mutableListOf<ModelInfo>()
    val image = mutableListOf<ModelInfo>()
    body["data"].asArray().forEach { entry ->
      val id = entry["id"].string()?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
      val lower = id.lowercase()
      val parameters = entry["supported_parameters"].asArray().mapNotNull { it.string() }
      val inputs = entry["architecture"]["input_modalities"].asArray().mapNotNull { it.string() }
      val outputs = entry["architecture"]["output_modalities"].asArray().mapNotNull { it.string() }
      val pricing = entry["pricing"] as? JsonObject
      val prompt = pricing?.get("prompt").double()
      val completion = pricing?.get("completion").double()
      val allZero = pricing?.values?.all { it.double() == 0.0 } != false
      // Nelle voci storiche della chat ci sono anche metadati non numerici. Le immagini esigono tutti zeri.
      val priced = pricing?.values?.any { (it.double() ?: 0.0) != 0.0 } == true
      val free = lower != "openrouter/auto" && !priced && (lower.endsWith(":free") || (prompt == 0.0 && completion == 0.0))
      val info = ModelInfo(
        id = id,
        displayName = entry["name"].string() ?: id,
        kind = ModelKind.OTHER,
        contextWindow = entry["context_length"].double()?.toInt() ?: entry["top_provider"]["context_length"].double()?.toInt(),
        maxOutputTokens = entry["top_provider"]["max_completion_tokens"].double()?.toInt(),
        supportsTools = "tools" in parameters,
        supportsReasoning = "reasoning" in parameters || "include_reasoning" in parameters,
        audioInput = "audio" in inputs,
        supportsVision = "image" in inputs,
        visionVerified = inputs.isNotEmpty(),
        // Il parser di OpenRouter legge i PDF per qualunque modello: i documenti passano sempre.
        supportsDocuments = true,
        // F9.13: `file` fra gli ingressi: il modello legge il PDF cosi' com'e' (col motore `native`).
        fileInput = "file" in inputs,
        free = free,
        pricePromptPerM = prompt?.let { it * 1_000_000 },
        priceCompletionPerM = completion?.let { it * 1_000_000 },
      )
      val transcription = "transcription" in outputs || "whisper" in lower || lower.endsWith("-stt") || lower.contains("transcribe")
      when {
        "image" in outputs -> if ("image" in inputs && !vectorOnly(id)) {
          val only = "text" !in outputs
          val params = entry["supported_parameters"]
          val formats = params["output_format"]
          val raster = (formats["values"] ?: formats).asArray().mapNotNull { it.string()?.lowercase() }
          val format = rasterFormats.firstOrNull { it in raster }
          if (formats != null && format == null) return@forEach
          if (only) {
            // Una sola foto. Senza conferma di formato e riferimento non è una modifica ammissibile.
            val references = params["input_references"] as? JsonObject ?: return@forEach
            if ((references["min"].double() ?: 0.0) > 1 || (references["max"].double() ?: 0.0) < 1 ||
              format == null) return@forEach
          }
          val prices = prices(pricing)
          image += info.copy(kind = ModelKind.IMAGE, pricing = prices, imageOnly = only,
            imageOutputFormat = format, free = allZero && freeImage(id, prices))
        }
        transcription -> {
          // In trascrizione il costo audio deve essere noto, salvo il suffisso :free.
          val audio = pricing?.get("audio")
          val request = pricing?.get("request")
          val freeStt = free &&
            (pricing?.get("prompt") == null || prompt == 0.0) &&
            (pricing?.get("completion") == null || completion == 0.0) &&
            (audio?.let { it.double() == 0.0 } ?: lower.endsWith(":free")) &&
            (request == null || request.double() == 0.0)
          stt += info.copy(kind = ModelKind.STT, free = freeStt, pricing = prices(pricing))
        }
        "text" !in outputs && outputs.isNotEmpty() -> Unit
        openRouterNotChat.any { it in lower } -> Unit
        !info.supportsTools && !includeModelsWithoutTools -> Unit
        else -> chat += info.copy(kind = ModelKind.CHAT)
      }
    }
    return ModelCatalogue(
      chat = chat.sortedWith(compareBy<ModelInfo> { !it.free }.thenBy { it.displayName.lowercase() }),
      stt = preferredFirst(stt, AiDefaults.OPENROUTER_STT),
      image = image.distinctBy { it.id },
    )
  }

  internal val rasterFormats = listOf("png", "jpeg", "webp")

  internal fun vectorOnly(model: String): Boolean = model.lowercase().split('/', '-', '_', ':').any {
    it == "svg" || it == "vector" || it == "vectorize" || it == "vectorizer"
  }

  /** Le modalità e i prezzi sono nel catalogo generale, i riferimenti e i formati in /images/models. */
  internal fun openRouterImages(general: JsonElement?, dedicated: JsonElement?): List<ModelInfo> {
    val byId = dedicated["data"].asArray().associateBy { it["id"].string() }
    val entries = general["data"].asArray().mapNotNull { element ->
      val item = element as? JsonObject ?: return@mapNotNull null
      val features = byId[item["id"].string()]["supported_parameters"] as? JsonObject ?: return@mapNotNull item
      JsonObject(item + ("supported_parameters" to features))
    }
    return openRouter(JsonObject(mapOf("data" to kotlinx.serialization.json.JsonArray(entries)))).image
  }

  private fun prices(pricing: JsonElement?): Map<String, Double> =
    (pricing as? JsonObject)?.mapNotNull { (name, value) ->
      value.double()?.takeIf { it.isFinite() }?.let { name to it }
    }?.toMap().orEmpty()

  private val imagePrices = setOf("prompt", "completion", "request", "image", "image_output", "image_token", "web_search")

  internal fun freeImage(id: String, prices: Map<String, Double>): Boolean =
    id != "openrouter/auto" && prices.keys.containsAll(imagePrices) && prices.values.all { it == 0.0 }

  /**
   * /audio/transcriptions/models dichiara le capacità. Solo /models fornisce i prezzi, per id esatto.
   *
   * P-73 · Il catalogo generale con `output_modalities=text,transcription` ([OpenRouterProvider.MODELS_PATH]) elenca anche
   * i modelli di trascrizione che l'elenco delle capacità non ha ancora: il 12/12/2026 `fish-audio/transcribe-2-pro:free`, il
   * primo gratuito, e due varianti `:batch`. Entrano coi soli prezzi e con le capacità prudenti (niente tempi, niente
   * vocabolario); le varianti `:batch` no, perché sono il listino delle richieste in blocco e la trascrizione dell'engine è
   * sincrona. Un modello è gratuito se ha `:free` o se tutti i prezzi noti sono zero: zero vale zero in ogni unità.
   */
  fun openRouterTranscriptions(body: JsonElement?, general: JsonElement?): List<ModelInfo> {
    val byId = general["data"].asArray().associateBy { it["id"].string() }
    val listed = body["data"].asArray().mapNotNullTo(HashSet()) { it["id"].string()?.trim() }
    val onlyGeneral = general["data"].asArray().filter { entry ->
      val id = entry["id"].string()?.trim().orEmpty()
      id.isNotEmpty() && id !in listed && !id.endsWith(":batch") &&
        entry["architecture"]["output_modalities"].asArray().any { it.string() == "transcription" }
    }
    val models = (body["data"].asArray() + onlyGeneral).mapNotNull { entry ->
      val id = entry["id"].string()?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
      val modality = entry["output_modalities"].asArray().firstOrNull { it["type"].string() == "transcription" }
      val parameters = modality["supported_parameters"] ?: entry["supported_parameters"]
      val granularities = parameters["timestamp_granularities"]
      val values = (granularities["items"]["values"] ?: granularities["values"] ?: granularities).asArray().mapNotNull { it.string() }
      val format = parameters["response_format"]
      val formats = (format["values"] ?: format).asArray().mapNotNull { it.string() }
      val timing = when {
        formats.isNotEmpty() && "verbose_json" !in formats -> TranscriptionTiming.NONE
        "word" in values -> TranscriptionTiming.WORD
        "segment" in values || "verbose_json" in formats -> TranscriptionTiming.SEGMENT
        else -> TranscriptionTiming.NONE
      }
      val price = byId[id]["pricing"] as? JsonObject
      val known = prices(price)
      val free = (id.endsWith(":free") || known["audio"] == 0.0 || (known.isNotEmpty() && known.values.all { it == 0.0 })) &&
        price?.values?.all { it.double() == 0.0 } != false
      val limit = parameters["keyterms"]["max_items"].double()?.toInt()?.takeIf { it > 0 }
      val supportsPrompt = parameters["prompt"] != null || parameters.asArray().any { it.string() == "prompt" } ||
        (id.substringBefore('/') in setOf("openai", "groq", "azure", "together") && "diarize" !in id)
      ModelInfo(id, entry["name"].string() ?: id, ModelKind.STT, supportsTools = false, audioInput = true,
        free = free, timing = timing, vocabulary = supportsPrompt || limit != null, pricing = known, keytermLimit = limit)
    }
    return preferredFirst(models, AiDefaults.OPENROUTER_STT).sortedByDescending {
      it.id == "cohere/transcribe-2" && it.timing == TranscriptionTiming.WORD
    }
  }

  fun mistral(body: JsonElement?): ModelCatalogue {
    val models = body["data"].asArray().mapNotNull { entry ->
      val id = entry["id"].string()?.takeIf { it.startsWith("voxtral-") && "transcribe" in it && "realtime" !in it }
        ?: return@mapNotNull null
      ModelInfo(id, entry["name"].string() ?: id, ModelKind.STT, supportsTools = false, audioInput = true,
        timing = TranscriptionTiming.SEGMENT, vocabulary = true)
    }
    return ModelCatalogue(emptyList(), preferredFirst(models, AiDefaults.MISTRAL_STT))
  }

  /** Il preferito in testa, poi per contesto decrescente e nome: l'ordine di un elenco da scegliere. */
  fun preferredFirst(models: List<ModelInfo>, preferred: String): List<ModelInfo> =
    models.distinctBy { it.id }.sortedWith(
      compareBy<ModelInfo> { it.id != preferred }
        .thenByDescending { it.contextWindow ?: 0 }
        .thenBy { it.id.lowercase() },
    )
}

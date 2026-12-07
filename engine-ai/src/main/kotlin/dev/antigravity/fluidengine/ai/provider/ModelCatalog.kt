package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.net.asArray
import dev.antigravity.fluidengine.ai.net.double
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Dai cataloghi grezzi dei tre provider agli elenchi che l'utente sfoglia: chat da una parte,
 * trascrizione dall'altra, tutto il resto (embedding, immagini, voci, guardie) fuori. Le regole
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
        "whisper" in lower -> stt += ModelInfo(id, id, ModelKind.STT)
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

  fun gemini(models: JsonElement?): ModelCatalogue {
    val chat = mutableListOf<ModelInfo>()
    val stt = mutableListOf<ModelInfo>()
    models.asArray().forEach { entry ->
      val id = entry["name"].string()?.removePrefix("models/")?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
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
        "transcribe" in lower && "live" !in lower -> stt += info.copy(kind = ModelKind.STT)
        "generateContent" !in methods -> Unit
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
    )
  }

  fun openRouter(body: JsonElement?, includeModelsWithoutTools: Boolean = false): ModelCatalogue {
    val chat = mutableListOf<ModelInfo>()
    val stt = mutableListOf<ModelInfo>()
    body["data"].asArray().forEach { entry ->
      val id = entry["id"].string()?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
      val lower = id.lowercase()
      val parameters = entry["supported_parameters"].asArray().mapNotNull { it.string() }
      val inputs = entry["architecture"]["input_modalities"].asArray().mapNotNull { it.string() }
      val outputs = entry["architecture"]["output_modalities"].asArray().mapNotNull { it.string() }
      val pricing = entry["pricing"] as? JsonObject
      val prompt = pricing?.get("prompt").double()
      val completion = pricing?.get("completion").double()
      val hasPositivePrice = pricing?.values?.any { (it.double() ?: 0.0) > 0.0 } == true
      val free = !hasPositivePrice && (lower.endsWith(":free") || (prompt == 0.0 && completion == 0.0))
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
        transcription -> {
          // In trascrizione il costo audio deve essere noto, salvo il suffisso :free.
          val audio = pricing?.get("audio")
          val request = pricing?.get("request")
          val freeStt = free &&
            (pricing?.get("prompt") == null || prompt == 0.0) &&
            (pricing?.get("completion") == null || completion == 0.0) &&
            (audio?.let { it.double() == 0.0 } ?: lower.endsWith(":free")) &&
            (request == null || request.double() == 0.0)
          stt += info.copy(kind = ModelKind.STT, free = freeStt)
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
    )
  }

  /** Il preferito in testa, poi per contesto decrescente e nome: l'ordine di un elenco da scegliere. */
  fun preferredFirst(models: List<ModelInfo>, preferred: String): List<ModelInfo> =
    models.distinctBy { it.id }.sortedWith(
      compareBy<ModelInfo> { it.id != preferred }
        .thenByDescending { it.contextWindow ?: 0 }
        .thenBy { it.id.lowercase() },
    )
}

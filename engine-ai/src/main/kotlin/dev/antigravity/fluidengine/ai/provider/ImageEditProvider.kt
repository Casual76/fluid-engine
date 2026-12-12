package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.BadReason
import dev.antigravity.fluidengine.ai.net.asArray
import dev.antigravity.fluidengine.ai.net.at
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import java.util.Base64
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Una sola modifica, con il modello scelto e senza riserve automatiche. */
interface ImageEditProvider {
  suspend fun editImage(request: ImageEditRequest): ImageEditResult
}

/**
 * Foto già orientata e ripulita dall'ospite. [mask] è un PNG binario delle stesse dimensioni, bianco da cambiare.
 * [size] è la risoluzione richiesta, per esempio 1K. Per un client OpenRouter diretto passare [ModelInfo.imageOnly].
 */
class ImageEditRequest(
  val model: String,
  val bytes: ByteArray,
  val mime: String,
  val instruction: String,
  val mask: ByteArray? = null,
  val size: String? = null,
  val imageOnly: Boolean = false,
  val lifecycle: ProviderAttemptLifecycle = ProviderAttemptLifecycle.None,
) {
  init {
    require(model.isNotBlank() && instruction.isNotBlank())
    require(bytes.size in 1..20 * 1024 * 1024 && mime in setOf("image/jpeg", "image/png", "image/webp"))
    require(mask == null || mask.size in 1..4 * 1024 * 1024)
  }

  /** La maschera non lascia il telefono per i modelli privi di supporto nativo. */
  internal val nativeMask get() = mask?.takeIf { model.removePrefix("models/") == "gemini-nano-banana-3" }
}

class ImageEditResult(
  val bytes: ByteArray,
  val mime: String,
  val text: String?,
  val servedModel: String?,
  val usage: Usage?,
)

internal object ImageEditCodec {
  private const val TimeoutMillis = 120_000L

  suspend fun send(
    http: AiHttp,
    id: ProviderId,
    url: String,
    headers: Map<String, String>,
    request: ImageEditRequest,
    body: JsonObject,
  ): ImageEditResult {
    val gemini = id == ProviderId.GEMINI
    val payload = body.toString().toByteArray()
    val binary = request.bytes.size.toLong() + if (gemini) (request.nativeMask?.size ?: 0) else 0
    return ProviderWireAttempt.beginImageEdit(id, request, payload.size.toLong(), binary).execute {
      try {
        val result = withTimeout(TimeoutMillis) {
          http.postJson(url, headers, payload, TimeoutMillis.toInt(), onResponse = this@execute::response,
            onErrorBody = { usage = if (gemini) GeminiCodec.usage(it["usageMetadata"]) else OpenAiCompatCodec.usage(it["usage"]) })
        }
        val json = result.body
        usage = if (gemini) GeminiCodec.usage(json["usageMetadata"]) else OpenAiCompatCodec.usage(json["usage"])
        checkMediaError(json, result.headers, "image_error")
        if (gemini) parseGemini(json, usage) else parseRouter(json, usage)
      } catch (e: AiError.BadRequest) {
        if (e.reason == BadReason.BLOCKED) refused(e.code)
        throw e
      }
    }
  }

  private fun refused(code: Int = 200): Nothing =
    throw AiError.BadRequest(code, "image_refused", BadReason.BLOCKED, providerMessage = null)

  private fun missing(): Nothing = throw AiError.Parse("image_no_result")

  private fun result(data: String?, mime: String?, text: String?, model: String?, usage: Usage?): ImageEditResult {
    if (data.isNullOrBlank()) missing()
    if (mime !in setOf("image/png", "image/jpeg", "image/webp")) throw AiError.Parse("image_unsupported_result")
    val bytes = try {
      Base64.getDecoder().decode(data)
    } catch (_: IllegalArgumentException) {
      missing()
    }
    if (!raster(bytes, requireNotNull(mime))) throw AiError.Parse("image_unsupported_result")
    return ImageEditResult(bytes, mime, text?.trim()?.takeIf { it.isNotEmpty() }, model, usage)
  }

  /** Il MIME dichiarato da solo non garantisce una foto. Su Android si verifica anche una decodifica ridotta. */
  private fun raster(bytes: ByteArray, mime: String): Boolean {
    if (bytes.size < 24) return false
    fun ascii(offset: Int, length: Int) = String(bytes, offset, length, Charsets.US_ASCII)
    val valid = when (mime) {
      "image/png" -> bytes.copyOfRange(0, 8).contentEquals(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)) &&
        ascii(12, 4) == "IHDR" && ascii(bytes.size - 8, 4) == "IEND"
      "image/jpeg" -> bytes[0] == (-1).toByte() && bytes[1] == (-40).toByte() && bytes[2] == (-1).toByte() &&
        bytes[bytes.lastIndex - 1] == (-1).toByte() && bytes.last() == (-39).toByte()
      "image/webp" -> ascii(0, 4) == "RIFF" && ascii(8, 4) == "WEBP" &&
        (ascii(12, 4) in listOf("VP8L", "VP8 ") || (ascii(12, 4) == "VP8X" && bytes[20].toInt() and 2 == 0))
      else -> false
    }
    if (!valid || android.os.Build.VERSION.SDK_INT == 0) return valid
    val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = 128 }
    val preview = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return false
    preview.recycle()
    return options.outMimeType == mime
  }

  private fun parseGemini(body: JsonElement?, usage: Usage?): ImageEditResult {
    val candidate = body["candidates"].at(0)
    val finish = candidate["finishReason"].string()
    if (body["promptFeedback"]["blockReason"].string() != null ||
      GeminiCodec.finishReason(finish, false) == FinishReason.BLOCKED ||
      finish in setOf("IMAGE_SAFETY", "IMAGE_PROHIBITED_CONTENT", "IMAGE_RECITATION")) refused()
    val parts = candidate["content"]["parts"].asArray().filterNot { it["thought"].string() == "true" }
    val image = parts.firstNotNullOfOrNull { it["inlineData"] ?: it["inline_data"] }
    return result(image["data"].string(), (image["mimeType"] ?: image["mime_type"]).string(),
      parts.mapNotNull { it["text"].string() }.joinToString(""), body["modelVersion"].string(), usage)
  }

  private fun parseRouter(body: JsonElement?, usage: Usage?): ImageEditResult {
    val choice = body["choices"].at(0)
    val message = choice["message"]
    if (choice["finish_reason"].string() == "content_filter" || !message["refusal"].string().isNullOrBlank()) refused()
    val model = OpenAiCompatCodec.servedModel(body)
    val output = body["data"].at(0)
    if (output != null) return result(output["b64_json"].string(), output["media_type"].string(), null, model, usage)
    // Solo dati nella risposta. Mai una seconda richiesta a un URL suggerito dal servizio.
    for (entry in message["images"].asArray()) {
      val url = (entry["image_url"] ?: entry["imageUrl"])["url"].string() ?: continue
      if (!url.startsWith("data:image/") || ";base64," !in url) continue
      val mime = url.substringBefore(";base64,").removePrefix("data:")
      return result(url.substringAfter(";base64,"), mime, message["content"].string(), model, usage)
    }
    missing()
  }

  private fun inline(bytes: ByteArray, mime: String, reference: String?) = buildJsonObject {
    put("inlineData", buildJsonObject {
      put("mimeType", mime)
      put("data", Base64.getEncoder().encodeToString(bytes))
    })
    reference?.let { put("imageMetadata", buildJsonObject { put("referenceType", it) }) }
  }

  fun gemini(request: ImageEditRequest) = buildJsonObject {
    put("contents", buildJsonArray {
      add(buildJsonObject {
        put("role", "user")
        put("parts", buildJsonArray {
          val mask = request.nativeMask
          add(inline(request.bytes, request.mime, if (mask != null) "BASE_IMAGE" else null))
          if (mask != null) add(inline(mask, "image/png", "MASK"))
          add(buildJsonObject { put("text", request.instruction) })
        })
      })
    })
    put("generationConfig", buildJsonObject {
      put("responseModalities", buildJsonArray { add("TEXT"); add("IMAGE") })
      request.size?.let { put("imageConfig", buildJsonObject { put("imageSize", it) }) }
    })
  }

  fun router(request: ImageEditRequest, policy: OpenRouterDataPolicy, routing: OpenRouterRouting, format: String?) = buildJsonObject {
    put("model", request.model)
    if (request.imageOnly) {
      put("output_format", requireNotNull(format))
      put("prompt", request.instruction)
      put("input_references", buildJsonArray {
        add(buildJsonObject {
          put("type", "image_url")
          put("image_url", buildJsonObject {
            put("url", "data:${request.mime};base64,${Base64.getEncoder().encodeToString(request.bytes)}")
          })
        })
      })
      request.size?.let { put("resolution", it) }
    } else {
      val user = Message.User(listOf(ContentPart.Text(request.instruction), ContentPart.Image(request.bytes, request.mime)))
      put("messages", OpenAiCompatCodec.messages(listOf(user)))
      put("modalities", buildJsonArray { add("image"); add("text") })
      request.size?.let { put("image_config", buildJsonObject { put("image_size", it) }) }
    }
    if (policy == OpenRouterDataPolicy.DENY || routing == OpenRouterRouting.CHEAPEST) {
      put("provider", buildJsonObject {
        if (policy == OpenRouterDataPolicy.DENY) put("data_collection", "deny")
        if (routing == OpenRouterRouting.CHEAPEST) put("sort", "price")
      })
    }
  }
}

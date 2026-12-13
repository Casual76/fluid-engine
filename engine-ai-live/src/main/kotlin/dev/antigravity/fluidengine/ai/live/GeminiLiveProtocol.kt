package dev.antigravity.fluidengine.ai.live

import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiErrorMapper
import dev.antigravity.fluidengine.ai.net.BadReason
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.GeminiSchema
import dev.antigravity.fluidengine.ai.provider.Message
import java.util.Base64
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * P-65a · **I messaggi di Gemini Live** (`BidiGenerateContent`, `v1beta`), costruiti sullo schema del riferimento pubblico
 * (https://aistudio.google.com/api-reference/live, letto il 12/12/2026). Puro: si prova in JVM.
 *
 * In uscita un messaggio ha **esattamente uno** fra `setup`, `clientContent`, `realtimeInput`, `toolResponse`.
 */
internal object GeminiLiveProtocol {
  /** L'indirizzo con la chiave nell'intestazione `x-goog-api-key`. Senza chiave nell'indirizzo. */
  const val URL = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"

  /** L'indirizzo dei token effimeri (`Authorization: Token …`). */
  const val URL_CONSTRAINED =
    "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContentConstrained"

  const val INPUT_RATE = 16_000
  const val OUTPUT_RATE = 24_000
  const val INPUT_MIME = "audio/pcm;rate=16000"

  /**
   * I modelli che, per ricevere la chat iniziale in `clientContent` prima dell'audio, vogliono
   * `historyConfig.initialHistoryInClientContent` («For Gemini 3.8 and 3.1 models…», capabilities, «Incremental content
   * updates»). Da confermare col servizio vero (P-65b).
   */
  private val HISTORY_CONFIG_MODELS = listOf("gemini-3.8", "gemini-3.1")

  /** Vero se [model] vuole `historyConfig` per la chat iniziale. */
  fun wantsHistoryConfig(model: String): Boolean = HISTORY_CONFIG_MODELS.any { model.startsWith(it) }

  /**
   * Il primo messaggio. [handle] = la maniglia di ripresa (null: sessione nuova). [initialHistory] vero = la chat iniziale
   * arrivera' in `clientContent` e il modello la vuole annunciata (`historyConfig`): allora il servizio aspetta un
   * `turnComplete: true` prima dell'audio, senza rispondere.
   */
  fun setup(config: LiveSessionConfig, model: String, handle: String?, initialHistory: Boolean = false): String = buildJsonObject {
    putJsonObject("setup") {
      put("model", "models/$model")
      putJsonObject("generationConfig") {
        putJsonArray("responseModalities") { add(JsonPrimitive("AUDIO")) }
        putJsonObject("speechConfig") {
          put("languageCode", config.language)
          config.voice?.let { voice -> putJsonObject("voiceConfig") { putJsonObject("prebuiltVoiceConfig") { put("voiceName", voice) } } }
        }
      }
      putJsonObject("systemInstruction") { putJsonArray("parts") { add(buildJsonObject { put("text", config.systemInstruction) }) } }
      if (config.tools.isNotEmpty() || config.googleSearch) {
        putJsonArray("tools") {
          if (config.tools.isNotEmpty()) {
            add(
              buildJsonObject {
                put(
                  "functionDeclarations",
                  buildJsonArray {
                    config.tools.forEach { tool ->
                      add(
                        buildJsonObject {
                          put("name", tool.name)
                          put("description", tool.description)
                          put("parameters", GeminiSchema.sanitize(tool.parameters))
                          // Gemini 4 Live e 3.8 Live sono NON_BLOCKING di serie: le letture si dichiarano BLOCKING apposta.
                          put("behavior", if (tool.name in config.asyncTools) "NON_BLOCKING" else "BLOCKING")
                        },
                      )
                    }
                  },
                )
              },
            )
          }
          if (config.googleSearch) add(buildJsonObject { putJsonObject("googleSearch") {} })
        }
      }
      putJsonObject("realtimeInputConfig") {
        when (val vad = config.vad) {
          is LiveVad.Server -> {
            putJsonObject("automaticActivityDetection") {
              put("disabled", false)
              put("startOfSpeechSensitivity", if (vad.startSensitivity == LiveSensitivity.High) "START_SENSITIVITY_HIGH" else "START_SENSITIVITY_LOW")
              put("endOfSpeechSensitivity", if (vad.endSensitivity == LiveSensitivity.High) "END_SENSITIVITY_HIGH" else "END_SENSITIVITY_LOW")
              put("prefixPaddingMs", vad.prefixPaddingMillis)
              put("silenceDurationMs", vad.silenceMillis)
            }
            put("activityHandling", "START_OF_ACTIVITY_INTERRUPTS")
          }
          LiveVad.Client -> putJsonObject("automaticActivityDetection") { put("disabled", true) }
        }
      }
      putJsonObject("sessionResumption") { handle?.let { put("handle", it) } }
      if (initialHistory) putJsonObject("historyConfig") { put("initialHistoryInClientContent", true) }
      if (config.compression) putJsonObject("contextWindowCompression") { putJsonObject("slidingWindow") {} }
      if (config.transcripts) {
        putJsonObject("inputAudioTranscription") {}
        putJsonObject("outputAudioTranscription") { if (config.wordTimestamps) put("wordTimestamp", true) }
      }
    }
  }.toString()

  /** Un fotogramma del microfono, gia' a 16 kHz, in base64. */
  fun audio(pcm16k: ByteArray): String = buildJsonObject {
    putJsonObject("realtimeInput") {
      putJsonObject("audio") {
        put("data", Base64.getEncoder().encodeToString(pcm16k))
        put("mimeType", INPUT_MIME)
      }
    }
  }.toString()

  fun activity(start: Boolean): String = buildJsonObject {
    putJsonObject("realtimeInput") { putJsonObject(if (start) "activityStart" else "activityEnd") {} }
  }.toString()

  /**
   * Testo del cliente. Con [turnComplete] falso si aggiunge al contesto **senza** far rispondere il modello (ma ferma la
   * generazione in corso: «A message here will interrupt any current model generation»); con vero il modello risponde.
   */
  fun clientText(turns: List<Pair<String, String>>, turnComplete: Boolean): String = buildJsonObject {
    putJsonObject("clientContent") {
      putJsonArray("turns") {
        turns.forEach { (role, text) ->
          add(buildJsonObject { put("role", role); putJsonArray("parts") { add(buildJsonObject { put("text", text) }) } })
        }
      }
      put("turnComplete", turnComplete)
    }
  }.toString()

  /** La chat da cui si parte: solo il testo, `user` e `model`. Il prompt di sistema sta gia' nel setup. */
  fun contextTurns(context: List<Message>): List<Pair<String, String>> = context.mapNotNull { m ->
    when (m) {
      is Message.User -> m.text.takeIf { it.isNotBlank() }?.let { "user" to it }
      is Message.Assistant -> m.text?.takeIf { it.isNotBlank() }?.let { "model" to it }
      is Message.System, is Message.ToolResult -> null
    }
  }

  /** La risposta a uno strumento, per id. [scheduling] solo per gli strumenti asincroni (`WHEN_IDLE`). */
  fun toolResponse(id: String, name: String, response: JsonObject, scheduling: String?): String = buildJsonObject {
    putJsonObject("toolResponse") {
      putJsonArray("functionResponses") {
        add(
          buildJsonObject {
            put("id", id)
            put("name", name)
            put(
              "response",
              if (scheduling == null) response else JsonObject(response + ("scheduling" to JsonPrimitive(scheduling))),
            )
          },
        )
      }
    }
  }.toString()

  /** «1.5s», «250ms» → millisecondi; null se non e' una durata. */
  fun durationMillis(raw: String?): Long? = raw?.let { AiErrorMapper.parseDuration(it) }?.let { (it * 1000).toLong() }

  fun decodeAudio(data: String): ByteArray? = runCatching { Base64.getDecoder().decode(data) }.getOrNull()

  /** Le parti audio di un `modelTurn`. */
  fun audioParts(parts: JsonArray?): List<String> = parts.orEmpty().mapNotNull { part ->
    val inline = (part as? JsonObject)?.get("inlineData") as? JsonObject ?: return@mapNotNull null
    val mime = (inline["mimeType"] as? JsonPrimitive)?.content.orEmpty()
    if (!mime.startsWith("audio/pcm")) return@mapNotNull null
    (inline["data"] as? JsonPrimitive)?.content
  }
}

/** Com'e' finito un tentativo di apertura: pronto, modello inesistente, chiave non accettata nell'intestazione, errore. */
internal sealed interface GeminiAttempt {
  class Ready(val socket: LiveSocket) : GeminiAttempt
  data object ModelMissing : GeminiAttempt
  data object HeaderRejected : GeminiAttempt
  class Failed(val error: AiError) : GeminiAttempt
}

/**
 * Dal codice di chiusura (o dal codice HTTP dell'apertura) e dal motivo a un [AiError], con le regole della pagina degli
 * errori di Gemini (https://aistudio.google.com/docs/api-errors, «Live API WebSocket close codes»): 1007 richiesta non
 * valida, 1008 credenziali, modello o regione, inattivita', 1011 quota o errore del server, 1006 rete.
 *
 * Le frasi esatte del servizio non sono documentate: le parole cercate qui sono quelle dei messaggi di Gemini REST (da
 * verificare con il servizio vero, P-65b).
 */
internal object GeminiLiveErrors {
  fun classifyOpening(closeCode: Int?, httpCode: Int?, reason: String?): GeminiAttempt {
    val clean = clean(reason)
    val text = clean.orEmpty().lowercase()
    // «Modello inesistente» solo per una chiusura 1008 che lo dice: mai per un 1007 (un parametro rifiutato) ne' per un
    // HTTP 404 dell'apertura, quando il modello non e' ancora stato mandato.
    if (closeCode == 1008 && isModelMissing(text)) return GeminiAttempt.ModelMissing
    if (isInvalidKey(text)) return GeminiAttempt.Failed(AiError.Unauthorized(message(clean, "chiave non valida"), httpCode ?: 401, AiErrorMapper.shorten(clean)))
    val credential = httpCode == 401 || httpCode == 403 || (closeCode == 1008 && CREDENTIAL_WORDS.any { it in text })
    if (credential) return GeminiAttempt.HeaderRejected
    return GeminiAttempt.Failed(error(closeCode, httpCode, reason))
  }

  /** Un errore a sessione aperta, o all'apertura quando non e' ne' il modello ne' la chiave. */
  fun error(closeCode: Int?, httpCode: Int?, reason: String?): AiError {
    val clean = clean(reason)
    val text = clean.orEmpty().lowercase()
    val details = AiErrorMapper.shorten(clean)
    httpCode?.let { return AiErrorMapper.map(it, emptyMap(), details.orEmpty()) }
    return when (closeCode) {
      1007 -> AiError.BadRequest(400, message(clean, "richiesta non valida"), BadReason.GENERIC, details)
      1008 -> when {
        isModelMissing(text) -> AiError.BadRequest(404, message(clean, "modello non disponibile"), BadReason.MODEL_UNAVAILABLE, details)
        isInvalidKey(text) || CREDENTIAL_WORDS.any { it in text } -> AiError.Unauthorized(message(clean, "credenziali rifiutate"), 401, details)
        // Una seconda sessione sulla stessa maniglia (409 ALREADY_EXISTS): passa quando l'altra si chiude, si riprova.
        isAlreadyExists(text) -> AiError.Server(409, message(clean, "sessione gia' aperta su questa maniglia"), details)
        else -> AiError.BadRequest(409, message(clean, "sessione chiusa dal servizio"), BadReason.GENERIC, details)
      }
      1011 -> if (isQuota(text)) {
        AiError.RateLimited(null, RateLimitInfo.EMPTY, message = message(clean, "limite raggiunto"), httpCode = 429, providerMessage = details)
      } else {
        AiError.Server(503, message(clean, "errore del servizio"), details)
      }
      null, 1006 -> AiError.Network("rete")
      else -> AiError.Server(closeCode, message(clean, "chiusura $closeCode"), details)
    }
  }

  /**
   * Una chiusura da cui ci si riprende riaprendo con la maniglia: la rete, il servizio di passaggio, l'inattivita', la
   * sessione doppia sulla stessa maniglia (`409 ALREADY_EXISTS`, documentata col 1008).
   */
  fun transient(closeCode: Int?, reason: String?): Boolean {
    val text = clean(reason).orEmpty().lowercase()
    return when (closeCode) {
      null, 1001, 1006 -> true
      1011 -> !isQuota(text)
      1008 -> "inactivity" in text || isAlreadyExists(text)
      else -> false
    }
  }

  /** Un errore dopo cui riprovare la ripresa: la rete, il tempo, il servizio (compresa la sessione doppia). */
  fun transient(error: AiError): Boolean = error is AiError.Network || error is AiError.Timeout || error is AiError.Server

  /** Il motivo del servizio senza chiavi ne' token effimeri, prima di qualunque altro uso. */
  fun clean(reason: String?): String? = reason?.let { TOKEN.replace(it, "***") }

  private fun message(reason: String?, fallback: String): String = AiErrorMapper.shorten(reason) ?: fallback

  /** Le frasi documentate (il testo dell'API REST) o il codice NOT_FOUND col modello. */
  private fun isModelMissing(text: String): Boolean =
    "is not found for api version" in text || "not supported for bidigeneratecontent" in text ||
      (("not_found" in text || "not found" in text) && "model" in text)

  private fun isAlreadyExists(text: String): Boolean = "already_exists" in text || "already exists" in text

  private fun isInvalidKey(text: String): Boolean = INVALID_KEY_WORDS.any { it in text }

  private fun isQuota(text: String): Boolean = QUOTA_WORDS.any { it in text }

  private val TOKEN = Regex("(auth_tokens/[A-Za-z0-9_\\-.]+|Token\\s+\\S+)")
  private val INVALID_KEY_WORDS = listOf("api key not valid", "api_key_invalid", "invalid api key", "api key expired", "key expired")
  private val CREDENTIAL_WORDS = listOf("unregistered callers", "unauthenticated", "permission_denied", "permission denied", "credential")
  private val QUOTA_WORDS = listOf("resource_exhausted", "resource exhausted", "quota", "rate limit", "429")
}

package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiErrorMapper
import dev.antigravity.fluidengine.ai.net.BadReason
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.net.UnconfirmedSseEnd
import dev.antigravity.fluidengine.ai.net.asArray
import dev.antigravity.fluidengine.ai.net.at
import dev.antigravity.fluidengine.ai.net.double
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import java.io.File
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Gemini via `generateContent` (stabile; l'Interactions API e' ancora beta). Le parti del modello
 * si conservano grezze in [Message.Assistant.raw] e si rimandano identiche: Gemini 3 pretende di
 * rivedere le sue thought signature sulle `functionCall`, e una parte ricostruita a mano senza
 * firma e' un 400. Per le chiamate nate altrove (dopo un cambio di provider) c'e' il valore di
 * bypass documentato.
 */
class GeminiProvider(
  private val http: AiHttp,
  private val apiKey: String,
  private val baseUrl: String = BASE_URL,
) : ChatProvider, ImageEditProvider {

  /** I ripieghi gia' serviti a un modello (4.0, F9.10d): la memoria del client, condivisa dai provider della factory. */
  private val rejected: RejectedFields get() = RejectedFields.of(http)

  private fun remembered(request: ChatRequest): Set<Fallback> =
    rejected.of(id, baseUrl, request.model).mapNotNull { name -> Fallback.entries.firstOrNull { it.name == name } }.toSet()

  private fun remember(request: ChatRequest, fallbacks: Set<Fallback>) = rejected.remember(id, baseUrl, request.model, fallbacks.mapTo(HashSet()) { it.name })

  override val id: ProviderId = ProviderId.GEMINI

  private fun headers(): Map<String, String> = mapOf("x-goog-api-key" to apiKey)

  /**
   * Le degradazioni successive quando un 400 nomina un campo: prima il livello, poi via tutto. R39 · P-94: [NO_THOUGHTS]
   * toglie solo `includeThoughts`, se un modello lo rifiuta per nome; il pensiero resta chiesto com'era.
   */
  private enum class Fallback { NONE, THINKING_LOW, NO_THINKING, OPENAPI_SCHEMA, NO_THOUGHTS }

  private fun checkChat(model: String) {
    if (ModelCatalog.geminiId(model) == null || ModelCatalog.geminiImage(model)) throw ProviderAdmissionDenied("not_ready", id)
  }

  override suspend fun complete(request: ChatRequest): ChatTurn {
    checkChat(request.model)
    var fallbacks = remembered(request)
    while (true) {
      try {
        val payload = body(request, fallbacks, stream = false)
        val turn = ProviderWireAttempt.begin(request, dispatch(request, fallbacks), payload, false).execute {
          val result = http.postJson(url(request.model, "generateContent"), headers(), payload, request.readTimeoutMillis,
            onResponse = { code, headers -> response(code); rateLimit = AiErrorMapper.parseRateLimit(headers) })
          response(result.code)
          rateLimit = result.rateLimit
          usage = GeminiCodec.usage(result.body["usageMetadata"])
          GeminiCodec.parseResponse(result.body, result.rateLimit)
        }
        remember(request, fallbacks)
        return turn
      } catch (e: AiError.BadRequest) {
        fallbacks = nextFallback(e, fallbacks) ?: throw e
      }
    }
  }

  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    checkChat(request.model)
    var fallbacks = remembered(request)
    while (true) {
      var started = false
      var rateLimit = RateLimitInfo.EMPTY
      val state = GeminiCodec.StreamState()
      val sawDone = AtomicBoolean(false)
      try {
        val payloadBody = body(request, fallbacks, stream = true)
        ProviderWireAttempt.begin(request, dispatch(request, fallbacks), payloadBody, true).execute {
          try {
            http.postJsonStream(
              url = url(request.model, "streamGenerateContent") + "?alt=sse",
              headers = headers(),
              body = payloadBody,
              chunkTimeoutMillis = request.readTimeoutMillis,
              onResponse = { code, headers -> response(code); rateLimit = AiErrorMapper.parseRateLimit(headers) },
              onDone = { sawDone.set(true) },
            ).flowOn(transport).collect { payload ->
              started = true
              partialResponse = true
              GeminiCodec.parseStreamChunk(payload, state).forEach { emit(it) }
            }
            // R39.5 · A2: se Gemini chiude lo stream dopo una functionCall senza finishReason ne' [DONE],
            // non si puo' sapere se il giro era finito o stava per arrivare MALFORMED_FUNCTION_CALL / MAX_TOKENS.
            if (!sawDone.get() && state.finish == null && state.callIndex > 0) {
              throw AiError.Parse("stream SSE terminato senza conferma dopo chiamata a strumento", UnconfirmedSseEnd())
            }
            if (!state.malformed) state.raw()?.let { emit(ChatDelta.Raw(it)) }
            emit(
              ChatDelta.Finish(
                state.finish ?: FinishReason.STOP,
                state.usage,
                rateLimit,
                if (state.malformed) emptyList() else state.citations.values.toList(),
              ).apply { declaredError = state.malformed },
            )
          } finally {
            usage = state.usage
            this.rateLimit = rateLimit
          }
        }
        remember(request, fallbacks)
        return@flow
      } catch (e: AiError.BadRequest) {
        if (started) throw e
        fallbacks = nextFallback(e, fallbacks) ?: throw e
      }
    }
  }

  /**
   * Solo per i rifiuti generici: un modello sparito il cui nome contiene "thinking", o un contesto
   * troppo lungo, non si aggiustano togliendo il thinking — si riproverebbe due volte per niente.
   */
  private fun nextFallback(e: AiError.BadRequest, current: Set<Fallback>): Set<Fallback>? {
    if (e.reason != BadReason.GENERIC) return null
    val message = e.message.orEmpty().lowercase()
    return when {
      ("includethoughts" in message || "include_thoughts" in message) && Fallback.NO_THOUGHTS !in current -> current + Fallback.NO_THOUGHTS
      "thinking" in message && Fallback.THINKING_LOW !in current -> current + Fallback.THINKING_LOW
      "thinking" in message && Fallback.NO_THINKING !in current -> current + Fallback.NO_THINKING
      ("schema" in message || "response_json" in message) && Fallback.OPENAPI_SCHEMA !in current -> current + Fallback.OPENAPI_SCHEMA
      else -> null
    }
  }

  private fun dispatch(request: ChatRequest, fallbacks: Set<Fallback>): ProviderDispatch {
    val effective = thinking(request, fallbacks)?.let { it["thinkingLevel"].string() ?: it["thinkingBudget"]?.toString() }
    return ProviderDispatch(id, request.model, request.reasoning, effective,
      if (effective == null) "OMITTED" else "SENT_UNVERIFIED",
      fallbacks.takeIf { it.isNotEmpty() }?.joinToString(",") { it.name })
  }

  /**
   * Il pensiero da chiedere (4.0, F9.10d): il livello del profilo della famiglia ([ModelProfiles.gemini]: niente `minimal`
   * ai Pro e ai Flash dal 3.7), il budget per i 2.5, niente per chi non pensa. Poi i ripieghi di un 400: il livello basso,
   * poi niente. Null = niente `thinkingConfig`.
   */
  private fun thinking(request: ChatRequest, fallbacks: Set<Fallback>, thoughts: Boolean = false): JsonObject? {
    if (Fallback.NO_THINKING in fallbacks) return null
    // R39 · P-94: con [thoughts] (lo stream) e un modello che pensa davvero, Gemini manda anche i riassunti dei pensieri
    // (le parti con `thought: true`), che diventano ChatDelta.Thinking. Un budget 0 (un Flash 2.5 spento) non pensa.
    val show = thoughts && Fallback.NO_THOUGHTS !in fallbacks
    val profile = ModelProfiles.gemini(request.model)
    profile.thinkingBudget?.let { budgets ->
      val budget = budgets[if (Fallback.THINKING_LOW in fallbacks) ReasoningLevel.LOW else request.reasoning] ?: return null
      return buildJsonObject {
        put("thinkingBudget", budget)
        if (show && budget > 0) put("includeThoughts", true)
      }
    }
    val level = if (Fallback.THINKING_LOW in fallbacks) "low" else profile.reasoningValue(request.reasoning) ?: return null
    return buildJsonObject {
      put("thinkingLevel", level)
      if (show) put("includeThoughts", true)
    }
  }

  private fun body(request: ChatRequest, fallbacks: Set<Fallback>, stream: Boolean = false): JsonObject = buildJsonObject {
    GeminiCodec.systemInstruction(request.messages)?.let { put("systemInstruction", it) }
    put("contents", GeminiCodec.contents(request.messages))
    // Le funzioni dell'app e la ricerca di Google sono due voci dello stesso elenco.
    if (request.tools.isNotEmpty() || request.webSearch) {
      put(
        "tools",
        buildJsonArray {
          if (request.tools.isNotEmpty()) add(buildJsonObject { put("functionDeclarations", GeminiCodec.declarations(request.tools)) })
          if (request.webSearch) add(buildJsonObject { put("google_search", buildJsonObject {}) })
        },
      )
    }
    if (request.tools.isNotEmpty()) {
      put("toolConfig", buildJsonObject { put("functionCallingConfig", GeminiCodec.callingConfig(request.toolChoice)) })
    }
    put(
      "generationConfig",
      buildJsonObject {
        val thinking = thinking(request, fallbacks, thoughts = stream)
        thinking?.let { put("thinkingConfig", it) }
        val profile = ModelProfiles.gemini(request.model)
        // F9.10d: il pensiero sta dentro maxOutputTokens; il suo posto si somma a quello della risposta quando pensa davvero.
        val thinks = thinking != null && (thinking["thinkingBudget"]?.let { (it as? JsonPrimitive)?.content?.toIntOrNull() ?: 0 } ?: 1) > 0
        request.maxOutputTokens?.let { answer -> put("maxOutputTokens", answer + (request.reasoningMaxTokens?.takeIf { thinks && it > 0 } ?: 0)) }
        // Dal 3.6 Gemini ignora la temperatura: non la si manda (chi la vuole e' il router, sui modelli che la leggono).
        request.temperature?.let { if (profile.acceptsTemperature) put("temperature", it) }
        request.jsonSchema?.let { schema ->
          put("responseMimeType", "application/json")
          if (Fallback.OPENAPI_SCHEMA in fallbacks) {
            put("responseSchema", GeminiSchema.sanitize(schema))
          } else {
            put("responseJsonSchema", schema)
          }
        }
      },
    )
  }

  override suspend fun editImage(request: ImageEditRequest): ImageEditResult =
    ImageEditCodec.send(http, id, url(request.model, "generateContent"), headers(), request, ImageEditCodec.gemini(request))

  internal var catalogAccess: CatalogAccess? = null

  override suspend fun listModels(): ModelCatalogue = catalogAccess.readCatalog {
    val models = mutableListOf<JsonElement>()
    var pageToken: String? = null
    do {
      val url = "$baseUrl/models?pageSize=200" + (pageToken?.let { "&pageToken=$it" } ?: "")
      val body = http.getCatalog(url, headers())
      models += body["models"].asArray()
      pageToken = body["nextPageToken"].string()?.takeIf { it.isNotBlank() }
    } while (pageToken != null && models.size < 2_000)
    ModelCatalog.gemini(JsonArray(models))
  }

  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript {
    val audioBytes = audio.readBytes()
    val name = options.model.removePrefix("models/")
    if ("transcribe" in name && "live" !in name) {
      val payload = TranscriptionCodec.geminiBody(audioBytes, mime, options).toString().toByteArray()
      return ProviderWireAttempt.beginTranscription(id, name, payload.size.toLong(), audioBytes.size.toLong()).transcription {
        val result = http.postJson("$baseUrl/interactions", headers(), payload, onResponse = this::response,
          onErrorBody = { usage = TranscriptionCodec.geminiUsage(it["usage"]) })
        usage = TranscriptionCodec.geminiUsage(result.body["usage"])
        TranscriptionCodec.gemini(result.body, options, usage, result.headers)
      }
    }
    val prompt = buildString {
      append("Transcribe the speech in this audio verbatim")
      options.languageHint()?.let { append(" (language: $it)") }
      append(". Reply with the transcript only, no comments.")
      options.prompt?.takeIf { it.isNotBlank() }?.let { append(" Context: ").append(it) }
    }
    val body = buildJsonObject {
      put(
        "contents",
        buildJsonArray {
          add(
            buildJsonObject {
              put(
                "parts",
                buildJsonArray {
                  add(buildJsonObject { put("text", prompt) })
                  add(
                    buildJsonObject {
                      put(
                        "inlineData",
                        buildJsonObject {
                          put("mimeType", mime)
                          put("data", Base64.getEncoder().encodeToString(audioBytes))
                        },
                      )
                    },
                  )
                },
              )
            },
          )
        },
      )
      put("generationConfig", buildJsonObject { put("temperature", 0) })
    }
    val payload = body.toString().toByteArray(Charsets.UTF_8)
    suspend fun transcribeWith(model: String): Transcript =
      ProviderWireAttempt.beginTranscription(id, model, payload.size.toLong(), audioBytes.size.toLong()).transcription {
        val result = http.postJson(url(model, "generateContent"), headers(), payload, onResponse = this::response,
          onErrorBody = { usage = GeminiCodec.usage(it["usageMetadata"]) })
        usage = GeminiCodec.usage(result.body["usageMetadata"])
        checkMediaError(result.body, result.headers, "transcription_error")
        val candidate = result.body["candidates"].at(0)
        val finish = candidate["finishReason"].string()
        if (result.body["promptFeedback"]["blockReason"].string() != null ||
          GeminiCodec.finishReason(finish, false) == FinishReason.BLOCKED) {
          throw AiError.BadRequest(200, "transcription_blocked", BadReason.BLOCKED, providerMessage = null)
        }
        if (candidate == null || (finish != null && finish != "STOP")) {
          throw AiError.Parse("transcription_incomplete")
        }
        val parts = candidate["content"]["parts"].asArray().filterNot { it["thought"].string() == "true" }
        if (parts.isEmpty()) throw AiError.Parse("transcription_no_text")
        val text = parts.joinToString("") { it["text"].textValue() ?: throw AiError.Parse("transcription_no_text") }.trim()
        Transcript(text = text, language = options.language, servedModel = result.body["modelVersion"].string(), usage = usage)
      }

    return try {
      transcribeWith(name)
    } catch (e: AiError.BadRequest) {
      // Il modello di trascrizione puo' non esistere per questa chiave: un flash lo fa lo stesso.
      val unavailable = e.reason == BadReason.MODEL_UNAVAILABLE || e.message.equals("unsupported model", ignoreCase = true)
      if (options.longJob || name == FALLBACK_TRANSCRIBE_MODEL || options.timestamps != TranscriptionTiming.NONE ||
        e.code !in setOf(400, 404) || !unavailable) throw e
      try {
        transcribeWith(FALLBACK_TRANSCRIBE_MODEL)
      } catch (denied: ProviderAdmissionDenied) {
        // R36: il budget dell'app non ammette il ripiego. Il 400 del primo modello resta col no, per chi lo diagnostica.
        denied.addSuppressed(e)
        throw denied
      }
    }
  }

  private fun url(model: String, method: String): String = "$baseUrl/models/${model.removePrefix("models/")}:$method"

  companion object {
    const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
    const val FALLBACK_TRANSCRIBE_MODEL = "gemini-3.6-flash"
  }
}

/** Il dialetto `contents/parts` di Gemini, puro e testabile. */
object GeminiCodec {

  /** Il valore di bypass documentato per le functionCall che Gemini non ha firmato lui. */
  const val SKIP_SIGNATURE = "skip_thought_signature_validator"

  fun systemInstruction(messages: List<Message>): JsonObject? {
    val text = messages.filterIsInstance<Message.System>().joinToString("\n\n") { it.text }.trim()
    if (text.isEmpty()) return null
    return buildJsonObject { put("parts", buildJsonArray { add(buildJsonObject { put("text", text) }) }) }
  }

  /**
   * I contenuti della richiesta. Dalla 4.0 (F9.10g) la `functionResponse` porta l'`id` della `functionCall` a cui risponde,
   * quando Gemini gliel'ha dato (Gemini 3 lo da' a ogni chiamata, e la documentazione chiede di rimandarlo): con due
   * chiamate parallele allo stesso strumento le risposte non si appaiano piu' per ordine. Una chiamata nata altrove (un
   * altro servizio, un Gemini che l'id non lo dava) resta senza, come prima.
   */
  fun contents(messages: List<Message>): JsonArray = buildJsonArray {
    var pendingResults = mutableListOf<Message.ToolResult>()
    // Gli id delle functionCall che Gemini ha visto davvero: quelli delle sue parti grezze.
    val geminiIds = HashSet<String>()
    fun flushResults() {
      if (pendingResults.isEmpty()) return
      add(
        buildJsonObject {
          put("role", "user")
          put(
            "parts",
            buildJsonArray {
              pendingResults.forEach { result ->
                add(
                  buildJsonObject {
                    put(
                      "functionResponse",
                      buildJsonObject {
                        if (result.callId in geminiIds) put("id", result.callId)
                        put("name", result.name)
                        put("response", buildJsonObject { put("content", result.content) })
                      },
                    )
                  },
                )
              }
            },
          )
        },
      )
      pendingResults = mutableListOf()
    }
    messages.forEach { message ->
      when (message) {
        is Message.System -> Unit
        is Message.User -> {
          flushResults()
          add(buildJsonObject { put("role", "user"); put("parts", userParts(message.parts)) })
        }
        is Message.Assistant -> {
          flushResults()
          val rawParts = (message.raw as? JsonArray)?.takeIf { message.rawProvider == ProviderId.GEMINI && it.isNotEmpty() }
          rawParts?.forEach { part -> part["functionCall"]["id"].string()?.takeIf { it.isNotBlank() }?.let(geminiIds::add) }
          add(
            buildJsonObject {
              put("role", "model")
              put(
                "parts",
                rawParts ?: buildJsonArray {
                  message.text?.takeIf { it.isNotBlank() }?.let { add(buildJsonObject { put("text", it) }) }
                  message.toolCalls.forEach { call ->
                    add(
                      buildJsonObject {
                        put("functionCall", buildJsonObject { put("name", call.name); put("args", call.arguments) })
                        put("thoughtSignature", call.thoughtSignature ?: SKIP_SIGNATURE)
                      },
                    )
                  }
                  if (message.text.isNullOrBlank() && message.toolCalls.isEmpty()) add(buildJsonObject { put("text", "") })
                },
              )
            },
          )
        }
        is Message.ToolResult -> pendingResults += message
      }
    }
    flushResults()
  }

  /** Le parti di un messaggio dell'utente: testo com'e', immagini e documenti come `inlineData`. */
  fun userParts(parts: List<ContentPart>): JsonArray = buildJsonArray {
    parts.forEach { part ->
      add(
        when (part) {
          is ContentPart.Text -> buildJsonObject { put("text", part.text) }
          is ContentPart.Image -> inlineData(part.mime, part.bytes)
          is ContentPart.Document -> inlineData(part.mime, part.bytes)
        },
      )
    }
    if (parts.isEmpty()) add(buildJsonObject { put("text", "") })
  }

  private fun inlineData(mime: String, bytes: ByteArray): JsonObject = buildJsonObject {
    put("inlineData", buildJsonObject { put("mimeType", mime); put("data", Base64.getEncoder().encodeToString(bytes)) })
  }

  fun declarations(tools: List<ToolSpec>): JsonArray = buildJsonArray {
    tools.forEach { tool ->
      add(
        buildJsonObject {
          put("name", tool.name)
          put("description", tool.description)
          put("parameters", GeminiSchema.sanitize(tool.parameters))
        },
      )
    }
  }

  fun callingConfig(choice: ToolChoice): JsonObject = buildJsonObject {
    when (choice) {
      ToolChoice.Auto -> put("mode", "AUTO")
      ToolChoice.None -> put("mode", "NONE")
      ToolChoice.Required -> put("mode", "ANY")
      is ToolChoice.Named -> {
        put("mode", "ANY")
        put("allowedFunctionNames", buildJsonArray { add(JsonPrimitive(choice.name)) })
      }
    }
  }

  /**
   * Il livello di prima della 4.0, uguale per tutti i Gemini (`NONE` -> `minimal`). Dalla F9.10d la richiesta usa il profilo
   * della famiglia ([ModelProfiles.gemini]), che ai Pro e ai Flash dal 3.7 manda `low` al posto di `minimal`.
   */
  fun thinkingLevel(level: ReasoningLevel): String = when (level) {
    ReasoningLevel.NONE -> "minimal"
    ReasoningLevel.LOW -> "low"
    ReasoningLevel.MEDIUM -> "medium"
    ReasoningLevel.HIGH -> "high"
  }

  fun usage(json: JsonElement?): Usage? {
    val prompt = json["promptTokenCount"].double()?.toInt() ?: if (json["totalTokenCount"].double() != null ||
      json["candidatesTokenCount"].double() != null || json["thoughtsTokenCount"].double() != null) 0 else return null
    val completion = json["candidatesTokenCount"].double()?.toInt() ?: 0
    val thoughts = json["thoughtsTokenCount"].double()?.toInt() ?: 0
    val total = json["totalTokenCount"].double()?.toInt() ?: (prompt + completion + thoughts)
    // F9.10a: la cache implicita di Gemini e i pensieri, a parte (i pensieri restano anche dentro l'uscita, come prima).
    return Usage(
      prompt,
      completion + thoughts,
      total,
      cachedPromptTokens = json["cachedContentTokenCount"].double()?.toInt(),
      reasoningTokens = json["thoughtsTokenCount"].double()?.toInt(),
    )
  }

  fun finishReason(raw: String?, hasCalls: Boolean): FinishReason = when (raw) {
    "STOP", null -> if (hasCalls) FinishReason.TOOL_CALLS else FinishReason.STOP
    "MAX_TOKENS" -> FinishReason.LENGTH
    "SAFETY", "RECITATION", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII" -> FinishReason.BLOCKED
    else -> FinishReason.OTHER
  }

  fun parseResponse(body: JsonElement?, rateLimit: RateLimitInfo): ChatTurn {
    body["error"]?.let { throw AiErrorMapper.inBandError(it, "errore Gemini") }
    body["promptFeedback"]["blockReason"].string()?.let { throw AiError.BadRequest(200, "bloccato: $it", BadReason.BLOCKED) }
    val candidate = body["candidates"].at(0) ?: throw AiError.Parse("nessun candidato nella risposta")
    val parts = candidate["content"]["parts"].asArray().filter { it["thought"].string()?.toBooleanStrictOrNull() != true }
    val text = parts.mapNotNull { it["text"].string() }.joinToString("").takeIf { it.isNotEmpty() }
    val calls = parts.mapNotNull { part ->
      val call = part["functionCall"] ?: return@mapNotNull null
      val name = call["name"].string() ?: return@mapNotNull null
      ToolCall(
        id = call["id"].string()?.takeIf { it.isNotBlank() } ?: ToolCallAssembler.localCallId(),
        name = name,
        arguments = ToolCallAssembler.parseArguments(call["args"]?.toString() ?: "{}"),
        thoughtSignature = part["thoughtSignature"].string(),
      )
    }
    val reason = candidate["finishReason"].string()
    // Una chiamata malformata e' una risposta vuota con la ragione OTHER: e' l'orchestratore a
    // riprovarla (2.8.0). Prima qui c'era una frase segnaposto, che sulla riprova senza stream
    // diventava la risposta mostrata all'utente.
    val assistant = if (reason == "MALFORMED_FUNCTION_CALL") {
      Message.Assistant(text = null, toolCalls = emptyList())
    } else {
      Message.Assistant(text, calls, raw = JsonArray(parts), rawProvider = ProviderId.GEMINI)
    }
    return ChatTurn(
      message = assistant,
      finishReason = if (reason == "MALFORMED_FUNCTION_CALL") FinishReason.OTHER else finishReason(reason, calls.isNotEmpty()),
      usage = usage(body["usageMetadata"]),
      rateLimit = rateLimit,
      citations = citations(candidate),
    )
  }

  /** Le fonti della ricerca di Google: i `groundingChunks` del candidato che vengono dal web. */
  fun citations(candidate: JsonElement?): List<Citation> {
    val found = linkedMapOf<String, Citation>()
    candidate["groundingMetadata"]["groundingChunks"].asArray().forEach { chunk ->
      val web = chunk["web"] ?: return@forEach
      val url = web["uri"].string()?.takeIf { it.isNotBlank() } ?: return@forEach
      found.putIfAbsent(url, Citation(url, web["title"].string()))
    }
    return found.values.toList()
  }

  class StreamState {
    /** Le parti del modello da rimandare (le firme comprese). Mai il testo dei pensieri (R39, P-94). */
    val parts = mutableListOf<JsonElement>()
    var callIndex = 0
    var finish: FinishReason? = null
    var usage: Usage? = null
    val citations = linkedMapOf<String, Citation>()
    /** R39.5 · A3: vero se lo stream ha chiuso con `MALFORMED_FUNCTION_CALL` (errore dichiarato, non valore sconosciuto). */
    internal var malformed: Boolean = false
    fun raw(): JsonArray? = parts.takeIf { it.isNotEmpty() }?.let { JsonArray(it) }
  }

  fun parseStreamChunk(payload: String, state: StreamState): List<ChatDelta> {
    val chunk = runCatching { Json.parseToJsonElement(payload) }.getOrElse { throw AiError.Parse("pezzo di stream non JSON", it) }
    chunk["error"]?.let { throw AiErrorMapper.inBandError(it, "errore Gemini durante lo stream") }
    chunk["promptFeedback"]["blockReason"].string()?.let { throw AiError.BadRequest(200, "bloccato: $it", BadReason.BLOCKED) }
    val deltas = mutableListOf<ChatDelta>()
    val candidate = chunk["candidates"].at(0)
    val reason = candidate["finishReason"].string()
    if (state.malformed || reason == "MALFORMED_FUNCTION_CALL") {
      state.malformed = true
      state.parts.clear()
      state.finish = FinishReason.OTHER
      usage(chunk["usageMetadata"])?.let { state.usage = it }
      return deltas
    }
    candidate["content"]["parts"].asArray().forEach { part ->
      if (part["thought"].string()?.toBooleanStrictOrNull() == true) {
        // R39 · P-94: un riassunto dei pensieri (con `includeThoughts`) e' un ChatDelta.Thinking, non testo. Come prima non
        // entra nelle parti da rimandare: le firme che Gemini vuole rivedere stanno sulle parti di risposta e di funzione.
        part["text"].string()?.takeIf { it.isNotEmpty() }?.let { deltas += ChatDelta.Thinking(it, summary = true) }
        return@forEach
      }
      state.parts += part
      part["text"].string()?.takeIf { it.isNotEmpty() }?.let { deltas += ChatDelta.Text(it) }
      part["functionCall"]?.let { call ->
        deltas += ChatDelta.ToolCallPart(
          index = state.callIndex++,
          id = call["id"].string(),
          name = call["name"].string(),
          argumentsFragment = call["args"]?.toString() ?: "{}",
          thoughtSignature = part["thoughtSignature"].string(),
        )
      }
    }
    citations(candidate).forEach { state.citations.putIfAbsent(it.url, it) }
    reason?.let {
      state.finish = finishReason(it, state.callIndex > 0)
    }
    usage(chunk["usageMetadata"])?.let { state.usage = it }
    return deltas
  }
}

/**
 * Gemini accetta un sottoinsieme di JSON Schema e risponde 400 a `additionalProperties`, `$schema`,
 * `default`, `examples`: si tengono solo le chiavi che capisce, ricorsivamente.
 */
object GeminiSchema {
  private val allowed = setOf("type", "description", "enum", "properties", "required", "items", "nullable", "format", "minimum", "maximum", "anyOf", "title")

  fun sanitize(schema: JsonObject): JsonObject = buildJsonObject {
    schema.forEach { (key, value) ->
      if (key !in allowed) return@forEach
      when {
        key == "properties" && value is JsonObject -> put(
          key,
          buildJsonObject { value.forEach { (name, sub) -> put(name, if (sub is JsonObject) sanitize(sub) else sub) } },
        )
        key == "items" && value is JsonObject -> put(key, sanitize(value))
        key == "anyOf" && value is JsonArray -> put(key, buildJsonArray { value.forEach { add(if (it is JsonObject) sanitize(it) else it) } })
        else -> put(key, value)
      }
    }
  }
}

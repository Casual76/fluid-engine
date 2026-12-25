package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.AiErrorMapper
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.BadReason
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.net.UnconfirmedSseEnd
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Quello che Groq e OpenRouter hanno in comune oltre al dialetto: la costruzione della richiesta,
 * il giro di auto-riparazione (un 400 che nomina un parametro opzionale -> si ritenta senza), lo
 * stream con il suo stato. Le differenze (base URL, header, campi extra) stanno nelle due
 * sottoclassi, in un metodo ciascuna.
 */
abstract class OpenAiCompatProvider(
  protected val http: AiHttp,
  protected val baseUrl: String,
  private val apiKey: String,
) : ChatProvider {

  protected open val extraHeaders: Map<String, String> = emptyMap()

  /** Vero se il provider accetta la parte `file` nei messaggi (OpenRouter col suo parser). */
  protected open val supportsFileParts: Boolean = false

  protected fun headers(): Map<String, String> = mapOf("Authorization" to "Bearer $apiKey") + extraHeaders

  /** I campi che solo questo provider aggiunge (reasoning nel suo formato, routing, uso). */
  protected abstract fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>)

  /**
   * I nomi dei campi opzionali che un 400 puo' farci togliere, in ordine di sospetto. Dalla 1.29.0
   * anche `temperature`, `top_p`, `tool_choice` e `max_completion_tokens`: i modelli di solo
   * ragionamento rifiutano la temperatura, e qualche gratuito di OpenRouter il `tool_choice`
   * esplicito o il nome nuovo del tetto di uscita. Senza, quel 400 era la fine della domanda.
   */
  protected open val optionalFields: List<String> = listOf(
    "reasoning_effort", "reasoning_format", "include_reasoning", "reasoning", "response_format", "parallel_tool_calls", "stream_options",
    "temperature", "top_p", "tool_choice", "max_completion_tokens",
    // F9.10c: i campi della cache di OpenRouter; un fornitore che li rifiuta non perde la domanda.
    "session_id", "cache_control",
  )

  /**
   * I campi gia' rifiutati, per modello (4.0, F9.10d): la memoria del client [http], condivisa da tutti i provider che la
   * `ProviderFactory` costruisce con lui. Un campo tolto da una riprova riuscita parte gia' tolto alla domanda dopo.
   */
  protected val rejected: RejectedFields get() = RejectedFields.of(http)

  /** Il profilo della famiglia del modello (4.0, F9.10d): di serie quello di prima del servizio. */
  protected open fun profile(request: ChatRequest): ModelProfile = ModelProfiles.of(id, request.model)

  /**
   * Il tetto d'uscita sul filo (4.0, F9.10d): [ChatRequest.maxOutputTokens] per la risposta, piu'
   * [ChatRequest.reasoningMaxTokens] quando il modello ragiona davvero. Groq e OpenRouter contano il ragionamento dentro
   * `max_completion_tokens`.
   */
  protected open fun outputCap(request: ChatRequest): Int? {
    val answer = request.maxOutputTokens ?: return null
    val reserve = request.reasoningMaxTokens?.takeIf { it > 0 && profile(request).thinks(request.reasoning) } ?: 0
    return answer + reserve
  }

  /** Il JSON del router nella forma che la famiglia regge (4.0, F9.10d): schema stretto, schema, o JSON e basta. */
  protected open fun responseFormat(request: ChatRequest, schema: JsonObject): JsonObject = when (profile(request).structuredOutput) {
    StructuredOutput.STRICT_SCHEMA -> OpenAiCompatCodec.responseFormat(schema)
    StructuredOutput.SCHEMA -> OpenAiCompatCodec.responseFormat(schema, strict = false)
    StructuredOutput.JSON_OBJECT -> OpenAiCompatCodec.jsonObjectFormat()
  }

  /**
   * L'ultima parola sulla richiesta prima di scriverla: un provider che per la ricerca web vuole un
   * altro modello, o niente strumenti, la riscrive qui (Groq con browser_search).
   */
  protected open fun effectiveRequest(request: ChatRequest): ChatRequest = request

  protected fun body(original: ChatRequest, stream: Boolean, dropped: Set<String>): JsonObject = buildJsonObject {
    val request = effectiveRequest(original)
    put("model", request.model)
    put("messages", OpenAiCompatCodec.messages(request.messages, fileParts = supportsFileParts))
    if (request.tools.isNotEmpty()) {
      put("tools", OpenAiCompatCodec.tools(request.tools))
      if ("tool_choice" !in dropped) put("tool_choice", OpenAiCompatCodec.toolChoice(request.toolChoice))
      if ("parallel_tool_calls" !in dropped) put("parallel_tool_calls", request.parallelToolCalls)
    }
    request.jsonSchema?.let { if ("response_format" !in dropped) put("response_format", responseFormat(request, it)) }
    outputCap(request)?.let { if ("max_completion_tokens" !in dropped) put("max_completion_tokens", it) }
    request.temperature?.let { if ("temperature" !in dropped && profile(request).acceptsTemperature) put("temperature", it) }
    if (stream) {
      put("stream", true)
      if ("stream_options" !in dropped) put("stream_options", buildJsonObject { put("include_usage", true) })
    }
    providerFields(request, stream, dropped)
  }

  /** I campi rifiutati da questo modello in una domanda di prima: si parte gia' senza (4.0, F9.10d). */
  private fun remembered(request: ChatRequest): Set<String> = rejected.of(id, baseUrl, effectiveRequest(request).model)

  private fun remember(request: ChatRequest, dropped: Set<String>) = rejected.remember(id, baseUrl, effectiveRequest(request).model, dropped)

  override suspend fun complete(request: ChatRequest): ChatTurn {
    var dropped = remembered(request)
    while (true) {
      try {
        val payload = body(request, stream = false, dropped)
        val turn = ProviderWireAttempt.begin(effectiveRequest(request), dispatch(request, payload, dropped), payload, false).execute {
          val result = http.postJson("$baseUrl/chat/completions", headers(), payload, request.readTimeoutMillis,
            onResponse = { code, headers -> response(code); rateLimit = AiErrorMapper.parseRateLimit(headers) })
          response(result.code)
          rateLimit = result.rateLimit
          usage = OpenAiCompatCodec.usage(result.body["usage"])
          OpenAiCompatCodec.parseCompletion(result.body, result.rateLimit, id)
        }
        remember(request, dropped)
        return turn
      } catch (e: AiError.BadRequest) {
        dropped = dropped + (culprit(request, e, dropped) ?: throw e)
      }
    }
  }

  private fun dispatch(request: ChatRequest, payload: JsonObject, dropped: Set<String>): ProviderDispatch {
    val field = payload["reasoning_effort"] ?: payload["reasoning"]
    return ProviderDispatch(id, effectiveRequest(request).model, effectiveRequest(request).reasoning,
      field?.toString(), if (field == null) "OMITTED" else "SENT_UNVERIFIED",
      dropped.takeIf { it.isNotEmpty() }?.sorted()?.joinToString(","))
  }

  /**
   * Il campo opzionale che un 400 nomina, da togliere prima di riprovare. Mai per un
   * `tool_use_failed` o un contenuto bloccato (2.8.0): il loro messaggio puo' citare per caso un
   * parametro dello schema di un tool ("temperature"), e togliere quel campo non aggiusterebbe
   * niente — costerebbe solo una richiesta e nasconderebbe l'errore vero.
   */
  private fun culprit(request: ChatRequest, e: AiError.BadRequest, dropped: Set<String>): String? {
    if (id == ProviderId.GROQ && request.webSearch && "tool_choice" in e.message.orEmpty().lowercase()) return null
    if (e.reason == BadReason.TOOL_USE_FAILED || e.reason == BadReason.BLOCKED) return null
    return optionalFields.firstOrNull { it !in dropped && it in e.message.orEmpty().lowercase() }
  }

  private fun hasParameters(request: ChatRequest, toolName: String): Boolean {
    val spec = request.tools.firstOrNull { it.name == toolName } ?: return false
    val properties = spec.parameters["properties"] as? JsonObject
    return properties != null && properties.isNotEmpty()
  }

  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    var dropped = remembered(request)
    while (true) {
      val state = OpenAiCompatCodec.StreamState()
      var rateLimit = RateLimitInfo.EMPTY
      var started = false
      var hasContent = false
      val toolNames = linkedMapOf<Int, String>()
      val toolHasArgs = linkedMapOf<Int, Boolean>()
      val sawDone = AtomicBoolean(false)
      try {
        val payloadBody = body(request, stream = true, dropped)
        ProviderWireAttempt.begin(effectiveRequest(request), dispatch(request, payloadBody, dropped), payloadBody, true).execute {
          try {
            http.postJsonStream(
              url = "$baseUrl/chat/completions",
              headers = headers(),
              body = payloadBody,
              chunkTimeoutMillis = request.readTimeoutMillis,
              onResponse = { code, headers -> response(code); rateLimit = AiErrorMapper.parseRateLimit(headers) },
              onDone = { sawDone.set(true) },
            ).flowOn(transport).collect { payload ->
              started = true
              partialResponse = true
              for (delta in OpenAiCompatCodec.parseStreamChunk(payload, state)) {
                if (delta is ChatDelta.ToolCallPart) {
                  delta.name?.takeIf { it.isNotBlank() }?.let { toolNames[delta.index] = it }
                  if (!delta.argumentsFragment.isNullOrBlank()) toolHasArgs[delta.index] = true
                }
                if (!hasContent) {
                  hasContent = when (delta) {
                    is ChatDelta.Text -> delta.text.isNotBlank()
                    is ChatDelta.ToolCallPart -> !delta.id.isNullOrBlank() ||
                      !delta.name.isNullOrBlank() || !delta.argumentsFragment.isNullOrBlank()
                    else -> false
                  }
                }
                emit(delta)
              }
            }
            // R39.5 · A2: senza finish_reason (a EOF o dopo [DONE]), se una chiamata ha il nome di uno strumento
            // che dichiara parametri ma nessun frammento di argomenti, non puo' diventare `{}`: fallisce subito.
            // Argomenti JSON completi (incluso `{}` scritto dal modello), argomenti tronchi (rifiutati da `_raw`)
            // e strumenti senza parametri continuano a passare.
            val missingToolArgs = state.finish.isNullOrBlank() && toolNames.any { (index, name) ->
              toolHasArgs[index] != true && hasParameters(request, name)
            }
            if (missingToolArgs || (!sawDone.get() && !hasContent && state.finish.isNullOrBlank() && state.usage == null)) {
              throw AiError.Parse(
                if (missingToolArgs) "stream SSE terminato senza argomenti dopo chiamata a strumento" else "stream SSE terminato senza risposta",
                UnconfirmedSseEnd(),
              )
            }
            OpenAiCompatCodec.rawFromStream(state)?.let { emit(ChatDelta.Raw(it)) }
            emit(ChatDelta.Finish(OpenAiCompatCodec.finishReason(state.finish, hasToolCalls = false), state.usage, rateLimit, state.citations.values.toList(), servedModel = state.model))
          } finally {
            usage = state.usage
            this.rateLimit = rateLimit
          }
        }
        remember(request, dropped)
        return@flow
      } catch (e: AiError.BadRequest) {
        if (started) throw e
        dropped = dropped + (culprit(request, e, dropped) ?: throw e)
      }
    }
  }
}

package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiErrorMapper
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.net.asArray
import dev.antigravity.fluidengine.ai.net.at
import dev.antigravity.fluidengine.ai.net.double
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Il dialetto OpenAI delle chat completions, che Groq e OpenRouter parlano entrambi: messaggi,
 * tool, scelte, e le due letture (risposta intera, pezzo di stream). Puro, cosi' i test fissano
 * la forma esatta del JSON che parte e leggono i pezzi registrati che arrivano.
 */
object OpenAiCompatCodec {

  /**
   * [fileParts]: il provider accetta la parte `file` (OpenRouter, col suo parser). Dove non la
   * accetta, un documento diventa una riga di testo che dice che c'era: meglio di un 400.
   */
  fun messages(messages: List<Message>, fileParts: Boolean = false): JsonArray = buildJsonArray {
    messages.forEach { message ->
      add(
        when (message) {
          is Message.System -> buildJsonObject {
            put("role", "system")
            put("content", message.text)
          }
          is Message.User -> buildJsonObject {
            put("role", "user")
            if (message.hasBinaryParts) put("content", userParts(message.parts, fileParts)) else put("content", message.text)
          }
          is Message.Assistant -> buildJsonObject {
            put("role", "assistant")
            put("content", message.text?.let { JsonPrimitive(it) } ?: JsonNull)
            if (message.toolCalls.isNotEmpty()) {
              put(
                "tool_calls",
                buildJsonArray {
                  message.toolCalls.forEach { call ->
                    add(
                      buildJsonObject {
                        put("id", call.id)
                        put("type", "function")
                        put(
                          "function",
                          buildJsonObject {
                            put("name", call.name)
                            put("arguments", call.arguments.toString())
                          },
                        )
                      },
                    )
                  }
                },
              )
            }
            // OpenRouter vuole rivedere i suoi reasoning_details nei giri con tool.
            if (message.rawProvider == ProviderId.OPENROUTER) {
              (message.raw["reasoning_details"] as? JsonArray)?.let { put("reasoning_details", it) }
            }
          }
          is Message.ToolResult -> buildJsonObject {
            put("role", "tool")
            put("tool_call_id", message.callId)
            put("name", message.name)
            put("content", message.content)
          }
        },
      )
    }
  }

  private fun userParts(parts: List<ContentPart>, fileParts: Boolean): JsonArray = buildJsonArray {
    parts.forEach { part ->
      add(
        when (part) {
          is ContentPart.Text -> buildJsonObject { put("type", "text"); put("text", part.text) }
          is ContentPart.Image -> buildJsonObject {
            put("type", "image_url")
            put("image_url", buildJsonObject { put("url", dataUrl(part.mime, part.bytes)) })
          }
          is ContentPart.Document -> if (fileParts) {
            buildJsonObject {
              put("type", "file")
              put("file", buildJsonObject { put("filename", part.name); put("file_data", dataUrl(part.mime, part.bytes)) })
            }
          } else {
            buildJsonObject { put("type", "text"); put("text", "[allegato ${part.name}: questo modello non legge i documenti]") }
          }
        },
      )
    }
  }

  fun dataUrl(mime: String, bytes: ByteArray): String = "data:$mime;base64," + Base64.getEncoder().encodeToString(bytes)

  fun tools(tools: List<ToolSpec>): JsonArray = buildJsonArray {
    tools.forEach { tool ->
      add(
        buildJsonObject {
          put("type", "function")
          put(
            "function",
            buildJsonObject {
              put("name", tool.name)
              put("description", tool.description)
              put("parameters", tool.parameters)
            },
          )
        },
      )
    }
  }

  fun toolChoice(choice: ToolChoice): JsonElement = when (choice) {
    ToolChoice.Auto -> JsonPrimitive("auto")
    ToolChoice.None -> JsonPrimitive("none")
    ToolChoice.Required -> JsonPrimitive("required")
    is ToolChoice.Named -> buildJsonObject {
      put("type", "function")
      put("function", buildJsonObject { put("name", choice.name) })
    }
  }

  /** Lo schema della risposta; [strict] falso per le famiglie che lo seguono senza farne un vincolo (4.0, F9.10d). */
  fun responseFormat(schema: JsonObject, strict: Boolean = true): JsonObject = buildJsonObject {
    put("type", "json_schema")
    put(
      "json_schema",
      buildJsonObject {
        put("name", "answer")
        put("schema", schema)
        put("strict", strict)
      },
    )
  }

  /** Il JSON e basta, per chi lo schema non lo regge (4.0, F9.10d): la forma la dice il prompt. */
  fun jsonObjectFormat(): JsonObject = buildJsonObject { put("type", "json_object") }

  fun finishReason(raw: String?, hasToolCalls: Boolean): FinishReason = when (raw) {
    "tool_calls", "function_call" -> FinishReason.TOOL_CALLS
    "length" -> FinishReason.LENGTH
    "content_filter" -> FinishReason.BLOCKED
    "stop", null -> if (hasToolCalls) FinishReason.TOOL_CALLS else FinishReason.STOP
    "error" -> FinishReason.OTHER
    else -> FinishReason.OTHER
  }

  fun usage(json: JsonElement?): Usage? {
    val node = json ?: return null
    val cost = node["cost"].double()?.takeIf { it.isFinite() && it >= 0.0 }
    val input = (node["prompt_tokens"] ?: node["input_tokens"]).double()?.toInt()
    val output = (node["completion_tokens"] ?: node["output_tokens"]).double()?.toInt()
    val sum = node["total_tokens"].double()?.toInt()
    if (cost == null && input == null && output == null && sum == null) return null
    val prompt = input ?: 0
    val completion = output ?: 0
    val total = sum ?: (prompt + completion)
    return Usage(
      prompt,
      completion,
      total,
      costUsd = cost,
      // F9.10a: la cache dei prompt e il ragionamento, quando il fornitore li dice.
      cachedPromptTokens = node["prompt_tokens_details"]["cached_tokens"].double()?.toInt(),
      reasoningTokens = node["completion_tokens_details"]["reasoning_tokens"].double()?.toInt(),
    )
  }

  /** Una risposta intera: il primo `choice`, il suo messaggio, la ragione, l'uso. */
  fun parseCompletion(body: JsonElement?, rateLimit: RateLimitInfo, provider: ProviderId): ChatTurn {
    body["error"]?.let { throw AiErrorMapper.inBandError(it, "errore del provider") }
    val choice = body["choices"].at(0) ?: throw AiError.Parse("nessun choice nella risposta")
    if (choice["finish_reason"].string() == "error") {
      throw AiErrorMapper.inBandError(choice["error"], "errore del provider")
    }
    val message = choice["message"] ?: throw AiError.Parse("choice senza message")
    val calls = message["tool_calls"].asArray().mapIndexedNotNull { index, call ->
      val name = call["function"]["name"].string() ?: return@mapIndexedNotNull null
      ToolCall(
        id = call["id"].string()?.takeIf { it.isNotBlank() } ?: ToolCallAssembler.localCallId(),
        name = name,
        arguments = ToolCallAssembler.parseArguments(call["function"]["arguments"].string() ?: ""),
      ).also { if (index > 200) throw AiError.Parse("troppe tool call") }
    }
    val text = message["content"].string()?.takeIf { it.isNotEmpty() }
    return ChatTurn(
      message = Message.Assistant(
        text = text,
        toolCalls = calls,
        raw = message.takeIf { provider == ProviderId.OPENROUTER },
        rawProvider = provider.takeIf { provider == ProviderId.OPENROUTER },
      ),
      finishReason = finishReason(choice["finish_reason"].string(), calls.isNotEmpty()),
      usage = usage(body["usage"]),
      rateLimit = rateLimit,
      citations = citations(message),
      servedModel = servedModel(body),
    )
  }

  /** Il `model` di una risposta o di un pezzo di stream (4.0, F9.10j): quello che ha risposto davvero, dietro un router. */
  fun servedModel(node: JsonElement?): String? = node["model"].string()?.trim()?.takeIf { it.isNotEmpty() }

  /**
   * Le fonti di una risposta con ricerca web, nei due dialetti: le `annotations` di tipo
   * `url_citation` di OpenRouter, e i `browser_results` e `search_results` di Groq.
   * Deduplicate per indirizzo, nell'ordine in cui compaiono.
   */
  fun citations(message: JsonElement?): List<Citation> {
    val found = linkedMapOf<String, Citation>()
    message["annotations"].asArray().forEach { annotation ->
      val citation = annotation["url_citation"] ?: return@forEach
      val url = citation["url"].string()?.takeIf { it.isNotBlank() } ?: return@forEach
      found.putIfAbsent(url, Citation(url, citation["title"].string(), citation["content"].string()))
    }
    message["executed_tools"].asArray().forEach { tool ->
      val results = tool["browser_results"].asArray() + tool["search_results"]["results"].asArray()
      for (result in results) {
        val url = result["url"].string()?.takeIf { it.isNotBlank() } ?: continue
        found.putIfAbsent(url, Citation(url, result["title"].string(), result["content"].string()))
      }
    }
    return found.values.toList()
  }

  /** Lo stato che uno stream accumula fra un pezzo e l'altro: la ragione, l'uso, i dettagli grezzi, le fonti. */
  class StreamState {
    var finish: String? = null
    var usage: Usage? = null
    val reasoningDetails = mutableListOf<JsonElement>()
    val citations = linkedMapOf<String, Citation>()

    /** Il modello che il servizio dice di usare, dal primo pezzo che lo porta (4.0, F9.10j). */
    var model: String? = null
  }

  /**
   * Un pezzo di stream -> i delta che contiene. Un `error` a stream gia' aperto (Groq lo fa) e un
   * choice con `finish_reason: "error"` (OpenRouter) sono errori, non testo: del server in generale,
   * un [AiError.BadRequest] col suo perche' quando si sa leggere (2.8.0) — il `tool_use_failed` di
   * Groq arriva proprio cosi', a stream aperto.
   */
  fun parseStreamChunk(payload: String, state: StreamState): List<ChatDelta> {
    val chunk = runCatching { Json.parseToJsonElement(payload) }.getOrElse { throw AiError.Parse("pezzo di stream non JSON", it) }
    chunk["error"]?.let { error -> throw AiErrorMapper.inBandError(error, "errore del provider durante lo stream") }
    if (state.model == null) state.model = servedModel(chunk)
    val deltas = mutableListOf<ChatDelta>()
    val choice = chunk["choices"].at(0)
    val delta = choice["delta"]
    // R39 · P-94: il ragionamento arriva prima della risposta e a parte, mai nel testo.
    thinking(delta)?.let { deltas += it }
    delta["content"].string()?.takeIf { it.isNotEmpty() }?.let { deltas += ChatDelta.Text(it) }
    delta["tool_calls"].asArray().forEachIndexed { position, call ->
      deltas += ChatDelta.ToolCallPart(
        index = call["index"].double()?.toInt() ?: position,
        id = call["id"].string(),
        name = call["function"]["name"].string(),
        argumentsFragment = call["function"]["arguments"].string(),
      )
    }
    (delta["reasoning_details"] as? JsonArray)?.let { state.reasoningDetails.addAll(it) }
    citations(delta).forEach { state.citations.putIfAbsent(it.url, it) }
    choice["finish_reason"].string()?.let { reason ->
      if (reason == "error") throw AiErrorMapper.inBandError(choice["error"], "errore del provider durante lo stream")
      state.finish = reason
    }
    usage(chunk["usage"])?.let { state.usage = it }
    (chunk["usage"] ?: chunk["x_groq"]["usage"])?.let { usage(it)?.let { u -> state.usage = u } }
    return deltas
  }

  /**
   * R39 · P-94 · Il pezzo di ragionamento di un `delta` di stream, nei tre dialetti, o null se non ce n'e':
   * - `reasoning_details` (OpenRouter): le voci `reasoning.summary` (il campo `summary`) e `reasoning.text` (il campo
   *   `text`), nell'ordine; quelle `reasoning.encrypted` non si leggono (restano solo nelle parti grezze da rimandare);
   * - `reasoning` (OpenRouter, Groq con `reasoning_format: "parsed"` e gpt-oss con `include_reasoning`);
   * - `reasoning_content` (DeepSeek, Qwen e i servizi che ne copiano il formato).
   *
   * OpenRouter manda lo stesso testo sia in `reasoning` sia in `reasoning_details`: vale il primo dei tre che porta testo,
   * cosi' nessun pezzo arriva due volte.
   */
  fun thinking(delta: JsonElement?): ChatDelta.Thinking? {
    val parts = delta["reasoning_details"].asArray().mapNotNull { detail ->
      when (detail["type"].string()) {
        "reasoning.summary" -> detail["summary"].string()?.let { it to true }
        "reasoning.text" -> detail["text"].string()?.let { it to false }
        else -> null
      }
    }.filter { it.first.isNotEmpty() }
    if (parts.isNotEmpty()) return ChatDelta.Thinking(parts.joinToString("") { it.first }, summary = parts.all { it.second })
    val plain = delta["reasoning"].string()?.takeIf { it.isNotEmpty() } ?: delta["reasoning_content"].string()?.takeIf { it.isNotEmpty() }
    return plain?.let { ChatDelta.Thinking(it) }
  }

  /** Le parti grezze da conservare per OpenRouter: i reasoning_details raccolti lungo lo stream, ricomposti ([joined]). */
  fun rawFromStream(state: StreamState): JsonObject? =
    if (state.reasoningDetails.isEmpty()) {
      null
    } else {
      buildJsonObject { put("reasoning_details", JsonArray(joined(state.reasoningDetails))) }
    }

  /**
   * R39-AB · I blocchi del ragionamento come li ha generati il modello. Nello stream un blocco arriva a pezzi (testo, testo,
   * firma), ma OpenRouter vuole rivedere la sequenza intera e nello stesso ordine: un pezzo rimandato da solo e' un blocco
   * diverso, e la firma resta staccata dal testo che firma. Le regole sono quelle del client ufficiale di OpenRouter:
   * - si uniscono i pezzi vicini dello stesso tipo, `reasoning.text` (campo `text`) e `reasoning.summary` (campo `summary`);
   * - una firma chiude il blocco di testo: il testo dopo e' un altro blocco;
   * - `reasoning.encrypted` e i tipi sconosciuti restano com'erano: sono blocchi interi.
   *
   * Due pezzi che dicono un `index` o un `id` diverso sono blocchi diversi. L'`index` uguale invece non basta: molti servizi
   * mettono 0 dappertutto.
   */
  private fun joined(details: List<JsonElement>): List<JsonElement> {
    val blocks = mutableListOf<JsonElement>()
    var open: JsonObject? = null
    var content = StringBuilder()
    fun close() {
      open?.let { blocks += JsonObject(it + (contentKey(it)!! to JsonPrimitive(content.toString()))) }
      open = null
    }
    for (detail in details) {
      val key = contentKey(detail)
      if (detail !is JsonObject || key == null) {
        close()
        blocks += detail
        continue
      }
      val before = open
      if (before == null || !continues(before, detail)) {
        close()
        open = detail
        content = StringBuilder(detail[key].string().orEmpty())
      } else {
        content.append(detail[key].string().orEmpty())
        // Il formato, la firma e l'id possono arrivare dopo il primo pezzo.
        open = JsonObject(before + detail.filter { (name, value) -> name != key && value != JsonNull && before[name].blank() })
      }
    }
    close()
    return blocks
  }

  private fun contentKey(detail: JsonElement): String? = when (detail["type"].string()) {
    "reasoning.text" -> "text"
    "reasoning.summary" -> "summary"
    else -> null
  }

  private fun continues(before: JsonObject, next: JsonObject): Boolean =
    before["type"] == next["type"] && before["signature"].blank() &&
      listOf("index", "id").all { before[it].blank() || next[it].blank() || before[it] == next[it] }

  private fun JsonElement?.blank(): Boolean = this == null || this == JsonNull || (this is JsonPrimitive && content.isEmpty())
}

package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.net.AiHttp
import java.io.File
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Groq: chat completions OpenAI-compatible con `reasoning_effort` e `reasoning_format`, Whisper in
 * multipart, catalogo in `GET /models`. Free tier: 30 richieste e 8K token al minuto per modello —
 * il motivo di meta' delle scelte dell'orchestratore.
 */
open class GroqProvider(http: AiHttp, apiKey: String) : OpenAiCompatProvider(http, BASE_URL, apiKey) {

  override val id: ProviderId = ProviderId.GROQ

  /** La ricerca ospitata è incompatibile con lo schema di uscita. Non offrire gli strumenti dell’app. */
  override fun effectiveRequest(request: ChatRequest): ChatRequest =
    if (request.webSearch) request.copy(model = SEARCH_MODEL, tools = emptyList(), reasoning = ReasoningLevel.NONE, jsonSchema = null) else request

  /**
   * Il ragionamento secondo la famiglia (4.0, F9.10d, [ModelProfiles.groq]): Qwen 3.8 i quattro livelli, i Qwen 3 di prima
   * acceso o spento (`default`/`none`), gpt-oss basso, medio e alto (non si spegne, e vuole `include_reasoning` al posto
   * di `reasoning_format`), i Llama e Kimi niente. Un modello che non si conosce riceve quello di prima.
   *
   * R39 · P-94: nello stream il ragionamento di un modello che ragiona si fa mandare a parte (`reasoning_format: "parsed"`,
   * `include_reasoning: true`) e diventa `ChatDelta.Thinking`; senza stream resta nascosto come prima.
   */
  override fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>) {
    if (request.webSearch) {
      put("tools", buildJsonArray { add(buildJsonObject { put("type", "browser_search") }) })
      put("tool_choice", "required")
    }
    val profile = profile(request)
    val effort = profile.reasoningValue(request.reasoning)
    if (effort != null && "reasoning_effort" !in dropped) put("reasoning_effort", effort)
    when (profile.reasoningVisibility) {
      // Con i tool Groq accetta solo parsed o hidden. R39 · P-94: nello stream `parsed`, cosi' il ragionamento arriva a
      // parte (il campo `reasoning` del delta) e l'orchestratore lo mostra a passi; senza stream nessuno lo legge, hidden.
      ReasoningVisibility.FORMAT_HIDDEN -> if (effort != null && effort != "none" && "reasoning_format" !in dropped) {
        put("reasoning_format", if (stream) "parsed" else "hidden")
      }
      // gpt-oss: il campo `reasoning` del delta quando si legge (lo stream), spento senza stream come prima.
      ReasoningVisibility.INCLUDE_FALSE -> if ("include_reasoning" !in dropped) put("include_reasoning", stream)
      ReasoningVisibility.NONE -> Unit
    }
  }

  internal var catalogAccess: CatalogAccess? = null

  override suspend fun listModels(): ModelCatalogue = catalogAccess.readCatalog {
    ModelCatalog.groq(http.getCatalog("$BASE_URL/models", headers()))
  }

  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript =
    http.transcribeMultipart(id, BASE_URL, headers(), audio, mime, options)

  companion object {
    const val BASE_URL = "https://api.groq.com/openai/v1"

    /** Il modello di Groq che esegue browser_search. */
    const val SEARCH_MODEL = "openai/gpt-oss-120b"

    /** Il prompt di Whisper vale al massimo 224 token: 800 caratteri di nomi di posti ci stanno. */
    const val PROMPT_MAX_CHARS = 800
  }
}

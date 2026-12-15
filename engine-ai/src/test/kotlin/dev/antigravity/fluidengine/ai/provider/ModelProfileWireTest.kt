package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import dev.antigravity.fluidengine.ai.orchestrator.AiRouter
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import java.io.File
import java.util.Collections
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class GroqProfileProbe : GroqProvider(AiHttp("test"), "k") {
  fun wire(request: ChatRequest, stream: Boolean = true): JsonObject = body(request, stream = stream, dropped = emptySet())
}

private class OpenRouterProfileProbe : OpenRouterProvider(AiHttp("test"), "k", "https://example.test", "Test") {
  fun wire(request: ChatRequest): JsonObject = body(request, stream = true, dropped = emptySet())
}

/*
 * F9.10d - Ogni famiglia di modelli riceve i parametri che accetta. Prima ogni adattatore mandava a tutti la stessa forma:
 * `minimal` ai Gemini Pro (che non lo conoscono), `reasoning_effort` ai modelli di Groq che non ragionano, uno schema
 * `strict` al router su un Llama, `provider.sort: "price"` a ogni richiesta di OpenRouter. Ognuno di questi era un 400 e
 * una riprova, a ogni domanda, o un instradamento peggiore per gli strumenti.
 */
class ModelProfileWireTest {

  private val schema = buildJsonObject { put("type", "object") }

  private fun chat(model: String, reasoning: ReasoningLevel = ReasoningLevel.MEDIUM) =
    ChatRequest(model = model, messages = listOf(Message.User("ciao")), reasoning = reasoning, maxOutputTokens = 1_500)

  private fun router(model: String) = ChatRequest(
    model = model,
    messages = listOf(Message.System("scegli i gruppi, rispondi in JSON"), Message.User("Domanda: che tempo fa?")),
    reasoning = ReasoningLevel.NONE,
    jsonSchema = schema,
    maxOutputTokens = 120,
    temperature = 0.0,
  )

  @Test
  fun `il router di Groq su un Llama non riceve il ragionamento e chiede il JSON semplice`() {
    val body = GroqProfileProbe().wire(router("llama-3.1-8b-instant"))
    assertNull("un Llama non ragiona a comando", body["reasoning_effort"])
    assertNull(body["reasoning_format"])
    assertEquals("json_object", body["response_format"]["type"].string())
    // La temperatura del router resta: e' una scelta di Alessio (3 A).
    assertEquals("0.0", body["temperature"].toString())
  }

  @Test
  fun `gpt-oss su Groq non spegne il ragionamento e non riceve reasoning_format`() {
    val none = GroqProfileProbe().wire(chat("openai/gpt-oss-120b", ReasoningLevel.NONE))
    assertEquals("low", none["reasoning_effort"].string())
    assertNull(none["reasoning_format"])
    // R39 · P-94: in streaming il ragionamento arriva (per mostrarlo a passi); senza streaming resta spento come prima.
    assertEquals("true", none["include_reasoning"].toString())
    assertEquals("false", GroqProfileProbe().wire(chat("openai/gpt-oss-120b", ReasoningLevel.NONE), stream = false)["include_reasoning"].toString())
    assertEquals("medium", GroqProfileProbe().wire(chat("openai/gpt-oss-20b"))["reasoning_effort"].string())
    // Il router su gpt-oss tiene lo schema stretto: e' l'unica famiglia di Groq che lo regge.
    val strict = GroqProfileProbe().wire(router("openai/gpt-oss-20b"))
    assertEquals("json_schema", strict["response_format"]["type"].string())
    assertEquals("true", strict["response_format"]["json_schema"]["strict"].toString())
  }

  @Test
  fun `Qwen su Groq e un modello che non si conosce ricevono quello di prima`() {
    val qwen = GroqProfileProbe().wire(chat("qwen/qwen3.8-27b"))
    assertEquals("medium", qwen["reasoning_effort"].string())
    // R39 · P-94: in streaming il ragionamento arriva separato dalla risposta (`parsed`); senza streaming resta nascosto.
    assertEquals("parsed", qwen["reasoning_format"].string())
    assertEquals("hidden", GroqProfileProbe().wire(chat("qwen/qwen3.8-27b"), stream = false)["reasoning_format"].string())
    assertEquals("none", GroqProfileProbe().wire(chat("qwen/qwen3.8-27b", ReasoningLevel.NONE))["reasoning_effort"].string())
    assertNull("a ragionamento spento non si chiede il formato", GroqProfileProbe().wire(chat("qwen/qwen3.8-27b", ReasoningLevel.NONE))["reasoning_format"])
    val unknown = GroqProfileProbe().wire(chat("nuovo/modello-x"))
    assertEquals("medium", unknown["reasoning_effort"].string())
    assertEquals("parsed", unknown["reasoning_format"].string())
    assertEquals("hidden", GroqProfileProbe().wire(chat("nuovo/modello-x"), stream = false)["reasoning_format"].string())
  }

  @Test
  fun `Kimi su Groq non ragiona, e lo schema del router non e' stretto`() {
    val body = GroqProfileProbe().wire(router("moonshotai/kimi-k2-instruct-0905"))
    assertNull(body["reasoning_effort"])
    assertEquals("json_schema", body["response_format"]["type"].string())
    assertEquals("false", body["response_format"]["json_schema"]["strict"].toString())
  }

  @Test
  fun `ai Gemini che non conoscono minimal arriva low, e i 2_5 ricevono il budget`() = runBlocking {
    TinyHttpServer().use { server ->
      val bodies = Collections.synchronizedMap(linkedMapOf<String, JsonElement>())
      val models = listOf("gemini-pro-latest", "gemini-3.1-pro-preview", "gemini-3.8-flash", "gemini-flash-latest", "gemini-3.6-flash",
        "gemini-3.5-flash-lite", "gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash")
      models.forEach { model ->
        server.handle("/models/$model:generateContent") { request, response ->
          bodies[model] = Json.parseToJsonElement(String(request.body))
          response.reply(200, """{"candidates":[{"content":{"parts":[{"text":"ok"}]},"finishReason":"STOP"}]}""")
        }
      }
      val provider = GeminiProvider(AiHttp("test"), "k", baseUrl = server.base)
      models.forEach { provider.complete(chat(it, ReasoningLevel.NONE)) }
      fun thinking(model: String) = bodies[model]["generationConfig"]["thinkingConfig"]
      assertEquals("low", thinking("gemini-pro-latest")["thinkingLevel"].string())
      assertEquals("low", thinking("gemini-3.1-pro-preview")["thinkingLevel"].string())
      assertEquals("low", thinking("gemini-3.8-flash")["thinkingLevel"].string())
      assertEquals("low", thinking("gemini-flash-latest")["thinkingLevel"].string())
      // I Flash fino al 3.6 e i Flash-Lite lo conoscono: si spende il meno possibile.
      assertEquals("minimal", thinking("gemini-3.6-flash")["thinkingLevel"].string())
      assertEquals("minimal", thinking("gemini-3.5-flash-lite")["thinkingLevel"].string())
      // I 2.5 non hanno i livelli ma il budget: 0 spegne i Flash, i Pro non si spengono (128 e' il minimo).
      assertNull(thinking("gemini-2.5-flash")["thinkingLevel"])
      assertEquals("0", thinking("gemini-2.5-flash")["thinkingBudget"].toString())
      assertEquals("128", thinking("gemini-2.5-pro")["thinkingBudget"].toString())
      // Un 2.0 non pensa: niente thinkingConfig.
      assertNull(thinking("gemini-2.0-flash"))
      assertTrue(models.all { it in bodies })
    }
  }

  @Test
  fun `il medio di un Gemini Pro resta medio`() = runBlocking {
    TinyHttpServer().use { server ->
      var body: JsonElement? = null
      server.handle("/models/gemini-pro-latest:generateContent") { request, response ->
        body = Json.parseToJsonElement(String(request.body))
        response.reply(200, """{"candidates":[{"content":{"parts":[{"text":"ok"}]},"finishReason":"STOP"}]}""")
      }
      GeminiProvider(AiHttp("test"), "k", baseUrl = server.base).complete(chat("gemini-pro-latest", ReasoningLevel.MEDIUM))
      assertEquals("medium", body["generationConfig"]["thinkingConfig"]["thinkingLevel"].string())
    }
  }

  @Test
  fun `OpenRouter di serie non chiede il fornitore piu' economico`() {
    val body = OpenRouterProfileProbe().wire(chat("minimax/minimax-m3:free"))
    assertNull("sort spegne Auto Exacto, l'instradamento di qualita' per gli strumenti", body["provider"]["sort"])
  }

  /** La richiesta che il router vero (`AiRouter`) manda per [model]. */
  private fun routerRequest(model: String): ChatRequest = runBlocking {
    val sent = mutableListOf<ChatRequest>()
    val capture = object : ChatProvider {
      override val id = ProviderId.GROQ
      override suspend fun complete(request: ChatRequest): ChatTurn {
        sent += request
        return ChatTurn(Message.Assistant("""{"gruppi":["meteo"],"profondo":false}"""), FinishReason.STOP, null, RateLimitInfo.EMPTY)
      }
      override fun stream(request: ChatRequest): Flow<ChatDelta> = emptyFlow()
      override suspend fun listModels(): ModelCatalogue = ModelCatalogue(emptyList(), emptyList())
      override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = Transcript("", null)
    }
    AiRouter(WireGroup.entries, null, "un test", defaultGroups = listOf(WireGroup.METEO))
      .classifyWithTurn(capture, model, "che tempo fa?", null, emptySet(), "it", actionsEnabled = false)
    sent.single()
  }

  /**
   * F9.10j - Il router vero sul filo di Groq. Il router di serie ora e' gpt-oss 20B, che non spegne il ragionamento
   * (NONE -> low) e lo conta nel tetto d'uscita: con 120 gettoni in tutto il JSON della scelta poteva uscire tronco, e la
   * domanda prendeva il ripiego senza dirlo. Ai modelli che non ragionano il tetto resta quello di prima.
   */
  @Test
  fun `il router su gpt-oss lascia posto al ragionamento, un Llama e un Qwen spento restano a 120`() {
    val gptOss = GroqProfileProbe().wire(routerRequest("openai/gpt-oss-20b"))
    assertEquals("low", gptOss["reasoning_effort"].string())
    assertEquals("120 per il JSON piu' 512 per il ragionamento", "632", gptOss["max_completion_tokens"].toString())
    assertEquals("120", GroqProfileProbe().wire(routerRequest("llama-3.1-8b-instant"))["max_completion_tokens"].toString())
    assertEquals("120", GroqProfileProbe().wire(routerRequest("qwen/qwen3.8-27b"))["max_completion_tokens"].toString())
  }
}

private enum class WireGroup(override val id: String, override val statusKey: String, override val hint: String) : AiToolGroup {
  METEO("meteo", "weather", "il tempo che fa"),
}

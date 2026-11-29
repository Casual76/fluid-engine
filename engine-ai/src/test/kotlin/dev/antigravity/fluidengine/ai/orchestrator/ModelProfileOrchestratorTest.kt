package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.ThinkingLevel
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.GroqProvider
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test

private enum class MpGroup(override val id: String, override val statusKey: String, override val hint: String) : AiToolGroup {
  METEO("meteo", "weather", "il meteo"),
}

private class MpTool : AiTool<Unit> {
  override val name = "meteo_oggi"
  override val group: AiToolGroup = MpGroup.METEO
  override val description = "Il meteo di oggi"
  override val parameters = Schema.obj(emptyMap())
  override suspend fun run(args: JsonObject, ctx: Unit): ToolOutput = ToolOutput("sole")
}

/**
 * Il Groq vero dell'engine, ma senza rete: ogni richiesta si ferma al JSON che partirebbe ([GroqProvider.body]) e la
 * risposta e' recitata. Cosi' la prova guarda il filo, non la [ChatRequest].
 */
private class GroqOnWire : GroqProvider(AiHttp("test"), "k") {
  val streamed = mutableListOf<JsonObject>()
  val routed = mutableListOf<JsonObject>()
  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    streamed += body(request, stream = true, dropped = emptySet())
    emit(ChatDelta.Text("Oggi c'e' il sole su tutta la regione."))
    emit(ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY))
  }
  override suspend fun complete(request: ChatRequest): ChatTurn {
    routed += body(request, stream = false, dropped = emptySet())
    return ChatTurn(Message.Assistant("""{"gruppi":["meteo"],"profondo":false}"""), FinishReason.STOP, null, RateLimitInfo.EMPTY)
  }
}

/*
 * F9.10d - La temperatura e' quella del modello (scelta di Alessio 3 A): l'engine non la manda, tranne nel router. E il
 * tetto d'uscita non comprende piu' il ragionamento: prima 1.500 gettoni valevano per pensare e per rispondere insieme,
 * e una risposta lunga usciva tronca o vuota (su Gemini e OpenRouter il ragionamento sta dentro il tetto).
 */
class ModelProfileOrchestratorTest {

  private val registry = ToolRegistry(listOf(MpTool()), MpGroup.entries)
  private val router = AiRouter(MpGroup.entries, null, "un test", defaultGroups = listOf(MpGroup.METEO))

  private fun ask(provider: GroqOnWire, config: AiOrchestratorConfig = AiOrchestratorConfig(), skipRouter: Boolean = true) = runBlocking {
    AiOrchestrator(registry, router, AiDiagnosticsLog(), config = config).ask(
      AskInput(
        question = "che tempo fa?",
        mode = AskMode.TEXT,
        language = "it",
        settings = AiSettings(thinking = ThinkingLevel.MEDIUM),
        providers = listOf(ReadyProvider(provider, "qwen/qwen3.8-27b", "stt", "llama-3.1-8b-instant")),
        toolContext = Unit,
        systemPrompt = "sei un assistente",
        conversation = Conversation(1L, 0L),
        actionsEnabled = false,
        skipRouter = skipRouter,
      ),
      MutableStateFlow(AssistantState.Idle),
    )
  }

  @Test
  fun `di serie la temperatura non parte, e il router tiene la sua`() {
    val provider = GroqOnWire()
    ask(provider, skipRouter = false)
    assertFalse("il giro della chat non manda la temperatura", provider.streamed.single().containsKey("temperature"))
    assertEquals("0.0", provider.routed.single()["temperature"].toString())
  }

  @Test
  fun `il ragionamento ha il suo tetto, sopra quello della risposta`() {
    val provider = GroqOnWire()
    ask(provider)
    val wire = provider.streamed.single()
    assertEquals("medium", wire["reasoning_effort"].string())
    // 1.500 per la risposta, piu' il tetto del ragionamento medio.
    assertEquals("3548", wire["max_completion_tokens"].toString())
  }

  @Test
  fun `senza ragionamento il tetto e' quello della risposta`() {
    // Un giro solo: e' il giro forzato, dove il medio scende a nessun ragionamento.
    val provider = GroqOnWire()
    ask(provider, AiOrchestratorConfig(maxRounds = 1))
    val wire = provider.streamed.single()
    assertEquals("none", wire["reasoning_effort"].string())
    assertEquals("1500", wire["max_completion_tokens"].toString())
  }

  @Test
  fun `un'app che vuole la temperatura di prima la chiede ancora`() {
    val provider = GroqOnWire()
    ask(provider, AiOrchestratorConfig(temperature = 0.3))
    assertNotNull(provider.streamed.single()["temperature"])
    assertEquals("0.3", provider.streamed.single()["temperature"].toString())
  }
}

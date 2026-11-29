package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.BadReason
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private enum class TcGroup(override val id: String, override val statusKey: String, override val hint: String) : AiToolGroup {
  VOTI("voti", "grades", "i voti"),
}

/** Uno strumento che risponde con [lines] righe, e conta quante volte parte. */
private class TcTool(override val name: String, private val lines: Int, override val isAction: Boolean = false) : AiTool<Unit> {
  val runs = AtomicInteger()
  override val group: AiToolGroup = TcGroup.VOTI
  override val description = "I voti"
  override val parameters = Schema.obj(mapOf("materia" to Schema.str("la materia")), required = listOf("materia"))
  override suspend fun run(args: JsonObject, ctx: Unit): ToolOutput {
    runs.incrementAndGet()
    return ToolOutput((1..lines).joinToString("\n") { "voto $it: 7 in matematica, interrogazione del giorno $it" })
  }
}

/** Un giro di copione: chiamate con i loro argomenti grezzi, un errore, o il testo. */
private sealed interface TcTurn {
  data class Calls(val calls: List<Pair<String, String>>) : TcTurn
  data class Fail(val error: Throwable) : TcTurn
  data class Text(val text: String) : TcTurn
}

private class TcProvider(turns: List<TcTurn>) : ChatProvider {
  override val id = ProviderId.GROQ
  private val queue = ArrayDeque(turns)
  val streamed = mutableListOf<ChatRequest>()
  override suspend fun complete(request: ChatRequest): ChatTurn = error("niente router in questa prova")
  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    streamed += request.copy(messages = request.messages.toList())
    when (val turn = queue.removeFirstOrNull() ?: TcTurn.Text("Fine.")) {
      is TcTurn.Fail -> throw turn.error
      is TcTurn.Text -> {
        emit(ChatDelta.Text(turn.text))
        emit(ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY))
      }
      is TcTurn.Calls -> {
        turn.calls.forEachIndexed { i, (name, args) -> emit(ChatDelta.ToolCallPart(i, "call_${streamed.size}_$i", name, args)) }
        emit(ChatDelta.Finish(FinishReason.TOOL_CALLS, null, RateLimitInfo.EMPTY))
      }
    }
  }
  override suspend fun listModels(): ModelCatalogue = ModelCatalogue(emptyList(), emptyList())
  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = Transcript("", null)
}

/*
 * F9.10g - Strumenti piu' chiari per il modello. Quattro difetti, uno per prova: un risultato tagliato non diceva come
 * avere il resto (e su una scrittura il segno del taglio spariva del tutto); un argomento illeggibile faceva partire lo
 * strumento con gli argomenti vuoti; un `tool_use_failed` si riprovava identico, senza dire al modello cosa aveva sbagliato.
 */
class ToolClarityTest {

  private fun ask(provider: TcProvider, vararg tools: TcTool, pin: Boolean = true): AskResult = runBlocking {
    val registry = ToolRegistry(tools.toList(), TcGroup.entries)
    val router = AiRouter(TcGroup.entries, null, "un test", defaultGroups = listOf(TcGroup.VOTI))
    AiOrchestrator(registry, router, AiDiagnosticsLog(), config = AiOrchestratorConfig(toolTextChars = 2_400)).ask(
      AskInput(
        question = "che voti ho preso?",
        mode = AskMode.TEXT,
        language = "it",
        settings = AiSettings(),
        providers = listOf(ReadyProvider(provider, "chat", "stt", null)),
        toolContext = Unit,
        systemPrompt = "sei un assistente",
        conversation = Conversation(1L, 0L),
        actionsEnabled = true,
        preselectedGroups = setOf(TcGroup.VOTI),
        pinProvider = pin,
      ),
      MutableStateFlow(AssistantState.Idle),
    )
  }

  private fun resultsOf(request: ChatRequest) = request.messages.filterIsInstance<Message.ToolResult>()

  @Test
  fun `un risultato tagliato dice come avere il resto`() {
    val provider = TcProvider(listOf(TcTurn.Calls(listOf("voti_elenco" to """{"materia":"matematica"}""")), TcTurn.Text("Ecco i voti.")))
    ask(provider, TcTool("voti_elenco", lines = 300))
    val text = resultsOf(provider.streamed.last()).single().content
    assertTrue(text, text.length <= 2_400)
    assertTrue("dice quante righe mancano: $text", Regex("altre \\d+ righe omesse").containsMatchIn(text))
    assertTrue("e come averle: ${text.takeLast(200)}", text.contains("richiama lo strumento"))
  }

  @Test
  fun `una scrittura lunga tiene la sua riga d'esito e il segno del taglio`() {
    val provider = TcProvider(listOf(TcTurn.Calls(listOf("voti_registra" to """{"materia":"matematica"}""")), TcTurn.Text("Fatto.")))
    ask(provider, TcTool("voti_registra", lines = 300, isAction = true))
    val text = resultsOf(provider.streamed.last()).single().content
    assertTrue(text, text.startsWith("[esito incerto:"))
    assertTrue(text, text.length <= 2_400)
    // Prima il testo si tagliava a mano per far posto alla riga d'esito, e il segno «altre N righe omesse» spariva.
    assertTrue("il taglio si vede: ${text.takeLast(200)}", Regex("altre \\d+ righe omesse").containsMatchIn(text))
  }

  @Test
  fun `un argomento illeggibile e' un errore chiaro, e lo strumento non parte`() {
    val tool = TcTool("voti_elenco", lines = 3)
    val provider = TcProvider(listOf(TcTurn.Calls(listOf("voti_elenco" to """{"materia": "matem""")), TcTurn.Text("Riprovo.")))
    ask(provider, tool)
    assertEquals("lo strumento non parte con gli argomenti vuoti", 0, tool.runs.get())
    val text = resultsOf(provider.streamed.last()).single().content
    // Non e' partito niente: si puo' riprovare, anche se fosse una scrittura.
    assertTrue(text, text.startsWith("[esito: errore; si puo' riprovare]"))
    assertTrue(text, text.contains("JSON"))
    assertTrue("riporta quello che il modello ha scritto: $text", text.contains("\"matem"))
  }

  @Test
  fun `un tool_use_failed torna al modello come errore da correggere`() {
    val rejected = AiError.BadRequest(
      400,
      "tool call validation failed: parameters for tool voti_elenco did not match schema: errors: [missing properties: 'materia']",
      BadReason.TOOL_USE_FAILED,
    )
    val provider = TcProvider(listOf(TcTurn.Fail(rejected), TcTurn.Text("Ecco i voti di matematica.")))
    val result = ask(provider, TcTool("voti_elenco", lines = 3), pin = true)
    assertEquals("Ecco i voti di matematica.", result.answer)
    assertEquals(2, provider.streamed.size)
    // La riprova dice al modello cosa ha sbagliato, in coda; la prima richiesta finiva con la domanda.
    val retry = provider.streamed[1].messages
    val last = retry.last()
    assertTrue("la riprova finisce con la correzione, non con la domanda: $last", last is Message.User && last.text.contains("missing properties"))
    assertFalse((last as Message.User).text.contains("che voti ho preso?"))
    assertEquals(provider.streamed[0].messages, retry.dropLast(1))
  }

  @Test
  fun `la correzione non resta nella conversazione`() {
    val rejected = AiError.BadRequest(400, "Failed to call a function. Please adjust your prompt.", BadReason.TOOL_USE_FAILED)
    val provider = TcProvider(listOf(
      TcTurn.Fail(rejected),
      TcTurn.Calls(listOf("voti_elenco" to """{"materia":"matematica"}""")),
      TcTurn.Text("Ecco i voti."),
    ))
    ask(provider, TcTool("voti_elenco", lines = 3))
    // Il giro dopo la chiamata riuscita non porta piu' la correzione: e' servita a quel giro solo.
    val after = provider.streamed.last().messages
    assertFalse(after.any { it is Message.User && it.text.contains("Failed to call a function") })
  }
}

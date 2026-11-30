package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelTier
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private enum class KtGroup(override val id: String, override val statusKey: String, override val hint: String) : AiToolGroup {
  DOCS("documenti", "docs", "allegati e testi lunghi"),
}

private class KtCtx

private sealed interface KtTurn {
  data class Calls(val name: String) : KtTurn
  data class Text(val text: String) : KtTurn
}

/**
 * Un servizio finto. [served] dice quale modello «ha usato davvero» per una richiesta (il `model` della risposta), come
 * fa `openrouter/free`; [fail] fa cadere una richiesta prima della risposta. Le richieste cadute non consumano il copione.
 */
private class KtProvider(
  override val id: ProviderId,
  turns: List<KtTurn>,
  private val served: (ChatRequest) -> String? = { null },
  private val fail: (ChatRequest) -> Throwable? = { null },
) : ChatProvider {
  private val queue = ArrayDeque(turns)
  val streamed = mutableListOf<ChatRequest>()

  override suspend fun complete(request: ChatRequest): ChatTurn =
    ChatTurn(Message.Assistant("""{"gruppi":["documenti"],"profondo":false}"""), FinishReason.STOP, null, RateLimitInfo.EMPTY)

  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    streamed += request.copy(messages = request.messages.toList())
    fail(request)?.let { throw it }
    when (val turn = queue.removeFirstOrNull() ?: KtTurn.Text("(fine copione)")) {
      is KtTurn.Text -> {
        emit(ChatDelta.Text(turn.text))
        emit(ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY, servedModel = served(request)))
      }
      is KtTurn.Calls -> {
        emit(ChatDelta.ToolCallPart(0, "call_${streamed.size}", turn.name, "{}"))
        emit(ChatDelta.Finish(FinishReason.TOOL_CALLS, null, RateLimitInfo.EMPTY, servedModel = served(request)))
      }
    }
  }

  override suspend fun listModels(): ModelCatalogue = ModelCatalogue(emptyList(), emptyList())
  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = Transcript("", null)
}

private class KtReadTool : AiTool<KtCtx> {
  override val name = "leggi"
  override val group: AiToolGroup = KtGroup.DOCS
  override val description = "legge un dato"
  override val parameters: JsonObject = Schema.obj(emptyMap())
  override suspend fun run(args: JsonObject, ctx: KtCtx): ToolOutput = ToolOutput("dato: 42")
}

private class KtLongTool : AiTool<KtCtx> {
  override val name = "lungo"
  override val group: AiToolGroup = KtGroup.DOCS
  override val description = "tante righe"
  override val parameters: JsonObject = Schema.obj(emptyMap())
  override suspend fun run(args: JsonObject, ctx: KtCtx): ToolOutput = ToolOutput((1..60).joinToString("\n") { "riga $it" })
}

private class KtEscalatingTool : AiTool<KtCtx> {
  override val name = "pesante"
  override val group: AiToolGroup = KtGroup.DOCS
  override val description = "porta roba pesante"
  override val parameters: JsonObject = Schema.obj(emptyMap())
  override suspend fun run(args: JsonObject, ctx: KtCtx): ToolOutput = ToolOutput("molti dati", escalate = true)
}

private class KtAttachmentTool : AiTool<KtCtx> {
  override val name = "allegato"
  override val group: AiToolGroup = KtGroup.DOCS
  override val description = "porta un pdf"
  override val parameters: JsonObject = Schema.obj(emptyMap())
  override suspend fun run(args: JsonObject, ctx: KtCtx): ToolOutput =
    ToolOutput("allegato: circolare.pdf", listOf(ContentPart.Document(byteArrayOf(1, 2, 3), "application/pdf", "circolare.pdf")))
}

/**
 * F9.12 · «Quando si fa una domanda, il modello iniziale è usato per tutto» (Alessio, 29/11, domanda 3): per la cache,
 * dentro una domanda il modello con cui parte la risposta non cambia. Di serie, senza configurare niente.
 *
 * - Il profondo non entra a meta' domanda: ne' per i risultati lunghi, ne' per un tool che lo chiede, ne' per un allegato
 *   portato da un tool.
 * - Dietro `openrouter/free`, che sceglie un modello gratuito a ogni richiesta, i giri dopo il primo chiedono il modello che
 *   il servizio ha usato davvero; alla domanda dopo si riparte dal router. Se il modello tenuto e' al limite, il giro torna
 *   al router una volta, senza avvisare l'app e senza cambiare servizio.
 *
 * Sul codice di F9.10j (senza F9.12) le sei prove cadono: il secondo giro va al profondo, e dietro il router ogni giro
 * chiede di nuovo `openrouter/free`.
 */
class AiKeepTurnModelTest {

  private val registry = ToolRegistry(listOf(KtReadTool(), KtLongTool(), KtEscalatingTool(), KtAttachmentTool()), KtGroup.entries)
  private val router = AiRouter(KtGroup.entries, null, "un test", defaultGroups = listOf(KtGroup.DOCS))

  private fun ask(
    ready: ReadyProvider,
    config: AiOrchestratorConfig = AiOrchestratorConfig(),
    conversation: Conversation = Conversation(1L, 0L),
    question: String = "cosa dice?",
    unavailable: MutableList<String> = mutableListOf(),
  ): AskResult = runBlocking {
    val input = AskInput(
      question = question,
      mode = AskMode.TEXT,
      language = "it",
      settings = AiSettings(),
      providers = listOf(ready),
      toolContext = KtCtx(),
      systemPrompt = "sei un assistente",
      conversation = conversation,
      actionsEnabled = false,
      onModelUnavailable = { _, model -> unavailable += model },
    )
    AiOrchestrator(registry, router, AiDiagnosticsLog(), config = config).ask(input, MutableStateFlow(AssistantState.Idle))
  }

  private fun groq(provider: KtProvider) = ReadyProvider(provider, "chat-groq", "stt", "router", deepModel = "profondo-groq")

  @Test
  fun `i risultati lunghi non portano il secondo giro sul profondo`() {
    val provider = KtProvider(ProviderId.GROQ, listOf(KtTurn.Calls("lungo"), KtTurn.Text("Fatto.")))
    val result = ask(groq(provider), AiOrchestratorConfig(escalationChars = 50))
    assertEquals(listOf("chat-groq", "chat-groq"), provider.streamed.map { it.model })
    assertEquals(ModelTier.CHAT, result.tierReached)
  }

  @Test
  fun `un tool che chiede l'escalation non cambia il modello a meta' domanda`() {
    val provider = KtProvider(ProviderId.GROQ, listOf(KtTurn.Calls("pesante"), KtTurn.Text("Fatto.")))
    val result = ask(groq(provider))
    assertEquals(listOf("chat-groq", "chat-groq"), provider.streamed.map { it.model })
    assertEquals(ModelTier.CHAT, result.tierReached)
  }

  @Test
  fun `un allegato portato da un tool lo legge il modello con cui la risposta e' partita`() {
    // Gemini legge i documenti con qualunque modello: prima l'allegato portava il resto del giro sul profondo.
    val provider = KtProvider(ProviderId.GEMINI, listOf(KtTurn.Calls("allegato"), KtTurn.Text("La gita e' il 12.")))
    val result = ask(ReadyProvider(provider, "chat-gemini", "stt", "router", deepModel = "profondo-gemini"))
    assertEquals(listOf("chat-gemini", "chat-gemini"), provider.streamed.map { it.model })
    assertTrue("l'allegato arriva lo stesso, come parte", provider.streamed[1].messages.filterIsInstance<Message.User>().last().hasBinaryParts)
    assertEquals(ModelTier.CHAT, result.tierReached)
  }

  /** `openrouter/free` sceglie a caso: ogni richiesta al router riceve il prossimo nome della lista. */
  private fun randomFree(names: List<String>): (ChatRequest) -> String? {
    var next = 0
    return { request -> if (request.model == "openrouter/free") names[next++ % names.size] else request.model }
  }

  private fun openRouter(provider: KtProvider) = ReadyProvider(provider, "openrouter/free", "stt", "router")

  @Test
  fun `dietro openrouter free i giri dopo il primo chiedono il modello che ha risposto`() {
    val provider = KtProvider(
      ProviderId.OPENROUTER,
      listOf(KtTurn.Calls("leggi"), KtTurn.Calls("leggi"), KtTurn.Text("Fatto.")),
      served = randomFree(listOf("uno/alfa:free", "due/beta:free", "tre/gamma:free")),
    )
    val result = ask(openRouter(provider))
    assertEquals(listOf("openrouter/free", "uno/alfa:free", "uno/alfa:free"), provider.streamed.map { it.model })
    // Nel registro un modello solo: chiesto il router, ha risposto Alfa per tutta la domanda.
    assertEquals(listOf(ModelUse(ProviderId.OPENROUTER, ModelTier.CHAT, "uno/alfa:free", requested = "openrouter/free")), result.log.modelsUsed)
    assertEquals("openrouter/free", result.log.models[ModelTier.CHAT])
  }

  @Test
  fun `alla domanda dopo si riparte dal router`() {
    val provider = KtProvider(
      ProviderId.OPENROUTER,
      listOf(KtTurn.Calls("leggi"), KtTurn.Text("Prima."), KtTurn.Calls("leggi"), KtTurn.Text("Seconda.")),
      served = randomFree(listOf("uno/alfa:free", "due/beta:free")),
    )
    val conversation = Conversation(7L, 0L)
    ask(openRouter(provider), conversation = conversation, question = "la prima")
    ask(openRouter(provider), conversation = conversation, question = "la seconda")
    assertEquals(listOf("openrouter/free", "uno/alfa:free", "openrouter/free", "due/beta:free"), provider.streamed.map { it.model })
  }

  @Test
  fun `se il modello tenuto e' al limite il giro torna al router una volta`() {
    val provider = KtProvider(
      ProviderId.OPENROUTER,
      listOf(KtTurn.Calls("leggi"), KtTurn.Calls("leggi"), KtTurn.Text("Fatto.")),
      served = randomFree(listOf("uno/alfa:free", "due/beta:free")),
      fail = { request -> if (request.model == "uno/alfa:free") AiError.RateLimited(null, RateLimitInfo.EMPTY, message = "429") else null },
    )
    val unavailable = mutableListOf<String>()
    val result = ask(openRouter(provider), unavailable = unavailable)
    assertEquals("Fatto.", result.answer)
    // Alfa al limite: si torna al router, che sceglie Beta, e da li' resta Beta.
    assertEquals(listOf("openrouter/free", "uno/alfa:free", "openrouter/free", "due/beta:free"), provider.streamed.map { it.model })
    assertTrue("nessun cambio di servizio", result.log.switches.isEmpty())
    assertTrue("l'app non e' avvisata: aveva scelto il router", unavailable.isEmpty())
  }
}

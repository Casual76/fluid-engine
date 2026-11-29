package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.AiErrorMapper
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** I gruppi dell'app finta di queste prove. */
internal enum class MgGroup(override val id: String, override val statusKey: String, override val hint: String) : AiToolGroup {
  METEO("meteo", "weather", "il tempo che fa"),
  APP("app", "app", "azioni nell'app"),
}

internal class MgTool : AiTool<Unit> {
  override val name = "meteo_oggi"
  override val group: AiToolGroup = MgGroup.METEO
  override val description = "Il tempo di oggi."
  override val parameters = Schema.obj(emptyMap())
  override suspend fun run(args: JsonObject, ctx: Unit): ToolOutput = ToolOutput("sereno")
}

/**
 * Un Groq finto (F9.10j): risponde come Groq a un modello che non offre piu' — il 404 con `model_not_found`, letto dal
 * traduttore vero degli errori — e normalmente agli altri. Il router e il riassunto passano da `complete` (il router con lo
 * schema JSON), la chat dallo stream. Tiene il modello di ogni chiamata.
 */
internal class MgGroq(private val gone: Set<String>) : ChatProvider {
  override val id: ProviderId = ProviderId.GROQ
  val routed = mutableListOf<String>()
  val summarized = mutableListOf<String>()
  val streamed = mutableListOf<String>()

  override suspend fun complete(request: ChatRequest): ChatTurn {
    if (request.jsonSchema != null) routed += request.model else summarized += request.model
    if (request.model in gone) throw AiErrorMapper.map(404, emptyMap(), notFound(request.model))
    val text = if (request.jsonSchema != null) """{"gruppi":["meteo"],"profondo":false}""" else "RIASSUNTO"
    return ChatTurn(Message.Assistant(text), FinishReason.STOP, null, RateLimitInfo.EMPTY)
  }

  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    streamed += request.model
    emit(ChatDelta.Text(reply))
    emit(ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY))
  }

  /** La risposta della chat: lunga quando serve far partire il riassunto della storia. */
  var reply = "Sereno."

  override suspend fun listModels(): ModelCatalogue = ModelCatalogue(emptyList(), emptyList())
  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = Transcript("", null)

  companion object {
    /** Il corpo che Groq manda per un modello che non c'e' (la forma di `AiErrorMapperTest`, il codice del banco vero). */
    fun notFound(model: String) =
      """{"error":{"message":"The model `$model` does not exist or you do not have access to it.","type":"invalid_request_error","code":"model_not_found"}}"""
  }
}

/** Una sessione come quella di PampAI: un registro per tutta la sessione, un orchestratore nuovo a ogni domanda. */
internal class MgSession(val provider: MgGroq, private val ready: ReadyProvider) {
  val diagnostics = AiDiagnosticsLog()
  val reported = mutableListOf<Pair<ProviderId, String>>()
  private val registry = ToolRegistry(listOf(MgTool()), MgGroup.entries, actionGroup = MgGroup.APP)
  private val router = AiRouter(MgGroup.entries, MgGroup.APP, "un'app del meteo", defaultGroups = listOf(MgGroup.METEO))

  fun ask(question: String, conversation: Conversation = Conversation(1L, 0L), preselected: Set<AiToolGroup>? = null): AskResult = runBlocking {
    AiOrchestrator(registry, router, diagnostics).ask(
      AskInput(
        question = question,
        mode = AskMode.TEXT,
        language = "it",
        settings = AiSettings(),
        providers = listOf(ready),
        toolContext = Unit,
        systemPrompt = "sei un assistente",
        conversation = conversation,
        actionsEnabled = false,
        preselectedGroups = preselected,
        onModelUnavailable = { p, m -> reported += p to m },
      ),
      MutableStateFlow(AssistantState.Idle),
    )
  }
}

/**
 * F9.10j - Il router che il fornitore non offre piu'. Il banco vero del 29/11: il router di Groq era `llama-3.1-8b-instant`,
 * spento da Groq, e **ogni** domanda cominciava con un 404 del router; l'engine lo diceva all'app e andava avanti col
 * ripiego, ma alla domanda dopo lo richiamava. Ora la sessione se lo ricorda: le domande dopo passano al router di serie
 * dell'engine, o saltano il router in silenzio, e non richiamano il modello sparito. Lo stesso per il riassunto della
 * storia, che sta sullo stesso modello piccolo.
 */
class ModelGoneSessionTest {

  private val llama = "llama-3.1-8b-instant"

  /** Il router di serie di Groq dopo F9.10j, scritto per esteso: prima della correzione la costante era il Llama. */
  private val gptOss20 = "openai/gpt-oss-20b"

  private fun groq(provider: MgGroq, router: String, catalogue: ModelCatalogue? = null) =
    ReadyProvider(provider, "qwen/qwen3.8-27b", "whisper-large-v3", router, catalogue = catalogue)

  private fun model(id: String, window: Int = 131_072) = ModelInfo(id, id, ModelKind.CHAT, contextWindow = window, supportsTools = true)

  @Test
  fun `il router sparito si chiama una volta sola, poi le domande passano al router di serie`() {
    val provider = MgGroq(gone = setOf(llama))
    val session = MgSession(provider, groq(provider, router = llama))
    val answers = (1..3).map { session.ask("che tempo fa oggi a Firenze? ($it)").answer }

    assertEquals(listOf("Sereno.", "Sereno.", "Sereno."), answers)
    // Prima: llama a ogni domanda, tre 404.
    assertEquals(listOf(llama, gptOss20, gptOss20), provider.routed)
    assertEquals("l'app lo sa una volta", listOf(ProviderId.GROQ to llama), session.reported)
  }

  @Test
  fun `senza un router di riserva il router si salta in silenzio, coi gruppi del ripiego`() {
    // L'app ha gia' il router di serie, e anche lui sparisce: non c'e' nessun altro piccolo da provare.
    val provider = MgGroq(gone = setOf(gptOss20))
    val session = MgSession(provider, groq(provider, router = gptOss20))
    val first = session.ask("che tempo fa oggi?")
    val second = session.ask("e domani?")
    val third = session.ask("e sabato?")

    assertEquals(listOf("Sereno.", "Sereno.", "Sereno."), listOf(first.answer, second.answer, third.answer))
    assertEquals("una chiamata sola, la prima", listOf(gptOss20), provider.routed)
    assertFalse("la seconda domanda non usa il router", second.log.classifierUsed)
    assertFalse(third.log.classifierUsed)
    // Gli stessi gruppi del ripiego dopo il 404: la domanda e' quella di prima, senza la chiamata che falliva.
    assertEquals(first.log.groups, second.log.groups)
    assertEquals(listOf(ProviderId.GROQ to gptOss20), session.reported)
    assertTrue(first.log.switches.isEmpty() && second.log.switches.isEmpty())
  }

  @Test
  fun `la riserva vale solo se il catalogo del fornitore la elenca`() {
    // Il catalogo salvato non ha gpt-oss 20B: provarlo vorrebbe dire un altro 404.
    val provider = MgGroq(gone = setOf(llama))
    val catalogue = ModelCatalogue(listOf(model("qwen/qwen3.8-27b"), model(llama)), emptyList())
    val session = MgSession(provider, groq(provider, router = llama, catalogue = catalogue))
    session.ask("che tempo fa?")
    val second = session.ask("e domani?")

    assertEquals("Sereno.", second.answer)
    assertEquals(listOf(llama), provider.routed)
    assertFalse(second.log.classifierUsed)
  }

  @Test
  fun `il riassunto della storia non richiama il modello piccolo sparito`() {
    val provider = MgGroq(gone = setOf(llama))
    // Finestra piccola: la storia non ci sta piu' alla quinta domanda, e parte il riassunto (sul modello del router).
    val catalogue = ModelCatalogue(listOf(model("qwen/qwen3.8-27b", window = 12_000), model(llama), model(gptOss20)), emptyList())
    val session = MgSession(provider, groq(provider, router = llama, catalogue = catalogue))
    provider.reply = "Ecco: " + "parole ".repeat(500)
    // Due conversazioni nella stessa sessione, coi gruppi gia' decisi (niente router): ognuna scrive un riassunto.
    listOf(Conversation(1L, 0L), Conversation(2L, 0L)).forEach { conversation ->
      (1..5).forEach { i -> session.ask("domanda $i", conversation, preselected = setOf(MgGroup.METEO)) }
    }

    assertTrue("nessuna chiamata del router", provider.routed.isEmpty())
    // Prima: il Llama tutte e due le volte, due 404, e l'app non lo sapeva (il riassunto non lo diceva).
    assertEquals(listOf(llama, gptOss20), provider.summarized)
    assertEquals(listOf(ProviderId.GROQ to llama), session.reported)
  }
}

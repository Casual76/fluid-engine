package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import dev.antigravity.fluidengine.ai.net.get
import dev.antigravity.fluidengine.ai.net.string
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.OpenAiCompatProvider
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
import java.util.Collections
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

internal enum class SmGroup(override val id: String, override val statusKey: String, override val hint: String) : AiToolGroup {
  METEO("meteo", "weather", "il tempo che fa"),
}

internal class SmTool : AiTool<Unit> {
  override val name = "meteo_oggi"
  override val group: AiToolGroup = SmGroup.METEO
  override val description = "Il tempo di oggi."
  override val parameters = Schema.obj(emptyMap())
  override suspend fun run(args: JsonObject, ctx: Unit): ToolOutput = ToolOutput("sereno, 18 gradi")
}

/**
 * Un servizio OpenAI-compatibile finto sul PC (F9.10j), con l'id di OpenRouter. Risponde in stream come OpenRouter: ogni
 * pezzo porta il `model` che ha risposto davvero. [served] dice, giro per giro, quale modello finge di aver scelto (null =
 * nessun `model` nei pezzi); il primo giro con [toolFirst] chiama lo strumento, gli altri rispondono col testo.
 */
internal class SmService(private val served: List<String?>, private val toolFirst: Boolean = false) : AutoCloseable {
  val server = TinyHttpServer()
  val asked: MutableList<String> = Collections.synchronizedList(mutableListOf())

  init {
    server.handle("/chat/completions") { request, response ->
      val body = Json.parseToJsonElement(String(request.body))
      val round = synchronized(asked) { asked += body["model"].string().orEmpty(); asked.size - 1 }
      val model = served.getOrNull(round) ?: served.lastOrNull()
      val head = model?.let { "\"model\":\"$it\"," } ?: ""
      response.begin(200, mapOf("Content-Type" to "text/event-stream"))
      if (toolFirst && round == 0) {
        response.write(
          "data: {\"id\":\"gen-$round\",$head\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_1\",\"type\":\"function\"," +
            "\"function\":{\"name\":\"meteo_oggi\",\"arguments\":\"{}\"}}]},\"finish_reason\":\"tool_calls\"}]}\n\n",
        )
      } else {
        response.write("data: {\"id\":\"gen-$round\",$head\"choices\":[{\"delta\":{\"content\":\"Sereno, 18 gradi.\"},\"finish_reason\":null}]}\n\n")
        response.write("data: {\"id\":\"gen-$round\",$head\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":40,\"completion_tokens\":6,\"total_tokens\":46}}\n\n")
      }
      response.write("data: [DONE]\n\n")
    }
  }

  /** L'adattatore vero di OpenAI-compatibile, puntato qui, con l'id del servizio che si finge. */
  fun provider(service: ProviderId = ProviderId.OPENROUTER) = object : OpenAiCompatProvider(AiHttp("fixture"), server.base, "fixture") {
    override val id = service
    override fun JsonObjectBuilder.providerFields(request: ChatRequest, stream: Boolean, dropped: Set<String>) = Unit
    override suspend fun listModels() = ModelCatalogue(emptyList(), emptyList())
    override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = error("non serve")
  }

  override fun close() = server.close()
}

/**
 * F9.12: qui si prova il registro quando il modello cambia da un giro all'altro, com'era prima che la domanda tenesse il modello
 * del primo giro dietro il router: [AiOrchestratorConfig.keepTurnModel] e' spento. La regola nuova la prova `AiKeepTurnModelTest`.
 */
internal fun smAsk(ready: ReadyProvider, usageSink: AiUsageSink? = null, config: AiOrchestratorConfig = AiOrchestratorConfig(keepTurnModel = false)): AskResult = runBlocking {
  val registry = ToolRegistry(listOf(SmTool()), SmGroup.entries)
  val router = AiRouter(SmGroup.entries, null, "un'app del meteo", defaultGroups = listOf(SmGroup.METEO))
  AiOrchestrator(registry, router, AiDiagnosticsLog(), usageSink = usageSink, config = config).ask(
    AskInput(
      question = "che tempo fa oggi a Firenze?",
      mode = AskMode.TEXT,
      language = "it",
      settings = AiSettings(),
      providers = listOf(ready),
      toolContext = Unit,
      systemPrompt = "sei un assistente",
      conversation = Conversation(1L, 0L),
      actionsEnabled = false,
      preselectedGroups = setOf(SmGroup.METEO),
    ),
    MutableStateFlow(AssistantState.Idle),
  )
}

/**
 * F9.10j - Quale modello ha risposto davvero. Dalla 4.0 la chat di serie su OpenRouter e' `openrouter/free`, il router dei
 * gratuiti: a ogni richiesta OpenRouter sceglie un modello gratuito e lo dice nel `model` della risposta. Prima l'engine
 * scriveva nel registro il modello chiesto, e «Ha risposto: openrouter/free» non diceva niente; ora c'e' quello vero, giro
 * per giro, dove l'app lo legge gia' (`AiRequestLog.modelsUsed`, l'ultimo e' chi ha dato la risposta).
 */
class ServedModelTest {

  private val gemma = "google/gemma-4-31b-it:free"
  private val nemotron = "nvidia/nemotron-3.5-super-vl:free"

  @Test
  fun `dietro openrouter free il registro dice il modello vero di ogni giro`() {
    SmService(served = listOf(gemma, nemotron), toolFirst = true).use { service ->
      val result = smAsk(ReadyProvider(service.provider(), "openrouter/free", "stt", null))

      assertEquals("Sereno, 18 gradi.", result.answer)
      assertEquals("la richiesta parte sempre al router", listOf("openrouter/free", "openrouter/free"), service.asked.toList())
      // Prima: un solo «openrouter/free», per tutti e due i giri.
      assertEquals(listOf(gemma, nemotron), result.log.modelsUsed.map { it.model })
      assertTrue(result.log.modelsUsed.all { it.provider == ProviderId.OPENROUTER })
      assertEquals("chi ha dato la risposta", nemotron, result.log.modelsUsed.last().model)
    }
  }

  @Test
  fun `senza router il modello e' quello chiesto, come prima`() {
    // Groq rimanda il modello chiesto; un servizio che non lo dice lascia quello chiesto.
    SmService(served = listOf("qwen/qwen3.8-27b")).use { service ->
      val result = smAsk(ReadyProvider(service.provider(ProviderId.GROQ), "qwen/qwen3.8-27b", "stt", null))
      assertEquals(listOf("qwen/qwen3.8-27b"), result.log.modelsUsed.map { it.model })
    }
    SmService(served = listOf(null)).use { service ->
      val result = smAsk(ReadyProvider(service.provider(), "nvidia/nemotron-3.5-super-vl:free", "stt", null))
      assertEquals(listOf("nvidia/nemotron-3.5-super-vl:free"), result.log.modelsUsed.map { it.model })
    }
  }
}

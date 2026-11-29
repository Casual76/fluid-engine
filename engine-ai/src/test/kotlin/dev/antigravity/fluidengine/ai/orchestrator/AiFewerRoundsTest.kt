package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolCategory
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
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/*
 * F9.10f - Meno giri, la parte dell'engine. Scelta di Alessio del 27/11 (domanda 5, A): il livello del modello si decide
 * prima del primo giro e lo strumento modello_avanzato sparisce. In piu': il precaricamento su due app, la ricerca nello
 * stesso giro di altre chiamate, le letture identiche servite dalla memoria della domanda. Ognuna di queste toglie un giro
 * intero, che rimanda sistema, schemi e storia e aspetta il primo pezzo di risposta.
 */

private enum class FrCat(override val id: String, override val label: String, override val hint: String) : AiToolCategory {
  CASA("casa", "Casa", "le note"),
  METEO("meteo", "Fluid Weather", "il meteo"),
  BUS("bus", "Fluid Transit", "gli autobus"),
}

private enum class FrGroup(override val id: String, override val statusKey: String, override val hint: String, override val category: AiToolCategory) : AiToolGroup {
  NOTE("note", "notes", "le note", FrCat.CASA),
  METEO("meteo_previsioni", "weather", "le previsioni del tempo", FrCat.METEO),
  BUS("bus_orari", "bus", "gli orari degli autobus", FrCat.BUS),
}

/** Uno strumento che conta le volte che parte; [write] lo fa una scrittura. */
private class FrTool(override val name: String, override val group: AiToolGroup, override val description: String, private val write: Boolean = false) : AiTool<Unit> {
  val runs = AtomicInteger()
  override val parameters: JsonObject = Schema.obj(mapOf("x" to Schema.str("x")))
  override val isAction: Boolean get() = write
  override suspend fun run(args: JsonObject, ctx: Unit): ToolOutput = ToolOutput("$name ${args["x"]}: giro ${runs.incrementAndGet()}")
}

/** Un modello finto: per ogni giro in stream le chiamate (nome e argomento x) o, se vuoto, il testo. */
private class FrProvider(private val turns: List<List<Pair<String, String>>>) : ChatProvider {
  override val id: ProviderId = ProviderId.GROQ
  private var next = 0
  val streamed = mutableListOf<ChatRequest>()
  override suspend fun complete(request: ChatRequest): ChatTurn = error("niente router in questa prova")
  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    streamed += request.copy(messages = request.messages.toList(), tools = request.tools.toList())
    val calls = turns.getOrNull(next++).orEmpty()
    if (calls.isEmpty()) {
      emit(ChatDelta.Text("Ecco la risposta."))
      emit(ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY))
    } else {
      calls.forEachIndexed { i, (name, x) ->
        val key = if (name == ToolRegistry.SEARCH_TOOLS) "cosa" else "x"
        emit(ChatDelta.ToolCallPart(i, "call_${next}_$i", name, JsonObject(mapOf(key to JsonPrimitive(x))).toString()))
      }
      emit(ChatDelta.Finish(FinishReason.TOOL_CALLS, null, RateLimitInfo.EMPTY))
    }
  }
  override suspend fun listModels(): ModelCatalogue = ModelCatalogue(emptyList(), emptyList())
  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = Transcript("", null)
}

class AiFewerRoundsTest {

  private val read = FrTool("nota_leggi", FrGroup.NOTE, "Legge una nota")
  private val write = FrTool("nota_crea", FrGroup.NOTE, "Scrive una nota", write = true)
  private val tools = listOf(
    read,
    write,
    FrTool("meteo_pioggia", FrGroup.METEO, "Quanta pioggia cade nei prossimi giorni"),
    FrTool("meteo_vento", FrGroup.METEO, "La previsione del vento"),
    FrTool("meteo_neve", FrGroup.METEO, "La previsione della neve in montagna"),
    FrTool("meteo_luna", FrGroup.METEO, "La fase della luna"),
    FrTool("bus_passaggi", FrGroup.BUS, "I prossimi passaggi alla fermata"),
    FrTool("bus_linee", FrGroup.BUS, "Le linee che passano da una fermata"),
    FrTool("bus_vento", FrGroup.BUS, "Il vento alle fermate coperte"),
  )
  private val registry = ToolRegistry(
    tools,
    FrGroup.entries,
    deferred = setOf(FrGroup.METEO, FrGroup.BUS),
    searchTerms = mapOf(
      FrGroup.METEO to "meteo tempo piove pioggia previsioni domani freddo caldo".split(' '),
      FrGroup.BUS to "bus autobus fermata passa linea".split(' '),
    ),
  )
  private val router = AiRouter(registry.homeGroups, null, "un test", defaultGroups = listOf(FrGroup.NOTE), categories = registry.categories)

  /** Il catalogo della prova e' piccolo e i suoi punteggi sono bassi: la soglia del precaricamento scende in proporzione. */
  private val small = AiOrchestratorConfig(searchPreloadMinScore = 2.0)

  private fun ask(
    provider: FrProvider,
    question: String,
    conversation: Conversation = Conversation(1L, 0L),
    config: AiOrchestratorConfig = small,
    deepRequested: Boolean = false,
  ): AskResult = runBlocking {
    AiOrchestrator(registry, router, AiDiagnosticsLog(), config = config).ask(
      AskInput(
        question = question,
        mode = AskMode.TEXT,
        language = "it",
        settings = AiSettings(),
        providers = listOf(ReadyProvider(provider, "chat", "stt", "piccolo", deepModel = "profondo")),
        toolContext = Unit,
        systemPrompt = "sei un assistente",
        conversation = conversation,
        actionsEnabled = true,
        preselectedGroups = setOf(FrGroup.NOTE),
        deepRequested = deepRequested,
      ),
      MutableStateFlow(AssistantState.Idle),
    )
  }

  private fun ChatRequest.names() = tools.map { it.name }

  @Test
  fun `di serie modello_avanzato non c'e', e il livello lo decide l'app prima del primo giro`() {
    val chat = FrProvider(listOf(emptyList()))
    ask(chat, "spiegami la fotosintesi")
    // Prima c'era, e il prompt chiedeva di chiamarlo "prima di metterti al lavoro": un giro solo per cambiare modello.
    assertFalse(chat.streamed.single().names().toString(), ToolRegistry.DEEP_MODEL in chat.streamed.single().names())
    // L'app che sa gia' che la domanda e' difficile (il suo pre-router) parte dal profondo: una chiamata sola.
    val deep = FrProvider(listOf(emptyList()))
    val result = ask(deep, "confronta tutte le mie note dell'anno", deepRequested = true)
    assertEquals("profondo", deep.streamed.single().model)
    assertEquals(ModelTier.DEEP, result.tierReached)
    assertEquals(1, result.log.calls)
  }

  @Test
  fun `un modello che chiama modello_avanzato lo stesso non cambia modello a meta' domanda`() {
    val provider = FrProvider(listOf(listOf(ToolRegistry.DEEP_MODEL to "difficile"), emptyList()))
    val result = ask(provider, "una domanda difficile")
    assertEquals("Ecco la risposta.", result.answer)
    // Prima il secondo giro passava al profondo: la cache del primo modello non serviva al secondo.
    assertEquals(listOf("chat", "chat"), provider.streamed.map { it.model })
    assertEquals(ModelTier.CHAT, result.tierReached)
    val reply = provider.streamed[1].messages.filterIsInstance<Message.ToolResult>().single().content
    assertTrue(reply, reply.contains("continua tu"))
  }

  @Test
  fun `il precaricamento porta due app quando la domanda le nomina tutte e due`() {
    val provider = FrProvider(listOf(emptyList()))
    ask(provider, "quanta pioggia cade domani e che linea passa?")
    val names = provider.streamed.single().names()
    // Prima solo la prima app: per il bus il modello doveva cercare, e la ricerca costava un giro.
    assertTrue(names.toString(), "meteo_pioggia" in names)
    assertTrue(names.toString(), "bus_passaggi" in names)
  }

  @Test
  fun `una seconda app non entra per le stesse parole della prima`() {
    // "vento" trova anche il bus (il vento alle fermate) con un punteggio buono, ma e' la stessa parola del meteo: la domanda
    // nomina una cosa sola.
    val provider = FrProvider(listOf(emptyList()))
    ask(provider, "la previsione del vento")
    val names = provider.streamed.single().names()
    assertTrue(names.toString(), "meteo_vento" in names)
    assertTrue(names.toString(), names.none { it.startsWith("bus_") })
  }

  @Test
  fun `un'app gia' nell'elenco non porta altri strumenti per una domanda che la nomina soltanto`() {
    val conversation = Conversation(1L, 0L)
    val provider = FrProvider(listOf(emptyList(), emptyList(), emptyList()))
    ask(provider, "quanta pioggia cade domani?", conversation)
    // "piove" e "freddo" sono parole del meteo: trovano tutti i suoi strumenti con lo stesso punteggio. Prima entravano
    // tutti, e con la storia dietro gli schemi la domanda rileggeva tutta la conversazione.
    ask(provider, "perche' quando piove fa freddo?", conversation)
    val (first, second) = provider.streamed
    assertEquals(first.tools, second.tools)
    // Uno strumento che spicca entra lo stesso.
    ask(provider, "e la fase della luna?", conversation)
    assertTrue(provider.streamed[2].names().toString(), "meteo_luna" in provider.streamed[2].names())
  }

  @Test
  fun `una ricerca nello stesso giro di un'altra chiamata porta lo strumento al giro dopo`() {
    // Guardia: il modello legge la nota e intanto cerca il meteo; al giro dopo ha l'uno e l'altro.
    val provider = FrProvider(
      listOf(
        listOf("nota_leggi" to "spesa", ToolRegistry.SEARCH_TOOLS to "fase della luna"),
        listOf("meteo_luna" to "oggi"),
        emptyList(),
      ),
    )
    val result = ask(provider, "leggimi la nota e dimmi la luna", config = small.copy(searchPreload = 0))
    assertEquals(3, result.log.calls)
    val second = provider.streamed[1]
    assertTrue(second.names().toString(), "meteo_luna" in second.names())
    assertEquals(listOf("nota_leggi", ToolRegistry.SEARCH_TOOLS), second.messages.filterIsInstance<Message.ToolResult>().map { it.name })
    assertTrue(registry.searchTool.description.contains("insieme agli altri strumenti"))
  }

  @Test
  fun `una lettura identica nella stessa domanda non riparte`() {
    val provider = FrProvider(listOf(listOf("nota_leggi" to "spesa"), listOf("nota_leggi" to "spesa"), listOf("nota_leggi" to "lavoro"), emptyList()))
    ask(provider, "leggimi la nota della spesa")
    // Prima ripartiva: un'app lenta (un'altra app dal ponte, la rete) faceva aspettare di nuovo.
    assertEquals("la stessa lettura parte una volta, una diversa riparte", 2, read.runs.get())
    val results = provider.streamed.last().messages.filterIsInstance<Message.ToolResult>().map { it.content }
    assertEquals("nota_leggi \"spesa\": giro 1", results[0])
    assertEquals("[lettura gia' fatta in questa domanda, con gli stessi argomenti: e' lo stesso risultato di prima]\nnota_leggi \"spesa\": giro 1", results[1])
    assertEquals("nota_leggi \"lavoro\": giro 2", results[2])
  }

  @Test
  fun `due letture identiche nello stesso giro partono una volta`() {
    val provider = FrProvider(listOf(listOf("nota_leggi" to "spesa", "nota_leggi" to "spesa"), emptyList()))
    ask(provider, "leggimi la nota della spesa")
    assertEquals(1, read.runs.get())
    assertEquals(2, provider.streamed.last().messages.filterIsInstance<Message.ToolResult>().size)
  }

  @Test
  fun `dopo una scrittura la stessa lettura riparte`() {
    // Guardia: fra le due letture c'e' una scrittura, e la seconda potrebbe dire altro.
    val provider = FrProvider(listOf(listOf("nota_leggi" to "spesa"), listOf("nota_crea" to "latte"), listOf("nota_leggi" to "spesa"), emptyList()))
    ask(provider, "aggiungi il latte alla spesa e rileggimela")
    assertEquals(2, read.runs.get())
    assertEquals(1, write.runs.get())
  }
}

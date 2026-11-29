package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.GeminiCodec
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.ToolChoice
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolCategory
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
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/*
 * F9.10c - Il prefisso stabile. I fornitori riusano dalla cache l'inizio di una richiesta solo se e' identico a quello di
 * una richiesta recente; schemi e sistema stanno prima dei messaggi, quindi un cambio li' fa rileggere tutta la
 * conversazione. Scelte di Alessio del 27/11: il contesto della domanda (ora, schermo, ricordi, categorie aperte) va in
 * coda alla domanda, in un blocco "Contesto", e il prompt di sistema resta fermo.
 */

private enum class F10cCat(override val id: String, override val label: String, override val hint: String) : AiToolCategory {
  CASA("casa", "Casa", "le cose di casa"),
  METEO("meteo", "Fluid Weather", "il meteo: il sole e la luna"),
}

private enum class F10cGroup(
  override val id: String,
  override val statusKey: String,
  override val hint: String,
  override val category: AiToolCategory,
  override val loadsWithCategory: Boolean = false,
) : AiToolGroup {
  NOTE("note", "notes", "le note", F10cCat.CASA, loadsWithCategory = true),
  SVEGLIE("sveglie", "alarms", "le sveglie", F10cCat.CASA),
  CIELO("meteo_cielo", "sky", "sole e luna", F10cCat.METEO),
}

private class F10cTool(override val name: String, override val group: AiToolGroup, override val description: String) : AiTool<Unit> {
  override val parameters = Schema.obj(mapOf("x" to Schema.str("x")))
  override suspend fun run(args: JsonObject, ctx: Unit): ToolOutput = ToolOutput("$name: ok")
}

/** Un giro di copione: le chiamate (nome e argomenti) o il testo. Con [whenNoTools] il testo vale solo senza strumenti. */
private class F10cProvider(
  private val turns: List<List<Pair<String, Map<String, String>>>>,
  override val id: ProviderId = ProviderId.GROQ,
) : ChatProvider {
  var next = 0
  val streamed = mutableListOf<ChatRequest>()
  override suspend fun complete(request: ChatRequest): ChatTurn = error("niente router in questa prova")
  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    streamed += request.copy(messages = request.messages.toList(), tools = request.tools.toList())
    val calls = turns.getOrNull(next++).orEmpty()
    if (calls.isEmpty()) {
      emit(ChatDelta.Text("Ecco la risposta."))
      emit(ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY))
    } else {
      calls.forEachIndexed { i, (name, args) ->
        emit(ChatDelta.ToolCallPart(i, "call_${next}_$i", name, JsonObject(args.mapValues { JsonPrimitive(it.value) }).toString()))
      }
      emit(ChatDelta.Finish(FinishReason.TOOL_CALLS, null, RateLimitInfo.EMPTY))
    }
  }
  override suspend fun listModels(): ModelCatalogue = ModelCatalogue(emptyList(), emptyList())
  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = Transcript("", null)
}

class AiPromptPrefixTest {

  private val tools = listOf(
    F10cTool("nota_crea", F10cGroup.NOTE, "Scrive una nota"),
    F10cTool("sveglia_crea", F10cGroup.SVEGLIE, "Imposta una sveglia"),
    F10cTool("meteo_luna", F10cGroup.CIELO, "La fase della luna"),
    F10cTool("meteo_sole", F10cGroup.CIELO, "Alba e tramonto del sole"),
  )
  private val registry = ToolRegistry(tools, F10cGroup.entries, deferred = setOf(F10cGroup.CIELO))
  private val router = AiRouter(registry.homeGroups, null, "un test", defaultGroups = listOf(F10cGroup.NOTE), categories = registry.categories)

  private fun ask(
    provider: F10cProvider,
    question: String,
    conversation: Conversation,
    deep: Boolean = false,
    maxRounds: Int = 8,
  ): AskResult = runBlocking {
    val orchestrator = AiOrchestrator(registry, router, AiDiagnosticsLog(), config = AiOrchestratorConfig(maxRounds = maxRounds, searchPreload = 0))
    orchestrator.ask(
      AskInput(
        question = question,
        mode = AskMode.TEXT,
        language = "it",
        settings = AiSettings(),
        providers = listOf(ReadyProvider(provider, "chat", "stt", "piccolo", deepModel = if (deep) "profondo" else null)),
        toolContext = Unit,
        systemPrompt = "sei un assistente",
        conversation = conversation,
        actionsEnabled = true,
        preselectedGroups = setOf(F10cGroup.NOTE),
      ),
      MutableStateFlow(AssistantState.Idle),
    )
  }

  @Test
  fun `dentro una domanda l'elenco degli strumenti cresce solo in coda, e non cambia quelli gia' mandati`() {
    // Primo giro: apre la sottocategoria delle sveglie. Prima il secondo giro perdeva apri_sottocategoria (non c'era piu'
    // niente da aprire) e ricomponeva l'elenco: tutto cio' che veniva dopo si rileggeva da capo. (Quando cambia il modello,
    // per esempio dopo modello_avanzato, l'elenco si ricompone come prima: la cache non passa da un modello all'altro.)
    val provider = F10cProvider(
      listOf(
        listOf(ToolRegistry.OPEN_GROUP to mapOf("sottocategoria" to "sveglie")),
        listOf("sveglia_crea" to mapOf("x" to "7")),
      ),
    )
    ask(provider, "svegliami alle 7", Conversation(1L, 0L))
    val first = provider.streamed[0].tools
    val second = provider.streamed[1].tools
    val third = provider.streamed[2].tools
    assertTrue(first.map { it.name }.toString(), ToolRegistry.OPEN_GROUP in first.map { it.name })
    assertEquals("il secondo giro comincia con gli schemi del primo, identici", first, second.take(first.size))
    assertTrue(second.map { it.name }.contains("sveglia_crea"))
    assertEquals(second, third.take(second.size))
  }

  @Test
  fun `il giro forzato tiene gli strumenti e manda la frase come messaggio, senza toccare il sistema di Gemini`() {
    // Due giri al massimo: il primo chiama uno strumento, il secondo e' forzato.
    val provider = F10cProvider(listOf(listOf("nota_crea" to mapOf("x" to "latte"))), id = ProviderId.GEMINI)
    val result = ask(provider, "scrivi latte nelle note", Conversation(1L, 0L), maxRounds = 2)
    assertEquals("Ecco la risposta.", result.answer)
    val (first, forced) = provider.streamed
    assertEquals(ToolChoice.None, forced.toolChoice)
    assertEquals("gli schemi restano quelli del giro prima", first.tools, forced.tools)
    val last = forced.messages.last()
    assertTrue(last.toString(), last is Message.User && last.text == AiPrompts.forceFinal("it"))
    // Su Gemini i messaggi di sistema diventano la systemInstruction, in cima alla richiesta: deve restare la stessa.
    assertEquals(GeminiCodec.systemInstruction(first.messages), GeminiCodec.systemInstruction(forced.messages))
  }

  @Test
  fun `se al giro forzato arriva solo una chiamata, la riprova va senza strumenti`() {
    // Un modello che ignora tool_choice none: chiama ancora. La riprova toglie gli strumenti, e la risposta arriva.
    val provider = F10cProvider(listOf(listOf("nota_crea" to mapOf("x" to "a")), listOf("nota_crea" to mapOf("x" to "b"))))
    val result = ask(provider, "scrivi", Conversation(1L, 0L), maxRounds = 2)
    assertEquals("Ecco la risposta.", result.answer)
    assertEquals(3, provider.streamed.size)
    assertTrue(provider.streamed[2].tools.isEmpty())
  }

  @Test
  fun `fra due domande gli strumenti restano nell'ordine della domanda prima`() {
    // Prima domanda: cerca il sole, poi la luna (arrivano in quest'ordine, in coda). La seconda domanda deve
    // ripartire con lo stesso elenco nello stesso ordine: prima li rimetteva nell'ordine della conversazione, coi
    // tool cercati prima dei built-in, e il prefisso si rompeva negli schemi.
    val conversation = Conversation(1L, 0L)
    val provider = F10cProvider(
      listOf(
        listOf(ToolRegistry.SEARCH_TOOLS to mapOf("cosa" to "alba tramonto sole")),
        listOf(ToolRegistry.SEARCH_TOOLS to mapOf("cosa" to "fase luna")),
        emptyList(),
        emptyList(),
      ),
    )
    ask(provider, "quando tramonta il sole e che luna c'e'?", conversation)
    ask(provider, "e domani?", conversation)
    val lastOfFirst = provider.streamed[2].tools.map { it.name }
    val firstOfSecond = provider.streamed[3].tools.map { it.name }
    assertTrue(lastOfFirst.toString(), lastOfFirst.containsAll(listOf("meteo_sole", "meteo_luna")))
    assertEquals(lastOfFirst, firstOfSecond)
  }

  @Test
  fun `il contesto della domanda va in coda al suo messaggio, non nel sistema, e nella storia torna com'era partito`() {
    val conversation = Conversation(1L, 0L)
    val provider = F10cProvider(listOf(emptyList(), emptyList()))
    fun ask(question: String, context: String) = runBlocking {
      AiOrchestrator(registry, router, AiDiagnosticsLog()).ask(
        AskInput(
          question = question, mode = AskMode.TEXT, language = "it", settings = AiSettings(),
          providers = listOf(ReadyProvider(provider, "chat", "stt", "piccolo")), toolContext = Unit,
          systemPrompt = "sei un assistente", conversation = conversation, actionsEnabled = true,
          preselectedGroups = setOf(F10cGroup.NOTE), turnContext = context,
        ),
        MutableStateFlow(AssistantState.Idle),
      )
    }
    ask("che ore sono?", "Adesso: giovedi' 26 novembre 2026, ore 17:40")
    ask("e domani?", "Adesso: giovedi' 26 novembre 2026, ore 17:43")
    val (first, second) = provider.streamed
    assertEquals(first.messages.first(), second.messages.first())
    val question = second.messages.last() as Message.User
    assertTrue(question.text, question.text.startsWith("e domani?\n\nContesto"))
    assertTrue(question.text, question.text.endsWith("ore 17:43"))
    // Nella storia la domanda di prima torna com'era partita, col contesto di allora (4.0, F9.10e): cosi' la richiesta nuova
    // comincia con quella di prima e la cache la riprende. Con la F9.10c tornava senza; ora solo con
    // `historyKeepsTurnContext = false` (HistoryReplayTest).
    assertEquals(first.messages[1], second.messages[1])
    assertTrue((second.messages[1] as Message.User).text.endsWith("ore 17:40"))
    // La chiave della cache della conversazione: uguale fra le domande, diversa per un'altra conversazione.
    assertNotNull(first.cacheKey)
    assertEquals(first.cacheKey, second.cacheKey)
    val other = F10cProvider(listOf(emptyList()))
    runBlocking {
      AiOrchestrator(registry, router, AiDiagnosticsLog()).ask(
        AskInput(
          question = "ciao", mode = AskMode.TEXT, language = "it", settings = AiSettings(),
          providers = listOf(ReadyProvider(other, "chat", "stt", "piccolo")), toolContext = Unit,
          systemPrompt = "sei un assistente", conversation = Conversation(2L, 0L), actionsEnabled = true,
          preselectedGroups = setOf(F10cGroup.NOTE),
        ),
        MutableStateFlow(AssistantState.Idle),
      )
    }
    assertNotEquals(first.cacheKey, other.streamed.single().cacheKey)
  }
}

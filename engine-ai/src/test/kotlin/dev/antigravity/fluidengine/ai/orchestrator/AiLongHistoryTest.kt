package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.AiError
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
import org.junit.Assert.assertTrue
import org.junit.Test

/*
 * F9.10e - La conversazione lunga. Scelta di Alessio del 27/11 (domanda 2, A): il modello vede tutta la conversazione
 * finche' ci sta in una parte della finestra, poi i turni vecchi riassunti una volta sola, che restano fermi. E la storia
 * cresce solo in coda: la richiesta di una domanda comincia con l'ultima richiesta della domanda prima, cosi' i fornitori
 * la riprendono dalla cache. Prima: al piu' 8 scambi, le risposte vecchie a 600 caratteri, il traffico tool della sola
 * ultima domanda e a 1.200 caratteri, la domanda nella storia senza il suo contesto.
 */

private enum class LhGroup(override val id: String, override val statusKey: String, override val hint: String) : AiToolGroup {
  APPUNTI("appunti", "notes", "gli appunti"),
  CIELO("cielo", "sky", "il cielo"),
}

/** Uno strumento del cielo, da trovare con la ricerca (gruppo differito). */
private class LhSkyTool(override val name: String, override val description: String) : AiTool<Unit> {
  override val group: AiToolGroup = LhGroup.CIELO
  override val parameters: JsonObject = Schema.obj(emptyMap())
  override suspend fun run(args: JsonObject, ctx: Unit): ToolOutput = ToolOutput("$name: ok")
}

/** Uno strumento che legge: torna [text] (lungo quanto serve alla prova). */
private class LhTool(private val text: () -> String) : AiTool<Unit> {
  override val name = "appunti_leggi"
  override val group: AiToolGroup = LhGroup.APPUNTI
  override val description = "Legge gli appunti"
  override val parameters: JsonObject = Schema.obj(emptyMap())
  override suspend fun run(args: JsonObject, ctx: Unit): ToolOutput = ToolOutput(text())
}

/**
 * Un modello finto con un copione per ogni giro in stream (null = una chiamata allo strumento, se no il testo) e un
 * riassuntore per `complete`. Copia ogni richiesta quando parte.
 */
private class LhProvider(private val summary: (Int) -> String = { "RIASSUNTO $it" }, private val failSummary: Boolean = false) : ChatProvider {
  override val id: ProviderId = ProviderId.GEMINI
  val script = ArrayDeque<String?>()
  val streamed = mutableListOf<ChatRequest>()
  val completed = mutableListOf<ChatRequest>()

  override suspend fun complete(request: ChatRequest): ChatTurn {
    completed += request.copy(messages = request.messages.toList())
    if (failSummary) throw AiError.Network("rete giu'")
    return ChatTurn(Message.Assistant(summary(completed.size)), FinishReason.STOP, null, RateLimitInfo.EMPTY)
  }

  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    streamed += request.copy(messages = request.messages.toList(), tools = request.tools.toList())
    val text = script.removeFirstOrNull() ?: "Ecco."
    if (text == CALL) {
      emit(ChatDelta.ToolCallPart(0, "call_${streamed.size}", "appunti_leggi", "{}"))
      emit(ChatDelta.Finish(FinishReason.TOOL_CALLS, null, RateLimitInfo.EMPTY))
    } else if (text.startsWith(SEARCH)) {
      emit(ChatDelta.ToolCallPart(0, "call_${streamed.size}", ToolRegistry.SEARCH_TOOLS, "{\"cosa\":\"${text.removePrefix(SEARCH)}\"}"))
      emit(ChatDelta.Finish(FinishReason.TOOL_CALLS, null, RateLimitInfo.EMPTY))
    } else {
      emit(ChatDelta.Text(text))
      emit(ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY))
    }
  }

  override suspend fun listModels(): ModelCatalogue = ModelCatalogue(emptyList(), emptyList())
  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = Transcript("", null)

  companion object {
    const val CALL = "<chiama lo strumento>"
    const val SEARCH = "<cerca>"
  }
}

class AiLongHistoryTest {

  private var notes = "appunti: il compito di storia e' venerdi'"
  private val registry = ToolRegistry(listOf(LhTool { notes }), LhGroup.entries)
  private val router = AiRouter(LhGroup.entries, null, "un test", defaultGroups = listOf(LhGroup.APPUNTI))

  private fun ask(
    provider: LhProvider,
    conversation: Conversation,
    question: String,
    vararg turns: String,
    context: String = "",
    window: Int? = null,
  ): AskResult = runBlocking {
    provider.script.addAll(turns.toList())
    val catalogue = window?.let { ModelCatalogue(listOf(ModelInfo("chat", "chat", ModelKind.CHAT, contextWindow = it)), emptyList()) }
    AiOrchestrator(registry, router, AiDiagnosticsLog()).ask(
      AskInput(
        question = question,
        mode = AskMode.TEXT,
        language = "it",
        settings = AiSettings(),
        providers = listOf(ReadyProvider(provider, "chat", "stt", "piccolo", catalogue = catalogue)),
        toolContext = Unit,
        systemPrompt = "sei un assistente",
        conversation = conversation,
        actionsEnabled = true,
        preselectedGroups = setOf(LhGroup.APPUNTI),
        turnContext = context,
      ),
      MutableStateFlow(AssistantState.Idle),
    )
  }

  /** La parte storia di una richiesta: fra il prompt di sistema e la domanda di adesso. */
  private fun historyOf(request: ChatRequest): List<Message> = request.messages.drop(1).dropLast(1)

  private fun assertStartsWith(message: String, prefix: List<Message>, whole: List<Message>) {
    assertTrue("$message: ${whole.size} messaggi contro ${prefix.size}", whole.size >= prefix.size)
    prefix.indices.forEach { i -> assertEquals("$message, messaggio $i", prefix[i], whole[i]) }
  }

  @Test
  fun `la richiesta di una domanda comincia con l'ultima richiesta della domanda prima`() {
    val provider = LhProvider()
    val conversation = Conversation(1L, 0L)
    ask(provider, conversation, "cosa c'e' negli appunti?", LhProvider.CALL, "Il compito di storia e' venerdi'.", context = "Adesso: ore 17:40")
    ask(provider, conversation, "e di matematica?", "Niente di matematica.", context = "Adesso: ore 17:43")
    ask(provider, conversation, "grazie", "Prego!", context = "Adesso: ore 17:45")
    val (_, lastOfFirst, second, third) = provider.streamed
    // La seconda domanda ripete la prima com'era partita: la domanda col suo contesto, la chiamata, il risultato. Prima
    // la domanda tornava senza contesto, e dalla terza il traffico tool della prima spariva: la cache ripartiva da li'.
    assertStartsWith("seconda domanda", lastOfFirst.messages, second.messages)
    assertEquals(Message.Assistant(text = "Il compito di storia e' venerdi'."), second.messages[lastOfFirst.messages.size])
    assertStartsWith("terza domanda", second.messages, third.messages)
    assertEquals("anche gli schemi restano", second.tools, third.tools)
  }

  @Test
  fun `fra due domande uno strumento gia' mandato resta, anche se e' uscito dal tetto dei cercati`() {
    // Tre strumenti cercati uno per domanda, col tetto della conversazione a due: alla terza il primo esce dai cercati.
    // Prima usciva anche dall'elenco della domanda dopo, e l'elenco si rimescolava dalla testa: con la storia dietro agli
    // schemi, la cache ripartiva da li' e rileggeva tutta la conversazione.
    val sky = ToolRegistry(
      listOf(LhTool { notes }, LhSkyTool("cielo_alba", "L'ora dell'alba"), LhSkyTool("cielo_luna", "La fase della luna"), LhSkyTool("cielo_vento", "Il vento di oggi")),
      LhGroup.entries,
      deferred = setOf(LhGroup.CIELO),
    )
    val provider = LhProvider()
    val conversation = Conversation(1L, 0L)
    fun ask(question: String, vararg turns: String) = runBlocking {
      provider.script.addAll(turns.toList())
      AiOrchestrator(sky, router, AiDiagnosticsLog(), config = AiOrchestratorConfig(maxSearchedTools = 2, searchLimit = 1, searchPreload = 0)).ask(
        AskInput(question = question, mode = AskMode.TEXT, language = "it", settings = AiSettings(),
          providers = listOf(ReadyProvider(provider, "chat", "stt", "piccolo")), toolContext = Unit, systemPrompt = "sei un assistente",
          conversation = conversation, actionsEnabled = true, preselectedGroups = setOf(LhGroup.APPUNTI)),
        MutableStateFlow(AssistantState.Idle),
      )
    }
    ask("a che ora e' l'alba?", LhProvider.SEARCH + "alba", "Alle 7.")
    ask("e la luna?", LhProvider.SEARCH + "luna", "Crescente.")
    ask("e il vento?", LhProvider.SEARCH + "vento", "Debole.")
    assertEquals(listOf("cielo_luna", "cielo_vento"), conversation.loadedTools.toList())
    ask("grazie", "Prego!")
    val (lastOfThird, fourth) = provider.streamed.takeLast(2)
    assertTrue(lastOfThird.tools.map { it.name }.toString(), lastOfThird.tools.any { it.name == "cielo_alba" })
    assertEquals(lastOfThird.tools, fourth.tools)
  }

  @Test
  fun `le risposte vecchie tornano intere`() {
    val provider = LhProvider()
    val conversation = Conversation(1L, 0L)
    val code = (1..40).joinToString("\n") { "riga $it del codice che l'utente vorra' modificare" }
    ask(provider, conversation, "scrivimi il codice", code)
    ask(provider, conversation, "spiegamelo", "Te lo spiego.")
    ask(provider, conversation, "modificalo: la riga 30 diventa un commento", "Ecco.")
    val answers = historyOf(provider.streamed.last()).filterIsInstance<Message.Assistant>().mapNotNull { it.text }
    // Prima, due domande dopo, il codice arrivava tagliato a 600 caratteri: "modificalo" lavorava su un pezzo.
    assertTrue("il codice c'e' intero (${code.length} caratteri)", code in answers)
  }

  @Test
  fun `oltre gli otto scambi la prima domanda c'e' ancora`() {
    val provider = LhProvider()
    val conversation = Conversation(1L, 0L)
    (1..10).forEach { i -> ask(provider, conversation, "domanda $i", "risposta $i") }
    val questions = historyOf(provider.streamed.last()).filterIsInstance<Message.User>().map { it.text }
    assertEquals((1..9).map { "domanda $it" }, questions)
  }

  @Test
  fun `i risultati degli strumenti tornano come sono partiti, e restano anche dopo`() {
    val provider = LhProvider()
    val conversation = Conversation(1L, 0L)
    notes = (1..120).joinToString("\n") { "appunto $it: una riga di appunti con qualche parola" }
    ask(provider, conversation, "leggimi gli appunti", LhProvider.CALL, "Eccoli.")
    val sent = provider.streamed[1].messages.filterIsInstance<Message.ToolResult>().single().content
    assertTrue("il risultato partito e' lungo (${sent.length})", sent.length > 2_000)
    ask(provider, conversation, "e il primo?", "Il primo e' l'appunto 1.")
    ask(provider, conversation, "e l'ultimo?", "L'ultimo e' il 120.")
    // Prima tornava una volta sola, a 1.200 caratteri: diverso da com'era partito, e la cache non lo riconosceva.
    val replayed = provider.streamed.drop(2).map { request -> historyOf(request).filterIsInstance<Message.ToolResult>().map { it.content } }
    assertEquals(listOf(listOf(sent), listOf(sent)), replayed)
  }

  /** Cinque domande con risposte da ~1.000 gettoni su un modello da 12.000: la storia ne ha 4.000 (un terzo). */
  private fun longConversation(provider: LhProvider, conversation: Conversation, count: Int = 5) {
    (1..count).forEach { i -> ask(provider, conversation, "domanda $i", "risposta $i: " + "parole ".repeat(500), window = 12_000) }
  }

  @Test
  fun `la storia si misura sulla finestra del modello, e i turni vecchi diventano un riassunto`() {
    val provider = LhProvider()
    val conversation = Conversation(1L, 0L)
    longConversation(provider, conversation)
    val fifth = provider.streamed[4]
    // Prima: 60.000 gettoni di storia su ogni modello che non fosse Groq, anche su uno da 12.000.
    assertTrue("storia di ${HistoryCompactor.estimateTokens(historyOf(fifth))} gettoni", HistoryCompactor.estimateTokens(historyOf(fifth)) <= 4_000)
    assertEquals("una chiamata sola, per il riassunto", 1, provider.completed.size)
    assertEquals("col modello piccolo", "piccolo", provider.completed.single().model)
    val head = historyOf(fifth).first() as Message.User
    assertTrue(head.text, head.text.startsWith("Riassunto delle prime 3 domande di questa conversazione"))
    assertTrue(head.text, head.text.endsWith("RIASSUNTO 1"))
    // L'ultima risposta resta intera dopo il riassunto.
    assertEquals("domanda 4", (historyOf(fifth)[1] as Message.User).text)
    // Il riassuntore ha letto le domande vecchie.
    val transcript = (provider.completed.single().messages.last() as Message.User).text
    assertTrue(transcript.contains("Utente: domanda 1") && transcript.contains("Utente: domanda 3") && !transcript.contains("domanda 4"))
  }

  @Test
  fun `il riassunto si scrive una volta e poi resta fermo`() {
    val provider = LhProvider()
    val conversation = Conversation(1L, 0L)
    longConversation(provider, conversation, count = 7)
    assertEquals(1, provider.completed.size)
    val (fifth, sixth, seventh) = provider.streamed.drop(4)
    assertEquals(historyOf(fifth).first(), historyOf(sixth).first())
    // Fra un riassunto e l'altro la storia cresce solo in coda.
    assertStartsWith("sesta domanda", fifth.messages, sixth.messages)
    assertStartsWith("settima domanda", sixth.messages, seventh.messages)
  }

  @Test
  fun `se la chiamata del riassunto non riesce, il riassunto lo fa l'engine e la domanda risponde`() {
    val provider = LhProvider(failSummary = true)
    val conversation = Conversation(1L, 0L)
    longConversation(provider, conversation, count = 4)
    val result = ask(provider, conversation, "domanda 5", "risposta 5", window = 12_000)
    assertEquals("risposta 5", result.answer)
    assertEquals(1, provider.completed.size)
    val head = historyOf(provider.streamed.last()).first() as Message.User
    assertTrue(head.text, head.text.startsWith("Riassunto delle prime 3 domande"))
    assertTrue(head.text, head.text.contains("D: domanda 1") && head.text.contains("R: risposta 1"))
  }
}

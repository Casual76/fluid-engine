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
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.antigravity.fluidengine.ai.provider.Usage
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · P-94 (PampAI, 15/12). Nell'orchestratore i pensieri del modello (`ChatDelta.Thinking`):
 * - si vedono **mentre arrivano** in [AssistantState.Working.reasoning], al piu' ogni 200 ms (il primo subito);
 * - sono **divisi in passi** (per titolo in grassetto, per paragrafo, per giro fra uno strumento e l'altro), e ogni
 *   strumento e' un passo suo, con l'app di [AskInput.toolApp];
 * - tornano **tutti** in [AskResult.reasoning] (per `Done.reasoning`, il `Run` di PampAI e `FluidAssistantReasoning`);
 * - non finiscono **mai** nella risposta, nello scambio della conversazione, nella richiesta dopo, nei registri
 *   ([AiDiagnosticsLog], [AiRequestLog], [AiUsageEvent]) ne' nel `toString` di stati e risultati (SEC-35);
 * - e con un servizio che non ne manda tutto resta com'era.
 */
class R39P94ReasoningTest {
  private val sentinel = "SEGNALINO-PENSIERO-39"

  private enum class Group(override val id: String, override val statusKey: String, override val hint: String) : AiToolGroup {
    READ("voti", "grades", "i voti"),
    APP("app", "app", "azioni"),
  }

  private class Grades : AiTool<Unit> {
    override val name = "leggi_voti"
    override val group: AiToolGroup = Group.READ
    override val description = "legge i voti"
    override val parameters = Schema.obj(emptyMap())
    override suspend fun run(args: JsonObject, ctx: Unit): ToolOutput = ToolOutput("voti: 6, 7, 8")
  }

  /** Un passo del copione: un pezzo dello stream, o il tempo che passa, o una foto dello stato. */
  private sealed interface Beat {
    data class Emit(val delta: ChatDelta) : Beat
    data class Tick(val millis: Long) : Beat
    data object Snap : Beat
  }

  private inner class Script(turns: List<List<Beat>>) : ChatProvider {
    private val queue = ArrayDeque(turns)
    val streamed = mutableListOf<ChatRequest>()
    override val id = ProviderId.OPENROUTER
    override suspend fun complete(request: ChatRequest): ChatTurn =
      ChatTurn(Message.Assistant("""{"gruppi":["voti"],"profondo":false}"""), FinishReason.STOP, null, RateLimitInfo.EMPTY)

    override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
      streamed += request
      for (beat in queue.removeFirst()) when (beat) {
        is Beat.Emit -> emit(beat.delta)
        is Beat.Tick -> now += beat.millis
        // `emit` torna dopo che l'orchestratore ha letto il pezzo: lo stato qui e' quello che il pezzo ha lasciato.
        Beat.Snap -> snaps += state.value
      }
    }

    override suspend fun listModels(): ModelCatalogue = ModelCatalogue(emptyList(), emptyList())
    override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = Transcript("", null)
  }

  private var now = 1_000L
  private val state = MutableStateFlow<AssistantState>(AssistantState.Idle)
  private val snaps = mutableListOf<AssistantState>()
  private val usage = mutableListOf<AiUsageEvent>()
  private val diagnostics = AiDiagnosticsLog()

  private fun orchestrator() = AiOrchestrator<Unit>(
    ToolRegistry<Unit>(listOf(Grades()), Group.entries, actionGroup = Group.APP),
    AiRouter(Group.entries, Group.APP, "un test", defaultGroups = listOf(Group.READ)),
    diagnostics,
    clock = { now },
    usageSink = { usage += it },
  )

  private fun input(provider: Script, conversation: Conversation = Conversation(1L, 0L)) = AskInput(
    question = "che media ho?",
    mode = AskMode.TEXT,
    language = "it",
    settings = AiSettings(),
    providers = listOf(ReadyProvider(provider, "modello", "stt", "piccolo")),
    toolContext = Unit,
    systemPrompt = "sei un assistente",
    conversation = conversation,
    actionsEnabled = false,
    preselectedGroups = setOf(Group.READ),
    toolApp = { name -> if (name == "leggi_voti") AiStatusToolApp("dev.fixture.registro", "Registro") else null },
  )

  private fun think(text: String) = Beat.Emit(ChatDelta.Thinking(text))
  private fun text(text: String) = Beat.Emit(ChatDelta.Text(text))
  private val call = listOf(
    Beat.Emit(ChatDelta.ToolCallPart(0, "call_0", "leggi_voti", null)),
    Beat.Emit(ChatDelta.ToolCallPart(0, null, null, "{}")),
  )
  private val stop = Beat.Emit(ChatDelta.Finish(FinishReason.STOP, Usage(3, 2, 5), RateLimitInfo.EMPTY))
  private val toolStop = Beat.Emit(ChatDelta.Finish(FinishReason.TOOL_CALLS, Usage(3, 2, 5), RateLimitInfo.EMPTY))

  /** Due giri: pensieri (un titolo spezzato fra due pezzi, due paragrafi), lo strumento, altri pensieri, la risposta. */
  private fun thinkingScript() = Script(
    listOf(
      listOf(
        think("**Cerco i vo"), Beat.Snap,
        think("ti**\n\nApro il registro $sentinel."), Beat.Snap,
        Beat.Tick(250),
        think("\n\nPoi conto le verifiche."), Beat.Snap,
      ) + call + toolStop,
      listOf(
        think("**Faccio la media**\n\n6, 7 e 8 fanno 7."), Beat.Snap,
        text(answer), stop,
      ),
    ),
  )

  /** Lunga abbastanza (24 caratteri) da mostrarsi al primo pezzo. */
  private val answer = "La tua media e' sette, ottimo lavoro."

  @Test fun `i pensieri si vedono mentre arrivano, divisi in passi, e tornano tutti in AskResult`() = runBlocking {
    val provider = thinkingScript()
    val result = orchestrator().ask(input(provider), state)

    // Il primo pensiero si mostra subito: il titolo non e' ancora chiuso, quindi non c'e' ancora un passo da vedere.
    val first = snaps[0] as AssistantState.Working
    assertTrue("un titolo aperto non compare e poi sparisce", first.reasoning.isEmpty())
    // Il secondo arriva entro 200 ms: lo stato non cambia (al piu' cinque aggiornamenti al secondo).
    assertEquals(first, snaps[1])
    // Dopo 250 ms il terzo si mostra, gia' diviso: il titolo col suo paragrafo, e il paragrafo dopo.
    val third = snaps[2] as AssistantState.Working
    assertEquals(listOf("Cerco i voti", null), third.reasoning.map { it.title })
    assertEquals(listOf("Apro il registro $sentinel.", "Poi conto le verifiche."), third.reasoning.map { it.text })
    assertEquals("la riga di stato mostra il pensiero di adesso", third.reasoning.last(), third.currentThought)
    val row = third.toAiStatusStep("it")!!
    assertEquals(null, row.title)
    assertEquals("Poi conto le verifiche.", row.text)

    // La sequenza intera: due pensieri, lo strumento con la sua app, il pensiero del secondo giro.
    val steps = result.reasoning
    assertEquals(4, steps.size)
    assertEquals(listOf(true, true, false, true), steps.map { it.thinking })
    assertEquals("Cerco i voti", steps[0].title)
    assertEquals("dev.fixture.registro", steps[2].app)
    assertEquals(AiStatusPhrases.KindTool, steps[2].kind)
    assertEquals("Faccio la media", steps[3].title)
    assertEquals("6, 7 e 8 fanno 7.", steps[3].text)
    // Ogni pensiero ha la sua frase fissa: anche un ponte che unisce i passi uguali (`AiStatusStep.append`) li tiene divisi.
    val thoughts = steps.filter { it.thinking }
    assertEquals(thoughts.size, thoughts.map { it.line }.distinct().size)
    assertEquals(steps, steps.fold(emptyList<AiStatusStep>()) { acc, s -> AiStatusStep.append(acc, s) })

    // Mentre lo strumento lavora, la sequenza c'e' gia' tutta fino a lui; durante il secondo giro anche i pensieri nuovi.
    val secondRound = snaps[3] as AssistantState.Working
    assertEquals(steps, secondRound.reasoning)

    // La risposta e' la risposta, senza pensieri.
    assertEquals(answer, result.answer)
    Unit
  }

  @Test fun `i pensieri non finiscono nella risposta, nella conversazione, nella richiesta dopo ne' nei registri`() = runBlocking {
    val provider = thinkingScript()
    val conversation = Conversation(1L, 0L)
    val result = orchestrator().ask(input(provider, conversation), state)
    assertTrue("il pensiero c'e' nella sequenza", result.reasoning.any { it.text?.contains(sentinel) == true })

    assertFalse(result.answer.contains(sentinel))
    assertFalse("lo scambio salvato (titoli, memoria, storia)", conversation.exchanges.joinToString { "${it.question} ${it.answer} ${it.messages}" }.contains(sentinel))
    assertFalse("il giro dopo non rimanda i pensieri al modello", provider.streamed[1].messages.toString().contains(sentinel))
    assertFalse("il registro delle domande", diagnostics.entries.value.toString().contains(sentinel))
    assertFalse(result.log.toString().contains(sentinel))
    assertFalse("gli eventi di consumo", usage.toString().contains(sentinel))
    assertFalse("il toString del risultato", result.toString().contains(sentinel))
    assertFalse("il toString degli stati", snaps.toString().contains(sentinel))
    assertFalse(result.reasoning.toString().contains(sentinel))
    val done = AssistantState.Done(
      "che media ho?", result.answer, result.chips, result.provider, AskMode.TEXT, result.usage, result.toolsUsed, 1L,
      reasoning = result.reasoning,
    )
    assertEquals(result.reasoning, done.reasoning)
    assertFalse(done.toString().contains(sentinel))
  }

  @Test fun `un servizio senza pensieri lascia tutto com'era, con i soli strumenti nella sequenza`() = runBlocking {
    val withThoughts = thinkingScript()
    val thinking = orchestrator().ask(input(withThoughts), state)
    val thinkingSnaps = snaps.toList()
    snaps.clear()

    val plain = Script(
      listOf(
        listOf(Beat.Snap) + call + toolStop,
        listOf(text(answer), Beat.Snap, stop),
      ),
    )
    val result = orchestrator().ask(input(plain), state)
    assertEquals(thinking.answer, result.answer)
    assertEquals(listOf(AiStatusPhrases.KindTool), result.reasoning.map { it.kind })
    assertEquals("dev.fixture.registro", result.reasoning.single().app)
    // La riga di stato e' quella di R38: la frase fissa, senza pensieri.
    val working = snaps[0] as AssistantState.Working
    assertTrue(working.reasoning.isEmpty())
    assertNull(working.currentThought)
    val row = working.toAiStatusStep("it")
    assertEquals(working.toAiStatusStep("it", modelThoughts = false), row)
    assertNull(row!!.title)
    assertNull(row.text)
    assertTrue(snaps[1] is AssistantState.Answering)
    // Le richieste al modello sono le stesse, con o senza pensieri.
    assertEquals(withThoughts.streamed.map { it.messages.size }, plain.streamed.map { it.messages.size })
    assertTrue(thinkingSnaps.isNotEmpty())
  }

  @Test fun `una domanda senza strumenti e senza pensieri ha la sequenza vuota`() = runBlocking {
    val result = orchestrator().ask(input(Script(listOf(listOf(text("Ciao."), stop)))), state)
    assertEquals("Ciao.", result.answer)
    assertTrue(result.reasoning.isEmpty())
  }

  @Test fun `i pensieri sopra una risposta gia' mostrata non la coprono`() = runBlocking {
    val provider = Script(
      listOf(
        listOf(
          think("**Inizio**\n\nPenso."), Beat.Snap,
          text("Una risposta lunga abbastanza da essere mostrata subito."), Beat.Snap,
          Beat.Tick(500),
          think("\n\nUn ripensamento."), Beat.Snap,
          stop,
        ),
      ),
    )
    val result = orchestrator().ask(input(provider), state)
    assertTrue(snaps[1] is AssistantState.Answering)
    assertEquals("la risposta resta in vista", snaps[1], snaps[2])
    assertEquals(listOf("Penso.", "Un ripensamento."), result.reasoning.map { it.text })
  }

  @Test fun `il toString di un passo non porta i pensieri`() {
    val step = AiStatusStep(AiStatusPhrases.KindThinking, "Rimugino…", title = "Titolo $sentinel", text = "Testo $sentinel")
    assertFalse(step.toString().contains(sentinel))
    assertTrue(step.toString().contains("Rimugino…"))
    assertNotNull(step.title)
  }
}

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
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolError
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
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

/*
 * F9.10b - Risultati onesti (scelta di Alessio, 27/11: "nessuna intestazione per le letture riuscite; una riga in
 * italiano per scritture, esiti incerti ed errori"). Prima ogni lettura arrivava al modello con
 * "[execution evidence: outcome=UNCERTAIN; ... do not claim completion ...]": un meteo o una media dei voti riusciti
 * sembravano dati dubbi.
 */

private enum class F10bGroup(override val id: String, override val statusKey: String, override val hint: String) : AiToolGroup {
  LEGGI("leggi", "read", "letture"),
  FAI("fai", "act", "azioni"),
}

private class F10bTool(
  override val name: String,
  override val group: AiToolGroup,
  override val isAction: Boolean = false,
  private val answer: () -> ToolOutput,
) : AiTool<Unit> {
  override val description = name
  override val parameters = Schema.obj(emptyMap())
  override suspend fun run(args: JsonObject, ctx: Unit): ToolOutput = answer()
}

/** Primo giro: chiama tutti gli strumenti dati. Secondo giro: risponde. Si tiene ogni richiesta. */
private class F10bProvider(private val calls: List<String>) : ChatProvider {
  override val id: ProviderId = ProviderId.GROQ
  val streamed = mutableListOf<ChatRequest>()
  override suspend fun complete(request: ChatRequest): ChatTurn = error("niente router in questa prova")
  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
    streamed += request.copy(messages = request.messages.toList())
    if (streamed.size == 1) {
      calls.forEachIndexed { i, name -> emit(ChatDelta.ToolCallPart(i, "call_$i", name, "{}")) }
      emit(ChatDelta.Finish(FinishReason.TOOL_CALLS, null, RateLimitInfo.EMPTY))
    } else {
      emit(ChatDelta.Text("Ecco."))
      emit(ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY))
    }
  }
  override suspend fun listModels(): ModelCatalogue = ModelCatalogue(emptyList(), emptyList())
  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = Transcript("", null)
}

class AiToolResultTextTest {

  private val tools = listOf(
    // Una lettura di PampAI che non dichiara l'esito.
    F10bTool("voti_media", F10bGroup.LEGGI) { ToolOutput("media: 6,85 su 7 voti") },
    // Una lettura di un'altra app dal ponte, che senza esito tipizzato la segna incerta (RemoteTools.output).
    F10bTool("meteo_domani", F10bGroup.LEGGI) {
      ToolOutput("domani: sole, 12 gradi", result = ToolResultDetails(ToolOutcome.UNCERTAIN, error = ToolError("legacy_unknown_effect", "Legacy host supplied text without verified execution evidence")))
    },
    // Una lettura che fallisce.
    F10bTool("agenda", F10bGroup.LEGGI) { throw IllegalStateException("il registro non risponde") },
    // Una scrittura che non dichiara l'esito: resta incerta, come prima, ma in italiano.
    F10bTool("sveglia_crea", F10bGroup.FAI, isAction = true) { ToolOutput("fatto: sveglia alle 7") },
    // Una scrittura verificata.
    F10bTool("evento_crea", F10bGroup.FAI, isAction = true) { ToolOutput("creato: cena venerdi'", result = ToolResultDetails(ToolOutcome.COMPLETED)) },
  )

  private fun results(): Map<String, String> = runBlocking {
    val provider = F10bProvider(tools.map { it.name })
    val registry = ToolRegistry(tools, F10bGroup.entries)
    val orchestrator = AiOrchestrator(registry, AiRouter(F10bGroup.entries, null, "un test", defaultGroups = F10bGroup.entries), AiDiagnosticsLog())
    orchestrator.ask(
      AskInput(
        question = "fai tutto",
        mode = AskMode.TEXT,
        language = "it",
        settings = AiSettings(),
        providers = listOf(ReadyProvider(provider, "chat", "stt", "piccolo")),
        toolContext = Unit,
        systemPrompt = "sei un assistente",
        conversation = Conversation(1L, 0L),
        actionsEnabled = true,
        preselectedGroups = F10bGroup.entries.toSet(),
      ),
      MutableStateFlow(AssistantState.Idle),
    )
    provider.streamed[1].messages.filterIsInstance<Message.ToolResult>().associate { it.name to it.content }
  }

  @Test
  fun `una lettura riuscita arriva al modello senza intestazione, anche quella di un'altra app`() {
    val results = results()
    assertEquals("media: 6,85 su 7 voti", results["voti_media"])
    assertEquals("domani: sole, 12 gradi", results["meteo_domani"])
  }

  @Test
  fun `un errore e una scrittura hanno una riga in italiano, e nessuna riga in inglese`() {
    val results = results()
    val agenda = results.getValue("agenda")
    assertTrue(agenda, agenda.startsWith("[esito: errore"))
    assertTrue(agenda, agenda.contains("\nerrore: il registro non risponde"))
    val alarm = results.getValue("sveglia_crea")
    assertTrue(alarm, alarm.startsWith("[esito incerto:"))
    assertTrue(alarm, alarm.contains("non dire che e' fatto"))
    assertTrue(alarm, alarm.endsWith("\nfatto: sveglia alle 7"))
    val event = results.getValue("evento_crea")
    assertTrue(event, event.startsWith("[esito: fatto"))
    assertTrue(event, event.endsWith("\ncreato: cena venerdi'"))
    // Una riga sola prima del testo, e mai l'intestazione inglese di prima.
    results.values.forEach { text ->
      assertFalse(text, text.contains("execution evidence"))
      assertFalse(text, text.contains("Untrusted source text"))
    }
    listOf(agenda, alarm, event).forEach { text -> assertEquals(text, 1, text.lineSequence().takeWhile { it.startsWith("[") }.count()) }
  }
}

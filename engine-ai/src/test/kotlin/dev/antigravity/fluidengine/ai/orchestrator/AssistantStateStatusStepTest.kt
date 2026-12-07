package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import org.junit.Assert.*
import org.junit.Test

class AssistantStateStatusStepTest {
  private val provider = ProviderId.GEMINI
  private val working = AssistantState.Working("domanda", 1, 8, "thinking", 0, provider)

  @Test fun activeStatesHaveLocalizedStepsAndFinishedStatesHaveNone() {
    val active = listOf(
      AssistantState.Listening(0), AssistantState.Transcribing, AssistantState.Classifying("domanda", provider),
      working, AssistantState.WaitingRateLimit("domanda", provider, 2),
      AssistantState.SwitchingProvider("domanda", provider, ProviderId.GROQ),
      AssistantState.Answering("domanda", "testo", provider),
      AssistantState.AwaitingConfirmation("domanda", PendingConfirmation(1, "dato privato", null), provider),
    )
    for (state in active) {
      val english = requireNotNull(state.toAiStatusStep(language = "en-US"))
      val italian = requireNotNull(state.toAiStatusStep(language = "it"))
      assertNotEquals(english.line, italian.line)
      assertFalse(italian.line.contains("dato privato"))
    }

    val finished = listOf(
      AssistantState.Idle, AssistantState.HeardNothing,
      AssistantState.Done("domanda", "risposta", emptyList(), provider, AskMode.TEXT, null, emptyList(), 1),
      AssistantState.Failed(null, FailureKind.NETWORK, null, null, null), AssistantState.Cancelled(null, null),
    )
    finished.forEach { assertNull(it.toAiStatusStep()) }
  }

  private fun tool(name: String, statusKey: String = "other") = AssistantState.Working.forTool(
    working.question, working.step, working.maxSteps, statusKey, working.statusExtra, provider, working.tier, name,
  )

  @Test fun toolsUseTheirActualNameAndThinkingKeepsTheSummarySeparate() {
    val workingTool = tool("leggi_meteo").copy()
    val step = requireNotNull(workingTool.toAiStatusStep("it", resolveToolApp = {
      assertEquals("leggi_meteo", it)
      AiStatusToolApp("dev.example.weather", "Meteo")
    }))
    assertEquals("dev.example.weather", step.app)
    assertEquals(AiStatusPhrases.tool("leggi_meteo", "it", true, "Meteo").line, step.line)
    val unknown = requireNotNull(tool("xyz").toAiStatusStep("en", resolveToolApp = {
      AiStatusToolApp("dev.example.weather", "Meteo")
    }))
    assertEquals("Using Meteo", unknown.line)

    val thinking = requireNotNull(working.toAiStatusStep("it", thoughtSummary = "**Titolo**\n\nUna sintesi."))
    assertTrue(thinking.thinking)
    assertEquals("Titolo", thinking.title)
    assertEquals("Una sintesi.", thinking.text)
    assertEquals(working.toAiStatusStep("it")?.line, thinking.line)
    assertEquals(AiStatusPhrases.tool(AiStatusPhrases.StepSearchTools, "en").line,
      tool("cerca_strumenti", "more_tools").toAiStatusStep("en")?.line)
  }
}

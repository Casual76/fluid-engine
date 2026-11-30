package dev.antigravity.fluidengine.aiui

import dev.antigravity.fluidengine.ai.orchestrator.AiRequestLog
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.settings.fluidRequestDetails
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import dev.antigravity.fluidengine.aiui.strings.FluidChatStrings
import dev.antigravity.fluidengine.aiui.strings.queuedAttachmentsText
import org.junit.Assert.assertEquals
import org.junit.Test

/** F8.35c · Una domanda del registro fatta in un passo solo dice «1 passo», non «1 passi» (e «1 step» in inglese). */
class F8p35cAiPluralsTest {
  private fun log(steps: Int) = AiRequestLog(
    startedAtMillis = 0L,
    question = "che tempo fa?",
    mode = AskMode.TEXT,
    provider = ProviderId.GROQ,
    model = "llama",
    switchedTo = emptyList(),
    groups = emptyList(),
    classifierUsed = true,
    tools = emptyList(),
    steps = steps,
    usage = null,
    durationMillis = 4_500,
    outcome = "ok",
    error = null,
    rateLimit = null,
    waitedSeconds = 0,
    models = mapOf(ModelTier.CHAT to "llama"),
  )

  @Test fun `una domanda in un passo solo`() {
    assertEquals("Groq · llama · 1 passo · 4 s", fluidRequestDetails(log(1), FluidAiSettingsStrings()))
    assertEquals("Groq · llama · 3 passi · 4 s", fluidRequestDetails(log(3), FluidAiSettingsStrings()))
    assertEquals("Groq · llama · 1 step · 4 s", fluidRequestDetails(log(1), FluidAiSettingsStrings.english()))
    assertEquals("Groq · llama · 3 steps · 4 s", fluidRequestDetails(log(3), FluidAiSettingsStrings.english()))
  }

  /** Sotto un messaggio in coda (solo verde: la scelta del singolare e' una funzione nuova). */
  @Test fun `un messaggio in coda con un allegato solo`() {
    assertEquals("1 allegato", FluidChatStrings().queuedAttachmentsText(1))
    assertEquals("3 allegati", FluidChatStrings().queuedAttachmentsText(3))
    assertEquals("1 attachment", FluidChatStrings.english().queuedAttachmentsText(1))
    assertEquals("3 attachments", FluidChatStrings.english().queuedAttachmentsText(3))
  }
}

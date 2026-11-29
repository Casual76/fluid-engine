package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F9.10j - La riga del registro e la memoria della sessione: cosa resta scritto quando il fornitore dice che un modello
 * non c'e' piu'. Le prove del comportamento sono in [ModelGoneSessionTest]; queste usano le parti nuove
 * ([AiRequestLog.modelsGone], [AiDiagnosticsLog.unavailableModels]) e girano solo con la correzione.
 */
class ModelGoneLogTest {

  private val llama = "llama-3.1-8b-instant"

  private fun groq(provider: MgGroq, router: String) = ReadyProvider(provider, "qwen/qwen3.8-27b", "whisper-large-v3", router)

  @Test
  fun `il registro dice il modello sparito, chi lo sostituisce e che le domande dopo non lo chiamano`() {
    val provider = MgGroq(gone = setOf(llama))
    val session = MgSession(provider, groq(provider, router = llama))
    val first = session.ask("che tempo fa?")
    val second = session.ask("e domani?")

    assertEquals(listOf(ModelGone(ProviderId.GROQ, ModelTier.ROUTER, llama, AiDefaults.GROQ_CLASSIFIER, discovered = true)), first.log.modelsGone)
    assertEquals(
      "Groq, router e riassunto: llama-3.1-8b-instant non c'e' piu' (l'ha detto il servizio): d'ora in poi al suo posto openai/gpt-oss-20b",
      first.log.modelsGone.single().line,
    )
    assertEquals(listOf(ModelGone(ProviderId.GROQ, ModelTier.ROUTER, llama, AiDefaults.GROQ_CLASSIFIER, discovered = false)), second.log.modelsGone)
    assertEquals("Groq, router e riassunto: llama-3.1-8b-instant non c'e' piu': al suo posto openai/gpt-oss-20b", second.log.modelsGone.single().line)
    // Il registro delle domande e' quello della sessione: le due righe ci sono.
    assertEquals(listOf(second.log, first.log), session.diagnostics.entries.value)
    // Chi ha risposto davvero al router, nella seconda: la riserva.
    assertEquals(AiDefaults.GROQ_CLASSIFIER, second.log.models[ModelTier.ROUTER])
    assertTrue(second.log.modelsUsed.contains(ModelUse(ProviderId.GROQ, ModelTier.ROUTER, AiDefaults.GROQ_CLASSIFIER)))
  }

  @Test
  fun `senza riserva la riga dice che il router si salta`() {
    val provider = MgGroq(gone = setOf(AiDefaults.GROQ_CLASSIFIER))
    val session = MgSession(provider, groq(provider, router = AiDefaults.GROQ_CLASSIFIER))
    assertEquals(
      "Groq, router e riassunto: openai/gpt-oss-20b non c'e' piu' (l'ha detto il servizio): d'ora in poi si salta",
      session.ask("che tempo fa?").log.modelsGone.single().line,
    )
    val second = session.ask("e domani?")
    assertEquals("Groq, router e riassunto: openai/gpt-oss-20b non c'e' piu': si salta", second.log.modelsGone.single().line)
    assertFalse(second.log.models.containsKey(ModelTier.ROUTER))
  }

  @Test
  fun `una domanda senza modelli spariti ha il registro di sempre`() {
    val provider = MgGroq(gone = emptySet())
    val session = MgSession(provider, groq(provider, router = AiDefaults.GROQ_CLASSIFIER))
    assertTrue(session.ask("che tempo fa?").log.modelsGone.isEmpty())
    assertTrue(session.diagnostics.unavailableModels.value.isEmpty())
  }

  @Test
  fun `la memoria della sessione e' per fornitore, non si ripete e non si svuota col registro`() {
    val log = AiDiagnosticsLog()
    assertTrue(log.markUnavailable(ProviderId.GROQ, llama))
    assertFalse("la seconda volta non e' nuovo", log.markUnavailable(ProviderId.GROQ, llama))
    assertTrue(log.isUnavailable(ProviderId.GROQ, llama))
    assertFalse("lo stesso nome su un altro fornitore e' un altro modello", log.isUnavailable(ProviderId.OPENROUTER, llama))
    log.clear()
    assertEquals(mapOf(ProviderId.GROQ to setOf(llama)), log.unavailableModels.value)
  }
}

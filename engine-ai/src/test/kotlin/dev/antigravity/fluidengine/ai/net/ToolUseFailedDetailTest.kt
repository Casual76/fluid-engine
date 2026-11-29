package dev.antigravity.fluidengine.ai.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/*
 * F9.10g - Un `tool_use_failed` di Groq porta in `failed_generation` quello che il modello aveva scritto: e' cio' che serve
 * per correggerlo. Prima si perdeva, e la riprova era identica.
 */
class ToolUseFailedDetailTest {

  @Test
  fun `la chiamata sbagliata del modello resta nell'errore, corta e pulita`() {
    val body = """{"error":{"message":"Failed to call a function. Please adjust your prompt. See 'failed_generation' for more details.",
      "type":"invalid_request_error","code":"tool_use_failed","failed_generation":"<function=voti_elenco{\"materia\": matematica}</function>"}}"""
    val error = AiErrorMapper.map(400, emptyMap(), body) as AiError.BadRequest
    assertEquals(BadReason.TOOL_USE_FAILED, error.reason)
    assertEquals("<function=voti_elenco{\"materia\": matematica}</function>", error.failedGeneration)
    // A stream aperto lo stesso.
    val chunk = """{"message":"Failed to call a function.","type":"invalid_request_error","code":"tool_use_failed","failed_generation":"<function=x{}"}"""
    val inBand = AiErrorMapper.inBandError(kotlinx.serialization.json.Json.parseToJsonElement(chunk), "errore") as AiError.BadRequest
    assertEquals("<function=x{}", inBand.failedGeneration)
    // Lunga al piu' quanto il resto del messaggio, e senza niente che somigli a una chiave.
    val long = """{"error":{"message":"Failed to call a function.","code":"tool_use_failed","failed_generation":"gsk_${""}abcdefghijklmnop ${"x".repeat(2_000)}"}}"""
    val cut = (AiErrorMapper.map(400, emptyMap(), long) as AiError.BadRequest).failedGeneration!!
    assertTrue(cut.length <= AiErrorMapper.PROVIDER_MESSAGE_CHARS)
    assertTrue(cut, !cut.contains("gsk_${""}abc"))
    // Un 400 qualunque non ne ha.
    assertNull((AiErrorMapper.map(400, emptyMap(), """{"error":{"message":"bad"}}""") as AiError.BadRequest).failedGeneration)
  }
}

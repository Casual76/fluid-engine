package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · P-31a, seguito della revisione · **Le risposte registrate della R37.** La negoziazione e la lettura degli errori come
 * le faceva la R37 (`c88891c6`), scritte qui come testo. La classe compila e passa **anche sulla R37**: li' le guardie
 * `onR37` controllano che le registrazioni siano proprio quelle della R37 (la tabella dei codici, i bisogni). Sulla R38 la
 * stessa negoziazione deve dare lo stesso testo, byte per byte, e un cliente della R37 deve leggere i codici nuovi come
 * `failed` e scartare i bisogni nuovi.
 */
class R38P31aRecordedR37Test {

  companion object {
    /** La richiesta di un cliente della R37: `[5, 4, 3]` e le sue sette capacita'. */
    val R37ClientRequest: JsonObject = buildJsonObject {
      put("versions", buildJsonArray { add(JsonPrimitive(5)); add(JsonPrimitive(4)); add(JsonPrimitive(3)) })
      put("capabilities", buildJsonArray {
        listOf("assist", "assist_stream", "assist_files", "assist_history", "assist_dictate", "assist_untrusted", "assist_import").forEach { add(JsonPrimitive(it)) }
      })
    }

    /** La risposta della R37 di un ospite con file, 5, dettatura, domande non fidate e importazioni, registrata. */
    const val R37FullHostReply =
      """{"protocol":5,"capabilities":["assist","assist_stream","assist_untrusted","assist_import","assist_files","assist_history","assist_dictate"],"files":{"version":1},"dictate":{"version":1},"import":{"version":1}}"""

    /** La risposta della R37 di un ospite col solo 5 (niente file, niente dettatura). */
    const val R37HistoryOnlyReply = """{"protocol":5,"capabilities":["assist","assist_stream","assist_history"]}"""

    /** I codici che il cliente della R37 conosce (`AiAssistError.Codes` di `c88891c6`). */
    val R37Codes: Set<String> = setOf(
      "not_installed", "needs_update", "not_authorized", "consent_required", "not_ready", "limit_reached", "busy", "too_large",
      "cancelled", "timeout", "interrupted", "failed", "unsupported",
      "file_unsupported", "file_too_large", "file_pages", "file_needs_text", "file_no_reader", "file_no_text", "file_unreadable",
      "file_changed", "file_expired", "chat_not_found", "file_sensitive",
      "no_speech", "language_unsupported", "audio_unsupported", "audio_too_long", "audio_unreadable",
    )

    /** I bisogni che il cliente della R37 tiene (`needsOf` di `c88891c6`). */
    val R37Needs: Set<String> = setOf("app", "page", "file", "history", "dictate", "untrusted")

    /** Come la R37 leggeva un codice dell'ospite (`AiAssistProtocol.errorOf`): uno sconosciuto vale `failed`. */
    fun r37ErrorCode(code: String): String = code.takeIf { it in R37Codes && it != "file_sensitive" } ?: "failed"
  }

  /** Vero quando questa classe gira sul codice della R37 (prima dei codici dei risultati). */
  private val onR37: Boolean get() = "result_gone" !in AiAssistError.Codes

  private fun request(versions: List<Int>, caps: List<String>) = buildJsonObject {
    put("versions", buildJsonArray { versions.forEach { add(JsonPrimitive(it)) } })
    put("capabilities", buildJsonArray { caps.forEach { add(JsonPrimitive(it)) } })
  }

  @Test fun `la negoziazione registrata della R37 resta identica`() {
    assertEquals(R37FullHostReply, AiAssistProtocol.negotiate(R37ClientRequest, files = true, history = true, dictation = true, untrusted = true, imports = true).toString())
    assertEquals(R37HistoryOnlyReply, AiAssistProtocol.negotiate(R37ClientRequest, files = false, history = true, dictation = false, untrusted = false, imports = false).toString())
    assertEquals(
      """{"protocol":4,"capabilities":["assist","assist_stream","assist_files"],"files":{"version":1}}""",
      AiAssistProtocol.negotiate(request(listOf(4, 3), listOf("assist", "assist_stream", "assist_files")), files = true, history = true, dictation = true, untrusted = true, imports = true).toString(),
    )
    assertEquals(
      """{"protocol":3,"capabilities":["assist","assist_stream"]}""",
      AiAssistProtocol.negotiate(request(listOf(3), listOf("assist", "assist_stream")), files = true, history = true, dictation = true, untrusted = true, imports = true).toString(),
    )
    assertEquals(
      """{"protocol":3,"capabilities":["assist","assist_stream"]}""",
      AiAssistProtocol.negotiate(R37ClientRequest, files = false, history = false, dictation = false, untrusted = false, imports = false).toString(),
    )
    assertEquals("""{"error":"no common protocol"}""", AiAssistProtocol.negotiate(request(listOf(9), listOf("assist")), files = true, history = true, dictation = true, untrusted = true, imports = true).toString())
    // Il cliente della R37 legge la risposta registrata: la 5, i file, la dettatura.
    val agreement = AiAssistProtocol.agreement(AiAssistProtocol.parse(R37FullHostReply))!!
    assertEquals(5, agreement.protocol)
    assertTrue(agreement.files && agreement.dictate && agreement.history)
  }

  @Test fun `un cliente della R37 legge i codici nuovi come failed e scarta i bisogni nuovi`() {
    if (onR37) {
      // Sulla R37: le registrazioni sono proprio quelle del codice di allora.
      assertEquals(R37Codes, AiAssistError.Codes)
      val needs = AiAssistProtocol.needsOf(JsonArray((R37Needs + "image_edit").map { JsonPrimitive(it) }))
      assertEquals(R37Needs, needs)
      assertEquals("failed", AiAssistProtocol.errorOf(buildJsonObject { put("error", "result_gone") })!!.code)
    }
    for (code in listOf("result_gone", "no_space", "queue_full")) assertEquals("failed", r37ErrorCode(code))
    assertTrue("i codici della R37 restano", AiAssistError.Codes.containsAll(R37Codes))
    // La frase che la R37 mostra per un codice che non conosce e' quella di sempre: «Aria non è riuscita a rispondere».
    assertEquals("Aria non è riuscita a rispondere", AiAssistError("failed").message("it"))
    assertFalse("un bisogno nuovo non era della R37", "image_edit" in R37Needs)
  }
}

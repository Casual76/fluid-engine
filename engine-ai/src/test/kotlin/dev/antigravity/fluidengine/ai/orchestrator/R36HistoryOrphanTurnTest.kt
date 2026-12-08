package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ToolCall
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R36 · P-30a · La storia corta ([HistoryCompactor.compact], [HistoryCompactor.shortened]) e la storia lunga senza
 * messaggi ([HistoryCompactor.replayOf]) non inventano mai un `Message.User("")` o un `Message.Assistant("")`: un turno
 * orfano (importato con la sola domanda o la sola risposta) torna con la parte che ha. Quando lo scambio ha i suoi
 * [Exchange.messages], la storia corta li legge come fa [HistoryCompactor.replayOf]: la domanda e la risposta che li'
 * ci sono, e il traffico tool dell'ultimo scambio di una conversazione riletta dal disco.
 */
class R36HistoryOrphanTurnTest {

  private fun exchange(question: String, answer: String, at: Long, messages: List<Message> = emptyList(), attachments: List<ContentPart> = emptyList()) =
    Exchange(question, answer, emptyList(), ProviderId.GROQ, at, attachments, messages)

  /** Nessun messaggio vuoto: un utente con almeno un testo non bianco o una parte binaria, un assistente con testo o chiamate. */
  private fun assertNoEmptyMessage(messages: List<Message>) {
    messages.forEach { message ->
      when (message) {
        is Message.User -> assertTrue("utente vuoto in $messages", message.text.isNotBlank() || message.hasBinaryParts)
        is Message.Assistant -> assertTrue("assistente vuoto in $messages", !message.text.isNullOrBlank() || message.toolCalls.isNotEmpty())
        else -> Unit
      }
    }
  }

  private fun orphans(): Conversation = Conversation(1L, 0L).apply {
    exchanges += exchange("", "Risposta arrivata senza domanda", 1L)
    exchanges += exchange("Domanda rimasta senza risposta", "", 2L)
    exchanges += exchange("Che tempo fa?", "Sereno.", 3L)
  }

  @Test fun `compact non inventa una domanda o una risposta vuota per i turni orfani`() {
    val history = HistoryCompactor.compact(orphans(), budgetTokens = 60_000)
    assertNoEmptyMessage(history)
    assertEquals(
      listOf("Risposta arrivata senza domanda", "Domanda rimasta senza risposta", "Che tempo fa?", "Sereno."),
      history.map { (it as? Message.User)?.text ?: (it as Message.Assistant).text },
    )
    assertTrue(history[0] is Message.Assistant)
    assertTrue(history[1] is Message.User)
  }

  @Test fun `shortened non inventa una domanda o una risposta vuota per i turni orfani`() {
    val history = HistoryCompactor.shortened(orphans(), budgetTokens = 60_000)
    assertNoEmptyMessage(history)
    assertEquals(4, history.size)
    // Un turno orfano l'ultimo: resta la sola domanda.
    val last = Conversation(1L, 0L).apply { exchanges += exchange("Solo la domanda", "", 1L) }
    assertEquals(listOf<Message>(Message.User("Solo la domanda")), HistoryCompactor.shortened(last, budgetTokens = 60_000))
    assertEquals(listOf<Message>(Message.User("Solo la domanda")), HistoryCompactor.compact(last, budgetTokens = 60_000))
  }

  @Test fun `replayOf senza messaggi non inventa messaggi vuoti`() {
    assertEquals(listOf<Message>(Message.Assistant(text = "Solo la risposta")), HistoryCompactor.replayOf(exchange("", "Solo la risposta", 1L), last = false))
    assertEquals(listOf<Message>(Message.User("Solo la domanda")), HistoryCompactor.replayOf(exchange("Solo la domanda", " ", 1L), last = true))
    // Un allegato senza testo: l'ultimo scambio lo ripropone senza una parte di testo vuota.
    val image = ContentPart.Image(byteArrayOf(1, 2), "image/png")
    val photo = HistoryCompactor.replayOf(exchange("", "Una foto.", 1L, attachments = listOf(image)), last = true)
    assertEquals(listOf<ContentPart>(image), (photo[0] as Message.User).parts)
    assertNoEmptyMessage(HistoryCompactor.compact(Conversation(1L, 0L).apply { exchanges += exchange("", "Una foto.", 1L, attachments = listOf(image)) }, 60_000))
    assertFalse(
      HistoryCompactor.compact(Conversation(1L, 0L).apply { exchanges += exchange("", "Una foto.", 1L, attachments = listOf(image)) }, 60_000)
        .any { it is Message.User && it.parts.any { part -> part is ContentPart.Text && part.text.isEmpty() } },
    )
  }

  /** Uno scambio com'e' partito: la domanda col contesto, una chiamata, il suo risultato, la risposta coi marcatori. */
  private fun sent(question: String, answer: String, callId: String): List<Message> = listOf(
    Message.User("Contesto: pagina del meteo\n$question"),
    Message.Assistant(null, listOf(ToolCall(callId, "adesso", JsonObject(emptyMap())))),
    Message.ToolResult(callId, "adesso", "temperatura: 21 °C"),
    Message.Assistant(text = answer),
  )

  @Test fun `con i messaggi la storia corta prende da li' la domanda e la risposta che mancano`() {
    val conversation = Conversation(1L, 0L).apply {
      // Una domanda col solo allegato e una risposta fatta solo di chip: i campi sono vuoti, i messaggi no.
      exchanges += exchange("", "", 1L, messages = sent("", "[[chip:apri]]", "c1"))
      exchanges += exchange("E domani?", "Pioggia.", 2L, messages = sent("E domani?", "Pioggia.", "c2"))
    }
    for (history in listOf(HistoryCompactor.compact(conversation, 60_000), HistoryCompactor.shortened(conversation, 60_000))) {
      assertNoEmptyMessage(history)
      assertEquals("Contesto: pagina del meteo", (history[0] as Message.User).text.trim())
      assertEquals("[[chip:apri]]", (history[1] as Message.Assistant).text)
      // Le domande che ci sono restano quelle nude, come prima.
      assertTrue(history.any { it is Message.User && it.text == "E domani?" })
    }
    // shortened resta senza traffico tool.
    assertTrue(HistoryCompactor.shortened(conversation, 60_000).none { it is Message.ToolResult })
  }

  @Test fun `una conversazione riletta dal disco ritrova nei messaggi il traffico tool dell'ultimo scambio`() {
    val conversation = Conversation(1L, 0L).apply {
      exchanges += exchange("Che tempo fa?", "Sereno.", 1L, messages = sent("Che tempo fa?", "Sereno.", "c1"))
      exchanges += exchange("E adesso?", "21 gradi.", 2L, messages = sent("E adesso?", "21 gradi.", "c2"))
      // Riletta dal disco: lastToolRound e' solo in memoria, quindi vuoto.
    }
    val history = HistoryCompactor.compact(conversation, 60_000)
    assertNoEmptyMessage(history)
    assertEquals(
      listOf("User", "Assistant", "User", "Assistant", "ToolResult", "Assistant"),
      history.map { it.javaClass.simpleName },
    )
    assertEquals("c2", (history[4] as Message.ToolResult).callId)
    assertEquals("c2", (history[3] as Message.Assistant).toolCalls.single().id)
    assertEquals("21 gradi.", (history[5] as Message.Assistant).text)
    // Senza il traffico tool (il TrimAndRetry di prima) restano le coppie.
    assertTrue(HistoryCompactor.compact(conversation, 60_000, includeToolRound = false).none { it is Message.ToolResult })
    // Il tetto dei risultati vale anche per quelli presi dai messaggi.
    val long = Conversation(1L, 0L).apply {
      exchanges += exchange("Q", "A", 1L, messages = listOf(
        Message.User("Q"),
        Message.Assistant(null, listOf(ToolCall("c", "leggi", JsonObject(emptyMap())))),
        Message.ToolResult("c", "leggi", "x".repeat(5_000)),
        Message.Assistant(text = "A"),
      ))
    }
    val limited = HistoryCompactor.compact(long, 60_000, toolResultChars = 300).filterIsInstance<Message.ToolResult>().single()
    assertTrue(limited.content.length < 5_000)
  }
}

package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportProtocol.Chunk
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportProtocol.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R37 · punto 4 della review R36 · la posta delle importazioni ([AiAssistImportInbox]) non tiene per sempre un filo
 * lasciato a meta'.
 *
 * Il posto di un filo a blocchi nella casella ha gia' la sua scadenza: `KeepMillis`, 10 minuti dall'ultimo blocco
 * accolto, e `stage` butta i fili scaduti prima di ogni blocco. Qui lo si prova (prima non lo provava nessuno): un filo
 * interrotto scade e non entra mai a meta', il suo posto e il suo peso tornano liberi, e un filo che va avanti non scade.
 * Sono prove di guardia: il codice di `stage` non e' cambiato.
 */
class R37ImportInboxTtlTest {

  private val app = "dev.pampa.prova"
  private val tenMinutes = 10 * 60 * 1000L

  private var now = 0L
  private val inbox = AiAssistImportInbox { now }
  private val store = InMemoryAiAssistChatImporter()

  private fun thread(id: String, turns: Int = 22, content: String = "a".repeat(12_000)) =
    AiAssistImportThread(id, "Titolo", 1, 3, List(turns) { index ->
      val role = if (index % 2 == 0) AiAssistImportRole.User else AiAssistImportRole.Assistant
      AiAssistImportTurn(role, "$index $content", index.toLong(), requestId = "r-$index", outcome = "ok")
    })

  private fun parts(id: String): List<Chunk> = AiAssistImportProtocol.plan(thread(id))!!.also { assertTrue(it.size >= 3) }

  private fun send(chunk: Chunk) = inbox.receive(app, chunk, store)

  private fun statusOf(chunk: Chunk, reply: kotlinx.serialization.json.JsonObject) = AiAssistImportProtocol.statusOf(reply, chunk)

  @Test fun `un filo interrotto scade dopo 10 minuti e il blocco dopo non entra a meta'`() {
    val chunks = parts("uno")
    assertEquals(Status.Pending, statusOf(chunks[0], send(chunks[0])))
    now += tenMinutes - 1
    assertEquals("a 9 min 59 s il filo c'e' ancora", Status.Pending, statusOf(chunks[1], send(chunks[1])))
    now += tenMinutes
    val late = send(chunks[2])
    assertEquals("scaduto: manca il pezzo di prima", Status.Incomplete, statusOf(chunks[2], late))
    assertEquals("missing_chunk", AiAssistImportProtocol.failureOf(late)?.reason)
    assertNull("niente e' entrato nell'archivio", store.get(app, "uno"))
    // Il cliente riparte da capo e il filo entra intero.
    for (chunk in chunks.dropLast(1)) assertEquals(Status.Pending, statusOf(chunk, send(chunk)))
    assertEquals(Status.Imported, statusOf(chunks.last(), send(chunks.last())))
    assertNotNull(store.get(app, "uno"))
  }

  @Test fun `un filo che va avanti non scade, la scadenza si conta dall'ultimo blocco`() {
    val chunks = parts("due")
    for (chunk in chunks.dropLast(1)) {
      assertEquals(Status.Pending, statusOf(chunk, send(chunk)))
      now += tenMinutes - 1
    }
    assertEquals(Status.Imported, statusOf(chunks.last(), send(chunks.last())))
    assertNotNull(store.get(app, "due"))
  }

  @Test fun `i fili lasciati a meta' liberano i posti e il peso alla scadenza`() {
    // 16 fili aperti (il tetto), ognuno con il solo primo blocco: il 17° trova la casella occupata.
    val open = (1..16).map { parts("aperto-$it").first() }
    for (chunk in open) assertEquals(Status.Pending, statusOf(chunk, send(chunk)))
    val seventeenth = parts("diciassette").first()
    assertEquals(AiAssistError.Busy, AiAssistImportProtocol.failureOf(send(seventeenth))?.code)
    // Passati i 10 minuti dall'ultimo blocco, i 16 fili scadono tutti e il 17° entra.
    now += tenMinutes
    assertEquals(Status.Pending, statusOf(seventeenth, send(seventeenth)))
  }
}

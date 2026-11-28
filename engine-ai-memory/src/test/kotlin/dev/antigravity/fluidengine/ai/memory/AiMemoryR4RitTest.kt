package dev.antigravity.fluidengine.ai.memory

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R4, Muse W2 8: la manutenzione della memoria non la chiamava nessuno. Un ricordo scaduto restava per sempre nella
 * pagina e una domanda «Vuoi che ricordi…?» si poteva accettare mesi dopo. La scheda promette 7 e 14 giorni.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AiMemoryR4RitTest {
  private val config = AiMemoryConfig(zone = MemoryTestTime.Zone)
  private val clock = TestClock()

  /** Un fatto che non ha chiesto la persona: di serie diventa una domanda. */
  private suspend fun AiMemoryBook.ask(text: String, key: String): String {
    val outcome = remember(AiMemoryProposal(text, key, listOf("casa")), AiMemorySource.chat(1))
    assertEquals(AiMemoryProposalResult.OutcomePending, outcome.result)
    return outcome.notice!!.id
  }

  @Test fun `alla riapertura gli scaduti da piu' di 7 giorni e le domande di piu' di 14 se ne vanno`() = runBlocking {
    val store = AiMemoryStore.inMemory()
    val book = AiMemoryBook.open(store, config, clock)
    book.remember(
      AiMemoryProposal("ha la verifica di matematica venerdì", "scuola.verifica", listOf("verifica"),
        expiresAtMillis = clock.now + MemoryTestTime.Day),
      AiMemorySource.Manual,
    )
    book.remember(AiMemoryProposal("si chiama Giulia", "nome", listOf("nome")), AiMemorySource.Manual)
    book.ask("abita a Firenze", "casa.citta")
    book.close()
    clock.advance(20 * MemoryTestTime.Day)

    val again = AiMemoryBook.open(store, config, clock)

    assertEquals(listOf("si chiama Giulia"), again.memories.value.map { it.text })
    assertTrue("la domanda di 20 giorni fa aspetta ancora", again.pending.value.isEmpty())
    // E sono andati via anche dal disco, non solo da cio' che si vede.
    val disk = MemoryCodec.decode(store.read()!!)
    assertEquals(listOf("si chiama Giulia"), disk.memories.map { it.text })
    assertTrue(disk.pending.isEmpty())
  }

  @Test fun `una domanda di piu' di 14 giorni non si accetta piu'`() = runBlocking {
    val book = AiMemoryBook.open(AiMemoryStore.inMemory(), config, clock)
    val old = book.ask("abita a Firenze", "casa.citta")
    clock.advance(14 * MemoryTestTime.Day + 1)

    val result = book.answer(old, accept = true)

    assertEquals(AiMemoryProposalResult.OutcomeNotFound, result.result)
    assertTrue("il fatto di una domanda scaduta e' entrato", book.memories.value.isEmpty())
    assertTrue(book.pending.value.isEmpty())
    assertTrue("la card offre ancora Ricorda", book.notices.value.single { it.id == old }.stale)
  }

  @Test fun `l'ultimo giorno la domanda vale ancora, e un No vale sempre`() = runBlocking {
    val book = AiMemoryBook.open(AiMemoryStore.inMemory(), config, clock)
    val last = book.ask("abita a Firenze", "casa.citta")
    val declined = book.ask("è vegetariana", "cibo.dieta")
    clock.advance(14 * MemoryTestTime.Day)
    assertEquals(AiMemoryProposalResult.OutcomeRemembered, book.answer(last, accept = true).result)
    clock.advance(MemoryTestTime.Day)
    // «No, e non chiedere più» dopo la scadenza: e' una scelta della persona, e resta.
    assertEquals(AiMemoryProposalResult.OutcomeDeclined, book.answer(declined, accept = false, exclude = true).result)
    assertEquals(listOf("cibo.dieta"), book.exclusions.value.map { it.key })
  }

  @Test fun `se il disco rifiuta la pulizia la memoria si apre lo stesso`() = runBlocking {
    val inner = AiMemoryStore.inMemory()
    var refuse = false
    val store = object : AiMemoryStore {
      override suspend fun read(): ByteArray? = inner.read()
      override suspend fun write(bytes: ByteArray) {
        if (refuse) throw IOException("disco pieno")
        inner.write(bytes)
      }
      override suspend fun delete() = inner.delete()
    }
    val book = AiMemoryBook.open(store, config, clock)
    book.ask("abita a Firenze", "casa.citta")
    book.close()
    clock.advance(20 * MemoryTestTime.Day)
    refuse = true

    val again = AiMemoryBook.open(store, config, clock)

    // Non si e' potuta scrivere: resta com'era sul disco, e non si puo' comunque accettare.
    val id = again.pending.value.single().id
    refuse = false
    assertEquals(AiMemoryProposalResult.OutcomeNotFound, again.answer(id, accept = true).result)
    assertTrue(again.memories.value.isEmpty())
  }
}

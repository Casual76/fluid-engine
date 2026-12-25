package dev.antigravity.fluidengine.ai.memory

import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult.Companion.OutcomeDuplicate
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult.Companion.OutcomePending
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult.Companion.OutcomeRemembered
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult.Companion.OutcomeUpdated
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R39.5 · E-316 e E-317 (PampAI U5 e U4): una proposta automatica non cambia mai scadenza, chiave o testo di un ricordo
 * scritto o confermato a mano, al piu' chiede; e un Ricorda vale solo per il ricordo che la domanda mostrava. Tutti i dati
 * sono inventati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AiMemoryByHandTest {
  private val clock = TestClock()
  private val store = AiMemoryStore.inMemory()
  private val chat = AiMemorySource.chat(1L)
  private val exam = "ha la verifica di matematica venerdì 27 novembre"

  private fun book(autoSave: Boolean) = runBlocking {
    AiMemoryBook.open(store, AiMemoryConfig(zone = MemoryTestTime.Zone, autoSave = autoSave), clock)
  }

  private fun extractor() = AiMemoryExtractor(FakeMemoryModel.scripted(), "piccolo", zone = MemoryTestTime.Zone)

  /** La frase da cui l'estrattore finto propone [exam] con una scadenza. */
  private val said = "Venerdì ho la verifica di matematica, aiutami a ripassare"

  private fun staysForGood(autoSave: Boolean, prepare: suspend (AiMemoryBook) -> Unit) = runBlocking {
    val b = book(autoSave)
    prepare(b)
    assertTrue(b.afterTurn(turn(said), extractor()).notices.isEmpty())
    val m = b.memories.value.single()
    assertNull("nessuno ha chiesto una scadenza", m.expiresAtMillis)
    assertNull("ne' una chiave", m.key)
    clock.advance(60 * MemoryTestTime.Day)
    assertEquals(listOf(exam), book(autoSave).memories.value.map { it.text })
  }

  @Test fun `E-316 - di serie un ricordo scritto a mano non prende una scadenza`() = staysForGood(autoSave = false) {
    it.remember(AiMemoryProposal(exam), AiMemorySource.Manual)
  }

  @Test fun `E-316 - nemmeno con Ricorda da solo`() = staysForGood(autoSave = true) {
    it.remember(AiMemoryProposal(exam), AiMemorySource.Manual)
  }

  @Test fun `E-316 - nemmeno uno confermato con Ricorda`() = staysForGood(autoSave = false) {
    val ask = it.remember(AiMemoryProposal(exam), chat)
    assertEquals(OutcomeRemembered, it.answer(ask.notice!!.id, accept = true).result)
  }

  @Test fun `E-316 - nemmeno uno imparato da solo e poi fissato`() = staysForGood(autoSave = true) {
    val m = it.remember(AiMemoryProposal(exam), chat).memory!!
    it.setPinned(m.id, true)
  }

  @Test fun `E-316 - la scadenza scelta a mano non si allunga e non si accorcia`() = runBlocking {
    for (auto in listOf(false, true)) {
      val b = AiMemoryBook.open(AiMemoryStore.inMemory(), AiMemoryConfig(zone = MemoryTestTime.Zone, autoSave = auto), clock)
      val chosen = clock.now + 5 * MemoryTestTime.Day
      b.remember(AiMemoryProposal(exam, expiresAtMillis = chosen), AiMemorySource.Manual)
      for (other in listOf(1, 40)) {
        val out = b.remember(AiMemoryProposal(exam, "scuola.verifica", expiresAtMillis = clock.now + other * MemoryTestTime.Day), chat)
        assertEquals(OutcomeDuplicate, out.result)
        assertEquals(chosen, b.memories.value.single().expiresAtMillis)
        assertNull(b.memories.value.single().key)
      }
    }
  }

  @Test fun `E-316 - imparato da solo, la scadenza si allunga ma non nasce e non si accorcia`() = runBlocking {
    val b = book(autoSave = true)
    val day = MemoryTestTime.Day
    b.remember(AiMemoryProposal(exam, expiresAtMillis = clock.now + 3 * day), chat)
    b.remember(AiMemoryProposal(exam, expiresAtMillis = clock.now + day), chat)
    assertEquals(clock.now + 3 * day, b.memories.value.single().expiresAtMillis)
    b.remember(AiMemoryProposal(exam, expiresAtMillis = clock.now + 9 * day), chat)
    assertEquals(clock.now + 9 * day, b.memories.value.single().expiresAtMillis)
    b.remember(AiMemoryProposal("suona il piano"), chat)
    b.remember(AiMemoryProposal("suona il piano", expiresAtMillis = clock.now + day), chat)
    assertNull(b.memories.value.single { it.text == "suona il piano" }.expiresAtMillis)
  }

  @Test fun `E-316 - se lo chiede l'utente la scadenza cambia`() = runBlocking {
    val b = book(autoSave = false)
    b.remember(AiMemoryProposal(exam), AiMemorySource.Manual)
    val until = clock.now + MemoryTestTime.Day
    b.remember(AiMemoryProposal(exam, expiresAtMillis = until), chat, confirmed = true)
    assertEquals(until, b.memories.value.single().expiresAtMillis)
  }

  @Test fun `E-316 - al posto di un ricordo scritto a mano si chiede, anche con Ricorda da solo`() = runBlocking {
    val b = book(autoSave = true)
    b.remember(AiMemoryProposal("abita a Roma solo il lunedì", "casa.citta"), AiMemorySource.Manual)
    clock.advance(MemoryTestTime.Day)
    val out = b.remember(AiMemoryProposal("abita a Torino", "casa.citta"), chat)
    assertEquals(OutcomePending, out.result)
    assertEquals("abita a Roma solo il lunedì", out.notice!!.previousText)
    assertEquals(listOf("abita a Roma solo il lunedì"), b.memories.value.map { it.text })
    assertEquals(OutcomeDuplicate, b.remember(AiMemoryProposal("abita a Torino", "casa.citta"), chat).result)
    assertEquals(OutcomeUpdated, b.answer(out.notice!!.id, accept = true).result)
    assertEquals(listOf("abita a Torino"), b.memories.value.map { it.text })
  }

  /** «Ricordati che…», un Ricorda, una scadenza scelta: per la persona sono suoi quanto uno scritto a mano. */
  @Test fun `E-316 - un ricordo chiesto o confermato dall'utente lo cambia solo lui, anche con Ricorda da solo`() = runBlocking {
    val rome = AiMemoryProposal("abita a Roma", "casa.citta")
    val config = AiMemoryConfig(zone = MemoryTestTime.Zone, autoSave = true)
    val ways = listOf<suspend (AiMemoryBook) -> Unit>(
      { it.remember(rome, chat, confirmed = true) },
      {
        it.setAutoSave(false)
        it.answer(it.remember(rome, chat).notice!!.id, accept = true)
        it.setAutoSave(true)
      },
      { it.setExpiry(it.remember(rome, chat).memory!!.id, clock.now + 30 * MemoryTestTime.Day) },
    )
    for ((n, way) in ways.withIndex()) {
      val file = AiMemoryStore.inMemory()
      way(AiMemoryBook.open(file, config, clock))
      val b = AiMemoryBook.open(file, config, clock) // anche dopo un riavvio
      val until = b.memories.value.single().expiresAtMillis
      clock.advance(MemoryTestTime.Day)
      val again = b.remember(AiMemoryProposal("abita a Roma", topics = listOf("treno"), expiresAtMillis = clock.now + 60 * MemoryTestTime.Day), chat)
      assertEquals("$n", OutcomeDuplicate, again.result)
      assertEquals("$n: la scadenza resta la sua", until, b.memories.value.single().expiresAtMillis)
      assertTrue("$n: le parole pure", b.memories.value.single().topics.isEmpty())
      val out = b.remember(AiMemoryProposal("abita a Torino", "casa.citta"), chat)
      assertEquals("$n: al suo posto si chiede", OutcomePending, out.result)
      assertEquals("abita a Roma", out.notice!!.previousText)
      assertEquals(listOf("abita a Roma"), b.memories.value.map { it.text })
    }
  }

  @Test fun `E-317 - il secondo Ricorda vale, anche al posto di un ricordo piu' recente`() = runBlocking {
    val b = book(autoSave = false)
    val ask = b.remember(AiMemoryProposal("abita a Torino", "casa.citta", observedAtMillis = clock.now), chat).notice!!
    clock.advance(MemoryTestTime.Hour)
    b.remember(AiMemoryProposal("abita a Lecce", "casa.citta"), AiMemorySource.Manual)
    assertEquals(OutcomePending, b.answer(ask.id, accept = true).result)
    assertEquals("abita a Lecce", b.pending.value.single().previousText)
    // Ha letto «al posto di: abita a Lecce», e tocca di nuovo Ricorda.
    val second = b.answer(ask.id, accept = true)
    assertEquals(OutcomeUpdated, second.result)
    assertEquals(listOf("abita a Torino"), b.memories.value.map { it.text })
    assertTrue("e si puo' annullare", b.undo(second.notice!!.id))
    assertEquals(listOf("abita a Lecce"), b.memories.value.map { it.text })
  }

  @Test fun `E-317 - un Ricorda non fa nascere due ricordi con la stessa chiave`() = runBlocking {
    val b = book(autoSave = false)
    val ask = b.remember(AiMemoryProposal("abita a Torino", "casa.citta"), chat).notice!!
    b.remember(AiMemoryProposal("abita a Torino"), AiMemorySource.Manual)
    b.remember(AiMemoryProposal("abita a Lecce", "casa.citta"), AiMemorySource.Manual)
    b.answer(ask.id, accept = true)
    assertEquals(listOf("abita a Lecce"), b.memories.value.filter { it.key == "casa.citta" }.map { it.text })
    assertEquals(setOf("abita a Torino", "abita a Lecce"), b.memories.value.map { it.text }.toSet())
  }

  @Test fun `E-317 - un Ricorda non sostituisce una correzione che la domanda non mostrava`() = runBlocking {
    val b = book(autoSave = false)
    val rome = b.remember(AiMemoryProposal("abita a Roma", "casa.citta"), AiMemorySource.Manual).memory!!
    clock.advance(MemoryTestTime.Hour)
    val ask = b.remember(AiMemoryProposal("abita a Torino", "casa.citta"), chat).notice!!
    assertEquals("abita a Roma", ask.previousText)
    clock.advance(MemoryTestTime.Hour)
    b.correct(rome.id, "abita a Roma solo il lunedì")

    // Il si' valeva per «abita a Roma»: la domanda resta, e ora dice cosa sostituirebbe davvero.
    val first = b.answer(ask.id, accept = true)
    assertEquals(OutcomePending, first.result)
    assertEquals("abita a Roma solo il lunedì", first.notice!!.previousText)
    assertEquals(ask.id, first.notice!!.id)
    assertEquals(listOf("abita a Roma solo il lunedì"), b.memories.value.map { it.text })
    assertEquals("abita a Roma solo il lunedì", b.pending.value.single().previousText)
    // Dopo un riavvio la domanda e' ancora quella nuova, e adesso il si' vale.
    val again = book(autoSave = false)
    assertEquals(OutcomeUpdated, again.answer(ask.id, accept = true).result)
    assertEquals("abita a Roma solo il lunedì", again.memories.value.single().previousText)
  }

  @Test fun `E-317 - un ricordo nato dopo la domanda non si sostituisce al buio`() = runBlocking {
    val b = book(autoSave = false)
    val ask = b.remember(AiMemoryProposal("abita a Torino", "casa.citta"), chat).notice!!
    assertNull(ask.previousText)
    b.remember(AiMemoryProposal("abita a Lecce", "casa.citta", observedAtMillis = clock.now - MemoryTestTime.Hour), AiMemorySource.Manual)
    assertEquals(OutcomePending, b.answer(ask.id, accept = true).result)
    assertEquals(listOf("abita a Lecce"), b.memories.value.map { it.text })
  }

  @Test fun `E-317 - se quello di prima non c'e' piu' il si' vale`() = runBlocking {
    val b = book(autoSave = false)
    val rome = b.remember(AiMemoryProposal("abita a Roma", "casa.citta"), AiMemorySource.Manual).memory!!
    clock.advance(MemoryTestTime.Hour)
    val ask = b.remember(AiMemoryProposal("abita a Torino", "casa.citta"), chat).notice!!
    b.forget(rome.id)
    assertEquals(OutcomeRemembered, b.answer(ask.id, accept = true).result)
  }

  @Test fun `E-316 - il testo scritto intanto a mano non prende la scadenza della domanda`() = runBlocking {
    val b = book(autoSave = false)
    val ask = b.afterTurn(turn(said), extractor()).notices.single()
    b.remember(AiMemoryProposal(exam), AiMemorySource.Manual)
    assertEquals(OutcomeDuplicate, b.answer(ask.id, accept = true).result)
    assertNull(b.memories.value.single().expiresAtMillis)
    assertTrue(b.pending.value.isEmpty())
  }
}

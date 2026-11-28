package dev.antigravity.fluidengine.ai.memory

import dev.antigravity.fluidengine.ai.testing.CredentialR4Samples
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AiMemoryR4Test {
  private val jwt = "eyJ${""}hbGciOiJIUzI1NiJ9.eyJzdWIiOiJ6cTh4In0.Qm9Xp2Lk7Rt4Vz1N"
  private val isolatedJwt = Regex("(?<![A-Za-z0-9_-])" + Regex.escape(jwt) + "(?![A-Za-z0-9_-])")
  private val fact = "il suo accesso di prova usa $jwt"
  private val config = AiMemoryConfig(zone = MemoryTestTime.Zone)

  @Test fun extractorRejectsJwt() = runBlocking {
    val model = FakeMemoryModel { FakeMemoryModel.facts(FakeMemoryModel.fact(fact, "lavoro.accesso", listOf("accesso"))) }
    val extraction = AiMemoryExtractor(model, "llama-3.1-8b-instant", zone = MemoryTestTime.Zone)
      .extract(turn("Ricordati che il mio accesso di prova usa $jwt"))
    assertTrue(extraction.called)
    assertFalse("il JWT compare fra le proposte", extraction.proposals.any { isolatedJwt.containsMatchIn(it.text) })
    assertEquals(1, extraction.discarded)
  }

  @Test fun explicitMemoryRejectsJwt() = runBlocking {
    val book = AiMemoryBook.open(AiMemoryStore.inMemory(), config, TestClock())
    val result = book.remember(AiMemoryProposal(fact), AiMemorySource.Manual)
    assertFalse("il JWT compare fra i ricordi", book.memories.value.any { isolatedJwt.containsMatchIn(it.text) })
    assertEquals(AiMemoryProposalResult.OutcomeRefused, result.result)
  }

  @Test fun promptExcludesAnAlreadyStoredJwt() = runBlocking {
    val store = AiMemoryStore.inMemory()
    val legacy = AiMemory("prima", fact, source = AiMemorySource.Manual, createdAtMillis = MemoryTestTime.Now, pinned = true)
    val harmless = legacy.copy(id = "secondo", text = "si chiama Giulia")
    store.write(MemoryCodec.encode(MemoryState(memories = listOf(legacy, harmless))))
    val book = AiMemoryBook.open(store, config, TestClock())

    val prompt = book.prompt("Ciao").text
    assertTrue(Regex("""(?<![\p{L}\p{N}])Giulia(?![\p{L}\p{N}])""").containsMatchIn(prompt))
    assertFalse("il JWT salvato compare nel prompt", isolatedJwt.containsMatchIn(prompt))
  }

  @Test fun aPreviouslyPendingJwtCannotBeAccepted() = runBlocking {
    val store = AiMemoryStore.inMemory()
    val pending = PendingEntry("vecchia-proposta", AiMemoryProposal(fact), AiMemorySource.chat(1),
      automatic = true, atMillis = MemoryTestTime.Now, replacing = null)
    store.write(MemoryCodec.encode(MemoryState(pending = listOf(pending))))
    val book = AiMemoryBook.open(store, config, TestClock())

    val result = book.answer(pending.noticeId, accept = true)
    assertFalse("la vecchia proposta ha salvato il JWT", book.memories.value.any { isolatedJwt.containsMatchIn(it.text) })
    assertEquals(AiMemoryProposalResult.OutcomeRefused, result.result)
  }

  @Test fun relevantMemoriesExcludeAnAlreadyStoredJwt() = runBlocking {
    val store = AiMemoryStore.inMemory()
    val legacy = AiMemory("prima", fact, source = AiMemorySource.Manual, createdAtMillis = MemoryTestTime.Now,
      topics = listOf("accesso"))
    val harmless = legacy.copy(id = "secondo", text = "l'accesso alla biblioteca e' consentito")
    store.write(MemoryCodec.encode(MemoryState(memories = listOf(legacy, harmless))))
    val book = AiMemoryBook.open(store, config, TestClock())

    val relevant = book.relevant("accesso")
    assertTrue(relevant.any { it.memory.id == harmless.id })
    assertFalse("il JWT salvato compare fra i fatti per l'estrattore", relevant.any { isolatedJwt.containsMatchIn(it.memory.text) })
  }

  @Test fun sharedCredentialsNeverBecomeMemories() = runBlocking {
    val accepted = CredentialR4Samples.secrets.filter { sample ->
      val book = AiMemoryBook.open(AiMemoryStore.inMemory(), config, TestClock())
      try {
        val outcome = book.remember(AiMemoryProposal(sample.text), AiMemorySource.Manual)
        outcome.result != AiMemoryProposalResult.OutcomeRefused || book.memories.value.any { sample.leaksIn(it.text) }
      } finally {
        book.close()
      }
    }.map { it.label }
    assertEquals("credenziali accettate dalla memoria", emptyList<String>(), accepted)
  }

  @Test fun sharedCredentialsAlreadyOnDiskStayOutOfThePrompt() = runBlocking {
    val leaked = CredentialR4Samples.secrets.filter { sample ->
      val store = AiMemoryStore.inMemory()
      val memory = AiMemory("prima", sample.text, source = AiMemorySource.Manual, createdAtMillis = MemoryTestTime.Now, pinned = true)
      store.write(MemoryCodec.encode(MemoryState(memories = listOf(memory))))
      val book = AiMemoryBook.open(store, config, TestClock())
      try {
        sample.leaksIn(book.prompt("Ciao").text)
      } finally {
        book.close()
      }
    }.map { it.label }
    assertEquals("credenziali salvate arrivate al prompt", emptyList<String>(), leaked)
  }

  @Test fun ordinaryTextAndShortCodesAreNotSecrets() {
    assertEquals(emptyList<String>(), CredentialR4Samples.ordinary.filter(AiMemoryPolicy::looksSecret))
  }

  @Test fun ordinaryProjectNamesCanBeRememberedAndStayInThePrompt() = runBlocking {
    val project = "task-manager-android-app"
    val fact = "Il suo progetto si chiama $project"
    val isolatedName = Regex("(?<![A-Za-z0-9_-])" + Regex.escape(project) + "(?![A-Za-z0-9_-])")
    val store = AiMemoryStore.inMemory()
    val old = AiMemory("prima", fact, source = AiMemorySource.Manual, createdAtMillis = MemoryTestTime.Now, pinned = true)
    store.write(MemoryCodec.encode(MemoryState(memories = listOf(old))))
    val book = AiMemoryBook.open(store, config, TestClock())
    try {
      val new = book.remember(AiMemoryProposal("Studia risk-management-framework"), AiMemorySource.Manual)
      assertTrue("il nome di un progetto salvato entra nel prompt", isolatedName.containsMatchIn(book.prompt("Ciao").text))
      assertTrue("il nuovo ricordo viene salvato", book.memories.value.any { it.id == new.memory?.id })
    } finally {
      book.close()
    }
  }
}

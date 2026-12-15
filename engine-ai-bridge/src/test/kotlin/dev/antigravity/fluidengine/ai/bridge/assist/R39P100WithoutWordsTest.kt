package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class R39P100WithoutWordsTest {
  private fun words() = AiAssistPiece("uno", listOf(AiAssistTimedSegment(0, 900, "uno",
    listOf(AiAssistTimedWord("uno", 100, 800)))), timing = "word")

  @Test fun alternativaConParoleSenzaTempiAncheDopoIlRiavvio() = verificaRipiego(false)

  @Test fun preferenzaAutomaticaSenzaTempi() = verificaRipiego(true)

  private fun verificaRipiego(automatic: Boolean) = runTest {
    scenario {
      services = listOf(paid, free)
      start(if (automatic) request.copy(onWordsQuota = "continue_without_words") else request)
      answer = { throw AiAssistCloudFailure.refused(429, now + 900_000) }
      steps(2)
      if (!automatic) {
        val pause = state()
        assertEquals("words_quota", pause.reason)
        restart(true)
        client.resumeTranscription(First, words = "continue_without_words", decisionId = pause.decisionId)
      }
      assertEquals("queued", state().state)
      restart(true)
      answer = { words() }
      worker.runWorker()
      assertEquals(listOf(free, free), calls.drop(1).map { it.service })
      assertTrue(calls.drop(1).all { it.request.timestamps == "segment" })
      val result = read(state())
      assertEquals("segment", result.timing)
      assertEquals(listOf("uno", "uno"), result.segments.map { it.text })
      assertTrue(result.segments.all { it.words.isEmpty() })
    }
  }

  @Test fun alternativaCambiataRichiedeUnaNuovaScelta() = runTest {
    scenario {
      services = listOf(paid, free)
      start()
      answer = { throw AiAssistCloudFailure.refused(429, now + 900_000) }
      steps(2)
      val decision = state().decisionId
      services = listOf(paid, free.copy(keyRevision = 2))
      client.resumeTranscription(First, words = "continue_without_words", decisionId = decision)
      assertEquals("words_quota", state().reason)
      assertNotEquals(decision, state().decisionId)
      assertEquals(1, calls.size)
    }
  }

  @Test fun senzaNessunServizioLiberoSiAspettaDavvero() = runTest {
    scenario {
      start()
      answer = { throw AiAssistCloudFailure.refused(429, now + 900_000) }
      steps(2)
      client.resumeTranscription(First, words = "continue_without_words", decisionId = state().decisionId)
      steps()
      assertEquals("waiting_quota", state().reason)
      assertEquals(now + 900_000, state().eligibleAt)
      assertEquals(1, calls.size)
    }
  }

  @Test fun ancheUnaChiaveCambiataDopoLaRispostaFermaLInvio() = runTest {
    scenario {
      services = listOf(paid, free)
      start()
      answer = { throw AiAssistCloudFailure.refused(429, now + 900_000) }
      steps(2)
      val decision = state().decisionId
      client.resumeTranscription(First, words = "continue_without_words", decisionId = decision)
      services = listOf(paid, free.copy(keyRevision = 2))
      restart(true)
      steps()
      assertEquals("words_quota", state().reason)
      assertNotEquals(decision, state().decisionId)
      assertEquals(1, calls.size)
    }
  }

  @Test fun altroServizioConservaITempiDelleParole() = runTest {
    scenario {
      services = listOf(paid, free)
      start()
      answer = { throw AiAssistCloudFailure.refused(429, now + 900_000) }
      steps(2)
      client.resumeTranscription(First, words = "other_service", decisionId = state().decisionId)
      answer = { words() }
      worker.runWorker()
      val result = read(state())
      assertEquals("word", result.timing)
      assertEquals(2, result.segments.sumOf { it.words.size })
    }
  }

  @Test fun secondaQuotaConservaLaSceltaAllaRipresa() = runTest {
    scenario {
      services = listOf(paid, free)
      start()
      answer = { throw AiAssistCloudFailure.refused(429, now + 900_000) }
      steps(2)
      client.resumeTranscription(First, words = "continue_without_words", decisionId = state().decisionId)
      answer = { throw AiAssistCloudFailure.refused(429, now + 60_000) }
      steps()
      assertEquals("waiting_quota", state().reason)
      now += 60_000
      restart(true)
      answer = { words() }
      worker.runWorker()
      assertEquals("segment", read(state()).timing)
      assertTrue(row().segments.all { it.words.isEmpty() })
    }
  }
}

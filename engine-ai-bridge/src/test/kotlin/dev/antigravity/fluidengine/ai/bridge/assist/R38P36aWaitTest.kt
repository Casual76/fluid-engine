package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class R38P36aWaitTest {
  @Test fun ilGiroSenzaServiziConservaTermineERotta() = runTest {
    for (dated in listOf(true, false)) for (choice in listOf("ask", "wait")) scenario {
      val alarms = mutableListOf<Long>()
      val hooks = object : AiAssistTranscribeEvents by events {
        override fun enqueue(packageName: String, jobId: String, atMillis: Long) { alarms += atMillis }
      }
      val end = now + if (dated) 900_000 else 60_000
      services = listOf(paid, paid.copy(model = "B"))
      start(request.copy(onWordsQuota = choice))
      answer = { throw AiAssistCloudFailure.refused(429, end.takeIf { dated }) }
      steps(2)
      if (choice == "ask") client.resumeTranscription(First, words = "wait", decisionId = state().decisionId)
      services = emptyList()
      steps()
      alarms.clear()
      attach(hooks = hooks)
      assertTrue(end in alarms)
      assertEquals(end.takeIf { dated }, state().eligibleAt)
      services = listOf(paid.copy(model = "C"))
      answer = { AiAssistPiece("risposta", chargedMicros = 7L) }
      now = end - 1
      restart()
      steps()
      assertEquals(listOf("A"), calls.map { it.service.model })
      now++
      services = services + paid
      restart()
      worker.runWorker()
      assertEquals(listOf("A", "A", "A"), calls.map { it.service.model })
    }
  }

  @Test fun attesaPerLeParoleAncheSenzaUn429Precedente() = runTest {
    scenario {
      start()
      steps(2)
      services = listOf(paid.copy(model = "B", timing = "segment"))
      steps()
      val first = state()
      assertEquals("words_quota", first.reason)
      client.resumeTranscription(First, words = "wait", decisionId = first.decisionId)
      val due = row().control.checkAt!!
      services = emptyList()
      steps()
      restart()
      services = listOf(paid.copy(model = "C"))
      now = due - 1
      steps()
      assertEquals(1, calls.size)
      now++
      steps()
      assertEquals(1, calls.size)
      val another = state()
      assertEquals("OpenRouter/C", another.fallback)
      assertNotEquals(first.decisionId, another.decisionId)
    }
  }

  @Test fun attesaDopoVetoOFrazionamentoNonAutorizzaUnTerzoModello() = runTest {
    for (dated in listOf(false, true)) for (split in listOf(true, false)) {
      for (mode in listOf("missing", "words", "segments", "revision", "offline", "downgrade")) scenario {
        val c = paid.copy(model = "C")
        services = listOf(paid, paid.copy(model = "B"))
        val end = now + if (dated) 900_000 else 60_000
        val cutter = object : AiAssistTranscribeTemps by temps {
          override fun split(job: AiAssistTranscribeJob, part: AiAssistTranscribePart) =
            listOf(part.copy(endMillis = 30000), part.copy(startMillis = 30000))
        }
        attach(codec = cutter)
        start()
        answer = { throw AiAssistCloudFailure.refused(429, end.takeIf { dated }) }
        steps(2)
        val old = state()
        assertEquals("OpenRouter/B", old.fallback)
        client.resumeTranscription(First, words = "other_service", decisionId = old.decisionId)
        if (split) {
          answer = { throw AiAssistCloudFailure.refused(413) }
          steps()
          assertEquals(3, row().parts.size)
          services = listOf(c)
        } else {
          beforeDispatch = { services = listOf(c) }
          steps()
          beforeDispatch = {}
          assertEquals("NOT_DISPATCHED", settled.last())
        }
        val count = calls.size
        restart()
        answer = { AiAssistPiece("sintetico", chargedMicros = 7) }
        steps()
        val offer = state()
        assertEquals("OpenRouter/C", offer.fallback)
        assertNotEquals(old.decisionId, offer.decisionId)
        client.resumeTranscription(First, words = "other_service", decisionId = old.decisionId)
        assertEquals(offer.decisionId, state().decisionId)
        client.resumeTranscription(First, words = "wait", decisionId = offer.decisionId)
        assertEquals(end, row().control.checkAt)
        if (mode == "offline") { services = emptyList(); steps() }
        now = end - 1
        services = when (mode) {
          "words" -> listOf(c, paid)
          "revision" -> listOf(c, paid.copy(keyRevision = 2))
          "segments" -> listOf(c.copy(timing = "segment"))
          "downgrade" -> listOf(c, paid.copy(timing = "segment"))
          else -> listOf(c)
        }
        restart()
        steps()
        if (mode == "revision") {
          assertEquals(listOf("A"), calls.drop(count).map { it.service.model })
          assertEquals(2L, calls.last().service.keyRevision)
        } else {
          assertEquals(count, calls.size)
          now++
          restart()
          steps()
          if (mode == "words") {
            assertEquals(listOf("A"), calls.drop(count).map { it.service.model })
          } else {
            assertEquals(count, calls.size)
            val fresh = state()
            assertEquals("words_quota", fresh.reason)
            assertNotEquals(offer.decisionId, fresh.decisionId)
            if (mode == "segments") {
              assertNull(fresh.fallback)
              client.resumeTranscription(First, words = "continue_without_words", decisionId = fresh.decisionId)
            } else {
              assertEquals("OpenRouter/C", fresh.fallback)
              client.resumeTranscription(First, words = "other_service", decisionId = fresh.decisionId)
            }
            steps()
            assertEquals(listOf("C"), calls.drop(count).map { it.service.model })
          }
        }
      }
    }
  }
}

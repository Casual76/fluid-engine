package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class R38P36aRevisionWaitTest {
  private fun piece() = AiAssistPiece("uno", listOf(AiAssistTimedSegment(0, 800, "uno",
    listOf(AiAssistTimedWord("uno", 100, 700)))), chargedMicros = 7, timing = "word")

  private suspend fun RecoveryRig.waitTwice(dated: Boolean, empty: Boolean): Long {
    val b = paid.copy(model = "B", timing = "segment")
    start()
    answer = { piece() }
    steps(2)
    assertEquals("word", read(state(true)).timing)
    val first = now + if (dated) 900_000 else 60_000
    services = listOf(paid, b)
    answer = { throw AiAssistCloudFailure.refused(429, first.takeIf { dated }) }
    steps()
    client.resumeTranscription(First, words = "wait", decisionId = state().decisionId)
    assertEquals(first, row().control.checkAt)
    now = first
    services = listOf(b)
    steps()
    val decision = state()
    assertEquals("words_quota", decision.reason)
    client.resumeTranscription(First, words = "wait", decisionId = decision.decisionId)
    val second = first + 60_000
    assertEquals(second, row().control.checkAt)
    assertNull(state().eligibleAt)
    if (empty) { services = emptyList(); steps() }
    now++
    return second
  }

  @Test fun ilTentativoAnticipatoNonConsumaLaSecondaAttesa() = runTest {
    for (dated in listOf(false, true)) for (empty in listOf(false, true)) {
      for (stop in listOf("before", "after", "local", "price", "confirm", "413", "ready")) scenario {
        val gate = waitTwice(dated, empty)
        val new = paid.copy(keyRevision = 2, microsPerMinute = if (stop == "confirm") null else 10)
        val c = paid.copy(model = "C")
        services = listOf(c, paid, new)
        val reserved = mutableListOf<Long>()
        after = { it.attempt?.takeUnless { a -> a.dispatched }?.let { a -> reserved += a.service.keyRevision } }
        var bodies = 0
        val adapter = object : AiAssistLongTranscriber by cloud {
          override suspend fun transcribe(attempt: AiAssistTranscribeAttempt, onDispatch: () -> Unit): AiAssistPiece {
            assertEquals(new, attempt.service)
            when (stop) {
              "before" -> throw AiAssistNotDispatched()
              "local" -> throw IOException()
              "price" -> services = listOf(c, paid, new.copy(microsPerMinute = 91))
            }
            onDispatch()
            if (stop == "after") throw AiAssistNotDispatched()
            bodies++
            if (stop == "413") throw AiAssistCloudFailure.refused(413)
            return piece()
          }
        }
        attach(codec = object : AiAssistTranscribeTemps by temps {
          override fun split(job: AiAssistTranscribeJob, part: AiAssistTranscribePart) =
            listOf(part.copy(endMillis = 90_001), part.copy(startMillis = 90_001))
        }, service = adapter)
        steps()
        if (stop == "confirm") {
          assertEquals("price_confirm", state().reason)
          assertEquals(2L, row().control.quote?.keyRevision)
          worker.confirmPrice(NotesP7, First, true, state().decisionId)
        } else assertEquals(listOf(2L), reserved)
        if (stop == "413") assertEquals(3, row().parts.size)
        assertEquals(if (stop in setOf("ready", "413")) 1 else 0, bodies)
        if (stop !in setOf("ready", "413", "confirm")) {
          assertEquals(1, settled.count { it == "NOT_DISPATCHED" })
          assertEquals(0L, row().receipt.reservedMicros)
        }
        services = listOf(c, paid)
        answer = { piece() }
        val count = calls.size
        for (t in listOf(now, gate - 1)) {
          now = t
          restart(true)
          steps()
          assertEquals("$stop a $t", count, calls.size)
        }
        now = gate
        worker.runWorker()
        val expected = when (stop) { "ready" -> 0; "413" -> 2; else -> 1 }
        assertEquals(List(expected) { paid }, calls.drop(count).map { it.service })
        assertTrue(read(state()).complete)
      }
    }
  }

  @Test fun laQuotaDellaNuovaRevisioneNonSostituisceLAttesaOriginaria() = runTest {
    scenario {
      val gate = waitTwice(false, true)
      val c = paid.copy(model = "C")
      val new = paid.copy(keyRevision = 2)
      services = listOf(c, paid, new)
      val next = gate + 90_000
      answer = { throw AiAssistCloudFailure.refused(429, next) }
      steps()
      assertEquals(new, calls.last().service)
      assertEquals(next, row().control.quotas.getValue(new.route).checkAt)
      services = listOf(c, paid)
      answer = { piece() }
      now = gate - 1
      restart(true)
      steps()
      assertEquals(3, calls.size)
      now++
      worker.runWorker()
      assertEquals(listOf(paid, paid, new, paid), calls.map { it.service })
      assertTrue(read(state()).complete)
    }
  }

  @Test fun listaStabileEDueMetaConRevisioneDiversa() = runTest {
    for (split in listOf(false, true)) for (remove in listOf(false, true)) scenario {
      val gate = waitTwice(false, false)
      val c = paid.copy(model = "C")
      val new = paid.copy(keyRevision = 2)
      services = listOf(c, paid, new)
      attach(codec = object : AiAssistTranscribeTemps by temps {
        override fun split(job: AiAssistTranscribeJob, part: AiAssistTranscribePart) =
          listOf(part.copy(endMillis = 90_001), part.copy(startMillis = 90_001))
      })
      beforeDispatch = { if (!split) throw AiAssistNotDispatched() }
      answer = { throw AiAssistCloudFailure.refused(413) }
      steps()
      if (split) assertEquals(3, row().parts.size)
      beforeDispatch = {}
      answer = { piece() }
      val count = calls.size
      restart(true)
      steps()
      assertEquals(new, calls.last().service)
      assertEquals(count + 1, calls.size)
      if (remove) services = listOf(c, paid)
      restart(true)
      now = gate - 1
      steps()
      assertTrue(calls.drop(count).all { it.service == new })
      now++
      worker.runWorker()
      assertTrue(read(state()).complete)
      if (split) assertEquals(if (remove) paid else new, calls.last().service)
      assertTrue(calls.none { it.service == c })
    }
  }
}

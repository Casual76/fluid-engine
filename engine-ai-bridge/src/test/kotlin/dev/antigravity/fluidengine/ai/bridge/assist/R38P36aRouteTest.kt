package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class R38P36aRouteTest {
  private fun piece(words: Boolean) = AiAssistPiece("uno", listOf(AiAssistTimedSegment(0, 1000, "uno",
    if (words) listOf(AiAssistTimedWord("uno", 100, 900)) else emptyList())), language = "it",
    chargedMicros = 7, timing = if (words) "word" else "segment")

  private fun RecoveryRig.cutter() = object : AiAssistTranscribeTemps by temps {
    override fun split(job: AiAssistTranscribeJob, part: AiAssistTranscribePart): List<AiAssistTranscribePart> {
      val cut = (part.startMillis + part.endMillis) / 2
      return listOf(part.copy(endMillis = cut), part.copy(startMillis = cut))
    }
  }

  @Test fun ilRiesameNonConsumaLaSceltaDelPezzo() = runTest {
    for (origin in listOf("precision", "429", "undated")) for (empty in listOf(false, true)) {
      for (stop in listOf("veto", "413", "local", "price", "waiting_network", "busy", "budget", "missing", "ready")) scenario {
        val c = paid.copy(model = "C")
        val b = paid.copy(model = "B", timing = "segment")
        var block: String? = null
        val transport = object : AiAssistLongTranscriber by cloud {
          override fun blockedBy(job: AiAssistTranscribeJob) = block
        }
        attach(codec = cutter(), service = transport)
        start()
        answer = { piece(true) }
        steps(2)
        assertEquals("word", read(state(true)).timing)
        val due = now + if (origin == "429") 900_000 else 60_000
        if (origin == "precision") services = listOf(b) else {
          services = listOf(paid, b)
          answer = { throw AiAssistCloudFailure.refused(429, due.takeIf { origin == "429" }) }
        }
        steps()
        val offer = state()
        assertEquals("words_quota", offer.reason)
        client.resumeTranscription(First, words = "wait", decisionId = offer.decisionId)
        assertEquals(due, row().control.checkAt)
        if (empty) {
          services = emptyList()
          steps()
          restart(true)
          attach(codec = cutter(), service = transport)
        }
        val count = calls.size
        services = listOf(c, paid)
        now = due - 1
        steps()
        assertEquals(count, calls.size)
        now++
        when (stop) {
          "missing" -> services = listOf(c)
          "veto" -> beforeDispatch = { services = listOf(c) }
          "price" -> beforeDispatch = { services = listOf(c, paid.copy(microsPerMinute = 90)) }
          "local" -> beforeDispatch = { throw IOException() }
          "waiting_network", "busy", "budget" -> block = stop
        }
        answer = { if (stop == "413") throw AiAssistCloudFailure.refused(413) else piece(true) }
        steps()
        assertTrue(calls.all { it.service.model == "A" })
        if (stop == "ready") {
          assertEquals(count + 1, calls.size)
          assertTrue(read(state()).complete)
          return@scenario
        }
        if (stop == "413") assertEquals(3, row().parts.size)
        if (stop in listOf("local", "price", "veto")) assertEquals(1, settled.count { it == "NOT_DISPATCHED" })
        assertEquals(0L, row().receipt.reservedMicros)
        services = listOf(c)
        beforeDispatch = {}
        answer = { piece(true) }
        now++
        restart(true)
        steps()
        assertTrue("deviazione $origin/$stop", calls.none { it.service.model == "C" })
        val next = state()
        assertEquals("OpenRouter/C", next.fallback)
        assertNotNull(next.decisionId)
        assertNotEquals(offer.decisionId, next.decisionId)
        client.resumeTranscription(First, words = "other_service", decisionId = offer.decisionId)
        steps()
        assertEquals(next.decisionId, state().decisionId)
        client.resumeTranscription(First, words = "other_service", decisionId = next.decisionId)
        restart()
        worker.runWorker()
        assertEquals(if (stop == "413") 2 else 1, calls.count { it.service.model == "C" })
        assertTrue(read(state()).complete)
      }
    }
  }

  @Test fun dopoIlSiAiSegmentiAncheLoStessoModelloPuoFinire() = runTest {
    for (model in listOf("B", "C")) for (revision in listOf(0L, 2L)) {
      for (dated in listOf(false, true)) for (split in listOf(false, true)) scenario {
        val b = paid.copy(model = "B")
        val segment = b.copy(model = model, keyRevision = revision, timing = "segment")
        val due = now + if (dated) 900_000 else 60_000
        attach(codec = cutter())
        services = listOf(paid, b)
        start()
        val deadline = row().expiresAt
        answer = { throw AiAssistCloudFailure.refused(429, due.takeIf { dated }) }
        steps(2)
        val first = state()
        assertEquals("OpenRouter/B", first.fallback)
        client.resumeTranscription(First, words = "other_service", decisionId = first.decisionId)
        if (split) {
          answer = { throw AiAssistCloudFailure.refused(413) }
          steps()
          assertEquals(3, row().parts.size)
          services = listOf(segment)
        } else {
          beforeDispatch = { services = listOf(segment) }
          steps()
          beforeDispatch = {}
          assertEquals("NOT_DISPATCHED", settled.last())
        }
        restart(true)
        steps()
        val waiting = state()
        assertEquals("words_quota", waiting.reason)
        client.resumeTranscription(First, words = "wait", decisionId = waiting.decisionId)
        val count = calls.size
        now = due - 1
        steps()
        assertEquals(count, calls.size)
        now++
        restart()
        steps()
        val fresh = state()
        assertEquals("words_quota", fresh.reason)
        assertNotEquals(waiting.decisionId, fresh.decisionId)
        client.resumeTranscription(First, words = "continue_without_words", decisionId = waiting.decisionId)
        assertEquals("word", row().request!!.timestamps)
        client.resumeTranscription(First, words = "continue_without_words", decisionId = fresh.decisionId)
        assertEquals("segment", row().request!!.timestamps)
        answer = { piece(false) }
        restart(true)
        worker.runWorker()
        assertEquals("done", row().state)
        assertTrue(now < deadline)
        val finished = read(state())
        assertEquals("segment", finished.timing)
        assertEquals(row().parts.size, calls.size - count)
        assertTrue(calls.drop(count).all { it.service == segment && it.request.timestamps == "segment" })
        assertTrue(finished.segments.all { it.words.isEmpty() })
        assertEquals(row().parts.map { it.startMillis }, finished.segments.map { it.startMillis })
      }
    }
  }

  @Test fun secondaMetaRestaVincolataDopoIl413() = runTest {
    scenario {
      attach(codec = cutter())
      start()
      answer = { piece(true) }
      steps(2)
      services = listOf(paid.copy(model = "B", timing = "segment"))
      steps()
      val old = state().decisionId
      client.resumeTranscription(First, words = "wait", decisionId = old)
      now = row().control.checkAt!!
      services = listOf(paid)
      answer = { throw AiAssistCloudFailure.refused(413) }
      steps()
      assertEquals(3, row().parts.size)
      answer = { piece(true) }
      steps()
      assertEquals(2, row().chunks.size)
      services = listOf(paid.copy(model = "C"))
      restart(true)
      steps()
      assertEquals(3, calls.size)
      assertEquals("OpenRouter/C", state().fallback)
      assertNotEquals(old, state().decisionId)
      client.resumeTranscription(First, words = "other_service", decisionId = state().decisionId)
      worker.runWorker()
      assertEquals(listOf("A", "A", "C"), read(state()).chunks.map { it.model })
    }
  }

  @Test fun segmentiConRevisioneNuovaTettoEConfermaDiSpesa() = runTest {
    scenario {
      val b = paid.copy(service = "Gemini", model = "B", billing = dev.antigravity.fluidengine.ai.keys.AiKeyBilling.Billing)
      services = listOf(paid, b)
      start(request.copy(budget = AiAssistTranscribeBudget(currency = "EUR", maxMicros = 30)))
      answer = { throw AiAssistCloudFailure.refused(429, now + 60_000) }
      steps(2)
      client.resumeTranscription(First, words = "other_service", decisionId = state().decisionId)
      steps()
      val oldPrice = state().decisionId
      worker.confirmPrice(NotesP7, First, true, oldPrice)
      val current = b.copy(timing = "segment", keyRevision = 2L, microsPerMinute = 90)
      beforeDispatch = { services = listOf(current) }
      steps()
      beforeDispatch = {}
      steps()
      assertEquals("words_quota", state().reason)
      client.resumeTranscription(First, words = "wait", decisionId = state().decisionId)
      now += 60_000
      steps()
      client.resumeTranscription(First, words = "continue_without_words", decisionId = state().decisionId)
      restart()
      steps()
      assertEquals("budget", state().reason)
      assertTrue(worker.raiseJobCap(NotesP7, First, 200, "EUR"))
      steps()
      val quote = state()
      assertEquals("price_confirm", quote.reason)
      assertEquals(182L, quote.estimatedMicros)
      worker.confirmPrice(NotesP7, First, true, oldPrice)
      assertEquals(quote.decisionId, state().decisionId)
      assertEquals(1, calls.size)
      worker.confirmPrice(NotesP7, First, true, quote.decisionId)
      answer = { piece(false) }
      worker.runWorker()
      assertEquals("segment", read(state()).timing)
      assertEquals(listOf(current, current), calls.drop(1).map { it.service })
    }
  }

  @Test fun cambioDiServizioDopoIlSiAiSegmentiRichiedeUnaNuovaScelta() = runTest {
    scenario {
      val b = paid.copy(model = "B", timing = "segment")
      val c = paid.copy(model = "C", timing = "segment")
      services = listOf(paid, b)
      start()
      answer = { throw AiAssistCloudFailure.refused(429, now + 90_000) }
      steps(2)
      val first = state()
      client.resumeTranscription(First, words = "continue_without_words", decisionId = first.decisionId)
      services = listOf(c)
      restart()
      answer = { piece(false) }
      steps()
      assertEquals(1, calls.size)
      val fresh = state()
      assertEquals("words_quota", fresh.reason)
      assertNotEquals(first.decisionId, fresh.decisionId)
      client.resumeTranscription(First, words = "continue_without_words", decisionId = fresh.decisionId)
      worker.runWorker()
      assertTrue(read(state()).complete)
      assertEquals(listOf("A", "C", "C"), calls.map { it.service.model })
    }
  }
}

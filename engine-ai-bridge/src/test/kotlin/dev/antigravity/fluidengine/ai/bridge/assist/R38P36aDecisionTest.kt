package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class R38P36aDecisionTest {
  private fun piece(words: Boolean) = AiAssistPiece("uno", listOf(AiAssistTimedSegment(0, 900, "uno",
    if (words) listOf(AiAssistTimedWord("uno", 100, 800)) else emptyList())), chargedMicros = 3,
    timing = if (words) "word" else "segment")

  @Test fun ilDestinatarioDeiSegmentiHaUnaPropriaIdentita() = runTest {
    for (mixed in listOf(true, false)) for (delta in listOf("swap", "add", "rate", "key", "caps", "same", "old")) scenario {
      val b = paid.copy(model = "B", timing = "segment")
      val d = listOfNotNull(paid.copy(model = "D").takeIf { mixed })
      val target = when (delta) {
        "swap", "add" -> free.copy(model = "C", timing = "segment")
        "rate" -> b.copy(microsPerMinute = 90)
        "key" -> b.copy(keyRevision = 2)
        "caps" -> b.copy(vocabulary = true, maxBytes = b.maxBytes / 2)
        else -> b
      }
      services = listOf(paid) + d + listOfNotNull(b.takeUnless { delta == "add" })
      start()
      answer = { throw AiAssistCloudFailure.refused(429, now + 900_000) }
      steps(2)
      val first = state()
      assertEquals(d.firstOrNull()?.key, first.fallback)
      if (delta == "old") {
        val old = row()
        jobs.put(old.copy(control = old.control.copy(fallbackRoute = (d.firstOrNull() ?: b).consentKey)))
      }
      services = d + target
      answer = { piece(false) }
      restart(true)
      client.resumeTranscription(First, words = "continue_without_words", decisionId = first.decisionId)
      repeat(2) { restart(true); steps() }
      if (delta != "same") {
        assertEquals("$mixed/$delta", 1, calls.size)
        val refreshed = state()
        assertEquals("words_quota", refreshed.reason)
        assertNotNull(refreshed.decisionId)
        assertNotEquals(first.decisionId, refreshed.decisionId)
        client.resumeTranscription(First, words = "continue_without_words", decisionId = first.decisionId)
        assertEquals(refreshed.decisionId, state().decisionId)
        client.resumeTranscription(First, words = "continue_without_words", decisionId = refreshed.decisionId)
      }
      worker.runWorker()
      assertEquals(listOf(target, target), calls.drop(1).map { it.service })
      assertEquals("segment", read(state()).timing)
    }
  }

  @Test fun offertaMistaDopoVetoODivisioneEControlloPrimaDelCorpo() = runTest {
    for (split in listOf(true, false)) for (whenChanged in listOf("response", "selection", "marker", "unchanged")) scenario {
      attach(codec = object : AiAssistTranscribeTemps by temps {
        override fun split(job: AiAssistTranscribeJob, part: AiAssistTranscribePart) =
          listOf(part.copy(endMillis = 30_000), part.copy(startMillis = 30_000))
      })
      val b = paid.copy(model = "B")
      val lower = b.copy(timing = "segment", keyRevision = 2)
      val d = paid.copy(model = "D")
      val c = free.copy(model = "C", timing = "segment")
      services = listOf(paid, b)
      start()
      answer = { throw AiAssistCloudFailure.refused(429) }
      steps(2)
      client.resumeTranscription(First, words = "other_service", decisionId = state().decisionId)
      if (split) {
        answer = { throw AiAssistCloudFailure.refused(413) }
        steps()
        assertEquals(3, row().parts.size)
        services = listOf(lower)
      } else {
        beforeDispatch = { services = listOf(lower) }
        steps()
        beforeDispatch = {}
        assertEquals("NOT_DISPATCHED", settled.last())
      }
      steps()
      val wait = state()
      client.resumeTranscription(First, words = "wait", decisionId = wait.decisionId)
      val count = calls.size
      now += 60_000
      services = listOf(d, lower)
      restart(true)
      steps()
      val offer = state()
      assertEquals(d.key, offer.fallback)
      if (whenChanged == "response") services = listOf(d, c)
      client.resumeTranscription(First, words = "continue_without_words", decisionId = offer.decisionId)
      if (whenChanged == "selection") services = listOf(d, c)
      if (whenChanged == "marker") beforeDispatch = { services = listOf(d, c) }
      answer = { piece(false) }
      repeat(2) { restart(true); worker.runWorker() }
      beforeDispatch = {}
      val target = if (whenChanged == "unchanged") lower else c
      if (target == c) {
        assertEquals(count, calls.size)
        val fresh = state()
        assertEquals("words_quota", fresh.reason)
        assertNotEquals(offer.decisionId, fresh.decisionId)
        client.resumeTranscription(First, words = "continue_without_words", decisionId = fresh.decisionId)
        worker.runWorker()
      }
      assertTrue(read(state()).complete)
      assertEquals(List(row().parts.size) { target }, calls.drop(count).map { it.service })
    }
  }

  @Test fun secondaAttesaPermetteSoloUnaRevisioneDiversaDiQuotaNumerica() = runTest {
    for (origin in listOf("dated", "undated", "precision")) for (empty in listOf(false, true)) {
      for (revision in listOf(0L, 2L)) scenario {
        val b = paid.copy(model = "B", timing = "segment")
        val c = paid.copy(model = "C")
        start()
        answer = { piece(true) }
        steps(2)
        val due = now + if (origin == "dated") 900_000 else 60_000
        if (origin == "precision") services = listOf(b) else {
          services = listOf(paid, b)
          answer = { throw AiAssistCloudFailure.refused(429, due.takeIf { origin == "dated" }) }
        }
        steps()
        val old = state().decisionId
        client.resumeTranscription(First, words = "wait", decisionId = old)
        now = due
        services = listOf(b)
        steps()
        val fresh = state()
        assertNotEquals(old, fresh.decisionId)
        client.resumeTranscription(First, words = "wait", decisionId = fresh.decisionId)
        val next = due + 60_000
        assertEquals(next, row().control.checkAt)
        assertNull(state().eligibleAt)
        if (empty) { services = emptyList(); steps() }
        val count = calls.size
        val target = paid.copy(keyRevision = revision)
        services = listOf(c, target.copy(timing = "segment"))
        now++
        steps()
        assertEquals(count, calls.size)
        services = listOf(c, target)
        answer = { piece(true) }
        val early = revision != 0L && origin != "precision"
        for (t in listOf(due + 1, next - 1, next)) {
          now = t
          repeat(2) { restart(true); steps() }
          assertEquals(if (early || t == next) listOf(target) else emptyList(), calls.drop(count).map { it.service })
        }
        assertTrue(read(state()).complete)
      }
    }
  }
}

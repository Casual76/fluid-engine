package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlinx.coroutines.isActive
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class R38P36aActiveRetirementTest {
  private val third = "synthetic0000003"
  private val fourth = "synthetic0000004"

  private class Ledger(val rig: RecoveryRig) : AiAssistTranscribeJobs by rig.jobs {
    var failGet = false
    var failList = false
    var failPutFor: String? = null
    var activeSeen = 0
    var failedReads = 0
    var failedWrites = 0

    override fun all(): List<AiAssistTranscribeJob> {
      if (failList) throw IOException("elenco")
      return rig.jobs.all().map { row ->
        if (failGet && row.jobId == First && !row.finished && !row.released) activeSeen++
        row.copy()
      }
    }

    override fun get(packageName: String, jobId: String): AiAssistTranscribeJob? {
      if (failGet && jobId == First) {
        failedReads++
        throw IOException("lettura")
      }
      return rig.jobs.get(packageName, jobId)
    }

    override fun put(job: AiAssistTranscribeJob, settlement: String?) {
      if (job.jobId == failPutFor) {
        failedWrites++
        throw IOException("scrittura")
      }
      rig.jobs.put(job, settlement)
    }

    fun open() = with(rig) {
      worker = AiAssistTranscriptionHost(this@Ledger, cloud, temps, events) { now }
      host = scope.p7Host(worker, consent, results)
      client = scope.p7Client(host)
    }
  }

  private fun RecoveryRig.assertClosed(id: String) {
    val info = results.info(id, 71)
    val opened = runCatching { results.open(id, 71).readText() }
    val renewed = results.regrant(NotesP7, id)
    assertTrue("info, apertura e rinnovo dell'UID originario", info == null && opened.isFailure && renewed == null)
    assertTrue(runCatching { results.open(id, 72) }.isFailure)
  }

  private suspend fun RecoveryRig.twoPartials(): List<String> {
    val first = state(true).result!!.id
    now += 60_001
    val current = state(true).result!!.id
    assertNotEquals(first, current)
    assertTrue(first in row().control.previousResults)
    return listOf(first, current).onEach { id ->
      assertNotNull(results.info(id, 71))
      val result = AiAssistTranscriptionResult.parse(results.open(id, 71).readText())
      assertEquals("primo", result.chunks.single().text)
      assertFalse(result.complete)
      assertNotNull(results.regrant(NotesP7, id))
    }
  }

  private fun RecoveryRig.expectIncomplete(public: Boolean) {
    val error = runCatching { if (public) host.cancelAll() else worker.cancelAll() }.exceptionOrNull()
    if (public) assertTrue(error is IllegalStateException && error.cause == null)
    else assertTrue(error is IOException)
  }

  @Test fun traIPezziIlPrimoRitiroChiudeSubitoEntrambiGliId() = runTest {
    activeRetirement(inFlight = false)
  }

  @Test fun dopoIlMarcatoreIlPrimoRitiroChiudeSubitoEntrambiGliId() = runTest {
    activeRetirement(inFlight = true)
  }

  private suspend fun TestScope.activeRetirement(inFlight: Boolean) {
    for (public in listOf(false, true)) for (neighbourFault in listOf(false, true)) scenario {
      limits = AiAssistResultLimits(maxPerApp = 6)
      restart()
      val db = Ledger(this)
      db.open()
      start(request.copy(jobId = Second))
      answer = { AiAssistPiece("definitivo", chargedMicros = 7) }
      worker.runWorker()
      val done = client.transcriptionStatus(Second)
      start()
      answer = { AiAssistPiece("primo", chargedMicros = 7) }
      steps(2)
      val ids = twoPartials()
      val generation = row().createdAt
      for (id in listOf(third, fourth)) start(request.copy(jobId = id))
      steps(2)
      val kind = AiAssistResult.KindTranscript
      assertTrue(results.admit(NotesP7, kind, 1, "transcribe") is AiAssistResultAdmission.Refused)

      val ready = CountDownLatch(1)
      val resume = CountDownLatch(1)
      val failure = AtomicReference<Throwable?>()
      val cancel = thread(isDaemon = true) {
        try {
          check(ready.await(5, TimeUnit.SECONDS))
          assertEquals(inFlight, row().attempt?.dispatched == true)
          val memory = results.transcriptionSettlements
          assertTrue(memory.pending().isEmpty() && memory.received().isEmpty())
          db.failGet = true
          if (neighbourFault) db.failPutFor = fourth
          repeat(2) { pass ->
            expectIncomplete(public)
            // Nessuna lettura dello stato o pulizia prima dei tre controlli di accesso.
            ids.forEach { assertClosed(it) }
            assertTrue(read(done).complete)
            assertTrue(jobs.get(NotesP7, third)!!.released)
            assertEquals(generation, memory.retiring()[NotesP7 to First])
            assertEquals(pass + 1, db.activeSeen)
            assertTrue(db.failedReads > 0)
            assertFalse(row().released)
            assertEquals("primo", row().chunks.single().text)
            // Le cinque posizioni oltre al definitivo sono tornate disponibili.
            val held = List(5) {
              (results.admit(NotesP7, kind, 1, "transcribe") as AiAssistResultAdmission.Admitted).reservation
            }
            held.forEach { it.close() }
          }
          assertEquals(neighbourFault, db.failedWrites > 0)
          db.failList = true
          expectIncomplete(public)
          ids.forEach { assertClosed(it) }
          assertTrue(read(done).complete)
        } catch (e: Throwable) { failure.set(e) } finally { resume.countDown() }
      }
      var interrupted = false
      if (inFlight) {
        answer = {
          assertEquals(First, it.jobId)
          assertEquals(1, it.index)
          ready.countDown()
          check(resume.await(8, TimeUnit.SECONDS))
          interrupted = !kotlin.coroutines.coroutineContext.isActive
          AiAssistPiece("secondo", chargedMicros = 7)
        }
        val error = runCatching { steps() }.exceptionOrNull()
        assertTrue(error == null || error is IOException)
      } else ready.countDown()
      cancel.join(9000)
      assertFalse(cancel.isAlive)
      failure.get()?.let { throw it }
      assertEquals(inFlight, interrupted)
      if (inFlight) {
        // Il deposito conserva ancora il primo pezzo. Del ritorno tardivo resta il solo costo.
        val current = row()
        assertFalse(current.released)
        val pending = results.transcriptionSettlements.received(calls.last().attemptId)!!
        assertEquals("by_app", pending.withdrawal)
        assertEquals(7L, pending.charged)
        pending.deliver(current, current.attempt!!, { _, _, piece ->
          assertTrue(piece.text.isEmpty() && piece.segments.isEmpty() && piece.language == null)
        }, { _, _, _ -> fail("risposta attestata attesa") })
      }
      db.failGet = false
      db.failList = false
      db.failPutFor = null
      repeat(2) {
        restart(true)
        worker.runWorker()
        ids.forEach { denied(it) }
        assertTrue(row().released && row().chunks.isEmpty())
        assertTrue(jobs.get(NotesP7, fourth)!!.released)
        assertTrue(read(done).complete)
        assertTrue(results.transcriptionSettlements.retiring().isEmpty())
      }
      val count = if (inFlight) 2 else 1
      assertEquals(List(2) { Second } + List(count) { First }, calls.map { it.jobId })
      assertEquals(calls.size, calls.map { it.attemptId }.distinct().size)
      assertEquals(List(calls.size) { "RESPONSE_RECEIVED" }, settled)
      assertEquals(count * 7L, row().receipt.spentMicros)
      assertEquals(0L, row().receipt.uncertainMicros)
    }
  }

  @Test fun ilRitiroPendenteNonValeComeElencoCorrenteDiUnaChiaveRiutilizzata() = runTest {
    for (noList in listOf(false, true)) scenario {
      val db = Ledger(this)
      db.open()
      start()
      steps(2)
      val old = row()
      db.failGet = true
      expectIncomplete(public = false)
      val memory = results.transcriptionSettlements
      assertEquals(old.createdAt, memory.retiring()[old.key])
      assertFalse(memory.needsList())

      // Altra generazione con la stessa chiave e un definitivo già pubblicato.
      now++
      val kind = AiAssistResult.KindTranscript
      val chunks = parts.mapIndexed { index, part ->
        AiAssistTranscriptionChunk(index, part.startMillis, part.endMillis, "done", paid.service, paid.model, "none", "nuovo")
      }
      val replacement = AiAssistTranscriptionResult(First, true, 120002, null, "unknown", chunks, emptyList())
      val file = results.newFile(kind).apply { writeText(replacement.json()) }
      val ref = results.publish(NotesP7, kind, "application/json", file, opId = First, need = "transcribe")
      val fresh = old.copy(state = "done", createdAt = now, finishedAt = now, expiresAt = now + AiAssistTranscribe.Lifetime,
        resultId = ref.id, chunks = chunks, receipt = old.receipt.copy(spentMicros = 6))
      jobs.put(fresh)

      // In un giro senza elenco, un guasto di get non autorizza la rimozione per solo ID.
      assertTrue(runCatching { worker.sweep() }.exceptionOrNull() is IOException)
      assertNotNull(results.info(ref.id, 71))
      if (noList) {
        db.failList = true
        expectIncomplete(public = true)
        db.failList = false
        expectIncomplete(public = true)
      }
      assertTrue(AiAssistTranscriptionResult.parse(results.open(ref.id, 71).readText()).complete)
      assertNotNull(results.regrant(NotesP7, ref.id))
      db.failGet = false
      repeat(2) {
        restart(true)
        worker.runWorker()
        assertTrue(results.transcriptionSettlements.retiring().isEmpty())
        assertEquals(ref.id, state().result!!.id)
        assertEquals(listOf("nuovo", "nuovo"), read(state()).chunks.map { it.text })
        assertEquals(6L, row().receipt.spentMicros)
      }
      assertEquals(1, calls.size)
    }
  }
}

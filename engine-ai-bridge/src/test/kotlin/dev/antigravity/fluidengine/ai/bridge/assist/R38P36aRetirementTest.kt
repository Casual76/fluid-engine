package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.IOException
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class R38P36aRetirementTest {
  @Test fun ilRitiroVisitaAncheLeRigheDopoIlGuasto() = runTest {
    for (public in listOf(true, false)) for (rollback in listOf(false, true)) {
      for (fault in listOf("read", "write", "after", "none")) scenario {
        val third = "synthetic0000003"
        var refuse = rollback
        var active = false
        var hit = false
        val visited = mutableListOf<String>()
        val db = object : AiAssistTranscribeJobs by jobs {
          override fun get(packageName: String, jobId: String): AiAssistTranscribeJob? {
            if (active && jobId == Second && fault == "read") {
              hit = true
              throw IOException()
            }
            return jobs.get(packageName, jobId)
          }
          override fun put(job: AiAssistTranscribeJob, settlement: String?) {
            if (settlement != null && refuse) throw IOException()
            if (active) visited += job.jobId
            val second = active && job.jobId == Second
            if (second && fault == "write") {
              hit = true
              throw IOException()
            }
            jobs.put(job, settlement)
            if (second && fault == "after") {
              hit = true
              throw IOException()
            }
          }
        }
        var lastPart = 0
        val observer = object : AiAssistHostPart() {
          override val feature = AiAssistFeature("assist_prova", "prova", 1, setOf(1), "prova", results = true)
          override fun cancelAll() { lastPart++ }
        }
        worker = AiAssistTranscriptionHost(db, cloud, temps, events) { now }
        host = AiAssistHost(AiAssistExecutor { _, _ -> }, consent, scope = scope, io = StandardTestDispatcher(scope.testScheduler),
          texts = AiAssistTextChats(InMemoryAiAssistChatStore()), results = results, parts = listOf(worker, observer))
        client = scope.p7Client(host)
        val ids = listOf(First, Second, third)
        for (id in ids) start(request.copy(jobId = id))
        steps(3)
        answer = { AiAssistPiece("uno", chargedMicros = 7) }
        if (rollback) assertTrue(runCatching { steps() }.exceptionOrNull() is IOException)
        active = true
        val error = runCatching { if (public) host.cancelAll() else worker.cancelAll() }.exceptionOrNull()
        active = false
        assertEquals(public, lastPart == 1)
        assertEquals(fault != "none", hit)
        assertTrue(third in visited)
        assertTrue(jobs.get(NotesP7, third)!!.released)
        if (rollback || fault != "none") assertNotNull(error) else assertNull(error)
        if (rollback) {
          val pending = results.transcriptionSettlements.pending(calls.single().attemptId)!!.proposed
          assertTrue(pending.released && pending.chunks.isEmpty() && pending.request == null)
        }
        refuse = false
        repeat(2) { restart(true); worker.runWorker() }
        assertTrue(ids.all { jobs.get(NotesP7, it)!!.released })
        assertEquals(if (rollback) 1 else 0, calls.size)
        assertEquals(calls.size, settled.size)
        start(request.copy(jobId = "synthetic0000004"))
        worker.runWorker()
        assertTrue(calls.takeLast(2).all { it.jobId == "synthetic0000004" })
      }
    }
  }

  @Test fun erroreDellaPrimaParteNonSaltaIlLavoratoreONascondeIlGuasto() = runTest {
    scenario {
      var called = false
      val broken = object : AiAssistHostPart() {
        override val feature = AiAssistFeature("assist_prova", "prova", 1, setOf(1), "prova", results = true)
        override fun cancelAll() {
          called = true
          throw IOException("dettaglio sintetico")
        }
      }
      host = AiAssistHost(AiAssistExecutor { _, _ -> }, consent, scope = scope, io = StandardTestDispatcher(scope.testScheduler),
        texts = AiAssistTextChats(InMemoryAiAssistChatStore()), results = results, parts = listOf(broken, worker))
      client = scope.p7Client(host)
      start()
      val held = (results.admit(NotesP7, AiAssistResult.KindTranscript, 128, "transcribe")
        as AiAssistResultAdmission.Admitted).reservation
      val error = runCatching { host.cancelAll() }.exceptionOrNull()
      assertTrue(called && row().released && !held.active)
      assertTrue(error is IllegalStateException && error.cause == null)
      assertFalse(error?.message.orEmpty().contains("dettaglio sintetico"))
      restart(true)
      worker.runWorker()
      assertTrue(calls.isEmpty())
    }
  }

  @Test fun ritiroIndividualePrimaDiRileggereLaProposta() = runTest {
    scenario {
      var down = false
      val db = object : AiAssistTranscribeJobs by jobs {
        override fun get(packageName: String, jobId: String): AiAssistTranscribeJob? {
          if (down) throw IOException()
          return jobs.get(packageName, jobId)
        }
        override fun put(job: AiAssistTranscribeJob, settlement: String?) {
          if (settlement != null) {
            down = true
            throw IOException()
          }
          jobs.put(job, settlement)
        }
      }
      worker = AiAssistTranscriptionHost(db, cloud, temps, events) { now }
      host = scope.p7Host(worker, consent, results)
      client = scope.p7Client(host)
      start()
      start(request.copy(jobId = Second))
      steps(2)
      answer = { AiAssistPiece("uno", chargedMicros = 7) }
      assertTrue(runCatching { steps() }.exceptionOrNull() is IOException)
      assertTrue(runCatching { client.cancelTranscription(First) }.exceptionOrNull() is IOException)
      val proof = results.transcriptionSettlements.pending(calls.single().attemptId)!!.proposed
      assertTrue(proof.released && proof.request == null && proof.chunks.isEmpty())
      restart(true)
      worker.runWorker()
      assertTrue(row().released && row().chunks.isEmpty())
      assertEquals(7L, row().receipt.spentMicros)
      assertEquals(listOf(First, Second, Second), calls.map { it.jobId })
    }
  }
}

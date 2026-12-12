package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class R38P36aFinalCommitTest {
  private class Ledger(val rig: RecoveryRig) : AiAssistTranscribeJobs by rig.jobs {
    val commits = mutableListOf<String>()
    var last = "ok"
    var unreadable = false
    var noList = false
    private var missAck = false

    override fun all(): List<AiAssistTranscribeJob> {
      if (noList) throw IOException()
      return rig.jobs.all()
    }

    override fun get(packageName: String, jobId: String): AiAssistTranscribeJob? {
      if (jobId == First && (unreadable || missAck)) {
        missAck = false
        throw IOException("lettura")
      }
      return rig.jobs.get(packageName, jobId)
    }

    override fun put(job: AiAssistTranscribeJob, settlement: String?) {
      val id = settlement?.let { rig.jobs.get(job.packageName, job.jobId)!!.attempt!!.attemptId }
      val final = id != null && job.jobId == First && job.state == "done"
      if (final && last == "rollback") {
        missAck = true
        throw IOException("rollback")
      }
      rig.jobs.put(job, settlement)
      if (id != null) {
        check(id !in commits)
        commits.add(id)
      }
      if (final && last != "ok") {
        missAck = last == "lost"
        throw IOException("conferma")
      }
    }

    fun open() = with(rig) {
      results = AiAssistResultRegistry("dev.pampa.pampai.ai.result", root, index, { 71 }, clock = { now })
      worker = AiAssistTranscriptionHost(this@Ledger, cloud, temps, events) { now }
      host = scope.p7Host(worker, consent, results)
      client = scope.p7Client(host)
    }
  }

  private suspend fun RecoveryRig.lastCommit(db: Ledger, mode: String, partial: Boolean): String? {
    db.open()
    start()
    answer = { AiAssistPiece("pezzo", chargedMicros = 7) }
    steps(2)
    val old = if (partial) state(true).result!!.id else null
    db.last = mode
    val failure = runCatching { steps() }.exceptionOrNull()
    assertEquals(mode in setOf("lost", "rollback"), failure is IOException)
    assertEquals(mode != "rollback", row().finished)
    assertEquals(if (mode == "rollback") 1 else 2, db.commits.size)
    return old
  }

  @Test fun ilRitiroCollettivoRiguardaSoloLavoriAncoraAperti() = runTest {
    for (public in listOf(false, true)) for (partial in listOf(true, false)) {
      for (mode in listOf("lost", "rollback", "ok", "confirm")) scenario {
        val db = Ledger(this)
        val old = lastCommit(db, mode, partial)
        repeat(2) { if (public) host.cancelAll() else worker.cancelAll() }
        assertTrue(results.transcriptionSettlements.pending().isEmpty())
        repeat(2) { db.open(); worker.runWorker() }
        assertEquals(2, calls.size)
        assertEquals(calls.map { it.attemptId }, db.commits)
        assertEquals(14L, row().receipt.spentMicros)
        if (mode == "rollback") {
          assertEquals("cancelled", row().state)
          assertTrue(row().released && row().chunks.isEmpty())
          old?.let { denied(it) }
        } else {
          assertEquals("done", row().state)
          assertEquals(2, row().chunks.size)
          old?.let { assertNotNull(results.info(it, 71)) }
          val final = state()
          assertTrue(read(final).complete)
          assertNotEquals(old, final.result!!.id)
          host.cancelAll()
          db.open()
          assertEquals(final.result.id, state().result?.id)
        }
        start(request.copy(jobId = Second))
        worker.runWorker()
        assertEquals("done", client.transcriptionStatus(Second).state)
        assertEquals(listOf(First, First, Second, Second), calls.map { it.jobId })
      }
    }
  }

  @Test fun fincheMancaIlRiscontroPreservaIlParzialeEBloccaGliInvii() = runTest {
    for (lostList in listOf(false, true)) for (mode in listOf("lost", "rollback")) scenario {
      val db = Ledger(this)
      val old = lastCommit(db, mode, true)!!
      val third = "synthetic0000003"
      val first = row()
      jobs.put(first.copy(jobId = third, state = "queued", request = request.copy(jobId = third),
        receipt = AiAssistTranscriptionReceipt("EUR"), chunks = emptyList(), resultId = null, partialAt = null,
        attempt = null, finishedAt = null, control = AiAssistTranscribeControl()))
      db.unreadable = true
      db.noList = lostList
      repeat(2) {
        assertTrue(runCatching { host.cancelAll() }.exceptionOrNull() is IllegalStateException)
        assertTrue(results.open(old, 71).readText().contains("pezzo"))
        assertTrue(runCatching { worker.runWorker() }.exceptionOrNull() is IOException)
        assertEquals(2, calls.size)
      }
      if (!lostList) assertTrue(jobs.get(NotesP7, third)!!.released)
      db.noList = false
      db.unreadable = false
      repeat(2) { db.open(); worker.runWorker() }
      assertTrue(jobs.get(NotesP7, third)!!.released)
      assertEquals(2, db.commits.size)
      assertEquals(2, calls.size)
      assertEquals(14L, row().receipt.spentMicros)
      if (mode == "lost") assertTrue(read(state()).complete)
      else assertTrue(row().released && row().state == "cancelled")
    }
  }

  @Test fun ritiroIndividualeERevocaRestanoEfficaciAncheSulDefinitivo() = runTest {
    for (reason in listOf("job", "app", "transcribe")) scenario {
      val db = Ledger(this)
      val old = lastCommit(db, "lost", true)!!
      if (reason == "job") client.cancelTranscription(First)
      else host.setNeedConsent(NotesP7, reason, AiAssistConsentState.Denied)
      repeat(2) { db.open(); worker.runWorker() }
      denied(old)
      assertEquals(2, calls.size)
      assertEquals(2, db.commits.size)
      assertEquals(14L, row().receipt.spentMicros)
      assertTrue(row().released && row().chunks.isEmpty())
    }
  }
}

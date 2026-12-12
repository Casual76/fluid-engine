package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.EOFException
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class R38P36aReturnTest {
  private class Database(val rig: RecoveryRig) : AiAssistTranscribeJobs by rig.jobs {
    val proposals = mutableListOf<String>()
    val commits = mutableListOf<String>()
    var read: () -> Unit = {}
    var before: (AiAssistTranscribeJob, String?) -> Unit = { _, _ -> }
    var after: (AiAssistTranscribeJob, String?) -> Unit = { _, _ -> }
    override fun get(packageName: String, jobId: String): AiAssistTranscribeJob? {
      read()
      return rig.jobs.get(packageName, jobId)
    }
    override fun put(job: AiAssistTranscribeJob, settlement: String?) {
      val id = settlement?.let { rig.jobs.get(job.packageName, job.jobId)!!.attempt!!.attemptId }
      if (id != null) proposals.add(id)
      before(job, settlement)
      rig.jobs.put(job, settlement)
      if (id != null) commits.add(id)
      after(job, settlement)
    }
    fun open() = with(rig) {
      results = AiAssistResultRegistry("dev.pampa.pampai.ai.result", root, index, { 71 }, clock = { now })
      worker = AiAssistTranscriptionHost(this@Database, cloud, temps, events) { now }
      host = scope.p7Host(worker, consent, results)
      client = scope.p7Client(host)
    }
  }

  @Test fun ilRiscontroPrecedeEntrambeLeLetture() = runTest {
    for (n in 1..2) for (withdraw in listOf(false, true)) {
      for (mode in listOf("zero", "paid", "veto", "http", "app", "lost", "missing", "undated")) scenario {
        val db = Database(this)
        db.open()
        start(request.copy(onWordsQuota = "wait"))
        steps()
        val quota = mode in listOf("http", "app", "missing", "undated")
        val end = now + if (mode == "undated") 60_000 else 900_000
        var reads = 0
        answer = {
          if (withdraw) host.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Denied)
          db.read = { if (++reads == n) throw IOException("lettura") }
          when (mode) {
            "zero", "paid" -> AiAssistPiece("uno", chargedMicros = if (mode == "zero") 0 else 7)
            "veto" -> throw AiAssistNotDispatched()
            "http" -> throw AiAssistCloudFailure.response(429, null, 0, end)
            "app" -> throw AiAssistCloudFailure.response(200, 429, 7, end)
            "missing" -> throw AiAssistCloudFailure.response(429, null, null, end)
            "undated" -> throw AiAssistCloudFailure.response(200, 429, 0, null)
            else -> throw EOFException()
          }
        }
        assertTrue(runCatching { steps() }.exceptionOrNull() is IOException)
        assertTrue(reads >= n)
        assertTrue(db.proposals.isEmpty())
        val id = calls.single().attemptId
        assertEquals(id, row().attempt!!.attemptId)
        db.read = { throw IOException() }
        assertTrue(runCatching { worker.runWorker() }.exceptionOrNull() is IOException)
        assertEquals(1, calls.size)
        db.read = {}
        now += 1_000
        repeat(2) { db.open(); worker.sweep() }
        val record = row()
        assertEquals(listOf(id), db.commits)
        assertEquals(db.commits, db.proposals)
        val uncertain = mode in listOf("lost", "missing")
        assertEquals(when {
          mode == "veto" -> "NOT_DISPATCHED"
          uncertain -> "MAY_HAVE_DISPATCHED"
          else -> "RESPONSE_RECEIVED"
        }, settled.single())
        assertEquals(if (uncertain) 11L else if (mode in listOf("app", "paid")) 7L else 0L, record.receipt.spentMicros)
        assertEquals(if (uncertain) 11L else 0L, record.receipt.uncertainMicros)
        assertEquals(0L, record.receipt.reservedMicros)
        if (quota) {
          val limit = record.control.quotas.getValue(paid.route)
          assertEquals(end, limit.checkAt)
          assertEquals(end.takeUnless { mode == "undated" }, limit.eligibleAt)
        }
        if (withdraw) {
          assertTrue(record.released && record.chunks.isEmpty() && record.segments.isEmpty() && record.resultId == null)
          if (quota) {
            host.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Allowed)
            answer = { AiAssistPiece("due", chargedMicros = 7) }
            start(request.copy(jobId = Second, onWordsQuota = "wait"))
            now = end - 1
            restart(true)
            worker.runWorker()
            assertEquals(1, calls.size)
            now++
            worker.runWorker()
            assertEquals(listOf(First, Second, Second), calls.map { it.jobId })
          }
        } else if (mode in listOf("paid", "zero")) assertEquals("uno", read(state(true)).text)
      }
    }
  }

  @Test fun ilRitornoATValeAnchePerUnCommitConfermatoPiuTardi() = runTest {
    for (recovery in listOf(false, true)) for (ack in listOf("lostRead", "lost", "ok")) {
      for (offset in listOf(0L, -1L, 2L)) for (failEnd in listOf(false, true)) scenario {
        val db = Database(this)
        db.open()
        start()
        steps()
        val end = row().expiresAt
        now += 3000
        answer = { AiAssistPiece("uno", chargedMicros = 7) }
        if (recovery) {
          db.before = { _, outcome -> if (outcome != null) throw IOException() }
          assertTrue(runCatching { steps() }.exceptionOrNull() is IOException)
          assertTrue(db.commits.isEmpty())
        }
        var finalizations = 0
        db.before = { j, outcome ->
          if (outcome == null && j.reason == "expired") {
            finalizations++
            if (failEnd && finalizations == 1) throw IOException("finalizzazione")
          }
        }
        now = end - 1
        db.after = { _, outcome ->
          if (outcome != null) {
            assertEquals(end - 1, now)
            now = end + offset
            if (ack == "lostRead") db.read = { throw IOException() }
            if (ack != "ok") throw IOException("conferma")
          }
        }
        val error = runCatching { if (recovery) worker.sweep() else steps() }.exceptionOrNull()
        assertEquals(ack == "lostRead" || failEnd && offset >= 0, error is IOException)
        assertEquals(listOf(calls.single().attemptId), db.commits)
        db.read = {}
        db.after = { _, _ -> }
        if (ack == "lostRead" && failEnd && offset >= 0) {
          assertTrue(runCatching { worker.sweep() }.exceptionOrNull() is IOException)
        }
        repeat(2) { db.open(); worker.sweep() }
        assertEquals(7L, row().receipt.spentMicros)
        assertEquals("uno", row().chunks.single().text)
        if (offset >= 0) {
          assertEquals("expired", row().reason)
          assertEquals(if (failEnd) 2 else 1, finalizations)
        }
        worker.runWorker()
        assertEquals(if (offset >= 0) listOf(0) else listOf(0, 1), calls.map { it.index })
        assertEquals(calls.map { it.attemptId }, db.commits)
      }
    }
  }

  @Test fun ritiroDellaRispostaNonAncoraPropostaConLettureBloccate() = runTest {
    for (mode in listOf("job", "host", "need", "app")) scenario {
      val db = Database(this)
      db.open()
      start()
      steps(2)
      val old = state(true).result!!.id
      val spent = row().receipt.spentMicros
      answer = {
        db.read = { throw IOException() }
        AiAssistPiece("due", chargedMicros = 7L)
      }
      assertTrue(runCatching { steps() }.exceptionOrNull() is IOException)
      val error = runCatching {
        when (mode) {
          "job" -> client.cancelTranscription(First)
          "host" -> host.cancelAll()
          "app" -> host.setAppConsent(NotesP7, AiAssistConsentState.Denied)
          else -> host.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Denied)
        }
      }.exceptionOrNull()
      if (mode == "job" || mode == "host") assertNotNull(error) else assertNull(error)
      assertNull(results.info(old, 71))
      assertNull(results.regrant(NotesP7, old))
      db.read = {}
      repeat(2) { db.open(); worker.sweep() }
      assertTrue(row().released && row().chunks.isEmpty() && row().segments.isEmpty() && row().resultId == null)
      assertEquals(spent + 7, row().receipt.spentMicros)
      assertEquals(0L, row().receipt.uncertainMicros)
      assertEquals(calls.map { it.attemptId }, db.commits)
    }
  }

  @Test fun confermaDiUnAltraRigaNonVieneFinalizzata() = runTest {
    scenario {
      val db = Database(this)
      db.open()
      start()
      steps()
      val end = row().expiresAt
      now = end - 1
      db.after = { _, outcome -> if (outcome != null) {
        now = end
        db.read = { throw IOException() }
        throw IOException()
      } }
      assertTrue(runCatching { steps() }.exceptionOrNull() is IOException)
      db.read = {}
      db.after = { _, _ -> }
      val other = row().copy(createdAt = now, expiresAt = now + 60_000, state = "queued", chunks = emptyList(),
        receipt = AiAssistTranscriptionReceipt("EUR"))
      jobs.put(other)
      db.open()
      worker.sweep()
      assertEquals(other, row())
      assertEquals(1, db.commits.size)
    }
  }
}

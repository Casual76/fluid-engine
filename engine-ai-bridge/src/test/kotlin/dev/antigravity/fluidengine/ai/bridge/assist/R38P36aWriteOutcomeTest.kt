package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class R38P36aWriteOutcomeTest {
  private enum class LastWrite(val saved: Boolean, val reads: Boolean, val third: Boolean = false) {
    RolledBack(false, true),
    Committed(true, false),
    Unknown(false, false),
    ThirdCommitted(true, false, true),
    ThirdUnknown(false, false, true),
    ThirdRolledBack(false, true, true),
  }

  private class Ledger(val rig: RecoveryRig, val last: LastWrite) : AiAssistTranscribeJobs by rig.jobs {
    val proposals = mutableListOf<String>()
    val commits = mutableListOf<String>()
    val verified = mutableListOf<String>()
    var checking = false
    var offline = false
    var noList = false
    var otherAttempt = false
    var lists = 0

    private fun snapshot(row: AiAssistTranscribeJob) = row.copy(receipt = row.receipt.copy(),
      attempt = row.attempt?.copy(), chunks = row.chunks.map { it.copy() }, control = row.control.copy())

    override fun all(): List<AiAssistTranscribeJob> {
      if (noList) throw IOException("elenco")
      if (checking) {
        check(Thread.holdsLock(this))
        lists++
      }
      return rig.jobs.all().reversed().map {
        val copy = snapshot(it)
        if (otherAttempt && it.jobId == First) copy.copy(attempt = copy.attempt!!.copy(attemptId = "synthetic0000009"))
        else copy
      }
    }

    override fun get(packageName: String, jobId: String): AiAssistTranscribeJob? {
      if (offline && jobId == First) throw IOException("lettura")
      val row = rig.jobs.get(packageName, jobId)?.let(::snapshot)
      if (!checking && jobId == First && proposals.isNotEmpty()) row?.attempt?.let { verified.add(it.attemptId) }
      return row
    }

    override fun put(job: AiAssistTranscribeJob, settlement: String?) {
      val id = settlement?.let { rig.jobs.get(job.packageName, job.jobId)!!.attempt!!.attemptId }
      val closing = job.jobId == First && job.state == "done" && id != null
      if (closing) {
        proposals.add(checkNotNull(id))
        val finalWrite = proposals.size == if (last.third) 3 else 2
        offline = finalWrite && !last.reads
        if (!finalWrite || !last.saved) throw IOException("rollback")
      }
      rig.jobs.put(snapshot(job), settlement)
      if (id != null) {
        check(id !in commits)
        commits.add(id)
      }
      if (closing) throw IOException("conferma persa")
    }

    fun open() = with(rig) {
      results = AiAssistResultRegistry("dev.pampa.pampai.ai.result", root, index, { 71 }, limits = limits, clock = { now })
      results.sweep(startup = true)
      worker = AiAssistTranscriptionHost(this@Ledger, cloud, temps, events) { now }
      host = scope.p7Host(worker, consent, results)
      client = scope.p7Client(host)
    }
  }

  private fun RecoveryRig.verifyAccess(ids: List<String>, expected: Boolean) {
    val views = ids.map { id ->
      val info = results.info(id, 71)
      val read = runCatching { results.open(id, 71).readText() }
      val grant = results.regrant(NotesP7, id)
      if (read.isSuccess) {
        val part = AiAssistTranscriptionResult.parse(read.getOrThrow())
        assertFalse(part.complete)
        assertEquals("primo", part.chunks.single().text)
      }
      assertTrue(runCatching { results.open(id, 72) }.isFailure)
      listOf(info != null, read.isSuccess, grant != null)
    }
    assertEquals(List(ids.size) { List(3) { expected } }, views)
  }

  private fun RecoveryRig.freeSlots(): Int {
    val held = List(3) { results.admit(NotesP7, AiAssistResult.KindTranscript, 1, "transcribe") }
      .filterIsInstance<AiAssistResultAdmission.Admitted>()
    held.forEach { it.reservation.close() }
    return held.size
  }

  private suspend fun RecoveryRig.prepare(db: Ledger): List<String> {
    limits = AiAssistResultLimits(maxPerApp = 3)
    db.open()
    start()
    answer = { a ->
      val text = if (a.index == 0) "primo" else "ultimo"
      AiAssistPiece(text, listOf(AiAssistTimedSegment(0, 900, text, listOf(AiAssistTimedWord(text, 1, 850)))),
        language = "it", chargedMicros = 7L, timing = "word")
    }
    steps(2)
    val first = state(true).result!!.id
    now += 60_001
    val ids = listOf(first, state(true).result!!.id)
    assertNotEquals(ids.first(), ids.last())
    verifyAccess(ids, true)
    assertEquals(0, freeSlots())
    assertTrue(runCatching { steps() }.exceptionOrNull() is IOException)
    val id = calls.last().attemptId
    assertEquals(listOf(id, id), db.proposals)
    if (db.last.third || db.last.reads) assertEquals(List(3) { id }, db.verified)
    if (db.last.third) {
      assertTrue(runCatching { worker.sweep() }.exceptionOrNull() is IOException)
      assertEquals(List(3) { id }, db.proposals)
    }
    assertEquals(db.last.saved, row().finished)
    assertEquals(if (db.last.saved) 14L else 7L, row().receipt.spentMicros)
    assertEquals(2, results.transcriptionSettlements.pending(id)!!.proposed.chunks.size)
    db.checking = true
    return ids
  }

  private fun onAnotherThread(block: () -> Unit) {
    val start = CountDownLatch(1)
    val task = FutureTask<Unit> { check(start.await(5, TimeUnit.SECONDS)); block() }
    val actor = thread(isDaemon = true) { task.run() }
    start.countDown()
    try { task.get(10, TimeUnit.SECONDS) } finally { actor.join(5_000) }
    assertFalse(actor.isAlive)
  }

  @Test fun soloIlRollbackVerificatoDellUltimaScritturaPermetteIlRitiroImmediato() = runTest {
    for (last in LastWrite.entries) for (public in listOf(false, true)) for (loseList in listOf(false, true)) scenario {
      val db = Ledger(this, last)
      val ids = prepare(db)
      db.offline = true
      val id = calls.last().attemptId
      val generation = row().createdAt
      onAnotherThread {
        repeat(2) { pass ->
          db.noList = pass == 1 && loseList
          val error = runCatching { if (public) host.cancelAll() else worker.cancelAll() }.exceptionOrNull()
          if (public) assertTrue(error is IllegalStateException && error.cause == null) else assertTrue(error is IOException)
          verifyAccess(ids, !last.reads)
          val volatile = results.transcriptionSettlements.pending(id)!!.proposed
          if (last.reads) {
            assertTrue(volatile.released && volatile.chunks.isEmpty() && volatile.segments.isEmpty())
            assertNull(volatile.request)
            assertNull(volatile.audio)
            assertNull(volatile.language)
            assertEquals(3, freeSlots())
          } else {
            assertEquals(2, volatile.chunks.size)
            assertEquals(if (public) 1 else 0, freeSlots())
          }
          assertEquals(14L, volatile.receipt.spentMicros)
          assertEquals(generation, results.transcriptionSettlements.retiring()[NotesP7 to First])
          assertEquals(if (last.saved) 2 else 1, row().chunks.size)
          assertEquals(if (last.saved) 2 else 1, db.commits.size)
        }
      }
      assertEquals(if (loseList) 1 else 2, db.lists)
      db.offline = false
      db.noList = false
      repeat(2) {
        db.open()
        worker.runWorker()
        verifyAccess(ids, last.saved)
        if (last.saved) assertEquals(listOf("primo", "ultimo"), read(state()).chunks.map { it.text })
        else assertTrue(row().released && row().chunks.isEmpty())
        assertTrue(results.transcriptionSettlements.pending().isEmpty())
        assertTrue(results.transcriptionSettlements.retiring().isEmpty())
        assertEquals(14L, row().receipt.spentMicros)
        assertEquals(0L, row().receipt.uncertainMicros)
        assertEquals(2, calls.size)
        assertEquals(calls.map { it.attemptId }, db.commits)
        assertEquals(List(2) { "RESPONSE_RECEIVED" }, settled)
      }
    }
  }

  @Test fun ilTentativoElencatoDeveEssereQuelloRiletto() = runTest {
    for (mismatch in listOf("attempt", "noList", "same")) scenario {
      val db = Ledger(this, LastWrite.RolledBack)
      val ids = prepare(db)
      db.offline = true
      db.otherAttempt = mismatch == "attempt"
      db.noList = mismatch == "noList"
      assertTrue(runCatching { worker.cancelAll() }.exceptionOrNull() is IOException)
      verifyAccess(ids, mismatch != "same")
      val proof = results.transcriptionSettlements.pending().single()
      assertEquals(if (mismatch == "same") 0 else 2, proof.proposed.chunks.size)
      db.otherAttempt = false
      db.noList = false
      assertTrue(runCatching { worker.cancelAll() }.exceptionOrNull() is IOException)
      verifyAccess(ids, false)
      db.offline = false
      db.open()
      worker.runWorker()
      assertTrue(row().released)
      assertEquals(2, db.commits.size)
    }
  }

  @Test fun unaRigaSostitutivaNonEUnaConfermaDelVecchioTentativo() = runTest {
    for (last in LastWrite.entries) for (missing in listOf(false, true)) scenario {
      val db = Ledger(this, last)
      val ids = prepare(db)
      val old = row()
      val prior = db.commits.toList()
      val proposal = results.transcriptionSettlements.pending().single().proposed
      val chunks = proposal.chunks.map { it.copy(text = "nuovo") }
      now++
      val kind = AiAssistResult.KindTranscript
      val new = AiAssistTranscriptionResult(First, true, 120002, null, "unknown", chunks, emptyList())
      val file = results.newFile(kind).apply { writeText(new.json()) }
      val ref = results.publish(NotesP7, kind, "application/json", file, opId = First, need = "transcribe")
      val replacement = old.copy(createdAt = now, state = "done", finishedAt = now, attempt = null,
        chunks = chunks, segments = emptyList(), resultId = ref.id, partialAt = null,
        control = AiAssistTranscribeControl(), receipt = old.receipt.copy(spentMicros = 20, reservedMicros = 0))
      jobs.put(replacement)
      db.offline = true
      db.noList = missing
      repeat(2) {
        assertTrue(runCatching { host.cancelAll() }.exceptionOrNull() is IllegalStateException)
        assertNotNull(results.info(ref.id, 71))
        assertTrue(results.open(ref.id, 71).readText().contains("nuovo"))
        assertEquals(ref.id, results.regrant(NotesP7, ref.id)?.id)
        assertEquals(replacement, row())
        assertEquals(2, results.transcriptionSettlements.pending().single().proposed.chunks.size)
        db.noList = false
      }
      db.offline = false
      repeat(2) {
        db.open()
        worker.runWorker()
        verifyAccess(ids, false)
        assertEquals(ref.id, state().result?.id)
        assertEquals(20L, row().receipt.spentMicros)
        assertEquals(prior, db.commits)
        assertEquals(2, calls.size)
      }
    }
  }

  @Test fun laLetturaPuntualeDellaVisitaRisolveAncheUnEsitoPrimaIgnoto() = runTest {
    for (last in LastWrite.entries) for (public in listOf(false, true)) scenario {
      val db = Ledger(this, last)
      val ids = prepare(db)
      db.offline = false
      repeat(2) { if (public) host.cancelAll() else worker.cancelAll() }
      verifyAccess(ids, last.saved)
      assertEquals(last.saved, row().state == "done")
      assertEquals(!last.saved, row().released)
      assertEquals(14L, row().receipt.spentMicros)
      assertTrue(results.transcriptionSettlements.pending().isEmpty())
      assertEquals(calls.map { it.attemptId }, db.commits)
    }
  }
}

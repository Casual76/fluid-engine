package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class R38P36aReleaseVisitTest {
  private class Ledger(val rig: RecoveryRig) : AiAssistTranscribeJobs by rig.jobs {
    var lose = false
    var rollback = false
    var readBlocked = false
    var listBlocked = false
    var unavailableReads = 0
    var reversed = false

    override fun all(): List<AiAssistTranscribeJob> {
      if (listBlocked) throw IOException("elenco")
      val rows = rig.jobs.all().map { it.copy(receipt = it.receipt.copy()) }
      return if (reversed) rows.reversed() else rows
    }

    override fun get(packageName: String, jobId: String): AiAssistTranscribeJob? {
      if (readBlocked && jobId == First) {
        unavailableReads++
        throw IOException("rilettura")
      }
      return rig.jobs.get(packageName, jobId)?.copy()
    }

    override fun put(job: AiAssistTranscribeJob, settlement: String?) {
      if (lose && job.jobId == First && job.released) {
        lose = false
        if (!rollback) rig.jobs.put(job, settlement)
        readBlocked = true
        throw IOException("esito non restituito")
      }
      rig.jobs.put(job, settlement)
    }

    fun open() = with(rig) {
      worker = AiAssistTranscriptionHost(this@Ledger, cloud, temps, events) { now }
      host = scope.p7Host(worker, consent, results)
      client = scope.p7Client(host)
    }
  }

  private fun RecoveryRig.views(ids: List<String>, accessible: Boolean) {
    val resultsSeen = ids.map { id ->
      val info = results.info(id, 71)
      val file = runCatching { results.open(id, 71).readText() }
      val renewed = results.regrant(NotesP7, id)
      if (file.isSuccess) assertEquals("parziale", AiAssistTranscriptionResult.parse(file.getOrThrow()).chunks.single().text)
      assertTrue(runCatching { results.open(id, 72) }.isFailure)
      listOf(info != null, file.isSuccess, renewed != null)
    }
    assertEquals(List(ids.size) { List(3) { accessible } }, resultsSeen)
  }

  private suspend fun RecoveryRig.prepare(db: Ledger, operation: String): List<String> {
    db.open()
    start()
    answer = { AiAssistPiece("parziale", chargedMicros = 7) }
    steps(2)
    val first = state(true).result!!.id
    now += 60_001
    val current = state(true).result!!.id
    assertNotEquals(first, current)
    val ids = listOf(first, current)
    views(ids, true)
    if (operation == "release") steps()
    db.lose = true
    val failure = runCatching {
      when (operation) {
        "release" -> client.releaseTranscription(First)
        "cancel" -> client.cancelTranscription(First)
        else -> {
          answer = { throw AiAssistCloudFailure.billed(400, 7) }
          steps()
        }
      }
    }.exceptionOrNull()
    assertTrue(failure is IOException && db.unavailableReads > 0)
    return ids
  }

  @Test fun rilascioConfermatoDallaVisitaChiudeGliIdSenzaRiaprireIlSaldo() = runTest {
    for (public in listOf(false, true)) for (operation in listOf("release", "cancel", "billed")) {
      for (restore in listOf(false, true)) for (reverse in listOf(true, false)) scenario {
        val db = Ledger(this)
        db.reversed = reverse
        db.open()
        start(request.copy(jobId = Second))
        worker.runWorker()
        val neighbour = client.transcriptionStatus(Second)
        val ids = prepare(db, operation)
        val saved = row()
        assertTrue(saved.finished && saved.released && saved.attempt == null && saved.chunks.isEmpty())
        val count = if (operation == "cancel") 3 else 4
        assertEquals(count, settled.size)
        db.readBlocked = !restore
        repeat(2) {
          if (public) host.cancelAll() else worker.cancelAll()
          views(ids, false)
          assertTrue(read(neighbour).complete)
          assertEquals(saved, row())
          assertEquals(count, settled.size)
        }
        db.readBlocked = false
        repeat(2) {
          restart(true)
          worker.runWorker()
          views(ids, false)
          assertTrue(read(neighbour).complete)
          assertTrue(results.transcriptionSettlements.pending().isEmpty())
          assertEquals(count, calls.size)
          assertEquals(count, settled.size)
          assertEquals(if (operation == "cancel") 7L else 14L, row().receipt.spentMicros)
        }
      }
    }
  }

  @Test fun rollbackDelRilascioNonCancellaIlDefinitivo() = runTest {
    for (public in listOf(true, false)) scenario {
      val db = Ledger(this)
      db.rollback = true
      val ids = prepare(db, "release")
      assertTrue(row().finished && !row().released)
      views(ids, true)
      repeat(2) {
        if (public) host.cancelAll() else worker.cancelAll()
        views(ids, true)
      }
      db.readBlocked = false
      restart(true)
      assertTrue(read(state()).complete)
      assertEquals(2, calls.size)
      assertEquals(2, settled.size)
    }
  }

  @Test fun unaVisitaSenzaElencoNonPerdeIlRilascioDaCompletare() = runTest {
    scenario {
      val db = Ledger(this)
      val ids = prepare(db, "release")
      db.listBlocked = true
      assertTrue(runCatching { host.cancelAll() }.exceptionOrNull() is IllegalStateException)
      db.listBlocked = false
      worker.cancelAll()
      views(ids, false)
      assertTrue(row().released)
      assertEquals(2, settled.size)
    }
  }

  @Test fun ilRitiroLocaleESelettivoAncheConUnNuovoRiferimentoDellaStessaChiave() = runTest {
    scenario {
      val db = Ledger(this)
      val ids = prepare(db, "release")
      val kind = AiAssistResult.KindTranscript
      // Un altro ID appena pubblicato per la stessa chiave, estraneo alla rimozione in sospeso.
      val new = results.publish(NotesP7, kind, "application/json",
        results.newFile(kind).apply { writeText("{}") }, opId = First, need = "transcribe")
      repeat(2) {
        worker.cancelAll()
        views(ids, false)
        assertEquals(new.id, results.info(new.id, 71)?.id)
        assertEquals("{}", results.open(new.id, 71).readText())
        assertNotNull(results.regrant(NotesP7, new.id))
      }
      db.readBlocked = false
      assertEquals(2, calls.size)
      assertEquals(2, settled.size)
    }
  }

  @Test fun stessaChiaveConGenerazioneDiversaPreservaIlNuovoId() = runTest {
    for (released in listOf(true, false)) scenario {
      val db = Ledger(this)
      db.rollback = !released
      val ids = prepare(db, "release")
      val old = row()
      now++
      val kind = AiAssistResult.KindTranscript
      val chunks = parts.mapIndexed { i, part ->
        AiAssistTranscriptionChunk(i, part.startMillis, part.endMillis, "done", paid.service, paid.model, "none", "nuovo")
      }
      val new = AiAssistTranscriptionResult(First, true, 120002, null, "unknown", chunks, emptyList())
      val file = results.newFile(kind).apply { writeText(new.json()) }
      val token = results.publish(NotesP7, kind, "application/json", file, opId = First, need = "transcribe")
      val replacement = old.copy(createdAt = now, finishedAt = now, released = false, chunks = chunks,
        resultId = token.id, partialAt = null, control = AiAssistTranscribeControl(), request = request,
        receipt = old.receipt.copy(spentMicros = 20))
      jobs.put(replacement)
      repeat(2) {
        worker.cancelAll()
        assertNotNull(results.info(token.id, 71))
        assertEquals("nuovo", AiAssistTranscriptionResult.parse(results.open(token.id, 71).readText()).chunks.first().text)
        assertEquals(token.id, results.regrant(NotesP7, token.id)?.id)
        assertEquals(replacement, row())
      }
      db.readBlocked = false
      restart(true)
      views(ids, false)
      assertEquals(token.id, state().result?.id)
      assertEquals(20L, row().receipt.spentMicros)
      assertEquals(2, calls.size)
    }
  }

  // Le prime due scritture possono avvenire nello stesso giro. Un get guasto dopo il
  // primo rollback obbliga invece a ripartire dalla proposta anche per la seconda.
  private class RetryLedger(val rig: RecoveryRig, val rollbacks: Int, val missedReads: Int) :
    AiAssistTranscribeJobs by rig.jobs {
    val paid = mutableListOf<String>()
    var writes = 0
    var blocked = false
    var noList = false
    var readsToFail = 0
    var rolledBack = false
    var checks = 0

    override fun all(): List<AiAssistTranscribeJob> {
      if (noList) throw IOException("elenco")
      return rig.jobs.all().map { it.copy(receipt = it.receipt.copy()) }
    }

    override fun get(packageName: String, jobId: String): AiAssistTranscribeJob? {
      if (jobId == First) {
        if (blocked) throw IOException("lettura dopo il commit")
        if (readsToFail > 0) {
          readsToFail--
          throw IOException("lettura dopo il rollback")
        }
        if (rolledBack) {
          check(rig.row().attempt!!.attemptId == rig.calls.last().attemptId)
          checks++
          rolledBack = false
        }
      }
      return rig.jobs.get(packageName, jobId)?.copy()
    }

    override fun put(job: AiAssistTranscribeJob, settlement: String?) {
      val old = rig.jobs.get(job.packageName, job.jobId)
      val id = settlement?.let { old!!.attempt!!.attemptId }
      val release = job.jobId == First && job.released
      if (release) {
        check(Thread.holdsLock(this) && old!!.createdAt == job.createdAt && !old.released)
        check(id == rig.calls.last().attemptId && job.receipt.spentMicros == 14L)
        if (++writes <= rollbacks) {
          rolledBack = true
          readsToFail = missedReads
          throw IOException("rollback")
        }
      }
      rig.jobs.put(job.copy(), settlement)
      if (id != null) {
        check(id !in paid)
        paid.add(id)
      }
      if (release) {
        blocked = true
        throw IOException("conferma persa")
      }
    }
  }

  private fun RecoveryRig.freeSlots(): Int {
    val admitted = List(limits.maxPerApp + 1) {
      results.admit(NotesP7, AiAssistResult.KindTranscript, 1, "transcribe")
    }.filterIsInstance<AiAssistResultAdmission.Admitted>()
    admitted.forEach { it.reservation.close() }
    return admitted.size
  }

  private suspend fun RecoveryRig.retryRelease(
    public: Boolean, restore: Boolean, missList: Boolean, rollbacks: Int, missedReads: Int, entry: String,
  ) {
    limits = AiAssistResultLimits(maxPerApp = 6)
    restart()
    val db = RetryLedger(this, rollbacks, missedReads)
    worker = AiAssistTranscriptionHost(db, cloud, temps, events) { now }
    host = scope.p7Host(worker, consent, results)
    client = scope.p7Client(host)
    answer = { AiAssistPiece("parziale", chargedMicros = 7L) }
    start(request.copy(jobId = Second))
    worker.runWorker()
    val neighbour = client.transcriptionStatus(Second)
    assertTrue(read(neighbour).complete)
    start()
    steps(2)
    val first = state(true).result!!.id
    now += 60_001
    val ids = listOf(first, state(true).result!!.id)
    assertNotEquals(ids.first(), ids.last())
    assertTrue(first in row().control.previousResults)
    views(ids, true)
    val third = "synthetic0000003"
    now++
    start(request.copy(jobId = third))
    steps()

    val sentAt = now
    answer = { throw AiAssistCloudFailure.response(200, 429, 7L, null) }
    assertTrue(runCatching { steps() }.exceptionOrNull() is IOException)
    assertEquals(if (missedReads > 0) 1 else minOf(2, rollbacks + 1), db.writes)
    assertEquals(0, db.readsToFail)
    if (missedReads > 0) assertEquals(if (missedReads == 1) 1 else 0, db.checks)
    while (!db.blocked) {
      assertTrue(db.writes <= rollbacks && row().attempt != null)
      val prior = db.writes
      now += 900
      assertTrue(runCatching {
        when (entry) {
          "stato" -> state()
          "worker" -> worker.runWorker()
          else -> worker.sweep()
        }
      }.exceptionOrNull() is IOException)
      assertEquals(prior + 1, db.writes)
    }
    val saved = row()
    assertEquals(rollbacks + 1, db.writes)
    assertEquals(rollbacks, db.checks)
    assertTrue(saved.finished && saved.released && saved.attempt == null && saved.chunks.isEmpty())
    assertEquals(14L, saved.receipt.spentMicros)
    assertEquals(sentAt + 60_000, saved.control.quotas.values.single().checkAt)
    val proof = results.transcriptionSettlements.pending().single()
    assertEquals(calls.last().attemptId, proof.attemptId)
    assertEquals(saved, proof.proposed)
    assertTrue(saved.segments.isEmpty() && saved.language == null && saved.request == null && saved.audio == null)
    assertTrue(saved.resultId == null && saved.control.previousResults.isEmpty())
    views(ids, true)
    val kind = AiAssistResult.KindTranscript
    val unrelated = results.publish(NotesP7, kind, "application/json",
      results.newFile(kind).apply { writeText("{}") }, opId = First, need = "transcribe")
    assertEquals(0, freeSlots())
    db.blocked = !restore
    repeat(2) { visit ->
      db.noList = visit == 0 && missList
      val error = runCatching { if (public) host.cancelAll() else worker.cancelAll() }.exceptionOrNull()
      // Nessuna lettura dello stato o sweep tra il ritiro e le verifiche di accesso.
      views(ids, db.noList)
      if (db.noList) {
        assertTrue(if (public) error is IllegalStateException else error is IOException)
        assertSame(proof, results.transcriptionSettlements.pending().single())
      } else {
        assertNull(error)
        assertTrue(ids.all { index.get(it) == null })
        assertTrue(results.transcriptionSettlements.pending().isEmpty())
        assertEquals(4, freeSlots())
      }
      assertEquals(!db.noList, jobs.get(NotesP7, third)!!.released)
      assertEquals(unrelated.id, results.info(unrelated.id, 71)?.id)
      assertEquals("{}", results.open(unrelated.id, 71).readText())
      assertNotNull(results.regrant(NotesP7, unrelated.id))
      assertTrue(read(neighbour).complete)
      assertEquals(saved, row())
      assertEquals(4, calls.size)
      assertEquals(calls.map { it.attemptId }, db.paid)
    }
    repeat(2) {
      restart(true)
      worker.runWorker()
      views(ids, false)
      assertTrue(read(neighbour).complete)
      assertEquals(saved, row())
      assertEquals(4, calls.size)
      assertEquals(List(4) { "RESPONSE_RECEIVED" }, settled)
    }
  }

  @Test fun rilascioAlPrimoGiroOAllaRipresaDopoRollbackVerificati() = runTest {
    for (count in listOf(0, 1, 2, 4)) for (public in listOf(false, true)) scenario {
      retryRelease(public, restore = false, missList = false, count, 0, "sweep")
    }
  }

  @Test fun stessoSecondoCommitAncheSeIlControlloDelPrimoRollbackRiesce() = runTest {
    for (missed in listOf(2, 1)) for (public in listOf(false, true)) for (missing in listOf(false, true)) scenario {
      retryRelease(public, restore = true, missing, rollbacks = 1, missed, "stato")
    }
  }

  @Test fun quotaOriginaleESoliIdDelRilascioAllaPrimaVisitaUtile() = runTest {
    for (entry in listOf("stato", "worker", "sweep")) for (public in listOf(false, true)) {
      for (restore in listOf(false, true)) for (missing in listOf(false, true)) scenario {
        retryRelease(public, restore, missing, rollbacks = 2, missedReads = 0, entry)
      }
    }
  }
}

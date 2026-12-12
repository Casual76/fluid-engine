package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlinx.coroutines.isActive
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class R38P36aVolatileTest {
  private val yes = AiAssistConsentState.Allowed
  private val no = AiAssistConsentState.Denied
  private fun piece() = AiAssistPiece("uno", listOf(AiAssistTimedSegment(0, 800, "uno",
    listOf(AiAssistTimedWord("uno", 10, 799)))), language = "it", chargedMicros = 7L, timing = "word")

  private class Ledger(val rig: RecoveryRig) : AiAssistTranscribeJobs by rig.jobs {
    var offline = false
    var failWrite = false
    override fun all(): List<AiAssistTranscribeJob> {
      if (offline) throw IOException("elenco")
      return rig.jobs.all()
    }
    override fun get(packageName: String, jobId: String): AiAssistTranscribeJob? {
      if (offline) throw IOException("lettura")
      return rig.jobs.get(packageName, jobId)
    }
    override fun put(job: AiAssistTranscribeJob, settlement: String?) {
      if (failWrite && settlement != null) offline = true
      if (offline) throw IOException("scrittura")
      rig.jobs.put(job, settlement)
    }
  }

  private fun RecoveryRig.install(db: Ledger, onNo: () -> Unit) {
    val gate = object : AiAssistHostPart() {
      override val feature = AiAssistFeature("assist_prova", "prova", 1, setOf(1), "prova", results = true)
      override fun consentChanged(packageName: String, need: String, consent: AiAssistConsentState) {
        if (consent == no) onNo()
      }
    }
    worker = AiAssistTranscriptionHost(db, cloud, temps, events) { now }
    host = AiAssistHost(AiAssistExecutor { _, _ -> }, consent, scope = scope, io = StandardTestDispatcher(scope.testScheduler),
      texts = AiAssistTextChats(InMemoryAiAssistChatStore()), results = results, parts = listOf(gate, worker))
    client = scope.p7Client(host)
  }

  private fun RecoveryRig.contents(): List<Int> {
    val j = row()
    val id = j.attempt!!.attemptId
    val pending = results.transcriptionSettlements
    pending.pending(id)?.proposed?.let { proposed ->
      assertEquals(14L, proposed.receipt.spentMicros)
      return listOf(proposed.chunks.sumOf { it.text.orEmpty().length }, proposed.segments.size,
        proposed.segments.sumOf { it.words.size }, if (proposed.language == null) 0 else 1)
    }
    val raw = pending.received(id)!!
    assertEquals(7L, raw.charged)
    var counts = emptyList<Int>()
    raw.deliver(j, j.attempt!!, { _, _, value ->
      counts = listOf(value.text.length, value.segments.size, value.segments.sumOf { it.words.size },
        if (value.language == null) 0 else 1)
    }, { _, _, _ -> fail("esito inatteso") })
    return counts
  }

  @Test fun ilNoPrecedeIlRitornoAncheSenzaElenco() = runTest {
    for (need in listOf("app", "transcribe")) for (again in listOf(false, true)) scenario {
      val db = Ledger(this)
      install(db) {}
      start()
      answer = { piece() }
      steps(2)
      val old = state(true).result!!.id
      answer = {
        db.offline = true
        val error = AtomicReference<Throwable?>()
        val actor = thread {
          try {
            host.setNeedConsent(NotesP7, need, no)
            if (again) host.setNeedConsent(NotesP7, need, yes)
          } catch (e: Throwable) { error.set(e) }
        }
        actor.join(5000)
        check(!actor.isAlive)
        error.get()?.let { throw it }
        piece()
      }
      assertTrue(runCatching { steps() }.exceptionOrNull() is IOException)
      assertEquals(List(4) { 0 }, contents())
      denied(old)
      db.offline = false
      repeat(2) { restart(true); worker.sweep() }
      assertTrue(row().released && row().chunks.isEmpty() && row().segments.isEmpty())
      assertEquals(14L, row().receipt.spentMicros)
      assertEquals(List(2) { "RESPONSE_RECEIVED" }, settled)
      assertEquals(2, calls.size)
    }
  }

  @Test fun ilNoInterrompeIlProprietarioAncheSenzaLetturaDelLavoro() = runTest {
    for (need in listOf("transcribe", "app")) for (quota in listOf(false, true)) scenario {
      val db = Ledger(this)
      install(db) {}
      start()
      val due = now + 90_000
      var running = true
      answer = {
        db.offline = true
        host.setNeedConsent(NotesP7, need, no)
        running = kotlin.coroutines.coroutineContext.isActive
        if (quota) throw AiAssistCloudFailure.response(200, 429, 7L, due)
        piece()
      }
      assertTrue(runCatching { steps(2) }.exceptionOrNull() is IOException)
      assertFalse(running)
      db.offline = false
      repeat(2) { restart(true); worker.sweep() }
      assertTrue(row().released && row().chunks.isEmpty())
      assertEquals(7L, row().receipt.spentMicros)
      assertEquals("RESPONSE_RECEIVED", settled.single())
      if (quota) assertEquals(due, row().control.quotas.getValue(paid.route).checkAt)
    }
  }

  @Test fun ilNoNotificatoTardiRisparmiaLaNuovaGenerazione() = runTest {
    for (need in listOf("app", "transcribe")) for (proposal in listOf(false, true)) scenario {
      val db = Ledger(this)
      val arrived = CountDownLatch(1)
      val resume = CountDownLatch(1)
      install(db) { arrived.countDown(); check(resume.await(10, TimeUnit.SECONDS)) }
      start()
      answer = { piece() }
      worker.runWorker()
      val old = state().result!!.id
      val error = AtomicReference<Throwable?>()
      val actor = thread {
        try { host.setNeedConsent(NotesP7, need, no) } catch (e: Throwable) { error.set(e) }
      }
      val partial: String
      try {
        check(arrived.await(5, TimeUnit.SECONDS))
        host.setNeedConsent(NotesP7, need, yes)
        start(request.copy(jobId = Second))
        steps(2)
        partial = client.transcriptionStatus(Second, true).result!!.id
        answer = {
          if (proposal) db.failWrite = true else db.offline = true
          piece()
        }
        assertTrue(runCatching { steps() }.exceptionOrNull() is IOException)
      } finally { resume.countDown(); actor.join(5000) }
      assertFalse(actor.isAlive)
      error.get()?.let { throw it }
      val j = jobs.get(NotesP7, Second)!!
      val pending = results.transcriptionSettlements
      if (proposal) {
        val saved = pending.pending(j.attempt!!.attemptId)!!.proposed
        assertEquals(2, saved.chunks.size)
        assertEquals(2, saved.segments.sumOf { it.words.size })
      } else {
        pending.received(j.attempt!!.attemptId)!!.deliver(j, j.attempt!!, { _, _, p ->
          assertEquals("uno", p.text)
          assertEquals("it", p.language)
          assertEquals(1, p.segments.single().words.size)
        }, { _, _, _ -> fail("esito inatteso") })
      }
      assertNotNull(results.info(partial, 71))
      denied(old)
      db.offline = false
      db.failWrite = false
      repeat(2) { restart(true); worker.runWorker() }
      val result = read(client.transcriptionStatus(Second))
      assertTrue(result.complete)
      assertEquals(2, result.chunks.size)
      assertEquals(4, calls.size)
      assertEquals(4, settled.size)
    }
  }

  @Test fun ilNuovoSiNonFaRiapparireLaCopiaDuranteLaNotifica() = runTest {
    for (need in listOf("transcribe", "app")) for (proposal in listOf(false, true)) scenario {
      val db = Ledger(this)
      val blocked = CountDownLatch(1)
      val resume = CountDownLatch(1)
      install(db) { blocked.countDown(); check(resume.await(10, TimeUnit.SECONDS)) }
      start()
      answer = { piece() }
      steps(2)
      val old = state(true).result!!.id
      answer = {
        if (proposal) db.failWrite = true else db.offline = true
        piece()
      }
      assertTrue(runCatching { steps() }.exceptionOrNull() is IOException)
      assertTrue(contents().all { it > 0 })
      val failure = AtomicReference<Throwable?>()
      val actor = thread {
        try { host.setNeedConsent(NotesP7, need, no) } catch (e: Throwable) { failure.set(e) }
      }
      try {
        check(blocked.await(5, TimeUnit.SECONDS))
        assertEquals(no, host.needConsent(NotesP7, need))
        assertEquals(List(4) { 0 }, contents())
        host.setNeedConsent(NotesP7, need, yes)
        assertEquals(yes, host.needConsent(NotesP7, need))
        assertEquals(List(4) { 0 }, contents())
      } finally { resume.countDown(); actor.join(5000) }
      assertFalse(actor.isAlive)
      failure.get()?.let { throw it }
      assertEquals(List(4) { 0 }, contents())
      db.offline = false
      db.failWrite = false
      repeat(2) { restart(true); worker.sweep() }
      denied(old)
      assertEquals(2, calls.size)
      assertEquals(14L, row().receipt.spentMicros)
      assertTrue(row().released && row().chunks.isEmpty())
      start(request.copy(jobId = Second))
      answer = { piece() }
      worker.runWorker()
      assertTrue(read(client.transcriptionStatus(Second)).complete)
    }
  }
}

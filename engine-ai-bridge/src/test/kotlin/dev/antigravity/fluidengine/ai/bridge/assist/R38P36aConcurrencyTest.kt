package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlinx.coroutines.isActive
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test

class R38P36aConcurrencyTest {
  private val yes = AiAssistConsentState.Allowed
  private val no = AiAssistConsentState.Denied

  private fun RecoveryRig.install(db: AiAssistConsentStore, first: Boolean = true, observe: (AiAssistConsentState) -> Unit) {
    val barrier = object : AiAssistHostPart() {
      override val feature = AiAssistFeature("assist_prova", "prova", 1, setOf(1), "prova", results = true)
      override fun consentChanged(packageName: String, need: String, consent: AiAssistConsentState) = observe(consent)
    }
    host = AiAssistHost(AiAssistExecutor { _, _ -> }, db, scope = scope, io = StandardTestDispatcher(scope.testScheduler),
      texts = AiAssistTextChats(InMemoryAiAssistChatStore()), results = results,
      parts = if (first) listOf(barrier, worker) else listOf(worker, barrier))
    client = scope.p7Client(host)
  }

  private fun RecoveryRig.checkId(id: String, visible: Boolean) {
    assertEquals(visible, results.info(id, 71) != null)
    assertEquals(visible, runCatching { results.open(id, 71).readText() }.isSuccess)
    assertEquals(visible, results.regrant(NotesP7, id) != null)
  }

  private fun CountDownLatch.arriva() = check(await(10, TimeUnit.SECONDS))
  private class Writer(block: () -> Unit) {
    private val error = AtomicReference<Throwable?>()
    private val task = thread { try { block() } catch (e: Throwable) { error.set(e) } }
    fun finish(rollback: Boolean = false) {
      task.join(10000)
      assertFalse(task.isAlive)
      if (rollback) assertTrue(error.get() is IllegalStateException) else error.get()?.let { throw it }
    }
  }

  @Test fun pubblicazioneInCorsoPrimaEDopoLaScritturaDellIndice() = runTest {
    for (stage in listOf(false, true)) for (partial in listOf(false, true)) for (app in listOf(false, true)) scenario {
      val need = if (app) "app" else "transcribe"
      val pending = CountDownLatch(1)
      val resume = CountDownLatch(1)
      val denied = CountDownLatch(1)
      val allowed = CountDownLatch(1)
      val seen = AtomicReference<String?>()
      fun hold() {
        pending.countDown()
        resume.arriva()
      }
      val hooked = object : AiAssistResultIndex by index {
        override fun put(record: AiAssistResultRecord) {
          index.put(record)
          if (record.opId == First) {
            seen.set(record.id)
            if (stage) hold()
          }
        }
      }
      results = AiAssistResultRegistry("dev.pampa.pampai.ai.result", root, hooked, { 71 }, clock = { now })
      install(consent) { if (it == no) denied.countDown() else allowed.countDown() }
      start()
      steps(if (partial) 2 else 3)
      val record = row()
      val delayed = object : AbstractList<AiAssistTranscriptionChunk>() {
        override val size get() = record.chunks.size
        override fun get(index: Int): AiAssistTranscriptionChunk {
          if (!stage) hold()
          return record.chunks[index]
        }
      }
      jobs.put(record.copy(chunks = delayed))
      val publisher = Writer {
        val reply = host.partMethod("transcribe_status")!!.call(NotesCaller, buildJsonObject {
          put("protocol", 5)
          put("jobId", First)
          put("partial", partial)
        }, null).response
        assertFalse("Pubblicazione di una riga revocata", "result" in reply)
      }
      var deny: Writer? = null
      var grant: Writer? = null
      try {
        pending.arriva()
        deny = Writer { host.setNeedConsent(NotesP7, need, no) }
        denied.arriva()
        if (stage) checkId(seen.get()!!, false)
        grant = Writer { host.setNeedConsent(NotesP7, need, yes) }
        allowed.arriva()
        if (stage) checkId(seen.get()!!, false)
      } finally {
        resume.countDown()
        deny?.finish()
        grant?.finish()
        publisher.finish()
      }
      seen.get()?.let { checkId(it, false) }
      restart(true)
      assertNull(state().result)
      assertTrue(row().released)
    }
  }

  @Test fun rinnovoLentoNonRestituisceUnIdRitirato() = runTest {
    for (app in listOf(false, true)) scenario {
      val need = if (app) "app" else "transcribe"
      val pending = CountDownLatch(1)
      val resume = CountDownLatch(1)
      var armed = false
      val hooked = object : AiAssistResultIndex by index {
        override fun put(record: AiAssistResultRecord) {
          if (armed) {
            armed = false
            pending.countDown()
            resume.arriva()
          }
          index.put(record)
        }
      }
      results = AiAssistResultRegistry("dev.pampa.pampai.ai.result", root, hooked, { 71 }, clock = { now })
      attach()
      start()
      worker.runWorker()
      val old = state().result!!.id
      armed = true
      val renew = Writer { assertTrue(results.regrant(NotesP7, old) == null) }
      try {
        pending.arriva()
        host.setNeedConsent(NotesP7, need, no)
        host.setNeedConsent(NotesP7, need, yes)
        checkId(old, false)
      } finally { resume.countDown(); renew.finish() }
      restart(true)
      checkId(old, false)
      assertNull(index.get(old))
    }
  }

  @Test fun ilNuovoSiNonRiapreIdDuranteLaPulizia() = runTest {
    for (app in listOf(false, true)) for (partial in listOf(false, true)) for (rollback in listOf(false, true)) scenario {
      val need = if (app) "app" else "transcribe"
      val cleanup = CountDownLatch(1)
      val resume = CountDownLatch(1)
      val granted = CountDownLatch(1)
      install(consent) { if (it == yes) granted.countDown() }
      start()
      steps(if (partial) 2 else 3)
      val id = state(partial).result!!.id
      checkId(id, true)
      before = {
        if (it.jobId == First && it.reason == "consent_revoked") {
          cleanup.countDown()
          resume.arriva()
          if (rollback) throw IOException()
        }
      }
      val deny = Writer { host.setNeedConsent(NotesP7, need, no) }
      var grant: Writer? = null
      try {
        cleanup.arriva()
        checkId(id, false)
        grant = Writer { host.setNeedConsent(NotesP7, need, yes) }
        granted.arriva()
        checkId(id, false)
      } finally {
        resume.countDown()
        deny.finish()
        grant?.finish()
      }
      start(request.copy(jobId = Second))
      worker.runWorker()
      val fresh = client.transcriptionStatus(Second).result!!.id
      repeat(2) {
        restart(true)
        checkId(id, false)
        checkId(fresh, true)
        assertEquals(fresh, client.transcriptionStatus(Second).result?.id)
      }
    }
  }

  @Test fun ritiroTardivoRisparmiaFileEPrenotazioniDelNuovoSi() = runTest {
    for (app in listOf(false, true)) for (revised in listOf(true, false)) scenario {
      val need = if (app) "app" else "transcribe"
      val reached = CountDownLatch(1)
      val resume = CountDownLatch(1)
      val db = if (revised) consent else object : AiAssistConsentStore by consent {}
      install(db, first = false) { if (it == no) { reached.countDown(); resume.arriva() } }
      start()
      worker.runWorker()
      val id = state().result!!.id
      val deny = Writer { host.setNeedConsent(NotesP7, need, no) }
      val fresh: String
      val held: AiAssistResultReservation
      try {
        reached.arriva()
        checkId(id, false)
        host.setNeedConsent(NotesP7, need, yes)
        start(request.copy(jobId = Second))
        worker.runWorker()
        fresh = client.transcriptionStatus(Second).result!!.id
        checkId(fresh, true)
        held = (results.admit(NotesP7, AiAssistResult.KindTranscript, 128, "transcribe")
          as AiAssistResultAdmission.Admitted).reservation
      } finally { resume.countDown(); deny.finish() }
      held.use { assertTrue(it.active) }
      checkId(fresh, true)
      reopen(db)
      assertEquals(fresh, client.transcriptionStatus(Second).result?.id)
    }
  }

  @Test fun diniegoPrevaleSulSiInSupportsNeed() = runTest {
    for (revised in listOf(true, false)) for (app in listOf(true, false)) scenario {
      val read = CountDownLatch(1)
      val resume = CountDownLatch(1)
      var armed = false
      val base = object : AiAssistConsentStore by consent {
        override fun supportsNeed(need: String): Boolean {
          if (armed && need == "transcribe") {
            armed = false
            read.countDown()
            resume.arriva()
          }
          return consent.supportsNeed(need)
        }
      }
      val db = if (!revised) base else object : AiAssistConsentStore by base, AiAssistTranscriptionRevisions {
        override fun transcriptionRevision(packageName: String) = consent.transcriptionRevision(packageName)
      }
      reopen(db)
      if (app) host.setNeedConsent(NotesP7, "transcribe", no)
      armed = true
      val old = Writer { host.setNeedConsent(NotesP7, "transcribe", yes) }
      try {
        read.arriva()
        host.setNeedConsent(NotesP7, if (app) "app" else "transcribe", no)
      } finally { resume.countDown(); old.finish() }
      reopen(db)
      assertEquals(no, host.needConsent(NotesP7, "transcribe"))
      assertTrue(calls.isEmpty())
    }
  }

  @Test fun diniegoDuranteUltimoCampioneDopoIlMarcatore() = runTest {
    for (revised in listOf(false, true)) for (rollback in listOf(false, true)) for (app in listOf(false, true)) scenario {
      val need = if (app) "app" else "transcribe"
      val committed = CountDownLatch(1)
      lateinit var writer: Writer
      var armed = false
      fun stale() {
        if (!armed) return
        armed = false
        writer = Writer { host.setNeedConsent(NotesP7, need, no) }
        committed.arriva()
        assertEquals(no, host.needConsent(NotesP7, need))
      }
      val base = object : AiAssistConsentStore by consent {
        override fun needConsent(packageName: String, need: String): AiAssistConsentState {
          val snapshot = consent.needConsent(packageName, need)
          if (!revised && need == "transcribe") stale()
          return snapshot
        }
        override fun setNeedConsent(packageName: String, need: String, consent: AiAssistConsentState) {
          if (rollback) throw IOException()
          this@scenario.consent.setNeedConsent(packageName, need, consent)
        }
        override fun setAppConsent(packageName: String, consent: AiAssistConsentState) {
          if (rollback) throw IOException()
          this@scenario.consent.setAppConsent(packageName, consent)
        }
      }
      val db = if (!revised) base else object : AiAssistConsentStore by base, AiAssistTranscriptionRevisions {
        override fun transcriptionRevision(packageName: String) = consent.transcriptionRevision(packageName).also { stale() }
      }
      install(db) { if (it == no) committed.countDown() }
      start()
      steps()
      after = { if (it.attempt?.dispatched == true && it.state == "transcribing") armed = true }
      steps()
      writer.finish(rollback)
      assertTrue(calls.isEmpty())
      assertEquals(listOf("NOT_DISPATCHED"), settled)
      assertEquals(0L, row().receipt.spentMicros)
      assertTrue(row().released)
      reopen(db)
      assertEquals(1, settled.size)
    }
  }

  @Test fun ilSaldoAttestatoSopravviveAllaCancellazioneDelProprietario() = runTest {
    for (who in listOf("need", "app", "cancel", "status")) for (price in listOf(0L, 7L)) {
      for (quota in listOf(false, true)) scenario {
        val deadline = now + 900_000
        start()
        answer = {
          val piece = AiAssistPiece("sintetico", chargedMicros = price)
          Writer {
            when (who) {
              "need" -> host.setNeedConsent(NotesP7, "transcribe", no)
              "app" -> host.setAppConsent(NotesP7, no)
              "cancel" -> worker.cancelAll()
              else -> worker.sweep()
            }
          }.finish()
          assertEquals(who == "status", kotlin.coroutines.coroutineContext.isActive)
          assertTrue(settled.isEmpty())
          if (quota) throw AiAssistCloudFailure.response(200, 429, price, deadline)
          piece
        }
        steps(2)
        repeat(2) { restart(true); worker.sweep() }
        val record = row()
        assertEquals(1, calls.size)
        assertEquals(listOf("RESPONSE_RECEIVED"), settled)
        assertEquals(price, record.receipt.spentMicros)
        assertEquals(0L, record.receipt.uncertainMicros)
        assertEquals(0L, record.receipt.reservedMicros)
        assertNull(record.attempt)
        if (who != "status") {
          assertTrue(record.released && record.chunks.isEmpty() && record.segments.isEmpty())
          assertNull(record.resultId)
        }
        if (quota) assertEquals(deadline, record.control.quotas.values.single().checkAt)
      }
    }
  }

  @Test fun quotaAttivaRestaAllaFonte() = provaQuota(ostacolaTrasferimento = true)

  @Test fun quotaScadutaNonBloccaIlVicino() = provaQuota(ostacolaTrasferimento = false)

  private fun provaQuota(ostacolaTrasferimento: Boolean) = runTest {
    scenario {
      val end = now + AiAssistTranscribe.ReceiptLifetime + 900_000
      val ledger = File(root, ".quota")
      start(request.copy(onWordsQuota = "wait"))
      answer = { throw AiAssistCloudFailure.refused(429, end) }
      steps(2)
      client.cancelTranscription(First)
      client.releaseTranscription(First)
      now += AiAssistTranscribe.ReceiptLifetime
      if (ostacolaTrasferimento) {
        val obstruction = File(root, ".quota.tmp")
        check(obstruction.mkdir())
        try {
          worker.sweep()
          assertEquals(end, row().control.quotas.values.single().checkAt)
          assertFalse(ledger.exists())
        } finally { obstruction.delete() }
      }
      worker.sweep()
      assertNull(jobs.get(NotesP7, First))
      assertTrue(ledger.exists())
      services = listOf(paid.copy(keyRevision = 2))
      answer = { AiAssistPiece("sintetico") }
      start(request.copy(jobId = Second))
      worker.runWorker()
      now = end - 1
      val token = client.transcriptionStatus(Second).result!!.id
      check(root.setWritable(false, false))
      try {
        check(!root.canWrite())
        assertNotNull(results.transcriptionLedger.carried(paid.route, now))
        now++
        worker.sweep()
        assertTrue(ledger.exists())
        assertEquals(token, client.transcriptionStatus(Second).result!!.id)
        restart(true)
        assertNull(results.transcriptionLedger.carried(paid.route, now))
        checkId(token, true)
      } finally { check(root.setWritable(true, true)) }
      restart(true)
      assertEquals(token, client.transcriptionStatus(Second).result!!.id)
      assertFalse(ledger.exists())
    }
  }
}

package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.EOFException
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class R38P36aSettlementTest {
  private val no = AiAssistConsentState.Denied
  private val yes = AiAssistConsentState.Allowed

  private data class Proof(
    val id: String, val outcome: String, val receipt: AiAssistTranscriptionReceipt,
    val quotas: Map<String, AiAssistServiceQuota>,
  )

  private class Store(val rig: RecoveryRig) : AiAssistTranscribeJobs by rig.jobs {
    val proposals = mutableListOf<Proof>()
    val commits = mutableListOf<Proof>()
    var fault = "none"
    var onRead: () -> Unit = {}
    private var unreadable = false
    override fun get(packageName: String, jobId: String): AiAssistTranscribeJob? {
      if (unreadable) {
        unreadable = false
        throw IOException("rilettura")
      }
      onRead()
      return rig.jobs.get(packageName, jobId)
    }
    override fun put(job: AiAssistTranscribeJob, settlement: String?) {
      if (settlement == null) return rig.jobs.put(job)
      val current = rig.jobs.get(job.packageName, job.jobId)!!.attempt!!
      val proof = Proof(current.attemptId, settlement, job.receipt, job.control.quotas)
      proposals += proof
      check(proposals.size < 12)
      if (fault == "always" || fault == "before" && proposals.size == 1) throw IOException("rollback")
      rig.jobs.put(job, settlement)
      commits += proof
      if (fault == "noAck" && proposals.size == 1) {
        unreadable = true
        throw IOException("commit")
      }
      if (fault == "after" && proposals.size == 1) throw IOException("commit")
    }
    fun open() = with(rig) {
      worker = AiAssistTranscriptionHost(this@Store, cloud, temps, events) { now }
      host = scope.p7Host(worker, consent, results)
      client = scope.p7Client(host)
    }
  }

  private fun RecoveryRig.interrupt(event: String) {
    when (event) {
      "need" -> host.setNeedConsent(NotesP7, "transcribe", no)
      "app" -> host.setAppConsent(NotesP7, no)
      "cancel" -> worker.cancelAll()
      "status", "sweep" -> sweepOnAnotherThread(event == "status")
    }
  }

  @Test fun ilRitornoAttestatoRestaIdenticoDopoIlRollback() = runTest {
    for (event in listOf("need", "app", "cancel", "status", "sweep")) for (price in listOf(0L, 7L)) {
      for (fault in listOf("none", "after", "before")) scenario {
        val db = Store(this)
        db.open()
        db.fault = fault
        start()
        steps()
        val returned = CountDownLatch(1)
        val done = CountDownLatch(1)
        val failure = AtomicReference<Throwable?>()
        val t = thread {
          try {
            check(returned.await(5, TimeUnit.SECONDS))
            interrupt(event)
          } catch (e: Throwable) { failure.set(e) } finally { done.countDown() }
        }
        answer = {
          val piece = AiAssistPiece("uno", chargedMicros = price)
          returned.countDown()
          check(done.await(10, TimeUnit.SECONDS))
          failure.get()?.let { throw it }
          assertEquals(it.attemptId, row().attempt?.attemptId)
          assertTrue(db.commits.isEmpty())
          piece
        }
        steps()
        t.join(5000)
        assertFalse(t.isAlive)
        repeat(2) { restart(true); worker.sweep() }
        val proof = db.commits.single()
        assertEquals(calls.single().attemptId, proof.id)
        assertEquals("RESPONSE_RECEIVED", proof.outcome)
        assertEquals(price, proof.receipt.spentMicros)
        assertEquals(0L, proof.receipt.uncertainMicros)
        assertEquals(0L, proof.receipt.reservedMicros)
        assertEquals(List(if (fault == "before") 2 else 1) { proof }, db.proposals)
        assertEquals(proof.outcome, settled.single())
        if (event in listOf("need", "app", "cancel")) {
          assertTrue(row().released && row().chunks.isEmpty() && row().segments.isEmpty())
          assertNull(row().resultId)
        } else assertEquals("uno", read(state(true)).text)
      }
    }
  }

  @Test fun quotaECertezzaConfermateUnaVoltaPerTentativo() = runTest {
    for (event in listOf("need", "app", "cancel", "status", "sweep")) {
      for (mode in listOf("http", "application", "veto", "lost")) {
        val prices = if (mode in listOf("veto", "lost")) listOf(null) else listOf(0L, 7L, null)
        for (price in prices) for (dated in listOf(false, true)) for (fault in listOf("before", "after")) scenario {
          val db = Store(this)
          db.open()
          db.fault = fault
          val end = now + if (dated) 900_000 else 60_000
          start(request.copy(onWordsQuota = "wait"))
          answer = {
            interrupt(event)
            when (mode) {
              "veto" -> throw AiAssistNotDispatched()
              "lost" -> throw EOFException()
              "http" -> throw AiAssistCloudFailure.response(429, null, price, end.takeIf { dated })
              else -> throw AiAssistCloudFailure.response(200, 429, price, end.takeIf { dated })
            }
          }
          steps(2)
          repeat(2) { db.open(); worker.sweep() }
          val proof = db.commits.single()
          assertEquals(calls.single().attemptId, proof.id)
          assertEquals(List(if (fault == "before") 2 else 1) { proof }, db.proposals)
          val uncertain = price == null && mode != "veto"
          assertEquals(when {
            mode == "veto" -> "NOT_DISPATCHED"
            uncertain -> "MAY_HAVE_DISPATCHED"
            else -> "RESPONSE_RECEIVED"
          }, proof.outcome)
          assertEquals(price ?: if (uncertain) 11L else 0L, row().receipt.spentMicros)
          assertEquals(if (uncertain) 11L else 0L, row().receipt.uncertainMicros)
          assertEquals(0L, row().receipt.reservedMicros)
          assertEquals(1, settled.size)
          if (mode == "http" || mode == "application") {
            val quota = proof.quotas.getValue(paid.route)
            assertEquals(end, quota.checkAt)
            assertEquals(end.takeIf { dated }, quota.eligibleAt)
            assertEquals(proof.quotas, row().control.quotas)
          }
        }
      }
    }
  }

  @Test fun confermaPersaERiletturaImpossibileNonDuplicanoIlSaldo() = runTest {
    scenario {
      val db = Store(this)
      db.open()
      db.fault = "noAck"
      start()
      answer = { AiAssistPiece("uno", chargedMicros = 7) }
      assertTrue(runCatching { steps(2) }.exceptionOrNull() is IOException)
      assertEquals(1, db.commits.size)
      repeat(2) { db.open(); worker.sweep() }
      assertEquals(db.proposals, db.commits)
      assertEquals(1, settled.size)
      assertEquals(1, calls.size)
      assertEquals(7L, row().receipt.spentMicros)
      assertEquals("uno", read(state(true)).text)
    }
  }

  @Test fun laProvaPendenteSegueIlDepositoAncheDopoLaRicreazioneDelGrafo() = runTest {
    for (event in listOf("need", "app", "cancel", "keep")) scenario {
      val db = Store(this)
      db.open()
      db.fault = "always"
      start()
      answer = { AiAssistPiece("uno", chargedMicros = 7) }
      assertTrue(runCatching { steps(2) }.exceptionOrNull() is IOException)
      assertTrue(db.commits.isEmpty())
      val id = calls.single().attemptId
      assertTrue(db.proposals.all { it.id == id && it.receipt.spentMicros == 7L })
      if (event != "keep") runCatching { interrupt(event) }
      repeat(2) { restart(true); worker.sweep() }
      assertEquals(listOf("RESPONSE_RECEIVED"), settled)
      assertEquals(7L, row().receipt.spentMicros)
      assertEquals(1, calls.size)
      if (event == "keep") assertEquals("uno", read(state(true)).text)
      else assertTrue(row().released && row().chunks.isEmpty() && row().segments.isEmpty() && row().resultId == null)
    }
  }

  @Test fun ilRecuperoNonProrogaUnPezzoSeIlDepositoAttraversaIlTermine() = runTest {
    for (phase in listOf("read", "write")) scenario {
      val db = Store(this)
      db.open()
      db.fault = "always"
      start()
      steps()
      val end = row().expiresAt
      now += 3_000
      answer = { AiAssistPiece("uno", chargedMicros = 7) }
      assertTrue(runCatching { steps() }.exceptionOrNull() is IOException)
      db.fault = "none"
      now = end - 1
      if (phase == "read") db.onRead = { now = end } else after = { now = end }
      worker.sweep()
      assertEquals("expired", row().reason)
      assertEquals(7L, row().receipt.spentMicros)
      assertEquals("uno", row().chunks.single().text)
      assertEquals(1, db.commits.size)
      repeat(2) { restart(true); worker.runWorker() }
      assertEquals(1, calls.size)
    }
  }

  @Test fun errorePersistenteConProprietarioGiaAnnullato() = runTest {
    for (mode in listOf("success", "veto", "quota")) scenario {
      val db = Store(this)
      db.open()
      db.fault = "always"
      start()
      answer = {
        host.setAppConsent(NotesP7, no)
        when (mode) {
          "veto" -> throw AiAssistNotDispatched()
          "quota" -> throw AiAssistCloudFailure.response(429, null, null, null)
          else -> AiAssistPiece("uno", chargedMicros = 7)
        }
      }
      assertTrue(runCatching { steps(2) }.exceptionOrNull() is IOException)
      assertTrue(row().released && row().attempt != null && row().chunks.isEmpty())
      val first = db.proposals.first()
      assertTrue(db.proposals.size <= 2 && db.commits.isEmpty())
      now += 1_000
      db.fault = "none"
      repeat(2) { db.open(); worker.sweep() }
      assertEquals(first, db.commits.single())
      assertEquals(1, calls.size)
      assertEquals(1, settled.size)
      assertTrue(row().released && row().segments.isEmpty() && row().resultId == null)
      when (mode) {
        "success" -> assertEquals(7L, row().receipt.spentMicros)
        "veto" -> assertEquals("NOT_DISPATCHED", settled.single())
        else -> {
          assertEquals(11L, row().receipt.uncertainMicros)
          assertEquals(now + 59_000, row().control.quotas.getValue(paid.route).checkAt)
        }
      }
    }
  }

  @Test fun rifiutoPersistenteMantieneLaProvaEImpedisceLaPartenzaDelVicino() = runTest {
    for (event in listOf("need", "app", "cancel", "sweep")) scenario {
      val db = Store(this)
      db.open()
      val end = now + 900_000
      start(request.copy(onWordsQuota = "wait"))
      start(request.copy(jobId = Second, onWordsQuota = "wait"))
      steps(2)
      db.fault = "always"
      answer = { throw AiAssistCloudFailure.response(200, 429, 7, end) }
      assertTrue(runCatching { steps() }.exceptionOrNull() is IOException)
      assertTrue(db.proposals.size in 1..2)
      assertTrue(db.commits.isEmpty())
      assertEquals(calls.single().attemptId, row().attempt!!.attemptId)
      val next = db.proposals.size
      assertTrue(runCatching { worker.sweep() }.exceptionOrNull() is IOException)
      assertEquals(next + 1, db.proposals.size)
      assertTrue(runCatching { state() }.exceptionOrNull() is IOException)
      assertTrue(runCatching { worker.runWorker() }.exceptionOrNull() is IOException)
      assertTrue(db.commits.isEmpty())
      assertEquals(1, calls.size)
      if (event != "sweep") {
        val error = runCatching { interrupt(event) }.exceptionOrNull()
        if (event == "cancel") assertTrue(error is IOException) else assertNull(error)
        assertTrue(jobs.get(NotesP7, Second)!!.released)
      }
      db.fault = "none"
      now += 10_000
      repeat(2) { db.open(); worker.sweep() }
      val proof = db.commits.single()
      assertTrue(db.proposals.all { it == proof })
      assertEquals(end, proof.quotas.getValue(paid.route).checkAt)
      assertEquals("RESPONSE_RECEIVED", proof.outcome)
      assertEquals(7L, proof.receipt.spentMicros)
      assertEquals(1, settled.size)
      assertTrue(row().released && row().chunks.isEmpty())
      if (event == "need") host.setNeedConsent(NotesP7, "transcribe", yes)
      if (event == "app") host.setAppConsent(NotesP7, yes)
      if (event != "sweep") start(request.copy(jobId = "synthetic0000003", onWordsQuota = "wait"))
      answer = { AiAssistPiece("due", chargedMicros = 7) }
      now = end - 1
      restart(true)
      worker.runWorker()
      assertEquals(1, calls.size)
      now++
      worker.runWorker()
      assertEquals(3, calls.size)
      assertEquals(1, calls.count { it.jobId == First })
    }
  }
}

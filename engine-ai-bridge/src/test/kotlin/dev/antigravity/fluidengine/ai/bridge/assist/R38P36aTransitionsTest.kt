package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test

internal fun RecoveryRig.reopen(store: AiAssistConsentStore, codec: AiAssistTranscribeTemps = temps) {
  results = AiAssistResultRegistry("dev.pampa.pampai.ai.result", root, index, { 71 }, limits = limits, clock = { now })
  results.sweep(startup = true)
  worker = AiAssistTranscriptionHost(jobs, cloud, codec, events) { now }
  host = scope.p7Host(worker, store, results)
  client = scope.p7Client(host)
}

internal fun RecoveryRig.sweepOnAnotherThread(status: Boolean) {
  val error = AtomicReference<Throwable?>()
  val reader = thread {
    try {
      if (status) {
        host.partMethod("transcribe_status")!!.call(NotesCaller, buildJsonObject {
          put("protocol", 5)
          put("jobId", First)
        }, null)
      } else worker.sweep()
    } catch (e: Throwable) { error.set(e) }
  }
  reader.join(5000)
  check(!reader.isAlive)
  error.get()?.let { throw it }
}

class R38P36aTransitionsTest {
  @org.junit.Before fun verificaBinarioDiPartenza() {
    System.getProperty("p7.baseline")?.let { expected ->
      val source = AiAssistHost::class.java.protectionDomain.codeSource!!.location.toURI()
      assertEquals(java.io.File(expected).canonicalFile, java.io.File(source).canonicalFile)
    }
  }
  private val yes = AiAssistConsentState.Allowed
  private val no = AiAssistConsentState.Denied

  @Test fun termineDopoLetturaDelConsensoInPreparazione() = runTest {
    for (delta in listOf(-1L, 0L, 2L)) for (revision in listOf(false, true)) scenario {
      var armed = false
      var end = 0L
      val store = object : AiAssistConsentStore by consent, AiAssistTranscriptionRevisions {
        override fun needConsent(packageName: String, need: String): AiAssistConsentState {
          if (armed && !revision && need == "transcribe") now = end + delta
          return consent.needConsent(packageName, need)
        }
        override fun transcriptionRevision(packageName: String): Long {
          if (armed && revision) now = end + delta
          return 0
        }
      }
      val codec = object : AiAssistTranscribeTemps by temps {
        override suspend fun prepare(job: AiAssistTranscribeJob): AiAssistPreparedAudio {
          end = job.expiresAt
          now = end - 1
          val delayed = object : AbstractList<AiAssistTranscribePart>() {
            override val size get() = parts.size
            override fun get(index: Int): AiAssistTranscribePart {
              armed = true
              return parts[index]
            }
          }
          return AiAssistPreparedAudio(audio.fingerprint!!, 40, "audio/mp4", 120002, delayed)
        }
      }
      reopen(store, codec)
      start()
      steps()
      armed = false
      assertEquals(end + delta, now)
      if (delta < 0) assertEquals(now + AiAssistTranscribe.Lifetime, row().expiresAt)
      else {
        reopen(store)
        worker.runWorker()
        assertEquals("expired", row().reason)
        assertTrue(calls.isEmpty())
        assertTrue(settled.isEmpty())
      }
    }
  }

  @Test fun ultimaLetturaPrimaDelRitornoAlTrasporto() = runTest {
    for (delta in listOf(-1L, 0L, 2L)) for (revision in listOf(false, true)) scenario {
      var marked = false
      var end = 0L
      val store = object : AiAssistConsentStore by consent, AiAssistTranscriptionRevisions {
        override fun needConsent(packageName: String, need: String): AiAssistConsentState {
          if (marked && !revision && need == "transcribe") now = end + delta
          return consent.needConsent(packageName, need)
        }
        override fun transcriptionRevision(packageName: String): Long {
          if (marked && revision) now = end + delta
          return 0
        }
      }
      reopen(store)
      start()
      steps()
      end = row().expiresAt
      now = end - 1
      after = { if (it.attempt?.dispatched == true) marked = true }
      steps()
      marked = false
      assertEquals(end + delta, now)
      assertEquals(if (delta < 0) 1 else 0, calls.size)
      assertEquals(if (delta < 0) "RESPONSE_RECEIVED" else "NOT_DISPATCHED", settled.single())
      if (delta >= 0) {
        assertEquals("expired", row().reason)
        assertEquals(0L, row().receipt.spentMicros)
        assertEquals(0L, row().receipt.reservedMicros)
      }
    }
  }

  @Test fun diniegoNonScrittoVisibileEContenutoEscluso() = runTest {
    for (revised in listOf(false, true)) for (failCleanup in listOf(false, true)) scenario {
      val old = object : AiAssistConsentStore by consent {
        override fun setNeedConsent(packageName: String, need: String, consent: AiAssistConsentState) {
          if (consent == no) throw IOException()
          this@scenario.consent.setNeedConsent(packageName, need, consent)
        }
      }
      val store = if (revised) object : AiAssistConsentStore by old, AiAssistTranscriptionRevisions {
        override fun transcriptionRevision(packageName: String) = consent.transcriptionRevision(packageName)
      } else old
      reopen(store)
      start()
      worker.runWorker()
      val ref = state().result!!
      before = { if (failCleanup && it.reason == "consent_revoked") throw IOException() }
      val failure = runCatching { host.setNeedConsent(NotesP7, "transcribe", no) }.exceptionOrNull()
      assertNotNull(failure)
      assertEquals(no, host.needConsent(NotesP7, "transcribe"))
      denied(ref.id)
      assertNull(state().result)
      reopen(store)
      assertNull(state().result)
      assertTrue(client.transcribe(request.copy(jobId = Second), audio).error != null)
      before = {}
      host.setNeedConsent(NotesP7, "transcribe", yes)
      reopen(store)
      assertTrue(row().released)
      assertNull(state().result)
      start(request.copy(jobId = Second))
      worker.runWorker()
      assertNotNull(client.transcriptionStatus(Second).result)
    }
  }

  @Test fun assensoIniziatoPrimaDelDiniegoNonLoScavalca() = runTest {
    scenario {
      val entered = CountDownLatch(1)
      val resume = CountDownLatch(1)
      val old = object : AiAssistConsentStore by consent {
        override fun needConsent(packageName: String, need: String): AiAssistConsentState {
          val snapshot = consent.needConsent(packageName, need)
          if (need == "transcribe" && Thread.currentThread().name == "grant-started" && entered.count > 0) {
            entered.countDown()
            check(resume.await(5, TimeUnit.SECONDS))
          }
          return snapshot
        }
      }
      reopen(old)
      start()
      worker.runWorker()
      val ref = state().result!!
      before = { if (it.reason == "consent_revoked") throw IOException() }
      val error = AtomicReference<Throwable?>()
      val grant = thread(name = "grant-started") {
        try { host.setNeedConsent(NotesP7, "transcribe", yes) } catch (e: Throwable) { error.set(e) }
      }
      try {
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        host.setNeedConsent(NotesP7, "transcribe", no)
        denied(ref.id)
      } finally { resume.countDown(); grant.join(5000) }
      assertFalse(grant.isAlive)
      assertNull(error.get())
      assertEquals(no, host.needConsent(NotesP7, "transcribe"))
      before = {}
      reopen(old)
      assertTrue(row().released)
      assertNull(state().result)
    }
  }

  @Test fun leRigheRevocateNonConsumanoLaCoda() = runTest {
    scenario {
      repeat(20) { start(request.copy(jobId = AiAssistDictation.newOpId())) }
      before = { if (it.reason == "consent_revoked") throw IOException() }
      host.setNeedConsent(NotesP7, "transcribe", no)
      host.setNeedConsent(NotesP7, "transcribe", yes)
      restart(true)
      assertEquals(0, host.inFlight(NotesP7))
      assertEquals(0, client.check().transcription!!.waiting)
      start()
      assertEquals(1, state().position)
      worker.runWorker()
      val valid = state().result!!
      before = {}
      restart()
      assertEquals(valid.id, state().result!!.id)
      assertEquals(2, settled.size)
    }
  }

  @Test fun ilTentativoPossiedeIlSaldoAncheQuandoLoStatoArrivaPrima() = runTest {
    for (status in listOf(false, true)) for (mode in listOf("paid", "zero", "uncertain", "veto", "success")) scenario {
      start(request.copy(onWordsQuota = "wait"))
      steps()
      val t = row().expiresAt
      now = t - 100
      answer = {
        now = t
        sweepOnAnotherThread(status)
        when (mode) {
          "veto" -> throw AiAssistNotDispatched()
          "success" -> AiAssistPiece("risposta", chargedMicros = 7)
          else -> throw AiAssistCloudFailure.response(200, 429, when (mode) {
            "paid" -> 7L
            "zero" -> 0L
            else -> null
          }, t + 900_000)
        }
      }
      steps()
      restart(true)
      assertEquals("expired", row().reason)
      val receipt = row().receipt
      assertEquals(0L, receipt.reservedMicros)
      assertEquals(if (mode == "uncertain") 11L else 0L, receipt.uncertainMicros)
      assertEquals(when (mode) { "veto", "zero" -> 0L; "uncertain" -> 11L; else -> 7L }, receipt.spentMicros)
      assertEquals(when (mode) {
        "veto" -> "NOT_DISPATCHED"
        "uncertain" -> "MAY_HAVE_DISPATCHED"
        else -> "RESPONSE_RECEIVED"
      }, settled.single())
      if (mode == "success") assertEquals("risposta", read(state()).text)
      if (mode !in listOf("success", "veto")) {
        start(request.copy(jobId = Second, onWordsQuota = "wait"))
        answer = { AiAssistPiece("altro") }
        steps(2)
        assertEquals(t + 900_000, client.transcriptionStatus(Second).eligibleAt)
        assertEquals(1, calls.size)
      }
    }
  }

  @Test fun quotaOltreTrentaGiorniSenzaTrattenereLaRicevuta() = runTest {
    scenario {
      val until = now + AiAssistTranscribe.ReceiptLifetime + 900_000
      start()
      answer = { throw AiAssistCloudFailure.refused(429, until) }
      steps(2)
      client.cancelTranscription(First)
      client.releaseTranscription(First)
      now += AiAssistTranscribe.ReceiptLifetime
      restart()
      assertNull(jobs.get(NotesP7, First))
      restart()
      start(request.copy(jobId = Second, onWordsQuota = "wait"))
      answer = { AiAssistPiece("ok") }
      steps(3)
      assertEquals(1, calls.size)
      assertEquals(until, client.transcriptionStatus(Second).eligibleAt)
      now = until
      worker.runWorker()
      assertEquals("done", client.transcriptionStatus(Second).state)
    }
  }

  @Test fun precisioneDiUnaQuotaEreditata() = runTest {
    for (policy in listOf("wait", "ask", "continue_without_words")) scenario {
      services = listOf(paid, paid.copy(model = "B", timing = "segment"))
      start(request.copy(onWordsQuota = "wait"))
      answer = { throw AiAssistCloudFailure.refused(429, now + 900_000) }
      steps(2)
      client.cancelTranscription(First)
      restart()
      start(request.copy(jobId = Second, onWordsQuota = policy))
      answer = { AiAssistPiece("ok") }
      steps(2)
      val second = client.transcriptionStatus(Second)
      when (policy) {
        "wait" -> assertEquals("waiting_quota", second.reason)
        "ask" -> assertEquals("words_quota", second.reason)
        else -> assertEquals("B", calls.last().service.model)
      }
      assertEquals(if (policy == "continue_without_words") 2 else 1, calls.size)
    }
  }

  @Test fun quotaEreditataNuovaRevisione() = runTest {
    scenario {
      start(request.copy(onWordsQuota = "wait"))
      answer = { throw AiAssistCloudFailure.refused(429, now + 900_000) }
      steps(2)
      client.cancelTranscription(First)
      restart()
      start(request.copy(jobId = Second, onWordsQuota = "wait"))
      steps(2)
      services = listOf(paid.copy(keyRevision = 2))
      answer = { AiAssistPiece("ok") }
      restart()
      worker.runWorker()
      assertEquals("done", client.transcriptionStatus(Second).state)
      assertEquals(listOf(0L, 2L, 2L), calls.map { it.service.keyRevision })
    }
  }

  @Test fun attesaDopoVetoErroreLocaleOFrazionamento() = runTest {
    for (outcome in listOf("veto", "network", "413")) scenario {
      services = listOf(paid, paid.copy(model = "B", timing = "segment"))
      val cutter = object : AiAssistTranscribeTemps by temps {
        override fun split(job: AiAssistTranscribeJob, part: AiAssistTranscribePart) =
          listOf(part.copy(endMillis = 30000), part.copy(startMillis = 30000))
      }
      attach(codec = cutter)
      start()
      answer = { throw AiAssistCloudFailure.refused(429, now + 50000) }
      steps(2)
      client.resumeTranscription(First, words = "wait", decisionId = state().decisionId)
      now += 50000
      if (outcome == "network") beforeDispatch = { throw IOException() }
      answer = { if (outcome == "413") throw AiAssistCloudFailure.refused(413) else throw AiAssistNotDispatched() }
      steps()
      services = services.drop(1)
      beforeDispatch = {}
      answer = { AiAssistPiece("B") }
      restart()
      steps()
      assertTrue(calls.none { it.service.model == "B" })
      assertEquals("words_quota", state().reason)
    }
  }

  @Test fun attesaRipetutaRiesaminaNelFuturo() = runTest {
    for (dated in listOf(false, true)) scenario {
      val times = mutableListOf<Long>()
      val hooks = object : AiAssistTranscribeEvents by events {
        override fun enqueue(packageName: String, jobId: String, atMillis: Long) { times.add(atMillis) }
      }
      attach(hooks = hooks)
      services = listOf(paid, paid.copy(model = "B", timing = "segment"))
      start()
      answer = { throw AiAssistCloudFailure.refused(429, (now + 60000).takeIf { dated }) }
      steps(2)
      client.resumeTranscription(First, words = "wait", decisionId = state().decisionId)
      services = services.drop(1)
      repeat(3) {
        now = row().control.checkAt!!
        worker.runWorker()
        val decision = state()
        assertEquals("words_quota", decision.reason)
        times.clear()
        client.resumeTranscription(First, words = "wait", decisionId = decision.decisionId)
        worker.runWorker()
        assertEquals("waiting_quota", state().reason)
        assertNull(state().eligibleAt)
        assertTrue(times.isNotEmpty() && times.all { t -> t > now })
        assertEquals(1, calls.size)
      }
    }
  }

  @Test fun ripiegoPersoPrimaEDopoPrenotazione() = runTest {
    for (reserved in listOf(false, true)) scenario {
      services = listOf(paid, paid.copy(model = "B"))
      start()
      answer = { throw AiAssistCloudFailure.refused(429) }
      steps(2)
      client.resumeTranscription(First, words = "other_service", decisionId = state().decisionId)
      val c = paid.copy(model = "C")
      if (reserved) {
        beforeDispatch = { services = listOf(c) }
        steps()
        assertEquals(listOf("RESPONSE_RECEIVED", "NOT_DISPATCHED"), settled)
        beforeDispatch = {}
      } else services = listOf(c)
      restart()
      answer = { AiAssistPiece("ok") }
      steps()
      assertEquals(1, calls.size)
      val second = state()
      assertEquals("OpenRouter/C", second.fallback)
      client.resumeTranscription(First, words = "wait", decisionId = second.decisionId)
      restart()
      worker.runWorker()
      assertEquals(1, calls.size)
      assertEquals("waiting_quota", state().reason)
      assertTrue(row().control.checkAt!! > now)
    }
  }

  @Test fun preventivoDiUnMinutoPiuUnSecondoConDueTariffe() = runTest {
    for (cap in listOf(null, 247L)) for (split in listOf(false, true)) scenario {
      val codec = object : AiAssistTranscribeTemps by temps {
        override suspend fun prepare(job: AiAssistTranscribeJob) = AiAssistPreparedAudio(audio.fingerprint!!, 40,
          "audio/mp4", 61000, listOf(AiAssistTranscribePart(0, 60000, 20), AiAssistTranscribePart(60000, 61000, 20)))
        override fun split(job: AiAssistTranscribeJob, part: AiAssistTranscribePart) =
          listOf(part.copy(endMillis = 60001), part.copy(startMillis = 60001))
      }
      attach(codec = codec)
      services = listOf(paid.copy(microsPerMinute = 240), free.copy(model = "whisper-large-v3", cost = "paid",
        billing = AiKeyBilling.Billing, microsPerMinute = 120))
      val estimate = client.transcriptionEstimate(61000)
      assertEquals(304L, estimate.maxMicros)
      start(request.copy(durationMillis = 61000, budget = AiAssistTranscribeBudget(currency = "EUR", maxMicros = cap)))
      answer = {
        when {
          it.index == 1 && it.service.model == "A" -> throw AiAssistCloudFailure.refused(429, now + 70000)
          it.index == 1 && !it.part.split && split -> throw AiAssistCloudFailure.refused(413)
          else -> AiAssistPiece("ok")
        }
      }
      worker.runWorker()
      client.resumeTranscription(First, words = "other_service", decisionId = state().decisionId)
      steps()
      if (cap != null) {
        assertEquals(240L, row().receipt.spentMicros)
        assertEquals("budget", row().reason)
      } else {
        worker.confirmPrice(NotesP7, First, true, state().decisionId)
        worker.runWorker()
        if (split) {
          assertEquals(40L, state().estimatedMicros)
          worker.confirmPrice(NotesP7, First, true, state().decisionId)
          worker.runWorker()
        }
        val spent = row().receipt.spentMicros
        assertEquals(if (split) 280L else 260L, spent)
        assertTrue(estimate.unknown || estimate.maxMicros!! >= spent)
      }
    }
  }

  @Test fun revocaDuranteIlTrasportoMantieneIlSaldoAttestato() = runTest {
    scenario {
      start()
      steps()
      answer = {
        host.setNeedConsent(NotesP7, "transcribe", no)
        assertTrue(row().released)
        assertTrue(row().chunks.isEmpty())
        throw AiAssistCloudFailure.response(200, 429, 7L, now + 900_000)
      }
      steps()
      assertEquals("cancelled", row().state)
      assertEquals("consent_revoked", row().reason)
      assertEquals(listOf("RESPONSE_RECEIVED"), settled)
      assertEquals(7L, row().receipt.spentMicros)
      assertEquals(0L, row().receipt.uncertainMicros)
      assertEquals(0L, row().receipt.reservedMicros)
      assertNull(row().attempt)
      host.setNeedConsent(NotesP7, "transcribe", yes)
      restart()
      start(request.copy(jobId = Second, onWordsQuota = "wait"))
      steps(2)
      assertEquals(1, calls.size)
      assertEquals(now + 900_000, client.transcriptionStatus(Second).eligibleAt)
    }
  }

  @Test fun termineDuranteIlCommitDiPreparazione() = runTest {
    for (delta in listOf(-1L, 0L, 2L)) scenario {
      start()
      val t = row().expiresAt
      now = t - 10
      after = { if (it.state == "queued") now = t + delta }
      steps()
      after = {}
      restart()
      worker.runWorker()
      assertEquals(if (delta < 0) 2 else 0, calls.size)
      if (delta >= 0) assertEquals("expired", row().reason)
    }
  }

  @Test fun ilNoFallitoNonCoinvolgeUnAltroBisogno() = runTest {
    scenario {
      val old = object : AiAssistConsentStore by consent {
        override fun setNeedConsent(packageName: String, need: String, consent: AiAssistConsentState) {
          if (need == "correct" && consent == no) throw IOException()
          this@scenario.consent.setNeedConsent(packageName, need, consent)
        }
      }
      reopen(old)
      start()
      worker.runWorker()
      val token = state().result!!.id
      assertThrows(IllegalStateException::class.java) { host.setNeedConsent(NotesP7, "correct", no) }
      reopen(old)
      assertEquals(no, host.needConsent(NotesP7, "correct"))
      assertEquals(token, state().result!!.id)
      host.setNeedConsent(NotesP7, "correct", yes)
      assertEquals(yes, host.needConsent(NotesP7, "correct"))
    }
  }

  @Test fun ilRiferimentoSiChiudePrimaDelRitornoDelDeposito() = runTest {
    scenario {
      var reads = 0
      var tests = 0
      lateinit var token: String
      val old = object : AiAssistConsentStore by consent {
        override fun setNeedConsent(packageName: String, need: String, consent: AiAssistConsentState) {
          tests++
          if (results.info(token, 71) != null) reads++
          if (runCatching { results.open(token, 71) }.isSuccess) reads++
          if (results.regrant(packageName, token) != null) reads++
          throw IOException()
        }
      }
      reopen(old)
      start()
      worker.runWorker()
      token = state().result!!.id
      runCatching { host.setNeedConsent(NotesP7, "transcribe", no) }
      assertEquals(1, tests)
      assertEquals(0, reads)
      denied(token)
    }
  }
}

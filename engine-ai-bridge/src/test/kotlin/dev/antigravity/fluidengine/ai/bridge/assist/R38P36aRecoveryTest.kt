package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

internal const val First = "synthetic0000001"
internal const val Second = "synthetic0000002"

internal class RecoveryRig(val root: File, val scope: TestScope) {
  val memory = InMemoryAiAssistTranscribeJobs()
  val settled = mutableListOf<String>()
  var before: (AiAssistTranscribeJob) -> Unit = {}
  var after: (AiAssistTranscribeJob) -> Unit = {}
  val jobs = object : AiAssistTranscribeJobs by memory {
    override fun put(job: AiAssistTranscribeJob, settlement: String?) {
      before(job)
      memory.put(job, settlement)
      settlement?.let { settled.add(it) }
      after(job)
    }
  }
  val consent = p7Consents()
  val index = InMemoryAiAssistResultIndex()
  var limits = AiAssistResultLimits()
  var now = 1_800_000_000_000L
  val paid = AiAssistTranscribeService("OpenRouter", "A", "word", "paid", auto = true, microsPerMinute = 10)
  val free = AiAssistTranscribeService("Groq", "B", "word", "free", auto = true, billing = AiKeyBilling.Free)
  val request = AiAssistTranscribeRequest(First, "audio/mp4", 120002, ui = AiAssistTranscribeUi("app", true))
  val audio = AiAssistTranscribeAudio("content://$NotesP7.ai.attach/j/synthetic0000003", 40, "a".repeat(64))
  val parts = listOf(AiAssistTranscribePart(0, 60001, 20), AiAssistTranscribePart(60001, 120002, 20))
  var services = listOf(paid)
  var freeOnly = false
  var folderCap: Long? = null
  var space = Long.MAX_VALUE
  var beforeDispatch: () -> Unit = {}
  var answer: suspend (AiAssistTranscribeAttempt) -> AiAssistPiece = { AiAssistPiece("pezzo ${it.index}") }
  val calls = mutableListOf<AiAssistTranscribeAttempt>()
  val cloud = object : AiAssistLongTranscriber {
    override fun capabilities(packageName: String) = AiAssistTranscribeCapabilities(services, "EUR", freeOnly)
    override fun budget(packageName: String, key: String?, kind: String) =
      AiAssistBudgetStatus(0, folderCap.takeIf { key != null }, "EUR")
    override suspend fun transcribe(attempt: AiAssistTranscribeAttempt, onDispatch: () -> Unit): AiAssistPiece {
      beforeDispatch()
      onDispatch()
      calls.add(attempt)
      check(calls.size <= 12) { "ciclo di invii" }
      return answer(attempt)
    }
  }
  val temps = object : AiAssistTranscribeTemps {
    override fun availableBytes() = space
    override suspend fun prepare(job: AiAssistTranscribeJob) = AiAssistPreparedAudio(audio.fingerprint!!, 40, "audio/mp4", 120002, parts)
    override fun delete(job: AiAssistTranscribeJob, part: AiAssistTranscribePart?) {}
  }
  val events = object : AiAssistTranscribeEvents {
    override fun enqueue(packageName: String, jobId: String, atMillis: Long) {}
    override fun bell(packageName: String, jobId: String, state: String) {}
    override fun notifyChoice(packageName: String, jobId: String) {}
    override fun screenMillis() = now
  }
  lateinit var results: AiAssistResultRegistry
  lateinit var worker: AiAssistTranscriptionHost
  lateinit var host: AiAssistHost
  lateinit var client: AiAssistClient
  fun restart(preloaded: Boolean = false) {
    results = AiAssistResultRegistry("dev.pampa.pampai.ai.result", root, index, { 71 }, limits = limits, clock = { now })
    if (preloaded) results.sweep(startup = true)
    worker = AiAssistTranscriptionHost(jobs, cloud, temps, events, { now })
    host = scope.p7Host(worker, consent, results)
    client = scope.p7Client(host)
  }
  suspend fun start(r: AiAssistTranscribeRequest = request) = assertNull(client.transcribe(r, audio).error)
  suspend fun state(partial: Boolean = false) = client.transcriptionStatus(First, partial)
  suspend fun steps(n: Int = 1) = repeat(n) { worker.step() }
  fun row() = jobs.get(NotesP7, First)!!
  fun read(s: AiAssistTranscriptionStatus): AiAssistTranscriptionResult {
    assertNull(s.error)
    assertNotNull(s.result)
    return AiAssistTranscriptionResult.parse(results.open(s.result!!.id, 71).readText())
  }
  fun pending(sent: Boolean) {
    val j = row()
    val n = j.chunks.size
    val a = AiAssistTranscribeAttempt("attempt000000001", NotesP7, First, n, parts[n], paid, 11, j.request!!, sent)
    jobs.put(j.copy(attempt = a, state = "transcribing", receipt = j.receipt.copy(reservedMicros = 11)))
  }
  fun denied(token: String) {
    assertNull(results.info(token, 71))
    assertTrue(runCatching { results.open(token, 71) }.isFailure)
    assertNull(index.get(token))
  }
}

internal suspend fun TestScope.scenario(block: suspend RecoveryRig.() -> Unit) {
  val dir = Files.createTempDirectory("p7-recovery").toFile()
  try { RecoveryRig(dir, this).apply { restart() }.block() } finally { dir.deleteRecursively() }
}

class R38P36aRecoveryTest {
  @Test fun termineOriginalePrimaDelRecupero() = runTest {
    for (delta in listOf(0L, 10L)) for (sent in listOf(true, false)) for (policy in listOf("continue", "stop")) {
      for (done in 0..1) scenario {
        start(request.copy(budget = AiAssistTranscribeBudget(onUnknownCharge = policy)))
        steps(1 + done)
        pending(sent)
        now = row().expiresAt + delta
        restart()
        steps(2)
        val s = state()
        assertEquals("expired", s.reason)
        assertEquals(done, calls.size)
        assertEquals(if (sent) 11L else 0L, s.receipt!!.uncertainMicros)
        assertEquals(0L, s.receipt.reservedMicros)
        assertEquals(done, read(s).chunks.count { it.status == "done" })
        assertEquals(2, read(s).chunks.size)
        restart()
        assertEquals(1 + done, settled.size)
      }
    }
  }

  @Test fun revocaPrecedeIlRecuperoAncheSullUltimoPezzo() = runTest {
    scenario {
      start(request.copy(budget = AiAssistTranscribeBudget(onUnknownCharge = "continue")))
      steps(2)
      pending(true)
      consent.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Denied)
      restart()
      assertEquals("consent_revoked", row().reason)
      assertEquals(11, row().receipt.uncertainMicros)
      assertTrue(row().chunks.isEmpty())
    }
  }

  @Test fun scadenzaFraPrenotazioneEPartenza() = runTest {
    scenario {
      start()
      beforeDispatch = { now = row().expiresAt }
      steps(2)
      assertEquals(0, calls.size)
      assertEquals("expired", state().reason)
      assertEquals(listOf("NOT_DISPATCHED"), settled)
    }
  }

  @Test fun parzialeNonConsumaLaPrenotazioneFinale() = runTest {
    for (during in listOf(false, true)) for (byBytes in listOf(false, true)) scenario {
      limits = if (byBytes) AiAssistResultLimits(maxBytesPerApp = 34100) else AiAssistResultLimits(maxPerApp = 1)
      restart()
      start()
      steps(2)
      if (during) answer = { state(true); AiAssistPiece("ultimo") } else { state(true); restart() }
      steps()
      restart()
      assertTrue(read(state()).complete)
      assertEquals(2, calls.size)
      assertEquals(1, results.live())
    }
  }

  @Test fun sessantaquattresimoDuranteInvio() = runTest {
    scenario {
      val kind = AiAssistResult.KindTranscript
      repeat(63) {
        results.publish(NotesP7, kind, "application/json", results.newFile(kind).apply { writeText("{}") },
          opId = AiAssistDictation.newOpId(), need = "transcribe")
      }
      start()
      steps(2)
      answer = { state(true); AiAssistPiece("ultimo") }
      steps()
      assertEquals("done", state().state)
      assertEquals(64, results.live())
      restart()
      assertTrue(read(state()).complete)
      assertEquals(2, calls.size)
    }
  }

  @Test fun validitaDeiRiferimentiGiaConsegnati() = runTest {
    scenario {
      start()
      steps(2)
      val first = state(true)
      now += 60_001
      state(true)
      assertFalse(read(first).complete)
      steps()
      assertTrue(read(state()).complete)
      restart()
      assertFalse(read(first).complete)
      now += 600_000
      worker.sweep()
      assertTrue(runCatching { read(first) }.isFailure)
    }
  }

  @Test fun arrestoFraPubblicazioneEAssociazione() = runTest {
    scenario {
      limits = AiAssistResultLimits(maxPerApp = 1)
      restart()
      start()
      steps(3)
      before = { if (it.resultId != null) throw IOException() }
      assertTrue(runCatching { state() }.isFailure)
      before = {}
      restart()
      assertTrue(read(state()).complete)
      assertEquals(1, results.live())
      assertEquals(2, calls.size)
    }
  }

  @Test fun revocaRilascioEAnnullamentoInterrotti() = runTest {
    for (warm in listOf(false, true)) for (mode in listOf("revoca", "rilascio", "annullamento")) scenario {
      start()
      steps(3)
      val token = state().result!!.id
      when (mode) {
        "revoca" -> consent.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Denied)
        "rilascio" -> {
          after = { if (it.released) throw IOException() }
          assertTrue(runCatching { client.releaseTranscription(First) }.isFailure)
          after = {}
        }
        else -> jobs.put(row().copy(state = "cancelled", reason = "by_app"))
      }
      restart(warm)
      denied(token)
      assertTrue(row().chunks.isEmpty() && row().request == null)
      host.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Allowed)
      restart()
      assertNull(state().result)
      assertTrue(row().released)
    }
  }

  @Test fun annullaDopoFineConOSenzaLettura() = runTest {
    for (expired in listOf(true, false)) for (read in listOf(true, false)) scenario {
      start()
      steps(if (expired) 2 else 3)
      if (expired) { now += AiAssistTranscribe.Lifetime; worker.sweep() }
      if (read) state()
      val old = row()
      repeat(2) {
        now++
        val s = client.cancelTranscription(First)
        assertEquals("cancelled", s.state)
        assertEquals(old.receipt, s.receipt)
        assertEquals(old.finishedAt, row().finishedAt)
        assertEquals(0, results.live())
        assertNull(s.result)
      }
    }
  }

  @Test fun dueServiziInQuotaNonSiInseguono() = runTest {
    scenario {
      services = listOf(paid.copy(timing = "segment"), paid.copy(model = "B", timing = "segment"))
      start(request.copy(onWordsQuota = "continue_without_words"))
      answer = { throw AiAssistCloudFailure(429, now + if (it.service.model == "A") 90_000 else 60_000) }
      steps(6)
      assertEquals(2, calls.size)
      restart()
      worker.runWorker()
      assertEquals(now + 60_000, state().eligibleAt)
      now += 60_000
      answer = { AiAssistPiece("ok") }
      steps()
      assertEquals("B", calls.last().service.model)
    }
  }

  @Test fun ilRipiegoScompareEIlTermineValeAnchePerUnAltroLavoro() = runTest {
    scenario {
      services = listOf(paid, free)
      start()
      answer = { throw AiAssistCloudFailure(429, now + 60_000) }
      steps(2)
      client.resumeTranscription(First, words = "other_service", decisionId = client.transcriptionStatus(First).decisionId)
      services = listOf(paid)
      start(request.copy(jobId = Second))
      restart()
      steps(5)
      assertEquals(1, calls.size)
      assertEquals(now + 60_000, state().eligibleAt)
    }
  }

  @Test fun quotaSenzaDataRiesaminataSenzaInventareIlTermine() = runTest {
    for (policy in listOf("ask", "wait")) scenario {
      start(request.copy(onWordsQuota = policy))
      answer = { throw AiAssistCloudFailure(429) }
      steps(2)
      if (policy == "ask") client.resumeTranscription(First, words = "wait", decisionId = client.transcriptionStatus(First).decisionId)
      restart()
      steps(3)
      assertNull(state().eligibleAt)
      assertEquals(1, calls.size)
      now += 5 * 86_400_000
      answer = { AiAssistPiece("ok") }
      steps(3)
      assertEquals("done", state().state)
    }
  }

  @Test fun laPrenotazioneNegataLasciaPassareIlGratuito() = runTest {
    scenario {
      services = listOf(free.copy(auto = false), paid)
      start()
      start(request.copy(jobId = Second, language = "it"))
      steps(2)
      before = { if (it.jobId == First && it.attempt != null) assistFail("budget") }
      worker.runWorker()
      assertEquals("budget", row().reason)
      assertNull(row().attempt)
      assertEquals("done", client.transcriptionStatus(Second).state)
      assertEquals(listOf("B", "B"), calls.map { it.service.model })
    }
  }

  @Test fun fatturazioneDiversaDaConfermaDiSpesa() = runTest {
    for (billing in listOf(AiKeyBilling.Billing, AiKeyBilling.BillingAssumed)) scenario {
      services = listOf(free.copy(billing = AiKeyBilling.Unknown, microsPerMinute = 10))
      start()
      steps()
      services = listOf(services.single().copy(billing = billing))
      worker.billingChanged(NotesP7, First)
      steps()
      assertTrue(calls.isEmpty())
      assertEquals("pampai", state().answerIn)
      assertEquals("price_confirm", state().reason)
    }
  }

  @Test fun laSceltaDiRiprovaHaIdentitaDurevole() = runTest {
    scenario {
      start()
      answer = { throw IOException() }
      steps(2)
      fun decision() = host.partMethod("transcribe_status")!!.call(NotesCaller, buildJsonObject {
        put("protocol", 5); put("jobId", First)
      }, null).response.string("decisionId")
      val original = decision()
      fun retry() = host.partMethod("transcribe_resume")!!.call(NotesCaller, buildJsonObject {
        put("protocol", 5); put("jobId", First); put("uncertain", "retry"); put("decisionId", original)
      }, null)
      retry()
      steps()
      restart()
      retry()
      steps()
      assertEquals(2, calls.size)
      assertNotNull(original)
      assertNotEquals(original, decision())
    }
  }

  @Test fun rifiutoCertoESaldo() = runTest {
    scenario {
      start()
      answer = { throw AiAssistCloudFailure(400) }
      steps(2)
      assertEquals("failed", state().state)
      assertEquals(0L, row().receipt.uncertainMicros)
      assertEquals(listOf("RESPONSE_RECEIVED"), settled)
    }
  }

  @Test fun arrotondamentoPerTaglio() = runTest {
    scenario {
      val max = client.transcriptionEstimate(120002).maxMicros!!
      start(request.copy(budget = AiAssistTranscribeBudget(maxMicros = max, currency = "EUR")))
      steps(3)
      assertEquals("done", state().state)
      assertTrue(max >= row().receipt.spentMicros)
    }
  }

  @Test fun bloccoNonSignificaAggiornamento() = runTest {
    scenario {
      start()
      host.setAppConsent(NotesP7, AiAssistConsentState.Denied)
      assertEquals("not_authorized", state().error?.code)
    }
  }

  @Test fun azioniESpazioMancante() = runTest {
    scenario {
      space = 200_000_000
      assertEquals(744012L, client.transcribe(request, audio).error!!.maxBytes)
      assertEquals(AiAssistEntry.ActionOpen, AiAssistTranscriptionStatus(First, "paused", "budget").action)
      assertNotNull(AiAssistTranscriptionStatus(First, "failed", "audio_changed").action)
    }
  }

  @Test fun rifiutoAtomicoGuastoECommitDiEsitoIgnoto() = runTest {
    for (mode in listOf("busy", "budget", "failed", "committed")) scenario {
      var reject = true
      val atomic = object : AiAssistAtomicTranscribeJobs, AiAssistTranscribeJobs by jobs {
        override fun reserve(job: AiAssistTranscribeJob): AiAssistAdmission {
          if (reject && job.jobId == First) {
            when (mode) {
              "committed" -> { jobs.put(job); throw IOException() }
              "failed" -> throw IOException()
              else -> return AiAssistAdmission.Refused(mode)
            }
          }
          jobs.put(job)
          return AiAssistAdmission.Committed
        }
      }
      worker = AiAssistTranscriptionHost(atomic, cloud, temps, events, { now })
      host = scope.p7Host(worker, consent, results)
      client = scope.p7Client(host)
      services = listOf(free.copy(auto = false), paid)
      start()
      start(request.copy(jobId = Second, language = "it"))
      steps(2)
      if (mode == "busy" || mode == "budget") {
        worker.runWorker()
        assertEquals(mode, row().reason)
        assertNull(row().attempt)
        assertEquals("done", client.transcriptionStatus(Second).state)
        assertTrue(calls.all { it.jobId == Second })
      } else {
        assertTrue(runCatching { steps() }.exceptionOrNull() is IOException)
        assertTrue(calls.isEmpty())
        reject = false
        restart()
        assertEquals(if (mode == "committed") listOf("NOT_DISPATCHED") else emptyList<String>(), settled)
        steps(4)
        assertEquals(2, calls.count { it.jobId == First })
      }
    }
  }

  @Test fun confermaVincolataAChiaveModelloETariffa() = runTest {
    for (billing in listOf(AiKeyBilling.Billing, AiKeyBilling.BillingAssumed)) scenario {
      services = listOf(free.copy(billing = billing, microsPerMinute = 10, keyRevision = 1))
      start()
      steps(2)
      val prompt = state()
      assertEquals(22L, prompt.estimatedMicros)
      assertFalse(prompt.message("it").contains("sconosciuto"))
      assertEquals("B", row().control.quote!!.model)
      assertEquals(1L, row().control.quote!!.keyRevision)
      assertTrue(calls.isEmpty())
      restart()
      worker.confirmPrice(NotesP7, First, true, prompt.decisionId)
      steps()
      assertEquals(1, calls.size)
      services = listOf(services.single().copy(keyRevision = 2))
      steps()
      assertEquals("price_confirm", state().reason)
      worker.confirmPrice(NotesP7, First, true, prompt.decisionId)
      steps()
      assertEquals(1, calls.size)
      worker.confirmPrice(NotesP7, First, false, state().decisionId)
      assertEquals("price_refused", state().reason)
      assertEquals(11L, state().receipt!!.spentMicros)
    }
  }

  @Test fun chiaveFatturataESoloGratisUsaIlSecondo() = runTest {
    scenario {
      services = listOf(free.copy(billing = AiKeyBilling.BillingAssumed, microsPerMinute = 10), paid.copy(cost = "free"))
      freeOnly = true
      start()
      steps(3)
      assertEquals(listOf("A", "A"), calls.map { it.service.model })
    }
  }

  @Test fun notificaDiRiservaNonRiutilizzabile() = runTest {
    scenario {
      start(request.copy(ui = AiAssistTranscribeUi()))
      answer = { throw IOException() }
      steps(2)
      val first = state().decisionId!!
      worker.choose(NotesP7, First, "retry", first)
      steps()
      val second = state().decisionId!!
      assertNotEquals(first, second)
      restart()
      worker.choose(NotesP7, First, "retry", first)
      worker.choose(NotesP7, First, "retry")
      steps(2)
      assertEquals(2, calls.size)
      worker.choose(NotesP7, First, "skip", second)
      assertNull(state().decisionId)
      assertEquals("skipped", row().chunks.first().status)
    }
  }

  @Test fun saldoCertoOppurePrudenteAncheConRisposta() = runTest {
    for (mode in listOf("billed", "unknown", "timeout", "refused")) scenario {
      start()
      answer = {
        when (mode) {
          "billed" -> throw AiAssistCloudFailure.billed(500, 7)
          "unknown" -> throw AiAssistCloudFailure.uncertain(400)
          "timeout" -> kotlinx.coroutines.awaitCancellation()
          else -> throw AiAssistCloudFailure.refused(500)
        }
      }
      steps(3)
      assertEquals(1, calls.size)
      if (mode in listOf("unknown", "timeout")) {
        assertEquals("uncertain_spend", row().reason)
        assertEquals(11L, row().receipt.uncertainMicros)
        assertEquals(listOf("MAY_HAVE_DISPATCHED"), settled)
      } else {
        assertEquals("failed", row().state)
        assertEquals(if (mode == "billed") 7L else 0L, row().receipt.spentMicros)
        assertEquals(0L, row().receipt.uncertainMicros)
        assertEquals(listOf("RESPONSE_RECEIVED"), settled)
      }
    }
  }

  @Test fun tettoDelLavoroSoloDalFoglioERestaIlLimiteDellaCartella() = runTest {
    scenario {
      val budget = AiAssistTranscribeBudget("cartella", maxMicros = 21, currency = "EUR")
      start(request.copy(budget = budget))
      steps(2)
      assertEquals("budget", state().reason)
      start(request.copy(budget = budget.copy(maxMicros = 100)))
      assertEquals(21L, row().request!!.budget.maxMicros)
      assertFalse(worker.raiseJobCap(NotesP7, First, 100, "USD"))
      folderCap = 10
      assertTrue(worker.raiseJobCap(NotesP7, First, 100, "EUR"))
      steps()
      assertEquals("budget", state().reason)
      assertTrue(calls.isEmpty())
      folderCap = 100
      restart()
      steps(2)
      assertEquals("done", state().state)
    }
  }

  @Test fun testiLunghiEDettaturaDistinti() = runTest {
    scenario {
      val status = client.transcribe(request.copy(durationMillis = 86_400_001), audio)
      for (lang in listOf("it", "en")) {
        assertTrue(status.message(lang).contains("24"))
        assertTrue(status.error!!.message(lang).contains("24"))
        assertTrue(AiAssistError(AiAssistError.AudioTooLong).message(lang).contains("5"))
      }
      for (code in listOf("audio_changed", "job_conflict", "audio_too_long", "budget", "price_confirm", "uri_lost", "expired")) {
        val s = AiAssistTranscriptionStatus(First, "paused", code, answerIn = if (code == "price_confirm") "pampai" else null)
        assertNotNull(s.action)
        assertNotEquals(s.message("it"), s.message("en"))
        assertNotEquals(s.actionLabel("it"), s.actionLabel("en"))
      }
    }
  }

  @Test fun attesaEsplicitaNonSceglieUnAltroModello() = runTest {
    scenario {
      services = listOf(paid, free)
      start()
      answer = { throw AiAssistCloudFailure(429, now + 60_000) }
      steps(2)
      client.resumeTranscription(First, words = "wait", decisionId = client.transcriptionStatus(First).decisionId)
      restart()
      steps(3)
      assertEquals(1, calls.size)
      now += 60_000
      answer = { AiAssistPiece("ok") }
      steps()
      assertEquals("A", calls.last().service.model)
    }
  }

  @Test fun quotaSenzaDataCambiaChiaveEBackoff() = runTest {
    scenario {
      start(request.copy(onWordsQuota = "wait"))
      answer = { throw AiAssistCloudFailure(429, now - 1) }
      steps(2)
      assertNull(state().eligibleAt)
      worker.runWorker()
      assertEquals(1, calls.size)
      now += 60_000
      steps()
      assertEquals(2, calls.size)
      now += 60_000
      steps()
      assertEquals(2, calls.size)
      services = listOf(paid.copy(keyRevision = 1))
      answer = { AiAssistPiece("ok") }
      steps(2)
      assertEquals("done", state().state)
    }
  }

  @Test fun cambioDellaChiavePrimaDelPrimoByte() = runTest {
    scenario {
      services = listOf(free)
      start()
      beforeDispatch = { services = listOf(free.copy(keyRevision = 2, billing = AiKeyBilling.Billing, microsPerMinute = 10)) }
      steps(3)
      assertEquals(0, calls.size)
      assertEquals(0L, row().receipt.uncertainMicros)
      assertEquals("price_confirm", state().reason)
    }
  }

  @Test fun rispostaInVoloSalvaIlPezzoSenzaProlungareIlLavoro() = runTest {
    scenario {
      start()
      answer = { now = row().expiresAt; AiAssistPiece("ultimo", chargedMicros = 5) }
      steps(3)
      assertEquals("expired", state().reason)
      assertEquals(5L, row().receipt.spentMicros)
      assertEquals(listOf("done", "missing"), read(state()).chunks.map { it.status })
      assertEquals(1, calls.size)
    }
  }

  @Test fun firmeDelPrimoCommit() {
    for ((type, size) in listOf(AiAssistTranscribeJob::class.java to 30,
      AiAssistTranscriptionStatus::class.java to 21, AiAssistTranscribeService::class.java to 9)) {
      assertTrue(type.constructors.any { it.parameterCount == size })
      assertTrue(type.declaredMethods.any { it.name == "copy" && it.parameterCount == size })
      assertTrue(type.declaredMethods.any { it.name == "component$size" })
    }
    val client = Class.forName("dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTranscribeClientKt")
    assertTrue(client.declaredMethods.any { it.name == "resumeTranscription" && it.parameterCount == 6 })
  }
}

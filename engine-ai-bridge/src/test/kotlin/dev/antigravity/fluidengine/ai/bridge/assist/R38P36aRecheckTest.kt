package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

internal fun RecoveryRig.attach(
  codec: AiAssistTranscribeTemps = temps,
  service: AiAssistLongTranscriber = cloud,
  hooks: AiAssistTranscribeEvents = events,
  time: () -> Long = { now },
) {
  worker = AiAssistTranscriptionHost(jobs, service, codec, hooks, time)
  host = scope.p7Host(worker, consent, results)
  client = scope.p7Client(host)
}

class R38P36aRecheckTest {
  @Test fun termineDuranteLaCopiaEValidazioneDeiTagli() = runTest {
    for (tick in listOf(false, true)) scenario {
      var armed = false
      val codec = object : AiAssistTranscribeTemps by temps {
        override suspend fun prepare(job: AiAssistTranscribeJob): AiAssistPreparedAudio {
          now = job.expiresAt - 1
          armed = tick
          val delayed = object : AbstractList<AiAssistTranscribePart>() {
            override val size get() = parts.size
            override fun get(index: Int): AiAssistTranscribePart {
              if (!tick) now = job.expiresAt + 2
              return parts[index]
            }
          }
          return AiAssistPreparedAudio(audio.fingerprint!!, 40, "audio/mp4", 120002, delayed)
        }
      }
      attach(codec, time = { if (armed) now++ else now })
      start()
      steps()
      restart()
      worker.runWorker()
      assertEquals("expired", row().reason)
      assertTrue(calls.isEmpty())
    }
  }

  @Test fun ultimoPostoColParzialeDiSetteGiorniDelPrimoCommit() = runTest {
    scenario {
      limits = AiAssistResultLimits(maxPerApp = 1)
      restart()
      start()
      steps(2)
      val j = row()
      val kind = AiAssistResult.KindTranscript
      val old = results.publish(NotesP7, kind, "application/json", results.newFile(kind).apply {
        writeText(AiAssistTranscriptionResult(First, false, 120002, null, "unknown", j.chunks, emptyList()).json())
      }, opId = First, need = "transcribe")
      jobs.put(j.copy(partialAt = now, resultId = old.id))
      restart(true)
      assertTrue(results.open(old.id, 71).isFile)
      now += 600_001
      restart()
      worker.runWorker()
      assertEquals("done", state().state)
      assertTrue(read(state()).complete)
      assertEquals(2, calls.size)
      denied(old.id)
    }
  }

  @Test fun revocaPrimaDelCommitUnNuovoSiNonRecuperaIlTesto() = runTest {
    for (general in listOf(true, false)) scenario {
      start()
      steps(3)
      val first = state().result!!
      start(request.copy(jobId = Second))
      steps(3)
      val second = client.transcriptionStatus(Second).result!!
      before = { if (it.jobId == First && it.reason == "consent_revoked") throw IOException() }
      val need = if (general) "app" else "transcribe"
      host.setNeedConsent(NotesP7, need, AiAssistConsentState.Denied)
      denied(first.id)
      denied(second.id)
      assertTrue(jobs.get(NotesP7, Second)!!.released)
      before = {}
      host.setNeedConsent(NotesP7, need, AiAssistConsentState.Allowed)
      restart(true)
      assertNull(state().result)
      assertNull(client.transcriptionStatus(Second).result)
      assertTrue(jobs.all().all { it.chunks.isEmpty() && it.released })
      assertEquals(4, calls.size)
    }
  }

  @Test fun rollbackDiRilascioEAnnullamentoNonDistruggeIFile() = runTest {
    for (done in listOf(false, true)) scenario {
      var deleted = false
      attach(object : AiAssistTranscribeTemps by temps {
        override fun delete(job: AiAssistTranscribeJob, part: AiAssistTranscribePart?) {
          if (part == null) deleted = true
        }
      })
      start()
      steps(if (done) 3 else 2)
      val original = state(!done).result!!
      deleted = false
      before = { if (it.released) throw IOException() }
      val rollback = runCatching { if (done) client.releaseTranscription(First) else client.cancelTranscription(First) }
      assertTrue(rollback.exceptionOrNull() is IOException)
      before = {}
      assertFalse(deleted)
      restart()
      assertEquals(original.id, state(!done).result!!.id)
      worker.runWorker()
      assertTrue(read(state()).complete)
    }
  }

  @Test fun rispostaCertaAlTermine() = runTest {
    for (price in listOf(0L, 7L)) scenario {
      start()
      answer = {
        now = row().expiresAt
        throw if (price == 0L) AiAssistCloudFailure.refused(400) else AiAssistCloudFailure.billed(200, price)
      }
      steps(2)
      restart()
      worker.runWorker()
      assertEquals("expired", state().reason)
      assertEquals(listOf("RESPONSE_RECEIVED"), settled)
      assertEquals(price, row().receipt.spentMicros)
      assertEquals(0L, row().receipt.uncertainMicros)
    }
  }

  @Test fun termineDel429TardivoValeAnchePerIlLavoroSuccessivo() = runTest {
    scenario {
      start(request.copy(onWordsQuota = "wait"))
      answer = { now = row().expiresAt; throw AiAssistCloudFailure.refused(429, now + 900_000) }
      steps(2)
      assertEquals("expired", row().reason)
      restart()
      start(request.copy(jobId = Second, onWordsQuota = "wait"))
      answer = { AiAssistPiece("ok") }
      steps(3)
      assertEquals(1, calls.size)
      assertEquals(now + 900_000, client.transcriptionStatus(Second).eligibleAt)
      now += 900_000
      worker.runWorker()
      assertEquals("done", client.transcriptionStatus(Second).state)
    }
  }

  @Test fun waitRestaVincolanteSeScompareIlModelloConParole() = runTest {
    scenario {
      services = listOf(paid, paid.copy(model = "B", timing = "segment"))
      start()
      answer = { throw AiAssistCloudFailure.refused(429, now + 120_000) }
      steps(2)
      client.resumeTranscription(First, words = "wait", decisionId = state().decisionId)
      services = services.drop(1)
      restart()
      answer = { AiAssistPiece("senza parole") }
      steps()
      assertEquals(1, calls.size)
      now += 120_000
      worker.runWorker()
      assertEquals(1, calls.size)
      assertEquals("words_quota", state().reason)
      client.resumeTranscription(First, words = "continue_without_words", decisionId = state().decisionId)
      worker.runWorker()
      assertEquals("done", state().state)
    }
  }

  @Test fun riesameSenzaDataDopoSceltaEDopoArresto() = runTest {
    for (choice in listOf("wait", "continue_without_words")) scenario {
      val alarms = mutableListOf<Long>()
      val hooks = object : AiAssistTranscribeEvents by events {
        override fun enqueue(packageName: String, jobId: String, atMillis: Long) { alarms += atMillis }
      }
      attach(hooks = hooks)
      start()
      answer = { throw AiAssistCloudFailure.refused(429) }
      steps(2)
      alarms.clear()
      client.resumeTranscription(First, words = choice, decisionId = state().decisionId)
      assertTrue(now + 60_000 in alarms)
      alarms.clear()
      attach(hooks = hooks)
      worker.runWorker()
      assertTrue(now + 60_000 in alarms)
      assertNull(state().eligibleAt)
      assertEquals(1, calls.size)
    }
  }

  @Test fun modelloPagatoOSconosciutoConChiaveFree() = runTest {
    for (cost in listOf("unknown", "paid")) scenario {
      services = listOf(free.copy(service = "Gemini", model = "gemini-2.5-flash", cost = cost, microsPerMinute = 100))
      assertEquals(cost, services.single().effectiveCost)
      val estimate = client.transcriptionEstimate(120002)
      if (cost == "unknown") assertNull(estimate.maxMicros) else assertTrue(estimate.maxMicros!! > 0)
      client.transcribe(request.copy(budget = AiAssistTranscribeBudget(maxMicros = 0, currency = "EUR")), audio)
      steps(3)
      assertTrue(calls.isEmpty())
      freeOnly = true
      assertFalse(client.check().transcription!!.ready)
    }
  }

  @Test fun minimoGroqAnchePerUnSecondo() = runTest {
    scenario {
      attach(object : AiAssistTranscribeTemps by temps {
        override suspend fun prepare(job: AiAssistTranscribeJob) =
          AiAssistPreparedAudio(audio.fingerprint!!, 40, "audio/mp4", 1000, listOf(AiAssistTranscribePart(0, 1000, 20)))
      })
      services = listOf(free.copy(model = "whisper-large-v3", billing = AiKeyBilling.Billing, microsPerMinute = 60))
      val estimate = client.transcriptionEstimate(1000)
      assertTrue(estimate.maxMicros!! >= 10)
      start(request.copy(durationMillis = 1000, budget = AiAssistTranscribeBudget(maxMicros = 9, currency = "EUR")))
      steps(2)
      assertEquals("budget", state().reason)
      assertTrue(worker.raiseJobCap(NotesP7, First, 10, "EUR"))
      steps()
      assertEquals(10L, state().estimatedMicros)
      worker.confirmPrice(NotesP7, First, true, state().decisionId)
      steps()
      assertEquals(10L, calls.single().reservedMicros)
      assertEquals(10L, state().receipt!!.spentMicros)
    }
  }

  @Test fun diniegoCertoDopoMarcatoreSenzaRete() = runTest {
    scenario {
      start()
      answer = { throw ProviderAdmissionDenied("selection_changed") }
      steps(2)
      assertEquals(listOf("NOT_DISPATCHED"), settled)
      assertEquals(0L, row().receipt.spentMicros)
      assertEquals(0L, row().receipt.uncertainMicros)
      assertEquals("not_ready", row().reason)
    }
  }

  @Test fun ripiegoRichiedeLaSceltaMostrata() = runTest {
    for (local in listOf(true, false)) scenario {
      services = listOf(paid, paid.copy(model = "B"), paid.copy(model = "C"))
      start()
      answer = { throw AiAssistCloudFailure.refused(429, now + 60_000) }
      steps(2)
      val b = state()
      client.resumeTranscription(First, words = "other_service", decisionId = b.decisionId)
      steps()
      restart()
      val c = state()
      assertEquals("OpenRouter/C", c.fallback)
      assertNotEquals(b.decisionId, c.decisionId)
      if (local) worker.choose(NotesP7, First, "other_service", b.decisionId)
      else client.resumeTranscription(First, words = "other_service", decisionId = b.decisionId)
      answer = { AiAssistPiece("ok") }
      steps()
      assertEquals(listOf("A", "B"), calls.map { it.service.model })
      assertEquals(c.decisionId, state().decisionId)
    }
  }

  @Test fun unNoSenzaIdentitaNonAnnullaIlNuovoPreventivo() = runTest {
    scenario {
      services = listOf(free.copy(billing = AiKeyBilling.Billing, microsPerMinute = 10))
      start()
      steps(2)
      val a = state().decisionId!!
      worker.confirmPrice(NotesP7, First, true, a)
      services = listOf(services.single().copy(microsPerMinute = 15))
      restart()
      steps()
      val b = state().decisionId!!
      worker.confirmPrice(NotesP7, First, false, a)
      worker.confirmPrice(NotesP7, First, false)
      assertEquals(b, state().decisionId)
    }
  }

  @Test fun eccezioneStimaVentiquattroOre() = runTest {
    scenario {
      val e = runCatching { client.transcriptionEstimate(86_400_001) }.exceptionOrNull() as AiAssistException
      for (lang in listOf("it", "en")) assertTrue(e.error.message(lang).contains("24"))
    }
  }

  @Test fun coperturaParzialeNonPromuoveIlPezzo() = runTest {
    scenario {
      start(request.copy(language = "it"))
      answer = {
        AiAssistPiece("uno due", listOf(
          AiAssistTimedSegment(0, 10, "uno", listOf(AiAssistTimedWord("uno", 0, 10))),
          AiAssistTimedSegment(10, 20, "due", if (it.index == 0) emptyList() else listOf(AiAssistTimedWord("due", 10, 20))),
        ))
      }
      steps(2)
      assertEquals("segment", read(state(true)).timing)
      steps()
      restart()
      val result = read(state())
      assertEquals(listOf("segment", "word"), result.chunks.map { it.timing })
      assertEquals(listOf(1, 0, 1, 1), result.segments.map { it.words.size })
      assertEquals("requested", result.languageSource)
    }
  }

  @Test fun quotaEDenaroIndipendentiAncheConHttp200() = runTest {
    for (amount in listOf(7L, null, 0L)) for (late in listOf(false, true)) scenario {
      start(request.copy(onWordsQuota = "wait"))
      answer = {
        if (late) now = row().expiresAt
        throw AiAssistCloudFailure.response(200, 429, amount, now + 90_000)
      }
      steps(2)
      val end = now + 90_000
      restart()
      if (late) assertEquals("expired", row().reason)
      else if (amount == null) assertEquals("uncertain_spend", row().reason)
      val receipt = row().receipt
      assertEquals(amount ?: 11L, receipt.spentMicros)
      assertEquals(if (amount == null) 11L else 0L, receipt.uncertainMicros)
      assertEquals(end, row().control.quotas.values.single().eligibleAt)
      assertEquals(0L, receipt.reservedMicros)
      start(request.copy(jobId = Second))
      steps(3)
      assertEquals(1, calls.size)
      assertEquals(end, client.transcriptionStatus(Second).eligibleAt)
      if (!late && amount == null) worker.choose(NotesP7, First, "skip", state().decisionId)
      now = end
      answer = { AiAssistPiece("ok") }
      worker.runWorker()
      assertEquals("done", client.transcriptionStatus(Second).state)
      if (amount == null) assertEquals(1, calls.count { it.jobId == First && it.index == 0 })
    }
  }

  @Test fun rifiutoPrimaDellaReteETimeoutNonSiConfondono() = runTest {
    for (marked in listOf(false, true)) scenario {
      val transport = object : AiAssistLongTranscriber by cloud {
        override suspend fun transcribe(attempt: AiAssistTranscribeAttempt, onDispatch: () -> Unit): AiAssistPiece {
          if (marked) onDispatch()
          throw AiAssistNotDispatched()
        }
      }
      attach(service = transport)
      start()
      steps(2)
      assertEquals(listOf("NOT_DISPATCHED"), settled)
      assertFalse(row().receipt.spent)
      assertEquals(0L, row().receipt.reservedMicros)
      assertEquals(0L, row().receipt.uncertainMicros)
    }
  }

  @Test fun minimoPerInvioAncheDopoIl413() = runTest {
    scenario {
      val codec = object : AiAssistTranscribeTemps by temps {
        override suspend fun prepare(job: AiAssistTranscribeJob) =
          AiAssistPreparedAudio(audio.fingerprint!!, 40, "audio/mp4", 61_000,
            listOf(AiAssistTranscribePart(0, 60_000, 20), AiAssistTranscribePart(60_000, 61_000, 20)))
        override fun split(job: AiAssistTranscribeJob, part: AiAssistTranscribePart): List<AiAssistTranscribePart> {
          val mid = (part.startMillis + part.endMillis) / 2
          return listOf(part.copy(endMillis = mid), part.copy(startMillis = mid))
        }
      }
      attach(codec)
      services = listOf(free.copy(billing = AiKeyBilling.Billing, microsPerMinute = 60))
      val estimate = client.transcriptionEstimate(61_000)
      assertTrue(estimate.maxMicros!! >= 80)
      start(request.copy(durationMillis = 61_000, budget = AiAssistTranscribeBudget(maxMicros = 70, currency = "EUR")))
      steps(2)
      assertEquals(70L, state().estimatedMicros)
      worker.confirmPrice(NotesP7, First, true, state().decisionId)
      answer = { if (it.index == 1 && !it.part.split) throw AiAssistCloudFailure.refused(413) else AiAssistPiece("ok") }
      worker.runWorker()
      assertEquals("budget", state().reason)
      assertEquals(60L, row().receipt.spentMicros)
      assertTrue(worker.raiseJobCap(NotesP7, First, 80, "EUR"))
      steps()
      assertEquals("price_confirm", state().reason)
      assertEquals(20L, state().estimatedMicros)
      worker.confirmPrice(NotesP7, First, true, state().decisionId)
      worker.runWorker()
      assertEquals(listOf(60L, 10L, 10L, 10L), calls.map { it.reservedMicros })
      assertEquals(80L, state().receipt!!.spentMicros)
    }
  }

  @Test fun nonAutorizzaUnaTariffaDiversaDopoLaScelta() = runTest {
    for (before in listOf(true, false)) scenario {
      services = listOf(paid, paid.copy(model = "B"))
      start()
      answer = { throw AiAssistCloudFailure.refused(429, now + 60_000) }
      steps(2)
      val first = state()
      if (!before) client.resumeTranscription(First, words = "other_service", decisionId = first.decisionId)
      services = listOf(paid, paid.copy(model = "B", microsPerMinute = 20))
      if (before) client.resumeTranscription(First, words = "other_service", decisionId = first.decisionId)
      restart()
      steps()
      val second = state()
      assertEquals(1, calls.size)
      assertEquals("words_quota", second.reason)
      assertNotEquals(first.decisionId, second.decisionId)
      client.resumeTranscription(First, words = "other_service")
      steps()
      assertEquals(1, calls.size)
    }
  }

  @Test fun revocaRestaValidaSeLaPuliziaRimaneImpossibileAlNuovoSi() = runTest {
    scenario {
      start()
      steps(3)
      val old = state().result!!
      before = { if (it.jobId == First && it.reason == "consent_revoked") throw IOException() }
      host.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Denied)
      host.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Allowed)
      restart(true)
      assertNull(state().result)
      denied(old.id)
      start(request.copy(jobId = Second))
      worker.runWorker()
      val keep = client.transcriptionStatus(Second).result!!
      before = {}
      restart(true)
      assertTrue(row().released)
      assertNull(state().result)
      assertEquals(keep.id, client.transcriptionStatus(Second).result!!.id)
      assertEquals(4, calls.size)
    }
  }

  @Test fun ilModelloPuoDichiararePrecisioneInferioreELaLinguaRichiestaNonSostituisceQuellaRilevata() = runTest {
    scenario {
      start(request.copy(language = "it"))
      answer = { part ->
        val s = AiAssistTimedSegment(0, 10, "one", listOf(AiAssistTimedWord("one", 0, 10)))
        if (part.index == 0) AiAssistPiece("one", listOf(s), "en", timing = "segment")
        else AiAssistPiece("one two", listOf(s), "it", languageSource = "requested", timing = "word")
      }
      steps(3)
      val out = read(state())
      assertEquals("en", out.language)
      assertEquals("service", out.languageSource)
      assertEquals(listOf("segment", "segment"), out.chunks.map { it.timing })
      assertEquals(listOf(1, 1), out.segments.map { it.words.size })
    }
  }
}

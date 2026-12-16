package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** R39-AB · La trascrizione mentre PampAI apre i suoi archivi: l'osservazione resta, lo stop anche. */
class R39ABTranscriptionTest {
  private fun RecoveryRig.deferred(ready: () -> Boolean) {
    worker = AiAssistTranscriptionHost(jobs, cloud, temps, events) { now }.deferUntil { ready() }
    host = scope.p7Host(worker, consent, results)
    client = scope.p7Client(host)
  }

  /** Conta le letture dello stato, e le fa cadere finche' [down] e' vero (il processo di PampAI morto). */
  private class Line(scope: TestScope, host: () -> AiAssistHost, var down: Boolean = false) {
    val reads = mutableListOf<Long>()
    val client = AiAssistClient(
      AiAssistClientConfig(),
      { AiAssistClient.Located.Found(AiAssistHostInfo("dev.pampa.pampai", "dev.pampa.pampai.ai.assist", 101)) },
      AiAssistConnector {
        object : AiAssistConnection {
          override fun close() {}
          override fun call(method: String, json: JsonObject, onBatch: ((String) -> Unit)?, onHostDied: (() -> Unit)?): AiAssistReply {
            if (method == "transcribe_status") reads += scope.testScheduler.currentTime
            if (down) return AiAssistReply.Failed
            return AiAssistReply.Ok(
              if (method == AiAssistProtocol.METHOD_NEGOTIATE) {
                AiAssistHostProvider.dispatchImportOrNegotiate(method, host(), NotesP7, json.toString(), null)
              } else AiAssistHostProvider.dispatchExtension(method, host(), NotesCaller, json, null).response,
            )
          }
        }
      },
      StandardTestDispatcher(scope.testScheduler),
    )
  }

  private fun TestScope.pass(millis: Long) {
    testScheduler.advanceTimeBy(millis)
    testScheduler.runCurrent()
  }

  @Test fun losservazioneAspettaLArchivioEArrivaAllEsito() = runTest {
    scenario {
      start()
      var ready = false
      deferred { ready }
      val line = Line(scope, { host })
      val seen = mutableListOf<AiAssistTranscriptionStatus>()
      val job = scope.launch { line.client.observeTranscription(First).collect { seen += it } }
      scope.pass(300_000)
      assertTrue("il lavoro e' vivo: il flusso resta aperto", job.isActive)
      assertEquals("nessuno stato finto", emptyList<String>(), seen.map { it.state })
      assertTrue("niente attesa attiva: ${line.reads}", line.reads.size in 5..15)
      val gaps = line.reads.zipWithNext { a, b -> b - a }
      assertTrue("$gaps", gaps.all { it in 1_000..30_000 } && gaps == gaps.sorted() && gaps.last() == 30_000L)
      ready = true
      worker.runWorker()
      scope.pass(60_000)
      assertEquals("done", seen.last().state)
      assertTrue(job.isCompleted)
    }
  }

  @Test fun losservazioneSopravviveAlProcessoCaduto() = runTest {
    scenario {
      start()
      val line = Line(scope, { host })
      val seen = mutableListOf<AiAssistTranscriptionStatus>()
      val job = scope.launch { line.client.observeTranscription(First).collect { seen += it } }
      scope.pass(500)
      assertEquals(1, seen.size)
      line.down = true
      scope.pass(120_000)
      assertTrue(job.isActive)
      assertEquals(1, seen.size)
      line.down = false
      restart()
      worker.runWorker()
      scope.pass(60_000)
      assertEquals("done", seen.last().state)
      assertTrue(job.isCompleted)
    }
  }

  @Test fun unRifiutoVeroEChiSmetteDiAscoltareChiudono() = runTest {
    scenario {
      start()
      consent.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Denied)
      val seen = mutableListOf<AiAssistTranscriptionStatus>()
      val refused = scope.launch { client.observeTranscription(Second).collect { seen += it } }
      scope.pass(1)
      assertTrue(refused.isCompleted)
      assertEquals("refused", seen.single().state)
    }
    scenario {
      val seen = mutableListOf<AiAssistTranscriptionStatus>()
      val gone = scope.launch { client.observeTranscription(Second).collect { seen += it } }
      scope.pass(1)
      assertTrue(gone.isCompleted)
      assertEquals(AiAssistError.ResultGone, seen.single().error?.code)
      deferred { false }
      val line = Line(scope, { host })
      val job = scope.launch { line.client.observeTranscription(First).collect { seen += it } }
      scope.pass(2_000)
      job.cancel()
      val reads = line.reads.size
      scope.pass(300_000)
      assertEquals("nessuna lettura dopo", reads, line.reads.size)
      assertFalse(job.isActive)
    }
  }

  @Test fun loStopDuranteLAperturaFermaPrimaDiSpendere() = runTest {
    for (killed in listOf(false, true)) for (done in 0..1) scenario {
      start()
      if (done == 1) steps(2)
      val before = calls.size
      assertEquals(done, before)
      var ready = false
      deferred { ready }
      val answer = client.cancelTranscription(First)
      assertEquals("refused", answer.state)
      assertEquals(AiAssistError.NotReady, answer.error?.code)
      assertEquals(AiAssistTranscribe.ReasonStopKept, answer.error?.reason)
      assertFalse("non c'e' niente da riprovare", answer.retryable)
      assertEquals(null, answer.action)
      assertEquals("Aria si sta avviando. La trascrizione si ferma appena è pronta.", answer.message("it"))
      assertEquals("Aria is starting. The transcription stops as soon as she’s ready.", answer.message("en"))
      assertFalse("nessun identificativo nei nomi dei file", root.walk().any { First in it.name || NotesP7 in it.name })
      if (killed) restart() else ready = true
      worker.runWorker()
      assertEquals("nessun invio dopo lo stop", before, calls.size)
      assertEquals("cancelled", state().state)
      assertEquals("by_app", state().reason)
      assertTrue("il segno si toglie", root.walk().none { it.name.startsWith(".stop-") })
    }
  }

  @Test fun loStopNonToccaGliAltriLavoriNeUnaRichiestaNuova() = runTest {
    scenario {
      start()
      var ready = false
      deferred { ready }
      client.cancelTranscription(Second)
      ready = true
      worker.runWorker()
      assertEquals("done", state().state)
      start(request.copy(jobId = Second))
      worker.runWorker()
      assertEquals("done", client.transcriptionStatus(Second).state)
    }
  }

  @Test fun seLAnnullamentoNonRiesceNonParteNiente() = runTest {
    scenario {
      start()
      var ready = false
      deferred { ready }
      client.cancelTranscription(First)
      ready = true
      before = { if (it.state == "cancelled") throw java.io.IOException("disco") }
      assertTrue("resta da fare", worker.runWorker())
      assertEquals(0, calls.size)
      before = {}
      worker.runWorker()
      assertEquals(0, calls.size)
      assertEquals("cancelled", state().state)
    }
  }

  @Test fun senzaConsensoOConUnaRichiestaVecchiaLoStopNonSiPromette() = runTest {
    scenario {
      start()
      deferred { false }
      val old = AiAssistHostProvider.dispatchExtension("transcribe_cancel", host, NotesCaller,
        kotlinx.serialization.json.Json.parseToJsonElement("""{"protocol":4,"jobId":"$First"}""") as JsonObject, null).response
      assertFalse("stop_kept" in old.toString())
      consent.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Denied)
      assertEquals(AiAssistError.ConsentRequired, client.cancelTranscription(First).error?.code)
      assertTrue(root.walk().none { it.name.startsWith(".stop-") })
    }
  }
}

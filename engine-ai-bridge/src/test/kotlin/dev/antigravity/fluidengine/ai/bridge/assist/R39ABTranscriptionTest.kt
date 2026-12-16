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
}

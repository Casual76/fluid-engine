package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.*
import org.junit.Test

class R39P97AttachTest {
  @Test fun domandeSubitoEStessaCodaQuandoIlDepositoRisponde() = runTest {
    scenario {
      start()
      steps()
      val queued = row()
      var ready = false
      val storage = object : AiAssistTranscribeJobs by jobs {
        override fun all(): List<AiAssistTranscribeJob> {
          if (!ready) throw IOException("deposito indisponibile")
          return jobs.all()
        }
      }
      val enqueued = mutableListOf<String>()
      val schedule = object : AiAssistTranscribeEvents by events {
        override fun enqueue(packageName: String, jobId: String, atMillis: Long) { enqueued += jobId }
      }
      worker = AiAssistTranscriptionHost(storage, cloud, temps, schedule) { now }
      val exec = ScriptedExecutor { _, sink -> sink.text("risposta") }
      host = AiAssistHost(exec, consent, scope = scope, io = StandardTestDispatcher(testScheduler),
        texts = AiAssistTextChats(InMemoryAiAssistChatStore()), results = results, parts = listOf(worker))
      client = scope.p7Client(host)
      val ask = askJson(AiAssistRequest(AiAssistTask.answer("domanda"), history = AiAssistRequest.HistoryNone))
      val listener = RecordingListener({ now })
      assertNull(host.ask(NotesCaller, ask, listener).response.errorCode())
      testScheduler.advanceUntilIdle()
      assertEquals("risposta", listener.progress().text)
      assertEquals("not_ready", client.check().transcription?.reason)
      for (s in listOf(state(), client.transcribe(request.copy(jobId = Second), audio))) {
        assertEquals("refused", s.state)
        assertEquals("not_ready", s.error?.code)
        assertTrue(s.retryable)
        assertTrue(s.error!!.retryAfterMillis!! > 0)
        assertEquals(s.message("it"), s.error.message("it"))
        assertEquals("Riprova", s.actionLabel("it"))
        assertTrue(s.message("en").contains("transcription", ignoreCase = true))
      }
      assertTrue(worker.runWorker())
      assertEquals(listOf(queued), jobs.all())
      assertTrue(enqueued.isEmpty())
      ready = true
      assertEquals("queued", state().state)
      assertTrue(client.check().transcription!!.ready)
      assertEquals(listOf(First), enqueued)
      assertFalse(worker.runWorker())
      assertTrue(read(state()).complete)
      assertEquals(listOf(0, 1), calls.map { it.index })
    }
  }

  @Test fun ripresaDalWorkerDopoUnErroreATardaInizializzazione() = runTest {
    scenario {
      start()
      var attempts = 0
      attach(codec = object : AiAssistTranscribeTemps by temps {
        override fun cleanOrphans(live: List<AiAssistTranscribeJob>) {
          assertEquals(listOf(First), live.map { it.jobId })
          if (++attempts == 1) error("non ancora pronto")
        }
      })
      assertFalse(worker.runWorker())
      assertEquals(2, attempts)
      assertEquals("done", state().state)
      assertEquals(2, calls.size)
    }
  }

  @Test fun ancheUnaParteDiversaPuoRiprovareSenzaRicreareAria() = runTest {
    var ready = false
    var attempts = 0
    val part = object : AiAssistHostPart() {
      override val feature = AiAssistFeatures.Correct
      override fun attach(host: AiAssistHost) {
        attempts++
        check(ready)
      }
      override val methods = mapOf("prova" to AiAssistPartMethod { _, _, _ ->
        check(ready)
        AiAssistHost.AskOutcome(buildJsonObject {}, null)
      })
    }
    val host = p7Host(part)
    val method = host.partMethod("prova")!!
    assertEquals("not_ready", method.call(NotesCaller, null, null).response.errorCode())
    ready = true
    repeat(2) { assertNull(method.call(NotesCaller, null, null).response.errorCode()) }
    assertEquals(3, attempts)
  }

  @Test fun attesaEsplicitaSenzaLeggereUnElencoProvvisorioVuoto() = runTest {
    scenario {
      start()
      var ready = false
      var cleanups = 0
      val storage = object : AiAssistTranscribeJobs by jobs {
        override fun all() = if (ready) jobs.all() else emptyList()
      }
      val codec = object : AiAssistTranscribeTemps by temps {
        override fun cleanOrphans(live: List<AiAssistTranscribeJob>) {
          cleanups++
          assertEquals(First, live.single().jobId)
        }
      }
      worker = AiAssistTranscriptionHost(storage, cloud, codec, events) { now }
      worker.deferUntil { ready }
      host = scope.p7Host(worker, consent, results)
      client = scope.p7Client(host)
      assertEquals("not_ready", state().error?.code)
      assertEquals(0, cleanups)
      ready = true
      repeat(2) { assertTrue(worker.retryAttach()) }
      assertEquals(1, cleanups)
      assertEquals("preparing", state().state)
    }
  }

  @Test fun dueTentativiSimultaneiRipristinanoLaCodaUnaVoltaSola() = runTest {
    scenario {
      start()
      var ready = false
      val inside = CountDownLatch(1)
      val resume = CountDownLatch(1)
      val deliveries = mutableListOf<String>()
      val schedule = object : AiAssistTranscribeEvents by events {
        override fun enqueue(packageName: String, jobId: String, atMillis: Long) {
          inside.countDown()
          check(resume.await(10, TimeUnit.SECONDS))
          deliveries += jobId
        }
      }
      worker = AiAssistTranscriptionHost(jobs, cloud, temps, schedule) { now }.deferUntil { ready }
      host = scope.p7Host(worker, consent, results)
      client = scope.p7Client(host)
      ready = true
      val task = FutureTask<Boolean> { worker.retryAttach() }
      val thread = Thread(task).apply { start() }
      try {
        assertTrue(inside.await(5, TimeUnit.SECONDS))
        assertFalse(worker.retryAttach())
        assertEquals("not_ready", state().error?.code)
      } finally {
        resume.countDown()
        thread.join(10_000)
      }
      assertTrue(task.get(1, TimeUnit.SECONDS))
      assertTrue(worker.retryAttach())
      assertEquals(listOf(First), deliveries)
    }
  }
}

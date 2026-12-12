package dev.antigravity.fluidengine.ai.provider

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.*
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Tutti i corpi sono costruiti per la prova. Le barriere non modificano mai i dati letti. */
class R38P8DispatchBoundaryTest {
  @get:Rule val folder = TemporaryFolder()
  private val groq = ProviderId.GROQ
  private val audio get() = folder.newFile().apply { writeBytes(byteArrayOf(1)) }
  private val options = TranscribeOptions(AiDefaults.GROQ_STT, "it", null, longJob = true)
  private val photo = ImageEditRequest("gemini-nano-banana-3", byteArrayOf(1), "image/png", "blu")
  private val path = "/openai/v1/audio/transcriptions"

  private class PausingStore(val disk: DataStore<Preferences>) : DataStore<Preferences> by disk {
    val pause = AtomicBoolean()
    val waiting = CompletableDeferred<Unit>()
    val resume = CompletableDeferred<Unit>()
    override val data: Flow<Preferences> get() = disk.data.onStart {
      if (pause.compareAndSet(true, false)) {
        waiting.complete(Unit)
        resume.await()
      }
    }
  }

  @Test fun filterChangedDuringLastKeyReadBeforeAudio() = finalRead(groq, "filter")
  @Test fun filterChangedDuringLastKeyReadBeforePhoto() = finalRead(ProviderId.GEMINI, "filter")
  @Test fun catalogueChangedDuringLastKeyReadBeforeAudio() = finalRead(groq, "catalogue")
  @Test fun catalogueChangedDuringLastKeyReadBeforePhoto() = finalRead(ProviderId.GEMINI, "catalogue")
  @Test fun cancelledDuringLastKeyReadIsCertainlyLocal() = finalRead(groq, "cancel")
  @Test fun keyChangedDuringLastRead() = finalRead(groq, "key")

  private fun finalRead(id: ProviderId, change: String) = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    fun store(name: String) = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "$name.preferences_pb") }
    val barrier = PausingStore(store("keys"))
    try {
      val keys = AiKeyStore(barrier, object : SecretCipher {
        override fun encrypt(plain: String) = plain
        override fun decrypt(blob: String) = blob
      })
      keys.set(id, "fixture")
      keys.markVerified(id, 1)
      check(keys.setBilling(id, AiKeyBilling.Billing, keys.fingerprint(id)!!))
      val settings = AiSettingsStore(store("settings"))
      settings.setModelStyle(AiModelStyleChoice(freeOnly = false))
      val catalogues = ModelCatalogStore(folder.root)
      val opens = AtomicInteger()
      val posts = AtomicInteger()
      TinyHttpServer().use { s ->
        s.handle(path) { _, r -> posts.incrementAndGet(); r.reply(200, """{"text":"ok"}""") }
        s.handle("/v1beta/models/gemini-nano-banana-3:generateContent") { _, r ->
          posts.incrementAndGet()
          r.reply(200, """{"candidates":[{"content":{"parts":[{"inlineData":{"mimeType":"image/webp",
            "data":"UklGRjAAAABXRUJQVlA4TCMAAAAvP8ALAA/wlP93/z/lf/7jAWraNmDCn3QBzDei/xMge3jPHwA="}}]}}]}""")
        }
        val http = s.localHttp { opens.incrementAndGet() }
        val factory = ProviderFactory(http, keys, settings, "", "", catalogues)
        val client = factory.build(id, settings.current())!!.provider
        val settlements = mutableListOf<ProviderSettlement>()
        val observer = object : ProviderAttemptLifecycle {
          override suspend fun beforeAttempt(attempt: ProviderAttempt) { barrier.pause.set(true) }
          override suspend fun afterAttempt(settlement: ProviderSettlement) { settlements += settlement }
        }
        val signals = AtomicInteger()
        val job = async(ProviderExecutionContext("job", "piece", observer) + ProviderTransportStart { signals.incrementAndGet() }) {
          if (id == groq) client.transcribe(audio, "audio/wav", options)
          else (client as ImageEditProvider).editImage(photo)
        }
        withTimeout(10_000) { barrier.waiting.await() }
        assertEquals(0, opens.get())
        when (change) {
          "filter" -> {
            settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
            assertTrue(settings.current().modelStyle.freeOnly)
          }
          "catalogue" -> {
            val empty = ModelCatalogue(emptyList(), emptyList())
            catalogues.save(id, empty)
            assertEquals(empty, ModelCatalogStore(folder.root).load(id))
          }
          "key" -> keys.set(id, "replacement")
          "cancel" -> job.cancel()
        }
        assertEquals(0, opens.get())
        barrier.resume.complete(Unit)
        val failure = runCatching { job.await() }.exceptionOrNull()
        assertEquals(0, opens.get())
        assertEquals(0, posts.get())
        assertEquals(0, signals.get())
        if (change == "cancel") assertTrue(failure is CancellationException)
        else assertEquals("selection_changed", (failure as ProviderAdmissionDenied).reason)
        val receipt = settlements.single()
        assertEquals(ProviderAttemptOutcome.NOT_DISPATCHED, receipt.outcome)
        assertEquals(ProviderDispatchCertainty.NOT_DISPATCHED, receipt.certainty)
        assertNull(receipt.usage)
        assertNull(receipt.httpStatus)
      }
    } finally {
      barrier.resume.complete(Unit)
      scope.cancel()
    }
  }

  @Test fun chatAndStreamAreIndependentOfVoiceModel() = runBlocking {
    TinyHttpServer().use { s ->
      R38Clients(folder.root, s.localHttp()).use { c ->
        val ready = c.ready(groq, AiKeyBilling.Free)
        c.settings.setSttModel(groq, "whisper-large-v3-turbo")
        s.handle("/openai/v1/chat/completions") { request, response ->
          if ("\"stream\":true" in request.body.decodeToString()) {
            response.begin(200)
            response.write("data: {\"choices\":[{\"delta\":{\"content\":\"ok\"}}]}\n\ndata: [DONE]\n\n")
          } else response.reply(200, """{"choices":[{"message":{"content":"ok"}}]}""")
        }
        val request = ChatRequest(ready.chatModel, listOf(Message.User("ora")))
        assertEquals("ok", ready.provider.complete(request).message.text)
        assertTrue(ready.provider.stream(request).toList().last() is ChatDelta.Finish)
        assertEquals("selection_changed", runCatching { ready.provider.transcribe(audio, "audio/wav", options) }.exceptionOrNull()?.message)
      }
    }
  }

  @Test fun finalSignalFollowsAdmissionAndCanStopTheTransport() = runBlocking {
    TinyHttpServer().use { s ->
      val events = mutableListOf<String>()
      val client = GroqProvider(s.localHttp { events += "open" }, "")
      s.handle(path) { _, r -> r.reply(200, """{"text":"ok"}""") }
      for (stop in listOf("budget", "dispatch", "none")) {
        events.clear()
        val observer = object : ProviderAttemptLifecycle {
          override suspend fun beforeAttempt(attempt: ProviderAttempt) {
            events += "admit"
            if (stop == "budget") throw ProviderAdmissionDenied("budget")
          }
          override suspend fun afterAttempt(settlement: ProviderSettlement) { events += settlement.outcome.name }
        }
        val signal: (ProviderAttempt) -> Unit = {
          events += "dispatch"
          if (stop == "dispatch") throw CancellationException("stop")
        }
        val context = ProviderExecutionContext("job", "piece", observer) { events += "audit" }
        val boundary = ProviderTransportStart(signal)
        val call = runCatching { withContext(context + boundary) { client.transcribe(audio, "audio/wav", options) } }
        assertEquals(stop == "none", call.isSuccess)
        val suffix = when (stop) {
          "budget" -> emptyList()
          "dispatch" -> listOf("dispatch", "NOT_DISPATCHED")
          else -> listOf("dispatch", "open", "SUCCESS")
        }
        assertEquals(listOf("audit", "admit") + suffix, events)
      }
    }
  }

  @Test fun cancellationAfterBodyStaysUncertain() = runBlocking {
    TinyHttpServer().use { s ->
      val received = CompletableDeferred<Unit>()
      val release = CountDownLatch(1)
      val calls = R38Calls()
      s.handle(path) { _, _ -> received.complete(Unit); release.await(8, TimeUnit.SECONDS) }
      val client = GroqProvider(s.localHttp(), "")
      val pending = async(ProviderExecutionContext("job", "piece", calls)) { client.transcribe(audio, "audio/wav", options) }
      withTimeout(8000) { received.await() }
      pending.cancel()
      release.countDown()
      pending.join()
      assertEquals(ProviderDispatchCertainty.MAY_HAVE_DISPATCHED, calls.settlements.single().certainty)
      assertEquals(ProviderAttemptOutcome.CANCELLED, calls.settlements.single().outcome)
    }
  }

  @Test fun signalDoesNotHoldLockAndRevocationDuringDurableWritePreventsOpening() = runBlocking {
    TinyHttpServer().use { s ->
      val opens = AtomicInteger()
      val signal = CompletableDeferred<Unit>()
      val release = CountDownLatch(1)
      R38Clients(folder.root, s.localHttp { opens.incrementAndGet() }).use { c ->
        val client = c.ready(groq, AiKeyBilling.Billing, false).provider
        val calls = R38Calls()
        val pending = async(ProviderExecutionContext("job", "piece", calls) + ProviderTransportStart { attempt ->
          check(attempt.attemptId == calls.attempts.single().attemptId)
          check(signal.complete(Unit))
          check(release.await(10, TimeUnit.SECONDS))
        }) { client.transcribe(audio, "audio/wav", options) }
        withTimeout(8000) { signal.await() }
        try {
          c.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
          assertTrue(c.settings.current().modelStyle.freeOnly)
          assertEquals(0, opens.get())
        } finally {
          release.countDown()
        }
        assertEquals("selection_changed", runCatching { pending.await() }.exceptionOrNull()?.message)
        assertEquals(0, opens.get())
        assertEquals(ProviderAttemptOutcome.NOT_DISPATCHED, calls.settlements.single().outcome)
      }
    }
  }

  @Test fun secondObserverDenialReleasesFirstWithoutSignalling() = runBlocking {
    TinyHttpServer().use { s ->
      val opens = AtomicInteger()
      val client = GeminiProvider(s.localHttp { opens.incrementAndGet() }, "")
      val calls = R38Calls()
      val veto = R38Calls(0)
      val context = ProviderExecutionContext("photo", "edit", calls) + ProviderTransportStart { error("unexpected dispatch") }
      val failure = runCatching {
        withContext(context) {
          client.editImage(ImageEditRequest(photo.model, photo.bytes, photo.mime, photo.instruction, lifecycle = veto))
        }
      }.exceptionOrNull()
      assertEquals("budget", (failure as ProviderAdmissionDenied).reason)
      assertEquals(0, opens.get())
      assertEquals(ProviderAttemptOutcome.NOT_DISPATCHED, calls.settlements.single().outcome)
      assertTrue(veto.settlements.isEmpty())
    }
  }

  @Test fun secondCatalogueHandleAlsoInvalidatesAnOldSelection() = runBlocking {
    TinyHttpServer().use { s ->
      val opens = AtomicInteger()
      R38Clients(folder.root, s.localHttp { opens.incrementAndGet() }).use { c ->
        val old = ModelInfo(options.model, "old", ModelKind.STT)
        c.catalogs.save(groq, ModelCatalogue(emptyList(), listOf(old)))
        val client = c.ready(groq, AiKeyBilling.Free).provider
        ModelCatalogStore(folder.root).save(groq, ModelCatalogue(emptyList(), emptyList()))
        val failure = runCatching { client.transcribe(audio, "audio/wav", options) }.exceptionOrNull()
        assertEquals(0, opens.get())
        assertEquals("selection_changed", failure?.message)
      }
    }
  }
}

package dev.antigravity.fluidengine.ai.provider

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.selects.select
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

private typealias PreferenceStore = DataStore<Preferences>

private object TestCipher : SecretCipher {
  override fun encrypt(plain: String) = plain
  override fun decrypt(blob: String) = blob
}

private class Delegate(store: PreferenceStore) : PreferenceStore by store

/** Ferma la schedulazione di una sola continuazione di DataStore 1.1.1, senza toccare i dati. */
private class ControlledDispatcher : CoroutineDispatcher() {
  val arrived = CompletableDeferred<Unit>()
  val release = CountDownLatch(1)
  private val armed = AtomicBoolean()
  fun arm() { armed.set(true) }

  override fun dispatch(context: CoroutineContext, block: Runnable) {
    val pause = armed.get() && "transformAndWrite" in block.toString() && armed.compareAndSet(true, false)
    Dispatchers.IO.dispatch(context) {
      if (pause) {
        arrived.complete(Unit)
        check(release.await(15, TimeUnit.SECONDS))
      }
      block.run()
    }
  }
}

private object WriterDispatcher : CoroutineDispatcher() {
  override fun dispatch(context: CoroutineContext, block: Runnable) {
    Dispatchers.IO.dispatch(context) {
      // Come in WriterControl, la trasformazione viene accodata. Le barriere sotto decidono l'ordine.
      Thread.sleep(25)
      block.run()
    }
  }
}

private class CapturedRead(private val delegate: PreferenceStore) : PreferenceStore by delegate {
  val arrived = CompletableDeferred<Unit>()
  val resume = CompletableDeferred<Unit>()
  val armed = AtomicBoolean()
  override val data: Flow<Preferences> get() = delegate.data.onEach {
    if (armed.compareAndSet(true, false)) {
      arrived.complete(Unit)
      resume.await()
    }
  }
}

@RunWith(Parameterized::class)
class R38P8WriterLifetimeTest(
  private val id: ProviderId,
  private val phase: String,
  private val change: String,
  private val startAfterAdmission: Boolean,
) {
  @get:Rule val folder = TemporaryFolder()

  companion object {
    @JvmStatic @Parameterized.Parameters(name = "{0}-{1}-{2}-late={3}")
    fun cases() = listOf(ProviderId.GROQ, ProviderId.GEMINI).flatMap { id ->
      listOf("read", "callback").flatMap { phase ->
        listOf("filter", "revoke", "billing", "delegateFilter", "delegateBilling", "delegateKey", "alias").flatMap { change ->
          val starts = if (change in setOf("filter", "revoke", "billing")) listOf(false, true) else listOf(false)
          starts.map { arrayOf<Any>(id, phase, change, it) }
        }
      }
    }
  }

  @Test fun noDispatchAfterPublication() = runBlocking {
    val io = ControlledDispatcher()
    val disk = CoroutineScope(SupervisorJob() + io)
    val hold = CountDownLatch(1)
    val signal = CompletableDeferred<Unit>()
    val read = CapturedRead(AiDataStores.open(File(folder.root, "keys.preferences_pb"), disk))
    val settingsDisk = AiDataStores.open(File(folder.root, "settings.preferences_pb"), disk)
    val keys = AiKeyStore(read, TestCipher)
    val settings = AiSettingsStore(settingsDisk)
    val catalog = ModelCatalogStore(folder.root)
    val photo = id == ProviderId.GEMINI
    val changeBilling = change == "billing" || change == "delegateBilling"
    val initiallyFree = !photo && changeBilling
    val model = if (photo) "gemini-nano-banana-3" else AiDefaults.GROQ_STT
    val audio = folder.newFile().apply { writeBytes(byteArrayOf(1)) }
    val opens = AtomicInteger()
    val posts = AtomicInteger()
    val admitted = AtomicInteger()
    val closures = mutableListOf<ProviderSettlement>()
    val second = R38Calls()
    val observer = object : ProviderAttemptLifecycle {
      override suspend fun beforeAttempt(attempt: ProviderAttempt) {
        admitted.incrementAndGet()
        if (phase == "read") read.armed.set(true)
      }
      override suspend fun afterAttempt(settlement: ProviderSettlement) { closures += settlement }
    }
    val boundary = ProviderTransportStart {
      if (phase == "callback") {
        signal.complete(Unit)
        check(hold.await(15, TimeUnit.SECONDS))
      }
    }
    try {
      TinyHttpServer().use { server ->
        val http = server.localHttp { opens.incrementAndGet() }
        server.handle("/openai/v1/audio/transcriptions") { _, r -> posts.incrementAndGet(); r.reply(200, """{"text":"ok"}""") }
        server.handle("/v1beta/models/$model:generateContent") { _, r -> posts.incrementAndGet(); r.reply(200, "{}") }
        keys.set(id, "fixture")
        keys.markVerified(id, 1)
        val fingerprint = keys.fingerprint(id)!!
        check(keys.setBilling(id, if (initiallyFree) AiKeyBilling.Free else AiKeyBilling.Billing, fingerprint))
        settings.setModelStyle(AiModelStyleChoice(freeOnly = initiallyFree))
        val selected = ProviderFactory(http, keys, settings, "", "", catalog).build(id, settings.current())!!.provider
        val wrapped = change.startsWith("delegate")
        val keyWriter = if (wrapped) AiKeyStore(Delegate(read), TestCipher) else keys
        val settingsWriter = if (wrapped) AiSettingsStore(Delegate(settingsDisk)) else settings
        val newBilling = if (initiallyFree) AiKeyBilling.Billing else AiKeyBilling.Free

        suspend fun write() {
          when (change) {
            "filter", "delegateFilter" -> settingsWriter.setModelStyle(AiModelStyleChoice(freeOnly = true))
            "billing", "delegateBilling" -> check(keyWriter.setBilling(id, newBilling, fingerprint))
            "revoke", "delegateKey" -> keyWriter.set(id, null)
            "alias" -> {
              val alias = Files.createSymbolicLink(File(folder.root, "alias").toPath(), folder.root.toPath())
              ModelCatalogStore(alias.toFile()).save(id, ModelCatalogue(emptyList(), emptyList()))
            }
          }
        }
        suspend fun published(): Boolean = when (change) {
          "filter", "delegateFilter" -> settings.current().modelStyle.freeOnly
          "billing", "delegateBilling" -> keys.currentStates().getValue(id).billing == newBilling
          "alias" -> File(folder.root, "models-${id.id}.json").exists()
          else -> !keys.currentStates().getValue(id).present
        }

        // La scrittura annullata è già nello scope del deposito quando inizia la richiesta.
        val cancelledWriter = !wrapped && change != "alias"
        suspend fun cancelWriter() = coroutineScope {
          io.arm()
          val writer = async(WriterDispatcher) { write() }
          withTimeout(7000) { io.arrived.await() }
          withTimeout(7000) { writer.cancelAndJoin() }
          assertFalse(published())
        }
        if (cancelledWriter && !startAfterAdmission) cancelWriter()
        supervisorScope {
          val pending = async(Dispatchers.Default + ProviderExecutionContext("job", "piece", observer) + boundary) {
            if (photo) (selected as ImageEditProvider).editImage(
              ImageEditRequest(model, byteArrayOf(1), "image/png", "blu", lifecycle = second))
            else selected.transcribe(audio, "audio/wav", TranscribeOptions(model, null, null, longJob = true))
          }
          // Una scrittura ancora attiva può già fermare il tentativo prima dell'ammissione.
          val paused = if (phase == "read") read.arrived else signal
          val reached = withTimeout(7000) { select { paused.onAwait { true }; pending.onJoin { false } } }
          if (!cancelledWriter || startAfterAdmission) assertTrue(reached)
          assertEquals(0, opens.get())
          if (startAfterAdmission) cancelWriter()
          if (cancelledWriter) io.release.countDown() else write()
          withTimeout(7000) { while (!published()) delay(5) }
          assertEquals(0, opens.get())
          assertEquals(0, posts.get())
          read.resume.complete(Unit)
          hold.countDown()
          val error = runCatching { pending.await() }.exceptionOrNull()
          assertEquals(0, opens.get())
          assertEquals(0, posts.get())
          assertEquals("selection_changed", (error as ProviderAdmissionDenied).reason)
          assertEquals(admitted.get(), closures.size)
          if (reached) assertEquals(1, closures.size)
          if (photo) assertEquals(closures, second.settlements)
          closures.forEach {
            assertEquals(ProviderAttemptOutcome.NOT_DISPATCHED, it.outcome)
            assertEquals(ProviderDispatchCertainty.NOT_DISPATCHED, it.certainty)
            assertNull(it.httpStatus)
            assertNull(it.usage)
          }
        }
      }
    } finally {
      hold.countDown()
      io.release.countDown()
      read.resume.complete(Unit)
      disk.coroutineContext.job.cancelAndJoin()
    }
  }
}

class R38P8StoreCancellationTest {
  @get:Rule val folder = TemporaryFolder()

  @Test fun cancelledBeforeEntryNeverMutates() = runBlocking {
    val disk = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
      val settings = AiSettingsStore.open(folder.root.resolve("before.preferences_pb"), scope = disk)
      val job = launch {
        currentCoroutineContext().job.cancel()
        settings.setModelStyle(AiModelStyleChoice(freeOnly = false))
      }
      job.join()
      assertTrue(settings.current().modelStyle.freeOnly)
    } finally {
      disk.coroutineContext.job.cancelAndJoin()
    }
  }

  @Test fun callerCanCancelASuspendedTransformAndAQueuedRemoval() = runBlocking {
    val disk = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val keys = AiKeyStore.open(File(folder.root, "queue.preferences_pb"), TestCipher, disk)
    val id = ProviderId.GROQ
    val entered = CompletableDeferred<Unit>()
    val left = CompletableDeferred<Unit>()
    try {
      keys.set(id, "fixture")
      withTimeout(7000) {
        val active = launch {
          keys.markVerified<Unit>(id, "fixture", 1) {
            entered.complete(Unit)
            try {
              awaitCancellation()
            } finally {
              left.complete(Unit)
            }
          }
        }
        entered.await()
        val queued = launch(start = CoroutineStart.UNDISPATCHED) { keys.set(id, null) }
        queued.cancelAndJoin()
        active.cancelAndJoin()
        left.await()
        // Il deposito elabora anche un nuovo messaggio dopo entrambi gli annullamenti.
        assertTrue(keys.markVerified(id, "fixture", 2))
        assertEquals(2L, keys.currentStates().getValue(id).verifiedAtMillis)
        // Anche la ricezione delle due conferme può essere schedulata dopo il terzo messaggio.
        val revision = keys.revisions.provider.getValue(id)
        while (runCatching { SelectionRevision.Read(listOf(revision)).check() }.isFailure) delay(5)
      }
    } finally {
      disk.coroutineContext.job.cancelAndJoin()
    }
  }

  @Test fun closingTheStoreBeforeOrDuringWriteReleasesTheCaller() = runBlocking {
    for (during in listOf(false, true)) {
      val io = ControlledDispatcher()
      val disk = CoroutineScope(SupervisorJob() + io)
      val settings = AiSettingsStore.open(File(folder.root, "stop-$during.preferences_pb"), scope = disk)
      settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
      if (during) io.arm() else disk.coroutineContext.job.cancelAndJoin()
      try {
        supervisorScope {
          val writer = async(WriterDispatcher) { settings.setModelStyle(AiModelStyleChoice(freeOnly = false)) }
          if (during) withTimeout(7000) { io.arrived.await() }
          disk.cancel()
          io.release.countDown()
          withTimeout(7000) { writer.join(); disk.coroutineContext.job.join() }
          assertTrue(writer.isCompleted)
          withTimeout(7000) {
            while (runCatching { SelectionRevision.Read(listOf(settings.revisions.common)).check() }.isFailure) delay(5)
          }
        }
      } finally {
        io.release.countDown()
        disk.cancel()
      }
    }
  }
}

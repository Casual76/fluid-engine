package dev.antigravity.fluidengine.ai.provider

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.*
import dev.antigravity.fluidengine.ai.speech.Transcriber
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Tutte le risposte sono simulate. Il contatore precede l'apertura anche per indirizzi imprevisti. */
class R38P8AdmissionTest {
  @get:Rule val folder = TemporaryFolder()
  private val audio get() = folder.newFile().apply { writeBytes(byteArrayOf(1)) }
  private val groq = ProviderId.GROQ
  private val gemini = ProviderId.GEMINI
  private val options = TranscribeOptions(AiDefaults.GROQ_STT, "it", null, TranscriptionTiming.WORD)
  private val edit = ImageEditRequest("gemini-nano-banana-3", byteArrayOf(1), "image/png", "blu")
  private val path = "/openai/v1/audio/transcriptions"
  private val ok = """{"text":"ok"}"""
  private val opens = AtomicInteger()

  @Test fun changingKeyWhileDecryptingCannotMixTwoRevisions() = runBlocking {
    TinyHttpServer().use { server ->
      val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
      val entered = CountDownLatch(1)
      val release = CountDownLatch(1)
      try {
        fun store(name: String) = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "$name.preferences_pb") }
        val keys = AiKeyStore(store("keys"), object : SecretCipher {
          override fun encrypt(plain: String) = plain
          override fun decrypt(blob: String): String {
            entered.countDown()
            check(release.await(10, TimeUnit.SECONDS))
            return blob
          }
        })
        val settings = AiSettingsStore(store("settings"))
        val factory = ProviderFactory(server.localHttp { opens.incrementAndGet() }, keys, settings, "", "")
        suspend fun replace(value: String, billing: AiKeyBilling) {
          keys.set(groq, value)
          keys.markVerified(groq, 1)
          check(keys.setBilling(groq, billing, keys.fingerprint(groq)!!))
        }
        replace("fixture-A", AiKeyBilling.Billing)
        val building = async(Dispatchers.IO) { factory.build(groq, settings.current()) }
        check(entered.await(10, TimeUnit.SECONDS))
        replace("fixture-B", AiKeyBilling.Free)
        release.countDown()
        server.handle(path) { _, r -> r.reply(200, ok) }
        val stale = building.await()
        if (stale != null) {
          assertEquals(AiKeyBilling.Billing, stale.billing)
          assertTrue(runCatching { stale.provider.transcribe(audio, "audio/wav", options) }.isFailure)
        }
        assertEquals(0, opens.get())
        assertEquals(AiKeyBilling.Free, factory.build(groq, settings.current())!!.billing)
      } finally {
        release.countDown()
        scope.cancel()
      }
    }
  }

  @Test fun clientCannotOutliveFilterOrBilling() = runBlocking {
    TinyHttpServer().use { server ->
      R38Clients(folder.root, server.localHttp { opens.incrementAndGet() }).use { c ->
        val paid = c.ready(gemini, AiKeyBilling.Billing, false).provider as ImageEditProvider
        c.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
        val denied = runCatching { paid.editImage(edit) }.exceptionOrNull()
        val free = c.ready(groq, AiKeyBilling.Free).provider
        check(c.keys.setBilling(groq, AiKeyBilling.Billing, c.keys.fingerprint(groq)!!))
        val changed = runCatching { free.transcribe(audio, "audio/wav", options) }.exceptionOrNull()
        assertEquals(0, opens.get())
        assertTrue(denied is ProviderAdmissionDenied && changed is ProviderAdmissionDenied)
      }
    }
  }

  @Test fun changesDuringAdmissionReleaseEveryReservation() = runBlocking {
    TinyHttpServer().use { server ->
      R38Clients(folder.root, server.localHttp { opens.incrementAndGet() }).use { c ->
        for (change in listOf("billing", "key", "verification", "filter", "catalogue")) {
          val isImage = change == "filter"
          val client = if (isImage) c.ready(gemini, AiKeyBilling.Billing, false) else c.ready(groq, AiKeyBilling.Free)
          val admitted = CompletableDeferred<Unit>()
          val resume = CompletableDeferred<Unit>()
          val settlements = mutableListOf<ProviderSettlement>()
          val barrier = object : ProviderAttemptLifecycle {
            override suspend fun beforeAttempt(attempt: ProviderAttempt) {
              admitted.complete(Unit)
              resume.await()
            }
            override suspend fun afterAttempt(settlement: ProviderSettlement) { settlements += settlement }
          }
          val pending = async(ProviderExecutionContext("job", "piece", barrier)) {
            runCatching {
              if (isImage) (client.provider as ImageEditProvider).editImage(edit)
              else client.provider.transcribe(audio, "audio/wav", options)
            }.exceptionOrNull()
          }
          withTimeout(10_000) { admitted.await() }
          when (change) {
            "billing" -> check(c.keys.setBilling(groq, AiKeyBilling.Billing, c.keys.fingerprint(groq)!!))
            "key" -> c.keys.set(groq, "replacement")
            "verification" -> c.keys.set(groq, "fixture") // stessa impronta, torna da verificare
            "filter" -> c.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
            "catalogue" -> c.catalogs.save(groq, ModelCatalogue(emptyList(), emptyList()))
          }
          resume.complete(Unit)
          assertTrue(change, pending.await() is ProviderAdmissionDenied)
          assertEquals(0, opens.get())
          val result = settlements.single()
          assertEquals(ProviderAttemptOutcome.NOT_DISPATCHED, result.outcome)
          assertEquals(ProviderDispatchCertainty.NOT_DISPATCHED, result.certainty)
          assertNull(result.usage)
          assertNull(result.httpStatus)
        }
      }
    }
  }

  @Test fun noAutomaticReplayOfLongPiecesEvenWithoutTimestamps() = runBlocking {
    TinyHttpServer().use { server ->
      R38Clients(folder.root, server.localHttp { opens.incrementAndGet() }).use { c ->
        c.ready(groq, AiKeyBilling.Billing, false)
        c.ready(ProviderId.OPENROUTER, AiKeyBilling.Unknown, false)
        val transcriber = Transcriber { c.factory.ordered(ProviderFactory.Kind.STT) }
        for (timing in TranscriptionTiming.entries) for (mode in listOf("eof", "paid", "quota")) for (cap in listOf(1, 2)) {
          opens.set(0)
          val calls = R38Calls(cap)
          server.handle(path) { _, response ->
            when (mode) {
              "paid" -> response.reply(200, """{"usage":{"cost":0.02}}""")
              "quota" -> response.reply(429, "{}", mapOf("Retry-After" to "70"))
              else -> Unit // EOF dopo il corpo
            }
          }
          server.handle("/api/v1/audio/transcriptions") { _, r -> r.reply(200, ok) }
          val failure = runCatching {
            withContext(ProviderExecutionContext("job", "piece", calls)) { transcriber.transcribe(audio, "it", null, timing) }
          }.exceptionOrNull()
          assertEquals("$mode $timing", 1, calls.attempts.size)
          assertEquals(1, opens.get())
          assertTrue(failure is AiError)
          val receipt = calls.settlements.single()
          when (mode) {
            "paid" -> assertEquals(0.02, receipt.usage?.costUsd)
            "quota" -> assertEquals(70.0, receipt.retryAfterSec)
            else -> assertEquals(ProviderDispatchCertainty.MAY_HAVE_DISPATCHED, receipt.certainty)
          }
        }
      }
    }
  }

  @Test fun unknownBillingPausesEvenForUntimedPieceWithoutFilter() = runBlocking {
    TinyHttpServer().use { server ->
      R38Clients(folder.root, server.localHttp { opens.incrementAndGet() }).use { c ->
        val ready = c.ready(groq, AiKeyBilling.Unknown, false)
        val client = Transcriber { listOf(ready) }
        for (timing in TranscriptionTiming.entries) {
          val error = runCatching { client.transcribe(audio, null, null, timing) }.exceptionOrNull()
          assertEquals("key_billing", (error as? ProviderAdmissionDenied)?.reason)
        }
        assertEquals(0, opens.get())
      }
    }
  }

  @Test fun dictationPrefersFreeAndNeverSkipsAdmissionDenial() = runBlocking {
    TinyHttpServer().use { server ->
      R38Clients(folder.root, server.localHttp { opens.incrementAndGet() }).use { c ->
        c.ready(groq, AiKeyBilling.Unknown)
        val client = Transcriber { c.factory.ordered(ProviderFactory.Kind.STT) }
        assertEquals("key_billing", runCatching { client.transcribe(audio, "it", null) }.exceptionOrNull()?.message)
        c.ready(gemini, AiKeyBilling.Free)
        server.handle("/v1beta/interactions") { _, r -> r.reply(200, """{"outputs":[{"type":"text","text":"ok"}]}""") }
        assertEquals(gemini, client.transcribe(audio, "it", null).provider)
        assertEquals(1, opens.get())
        c.ready(groq, AiKeyBilling.Free)
        val denied = R38Calls(0)
        val error = runCatching {
          withContext(ProviderExecutionContext("job", "dictation", denied)) { client.transcribe(audio, "it", null) }
        }.exceptionOrNull()
        assertTrue(error is ProviderAdmissionDenied)
        assertEquals(1, denied.attempts.size)
        server.handle(path) { _, r -> r.reply(429, "{}") }
        assertEquals(gemini, client.transcribe(audio, "it", null).provider)
        assertEquals(3, opens.get())
      }
    }
  }
}

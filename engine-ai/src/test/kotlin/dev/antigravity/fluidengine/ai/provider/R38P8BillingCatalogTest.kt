package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Orologio e risposte sintetici. Le barriere stabiliscono l'ordine degli eventi. */
private class CatalogBarrier {
  private val entered = CompletableDeferred<Unit>()
  private val release = CountDownLatch(1)
  fun pause() {
    entered.complete(Unit)
    check(release.await(10, TimeUnit.SECONDS))
  }
  suspend fun reached() = withTimeout(5000) { entered.await() }
  fun resume() = release.countDown()
}

@RunWith(Parameterized::class)
class R38P8BillingCatalogTest(
  private val id: ProviderId,
  private val code: Int,
  private val mode: Mode,
  private val change: Change,
  private val from: AiKeyBilling,
  private val preGet: Boolean,
  private val onlyFree: Boolean,
) {
  enum class Mode { VERIFY, FORCE, DAILY }
  enum class Change { BEFORE, SERIAL, BOTH_PENDING, AFTER_A, B_FIRST, AFTER_BOTH }

  companion object {
    @JvmStatic
    @Parameterized.Parameters(name = "{0}-{1}-{2}-{3}-{4}-pre={5}-free={6}")
    fun cases() = buildList {
      for (id in listOf(ProviderId.GROQ, ProviderId.GEMINI)) {
        for (code in listOf(200, 401, 503)) for (mode in listOf(Mode.VERIFY, Mode.FORCE)) {
          for (from in listOf(AiKeyBilling.Billing, AiKeyBilling.Free)) for (change in Change.entries) {
            add(arrayOf<Any>(id, code, mode, change, from, false, false))
          }
        }
        for (code in listOf(429, 503)) for (mode in Mode.entries) for (pre in listOf(false, true)) {
          add(arrayOf<Any>(id, code, mode, Change.AFTER_A, AiKeyBilling.Billing, pre, true))
        }
      }
    }
  }

  @get:Rule val folder = TemporaryFolder()

  @Test fun resultBelongsToCredentialAndLatestBillingBelongsToUser() = runBlocking {
    val gemini = id == ProviderId.GEMINI
    val model = AiDefaults.sttModel(id)
    val chat = if (gemini) "gemini-2.5-pro" else "demo-chat"
    val main = if (gemini) "/v1beta/models" else "/openai/v1/models"
    val audio = if (gemini) "/v1beta/interactions" else "/openai/v1/audio/transcriptions"
    fun listOfOne(m: String) = if (gemini)
      """{"models":[{"name":"models/$m","supportedGenerationMethods":["generateContent"]}]}"""
    else """{"data":[{"id":"$m"}]}"""
    val to = if (from == AiKeyBilling.Billing) AiKeyBilling.Free else AiKeyBilling.Billing
    val dir = folder.newFolder()
    val file = folder.newFile().apply { writeBytes(byteArrayOf(1)) }
    val a = CatalogBarrier()
    val b = CatalogBarrier()
    val gets = AtomicInteger()
    val opens = AtomicInteger()
    val posts = AtomicInteger()
    var now = 1_900_000_000L
    val deadline = now + 81000L
    val waiting = code == 429 || code == 503
    val revoked = code == 401 && change in listOf(Change.SERIAL, Change.B_FIRST)
    TinyHttpServer().use { server ->
      val http = server.localHttp { if (it.path == audio) opens.incrementAndGet() }
      server.handle(main) { _, r ->
        when (gets.incrementAndGet()) {
          2 -> a.pause()
          3 -> {
            if (!preGet) b.pause()
            r.reply(code, if (code == 200) listOfOne(chat) else "{}", mapOf("Retry-After" to "81"))
            return@handle
          }
        }
        r.reply(200, listOfOne(model))
      }
      server.handle(audio) { q, r ->
        check(q.method == "POST" && model in q.body.decodeToString())
        posts.incrementAndGet()
        r.reply(200, if (gemini) """{"outputs":[{"type":"text","text":"ok"}]}""" else """{"text":"ok"}""")
      }
      R38Clients(dir, http).use { c ->
        c.ready(id, from, onlyFree)
        val v = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs) { now }
        assertTrue(v.verify(id) is VerifyResult.Ok)
        val old = c.factory.build(id, c.settings.current())!!
        val original = c.keys.snapshot(id)!!
        suspend fun updateBilling() = assertTrue(c.keys.setBilling(id, to, original.fingerprint))
        if (change == Change.BEFORE) updateBilling()
        if (mode == Mode.DAILY) c.settings.markModelsRefreshed(id, now - AiKeyVerifier.DAY_MILLIS - 1)
        val alias = ModelCatalogStore(File(dir, "."))
        val other = if (preGet) AiKeyVerifier(c.keys, c.settings,
          ProviderFactory(http, c.keys, c.settings, "", "", alias, decorate = { b.pause(); it }), alias) { now }
        else v
        val first = async(Dispatchers.IO) { v.verify(id) }
        val returned = try {
          a.reached()
          suspend fun finishA() {
            a.resume()
            val result = first.await()
            if (change == Change.B_FIRST) assertTrue(result is VerifyResult.Failed)
            else assertTrue(result is VerifyResult.Ok)
          }
          if (change == Change.SERIAL) finishA()
          val second = async(Dispatchers.IO) {
            if (mode == Mode.VERIFY) other.verify(id)
            else try {
              other.refreshIfStale(id, mode == Mode.FORCE)
            } catch (e: AiError.Unauthorized) {
              e
            }
          }
          b.reached()
          assertEquals(if (preGet) 2 else 3, gets.get())
          if (change in listOf(Change.BEFORE, Change.AFTER_A, Change.AFTER_BOTH)) finishA()
          if (change != Change.BEFORE && change != Change.AFTER_BOTH) updateBilling()
          if (change == Change.BOTH_PENDING) finishA()
          b.resume()
          val result = second.await()
          if (change == Change.B_FIRST) finishA()
          if (change == Change.AFTER_BOTH) updateBilling()
          result
        } finally {
          a.resume()
          b.resume()
        }
        val current = c.keys.snapshot(id)!!
        assertEquals(to, current.billing)
        assertEquals(original.fingerprint, current.fingerprint)
        assertEquals(if (revoked) null else now, current.verifiedAt)
        val cat = c.catalogs.load(id)!!
        if (mode == Mode.VERIFY) when (code) {
          200 -> assertEquals(cat, (returned as? VerifyResult.Ok)?.catalogue)
          401 -> assertEquals(VerifyResult.Invalid, returned)
          else -> assertEquals(code, (returned as? VerifyResult.Failed)?.error?.httpCode)
        } else if (code == 401) assertTrue(returned is AiError.Unauthorized) else assertEquals(cat, returned)
        if (code == 200) {
          assertEquals(chat, cat.chat.singleOrNull()?.id)
          assertTrue(cat.stt.isEmpty())
        }
        if (waiting) assertEquals(deadline, cat.sttRetryAtMillis)
        val copy = folder.newFolder()
        for (name in listOf("models-${id.id}.json", "keys.preferences_pb", "settings.preferences_pb")) {
          File(dir, name).copyTo(File(copy, name))
        }
        val receipts = R38Calls()
        var markers = 0
        suspend fun send(client: ReadyProvider) = withContext(
          ProviderExecutionContext("job", "piece", receipts) + ProviderTransportStart { markers++ },
        ) { client.provider.transcribe(file, "audio/wav", TranscribeOptions(model, "it", null, longJob = true)) }
        val error = runCatching { send(old) }.exceptionOrNull()
        assertTrue(error is ProviderAdmissionDenied || error is AiError.RateLimited)
        val authPositive = code == 401 && !revoked
        val fresh = ProviderFactory(http, c.keys, c.settings, "", "", alias)
        assertEquals(authPositive, fresh.ordered(ProviderFactory.Kind.STT).isNotEmpty())
        R38Clients(copy, http).use { disk ->
          assertEquals(cat, disk.catalogs.load(id))
          assertEquals(to, disk.keys.billing(id))
          assertEquals(current.verification, disk.keys.snapshot(id)!!.verification)
          assertEquals(onlyFree, disk.settings.current().modelStyle.freeOnly)
          val verifier = AiKeyVerifier(disk.keys, disk.settings, disk.factory, disk.catalogs) { now }
          val eligible = disk.factory.ordered(ProviderFactory.Kind.STT)
          assertEquals(authPositive, eligible.isNotEmpty())
          if (waiting) {
            now = deadline - 1
            assertEquals(cat, verifier.refreshIfStale(id, true))
            assertTrue(verifier.verify(id) is VerifyResult.Failed)
            assertTrue(disk.factory.ordered(ProviderFactory.Kind.STT).isEmpty())
          }
          assertEquals(3, gets.get())
          assertEquals(listOf(0, 0, 0, 0, 0), listOf(receipts.attempts.size, markers, opens.get(), posts.get(), receipts.settlements.size))
          if (waiting) {
            now++
            assertEquals(model, verifier.refreshIfStale(id)!!.stt.single().id)
            assertEquals(4, gets.get())
          }
          if (waiting || authPositive) {
            assertEquals("ok", send(disk.factory.ordered(ProviderFactory.Kind.STT).single()).text)
            assertEquals(listOf(1, 1, 1, 1, 1), listOf(receipts.attempts.size, markers, opens.get(), posts.get(), receipts.settlements.size))
            assertEquals(ProviderAttemptOutcome.SUCCESS, receipts.settlements.single().outcome)
          }
        }
      }
    }
  }
}

class R38P8BillingReadTest {
  @get:Rule val folder = TemporaryFolder()

  @Test fun billingChangeWhileDecryptingDoesNotDiscardACatalogRead() = duringRead(true)
  @Test fun billingChangeWhileDecryptingStillDiscardsAnOldClient() = duringRead(false)

  private fun duringRead(catalog: Boolean) = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val barrier = CatalogBarrier()
    val decryptions = AtomicInteger()
    val cipher = object : SecretCipher {
      override fun encrypt(plain: String) = plain
      override fun decrypt(blob: String): String {
        if (decryptions.incrementAndGet() == 1) barrier.pause()
        return blob
      }
    }
    val id = ProviderId.GROQ
    val keys = AiKeyStore.open(File(folder.root, "keys.preferences_pb"), cipher, scope)
    val settings = AiSettingsStore.open(File(folder.root, "settings.preferences_pb"), scope = scope)
    val store = ModelCatalogStore(folder.root)
    val gets = AtomicInteger()
    try {
      TinyHttpServer().use { server ->
        server.handle("/openai/v1/models") { _, r ->
          gets.incrementAndGet()
          r.reply(503, "{}", mapOf("Retry-After" to "81"))
        }
        val f = ProviderFactory(server.localHttp(), keys, settings, "", "", store)
        val v = AiKeyVerifier(keys, settings, f, store) { 100000L }
        keys.set(id, "fixture")
        keys.markVerified(id, 1)
        val fingerprint = keys.fingerprint(id)!!
        assertTrue(keys.setBilling(id, AiKeyBilling.Billing, fingerprint))
        val pending = async(Dispatchers.IO) {
          if (catalog) v.refreshIfStale(id, true) else f.build(id, settings.current())
        }
        try {
          barrier.reached()
          assertTrue(keys.setBilling(id, AiKeyBilling.Free, fingerprint))
        } finally {
          barrier.resume()
        }
        val result = pending.await()
        if (catalog) {
          assertEquals(1, gets.get())
          assertEquals(181000L, (result as? ModelCatalogue)?.sttRetryAtMillis)
          assertTrue(f.ordered(ProviderFactory.Kind.STT).isEmpty())
        } else {
          assertNull(result)
          assertEquals(0, gets.get())
        }
        assertEquals(AiKeyBilling.Free, keys.billing(id))
      }
    } finally {
      scope.coroutineContext.job.cancelAndJoin()
    }
  }
}

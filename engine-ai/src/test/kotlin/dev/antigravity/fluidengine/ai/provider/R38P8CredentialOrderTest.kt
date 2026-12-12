package dev.antigravity.fluidengine.ai.provider

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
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

class R38P8CredentialOrderTest {
  @get:Rule val folder = TemporaryFolder()
  private val id = ProviderId.GROQ

  @Test fun failedVerifierDoesNotHide401() = failures(verifyB = true, changeBilling = false)
  @Test fun failedRefreshDoesNotHide401() = failures(verifyB = false, changeBilling = false)
  @Test fun failedVerifierAfterBillingChange() = failures(verifyB = true, changeBilling = true)
  @Test fun failedRefreshAfterBillingChange() = failures(verifyB = false, changeBilling = true)

  private fun failures(verifyB: Boolean, changeBilling: Boolean) = runBlocking {
    for (verifyA in listOf(false, true)) for (first401 in listOf(false, true)) {
      race(verifyA, verifyB, changeBilling, first401)
    }
  }

  @Test fun anActualVerificationOrReplacementSurvivesOlder401() = runBlocking {
    for (verifyA in listOf(false, true)) for (replace in listOf(false, true)) {
      race(verifyA, verifyB = true, changeBilling = false, first401 = true, success = true, replace = replace)
    }
  }

  private suspend fun race(
    verifyA: Boolean, verifyB: Boolean, changeBilling: Boolean, first401: Boolean,
    success: Boolean = false, replace: Boolean = false,
  ) = coroutineScope {
    val hold = CountDownLatch(1)
    val waiting = CompletableDeferred<Unit>()
    val gets = AtomicInteger()
    val opens = AtomicInteger()
    val posts = AtomicInteger()
    TinyHttpServer().use { server ->
      server.handle("/openai/v1/models") { _, response ->
        val first = gets.incrementAndGet() == 1
        if (first) {
          waiting.complete(Unit)
          check(hold.await(8, TimeUnit.SECONDS))
        }
        when {
          first == first401 -> response.reply(401, "{}")
          success -> response.reply(200, """{"data":[{"id":"whisper-large-v3"}]}""")
          else -> response.reply(500, "{}")
        }
      }
      server.handle("/openai/v1/audio/transcriptions") { _, r -> posts.incrementAndGet(); r.reply(200, """{"text":"ok"}""") }
      val http = server.localHttp { if (it.path.endsWith("transcriptions")) opens.incrementAndGet() }
      R38Clients(folder.newFolder(), http).use { c ->
        val old = c.ready(id, if (changeBilling) AiKeyBilling.Billing else AiKeyBilling.Free, !changeBilling)
        val v = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs) { 1L }
        suspend fun auth() {
          if (verifyA) assertEquals(VerifyResult.Invalid, v.verify(id))
          else assertTrue(runCatching { v.refreshIfStale(id, true) }.exceptionOrNull() is AiError.Unauthorized)
        }
        suspend fun other() {
          if (verifyB) {
            val result = v.verify(id)
            if (success) assertTrue(result is VerifyResult.Ok) else assertTrue(result is VerifyResult.Failed)
          } else v.refreshIfStale(id, true)
        }
        val a = async(Dispatchers.IO) { if (first401) auth() else other() }
        try {
          withTimeout(5000) { waiting.await() }
          if (replace) c.keys.set(id, "fixture-b")
          if (changeBilling || replace) assertTrue(c.keys.setBilling(id, AiKeyBilling.Free, c.keys.fingerprint(id)!!))
          if (first401) other() else auth()
        } finally {
          hold.countDown()
        }
        a.await()
        assertEquals(2, gets.get())
        val file = folder.newFile().apply { writeBytes(byteArrayOf(1)) }
        suspend fun send(client: ReadyProvider) = client.provider.transcribe(file, "audio/wav",
          TranscribeOptions(AiDefaults.GROQ_STT, "it", null, longJob = true))
        val current = c.factory.ordered(ProviderFactory.Kind.STT)
        current.singleOrNull()?.let { send(it) }
        assertEquals(if (success) 1 else 0, posts.get())
        assertEquals(success, c.keys.currentStates().getValue(id).verified)
        assertEquals(success, current.isNotEmpty())
        assertTrue(runCatching { send(old) }.exceptionOrNull() is ProviderAdmissionDenied)
        assertEquals(posts.get(), opens.get())
      }
    }
  }

  @Test fun sameStoreIsRejectedThroughAnotherFacade() = nested(false)
  @Test fun indirectReentryIsRejectedButOtherStoresWork() = nested(true)

  private fun nested(indirect: Boolean) = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
      val cipher = object : SecretCipher {
        override fun encrypt(plain: String) = plain
        override fun decrypt(blob: String) = blob
      }
      val raw = AiDataStores.open(File(folder.root, "one.preferences_pb"), scope)
      val first = AiKeyStore(raw, cipher)
      val alias = AiKeyStore(object : DataStore<Preferences> by raw {}, cipher)
      val second = AiKeyStore.open(File(folder.root, "two.preferences_pb"), cipher, scope)
      first.set(id, "one")
      second.set(id, "two")
      val error = runCatching {
        withTimeout(1500) {
          first.markVerified<Unit>(id, "one", 2L) {
            if (indirect) second.markVerified(id, "two", 2L) { alias.set(id, null) }
            else alias.set(id, null)
          }
        }
      }.exceptionOrNull()
      assertTrue("rientro: ${error?.javaClass?.simpleName}", error is IllegalStateException && error !is CancellationException)
      withTimeout(3000) {
        first.markVerified(id, "one", 3L) { second.set(id, "new") }
        assertEquals(3L, alias.currentStates().getValue(id).verifiedAtMillis)
        assertTrue(second.markVerified(id, "new", 4L))
      }
    } finally {
      scope.coroutineContext.job.cancelAndJoin()
    }
  }
}

package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Una sola operazione viene trattenuta nella coda di I/O, prima dell'apertura di HTTP. */
private class CatalogIo(private val stop: Int) : CoroutineDispatcher() {
  val arrived = CompletableDeferred<Unit>()
  val release = CountDownLatch(1)
  private val count = AtomicInteger()

  override fun dispatch(context: CoroutineContext, block: Runnable) {
    val pause = count.incrementAndGet() == stop
    Dispatchers.IO.dispatch(context) {
      if (pause) {
        arrived.complete(Unit)
        check(release.await(10, TimeUnit.SECONDS))
      }
      block.run()
    }
  }
}

class R38P8CatalogStartTest {
  @get:Rule val folder = TemporaryFolder()
  private val router = ProviderId.OPENROUTER
  private val audio = "/api/v1/audio/transcriptions/models"
  private val path = "/api/v1/models"
  // P-73: il catalogo generale si legge con le modalita' (OpenRouterProvider.MODELS_PATH).
  private val mainUrl = "$path?output_modalities=text,transcription"
  private val voice = """{"data":[{"id":"openai/whisper-1"}]}"""
  private val listing = """{"data":[{"id":"demo","supported_parameters":["tools"],"architecture":{"output_modalities":["text"]}},
    {"id":"openai/whisper-1","architecture":{"output_modalities":["transcription"]},"pricing":{"audio":"0"}}]}"""
  private val start = 3_100_000_000L
  private val deadline = start + 47000L

  @Test fun queuedGroqCheck() = main(ProviderId.GROQ, true)
  @Test fun queuedGroqRefresh() = main(ProviderId.GROQ, false)
  @Test fun queuedGeminiCheck() = main(ProviderId.GEMINI, true)
  @Test fun queuedGeminiRefresh() = main(ProviderId.GEMINI, false)
  @Test fun queuedSecondGeminiPage() = main(ProviderId.GEMINI, false, pages = true)
  @Test fun queuedOpenRouterCheck() = main(router, true)
  @Test fun queuedOpenRouterRefresh() = main(router, false)
  @Test fun queuedGetIsAllowedExactlyAtDeadline() = main(ProviderId.GROQ, true, due = true)
  @Test fun queuedVoiceOnly() = accessory(true)
  @Test fun queuedImagesOnly() = accessory(false)

  private fun TinyHttpServer.queued(io: CatalogIo, opened: MutableList<String>) =
    AiHttp("fixture", 4000, 4000, 4000, io) { u ->
      opened.add(u.file)
      URL(base + u.file).openConnection() as HttpURLConnection
    }

  private fun main(id: ProviderId, verify: Boolean, pages: Boolean = false, due: Boolean = false) = runBlocking {
    val dir = folder.newFolder()
    val endpoint = when (id) {
      ProviderId.GROQ -> "/openai/v1/models"
      ProviderId.GEMINI -> "/v1beta/models"
      else -> path
    }
    val ok = when (id) {
      ProviderId.GROQ -> """{"data":[{"id":"whisper-large-v3"}]}"""
      ProviderId.GEMINI -> """{"models":[{"name":"models/gemini-3.5-transcribe"}]}"""
      else -> listing
    }
    val now = AtomicLong(start)
    val hold = CountDownLatch(1)
    val arrived = CompletableDeferred<Unit>()
    val io = CatalogIo(if (pages) 2 else 1)
    val opens = CopyOnWriteArrayList<String>()
    val gets = AtomicInteger()
    TinyHttpServer().use { server ->
      server.handle(endpoint) { _, r ->
        when (gets.incrementAndGet()) {
          1 -> {
            arrived.complete(Unit)
            check(hold.await(10, TimeUnit.SECONDS))
            r.reply(503, "{}", mapOf("Retry-After" to "47"))
          }
          2 -> r.reply(200, if (pages) """{"models":[],"nextPageToken":"next"}""" else ok)
          else -> r.reply(200, ok)
        }
      }
      server.handle(audio) { _, r -> r.reply(200, voice) }
      server.handle("/api/v1/key") { _, r -> r.reply(200, """{"data":{"usage":1}}""") }
      R38Clients(dir, server.localHttp()).use { c ->
        c.ready(id, if (id == router) AiKeyBilling.Unknown else AiKeyBilling.Billing, false)
        val alias = ModelCatalogStore(File(dir, "."))
        val a = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs, now::get)
        val f = ProviderFactory(server.queued(io, opens), c.keys, c.settings, "", "", alias)
        val b = AiKeyVerifier(c.keys, c.settings, f, alias, now::get)
        val first = async(Dispatchers.IO) { a.verify(id) }
        try {
          withTimeout(5000) { arrived.await() }
          val second = async(Dispatchers.IO) { if (verify) b.verify(id) else b.refreshIfStale(id, true) }
          withTimeout(5000) { io.arrived.await() }
          hold.countDown()
          assertEquals(503, (first.await() as VerifyResult.Failed).error?.httpCode)
          val waiting = c.catalogs.load(id)!!
          assertEquals(deadline, waiting.sttRetryAtMillis)
          assertEquals(if (pages) 1 else 0, opens.size)
          if (id != router) assertTrue(c.keys.setBilling(id, AiKeyBilling.Free, c.keys.fingerprint(id)!!))
          now.set(if (due) deadline else deadline - 1)
          io.release.countDown()
          val result = second.await()
          if (due) {
            assertTrue(result is VerifyResult.Ok)
            assertEquals(1, opens.size)
            assertEquals(2, gets.get())
          } else {
            assertEquals(if (pages) 1 else 0, opens.size)
            assertEquals(if (verify) VerifyResult.Failed(null) else waiting, result)
            assertEquals(waiting, alias.load(id))
            assertEquals(deadline, alias.refresh(id).retryMain)
            assertTrue(c.factory.ordered(ProviderFactory.Kind.STT).isEmpty())
            val copy = folder.newFolder()
            for (file in listOf("models-${id.id}.json", "keys.preferences_pb", "settings.preferences_pb")) {
              File(dir, file).copyTo(File(copy, file))
            }
            R38Clients(copy, server.localHttp()).use { reopened ->
              assertEquals(waiting, reopened.catalogs.load(id))
              val v = AiKeyVerifier(reopened.keys, reopened.settings, reopened.factory, reopened.catalogs, now::get)
              assertEquals(waiting, v.refreshIfStale(id, true))
              assertEquals(if (pages) 2 else 1, gets.get())
              now.set(deadline)
              assertNull(v.refreshIfStale(id)!!.sttRetryAtMillis)
              assertTrue(reopened.factory.ordered(ProviderFactory.Kind.STT).isNotEmpty())
            }
          }
        } finally {
          hold.countDown()
          io.release.countDown()
        }
      }
    }
  }

  private fun accessory(stt: Boolean) = runBlocking {
    val dir = folder.newFolder()
    val now = AtomicLong(start)
    val first = CountDownLatch(1)
    val waiting = CompletableDeferred<Unit>()
    val io = CatalogIo(if (stt) 2 else 3)
    val opens = CopyOnWriteArrayList<String>()
    val delayed = if (stt) audio else "$path?output_modalities=image"
    TinyHttpServer().use { a ->
      TinyHttpServer().use { b ->
        val main = AtomicInteger()
        a.handle(path) { _, r ->
          if (!stt && main.incrementAndGet() == 2) r.reply(503, "{}", mapOf("Retry-After" to "47"))
          else r.reply(200, listing)
        }
        a.handle(audio) { _, r ->
          if (stt) r.reply(429, "{}", mapOf("Retry-After" to "47")) else r.reply(200, voice)
        }
        a.handle("/api/v1/key") { _, r ->
          waiting.complete(Unit)
          check(first.await(10, TimeUnit.SECONDS))
          r.reply(200, """{"data":{}}""")
        }
        b.handle(path) { _, r -> r.reply(200, listing) }
        b.handle(audio) { _, r -> r.reply(200, voice) }
        b.handle("/api/v1/key") { _, r -> r.reply(200, """{"data":{}}""") }
        R38Clients(dir, a.localHttp()).use { c ->
          c.ready(router, AiKeyBilling.Unknown, true)
          val va = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs, now::get)
          val store = ModelCatalogStore(File(dir, "."))
          val vb = AiKeyVerifier(c.keys, c.settings, ProviderFactory(b.queued(io, opens), c.keys, c.settings, "", ""), store, now::get)
          val pendingA = async(Dispatchers.IO) { va.verify(router) }
          try {
            withTimeout(5000) { waiting.await() }
            val pendingB = async(Dispatchers.IO) { vb.refreshIfStale(router, true) }
            withTimeout(5000) { io.arrived.await() }
            first.countDown()
            assertTrue(pendingA.await() is VerifyResult.Ok)
            now.set(deadline - 1)
            io.release.countDown()
            val result = pendingB.await()!!
            assertEquals(0, opens.count { it == delayed })
            assertEquals(1, opens.count { it == mainUrl })
            assertEquals(deadline, if (stt) result.sttRetryAtMillis else result.imageRetryAtMillis)
            assertEquals(result, store.load(router))
            assertEquals(!stt, c.factory.ordered(ProviderFactory.Kind.STT).isNotEmpty())
            now.incrementAndGet()
            vb.refreshIfStale(router)
            assertEquals(1, opens.count { it == delayed })
            assertEquals(1, c.factory.ordered(ProviderFactory.Kind.STT).size)
          } finally {
            first.countDown()
            io.release.countDown()
          }
        }
      }
    }
  }

  @Test fun skippedVoiceCannotShortenAnInterveningWait() = runBlocking {
    val now = AtomicLong(start)
    val holdA = CountDownLatch(1)
    val holdB = CountDownLatch(1)
    val inA = CompletableDeferred<Unit>()
    val inB = CompletableDeferred<Unit>()
    val voiceGets = AtomicInteger()
    TinyHttpServer().use { a ->
      TinyHttpServer().use { b ->
        a.handle(path) { _, r ->
          inA.complete(Unit)
          check(holdA.await(10, TimeUnit.SECONDS))
          r.reply(503, "{}", mapOf("Retry-After" to "130"))
        }
        b.handle(path) { _, r -> r.reply(200, listing) }
        b.handle(audio) { _, r -> voiceGets.incrementAndGet(); r.reply(200, voice) }
        b.handle("/api/v1/key") { _, r ->
          inB.complete(Unit)
          check(holdB.await(10, TimeUnit.SECONDS))
          r.reply(200, """{"data":{}}""")
        }
        R38Clients(folder.root, a.localHttp()).use { c ->
          c.ready(router, AiKeyBilling.Unknown, true)
          c.catalogs.save(router, ModelCatalogue(emptyList(), emptyList(), emptyList(), deadline))
          val va = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs, now::get)
          val factory = ProviderFactory(b.localHttp(), c.keys, c.settings, "", "", c.catalogs, clock = now::get)
          val vb = AiKeyVerifier(c.keys, c.settings, factory, c.catalogs, now::get)
          val first = async(Dispatchers.IO) { va.refreshIfStale(router, true) }
          try {
            withTimeout(4500) { inA.await() }
            val second = async(Dispatchers.IO) { vb.verify(router) }
            withTimeout(4500) { inB.await() }
            holdA.countDown()
            val until = start + 130000
            assertEquals(until, first.await()!!.sttRetryAtMillis)
            holdB.countDown()
            val result = second.await() as VerifyResult.Ok
            assertEquals(until, result.catalogue.sttRetryAtMillis)
            assertEquals(result.catalogue, c.catalogs.load(router))
            now.set(until - 1)
            vb.refreshIfStale(router, true)
            assertEquals(0, voiceGets.get())
            now.incrementAndGet()
            vb.refreshIfStale(router)
            assertEquals(1, voiceGets.get())
          } finally {
            holdA.countDown()
            holdB.countDown()
          }
        }
      }
    }
  }
}

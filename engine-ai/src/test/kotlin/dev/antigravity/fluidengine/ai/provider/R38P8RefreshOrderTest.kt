package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.*
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Tutti i prezzi e gli esiti di servizio sono sintetici. Le cache v1 sono scritte dal codice della base. */
class R38P8RefreshOrderTest {
  @get:Rule val folder = TemporaryFolder()
  private val router = ProviderId.OPENROUTER
  private val start = 1_000_000_000L
  private val models = "/api/v1/models"
  private val audio = "/api/v1/audio/transcriptions"
  private val key = "/api/v1/key"
  private val model = "openai/whisper-1"
  private val voice = """{"data":[{"id":"$model","supported_parameters":{"response_format":{"values":["json","verbose_json"]},
    "timestamp_granularities":{"values":["word"]}}}]}"""
  private fun general(rate: String) = """{"data":[{"id":"chat","supported_parameters":["tools"],
    "architecture":{"output_modalities":["text"]}},{"id":"$model","architecture":{"output_modalities":["transcription"]},
    "pricing":{"audio":"$rate"}}]}"""

  private fun old(provider: ProviderId): File {
    val directory = folder.newFolder()
    val name = if (provider == router) "whisper.json" else "models-${provider.id}.json"
    val bytes = javaClass.getResourceAsStream("/r38-p8/$name")!!.use { it.readBytes() }
    File(directory, "models-${provider.id}.json").writeBytes(bytes)
    return directory
  }

  private suspend fun reopen(directory: File, id: ProviderId): ModelCatalogue {
    val fresh = folder.newFolder()
    val name = "models-${id.id}.json"
    File(directory, name).copyTo(File(fresh, name))
    return requireNotNull(ModelCatalogStore(fresh).load(id))
  }

  @Test fun delayedFreeCannotOverwritePaid() = reverse(200, false)
  @Test fun delayedFreeCannotErase429() = reverse(429, false)
  @Test fun delayedFreeCannotErase503() = reverse(503, false)
  @Test fun multipleForcedVerifiersCannotOverwritePaid() = reverse(200, true)
  @Test fun multipleForcedVerifiersCannotErase429() = reverse(429, true)
  @Test fun multipleForcedVerifiersCannotErase503() = reverse(503, true)

  private fun reverse(status: Int, forced: Boolean) = runBlocking {
    val directory = old(router)
    val hold = CountDownLatch(1)
    val arrived = CompletableDeferred<Unit>()
    val now = AtomicLong(start)
    val posts = AtomicInteger()
    TinyHttpServer().use { s ->
      s.handle(models) { _, r -> r.reply(200, general(if (arrived.isCompleted) "0.02" else "0")) }
      s.handle("$audio/models") { _, r ->
        if (arrived.isCompleted && status != 200) r.reply(status, "{}", mapOf("Retry-After" to "180"))
        else r.reply(200, if (arrived.isCompleted) voice.replace("word", "segment") else voice)
      }
      s.handle(key) { _, r ->
        val first = arrived.complete(Unit)
        if (first) check(hold.await(10, TimeUnit.SECONDS))
        r.reply(200, """{"data":{"usage":${if (first) 1 else 2}}}""")
      }
      s.handle(audio) { _, r -> posts.incrementAndGet(); r.reply(200, """{"text":"ok","usage":{"cost":0.012}}""") }
      val http = s.localHttp()
      R38Clients(directory, http).use { c ->
        c.ready(router, AiKeyBilling.Unknown, true)
        c.settings.markModelsRefreshed(router, start - 1000)
        fun factory(catalog: ModelCatalogStore) = ProviderFactory(http, c.keys, c.settings, "", "", catalog, clock = now::get)
        fun verifier(catalog: ModelCatalogStore) = AiKeyVerifier(c.keys, c.settings, factory(catalog), catalog, now::get)
        val a = verifier(c.catalogs)
        val b = if (forced) verifier(ModelCatalogStore(File(directory, "."))) else a
        val delayed = async(Dispatchers.IO) { a.refreshIfStale(router, forced) }
        val newer = try {
          withTimeout(7000) { arrived.await() }
          now.incrementAndGet()
          val result = withTimeout(7000) { b.refreshIfStale(router, forced)!! }
          assertEquals(result, reopen(directory, router))
          assertTrue(factory(c.catalogs).ordered(ProviderFactory.Kind.STT).isEmpty())
          assertEquals(2.0, b.keyInfo.value[router]?.usageUsd)
          assertEquals(0, posts.get())
          if (status == 200) {
            assertEquals(0.02, result.stt.single().pricing["audio"])
            assertEquals(TranscriptionTiming.SEGMENT, result.stt.single().timing)
          } else assertEquals(now.get() + 180000L, result.sttRetryAtMillis)
          now.incrementAndGet()
          result
        } finally {
          hold.countDown()
        }
        val late = delayed.await()
        val latest = c.catalogs.load(router)
        val fresh = factory(ModelCatalogStore(directory))
        val selected = fresh.ordered(ProviderFactory.Kind.STT)
        selected.singleOrNull()?.provider?.transcribe(folder.newFile(), "audio/wav", TranscribeOptions(model, "it", null, longJob = true))
        assertEquals(0, posts.get())
        assertTrue(selected.isEmpty())
        assertEquals(newer, latest)
        assertEquals(newer, late)
        assertEquals(newer, reopen(directory, router))
        assertEquals(start + 1, c.settings.current().modelsRefreshedAt[router])
        assertEquals(2.0, a.keyInfo.value[router]?.usageUsd)
        assertEquals(2.0, b.keyInfo.value[router]?.usageUsd)
        assertTrue(c.settings.current().modelStyle.freeOnly)
      }
    }
  }

  @Test fun main429BlocksNormalAndForcedRefresh() = primaryDelay(429, true)
  @Test fun main503BlocksNormalAndForcedRefresh() = primaryDelay(503, true)
  @Test fun main429WithoutHeaderWaitsOneMinute() = primaryDelay(429, false)
  @Test fun main503WithoutHeaderWaitsOneMinute() = primaryDelay(503, false)
  @Test fun mainDelayDoesNotShortenSttDelay() = primaryDelay(503, true, true)

  private fun primaryDelay(code: Int, header: Boolean, existing: Boolean = false) = runBlocking {
    val directory = old(router)
    var now = start
    val deadline = now + if (header) 180000L else 60000L
    val date = DateTimeFormatter.RFC_1123_DATE_TIME.format(Instant.ofEpochMilli(deadline).atZone(ZoneOffset.UTC))
    val hits = AtomicInteger()
    val stt = AtomicInteger()
    TinyHttpServer().use { s ->
      s.handle(models) { req, r ->
        if (req.path == models && hits.incrementAndGet() == 1) {
          r.reply(code, "{}", if (header) mapOf("Retry-After" to if (code == 429) "180" else date) else emptyMap())
        } else r.reply(200, general("0.02"))
      }
      s.handle("$audio/models") { _, r -> stt.incrementAndGet(); r.reply(200, voice) }
      s.handle(key) { _, r -> r.reply(200, """{"data":{}}""") }
      val http = s.localHttp()
      R38Clients(directory, http).use { c ->
        c.ready(router, AiKeyBilling.Unknown, true)
        c.settings.markModelsRefreshed(router, now - 1000)
        fun verifier(dir: File): AiKeyVerifier {
          val catalogs = ModelCatalogStore(dir)
          val factory = ProviderFactory(http, c.keys, c.settings, "", "", catalogs, clock = { now })
          return AiKeyVerifier(c.keys, c.settings, factory, catalogs) { now }
        }
        val until = deadline + 75000
        if (existing) c.catalogs.save(router, c.catalogs.load(router)!!.copy(sttRetryAtMillis = until))
        val a = verifier(directory).refreshIfStale(router, existing)!!
        assertEquals("chat", a.chat.single().id)
        assertEquals(1, hits.get())
        assertEquals(0, stt.get())
        now++
        verifier(directory).refreshIfStale(router)
        val copy = folder.newFolder()
        val name = "models-openrouter.json"
        File(directory, name).copyTo(File(copy, name))
        now = deadline - 1
        val waiting = verifier(copy).refreshIfStale(router, true)!!
        assertEquals(1, hits.get())
        assertEquals(0, stt.get())
        assertEquals(a, waiting)
        now = deadline
        val recovered = verifier(copy).refreshIfStale(router)!!
        assertTrue(hits.get() > 1)
        if (existing) {
          assertEquals(until, recovered.sttRetryAtMillis)
          assertEquals(0, stt.get())
          now = until
          verifier(copy).refreshIfStale(router)
        }
        assertEquals(1, stt.get())
      }
    }
  }

  @Test fun groqMigrationWaitsAfter503DespiteBillingChange() = oldDelay(ProviderId.GROQ, 503)
  @Test fun geminiMigrationWaitsAfter429DespiteBillingChange() = oldDelay(ProviderId.GEMINI, 429)

  private fun oldDelay(id: ProviderId, code: Int) = runBlocking {
    val directory = old(id)
    var now = start
    val hits = AtomicInteger()
    val hold = CountDownLatch(1)
    val arrived = CompletableDeferred<Unit>()
    TinyHttpServer().use { s ->
      val groq = id == ProviderId.GROQ
      s.handle(if (groq) "/openai/v1/models" else "/v1beta/models") { _, r ->
        if (hits.incrementAndGet() == 1) {
          arrived.complete(Unit)
          check(hold.await(10, TimeUnit.SECONDS))
          r.reply(code, "{}", mapOf("Retry-After" to "180"))
        } else r.reply(200, if (groq) """{"data":[{"id":"whisper-large-v3"}]}"""
          else """{"models":[{"name":"models/gemini-3.5-transcribe"}]}""")
      }
      R38Clients(directory, s.localHttp()).use { c ->
        c.ready(id, AiKeyBilling.Free)
        c.settings.markModelsRefreshed(id, start - 1000)
        val verifier = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs) { now }
        val pending = async(Dispatchers.IO) { verifier.refreshIfStale(id, true) }
        try {
          withTimeout(7000) { arrived.await() }
          check(c.keys.setBilling(id, AiKeyBilling.Billing, c.keys.fingerprint(id)!!))
        } finally {
          hold.countDown()
        }
        val waiting = pending.await()!!
        assertEquals(start + 180000, waiting.sttRetryAtMillis)
        assertEquals(waiting, reopen(directory, id))
        assertTrue(c.factory.ordered(ProviderFactory.Kind.STT).isEmpty())
        now += 179999
        verifier.refreshIfStale(id, true)
        assertTrue(verifier.verify(id) is VerifyResult.Failed)
        assertEquals(1, hits.get())
        now++
        assertTrue(verifier.refreshIfStale(id)!!.stt.single().vocabulary)
        assertEquals(2, hits.get())
      }
    }
  }

  @Test fun reusedRouterClientHonoursMainRetry() = runBlocking {
    var now = start
    val hits = AtomicInteger()
    TinyHttpServer().use { s ->
      s.handle(models) { _, r -> hits.incrementAndGet(); r.reply(503, "{}", mapOf("Retry-After" to "120")) }
      val client = OpenRouterProvider(s.localHttp(), "", "", "").also { it.now = { now } }
      for (t in listOf(start, start + 119999, start + 120000)) {
        now = t
        val error = runCatching { client.listModels() }.exceptionOrNull()
        assertEquals(503, (error as AiError).httpCode)
        assertEquals(if (now == start + 120000) 2 else 1, hits.get())
      }
    }
  }

  @Test fun reusedRouterClientDiscardsEarlierFreeResponse() = runBlocking {
    val arrived = CompletableDeferred<Unit>()
    val hold = CountDownLatch(1)
    TinyHttpServer().use { s ->
      s.handle(models) { _, r -> r.reply(200, general(if (arrived.isCompleted) "0.02" else "0")) }
      s.handle("$audio/models") { _, r ->
        if (arrived.complete(Unit)) check(hold.await(10, TimeUnit.SECONDS))
        r.reply(200, voice)
      }
      val client = OpenRouterProvider(s.localHttp(), "", "", "")
      val earlier = async(Dispatchers.IO) { client.listModels() }
      val newer = try {
        withTimeout(7000) { arrived.await() }
        withTimeout(7000) { client.listModels() }
      } finally {
        hold.countDown()
      }
      assertEquals(0.02, newer.stt.single().pricing["audio"])
      assertEquals(newer, earlier.await())
      assertEquals(newer, client.lastCatalogue)
    }
  }

  @Test fun groqV1RecoversSpeechCapabilities() = oldOthers(ProviderId.GROQ)
  @Test fun geminiV1HasNoPhantomChatAndRecoversImages() = oldOthers(ProviderId.GEMINI)

  private fun oldOthers(id: ProviderId) = runBlocking {
    val directory = old(id)
    val groq = id == ProviderId.GROQ
    val banana = "gemini-nano-banana-3"
    val sent = mutableListOf<String>()
    TinyHttpServer().use { s ->
      s.handle("/openai/v1/models") { _, r -> r.reply(200, """{"data":[{"id":"whisper-large-v3"}]}""") }
      s.handle("/v1beta/models") { _, r -> r.reply(200, """{"models":[{"name":"models/gemini-3.5-transcribe"},
        {"name":"models/$banana","supportedGenerationMethods":["generateContent"]}]}""") }
      s.handle("/openai/v1/audio/transcriptions") { request, r ->
        sent += request.body.decodeToString()
        r.reply(200, """{"text":"Ada","words":[{"word":"Ada","start":0,"end":1}]}""")
      }
      s.handle("/v1beta/interactions") { request, r ->
        sent += request.body.decodeToString()
        r.reply(200, """{"outputs":[{"type":"text","text":"Ada","annotations":[
          {"type":"word_info","word":"Ada","start_offset":"0s","end_offset":"1s"}]}]}""")
      }
      R38Clients(directory, s.localHttp()).use { c ->
        c.ready(id, AiKeyBilling.Billing, false)
        c.settings.markModelsRefreshed(id, start - 1000)
        val verifier = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs) { start }
        assertTrue(c.factory.ordered(ProviderFactory.Kind.CHAT).isEmpty())
        assertTrue(c.factory.ordered(ProviderFactory.Kind.STT).isEmpty())
        assertTrue(c.factory.build(id, c.settings.current())!!.catalogue!!.image.isEmpty())
        val result = verifier.refreshIfStale(id)!!
        assertEquals(TranscriptionTiming.WORD, result.stt.single().timing)
        assertTrue(result.stt.single().vocabulary)
        assertTrue(result.chat.isEmpty())
        if (!groq) assertEquals(banana, result.image.single().id)
        assertEquals(result, reopen(directory, id))
        val ready = c.factory.ordered(ProviderFactory.Kind.STT).single()
        val audio = folder.newFile().apply { writeBytes(byteArrayOf(1)) }
        val opts = TranscribeOptions(ready.sttModel!!, "it", "Ada")
        ready.provider.transcribe(audio, "audio/wav", opts)
        val timed = ready.provider.transcribe(audio, "audio/wav", opts.copy(timestamps = TranscriptionTiming.WORD, longJob = true))
        assertEquals(TranscriptionTiming.WORD, timed.timing)
        assertEquals(2, sent.size)
        assertTrue("Ada" in sent.first())
        assertTrue("timestamp_granularities" in sent.last())
        assertEquals(groq, "Ada" in sent.last())
        c.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
        assertTrue(c.factory.ordered(ProviderFactory.Kind.STT).isEmpty())
        assertTrue(c.factory.build(id, c.settings.current())!!.catalogue!!.image.isEmpty())
      }
    }
  }
}

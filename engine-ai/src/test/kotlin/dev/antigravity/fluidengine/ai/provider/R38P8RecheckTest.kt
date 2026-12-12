package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.*
import dev.antigravity.fluidengine.ai.speech.Transcriber
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Trasporti e risposte sintetici. Le due cache sono state scritte dal codice di a6e959b1. */
class R38P8RecheckTest {
  @get:Rule val folder = TemporaryFolder()
  private val audio get() = folder.newFile().apply { writeBytes(byteArrayOf(1, 2)) }
  private val router = ProviderId.OPENROUTER
  private val groq = ProviderId.GROQ
  private val model = "openai/whisper-1"
  private val speech = "/api/v1/audio/transcriptions"
  private val chat = """{"data":[{"id":"chat","supported_parameters":["tools"],"architecture":{"output_modalities":["text"]}}]}"""
  private val models = """{"data":[{"id":"$model","supported_parameters":{"response_format":{"values":["json","verbose_json"]},
    "timestamp_granularities":{"values":["word"]}}}]}"""

  @Test fun oldChatOnlyNeedsDedicatedLookup() = migrate("chat")
  @Test fun oldWhisperRecoversPromptAndTiming() = migrate("whisper")

  private fun migrate(name: String) = runBlocking {
    val old = javaClass.getResourceAsStream("/r38-p8/$name.json")!!.use { it.readBytes() }
    File(folder.root, "models-openrouter.json").writeBytes(old)
    TinyHttpServer().use { s ->
      val count = AtomicInteger()
      val bodies = mutableListOf<String>()
      s.handle("/api/v1/models") { _, r -> r.reply(200, chat) }
      s.handle("/api/v1/key") { _, r -> r.reply(200, """{"data":{}}""") }
      s.handle("$speech/models") { _, r -> count.incrementAndGet(); r.reply(200, models) }
      s.handle(speech) { req, r -> bodies += req.body.decodeToString(); r.reply(200, """{"text":"ok"}""") }
      R38Clients(folder.root, s.localHttp()).use { c ->
        c.ready(router, AiKeyBilling.Unknown, false)
        c.settings.markModelsRefreshed(router, 1000000000L)
        val verifier = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs) { 1000001000L }
        assertEquals("chat", c.catalogs.load(router)!!.chat.single().id)
        val migrated = verifier.refreshIfStale(router)!!
        assertEquals(1, count.get())
        assertEquals(model, migrated.stt.single().id)
        assertTrue(migrated.stt.single().vocabulary)
        assertEquals(TranscriptionTiming.WORD, migrated.stt.single().timing)
        val onDisk = Json.parseToJsonElement(File(folder.root, "models-openrouter.json").readText())
        assertEquals("2", onDisk["v"].string())
        assertEquals(migrated, ModelCatalogStore.decode(onDisk))
        val provider = c.factory.ordered(ProviderFactory.Kind.STT).single().provider
        for (timing in listOf(TranscriptionTiming.NONE, TranscriptionTiming.WORD)) {
          provider.transcribe(audio, "audio/wav", TranscribeOptions(model, "it", "Ada", timing))
        }
        assertTrue(bodies.all { "Ada" in it && "prompt" in it })
        assertTrue("verbose_json" in bodies.last())
        verifier.refreshIfStale(router)
        assertEquals(1, count.get())
      }
    }
  }

  @Test fun serverDelaySurvivesCatalogueRefresh() = runBlocking {
    TinyHttpServer().use { s ->
      val calls = AtomicInteger()
      var now = 100000L
      s.handle("/api/v1/models") { _, r -> r.reply(200, chat) }
      s.handle("$speech/models") { _, r -> calls.incrementAndGet(); r.reply(503, "{}", mapOf("Retry-After" to "180")) }
      val client = OpenRouterProvider(s.localHttp(), "", "", "").also { it.now = { now } }
      assertEquals(280000L, client.listModels().sttRetryAtMillis)
      now += 61000
      assertEquals(280000L, client.listModels().sttRetryAtMillis)
      assertEquals(1, calls.get())
      now = 280000L
      client.listModels()
      assertEquals(2, calls.get())
    }
  }

  @Test fun onlyAReplacementOrLaterVerificationProtectsFrom401() = runBlocking {
    for (change in listOf("billing", "key", "verified", "sameTime", "none")) {
      TinyHttpServer().use { s ->
        val arrived = CompletableDeferred<Unit>()
        val resume = CountDownLatch(1)
        s.handle("/openai/v1/models") { _, r ->
          arrived.complete(Unit)
          check(resume.await(10, TimeUnit.SECONDS))
          r.reply(401, "{}")
        }
        R38Clients(folder.newFolder(), s.localHttp()).use { c ->
          c.ready(groq, AiKeyBilling.Free)
          val verifier = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs)
          val pending = async(Dispatchers.IO) { verifier.verify(groq) }
          withTimeout(8000) { arrived.await() }
          when (change) {
            "billing" -> check(c.keys.setBilling(groq, AiKeyBilling.Billing, c.keys.fingerprint(groq)!!))
            "key" -> { c.keys.set(groq, "other"); c.keys.markVerified(groq, 2) }
            "verified" -> c.keys.markVerified(groq, 2)
            "sameTime" -> c.keys.markVerified(groq, 1)
          }
          resume.countDown()
          assertEquals(VerifyResult.Invalid, pending.await())
          val keep = change in setOf("key", "verified", "sameTime")
          assertEquals(change, keep, c.keys.currentStates().getValue(groq).verified)
          assertEquals(change, keep, c.factory.ordered(ProviderFactory.Kind.CHAT).isNotEmpty())
        }
      }
    }
  }

  @Test fun inBandSttErrorsKeepCostDelayAndBothStatuses() = runBlocking {
    TinyHttpServer().use { s ->
      val client = OpenRouterProvider(s.localHttp(), "", "", "")
      for (timing in listOf(TranscriptionTiming.NONE, TranscriptionTiming.WORD)) for (code in listOf(429, 401, 503)) {
        s.handle(speech) { _, r ->
          r.reply(200, """{"error":{"code":$code,"message":"fixture"},"usage":{"cost":0.012,"input_tokens":3}}""",
            mapOf("Retry-After" to "91"))
        }
        val calls = R38Calls()
        val error = runCatching {
          withContext(ProviderExecutionContext("job", "piece", calls)) {
            client.transcribe(audio, "audio/wav", TranscribeOptions(model, null, null, timing))
          }
        }.exceptionOrNull() as AiError
        val result = calls.settlements.single()
        assertEquals(code, result.applicationStatus)
        assertEquals(code, error.httpCode)
        assertEquals(200, result.httpStatus)
        assertEquals(0.012, result.usage?.costUsd)
        assertEquals(3, result.usage?.promptTokens)
        assertEquals(91.0, result.retryAfterSec)
        if (code == 429) assertEquals(91.0, (error as AiError.RateLimited).retryAfterSec)
        if (code == 401) assertTrue(error is AiError.Unauthorized)
      }
    }
  }

  @Test fun strictAudioUsesDocumentedJsonEvenWithTimings() = runBlocking {
    TinyHttpServer().use { s ->
      val bodies = mutableListOf<String>()
      s.handle(speech) { req, r -> bodies += req.body.decodeToString(); r.reply(200, """{"text":"ok"}""") }
      R38Clients(folder.root, s.localHttp()).use { c ->
        c.settings.setOpenRouterDataPolicy(OpenRouterDataPolicy.DENY)
        val client = c.ready(router, AiKeyBilling.Unknown, false).provider
        for (timing in TranscriptionTiming.entries) {
          client.transcribe(audio, "audio/flac", TranscribeOptions(model, null, "Ada", timing))
          val body = Json.parseToJsonElement(bodies.last())
          assertEquals("deny", body["provider"]["data_collection"].string())
          assertEquals("flac", body["input_audio"]["format"].string())
          if (timing != TranscriptionTiming.NONE) {
            assertEquals("verbose_json", body["response_format"].string())
            assertEquals(timing.name.lowercase(), body["timestamp_granularities"].at(0).string())
          }
        }
        assertEquals(3, bodies.size)
      }
    }
  }

  @Test fun nearestGapAndFirstTieEvenAtZeroDuration() {
    fun group(next: Double, start: Double, end: Double): Int {
      val data = Json.parseToJsonElement("""{"text":"x","segments":[{"text":"a","start":0,"end":1},
        {"text":"b","start":$next,"end":3}],"words":[{"word":"x","start":$start,"end":$end}]}""")
      val transcript = TranscriptionCodec.parse(data, TranscribeOptions(model, null, null), null)
      assertEquals(1, transcript.segments.sumOf { it.words.size })
      return transcript.segments.indexOfFirst { it.words.isNotEmpty() }
    }
    assertEquals(0, group(2.0, 1.02, 1.03))
    assertEquals(0, group(2.0, 1.4, 1.6))
    assertEquals(1, group(2.0, 1.8, 1.9))
    assertEquals(0, group(1.0, 1.0, 1.0))
    assertEquals(0, group(1.0, 0.9, 1.1))
    assertEquals(1, group(1.0, 0.99, 1.50))
  }

  @Test fun fivePathsTwoTimingsFourFailuresOnePostPerPiece() = runBlocking {
    TinyHttpServer().use { s ->
      val opens = AtomicInteger()
      val seen = mutableListOf<String>()
      R38Clients(folder.root, s.localHttp { opens.incrementAndGet() }).use { c ->
        val flash = "gemini-3.1-flash"
        val providers = listOf(router, groq, ProviderId.MISTRAL, ProviderId.GEMINI).map { c.ready(it, AiKeyBilling.Billing, false) }
        val paths = listOf(speech, "/openai/v1/audio/transcriptions", "/v1/audio/transcriptions", "/v1beta/interactions",
          "/v1beta/models/$flash:generateContent")
        val audio = audio
        val routes = providers + providers.last().copy(sttModel = flash)
        var cases = 0
        for ((index, first) in routes.withIndex()) for (timing in listOf(TranscriptionTiming.NONE, TranscriptionTiming.WORD)) {
          for (failure in listOf("eof", "parse", "quota", "missing")) {
            opens.set(0)
            seen.clear()
            for (path in paths) s.handle(path) { request, r ->
              if (request.body.isNotEmpty()) seen += path
              when (failure) {
                "parse" -> r.reply(200, """{"usage":{"cost":0.012,"total_tokens":8},"usageMetadata":{"promptTokenCount":8}}""")
                "quota" -> r.reply(429, "{}", mapOf("Retry-After" to "83"))
                "missing" -> r.reply(404, """{"error":{"message":"model not found"}}""")
              }
            }
            val calls = R38Calls()
            val error = runCatching {
              withContext(ProviderExecutionContext("job", "piece", calls)) {
                Transcriber { listOf(first) + providers }.transcribe(audio, "it", null, timing, "audio/flac")
              }
            }.exceptionOrNull()
            assertTrue(error is AiError)
            assertEquals(listOf(paths[index]), seen)
            assertEquals(1, opens.get())
            assertEquals(1, calls.attempts.size)
            val receipt = calls.settlements.single()
            if (failure == "eof") assertEquals(ProviderDispatchCertainty.MAY_HAVE_DISPATCHED, receipt.certainty)
            if (failure == "parse") assertNotNull(receipt.usage)
            if (failure == "quota") assertEquals(83.0, receipt.retryAfterSec)
            cases++
          }
        }
        assertEquals(40, cases)
      }
    }
  }

  @Test fun earlierSuccessfulCheckCannotOverwriteNewerVerification() = runBlocking {
    TinyHttpServer().use { s ->
      val arrived = CompletableDeferred<Unit>()
      val release = CountDownLatch(1)
      s.handle("/openai/v1/models") { _, r ->
        arrived.complete(Unit)
        check(release.await(10, TimeUnit.SECONDS))
        r.reply(200, """{"data":[{"id":"whisper-large-v3"}]}""")
      }
      R38Clients(folder.root, s.localHttp()).use { c ->
        c.ready(groq, AiKeyBilling.Free)
        val verifier = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs) { 50L }
        val pending = async(Dispatchers.IO) { verifier.verify(groq) }
        withTimeout(8000) { arrived.await() }
        c.keys.markVerified(groq, 2L)
        release.countDown()
        assertTrue(pending.await() is VerifyResult.Failed)
        assertEquals(2L, c.keys.currentStates().getValue(groq).verifiedAtMillis)
        assertNull(c.catalogs.load(groq))
      }
    }
  }

  @Test fun flashWithFreeKeyStillRequiresPayment() = runBlocking {
    TinyHttpServer().use { s ->
      val sent = AtomicInteger()
      R38Clients(folder.root, s.localHttp { sent.incrementAndGet() }).use { c ->
        val id = ProviderId.GEMINI
        val flash = "gemini-2.5-flash"
        assertEquals(AiKeyCost.Paid, TranscriptionModels.cost(id, AiKeyBilling.Free, flash, null))
        val provider = c.ready(id, AiKeyBilling.Free).provider
        val error = runCatching {
          provider.transcribe(audio, "audio/wav", TranscribeOptions(flash, null, null, longJob = true))
        }.exceptionOrNull()
        assertTrue((error as AiError.RateLimited).freeModelCap)
        assertEquals(0, sent.get())
      }
    }
  }
}

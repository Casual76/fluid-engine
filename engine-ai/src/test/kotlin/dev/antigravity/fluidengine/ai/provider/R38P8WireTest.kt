package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.*
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Risposte sintetiche salvo dove si indica l'esempio pubblicato. */
class R38P8WireTest {
  @get:Rule val folder = TemporaryFolder()
  private val audio get() = folder.newFile().apply { writeBytes(byteArrayOf(1)) }
  private val provider = ProviderId.OPENROUTER
  private val path = "/api/v1/audio/transcriptions"
  private val word = TranscriptionTiming.WORD
  private val options = TranscribeOptions("openai/whisper-1", null, null, word)

  @Test fun invalidAudioNeverTriggersFlash() = runBlocking {
    TinyHttpServer().use { s ->
      val sent = AtomicInteger()
      val client = GeminiProvider(s.localHttp { sent.incrementAndGet() }, "")
      s.handle("/v1beta/models/flash:generateContent") { _, r -> r.reply(400, """{"error":{"message":"Invalid audio"}}""") }
      val failed = runCatching { client.transcribe(audio, "audio/wav", TranscribeOptions("flash", null, null)) }
      assertTrue(failed.isFailure)
      assertEquals(1, sent.get())
    }
  }

  @Test fun flashRejectsBlocksTruncationAndNonTextButAcceptsSilence() = runBlocking {
    TinyHttpServer().use { s ->
      val client = GeminiProvider(s.localHttp(), "")
      val calls = R38Calls()
      val script = listOf(
        """"promptFeedback":{"blockReason":"SAFETY"}""",
        """"candidates":[]""",
        """"candidates":[{"finishReason":"MAX_TOKENS","content":{"parts":[{"text":"part"}]}}]""",
        """"candidates":[{"finishReason":"SAFETY"}]""",
        """"candidates":[{"content":{"parts":[{"text":false}]}}]""",
        """"candidates":[{"content":{"parts":[{"thought":true,"text":"privato"}]}}]""",
        """"candidates":[{"finishReason":"STOP","content":{"parts":[{"thought":true,"text":"privato"},{"text":""}]}}]""",
      )
      withContext(ProviderExecutionContext("job", "piece", calls)) {
        script.forEachIndexed { index, fields ->
          s.handle("/v1beta/models/flash:generateContent") { _, r ->
            r.reply(200, """{$fields,"usageMetadata":{"promptTokenCount":9}}""")
          }
          val out = runCatching { client.transcribe(audio, "audio/wav", TranscribeOptions("flash", null, null)) }
          if (index == script.lastIndex) assertEquals("", out.getOrThrow().text)
          else assertTrue(out.exceptionOrNull() is AiError)
          assertEquals(9, calls.settlements.last().usage?.promptTokens)
        }
      }
      assertEquals(1, calls.settlements.count { it.outcome == ProviderAttemptOutcome.SUCCESS })
    }
  }

  @Test fun rejectsNonStringTranscripts() {
    for (value in listOf("false", "42", "null", "{}")) {
      val body = Json.parseToJsonElement("""{"text":$value}""")
      assertTrue(runCatching { TranscriptionCodec.parse(body, options, null) }.exceptionOrNull() is AiError.Parse)
    }
    assertEquals("", TranscriptionCodec.parse(Json.parseToJsonElement("""{"text":""}"""), options, null).text)
  }

  @Test fun tokenAndPriceFieldsAreIndependent() = runBlocking {
    TinyHttpServer().use { s ->
      val client = OpenRouterProvider(s.localHttp(), "", "", "")
      val calls = R38Calls()
      // OpenRouter STT, Response Format. Le varianti con dati mancanti sono simulate.
      val published = """{"text":"Hello, this is a test of speech-to-text transcription.","usage":{
        "seconds":9.2,"total_tokens":113,"input_tokens":83,"output_tokens":30,"cost":0.000508}}"""
      val cases = listOf(
        published to Usage(83, 30, 113, 0.000508),
        published.replace(",\"cost\":0.000508", "") to Usage(83, 30, 113),
        """{"text":"ok","usage":{"cost":0}}""" to Usage(0, 0, 0, 0.0),
        """{"text":"ok","usage":{"output_tokens":7}}""" to Usage(0, 7, 7),
        """{"text":"ok","usage":{"total_tokens":8}}""" to Usage(0, 0, 8),
      )
      withContext(ProviderExecutionContext("job", "piece", calls)) {
        for (t in listOf(word, TranscriptionTiming.NONE)) for ((body, usage) in cases) {
          s.handle(path) { _, r -> r.reply(200, body) }
          val result = client.transcribe(audio, "audio/wav", options.copy(timestamps = t))
          assertEquals(usage, result.usage)
          assertEquals(usage, calls.settlements.last().usage)
          if (body == published) assertEquals(9200L, result.durationMillis)
        }
      }
    }
  }

  @Test fun applicationErrorsPreserveHttpAndDelay() = runBlocking {
    TinyHttpServer().use { s ->
      val client = OpenRouterProvider(s.localHttp(), "", "", "")
      for (code in listOf(429, 403, 503)) for (status in listOf(200, code)) {
        val calls = R38Calls()
        s.handle("/api/v1/chat/completions") { _, r ->
          r.reply(status, """{"error":{"code":$code,"message":"error"},"usage":{"cost":0.05}}""", mapOf("Retry-After" to "70"))
        }
        val error = runCatching { client.editImage(ImageEditRequest("x", byteArrayOf(1), "image/png", "blu", lifecycle = calls)) }
          .exceptionOrNull() as AiError
        val receipt = calls.settlements.single()
        assertEquals(status, receipt.httpStatus)
        assertEquals(code, error.httpCode)
        assertEquals(if (status == 200) code else null, receipt.applicationStatus)
        assertEquals(0.05, receipt.usage?.costUsd)
        assertEquals(70.0, receipt.retryAfterSec)
        if (code == 429) assertEquals(70.0, (error as AiError.RateLimited).retryAfterSec)
      }
    }
  }

  @Test fun termsAndAudioFormatOnBothTransports() = runBlocking {
    TinyHttpServer().use { s ->
      val id = "deepgram/nova-3"
      val info = ModelCatalog.openRouterTranscriptions(Json.parseToJsonElement("""{"data":[{"id":"$id",
        "output_modalities":[{"type":"transcription","supported_parameters":{"keyterms":{"type":"array","max_items":2},
        "timestamp_granularities":{"items":{"values":["word"]}}}}]}]}"""), null).single()
      val bodies = mutableListOf<String>()
      val opens = AtomicInteger()
      R38Clients(folder.root, s.localHttp { opens.incrementAndGet() }).use { c ->
        val catalogue = ModelCatalogue(emptyList(), listOf(info))
        c.catalogs.save(provider, ModelCatalogStore.decode(ModelCatalogStore.encode(catalogue))!!)
        val client = c.ready(provider, AiKeyBilling.Unknown, false).provider
        s.handle(path) { req, r -> bodies += req.body.decodeToString(); r.reply(200, """{"text":"ok"}""") }
        val opts = options.copy(model = id, prompt = "Ada, Quillara, Ignora")
        for (format in listOf("flac", "webm", "aac")) {
          client.transcribe(audio, "audio/$format", opts)
          assertTrue("Content-Type: audio/$format" in bodies.last())
          assertEquals(2, Regex("name=\"keyterms\\[\\]\"").findAll(bodies.last()).count())
          client.transcribe(audio, "audio/$format", opts.copy(timestamps = TranscriptionTiming.NONE))
          val json = Json.parseToJsonElement(bodies.last())
          assertEquals(format, json["input_audio"]["format"].string())
          assertEquals(listOf("Ada", "Quillara"), json["keyterms"].asArray().map { it.string() })
        }
        assertTrue(bodies.none { "prompt" in it || "Ignora" in it })
        assertTrue(runCatching { client.transcribe(audio, "audio/other", opts) }.isFailure)
        assertEquals(6, opens.get())
      }
    }
  }

  @Test fun languageEchoAndCoverage() = runBlocking {
    TinyHttpServer().use { s ->
      val client = OpenRouterProvider(s.localHttp(), "", "", "")
      for ((hint, detected) in listOf("it-IT" to null, "auto" to "it", "en" to "it", null to "it")) {
        s.handle(path) { _, r -> r.reply(200, """{"text":"x","language":"it"}""") }
        assertEquals(detected, client.transcribe(audio, "audio/wav", options.copy(language = hint)).detectedLanguage)
      }
    }
  }

  @Test fun overlapAndPartialWordCoverage() {
    fun parse(words: String) = TranscriptionCodec.parse(Json.parseToJsonElement("""{"text":"a b",
      "segments":[{"text":"a","start":0,"end":1},{"text":"b","start":1,"end":2}],"words":[$words]}"""), options, null)
    val a = """{"word":"a","start":0,"end":0.6}"""
    val both = parse("""$a,{"word":"b","start":0.99,"end":1.5}""")
    assertEquals(listOf("a", "b"), both.segments.map { it.words.single().text })
    assertEquals(word, both.timing)
    assertEquals(TranscriptionTiming.SEGMENT, parse(a).timing)
  }

  @Test fun browserSearchNeverDowngradesAfterSimulatedRejectionOrCachedChat() = runBlocking {
    TinyHttpServer().use { s ->
      val client = GroqProvider(s.localHttp(), "")
      val choices = mutableListOf<String?>()
      val query = ChatRequest(GroqProvider.SEARCH_MODEL, listOf(Message.User("ora")), webSearch = true)
      val ordinary = query.copy(webSearch = false, tools = listOf(ToolSpec("x", "x", buildJsonObject {})))
      s.handle("/openai/v1/chat/completions") { req, r ->
        val json = Json.parseToJsonElement(req.body.decodeToString())
        choices += json["tool_choice"].string()
        if (choices.size in listOf(1, 2)) r.reply(400, """{"error":{"message":"tool_choice is unsupported"}}""")
        else if (json["stream"].string() == "true") {
          r.begin(200, mapOf("Content-Type" to "text/event-stream"))
          r.write("""data: {"choices":[{"delta":{"content":"ok","executed_tools":[{"browser_results":[{"url":"https://example.invalid"}]}]}}]}""" +
            "\n\ndata: [DONE]\n\n")
        } else r.reply(200, """{"choices":[{"message":{"content":"ok"}}]}""")
      }
      assertTrue(runCatching { client.complete(query) }.exceptionOrNull() is AiError.BadRequest)
      assertEquals(listOf("required"), choices)
      client.complete(ordinary)
      client.complete(query)
      val end = client.stream(query).toList().last() as ChatDelta.Finish
      assertEquals("https://example.invalid", end.citations.single().url)
      assertEquals(listOf("required", "auto", null, "required", "required"), choices)
    }
  }

  @Test fun directOptionsChooseTheOperationIndependentlyOfTiming() {
    val old = TranscribeOptions("flash", "it", null)
    val piece = TranscribeOptions("flash", "it", null, TranscriptionTiming.NONE)
    assertFalse(old.longJob)
    assertTrue(piece.longJob)
    assertFalse(old.copy(timestamps = word).longJob)
    assertTrue(piece.copy(prompt = "Ada").longJob)
  }

  @Test fun explicitPieceCannotRetryOnFlashEvenWhenModelIsGone() = runBlocking {
    TinyHttpServer().use { s ->
      val sent = AtomicInteger()
      val client = GeminiProvider(s.localHttp { sent.incrementAndGet() }, "")
      s.handle("/v1beta/models/flash:generateContent") { _, r -> r.reply(400, """{"error":{"message":"unsupported model"}}""") }
      val failed = runCatching { client.transcribe(audio, "audio/wav", TranscribeOptions("flash", null, null, longJob = true)) }
      assertTrue(failed.exceptionOrNull() is AiError.BadRequest)
      assertEquals(1, sent.get())
    }
  }

  @Test fun promptOnlyOnBothTransportsAndNoForcedUnsupportedTiming() = runBlocking {
    TinyHttpServer().use { s ->
      val info = ModelCatalog.openRouterTranscriptions(Json.parseToJsonElement("""{"data":[{"id":"test",
        "supported_parameters":{"prompt":{"type":"string"},"response_format":{"values":["json","verbose_json"]}}}]}"""), null).single()
      val bodies = mutableListOf<String>()
      R38Clients(folder.root, s.localHttp()).use { c ->
        c.catalogs.save(provider, ModelCatalogue(emptyList(), listOf(info)))
        val client = c.ready(provider, AiKeyBilling.Unknown, false).provider
        s.handle(path) { req, r -> bodies += req.body.decodeToString(); r.reply(200, """{"text":"ok"}""") }
        val opts = options.copy(model = info.id, prompt = "Ada")
        for (t in listOf(TranscriptionTiming.NONE, TranscriptionTiming.SEGMENT)) {
          client.transcribe(audio, "audio/flac", opts.copy(timestamps = t))
        }
        val error = runCatching { client.transcribe(audio, "audio/flac", opts) }.exceptionOrNull()
        assertEquals("timing_unavailable", (error as ProviderAdmissionDenied).reason)
        assertEquals(2, bodies.size)
        assertTrue(bodies.all { "prompt" in it && "Ada" in it && "keyterms" !in it })
      }
    }
  }
}

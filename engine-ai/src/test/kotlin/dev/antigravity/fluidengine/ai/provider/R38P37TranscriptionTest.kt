package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class R38P37TranscriptionTest {
  @get:Rule val folder = TemporaryFolder()
  private fun audio() = folder.newFile().apply { writeBytes(byteArrayOf(1, 2, 3)) }

  // Esempio ridotto dalla guida OpenRouter STT (Verbose Transcripts), senza modello dichiarato.
  private val verbose = """{"language":"en","duration":6.4,"text":"Hello there. Hi, how are you?",
    "segments":[{"start":0.0,"end":1.2,"text":"Hello there."},{"start":1.5,"end":3.1,"text":"Hi, how are you?"}],
    "words":[{"word":"Hello","start":0.0,"end":0.4},{"word":"there.","start":0.4,"end":1.2}],
    "usage":{"seconds":6.4,"cost":0.000178}}"""

  @Test fun costWithoutTokenCountsSettlesTheActualCall() = runBlocking {
    TinyHttpServer().use { server ->
      server.handle("/api/v1/audio/transcriptions") { _, response -> response.reply(200, verbose) }
      val calls = R38Calls()
      val client = OpenRouterProvider(server.localHttp(), "", "", "")
      withContext(ProviderExecutionContext("job", "piece", calls)) {
        client.transcribe(audio(), "audio/wav", TranscribeOptions("openai/whisper-1", "it", null))
      }
      assertEquals(0.000178, calls.settlements.single().usage?.costUsd)
    }
  }

  @Test fun billingStopsBeforeTheTransport() = runBlocking {
    TinyHttpServer().use { server ->
      var count = 0
      server.handle("/openai/v1/audio/transcriptions") { _, response -> count++; response.reply(200, verbose) }
      R38Clients(folder.root, server.localHttp()).use { clients ->
        val ready = clients.ready(ProviderId.GROQ, AiKeyBilling.Billing)
        val options = TranscribeOptions(AiDefaults.GROQ_STT, "it", null)
        assertTrue(runCatching { ready.provider.transcribe(audio(), "audio/wav", options) }.isFailure)
        assertEquals(0, count)
      }
    }
  }

  @Test fun dedicatedModelsAndPrices() = runBlocking {
    TinyHttpServer().use { server ->
      // Dati sintetici con i conteggi della proposta del 9/12. Nessuna cattura dei 36 id.
      val models = (1..36).joinToString(",") { n ->
        val timings = if (n <= 22) ""","timestamp_granularities":{"type":"array","items":{"values":["word","segment"]}}""" else ""
        val format = if (n <= 23) """["json","verbose_json"]""" else """["json"]"""
        """{"id":"model/$n","output_modalities":[{"type":"transcription","supported_parameters":{
          "response_format":{"values":$format}$timings}}]}"""
      }
      server.handle("/api/v1/models") { _, r -> r.reply(200, """{"data":[{"id":"model/1","pricing":{"audio":"0.001"}}]}""") }
      server.handle("/api/v1/audio/transcriptions/models") { _, r -> r.reply(200, """{"data":[$models]}""") }
      val catalogue = OpenRouterProvider(server.localHttp(), "", "", "").listModels()
      assertEquals(36, catalogue.stt.size)
      assertEquals(22, catalogue.stt.count { it.timing == TranscriptionTiming.WORD })
      assertEquals(1, catalogue.stt.count { it.timing == TranscriptionTiming.SEGMENT })
      assertEquals(0.001, catalogue.stt.first { it.id == "model/1" }.pricing["audio"])
      assertTrue(catalogue.stt.first { it.id == "model/2" }.pricing.isEmpty())
      assertTrue(catalogue.stt.none { it.free })
      assertEquals(catalogue, ModelCatalogStore.decode(ModelCatalogStore.encode(catalogue)))
    }
  }

  @Test fun mistralIsOnlyForSpeech() {
    val id = requireNotNull(ProviderId.fromId("mistral"))
    assertNull(AiDefaults.chatModel(id))
    assertEquals("voxtral-mini-transcribe-3", AiDefaults.sttModel(id))
  }
  @Test fun groqPublishedSegmentIsNotAnAudioDuration() {
    // Solo il segmento viene dalla guida Groq (Understanding Metadata Fields). Involucro sintetico.
    val body = Json.parseToJsonElement("""{"text":"document","segments":[
      {"id":8,"seek":3000,"start":43.92,"end":50.16,"text":" document","avg_logprob":-0.097569615}]}""")
    val options = TranscribeOptions(AiDefaults.GROQ_STT, "it", null, TranscriptionTiming.SEGMENT)
    val result = TranscriptionCodec.parse(body, options, null)
    assertEquals(43920L, result.segments.single().startMillis)
    assertEquals(50160L, result.segments.single().endMillis)
    assertNull(result.durationMillis)
    assertNull(result.detectedLanguage)
    assertNull(result.servedModel)
  }

  @Test fun whisperAndOpenRouterMultipart() = runBlocking {
    TinyHttpServer().use { server ->
      val sent = mutableListOf<String>()
      server.handle("/openai/v1/audio/transcriptions") { request, response ->
        sent += request.body.decodeToString()
        // Sintetica. Whisper rileva la lingua in inglese. I tempi sono secondi.
        response.reply(200, """{"text":"Ciao Ada","language":"italian","model":"whisper-large-v3","duration":2,
          "segments":[{"text":"Ciao","start":0,"end":1},{"text":"Ada","start":1,"end":2}],
          "words":[{"word":"Ciao","start":0.001,"end":0.98},{"word":"Ada","start":1,"end":1.95}]}""")
      }
      server.handle("/api/v1/audio/transcriptions") { request, response ->
        sent += request.body.decodeToString()
        response.reply(200, verbose)
      }
      val options = TranscribeOptions("whisper-large-v3", "en", "Ada", TranscriptionTiming.WORD)
      val groq = GroqProvider(server.localHttp(), "").transcribe(audio(), "audio/wav", options)
      assertEquals("en", groq.language)
      assertEquals("it", groq.detectedLanguage)
      assertEquals("whisper-large-v3", groq.servedModel)
      assertEquals(2000L, groq.durationMillis)
      assertEquals(listOf("Ciao", "Ada"), groq.segments.map { it.words.single().text })
      assertEquals(1L, groq.segments.first().words.single().startMillis)
      val router = OpenRouterProvider(server.localHttp(), "", "", "")
      val result = router.transcribe(audio(), "audio/wav", options.copy(model = "openai/whisper-1"))
      assertEquals(6400L, result.durationMillis)
      assertNull(result.servedModel)
      assertEquals(1200L, result.segments.first().words.last().endMillis)
      assertEquals(2, sent.size)
      sent.forEach {
        assertTrue("verbose_json" in it)
        assertTrue("name=\"timestamp_granularities[]\"\r\n\r\nword" in it)
      }
      assertTrue("name=\"timestamp_granularities[]\"\r\n\r\nsegment" in sent.first())
    }
  }

  @Test fun geminiVerbatimWithoutVocabularyWhenTimed() = runBlocking {
    TinyHttpServer().use { server ->
      val bodies = mutableListOf<String>()
      server.handle("/v1beta/interactions") { request, response ->
        bodies += request.body.decodeToString()
        // Esempio ridotto dalla guida Gemini Transcribe (REST, parsing dell'output).
        response.reply(200, """{"status":"completed","steps":[{"type":"model_output","content":[{
          "type":"text","text":"Hello world","annotations":[
            {"type":"word_info","text":"Hello","language_code":"en","start_offset":"0.100s","end_offset":"0.400s"},
            {"type":"word_info","text":"world","language_code":"en","start_offset":"0.500s","end_offset":"0.800s"}]}]}]}""")
      }
      val provider = GeminiProvider(server.localHttp(), "")
      val options = TranscribeOptions(AiDefaults.GEMINI_STT, "it", "Ada", TranscriptionTiming.WORD)
      val result = provider.transcribe(audio(), "audio/wav", options)
      assertEquals("Hello world", result.text)
      assertEquals("en", result.detectedLanguage)
      assertEquals(800L, result.segments.single().words.last().endMillis)
      assertNull(result.durationMillis)
      assertFalse("custom_vocabulary" in bodies.single())
      val config = Json.parseToJsonElement(bodies.single())["generation_config"]["transcription_config"]
      assertEquals("word", config["mode"]["timestamp_granularities"].at(0).string())
      provider.transcribe(audio(), "audio/wav", options.copy(timestamps = TranscriptionTiming.NONE))
      assertTrue("custom_vocabulary" in bodies.last())
      assertFalse("timestamp_granularities" in bodies.last())
    }
  }

  @Test fun voxtralPublishedExampleDoesNotInventTheDetectedLanguage() {
    // Estratto dalla guida Mistral, File transcription. La risposta senza tempi non riporta la lingua.
    val body = Json.parseToJsonElement("""{"model":"voxtral-mini-transcribe-3","language":null,"segments":[],
      "text":"Thanks for calling Northwind Support.","usage":{"prompt_audio_seconds":34,"prompt_tokens":3,
      "total_tokens":879,"completion_tokens":126}}""")
    val options = TranscribeOptions(AiDefaults.MISTRAL_STT, "en", null)
    val transcript = TranscriptionCodec.parse(body, options, OpenAiCompatCodec.usage(body["usage"]))
    assertNull(transcript.detectedLanguage)
    assertEquals(34000L, transcript.durationMillis)
    assertEquals(879, transcript.usage?.totalTokens)
    assertEquals(TranscriptionTiming.NONE, transcript.timing)
  }

  @Test fun voxtralAsksForSegmentsDirectlyAndNeverSendsChat() = runBlocking {
    TinyHttpServer().use { server ->
      val sent = mutableListOf<String>()
      server.handle("/v1/audio/transcriptions") { request, response ->
        sent += request.body.decodeToString()
        if ("\r\nword\r\n" in sent.last()) response.reply(400, """{"message":"Word-level segments are not enabled for this model"}""")
        else response.reply(200, """{"model":"voxtral-mini-transcribe-3-0","text":"Olá","language":"pt_br",
          "segments":[{"text":"Olá","start":0.5,"end":1.25}],"usage":{"prompt_audio_seconds":2}}""")
      }
      val provider = MistralProvider(server.localHttp(), "")
      val options = TranscribeOptions("voxtral-mini-transcribe-3", null, "Lisboa", TranscriptionTiming.WORD)
      val result = provider.transcribe(audio(), "audio/wav", options)
      assertEquals("pt-BR", result.detectedLanguage)
      assertEquals(1250L, result.segments.single().endMillis)
      assertEquals("voxtral-mini-transcribe-3-0", result.servedModel)
      assertEquals(TranscriptionTiming.SEGMENT, result.timing)
      assertTrue("name=\"timestamp_granularities\"\r\n\r\nsegment" in sent.single())
      assertTrue("context_bias" in sent.single())
      assertTrue("name=\"return_language\"\r\n\r\ntrue" in sent.single())
      assertEquals(2000L, result.durationMillis)
      R38Clients(folder.root, server.localHttp()).use { clients ->
        clients.ready(ProviderId.MISTRAL, AiKeyBilling.Unknown, false)
        assertTrue(clients.factory.ordered(ProviderFactory.Kind.CHAT).isEmpty())
        assertEquals(ProviderId.MISTRAL, clients.factory.ordered(ProviderFactory.Kind.STT).single().provider.id)
      }
    }
  }

  @Test fun freeOnlyChecksTheKeyAndModelAtDispatch() = runBlocking {
    TinyHttpServer().use { server ->
      val requests = java.util.concurrent.atomic.AtomicInteger()
      server.handle("/openai/v1/audio/transcriptions") { _, r -> r.reply(200, verbose) }
      server.handle("/v1beta/interactions") { _, r -> r.reply(200, """{"outputs":[{"type":"text","text":"ok"}]}""") }
      R38Clients(folder.root, server.localHttp { requests.incrementAndGet() }).use { clients ->
        for (id in ProviderId.entries) {
          for (billing in AiKeyBilling.entries) {
            val client = clients.ready(id, billing).provider
            val options = TranscribeOptions(AiDefaults.sttModel(id), null, null, TranscriptionTiming.WORD)
            val call = runCatching { client.transcribe(audio(), "audio/wav", options) }
            val allowed = AiKeyBilling.applies(id) && billing == AiKeyBilling.Free
            assertEquals("$id/$billing", allowed, call.isSuccess)
            if (!allowed) {
              val failure = call.exceptionOrNull()
              if (AiKeyBilling.applies(id) && billing == AiKeyBilling.Unknown) {
                assertEquals("key_billing", (failure as ProviderAdmissionDenied).reason)
              } else assertTrue((failure as AiError.RateLimited).freeModelCap)
            }
          }
        }
        assertEquals(2, requests.get())
      }
    }
  }

  @Test fun secondPieceUsesObservedPriceInTheHost() = runBlocking {
    TinyHttpServer().use { server ->
      val calls = mutableListOf<ProviderSettlement>()
      var sent = 0
      server.handle("/api/v1/audio/transcriptions") { _, r ->
        sent++
        r.reply(200, if (sent == 1) verbose else """{"text":"ok"}""")
      }
      val client = OpenRouterProvider(server.localHttp(), "", "", "")
      val options = TranscribeOptions("openai/whisper-1", null, null)
      // Registro finto dell'ospite. Il primo pezzo è già autorizzato, il successivo ha un tetto.
      val ledger = object : ProviderAttemptLifecycle {
        override suspend fun beforeAttempt(attempt: ProviderAttempt) {
          if (calls.isEmpty()) return
          val previous = calls.last { it.attempt.dispatch.model == attempt.dispatch.model }
          val rate = previous.usage?.costUsd?.div(6.4) ?: throw ProviderAdmissionDenied("unknown")
          if (rate * 10 > 0.001) throw ProviderAdmissionDenied("budget")
        }
        override suspend fun afterAttempt(settlement: ProviderSettlement) { calls += settlement }
      }
      withContext(ProviderExecutionContext("job", "piece", ledger)) {
        repeat(2) { client.transcribe(audio(), "audio/wav", options) }
        assertTrue(runCatching { client.transcribe(audio(), "audio/wav", options) }.exceptionOrNull() is ProviderAdmissionDenied)
      }
      assertEquals(2, sent)
      assertNull(calls.last().usage?.costUsd)
      assertTrue(calls.all { it.attempt.kind == ProviderAttemptKind.TRANSCRIPTION })
    }
  }

  @Test fun aRejectedLanguageDoesNotTurnIntoASecondPaidAttempt() = runBlocking {
    TinyHttpServer().use { server ->
      var sent = 0
      server.handle("/v1beta/interactions") { _, r ->
        sent++
        r.reply(400, """{"error":{"message":"Unsupported language code"}}""")
      }
      val options = TranscribeOptions(AiDefaults.GEMINI_STT, "zz", null, TranscriptionTiming.WORD)
      val failure = runCatching { GeminiProvider(server.localHttp(), "").transcribe(audio(), "audio/wav", options) }.exceptionOrNull()
      assertEquals(1, sent)
      assertEquals("language_unsupported", failure?.message)
    }
  }

  @Test fun preferredWordFallbackAndVocabularyFromDedicatedCatalog() {
    val json = Json.parseToJsonElement("""{"data":[
      {"id":"a/words","output_modalities":[{"type":"transcription","supported_parameters":{
        "timestamp_granularities":{"items":{"values":["word"]}}}}]},
      {"id":"cohere/transcribe-2","output_modalities":[{"type":"transcription","supported_parameters":{
        "timestamp_granularities":{"items":{"values":["word"]}},"keyterms":{"max_items":50}}}]}
    ]}""")
    val stt = ModelCatalog.openRouterTranscriptions(json, null)
    assertEquals("cohere/transcribe-2", stt.first().id)
    assertTrue(stt.first().vocabulary)
    assertFalse(stt.last().vocabulary)
  }

  @Test fun autoIsNeverSentAsALanguageAndSecondsAreNotTokens() = runBlocking {
    TinyHttpServer().use { server ->
      val sent = mutableListOf<String>()
      server.handle("/api/v1/audio/transcriptions") { request, r ->
        sent += request.body.decodeToString()
        r.reply(200, """{"text":"sì","usage":{"seconds":2.5,"cost":0}}""")
      }
      val client = OpenRouterProvider(server.localHttp(), "", "", "")
      val options = TranscribeOptions("openai/whisper-1", "auto", null)
      val result = client.transcribe(audio(), "audio/wav", options)
      assertNull(Json.parseToJsonElement(sent.single())["language"])
      assertEquals(2500L, result.durationMillis)
      assertEquals(0.0, result.usage?.costUsd)
      assertNull(result.detectedLanguage)
    }
  }

  @Test fun wordOnlyWithoutTheTextFieldUsesUtf8Offsets() {
    val body = Json.parseToJsonElement("""{"outputs":[{"type":"text","text":"È così","annotations":[
      {"type":"word_info","start_index":0,"end_index":2,"start_offset":"0s","end_offset":"0.2s"},
      {"type":"word_info","start_index":3,"end_index":8,"start_offset":"0.3s","end_offset":"0.7s"}]}]}""")
    val options = TranscribeOptions(AiDefaults.GEMINI_STT, "it", null, TranscriptionTiming.WORD)
    assertEquals(listOf("È", "così"), TranscriptionCodec.gemini(body, options, null).segments.single().words.map { it.text })
  }

  @Test fun factoryUsesAnExistingSttModelWhenTheOldDefaultIsAbsent() = runBlocking {
    TinyHttpServer().use { server ->
      R38Clients(folder.root, server.localHttp()).use { clients ->
        val model = ModelInfo("openai/whisper-1", "Whisper", ModelKind.STT)
        clients.catalogs.save(ProviderId.OPENROUTER, ModelCatalogue(emptyList(), listOf(model)))
        assertEquals(model.id, clients.ready(ProviderId.OPENROUTER, AiKeyBilling.Unknown, false).sttModel)
      }
    }
  }
}

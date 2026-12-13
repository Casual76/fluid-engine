package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import dev.antigravity.fluidengine.ai.net.get
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R38 · P-85 · `ProviderFactory.build(provider, settings)` permette al chiamante di restringere le impostazioni
 * della singola costruzione (es. `openRouterFallbacks = emptyList()` per lo spend coordinator) senza innescare un
 * falso `ProviderAdmissionDenied("selection_changed")`, continuando però a respingere:
 * - qualsiasi mutazione dello store avvenuta DOPO `build(...)`;
 * - qualsiasi tentativo di aggirare `freeOnly = true` dello store passando `freeOnly = false` a `build(...)`.
 */
class R38P85ProviderFactoryTest {
  @get:Rule val folder = TemporaryFolder()

  private val router = ProviderId.OPENROUTER
  private val audio get() = folder.newFile().apply { writeBytes(byteArrayOf(1, 2)) }
  private val paidModel = "google/gemini-3.6-flash"
  private val freeModel = "nvidia/nemotron-3.5-lightning:free"
  private val reserveA = "anthropic/claude-sonnet-5.5"
  private val reserveB = "openai/gpt-5.2"
  private val freeReserve = "google/gemma-4-26b-a4b-it:free"

  private val catalogue = ModelCatalogue(
    chat = listOf(
      ModelInfo(paidModel, paidModel, ModelKind.CHAT, supportsTools = true, free = false, pricePromptPerM = 0.2, priceCompletionPerM = 0.4),
      ModelInfo(freeModel, freeModel, ModelKind.CHAT, supportsTools = true, free = true),
      ModelInfo(reserveA, reserveA, ModelKind.CHAT, supportsTools = true, free = false, pricePromptPerM = 1.0, priceCompletionPerM = 2.0),
      ModelInfo(reserveB, reserveB, ModelKind.CHAT, supportsTools = true, free = false, pricePromptPerM = 1.0, priceCompletionPerM = 2.0),
      ModelInfo(freeReserve, freeReserve, ModelKind.CHAT, supportsTools = true, free = true),
    ),
    stt = listOf(
      ModelInfo(AiDefaults.OPENROUTER_STT, "Whisper", ModelKind.STT, free = false),
      ModelInfo("fish-audio/transcribe-2-pro:free", "Fish", ModelKind.STT, free = true),
    ),
    image = listOf(
      ModelInfo("vendor/photo", "Photo", ModelKind.IMAGE, free = false),
    ),
  )

  private fun TinyHttpServer.handleOpenRouterChat(bodies: MutableList<String>? = null) {
    handle("/api/v1/chat/completions") { req, res ->
      val body = req.body.decodeToString()
      bodies?.add(body)
      if ("\"stream\":true" in body) {
        res.begin(200)
        res.write("data: {\"choices\":[{\"delta\":{\"content\":\"ok\"}}]}\n\ndata: [DONE]\n\n")
      } else {
        res.reply(200, """{"choices":[{"message":{"content":"ok"}}]}""")
      }
    }
  }

  @Test
  fun buildWithEmptyOpenRouterFallbacksCompletesChatAndStream() = runBlocking {
    val bodies = mutableListOf<String>()
    TinyHttpServer().use { server ->
      server.handleOpenRouterChat(bodies)
      R38Clients(folder.newFolder(), server.localHttp()).use { c ->
        c.catalogs.save(router, catalogue)
        c.keys.set(router, "fixture")
        c.keys.markVerified(router, 1L)
        c.settings.setModelStyle(AiModelStyleChoice(freeOnly = false))
        c.settings.setChatModel(router, paidModel)
        c.settings.setOpenRouterFallbacks(listOf(reserveA))

        val narrowed = c.settings.current().copy(openRouterFallbacks = emptyList())
        val ready = c.factory.build(router, narrowed)!!
        val request = ChatRequest(paidModel, listOf(Message.User("ciao")))

        assertEquals("ok", ready.provider.complete(request).message.text)
        assertTrue(ready.provider.stream(request).toList().last() is ChatDelta.Finish)
        assertEquals(2, bodies.size)
        bodies.forEach { raw ->
          assertNull("nessuna riserva nel corpo: $raw", Json.parseToJsonElement(raw)["models"])
        }
      }
    }
  }

  @Test
  fun freeOnlyBuildWithEmptyOpenRouterFallbacksCompletesChatAndStream() = runBlocking {
    val bodies = mutableListOf<String>()
    TinyHttpServer().use { server ->
      server.handleOpenRouterChat(bodies)
      R38Clients(folder.newFolder(), server.localHttp()).use { c ->
        c.catalogs.save(router, catalogue)
        c.keys.set(router, "fixture")
        c.keys.markVerified(router, 1L)
        c.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
        c.settings.setChatModel(router, freeModel)
        c.settings.setOpenRouterFallbacks(listOf(freeReserve))

        val narrowed = c.settings.current().copy(openRouterFallbacks = emptyList())
        val ready = c.factory.build(router, narrowed)!!
        val request = ChatRequest(freeModel, listOf(Message.User("ciao")))

        assertEquals("ok", ready.provider.complete(request).message.text)
        assertTrue(ready.provider.stream(request).toList().last() is ChatDelta.Finish)
        assertEquals(2, bodies.size)
        bodies.forEach { raw ->
          assertNull("nessuna riserva nel corpo: $raw", Json.parseToJsonElement(raw)["models"])
        }
      }
    }
  }

  @Test
  fun storeMutationsAfterNarrowedBuildStillThrowSelectionChanged() = runBlocking {
    for (mutation in listOf("fallbacks_other", "fallbacks_empty", "data_policy", "routing", "free_only")) {
      TinyHttpServer().use { server ->
        val opens = AtomicInteger()
        server.handleOpenRouterChat()
        R38Clients(folder.newFolder(), server.localHttp { opens.incrementAndGet() }).use { c ->
          c.catalogs.save(router, catalogue)
          c.keys.set(router, "fixture")
          c.keys.markVerified(router, 1L)
          c.settings.setModelStyle(AiModelStyleChoice(freeOnly = false))
          c.settings.setChatModel(router, paidModel)
          c.settings.setOpenRouterFallbacks(listOf(reserveA))

          val narrowed = c.settings.current().copy(openRouterFallbacks = emptyList())
          val ready = c.factory.build(router, narrowed)!!
          val request = ChatRequest(paidModel, listOf(Message.User("prima")))

          // Prima della mutazione dello store il client ristretto funziona.
          assertEquals("ok", ready.provider.complete(request).message.text)
          assertEquals(1, opens.get())

          when (mutation) {
            "fallbacks_other" -> c.settings.setOpenRouterFallbacks(listOf(reserveB))
            "fallbacks_empty" -> c.settings.setOpenRouterFallbacks(emptyList())
            "data_policy" -> c.settings.setOpenRouterDataPolicy(OpenRouterDataPolicy.DENY)
            "routing" -> c.settings.setOpenRouterRouting(OpenRouterRouting.CHEAPEST)
            "free_only" -> c.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
          }

          val completeErr = runCatching { ready.provider.complete(request) }.exceptionOrNull()
          val streamErr = runCatching { ready.provider.stream(request).toList() }.exceptionOrNull()
          assertEquals(mutation, "selection_changed", (completeErr as? ProviderAdmissionDenied)?.reason)
          assertEquals(mutation, "selection_changed", (streamErr as? ProviderAdmissionDenied)?.reason)
          assertEquals(mutation, 1, opens.get())
        }
      }
    }
  }

  @Test
  fun sttOrderAndSttModelMutationsAfterBuildStillThrowSelectionChanged() = runBlocking {
    for (mutation in listOf("stt_order", "stt_model")) {
      TinyHttpServer().use { server ->
        val opens = AtomicInteger()
        server.handle("/openai/v1/audio/transcriptions") { _, res -> res.reply(200, """{"text":"ok"}""") }
        R38Clients(folder.newFolder(), server.localHttp { opens.incrementAndGet() }).use { c ->
          val ready = c.ready(ProviderId.GROQ, AiKeyBilling.Free, freeOnly = true)
          val options = TranscribeOptions(AiDefaults.GROQ_STT, "it", null)

          assertEquals("ok", ready.provider.transcribe(audio, "audio/wav", options).text)
          assertEquals(1, opens.get())

          when (mutation) {
            "stt_order" -> c.settings.setSttOrder(listOf(ProviderId.GEMINI, ProviderId.GROQ))
            "stt_model" -> c.settings.setSttModel(ProviderId.GROQ, "whisper-large-v3-turbo")
          }

          val err = runCatching { ready.provider.transcribe(audio, "audio/wav", options) }.exceptionOrNull()
          assertEquals(mutation, "selection_changed", (err as? ProviderAdmissionDenied)?.reason)
          assertEquals(mutation, 1, opens.get())
        }
      }
    }
  }

  @Test
  fun passingFreeOnlyFalseCannotBypassStoreFreeOnlyTrue() = runBlocking {
    TinyHttpServer().use { server ->
      val opens = AtomicInteger()
      server.handleOpenRouterChat()
      server.handle("/api/v1/audio/transcriptions") { _, res -> res.reply(200, """{"text":"ok"}""") }
      server.handle("/api/v1/chat/completions") { _, res -> res.reply(200, """{"choices":[{"message":{"content":"ok"}}]}""") }
      R38Clients(folder.newFolder(), server.localHttp { opens.incrementAndGet() }).use { c ->
        c.catalogs.save(router, catalogue)
        c.keys.set(router, "fixture")
        c.keys.markVerified(router, 1L)
        c.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))
        c.settings.setChatModel(router, paidModel)

        val bypassSettings = c.settings.current().copy(modelStyle = AiModelStyleChoice(freeOnly = false))
        val ready = c.factory.build(router, bypassSettings)!!
        val chatRequest = ChatRequest(paidModel, listOf(Message.User("bypass")))

        val chatErr = runCatching { ready.provider.complete(chatRequest) }.exceptionOrNull()
        val streamErr = runCatching { ready.provider.stream(chatRequest).toList() }.exceptionOrNull()
        val sttErr = runCatching {
          ready.provider.transcribe(audio, "audio/wav", TranscribeOptions(AiDefaults.OPENROUTER_STT, "it", null))
        }.exceptionOrNull()
        val imgErr = runCatching {
          (ready.provider as ImageEditProvider).editImage(
            ImageEditRequest("vendor/photo", byteArrayOf(1), "image/png", "blu"),
          )
        }.exceptionOrNull()

        assertEquals("selection_changed", (chatErr as? ProviderAdmissionDenied)?.reason)
        assertEquals("selection_changed", (streamErr as? ProviderAdmissionDenied)?.reason)
        assertEquals("selection_changed", (sttErr as? ProviderAdmissionDenied)?.reason)
        assertEquals("selection_changed", (imgErr as? ProviderAdmissionDenied)?.reason)
        assertEquals(0, opens.get())
      }
    }
  }

  @Test
  fun permissiveOpenRouterDataPolicyCannotBypassStoreDeny() = runBlocking {
    TinyHttpServer().use { server ->
      val opens = AtomicInteger()
      server.handleOpenRouterChat()
      server.handle("/api/v1/audio/transcriptions") { _, res -> res.reply(200, """{"text":"ok"}""") }
      R38Clients(folder.newFolder(), server.localHttp { opens.incrementAndGet() }).use { c ->
        c.catalogs.save(router, catalogue)
        c.keys.set(router, "fixture")
        c.keys.markVerified(router, 1L)
        c.settings.setModelStyle(AiModelStyleChoice(freeOnly = false))
        c.settings.setChatModel(router, paidModel)
        // Simula sia TOCTOU (letto ACCOUNT prima del cambio store a DENY) sia override permissivo esplicito.
        val staleAccount = c.settings.current()
        assertEquals(OpenRouterDataPolicy.ACCOUNT, staleAccount.openRouterDataPolicy)
        c.settings.setOpenRouterDataPolicy(OpenRouterDataPolicy.DENY)

        val ready = c.factory.build(router, staleAccount)!!
        val chatRequest = ChatRequest(paidModel, listOf(Message.User("privacy")))

        val chatErr = runCatching { ready.provider.complete(chatRequest) }.exceptionOrNull()
        val streamErr = runCatching { ready.provider.stream(chatRequest).toList() }.exceptionOrNull()
        val sttErr = runCatching {
          ready.provider.transcribe(audio, "audio/wav", TranscribeOptions(AiDefaults.OPENROUTER_STT, "it", null))
        }.exceptionOrNull()
        val imgErr = runCatching {
          (ready.provider as ImageEditProvider).editImage(
            ImageEditRequest("vendor/photo", byteArrayOf(1), "image/png", "blu"),
          )
        }.exceptionOrNull()

        assertEquals("selection_changed", (chatErr as? ProviderAdmissionDenied)?.reason)
        assertEquals("selection_changed", (streamErr as? ProviderAdmissionDenied)?.reason)
        assertEquals("selection_changed", (sttErr as? ProviderAdmissionDenied)?.reason)
        assertEquals("selection_changed", (imgErr as? ProviderAdmissionDenied)?.reason)
        assertEquals(0, opens.get())
      }
    }
  }

  @Test
  fun expandedOrReorderedOpenRouterFallbacksAreRejected() = runBlocking {
    val cases = listOf(
      Triple("expand_from_empty", emptyList<String>(), listOf(reserveA)),
      Triple("unapproved_reserve", listOf(reserveA), listOf(reserveB)),
      Triple("extra_reserve", listOf(reserveA), listOf(reserveA, reserveB)),
      Triple("reordered_reserves", listOf(reserveA, reserveB), listOf(reserveB, reserveA)),
    )
    for ((name, stored, passed) in cases) {
      TinyHttpServer().use { server ->
        val opens = AtomicInteger()
        server.handleOpenRouterChat()
        R38Clients(folder.newFolder(), server.localHttp { opens.incrementAndGet() }).use { c ->
          c.catalogs.save(router, catalogue)
          c.keys.set(router, "fixture")
          c.keys.markVerified(router, 1L)
          c.settings.setModelStyle(AiModelStyleChoice(freeOnly = false))
          c.settings.setChatModel(router, paidModel)
          c.settings.setOpenRouterFallbacks(stored)

          val overridden = c.settings.current().copy(openRouterFallbacks = passed)
          val ready = c.factory.build(router, overridden)!!
          val request = ChatRequest(paidModel, listOf(Message.User(name)))

          val chatErr = runCatching { ready.provider.complete(request) }.exceptionOrNull()
          val streamErr = runCatching { ready.provider.stream(request).toList() }.exceptionOrNull()
          assertEquals(name, "selection_changed", (chatErr as? ProviderAdmissionDenied)?.reason)
          assertEquals(name, "selection_changed", (streamErr as? ProviderAdmissionDenied)?.reason)
          assertEquals(name, 0, opens.get())
        }
      }
    }
  }

  @Test
  fun mismatchedOpenRouterRoutingBeforeBuildIsRejected() = runBlocking {
    for ((stored, passed) in listOf(
      OpenRouterRouting.CHEAPEST to OpenRouterRouting.RELIABLE,
      OpenRouterRouting.RELIABLE to OpenRouterRouting.CHEAPEST,
    )) {
      TinyHttpServer().use { server ->
        val opens = AtomicInteger()
        server.handleOpenRouterChat()
        R38Clients(folder.newFolder(), server.localHttp { opens.incrementAndGet() }).use { c ->
          c.catalogs.save(router, catalogue)
          c.keys.set(router, "fixture")
          c.keys.markVerified(router, 1L)
          c.settings.setModelStyle(AiModelStyleChoice(freeOnly = false))
          c.settings.setChatModel(router, paidModel)
          c.settings.setOpenRouterRouting(stored)

          val mismatched = c.settings.current().copy(openRouterRouting = passed)
          val ready = c.factory.build(router, mismatched)!!
          val request = ChatRequest(paidModel, listOf(Message.User("routing")))

          val chatErr = runCatching { ready.provider.complete(request) }.exceptionOrNull()
          val streamErr = runCatching { ready.provider.stream(request).toList() }.exceptionOrNull()
          assertEquals("$stored->$passed", "selection_changed", (chatErr as? ProviderAdmissionDenied)?.reason)
          assertEquals("$stored->$passed", "selection_changed", (streamErr as? ProviderAdmissionDenied)?.reason)
          assertEquals("$stored->$passed", 0, opens.get())
        }
      }
    }
  }

  @Test
  fun staleSttOrderOrSttModelBeforeBuildIsRejected() = runBlocking {
    for (mutation in listOf("stt_order", "stt_model")) {
      TinyHttpServer().use { server ->
        val opens = AtomicInteger()
        server.handle("/openai/v1/audio/transcriptions") { _, res -> res.reply(200, """{"text":"ok"}""") }
        R38Clients(folder.newFolder(), server.localHttp { opens.incrementAndGet() }).use { c ->
          c.keys.set(ProviderId.GROQ, "fixture")
          c.keys.markVerified(ProviderId.GROQ, 1L)
          check(c.keys.setBilling(ProviderId.GROQ, AiKeyBilling.Free, c.keys.fingerprint(ProviderId.GROQ)!!))
          c.settings.setModelStyle(AiModelStyleChoice(freeOnly = true))

          val staleBeforeBuild = c.settings.current()
          when (mutation) {
            "stt_order" -> c.settings.setSttOrder(listOf(ProviderId.GEMINI, ProviderId.GROQ))
            "stt_model" -> c.settings.setSttModel(ProviderId.GROQ, "whisper-large-v3-turbo")
          }

          val ready = c.factory.build(ProviderId.GROQ, staleBeforeBuild)!!
          val err = runCatching {
            ready.provider.transcribe(audio, "audio/wav", TranscribeOptions(AiDefaults.GROQ_STT, "it", null))
          }.exceptionOrNull()
          assertEquals(mutation, "selection_changed", (err as? ProviderAdmissionDenied)?.reason)
          assertEquals(mutation, 0, opens.get())
        }
      }
    }
  }

  @Test
  fun orderedSubsequenceOfOpenRouterFallbacksCompletesAndStillDetectsStoreChanges() = runBlocking {
    val bodies = mutableListOf<String>()
    TinyHttpServer().use { server ->
      val opens = AtomicInteger()
      server.handleOpenRouterChat(bodies)
      R38Clients(folder.newFolder(), server.localHttp { opens.incrementAndGet() }).use { c ->
        c.catalogs.save(router, catalogue)
        c.keys.set(router, "fixture")
        c.keys.markVerified(router, 1L)
        c.settings.setModelStyle(AiModelStyleChoice(freeOnly = false))
        c.settings.setChatModel(router, paidModel)
        c.settings.setOpenRouterFallbacks(listOf(reserveA, reserveB))

        val narrowed = c.settings.current().copy(openRouterFallbacks = listOf(reserveB))
        val ready = c.factory.build(router, narrowed)!!
        val request = ChatRequest(paidModel, listOf(Message.User("subseq")))

        assertEquals("ok", ready.provider.complete(request).message.text)
        assertTrue(ready.provider.stream(request).toList().last() is ChatDelta.Finish)
        assertEquals(2, opens.get())
        assertEquals(2, bodies.size)
        bodies.forEach { raw ->
          val sentModels = Json.parseToJsonElement(raw)["models"].toString()
          assertTrue("attesi solo primario e reserveB: $sentModels", paidModel in sentModels && reserveB in sentModels)
          assertTrue("reserveA non deve partire: $sentModels", reserveA !in sentModels)
        }

        // Anche se lo store si aggiorna esattamente a [reserveB], lo store è mutato dopo build() -> selection_changed.
        c.settings.setOpenRouterFallbacks(listOf(reserveB))
        val afterErr = runCatching { ready.provider.complete(request) }.exceptionOrNull()
        assertEquals("selection_changed", (afterErr as? ProviderAdmissionDenied)?.reason)
        assertEquals(2, opens.get())
      }
    }
  }
}

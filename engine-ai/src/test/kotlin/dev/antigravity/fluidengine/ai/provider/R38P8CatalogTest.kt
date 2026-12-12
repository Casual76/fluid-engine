package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.*
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class R38P8CatalogTest {
  @get:Rule val folder = TemporaryFolder()
  private val router = ProviderId.OPENROUTER
  private val chat = """{"data":[{"id":"chat","architecture":{"output_modalities":["text"]},"supported_parameters":["tools"]}]}"""
  private val path = "/api/v1/audio/transcriptions/models"

  @Test fun noVectorOrUnsupportedReferenceCanReachTransport() = runBlocking {
    TinyHttpServer().use { s ->
      val entries = listOf("recraft/recraft-v4-vector" to """{"input_references":{"max":1}}""",
        "vendor/svg" to """{"input_references":{"max":1},"output_format":{"values":["svg"]}}""",
        "vendor/two" to """{"input_references":{"min":2,"max":5}}""",
        "vendor/no-reference" to """{"output_format":{"values":["png"]}}""")
      val data = entries.joinToString { (id, params) -> """{"id":"$id","architecture":{"input_modalities":["image"],
        "output_modalities":["image"]},"supported_parameters":$params}""" }
      val opens = AtomicInteger()
      val catalogue = ModelCatalog.openRouter(Json.parseToJsonElement("""{"data":[$data]}"""))
      R38Clients(folder.root, s.localHttp { opens.incrementAndGet() }).use { c ->
        c.catalogs.save(router, catalogue)
        val client = c.ready(router, AiKeyBilling.Unknown, false).provider as ImageEditProvider
        for ((id, _) in entries) {
          val failure = runCatching { client.editImage(ImageEditRequest(id, byteArrayOf(1), "image/png", "blu")) }.exceptionOrNull()
          assertEquals("image_no_model", (failure as? ProviderAdmissionDenied)?.reason)
        }
        assertTrue(catalogue.image.isEmpty())
        assertEquals(0, opens.get())
      }
    }
  }

  @Test fun webpOnlyWithOneReferenceRequestsWebp() = runBlocking {
    TinyHttpServer().use { s ->
      val catalogue = ModelCatalog.openRouter(Json.parseToJsonElement("""{"data":[{"id":"vendor/photo",
        "architecture":{"input_modalities":["image"],"output_modalities":["image"]},"supported_parameters":{
        "input_references":{"min":0,"max":2},"output_format":{"values":["webp"]}}}]}"""))
      var sent = ""
      // WebP statico di prova del repo, engine-viewer/src/test/resources/viewer/ferma.webp.
      val webp = "UklGRjAAAABXRUJQVlA4TCMAAAAvP8ALAA/wlP93/z/lf/7jAWraNmDCn3QBzDei/xMge3jPHwA="
      s.handle("/api/v1/images") { req, r ->
        sent = req.body.decodeToString()
        r.reply(200, """{"data":[{"media_type":"image/webp","b64_json":"$webp"}]}""")
      }
      R38Clients(folder.root, s.localHttp()).use { c ->
        c.catalogs.save(router, ModelCatalogStore.decode(ModelCatalogStore.encode(catalogue))!!)
        val client = c.ready(router, AiKeyBilling.Unknown, false).provider as ImageEditProvider
        val bytes = java.util.Base64.getDecoder().decode(webp)
        val result = client.editImage(ImageEditRequest("vendor/photo", bytes, "image/webp", "blu"))
        assertEquals("webp", Json.parseToJsonElement(sent)["output_format"].string())
        assertArrayEquals(bytes, result.bytes)
      }
    }
  }

  @Test fun aFakePngNeverCountsAsSuccess() = runBlocking {
    TinyHttpServer().use { s ->
      s.handle("/api/v1/chat/completions") { _, r ->
        r.reply(200, """{"choices":[{"message":{"images":[{"image_url":{"url":"data:image/png;base64,PHN2Zy8+"}}]}}]}""")
      }
      val client = OpenRouterProvider(s.localHttp(), "", "", "")
      val result = runCatching { client.editImage(ImageEditRequest("x", byteArrayOf(1), "image/png", "blu")) }
      assertTrue(result.isFailure)
    }
  }

  @Test fun partialCatalogDoesNotDiscardChatAndHonoursDelay() = runBlocking {
    TinyHttpServer().use { s ->
      s.handle("/api/v1/models") { _, r -> r.reply(200, chat) }
      val count = AtomicInteger()
      s.handle(path) { _, r -> count.incrementAndGet(); r.reply(429, "{}", mapOf("Retry-After" to "70")) }
      val client = OpenRouterProvider(s.localHttp(), "", "", "")
      repeat(2) { assertEquals("chat", client.listModels().chat.single().id) }
      assertEquals(1, count.get())
      s.handle(path) { _, r -> r.reply(401, "{}") }
      assertTrue(runCatching { OpenRouterProvider(s.localHttp(), "", "", "").listModels() }.exceptionOrNull() is AiError.Unauthorized)
    }
  }

  @Test fun preservesCachedSttOn503WithoutAuthorizingOldPrices() = runBlocking {
    TinyHttpServer().use { s ->
      s.handle("/api/v1/models") { _, r -> r.reply(200, chat) }
      s.handle(path) { _, r -> r.reply(503, "{}") }
      R38Clients(folder.root, s.localHttp()).use { c ->
        c.ready(router, AiKeyBilling.Unknown)
        val previous = ModelInfo("x", "x", ModelKind.STT, free = true, pricing = mapOf("audio" to 0.0))
        c.catalogs.save(router, ModelCatalogue(emptyList(), listOf(previous)))
        val verifier = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs)
        val refreshed = verifier.refreshIfStale(router, true)!!
        assertEquals("chat", refreshed.chat.single().id)
        assertEquals("x", refreshed.stt.single().id)
        assertFalse(refreshed.stt.single().free)
        assertTrue(refreshed.stt.single().pricing.isEmpty())
        assertEquals(refreshed, ModelCatalogStore.decode(Json.parseToJsonElement(java.io.File(folder.root, "models-openrouter.json").readText())))
        assertTrue(c.factory.ordered(ProviderFactory.Kind.STT).isEmpty())
      }
    }
  }

  @Test fun voiceOnlyCatalogAndMissingPaidChoice() = runBlocking {
    TinyHttpServer().use { s ->
      R38Clients(folder.root, s.localHttp()).use { c ->
        val id = ProviderId.MISTRAL
        val small = "voxtral-small-transcribe-3"
        c.catalogs.save(id, ModelCatalog.mistral(Json.parseToJsonElement("""{"data":[{"id":"$small"}]}""")))
        assertEquals(small, c.ready(id, AiKeyBilling.Unknown, false).sttModel)
        c.settings.setSttModel(id, "retired")
        assertNull(c.factory.build(id, c.settings.current())!!.sttModel)
        val image = ModelInfo("pic", "pic", ModelKind.IMAGE)
        c.catalogs.save(router, ModelCatalogue(emptyList(), emptyList(), listOf(image)))
        assertNull(c.ready(router, AiKeyBilling.Unknown, false).sttModel)
        assertTrue(c.factory.ordered(ProviderFactory.Kind.CHAT).isEmpty())
      }
    }
  }

  @Test fun retryDateSurvivesRebuildingClientAndEmptyResponseClearsOldRows() = runBlocking {
    TinyHttpServer().use { s ->
      val calls = AtomicInteger()
      var now = 100000L
      s.handle("/api/v1/models") { _, r -> r.reply(200, chat) }
      s.handle(path) { _, r ->
        if (calls.incrementAndGet() == 1) r.reply(429, "{}", mapOf("Retry-After" to "70"))
        else r.reply(200, """{"data":[]}""")
      }
      val http = s.localHttp()
      R38Clients(folder.root, http).use { c ->
        c.ready(router, AiKeyBilling.Unknown)
        c.catalogs.save(router, ModelCatalogue(emptyList(), listOf(ModelInfo("x", "x", ModelKind.STT, free = true))))
        val clients = ProviderFactory(http, c.keys, c.settings, "", "", c.catalogs, clock = { now })
        val verifier = AiKeyVerifier(c.keys, c.settings, clients, c.catalogs) { now }
        val first = verifier.refreshIfStale(router, true)!!
        assertEquals(170000L, first.sttRetryAtMillis)
        assertFalse(first.stt.single().free)
        assertEquals(first, ModelCatalogStore.decode(Json.parseToJsonElement(java.io.File(folder.root, "models-openrouter.json").readText())))
        now += 69000
        assertEquals(first.stt, verifier.refreshIfStale(router, true)?.stt)
        assertEquals(1, calls.get())
        now += 1000
        val second = verifier.refreshIfStale(router)!!
        assertNull(second.sttRetryAtMillis)
        assertTrue(second.stt.isEmpty())
        assertEquals(2, calls.get())
      }
    }
  }

  @Test fun unauthorizedAccessoryInvalidatesOnlyItsOwnVerification() = runBlocking {
    TinyHttpServer().use { s ->
      s.handle("/api/v1/models") { _, r -> r.reply(200, chat) }
      s.handle(path) { _, r -> r.reply(401, "{}") }
      R38Clients(folder.root, s.localHttp()).use { c ->
        c.ready(router, AiKeyBilling.Unknown)
        val verifier = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs)
        assertTrue(runCatching { verifier.refreshIfStale(router, true) }.exceptionOrNull() is AiError.Unauthorized)
        assertFalse(c.keys.currentStates().getValue(router).verified)
      }
    }
  }
}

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

class R38P33ImageModelsTest {
  // PNG del corpus engine-map e JPEG 2×2 generato con ImageIO. I servizi sono simulati.
  private val png = "iVBORw0KGgoAAAANSUhEUgAAABQAAAAUCAYAAACNiR0NAAAAIklEQVR42mP8z8Dwn4GKgImBymDUwFEDRw0cNXDUwKFiIAAcBAImkLiHJgAAAABJRU5ErkJggg=="
  private val jpeg = "/9j/4AAQSkZJRgABAgAAAQABAAD/2wBDAAgGBgcGBQgHBwcJCQgKDBQNDAsLDBkSEw8UHRofHh0aHBwgJC4nICIsIxwcKDcpLDAxNDQ0Hyc5PTgyPC4zNDL/2wBDAQkJCQwLDBgNDRgyIRwhMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjL/wAARCAACAAIDASIAAhEBAxEB/8QAHwAAAQUBAQEBAQEAAAAAAAAAAAECAwQFBgcICQoL/8QAtRAAAgEDAwIEAwUFBAQAAAF9AQIDAAQRBRIhMUEGE1FhByJxFDKBkaEII0KxwRVS0fAkM2JyggkKFhcYGRolJicoKSo0NTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqDhIWGh4iJipKTlJWWl5iZmqKjpKWmp6ipqrKztLW2t7i5usLDxMXGx8jJytLT1NXW19jZ2uHi4+Tl5ufo6erx8vP09fb3+Pn6/8QAHwEAAwEBAQEBAQEBAQAAAAAAAAECAwQFBgcICQoL/8QAtREAAgECBAQDBAcFBAQAAQJ3AAECAxEEBSExBhJBUQdhcRMiMoEIFEKRobHBCSMzUvAVYnLRChYkNOEl8RcYGRomJygpKjU2Nzg5OkNERUZHSElKU1RVVldYWVpjZGVmZ2hpanN0dXZ3eHl6goOEhYaHiImKkpOUlZaXmJmaoqOkpaanqKmqsrO0tba3uLm6wsPExcbHyMnK0tPU1dbX2Nna4uPk5ebn6Onq8vP09fb3+Pn6/9oADAMBAAIRAxEAPwD5/ooooA//2Q=="
  @get:Rule val folder = TemporaryFolder()
  private val banana = "gemini-nano-banana-3"
  private val gemini = ModelCatalog.gemini(Json.parseToJsonElement(
    """[{"name":"models/$banana","supportedGenerationMethods":["generateContent"]},
      {"name":"models/gemini-3.1-flash-image","supportedGenerationMethods":["generateContent"]},
      {"name":"models/gemini-nano-banana-2.1","supportedGenerationMethods":["generateContent"]},
      {"name":"models/gemini-3.1-flash-lite-image","supportedGenerationMethods":["generateContent"]},
      {"name":"models/gemini-3-pro-image","supportedGenerationMethods":["generateContent"]},
      {"name":"models/gemini-2.5-flash-image","supportedGenerationMethods":["generateContent"]},
      {"name":"models/gemini-3.5-transcribe"},{"name":"models/gemini-3.5-transcribe-live"}]"""))

  @Test fun noImageInChatAndNoLiveTranscription() {
    assertTrue(gemini.chat.isEmpty())
    assertEquals(listOf("gemini-3.5-transcribe"), gemini.stt.map { it.id })
    assertEquals(6, gemini.image.size)
    assertTrue(gemini.image.all { it.kind == ModelKind.IMAGE && !it.free })
    assertEquals(gemini, ModelCatalogStore.decode(ModelCatalogStore.encode(gemini)))
  }

  @Test fun pricesAndInputModalities() {
    // Sintesi del 9/12. Si includono modelli senza ingresso immagine, prezzi mancanti e variabili.
    val entries = (1..78).joinToString(",") { i ->
      val input = if (i == 1) """["text"]""" else """["text","image"]"""
      val price = if (i == 2) "-1" else "0"
      val id = when (i) { 1 -> "recraft/recraft-v2"; 2 -> "openrouter/auto"; else -> "test/$i" }
      """{"id":"$id","architecture":{"input_modalities":$input,"output_modalities":["image"]},"supported_parameters":{"input_references":{"max":1},"output_format":{"values":["png"]}},
        "pricing":{"prompt":"0","completion":"0","image_output":"$price"}}"""
    }
    val catalogue = ModelCatalog.openRouter(Json.parseToJsonElement("""{"data":[$entries]}"""))
    val images = ModelCatalogStore.encode(catalogue)["image"].asArray()
    assertEquals(77, images.size)
    assertTrue(images.none { it["free"].string() == "true" || it["id"].string() == "recraft/recraft-v2" })
    assertEquals(catalogue, ModelCatalogStore.decode(ModelCatalogStore.encode(catalogue)))
  }

  // File fittizi brevissimi. Qui si prova il trasporto, la ricomposizione resta all'ospite.
  private fun request(model: String) = ImageEditRequest(model, byteArrayOf(1, 2), "image/jpeg", "Cielo blu",
    mask = byteArrayOf(3), size = "1K")

  @Test fun admissionAndNativeMask() = runBlocking {
    TinyHttpServer().use { server ->
      val sent = mutableListOf<String>()
      val client = GeminiProvider(server.localHttp(), "")
      for (model in listOf(banana, "gemini-3.1-flash-image")) {
        server.handle("/v1beta/models/$model:generateContent") { req, r ->
          sent += req.body.decodeToString()
          r.reply(200, """{"modelVersion":"served","candidates":[{"content":{"parts":[{"thought":true,"text":"hidden"},
            {"text":"Fatto"},{"inlineData":{"mimeType":"image/png","data":"$png"}}]}}],
            "usageMetadata":{"promptTokenCount":4,"candidatesTokenCount":2}}""")
        }
        val denied = runCatching {
          withContext(ProviderExecutionContext("job", "edit", R38Calls(0))) { client.editImage(request(model)) }
        }
        assertTrue(denied.exceptionOrNull() is ProviderAdmissionDenied)
        val calls = R38Calls()
        val result = withContext(ProviderExecutionContext("job", "edit", calls)) { client.editImage(request(model)) }
        assertArrayEquals(java.util.Base64.getDecoder().decode(png), result.bytes)
        assertEquals("image/png", result.mime)
        assertEquals("Fatto", result.text)
        assertEquals("served", result.servedModel)
        assertEquals(6, calls.settlements.single().usage?.totalTokens)
        val attempt = calls.attempts.single()
        assertEquals(ProviderAttemptKind.IMAGE_EDIT, attempt.kind)
        assertEquals(if (model == banana) 3L else 2L, attempt.binaryInputBytes)
        assertEquals(sent.last().toByteArray().size, attempt.payloadBytes)
      }
      assertEquals(2, sent.size)
      assertTrue("BASE_IMAGE" in sent.first() && "MASK" in sent.first())
      assertFalse("MASK" in sent.last() || "Aw==" in sent.last())
    }
  }

  @Test fun openRouterChatImageAndNoFallback() = runBlocking {
    TinyHttpServer().use { server ->
      var sent = ""
      server.handle("/api/v1/chat/completions") { req, r ->
        sent = req.body.decodeToString()
        r.reply(200, """{"model":"served","choices":[{"message":{"content":"OK","images":[
          {"type":"image_url","image_url":{"url":"data:image/jpeg;base64,$jpeg"}}]}}],"usage":{"cost":0.14}}""")
      }
      val client = OpenRouterProvider(server.localHttp(), "", "", "", fallbackModels = listOf("paid"),
        dataPolicy = OpenRouterDataPolicy.DENY)
      val result = client.editImage(request("google/gemini-3-pro-image"))
      assertEquals("image/jpeg", result.mime)
      assertArrayEquals(java.util.Base64.getDecoder().decode(jpeg), result.bytes)
      assertEquals("OK", result.text)
      assertEquals("served", result.servedModel)
      assertEquals(0.14, result.usage?.costUsd)
      assertTrue("data_collection" in sent && "modalities" in sent)
      assertFalse("paid" in sent || "Aw==" in sent)
    }
  }

  @Test fun guardEvenOnTheEffectiveModel() = runBlocking {
    TinyHttpServer().use { server ->
      var sent = 0
      server.handle("/api/v1/chat/completions") { _, r -> sent++; r.reply(500, "{}") }
      server.handle("/v1beta/models/$banana:generateContent") { _, r -> sent++; r.reply(500, "{}") }
      R38Clients(folder.root, server.localHttp()).use { clients ->
        clients.catalogs.save(ProviderId.GEMINI, gemini)
        for (id in listOf(ProviderId.GEMINI, ProviderId.OPENROUTER)) {
          val ready = clients.ready(id, AiKeyBilling.Billing)
          val provider = ready.provider as ImageEditProvider
          assertTrue(runCatching { provider.editImage(request(banana)) }.exceptionOrNull() is ProviderAdmissionDenied)
        }
        val ready = clients.ready(ProviderId.GEMINI, AiKeyBilling.Free, false)
        assertTrue(ready.catalogue!!.image.isEmpty())
        val failure = runCatching { (ready.provider as ImageEditProvider).editImage(request(banana)) }.exceptionOrNull()
        assertEquals("image_no_model", (failure as ProviderAdmissionDenied).reason)
        assertEquals(0, sent)
      }
    }
  }

  @Test fun textOnlyBlockedAndQuota() = runBlocking {
    TinyHttpServer().use { server ->
      val client = OpenRouterProvider(server.localHttp(), "", "", "")
      val responses = listOf(
        200 to """{"choices":[{"message":{"content":"solo testo"}}]}""",
        200 to """{"choices":[{"finish_reason":"content_filter","message":{"content":"privato"}}]}""",
        403 to """{"error":{"message":"moderation: privato"}}""",
        429 to """{"error":{"message":"limit"}}""",
      )
      val errors = responses.map { (code, body) ->
        server.handle("/api/v1/chat/completions") { _, r -> r.reply(code, body, mapOf("Retry-After" to "42")) }
        runCatching { client.editImage(request("image")) }.exceptionOrNull() as AiError
      }
      assertEquals("image_no_result", errors.first().message)
      errors.subList(1, 3).forEach {
        assertEquals("image_refused", it.message)
        assertNull(it.providerMessage)
      }
      assertEquals(42.0, (errors.last() as AiError.RateLimited).retryAfterSec)
    }
  }

  @Test fun allPricesRequiredIncludingUnknownAdditionsAndVariableAmounts() {
    val zero = """"prompt":"0","completion":0,"image":0,"image_output":0,"image_token":0,"web_search":0,"request":0"""
    fun priced(pricing: String, id: String = "test/model:free"): ModelCatalogue {
      val entry = """{"id":"$id","pricing":{$pricing},"supported_parameters":{"input_references":{"max":1},"output_format":{"values":["png"]}},"architecture":{"input_modalities":["image"],"output_modalities":["image"]}}"""
      return ModelCatalog.openRouter(Json.parseToJsonElement("""{"data":[$entry]}"""))
    }
    assertTrue(AiFreeOnly.isFreeImage("test/model:free", priced(zero)))
    assertFalse(priced(zero, "openrouter/auto").image.single().free)
    assertFalse(priced(zero.substringBeforeLast(',')).image.single().free)
    for (extra in listOf("-1", "0.001", "null", "\"?\"")) assertFalse(priced("""$zero,"new":$extra""").image.single().free)
  }

  @Test fun imageOnlyUsesTheImageEndpointOnce() = runBlocking {
    TinyHttpServer().use { server ->
      var count = 0
      var payload = ""
      server.handle("/api/v1/images") { req, r ->
        count++
        payload = req.body.decodeToString()
        // OpenRouter, esempio pubblicato dell'11/9, ridotto. I byte sono sintetici.
        r.reply(200, """{"data":[{"b64_json":"$jpeg","media_type":"image/jpeg"}],
          "usage":{"prompt_tokens":16,"completion_tokens":4096,"total_tokens":4112,"cost":0.014}}""")
      }
      R38Clients(folder.root, server.localHttp()).use { clients ->
        val id = ProviderId.OPENROUTER
        val info = ModelInfo("image", "Image", ModelKind.IMAGE, imageOnly = true, imageOutputFormat = "jpeg")
        clients.catalogs.save(id, ModelCatalogue(emptyList(), emptyList(), listOf(info)))
        val provider = clients.ready(id, AiKeyBilling.Unknown, false).provider as ImageEditProvider
        val result = provider.editImage(request(info.id))
        assertEquals(1, count)
        assertTrue("input_references" in payload && "Aw==" !in payload)
        assertEquals(0.014, result.usage?.costUsd)
        assertEquals(4112, result.usage?.totalTokens)
        assertEquals("image/jpeg", result.mime)
        assertNull(result.servedModel)
      }
    }
  }

  @Test fun noRemoteDownloadAndNoCostLostOnEmptyResult() = runBlocking {
    TinyHttpServer().use { server ->
      server.handle("/api/v1/chat/completions") { _, r ->
        r.reply(200, """{"choices":[{"message":{"images":[{"image_url":{"url":"https://example.invalid"}}]}}],"usage":{"cost":0.17}}""")
      }
      val calls = R38Calls()
      val provider = OpenRouterProvider(server.localHttp(), "", "", "")
      val result = runCatching {
        withContext(ProviderExecutionContext("job", "edit", calls)) { provider.editImage(request("image")) }
      }
      assertEquals("image_no_result", result.exceptionOrNull()?.message)
      assertEquals(ProviderAttemptOutcome.FAILED, calls.settlements.single().outcome)
      assertEquals(0.17, calls.settlements.single().usage?.costUsd)
    }
  }

  @Test fun inBandModerationIsPrivate() = runBlocking {
    TinyHttpServer().use { server ->
      server.handle("/api/v1/chat/completions") { _, r ->
        r.reply(200, """{"error":{"code":403,"message":"moderation: dettaglio privato","metadata":{"reasons":["x"]}}}""")
      }
      val client = OpenRouterProvider(server.localHttp(), "", "", "")
      val failure = runCatching { client.editImage(request("image")) }.exceptionOrNull() as AiError
      assertEquals("image_refused", failure.message)
      assertNull(failure.providerMessage)
    }
  }
}

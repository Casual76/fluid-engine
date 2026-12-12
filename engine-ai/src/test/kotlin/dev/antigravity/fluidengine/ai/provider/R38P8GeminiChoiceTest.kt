package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Cataloghi e preferenze scritti da G1 a6e959b1 su modelli sintetici. */
class R38P8GeminiChoiceTest {
  @get:Rule val folder = TemporaryFolder()
  private val id = ProviderId.GEMINI
  private val image = "gemini-nano-banana-3"
  private val speech = "gemini-3.5-transcribe"
  private val answer = """{"candidates":[{"content":{"parts":[{"text":"ok"}]}}]}"""
  private fun request(model: String) = ChatRequest(model, listOf(Message.User("ciao")))

  @Test fun pro() = migrate("pro", false)
  @Test fun flash() = migrate("flash", false)
  @Test fun noChat() = migrate(null, false)
  @Test fun proAfterDelay() = migrate("pro", true)
  @Test fun flashAfterDelay() = migrate("flash", true)
  @Test fun noChatAfterDelay() = migrate(null, true)

  private fun migrate(family: String?, wait: Boolean) = runBlocking {
    val directory = folder.newFolder()
    fun fixture(name: String, target: String) {
      javaClass.getResourceAsStream("/r38-p8/$name")!!.use { File(directory, target).writeBytes(it.readBytes()) }
    }
    fixture("tiers.preferences_pb", "settings.preferences_pb")
    val filename = "models-gemini.json"
    fixture(if (family == null) filename else "gemini-$family.json", filename)
    val chat = family?.let { "gemini-2.5-$it" }
    val models = listOfNotNull(speech, image, chat).joinToString(",") {
      """{"name":"models/$it","supportedGenerationMethods":["generateContent"]}"""
    }
    var now = 1_000_000_000L
    val gets = AtomicInteger()
    val bad = AtomicInteger()
    val good = AtomicInteger()
    TinyHttpServer().use { server ->
      server.handle("/v1beta/models") { _, r ->
        if (gets.incrementAndGet() == 1 && wait) r.reply(503, "{}", mapOf("Retry-After" to "120"))
        else r.reply(200, """{"models":[$models]}""")
      }
      for (model in listOfNotNull(image, chat)) {
        server.handle("/v1beta/models/$model:generateContent") { _, r -> good.incrementAndGet(); r.reply(200, answer) }
        server.handle("/v1beta/models/$model:streamGenerateContent") { _, r ->
          good.incrementAndGet()
          r.begin(200, mapOf("Content-Type" to "text/event-stream"))
          r.write("data: $answer\n\n")
        }
      }
      val http = server.localHttp { if (image in it.path) bad.incrementAndGet() }
      R38Clients(directory, http).use { c ->
        c.ready(id, AiKeyBilling.Billing, false)
        val old = c.settings.current()
        assertEquals(listOf(image, image, image), listOf(old.chatModels[id], old.classifierModels[id], old.deepModels[id]))
        val verifier = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs) { now }
        suspend fun inspect(reconciled: Boolean, recovered: Boolean) {
          val copy = folder.newFolder()
          File(directory, filename).copyTo(File(copy, filename))
          val factory = ProviderFactory(http, c.keys, c.settings, "", "", ModelCatalogStore(copy))
          val prefs = c.settings.current()
          val ready = factory.build(id, prefs)!!
          val selected = factory.ordered(ProviderFactory.Kind.CHAT)
          assertEquals(chat != null, selected.isNotEmpty())
          assertEquals(chat.orEmpty(), ready.chatModel)
          for (tier in ModelTier.entries) {
            assertNotEquals(image, prefs.model(id, tier))
            assertEquals(chat.orEmpty(), ready.model(tier))
            if (reconciled && chat != null) assertEquals(chat, prefs.model(id, tier))
          }
          if (reconciled) assertFalse(image in listOf(prefs.chatModels[id], prefs.classifierModels[id], prefs.deepModels[id]))
          assertEquals(speech, prefs.sttModels[id])
          val catalogue = ready.catalogue!!
          assertEquals(listOfNotNull(chat), catalogue.chat.map { it.id })
          if (recovered) {
            assertEquals(image, catalogue.image.single().id)
            assertEquals(speech, ready.sttModel)
            val voice = catalogue.stt.single { it.id == speech }
            assertEquals(TranscriptionTiming.WORD, voice.timing)
            assertTrue(voice.vocabulary)
          } else {
            assertTrue(catalogue.image.isEmpty())
            assertNull(ready.sttModel)
          }
          if (chat != null) {
            val actual = selected.single()
            assertEquals(chat, actual.chatModel)
            val before = good.get()
            assertEquals("ok", actual.provider.complete(request(actual.chatModel)).message.text)
            c.settings.setSttOrder(listOf(id, ProviderId.GROQ))
            assertTrue(actual.provider.stream(request(actual.chatModel)).toList().isNotEmpty())
            assertEquals(before + 2, good.get())
          }
          assertEquals(0, bad.get())
        }
        inspect(reconciled = false, recovered = false)
        verifier.refreshIfStale(id)
        if (wait) {
          inspect(reconciled = true, recovered = false)
          now += 119999
          verifier.refreshIfStale(id, true)
          assertEquals(1, gets.get())
          now++
          verifier.refreshIfStale(id)
        }
        assertEquals(if (wait) 2 else 1, gets.get())
        inspect(reconciled = true, recovered = true)
      }
    }
  }

  @Test fun explicitImageOverridesAreRejectedBeforeAdmissionEvenOnRawClient() = runBlocking {
    TinyHttpServer().use { server ->
      val opens = AtomicInteger()
      val http = server.localHttp { opens.incrementAndGet() }
      R38Clients(folder.root, http).use { c ->
        val ready = c.ready(id, AiKeyBilling.Billing, false)
        val observer = R38Calls()
        for (client in listOf(ready.provider, GeminiProvider(http, ""))) {
          for (model in listOf(image, "models/$image", "gemini-3-pro-image-preview")) {
            val req = ChatRequest(model, listOf(Message.User("test")), lifecycle = observer)
            val full = runCatching { client.complete(req) }.exceptionOrNull()
            val stream = runCatching { client.stream(req).toList() }.exceptionOrNull()
            assertEquals(0, opens.get())
            assertTrue(full is ProviderAdmissionDenied && stream is ProviderAdmissionDenied)
            assertTrue(observer.attempts.isEmpty() && observer.settlements.isEmpty())
          }
        }
      }
    }
  }

  @Test fun singleImageTierUsesAvailableProWhenTheDefaultIsMissing() = runBlocking {
    for (tier in listOf(ModelTier.ROUTER, ModelTier.DEEP)) {
      val directory = folder.newFolder()
      javaClass.getResourceAsStream("/r38-p8/gemini-pro.json")!!.use {
        File(directory, "models-gemini.json").writeBytes(it.readBytes())
      }
      TinyHttpServer().use { server ->
        R38Clients(directory, server.localHttp()).use { c ->
          c.ready(id, AiKeyBilling.Billing, false)
          c.settings.setModel(id, tier, image)
          val ready = c.factory.ordered(ProviderFactory.Kind.CHAT).single()
          assertEquals("gemini-2.5-pro", ready.model(tier))
          AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs).reconcile(id, ready.catalogue!!)
          assertEquals("gemini-2.5-pro", c.settings.current().model(id, tier))
        }
      }
    }
  }

  @Test fun temporaryAbsenceIsNotPositiveEvidenceOfImageOnly() = runBlocking {
    TinyHttpServer().use { server ->
      R38Clients(folder.root, server.localHttp()).use { c ->
        val missing = "gemini-2.5-pro"
        for (tier in ModelTier.entries) c.settings.setModel(id, tier, missing)
        AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs).reconcile(id, ModelCatalogue(emptyList(), emptyList()))
        for (tier in ModelTier.entries) assertEquals(missing, c.settings.current().model(id, tier))
      }
    }
  }
}

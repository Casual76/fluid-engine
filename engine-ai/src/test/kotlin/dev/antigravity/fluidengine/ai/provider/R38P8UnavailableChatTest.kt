package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.toList
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Preferenze e cataloghi v1 scritti da G1 su dati sintetici. */
class R38P8UnavailableChatTest {
  @get:Rule val folder = TemporaryFolder()
  private val id = ProviderId.GEMINI
  private val flash = "gemini-2.5-flash"
  private val pro = "gemini-2.5-pro"
  private val image = "gemini-nano-banana-3"
  private val speech = "gemini-3.5-transcribe"
  private val answer = """{"candidates":[{"content":{"parts":[{"text":"ok"}]}}]}"""
  private fun request(model: String) = ChatRequest(model, listOf(Message.User("test")))

  @Test fun automaticFlashToPro() = exclude("two", flash, pro, false)
  @Test fun manualFlashToPro() = exclude("two", flash, pro, true)
  @Test fun manualProToFlash() = exclude("two", pro, flash, true)
  @Test fun onlyFlash() = exclude("flash", flash, null, false)
  @Test fun onlyPro() = exclude("pro", pro, null, false)
  @Test fun manualOnlyFlash() = exclude("flash", flash, null, true)
  @Test fun manualOnlyPro() = exclude("pro", pro, null, true)

  @Test fun exclusionInStartCallbackClosesOnlyTheChatReceipt() = runBlocking {
    TinyHttpServer().use { s ->
      val opens = AtomicInteger()
      val http = s.localHttp { opens.incrementAndGet() }
      R38Clients(folder.root, http).use { c ->
        val chat = listOf(flash, pro).map { ModelInfo(it, it, ModelKind.CHAT) }
        c.catalogs.save(id, ModelCatalogue(chat, emptyList()))
        val ready = c.ready(id, AiKeyBilling.Billing, false)
        val v = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs)
        val observer = R38Calls()
        var markers = 0
        val error = runCatching {
          withContext(ProviderExecutionContext("task", "chat", observer) + ProviderTransportStart {
            markers++
            runBlocking(Dispatchers.IO) { withTimeout(3000) { v.markUnavailable(id, flash) } }
          }) {
            ready.provider.complete(request(flash))
          }
        }.exceptionOrNull()
        assertTrue(error is ProviderAdmissionDenied)
        assertEquals(1, markers)
        assertEquals(0, opens.get())
        assertEquals(observer.attempts.single(), observer.settlements.single().attempt)
        assertEquals(ProviderDispatchCertainty.NOT_DISPATCHED, observer.settlements.single().certainty)
        assertEquals(pro, c.factory.ordered(ProviderFactory.Kind.CHAT).single().chatModel)
      }
    }
  }

  private fun exclude(name: String, removed: String, replacement: String?, manual: Boolean) = runBlocking {
    val directory = folder.newFolder()
    fun fixture(src: String, dst: String) = javaClass.getResourceAsStream("/r38-p8/$src")!!.use {
      File(directory, dst).writeBytes(it.readBytes())
    }
    fixture("gemini-$name.json", "models-gemini.json")
    fixture(if (name == "two") "gemini-two.preferences_pb" else "tiers.preferences_pb", "settings.preferences_pb")
    val rows = listOfNotNull(removed, replacement, speech, image).joinToString(",") {
      """{"name":"models/$it","supportedGenerationMethods":["generateContent"]}"""
    }
    val calls = AtomicInteger()
    val destinations = mutableListOf<String>()
    val opens = AtomicInteger()
    val hold = CountDownLatch(1)
    val waiting = CompletableDeferred<Unit>()
    var now = 1_000_000_000L
    TinyHttpServer().use { s ->
      s.handle("/v1beta/models") { _, r ->
        when (calls.incrementAndGet()) {
          2 -> { waiting.complete(Unit); check(hold.await(8, TimeUnit.SECONDS)) }
          3 -> { r.reply(503, "{}", mapOf("Retry-After" to "70")); return@handle }
        }
        r.reply(200, """{"models":[$rows]}""")
      }
      for (m in listOf(flash, pro, AiDefaults.GEMINI_CHAT, AiDefaults.GEMINI_CLASSIFIER)) {
        s.handle("/v1beta/models/$m:generateContent") { _, r ->
          destinations.add(m)
          r.reply(200, answer)
        }
        s.handle("/v1beta/models/$m:streamGenerateContent") { _, r ->
          destinations.add(m)
          r.begin(200, mapOf("Content-Type" to "text/event-stream"))
          r.write("data: $answer\n\n")
        }
      }
      val http = s.localHttp { if (it.path != "/v1beta/models") opens.incrementAndGet() }
      R38Clients(directory, http).use { c ->
        c.ready(id, AiKeyBilling.Billing, false)
        val v = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs) { now }
        val cat = v.refreshIfStale(id)!!
        if (manual) for (tier in ModelTier.entries) c.settings.setModel(id, tier, removed)
        val voice = c.settings.current().sttModels
        val old = c.factory.ordered(ProviderFactory.Kind.CHAT).single()
        assertEquals(removed, old.chatModel)
        val alias = ModelCatalogStore(File(directory, "."))
        fun factory(store: ModelCatalogStore = alias) = ProviderFactory(http, c.keys, c.settings, "", "", store)
        val peer = AiKeyVerifier(c.keys, c.settings, factory(), alias) { now }
        suspend fun inspect() {
          val selected = factory().ordered(ProviderFactory.Kind.CHAT).singleOrNull()
          assertEquals(replacement, selected?.chatModel)
          assertTrue(removed in peer.unavailable.value[id].orEmpty())
          val all = factory().build(id, c.settings.current())!!
          for (tier in ModelTier.entries) assertEquals(replacement.orEmpty(), all.model(tier))
          assertEquals(cat.image, all.catalogue!!.image)
          assertEquals(cat.stt, all.catalogue!!.stt)
          assertEquals(speech, all.sttModel)
          assertEquals(voice, c.settings.current().sttModels)
          val observer = R38Calls()
          var starts = 0
          val before = opens.get()
          withContext(ProviderExecutionContext("task", "chat", observer) + ProviderTransportStart { starts++ }) {
            for (client in listOf(old.provider, all.provider)) {
              assertTrue(runCatching { client.complete(request(removed)) }.exceptionOrNull() is ProviderAdmissionDenied)
              assertTrue(runCatching { client.stream(request("models/$removed")).toList() }.exceptionOrNull() is ProviderAdmissionDenied)
            }
            if (selected != null) {
              val req = request(selected.chatModel)
              assertEquals("ok", selected.provider.complete(req).message.text)
              assertTrue(selected.provider.stream(req).toList().isNotEmpty())
            }
          }
          val count = if (replacement != null) 2 else 0
          assertEquals(count, opens.get() - before)
          assertEquals(count, starts)
          assertEquals(count, observer.attempts.size)
          assertEquals(observer.attempts, observer.settlements.map { it.attempt })
          assertTrue(destinations.all { it == replacement })
          assertEquals(destinations.size, opens.get())
        }
        val earlier = async(Dispatchers.IO) { peer.refreshIfStale(id, true) }
        try {
          withTimeout(4500) { waiting.await() }
          v.markUnavailable(id, removed)
          inspect() // Prima di ogni altro riallineamento
        } finally {
          hold.countDown()
        }
        earlier.await()
        peer.refreshIfStale(id)
        assertEquals(2, calls.get())
        inspect()
        val other = ModelCatalogStore(folder.newFolder())
        other.save(id, cat)
        assertTrue(factory(other).ordered(ProviderFactory.Kind.CHAT).single().catalogue!!.chat.any { it.id == removed })
        peer.refreshIfStale(id, true)
        assertTrue(factory().ordered(ProviderFactory.Kind.CHAT).none { it.chatModel == removed })
        now += 69999
        v.refreshIfStale(id, true)
        assertEquals(3, calls.get())
        assertTrue(removed in v.unavailable.value[id].orEmpty())
        now++
        v.refreshIfStale(id)
        assertEquals(4, calls.get())
        assertFalse(removed in v.unavailable.value[id].orEmpty())
        c.settings.setChatModel(id, removed)
        val restored = factory().ordered(ProviderFactory.Kind.CHAT).single()
        assertEquals(removed, restored.chatModel)
        assertEquals("ok", restored.provider.complete(request(restored.chatModel)).message.text)
        assertEquals(removed, destinations.last())
      }
    }
  }
}

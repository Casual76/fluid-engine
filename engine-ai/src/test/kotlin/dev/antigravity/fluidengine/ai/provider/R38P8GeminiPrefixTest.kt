package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class R38P8GeminiPrefixTest {
  @get:Rule val folder = TemporaryFolder()
  private val id = ProviderId.GEMINI
  private val pro = "gemini-2.5-pro"
  private val flash = "gemini-2.5-flash"
  private val single = "models/$pro"
  private val double = "models/$single"

  @Test fun noFileChat() = levels(ModelTier.CHAT, false)
  @Test fun noFileRouter() = levels(ModelTier.ROUTER, false)
  @Test fun noFileDeep() = levels(ModelTier.DEEP, false)
  @Test fun noStoreChat() = levels(ModelTier.CHAT, null)
  @Test fun noStoreRouter() = levels(ModelTier.ROUTER, null)
  @Test fun noStoreDeep() = levels(ModelTier.DEEP, null)
  @Test fun listedChat() = levels(ModelTier.CHAT, true)
  @Test fun listedRouter() = levels(ModelTier.ROUTER, true)
  @Test fun listedDeep() = levels(ModelTier.DEEP, true)
  @Test fun explicitNoFile() = explicit(false)
  @Test fun explicitNoStore() = explicit(null)
  @Test fun explicitListed() = explicit(true)

  private inner class Wire : AutoCloseable {
    private val server = TinyHttpServer()
    val opened = CopyOnWriteArrayList<String>()
    private val received = CopyOnWriteArrayList<String>()
    val http = server.localHttp { opened.add(it.path) }

    init {
      val response = """{"candidates":[{"content":{"parts":[{"text":"ok"}]}}]}"""
      for (model in listOf(pro, single, flash, AiDefaults.GEMINI_CHAT)) {
        for (stream in listOf(false, true)) {
          val path = "/v1beta/models/$model:" + if (stream) "streamGenerateContent" else "generateContent"
          server.handle(path) { request, reply ->
            check(request.method == "POST")
            received.add(path)
            if (stream) {
              reply.begin(200, mapOf("Content-Type" to "text/event-stream"))
              reply.write("data: $response\n\n")
            } else reply.reply(200, response)
          }
        }
      }
    }

    suspend fun pair(provider: ChatProvider, model: String, target: String?) {
      for (stream in listOf(false, true)) {
        val start = opened.size
        val observer = R38Calls()
        val request = ChatRequest(model, listOf(Message.User("fixture")))
        val failure = runCatching {
          withContext(ProviderExecutionContext("prefix", "test", observer)) {
            if (stream) assertTrue(provider.stream(request).toList().isNotEmpty())
            else assertEquals("ok", provider.complete(request).message.text)
          }
        }.exceptionOrNull()
        if (target == null) {
          assertTrue("modello non ammesso: $model, esito $failure", failure is ProviderAdmissionDenied)
          assertTrue(observer.attempts.isEmpty() && observer.settlements.isEmpty())
          assertEquals(start, opened.size)
        } else {
          assertNull(failure)
          assertEquals(ProviderDispatchCertainty.RESPONSE_RECEIVED, observer.settlements.single().certainty)
          assertEquals(start + 1, opened.size)
          assertTrue(opened.last().startsWith("/v1beta/models/$target:"))
        }
        assertEquals(opened, received)
      }
    }
    override fun close() = server.close()
  }

  private suspend fun factory(wire: Wire, clients: R38Clients, listed: Boolean?): ProviderFactory {
    clients.ready(id, AiKeyBilling.Billing, false)
    if (listed == true) {
      clients.catalogs.save(id, ModelCatalogue(listOf(flash, pro).map { ModelInfo(it, it, ModelKind.CHAT) }, emptyList()))
    }
    return if (listed == null) ProviderFactory(wire.http, clients.keys, clients.settings, "", "") else clients.factory
  }

  private fun levels(tier: ModelTier, listed: Boolean?) = runBlocking {
    val dir = folder.newFolder()
    javaClass.getResourceAsStream("/r38-p8/prefix-${tier.name.lowercase()}.preferences_pb")!!.use {
      File(dir, "settings.preferences_pb").writeBytes(it.readBytes())
    }
    Wire().use { w ->
      R38Clients(dir, w.http).use { c ->
        val f = factory(w, c, listed)
        if (tier != ModelTier.CHAT) c.settings.setChatModel(id, flash)
        suspend fun inspect(saved: String, target: String) {
          assertEquals(saved, c.settings.current().model(id, tier))
          val ready = f.ordered(ProviderFactory.Kind.CHAT).single()
          w.pair(ready.provider, ready.model(tier), target)
        }
        inspect(single, pro)
        c.settings.setModel(id, tier, double)
        inspect(double, if (tier == ModelTier.CHAT && listed != true) AiDefaults.GEMINI_CHAT else flash)
      }
    }
  }

  private fun explicit(listed: Boolean?) = runBlocking {
    Wire().use { w ->
      R38Clients(folder.root, w.http).use { c ->
        val f = factory(w, c, listed)
        val ready = f.ordered(ProviderFactory.Kind.CHAT).single()
        w.pair(ready.provider, single, pro)
        w.pair(ready.provider, double, null)
        w.pair(ready.provider, "models/gemini-nano-banana-3", null)
        w.pair(GeminiProvider(w.http, "fixture"), double, null)
        if (listed == true) {
          AiKeyVerifier(c.keys, c.settings, f, c.catalogs).markUnavailable(id, single)
          w.pair(f.ordered(ProviderFactory.Kind.CHAT).single().provider, single, null)
        }
      }
    }
  }
}

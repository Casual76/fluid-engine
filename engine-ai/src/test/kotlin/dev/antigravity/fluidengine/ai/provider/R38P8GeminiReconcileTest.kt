package dev.antigravity.fluidengine.ai.provider

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class R38P8GeminiReconcileTest {
  @get:Rule val folder = TemporaryFolder()
  private val id = ProviderId.GEMINI
  private val flash = "gemini-2.5-flash"
  private val pro = "gemini-2.5-pro"
  private val lite = AiDefaults.GEMINI_CLASSIFIER
  private val image = "gemini-nano-banana-3"
  private val chat = ModelTier.CHAT
  private val deep = ModelTier.DEEP
  private val router = ModelTier.ROUTER
  private val catalog = ModelCatalogue(listOf(flash, pro).map { ModelInfo(it, it, ModelKind.CHAT) }, emptyList())

  private class BeforeWrite(val raw: DataStore<Preferences>) : DataStore<Preferences> by raw {
    val armed = AtomicBoolean()
    val waiting = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
      if (armed.compareAndSet(true, false)) {
        waiting.complete(Unit)
        release.await()
      }
      return raw.updateData(transform)
    }
  }

  @Test fun routerWriteCannotReplacePro() = race(router, flash, pro)
  @Test fun routerWriteCannotReplaceFlash() = race(router, pro, flash)
  @Test fun dependencyOnChatIsRecheckedInsideEdit() = race(router, flash, pro, chat)
  @Test fun automaticChatCannotReplaceManualChoice() = race(chat, flash, pro)
  @Test fun automaticDeepCannotReplaceManualChoice() = race(deep, flash, flash)
  @Test fun manualRouterEqualToFallbackStaysManual() = race(router, pro, pro)

  private fun race(target: ModelTier, base: String, manual: String, edited: ModelTier = target) = runBlocking {
    val dir = folder.newFolder()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val raw = AiDataStores.open(File(dir, "settings.preferences_pb"), scope)
    val barrier = BeforeWrite(raw)
    val settings = AiSettingsStore(barrier)
    val cipher = object : SecretCipher {
      override fun encrypt(plain: String) = plain
      override fun decrypt(blob: String) = blob
    }
    val keys = AiKeyStore.open(File(dir, "keys.preferences_pb"), cipher, scope)
    val catalogs = ModelCatalogStore(dir)
    try {
      TinyHttpServer().use { server ->
        val http = server.localHttp()
        val factory = ProviderFactory(http, keys, settings, "", "", catalogs)
        val v = AiKeyVerifier(keys, settings, factory, catalogs) { 1_900_000_000L }
        keys.set(id, "fixture")
        keys.markVerified(id, 1)
        catalogs.save(id, catalog)
        settings.markModelsRefreshed(id, 1_900_000_000L)
        settings.setChatModel(id, if (target == chat) null else base)
        settings.setClassifierModel(id, if (target == router) null else base)
        settings.setDeepModel(id, if (target == deep) null else pro)
        barrier.armed.set(true)
        val pending = async(Dispatchers.IO) { v.refreshIfStale(id) }
        try {
          withTimeout(4500) { barrier.waiting.await() }
          settings.setModel(id, edited, manual)
          val prefix = if (edited == chat) "chat" else if (edited == router) "classifier" else "deep"
          assertEquals(manual, raw.data.first()[stringPreferencesKey("${prefix}_model_gemini")])
        } finally {
          barrier.release.complete(Unit)
        }
        pending.await()
        val result = settings.current()
        assertEquals(manual, result.model(id, edited))
        val ready = factory.ordered(ProviderFactory.Kind.CHAT).single()
        assertEquals(manual, ready.model(target))
        if (edited == router) assertFalse(AiModelStyles.routerIsAutomatic(result, id, catalog))
        val copy = folder.newFolder()
        for (f in listOf("models-gemini.json", "settings.preferences_pb", "keys.preferences_pb")) File(dir, f).copyTo(File(copy, f))
        R38Clients(copy, http).use { other ->
          assertEquals(result, other.settings.current())
          assertEquals(manual, other.factory.ordered(ProviderFactory.Kind.CHAT).single().model(target))
        }
      }
    } finally {
      barrier.release.complete(Unit)
      scope.coroutineContext.job.cancelAndJoin()
    }
  }

  @Test fun prefixedChatFromG1() = legacy(chat)
  @Test fun prefixedDeepFromG1() = legacy(deep)
  @Test fun prefixedRouterFromG1() = legacy(router)

  private fun legacy(tier: ModelTier) = runBlocking {
    val dir = folder.newFolder()
    fun fixture(src: String, dest: String) = javaClass.getResourceAsStream("/r38-p8/$src")!!.use {
      File(dir, dest).writeBytes(it.readBytes())
    }
    fixture("gemini-two.json", "models-gemini.json")
    fixture("prefix-${tier.name.lowercase()}.preferences_pb", "settings.preferences_pb")
    val paths = CopyOnWriteArrayList<String>()
    TinyHttpServer().use { server ->
      val http = server.localHttp { if (it.path != "/v1beta/models") paths.add(it.path) }
      val response = """{"candidates":[{"content":{"parts":[{"text":"ok"}]}}]}"""
      server.handle("/v1beta/models") { _, r ->
        val rows = listOf(pro, flash, image).joinToString(",") {
          """{"name":"models/$it","supportedGenerationMethods":["generateContent"]}"""
        }
        r.reply(200, """{"models":[$rows]}""")
      }
      for (m in listOf(flash, pro)) {
        server.handle("/v1beta/models/$m:generateContent") { _, r -> r.reply(200, response) }
        server.handle("/v1beta/models/$m:streamGenerateContent") { _, r ->
          r.begin(200, mapOf("Content-Type" to "text/event-stream"))
          r.write("data: $response\n\n")
        }
      }
      R38Clients(dir, http).use { c ->
        c.ready(id, AiKeyBilling.Billing, false)
        val v = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs)
        suspend fun inspect() {
          assertEquals("models/$pro", c.settings.current().model(id, tier))
          val ready = c.factory.ordered(ProviderFactory.Kind.CHAT).single()
          val chosen = ready.model(tier)
          assertEquals(pro, chosen.removePrefix("models/"))
          val request = ChatRequest(chosen, listOf(Message.User("test")))
          assertEquals("ok", ready.provider.complete(request).message.text)
          assertTrue(ready.provider.stream(request).toList().isNotEmpty())
          for (blocked in listOf("models/models/$pro", "models/$image", "models/unknown")) {
            assertTrue(runCatching { ready.provider.complete(request.copy(model = blocked)) }.exceptionOrNull() is ProviderAdmissionDenied)
          }
          assertTrue(paths.all { "/$pro:" in it })
        }
        inspect()
        v.refreshIfStale(id)
        inspect()
        assertEquals(4, paths.size)
        v.markUnavailable(id, "models/$pro")
        assertEquals(flash, c.factory.ordered(ProviderFactory.Kind.CHAT).single().model(tier))
      }
    }
  }

  @Test fun automaticPlanUsesProWhenFlashAndLiteAreAbsent() = automatic(pro)
  @Test fun automaticPlanUsesFlashWhenLiteIsAbsent() = automatic(flash)
  @Test fun automaticPlanKeepsListedLite() = automatic(lite)

  private fun automatic(model: String) = runBlocking {
    val dir = folder.newFolder()
    val listed = if (model == lite) listOf(flash, lite) else listOf(model)
    val available = ModelCatalogue(listed.map { ModelInfo(it, it, ModelKind.CHAT) }, emptyList())
    TinyHttpServer().use { server ->
      R38Clients(dir, server.localHttp()).use { c ->
        c.ready(id, AiKeyBilling.Free)
        c.catalogs.save(id, available)
        val v = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs)
        v.reconcile(id, available)
        fun checkOrigin(s: AiSettings, automatic: Boolean) {
          assertEquals(model, AiModelStyles.plan(id, available, s.modelStyle).router)
          assertEquals(automatic, AiModelStyles.routerIsAutomatic(s, id, available))
        }
        val auto = c.settings.current()
        checkOrigin(auto, true)
        assertEquals(model, c.factory.ordered(ProviderFactory.Kind.CHAT).single().model(router))
        c.settings.setClassifierModel(id, model)
        val explicit = c.settings.current()
        assertNotEquals(auto, explicit)
        checkOrigin(explicit, false)
        v.reconcile(id, available)
        checkOrigin(c.settings.current(), false)
        c.settings.applyModelStyle(auto.modelStyle, mapOf(id to available), listOf(id))
        checkOrigin(c.settings.current(), true)
        val copy = folder.newFolder()
        File(dir, "settings.preferences_pb").copyTo(File(copy, "settings.preferences_pb"))
        R38Clients(copy, server.localHttp()).use { other -> checkOrigin(other.settings.current(), true) }
      }
    }
  }
}

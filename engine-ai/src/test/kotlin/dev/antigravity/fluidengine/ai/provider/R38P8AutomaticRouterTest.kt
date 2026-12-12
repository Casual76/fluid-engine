package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Cache e preferenze scritte dalla base G1 a6e959b1 con voci sintetiche. */
class R38P8AutomaticRouterTest {
  @get:Rule val folder = TemporaryFolder()
  private val id = ProviderId.GEMINI
  private val flash = "gemini-2.5-flash"
  private val pro = "gemini-2.5-pro"
  private val lite = AiDefaults.GEMINI_CLASSIFIER
  private val image = "gemini-nano-banana-3"
  private val speech = AiDefaults.GEMINI_STT
  private val text = """{"candidates":[{"content":{"parts":[{"text":"ok"}]}}]}"""

  @Test fun verifyFlash() = restore("flash", "verify")
  @Test fun verifyPro() = restore("pro", "verify")
  @Test fun verifyBoth() = restore("two", "verify")
  @Test fun renewFlash() = restore("flash", "forced")
  @Test fun renewPro() = restore("pro", "forced")
  @Test fun renewBoth() = restore("two", "forced")
  @Test fun preferenceWrittenWhileFlashIsExcluded() = restore("flash", "keep")
  @Test fun preferenceWrittenWhileProIsExcluded() = restore("pro", "keep")
  @Test fun preferenceWrittenWhileBothAreExcluded() = restore("two", "keep")
  @Test fun reopenFlashWithoutGet() = restore("flash", "restart")
  @Test fun reopenProWithoutGet() = restore("pro", "restart")
  @Test fun reopenBothWithoutGet() = restore("two", "restart")
  @Test fun defaultIsStillUsedWhenListed() = restore("flash", "listed")
  @Test fun aValidSubstituteIsRetained() = restore("two", "survivor")

  private fun restore(name: String, mode: String) = runBlocking {
    val dir = folder.newFolder()
    fun fixture(src: String, dst: String) = javaClass.getResourceAsStream("/r38-p8/$src")!!.use {
      File(dir, dst).writeBytes(it.readBytes())
    }
    fixture("gemini-$name.json", "models-gemini.json")
    fixture(if (name == "two") "gemini-two.preferences_pb" else "gemini-single.preferences_pb", "settings.preferences_pb")
    val initial = when (name) {
      "two" -> listOf(flash, pro)
      "flash" -> listOf(flash)
      else -> listOf(pro)
    }
    val gets = AtomicInteger()
    val opened = CopyOnWriteArrayList<String>()
    val received = CopyOnWriteArrayList<String>()
    TinyHttpServer().use { server ->
      val http = server.localHttp { if (it.path != "/v1beta/models") opened.add(it.path) }
      server.handle("/v1beta/models") { _, r ->
        val listed = if (gets.incrementAndGet() > 1 && mode == "listed") initial + lite else initial
        val rows = (listed + listOf(image, speech)).joinToString(",") {
          """{"name":"models/$it","supportedGenerationMethods":["generateContent"]}"""
        }
        r.reply(200, """{"models":[$rows]}""")
      }
      for (m in listOf(flash, pro, lite, AiDefaults.GEMINI_CHAT)) for (stream in listOf(false, true)) {
        val path = "/v1beta/models/$m:" + if (stream) "streamGenerateContent" else "generateContent"
        server.handle(path) { q, r ->
          check(q.method == "POST" && "test" in q.body.decodeToString())
          received.add(path)
          if (stream) {
            r.begin(200, mapOf("Content-Type" to "text/event-stream"))
            r.write("data: $text\n\n")
          } else r.reply(200, text)
        }
      }
      suspend fun inspect(c: R38Clients, root: File) {
        val f = ProviderFactory(http, c.keys, c.settings, "", "", ModelCatalogStore(File(root, ".")))
        val ready = f.ordered(ProviderFactory.Kind.CHAT).single()
        val built = f.build(id, c.settings.current())!!
        val listed = ready.catalogue!!.chat.map { it.id }
        val expected = when (mode) {
          "listed" -> lite
          "survivor" -> pro
          else -> initial.first()
        }
        val seen = R38Calls()
        val markers = mutableListOf<String>()
        val before = received.size
        withContext(ProviderExecutionContext("task", "chat", seen) + ProviderTransportStart {
          markers += it.dispatch.model
        }) {
          for (tier in ModelTier.entries) {
            val model = ready.model(tier)
            assertEquals(model, built.model(tier))
            val req = ChatRequest(model, listOf(Message.User("test")))
            assertEquals("ok", ready.provider.complete(req).message.text)
            assertTrue(ready.provider.stream(req).toList().isNotEmpty())
          }
        }
        val ids = ModelTier.entries.flatMap { listOf(ready.model(it), ready.model(it)) }
        val paths = ids.mapIndexed { i, m ->
          "/v1beta/models/$m:" + if (i % 2 == 0) "generateContent" else "streamGenerateContent"
        }
        assertEquals(paths, received.drop(before))
        assertEquals(paths, opened.drop(before))
        assertEquals(ids, markers)
        assertEquals(ids, seen.attempts.map { it.dispatch.model })
        assertEquals(seen.attempts, seen.settlements.map { it.attempt })
        assertTrue(seen.settlements.all { it.outcome == ProviderAttemptOutcome.SUCCESS })
        assertEquals(expected, ready.model(ModelTier.ROUTER))
        assertTrue(ids.all { it in listed })
        assertEquals(speech, ready.sttModel)
        assertEquals(image, ready.catalogue!!.image.single().id)
      }
      R38Clients(dir, http).use { c ->
        c.ready(id, AiKeyBilling.Billing, false)
        val v = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs) { 1000000000L }
        v.refreshIfStale(id)
        val voice = c.settings.current().sttModels
        for (m in if (mode == "survivor") listOf(flash) else initial) v.markUnavailable(id, m)
        if (mode != "survivor") assertTrue(c.factory.ordered(ProviderFactory.Kind.CHAT).isEmpty())
        if (mode == "restart") {
          val copy = folder.newFolder()
          for (file in listOf("models-gemini.json", "settings.preferences_pb", "keys.preferences_pb")) {
            File(dir, file).copyTo(File(copy, file))
          }
          R38Clients(copy, http).use { fresh ->
            val other = AiKeyVerifier(fresh.keys, fresh.settings, fresh.factory, fresh.catalogs) { 1000000000L }
            assertTrue(other.unavailable.value.isEmpty())
            assertNull(fresh.settings.current().classifierModels[id])
            inspect(fresh, copy)
            other.refreshIfStale(id)
            inspect(fresh, copy)
          }
          assertEquals(1, gets.get())
        } else {
          if (mode == "keep") c.settings.setClassifierModel(id, initial.last())
          if (mode == "verify") assertTrue(v.verify(id) is VerifyResult.Ok) else v.refreshIfStale(id, true)
          assertTrue(v.unavailable.value[id].isNullOrEmpty())
          inspect(c, dir)
          v.refreshIfStale(id)
          inspect(c, dir)
          assertEquals(2, gets.get())
        }
        assertEquals(voice, c.settings.current().sttModels)
      }
    }
  }

  @Test fun offListDefaultIsDeniedBeforeAdmissionWithNoActiveExclusion() = runBlocking {
    TinyHttpServer().use { server ->
      val opens = AtomicInteger()
      val http = server.localHttp { opens.incrementAndGet() }
      R38Clients(folder.root, http).use { c ->
        val noCatalog = c.ready(id, AiKeyBilling.Billing, false)
        assertEquals(lite, noCatalog.model(ModelTier.ROUTER))
        c.catalogs.save(id, ModelCatalogue(listOf(ModelInfo(pro, pro, ModelKind.CHAT)), emptyList()))
        val client = c.factory.ordered(ProviderFactory.Kind.CHAT).single().provider
        val observer = R38Calls()
        withContext(ProviderExecutionContext("task", "chat", observer)) {
          for (model in listOf(lite, "models/$lite")) {
            val request = ChatRequest(model, listOf(Message.User("test")))
            val complete = runCatching { client.complete(request) }.exceptionOrNull()
            val stream = runCatching { client.stream(request).toList() }.exceptionOrNull()
            assertEquals(0, opens.get())
            assertTrue(complete is ProviderAdmissionDenied && stream is ProviderAdmissionDenied)
          }
        }
        assertTrue(observer.attempts.isEmpty() && observer.settlements.isEmpty())
      }
    }
  }

  @Test fun reconciliationResolvesMissingDefaultWithoutUsingAnUnrelatedLite() = runBlocking {
    TinyHttpServer().use { server ->
      R38Clients(folder.root, server.localHttp()).use { c ->
        c.ready(id, AiKeyBilling.Billing, false)
        val listed = listOf(pro, "gemini-2.0-flash-lite").map { ModelInfo(it, it, ModelKind.CHAT) }
        val catalog = ModelCatalogue(listed, emptyList())
        c.catalogs.save(id, catalog)
        c.settings.setChatModel(id, pro)
        val v = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs)
        v.reconcile(id, catalog)
        assertEquals(pro, c.settings.current().classifierModel(id))
        assertEquals(pro, c.factory.ordered(ProviderFactory.Kind.CHAT).single().model(ModelTier.ROUTER))
      }
    }
  }

  @Test fun missingManualRouterSurvivesWhileOtherModelsAreListed() = runBlocking {
    TinyHttpServer().use { server ->
      R38Clients(folder.root, server.localHttp()).use { c ->
        c.ready(id, AiKeyBilling.Billing, false)
        val v = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs)
        c.settings.setChatModel(id, flash)
        c.settings.setClassifierModel(id, pro)
        for (ids in listOf(listOf(flash, lite), listOf(flash, lite, pro))) {
          val catalog = ModelCatalogue(ids.map { ModelInfo(it, it, ModelKind.CHAT) }, emptyList())
          c.catalogs.save(id, catalog)
          v.reconcile(id, catalog)
          assertEquals(pro, c.settings.current().classifierModels[id])
          val ready = c.factory.ordered(ProviderFactory.Kind.CHAT).single()
          assertEquals(if (pro in ids) pro else flash, ready.model(ModelTier.ROUTER))
        }
      }
    }
  }

  @Test fun automaticRouterTracksListedChatAndLeavesManualPreferencesAlone() = runBlocking {
    TinyHttpServer().use { server ->
      R38Clients(folder.root, server.localHttp()).use { c ->
        c.ready(id, AiKeyBilling.Billing, false)
        fun catalog(vararg ids: String) = ModelCatalogue(ids.map { ModelInfo(it, it, ModelKind.CHAT) }, emptyList())
        val v = AiKeyVerifier(c.keys, c.settings, c.factory, c.catalogs)
        c.catalogs.save(id, catalog(flash, pro))
        c.settings.setChatModel(id, pro)
        val implicit = c.factory.ordered(ProviderFactory.Kind.CHAT).single()
        assertNull(implicit.classifierModel)
        assertEquals(pro, implicit.model(ModelTier.ROUTER))
        c.settings.setClassifierModel(id, flash)
        c.catalogs.save(id, catalog())
        v.reconcile(id, c.catalogs.load(id)!!)
        assertTrue(c.factory.ordered(ProviderFactory.Kind.CHAT).isEmpty())
        assertEquals(flash, c.settings.current().classifierModels[id])
        c.catalogs.save(id, catalog(pro, flash, lite))
        v.reconcile(id, c.catalogs.load(id)!!)
        assertEquals(flash, c.factory.ordered(ProviderFactory.Kind.CHAT).single().model(ModelTier.ROUTER))
      }
    }
  }
}

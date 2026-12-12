package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import java.io.File
import java.lang.ref.ReferenceQueue
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

private const val START = 3_800_000_000L
// P-73: il catalogo generale si legge con le modalita' (OpenRouterProvider.MODELS_PATH).
private const val MAIN = "/api/v1/models?output_modalities=text,transcription"
private const val VOICE = "/api/v1/audio/transcriptions/models"
private const val IMAGES = "/api/v1/models?output_modalities=image"
private const val DETAILS = "/api/v1/images/models"
private val router = ProviderId.OPENROUTER

private class PauseGet {
  private val entered = CompletableDeferred<Unit>()
  private val release = CountDownLatch(1)
  fun stop() { entered.complete(Unit); check(release.await(15, TimeUnit.SECONDS)) }
  suspend fun reached() = withTimeout(5000) { entered.await() }
  fun resume() = release.countDown()
}

/** I percorsi locali distinguono le query del principale e delle immagini. Sono ammessi soltanto GET. */
private class CatalogHttp(io: CoroutineDispatcher = Dispatchers.IO) : AutoCloseable {
  private val server = TinyHttpServer()
  private val opens = CopyOnWriteArrayList<String>()
  val gets = CopyOnWriteArrayList<String>()
  val time = AtomicLong(START)
  private val bodies = mapOf(
    MAIN to """{"data":[{"id":"demo","supported_parameters":["tools"],"architecture":{"output_modalities":["text"]}},
      {"id":"openai/whisper-1","architecture":{"output_modalities":["transcription"]},"pricing":{"audio":"0"}}]}""",
    VOICE to """{"data":[{"id":"openai/whisper-1"}]}""",
    IMAGES to """{"data":[{"id":"test/photo","architecture":{"input_modalities":["image"],"output_modalities":["image"]}}]}""",
    DETAILS to """{"data":[{"id":"test/photo","supported_parameters":{"input_references":{"min":1,"max":1},"output_format":["png"]}}]}""",
    "/api/v1/key" to """{"data":{"usage":2}}""",
    "/openai/v1/models" to """{"data":[{"id":"whisper-large-v3"}]}""",
    "/v1beta/models?pageSize=200" to """{"models":[{"name":"models/gemini-3.5-transcribe"}]}""",
    "/v1/models" to """{"data":[{"id":"voxtral-mini-transcribe-3"}]}""",
  )
  @Volatile var answer: (String) -> Pair<Int, Int>? = { null }
  val http = AiHttp("fixture", 4000, 17000, 17000, io) { url ->
    opens.add(url.file)
    URI(server.base + "/" + bodies.keys.indexOf(url.file)).toURL().openConnection() as HttpURLConnection
  }

  init {
    bodies.entries.forEachIndexed { index, (path, body) ->
      server.handle("/$index") { request, reply ->
        check(request.method == "GET")
        gets.add(path)
        val wait = answer(path)
        if (wait == null) reply.reply(200, body)
        else reply.reply(wait.first, "{}", mapOf("Retry-After" to wait.second.toString()))
      }
    }
  }

  fun factory(c: R38Clients, store: ModelCatalogStore? = c.catalogs) =
    ProviderFactory(http, c.keys, c.settings, "", "", store, clock = time::get)

  override fun close() {
    server.close()
    assertEquals(opens, gets)
  }
}

private fun ModelCatalogue.deadline(path: String) =
  if (path == IMAGES || path == DETAILS) imageRetryAtMillis else sttRetryAtMillis

/** Ogni istante usa un client e una directory nuovi. Il 200 precedente non influenza la misura. */
@RunWith(Parameterized::class)
class R38P8CatalogWindowTest(
  private val path: String, private val code: Int, private val warm: Boolean,
  private val admin: Boolean, private val firstA: Boolean, private val point: Long,
) {
  @get:Rule val folder = TemporaryFolder()

  companion object {
    @JvmStatic
    @Parameterized.Parameters(name = "{0}-{1}-warm={2}-admin={3}-A={4}-ms={5}")
    fun cases() = buildList {
      val both = listOf(false, true)
      for (part in listOf(VOICE, IMAGES, DETAILS)) for (code in listOf(429, 503)) {
        for (warm in both) for (admin in both) for (first in both) {
          for (point in listOf(46999L, 47000L, 130999L, 131000L)) add(arrayOf<Any>(part, code, warm, admin, first, point))
        }
      }
    }
  }

  @Test fun skippedPartKeepsPublishedDeadline() = runBlocking {
    CatalogHttp().use { w ->
      R38Clients(folder.root, w.http).use { c ->
        c.ready(router, AiKeyBilling.Unknown, false)
        val f = w.factory(c, ModelCatalogStore(File(folder.root, ".")))
        val reader = if (admin) f.forVerification(router)!! else f.build(router, c.settings.current())!!.provider
        assertNull(c.catalogs.load(router))
        if (warm) assertTrue(reader.listModels().stt.single().free)
        val a = PauseGet()
        val b = PauseGet()
        val pauseAt = when (path) { VOICE -> DETAILS; IMAGES -> VOICE; else -> IMAGES }
        val first = AtomicBoolean(true)
        w.answer = {
          when {
            it == MAIN && first.compareAndSet(true, false) -> { a.stop(); code to 131 }
            it == pauseAt -> { b.stop(); null }
            else -> null
          }
        }
        val pending = async(Dispatchers.IO) { runCatching { reader.listModels() } }
        try {
          a.reached()
          val stt = ModelInfo("openai/whisper-1", "fixture", ModelKind.STT, free = true, pricing = mapOf("audio" to 0.0))
          val image = stt.copy(id = "test/photo", kind = ModelKind.IMAGE)
          val short = START + 47000L
          val shared = ModelCatalogue(emptyList(), listOf(stt), listOf(image),
            sttRetryAtMillis = short.takeIf { path == VOICE }, imageRetryAtMillis = short.takeUnless { path == VOICE })
          if (path != DETAILS) c.catalogs.save(router, shared)
          val baseline = w.gets.count { it == path }
          val next = async(Dispatchers.IO) { reader.listModels() }
          b.reached()
          if (path == DETAILS) c.catalogs.save(router, shared)
          val file = File(folder.root, "models-openrouter.json")
          val bytes = file.readBytes()
          suspend fun finishA() {
            a.resume()
            assertEquals(code, (pending.await().exceptionOrNull() as AiError).httpCode)
          }
          if (firstA) finishA()
          b.resume()
          val result = next.await()
          if (!firstA) finishA()
          val deadline = START + if (firstA) 131000L else 47000L
          assertEquals(baseline, w.gets.count { it == path })
          assertEquals(deadline, result.deadline(path))
          val rows = if (path == VOICE) result.stt else result.image
          assertTrue(rows.all { !it.free && it.pricing.isEmpty() })
          if (path != VOICE) assertTrue(result.stt.single().free)
          w.time.set(START + point)
          val before = w.gets.size
          val measured = reader.listModels()
          val due = w.time.get() >= deadline
          assertEquals(if (due) 1 else 0, w.gets.drop(before).count { it == path })
          assertEquals(if (due) null else deadline, measured.deadline(path))
          if (path == VOICE) assertEquals(due, measured.stt.single().free)
          assertEquals(shared, c.catalogs.load(router))
          assertArrayEquals(bytes, file.readBytes())
        } finally {
          a.resume()
          b.resume()
        }
      }
    }
  }
}

class R38P8CatalogClockTest {
  @get:Rule val folder = TemporaryFolder()

  @Test fun expiredPrivate429() = expired(429)
  @Test fun expiredPrivate503() = expired(503)

  private fun expired(code: Int) = runBlocking {
    CatalogHttp().use { w ->
      R38Clients(folder.root, w.http).use { c ->
        c.keys.set(router, "fixture")
        val f = w.factory(c)
        val reader = f.forVerification(router)!!
        w.answer = { code to 47 }
        suspend fun expectPrivate() {
          assertEquals(code, (runCatching { reader.listModels() }.exceptionOrNull() as AiError).httpCode)
        }
        expectPrivate()
        w.answer = { (if (code == 429) 503 else 429) to 131 }
        val verifier = AiKeyVerifier(c.keys, c.settings, f, c.catalogs, w.time::get)
        assertTrue(verifier.verify(router) is VerifyResult.Failed)
        val shared = c.catalogs.load(router)!!
        val before = w.gets.size
        w.answer = { null }
        w.time.set(START + 46999)
        expectPrivate()
        for (point in listOf(47000L, 130999L)) {
          w.time.set(START + point)
          assertEquals(shared, reader.listModels())
        }
        assertEquals(before, w.gets.size)
        w.time.incrementAndGet()
        assertTrue(reader.listModels().stt.single().free)
      }
    }
  }

  @Test fun mainUsesRequestClockEvenForPrivateRetry() = skew(MAIN)
  @Test fun voiceUsesRequestClock() = skew(VOICE)
  @Test fun imagesUseRequestClock() = skew(IMAGES)
  @Test fun detailsUseRequestClock() = skew(DETAILS)

  private fun skew(path: String) = runBlocking {
    CatalogHttp().use { w ->
      R38Clients(folder.root, w.http).use { c ->
        c.keys.set(router, "fixture")
        val client = ProviderFactory(w.http, c.keys, c.settings, "", "", c.catalogs, clock = { w.time.get() - 12000 })
          .forVerification(router)!!
        val decorated = ProviderFactory(w.http, c.keys, c.settings, "", "", c.catalogs, decorate = { client })
        val verifier = AiKeyVerifier(c.keys, c.settings, decorated, c.catalogs, w.time::get)
        assertTrue(verifier.verify(router) is VerifyResult.Ok)
        w.answer = { if (it == path) 503 to 37 else null }
        verifier.verify(router)
        val until = START + 37000
        assertEquals(until, c.catalogs.load(router)!!.deadline(path))
        val before = w.gets.count { it == path }
        w.answer = { null }
        w.time.set(until - 1)
        verifier.refreshIfStale(router, true)
        assertEquals(before, w.gets.count { it == path })
        w.time.set(until)
        assertTrue(verifier.verify(router) is VerifyResult.Ok)
        assertEquals(before + 1, w.gets.count { it == path })
      }
    }
  }
}

class R38P8CatalogOwnerTest {
  @get:Rule val folder = TemporaryFolder()

  // Il flusso della memoria è unico per Active. Non tratteniamo la facciata, il flusso o la chiave.
  private class Watch(store: ModelCatalogStore) {
    private val queue = ReferenceQueue<Any>()
    val memory = WeakReference<Any>(store.catalogues, queue)

    fun expectReleased() {
      repeat(20) {
        System.gc()
        if (queue.remove(50) === memory) return
      }
      fail("La memoria del catalogo non è stata rilasciata entro il limite della prova JVM")
    }
  }

  private suspend fun connect(c: R38Clients, w: CatalogHttp, dir: File, id: ProviderId): Pair<ChatProvider, Watch> {
    val store = ModelCatalogStore(File(dir, "."))
    return w.factory(c, store).forVerification(id)!! to Watch(store)
  }

  @Test fun queuedGroq() = lifetime(ProviderId.GROQ, true)
  @Test fun queuedGemini() = lifetime(ProviderId.GEMINI, true)
  @Test fun queuedRouter() = lifetime(router, true)
  @Test fun queuedMistral() = lifetime(ProviderId.MISTRAL, true)
  @Test fun usedRouter() = lifetime(router, false)

  private fun lifetime(id: ProviderId, queued: Boolean) {
    val watch = runBlocking {
      val pause = PauseGet()
      val first = AtomicBoolean(queued)
      val io = object : CoroutineDispatcher() {
        override fun dispatch(context: CoroutineContext, block: Runnable) {
          Dispatchers.IO.dispatch(context) {
            if (first.compareAndSet(true, false)) pause.stop()
            block.run()
          }
        }
      }
      CatalogHttp(io).use { w ->
        CatalogHttp().use { writer ->
          R38Clients(folder.newFolder(), w.http).use { c ->
            c.keys.set(id, "fixture")
            val dir = folder.newFolder()
            val (client, owner) = connect(c, w, dir, id)
            if (!queued) assertTrue(client.listModels().stt.isNotEmpty())
            val before = w.gets.size
            val pending = if (queued) async(Dispatchers.IO) { client.listModels() } else null
            try {
              if (queued) pause.reached()
              // Un alias non mantenuto da un client deve già poter sparire.
              repeat(4) {
                yield()
                Watch(ModelCatalogStore(folder.newFolder())).expectReleased()
              }
              val alias = ModelCatalogStore(dir)
              val verifier = AiKeyVerifier(c.keys, c.settings, writer.factory(c, alias), alias, writer.time::get)
              writer.answer = { 429 to 37 }
              assertTrue(verifier.verify(id) is VerifyResult.Failed)
              val cached = alias.load(id)!!
              val until = START + 37000
              assertEquals(until, cached.sttRetryAtMillis)
              w.time.set(until - 1)
              pause.resume()
              val observed = pending?.await() ?: client.listModels()
              assertEquals(before, w.gets.size)
              assertSame(alias.catalogues, owner.memory.get())
              assertEquals(cached, observed)
              w.time.incrementAndGet()
              assertTrue(client.listModels().stt.isNotEmpty())
              assertTrue(w.gets.size > before)
              assertFalse(c.keys.currentStates().getValue(id).verified)
              assertEquals(cached, alias.load(id))
              owner
            } finally {
              pause.resume()
            }
          }
        }
      }
    }
    // Qui sono usciti dall'ambito anche il lettore, la coroutine e l'alias riaperto.
    watch.expectReleased()
  }
}

package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class R38P8CatalogClientTest {
  @get:Rule val folder = TemporaryFolder()
  private val router = ProviderId.OPENROUTER
  // P-73: il catalogo generale si legge con le modalita' (OpenRouterProvider.MODELS_PATH).
  private val main = "/api/v1/models?output_modalities=text,transcription"
  private val audio = "/api/v1/audio/transcriptions/models"
  private val images = "/api/v1/models?output_modalities=image"
  private val detail = "/api/v1/images/models"
  private val credits = "/api/v1/key"
  private val time = AtomicLong(3_800_000_000L)
  private val normal = mapOf(
    main to """{"data":[{"id":"demo","supported_parameters":["tools"],"architecture":{"output_modalities":["text"]}},
      {"id":"openai/whisper-1","architecture":{"output_modalities":["transcription"]},"pricing":{"audio":"0"}}]}""",
    audio to """{"data":[{"id":"openai/whisper-1"}]}""",
    images to """{"data":[{"id":"test/photo","architecture":{"input_modalities":["image"],"output_modalities":["image"]}}]}""",
    detail to """{"data":[{"id":"test/photo","supported_parameters":{"input_references":{"min":1,"max":1},"output_format":["png"]}}]}""",
    credits to """{"data":{"usage":2}}""",
    "/openai/v1/models" to """{"data":[{"id":"whisper-large-v3"}]}""",
    "/v1beta/models?pageSize=200" to """{"models":[{"name":"models/gemini-3.5-transcribe"}]}""",
    "/v1/models" to """{"data":[{"id":"voxtral-mini-latest"}]}""",
  )

  private class Gate {
    private val ready = CompletableDeferred<Unit>()
    private val latch = CountDownLatch(1)
    fun stop() { ready.complete(Unit); check(latch.await(10, TimeUnit.SECONDS)) }
    suspend fun reached() = withTimeout(5000) { ready.await() }
    fun release() = latch.countDown()
  }

  // B resta sospesa al ritorno dal dispatcher di I/O, dopo il controllo della risorsa saltata.
  private class Queue(val step: Int) : CoroutineDispatcher() {
    val pause = Gate()
    // I due dispatcher di B condividono una coda seriale, così il ritorno dal GET
    // richiede sempre un nuovo turno anche se il controllo locale è istantaneo.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val serial = Dispatchers.IO.limitedParallelism(1)
    private val entered = AtomicInteger()
    private val returning = AtomicBoolean()
    override fun dispatch(context: CoroutineContext, block: Runnable) {
      if (context[CoroutineName]?.name != "B") return Dispatchers.IO.dispatch(context, block)
      val stop = entered.incrementAndGet() == step
      serial.dispatch(context) {
        if (stop) returning.set(true)
        block.run()
      }
    }
    val caller = object : CoroutineDispatcher() {
      override fun dispatch(context: CoroutineContext, block: Runnable) {
        serial.dispatch(context) {
          if (returning.compareAndSet(true, false)) pause.stop()
          block.run()
        }
      }
    }
  }

  private inner class Wire(io: CoroutineDispatcher) : AutoCloseable {
    val server = TinyHttpServer()
    val opens = CopyOnWriteArrayList<String>()
    val gets = CopyOnWriteArrayList<String>()
    @Volatile var answer: (String) -> Pair<Int, Int>? = { null }
    val http = AiHttp("fixture", 4000, 12000, 12000, io) { url ->
      opens.add(url.file)
      URI(server.base + "/" + normal.keys.indexOf(url.file)).toURL().openConnection() as HttpURLConnection
    }
    init {
      normal.entries.forEachIndexed { index, (path, body) ->
        server.handle("/$index") { request, response ->
          check(request.method == "GET")
          gets.add(path)
          val wait = answer(path)
          if (wait == null) response.reply(200, body)
          else response.reply(wait.first, "{}", mapOf("Retry-After" to wait.second.toString()))
        }
      }
    }
    override fun close() {
      server.close()
      assertEquals(opens, gets)
    }
  }

  @Test fun skippedVoiceKeepsPrivateWait() = overlap(audio, 429)
  @Test fun skippedVoiceKeepsPrivateWaitAfterSharedShortWait() = overlap(audio, 503, shared = true)
  @Test fun skippedImageListKeepsPrivateWait() = overlap(images, 429)
  @Test fun skippedImageListKeepsPrivateWaitAfterSharedShortWait() = overlap(images, 503, shared = true)
  @Test fun skippedImageDetailsKeepPrivateWait() = overlap(detail, 429, shared = true)
  @Test fun supersededVoiceDoesNotExtendWait() = overlap(audio, 503, late = true)
  @Test fun supersededImageDetailsDoNotExtendWait() = overlap(detail, 503, shared = true, late = true)

  private fun overlap(path: String, status: Int, shared: Boolean = false, late: Boolean = false) = runBlocking {
    val start = time.get()
    val short = start + 47000L
    val long = start + 131000L
    val queue = Queue(listOf(main, audio, images, detail).indexOf(path) + 1)
    val holdA = Gate()
    val holdImage = Gate()
    val dir = folder.newFolder()
    fun deadline(c: ModelCatalogue) = if (path == audio) c.sttRetryAtMillis else c.imageRetryAtMillis
    Wire(queue).use { w ->
      R38Clients(dir, w.http).use { c ->
        c.ready(router, AiKeyBilling.Unknown, false)
        lateinit var raw: OpenRouterProvider
        val factory = ProviderFactory(w.http, c.keys, c.settings, "", "", c.catalogs,
          decorate = { (it as OpenRouterProvider).also { client -> raw = client } }, clock = time::get)
        val client = factory.build(router, c.settings.current())!!.provider
        val initial = client.listModels()
        c.catalogs.save(router, initial)
        if (!shared) {
          w.answer = { if (it == path) 429 to 47 else null }
          assertEquals(short, deadline(client.listModels()))
        }
        val paused = AtomicBoolean()
        val targetA = if (shared) path else main
        w.answer = {
          if (it == targetA && paused.compareAndSet(false, true)) {
            holdA.stop()
            status to 131
          } else {
            if (path == detail && it == images && paused.get()) holdImage.stop()
            null
          }
        }
        val a = async(Dispatchers.IO) { runCatching { client.listModels() } }
        try {
          holdA.reached()
          val shortCopy = if (path == audio) initial.copy(stt = emptyList(), sttRetryAtMillis = short)
            else initial.copy(image = emptyList(), imageRetryAtMillis = short)
          if (shared && path != detail) c.catalogs.save(router, shortCopy)
          val before = w.gets.count { it == path }
          val b = async(queue.caller + CoroutineName("B")) { client.listModels() }
          if (path == detail) {
            holdImage.reached()
            c.catalogs.save(router, shortCopy)
            holdImage.release()
          }
          queue.pause.reached()
          val file = File(dir, "models-openrouter.json")
          val bytes = file.readBytes()
          assertEquals(before, w.gets.count { it == path })
          suspend fun finishA() {
            holdA.release()
            val response = a.await()
            if (!shared) assertEquals(status, (response.exceptionOrNull() as AiError).httpCode)
            else if (!late) assertEquals(long, deadline(response.getOrThrow()))
            if (!late) assertEquals(long, deadline(raw.lastCatalogue!!))
          }
          if (!late) finishA()
          queue.pause.release()
          val result = b.await()
          if (late) finishA()
          val required = if (late) short else long
          assertEquals(required, deadline(result))
          assertEquals(required, deadline(raw.lastCatalogue!!))
          val rows = if (path == audio) raw.lastCatalogue!!.stt else raw.lastCatalogue!!.image
          if (!late) assertEquals(1, rows.size)
          assertTrue(rows.all { !it.free && it.pricing.isEmpty() })
          w.answer = { null }
          for (point in listOf(46999L, 47000L, 130999L, 131000L)) {
            time.set(start + point)
            val index = w.gets.size
            val read = client.listModels()
            val due = time.get() >= required
            val delta = w.gets.drop(index)
            assertEquals(1, delta.count { it == main })
            assertEquals(if (due) 1 else 0, delta.count { it == path })
            if (path != audio) assertEquals(due, detail in delta)
            assertEquals(if (due) null else required, deadline(read))
          }
          assertEquals(if (shared) shortCopy else initial, c.catalogs.load(router))
          assertArrayEquals(bytes, file.readBytes())
        } finally {
          queue.pause.release()
          holdImage.release()
          holdA.release()
        }
      }
    }
  }

  @Test fun publicGroq() = administrative(ProviderId.GROQ, "/openai/v1/models")
  @Test fun publicGemini() = administrative(ProviderId.GEMINI, "/v1beta/models?pageSize=200")
  @Test fun publicRouter() = administrative(router, main)
  @Test fun publicVoiceOnly() = administrative(router, audio)
  @Test fun publicImagesOnly() = administrative(router, images)
  @Test fun publicMistral() = administrative(ProviderId.MISTRAL, "/v1/models")

  private fun administrative(id: ProviderId, path: String) = runBlocking {
    val dir = folder.newFolder()
    Wire(Dispatchers.IO).use { w ->
      R38Clients(dir, w.http).use { c ->
        c.ready(id, AiKeyBilling.Unknown, false)
        val alias = ModelCatalogStore(File(dir, "."))
        val factory = ProviderFactory(w.http, c.keys, c.settings, "", "", alias, clock = time::get)
        val reader = factory.forVerification(id)!!
        val v = AiKeyVerifier(c.keys, c.settings, factory, c.catalogs, time::get)
        v.refreshIfStale(id, true)
        w.answer = { if (it == path) 503 to 37 else null }
        val wait = v.refreshIfStale(id, true)!!
        val expected = time.get() + 37000
        assertEquals(expected, if (path == images) wait.imageRetryAtMillis else wait.sttRetryAtMillis)
        val generation = alias.refresh(id).generation
        val snapshot = c.keys.currentStates()
        w.answer = { null }
        time.set(expected - 1)
        val start = w.gets.size
        val before = reader.listModels()
        val paths = w.gets.drop(start)
        assertFalse(path in paths)
        if (path == audio || path == images) assertTrue(main in paths) else assertTrue(paths.isEmpty())
        assertEquals(expected, if (path == images) before.imageRetryAtMillis else before.sttRetryAtMillis)
        if (id == router) assertEquals(2.0, (reader as OpenRouterProvider).keyInfo().usageUsd!!, 0.0)
        time.incrementAndGet()
        val marker = w.gets.size
        reader.listModels()
        assertEquals(1, w.gets.drop(marker).count { it == path })
        assertEquals(wait, c.catalogs.load(id))
        assertEquals(generation, alias.refresh(id).generation)
        assertEquals(snapshot, c.keys.currentStates())
      }
    }
  }
}

package dev.antigravity.fluidengine.net

import java.io.File
import java.net.InetAddress
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * R2 · `EngineHttp` contro server finti in locale (MockWebServer): i rinvii a mano (relativi, verso un altro host, da
 * https a http) e i corpi che non si leggono per intero. Mai la rete vera.
 */
class EngineHttpTest {
  private lateinit var server: MockWebServer
  private lateinit var folder: File
  private val body = Random(4).nextBytes(200_000)

  @Before fun setUp() {
    server = MockWebServer()
    server.start(InetAddress.getByName("localhost"), 0)
    folder = Files.createTempDirectory("http").toFile()
  }

  @After fun tearDown() {
    server.shutdown()
    folder.deleteRecursively()
  }

  private fun file(): MockResponse = MockResponse().setBody(Buffer().write(body))

  /** Il server delle release: vuole il token, poi rimanda a [cdn]. */
  private fun release(cdn: String) = object : okhttp3.mockwebserver.Dispatcher() {
    override fun dispatch(request: RecordedRequest): MockResponse =
      if (request.getHeader("Authorization") != "token s3gr3to") MockResponse().setResponseCode(401)
      else MockResponse().setResponseCode(302).setHeader("Location", cdn)
  }

  private val credentials = mapOf("Authorization" to "token s3gr3to", "Cookie" to "sessione=1", "X-Traccia" to "t1")

  @Test fun `R2 un rinvio con Location relativa si segue`() = runBlocking {
    server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse =
        if (request.path == "/vecchio/notes.apk") MockResponse().setResponseCode(302).setHeader("Location", "/notes.apk") else file()
    }
    val saved = EngineHttp().download(server.url("/vecchio/notes.apk").toString(), File(folder, "notes.apk"))
    assertArrayEquals(body, saved.readBytes())
  }

  @Test fun `R2 le credenziali non seguono un rinvio verso un altro host`() = runBlocking {
    val cdn = MockWebServer().apply { start(InetAddress.getByName("127.0.0.1"), 0) }
    try {
      cdn.enqueue(file())
      server.dispatcher = release("http://127.0.0.1:${cdn.port}/cdn/notes.apk?firma=abc")
      val saved = EngineHttp().download("http://localhost:${server.port}/release/notes.apk", File(folder, "notes.apk"), headers = credentials)
      assertArrayEquals(body, saved.readBytes())
      val atCdn = cdn.takeRequest(5, TimeUnit.SECONDS)!!
      assertNull("il CDN non deve vedere il token", atCdn.getHeader("Authorization"))
      assertNull(atCdn.getHeader("Cookie"))
      assertEquals("le altre intestazioni restano", "t1", atCdn.getHeader("X-Traccia"))
    } finally {
      cdn.shutdown()
    }
  }

  @Test fun `R2 un rinvio sullo stesso server tiene le credenziali`() = runBlocking {
    server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse = when {
        request.getHeader("Authorization") != "token s3gr3to" -> MockResponse().setResponseCode(401)
        request.path == "/vecchio/notes.apk" -> MockResponse().setResponseCode(301).setHeader("Location", "/notes.apk")
        else -> file()
      }
    }
    val saved = EngineHttp().download(server.url("/vecchio/notes.apk").toString(), File(folder, "notes.apk"), headers = credentials)
    assertArrayEquals(body, saved.readBytes())
  }

  @Test fun `R2 un rinvio da https a http si rifiuta`() = LocalTls.trusted {
    runBlocking {
      val plain = MockWebServer().apply { start(InetAddress.getByName("127.0.0.1"), 0) }
      val secure = MockWebServer().apply {
        useHttps(LocalTls.serverSockets, false)
        start(InetAddress.getByName("localhost"), 0)
      }
      try {
        plain.enqueue(file())
        secure.dispatcher = release("http://127.0.0.1:${plain.port}/cdn/notes.apk")
        val error = runCatching {
          EngineHttp().download("https://localhost:${secure.port}/release/notes.apk", File(folder, "notes.apk"), headers = credentials)
        }.exceptionOrNull()
        assertNotNull("il rinvio in chiaro e' stato seguito", error)
        assertEquals("il server in chiaro non va nemmeno toccato", 0, plain.requestCount)
        assertTrue(!File(folder, "notes.apk").exists())
      } finally {
        plain.shutdown()
        secure.shutdown()
      }
    }
  }

  @Test fun overlappingDownloadsKeepTheirOwnTemporaryFiles() = runBlocking {
    val target = File(folder, "notes.apk").apply { writeText("versione precedente") }
    val http = EngineHttp()
    server.enqueue(MockResponse().setBody("primo"))
    server.enqueue(MockResponse().setBody("secondo"))
    val started = CompletableDeferred<Unit>()
    val release = CountDownLatch(1)
    val first = async {
      http.download(server.url("/primo").toString(), target) { _, _, _ ->
        started.complete(Unit)
        check(release.await(10, TimeUnit.SECONDS))
      }
    }
    try {
      withTimeout(10_000) { started.await() }
      assertEquals("versione precedente", target.readText())
      http.download(server.url("/secondo").toString(), target)
      assertEquals("secondo", target.readText())
    } finally {
      release.countDown()
    }
    first.await()
    assertEquals("primo", target.readText())
    assertEquals(listOf(target.name), folder.list()!!.toList())
  }

  @Test fun failedReplacementDoesNotDeleteTheDestination() = runBlocking {
    // Un file non può sostituire questa directory con un solo spostamento. Prima il download la cancellava.
    val target = File(folder, "notes.apk").apply { check(mkdir()) }
    server.enqueue(file())
    val failure = runCatching { EngineHttp().download(server.url("/notes.apk").toString(), target) }.exceptionOrNull()
    assertTrue("La directory di destinazione deve restare al suo posto", target.isDirectory)
    assertTrue("Il tentativo deve fallire", failure is IllegalStateException)
    assertEquals(listOf(target.name), folder.list()!!.toList())
  }

  @Test fun `R2 readText non legge un corpo enorme per intero`() = runBlocking {
    server.enqueue(MockResponse().setBody(Buffer().write(ByteArray(9 * 1024 * 1024) { 'a'.code.toByte() })))
    val error = runCatching { EngineHttp().readText(server.url("/manifest.json").toString()) }.exceptionOrNull()
    assertTrue("un manifest di 9 MiB e' passato: $error", error is IllegalStateException)
  }

  @Test fun `R2 readText non legge il corpo di un errore`() = runBlocking {
    // Un corpo d'errore che arriva piano (200 KiB in una ventina di secondi): non serve a niente, non si aspetta.
    server.enqueue(
      MockResponse().setResponseCode(500).setBody(Buffer().write(ByteArray(200 * 1024))).throttleBody(1024, 100, TimeUnit.MILLISECONDS),
    )
    val started = System.nanoTime()
    val error = runCatching { EngineHttp().readText(server.url("/manifest.json").toString()) }.exceptionOrNull()
    val millis = (System.nanoTime() - started) / 1_000_000L
    assertTrue("$error", error is IllegalStateException)
    assertTrue("letto per $millis ms", millis < 5_000L)
  }

  @Test fun `R2 readText legge un manifest normale`() = runBlocking {
    server.enqueue(MockResponse().setBody("""{"versione":"1.0","nota":"è così"}"""))
    assertEquals("""{"versione":"1.0","nota":"è così"}""", EngineHttp().readText(server.url("/manifest.json").toString()))
  }

  // --- FW-10 · get: la lettura con i validatori (ETag, Last-Modified) e il 304 ------------------------------------------

  private val lastModified = "Wed, 21 Oct 2026 07:28:00 GMT"

  /** Il server della config: risponde 304 se il client ha gia' la versione «v1» (per ETag o per data), se no la manda. */
  private fun config() = object : okhttp3.mockwebserver.Dispatcher() {
    override fun dispatch(request: RecordedRequest): MockResponse {
      val fresh = request.getHeader("If-None-Match") == "\"v1\"" || request.getHeader("If-Modified-Since") == lastModified
      return if (fresh) MockResponse().setResponseCode(304).setHeader("ETag", "\"v1\"")
      else MockResponse().setBody("""{"flag":true}""").setHeader("ETag", "\"v1\"").setHeader("Last-Modified", lastModified)
        .addHeader("X-Doppia", "a").addHeader("X-Doppia", "b")
    }
  }

  @Test fun `FW-10 get legge il corpo con ETag, Last-Modified e le intestazioni`() = runBlocking {
    server.dispatcher = config()
    val response = EngineHttp().get(server.url("/config.json").toString())
    assertEquals(200, response.statusCode)
    assertEquals("""{"flag":true}""", response.body)
    assertEquals("\"v1\"", response.etag)
    assertEquals(lastModified, response.lastModified)
    assertFalse(response.notModified)
    // Le intestazioni per nome senza badare alle maiuscole, con tutti i valori, senza la riga di stato.
    assertEquals(listOf("\"v1\""), response.headers["etag"])
    assertEquals(listOf("\"v1\""), response.headers["ETag"])
    assertEquals(listOf("a", "b"), response.headers["x-doppia"])
    assertTrue(response.headers.keys.none { it.isEmpty() })
    val request = server.takeRequest(5, TimeUnit.SECONDS)!!
    assertNull("niente validatori se non li passo", request.getHeader("If-None-Match"))
    assertNull(request.getHeader("If-Modified-Since"))
    assertEquals("application/json", request.getHeader("Accept"))
    assertEquals(EngineHttp.DefaultUserAgent, request.getHeader("User-Agent"))
    // Il corpo e le intestazioni (un Set-Cookie, un token) non finiscono in un log col toString.
    assertFalse(response.toString().contains("flag"))
  }

  @Test fun `FW-10 get manda If-None-Match e If-Modified-Since e un 304 non lancia`() = runBlocking {
    server.dispatcher = config()
    val http = EngineHttp()
    val url = server.url("/config.json").toString()
    val byEtag = http.get(url, ifNoneMatch = "\"v1\"")
    assertEquals(304, byEtag.statusCode)
    assertTrue(byEtag.notModified)
    assertNull("un 304 non ha corpo", byEtag.body)
    assertEquals("\"v1\"", byEtag.etag)
    assertEquals("\"v1\"", server.takeRequest(5, TimeUnit.SECONDS)!!.getHeader("If-None-Match"))

    val byDate = http.get(url, ifModifiedSince = lastModified)
    assertTrue(byDate.notModified)
    assertNull(byDate.body)
    assertEquals(lastModified, server.takeRequest(5, TimeUnit.SECONDS)!!.getHeader("If-Modified-Since"))

    // Una versione vecchia: il server manda quella nuova, intera.
    val changed = http.get(url, ifNoneMatch = "\"v0\"", ifModifiedSince = "Mon, 01 Jan 2024 00:00:00 GMT")
    assertEquals(200, changed.statusCode)
    assertFalse(changed.notModified)
    assertEquals("""{"flag":true}""", changed.body)
    val request = server.takeRequest(5, TimeUnit.SECONDS)!!
    assertEquals("\"v0\"", request.getHeader("If-None-Match"))
    assertEquals("Mon, 01 Jan 2024 00:00:00 GMT", request.getHeader("If-Modified-Since"))
  }

  @Test fun `FW-10 get i validatori passati vincono su quelli negli headers, e l'Accept dell'app resta`() = runBlocking {
    server.dispatcher = config()
    val headers = mapOf("if-none-match" to "\"vecchio\"", "IF-MODIFIED-SINCE" to "ieri", "Accept" to "text/plain", "X-App" to "1")
    EngineHttp().get(server.url("/config.json").toString(), headers, ifNoneMatch = "\"v1\"", ifModifiedSince = lastModified)
    val request = server.takeRequest(5, TimeUnit.SECONDS)!!
    assertEquals(listOf("\"v1\""), request.headers.values("If-None-Match"))
    assertEquals(listOf(lastModified), request.headers.values("If-Modified-Since"))
    assertEquals(listOf("text/plain"), request.headers.values("Accept"))
    assertEquals("1", request.getHeader("X-App"))
  }

  @Test fun `FW-10 get un errore lancia senza leggere il corpo, un corpo enorme si rifiuta`() = runBlocking {
    server.enqueue(MockResponse().setResponseCode(404))
    server.enqueue(
      MockResponse().setResponseCode(500).setBody(Buffer().write(ByteArray(200 * 1024))).throttleBody(1024, 100, TimeUnit.MILLISECONDS),
    )
    server.enqueue(MockResponse().setBody(Buffer().write(ByteArray(9 * 1024 * 1024) { 'a'.code.toByte() })))
    val http = EngineHttp()
    val missing = runCatching { http.get(server.url("/a.json").toString()) }.exceptionOrNull()
    assertTrue("$missing", missing is IllegalStateException && missing.message!!.contains("404"))
    val started = System.nanoTime()
    val broken = runCatching { http.get(server.url("/b.json").toString()) }.exceptionOrNull()
    assertTrue("$broken", broken is IllegalStateException)
    assertTrue("il corpo dell'errore non si aspetta", (System.nanoTime() - started) / 1_000_000L < 5_000L)
    val huge = runCatching { http.get(server.url("/c.json").toString()) }.exceptionOrNull()
    assertTrue("un corpo di 9 MiB e' passato: $huge", huge is IllegalStateException)
  }

  @Test fun `FW-10 get segue i rinvii come download, e le credenziali non vanno a un altro host`() = runBlocking {
    val cdn = MockWebServer().apply { start(InetAddress.getByName("127.0.0.1"), 0) }
    try {
      cdn.dispatcher = config()
      server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
          "/vecchio.json" -> MockResponse().setResponseCode(301).setHeader("Location", "/config.json")
          "/config.json" -> MockResponse().setResponseCode(302).setHeader("Location", "http://127.0.0.1:${cdn.port}/cdn/config.json")
          else -> MockResponse().setResponseCode(404)
        }
      }
      val response = EngineHttp().get(server.url("/vecchio.json").toString(), credentials, ifNoneMatch = "\"v1\"")
      assertTrue("il 304 arriva anche dopo i rinvii", response.notModified)
      val atCdn = cdn.takeRequest(5, TimeUnit.SECONDS)!!
      assertNull("il CDN non deve vedere il token", atCdn.getHeader("Authorization"))
      assertNull(atCdn.getHeader("Cookie"))
      assertEquals("le altre intestazioni restano", "t1", atCdn.getHeader("X-Traccia"))
      assertEquals("il validatore segue il rinvio", "\"v1\"", atCdn.getHeader("If-None-Match"))
      // Sullo stesso server le credenziali restano.
      assertEquals("token s3gr3to", server.takeRequest(5, TimeUnit.SECONDS)!!.getHeader("Authorization"))
      assertEquals("token s3gr3to", server.takeRequest(5, TimeUnit.SECONDS)!!.getHeader("Authorization"))
    } finally {
      cdn.shutdown()
    }
  }

  @Test fun `FW-10 get rifiuta un rinvio da https a http e uno senza Location`() = LocalTls.trusted {
    runBlocking {
      val plain = MockWebServer().apply { start(InetAddress.getByName("127.0.0.1"), 0) }
      val secure = MockWebServer().apply {
        useHttps(LocalTls.serverSockets, false)
        start(InetAddress.getByName("localhost"), 0)
      }
      try {
        plain.dispatcher = config()
        secure.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse =
            if (request.path == "/senza") MockResponse().setResponseCode(302)
            else MockResponse().setResponseCode(302).setHeader("Location", "http://127.0.0.1:${plain.port}/config.json")
        }
        val downgrade = runCatching { EngineHttp().get("https://localhost:${secure.port}/config.json", credentials) }.exceptionOrNull()
        assertTrue("il rinvio in chiaro e' stato seguito: $downgrade", downgrade is IllegalStateException)
        assertEquals("il server in chiaro non va nemmeno toccato", 0, plain.requestCount)
        val nowhere = runCatching { EngineHttp().get("https://localhost:${secure.port}/senza") }.exceptionOrNull()
        assertTrue("$nowhere", nowhere is IllegalStateException && nowhere.message!!.contains("302"))
      } finally {
        plain.shutdown()
        secure.shutdown()
      }
    }
  }

  @Test fun `FW-10 get legge un 204 come corpo vuoto, e readText resta com'era`() = runBlocking {
    server.enqueue(MockResponse().setResponseCode(204))
    server.enqueue(MockResponse().setBody("""{"versione":"1.0"}""").setHeader("ETag", "\"v9\""))
    val empty = EngineHttp().get(server.url("/vuoto").toString())
    assertEquals(204, empty.statusCode)
    assertEquals("", empty.body)
    assertNull(empty.etag)
    assertNull(empty.lastModified)
    assertFalse(empty.notModified)
    assertEquals("""{"versione":"1.0"}""", EngineHttp().readText(server.url("/manifest.json").toString()))
  }

  /** FW-10 · Un finto per le prove dell'app: `get` e' `open` come `readText`, e la risposta si costruisce a mano. */
  @Test fun `FW-10 get si ridefinisce in un finto senza rete`() = runBlocking {
    val fake = object : EngineHttp() {
      override suspend fun get(url: String, headers: Map<String, String>, ifNoneMatch: String?, ifModifiedSince: String?): EngineHttpResponse =
        EngineHttpResponse(304, mapOf("ETag" to listOf("\"v1\"")), null, "\"v1\"", null, notModified = ifNoneMatch == "\"v1\"")
    }
    assertTrue(fake.get("https://example.org/config.json", ifNoneMatch = "\"v1\"").notModified)
    assertEquals(0, server.requestCount)
  }
}

package dev.antigravity.fluidengine.ai.net

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AiHttpCancellationTest {
  @get:Rule val folder = TemporaryFolder()
  private val url = "https://example.invalid"
  private val json = buildJsonObject {}

  @Test fun cancellingGetDisconnectsBlockedIo() = assertCancels { it.getJson(url, emptyMap()) }

  @Test fun cancellingJsonPostDisconnectsBlockedIo() = assertCancels { it.postJson(url, emptyMap(), json) }

  @Test fun cancellingMultipartDisconnectsBlockedIo() {
    val audio = folder.newFile("audio.wav").apply { writeBytes(byteArrayOf(1, 2)) }
    assertCancels { it.postMultipart(url, emptyMap(), emptyMap(), audio, "audio/wav", audio.name) }
  }

  @Test fun cancellingStreamDisconnectsBeforeHeaders() = assertCancels {
    it.postJsonStream(url, emptyMap(), json).collect()
  }

  @Test fun cancellingARequestToASilentServerReturnsBeforeTheReadTimeout() = runBlocking {
    TinyHttpServer().use { server ->
      val request = CompletableDeferred<Unit>()
      val release = CountDownLatch(1)
      server.handle("/silent") { _, response ->
        request.complete(Unit)
        try {
          if (release.await(10, TimeUnit.SECONDS)) response.reply(200, "{}")
        } catch (_: InterruptedException) {
          Thread.currentThread().interrupt()
        }
      }
      val http = AiHttp("test", readTimeoutMillis = 15_000)
      val call = launch { http.postJson("${server.base}/silent", emptyMap(), json) }
      try {
        withTimeout(5_000) { request.await() }
        withTimeout(2_000) { call.cancelAndJoin() }
      } finally {
        release.countDown()
        call.cancelAndJoin()
      }
    }
  }

  private fun assertCancels(request: suspend (AiHttp) -> Unit) = runBlocking {
    val connection = BlockedConnection(URL(url))
    val http = AiHttp("test", 2_000, 30_000, 30_000, Dispatchers.IO) { connection }
    val failure = CompletableDeferred<Throwable?>()
    val call = launch(Dispatchers.IO) {
      failure.complete(runCatching { request(http) }.exceptionOrNull())
    }
    try {
      withTimeout(5_000) { connection.reading.await() }
      withTimeout(2_000) { call.cancelAndJoin() }
      assertTrue(connection.disconnected)
      val cause = failure.await()
      assertTrue("Expected cancellation, got ${cause?.javaClass}", cause is CancellationException)
    } finally {
      connection.disconnect()
      call.cancelAndJoin()
    }
  }

  private class BlockedConnection(url: URL) : HttpURLConnection(url) {
    val reading = CompletableDeferred<Unit>()
    private val released = CountDownLatch(1)
    val disconnected get() = released.count == 0L

    override fun connect() = Unit
    override fun usingProxy() = false
    override fun getOutputStream() = ByteArrayOutputStream()
    override fun disconnect() = released.countDown()

    override fun getResponseCode(): Int {
      reading.complete(Unit)
      check(released.await(readTimeout.toLong(), TimeUnit.MILLISECONDS))
      throw IOException("Disconnected during blocking response read")
    }
  }
}

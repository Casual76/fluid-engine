package dev.antigravity.fluidengine.ai.live

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * P-65a · Il client WebSocket dell'engine contro il WebSocket di un'altra implementazione (OkHttp/MockWebServer), in
 * locale: l'intestazione con la chiave, l'indirizzo pulito, testo e binario nei due sensi, la chiusura col codice, il rifiuto.
 */
class P65aWebSocketTest {
  private val server = MockWebServer()

  @After
  fun stop() = server.shutdown()

  @Test
  fun `apre con la chiave nell'intestazione, parla nei due sensi e chiude col codice del server`() = runBlocking {
    val fromClient = LinkedBlockingQueue<String>()
    var serverSocket: WebSocket? = null
    server.enqueue(
      MockResponse().withWebSocketUpgrade(
        object : WebSocketListener() {
          override fun onOpen(webSocket: WebSocket, response: Response) {
            serverSocket = webSocket
            webSocket.send("""{"setupComplete":{}}""")
            webSocket.send("""{"serverContent":{"turnComplete":true}}""".encodeUtf8()) // binario: Gemini fa anche cosi'
            webSocket.send("x".repeat(70_000)) // lunghezza a 64 bit
          }

          override fun onMessage(webSocket: WebSocket, text: String) {
            fromClient += text
            if (text == "chiudi") webSocket.close(1011, "RESOURCE_EXHAUSTED")
          }

          override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            fromClient += "binario"
          }
        },
      ),
    )
    server.start()
    val url = "ws://${server.hostName}:${server.port}/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
    // In chiaro solo nelle prove locali: il trasporto pubblico rifiuta ws:// con le intestazioni (vedi REV09c).
    val socket = withTimeout(10_000) { LiveWebSocket.connect(url, mapOf("x-goog-api-key" to FAKE_KEY), allowCleartext = true) }

    val request = server.takeRequest(5, TimeUnit.SECONDS)!!
    assertEquals(FAKE_KEY, request.getHeader("x-goog-api-key"))
    assertFalse(request.path!!.contains(FAKE_KEY))
    assertFalse(request.path!!.contains("key="))

    assertEquals("""{"setupComplete":{}}""", withTimeout(5_000) { socket.receive() })
    assertEquals("""{"serverContent":{"turnComplete":true}}""", withTimeout(5_000) { socket.receive() })
    assertEquals(70_000, withTimeout(5_000) { socket.receive() }!!.length)
    val big = "é".repeat(40_000) // 80 000 byte: lunghezza a 64 bit anche in uscita, UTF-8
    socket.send(big)
    assertEquals(big, fromClient.poll(5, TimeUnit.SECONDS))
    socket.send("chiudi")
    assertNull(withTimeout(5_000) { socket.receive() })
    assertEquals(1011, socket.closeCode)
    assertEquals("RESOURCE_EXHAUSTED", socket.closeReason)
    assertTrue(serverSocket != null)
  }

  @Test
  fun `la chiusura del client manda il codice al server`() = runBlocking {
    val closed = LinkedBlockingQueue<Pair<Int, String>>()
    server.enqueue(
      MockResponse().withWebSocketUpgrade(
        object : WebSocketListener() {
          override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            closed += code to reason
            webSocket.close(code, null)
          }
        },
      ),
    )
    server.start()
    val socket = LiveWebSocket.connect("ws://${server.hostName}:${server.port}/ws", emptyMap(), allowCleartext = true)
    socket.close(1000, "fine")
    assertEquals(1000 to "fine", closed.poll(5, TimeUnit.SECONDS))
    assertNull(withTimeout(5_000) { socket.receive() })
  }

  @Test
  fun `un'apertura rifiutata e' LiveHandshakeException col codice HTTP`() = runBlocking {
    server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":{"status":"PERMISSION_DENIED"}}"""))
    server.start()
    try {
      LiveWebSocket.connect("ws://${server.hostName}:${server.port}/ws", mapOf("x-goog-api-key" to FAKE_KEY), allowCleartext = true)
      fail("doveva rifiutare")
    } catch (e: LiveHandshakeException) {
      assertEquals(403, e.httpCode)
      assertTrue(e.body.contains("PERMISSION_DENIED"))
      assertFalse(e.message!!.contains(FAKE_KEY))
    }
  }
}

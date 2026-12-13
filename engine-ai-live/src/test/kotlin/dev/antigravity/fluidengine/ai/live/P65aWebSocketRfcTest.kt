package dev.antigravity.fluidengine.ai.live

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import javax.net.ssl.SSLPeerUnverifiedException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * P-65a, dopo la revisione (R2, R12, R13, R15) · Il client WebSocket contro server scritti a mano o con TLS locale: il nome
 * dell'host, il tetto dei messaggi, il ping in tutti e due i sensi, la risposta alla chiusura, la scrittura ferma.
 * Tempo vero, tetti stretti.
 */
class P65aWebSocketRfcTest {
  private val fast = LiveSocketLimits(
    connectTimeoutMillis = 2_000,
    handshakeTimeoutMillis = 2_000,
    pingIntervalMillis = 300,
    pongTimeoutMillis = 400,
    writeTimeoutMillis = 800,
    maxMessageBytes = 1_024,
    closeGraceMillis = 1_000,
    watchdogTickMillis = 50,
  )

  /** Un server WebSocket minimo: fa la stretta di mano, poi [script] con l'ingresso e l'uscita. */
  private class RawServer(private val script: (InputStream, OutputStream) -> Unit) : AutoCloseable {
    val server = ServerSocket().apply { bind(InetSocketAddress(InetAddress.getLoopbackAddress(), 0)) }
    val port: Int get() = server.localPort
    @Volatile var accepted: Socket? = null
    private val thread = Thread {
      runCatching {
        val s = server.accept()
        accepted = s
        val input = s.getInputStream()
        var key = ""
        while (true) {
          val line = readLine(input)
          if (line.isEmpty()) break
          if (line.lowercase().startsWith("sec-websocket-key:")) key = line.substringAfter(':').trim()
        }
        val accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray()))
        s.getOutputStream().write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n\r\n".toByteArray())
        s.getOutputStream().flush()
        script(input, s.getOutputStream())
      }
    }.apply { isDaemon = true; start() }

    private fun readLine(input: InputStream): String {
      val sb = StringBuilder()
      while (true) {
        val c = input.read()
        if (c < 0 || c == '\n'.code) break
        if (c != '\r'.code) sb.append(c.toChar())
      }
      return sb.toString()
    }

    override fun close() {
      runCatching { accepted?.close() }
      runCatching { server.close() }
    }
  }

  /** Un frame letto dal server: il codice e il contenuto gia' smascherato. */
  private fun readFrame(input: InputStream): Pair<Int, ByteArray> {
    val b0 = input.read()
    val b1 = input.read()
    var len = (b1 and 0x7F).toLong()
    if (len == 126L) len = ((input.read() shl 8) or input.read()).toLong()
    else if (len == 127L) { len = 0; repeat(8) { len = (len shl 8) or input.read().toLong() } }
    val mask = ByteArray(4).also { input.readNBytes(it, 0, 4) }
    val payload = ByteArray(len.toInt()).also { input.readNBytes(it, 0, it.size) }
    for (i in payload.indices) payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
    return (b0 and 0x0F) to payload
  }

  private fun frame(op: Int, payload: ByteArray, fin: Boolean = true): ByteArray {
    val out = ByteArrayOutputStream()
    out.write((if (fin) 0x80 else 0x00) or op)
    when {
      payload.size < 126 -> out.write(payload.size)
      else -> { out.write(126); out.write(payload.size ushr 8); out.write(payload.size and 0xFF) }
    }
    out.write(payload)
    return out.toByteArray()
  }

  @Test
  fun `il ping del server riceve un pong con lo stesso contenuto`() = runBlocking {
    val pongs = LinkedBlockingQueue<Pair<Int, ByteArray>>()
    RawServer { input, output ->
      output.write(frame(0x9, "ciao-ping".toByteArray()))
      output.flush()
      pongs += readFrame(input)
      Thread.sleep(2_000)
    }.use { server ->
      val socket = LiveWebSocket.connect("ws://127.0.0.1:${server.port}/", emptyMap(), limits = fast.copy(pingIntervalMillis = 60_000))
      val (op, payload) = pongs.poll(3, TimeUnit.SECONDS)!!
      assertEquals(0xA, op)
      assertArrayEquals("ciao-ping".toByteArray(), payload)
      socket.close()
    }
  }

  @Test
  fun `la chiusura del server riceve la risposta di chiusura col suo codice`() = runBlocking {
    val reply = LinkedBlockingQueue<Pair<Int, ByteArray>>()
    RawServer { input, output ->
      output.write(frame(0x8, byteArrayOf(0x03, 0xF3.toByte()) + "quota".toByteArray())) // 1011
      output.flush()
      reply += readFrame(input)
      Thread.sleep(1_000)
    }.use { server ->
      val socket = LiveWebSocket.connect("ws://127.0.0.1:${server.port}/", emptyMap(), limits = fast.copy(pingIntervalMillis = 60_000))
      assertNull(withTimeout(3_000) { socket.receive() })
      assertEquals(1011, socket.closeCode)
      val (op, payload) = reply.poll(3, TimeUnit.SECONDS)!!
      assertEquals(0x8, op)
      assertArrayEquals(byteArrayOf(0x03, 0xF3.toByte()), payload.copyOf(2))
    }
  }

  @Test
  fun `una rete muta che non risponde ai ping chiude il canale con 1006`() = runBlocking {
    RawServer { _, _ -> Thread.sleep(10_000) }.use { server ->
      val socket = LiveWebSocket.connect("ws://127.0.0.1:${server.port}/", emptyMap(), limits = fast)
      val closed = withTimeoutOrNull(3_000) { socket.receive(); true }
      assertNotNull("senza pong il canale doveva chiudersi", closed)
      assertEquals(1006, socket.closeCode)
    }
  }

  @Test
  fun `un server che risponde ai ping tiene il canale aperto`() = runBlocking {
    RawServer { input, output ->
      runCatching {
        while (true) {
          val (op, payload) = readFrame(input)
          if (op == 0x9) {
            output.write(frame(0xA, payload))
            output.flush()
          }
        }
      }
    }.use { server ->
      val socket = LiveWebSocket.connect("ws://127.0.0.1:${server.port}/", emptyMap(), limits = fast)
      val early = withTimeoutOrNull(2_000) { socket.receive() }
      assertNull(early)
      assertNull("il canale si e' chiuso pur rispondendo ai ping", socket.closeCode)
      socket.close()
    }
  }

  @Test
  fun `un messaggio oltre il tetto chiude con 1009 e non arriva`() = runBlocking {
    RawServer { _, output ->
      output.write(frame(0x1, ByteArray(2_000) { 'x'.code.toByte() }))
      output.flush()
      Thread.sleep(2_000)
    }.use { server ->
      val socket = LiveWebSocket.connect("ws://127.0.0.1:${server.port}/", emptyMap(), limits = fast.copy(pingIntervalMillis = 60_000))
      assertNull(withTimeout(3_000) { socket.receive() })
      assertEquals(1009, socket.closeCode)
    }
  }

  @Test
  fun `una scrittura ferma oltre il tetto chiude il canale`() = runBlocking {
    RawServer { _, _ -> Thread.sleep(15_000) }.use { server ->
      server.server.receiveBufferSize = 4096
      val socket = LiveWebSocket.connect("ws://127.0.0.1:${server.port}/", emptyMap(), limits = fast.copy(pingIntervalMillis = 60_000))
      val writer = CoroutineScope(Dispatchers.IO).launch { runCatching { repeat(5_000) { socket.send("x".repeat(60_000)) } } }
      val closed = withTimeoutOrNull(6_000) { socket.receive(); true }
      writer.cancel()
      assertNotNull("la scrittura ferma non ha chiuso il canale", closed)
      assertEquals(1006, socket.closeCode)
    }
  }

  // ── TLS: il nome dell'host ─────────────────────────────────────────────────────────────────────────────────────

  private val root = HeldCertificate.Builder().certificateAuthority(0).commonName("radice di prova").build()

  private fun tlsServer(hostInCertificate: String): MockWebServer {
    val cert = HeldCertificate.Builder().signedBy(root).addSubjectAlternativeName(hostInCertificate).build()
    val server = MockWebServer()
    server.useHttps(HandshakeCertificates.Builder().heldCertificate(cert).build().sslSocketFactory(), false)
    server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
      override fun onOpen(webSocket: WebSocket, response: Response) {
        webSocket.send("pronto")
      }

      // La risposta alla chiusura: senza, lo spegnimento del server aspetta il flusso e a volte scade.
      override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        webSocket.close(code, null)
      }
    }))
    server.start(InetAddress.getByName("localhost"), 0)
    return server
  }

  /** Il client si fida della radice di prova; il verificatore dice sempre si': resta solo il controllo del nome del TLS. */
  private val trusting = LiveTls(
    socketFactory = HandshakeCertificates.Builder().addTrustedCertificate(root.certificate).build().sslSocketFactory(),
    hostnameVerifier = { _, _ -> true },
  )

  @Test
  fun `wss con un certificato dell'host giusto si apre`() = runBlocking {
    val server = tlsServer("localhost")
    try {
      val socket = LiveWebSocket.connect("wss://localhost:${server.port}/ws", mapOf("x-goog-api-key" to FAKE_KEY), tls = trusting)
      assertEquals("pronto", withTimeout(5_000) { socket.receive() })
      socket.close()
      assertNull(withTimeout(5_000) { socket.receive() }) // chiuso davvero, coi due frame di chiusura
    } finally {
      server.shutdown()
    }
  }

  @Test
  fun `wss con un certificato di un altro host non si apre (e la chiave non parte)`() = runBlocking {
    val server = tlsServer("altro.example")
    try {
      LiveWebSocket.connect("wss://localhost:${server.port}/ws", mapOf("x-goog-api-key" to FAKE_KEY), tls = trusting)
      fail("il certificato non e' di localhost: doveva rifiutare")
    } catch (e: SSLException) {
      assertTrue(server.requestCount == 0)
    } finally {
      server.shutdown()
    }
  }

  @Test
  fun `il trasporto pubblico accetta ws in chiaro solo verso il telefono e senza intestazioni`() {
    for (url in listOf("ws://example.com/", "ws://127.example.com/", "ws://127.0.0.example/", "http://127.0.0.1/", "ftp://x/")) {
      val result = runCatching { runBlocking { LiveTransport.Default.connect(url, emptyMap()) } }
      assertTrue("$url: ${result.exceptionOrNull()}", result.exceptionOrNull() is IllegalArgumentException)
    }
  }

  // ── Ricontrollo (F3, M1 A2/B2) ────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `F3 - chiudere mentre arrivano frame o con la coda piena non fa sfuggire ClosedSendChannelException`() = runBlocking {
    val uncaught = CopyOnWriteArrayList<Throwable>()
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught += e }
    try {
      // Caso 1: il server manda un flusso fitto (BufferedInputStream ha gia' molti frame in memoria) mentre finish() chiude.
      repeat(10) {
        val started = CountDownLatch(1)
        val stop = java.util.concurrent.atomic.AtomicBoolean(false)
        RawServer { _, output ->
          runCatching {
            val batch = ByteArrayOutputStream().apply {
              val payload = "m".toByteArray()
              repeat(200) { write(frame(0x1, payload)) }
            }.toByteArray()
            started.countDown()
            while (!stop.get()) {
              output.write(batch)
              output.flush()
            }
          }
        }.use { server ->
          val socket = LiveWebSocket.connect(
            "ws://127.0.0.1:${server.port}/",
            emptyMap(),
            limits = fast.copy(pingIntervalMillis = 60_000, closeGraceMillis = 15),
          )
          assertTrue(started.await(3, TimeUnit.SECONDS))
          // Legge alcuni frame cosi' readLoop sta girando a pieno regime dentro BufferedInputStream.
          repeat(10) { withTimeout(3_000) { socket.receive() } }
          socket.close()
          withTimeout(3_000) {
            while (socket.receive() != null) { /* drena fino alla chiusura */ }
          }
          stop.set(true)
          Thread.sleep(15)
        }
      }
      // Caso 2: la coda in arrivo (256) e' piena e readLoop e' sospesa in inbox.send(text) quando arriva close().
      repeat(5) {
        val flooded = CountDownLatch(1)
        RawServer { _, output ->
          runCatching {
            val payload = "m".toByteArray()
            repeat(300) { output.write(frame(0x1, payload)) }
            output.flush()
            flooded.countDown()
            Thread.sleep(2_000)
          }
        }.use { server ->
          val socket = LiveWebSocket.connect(
            "ws://127.0.0.1:${server.port}/",
            emptyMap(),
            limits = fast.copy(pingIntervalMillis = 60_000, closeGraceMillis = 15),
          )
          assertTrue(flooded.await(3, TimeUnit.SECONDS))
          Thread.sleep(25)
          socket.close()
          withTimeout(3_000) {
            while (socket.receive() != null) { /* svuota */ }
          }
          Thread.sleep(10)
        }
      }
      assertTrue("eccezioni sfuggite dallo scope del WebSocket: $uncaught", uncaught.isEmpty())
    } finally {
      Thread.setDefaultUncaughtExceptionHandler(previous)
    }
  }

  @Test
  fun `M1 A2 - wss con un hostnameVerifier che rifiuta non si apre (e la chiave non parte)`() = runBlocking {
    val server = tlsServer("localhost")
    val rejecting = LiveTls(
      socketFactory = trusting.socketFactory,
      hostnameVerifier = { _, _ -> false },
    )
    try {
      LiveWebSocket.connect("wss://localhost:${server.port}/ws", mapOf("x-goog-api-key" to FAKE_KEY), tls = rejecting)
      fail("hostnameVerifier ha detto no: doveva rifiutare")
    } catch (e: SSLPeerUnverifiedException) {
      assertEquals(0, server.requestCount)
    } finally {
      server.shutdown()
    }
  }

  @Test
  fun `M1 B2 - un messaggio frammentato oltre il tetto in somma chiude con 1009 e non arriva`() = runBlocking {
    RawServer { _, output ->
      val chunk = ByteArray(600) { 'a'.code.toByte() } // 600 <= 1024 singolo, ma 600 + 600 = 1200 > 1024 in somma
      output.write(frame(0x1, chunk, fin = false))
      output.write(frame(0x0, chunk, fin = true))
      output.flush()
      Thread.sleep(2_000)
    }.use { server ->
      val socket = LiveWebSocket.connect("ws://127.0.0.1:${server.port}/", emptyMap(), limits = fast.copy(pingIntervalMillis = 60_000))
      assertNull(withTimeout(3_000) { socket.receive() })
      assertEquals(1009, socket.closeCode)
    }
  }
}

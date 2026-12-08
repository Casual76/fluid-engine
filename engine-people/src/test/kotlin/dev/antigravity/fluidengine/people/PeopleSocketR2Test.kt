package dev.antigravity.fluidengine.people

import dev.antigravity.fluidengine.people.client.PeopleAuth
import dev.antigravity.fluidengine.people.client.PeopleSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R2 · Il canale aperto senza tempo di lettura (`PeopleSocket`): se la rete muore in silenzio (niente chiusura, niente
 * «pong»), la lettura restava appesa per sempre e il canale sembrava vivo. Ora scade dopo due ping e mezzo.
 */
class PeopleSocketR2Test {
  @Test fun aTrustedCertificateForAnotherHostIsRejectedBeforeAuthorization() {
    val certificate = HeldCertificate.Builder().addSubjectAlternativeName("another.example").build()
    val serverTls = HandshakeCertificates.Builder().heldCertificate(certificate).build()
    val clientTls = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
    val previous = SSLContext.getDefault()
    SSLContext.setDefault(clientTls.sslContext())
    try {
      MockWebServer().use { server ->
        server.useHttps(serverTls.sslSocketFactory(), false)
        server.enqueue(MockResponse().setResponseCode(401))
        server.start()
        var authorizationRequested = false
        val url = server.url("/v1/casella/ws").toString().replace("https://", "wss://")
        val channel = PeopleSocket(url, PeopleAuth {
          authorizationRequested = true
          ""
        }, "1.0.0")

        assertThrows(SSLException::class.java) { runBlocking { channel.run {} } }
        assertFalse(authorizationRequested)
        assertNull(server.takeRequest(200, TimeUnit.MILLISECONDS))
      }
    } finally {
      SSLContext.setDefault(previous)
    }
  }

  @Test
  fun `un canale che non risponde piu ai ping si chiude da solo`() = runBlocking {
    val server = MockWebServer()
    val opened = CountDownLatch(1)
    // Un server che apre il canale e poi tace: come una rete morta senza chiudere niente.
    server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
      override fun onOpen(webSocket: WebSocket, response: Response) {
        opened.countDown()
      }
    }))
    server.start()
    try {
      val url = server.url("/v1/casella/ws").toString().replace("http://", "ws://")
      val ch = PeopleSocket(url, PeopleAuth { "tok_prova" }, "1.0.0", pingEveryMillis = 200)
      val run = async(Dispatchers.IO) { ch.run { } }
      assertTrue(opened.await(5, TimeUnit.SECONDS))
      val closed = withTimeout(5_000) { run.await() }
      assertEquals(1006, closed.code)
    } finally {
      server.shutdown()
    }
  }
}

package dev.antigravity.fluidengine.account.sync

import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * R39.1 · E-209 (Pampa Archive) · Il server dell'account non deve sapere che telefono si usa. Senza uno `User-Agent` proprio
 * `HttpURLConnection` manda quello di Android, che contiene versione del sistema, modello e build.
 */
class R391E209UserAgentTest {
  @Test fun laRichiestaNonDiceIlTelefono() {
    val seen = ArrayList<String>()
    ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
      val answer = thread(isDaemon = true) {
        server.accept().use { socket ->
          val reader = socket.getInputStream().bufferedReader()
          while (true) seen += reader.readLine()?.takeIf { it.isNotEmpty() } ?: break
          socket.getOutputStream().run { write("HTTP/1.1 200 OK\r\ncontent-length: 2\r\nconnection: close\r\n\r\n{}".toByteArray()); flush() }
        }
      }
      val response = runBlocking { PampaHttp.Default.execute("http://127.0.0.1:${server.localPort}", PampaHttpRequest("GET", "/v1/prefs")) }
      answer.join(5_000)
      assertEquals(200, response.status)
    }
    assertEquals(listOf("FluidEngine-Account/1"), seen.filter { it.startsWith("User-Agent:", ignoreCase = true) }.map { it.substringAfter(':').trim() })
  }
}

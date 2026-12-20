package dev.antigravity.fluidengine.account.host.server

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * R39.1 · E-209 (Pampa Archive) · Il server dell'account non deve sapere che telefono si usa. Senza uno `User-Agent` proprio
 * `HttpURLConnection` manda quello di Android, che contiene versione del sistema, modello e build.
 */
class R391E209UserAgentTest {
  @Test fun laRichiestaNonDiceIlTelefono() {
    MockWebServer().use { server ->
      server.enqueue(MockResponse().setBody("{}"))
      server.start()
      runBlocking { UrlConnectionHttp.execute(server.url("/").toString(), ServerRequest("GET", "/v1/account")) }
      assertEquals(listOf("FluidEngine-Account/1"), server.takeRequest().headers.values("User-Agent"))
    }
  }
}

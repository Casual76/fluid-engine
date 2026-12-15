package dev.antigravity.fluidengine.net

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test

class R39FW21ReadTextTest {
  private fun verifica(headers: Map<String, String>, expected: String) = runBlocking {
    MockWebServer().use { server ->
      server.enqueue(MockResponse().setBody("avviso"))
      val body = EngineHttp().readText(server.url("/feed").toString(), headers)
      assertEquals("avviso", body)
      val request = checkNotNull(server.takeRequest(5, TimeUnit.SECONDS))
      assertEquals(listOf(expected), request.headers.values("Accept"))
    }
  }

  @Test fun conservaIlFormatoDelFeed() =
    verifica(mapOf("Accept" to "application/atom+xml"), "application/atom+xml")

  @Test fun accettaAncheIlNomeMinuscolo() =
    verifica(mapOf("accept" to "text/plain, application/xml;q=0.8"), "text/plain, application/xml;q=0.8")

  @Test fun senzaAcceptRestaJson() =
    verifica(mapOf("Accept-Language" to "it"), "application/json")
}

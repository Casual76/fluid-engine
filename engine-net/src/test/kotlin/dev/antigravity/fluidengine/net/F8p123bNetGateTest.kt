package dev.antigravity.fluidengine.net

import java.io.File
import java.net.InetAddress
import java.nio.file.Files
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.123b (P-02, M-15) · Una domanda non fidata di Aria (il segno `FluidUntrusted` nel contesto) non apre la rete
 * dell'engine: ne' una lettura (anche quella con i validatori, FW-10) ne' un download partono, e il server non riceve
 * niente.
 */
class F8p123bNetGateTest {

  @Test fun `niente rete in una domanda non fidata`() = runBlocking {
    val server = MockWebServer().apply { start(InetAddress.getByName("127.0.0.1"), 0) }
    try {
      server.enqueue(MockResponse().setBody("""{"ok":true}"""))
      val url = server.url("/raccogli").toString()
      val target = File(Files.createTempDirectory("f8p123b").toFile(), "pagina.bin")
      val refused = mutableListOf<String>()
      withContext(untrustedMark(refused)) {
        assertTrue(runCatching { EngineHttp().readText(url) }.exceptionOrNull() is SecurityException)
        assertTrue(runCatching { EngineHttp().download(url, target) }.exceptionOrNull() is SecurityException)
        // FW-10 · anche la lettura con i validatori.
        assertTrue(runCatching { EngineHttp().get(url, ifNoneMatch = "\"v1\"") }.exceptionOrNull() is SecurityException)
      }
      assertEquals("il server non ha ricevuto niente", 0, server.requestCount)
      assertFalse(target.exists())
      assertEquals(listOf("Network rete", "Network rete", "Network rete"), refused)

      // Fuori dal segno, come prima.
      assertEquals("""{"ok":true}""", EngineHttp().readText(url))
    } finally {
      server.shutdown()
    }
  }
}

/** F8.123b · Il segno di una domanda non fidata, per riflessione (sulla base la classe non c'e'). */
private fun untrustedMark(refused: MutableList<String>): CoroutineContext {
  val cls = runCatching { Class.forName("dev.antigravity.fluidengine.foundation.FluidUntrusted") }.getOrNull()
    ?: throw AssertionError("FluidUntrusted non c'e'")
  val onRefused: (Any?, Any?) -> Unit = { use, what -> synchronized(refused) { refused += "$use $what" } }
  return cls.constructors.first { it.parameterCount == 5 }.newInstance("dev.prova.posta", "dev.prova.posta.ai.tools", "Sigillo1", false, onRefused) as CoroutineContext
}

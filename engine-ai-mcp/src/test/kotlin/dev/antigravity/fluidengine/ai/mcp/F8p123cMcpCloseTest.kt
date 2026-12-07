package dev.antigravity.fluidengine.ai.mcp

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.123c (P-02, M-15) · Anche la chiusura di un connettore e' un uso: da una domanda non fidata di Aria `close()` si
 * ferma prima della rete e prima di toccare la sessione. Il server non vede la richiesta di chiusura e la sessione, fuori
 * dal segno, si usa ancora.
 */
class F8p123cMcpCloseTest {

  @Test fun `close da una domanda non fidata non chiude e non manda niente`() = runBlocking {
    val server = McpMemoryServer(
      listOf(McpMemoryTool(McpToolInfo("eventi", title = "Eventi", description = "gli eventi", inputSchema = McpMemoryServer.schema())) { McpMemoryServer.text("eventi: oggi") }),
      title = "Calendario finto",
    )
    val client = McpClient(server)
    client.connect()
    val before = server.log.toList()
    val refused = mutableListOf<String>()
    withContext(closeMark(refused)) {
      assertTrue("close si ferma", runCatching { client.close() }.exceptionOrNull() is SecurityException)
    }
    assertEquals("il server non ha visto niente", before, server.log.toList())
    assertEquals(listOf("Connector connettore"), refused)

    // Fuori dal segno la sessione di prima va ancora, senza una nuova apertura.
    assertEquals("eventi: oggi", (client.callTool("eventi", JsonObject(emptyMap())).content.single() as McpContent.Text).text)
    assertTrue("nessuna nuova apertura: ${server.log}", server.log.drop(before.size).none { it.contains("initialize") })
  }
}

/** F8.123c · Il segno, per riflessione: col costruttore della c (con `tools`) o con quello della v2. */
private fun closeMark(refused: MutableList<String>): CoroutineContext {
  val cls = runCatching { Class.forName("dev.antigravity.fluidengine.foundation.FluidUntrusted") }.getOrNull()
    ?: throw AssertionError("FluidUntrusted non c'e'")
  val onRefused: (Any?, Any?) -> Unit = { use, what -> synchronized(refused) { refused += "$use $what" } }
  val five = cls.constructors.firstOrNull { it.parameterCount == 5 }
  return (
    five?.newInstance("dev.prova.posta", "dev.prova.posta.ai.tools", "Sigillo1", false, onRefused)
      ?: cls.constructors.first { it.parameterCount == 4 }.newInstance("dev.prova.posta", "dev.prova.posta.ai.tools", "Sigillo1", onRefused)
    ) as CoroutineContext
}

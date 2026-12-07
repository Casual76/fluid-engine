package dev.antigravity.fluidengine.ai.mcp

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.123b (P-02, M-15) · Una domanda non fidata di Aria (il segno `FluidUntrusted` nel contesto) non usa connettori:
 * il cliente MCP si ferma prima di aprire la sessione o di chiamare uno strumento, e il server non vede niente.
 */
class F8p123bMcpGateTest {

  private fun server() = McpMemoryServer(
    listOf(
      McpMemoryTool(McpToolInfo("eventi", title = "Eventi", description = "gli eventi", inputSchema = McpMemoryServer.schema("quando" to "il giorno"))) { args ->
        McpMemoryServer.text("eventi: ${args["quando"]?.let { (it as JsonPrimitive).content } ?: "oggi"}")
      },
    ),
    title = "Calendario finto",
  )

  @Test fun `nessun connettore in una domanda non fidata, nemmeno per aprire la sessione`() = runBlocking {
    val server = server()
    val client = McpClient(server)
    val refused = mutableListOf<String>()
    withContext(untrustedMark(refused)) {
      assertTrue(runCatching { client.connect() }.exceptionOrNull() is SecurityException)
      assertTrue(runCatching { client.callTool("eventi", JsonObject(emptyMap())) }.exceptionOrNull() is SecurityException)
    }
    assertTrue("il server non ha visto niente: ${server.log}", server.log.isEmpty())
    assertEquals(listOf("Connector connettore", "Connector connettore"), refused)

    // Fuori dal segno il connettore va come prima.
    client.connect()
    assertEquals("eventi: oggi", (client.callTool("eventi", JsonObject(emptyMap())).content.single() as McpContent.Text).text)
  }

  @Test fun `una sessione gia' aperta non si usa da una domanda non fidata`() = runBlocking {
    val server = server()
    val client = McpClient(server)
    client.connect()
    val before = server.log.size
    val refused = mutableListOf<String>()
    withContext(untrustedMark(refused)) {
      assertTrue(runCatching { client.callTool("eventi", JsonObject(emptyMap())) }.exceptionOrNull() is SecurityException)
      assertTrue(runCatching { client.listTools() }.exceptionOrNull() is SecurityException)
    }
    assertEquals(before, server.log.size)
  }
}

/** F8.123b · Il segno di una domanda non fidata, per riflessione (sulla base la classe non c'e'). */
private fun untrustedMark(refused: MutableList<String>): CoroutineContext {
  val cls = runCatching { Class.forName("dev.antigravity.fluidengine.foundation.FluidUntrusted") }.getOrNull()
    ?: throw AssertionError("FluidUntrusted non c'e'")
  val onRefused: (Any?, Any?) -> Unit = { use, what -> synchronized(refused) { refused += "$use $what" } }
  return cls.constructors.first { it.parameterCount == 5 }.newInstance("dev.prova.posta", "dev.prova.posta.ai.tools", "Sigillo1", false, onRefused) as CoroutineContext
}

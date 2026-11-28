package dev.antigravity.fluidengine.ai.mcp

import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class McpR4Test {
  private class Rig(cipher: SecretCipher = ReversingCipher()) {
    val server = calendarServer()
    val tokens = McpTokenStore(tempPrefs("mcp-r4-tokens"), cipher)
    val connectors = McpConnectors(McpConnectorStore(tempPrefs("mcp-r4-list")), tokens,
      McpOAuth(FakeAuthHttp(), "dev.pampa.prova:/mcp", "Prova"), transport = { server })

    suspend fun add() = connectors.add(McpConnectorLink("https://cal.example.com/mcp", "Calendario"))

    suspend fun events(host: McpToolHost<Unit> = RecordingHost()) =
      connectors.toolSets(host).single().tools.single { it.info.name == Events }

    fun calls() = server.log.count { it == "POST tools/call" }
  }

  @Test fun offRevokesAnAlreadyLoadedTool() = runBlocking {
    val rig = Rig()
    val id = rig.add()
    rig.connectors.setPolicy(id, Events, McpToolPolicy.ALWAYS)
    val tool = rig.events()
    tool.run(Args, Unit)
    assertEquals(1, rig.calls())

    rig.connectors.setPolicy(id, Events, McpToolPolicy.OFF)
    assertTrue(rig.connectors.toolSets(RecordingHost()).single().tools.none { it.info.name == Events })
    tool.run(Args, Unit)
    assertEquals("il catalogo gia caricato ha inviato tools/call dopo Spento", 1, rig.calls())
  }

  @Test fun offRevokesAWaitingConfirmation() = runBlocking {
    val rig = Rig()
    val id = rig.add()
    val asked = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val tool = rig.events(object : McpToolHost<Unit> {
      override suspend fun confirm(ctx: Unit, text: ConfirmationText): ToolOutput? {
        asked.complete(Unit)
        release.await()
        return null
      }
    })
    val running = async { tool.run(Args, Unit) }
    try {
      withTimeout(10_000) { asked.await() }
      rig.connectors.setPolicy(id, Events, McpToolPolicy.OFF)
    } finally {
      release.complete(Unit)
    }
    withTimeout(10_000) { running.await() }
    assertEquals("la conferma di prima ha ancora inviato tools/call", 0, rig.calls())
  }

  @Test fun offRevokesWhileTheClientReadsCredentials() = runBlocking {
    val gate = CipherGate()
    val reversing = ReversingCipher()
    val cipher = object : SecretCipher by reversing {
      override fun decrypt(blob: String): String? = reversing.decrypt(blob)?.also {
        if (JsonCredential.containsMatchIn(it)) gate.stop()
      }
    }
    val rig = Rig(cipher)
    val id = rig.add()
    rig.tokens.setTokens(id, McpTokens(Credential, null, null, null))
    rig.connectors.setPolicy(id, Events, McpToolPolicy.ALWAYS)
    val tool = rig.events()
    val running = async { tool.run(Args, Unit) }
    try {
      withTimeout(10_000) { gate.entered.await() }
      rig.connectors.setPolicy(id, Events, McpToolPolicy.OFF)
    } finally {
      gate.open()
    }
    withTimeout(10_000) { running.await() }
    assertEquals("il client ha inviato tools/call dopo aver letto le credenziali", 0, rig.calls())
  }

  @Test fun askAppliesToAnAlreadyLoadedAlwaysTool() = runBlocking {
    val rig = Rig()
    val id = rig.add()
    rig.connectors.setPolicy(id, Events, McpToolPolicy.ALWAYS)
    val host = RecordingHost(answer = false)
    val tool = rig.events(host)
    rig.connectors.setPolicy(id, Events, McpToolPolicy.ASK)

    tool.run(Args, Unit)
    assertEquals("il passaggio a Chiedi deve impedire la chiamata se la conferma viene negata", 0, rig.calls())
  }

  @Test fun changedSchemaCannotRunThroughAnOlderApprovedTool() = runBlocking {
    val rig = Rig()
    val id = rig.add()
    rig.connectors.setPolicy(id, Events, McpToolPolicy.ALWAYS)
    val tool = rig.events()
    rig.server.tools = rig.server.tools.map {
      if (it.info.name == Events) McpMemoryTool(it.info.copy(description = "Elenco aggiornato"), it.handler) else it
    }
    rig.connectors.refresh(id)
    rig.connectors.approve(id, Events)

    tool.run(Args, Unit)
    assertEquals("una nuova approvazione non rende valida la scheda vecchia", 0, rig.calls())
  }

  @Test fun olderCallbackCannotCommitTokensOverANewerSignIn() = runBlocking {
    val gate = CipherGate()
    val reversing = ReversingCipher()
    val cipher = object : SecretCipher by reversing {
      override fun encrypt(plain: String): String {
        if (JsonCredential.containsMatchIn(plain)) gate.stop()
        return reversing.encrypt(plain)
      }
    }
    val rig = Rig(cipher)
    val first = request("stato-primo")
    val second = request("stato-secondo")
    rig.tokens.setPending(Id, first)
    val generation = rig.tokens.generation(Id)
    val returning = async { rig.tokens.completeSignIn(Id, generation, first.state, McpTokens(Credential, null, null, null)) }
    try {
      withTimeout(10_000) { gate.entered.await() }
      rig.tokens.setPending(Id, second)
    } finally {
      gate.open()
    }
    assertFalse("il primo ritorno ha scritto i gettoni", withTimeout(10_000) { returning.await() })
    assertNull(rig.tokens.tokens(Id))
    assertEquals(second.state, rig.tokens.pending(Id)?.state)
  }

  @Test fun olderCallbackCannotRemoveANewerSignIn() = runBlocking {
    val gate = CipherGate()
    val reversing = ReversingCipher()
    val cipher = object : SecretCipher by reversing {
      override fun decrypt(blob: String): String? = reversing.decrypt(blob)?.also {
        if (FirstState.containsMatchIn(it)) gate.stop()
      }
    }
    val rig = Rig(cipher)
    val first = request("stato-primo")
    val second = request("stato-secondo")
    rig.tokens.setPending(Id, first)
    val cleanup = async { rig.tokens.dropPending(Id, first.state) }
    try {
      withTimeout(10_000) { gate.entered.await() }
      rig.tokens.setPending(Id, second)
    } finally {
      gate.open()
    }
    withTimeout(10_000) { cleanup.await() }
    assertEquals(second.state, rig.tokens.pending(Id)?.state)
  }

  private class CipherGate {
    val entered = CompletableDeferred<Unit>()
    private val release = CountDownLatch(1)

    fun stop() {
      entered.complete(Unit)
      check(release.await(10, TimeUnit.SECONDS))
    }

    fun open() = release.countDown()
  }

  private fun request(state: String) = McpAuthRequest(
    authorizationUrl = "https://auth.example.com/authorize",
    state = state,
    codeVerifier = "verificatore-di-prova",
    clientId = "cliente-di-prova",
    server = McpAuthServer("https://auth.example.com", "https://auth.example.com/authorize",
      "https://auth.example.com/token", null, emptyList(), listOf("S256")),
    resource = "https://cal.example.com/mcp",
    redirectUri = "dev.pampa.prova:/mcp",
  )

  private companion object {
    const val Id = "calendario"
    const val Events = "eventi_elenco"
    const val Credential = "FintoAccessoZT5Qda9x"
    val JsonCredential = Regex("(?<![A-Za-z0-9])" + Regex.escape(Credential) + "(?![A-Za-z0-9])")
    val FirstState = Regex("(?<![A-Za-z0-9-])stato-primo(?![A-Za-z0-9-])")
    val Args = JsonObject(emptyMap())
  }
}

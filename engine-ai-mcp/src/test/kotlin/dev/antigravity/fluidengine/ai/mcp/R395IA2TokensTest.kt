package dev.antigravity.fluidengine.ai.mcp

import dev.antigravity.fluidengine.ai.keys.SecretCipher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * R39.5 · IA-2 · Una cifratura che **lancia** dice «adesso non lo so» (il Keystore che non risponde), non «questo testo non
 * si legge più»: l'accesso a un connettore resta com'è, e la pagina dei connettori non cade.
 */
class R395IA2TokensTest {
  private class BusyCipher(private val real: ReversingCipher = ReversingCipher()) : SecretCipher by real {
    var busy = false
    override fun decrypt(blob: String): String? {
      if (busy) throw IllegalStateException("il Keystore non risponde")
      return real.decrypt(blob)
    }
  }

  @Test fun `il Keystore che non risponde non cancella l'accesso e non fa cadere chi lo legge`() = runBlocking {
    val cipher = BusyCipher()
    val tokens = McpTokenStore(tempPrefs("ia2-t"), cipher)
    val server = calendarServer().apply { requiredToken = "accesso-1" }
    val connectors = McpConnectors(McpConnectorStore(tempPrefs("ia2-c")), tokens, McpOAuth(FakeAuthHttp(), "app:/mcp", "Prova"), transport = { server })
    val id = connectors.add(McpConnectorLink("https://mcp.example.com/mcp", "NAS"))
    tokens.setTokens(id, McpTokens("accesso-1", "rinnovo-1", null, null))

    cipher.busy = true
    assertNull(tokens.tokens(id))
    assertNull(tokens.client(id))
    assertEquals("adesso non si entra", McpConnectorStatus.NEEDS_SIGN_IN, connectors.refresh(id))

    cipher.busy = false
    assertEquals("rinnovo-1", tokens.tokens(id)?.refreshToken)
    assertEquals("e da qui si entra da soli", McpConnectorStatus.READY, connectors.refresh(id))
  }
}

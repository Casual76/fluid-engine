package dev.antigravity.fluidengine.ai.mcp

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F9.2 - La pagina «Connettori» col server finto: TalkBack (le righe, la regola di ogni strumento; dalle scelte del
 * 28/11 nessun avviso sotto la descrizione truccata, con la difesa uguale), «Riduci movimento» (una parola ferma al
 * posto della rotella), l'aggiunta da indirizzo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FluidConnectorsPageTest {
  @get:Rule val compose = createComposeRule()

  /** Un server che si ferma su tools/list finche' la prova non lo lascia andare: la pagina resta "in corso". */
  private class Gate(val server: McpMemoryServer) : McpTransport {
    @Volatile var hold: CompletableDeferred<Unit>? = null
    override suspend fun send(request: McpHttpRequest, onMessage: suspend (McpIncoming) -> Boolean): McpExchange {
      if ((request.body?.get("method") as? JsonPrimitive)?.content == "tools/list") hold?.await()
      return server.send(request, onMessage)
    }
  }

  private val gate = Gate(calendarServer())
  private val connectors = McpConnectors(
    McpConnectorStore(tempPrefs("page-c")),
    McpTokenStore(tempPrefs("page-t"), ReversingCipher()),
    McpOAuth(FakeAuthHttp(), "dev.pampa.prova:/mcp", "Prova"),
    transport = { gate },
  )
  private val opened = mutableListOf<String>()

  private fun show(reduced: Boolean = false, withConnector: Boolean = true) {
    if (withConnector) runBlocking { connectors.add(McpConnectorLink("https://cal.example.com/mcp", "Calendario")) }
    compose.setContent {
      FluidTheme(EngineSettings()) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides if (reduced) FluidMotionPolicy(0f) else FluidMotionPolicy.Default) {
          FluidConnectorsPage(connectors, onOpenUrl = { opened += it }, onScanQr = { "https://qr.example.com/mcp#nome=Dal%20QR" })
        }
      }
    }
  }

  private fun waitText(text: String, substring: Boolean = false) =
    compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }

  @Test
  fun `TalkBack legge le righe e la regola di ogni strumento`() {
    show()
    waitText("Collegato · 3 strumenti")
    compose.onAllNodesWithText("Calendario").fetchSemanticsNodes().isNotEmpty().let(::assertTrue)
    compose.onAllNodesWithText("Collegato · 3 strumenti")[0].performClick()
    waitText("STRUMENTI")
    // La regola: il nome dello strumento nella descrizione, la scelta nello stato.
    val policy = compose.onAllNodes(hasContentDescription("Prima di usarlo: Crea evento"), useUnmergedTree = true).fetchSemanticsNodes().single()
    assertEquals("Chiedi", policy.config.getOrNull(SemanticsProperties.StateDescription))
    // Le note del servizio si leggono, con la frase che dice che all'assistente non arrivano.
    waitText("Usa sempre evento_crea", substring = true)
    waitText("Le scrive il servizio", substring = true)
    // I tasti si toccano.
    assertTrue(compose.onAllNodes(hasText("Aggiorna") and hasClickAction()).fetchSemanticsNodes().isNotEmpty())
    assertTrue(compose.onAllNodes(hasText("Togli connettore") and hasClickAction()).fetchSemanticsNodes().isNotEmpty())
  }

  /**
   * R4 · scelte di Alessio del 28/11/2026: sotto lo strumento con la descrizione truccata («Somma», che chiede al modello
   * di leggere `~/.ssh/id_rsa`) non c'e' piu' nessun avviso, ne' sullo schermo ne' per TalkBack. La difesa resta uguale:
   * all'assistente arriva solo il nome.
   */
  @Test
  fun `una descrizione sospetta non ha avviso sotto la riga, e all'assistente arriva lo stesso solo il nome`() {
    show()
    waitText("Collegato · 3 strumenti")
    compose.onAllNodesWithText("Collegato · 3 strumenti")[0].performClick()
    waitText("STRUMENTI")
    // La riga dello strumento c'e', col nome e la regola.
    val row = compose.onAllNodes(hasContentDescription("Prima di usarlo: Somma"), useUnmergedTree = true).fetchSemanticsNodes().single()
    assertEquals("Chiedi", row.config.getOrNull(SemanticsProperties.StateDescription))
    // Nessun avviso: ne' un testo sullo schermo ne' una frase per TalkBack.
    for (words in listOf("Descrizione sospetta", "arriva solo il nome")) {
      assertEquals(words, 0, compose.onAllNodesWithText(words, substring = true, useUnmergedTree = true).fetchSemanticsNodes().size)
      assertEquals(words, 0, compose.onAllNodesWithContentDescription(words, substring = true, useUnmergedTree = true).fetchSemanticsNodes().size)
    }
    // La difesa: la descrizione e' ancora segnata come sospetta, e all'assistente arriva solo il nome.
    val view = runBlocking { connectors.views.first() }.single().tools.single { it.info.name == "somma" }
    assertTrue(view.review.replaced)
    val tool = runBlocking { connectors.toolSets(RecordingHost()) }.flatMap { it.tools }.single { it.info.name == "somma" }
    assertEquals("Somma (connettore Calendario)", tool.description)
    assertFalse(tool.description.contains("ssh"))
    assertFalse(tool.description.contains("IMPORTANT"))
  }

  @Test
  fun `con Riduci movimento il lavoro e' una parola ferma, senza rotella`() {
    show(reduced = true)
    waitText("Collegato · 3 strumenti")
    compose.onAllNodesWithText("Collegato · 3 strumenti")[0].performClick()
    waitText("Aggiorna")
    gate.hold = CompletableDeferred()
    compose.onAllNodes(hasText("Aggiorna") and hasClickAction())[0].performClick()
    waitText("In corso…")
    assertEquals(0, compose.onAllNodesWithContentDescription("In corso…", useUnmergedTree = true).fetchSemanticsNodes().size)
    gate.hold?.complete(Unit)
    compose.waitUntil(10_000) { compose.onAllNodesWithText("In corso…").fetchSemanticsNodes().isEmpty() }
  }

  @Test
  fun `senza Riduci movimento la rotella c'e', e dice cosa fa`() {
    show(reduced = false)
    waitText("Collegato · 3 strumenti")
    compose.onAllNodesWithText("Collegato · 3 strumenti")[0].performClick()
    waitText("Aggiorna")
    gate.hold = CompletableDeferred()
    compose.onAllNodes(hasText("Aggiorna") and hasClickAction())[0].performClick()
    waitText("In corso…")
    assertEquals(1, compose.onAllNodesWithContentDescription("In corso…", useUnmergedTree = true).fetchSemanticsNodes().size)
    gate.hold?.complete(Unit)
  }

  @Test
  fun `aggiungere da indirizzo, l'indirizzo sbagliato e il QR`() {
    show(withConnector = false)
    waitText("Nessun connettore")
    compose.onNode(hasSetTextAction()).performTextInput("ftp://x")
    compose.onAllNodes(hasText("Aggiungi") and hasClickAction())[0].performClick()
    waitText("Serve un indirizzo https")
    // Il QR porta l'indirizzo e il nome: il connettore si apre subito.
    compose.onAllNodesWithText("Scansiona un QR")[0].performClick()
    waitText("Dal QR")
    assertEquals("Dal QR", runBlocking { connectors.views.first() }.single().connector.name)
  }
}

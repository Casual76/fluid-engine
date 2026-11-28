package dev.antigravity.fluidengine.ai.mcp

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R4 · W5 D1 - Il dettaglio di un connettore con 100 strumenti (il tetto dell'engine e' 128, [McpClient.MAX_TOOLS]): la
 * lista e' pigra, un elemento per strumento, e la regola di ognuno e' una riga col valore scritto a destra e il pop-up al
 * tocco (`FluidPickerRow`, come le impostazioni di iOS), senza un controllo di vetro per riga. Col codice di prima si
 * componevano 100 segmentati di vetro («Chiedi / Sempre / Spento») mentre lo schermo ne mostrava 3.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FluidConnectorsR4Test {
  @get:Rule val compose = createComposeRule()

  /** Cento strumenti, uno su due di sola lettura secondo il servizio, con una descrizione di una riga o due. */
  private val server = McpMemoryServer(
    List(100) { i ->
      McpMemoryTool(
        McpToolInfo(
          "strumento_$i", "Strumento $i",
          "Lo strumento numero $i del servizio: legge o cambia qualcosa, con una descrizione di una riga o due come quelle vere.",
          McpMemoryServer.schema("a" to "un valore"), McpToolAnnotations(readOnlyHint = i % 2 == 0),
        ),
      ) { McpMemoryServer.text("ok") }
    },
    name = "grande", title = "Grande",
  )

  private val connectors = McpConnectors(
    McpConnectorStore(tempPrefs("r4-c")),
    McpTokenStore(tempPrefs("r4-t"), ReversingCipher()),
    McpOAuth(FakeAuthHttp(), "dev.pampa.prova:/mcp", "Prova"),
    transport = { server },
  )

  /** Il nodo della regola di uno strumento: TalkBack lo chiama «Prima di usarlo: <strumento>». */
  private val rule = SemanticsMatcher("la regola di uno strumento") { node ->
    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith("Prima di usarlo: ") } == true
  }

  /** La pagina con l'host dei modali (il pop-up della regola ci passa), e il dettaglio aperto. Il tempo dell'apertura. */
  private fun openDetail(): Long {
    runBlocking { connectors.add(McpConnectorLink("https://grande.example.com/mcp", "Grande")) }
    compose.setContent {
      FluidTheme(EngineSettings()) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            FluidConnectorsPage(connectors, onOpenUrl = {}, onScanQr = { null })
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    val status = "Collegato · 100 strumenti"
    compose.waitUntil(20_000) { compose.onAllNodesWithText(status).fetchSemanticsNodes().isNotEmpty() }
    compose.waitForIdle()
    val started = System.nanoTime()
    compose.onAllNodesWithText(status)[0].performClick()
    compose.waitUntil(20_000) { compose.onAllNodesWithText("STRUMENTI").fetchSemanticsNodes().isNotEmpty() }
    compose.waitForIdle()
    return (System.nanoTime() - started) / 1_000_000
  }

  @Test
  fun `cento strumenti - si compongono solo le righe in vista, e la regola e' un elenco a discesa`() {
    val millis = openDetail()
    val composed = compose.onAllNodes(rule, useUnmergedTree = true).fetchSemanticsNodes()
    val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
    val inView = composed.count { it.boundsInRoot != Rect.Zero && it.boundsInRoot.overlaps(screen) }
    println("R4 D1 strumenti=100: regole composte=${composed.size}, nello schermo=$inView, apertura del dettaglio $millis ms (JVM, solo per confronto)")
    // Lo schermo ne mostra una manciata; la lista pigra compone quelle e al piu' una o due in anticipo.
    assertTrue("si compongono ${composed.size} regole su 100 (nello schermo $inView): la lista non e' pigra", composed.size <= 20)
    assertTrue("nessuna regola nello schermo", inView >= 1)
    // Ogni regola e' una riga che si apre in un pop-up (un elenco a discesa per TalkBack), con la regola come stato.
    for (node in composed) {
      assertEquals(Role.DropdownList, node.config.getOrNull(SemanticsProperties.Role))
    }
    assertEquals("Chiedi", composed.first().config.getOrNull(SemanticsProperties.StateDescription))
  }

  @Test
  fun `la regola dell'ultimo strumento si sceglie dal pop-up, e Sempre c'e' solo per chi legge e basta`() {
    openDetail()
    // L'ultimo strumento cambia dati, secondo il servizio: le scelte sono Chiedi e Spento.
    val last = hasContentDescription("Prima di usarlo: Strumento 99")
    compose.onNode(hasScrollToIndexAction()).performScrollToNode(last)
    compose.waitForIdle()
    compose.onNode(last, useUnmergedTree = true).performClick()
    compose.waitForIdle()
    assertTrue("il pop-up non si e' aperto", compose.onAllNodesWithText("Spento").fetchSemanticsNodes().isNotEmpty())
    assertTrue("Sempre per uno strumento che scrive", compose.onAllNodesWithText("Sempre").fetchSemanticsNodes().isEmpty())
    compose.onAllNodesWithText("Spento")[0].performClick()
    compose.waitUntil(10_000) {
      runBlocking { connectors.views.first() }.single().tools.single { it.info.name == "strumento_99" }.policy == McpToolPolicy.OFF
    }
    // La riga dice la regola nuova.
    compose.waitUntil(10_000) {
      compose.onAllNodes(last and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Spento"), useUnmergedTree = true)
        .fetchSemanticsNodes().isNotEmpty()
    }
    // E il penultimo, che legge e basta, ha anche Sempre.
    val reader = hasContentDescription("Prima di usarlo: Strumento 98")
    compose.onNode(hasScrollToIndexAction()).performScrollToNode(reader)
    compose.waitForIdle()
    compose.onNode(reader, useUnmergedTree = true).performClick()
    compose.waitForIdle()
    assertTrue("Sempre manca per uno strumento che legge e basta", compose.onAllNodesWithText("Sempre").fetchSemanticsNodes().isNotEmpty())
  }

  /**
   * R4, seconda consegna (risposta di Alessio alla domanda 1): la riga di uno strumento non mostra niente del servizio se
   * non un nome breve e umano. Il titolo leggibile se il servizio lo dà, altrimenti il nome tecnico reso leggibile; mai la
   * descrizione, né sullo schermo né per TalkBack (che legge il nome e la regola). La descrizione resta per il modello.
   */
  @Test
  fun `la riga dice il nome dello strumento e la regola, mai la descrizione del servizio`() {
    server.tools = listOf(
      McpMemoryTool(
        McpToolInfo(
          "calendar_list_events", null, "Elenca gli eventi del calendario fra due date, con il luogo e le persone invitate.",
          McpMemoryServer.schema("da" to "inizio"), McpToolAnnotations(readOnlyHint = true),
        ),
      ) { McpMemoryServer.text("ok") },
      server.tools[1],
    )
    runBlocking { connectors.add(McpConnectorLink("https://calendario.example.com/mcp", "Calendario")) }
    compose.setContent { FluidTheme(EngineSettings()) { FluidConnectorsPage(connectors, onOpenUrl = {}, onScanQr = { null }) } }
    val status = "Collegato · 2 strumenti"
    compose.waitUntil(20_000) { compose.onAllNodesWithText(status).fetchSemanticsNodes().isNotEmpty() }
    compose.onAllNodesWithText(status)[0].performClick()
    compose.waitUntil(20_000) { compose.onAllNodesWithText("STRUMENTI").fetchSemanticsNodes().isNotEmpty() }
    compose.waitForIdle()
    // Nessun pezzo della descrizione del servizio, in nessun nodo (testo o descrizione per TalkBack).
    val described = SemanticsMatcher("la descrizione del servizio") { node ->
      val texts = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
        node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
      texts.any { "Elenca gli eventi" in it || "Lo strumento numero" in it || "secondo il servizio" in it }
    }
    assertEquals(emptyList<String>(), compose.onAllNodes(described, useUnmergedTree = true).fetchSemanticsNodes().map { it.config.toString() })
    // Il nome: il titolo del servizio, o il nome tecnico reso leggibile («calendar_list_events» → «Calendar list events»).
    val readable = compose.onAllNodes(hasContentDescription("Prima di usarlo: Calendar list events"), useUnmergedTree = true).fetchSemanticsNodes().single()
    assertEquals(listOf("Prima di usarlo: Calendar list events"), readable.config.getOrNull(SemanticsProperties.ContentDescription))
    assertEquals("Chiedi", readable.config.getOrNull(SemanticsProperties.StateDescription))
    val titled = compose.onAllNodes(hasContentDescription("Prima di usarlo: Strumento 1"), useUnmergedTree = true).fetchSemanticsNodes().single()
    assertEquals(listOf("Prima di usarlo: Strumento 1"), titled.config.getOrNull(SemanticsProperties.ContentDescription))
    assertTrue(compose.onAllNodesWithText("calendar_list_events").fetchSemanticsNodes().isEmpty())
  }

  @Test
  fun `il nome di uno strumento - il titolo del servizio, o il nome tecnico reso leggibile senza inventare`() {
    assertEquals("Calendar list events", mcpReadableToolName("calendar_list_events"))
    assertEquals("Get HTTP status", mcpReadableToolName("getHTTPStatus"))
    assertEquals("Search files", mcpReadableToolName("search-files"))
    assertEquals("Repo issues list v2", mcpReadableToolName("repo.issues/list_v2"))
    assertEquals("___", mcpReadableToolName("___"))
    val schema = McpMemoryServer.schema()
    // Il titolo dello strumento vince su quello delle annotazioni, e tutti e due sul nome tecnico.
    assertEquals("Eventi", mcpToolDisplayName(McpToolInfo("eventi_elenco", "Eventi", "d", schema, McpToolAnnotations(title = "Altro"))))
    assertEquals("Altro", mcpToolDisplayName(McpToolInfo("eventi_elenco", null, "d", schema, McpToolAnnotations(title = "Altro"))))
    assertEquals("Eventi elenco", mcpToolDisplayName(McpToolInfo("eventi_elenco", " ", "d", schema)))
    // Breve: un titolo lungo finisce coi puntini a ToolNameChars caratteri.
    val long = mcpToolDisplayName(McpToolInfo("x", "Un titolo lunghissimo che il servizio ha scritto per spiegare tutto", "d", schema))
    assertEquals(ToolNameChars, long.length)
    assertTrue(long.endsWith("…"))
  }

  @Test
  fun `due strumenti con lo stesso nome non fanno cadere la lista`() {
    // Un servizio sbagliato (o ostile) manda due strumenti col nome uguale: le chiavi delle righe restano diverse.
    server.tools = listOf(server.tools[0], server.tools[0], server.tools[1])
    runBlocking { connectors.add(McpConnectorLink("https://doppio.example.com/mcp", "Doppio")) }
    compose.setContent { FluidTheme(EngineSettings()) { FluidConnectorsPage(connectors, onOpenUrl = {}, onScanQr = { null }) } }
    val status = "Collegato · 3 strumenti"
    compose.waitUntil(20_000) { compose.onAllNodesWithText(status).fetchSemanticsNodes().isNotEmpty() }
    compose.onAllNodesWithText(status)[0].performClick()
    compose.waitUntil(20_000) { compose.onAllNodesWithText("STRUMENTI").fetchSemanticsNodes().isNotEmpty() }
    compose.waitForIdle()
    assertEquals(2, compose.onAllNodes(hasContentDescription("Prima di usarlo: Strumento 0"), useUnmergedTree = true).fetchSemanticsNodes().size)
    // Il numero sta prima del nome: «1:a» non diventa la seconda «a».
    val view = { name: String -> McpToolView(server.tools[0].info.copy(name = name), McpToolReview("", "", emptySet()), McpToolPolicy.ASK, null) }
    assertEquals(listOf("tool:1:a", "tool:2:a", "tool:1:1:a"), toolKeys(listOf(view("a"), view("a"), view("1:a"))))
  }
}

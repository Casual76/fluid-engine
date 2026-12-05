package dev.antigravity.fluidengine.ai.mcp

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R5 · C3 · La pagina «Connettori» e il dettaglio di un connettore, coi rilievi della review R5:
 *
 * - **W3 Opus 2**: la pagina diceva «Nessun connettore» prima di aver letto la lista (il valore iniziale vuoto si disegna
 *   sempre), e una ricreazione dentro un connettore passava dalla lista, col titolo grande che cambiava;
 * - **W3 Opus 3**: una regola cambiata mentre la pagina lavorava («Aggiorna» con la rete lenta) si perdeva in silenzio, e
 *   cosi' un «Approva»: sono scritture locali, non aspettano la rete;
 * - **W3 Opus 6**: «3 strumenti» due volte, nel sottotitolo e nel titolo della sezione;
 * - **W3 Opus 7**, con la scelta B di Alessio del 29/11: le righe degli strumenti senza icona (solo il nome e la regola,
 *   come le liste di interruttori di iOS), col nome che comincia dove comincia il testo delle card;
 * - **«Esci» rosso** (scelta B di Alessio del 29/11, come «Esci» dall'account in iOS), «Entra» e «Aggiorna» no;
 * - **Muse 4, W4 Opus 4, W4 Sol 6**: «Aggiorna» rientrato rispetto al resto della card; e «Togli connettore» come una riga
 *   di testo rosso, con la conferma che sopravvive alla ricreazione (la regola dei modali dell'engine).
 *
 * Le catture (chiaro e scuro, formato telefono) vanno in `build/c3-catture/` (o nella cartella della proprieta'
 * `c3.catture`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FluidConnectorsC3Test {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  /**
   * Le preferenze in memoria (R7-C5): come un DataStore vero ogni aggiornamento passa uno alla volta e parte dal valore
   * lasciato dal precedente (nessuna scrittura persa), ma senza un file. Le prove di questa pagina usavano un DataStore su
   * un file temporaneo, e Windows lo puo' tenere bloccato per un attimo quando il PC e' carico: la R5 ha gia' visto una
   * prova di questa pagina cadere con «Il file e' utilizzato da un altro processo». Quello che la pagina deve fare con le
   * scritture locali non dipende dal disco; il DataStore vero lo provano le prove degli archivi (`McpConnectorsTest`,
   * `McpR3Test`, `FluidConnectorsR4Test`).
   */
  private class MemoryPrefs : DataStore<Preferences> {
    private val state = MutableStateFlow<Preferences>(emptyPreferences())
    private val turn = Mutex()
    override val data: Flow<Preferences> = state
    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
      turn.withLock { transform(state.value).also { state.value = it } }
  }

  /** Le preferenze dei connettori, con un cancello sulla lettura: chiuso, la lista non arriva (il DataStore lento). */
  private class GatedPrefs(private val inner: DataStore<Preferences>) : DataStore<Preferences> {
    @Volatile var gate: CompletableDeferred<Unit>? = null
    override val data: Flow<Preferences> = flow {
      gate?.await()
      emitAll(inner.data)
    }
    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = inner.updateData(transform)
  }

  /** Un server che si ferma su tools/list finche' la prova non lo lascia andare: la pagina resta "in corso". */
  private class Gate(val server: McpMemoryServer) : McpTransport {
    @Volatile var hold: CompletableDeferred<Unit>? = null
    override suspend fun send(request: McpHttpRequest, onMessage: suspend (McpIncoming) -> Boolean): McpExchange {
      if ((request.body?.get("method") as? JsonPrimitive)?.content == "tools/list") hold?.await()
      return server.send(request, onMessage)
    }
  }

  /** Un servizio con strumenti di argomenti diversi (il calendario, la posta, i conti, la casa): per le catture. */
  private val varied = McpMemoryServer(
    listOf(
      McpToolInfo("eventi_elenco", "Eventi", "Gli eventi.", McpMemoryServer.schema(), McpToolAnnotations(readOnlyHint = true)),
      McpToolInfo("posta_leggi", "Leggi la posta", "La posta.", McpMemoryServer.schema(), McpToolAnnotations(readOnlyHint = true)),
      McpToolInfo("somma", "Somma", "Somma due numeri.", McpMemoryServer.schema(), McpToolAnnotations(readOnlyHint = true)),
      McpToolInfo("luci_accendi", "Accendi le luci", "Le luci di casa.", McpMemoryServer.schema()),
    ).map { info -> McpMemoryTool(info) { McpMemoryServer.text("ok") } },
    name = "servizio", title = "Servizio",
  )

  /**
   * L'orologio dei connettori (R7-C5): avanza di mille a ogni lettura e non dipende dall'ora vera. L'ora dell'ultima
   * lettura (`refreshedAtMillis`) cambia solo quando un «Aggiorna» scrive nel connettore: le prove la usano per sapere che
   * ha scritto, senza aspettare un testo o un tempo.
   */
  private val ticks = AtomicLong(1_000_000L)

  private val calendar = calendarServer()
  private val gate = Gate(calendar)
  private val prefs = GatedPrefs(MemoryPrefs())
  private val tokens = McpTokenStore(MemoryPrefs(), ReversingCipher())
  private val connectors = McpConnectors(
    McpConnectorStore(prefs),
    tokens,
    McpOAuth(FakeAuthHttp(), "dev.pampa.prova:/mcp", "Prova"),
    transport = { url -> if ("servizio" in url) varied else gate },
    clock = { ticks.addAndGet(1_000L) },
  )

  private var dark by mutableStateOf(false)

  /** I colori del tema della pagina, letti in composizione: per controllare la tinta delle righe d'azione. */
  private var error = Color.Unspecified
  private var accent = Color.Unspecified

  @Composable
  private fun Page() {
    key(dark) {
      FluidTheme(EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)) {
        error = MaterialTheme.colorScheme.error
        accent = MaterialTheme.colorScheme.primary
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            FluidConnectorsPage(connectors, onOpenUrl = {}, onScanQr = { null })
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
  }

  private fun addCalendar(): String = runBlocking { connectors.add(McpConnectorLink("https://cal.example.com/mcp", "Calendario")) }

  private fun count(text: String, substring: Boolean = false) =
    compose.onAllNodesWithText(text, substring = substring, useUnmergedTree = true).fetchSemanticsNodes().size

  /**
   * Il limite delle attese su una condizione (R7-C5): le prove aspettano che qualcosa accada e vanno avanti appena accade,
   * quindi il limite non fa durare di piu' una prova che va bene; serve solo a non restare appesi se qualcosa si rompe, e
   * sta largo perche' un PC carico (il lotto intero) non lo faccia scattare prima del tempo.
   */
  private val conditionTimeoutMillis = 60_000L

  private fun waitText(text: String, substring: Boolean = false) =
    compose.waitUntil(conditionTimeoutMillis) { compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }

  /** L'ora dell'ultima lettura del calendario: cambia solo quando un «Aggiorna» ha scritto. */
  private fun refreshedAt(): Long? = runBlocking { connectors.views.first() }.single().connector.refreshedAtMillis

  /** «In corso…» sparito: la pagina ha finito di aspettare l'«Aggiorna» lento. */
  private fun waitIdleWorking() =
    compose.waitUntil(conditionTimeoutMillis) { compose.onAllNodesWithText("In corso…").fetchSemanticsNodes().isEmpty() }

  private fun openDetail(status: String = "Collegato · 3 strumenti") {
    waitText(status)
    compose.onAllNodesWithText(status)[0].performClick()
    waitText("STRUMENTI")
    compose.waitForIdle()
  }

  private fun policyOf(tool: String): McpToolPolicy =
    runBlocking { connectors.views.first() }.single().tools.single { it.info.name == tool }.policy

  // ---- W3 Opus 2 ---------------------------------------------------------------------------------------------------

  @Test fun `la pagina non dice Nessun connettore prima di aver letto la lista`() {
    addCalendar()
    prefs.gate = CompletableDeferred()
    compose.setContent { Page() }
    compose.waitForIdle()
    assertEquals("«Nessun connettore» prima della lista vera", 0, count("Nessun connettore"))
    assertEquals(0, count("Aggiungine uno", substring = true))
    prefs.gate!!.complete(Unit)
    waitText("Collegato · 3 strumenti")
    assertEquals(0, count("Nessun connettore"))
  }

  @Test fun `una ricreazione dentro un connettore non passa dalla lista`() {
    addCalendar()
    val restore = StateRestorationTester(compose)
    restore.setContent { Page() }
    openDetail()
    prefs.gate = CompletableDeferred()
    restore.emulateSavedInstanceStateRestore()
    compose.waitForIdle()
    assertEquals("dopo la ricreazione la pagina e' tornata alla lista", 0, count("Connettori"))
    assertEquals(0, count("Nessun connettore"))
    assertTrue("il titolo del connettore manca durante la lettura", count("Calendario") > 0)
    prefs.gate!!.complete(Unit)
    waitText("STRUMENTI")
    assertEquals(0, count("Connettori"))
  }

  // ---- W3 Opus 3 ---------------------------------------------------------------------------------------------------

  @Test fun `una regola cambiata mentre Aggiorna lavora si salva`() {
    addCalendar()
    compose.setContent { Page() }
    openDetail()
    val before = refreshedAt()
    gate.hold = CompletableDeferred()
    compose.onAllNodes(hasText("Aggiorna") and hasClickAction())[0].performClick()
    waitText("In corso…")
    compose.onNode(hasContentDescription("Prima di usarlo: Crea evento"), useUnmergedTree = true).performClick()
    compose.waitForIdle()
    compose.onAllNodesWithText("Spento")[0].performClick()
    compose.waitUntil(conditionTimeoutMillis) { policyOf("evento_crea") == McpToolPolicy.OFF }
    // «Aggiorna» e' ancora fermo sul server: la regola e' stata salvata mentre lavorava, non dopo.
    assertEquals("«Aggiorna» non ha ancora scritto niente", before, refreshedAt())
    gate.hold?.complete(Unit)
    // «Aggiorna» ha scritto quando l'ora di lettura cambia: la regola si controlla da qui, non prima (il testo «In corso…»
    // puo' sparire prima della scrittura, e allora la prova controllerebbe un connettore che l'aggiornamento non ha ancora toccato).
    compose.waitUntil(conditionTimeoutMillis) { refreshedAt() != before }
    waitIdleWorking()
    assertEquals("l'aggiornamento finito non rimette la regola di prima", McpToolPolicy.OFF, policyOf("evento_crea"))
  }

  @Test fun `Approva mentre Aggiorna lavora approva`() {
    val id = addCalendar()
    calendar.tools = calendar.tools + McpMemoryTool(
      McpToolInfo("evento_sposta", "Sposta evento", "Sposta un evento.", McpMemoryServer.schema("quando" to "AAAA-MM-GG HH:MM")),
    ) { McpMemoryServer.text("spostato") }
    runBlocking { connectors.refresh(id) }
    compose.setContent { Page() }
    openDetail("Collegato · 4 strumenti")
    val before = refreshedAt()
    gate.hold = CompletableDeferred()
    compose.onAllNodes(hasText("Aggiorna") and hasClickAction())[0].performClick()
    waitText("In corso…")
    compose.onAllNodes(hasText("Approva") and hasClickAction())[0].performClick()
    compose.waitUntil(conditionTimeoutMillis) { runBlocking { connectors.views.first() }.single().connector.approvals.containsKey("evento_sposta") }
    assertEquals("«Aggiorna» non ha ancora scritto niente", before, refreshedAt())
    gate.hold?.complete(Unit)
    compose.waitUntil(conditionTimeoutMillis) { refreshedAt() != before }
    waitIdleWorking()
    assertTrue(runBlocking { connectors.views.first() }.single().connector.approvals.containsKey("evento_sposta"))
  }

  // ---- W3 Opus 6 e 7 -----------------------------------------------------------------------------------------------

  @Test fun `il numero degli strumenti si dice una volta sola`() {
    addCalendar()
    compose.setContent { Page() }
    openDetail()
    assertEquals("«3 strumenti» anche nel titolo della sezione", 0, count("3 strumenti"))
    assertTrue(count("Collegato · 3 strumenti") > 0)
  }

  private fun window(): Bitmap {
    val window = compose.activity.window
    val view = window.decorView
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = PixelCopy.ERROR_UNKNOWN
    compose.runOnIdle {
      PixelCopy.request(window, android.graphics.Rect(0, 0, view.width, view.height), bitmap, { result = it }, Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    return bitmap
  }

  /** Il colore di [text] nella sua riga: quello della tinta del titolo (lo span), se c'e'. */
  private fun tint(text: String): Color? = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().first()
    .config[SemanticsProperties.Text].first().spanStyles.firstOrNull()?.item?.color

  @Test fun `gli strumenti non hanno icona, e il nome comincia dove comincia il testo delle card`() {
    addCalendar()
    compose.setContent { Page() }
    openDetail()
    val dp = compose.density.density
    val start = compose.onAllNodesWithText("Usa sempre evento_crea", substring = true, useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot.left
    for (name in listOf("Eventi", "Crea evento", "Somma")) {
      // Il nodo del testo, non quello della riga intera (anche la riga del pop-up porta il nome): il piu' a destra.
      val left = compose.onAllNodesWithText(name, useUnmergedTree = true).fetchSemanticsNodes().maxOf { it.boundsInRoot.left }
      assertTrue("«$name» comincia a ${left / dp} dp, il testo della card a ${start / dp} dp: c'e' ancora l'icona", abs(left - start) <= 1.5f * dp)
    }
  }

  @Test fun `Esci e' rosso, Entra e Aggiorna hanno l'accento`() {
    val id = addCalendar()
    runBlocking { tokens.setTokens(id, McpTokens("gettone-di-prova", null, null, null)) }
    compose.setContent { Page() }
    openDetail()
    waitText("Esci")
    assertEquals("«Esci» non e' rosso", error, tint("Esci"))
    assertEquals(accent, tint("Aggiorna"))
    compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Togli connettore"))
    assertEquals(error, tint("Togli connettore"))
    // Fuori: «Entra» col colore dell'accento.
    runBlocking { connectors.signOut(id) }
    compose.waitUntil(10_000) { compose.onAllNodesWithText("Entra").fetchSemanticsNodes().isNotEmpty() }
    assertEquals(accent, tint("Entra"))
  }

  // ---- Muse 4, W4 Opus 4, W4 Sol 6 e «Togli connettore» -----------------------------------------------------------

  @Test fun `Aggiorna e Togli connettore cominciano dove comincia il testo delle card`() {
    addCalendar()
    compose.setContent { Page() }
    openDetail()
    val start = compose.onAllNodesWithText("Usa sempre evento_crea", substring = true, useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot.left
    val refresh = compose.onAllNodesWithText("Aggiorna", useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot.left
    val dp = compose.density.density
    assertTrue("«Aggiorna» comincia a ${refresh / dp} dp, il testo della card a ${start / dp} dp", abs(refresh - start) <= 1.5f * dp)
    compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Togli connettore"))
    compose.waitForIdle()
    val remove = compose.onAllNodesWithText("Togli connettore", useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot.left
    assertTrue("«Togli connettore» comincia a ${remove / dp} dp, il testo della card a ${start / dp} dp", abs(remove - start) <= 1.5f * dp)
  }

  @Test fun `la conferma di Togli connettore sopravvive alla ricreazione, e Togli toglie`() {
    addCalendar()
    val restore = StateRestorationTester(compose)
    restore.setContent { Page() }
    openDetail()
    compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Togli connettore"))
    compose.onAllNodes(hasText("Togli connettore") and hasClickAction())[0].performClick()
    waitText("Togliere il connettore?", substring = true)
    restore.emulateSavedInstanceStateRestore()
    compose.waitUntil(5_000) { compose.onAllNodesWithText("Togliere il connettore?", substring = true).fetchSemanticsNodes().isNotEmpty() }
    compose.onAllNodes(hasText("Togli") and hasClickAction())[0].performClick()
    compose.waitUntil(10_000) { runBlocking { connectors.views.first() }.isEmpty() }
    waitText("Nessun connettore")
  }

  // ---- Le catture --------------------------------------------------------------------------------------------------

  private val out by lazy { File(System.getProperty("c3.catture") ?: "build/c3-catture").also { it.mkdirs() } }

  private fun save(name: String) {
    compose.waitForIdle()
    FileOutputStream(File(out, "$name.png")).use { window().compress(Bitmap.CompressFormat.PNG, 100, it) }
    println("C3 cattura ${File(out, "$name.png").absolutePath}")
  }

  private fun back() {
    compose.activity.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.waitUntil(10_000) { compose.onAllNodesWithText("I tuoi connettori", substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty() }
  }

  @Test fun `catture - apertura, dettaglio, fondo, conferma, strumenti ed Esci`() {
    val calendarId = addCalendar()
    runBlocking { connectors.add(McpConnectorLink("https://servizio.example.com/mcp", "Servizio")) }
    prefs.gate = CompletableDeferred()
    compose.setContent { Page() }
    compose.waitForIdle()
    save("connettori-apertura-chiaro")
    prefs.gate!!.complete(Unit)
    for (isDark in listOf(false, true)) {
      val tone = if (isDark) "scuro" else "chiaro"
      compose.runOnIdle { dark = isDark }
      openDetail()
      save("connettori-calendario-$tone")
      compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Togli connettore"))
      save("connettori-fondo-$tone")
      compose.onAllNodes(hasText("Togli connettore") and hasClickAction())[0].performClick()
      waitText("Togliere il connettore?", substring = true)
      save("connettori-conferma-$tone")
      compose.onAllNodes(hasText("Annulla") and hasClickAction())[0].performClick()
      compose.waitForIdle()
      back()
      openDetail("Collegato · 4 strumenti")
      save("connettori-icone-$tone")
      back()
      // Con l'accesso fatto: «Esci» rosso sopra «Aggiorna».
      runBlocking { tokens.setTokens(calendarId, McpTokens("gettone-di-prova", null, null, null)) }
      openDetail()
      waitText("Esci")
      save("connettori-esci-$tone")
      runBlocking { tokens.setTokens(calendarId, null) }
      back()
    }
    assertNotEquals(0L, File(out, "connettori-icone-chiaro.png").length())
  }
}

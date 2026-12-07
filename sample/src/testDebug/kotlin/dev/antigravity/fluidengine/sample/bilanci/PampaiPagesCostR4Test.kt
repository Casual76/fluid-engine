package dev.antigravity.fluidengine.sample.bilanci

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.mcp.FluidConnectorsPage
import dev.antigravity.fluidengine.ai.mcp.McpConnectorLink
import dev.antigravity.fluidengine.ai.mcp.McpConnectorStore
import dev.antigravity.fluidengine.ai.mcp.McpConnectors
import dev.antigravity.fluidengine.ai.mcp.McpHttpJson
import dev.antigravity.fluidengine.ai.mcp.McpHttpReply
import dev.antigravity.fluidengine.ai.mcp.McpMemoryServer
import dev.antigravity.fluidengine.ai.mcp.McpMemoryTool
import dev.antigravity.fluidengine.ai.mcp.McpOAuth
import dev.antigravity.fluidengine.ai.mcp.McpTokenStore
import dev.antigravity.fluidengine.ai.mcp.McpToolAnnotations
import dev.antigravity.fluidengine.ai.mcp.McpToolInfo
import dev.antigravity.fluidengine.ai.memory.AiMemory
import dev.antigravity.fluidengine.ai.memory.AiMemoryNotice
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.aiui.memory.FluidMemoryActions
import dev.antigravity.fluidengine.aiui.memory.FluidMemoryPage
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.ZoneOffset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R4 · W5 D1 e D2 · Quanto costano, con l'imbracatura dei bilanci (F7.28), le due pagine di PampAI con le liste piene:
 *
 * - **il dettaglio di un connettore**, con 3 strumenti e con 100: l'entrata della pagina (l'elenco dei connettori), la
 *   posa, l'**apertura** del dettaglio (il tocco sulla riga e i fotogrammi dopo), la posa del dettaglio e il moto (il dito
 *   che trascina dal centro in su per 24 fotogrammi, come `BalanceRuns.measureElement`);
 * - **«Cosa ricordo di te» con la memoria piena**: 300 ricordi e 30 domande «Da confermare»; entrata, posa, moto.
 *
 * Le colonne sono quelle del registro (`bilanci/LEGGIMI.txt`): nodi e layer del vetro, catture, la cattura più grande, i
 * byte del vetro, le fabbriche nuove (layer, bitmap, programmi: ogni riga che entra ne crea), i filtri, i ridisegni a
 * riposo. Le pagine non sono scene della galleria, quindi le righe non stanno nel registro: si stampano
 * (`Bilancio misurato | …`) per il confronto fra prima e dopo, e la prova controlla che la lista sia pigra (le righe
 * composte sono quelle in vista) e che il vetro non violi le sue invarianti. Il tempo del primo fotogramma dopo il tocco
 * è quello della JVM di Robolectric: serve solo al confronto fra 3 e 100.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
  sdk = [35],
  qualifiers = "it-w411dp-h891dp-mdpi",
  application = GlassBenchDevice::class,
  shadows = [
    GlassBenchHeap::class, CountingRenderNode::class, CountingBitmap::class, CountingRenderEffect::class,
    CountingRuntimeShader::class,
  ],
)
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
class PampaiPagesCostR4Test {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private val harness = BalanceHarness(compose)
  private lateinit var restore: AutoCloseable

  @Before
  fun start() {
    compose.mainClock.autoAdvance = false
    restore = harness.install()
  }

  @After
  fun stop() = restore.close()

  /** Il tema e l'host dei modali, come la scena della galleria. */
  @Composable
  private fun Stage(content: @Composable () -> Unit) {
    FluidTheme(settings = remember { EngineSettings() }) {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
        Box(Modifier.fillMaxSize()) {
          content()
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }

  // ---- i connettori ------------------------------------------------------------------------------------------------

  private class MemoryPreferences : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())
    private val lock = Mutex()
    override val data: Flow<Preferences> = state
    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = lock.withLock {
      transform(state.value).also { state.value = it }
    }
  }

  private object PlainCipher : SecretCipher {
    override fun encrypt(plain: String): String = "prova:$plain"
    override fun decrypt(blob: String): String? = blob.removePrefix("prova:")
  }

  private object NoAuth : McpHttpJson {
    override suspend fun get(url: String) = McpHttpReply(404, null)
    override suspend fun postForm(url: String, fields: Map<String, String>) = McpHttpReply(404, null)
    override suspend fun postJson(url: String, body: JsonObject) = McpHttpReply(404, null)
  }

  private fun connectorsWith(tools: Int): McpConnectors {
    val server = McpMemoryServer(
      List(tools) { i ->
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
    val connectors = McpConnectors(
      McpConnectorStore(MemoryPreferences()),
      McpTokenStore(MemoryPreferences(), PlainCipher),
      McpOAuth(NoAuth, redirectUri = "dev.antigravity.fluidglass:/mcp", clientName = "Prova"),
      transport = { server },
    )
    runBlocking { connectors.add(McpConnectorLink("https://grande.example.com/mcp", "Grande")) }
    return connectors
  }

  private fun List<SemanticsNode>.hasText(part: String): Boolean =
    any { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { part in it.text } == true }

  private fun rules(): Int = harness.semantics().count { node ->
    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith("Prima di usarlo: ") } == true
  }

  /** Il dito che trascina dal centro in su per 24 fotogrammi da 12 px, senza lancio: il moto del registro. */
  private fun drag(meter: GlassBalanceMeter) {
    val view = harness.view()
    val finger = MaterialFinger(view)
    val start = Offset(view.width / 2f, view.height * 0.6f)
    harness.runOnUi { finger.down(start) }
    meter.begin("moto", stableFrames = 6..21)
    for (i in 1..24) {
      harness.runOnUi { finger.move(start - Offset(0f, 12f * i)) }
      harness.frame(meter)
    }
    meter.end()
    harness.runOnUi { finger.up(start - Offset(0f, 12f * 24)) }
    harness.idle(1_200, drawEvery = 4)
  }

  private fun report(meter: GlassBalanceMeter, id: String): List<String> {
    val empty = BalanceFile("pampai-r4", emptyList(), emptyList(), emptyMap())
    // Le righe non stanno nel registro (non sono scene): dei problemi contano solo le invarianti violate.
    return meter.compare(empty, id, version = "R4", proof = "PampaiPagesCostR4Test").filterNot { "senza riga" in it }
  }

  private fun connector(tools: Int): Triple<Int, Long, List<String>> {
    val connectors = connectorsWith(tools)
    val id = "connettori-$tools"
    val status = "Collegato · $tools strumenti"
    harness.clearLog()
    // F8.142c: FluidConnectorsPage include un FluidTextField in vero vetro Fluid-physics (margine ottico 6 px, come vetro.bilancio).
    val meter = harness.meter(id, margin = 6)
    meter.begin("entrata")
    harness.show { Stage { FluidConnectorsPage(connectors, onOpenUrl = {}) } }
    repeat(40) { harness.frame(meter) }
    harness.awaitReady(meter, id) { nodes -> nodes.hasText(status) }
    harness.idle(1_000, drawEvery = 8, meter = meter)
    meter.end()
    harness.quiet(meter)
    // L'apertura del dettaglio: il tocco sulla riga del connettore, poi i fotogrammi.
    meter.begin("apertura")
    compose.onAllNodesWithText(status)[0].performSemanticsAction(SemanticsActions.OnClick)
    val started = System.nanoTime()
    harness.frame(meter)
    val firstFrame = (System.nanoTime() - started) / 1_000_000
    repeat(39) { harness.frame(meter) }
    harness.idle(1_000, drawEvery = 8, meter = meter)
    meter.end()
    check(harness.semantics().hasText("STRUMENTI")) { "$id: il dettaglio non si è aperto" }
    val composed = rules()
    harness.quiet(meter, "posa:dettaglio")
    drag(meter)
    harness.quiet(meter, "posa:dopo")
    val problems = report(meter, id)
    println("Bilancio $id: regole composte all'apertura $composed su $tools, primo fotogramma dopo il tocco $firstFrame ms (JVM)")
    harness.clear()
    harness.idle(1_000, drawEvery = 8)
    return Triple(composed, firstFrame, problems)
  }

  @Test
  fun `il dettaglio di un connettore - 3 e 100 strumenti`() {
    val (few, _, fewProblems) = connector(3)
    val (many, _, manyProblems) = connector(100)
    assertTrue("con 3 strumenti si compongono $few regole", few == 3)
    assertTrue("con 100 strumenti si compongono $many regole: la lista non è pigra", many <= 20)
    assertTrue("invarianti del vetro:\n  ${(fewProblems + manyProblems).joinToString("\n  ")}", fewProblems.isEmpty() && manyProblems.isEmpty())
  }

  // ---- la memoria piena --------------------------------------------------------------------------------------------

  @Test
  fun `cosa ricordo di te con la memoria piena - 300 ricordi e 30 domande`() {
    val now = 1_795_000_000_000L
    val you = AiMemorySource.chat(1L)
    val mail = AiMemorySource.app("dev.pampa.mail", "Pampa Mail")
    val memories = List(260) { i -> AiMemory(id = "te-$i", text = "ha visto il film numero $i al cinema Odeon", source = you, createdAtMillis = now - i * 3_600_000L) } +
      List(40) { i -> AiMemory(id = "mail-$i", text = "ha scritto alla persona numero $i", source = mail, createdAtMillis = now - i * 3_600_000L) }
    val pending = List(30) { i ->
      AiMemoryNotice(id = "domanda-$i", kind = AiMemoryNotice.KindAsk, memoryId = "proposta-$i", text = "ai professori scrive dando del lei ($i)", source = mail, atMillis = now)
    }
    val actions = FluidMemoryActions(
      add = {}, correct = { _, _ -> }, setPinned = { _, _ -> }, forget = {}, forgetAll = {}, forgetFromApp = {}, setAppBlocked = { _, _ -> },
    )
    val id = "ricordi-pieni"
    harness.clearLog()
    val meter = harness.meter(id)
    meter.begin("entrata")
    val started = System.nanoTime()
    harness.show { Stage { FluidMemoryPage(memories, actions, onBack = {}, nowMillis = now, zone = ZoneOffset.UTC, pending = pending, autoSave = false) } }
    harness.frame(meter)
    val firstFrame = (System.nanoTime() - started) / 1_000_000
    repeat(39) { harness.frame(meter) }
    harness.idle(1_000, drawEvery = 8, meter = meter)
    meter.end()
    val nodes = harness.semantics()
    val cards = nodes.count { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("fluid-memory:da-confermare:") == true }
    val rows = nodes.count { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("fluid-memory:ricordo:") == true }
    harness.quiet(meter)
    drag(meter)
    harness.quiet(meter, "posa:dopo")
    val problems = report(meter, id)
    println("Bilancio $id: all'apertura domande composte $cards su 30, ricordi composti $rows su 300, primo fotogramma $firstFrame ms (JVM)")
    harness.clear()
    harness.idle(1_000, drawEvery = 8)
    assertTrue("si compongono $cards domande su 30", cards <= 8)
    assertTrue("invarianti del vetro:\n  ${problems.joinToString("\n  ")}", problems.isEmpty())
  }
}

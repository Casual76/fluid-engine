package dev.antigravity.fluidengine.sample.r4

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.diagnostics.FluidDiagnostics
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsConfig
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsDataPage
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsLabels
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsTags
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsTransport
import dev.antigravity.fluidengine.diagnostics.testing.FluidDiagnosticsTesting
import dev.antigravity.fluidengine.files.FluidFileFolderState
import dev.antigravity.fluidengine.files.FluidFileItem
import dev.antigravity.fluidengine.files.FluidFilePage
import dev.antigravity.fluidengine.files.FluidFileQuery
import dev.antigravity.fluidengine.files.FluidFileSource
import dev.antigravity.fluidengine.files.rememberFluidFileBrowserState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.search.FluidPampaSearchState
import dev.antigravity.fluidengine.search.FluidSearchCipher
import dev.antigravity.fluidengine.search.FluidSearchDefaults
import dev.antigravity.fluidengine.search.FluidSearchIndex
import dev.antigravity.fluidengine.search.FluidSearchSamples
import dev.antigravity.fluidengine.search.FluidSearchState
import dev.antigravity.fluidengine.search.fluidSearchResults
import dev.antigravity.fluidengine.search.rememberFluidPampaSearchState
import dev.antigravity.fluidengine.search.rememberFluidSearchState
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R4 · pacchetto C di Muse, seconda meta' (`review/R4/smistamento-muse-b.md`, n. 38, 41 e 44):
 * - 38: TalkBack non annuncia «Nessun risultato» mentre la ricerca e' ancora in corso;
 * - 41: girando il telefono a ricerca aperta (ricerca dell'app, «Cerca in Pampa», sfoglia-file) campo e risultati restano;
 * - 44: nella pagina «Dati di diagnostica» il rapporto aperto, la conferma e «Invia ora» sopravvivono alla rotazione.
 *
 * La galleria dichiara `configChanges` e non lo vedeva: qui la ricreazione la fanno `StateRestorationTester` e, per
 * l'invio in corso, `ActivityScenario.recreate()`.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h1400dp-xhdpi")
class R4MuseRicercaDiagnosticaUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val indexes = ArrayList<FluidSearchIndex>()
  private val workers = ArrayList<Thread>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidDiagnosticsTesting.reset()
  }

  @After fun stop() {
    workers.forEach { it.join(5_000) }
    indexes.forEach { it.close() }
    FluidDiagnosticsTesting.reset()
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  /** Col tempo fermo: un fotogramma alla volta, col looper principale che gira. */
  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private fun waitFor(what: String, detail: () -> String = { "" }, condition: () -> Boolean) {
    repeat(400) {
      if (condition()) return
      if (compose.mainClock.autoAdvance) {
        // L'orologio automatico avanza solo coi fotogrammi: un `delay` di un effetto (l'attesa di 60 ms della ricerca)
        // a pagina ferma vuole che il tempo lo spinga la prova.
        compose.mainClock.advanceTimeBy(32)
        Thread.sleep(10)
        settle()
      } else {
        advance(32)
        Thread.sleep(3)
      }
    }
    throw AssertionError("non è successo: $what ${detail()}")
  }

  /** Lo stato di una ricerca, per capire una caduta. */
  private fun FluidSearchState.describe() = "[stato ${System.identityHashCode(this)}: domanda «$query», tipi $kinds, " +
    "aperto $active, cerca $searching, errore $failure, risposta per «${results.query}» con ${results.hits.size} risultati]"

  /** Vero se un nodo dice [text], scritto o per TalkBack. */
  private fun says(text: String) = compose.onAllNodes(SemanticsMatcher("dice «$text»") { node ->
    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.contains(text) } ||
      node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.contains(text) }
  }, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  /** Vero se un campo contiene [text]. */
  private fun fieldSays(text: String) = compose.onAllNodes(SemanticsMatcher("campo con «$text»") { node ->
    node.config.getOrNull(SemanticsProperties.EditableText)?.text == text
  }, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  private fun exists(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  // --- Un indice di prova ------------------------------------------------------------------------------------------

  /** Una cassaforte finta che, a comando, trattiene le aperture: la ricerca resta in corso finche' la prova vuole. */
  private class SlowVault : FluidSearchCipher {
    @Volatile var hold: CompletableDeferred<Unit>? = null

    override suspend fun seal(plain: ByteArray, associated: ByteArray): ByteArray = plain.reversedArray()

    override suspend fun open(sealed: ByteArray, associated: ByteArray): ByteArray {
      hold?.await()
      return sealed.reversedArray()
    }
  }

  private fun notes(vault: FluidSearchCipher = SlowVault()): FluidSearchIndex = runBlocking {
    val idx = FluidSearchIndex.inMemory(FluidSearchSamples.schema, vault)
    idx.put(FluidSearchSamples.of("notes"))
    indexes += idx
    idx
  }

  // --- 38 · TalkBack mentre la ricerca e' in corso -----------------------------------------------------------------

  @Test fun `ricerca - TalkBack non dice nessun risultato mentre cerca`() {
    compose.mainClock.autoAdvance = false
    val vault = SlowVault()
    val index = notes(vault)
    lateinit var search: FluidSearchState
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        search = rememberFluidSearchState(index)
        FluidScreen(title = "Note", search = search.spec(prompt = "Cerca nelle note")) {
          fluidSearchResults(search, onOpen = {})
        }
      }
    }
    advance(400)
    // La prima domanda, con l'indice che risponde piano.
    val gate = CompletableDeferred<Unit>()
    vault.hold = gate
    search.query = "riunione"
    waitFor("la ricerca in corso") { search.searching }
    advance(400)
    assertTrue("la ricerca e' ancora in corso", search.searching)
    // Prima l'area viva diceva gia' «Nessun risultato per «riunione»», e poi si correggeva.
    assertFalse("TalkBack annuncia «Nessun risultato» prima della fine", says("Nessun risultato"))
    gate.complete(Unit)
    waitFor("i risultati") { !search.searching && search.results.hits.isNotEmpty() }
    advance(200)
    val count = search.results.hits.size
    assertTrue(says(if (count == 1) "1 risultato" else "$count risultati"))
    assertTrue(says("Riunione di lunedì"))
    // A ricerca finita, una domanda senza risposte lo dice (a vista e a TalkBack).
    vault.hold = null
    search.query = "zzzqqq"
    waitFor("nessun risultato") { !search.searching && search.results.query == "zzzqqq" }
    advance(200)
    assertTrue(says("Nessun risultato per «zzzqqq»"))
  }

  // --- 41 · la ricerca dopo la rotazione ---------------------------------------------------------------------------

  @Test fun `ricerca dell'app - testo, gettoni e campo aperto restano dopo la ricreazione`() {
    val index = notes()
    var opened by mutableStateOf<FluidSearchIndex?>(index)
    lateinit var search: FluidSearchState
    val restore = StateRestorationTester(compose)
    restore.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val state = rememberFluidSearchState(opened)
        SideEffect { search = state }
        FluidScreen(title = "Note", search = state.spec(prompt = "Cerca nelle note")) {
          fluidSearchResults(state, onOpen = {})
        }
      }
    }
    settle()
    val note = FluidSearchDefaults.kindToken("nota", "Note")
    compose.runOnIdle {
      search.active = true
      search.query = "riunione"
      search.tokens = listOf(note)
    }
    waitFor("i risultati") { search.results.hits.isNotEmpty() }
    assertTrue(says("Riunione di lunedì"))

    restore.emulateSavedInstanceStateRestore()
    settle()
    assertEquals("il testo resta nel campo", "riunione", search.query)
    assertTrue("il campo resta aperto", search.active)
    assertEquals(listOf(note), search.tokens)
    waitFor("i risultati rifatti dalla domanda") { search.results.hits.isNotEmpty() }
    assertTrue(says("Riunione di lunedì"))
    assertTrue("il campo della barra mostra la domanda", fieldSays("riunione"))

    // In un'app vera l'indice si riapre dopo la ricreazione (null finche' si apre): il campo resta lo stesso.
    val before = search.describe()
    compose.runOnIdle { opened = null }
    settle()
    assertEquals("riunione", search.query)
    val closed = search.describe()
    compose.runOnIdle { opened = index }
    waitFor("i risultati con l'indice riaperto", { "prima $before, chiuso $closed, adesso ${search.describe()}" }) {
      search.results.hits.isNotEmpty()
    }
    assertEquals("riunione", search.query)
    assertTrue(search.active)
  }

  @Test fun `cerca in Pampa - testo e campo aperto restano dopo la ricreazione`() {
    lateinit var pampa: FluidPampaSearchState
    val restore = StateRestorationTester(compose)
    restore.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val state = rememberFluidPampaSearchState(null)
        SideEffect { pampa = state }
        FluidScreen(title = "Pampa", search = state.spec()) {}
      }
    }
    settle()
    compose.runOnIdle {
      pampa.active = true
      pampa.query = "fattura"
    }
    settle()
    restore.emulateSavedInstanceStateRestore()
    settle()
    assertEquals("fattura", pampa.query)
    assertTrue(pampa.active)
  }

  /** Una cartella dell'app con tre file, in memoria: si cerca filtrando i nomi. */
  private class Documents : FluidFileSource {
    override val id = "documenti"
    override val title = "Documenti"

    override suspend fun list(query: FluidFileQuery): FluidFilePage = FluidFilePage(
      listOf(
        FluidFileItem("d1", "Riunione di lunedì.txt", mimeType = "text/plain", sizeBytes = 120L, modifiedAtMillis = 1_764_000_000_000L),
        FluidFileItem("d2", "Bilancio 2026.pdf", mimeType = "application/pdf", sizeBytes = 4_000L, modifiedAtMillis = 1_764_000_000_000L),
        FluidFileItem("d3", "Gita a Firenze.jpg", mimeType = "image/jpeg", sizeBytes = 90_000L, modifiedAtMillis = 1_764_000_000_000L),
      ),
    )
  }

  @Test fun `sfoglia-file - la ricerca nella cartella resta dopo la ricreazione`() {
    val source = Documents()
    lateinit var folder: FluidFileFolderState
    val restore = StateRestorationTester(compose)
    restore.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val state = rememberFluidFileBrowserState()
        val opened = remember(state) { state.folder(source, null, source.title) }
        SideEffect { folder = opened }
        LaunchedEffect(opened) { opened.start() }
        FluidScreen(title = opened.name, search = FluidSearchSpec.search(opened.query, opened::search, prompt = "Cerca")) {
          for (file in opened.items) item(key = file.id) { androidx.compose.material3.Text(file.name) }
        }
      }
    }
    waitFor("la cartella letta") { folder.items.size == 3 }
    compose.runOnIdle { folder.search("riunione") }
    waitFor("la ricerca") { folder.items.size == 1 }

    restore.emulateSavedInstanceStateRestore()
    settle()
    // Prima tornavano solo la vista e l'ordine: il campo si svuotava e la cartella mostrava tutto.
    assertEquals("la ricerca resta", "riunione", folder.query)
    waitFor("la cartella riletta e filtrata") { folder.complete && folder.items.isNotEmpty() }
    assertEquals(listOf("d1"), folder.items.map { it.id })
    assertTrue(says("Riunione di lunedì.txt"))
    assertFalse(says("Bilancio 2026.pdf"))
    // Una cartella senza ricerca non si porta dietro niente.
    compose.runOnIdle { folder.search("") }
    settle()
    restore.emulateSavedInstanceStateRestore()
    settle()
    assertEquals("", folder.query)
  }

  // --- 44 · la pagina «Dati di diagnostica» ------------------------------------------------------------------------

  private val app: Application get() = ApplicationProvider.getApplicationContext()
  private val labels = FluidDiagnosticsLabels()

  @Composable
  private fun DataPage(diagnostics: FluidDiagnostics) {
    FluidTheme(settings = remember { EngineSettings() }) {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
        Box(Modifier.fillMaxSize()) {
          FluidDiagnosticsDataPage(diagnostics, onBack = {})
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }

  private fun diagnostics(transport: FluidDiagnosticsTransport = FluidDiagnosticsTransport { _, _ -> 200 }): FluidDiagnostics {
    val diagnostics = FluidDiagnosticsTesting.create(
      app,
      FluidDiagnosticsConfig("Fluid Glass", endpoint = "https://diagnostica.invalid/v1"),
      transport = transport,
    )
    // Il sì prima dei rapporti: l'invio che parte col sì trova la coda vuota e non chiama il trasporto.
    diagnostics.setConsent(true)
    FluidDiagnosticsTesting.recordCrash(diagnostics, IllegalStateException("prova"))
    return diagnostics
  }

  @Test fun `diagnostica - il rapporto aperto e la conferma restano dopo la ricreazione`() {
    val diagnostics = diagnostics()
    val id = diagnostics.queue.records().single().id
    val restore = StateRestorationTester(compose)
    restore.setContent { DataPage(diagnostics) }
    waitFor("la riga del rapporto") { exists(FluidDiagnosticsTags.record(id)) }
    compose.onNodeWithText("L'app si è chiusa").performClick()
    waitFor("il rapporto aperto") { exists(FluidDiagnosticsTags.Json) }

    restore.emulateSavedInstanceStateRestore()
    settle()
    // Prima la rotazione chiudeva il rapporto che si stava leggendo.
    waitFor("il rapporto ancora aperto dopo la ricreazione") { exists(FluidDiagnosticsTags.Json) }
    compose.onNodeWithText(labels.close).performClick()
    waitFor("il rapporto chiuso") { !exists(FluidDiagnosticsTags.Json) }

    compose.onNodeWithTag(FluidDiagnosticsTags.Clear).performClick()
    waitFor("la conferma") { says(labels.clearConfirmTitle) }
    restore.emulateSavedInstanceStateRestore()
    settle()
    waitFor("la conferma ancora aperta dopo la ricreazione") { says(labels.clearConfirmTitle) }
    assertEquals("niente cancellato da solo", 1, diagnostics.queue.records().size)
  }

  @Test fun `diagnostica - Invia ora continua dopo una rotazione vera e dice l'esito`() {
    // Un invio lento: la prima chiamata (di un altro invio, su un altro filo) tiene la coda finche' la prova non la
    // lascia, e risponde 503. Il «Invia ora» della pagina aspetta il suo turno, e parte quando la coda si libera.
    val calls = AtomicInteger()
    val release = CountDownLatch(1)
    val diagnostics = diagnostics { _, _ ->
      if (calls.incrementAndGet() == 1) {
        release.await(10, TimeUnit.SECONDS)
        503
      } else {
        200
      }
    }
    val content: @Composable () -> Unit = { DataPage(diagnostics) }
    compose.setContent(content)
    waitFor("la riga del rapporto") { diagnostics.queue.records().isNotEmpty() && exists(FluidDiagnosticsTags.SendNow) }
    workers += thread(name = "invio-lento") { runBlocking { diagnostics.send() } }
    waitFor("l'invio lento in volo") { calls.get() == 1 }
    compose.onNodeWithTag(FluidDiagnosticsTags.SendNow).performClick()
    settle()

    // Il telefono gira: l'attivita' si rifa' da capo, come in un'app senza configChanges.
    compose.activityRule.scenario.recreate()
    compose.setContent(content)
    settle()
    release.countDown()
    // Prima la rotazione annullava l'invio della pagina: niente partiva e la pagina nuova non diceva niente.
    waitFor("l'esito di «Invia ora» nella pagina nuova") { says(labels.sent(1)) }
    assertEquals("l'invio della pagina e' partito davvero", 2, calls.get())
    assertTrue("il rapporto e' partito e non e' piu' in coda", diagnostics.queue.records().isEmpty())
  }
}

package dev.antigravity.fluidengine.sample.novita

import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.diagnostics.FluidDiagnostics
import dev.antigravity.fluidengine.diagnostics.FluidLog
import dev.antigravity.fluidengine.diagnostics.FluidReportSections
import dev.antigravity.fluidengine.diagnostics.testing.FluidDiagnosticsTesting
import dev.antigravity.fluidengine.feedback.FluidFeedbackConfig
import dev.antigravity.fluidengine.feedback.FluidFeedbackGitHub
import dev.antigravity.fluidengine.feedback.FluidFeedbackHost
import dev.antigravity.fluidengine.feedback.FluidFeedbackState
import dev.antigravity.fluidengine.feedback.FluidFeedbackTags
import dev.antigravity.fluidengine.feedback.rememberFluidFeedbackState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabStore
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheetTags
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
 * R7-C4 (review R7, W4 2 e 4) · «Segnala un problema» riaperto nello stesso processo.
 *
 * - W4 2: le informazioni si raccolgono a ogni apertura. Una funzione sperimentale accesa fra due aperture, o una sezione
 *   dell'app registrata dopo la prima, compaiono alla seconda (prima restava la copia della prima apertura).
 * - W4 4: un invio lasciato a metà (la sezione lenta) non agisce su un'apertura nuova: niente browser con la bozza di prima,
 *   niente ZIP di prima, e la bozza nuova resta (prima si apriva il browser e la bozza corrente si svuotava).
 *
 * La lingua è l'italiano (le parole di serie dell'engine).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h1400dp-xhdpi")
class R7c4FeedbackUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var app: Application
  private val calls = AtomicInteger()
  private val config = FluidFeedbackConfig("Fluidify", FluidFeedbackGitHub("Casual76", "fluid-engine"))
  private lateinit var state: FluidFeedbackState

  @Before fun start() {
    app = ApplicationProvider.getApplicationContext()
    FluidDiagnosticsTesting.reset()
    FluidLog.clear()
    FluidReportSections.clear()
    compose.mainClock.autoAdvance = false
    FluidShareFiles.overrideUrisForTesting { Uri.fromFile(it) }
  }

  @After fun stop() {
    FluidShareFiles.overrideUrisForTesting(null)
    FluidReportSections.clear()
    FluidDiagnosticsTesting.reset()
    FluidLog.clear()
  }

  private fun addSoloist(text: suspend () -> String = { "2026-12-03 12:00:01.123 engine avvio" }) {
    FluidDiagnostics.addSection("soloist", title = "Soloist log", titleItalian = "Registro di Soloist") {
      calls.incrementAndGet()
      text()
    }
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
      left -= 16
    }
  }

  private fun awaitReal(timeoutMillis: Long, condition: () -> Boolean) {
    val end = System.nanoTime() + timeoutMillis * 1_000_000
    while (!condition()) {
      assertTrue("non è successo in $timeoutMillis ms veri", System.nanoTime() < end)
      advance(16)
      Thread.sleep(5)
    }
  }

  /** Lascia passare [millis] ms veri, coi fotogrammi che vanno avanti (il lavoro in sottofondo è in tempo vero). */
  private fun passReal(millis: Long) {
    val end = System.nanoTime() + millis * 1_000_000
    while (System.nanoTime() < end) {
      advance(16)
      Thread.sleep(5)
    }
    advance(400)
  }

  private fun show(lab: FluidLab? = null) {
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = ThemeMode.LIGHT), systemBars = false) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f),
          LocalFluidGlassModalHostState provides host,
        ) {
          Box(Modifier.fillMaxSize()) {
            state = rememberFluidFeedbackState(config, lab = lab, diagnostics = null)
            FluidFeedbackHost(state) { Text("Pagina") }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(200)
  }

  /** Apre il foglio e aspetta le informazioni di questa apertura. */
  private fun openSheet() {
    state.open()
    awaitReal(8_000) { state.info != null }
    advance(800)
  }

  private fun close() {
    state.close()
    advance(800)
  }

  private fun write(text: String) {
    compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(FluidFeedbackTags.Description))).performTextReplacement(text)
    advance(400)
  }

  @Test
  fun riaperto_leFunzioniSperimentaliELeSezioniDiAdesso() {
    val lab = FluidLab(listOf(F8p92Experiments.Lyrics), FluidLabStore.inMemory(), LocalDate.of(2026, 12, 3))
    show(lab)
    openSheet()
    assertEquals(emptyList<String>(), state.info!!.experimentKeys)
    assertEquals(emptyList<String>(), state.info!!.appSections.map { it.key })
    close()

    // Fra le due aperture: la funzione si accende e l'app registra la sua sezione.
    lab.setEnabled(F8p92Experiments.Lyrics, true)
    addSoloist()
    openSheet()
    assertEquals("la funzione accesa adesso", listOf("testi-sincronizzati"), state.info!!.experimentKeys)
    assertEquals("la sezione registrata dopo la prima apertura", listOf("soloist"), state.info!!.appSections.map { it.key })
    close()

    // E al contrario: spenta, non si dice più accesa.
    lab.setEnabled(F8p92Experiments.Lyrics, false)
    openSheet()
    assertEquals(emptyList<String>(), state.info!!.experimentKeys)
    assertEquals("nessuna sezione chiesta all'apertura", 0, calls.get())
  }

  @Test
  fun riaperto_laIssueDiPrimaNonApreIlBrowserENonSvuotaLaBozza() {
    val gate = CompletableDeferred<Unit>()
    addSoloist {
      gate.await()
      "tardi"
    }
    show()
    openSheet()
    write("Bozza di prima")
    compose.onNodeWithTag(FluidFeedbackTags.OpenIssue).performSemanticsAction(SemanticsActions.OnClick)
    awaitReal(4_000) { calls.get() == 1 }
    // Chiuso e riaperto prima che la sezione risponda; una frase nuova.
    close()
    openSheet()
    write("Bozza nuova")
    gate.complete(Unit)
    // L'invio di prima finisce: con la risposta della sezione o col suo limite di 2 s veri (si contano dal tocco).
    passReal(3_000)
    assertNull("il browser non si apre con la bozza di prima", shadowOf(app).peekNextStartedActivity())
    assertEquals("la bozza nuova resta", "Bozza nuova", state.draft.description)
    assertTrue("il foglio resta aperto", state.isOpen)
  }

  @Test
  fun riaperto_loZipDiPrimaNonSaltaFuori() {
    val gate = CompletableDeferred<Unit>()
    addSoloist {
      gate.await()
      "tardi"
    }
    show()
    openSheet()
    write("Bozza di prima")
    compose.onNodeWithTag(FluidFeedbackTags.SendFile).performSemanticsAction(SemanticsActions.OnClick)
    awaitReal(4_000) { calls.get() == 1 }
    close()
    openSheet()
    write("Bozza nuova")
    gate.complete(Unit)
    // L'invio di prima finisce: con la risposta della sezione o col suo limite di 2 s veri (si contano dal tocco).
    passReal(3_000)
    // E il tempo di scrivere lo ZIP, se mai saltasse fuori.
    assertTrue("niente foglio Condividi dell'apertura di prima", compose.onAllNodesWithTag(FluidShareSheetTags.Sheet).fetchSemanticsNodes().isEmpty())
    assertEquals("Bozza nuova", state.draft.description)
    assertTrue(state.isOpen)
  }
}

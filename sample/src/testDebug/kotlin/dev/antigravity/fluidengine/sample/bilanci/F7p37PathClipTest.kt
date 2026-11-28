package dev.antigravity.fluidengine.sample.bilanci

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.ControlsTab
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.sample.catalog.MenusDemo
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.sample.novita.LocalDemoSyncDispatcher
import dev.antigravity.fluidengine.sample.novita.NewElementsPageAt
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScrubber
import dev.antigravity.fluidengine.ui.fluid.FluidScrubbing
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.Dispatchers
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
 * F7.37 · Le scene delle tracce del Tab S9 non ritagliano con un percorso.
 *
 * Nelle tracce di Perfetto del tablet (F7.31, R4) a ogni fotogramma il RenderThread disegnava con la CPU e caricava sulla
 * GPU delle maschere (`Texture upload`): la lezione 6 a fotogramma, il cursore 30, il menu 11, la scena dei simboli di R4
 * 53. Sono i ritagli antialias **a percorso**: un RenderNode che ritaglia (`clipToOutline`) a un contorno con le curve
 * (la forma continua di `ContinuousCornerShape` sopra i 256 px), che HWUI passa a Skia come `clipPath` e Skia fa con una
 * maschera della CPU per ogni disegno sotto di lui, a ogni fotogramma in cui sotto qualcosa si ridisegna. Un rettangolo
 * arrotondato (anche dentro un percorso fatto con `addRoundRect`) Skia lo ritaglia sulla GPU, senza maschere.
 *
 * Al PC le maschere non ci sono: [PathClipProbe] conta la loro causa sull'albero dei RenderNode com'è, al livello di
 * HWUI (i layer dei modificatori e quelli fatti a mano). Le scene sono nella geometria del Tab S9 delle tracce
 * (1600 × 2560 px a 340 dpi, qui 753 × 1205 dp a xhdpi: i pixel dei nodi decidono path o rettangolo arrotondato).
 *
 * - **lezione**: `riproduzione-sistema` al PC non si monta (il servizio dei media non c'è, vedi `f8p13.bilancio`):
 *   qui la sua parte che si ridisegna, il titolo, lo scrubber che avanza ogni 100 ms e la riga dei tasti;
 * - **cursore**: la scheda «Controlli» col dito sul cursore «Salgono nel vetro» (la lente mostra la pista);
 * - **menu**: «Menù liquidi» col menu «Ordina» aperto col tocco;
 * - **simboli**: `simboli-app`, la scena delle tracce di `r4-simboli-mappa` (lì la mappa non c'era: nessun filo di
 *   MapLibre nella traccia);
 * - **mappa**: `mappa-disegno`, la mappa dei luoghi sul disegno dell'engine (la mappa con MapLibre al PC non si monta).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
  sdk = [35],
  qualifiers = "w753dp-h1205dp-xhdpi",
  application = GlassBenchDevice::class,
  shadows = [
    GlassBenchHeap::class, ClipOutlineRenderNode::class, ClipOutlineRecordingCanvas::class, CountingBitmap::class,
    CountingRenderEffect::class, CountingRuntimeShader::class,
  ],
)
class F7p37PathClipTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private val harness = BalanceHarness(compose)
  private lateinit var restore: AutoCloseable
  private val problems = ArrayList<String>()

  @Before
  fun start() {
    compose.mainClock.autoAdvance = false
    PathClipProbe.reset()
    // Le tele riusate da Android vengono dalle prove di prima, con un'altra ombra: via, prima di disegnare.
    println("F7.37: tele di registrazione tolte dal pool: ${PathClipProbe.drainRecordingCanvasPool()}")
    restore = harness.install()
  }

  @After
  fun stop() {
    restore.close()
    PathClipProbe.reset()
    // E le tele con l'ombra di questa prova non passano alle classi dopo.
    PathClipProbe.drainRecordingCanvasPool()
  }

  @Test
  fun laLezioneNonRitagliaAPercorso() {
    val position = mutableFloatStateOf(95_000f)
    show {
      FluidScreen(title = "La lezione in sottofondo", subtitle = "F8.13 · riproduzione-sistema", onBack = {}) {
        item(key = "lettore") {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FluidSectionHeader(title = "Il ciclo dell'acqua", detail = "Lezione di scienze")
            FluidScrubber(
              position = { position.floatValue },
              onSeek = { position.floatValue = it },
              valueRange = 0f..LectureMillis,
              startLabel = FluidScrubbing.Elapsed,
              endLabel = FluidScrubbing.Remaining,
              keyStep = 15_000f,
            )
            Row(
              Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("−15")
              Box(Modifier.size(62.dp))
              Text("+15")
            }
          }
        }
      }
    }
    // L'ascolto: la posizione avanza ogni 100 ms (6 fotogrammi), come il lettore di sistema.
    repeat(60) { frame ->
      if (frame % 6 == 0) harness.runOnUi { position.floatValue += 100f }
      harness.frame()
    }
    assertNoPathClips("lezione")
    verdict()
  }

  @Test
  fun ilCursoreNonRitagliaAPercorso() {
    show { ControlsTab(bottomInset = 0.dp) }
    val slider = node("il cursore «Salgono nel vetro»") {
      it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Cursore che sale nel vetro") == true
    }.boundsInWindow
    assertNoPathClips("cursore, fermo")
    val finger = MaterialFinger(harness.view())
    val y = slider.center.y
    var x = slider.left + slider.width * 0.2f
    finger.down(Offset(x, y))
    repeat(30) {
      x += slider.width * 0.02f
      finger.move(Offset(x, y))
      harness.frame()
    }
    assertNoPathClips("cursore, col dito giù")
    finger.up(Offset(x, y))
    repeat(40) { harness.frame() }
    verdict()
  }

  @Test
  fun ilMenuNonRitagliaAPercorso() {
    show {
      FluidScreen(
        title = "Menù liquidi",
        subtitle = "Tieni premuto, trascina su una voce, rilascia: si sceglie col dito che ha aperto il menu.",
        onBack = {},
      ) {
        item(key = "menus-demo") { MenusDemo() }
      }
    }
    assertNoPathClips("menu, chiuso")
    val button = node("il tasto «Ordina»") {
      it.config.getOrNull(SemanticsProperties.TestTag) == "menus-morph-tap"
    }.boundsInWindow
    val finger = MaterialFinger(harness.view())
    finger.down(button.center)
    repeat(3) { harness.frame() }
    finger.up(button.center)
    repeat(90) { harness.frame() }
    val open = harness.semantics().any { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Per nome" } == true }
    println("F7.37 menu: il menu «Ordina» ${if (open) "è aperto" else "NON si è aperto"}")
    assertNoPathClips("menu, aperto")
    check(open) { "il menu «Ordina» non si è aperto: la misura del menu aperto non vale" }
    verdict()
  }

  @Test
  fun iSimboliNonRitaglianoAPercorso() {
    show { NewElementsPageAt(onBack = {}, initial = "simboli-app") }
    assertNoPathClips("simboli-app")
    verdict()
  }

  @Test
  fun laMappaNonRitagliaAPercorso() {
    show { NewElementsPageAt(onBack = {}, initial = "mappa-disegno") }
    assertNoPathClips("mappa-disegno")
    verdict()
  }

  private fun show(content: @Composable () -> Unit) {
    harness.show {
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host, LocalDemoSyncDispatcher provides Dispatchers.Main) {
          Box(Modifier.fillMaxSize()) {
            content()
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    repeat(40) { harness.frame() }
    harness.idle(3_000, drawEvery = 8)
  }

  private fun node(what: String, match: (SemanticsNode) -> Boolean): SemanticsNode =
    checkNotNull(harness.semantics().firstOrNull(match)) { "non trovo $what" }

  private fun assertNoPathClips(scene: String) {
    harness.draw()
    val census = PathClipProbe.census(harness.root())
    println(
      "F7.37 $scene: ${census.nodes} RenderNode nell'albero; ritagli al contorno per tipo ${census.clipped}; " +
        "a percorso con le curve ${census.pathClips.size}; a percorso di rettangolo arrotondato ${census.rrectPathClips.size}",
    )
    census.pathClips.forEach { println("F7.37 $scene: a percorso: $it") }
    census.rrectPathClips.forEach { println("F7.37 $scene: rettangolo arrotondato in un percorso: $it") }
    // La sonda deve vedere l'albero e i ritagli: uno zero di una sonda cieca non è uno zero.
    check(census.nodes >= 20) { "$scene: la sonda vede solo ${census.nodes} RenderNode nell'albero" }
    check(census.clipped.values.sum() > 0) { "$scene: la sonda non vede nessun ritaglio al contorno" }
    if (census.pathClips.isNotEmpty()) {
      problems += "$scene: ritagli a percorso (maschere della CPU sul telefono): ${census.pathClips.size}\n    " +
        census.pathClips.joinToString("\n    ")
    }
  }

  /** Tutte le fasi della scena misurate: qui il verdetto, così il rosso le dice tutte. */
  private fun verdict() = assertTrue(problems.joinToString("\n  "), problems.isEmpty())

  private companion object {
    const val LectureMillis = 24f * 60f * 1000f
  }
}

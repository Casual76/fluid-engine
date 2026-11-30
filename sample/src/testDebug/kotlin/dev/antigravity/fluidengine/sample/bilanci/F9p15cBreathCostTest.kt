@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.bilanci

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.aria.AriaPearl
import dev.antigravity.fluidengine.aiui.aria.FluidAriaMark
import dev.antigravity.fluidengine.aiui.aria.FluidAriaState
import dev.antigravity.fluidengine.aiui.aria.LocalAriaPearlProbe
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import dev.antigravity.fluidengine.ui.glass.quality.android.GlassAmbientFrames
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F9.15c · **Quanto costa il respiro a riposo della Perla media e piccola**, col banco dei bilanci del vetro (F7.28).
 *
 * Dal 30 novembre 2026 (scelta di Alessio) la Perla a riposo respira anche da media e da piccola, ma solo dove il vetro è
 * al gradino più alto della sua scala automatica (`FluidGlassAmbient.allowed`). Qui si misura la **posa**: due secondi a
 * pagina ferma, con un disegno a ogni fotogramma (125 fotogrammi da 16 ms), lontano dal gesto che la Perla fa ogni sei
 * secondi e mezzo. Per ogni misura, prima sul gradino basso (com'era fino a F9.15b) e poi su quello alto:
 *
 * - **sul gradino basso** non succede niente: nessun passo, nessun layer registrato, nessun filtro;
 * - **sul gradino alto** la Perla fa un passo ogni due o tre fotogrammi del banco (trenta al secondo sul dispositivo), e a ogni
 *   passo si registra il suo strato e la vista radice di Compose; da media, in più, la lente rifà i suoi tre filtri coi
 *   numeri nuovi. **Niente catture** (lo sfondo non si rilegge), **niente fabbriche** (layer, bitmap, programmi), e ogni
 *   passo è segnato come vita d'ambiente: la finestra non risulta in moto.
 *
 * Le righe misurate si stampano (`F9.15c respiro | …`): sono quelle del rapporto della sessione. La Perla non è una
 * scena della galleria a sé in queste misure, quindi le righe non stanno nel registro dei bilanci. Che niente ricomponga
 * e che il vicino non si ridisegni lo prova `FluidAriaMarkTest` in `engine-ai-ui`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
  sdk = [35],
  qualifiers = "w411dp-h891dp-mdpi",
  application = GlassBenchDevice::class,
  shadows = [
    GlassBenchHeap::class, CountingRenderNode::class, CountingBitmap::class, CountingRenderEffect::class,
    CountingRuntimeShader::class,
  ],
)
class F9p15cBreathCostTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private val harness = BalanceHarness(compose)
  private lateinit var restore: AutoCloseable
  private val pearls = ArrayList<AriaPearl>()
  private val probe: (AriaPearl) -> Unit = { pearl: AriaPearl -> if (pearl !in pearls) pearls.add(pearl) }

  @Before
  fun start() {
    compose.mainClock.autoAdvance = false
    restore = harness.install()
  }

  @After
  fun stop() = restore.close()

  /** Una pagina scura con qualche riga di testo, registrata come sorgente del vetro, e la Perla a riposo al centro. */
  @Composable
  private fun Stage(side: Dp) {
    FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.DARK) }) {
      val backdrop = rememberGlassBackdrop()
      CompositionLocalProvider(LocalAriaPearlProbe provides probe) {
        Box(Modifier.fillMaxSize()) {
          Column(
            Modifier.fillMaxSize().glassBackdropSource(backdrop).background(MaterialTheme.colorScheme.background).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            repeat(30) { Text("Riga $it della pagina, per dare qualcosa da piegare alla lente", color = MaterialTheme.colorScheme.onBackground) }
          }
          Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            FluidAriaMark(state = FluidAriaState.Idle, size = side, backdrop = backdrop)
          }
        }
      }
    }
  }

  /** La misura di una posa: i passi della Perla, quelli segnati come vita d'ambiente, e la riga del banco. */
  private class Pose(
    val steps: Int,
    val marked: Int,
    val windowMarks: Int,
    val recordedFrames: Int,
    val row: Map<BalanceColumn, Long>,
    val notes: List<String>,
  ) {
    operator fun get(column: BalanceColumn): Long = row[column] ?: 0L
  }

  private fun pose(id: String, side: Dp, ambient: Boolean): Pose {
    FluidGlassDiagnostics.forceAmbientForTesting(ambient)
    pearls.clear()
    val meter: GlassBalanceMeter = harness.meter(id)
    meter.begin("entrata")
    harness.show { Stage(side) }
    repeat(40) { harness.frame(meter) }
    harness.idle(1_000, drawEvery = 8, meter = meter)
    meter.end()
    val pearl: AriaPearl = pearls.single()
    assertEquals("$id: il permesso della vita d'ambiente", ambient, pearl.ambient?.allowed)
    val steps = pearl.steps
    val marked = pearl.ambient?.markedFrames ?: 0
    // La lista dei fotogrammi d'ambiente della finestra: quella che l'ascolto dei fotogrammi del vetro confronta (C8b).
    val frames: GlassAmbientFrames = FluidGlassResources.get(compose.activity).renderState(compose.activity.window).ambient
    val windowMarks = frames.marks
    harness.quiet(meter)
    val row: Map<BalanceColumn, Long> = meter.results.getValue("posa")
    val result = Pose(
      steps = pearl.steps - steps,
      marked = (pearl.ambient?.markedFrames ?: 0) - marked,
      windowMarks = frames.marks - windowMarks,
      recordedFrames = meter.cadences["posa"] ?: 0,
      row = row,
      notes = meter.notes.filter { it.startsWith("posa") },
    )
    assertEquals("$id: le invarianti del vetro", emptyList<String>(), meter.violations)
    println(
      "F9.15c respiro | $id | passi ${result.steps} in 125 fotogrammi (segnati d'ambiente ${result.marked}, nella lista della finestra ${result.windowMarks}) | " +
        "fotogrammi con registrazioni ${result.recordedFrames} | " +
        BalanceColumn.entries.filter { it in row }.joinToString(" ") { "${it.label}=${row[it]}" } +
        (if (result.notes.isEmpty()) "" else " | " + result.notes.joinToString("; ")),
    )
    harness.clear()
    repeat(20) { harness.frame() }
    harness.idle(600, drawEvery = 8)
    return result
  }

  private fun measure(name: String, side: Dp, lens: Boolean) {
    val low = pose("$name, gradino basso", side, ambient = false)
    val high = pose("$name, gradino alto", side, ambient = true)
    // Il gradino basso: com'era fino a F9.15b. A riposo dorme, e in due secondi non lavora nessuno.
    assertEquals("$name, gradino basso: a riposo non fa passi", 0, low.steps)
    assertEquals("$name, gradino basso: nessun layer registrato", 0L, low[BalanceColumn.Redraws])
    assertEquals("$name, gradino basso: nessun filtro", 0L, low[BalanceColumn.Effects])
    assertEquals(0L, low[BalanceColumn.Captures])
    // Il gradino alto: respira piano. Un passo ogni due o tre fotogrammi del banco (28 ms di attesa, poi il fotogramma
    // dopo), mai uno a fotogramma.
    assertTrue("$name, gradino alto: ${high.steps} passi in 125 fotogrammi, attesi fra 36 e 64", high.steps in 36..64)
    assertEquals("$name: ogni passo del respiro è segnato come vita d'ambiente", high.steps, high.marked)
    assertEquals("$name: e i segni arrivano nella lista della finestra, quella che il vetro confronta", high.steps, high.windowMarks)
    assertEquals("$name, gradino basso: nessun segno", 0, low.windowMarks)
    assertEquals("$name: il respiro non rilegge lo sfondo", 0L, high[BalanceColumn.Captures])
    assertEquals("$name: il respiro non crea layer, bitmap né programmi", 0L, high[BalanceColumn.Factories])
    assertTrue(
      "$name: i fotogrammi con registrazioni sono ${high.recordedFrames}, i passi ${high.steps}",
      high.recordedFrames in high.steps - 1..high.steps + 1,
    )
    // Gli stessi nodi e layer del vetro di quando dorme: il respiro non ne aggiunge.
    assertEquals(low[BalanceColumn.Nodes], high[BalanceColumn.Nodes])
    assertEquals(low[BalanceColumn.Layers], high[BalanceColumn.Layers])
    if (lens) {
      // Da media: a ogni passo la lente rifà la sua catena (una sfocatura e il suo shader, tre RenderEffect).
      assertTrue(
        "$name: tre filtri a passo, quelli della lente (${high[BalanceColumn.Effects]} filtri per ${high.steps} passi)",
        high[BalanceColumn.Effects] in 3L * (high.steps - 1)..3L * (high.steps + 1),
      )
      assertTrue("$name: ${high[BalanceColumn.Redraws]} registrazioni per ${high.steps} passi", high[BalanceColumn.Redraws] <= 4L * (high.steps + 1))
    } else {
      // Da piccola non c'è lente: nessun nodo del vetro, nessun filtro; si registrano il suo strato e la vista radice.
      assertEquals("$name: nessun nodo del vetro", 0L, high[BalanceColumn.Nodes])
      assertEquals("$name: nessun filtro", 0L, high[BalanceColumn.Effects])
      assertTrue("$name: ${high[BalanceColumn.Redraws]} registrazioni per ${high.steps} passi", high[BalanceColumn.Redraws] <= 2L * (high.steps + 1))
    }
  }

  @Test
  fun `il respiro della Perla piccola costa il suo strato e basta`() = measure("piccola 24 dp", 24.dp, lens = false)

  @Test
  fun `il respiro della Perla media costa il suo strato e i tre filtri della lente`() = measure("media 36 dp", 36.dp, lens = true)
}

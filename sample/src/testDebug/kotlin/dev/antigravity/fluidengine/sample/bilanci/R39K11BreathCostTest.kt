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
 * R39 · K-11 (Fluid Keyboard) · **Quanto costa `breathe = true`**, col banco dei bilanci del vetro, accanto a
 * `F9p15cBreathCostTest`.
 *
 * La tastiera mette la Perla piccola nella sua barra, e sui Samsung senza sfocatura il vetro non arriva mai al gradino
 * più alto: senza `breathe` lì la Perla dorme fra un gesto e l'altro. Con `breathe = true` respira **sul gradino basso**
 * e deve costare quanto il respiro di F9.15c sul gradino alto, non di più: la stessa posa di due secondi a pagina ferma
 * (125 fotogrammi da 16 ms), e
 *
 * - un passo ogni due o tre fotogrammi del banco (trenta al secondo sul dispositivo), mai uno a fotogramma;
 * - ogni passo segnato come vita d'ambiente, fino alla lista della finestra (la finestra non risulta in moto);
 * - niente catture, niente fabbriche (layer, bitmap, programmi), gli stessi nodi e layer di quando dorme;
 * - da piccola nessun nodo del vetro e nessun filtro, e al più due registrazioni a passo (il suo strato e la vista
 *   radice); da media i tre filtri della lente a passo, come sul gradino alto.
 *
 * E di serie (`breathe` falso) sul gradino basso tutto com'era: nessun passo. Le righe misurate si stampano
 * (`R39 K-11 respiro | …`).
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
class R39K11BreathCostTest {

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
  fun stop() {
    FluidGlassDiagnostics.forceAmbientForTesting(null)
    restore.close()
  }

  @Composable
  private fun Stage(side: Dp, breathe: Boolean) {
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
            FluidAriaMark(state = FluidAriaState.Idle, size = side, backdrop = backdrop, breathe = breathe)
          }
        }
      }
    }
  }

  private class Pose(
    val steps: Int,
    val marked: Int,
    val windowMarks: Int,
    val recordedFrames: Int,
    val row: Map<BalanceColumn, Long>,
  ) {
    operator fun get(column: BalanceColumn): Long = row[column] ?: 0L
  }

  private fun pose(id: String, side: Dp, ambient: Boolean, breathe: Boolean): Pose {
    FluidGlassDiagnostics.forceAmbientForTesting(ambient)
    pearls.clear()
    val meter: GlassBalanceMeter = harness.meter(id)
    meter.begin("entrata")
    harness.show { Stage(side, breathe) }
    repeat(40) { harness.frame(meter) }
    harness.idle(1_000, drawEvery = 8, meter = meter)
    meter.end()
    val pearl: AriaPearl = pearls.single()
    assertEquals("$id: il permesso della vita d'ambiente", ambient, pearl.ambient?.allowed)
    val steps = pearl.steps
    val marked = pearl.ambient?.markedFrames ?: 0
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
    )
    assertEquals("$id: le invarianti del vetro", emptyList<String>(), meter.violations)
    println(
      "R39 K-11 respiro | $id | passi ${result.steps} in 125 fotogrammi (segnati d'ambiente ${result.marked}, nella lista della finestra ${result.windowMarks}) | " +
        "fotogrammi con registrazioni ${result.recordedFrames} | " +
        BalanceColumn.entries.filter { it in row }.joinToString(" ") { "${it.label}=${row[it]}" },
    )
    harness.clear()
    repeat(20) { harness.frame() }
    harness.idle(600, drawEvery = 8)
    return result
  }

  private fun measure(name: String, side: Dp, lens: Boolean) {
    val asleep = pose("$name, gradino basso, di serie", side, ambient = false, breathe = false)
    val low = pose("$name, gradino basso, breathe", side, ambient = false, breathe = true)
    val high = pose("$name, gradino alto, di serie", side, ambient = true, breathe = false)
    // Di serie, sul gradino basso: com'era. Nessun passo, nessuna registrazione, nessun filtro.
    assertEquals("$name, di serie sul gradino basso: a riposo non fa passi", 0, asleep.steps)
    assertEquals(0L, asleep[BalanceColumn.Redraws])
    assertEquals(0L, asleep[BalanceColumn.Effects])
    // Con breathe, sul gradino basso: respira piano, un passo ogni due o tre fotogrammi del banco.
    assertTrue("$name, breathe: ${low.steps} passi in 125 fotogrammi, attesi fra 36 e 64", low.steps in 36..64)
    assertEquals("$name, breathe: ogni passo è segnato come vita d'ambiente", low.steps, low.marked)
    assertEquals("$name, breathe: e i segni arrivano nella lista della finestra", low.steps, low.windowMarks)
    assertEquals("$name, breathe: il respiro non rilegge lo sfondo", 0L, low[BalanceColumn.Captures])
    assertEquals("$name, breathe: il respiro non crea layer, bitmap né programmi", 0L, low[BalanceColumn.Factories])
    assertTrue(
      "$name, breathe: i fotogrammi con registrazioni sono ${low.recordedFrames}, i passi ${low.steps}",
      low.recordedFrames in low.steps - 1..low.steps + 1,
    )
    assertEquals("$name, breathe: gli stessi nodi del vetro di quando dorme", asleep[BalanceColumn.Nodes], low[BalanceColumn.Nodes])
    assertEquals("$name, breathe: gli stessi layer di quando dorme", asleep[BalanceColumn.Layers], low[BalanceColumn.Layers])
    // Lo stesso ritmo del respiro del gradino alto (F9.15c), a meno di qualche passo.
    assertTrue("$name: breathe ${low.steps} passi, gradino alto ${high.steps}", kotlin.math.abs(low.steps - high.steps) <= 4)
    if (lens) {
      assertTrue(
        "$name, breathe: tre filtri a passo, quelli della lente (${low[BalanceColumn.Effects]} per ${low.steps} passi)",
        low[BalanceColumn.Effects] in 3L * (low.steps - 1)..3L * (low.steps + 1),
      )
      assertTrue("$name, breathe: ${low[BalanceColumn.Redraws]} registrazioni per ${low.steps} passi", low[BalanceColumn.Redraws] <= 4L * (low.steps + 1))
    } else {
      assertEquals("$name, breathe: nessun nodo del vetro", 0L, low[BalanceColumn.Nodes])
      assertEquals("$name, breathe: nessun filtro", 0L, low[BalanceColumn.Effects])
      assertTrue("$name, breathe: ${low[BalanceColumn.Redraws]} registrazioni per ${low.steps} passi", low[BalanceColumn.Redraws] <= 2L * (low.steps + 1))
    }
  }

  @Test
  fun `breathe sulla Perla piccola senza il gradino alto costa il suo strato e basta`() = measure("piccola 24 dp", 24.dp, lens = false)

  @Test
  fun `breathe sulla Perla media senza il gradino alto costa il suo strato e i tre filtri della lente`() = measure("media 36 dp", 36.dp, lens = true)
}

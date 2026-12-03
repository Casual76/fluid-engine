package dev.antigravity.fluidengine.sample.bilanci

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.sample.novita.NewElementSections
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
 * F8.81 · Quanto costa la barra laterale con le sezioni **sul tablet**: il registro dei bilanci misura gli elementi nuovi nel
 * formato telefono (`F8BalanceTest`, 411 × 891 dp), dove la scena «Posta su tablet» è la pillola. Qui la stessa scena col
 * copione comune, nel Tab S9 in orizzontale (1205 × 753 dp a densità 1): la barra aperta da 280 dp col fondale della
 * finestra, la lista che scorre sotto il dito accanto a lei. Non ha righe nel registro (le righe sono quelle del telefono):
 * stampa le righe misurate («Bilancio misurato [f8p81 tablet]») e fa cadere solo le invarianti (nessuna doppia
 * registrazione o cattura nello stesso fotogramma, nessuna cattura più grande del vetro, la posa ferma, nessuna fabbrica
 * nel moto stabile).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
  sdk = [35],
  qualifiers = "it-w1205dp-h753dp-land-mdpi",
  application = GlassBenchDevice::class,
  shadows = [
    GlassBenchHeap::class, CountingRenderNode::class, CountingBitmap::class, CountingRenderEffect::class,
    CountingRuntimeShader::class,
  ],
)
class F8p81TabletBalanceTest {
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

  @Test
  fun `la barra aperta sul tablet, con la lista che scorre accanto`() {
    val scene = NewElementSections.single { it.pack == "F8.81" }.scenes.single()
    val meter = BalanceRuns.measureNewElement(harness, scene, 0)
    val empty = BalanceFile("f8p81 tablet", emptyList(), emptyList(), emptyMap())
    val problems = meter.compare(empty, scene.id, version = "F8.81", proof = "F8p81TabletBalanceTest")
      .filterNot { "fase misurata senza riga" in it }
    assertTrue("posta-su-tablet sul tablet:\n  ${problems.joinToString("\n  ")}", problems.isEmpty())
  }
}

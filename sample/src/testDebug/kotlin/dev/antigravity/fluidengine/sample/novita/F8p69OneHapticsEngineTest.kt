package dev.antigravity.fluidengine.sample.novita

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.junit4.v2.createComposeRule
import dev.antigravity.fluidengine.foundation.EngineHapticsStrength
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHapticPatterns
import dev.antigravity.fluidengine.ui.haptics.FluidHapticsImpl
import dev.antigravity.fluidengine.ui.haptics.HapticPort
import dev.antigravity.fluidengine.ui.haptics.HapticPrimitiveStep
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.ui.haptics.NoOpFluidHaptics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.69 (K-07.9 della Fluid Keyboard) · **Un motore dell'aptica solo nella finestra.**
 *
 * Una tastiera crea il suo motore (`fluidHapticsFor`) per suonare i tasti. `FluidTheme` ne creava un altro per i
 * componenti, e nella stessa finestra le reti dell'engine (i 70 ms dei controlli, il passo di 50 ms del Cancella tenuto)
 * non si parlavano. Adesso il tema prende quello che gli passi (`FluidTheme(haptics = …)`): i componenti leggono da
 * `LocalFluidHaptics` proprio lui, e la rete e' una.
 *
 * Il vibratore e' finto, come in `FluidKeyHapticsTest`: si prova cosa il motore chiede al vibratore, non cosa si sente.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xhdpi")
class F8p69OneHapticsEngineTest {

  @get:Rule
  val compose = createComposeRule()

  /** Un vibratore finto con le primitive: conta le composizioni e le costanti di piattaforma che gli si chiedono. */
  private class CountingPort : HapticPort {
    val compositions = mutableListOf<List<HapticPrimitiveStep>>()
    var platform = 0
    override val hasVibrator = true
    override fun supportedPrimitives(ids: IntArray): Set<Int> = ids.toSet()
    override fun vibrate(steps: List<HapticPrimitiveStep>, attention: Boolean): Boolean {
      compositions += steps
      return true
    }
    override fun platform(type: HapticFeedbackType) {
      platform++
    }
    override val systemHapticsEnabled = true
    override val powerSave = false

    val total: Int get() = compositions.size + platform
  }

  private var now = 1_000L

  @Before
  fun start() = FluidGlassDiagnostics.resetForTesting()

  @After
  fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun engine(port: HapticPort, enabled: () -> Boolean = { true }, strength: () -> Float = { EngineHapticsStrength.Default }) =
    FluidHapticsImpl(port, enabled = enabled, clock = { now }, strength = strength)

  /** Il motore che i componenti leggono sotto un `FluidTheme` con questi parametri. */
  private fun seenUnderTheme(settings: EngineSettings = EngineSettings(), shared: FluidHaptics? = null): FluidHaptics {
    var seen: FluidHaptics? = null
    compose.setContent {
      FluidTheme(settings = settings, haptics = shared) { seen = LocalFluidHaptics.current }
    }
    compose.waitForIdle()
    return seen!!
  }

  @Test
  fun `il tema da' ai componenti proprio il motore che gli passi`() {
    val shared = engine(CountingPort())
    assertSame("i componenti devono leggere il motore della tastiera, non uno nuovo", shared, seenUnderTheme(shared = shared))
  }

  @Test
  fun `senza il motore passato il tema ne crea uno suo, come prima`() {
    val other = engine(CountingPort())
    val seen = seenUnderTheme()
    assertNotSame(other, seen)
    assertNotSame("il tema crea un motore vero, non quello muto delle anteprime", NoOpFluidHaptics, seen)
  }

  @Test
  fun `lo stesso istante detto dal tasto e da un controllo suona una volta sola`() {
    val port = CountingPort()
    val shared = engine(port)
    val underTheme = seenUnderTheme(shared = shared)

    now = 1_000
    shared.play(FluidHapticEvent.Tap) // la tastiera
    now = 1_030
    underTheme.play(FluidHapticEvent.Tap) // un controllo del tema, 30 ms dopo: e' lo stesso momento
    assertEquals("un motore, una rete dei 70 ms: una vibrazione", 1, port.total)

    now = 1_030 + FluidHapticPatterns.CoalesceWindowMillis // fuori dalla finestra suona di nuovo
    underTheme.play(FluidHapticEvent.Tap)
    assertEquals(2, port.total)
  }

  @Test
  fun `con due motori sullo stesso vibratore le reti non si parlano (il difetto di prima)`() {
    // Cio' che succedeva con il motore della tastiera e quello del tema: due istanze, due reti. Identica prima e dopo:
    // e' la gemella che spiega perche' il parametro esiste.
    val port = CountingPort()
    val keyboard = engine(port)
    val theme = engine(port)
    now = 1_000
    keyboard.play(FluidHapticEvent.Tap)
    now = 1_030
    theme.play(FluidHapticEvent.Tap)
    assertEquals("due motori: lo stesso momento suona due volte", 2, port.total)
  }

  @Test
  fun `KeyTap continua a suonare ogni tasto, dieci a 40 ms fanno dieci vibrazioni`() {
    val port = CountingPort()
    val shared = engine(port)
    val underTheme = seenUnderTheme(shared = shared)
    now = 5_000
    repeat(10) { i ->
      // Un tasto alla volta dalla tastiera e dal tema, alternati: la rete dei 70 ms non li fonde.
      (if (i % 2 == 0) shared else underTheme).play(FluidHapticEvent.KeyTap)
      now += 40
    }
    assertEquals(10, port.total)
    assertTrue(port.compositions.all { it == FluidHapticPatterns.composition(FluidHapticEvent.KeyTap) })
  }

  /** Quante ripetizioni del Cancella suonano se una chiamata ogni 20 ms per mezzo secondo arriva alternata da due parti. */
  private fun repeatsAlternating(first: FluidHaptics, second: FluidHaptics, port: CountingPort): Int {
    now = 10_000
    var t = 0
    while (t <= 500) {
      now = 10_000L + t
      (if ((t / 20) % 2 == 0) first else second).play(FluidHapticEvent.KeyRepeat)
      t += 20
    }
    return port.total
  }

  @Test
  fun `KeyRepeat tiene il suo passo di 50 ms anche detto da due parti`() {
    val port = CountingPort()
    val shared = engine(port)
    val underTheme = seenUnderTheme(shared = shared)
    // 0, 60, 120, 180, 240, 300, 360, 420 e 480 ms: uno ogni 50 ms o poco piu', qualunque sia la parte che lo chiede.
    assertEquals(9, repeatsAlternating(shared, underTheme, port))
  }

  @Test
  fun `con due motori il passo del Cancella tenuto si sfaldava (il difetto di prima)`() {
    val port = CountingPort()
    // Ognuno vede solo meta' delle chiamate e ne lascia passare di piu': 7 e 7, in tutto 14 invece di 9.
    assertEquals(14, repeatsAlternating(engine(port), engine(port), port))
  }

  @Test
  fun `l'interruttore del motore passato vale piu' di quello delle impostazioni, se e' acceso`() {
    // Le impostazioni dicono «aptica spenta», il motore della tastiera dice «accesa»: vale il motore.
    val port = CountingPort()
    seenUnderTheme(EngineSettings(hapticsEnabled = false), engine(port, enabled = { true })).play(FluidHapticEvent.Tap)
    assertEquals(1, port.total)
  }

  @Test
  fun `l'interruttore del motore passato vale piu' di quello delle impostazioni, se e' spento`() {
    // E al contrario: impostazioni accese, motore spento (l'interruttore della tastiera).
    val port = CountingPort()
    seenUnderTheme(EngineSettings(hapticsEnabled = true), engine(port, enabled = { false })).play(FluidHapticEvent.Tap)
    assertEquals(0, port.total)
  }

  @Test
  fun `la forza e' quella del motore passato, non quella delle impostazioni`() {
    // Le impostazioni dicono x2, il motore x1: il colpo e' quello disegnato.
    val port = CountingPort()
    seenUnderTheme(EngineSettings(hapticsStrength = 2f), engine(port, strength = { 1f })).play(FluidHapticEvent.KeyTap)
    assertEquals(listOf(FluidHapticPatterns.composition(FluidHapticEvent.KeyTap)), port.compositions)
  }
}

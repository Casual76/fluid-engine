package dev.antigravity.fluidglass.so1

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidglass.contract.Step
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val Sole = "Ora del giorno"

/** Il passo 2 col guscio vero e una sabbia finta: il dito, il sole, l'ora, i tick, la tastiera. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi")
class SoleTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val scena by lazy { Scena(compose) }

  @Before fun start() { FluidGlassDiagnostics.resetForTesting(); FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false) }
  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun show(window: DpSize? = null) = scena.show(Step.Sun, window = window)
  private val done get() = scena.journey.current.isDone
  private val centre get() = scena.piece.center

  private fun assertOnTrack(hour: Float, where: String) {
    val at = scena.onTrack(hour)
    assertEquals("$where x", at.x, centre.x, 1.5f); assertEquals("$where y", at.y, centre.y, 1.5f)
  }

  /** Il dito percorre la pista dalle [from] alle [to], un fotogramma per passo di [step] ore. */
  private fun sweep(from: Float, to: Float, step: Float, each: () -> Unit = {}) {
    val n = (abs(to - from) / step).toInt()
    for (i in 1..n) { scena.move(scena.onTrack(from + (to - from) * i / n)); each() }
  }

  @Test fun `trascinando il sole l'ora cambia, e dopo quattro ore il gesto e' riuscito`() {
    show()
    assertEquals(7.5f, scena.hour, .01f); assertOnTrack(7.5f, "di partenza"); assertFalse(done)
    scena.down(centre)
    sweep(7.5f, 10.5f, .25f); scena.frames(30)
    assertEquals(10.5f, scena.hour, .1f); assertFalse("tre ore non bastano", done)
    sweep(10.5f, 12.5f, .25f); scena.frames(30)
    assertTrue("cinque ore bastano", done); assertEquals(12.5f, scena.hour, .1f)
    scena.up(); scena.rest()
    assertOnTrack(scena.hour, "lasciato"); assertEquals(12.5f, scena.hour, .1f)
    scena.still("sole fermo")
  }

  @Test fun `toccare la frase o le cifre non muove il sole, toccare la pista lo porta li' ma non e' strada`() {
    show()
    val s = scena.stage
    scena.down(Offset(150f, 690f)); scena.move(Offset(300f, 400f)); scena.up()
    scena.down(Offset(s.sand.orbitX, s.sand.orbitY)); scena.move(Offset(s.sand.orbitX + 60f, s.sand.orbitY)); scena.up(); scena.rest()
    assertEquals(7.5f, scena.hour, .01f)
    scena.down(scena.onTrack(19.5f)); scena.frames(60); scena.up(); scena.rest()
    assertEquals(19.5f, scena.hour, .1f); assertOnTrack(19.5f, "portato")
    assertFalse("un tocco non e' il gesto", done)
  }

  @Test fun `un giro intero passa mezzanotte senza salti`() {
    show()
    scena.down(centre)
    var last = centre; var lastHour = scena.hour
    sweep(7.5f, 31.5f, .2f) {
      val jump = (centre - last).getDistance()
      assertTrue("la goccia salta di $jump alle ${scena.hour}", jump < 28f)
      var turned = scena.hour - lastHour; if (turned < -12f) turned += 24f; if (turned > 12f) turned -= 24f
      assertTrue("l'ora salta: $lastHour → ${scena.hour}", turned > -.05f && turned < .7f)
      last = centre; lastHour = scena.hour
    }
    scena.up(); scena.rest()
    assertEquals(7.5f, scena.hour, .1f); assertOnTrack(7.5f, "un giro dopo")
  }

  @Test fun `preso mentre il vetro e' ancora in volo non salta`() {
    scena.show(Step.Drop)
    scena.ui { scena.journey.next() }; scena.frames(17) // 0,28 secondi: il passaggio non ascolta per 0,22
    var last = centre
    scena.down(last)
    assertTrue("la goccia salta di ${(centre - last).getDistance()} al tocco", (centre - last).getDistance() < 24f)
    last = centre
    repeat(30) { i ->
      scena.move(centre + Offset(.5f, 0f)); val jump = (centre - last).getDistance()
      assertTrue("fotogramma $i: salta di $jump", jump < 30f); last = centre
    }
    scena.up(); scena.rest()
    assertOnTrack(scena.hour, "in volo")
  }

  @Test fun `a meta' trascinamento ci si ripensa e il sole resta alla sua ora, senza salti`() {
    scena.show(Step.Drop)
    scena.ui { scena.journey.next() }; scena.rest()
    scena.down(centre); sweep(7.5f, 15f, .25f)
    var last = centre
    scena.ui { scena.journey.commitBack() }
    repeat(8) { scena.frame(); assertTrue("salta tornando indietro", (centre - last).getDistance() < 45f); last = centre }
    assertEquals(Step.Drop, scena.journey.step)
    val hour = scena.hour
    scena.up()
    scena.ui { scena.journey.next() }
    repeat(30) { scena.frame(); assertTrue("salta tornando al sole", (centre - last).getDistance() < 45f); last = centre }
    scena.rest()
    assertEquals(Step.Sun, scena.journey.step); assertEquals(hour, scena.hour, .2f); assertOnTrack(scena.hour, "tornato")
  }

  @Test fun `Indietro di Android annullato a meta' non muove il sole`() {
    scena.show(Step.Sun)
    scena.down(centre); sweep(7.5f, 17f, .25f); scena.up(); scena.rest()
    val at = centre; val hour = scena.hour
    val back = compose.activity.onBackPressedDispatcher
    scena.ui { back.dispatchOnBackStarted(BackEventCompat(0f, 400f, 0f, BackEventCompat.EDGE_LEFT)) }; scena.frame()
    for (i in 1..8) { scena.ui { back.dispatchOnBackProgressed(BackEventCompat(i * 12f, 400f, i / 8f, BackEventCompat.EDGE_LEFT)) }; scena.frame() }
    scena.ui { back.dispatchOnBackCancelled() }; scena.rest()
    assertEquals(Step.Sun, scena.journey.step); assertEquals(hour, scena.hour, .01f)
    assertEquals(at.x, centre.x, 1.5f); assertEquals(at.y, centre.y, 1.5f)
  }

  @Test fun `mentre si trascina non si ricompone niente`() {
    show()
    scena.down(centre); sweep(7.5f, 7.9f, .1f); scena.frames(3); sweep(7.9f, 8.2f, .1f)
    val before = scena.recompositions()
    sweep(8.2f, 10.8f, .1f)
    assertEquals("ricomposizioni in ${((10.8f - 8.2f) / .1f).toInt()} fotogrammi di trascinamento", before, scena.recompositions())
    scena.up(); scena.rest()
  }

  @Test fun `un tick a ogni ora andando piano, nessuno girando in fretta`() {
    show()
    scena.down(centre); sweep(7.5f, 11.5f, .06f); scena.frames(40); scena.up(); scena.rest()
    assertEquals("piano: ${scena.haptics.played}", 4, scena.haptics.played.count { it == FluidHapticEvent.Tick })
    scena.haptics.played.clear()
    scena.down(centre); sweep(11.5f, 23.5f, 2f); scena.frames(40); scena.up(); scena.rest()
    assertTrue("in fretta: ${scena.haptics.played}", scena.haptics.played.count { it == FluidHapticEvent.Tick } <= 2)
  }

  @Test fun `il lettore di schermo legge e sceglie l'ora, e il cursore vale da gesto`() {
    show()
    assertEquals("07:30", scena.said(Sole))
    compose.onNodeWithContentDescription(Sole).performSemanticsAction(SemanticsActions.SetProgress) { it(15f) }; scena.arrived()
    assertEquals(15f, scena.hour, .01f); assertOnTrack(15f, "setProgress"); assertEquals("15:00", scena.said(Sole))
    assertTrue("sette ore e mezza di strada", done)
    val range = compose.onNodeWithContentDescription(Sole).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)!!
    assertEquals(15f, range.current, .01f); assertEquals(0f..24f, range.range)
  }

  @Test fun `con le frecce della tastiera il sole gira di un'ora`() {
    show()
    scena.ui { scena.keyboard = true }; scena.frames(2)
    compose.onNodeWithContentDescription(Sole).performSemanticsAction(SemanticsActions.RequestFocus); scena.frame()
    compose.onNodeWithContentDescription(Sole).performKeyInput { pressKey(Key.DirectionRight) }; scena.arrived()
    assertEquals(8.5f, scena.hour, .05f)
    compose.onNodeWithContentDescription(Sole).performKeyInput { pressKey(Key.DirectionLeft) }; scena.arrived()
    compose.onNodeWithContentDescription(Sole).performKeyInput { pressKey(Key.DirectionLeft) }; scena.arrived()
    assertEquals(6.5f, scena.hour, .05f); assertOnTrack(6.5f, "tastiera")
  }

  @Test fun `col movimento ridotto il sole arriva subito`() {
    scena.settings = EngineSettings(reducedMotion = true)
    show()
    scena.down(centre); scena.move(scena.onTrack(16f))
    assertEquals(16f, scena.hour, .01f); assertOnTrack(16f, "ridotto")
    scena.up(); scena.still("movimento ridotto")
  }

  @Test fun `girando il tablet il sole resta alla sua ora`() {
    show(DpSize(360.dp, 780.dp))
    scena.down(centre); sweep(7.5f, 20f, .3f); scena.frames(30); scena.up(); scena.rest()
    val hour = scena.hour
    scena.ui { scena.size = DpSize(1205.dp, 753.dp) }; scena.frames(3); scena.rest()
    assertEquals(hour, scena.hour, .01f); assertOnTrack(hour, "sdraiato")
    scena.ui { scena.size = DpSize(360.dp, 780.dp) }; scena.frames(3); scena.rest()
    assertOnTrack(hour, "di nuovo in piedi")
  }

  @Test fun `il gesto annullato dal sistema lascia il sole sulla pista`() {
    show()
    scena.down(centre); sweep(7.5f, 9f, .25f); scena.cancel(); scena.rest()
    assertOnTrack(scena.hour, "annullato"); scena.still("annullato")
  }

  @Test fun `toccata la pista dall'altra parte la goccia va per la pista, non per la corda`() {
    show()
    scena.down(scena.onTrack(19.5f))
    val s = scena.stage.sand
    repeat(30) {
      scena.frame()
      val l = kotlin.math.hypot((centre.x - s.orbitX) / s.orbitA, (centre.y - s.orbitY) / s.orbitB)
      assertTrue("fuori dalla pista: $l", abs(l - 1f) * minOf(s.orbitA, s.orbitB) < 3f)
    }
    scena.up(); scena.rest()
  }
}

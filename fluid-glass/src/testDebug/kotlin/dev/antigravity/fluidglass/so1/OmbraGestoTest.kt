package dev.antigravity.fluidglass.so1

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.steps.s03.ShadeScene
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

private const val Targa = "Porta la targa all’ombra"

/** Dove va la targa del passo 3: solo posizioni, senza leggere lo sfondo (quello e' di [OmbraTest]). */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi")
class OmbraGestoTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val scena by lazy { Scena(compose) }

  @Before fun start() { FluidGlassDiagnostics.resetForTesting(); FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false) }
  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun show(window: DpSize? = null) = scena.show(Step.Shade, window = window)
  private val centre get() = scena.piece.center

  /** Il dito trascina la targa da dov'e' di [by] in [frames] fotogrammi e la lascia ancora in corsa; [each] a ogni fotogramma, anche dopo. */
  private fun throwIt(by: Offset, frames: Int, each: () -> Unit = {}) {
    val from = centre
    scena.down(from)
    for (i in 1..frames) { scena.move(from + by * (i / frames.toFloat())); each() }
    scena.up()
    repeat(70) { scena.frame(); each() }
  }

  private fun dragTo(to: Offset) { val from = centre; scena.down(from); for (i in 1..20) scena.move(from + (to - from) * (i / 20f)); scena.frames(20); scena.up(); scena.rest() }

  @Test fun `toccare la sabbia o la frase non muove la targa`() {
    show()
    val home = centre
    scena.down(Offset(180f, 500f)); scena.move(Offset(180f, 650f)); scena.up()
    scena.down(Offset(100f, 690f)); scena.move(Offset(100f, 100f)); scena.up()
    scena.rest()
    assertEquals(home, centre)
  }

  @Test fun `scagliata contro ogni bordo non esce mai dallo schermo, nemmeno nel rimbalzo`() {
    show()
    val size = scena.stage.size
    for (by in listOf(Offset(-700f, 0f), Offset(700f, 0f), Offset(0f, -700f), Offset(0f, 900f), Offset(-700f, -700f), Offset(700f, 900f))) for (frames in listOf(4, 12)) {
      var left = 1e9f; var top = 1e9f; var right = 0f; var bottom = 0f
      throwIt(by, frames) { val r = scena.piece; left = minOf(left, r.left); top = minOf(top, r.top); right = maxOf(right, r.right); bottom = maxOf(bottom, r.bottom) }
      // La targa premuta e' piu' grande dell'8%: 9,5 px per parte in larghezza, 3 in altezza.
      val where = "lancio $by in $frames: da ($left, $top) a ($right, $bottom)"
      assertTrue(where, left >= -5f && right <= size.width + 5f)
      assertTrue(where, top >= 34f && bottom <= 660f)
      scena.rest()
      val r = scena.piece
      assertTrue("$where, a riposo $r", r.left >= 5f && r.right <= size.width - 5f && r.top >= 43f && r.bottom <= 649f)
      clearOfShell(where)
    }
  }

  private fun clearOfShell(where: String) {
    val piece = scena.journey.guide.pieces.single()
    for (busy in scena.stage.taken(Step.Shade)) assertTrue("$where: la targa ${piece.frame} tocca ${busy.frame}", Stage.distance(piece, busy) >= 0f)
  }

  @Test fun `in ogni finestra, col testo normale e al 200 per cento, trascinata in giro non copre niente`() {
    show(DpSize(360.dp, 780.dp))
    for (window in listOf(DpSize(360.dp, 780.dp), DpSize(360.dp, 390.dp), DpSize(602.dp, 753.dp), DpSize(1205.dp, 753.dp))) for (scale in listOf(1f, 2f)) {
      scena.ui { scena.size = window; scena.fontScale = scale }; scena.frames(3); scena.rest()
      clearOfShell("$window x$scale, arrivata")
      val w = scena.stage.size.width.toFloat(); val h = scena.stage.size.height.toFloat()
      for (to in listOf(Offset(30f, 30f), Offset(w - 30f, 40f), Offset(w / 2f, h - 30f), Offset(30f, h - 60f), Offset(w / 2f, h / 2f))) {
        dragTo(to)
        clearOfShell("$window x$scale, verso $to")
      }
    }
  }

  @Test fun `lanciata in mezzo va avanti con lo slancio, senza salti`() {
    show()
    val from = centre
    scena.down(from)
    for (i in 1..5) scena.move(from + Offset(0f, i * 30f))
    var last = centre; val released = centre.y
    scena.up()
    var lowest = released
    repeat(60) { scena.frame(); val jump = (centre - last).getDistance(); assertTrue("salta di $jump", jump < 40f); last = centre; lowest = maxOf(lowest, centre.y) }
    assertTrue("il lancio la porta piu' giu' di dove si e' lasciata: $released -> $lowest", lowest > released + 20f)
  }

  @Test fun `presa mentre rimbalza torna sotto il dito senza salti`() {
    show()
    val from = centre
    scena.down(from)
    for (i in 1..5) scena.move(from + Offset(0f, i * 30f))
    scena.up(); scena.frames(3)
    var last = centre
    scena.down(centre)
    assertTrue("salta di ${(centre - last).getDistance()}", (centre - last).getDistance() < 30f)
    last = centre
    for (i in 1..10) { scena.move(last + Offset(6f, 0f)); val jump = (centre - last).getDistance(); assertTrue("salta di $jump", jump < 20f); last = centre }
    scena.up(); scena.rest()
  }

  @Test fun `il gesto annullato dal sistema la ferma dov'e'`() {
    show()
    val from = centre
    scena.down(from); for (i in 1..10) scena.move(from + Offset(0f, i * 15f))
    val at = centre
    scena.cancel(); scena.rest()
    assertEquals(at.y, centre.y, 3f); scena.still("annullata")
  }

  @Test fun `con le frecce la targa va all'ombra e torna`() {
    show()
    scena.ui { scena.keyboard = true }; scena.frames(2)
    compose.onNodeWithContentDescription(Targa).performSemanticsAction(SemanticsActions.RequestFocus); scena.frame()
    compose.onNodeWithContentDescription(Targa).performKeyInput { pressKey(Key.DirectionDown) }; scena.arrived()
    assertEquals(true, whollyOneSide(scena.stage, centre))
    compose.onNodeWithContentDescription(Targa).performKeyInput { pressKey(Key.DirectionUp) }; scena.arrived()
    assertEquals(false, whollyOneSide(scena.stage, centre))
  }

  @Test fun `lasciando la targa la scritta che svanisce non si taglia`() {
    show()
    fun width() = compose.onNodeWithTag(ShadeScene.WordsTag, useUnmergedTree = true).fetchSemanticsNode().size.width
    val whole = width()
    // Verso la goccia piu' stretta del passo 4, e indietro verso quella del sole: la scritta resta larga com'era.
    for (to in listOf(Step.Split, Step.Sun)) {
      scena.ui { scena.journey.go(to, null, seamless = false) }
      val old = scena.journey.slots.first { it.step == Step.Shade }
      var seen = 0
      repeat(10) { scena.frame(); if (old.presence > .05f) { assertEquals("verso $to, fotogramma $it", whole, width()); seen++ } }
      assertTrue("il passaggio non si e' visto", seen > 3)
      scena.rest()
      scena.ui { scena.journey.go(Step.Shade, null, seamless = false) }; scena.rest()
    }
  }

  /** Ripensandoci a meta' del passaggio 2>3 e' la targa, il passo «d'arrivo», che se ne va, e il vetro torna goccia. */
  @Test fun `tornando indietro a meta' del passaggio dal sole la scritta non si taglia`() {
    show()
    fun width() = compose.onNodeWithTag(ShadeScene.WordsTag, useUnmergedTree = true).fetchSemanticsNode().size.width
    val whole = width()
    scena.ui { scena.journey.go(Step.Sun, null, seamless = false) }; scena.rest()
    scena.ui { scena.journey.go(Step.Shade, null, seamless = false) }; scena.frames(34)
    val shade = scena.journey.slots.first { it.step == Step.Shade }
    scena.ui { scena.journey.commitBack() }
    var seen = 0
    repeat(12) { scena.frame(); if (shade.presence > .05f) { assertEquals("fotogramma $it", whole, width()); seen++ } }
    assertTrue("il passaggio non si e' visto: $seen", seen > 0)
  }

  // Prima di Android 13 l'engine non legge lo sfondo: il lato lo da' il guscio dalla duna, e il passo si completa col gesto.
  @Test @Config(sdk = [32]) fun `su Android 12 la scritta segue la duna e il passo si riesce`() = turnsOn()
  @Test @Config(sdk = [28]) fun `su Android 9 la scritta segue la duna e il passo si riesce`() = turnsOn()

  private fun turnsOn() {
    show()
    assertEquals("Al sole", scena.said(Targa)); assertFalse(scena.journey.current.isDone)
    dragTo(Offset(180f, 515f))
    assertEquals("All’ombra", scena.said(Targa)); assertTrue("il passo non si riesce col gesto", scena.journey.current.isDone)
    assertEquals(1, scena.haptics.played.count { it == FluidHapticEvent.Threshold })
    dragTo(Offset(180f, 199f))
    assertEquals("Al sole", scena.said(Targa)); assertEquals(2, scena.haptics.played.count { it == FluidHapticEvent.Threshold })
  }

  @Test fun `girando il tablet la targa resta dal suo lato`() {
    show(DpSize(360.dp, 780.dp))
    dragTo(Offset(180f, 515f))
    assertEquals(true, whollyOneSide(scena.stage, centre))
    scena.ui { scena.size = DpSize(1205.dp, 753.dp) }; scena.frames(3); scena.rest()
    assertTrue("sdraiato: sotto il confine", ShadeScene.inShade(scena.stage, centre))
    scena.ui { scena.size = DpSize(360.dp, 780.dp) }; scena.frames(3); scena.rest()
    assertEquals(true, whollyOneSide(scena.stage, centre))
  }
}

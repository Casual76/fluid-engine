package dev.antigravity.fluidglass.so1

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.op1.DispositivoDiProva
import dev.antigravity.fluidglass.op1.MemoriaDiProva
import dev.antigravity.fluidglass.op1.VetroSulPc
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val Targa = "Porta la targa all’ombra"

/** Il passo 3 col vetro dell'engine vero, che legge lo sfondo sotto di se', sopra una duna a due colori piatti. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi", application = DispositivoDiProva::class, shadows = [MemoriaDiProva::class])
class OmbraTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val scena by lazy { Scena(compose) }
  private var glass: VetroSulPc? = null

  @Before fun start() { glass = VetroSulPc() }
  @After fun stop() { glass?.close(); FluidGlassDiagnostics.resetForTesting() }

  private fun show(window: DpSize? = null) { scena.show(Step.Shade, DunaPiatta(), window); settle(20) }

  private val centre get() = scena.piece.center
  private val dark get() = scena.journey.current.guide.isOnDark
  private val done get() = scena.journey.current.isDone
  private val word get() = scena.said(Targa)

  /**
   * Il vetro legge lo sfondo quando la finestra si disegna. Un disegno vero costa mezzo secondo sul PC: se ne fa uno ogni [every] fotogrammi,
   * uno solo, sulla stessa immagine.
   */
  private var picture: Bitmap? = null
  private var ticks = 0
  private fun draw() {
    val window = compose.activity.window
    val bitmap = picture ?: Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888).also { picture = it }
    var result = -1
    PixelCopy.request(window, bitmap, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    check(result == PixelCopy.SUCCESS) { "PixelCopy: $result" }
  }
  private fun tick(every: Int = 4) { scena.frame(); if (ticks++ % every == 0) draw() }
  private fun settle(n: Int) = repeat(n) { tick() }

  private fun shadeSpot() = Offset(180f, 780f * .66f)

  /** Il dito trascina la targa da dov'e' fino a [to] in [frames] fotogrammi, e dice quante volte il lato e' cambiato. */
  private fun drag(to: Offset, frames: Int, after: Int = 64): Int {
    var flips = 0; var last = dark
    fun note() { if (dark != last) { flips++; last = dark } }
    scena.down(centre)
    val from = centre
    for (i in 1..frames) { scena.move(from + (to - from) * (i / frames.toFloat())); if (i % 2 == 0) draw(); note() }
    repeat(after) { tick(); note() }
    scena.up()
    repeat(after) { tick(); note() }
    return flips
  }

  @Test fun `la targa gira una volta sola per attraversamento, a tre velocita'`() {
    show()
    assertFalse("al sole, di giorno: chiara", dark); assertEquals("Al sole", word)
    val home = centre
    val seen = ArrayList<String>()
    for (frames in listOf(60, 24, 8)) {
      val down = drag(shadeSpot(), frames)
      seen += "$frames fotogrammi giu': $down"
      assertEquals("giu' in $frames: $seen", 1, down); assertTrue("all'ombra", dark); assertEquals("All’ombra", word)
      val up = drag(home, frames)
      seen += "$frames fotogrammi su: $up"
      assertEquals("su in $frames: $seen", 1, up); assertFalse("di nuovo al sole", dark); assertEquals("Al sole", word)
    }
    println(seen.joinToString("\n"))
    // Un colpo per ogni giro fatto dal dito, uno solo.
    assertEquals("${scena.haptics.played}", 6, scena.haptics.played.count { it == FluidHapticEvent.Threshold })
  }

  @Test fun `riuscito al primo giro, e la targa resta dove si e' lasciata`() {
    show()
    assertFalse(done)
    drag(shadeSpot(), 24, 70)
    assertTrue("all'ombra", dark); assertTrue("il gesto e' riuscito", done)
    val spot = centre
    scena.still("targa all'ombra")
    // Rimessa al sole resta riuscito.
    drag(Offset(180f, 199f), 24, 70); assertTrue(done)
    assertTrue("${spot}", spot.y > 400f)
  }

  @Test fun `senza il dito il lato non fa riuscire niente, nemmeno girando il tablet`() {
    show(DpSize(360.dp, 780.dp))
    scena.ui { scena.size = DpSize(1205.dp, 753.dp) }; settle(60)
    scena.ui { scena.size = DpSize(360.dp, 780.dp) }; settle(60)
    assertFalse("nessuno l'ha mossa", done); assertTrue(scena.haptics.played.isEmpty())
  }

  @Test fun `toccare la sabbia o la frase non muove la targa`() {
    show()
    val home = centre
    scena.down(Offset(180f, 500f)); scena.move(Offset(180f, 650f)); scena.up()
    scena.down(Offset(100f, 690f)); scena.move(Offset(100f, 100f)); scena.up()
    scena.rest()
    assertEquals(home, centre)
  }

  @Test fun `la targa trascinata resta in vista`() {
    show()
    drag(Offset(-500f, -500f), 12, 10)
    assertTrue("${scena.piece}", scena.piece.left >= 0f && scena.piece.top >= 40f)
    drag(Offset(900f, 2000f), 12, 10)
    assertTrue("${scena.piece}", scena.piece.right <= 360f && scena.piece.bottom < 640f)
  }

  @Test fun `lanciata va avanti e si ferma dentro lo schermo, senza salti`() {
    show()
    scena.down(centre)
    for (i in 1..5) scena.move(Offset(180f, 199f + i * 30f))
    var last = centre
    scena.up()
    var moved = 0f
    repeat(60) { tick(8); val j = (centre - last).getDistance(); assertTrue("salta di $j", j < 40f); moved += j; last = centre }
    assertTrue("il lancio la porta piu' giu' di dove si e' lasciata: $moved", moved > 4f)
  }

  @Test fun `l'azione del lettore di schermo porta la targa all'ombra e poi di nuovo al sole`() {
    show()
    compose.onNodeWithContentDescription(Targa).performSemanticsAction(SemanticsActions.OnClick); settle(100)
    assertEquals("All’ombra", word); assertTrue(done); assertEquals(true, whollyOneSide(scena.stage, centre))
    compose.onNodeWithContentDescription(Targa).performSemanticsAction(SemanticsActions.OnClick); settle(100)
    assertEquals("Al sole", word); assertEquals(false, whollyOneSide(scena.stage, centre))
  }

  @Test fun `con le frecce la targa va all'ombra e torna`() {
    show()
    scena.ui { scena.keyboard = true }; scena.frames(2)
    compose.onNodeWithContentDescription(Targa).performSemanticsAction(SemanticsActions.RequestFocus); scena.frame()
    compose.onNodeWithContentDescription(Targa).performKeyInput { pressKey(Key.DirectionDown) }; settle(100)
    assertEquals(true, whollyOneSide(scena.stage, centre))
    compose.onNodeWithContentDescription(Targa).performKeyInput { pressKey(Key.DirectionUp) }; settle(100)
    assertEquals(false, whollyOneSide(scena.stage, centre))
  }

  @Test fun `con meno trasparenza la targa gira lo stesso, e il passo si riesce`() {
    scena.solid = true
    show()
    assertEquals("Al sole", word)
    drag(shadeSpot(), 24, 20)
    assertEquals("All’ombra", word); assertTrue(done)
  }

  @Test fun `girando il tablet la targa resta dal suo lato`() {
    show(DpSize(360.dp, 780.dp))
    drag(shadeSpot(), 24, 50)
    assertEquals(true, whollyOneSide(scena.stage, centre))
    scena.ui { scena.size = DpSize(1205.dp, 753.dp) }; settle(40)
    assertTrue("sdraiato: sotto il confine", ShadeScene.inShade(scena.stage, centre))
    scena.ui { scena.size = DpSize(360.dp, 780.dp) }; settle(40)
    assertEquals(true, whollyOneSide(scena.stage, centre))
  }
}

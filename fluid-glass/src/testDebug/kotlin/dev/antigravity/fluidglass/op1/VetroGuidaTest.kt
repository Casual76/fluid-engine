@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.op1

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidglass.JourneyApp
import dev.antigravity.fluidglass.contract.RegiaStart
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.guide.Journey
import dev.antigravity.fluidglass.prefs.JourneyPrefs
import dev.antigravity.fluidglass.world.SandWorld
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
 * La prova che decide: un solo stato dell'engine attraversa due passaggi, la targa che si divide in cinque e le cinque che tornano una, col vetro e
 * la sabbia veri. Le strisce si guardano; i numeri dicono che la geometria dell'engine e' quella della sabbia in ogni fotogramma.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi", application = DispositivoDiProva::class, shadows = [MemoriaDiProva::class])
class VetroGuidaTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private lateinit var glass: VetroSulPc
  private lateinit var journey: Journey

  @Before fun start() { glass = VetroSulPc() }
  @After fun stop() = glass.close()

  private fun show(step: Step) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(EngineSettings(), systemBars = false) {
        val context = LocalContext.current; val density = LocalDensity.current
        val world = remember { SandWorld(density.density, assets = context.assets) { null } }
        JourneyApp(remember { JourneyPrefs(context) }, world, RegiaStart(step), watch = { journey = it })
      }
    }
    until("la sabbia di $step e' pronta") { ::journey.isInitialized && journey.toPrepare == null && journey.guide.isResting }
    repeat(30) { frame() }
  }

  private fun frame() = Banco.frame(compose.mainClock)
  /** I conti della sabbia girano su un altro filo, col tempo vero. */
  private fun until(what: String, done: () -> Boolean) {
    val stop = System.nanoTime() + 60_000_000_000L
    while (!done()) { check(System.nanoTime() < stop) { "mai: $what" }; frame(); Thread.sleep(2) }
  }

  private fun shot() = Banco.shot(compose.activity.window)

  /** Vetro dell'engine e pietre della sabbia: lo stesso riquadro, pezzo per pezzo. */
  private fun together(when_: String) {
    val rects = journey.guide.physics.ensurePlan().let { p -> List(p.pieceCount) { i -> p.pieceRects.copyOfRange(i * 4, i * 4 + 4) } }
    val stones = journey.input.stones
    assertEquals(when_, stones.size, rects.size)
    stones.zip(rects).forEach { (s, r) ->
      assertEquals(when_, s.center.x, r[0], .01f); assertEquals(when_, s.center.y, r[1], .01f)
      assertEquals(when_, s.size.width / 2f, r[2], .01f); assertEquals(when_, s.size.height / 2f, r[3], .01f)
    }
  }

  /** Un secondo dopo lo stop, col vetro vero, nessuno chiede piu' fotogrammi. */
  private fun still(where: String) {
    repeat(63) { frame() }
    val from = compose.mainClock.currentTime
    compose.mainClock.autoAdvance = true; compose.waitForIdle(); compose.mainClock.autoAdvance = false
    assertTrue("$where: ${compose.mainClock.currentTime - from} ms di animazioni da fermo", compose.mainClock.currentTime - from <= 16)
  }

  @Test fun `due passaggi col vetro vero`() {
    println("pezzi che il PC disegna: ${glass.pieces}")
    show(Step.Shade)
    Banco.save(Banco.look(compose.activity.window, compose.mainClock), "spike/0-ombra.png")
    for ((name, to) in listOf("1-ombra-gocce" to Step.Split, "2-gocce-disegno" to Step.Draw)) {
      val frames = ArrayList<Bitmap>(); compose.runOnUiThread { journey.next() }
      for (i in 0 until 60) { frame(); together("$to, fotogramma $i"); if (i % 6 == 0) frames += shot() }
      Banco.strip(frames, "spike/$name.png"); frames.forEach { it.recycle() }
      until("$to e' fermo") { journey.passage == null && journey.guide.isResting }
      assertEquals(to, journey.step)
      Banco.save(Banco.look(compose.activity.window, compose.mainClock), "spike/$name-fermo.png")
      until("il prossimo e' pronto") { journey.toPrepare == null }
      still("$to")
    }
    assertTrue(journey.slots.size <= 2)
  }

  @Test fun `lasciando la targa all'ombra la sua scritta resta chiara finche' si vede`() {
    show(Step.Shade)
    compose.onNodeWithContentDescription("Porta la targa all’ombra").performSemanticsAction(SemanticsActions.OnClick)
    val shade = journey.current; var n = 0
    while (!shade.guide.isOnDark) { check(n++ < 12) { "la targa non e' mai diventata scura" }; shot().recycle(); repeat(20) { frame() } }
    compose.runOnUiThread { journey.next() }
    repeat(12) { frame(); assertTrue("fotogramma $it, visibile ${shade.presence}", shade.presence <= 0f || shade.guide.isOnDark) }
  }

  @Test fun `invertito a meta'`() {
    show(Step.Shade)
    val frames = ArrayList<Bitmap>(); compose.runOnUiThread { journey.next() }
    repeat(16) { frame(); if (it % 4 == 0) frames += shot() }
    compose.runOnUiThread { journey.commitBack() }
    repeat(40) { frame(); together("indietro $it"); if (it % 5 == 0) frames += shot() }
    Banco.strip(frames, "spike/3-invertito.png"); frames.forEach { it.recycle() }
    until("fermo") { journey.passage == null && journey.guide.isResting }
    assertEquals(Step.Shade, journey.step)
  }
}

@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.so2

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEngine
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidglass.JourneyApp
import dev.antigravity.fluidglass.contract.Front
import dev.antigravity.fluidglass.contract.RegiaStart
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.World
import dev.antigravity.fluidglass.contract.WorldInput
import dev.antigravity.fluidglass.guide.Journey
import dev.antigravity.fluidglass.op1.Banco
import dev.antigravity.fluidglass.prefs.JourneyPrefs
import kotlin.math.hypot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Il passo 6 nel guscio vero, col vetro finto di Skia e una sabbia che conta: il dito, gli urti, il tatto, i fotogrammi. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi")
class ScenaTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private lateinit var journey: Journey
  private var size by mutableStateOf(DpSize(360.dp, 780.dp))
  private var fontScale by mutableStateOf(1f)
  private var settings by mutableStateOf(EngineSettings())
  private val taps = ArrayList<FluidHapticEvent>()
  /** Le onde nate, ognuna col suo punto e il suo istante: un lancio dritto urta due volte nello stesso identico punto. */
  private class Wave(val center: Offset, val born: Float)
  private val waves = ArrayList<Wave>()
  private var draws = 0

  private val haptics = object : FluidHaptics {
    override val engine = FluidHapticEngine.Off
    override fun play(event: FluidHapticEvent) { taps += event }
  }

  private val sand = object : World {
    override suspend fun prepare(step: Step, size: IntSize) = Unit
    override fun DrawScope.draw(from: Step, to: Step, front: Front?, input: WorldInput) { draws++; input.stones; input.hour; input.place; input.ripples }
  }

  @Before fun start() { FluidGlassDiagnostics.resetForTesting(); FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false) }
  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun show(step: Step = Step.Throw) {
    compose.mainClock.autoAdvance = false
    compose.setContent { App(step) }
    rest()
  }

  @Composable
  private fun App(step: Step) {
    val base = LocalDensity.current; val density = remember(fontScale) { Density(base.density, fontScale) }
    CompositionLocalProvider(LocalDensity provides density) { FluidTheme(settings, systemBars = false) {
      val context = LocalContext.current
      CompositionLocalProvider(LocalFluidHaptics provides haptics) {
        Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(size)) { JourneyApp(remember { JourneyPrefs(context) }, sand, RegiaStart(step), watch = { journey = it }) }
      }
    } }
  }

  // --- attrezzi

  private fun frame() {
    Banco.frame(compose.mainClock)
    if (::journey.isInitialized) {
      val now = compose.mainClock.currentTime / 1000f
      // Fra una nascita e l'altra nello stesso punto passa almeno un giro di finestra; l'eta' e l'orologio di prova scartano di un fotogramma.
      for (r in journey.input.ripples) if (waves.none { it.center == r.center && kotlin.math.abs(it.born - (now - r.age)) < .05f }) waves += Wave(r.center, now - r.age)
      inside()
    }
  }
  private fun frames(n: Int) = repeat(n) { frame() }
  private fun rest(limit: Int = 900) {
    var n = 0
    do { frame(); check(n++ < limit) { "non si ferma: ${journey.step}, vetro fermo ${journey.guide.isResting}" } } while (!::journey.isInitialized || journey.passage != null || !journey.guide.isResting || journey.toPrepare != null)
    frames(3)
  }
  private fun ui(block: () -> Unit) = compose.runOnUiThread(block)

  /** Nessun pezzo del vetro esce mai dalla finestra. */
  private fun inside() {
    val w = journey.stage.size.width.toFloat(); val h = journey.stage.size.height.toFloat()
    if (journey.passage != null) return
    journey.guide.pieces.forEach { p -> assertTrue("fuori: ${p.frame} in $w x $h", p.frame.left >= -.5f && p.frame.top >= -.5f && p.frame.right <= w + .5f && p.frame.bottom <= h + .5f) }
  }

  private fun head() = journey.guide.pieces.first().frame.center

  /** Un colpetto sulla goccia: la si prende, la si tira di [by] pixel in [ms] millisecondi e la si lascia. */
  private fun flick(by: Offset, ms: Long = 96, from: Offset = head()) {
    compose.onRoot().performTouchInput {
      down(from)
      for (i in 1..8) moveTo(from + by * (i / 8f), delayMillis = ms / 8)
      up()
    }
    frame()
  }

  /**
   * La goccia e' in mano o in volo: finche' lo e', la scena non offre l'invito. `guide.isResting` non basta: il vetro-guida si dice a riposo
   * anche mentre lo si muove con `hold` senza molle in moto (vedi le richieste).
   */
  private fun busy(): Boolean { var busy = false; ui { busy = journey.current.scene.invite(journey.current) == null }; return busy }
  private fun settled() { var n = 0; do { frame(); check(n++ < 900) { "la goccia non si ferma" } } while (busy()); frames(3) }

  // --- il lancio

  @Test fun `un colpetto la lancia, ogni urto vibra una volta e fa un'onda, e il passo e' riuscito`() {
    show()
    assertFalse(journey.current.isDone)
    val start = head()
    flick(Offset(130f, -180f))
    assertTrue("lanciata sopra 260 dp al secondo", journey.current.isDone)
    assertTrue("in volo", busy())
    frames(3); assertTrue("si vede muovere", (head() - start).getDistance() > 40f)
    assertTrue("dietro c'e' la scia: ${journey.guide.pieces.size} pezzi", journey.guide.pieces.size > 3)
    settled()
    assertEquals("la scia si raccoglie nella goccia", 1, journey.guide.pieces.size)
    assertTrue("ha urtato", waves.isNotEmpty())
    assertEquals("un colpo per urto", waves.size, taps.size)
    assertTrue("e sono tutti Tap: $taps", taps.all { it == FluidHapticEvent.Tap })
    val free = journey.stage.free(Step.Throw)
    val points = waves.map { it.center }
    assertTrue("le onde stanno sui bordi: $points in $free", points.all { it.x < free.left + 1f || it.x > free.right - 1f || it.y < free.top + 1f || it.y > free.bottom - 1f })
  }

  @Test fun `un dito che posa piano non lancia e non accende avanti`() {
    show()
    flick(Offset(40f, 20f), ms = 800)
    assertFalse(journey.current.isDone); settled(); assertTrue(taps.isEmpty()); assertTrue(waves.isEmpty())
  }

  @Test fun `la soglia per riuscire e' 260 dp al secondo`() {
    show()
    flick(Offset(50f, -30f), ms = 240); assertFalse("243 dp al secondo non bastano", journey.current.isDone); settled()
    flick(Offset(-80f, 0f), ms = 240); assertTrue("333 bastano", journey.current.isDone); settled()
  }

  @Test fun `un tocco sulla goccia non la lancia, uno sulla sabbia fa un'onda`() {
    show()
    val at = head()
    compose.onRoot().performTouchInput { down(at + Offset(30f, 0f)); up() }; settled()
    assertFalse(journey.current.isDone); assertTrue(taps.isEmpty()); assertTrue(waves.isEmpty())
    compose.onRoot().performTouchInput { down(Offset(40f, 200f)); up() }; frame()
    assertEquals(1, waves.size); assertEquals(Offset(40f, 200f), waves.first().center)
  }

  @Test fun `dieci lanci di fila, in tutte le direzioni, e la goccia non esce mai`() {
    show()
    val ways = listOf(Offset(150f, -200f), Offset(-160f, 40f), Offset(20f, 220f), Offset(170f, 30f), Offset(-120f, -190f), Offset(0f, -240f), Offset(-170f, 160f), Offset(160f, 170f), Offset(-60f, 230f), Offset(120f, -90f))
    ways.forEachIndexed { i, way ->
      val before = waves.size; val heard = taps.size
      flick(way, ms = if (i % 3 == 0) 64 else 96)
      settled()
      assertEquals("lancio ${i + 1}: un colpo per urto", waves.size - before, taps.size - heard)
    }
    assertTrue(taps.size >= 10)
  }

  @Test fun `la si riprende al volo e si ferma sotto il dito, poi la si rilancia`() {
    show()
    flick(Offset(160f, -60f)); frames(8)
    assertTrue("in volo", busy())
    val moving = head(); frames(2); assertTrue((head() - moving).getDistance() > 10f)
    // Il dito arriva un po' di lato, dove sta per passare.
    val grab = head() + Offset(30f, 20f)
    compose.onRoot().performTouchInput { down(grab) }; frame()
    val held = head(); frames(20)
    assertTrue("presa: non vola piu' (${(head() - held).getDistance()})", (head() - held).getDistance() < 45f)
    val still = head(); frames(20); assertEquals("ferma in mano", still.x, head().x, .5f); assertEquals(still.y, head().y, .5f)
    compose.onRoot().performTouchInput { moveTo(Offset(100f, 300f), delayMillis = 200) }; frame()
    assertTrue("segue il dito: ${head()}", (head() - Offset(100f, 300f)).getDistance() < 45f)
    compose.onRoot().performTouchInput { for (i in 1..6) moveTo(Offset(100f + 30f * i, 300f + 20f * i), delayMillis = 12); up() }; frames(3)
    val thrown = head(); frames(6); assertTrue("rilanciata", busy() && (head() - thrown).getDistance() > 30f)
    settled()
  }

  /** La regola delle finestre: la goccia non tocca ne' tasti ne' numero ne' frase. Qui in volo, e da ferma dopo il lancio. */
  private fun touching(where: String) {
    val stage = journey.stage
    journey.guide.pieces.forEach { p -> stage.taken(Step.Throw).forEach { t -> assertTrue("$where: la goccia ${p.frame} tocca ${t.frame}", Stage.distance(p, t) >= -.5f) } }
  }

  // Lo schermo di prova piu' grande di ogni finestra: il dito finto non arriva fuori dall'Activity.
  @Test @Config(qualifiers = "it-w1280dp-h1280dp-mdpi") fun `lanciata e ferma non tocca niente, in nessuna finestra, neanche col testo al 200 per cento`() {
    show()
    for (window in listOf(DpSize(360.dp, 780.dp), DpSize(1205.dp, 753.dp), DpSize(753.dp, 1205.dp), DpSize(360.dp, 390.dp), DpSize(602.dp, 753.dp))) for (scale in listOf(1f, 2f)) {
      ui { size = window; fontScale = scale }; rest(); settled()
      // In su a sinistra c'e' Indietro, in su a destra il numero, in basso la frase e la freccia.
      for ((dx, dy) in listOf(-1f to -1f, 1f to -1f, -1f to 1f, 1f to 1f, 0f to 1f)) {
        val where = "$window, testo $scale, verso ($dx, $dy)"
        val span = minOf(window.width.value, window.height.value) * .35f
        flick(Offset(dx * span, dy * span), ms = 64)
        var n = 0
        do { frame(); if (n % 3 == 0) touching("$where, in volo"); check(n++ < 900) { "$where: non si ferma" } } while (busy())
        frames(2); touching("$where, ferma")
        // Portata a forza contro il bordo, e lasciata li' da ferma.
        val at = head(); compose.onRoot().performTouchInput { down(at); moveTo(at + Offset(dx * 1000f, dy * 1000f), delayMillis = 40); advanceEventTime(300); up() }
        settled(); touching("$where, trascinata al bordo")
      }
    }
  }

  @Test fun `tenuta ferma non lancia`() {
    show()
    val at = head()
    compose.onRoot().performTouchInput { down(at); moveTo(at + Offset(100f, -80f), delayMillis = 40); advanceEventTime(400); up() }
    settled()
    assertFalse("un dito fermo da un po' posa, non lancia", journey.current.isDone)
    assertEquals(at.x + 100f, head().x, 2f); assertEquals(at.y - 80f, head().y, 2f)
  }

  @Test fun `durante il volo non si ricompone niente`() {
    show()
    flick(Offset(150f, -200f)); settled()
    flick(Offset(-150f, 200f)); frames(6)
    val info = Recomposer.runningRecomposers.value
    val before = info.sumOf { it.changeCount }
    var moved = 0; var last = head()
    repeat(90) { frame(); if ((head() - last).getDistance() > .2f) moved++; last = head() }
    assertTrue("sta ancora volando", busy())
    assertTrue("si e' mossa solo in $moved fotogrammi su 90", moved > 80)
    assertEquals("ricomposizioni in volo", before, info.sumOf { it.changeCount })
  }

  @Test fun `quando si ferma non chiede piu' fotogrammi, e fra un invito e l'altro nemmeno`() {
    show()
    fun pending() = Recomposer.runningRecomposers.value.any { it.hasPendingWork }
    // Fermo, prima dell'invito: niente. Durante l'invito: si'. Poi di nuovo niente.
    frames(20); assertFalse("prima dell'invito", pending())
    compose.mainClock.advanceTimeBy(2300); frames(3); assertTrue("l'invito va a fotogrammi", pending())
    compose.mainClock.advanceTimeBy(2300); frames(3); assertFalse("fra un invito e l'altro", pending())
    // Dopo un lancio e una posa.
    flick(Offset(150f, -200f)); settled(); frames(200) // le onde vivono 2,6 secondi
    assertFalse("a goccia ferma, dopo il volo", pending())
    val from = draws; frames(30); assertEquals("la sabbia non si ridisegna", from, draws)
  }

  @Test fun `avanti a goccia in volo la ferma prima di andare, e non la porta fuori`() {
    show()
    flick(Offset(170f, 0f), ms = 48); frames(6)
    assertTrue("in volo", busy())
    compose.onNodeWithContentDescription("Avanti").performSemanticsAction(SemanticsActions.OnClick); frame()
    assertEquals(Step.Place, journey.step)
    val w = journey.stage.size.width; val h = journey.stage.size.height
    repeat(80) { frame(); journey.guide.pieces.forEach { p -> assertTrue("fuori durante il passaggio: ${p.frame}", p.frame.right <= w + 30f && p.frame.left >= -30f && p.frame.bottom <= h + 30f) } }
    rest()
  }

  @Test fun `indietro a goccia in volo la ferma e torna al disegno`() {
    show()
    flick(Offset(-170f, 40f), ms = 48); frames(6)
    assertTrue("in volo", busy())
    ui { compose.activity.onBackPressedDispatcher.onBackPressed() }; frame()
    assertEquals(Step.Draw, journey.step)
    val w = journey.stage.size.width
    repeat(80) { frame(); journey.guide.pieces.forEach { p -> assertTrue("fuori durante il passaggio: ${p.frame}", p.frame.right <= w + 30f && p.frame.left >= -30f) } }
    rest()
    assertEquals(1, journey.guide.pieces.size)
  }

  @Test fun `il gesto Indietro a goccia in volo la ferma e mostra il passo prima, e se ci si ripensa la goccia e' li'`() {
    show()
    flick(Offset(-170f, 40f), ms = 48); frames(6)
    assertTrue("in volo", busy())
    val back = compose.activity.onBackPressedDispatcher
    ui { back.dispatchOnBackStarted(BackEventCompat(0f, 400f, 0f, BackEventCompat.EDGE_LEFT)) }; frame()
    for (i in 1..12) { ui { back.dispatchOnBackProgressed(BackEventCompat(i * 10f, 400f, i / 12f, BackEventCompat.EDGE_LEFT)) }; frame() }
    assertEquals("finche' il dito non decide si e' ancora qui", Step.Throw, journey.step)
    assertTrue("si intravede il passo prima", journey.passage!!.peeking && journey.passage!!.front!!.progress > .05f)
    frames(20); assertEquals("la scia si e' raccolta", 1, journey.guide.pieces.size)
    ui { back.dispatchOnBackCancelled() }; rest()
    assertEquals(Step.Throw, journey.step); assertNull(journey.passage); assertFalse("ferma", busy())
    val still = head(); frames(30); assertEquals(still.x, head().x, .5f); assertEquals(still.y, head().y, .5f)
    assertTrue("e si rilancia", run { flick(Offset(120f, -150f)); frames(3); busy() }); settled()
  }

  @Test fun `la finestra cambia a meta' volo e la goccia resta dentro`() {
    show()
    flick(Offset(160f, -160f), ms = 48); frames(8)
    for (to in listOf(DpSize(780.dp, 360.dp), DpSize(360.dp, 390.dp), DpSize(1205.dp, 753.dp), DpSize(753.dp, 1205.dp), DpSize(360.dp, 780.dp))) {
      ui { size = to }; frames(12)
    }
    settled()
    assertEquals(Step.Throw, journey.step); assertEquals(1, journey.guide.pieces.size)
  }

  @Test fun `dal passo 5 al 6 la goccia resta una e arriva al suo posto`() {
    show(Step.Draw)
    ui { journey.next() }; frames(4)
    assertEquals(Step.Throw, journey.step)
    rest()
    val pose = journey.current.scene.pose(journey.stage).pieces.single().frame
    assertEquals(pose.center.x, head().x, .5f); assertEquals(pose.center.y, head().y, .5f); assertEquals(108f, pose.width, .1f)
    assertEquals(1, journey.guide.pieces.size)
  }

  @Test fun `col lettore di schermo si lancia con un'azione, o si va avanti senza lanciare`() {
    show()
    compose.onNodeWithContentDescription("Avanti").assertExistsAndClickable()
    compose.onNodeWithContentDescription("Lancia la goccia").performSemanticsAction(SemanticsActions.OnClick); frame()
    assertTrue(journey.current.isDone)
    val from = head(); frames(6); assertTrue("in volo", busy() && (head() - from).getDistance() > 40f)
    settled(); assertTrue(taps.isNotEmpty())
  }

  private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExistsAndClickable() { assertTrue(fetchSemanticsNode().config.contains(SemanticsActions.OnClick)) }

  @Test fun `col movimento ridotto la goccia e' subito dove si fermerebbe, senza onde ne' scia`() {
    settings = EngineSettings(reducedMotion = true)
    show()
    val start = head()
    flick(Offset(130f, -180f))
    assertTrue(journey.guide.isResting); assertTrue((head() - start).getDistance() > 20f)
    assertEquals(1, journey.guide.pieces.size); assertTrue(journey.input.ripples.isEmpty()); assertEquals(listOf(FluidHapticEvent.Tap), taps)
    assertTrue(journey.current.isDone)
  }

  // --- l'invito

  /** Quanti pixel cambiano attorno alla goccia mentre l'invito si mostra: il disegno della finestra, col dito. */
  private fun picture() = Banco.shot(compose.activity.window)
  private fun differs(a: android.graphics.Bitmap, b: android.graphics.Bitmap, around: Offset, radius: Int): Int {
    var n = 0
    for (y in (around.y.toInt() - radius).coerceAtLeast(0) until (around.y.toInt() + radius).coerceAtMost(a.height)) for (x in (around.x.toInt() - radius).coerceAtLeast(0) until (around.x.toInt() + radius).coerceAtMost(a.width)) {
      val p = a.getPixel(x, y); val q = b.getPixel(x, y)
      if ((0..16 step 8).any { kotlin.math.abs((p shr it and 255) - (q shr it and 255)) > 10 }) n++
    }
    return n
  }

  @Test fun `l'invito sparisce al primo tocco, non compare a dito giu' e non ruba i tocchi`() {
    show()
    val quiet = picture()
    compose.mainClock.advanceTimeBy(2800); frames(2)
    val shown = picture()
    assertTrue("il dito si vede", differs(quiet, shown, head() + Offset(60f, -60f), 110) > 300)
    // Un dito sulla sabbia: l'invito sparisce in quel fotogramma. Poi resta giu' a lungo, e non torna; lo stesso con la goccia in mano.
    for (at in listOf(Offset(30f, 200f), head())) {
      compose.onRoot().performTouchInput { down(at) }; frames(30)
      // Il confronto e' col dito gia' giu': la goccia premuta e' un poco piu' larga di quella ferma.
      val pressed = picture()
      compose.mainClock.advanceTimeBy(2600); frames(2)
      assertTrue("a dito giu' non si mostra niente", differs(pressed, picture(), head() + Offset(60f, -60f), 110) < 100)
      compose.onRoot().performTouchInput { up() }; settled()
    }
    // Il dito non resta prigioniero dell'invito: avanti si tocca anche mentre si mostra.
    compose.mainClock.advanceTimeBy(2800); frames(2)
    assertTrue(differs(quiet, picture(), head() + Offset(60f, -60f), 110) > 300)
    compose.onNodeWithContentDescription("Avanti").performTouchInput { down(center); up() }; rest()
    assertEquals(Step.Place, journey.step)
  }

  @Test fun `la goccia si trascina anche mentre l'invito si mostra`() {
    show()
    compose.mainClock.advanceTimeBy(2800); frames(2)
    val from = head()
    flick(Offset(120f, -150f)); frames(3)
    assertTrue("lanciata: ${head()}", journey.current.isDone && busy() && (head() - from).getDistance() > 100f)
    settled()
  }

  @Test fun `il guscio toglie l'invito a meta' gesto e il dito resta della scena`() {
    show()
    compose.mainClock.advanceTimeBy(2800); frames(2)
    val from = head()
    // Fra il tocco e il trascinamento passano dei fotogrammi: la scena dice «occupata», e l'invito se ne va.
    compose.onRoot().performTouchInput { down(from) }; frames(6)
    compose.onRoot().performTouchInput { moveTo(from + Offset(80f, -60f), delayMillis = 40) }; frames(6)
    compose.onRoot().performTouchInput { moveTo(from + Offset(100f, -90f), delayMillis = 40) }; frames(2)
    assertEquals("la goccia segue il dito", from.x + 100f, head().x, 2f); assertEquals(from.y - 90f, head().y, 2f)
    compose.onRoot().performTouchInput { up() }; settled()
  }

  @Test fun `mentre la goccia si muove non c'e' invito, da ferma si'`() {
    show()
    ui { assertNotNull(journey.current.scene.invite(journey.current)) }
    // Un lancio troppo lento per riuscire (243 dp al secondo): la goccia cammina ancora, e l'invito non deve inseguirla. Gli eventi stanno a 30 ms
    // l'uno dall'altro: oltre i 40 il misuratore della velocita' considera il dito fermo.
    flick(Offset(50f, -30f), ms = 240); frames(4)
    assertFalse(journey.current.isDone)
    ui { assertNull(journey.current.scene.invite(journey.current)) }
    settled()
    ui {
      val gesture = journey.current.scene.invite(journey.current)!!
      assertEquals("parte da dov'e' la goccia", head(), gesture.path(0f))
      val to = gesture.path(1f); val size = journey.stage.size
      assertTrue("e resta nello schermo: $to", to.x in 0f..size.width.toFloat() && to.y in 0f..size.height.toFloat())
    }
  }
}

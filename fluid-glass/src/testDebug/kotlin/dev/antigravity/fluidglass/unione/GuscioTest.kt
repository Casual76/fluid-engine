@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.unione

import android.graphics.Bitmap
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidglass.JourneyApp
import dev.antigravity.fluidglass.contract.Front
import dev.antigravity.fluidglass.contract.GuideMaterial
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.InviteGesture
import dev.antigravity.fluidglass.contract.RegiaStart
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScene
import dev.antigravity.fluidglass.contract.StepScope
import dev.antigravity.fluidglass.contract.World
import dev.antigravity.fluidglass.contract.WorldInput
import dev.antigravity.fluidglass.guide.Journey
import dev.antigravity.fluidglass.op1.Banco
import dev.antigravity.fluidglass.prefs.JourneyPrefs
import dev.antigravity.fluidglass.steps.s07.PlaceScene
import dev.antigravity.fluidglass.steps.sceneOf
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Quello che il guscio da' ai passi, provato con passi finti o coi veri: i punti dell'unione che prima ogni passo si risolveva da solo. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi")
class GuscioTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private lateinit var journey: Journey

  /** Una sabbia di un colore solo, scura: le scritte chiare ci si contano. */
  private class SabbiaScura : World {
    override suspend fun prepare(step: Step, size: IntSize) {}
    override fun DrawScope.draw(from: Step, to: Step, front: Front?, input: WorldInput) { input.stones; drawRect(Color(0xFF202020)) }
  }

  /** Un passo che racconta che cosa gli succede. */
  private class Finto(override val step: Step, private val log: MutableList<String>, private val looks: () -> Unit = {}, private val wide: Float = 200f) : StepScene {
    var ink: Color? = null; var theme: Color? = null; var size = IntSize.Zero
    override fun pose(stage: Stage) = GuidePose(listOf(stage.slab(180f, 300f, wide, 80f, 40f)), GuideMaterial.Drop)
    override fun arrive(scope: StepScope) {
      log += "$step arriva"
      // Quando si va via il passo e' ancora quello di adesso, e il vetro e' ancora suo.
      scope.onLeave { log += "$step lascia, attivo ${scope.isActive}, meta ${scope.guide.pieces.first().frame.width.toInt()}" }
    }
    @Composable override fun Content(scope: StepScope) = with(scope) {
      val now = LocalContentColor.current; val text = MaterialTheme.colorScheme.onSurface
      SideEffect { ink = now; theme = text }
      Box(Modifier.onPiece(0, 1.dp).onSizeChanged { size = it })
    }
    // Il momento in cui il dito dell'invito si posa: il disegno in Robolectric non parte da solo, questo si'.
    override fun invite(scope: StepScope) = InviteGesture(onTouch = looks) { Offset(180f, 300f) }
  }

  @Before fun start() { FluidGlassDiagnostics.resetForTesting(); FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false) }
  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun show(step: Step, settings: EngineSettings = EngineSettings(), scenes: (Step) -> StepScene = ::sceneOf) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings, systemBars = false) {
        val context = LocalContext.current
        JourneyApp(remember { JourneyPrefs(context) }, remember { SabbiaScura() }, RegiaStart(step), scenes = scenes, watch = { journey = it })
      }
    }
    rest()
  }

  private fun frame() = Banco.frame(compose.mainClock)
  private fun frames(n: Int) = repeat(n) { frame() }
  private fun rest() {
    var n = 0
    do { frame(); check(n++ < 900) { "non si ferma: ${journey.step}" } } while (!::journey.isInitialized || journey.passage != null || !journey.guide.isResting || journey.toPrepare != null)
    frames(4)
  }
  private fun ui(block: () -> Unit) = compose.runOnUiThread(block)

  /** I nomi delle funzioni ricomposte mentre gira [block], e quante volte. */
  @OptIn(InternalComposeTracingApi::class)
  private fun recomposed(block: () -> Unit): Map<String, Int> {
    val seen = HashMap<String, Int>()
    Composer.setTracer(object : CompositionTracer {
      override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) { seen.merge(info, 1, Int::plus) }
      override fun traceEventEnd() {}
      override fun isTraceInProgress() = true
    })
    try { block() } finally { Composer.setTracer(object : CompositionTracer {
      override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {}
      override fun traceEventEnd() {}
      override fun isTraceInProgress() = false
    }) }
    return seen
  }

  // --- 11

  @Test fun `chi scrive sul vetro trova il colore di testo del tema, anche in tema scuro`() {
    val scene = Finto(Step.Split, ArrayList())
    show(Step.Split, EngineSettings(themeMode = ThemeMode.DARK)) { if (it == Step.Split) scene else sceneOf(it) }
    assertEquals(scene.theme, scene.ink)
    assertTrue("in tema scuro e' chiaro: ${scene.ink}", scene.ink!!.red > .8f)
  }

  // --- 1

  @Test fun `con un dito fermo sullo schermo l'invito non compare, in nessun passo`() {
    var looks = 0; val scene = Finto(Step.Split, ArrayList(), looks = { looks++ })
    show(Step.Split) { if (it == Step.Split) scene else sceneOf(it) }
    compose.onRoot().performTouchInput { down(Offset(40f, 500f)) }
    frames(420); assertEquals("sette secondi a dito giu'", 0, looks)
    compose.onRoot().performTouchInput { up() }
    frames(145); assertEquals("alzato, si aspetta da capo", 0, looks)
    frames(30); assertEquals("poi compare", 1, looks)
  }

  // --- 2

  @Test fun `un passo sa quando lo si lascia, una volta, prima che il vetro parta`() {
    val log = ArrayList<String>(); val scenes = { s: Step -> Finto(s, log, wide = if (s == Step.Split) 200f else 90f) }
    show(Step.Split, scenes = scenes); log.clear()
    ui { journey.next() }; frames(8)
    assertEquals(listOf("Split lascia, attivo true, meta 200", "Draw arriva"), log); log.clear()
    // Ci si ripensa a meta': a lasciare e' quello che stava arrivando.
    ui { journey.commitBack() }; frames(2)
    assertEquals(1, log.size); assertTrue(log.single(), log.single().startsWith("Draw lascia, attivo true")); rest(); log.clear()
    // Il gesto Indietro: lo si lascia quando si comincia a sbirciare, non di nuovo quando si decide.
    val back = compose.activity.onBackPressedDispatcher
    ui { back.dispatchOnBackStarted(BackEventCompat(0f, 400f, 0f, BackEventCompat.EDGE_LEFT)) }; frame()
    ui { back.dispatchOnBackProgressed(BackEventCompat(60f, 400f, .5f, BackEventCompat.EDGE_LEFT)) }; frame()
    assertEquals(listOf("Split lascia, attivo true, meta 200"), log)
    ui { back.onBackPressed() }; frame(); assertEquals(listOf("Split lascia, attivo true, meta 200", "Shade arriva"), log); rest()
  }

  // --- 3

  @Test fun `avanti che cresce a gesto riuscito non si ricompone a ogni fotogramma`() {
    show(Step.Split); frames(30)
    fun side() = compose.onNodeWithContentDescription("Avanti").fetchSemanticsNode().boundsInRoot.width
    val small = side(); var top = 0f
    val seen = recomposed { ui { journey.current.done() }; repeat(45) { frame(); top = maxOf(top, side()) } }
    assertEquals("riposa a 56", 56f, small, 1f); assertTrue("salta oltre 66: $top", top > 66.5f); assertEquals("si ferma a 66", 66f, side(), 1f)
    val chrome = seen.filterKeys { "NextButton" in it || "RoundButton" in it }
    assertTrue("$chrome", chrome.values.all { it <= 3 })
    // Qualche ricomposizione c'e': il colore della freccia, l'annuncio. Mai una per fotogramma.
    assertTrue("${seen.entries.sortedByDescending { it.value }.take(8)}", seen.filterKeys { it.startsWith("dev.antigravity.fluidglass.") }.values.all { it <= 6 })
  }

  @Test fun `avanti e indietro che compaiono crescono senza ricomporsi`() {
    show(Step.Drop)
    val seen = recomposed { ui { journey.next() }; frames(40) }
    assertTrue("${seen.filterKeys { "RoundButton" in it }}", seen.filterKeys { "RoundButton" in it }.values.all { it <= 6 }); rest()
    assertEquals(56f, compose.onNodeWithContentDescription("Indietro").fetchSemanticsNode().boundsInRoot.width, 1f)
  }

  // --- 9

  /** Dove sta la frase: due righe da 44, e il nome di un luogo che e' piu' grande. */
  private val phraseArea = Rect(20f, 660f, 300f, 770f)
  private fun ink(b: Bitmap): FloatArray { val r = phraseArea; val w = r.width.toInt(); val h = r.height.toInt(); return FloatArray(w * h) { i -> ((b.getPixel(r.left.toInt() + i % w, r.top.toInt() + i / w) shr 8 and 255) / 255f) } }
  private fun look() = Banco.shot(compose.activity.window).let { b -> ink(b).also { b.recycle() } }

  @Test fun `tornando subito da un luogo il suo nome non si vede mai`() {
    show(Step.Place); val home = PlaceScene().pose(journey.stage).pieces[1].frame.center; val phrase = look()
    fun tap() { compose.onRoot().performTouchInput { down(home); advanceEventTime(30); up() } }
    tap(); frames(50); val name = look()
    // I punti che appartengono solo al nome, e solo alla frase.
    val only = name.indices.filter { name[it] > .9f && phrase[it] < .2f }; val mine = name.indices.filter { phrase[it] > .9f && name[it] < .2f }
    // E quelli di nessuno dei due: il vetro che si richiude passa di li' e schiarisce tutto, quindi una scritta si conta da quanto stacca dal suo fondo.
    val bare = name.indices.filter { phrase[it] < .2f && name[it] < .2f }
    assertTrue("si distinguono: ${only.size}, ${mine.size}", only.size > 400 && mine.size > 400)
    fun mean(a: FloatArray, at: List<Int>) = at.sumOf { a[it].toDouble() } / at.size
    fun seen(a: FloatArray, at: List<Int>) = mean(a, at) - mean(a, bare)
    ui { compose.activity.onBackPressedDispatcher.onBackPressed() }; rest(); frames(30)
    for (at in listOf(4, 9, 20)) {
      // Il fotogramma dopo il tasto e' quello in cui la frase lo viene a sapere: si conta da li'.
      tap(); frames(at); ui { compose.activity.onBackPressedDispatcher.onBackPressed() }; frame()
      var before = look(); var most = seen(before, only)
      repeat(45) { n ->
        frame(); val now = look()
        val more = seen(now, only); assertTrue("chiuso dopo $at, fotogramma $n: il nome ricompare ($most, poi $more)", more <= maxOf(most, 0.0) + .02); most = minOf(most, more)
        val jump = abs(seen(now, mine) - seen(before, mine)); assertTrue("chiuso dopo $at, fotogramma $n: la frase salta di $jump", jump < .3); before = now
      }
      assertTrue("e la frase del passo torna intera", seen(before, mine) > .7); rest()
    }
  }

  // --- quello che si vede solo coi passi uno accanto all'altro

  @Test fun `nessuna scritta compare prima che il colore del suo passo sia passato, nemmeno tornando da un luogo aperto`() {
    show(Step.Collect); val wrong = ArrayList<String>()
    for (to in listOf(Step.Place, Step.Throw, Step.Draw)) {
      ui { compose.activity.onBackPressedDispatcher.onBackPressed() }; frame(); assertEquals(to, journey.step)
      while (true) {
        val p = journey.passage ?: break; val seen = journey.slots.first { it.step == to }.presence
        // A un quarto del tempo il colore non e' ancora arrivato alla frase.
        if (p.front!!.progress < .25f && seen > .02f) wrong += "$to a ${p.time} s: colore ${p.front!!.progress}, scritte $seen"
        frame()
      }
      assertEquals(1f, journey.current.presence, 0f); rest()
    }
    assertEquals("", wrong.joinToString("\n"))
  }

  // --- 13

  @Test fun `invertendo un passaggio, chi se ne va tiene la misura delle sue scritte`() {
    val log = ArrayList<String>(); val made = HashMap<Step, Finto>()
    show(Step.Split, scenes = { s -> Finto(s, log, wide = if (s == Step.Draw) 240f else 60f).also { made[s] = it } })
    ui { journey.next() }; frames(10); val arriving = made.getValue(Step.Draw); assertEquals(240, arriving.size.width)
    ui { journey.commitBack() }; frame()
    assertEquals(Step.Split, journey.step); assertNotNull(journey.passage)
    while (journey.passage != null) { assertEquals("mentre svanisce", 240, arriving.size.width); frame() }
  }

  // --- 10

  @Test fun `il vetro svanisce guardando il pezzo piu' largo, non il primo`() {
    show(Step.Split); val s = journey.stage
    val big = s.slab(180f, 390f, 530f, 950f, 120f); val small = s.circle(80f, 200f, 40f)
    for ((name, pieces) in listOf("primo" to listOf(big, small), "secondo" to listOf(small, big))) {
      ui { journey.current.guide.hold(GuidePose(pieces, GuideMaterial.Place, 0.dp)) }; frame()
      assertEquals("aperto e' il $name", 0f, journey.guide.strength, .01f)
    }
  }
}

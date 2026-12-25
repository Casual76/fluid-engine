@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.op4

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidglass.JourneyApp
import dev.antigravity.fluidglass.contract.Front
import dev.antigravity.fluidglass.contract.PlaceKeys
import dev.antigravity.fluidglass.contract.PlaceView
import dev.antigravity.fluidglass.contract.RegiaStart
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.World
import dev.antigravity.fluidglass.contract.WorldInput
import dev.antigravity.fluidglass.guide.Journey
import dev.antigravity.fluidglass.op1.Banco
import dev.antigravity.fluidglass.places.distanceTo
import dev.antigravity.fluidglass.places.gapBetween
import dev.antigravity.fluidglass.places.openPlace
import dev.antigravity.fluidglass.prefs.JourneyPrefs
import dev.antigravity.fluidglass.steps.s07.PlaceScene
import dev.antigravity.fluidglass.steps.s08.CollectShape
import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** I passi 7 e 8 dentro il guscio vero, con una sabbia finta: si prova che cosa succede, fotogramma per fotogramma. */
@OptIn(ExperimentalTestApi::class, InternalComposeTracingApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi")
class PassiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private lateinit var journey: Journey
  private var size by mutableStateOf(DpSize(360.dp, 780.dp))
  private var fontScale by mutableStateOf(1f)
  private var settings by mutableStateOf(EngineSettings())
  private var keyboard by mutableStateOf(false)
  private val mode = object : InputModeManager {
    override val inputMode get() = if (keyboard) InputMode.Keyboard else InputMode.Touch
    override fun requestInputMode(inputMode: InputMode) = false
  }
  /** Toglie il contatore delle composizioni. */
  private object Quiet : CompositionTracer {
    override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {}
    override fun traceEventEnd() {}
    override fun isTraceInProgress() = false
  }
  private class SabbiaFinta : World {
    override suspend fun prepare(step: Step, size: IntSize) {}
    override fun DrawScope.draw(from: Step, to: Step, front: Front?, input: WorldInput) { input.stones; input.hour; input.place; input.ripples }
  }

  @Before fun start() { FluidGlassDiagnostics.resetForTesting(); FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false) }
  @After fun stop() { FluidGlassDiagnostics.resetForTesting(); Composer.setTracer(Quiet) }

  private fun show(step: Step, place: String? = null, hour: Float? = null) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      val base = LocalDensity.current; val density = remember(fontScale) { Density(base.density, fontScale) }
      CompositionLocalProvider(LocalDensity provides density, LocalInputModeManager provides mode) {
        FluidTheme(settings, systemBars = false) {
          val context = LocalContext.current; val sand = remember { SabbiaFinta() }
          Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(size)) { JourneyApp(remember { JourneyPrefs(context) }, sand, RegiaStart(step, hour, place), watch = { journey = it }) }
        }
      }
    }
    rest()
  }

  private fun frame() = Banco.frame(compose.mainClock)
  private fun frames(n: Int) = repeat(n) { frame() }
  private fun rest() {
    var n = 0
    do {
      frame()
      if (n++ > 600) { compose.mainClock.autoAdvance = true; compose.waitForIdle(); error("non si ferma mai: ${journey.step}") }
    } while (!::journey.isInitialized || journey.passage != null || !journey.guide.isResting || journey.toPrepare != null)
    frames(6)
  }
  private fun until(what: String, frames: Int = 400, done: () -> Boolean) { var n = 0; while (!done()) { frame(); check(n++ < frames) { "mai: $what" } } }
  private fun ui(block: () -> Unit) = compose.runOnUiThread(block)
  private fun back() { ui { compose.activity.onBackPressedDispatcher.onBackPressed() } }
  private fun touch(at: Offset) { compose.onRoot().performTouchInput { down(at); advanceEventTime(40); up() } }
  private fun nodes(): List<SemanticsNode> = compose.onAllNodes(SemanticsMatcher("tutti") { true }).fetchSemanticsNodes()
  private fun pane() = nodes().mapNotNull { it.config.getOrNull(SemanticsProperties.PaneTitle) }.single()
  private fun box(name: String) = compose.onNodeWithContentDescription(name).fetchSemanticsNode().boundsInRoot
  private fun exists(name: String) = compose.onAllNodes(hasContentDescription(name)).fetchSemanticsNodes().isNotEmpty()

  /** Il luogo di sopra, come lo riceve la sabbia: l'ultimo dell'elenco. */
  private fun above(): PlaceView = journey.input.place!!.views.last()
  private fun home(i: Int) = PlaceScene().pose(journey.stage).pieces[i].frame
  private val small get() = CollectShape(journey.stage).small.frame
  private fun same(what: String, a: androidx.compose.ui.geometry.Rect, b: androidx.compose.ui.geometry.Rect, by: Float = .6f) =
    assertTrue("$what: $a, non $b", abs(a.left - b.left) < by && abs(a.top - b.top) < by && abs(a.right - b.right) < by && abs(a.bottom - b.bottom) < by)

  /** Controlla che il luogo di sopra non salti: un lato non si sposta in un fotogramma molto piu' di quanto si spostava in quello prima. */
  private inner class Smooth(moving: Boolean = false) {
    private var last = above(); private var speed = 0f
    // Chi comincia a guardare in mezzo a un movimento deve sapere quanto andava forte.
    init { if (moving) { frame(); val now = above(); speed = way(last, now); last = now } }
    private fun way(x: PlaceView, y: PlaceView): Float { val a = x.bounds; val b = y.bounds; return maxOf(max(abs(a.left - b.left), abs(a.right - b.right)), max(abs(a.top - b.top), abs(a.bottom - b.bottom))) }
    fun look(where: String, free: Float = 14f) {
      val now = above(); assertEquals("$where: il luogo e' sempre quello", last.place, now.place)
      val moved = way(last, now)
      assertTrue("$where: da ${last.bounds} a ${now.bounds}, $moved px in un fotogramma (prima $speed)", moved <= speed * 1.6f + free)
      assertTrue("$where: la luce va dalle ${last.hour} alle ${now.hour}", abs(last.hour - now.hour) < .6f)
      speed = moved; last = now
    }
  }

  // --- 7: entrare

  @Test fun `toccando il nome si entra in quel luogo, che cresce senza cambiare mai`() {
    show(Step.Place)
    val name = box("Costa"); val drop = home(2)
    assertTrue("il bersaglio prende goccia e nome: $name, $drop", name.left <= drop.left && name.right > drop.right + 60f)
    touch(Offset(name.right - 20f, name.center.y)); assertEquals("costa", journey.story.place)
    var covered = 0; var wide = 0f; var hour = 0f; val smooth = Smooth()
    same("si parte dalla goccia", above().bounds, drop, 16f); assertEquals(PlaceScene.Mornings[2], above().hour, .01f)
    repeat(150) { i ->
      frame(); if (journey.step == Step.Collect) return@repeat
      val v = above(); smooth.look("fotogramma $i"); assertEquals("costa", v.place); assertEquals(1f, v.alpha, 0f)
      assertTrue("la luce va solo avanti", v.hour >= hour - .001f); hour = v.hour
      if (v.bounds.width > 360f && covered == 0) covered = i; if (i < 20) { assertTrue("cresce", v.bounds.width >= wide - .5f); wide = v.bounds.width }
    }
    assertTrue("copre lo schermo dopo $covered fotogrammi", covered in 8..45)
    until("il passo 8") { journey.step == Step.Collect }
    assertEquals(PlaceScene.Afternoon, journey.story.hour, 0f); rest()
    above().let { assertEquals("costa", it.place); assertEquals(PlaceScene.Afternoon, it.hour, .01f); same("il luogo e' ancora aperto", it.bounds, openPlace(journey.stage).pieces.single().frame) }
    assertEquals("Trascina giù e raccoglilo. Passo 8 di 8.", pane())
  }

  @Test fun `fra il 7 e l'8 non cambia niente, nemmeno il posto nell'elenco`() {
    show(Step.Place); touch(home(1).center)
    var before = above(); until("il passo 8") { before = above(); frame(); journey.step == Step.Collect }
    val now = above(); same("lo stesso riquadro", before.bounds, now.bounds, 1f); assertEquals(before.place, now.place); assertEquals(before.hour, now.hour, .05f); assertEquals(before.corner, now.corner, 1f)
    assertEquals("lo stesso velo", before.veil!!.bottomAlpha, now.veil!!.bottomAlpha, .01f); assertEquals(before.veil!!.bottom, now.veil!!.bottom, 2f)
    assertEquals("lo stesso posto", 3, journey.input.place!!.views.size)
    assertNull("nessun colore che si allarga", journey.passage!!.front)
  }

  @Test fun `da dentro un luogo si torna indietro in ogni momento, e ogni goccia torna al suo posto`() {
    show(Step.Place)
    for (at in listOf(1, 8, 24, 70, 130)) for (i in listOf(2, 1)) {
      touch(home(i).center); frames(at); assertEquals("fotogramma $at", PlaceKeys[i], above().place)
      val smooth = Smooth(moving = true); back()
      repeat(60) { frame(); smooth.look("indietro a $at, dopo $it") }
      rest(); assertEquals(Step.Place, journey.step)
      journey.input.place!!.views.forEach { v -> same("${v.place}, uscito a $at", v.bounds, home(PlaceKeys.indexOf(v.place))) }
      assertEquals(PlaceScene.Mornings[i], above().hour, .02f); assertEquals("Scegli un luogo. Passo 7 di 8.", pane())
    }
  }

  @Test fun `richiudendo un luogo il vetro torna a poco a poco, non in un fotogramma`() {
    fun watch(what: String) { var glass = journey.guide.strength; assertTrue("$what: aperto non c'e' vetro ($glass)", glass < .02f); repeat(60) { frame(); val now = journey.guide.strength; assertTrue("$what, fotogramma $it: da $glass a $now", abs(now - glass) < .35f); glass = now }; assertEquals(1f, glass, .01f) }
    show(Step.Place); for (i in listOf(2, 1, 0)) { touch(home(i).center); frames(80); back(); watch(PlaceKeys[i]); rest() }
    ui { journey.story.place = "costa"; journey.go(Step.Collect, null, false) }; rest(); rest(); back(); watch("dal passo 8")
  }

  /** Che cosa si vede lo guarda `unione.GuscioTest`; qui, che la scena non aspetta piu' niente per rimettere la sua frase. */
  @Test fun `chi torna indietro subito rimette subito la frase del passo`() {
    show(Step.Place); touch(home(1).center); frames(8); assertEquals("Cratere", journey.current.line?.text)
    back(); frame(); assertNull(journey.current.line); rest()
  }

  @Test fun `il nome del luogo aperto sta su una riga, e i tre sono grandi uguale`() {
    show(Step.Place); val heights = ArrayList<Float>()
    for (i in 0..2) {
      touch(home(i).center); frames(50); val name = listOf("Duna", "Cratere", "Costa")[i]
      val title = nodes().single { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(name) == true && it.config.contains(SemanticsProperties.Heading) }.boundsInRoot
      assertTrue("$name e' alto ${title.height}", title.height < 100f && title.right <= 336.5f); heights += title.height; back(); frames(60); rest()
    }
    assertTrue("i tre nomi sono grandi uguale: $heights", heights.max() - heights.min() < 1f)
  }

  @Test fun `il gesto Indietro stringe il luogo sotto il dito, e se ci si ripensa si va avanti`() {
    show(Step.Place); touch(home(1).center); frames(60); val dispatcher = compose.activity.onBackPressedDispatcher
    ui { dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 400f, 0f, BackEventCompat.EDGE_LEFT)) }; frame()
    val smooth = Smooth(); val wide = above().bounds.width
    for (k in 1..10) { ui { dispatcher.dispatchOnBackProgressed(BackEventCompat(k * 10f, 400f, k / 10f, BackEventCompat.EDGE_LEFT)) }; frame(); smooth.look("tirato di $k") }
    assertTrue("si stringe", above().bounds.width < wide - 60f); frames(240); assertEquals("col dito giu' il tempo e' fermo", Step.Place, journey.step)
    ui { dispatcher.dispatchOnBackCancelled() }; frame(); until("il passo 8") { journey.step == Step.Collect }; rest()
    same("aperto", above().bounds, openPlace(journey.stage).pieces.single().frame)
  }

  @Test fun `un luogo che si richiude non viene scavalcato da quello toccato dopo`() {
    show(Step.Place); touch(home(1).center); frames(40); back(); val corner = Offset(44f, 150f)
    fun slab(place: String) = journey.input.place!!.views.first { it.place == place && it.alpha > .5f }.let { FluidForm.Slab(it.bounds, FluidCornerRadii.all(it.corner), 0f) }
    until("la duna spunta") { distanceTo(slab("cratere"), corner.x, corner.y) > 2f }
    assertTrue("il cratere copre ancora meta' duna", gapBetween(slab("cratere"), slab("duna")) < -10f)
    touch(corner); assertEquals("cratere", above().place)
    var gap = -99f; until("si apre la duna") { gap = gapBetween(slab("cratere"), slab("duna")); frame(); above().place == "duna" }
    assertTrue("quando gli passa davanti non si toccano piu': $gap", gap > -8f)
    until("il passo 8") { journey.step == Step.Collect }; assertEquals("duna", journey.story.place)
  }

  @Test fun `tornando dal passo 8 il luogo diventa la sua goccia, non la prima`() {
    for (hour in listOf(17.4f, 22f)) {
      if (!::journey.isInitialized) show(Step.Collect, "costa", hour) else { ui { journey.story.hour = hour; journey.story.place = "costa"; journey.go(Step.Collect, null, false) }; rest(); rest() }
      assertEquals("costa", above().place); val smooth = Smooth(); back(); frame(); assertEquals(Step.Place, journey.step); smooth.look("dalle $hour, subito", 26f)
      repeat(70) { frame(); smooth.look("dalle $hour, fotogramma $it", 26f) }
      rest(); journey.input.place!!.views.forEach { v -> same(v.place, v.bounds, home(PlaceKeys.indexOf(v.place))) }
    }
  }

  @Config(qualifiers = "it-w1205dp-h753dp-land-mdpi") @Test fun `sul tablet le tre gocce non si toccano mai, nemmeno premute`() {
    size = DpSize(1205.dp, 753.dp); show(Step.Place)
    for (i in 0..2) {
      compose.onRoot().performTouchInput { down(home(i).center) }
      repeat(40) { frame(); val p = journey.guide.pieces; for (a in 0..2) for (b in a + 1..2) assertTrue("premendo $i: $a e $b", gapBetween(p[a], p[b]) > 12f) }
      compose.onRoot().performTouchInput { moveBy(Offset(60f, 60f)); up() }; rest(); assertEquals("un trascinamento non apre", Step.Place, journey.step); assertEquals("Scegli un luogo. Passo 7 di 8.", pane())
    }
  }

  @Test fun `fra i tre luoghi non resta nessun ponte, ne' nel vetro ne' nella sabbia`() {
    show(Step.Throw); ui { journey.next() }; var bridged = 0
    repeat(70) { frame(); if (journey.input.stones.any { it.blend > .01f }) bridged++ }
    assertTrue("nel passaggio la goccia si divide: i ponti si vedono ($bridged fotogrammi) e poi si rompono", bridged < 40)
    rest(); assertEquals(3, journey.input.stones.size); assertTrue(journey.input.stones.all { it.blend == 0f && it.presence == 1f })
    // Anche premendo, aprendo e richiudendo: sono tre vetri, non uno.
    for (i in 0..2) { touch(home(i).center); repeat(20) { frame(); assertTrue(journey.input.stones.all { it.blend == 0f }) }; back(); repeat(60) { frame(); assertTrue(journey.input.stones.all { it.blend == 0f }) } }
  }

  // --- 8: raccogliere

  private fun drag(from: Offset, to: Offset, steps: Int = 24, lift: Boolean = true, each: () -> Unit = {}) {
    compose.onRoot().performTouchInput { down(from) }; frame()
    for (k in 1..steps) { compose.onRoot().performTouchInput { advanceEventTime(8); moveTo(from + (to - from) * (k / steps.toFloat())) }; frame(); each() }
    if (lift) compose.onRoot().performTouchInput { advanceEventTime(8); up() }
  }

  @Test fun `tirato poco torna su, tirato abbastanza diventa la goccia col comando`() {
    show(Step.Collect, "cratere", 17.4f)
    val smooth = Smooth(); drag(Offset(180f, 100f), Offset(180f, 200f), 40) { smooth.look("tirando", 30f) }
    assertTrue("si e' stretto", above().bounds.width < 525f); repeat(50) { frame(); smooth.look("tornando", 30f) }
    assertFalse(journey.current.isDone); rest(); same("aperto", above().bounds, openPlace(journey.stage).pieces.single().frame)
    drag(Offset(180f, 100f), Offset(200f, 420f), 40) { smooth.look("tirando ancora", 40f) }; frame()
    assertTrue(journey.current.isDone); assertEquals(Step.Collect, journey.step); rest(); frames(60)
    same("raccolto", above().bounds, small); assertEquals("Ecco il tuo comando. Passo 8 di 8.", pane())
    val control = box("Ora del luogo"); assertTrue("il comando sta nella goccia: $control in $small", control.left > small.left && control.right < small.right && control.bottom < small.bottom)
  }

  @Test fun `tirando giu' le scritte restano chiare finche' hanno sotto il luogo, poi seguono la sabbia`() {
    show(Step.Collect, "cratere", 12f); val shape = CollectShape(journey.stage); val seen = ArrayList<Boolean>()
    fun look(what: String) {
      frame(); val over = shape.coversWords(journey.guide.pieces.first()); seen += over
      if (seen.size < 3 || seen.takeLast(3).any { it != over }) return
      assertEquals("$what, il luogo sta sotto la frase: $over", if (over) true else null, journey.current.light)
    }
    drag(Offset(180f, 100f), Offset(180f, 226f), 40, lift = false) { look("tirando") }; repeat(8) { compose.onRoot().performTouchInput { advanceEventTime(16); moveBy(Offset(0f, .1f)) }; look("fermo in basso") }
    assertFalse("a questo punto la frase e' sulla sabbia", seen.last()); compose.onRoot().performTouchInput { advanceEventTime(8); up() }
    repeat(60) { look("tornando") }; assertTrue(seen.last()); assertEquals(true, journey.current.light)
  }

  @Test fun `si puo' riprendere il luogo mentre torna su, piu' volte, senza scatti`() {
    show(Step.Collect, "duna", 12f); val smooth = Smooth()
    repeat(4) { k -> drag(Offset(120f + 40f * k, 260f), Offset(160f, 320f), 16) { smooth.look("presa $k", 34f) }; repeat(14) { frame(); smooth.look("ritorno $k", 34f) } }
    rest(); assertFalse(journey.current.isDone); same("aperto", above().bounds, openPlace(journey.stage).pieces.single().frame)
  }

  @Test fun `dopo la raccolta dieci trascinamenti a caso non rompono niente`() {
    show(Step.Collect, "costa", 9f); ui { journey.next() }; rest(); frames(60); val at = journey.guide.pieces; val dice = Random(7)
    repeat(10) { k ->
      fun point() = Offset(dice.nextFloat() * 300f + 30f, dice.nextFloat() * 500f + 130f)
      drag(point(), point(), 14); frames(4)
      assertEquals("trascinamento $k", at, journey.guide.pieces); assertEquals(Step.Collect, journey.step); assertTrue(journey.story.hour in 0f..24f); assertTrue(journey.input.ripples.size <= 6)
    }
    rest(); frames(200); same("la goccia non si e' mossa", above().bounds, small); assertEquals(journey.story.hour, journey.input.hour, .01f); assertTrue(exists("Ora del luogo"))
  }

  @Test fun `il comando muove l'ora, la luce e la sabbia, e si ricompone solo lui`() {
    show(Step.Collect, "cratere", 12f); ui { journey.next() }; rest(); frames(60)
    val slider = box("Ora del luogo"); val seen = HashMap<String, Int>()
    drag(Offset(slider.center.x, slider.center.y), Offset(slider.center.x + 6f, slider.center.y), 6, lift = false)
    ui { Composer.setTracer(object : CompositionTracer {
      override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) { if ("dev.antigravity.fluidglass" in info) seen.merge(info.substringBefore(" ("), 1, Int::plus) }
      override fun traceEventEnd() {}
      override fun isTraceInProgress() = true
    }) }
    val before = journey.story.hour
    for (k in 1..20) { compose.onRoot().performTouchInput { advanceEventTime(8); moveBy(Offset(.6f, 0f)) }; frame() }
    ui { Composer.setTracer(Quiet) }
    compose.onRoot().performTouchInput { up() }; rest(); frames(40)
    assertTrue("dalle $before alle ${journey.story.hour}", journey.story.hour > before + 2f)
    assertEquals(journey.story.hour, journey.input.hour, .01f); assertEquals(journey.story.hour, above().hour, .01f)
    assertTrue("si ricompone il cursore: $seen", seen.keys.any { "HourSlider" in it })
    val others = seen.filterKeys { "HourSlider" !in it && "clockText" !in it }
    assertTrue("trascinando si ricompone altro: $others", others.isEmpty())
  }

  @Test fun `da fermi non si chiede nessun fotogramma`() {
    fun still(what: String) {
      frames(63); val from = compose.mainClock.currentTime
      compose.mainClock.autoAdvance = true; compose.waitForIdle(); compose.mainClock.autoAdvance = false
      assertTrue("$what: ${compose.mainClock.currentTime - from} ms", compose.mainClock.currentTime - from <= 16)
    }
    show(Step.Place); still("il passo 7")
    touch(home(0).center); until("il passo 8") { journey.step == Step.Collect }; rest(); still("il luogo aperto")
    ui { journey.next() }; rest(); still("raccolto")
    ui { journey.story.hour = 12f }; val s = box("Ora del luogo"); touch(Offset(s.left + 30f, s.center.y)); rest(); frames(40); still("dopo il comando")
  }

  @Test fun `con la sola tastiera si sceglie, si raccoglie e si cambia l'ora`() {
    show(Step.Place); ui { keyboard = true }; frames(2)
    compose.onNodeWithContentDescription("Cratere").performSemanticsAction(SemanticsActions.RequestFocus); frame()
    compose.onNodeWithContentDescription("Cratere").performKeyInput { pressKey(Key.Enter) }; until("il passo 8") { journey.step == Step.Collect }; rest()
    compose.onNodeWithContentDescription("Raccogli il luogo").performSemanticsAction(SemanticsActions.RequestFocus); frame()
    compose.onNodeWithContentDescription("Raccogli il luogo").performKeyInput { pressKey(Key.Spacebar) }; rest(); frames(40); assertTrue(journey.current.isDone)
    val control = compose.onNodeWithContentDescription("Ora del luogo"); control.performSemanticsAction(SemanticsActions.RequestFocus); frame()
    control.performKeyInput { pressKey(Key.DirectionRight); pressKey(Key.DirectionRight) }; frames(60); assertEquals(19.4f, journey.story.hour, .01f)
    control.performKeyInput { pressKey(Key.DirectionDown) }; frames(60); assertEquals(18.4f, journey.story.hour, .01f)
    assertEquals("18:24", control.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
  }

  @Test fun `il lettore di schermo trova tre pulsanti, un pulsante e un cursore`() {
    show(Step.Place)
    for (n in listOf("Duna", "Cratere", "Costa")) { val c = compose.onNodeWithContentDescription(n).fetchSemanticsNode(); assertEquals("Apri $n", c.config[SemanticsActions.OnClick].label); assertTrue(c.size.width >= 48 && c.size.height >= 48) }
    compose.onNodeWithContentDescription("Duna").performSemanticsAction(SemanticsActions.OnClick); frame(); assertEquals("Duna Passo 7 di 8.", pane())
    until("il passo 8") { journey.step == Step.Collect }; rest(); assertFalse("prima di raccogliere il comando non c'e'", exists("Ora del luogo"))
    compose.onNodeWithContentDescription("Raccogli il luogo").performSemanticsAction(SemanticsActions.OnClick); rest(); frames(40)
    compose.onNodeWithContentDescription("Ora del luogo").fetchSemanticsNode().config.let { assertEquals("17:24", it[SemanticsProperties.StateDescription]) }
    compose.onNodeWithContentDescription("Ora del luogo").performSemanticsAction(SemanticsActions.SetProgress) { it(6f) }; frames(80); assertEquals(6f, journey.input.hour, .01f)
    assertFalse(exists("Raccogli il luogo"))
  }

  @Test fun `col movimento ridotto arriva tutto subito`() {
    settings = EngineSettings(reducedMotion = true); show(Step.Place); touch(home(1).center); frame()
    above().let { assertEquals("cratere", it.place); same("aperto", it.bounds, openPlace(journey.stage).pieces.single().frame); assertEquals(PlaceScene.Afternoon, it.hour, .01f) }
    back(); frame(); same("richiuso", journey.input.place!!.views.first { it.place == "cratere" }.bounds, home(1))
    touch(home(1).center); until("il passo 8", 120) { journey.step == Step.Collect }; rest()
    drag(Offset(180f, 100f), Offset(180f, 420f), 10); frame(); same("raccolto", above().bounds, small)
    val s = box("Ora del luogo"); touch(Offset(s.right - 14f, s.center.y)); frames(3); assertEquals(journey.story.hour, journey.input.hour, 0f)
  }

  @Config(qualifiers = "it-w1205dp-h1205dp-mdpi") @Test fun `girando il tablet a meta' il luogo resta quello`() {
    size = DpSize(1205.dp, 753.dp); show(Step.Place); touch(home(2).center); frames(20); ui { size = DpSize(753.dp, 1205.dp) }; frames(3)
    assertEquals("costa", above().place); same("aperto nella finestra nuova", above().bounds, openPlace(journey.stage).pieces.single().frame)
    until("il passo 8") { journey.step == Step.Collect }; rest(); ui { journey.next() }; rest(); ui { size = DpSize(1205.dp, 753.dp) }; frames(3); same("raccolto nella finestra nuova", above().bounds, small); assertTrue(exists("Ora del luogo"))
  }

  @Config(sdk = [28]) @Test fun `su Android 9 il percorso e' lo stesso`() = vecchio()
  @Config(sdk = [32]) @Test fun `su Android 12 il percorso e' lo stesso`() = vecchio()
  private fun vecchio() {
    show(Step.Place); touch(home(2).center); until("il passo 8") { journey.step == Step.Collect }; rest()
    drag(Offset(180f, 100f), Offset(180f, 430f), 20); rest(); frames(60); assertTrue(journey.current.isDone); same("raccolto", above().bounds, small)
    val s = box("Ora del luogo"); drag(s.center, s.center + Offset(20f, 0f), 8); rest(); assertTrue(journey.story.hour in 0f..24f)
  }
}

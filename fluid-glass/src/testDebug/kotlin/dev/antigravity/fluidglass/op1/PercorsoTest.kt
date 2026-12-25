@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.op1

import android.graphics.Bitmap
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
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
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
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
import dev.antigravity.fluidengine.ui.fluidphysics.physicsFieldPlan
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldPlan
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidglass.JourneyApp
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.Apart
import dev.antigravity.fluidglass.contract.Front
import dev.antigravity.fluidglass.contract.RegiaStart
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.World
import dev.antigravity.fluidglass.contract.WorldInput
import dev.antigravity.fluidglass.guide.Bridges
import dev.antigravity.fluidglass.guide.Journey
import dev.antigravity.fluidglass.prefs.JourneyPrefs
import dev.antigravity.fluidglass.world.SandWorld
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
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

/** Il guscio coi nove segnaposto e una sabbia finta: si prova come ci si muove, non come si vede. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi")
class PercorsoTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private lateinit var journey: Journey
  private val sand = SabbiaFinta()
  private var size by mutableStateOf(DpSize(360.dp, 780.dp))
  private var fontScale by mutableStateOf(1f)
  private var settings by mutableStateOf(EngineSettings())
  private var keyboard by mutableStateOf(false)
  private val mode = object : InputModeManager {
    override val inputMode get() = if (keyboard) InputMode.Keyboard else InputMode.Touch
    override fun requestInputMode(inputMode: InputMode) = false
  }

  /** Conta e controlla: mai un passaggio fra due passi che non sono quelli composti. */
  private class SabbiaFinta : World {
    val prepared = ArrayList<Step>()
    override suspend fun prepare(step: Step, size: IntSize) { prepared += step }
    override fun DrawScope.draw(from: Step, to: Step, front: Front?, input: WorldInput) { input.stones; input.hour; input.place; input.ripples }
  }

  @Before fun start() { FluidGlassDiagnostics.resetForTesting(); FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false) }
  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun show(step: Step? = Step.Drop) {
    compose.mainClock.autoAdvance = false
    compose.setContent { App(step) }
    rest()
  }

  @Composable
  private fun App(step: Step?) {
    val base = LocalDensity.current; val density = remember(fontScale) { Density(base.density, fontScale) }
    CompositionLocalProvider(LocalDensity provides density, LocalInputModeManager provides mode) {
      FluidTheme(settings, systemBars = false) {
        val context = LocalContext.current
        // In alto a sinistra: una finestra piu' grande dello schermo di prova, se no, starebbe in mezzo.
        Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(size)) { JourneyApp(remember { JourneyPrefs(context) }, sand, step?.let { RegiaStart(it) }, watch = { journey = it }) }
      }
    }
  }

  private fun frame() {
    Banco.frame(compose.mainClock)
    if (::journey.isInitialized) assertTrue("passi composti: ${journey.slots.map { it.step }}", journey.slots.size <= 2)
  }
  private fun frames(n: Int) = repeat(n) { frame() }
  private fun rest() {
    var n = 0
    do {
      frame()
      if (n++ > 600) {
        // Un errore nella composizione, coi fotogrammi chiesti a mano, resta zitto: qui esce.
        compose.mainClock.autoAdvance = true; compose.waitForIdle()
        error("non si ferma mai: ${journey.step}, passaggio ${journey.passage?.time}, vetro fermo ${journey.guide.isResting}, da preparare ${journey.toPrepare}, finestra ${journey.stage}")
      }
    } while (!::journey.isInitialized || journey.passage != null || !journey.guide.isResting || journey.toPrepare != null)
    frames(4)
  }
  private fun ui(block: () -> Unit) = compose.runOnUiThread(block)
  /** Gli stessi riquadri, a meno di un centesimo di pixel. */
  private fun same(what: String, a: List<FluidForm.Slab>, b: List<FluidForm.Slab>) {
    assertEquals(what, a.size, b.size)
    a.zip(b).forEach { (x, y) -> assertEquals(what, x.frame.left, y.frame.left, .01f); assertEquals(what, x.frame.top, y.frame.top, .01f); assertEquals(what, x.frame.right, y.frame.right, .01f); assertEquals(what, x.frame.bottom, y.frame.bottom, .01f) }
  }
  private fun click(name: String) { compose.onNodeWithContentDescription(name).performSemanticsAction(SemanticsActions.OnClick); frame() }
  private fun exists(name: String) = compose.onAllNodes(hasContentDescription(name)).fetchSemanticsNodes().isNotEmpty()
  private fun nodes(): List<SemanticsNode> = compose.onAllNodes(SemanticsMatcher("tutti") { true }).fetchSemanticsNodes()

  @Test fun `il percorso si fa tutto, avanti e indietro`() {
    show()
    for (to in Step.entries.drop(1)) { ui { journey.next() }; if (to == Step.Engine && journey.step != to) { rest(); ui { journey.next() } }; rest(); assertEquals(to, journey.step) }
    assertNull(Step.Engine.after)
    for (to in Step.entries.dropLast(1).reversed()) { ui { compose.activity.onBackPressedDispatcher.onBackPressed() }; rest(); assertEquals(to, journey.step) }
    assertFalse("nel primo passo Indietro lascia l'app", compose.activity.onBackPressedDispatcher.hasEnabledCallbacks())
  }

  @Test fun `due avanti di fila arrivano dove devono, e non si compongono mai tre passi`() {
    show(Step.Split)
    ui { journey.next() }; frames(10); ui { journey.next() }; rest()
    assertEquals(Step.Throw, journey.step)
  }

  @Test fun `a meta' passaggio ci si ripensa, e il vetro torna senza saltare`() {
    show(Step.Shade)
    for (at in listOf(4, 16, 40)) {
      ui { journey.next() }; frames(at)
      val before = journey.guide.pieces
      ui { journey.commitBack() }
      // Chi si vedeva e' dov'era; chi era gia' sparito puo' rinascere.
      same("invertire non muove niente", before, journey.guide.pieces.take(before.size)); assertEquals(Step.Shade, journey.step)
      rest()
      assertEquals(Step.Shade, journey.step); assertEquals(1, journey.guide.pieces.size)
    }
  }

  @Test fun `il gesto Indietro mostra il passo prima, e se ci si ripensa tutto torna dov'era`() {
    show(Step.Split)
    // Una goccia spostata: annullando deve restare li', non tornare alla posa.
    ui { journey.current.guide.hold(1, Offset(300f, 180f)); val p = journey.current.scene.pose(journey.stage); journey.current.guide.steer(p.copy(pieces = p.pieces.toMutableList().also { it[1] = journey.guide.pieces[1] })) }; rest()
    val before = journey.guide.pieces.map { it.frame.center }
    val back = compose.activity.onBackPressedDispatcher
    ui { back.dispatchOnBackStarted(BackEventCompat(0f, 400f, 0f, BackEventCompat.EDGE_LEFT)) }; frame()
    for (i in 1..10) { ui { back.dispatchOnBackProgressed(BackEventCompat(i * 12f, 400f, i / 10f, BackEventCompat.EDGE_LEFT)) }; frame() }
    assertEquals("finche' il dito non decide si e' ancora qui", Step.Split, journey.step)
    val peek = checkNotNull(journey.passage); assertTrue(peek.peeking); assertTrue(peek.front!!.progress > .05f)
    assertTrue("il vetro si sporge", (journey.guide.pieces.first().frame.center - before.first()).getDistance() > 4f)
    ui { back.dispatchOnBackCancelled() }; rest()
    assertNull(journey.passage); assertEquals(Step.Split, journey.step)
    journey.guide.pieces.map { it.frame.center }.zip(before).forEach { (a, b) -> assertEquals(b.x, a.x, 1f); assertEquals(b.y, a.y, 1f) }
    ui { back.dispatchOnBackStarted(BackEventCompat(0f, 400f, 0f, BackEventCompat.EDGE_LEFT)) }; frame()
    ui { back.dispatchOnBackProgressed(BackEventCompat(60f, 400f, .6f, BackEventCompat.EDGE_LEFT)) }; frame()
    ui { back.onBackPressed() }; frame()
    assertEquals(Step.Shade, journey.step); rest(); assertEquals(Step.Shade, journey.step)
  }

  @Test fun `nella fine scorsa, annullare Indietro lascia vetro e sabbia insieme`() {
    show(Step.Engine)
    val pose = journey.guide.pieces.single().frame
    ui { journey.input.scroll = 120f }; frame()
    assertEquals(pose.top - 120f, journey.guide.pieces.single().frame.top, .01f)
    val back = compose.activity.onBackPressedDispatcher
    ui { back.dispatchOnBackStarted(BackEventCompat(0f, 400f, 0f, BackEventCompat.EDGE_LEFT)) }; frame()
    ui { back.dispatchOnBackProgressed(BackEventCompat(90f, 400f, .8f, BackEventCompat.EDGE_LEFT)) }; frame()
    ui { back.dispatchOnBackCancelled() }; rest()
    assertEquals(120f, journey.input.scroll, 0f); assertEquals(pose.top - 120f, journey.guide.pieces.single().frame.top, .5f)
    ui { journey.input.scroll = 0f }; frame()
    assertEquals(pose.top, journey.guide.pieces.single().frame.top, .5f)
  }

  @Test fun `da fermo non si chiede nessun fotogramma, in nessun passo`() {
    show()
    for (step in Step.entries) {
      if (step != Step.Drop) { ui { journey.go(step, null, false) }; rest() }
      frames(63) // un secondo dopo lo stop
      val from = compose.mainClock.currentTime
      compose.mainClock.autoAdvance = true; compose.waitForIdle(); compose.mainClock.autoAdvance = false
      assertTrue("$step: ${compose.mainClock.currentTime - from} ms di animazioni da fermo", compose.mainClock.currentTime - from <= 16)
      assertFalse(journey.advance(.016f))
    }
  }

  @Test fun `sabbia e vetro hanno la stessa sagoma, anche mentre il ponte si allunga`() {
    show(Step.Split)
    val from = journey.guide.pieces[1].frame.center; val field = GlassFieldPlan(); val bridges = Bridges()
    for (i in 0..30) {
      ui { journey.current.guide.hold(1, from + Offset(100f, -60f) * (i / 30f)) }; frame()
      val plan = journey.guide.physics.ensurePlan(); physicsFieldPlan(plan, 1f, field); bridges.read(journey.guide.pieces, plan.nominalBlend)
      journey.input.stones.forEachIndexed { n, s -> for (j in 0 until n) assertEquals("raccordo fra $n e $j, passo $i", bridges.between(n, j), s.bridges[j], .1f) }
      val glass = engineField(field) ?: continue
      for (x in 0..360 step 12) for (y in 0..780 step 12) { val d = glass(x.toFloat(), y.toFloat()); if (d > -2f) assertEquals("punto $x,$y, passo $i", d, bridges.field(x.toFloat(), y.toFloat()), .1f) }
    }
  }

  @Test fun `la targa sa di essere all'ombra anche col contrasto alto`() { settings = EngineSettings(highContrast = true); shade() }
  @Test @Config(sdk = [28, 32]) fun `la targa sa di essere all'ombra anche prima di Android 13`() = shade()

  private fun shade() {
    show(Step.Shade)
    fun reads(text: Int) = compose.onAllNodes(hasText(compose.activity.getString(text))).fetchSemanticsNodes().isNotEmpty()
    assertFalse(journey.guide.isOnDark); assertTrue(reads(R.string.shade_sun)); assertFalse(journey.current.isDone)
    click(compose.activity.getString(R.string.action_shade)); rest()
    assertTrue(journey.guide.isOnDark); assertTrue(reads(R.string.shade_shade)); assertTrue("riuscito", journey.current.isDone)
  }

  @Test fun `il disegno del passo 5 resta nella sua sabbia, non in quella che arriva`() {
    val world = SandWorld(1f); val size = IntSize(360, 780)
    runBlocking { for (s in listOf(Step.Split, Step.Draw, Step.Throw)) world.prepare(s, size) }
    val drawn = Bitmap.createBitmap(360, 780, Bitmap.Config.ARGB_8888).also { b ->
      b.eraseColor(android.graphics.Color.BLACK); android.graphics.Canvas(b).drawRect(60f, 300f, 300f, 340f, android.graphics.Paint().apply { color = android.graphics.Color.WHITE })
    }.asImageBitmap()
    fun picture(to: Step, front: Front?, line: ImageBitmap?) = Banco.picture(360, 780) { with(world) { draw(Step.Draw, to, front, SabbiaNuda(trace = line)) } }
    // Quanti pixel cambiano, attorno al centro del fronte, se il disegno c'e' o non c'e'.
    fun touched(to: Step, front: Front?): Int {
      val a = picture(to, front, null); val b = picture(to, front, drawn); var n = 0
      for (y in 290 until 350) for (x in 130 until 230) { val p = a.getPixel(x, y); val q = b.getPixel(x, y); if ((0..16 step 8).any { abs((p shr it and 255) - (q shr it and 255)) > 6 }) n++ }
      return n
    }
    assertTrue("nella sua sabbia il disegno si deve vedere", touched(Step.Draw, null) > 3000)
    val half = Front(Offset(180f, 320f), .5f)
    assertEquals("nel rosso del passo 6", 0, touched(Step.Throw, half)); assertEquals("tornando al turchese del passo 4", 0, touched(Step.Split, half))
  }

  @Test fun `la finestra cambia misura e il vetro e' gia' al suo posto`() {
    show(Step.Split)
    for (to in listOf(DpSize(780.dp, 360.dp), DpSize(360.dp, 390.dp), DpSize(1205.dp, 753.dp), DpSize(753.dp, 1205.dp))) {
      ui { size = to }; frame(); frame()
      same("$to", journey.current.scene.pose(journey.stage).pieces, journey.guide.pieces)
      rest(); assertEquals(Step.Split, journey.step)
    }
    ui { journey.next() }; frames(10); ui { size = DpSize(360.dp, 780.dp) }; frame(); frame()
    assertNull("a meta' passaggio si arriva", journey.passage); assertEquals(Step.Draw, journey.step)
  }

  @Test fun `si riprende dal passo giusto, e chi ha finito ricomincia`() {
    val prefs = JourneyPrefs(compose.activity)
    assertEquals(Step.Drop, prefs.resume)
    show(null)
    ui { journey.next() }; rest(); assertEquals(Step.Sun, JourneyPrefs(compose.activity).resume)
    ui { journey.next() }; rest(); assertEquals(Step.Shade, JourneyPrefs(compose.activity).resume)
    prefs.arrived(Step.Engine, "costa", 9f)
    assertEquals(Step.Drop, prefs.resume); assertEquals("costa", prefs.place); assertEquals(9f, prefs.hour, 0f)
    prefs.sandScale = .75f; assertEquals(.75f, JourneyPrefs(compose.activity).sandScale)
  }

  @Test fun `col movimento ridotto si arriva subito, e il percorso si fa lo stesso`() {
    settings = EngineSettings(reducedMotion = true)
    show()
    for (to in Step.entries.drop(1)) {
      ui { journey.go(to, null, false) }; frame()
      assertEquals(to, journey.step); assertNull(journey.passage)
      same("$to", journey.current.scene.pose(journey.stage).pieces, journey.guide.pieces); assertTrue(journey.guide.isResting)
      ui { journey.input.ripple(Offset(10f, 10f)) }; assertTrue(journey.input.ripples.isEmpty())
      rest()
    }
  }

  @Test fun `il lettore di schermo fa tutto il percorso senza gesti`() {
    show()
    fun pane() = nodes().mapNotNull { it.config.getOrNull(SemanticsProperties.PaneTitle) }.single()
    assertEquals("Tocca la goccia. Passo 1 di 8.", pane()); assertFalse(exists("Avanti")); assertFalse(exists("Indietro"))
    click("Tocca la goccia"); rest()
    assertEquals("Trascina il sole. Passo 2 di 8.", pane()); assertTrue(exists("Passo 2 di 8"))
    repeat(5) { click("Ora del giorno"); rest() }; assertTrue(exists("Fatto. Giorno.")); click("Avanti"); rest()
    assertEquals("Trascinalo all’ombra. Passo 3 di 8.", pane()); click("Porta la targa all’ombra"); rest(); click("Avanti"); rest()
    assertEquals("Stacca una goccia. Passo 4 di 8.", pane()); click("Stacca una goccia"); rest(); click("Avanti"); rest()
    assertEquals("Disegna con il dito. Passo 5 di 8.", pane()); click("Disegna una linea"); rest(); click("Avanti"); rest()
    assertEquals("Lancia la goccia. Passo 6 di 8.", pane()); click("Lancia la goccia"); rest(); click("Avanti"); rest()
    assertEquals("Scegli un luogo. Passo 7 di 8.", pane()); assertFalse("il luogo non si salta", exists("Avanti")); click("Costa"); while (journey.step != Step.Collect) frame(); rest()
    assertEquals(Step.Collect, journey.step); assertEquals("costa", journey.story.place)
    assertEquals("Trascina giù e raccoglilo. Passo 8 di 8.", pane()); click("Avanti"); rest()
    assertEquals("avanti prima raccoglie", Step.Collect, journey.step); assertEquals("Ecco il tuo comando. Passo 8 di 8.", pane()); click("Avanti"); rest()
    assertEquals(Step.Engine, journey.step); assertFalse(exists("Avanti")); click("Indietro"); rest(); assertEquals(Step.Collect, journey.step)
  }

  @Test fun `con la sola tastiera il gesto ha il suo tasto, col dito non prende il fuoco`() {
    show()
    compose.onNodeWithContentDescription("Tocca la goccia").performSemanticsAction(SemanticsActions.RequestFocus); frame()
    compose.onNodeWithContentDescription("Tocca la goccia").assertIsNotFocused()
    ui { keyboard = true }; frames(2)
    compose.onNodeWithContentDescription("Tocca la goccia").performSemanticsAction(SemanticsActions.RequestFocus); frame()
    compose.onNodeWithContentDescription("Tocca la goccia").assertIsFocused().performKeyInput { pressKey(Key.Enter) }; rest()
    assertEquals(Step.Sun, journey.step)
  }

  @Test fun `i bersagli sono da 48 dp, e la frase non passa mai sotto la freccia`() {
    show(Step.Sun)
    // Si dicono tutte insieme: una finestra per volta costerebbe una corsa ciascuna.
    val wrong = ArrayList<String>()
    for (window in listOf(DpSize(360.dp, 780.dp), DpSize(1205.dp, 753.dp), DpSize(753.dp, 1205.dp), DpSize(360.dp, 390.dp), DpSize(602.dp, 753.dp))) for (scale in listOf(1f, 1.15f, 1.3f, 2f)) {
      ui { size = window; fontScale = scale }; rest()
      for (step in Step.entries.dropLast(1)) {
        ui { journey.go(step, null, false) }; rest()
        val where = "$step, $window, testo $scale"
        val all = nodes(); val root = Rect(Offset.Zero, Size(journey.stage.size.width.toFloat(), journey.stage.size.height.toFloat()))
        fun box(name: String) = all.firstOrNull { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(name) == true }?.boundsInRoot
        all.filter { it.config.contains(SemanticsActions.OnClick) }.forEach { if (it.size.width < 48 || it.size.height < 48) wrong += "$where: bersaglio ${it.config.getOrNull(SemanticsProperties.ContentDescription)} ${it.size}" }
        val phrase = all.first { it.config.contains(SemanticsProperties.Heading) }.boundsInRoot
        val next = box("Avanti"); val back = box("Indietro")
        if (next != null && phrase.overlaps(next)) wrong += "$where: frase $phrase, freccia $next"
        if (back != null && phrase.overlaps(back)) wrong += "$where: frase $phrase, indietro $back"
        if (phrase.left < 0f || phrase.right > root.right || phrase.bottom > root.bottom || phrase.top < 0f) wrong += "$where: frase $phrase fuori da $root"
      }
    }
    assertEquals("", wrong.joinToString("\n"))
  }

  @Test fun `niente si sovrappone, in nessuna finestra`() = apart()
  @Test @Config(qualifiers = "en-w360dp-h780dp-port-mdpi") fun `niente si sovrappone, in inglese`() = apart()

  /**
   * La regola delle finestre: nessuna scritta e nessun comando tocca un altro, una goccia o un luogo. Sul vetro ci sta solo chi ci sta tutto dentro. Si
   * guarda ogni passo appena arrivato e a gesto fatto. Vale per i passi veri: le scritte sulla sabbia si riconoscono dal testo, o da `Modifier.apart()`.
   */
  private fun apart() {
    show(Step.Drop); val wrong = ArrayList<String>()
    for (window in listOf(DpSize(360.dp, 780.dp), DpSize(1205.dp, 753.dp), DpSize(753.dp, 1205.dp), DpSize(360.dp, 390.dp), DpSize(602.dp, 753.dp))) for (scale in listOf(1f, 2f)) {
      ui { size = window; fontScale = scale }; rest()
      for (step in Step.entries) {
        // Se il passo non e' ancora pronto si parte dopo: prima si aspetta di partire, poi di arrivare.
        if (journey.step != step) { ui { journey.go(step, null, false) }; while (journey.step != step) frame(); rest() }
        touching("$step, $window, testo $scale", wrong)
        val action = when (step) { Step.Sun -> R.string.action_sun; Step.Shade -> R.string.action_shade; Step.Split -> R.string.action_split; Step.Draw -> R.string.action_draw; Step.Throw -> R.string.action_throw; else -> null }
        if (action != null) click(compose.activity.getString(action)) else if (step == Step.Collect) ui { journey.next() } else continue
        rest(); touching("$step a gesto fatto, $window, testo $scale", wrong)
      }
    }
    assertEquals("", wrong.distinct().joinToString("\n"))
  }

  private fun touching(where: String, wrong: MutableList<String>) {
    val stage = journey.stage; val step = journey.step
    // Solo il passo di adesso: quello dopo e' gia' composto, ma non si vede. Le righe della frase no: la frase e' del guscio.
    fun SemanticsNode.inside(): List<SemanticsNode> = listOf(this) + if (config.contains(SemanticsProperties.Heading)) emptyList() else children.flatMap { it.inside() }
    val all = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle), useUnmergedTree = true).fetchSemanticsNodes().single().inside().filter { it.layoutInfo.isPlaced && it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f }
    fun flat(r: Rect) = FluidForm.Slab(r, FluidCornerRadii.all(0f), 0f)
    val shell = stage.taken(step)
    // Quello che `Stage` dice della frase e' quello che c'e' davvero.
    all.firstOrNull { it.config.contains(SemanticsProperties.Heading) && it.config.contains(SemanticsProperties.ContentDescription) }?.boundsInRoot?.takeIf { step != Step.Engine }?.let { r ->
      val lines = (r.height / stage.px(stage.phraseSize)).roundToInt(); val said = stage.words!!.phrases.getValue(step)
      if (lines > said.lines) wrong += "$where: la frase prende $lines righe, e per `Stage` ${said.lines}"
    }
    val glass = journey.guide.pieces.filter { it.frame.width < stage.size.width }
    val words = all.filter { it.config.contains(Apart) || it.config.contains(SemanticsProperties.Text) }.map { (it.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: "scritta") to it.boundsInRoot.deflate(2f) }
    for (i in shell.indices) for (j in 0 until i) if (Stage.distance(shell[i], shell[j]) < 0f) wrong += "$where: guscio ${shell[i].frame} e ${shell[j].frame}"
    glass.forEachIndexed { i, g -> shell.forEach { if (Stage.distance(g, it) < 0f) wrong += "$where: pezzo $i ${g.frame} e guscio ${it.frame}" } }
    words.forEachIndexed { i, (text, r) ->
      shell.forEach { if (Stage.distance(flat(r), it) < 0f) wrong += "$where: «$text» $r e guscio ${it.frame}" }
      glass.forEach { g -> if (Stage.distance(flat(r), g) < 0f && !(g.frame.contains(r.topLeft) && g.frame.contains(r.bottomRight))) wrong += "$where: «$text» $r e vetro ${g.frame}" }
      for (j in 0 until i) if (r.overlaps(words[j].second)) wrong += "$where: «$text» $r e «${words[j].first}» ${words[j].second}"
    }
  }

  @Test fun `toccare la goccia manda avanti da quel punto, e un tocco durante il passaggio non fa niente`() {
    show()
    val drop = journey.guide.pieces.single().frame.center
    compose.onRoot().performTouchInput { down(drop); advanceEventTime(60); up() }; frame()
    assertEquals(Step.Sun, journey.step); assertEquals(drop, journey.passage!!.origin)
    val sun = journey.guide.pieces.single().frame.center
    compose.onRoot().performTouchInput { down(sun); moveBy(Offset(60f, 0f)); up() }; frame()
    rest(); assertEquals(7.5f, journey.input.hour, .01f)
  }
}

@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.UnplacedAwareModifierNode
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.foundation.memory.FluidMemoryCategory
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassStateDump
import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.page.FluidPageHostState
import dev.antigravity.fluidengine.ui.page.FluidPageMove
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.page.rememberFluidPageHostState
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlin.math.abs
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
 * R39.1 · PS-04 · Al livello protetto, fotogramma per fotogramma: una pagina che si vede ha sempre il suo vetro, una
 * nascosta restituisce cattura e byte. Schede ([FluidTabPages]) e pagine ([FluidPageHost]), col vetro su vetro (una card
 * con un segmentato). Lo stato si legge dai nodi del vetro, e il cambio in un fotogramma anche dai pixel della finestra.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h1280dp-xhdpi", application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class, R391Optics::class])
class R391GlassWakeFramesTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  /** Il segno di una pagina: se è posata adesso, e chi sono i vetri sotto di lei. */
  private class Page { var placed = false }
  private val pages = mutableMapOf<String, Page>()

  private data class Mark(val name: String, val page: Page) : ModifierNodeElement<MarkNode>() {
    override fun create() = MarkNode(name, page)
    override fun update(node: MarkNode) { node.name = name; node.page = page }
  }

  private class MarkNode(var name: String, var page: Page) :
    Modifier.Node(), TraversableNode, LayoutAwareModifierNode, UnplacedAwareModifierNode {
    override val traverseKey: Any get() = MarkKey
    override fun onPlaced(coordinates: LayoutCoordinates) { page.placed = true }
    override fun onUnplaced() { page.placed = false }
    override fun onDetach() { page.placed = false }
  }

  private class Glass(val page: String, line: String) {
    val id = Regex("id=(\\d+)").find(line)!!.groupValues[1]
    val suspended = "suspended=true" in line
    val sampled = "sampled=true" in line
    val bytes = Regex("bytes=(\\d+)").find(line)!!.groupValues[1].toLong()
    val draws = Regex("draws=(\\d+)").find(line)!!.groupValues[1].toInt()
    val nested = "material=null" !in line
    override fun toString() = (if (suspended) "S" else if (sampled) "C" else "-") + (if (nested) "n" else "") + draws
  }

  @Suppress("UNCHECKED_CAST")
  private fun glasses(): List<Glass> {
    val probes = GlassStateDump::class.java.getDeclaredField("probes").apply { isAccessible = true }.get(null) as Set<GlassStateDump.Probe>
    return probes.toList().mapNotNull { probe ->
      val line = probe.describe(System.currentTimeMillis())
      if ("kind=glass" !in line) return@mapNotNull null
      val mark = (probe as DelegatableNode).takeIf { it.node.isAttached }?.findNearestAncestor(MarkKey) as? MarkNode
      mark?.let { Glass(it.name, line) }
    }.sortedBy { it.id }
  }

  private fun dump(on: Boolean) =
    GlassStateDump::class.java.getDeclaredField("active").apply { isAccessible = true }.setBoolean(null, on)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    dump(true)
  }

  @After fun stop() {
    window.close()
    dump(false)
    FluidGlassDiagnostics.resetForTesting()
  }

  private val window by lazy { R391Window(compose) }
  private var optics by window::optics
  private val wrong = mutableListOf<String>()

  /** I vetri che nella pagina ferma e in vista avevano la cattura: sono loro che non devono mai mancare. */
  private val expected = mutableMapOf<String, Set<String>>()
  private fun learn(page: String) {
    val seen = glasses().filter { it.page == page && it.sampled }
    assertTrue("$page: le card e il vetro su vetro, ${glasses().filter { it.page == page }}", seen.size >= 3 && seen.any { it.nested })
    expected[page] = expected[page].orEmpty() + seen.map { it.id }
  }

  private fun step() = window.step()

  /** Un fotogramma, e la regola: nelle pagine di [visible] nessun vetro sospeso o senza cattura. */
  private fun checked(what: String, visible: () -> Collection<String>) {
    step()
    val now = glasses()
    val shown = visible()
    println("R391F | f${window.frame} $what a vista=$shown | " + now.groupBy { it.page }.entries.joinToString(" | ") { "${it.key} ${it.value.joinToString(" ")}" })
    for (page in shown) {
      val missing = now.filter { it.page == page && it.id in expected[page].orEmpty() && (it.suspended || !it.sampled) }
      if (missing.isNotEmpty()) wrong += "f${window.frame} $what: $page si vede e le manca il vetro, $missing"
    }
  }

  /** Quante volte una pagina nascosta aveva davvero dei vetri sospesi: senza, il verde non dice niente. */
  private var releases = 0

  private fun released(page: String, what: String) {
    val own = glasses().filter { it.page == page }
    assertTrue("$what: $page ha i suoi vetri", own.size >= 3)
    if (own.any { it.suspended }) releases++
    val held = own.filter { !it.suspended || it.sampled || it.bytes != 0L }
    if (held.isNotEmpty()) wrong += "$what: $page è nascosta e tiene la cattura, $held"
  }

  private fun used() = FluidGlassResources.get(compose.activity).budget.usage(FluidMemoryCategory.GLASS).usedBytes

  private fun check() {
    assertTrue("nessun vetro si è mai sospeso: la prova non guarda niente", releases > 0)
    assertEquals("", wrong.joinToString("\n"))
  }

  @Composable private fun Content(name: String) {
    val page = pages.getOrPut(name) { Page() }
    Box(Modifier.fillMaxSize().then(Mark(name, page))) {
      FluidScreen(title = name, ambient = remember {
        FluidAmbient(tone = if (name == "A") FluidHeroTone.Primary else FluidHeroTone.Tertiary)
      }) {
        item { FluidCard(glass = true) { Spacer(Modifier.fillMaxWidth().height(200.dp)) } }
        item {
          FluidCard(glass = true) {
            Spacer(Modifier.fillMaxWidth().height(60.dp))
            FluidSegmentedControl(options = listOf("uno", "due"), selected = "uno", onSelect = {}, label = { it })
          }
        }
      }
    }
  }

  @Composable private fun Frame(reduced: Boolean, content: @Composable () -> Unit) {
    window.view = LocalView.current
    FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
      CompositionLocalProvider(
        LocalFluidGlassModel provides FluidGlassModel.Liquid,
        LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = if (reduced) 0f else 1f),
        content = content,
      )
    }
  }

  // --- Le schede ---------------------------------------------------------------------------------------------------------

  private var selected by mutableStateOf("A")

  private fun tabs(reduced: Boolean = false, lateral: Boolean = false) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Frame(reduced) {
        FluidTabPages(selected = selected, modifier = Modifier.fillMaxSize(),
          step = { from, to -> if (lateral) to.compareTo(from) else 0 }) { Content(it) }
      }
    }
    repeat(40) { step() }
    learn("A")
    for (tab in listOf("B", "C", "A")) {
      selected = tab
      repeat(40) { step() }
      learn(tab)
    }
  }

  /**
   * Cambia scheda e guarda [frames] fotogrammi. Le pagine posate si vedono, tranne quella che arriva nel fotogramma della
   * consegna (posata con alfa zero sotto quella di prima).
   */
  private fun go(tab: String, frames: Int, handsOver: Boolean = true) {
    selected = tab
    repeat(frames) { i ->
      checked("verso $tab +$i") { pages.filter { (name, page) -> page.placed && !(handsOver && i == 0 && name == tab) }.keys }
    }
  }

  private fun tabsNeverLoseTheirGlass(reduced: Boolean, lateral: Boolean) {
    tabs(reduced, lateral)
    val handsOver = !lateral || reduced
    optics = GlassOptics.Protected
    repeat(20) { checked("scende") { listOf("A") } }
    released("B", "scesa")
    released("C", "scesa")
    for (tab in listOf("B", "A", "C", "A")) {
      val before = selected
      go(tab, 45, handsOver)
      for (other in listOf("A", "B", "C") - tab) released(other, "da $before a $tab")
    }
    check()
  }

  @Test fun aVisibleTabAlwaysHasItsGlass() = tabsNeverLoseTheirGlass(reduced = false, lateral = false)

  @Test fun theSameWithTheLateralStep() = tabsNeverLoseTheirGlass(reduced = false, lateral = true)

  @Test fun theSameWithReducedMotion() = tabsNeverLoseTheirGlass(reduced = true, lateral = true)

  /** Tre tocchi veloci: il cambio è interrotto nel fotogramma della consegna, poi a metà passo. */
  private fun threeFastTaps(lateral: Boolean) {
    tabs(lateral = lateral)
    optics = GlassOptics.Protected
    repeat(20) { step() }
    for (gap in listOf(1, 2, 5)) {
      for (tab in listOf("B", "C", "A")) go(tab, gap, handsOver = !lateral)
      go("B", 45, handsOver = !lateral)
      released("A", "tre tocchi, uno ogni $gap fotogrammi")
      released("C", "tre tocchi, uno ogni $gap fotogrammi")
      go("A", 45, handsOver = !lateral)
    }
    check()
  }

  @Test fun threeFastTapsInOneFrame() = threeFastTaps(lateral = false)

  @Test fun threeFastTapsWithTheLateralStep() = threeFastTaps(lateral = true)

  /** Il livello sale e scende, a scheda nascosta e a vista: niente resta sospeso a vista, niente si tiene di nascosto. */
  @Test fun theLevelMovesUnderEveryTab() {
    tabs()
    for (tab in listOf("B", "A", "C")) {
      optics = GlassOptics.Protected
      repeat(20) { checked("scende") { listOf(selected) } }
      for (other in listOf("A", "B", "C") - selected) released(other, "livello sceso con $selected a vista")
      optics = GlassOptics.Full
      repeat(20) { checked("sale") { listOf(selected) } }
      go(tab, 30)
      optics = GlassOptics.Protected
      go("B", 30)
      optics = GlassOptics.Reduced
      go(tab, 30)
    }
    check()
  }

  /** I byte del registro tornano davvero: con una scheda a vista resta solo la sua quota, la stessa a ogni giro. */
  @Test fun theHiddenTabsGiveTheirBytesBack() {
    tabs()
    val full = used()
    optics = GlassOptics.Protected
    repeat(40) { step() }
    val one = used()
    released("B", "registro")
    released("C", "registro")
    println("R391F | registro: tre schede vive $full, protetto $one")
    assertTrue("le schede nascoste restituiscono i byte ($full, $one)", one < full)
    for (round in 1..3) {
      go("B", 45)
      go("A", 45)
      assertEquals("giro $round: la quota di una scheda sola", one, used())
    }
    check()
  }

  /**
   * Il risveglio non costa disegni in più: tornare a una scheda al livello protetto, dove i vetri si erano sospesi, ne fa
   * al più quanti a ottica piena, dove la cattura era rimasta. Si contano i primi dieci fotogrammi: dal ventesimo circa il
   * segmentato della scena si ridisegna per conto suo a qualunque livello, già nella R39. Poi la finestra si ferma del tutto.
   */
  @Test fun theWakeDrawsNoMoreThanAnOrdinaryReturn() {
    tabs()
    /** Aspetta 60 fotogrammi di fila senza un disegno della finestra. */
    fun quiet(what: String) {
      var still = 0
      repeat(600) {
        val before = window.draws
        step()
        still = if (window.draws == before) still + 1 else 0
        if (still >= 60) return
      }
      throw AssertionError("$what: la finestra non si ferma")
    }
    fun round(): List<Map<String, List<Int>>> = listOf("B", "A").map { tab ->
      quiet("prima di $tab")
      val before = glasses().associate { it.id to it.draws }
      go(tab, 10)
      glasses().groupBy({ it.page }, { it.draws - before.getValue(it.id) }).mapValues { it.value.sorted() }
    }
    round()
    val full = round()
    optics = GlassOptics.Protected
    round()
    val low = round()
    released("B", "livello protetto")
    quiet("alla fine")
    println("R391F | disegni per cambio, ottica piena $full, protetta $low")
    for ((ordinary, woken) in full.zip(low)) for ((page, draws) in woken) {
      assertTrue("$page: protetta $woken, piena $ordinary", draws.zip(ordinary.getValue(page)).all { (a, b) -> a <= b })
    }
    check()
  }

  // --- I pixel -----------------------------------------------------------------------------------------------------------

  /** La parte dei punti (uno ogni 8) diversi di più di 6 livelli. */
  private fun difference(a: Bitmap, b: Bitmap): Float {
    var off = 0
    var all = 0
    for (y in 0 until a.height step 8) for (x in 0 until a.width step 8) {
      val p = a.getPixel(x, y)
      val q = b.getPixel(x, y)
      all++
      if (maxOf(abs(AndroidColor.red(p) - AndroidColor.red(q)), abs(AndroidColor.green(p) - AndroidColor.green(q)),
          abs(AndroidColor.blue(p) - AndroidColor.blue(q))) > 6) off++
    }
    return off.toFloat() / all
  }

  /** Nel cambio in un fotogramma ogni immagine della finestra è la scheda di prima o quella nuova, intere: mai senza vetro. */
  @Test fun everyFrameShowsOneWholeTab() {
    tabs()
    optics = GlassOptics.Protected
    repeat(60) { step() }
    released("B", "prima dei pixel")
    // I riferimenti: ogni scheda alla sua prima cattura al livello protetto, ridisegnata apposta.
    val whole = mutableMapOf<String, Bitmap>()
    for (tab in listOf("B", "A")) {
      selected = tab
      repeat(45) { step() }
      redrawAll()
      repeat(5) { step() }
      whole[tab] = window.image()
    }
    val apart = difference(whole.getValue("A"), whole.getValue("B"))
    println("R391F | pixel: A e B distano $apart")
    for (tab in listOf("B", "A", "B", "A")) {
      val before = whole.getValue(selected)
      selected = tab
      var arrived = false
      repeat(12) { i ->
        step()
        val now = window.image()
        val old = difference(now, before)
        val new = difference(now, whole.getValue(tab))
        println("R391F | pixel: verso $tab +$i, dalla vecchia $old, dalla nuova $new")
        if (new <= 0.002f) arrived = true
        else if (arrived || i > 1 || old > 0.002f) wrong += "verso $tab +$i: né la scheda di prima ($old) né quella nuova ($new)"
      }
    }
    check()
  }

  /** Fa ridisegnare ogni vetro vivo: la stessa richiesta che il nodo fa da solo. */
  private fun redrawAll() {
    @Suppress("UNCHECKED_CAST")
    val probes = GlassStateDump::class.java.getDeclaredField("probes").apply { isAccessible = true }.get(null) as Set<GlassStateDump.Probe>
    for (probe in probes.toList()) {
      val field = runCatching { probe.javaClass.getDeclaredField("redrawRequests") }.getOrNull() ?: continue
      (field.apply { isAccessible = true }.get(probe) as androidx.compose.runtime.MutableIntState).intValue++
    }
  }

  // --- Le pagine di un host ------------------------------------------------------------------------------------------------

  private var stack by mutableStateOf(listOf("A"))
  private lateinit var host: FluidPageHostState

  private fun pagesNeverLoseTheirGlass(reduced: Boolean) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Frame(reduced) {
        host = rememberFluidPageHostState()
        FluidPageHost(stack = stack, onBack = { stack = stack.dropLast(1) }, state = host) { Content(it) }
      }
    }
    repeat(40) { step() }
    learn("A")
    fun visible() = if (host.kind != FluidPageMove.None && stack.size > 0) pages.filter { it.value.placed }.keys.toList() else listOf(stack.last())
    for (round in 1..2) {
      stack = listOf("A", "B")
      // Il vetro della pagina che entra nasce qui: si guarda quella sotto, finché si vede.
      repeat(60) { checked("giro $round, push +$it") { visible() - "B" } }
      optics = GlassOptics.Protected
      repeat(20) { checked("giro $round, scende sotto B") { emptyList() } }
      released("A", "giro $round: sotto B")
      stack = listOf("A")
      // Il primo fotogramma del ritorno ha ancora la pagina di sopra intera, al suo posto: sotto non si vede niente.
      val covered = window.image()
      checked("giro $round, ritorno +0") { emptyList() }
      val first = difference(window.image(), covered)
      if (first > 0.002f) wrong += "giro $round: nel primo fotogramma del ritorno B non copre più tutto ($first)"
      for (i in 1 until 60) checked("giro $round, ritorno +$i") { visible() - "B" }
      optics = if (round == 1) GlassOptics.Full else GlassOptics.Protected
      repeat(20) { checked("giro $round, a riposo") { listOf("A") } }
    }
    check()
  }

  @Test fun thePageUnderAnotherHasItsGlassBack() = pagesNeverLoseTheirGlass(reduced = false)

  @Test fun thePageUnderAnotherWithReducedMotion() = pagesNeverLoseTheirGlass(reduced = true)

  private companion object {
    const val MarkKey = "R391"
  }
}

@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.RenderNode
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.node.LayoutNode
import androidx.compose.ui.node.NodeCoordinator
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.page.*
import dev.antigravity.fluidengine.ui.theme.*
import java.time.Duration
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** R39-AG9 · Prima voce più alta del titolo, ingresso da una scheda alla pari. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-420dpi", application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39AG9PeerTitleTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val navy = Color(0xff192640)
  private val display = RenderNode("titoli")
  private val warm = FluidGlassDiagnostics.warmUpEnabled
  private var shaders: CV05GroupShaders? = null
  private val alphaField = NodeCoordinator::class.java.getDeclaredField("lastLayerAlpha").apply { isAccessible = true }
  private data class Scene(val name: String, val offset: Int, val index: Int = 0, val font: Float = 1f,
    val grid: Boolean = false, val rtl: Boolean = false, val reverse: Boolean = false, val reduced: Boolean = false,
    val selector: Boolean = false, val count: Boolean = false)
  private var current by mutableStateOf<Scene?>(null)
  private var heading by mutableStateOf("Home")
  private var placeOrigin by mutableStateOf(true)
  private var scale by mutableStateOf<Float?>(null)
  private var top by mutableIntStateOf(124)
  private var margin by mutableIntStateOf(12)
  private var stack by mutableStateOf(listOf("Libreria"))
  private lateinit var pages: FluidPageHostState
  private lateinit var target: FluidTitleCollapse
  private var barPasses = 0
  private var pagePasses = 0
  private var draws = 0
  private var accountDraws = 0
  private var positions = 0
  private var conversions = 0
  private val callers = mutableMapOf<String, Int>()
  private var screenProgress: State<Float>? = null

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidGlassDiagnostics.warmUpEnabled = false
    shaders = CV05GroupShaders()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.readerForTesting = { navy }
    FluidPageBarBackdropTrace.onShade = { barPasses++ }
    compose.mainClock.autoAdvance = false
    compose.activity.enableEdgeToEdge()
    compose.setContent {
      current?.let { scene ->
        key(scene) {
          CompositionLocalProvider(
            LocalDensity provides Density(2.625f, scale ?: scene.font),
            LocalLayoutDirection provides if (scene.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
          ) {
            FluidTheme(EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false, reducedMotion = scene.reduced)) {
              pages = rememberFluidPageHostState()
              CompositionLocalProvider(
                LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                LocalFluidGlassModel provides FluidGlassModel.Liquid,
                LocalFluidGlassQuality provides rememberFluidGlassQuality { 1f },
              ) {
                FluidPageHost(stack = stack, state = pages, onBack = {}, pageColor = Color.Transparent,
                  peer = { a, b ->
                    if (a == b || a == "Dettaglio" || b == "Dettaglio") 0
                    else if ((b == "Libreria") != scene.reverse) 1 else -1
                  },
                ) { Page(it, scene) }
              }
            }
          }
        }
      }
    }
  }

  @After fun stop() {
    display.discardDisplayList()
    FluidPageBarBackdropTrace.onShade = null
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = warm
    shaders?.close()
  }

  @Composable private fun Page(name: String, scene: Scene) {
    val home = name == "Home"
    val grid = home && scene.grid
    val caption = if (home) heading else name
    val start = if (home) margin.dp else 12.dp
    val padTop = if (home) top.dp else 124.dp
    val list = rememberLazyListState(if (home) scene.index else 0, if (home) scene.offset else 0)
    val cells = rememberLazyGridState(if (grid) scene.index else 0, if (grid) scene.offset else 0)
    val collapse = if (grid) rememberFluidTitleCollapse(caption, rememberFluidCollapseScroll(cells), start, padTop)
      else rememberFluidTitleCollapse(caption, list, start, padTop)
    if (home) {
      // Lo stesso stato di lista passa anche nel calcolo usato da FluidScreen.
      val parallel = if (!grid) rememberCollapseProgress(list, collapse.morph) else null
      SideEffect { target = collapse; screenProgress = parallel; pagePasses++ }
    }
    val ground = rememberGlassBackdrop()
    val body = rememberGlassBackdrop()
    val bar = rememberCombinedGlassBackdrop(ground, body)
    val pad = PaddingValues(start = start, end = start, top = padTop)
    val header = @Composable {
      Column {
        FluidCollapsingTitle(caption, collapse)
        Spacer(Modifier.height(282.dp))
      }
    }
    val group = @Composable {
      FluidListGroup(glass = true) { repeat(2) { Spacer(Modifier.fillMaxWidth().height(56.dp)) } }
    }
    CompositionLocalProvider(LocalFluidCanvasBackdrop provides ground) {
      // Posa reale, anche il primo passo sul clock di Compose (come nel banco AG5).
      val origin = if (home && !placeOrigin) Modifier else if (home && scene.count) Modifier.onGloballyPositioned { real ->
        positions++
        collapse.morph.onScreenPositioned(object : LayoutCoordinates by real {
          override fun localPositionOf(sourceCoordinates: LayoutCoordinates, relativeToSource: Offset): Offset {
            val origin = Throwable().stackTrace.lastOrNull { it.className.endsWith(".FluidTitleMorphState") }
              ?.methodName ?: "altro"
            callers[origin] = 1 + callers.getOrDefault(origin, 0)
            // Il controllo FY-66 in debug converte anche il titolo grande.
            if (!origin.startsWith("positionInScreen")) conversions++
            return real.localPositionOf(sourceCoordinates, relativeToSource)
          }
        })
      }.drawWithContent { draws++; drawContent() } else Modifier.fluidTitleCollapseOrigin(collapse)
      Box(Modifier.fillMaxSize().onPlaced { pages.pagePlaced(name) }.then(origin)) {
        Box(Modifier.fillMaxSize().glassBackdropSource(ground).background(navy))
        val modifier = Modifier.fillMaxSize().glassBackdropSource(body)
        if (grid) LazyVerticalGrid(GridCells.Fixed(2), modifier, state = cells, contentPadding = pad,
          verticalArrangement = Arrangement.spacedBy(14.dp)) {
          item(span = { GridItemSpan(maxLineSpan) }) { header() }
          items(2) { group() }
          item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(730.dp)) }
        } else LazyColumn(modifier, state = list, contentPadding = pad, verticalArrangement = Arrangement.spacedBy(14.dp)) {
          item { header() }
          items(2) { group() }
          item { Spacer(Modifier.height(730.dp)) }
        }
        FluidCollapsingTopBar(caption, collapse, bar, modifier = Modifier.align(Alignment.TopCenter), toolbar = {
          if (home && scene.selector) title(menu = { emptyList() }, selectorHint = "Cambia pagina")
          if (!home) {
            button(id = "nuovo", icon = Icons.Filled.Add, label = "Crea", onClick = {})
            action(id = "lista", icon = Icons.AutoMirrored.Filled.List, label = "Elenco", onClick = {}, menu = { emptyList() })
          }
          item(id = "account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, onClick = {}) {
            val counter = if (scene.count) Modifier.drawWithContent { accountDraws++; drawContent() } else Modifier
            Box(Modifier.size(32.dp).then(counter).background(Color.Blue, CircleShape))
          }
        })
      }
    }
  }

  private fun tick(draw: Boolean = true) {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
    if (draw) {
      val window = compose.activity.window.decorView
      display.setPosition(0, 0, window.width, window.height)
      val canvas = display.beginRecording()
      try { window.draw(canvas) } finally { display.endRecording() }
    }
  }

  // Alfa realmente applicata da Compose ai layer del testo e dei suoi antenati.
  // Non si ricalcola dalla curva, dalla posizione o dal colore del fondale.
  private fun opacity(node: SemanticsNode?): Float {
    if (node == null) return 0f
    var alpha = 1f
    var layout: LayoutNode? = node.layoutNode
    while (layout != null) {
      if (!layout.isPlaced) return 0f
      var part: NodeCoordinator? = layout.outerCoordinator
      while (part != null) {
        if (part.layer != null) alpha *= alphaField.getFloat(part)
        if (part === layout.innerCoordinator) break
        part = part.wrapped
      }
      layout = layout.parent
    }
    return alpha
  }

  private data class Frame(val compact: Float, val large: Float, val progress: Float, val moving: Boolean,
    val measured: Boolean, val index: Int, val offset: Int, val headings: Int, val clicks: Int,
    val travel: Float, val calls: Int, val bar: Int, val page: Int, val draws: Int, val control: Int)

  private val root by lazy {
    fun find(view: View): ViewRootForTest? = (view as? ViewRootForTest)
      ?: (view as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { find(group.getChildAt(it)) } }
    checkNotNull(find(compose.activity.window.decorView))
  }

  // L'interrogazione della regola di test aspetterebbe Compose. A moto ridotto può così
  // leggere un altro stato del layer, dopo il disegno appena concluso e prima del successivo.
  private fun copies() = root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false, skipDeactivatedNodes = true)
    .filter { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == heading } == true }

  private fun frame(label: String, i: Int): Frame {
    val nodes = copies()
    val small = nodes.singleOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == FluidDockedTitleTag }
    assertTrue("testo duplicato $label/$i", nodes.size <= 2)
    val big = nodes.singleOrNull { it !== small }
    val headings = nodes.count { SemanticsProperties.Heading in it.config && SemanticsProperties.HideFromAccessibility !in it.config }
    val clicks = nodes.count { SemanticsActions.OnClick in it.config && SemanticsProperties.HideFromAccessibility !in it.config }
    val text = mutableListOf<TextLayoutResult>()
    small?.config?.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(text)
    val morph = target.morph
    val row = Frame(opacity(small), opacity(big), target.collapseProgress, pages.isMoving,
      morph.isMeasured, target.scroll.firstVisibleItemIndex, target.scroll.firstVisibleItemScrollOffset, headings,
      clicks, morph.travelPx, conversions, barPasses, pagePasses, draws, accountDraws)
    screenProgress?.let { assertEquals("due percorsi $label/$i", row.progress, it.value, 0f) }
    println("AG9 $label i=$i kind=${pages.kind} small=${row.compact} large=${row.large} progress=${row.progress} " +
      "measured=${row.measured} distance=${morph.travelPx} index=${row.index} offset=${row.offset} headings=$headings " +
      "green=${text.firstOrNull()?.layoutInput?.style?.color?.green} nodes=${nodes.size} bar=$barPasses " +
      "page=$pagePasses draws=$draws control=$accountDraws coord=$positions calls=$conversions clicks=$clicks bigBottom=${big?.boundsInRoot?.bottom}")
    return row
  }

  private fun startAt(scene: Scene, initial: List<String> = listOf("Libreria")) {
    stack = initial
    current = scene
    repeat(14) { tick() }
    check(!pages.isMoving)
    barPasses = 0
    pagePasses = 0
    draws = 0
    accountDraws = 0
    positions = 0
    conversions = 0
    callers.clear()
  }

  private fun enter(scene: Scene) {
    startAt(scene)
    stack = listOf("Home")
    tick()
    check(pages.kind == FluidPageMove.Peer)
    val direction = if (scene.reverse != scene.rtl) 1 else -1
    assertEquals("verso della scheda", direction, pages.peerDirection)
  }

  private fun travel(scene: Scene): List<Frame> {
    enter(scene)
    val rows = List(36) { i -> tick(); frame(scene.name, i) }
    assertFalse(pages.isMoving)
    if (scene.count) println("AG9 ORIGINE ${scene.name} $callers")
    val motion = rows.takeWhile { it.moving }
    val end = rows.last()
    val reached = end.index > 0 || end.travel > 1f && end.offset >= end.travel
    println("AG9 SUMMARY ${scene.name} offset=${scene.offset} font=${scene.font} index=${end.index} " +
      "travel=${end.travel} complete=$reached motion=${motion.size} " +
      "last=${motion.last().compact} pose=${rows[motion.size].compact} " +
      "jump=${rows.zipWithNext().maxOf { (a,b) -> kotlin.math.abs(a.compact-b.compact) }} " +
      "moveCalls=${motion.last().calls} moveBar=${motion.last().bar} movePages=${motion.last().page} " +
      "moveDraws=${motion.last().draws} control=${motion.last().control} overlap=${rows.count { it.compact > 0f && it.large > 0f }} " +
      "double=${rows.count { it.headings > 1 || it.clicks > 1 }}")
    return rows
  }

  private fun matrix(font: Float, offsets: List<Int>) {
    val code = (100 * font).toInt()
    val reference = travel(Scene("ref$code", 0, index = 1, font = font))
    assertTrue(reference.any { it.moving && it.compact > .5f })
    val errors = mutableListOf<String>()
    for (offset in offsets) {
      val rows = travel(Scene("lista$code-$offset", offset, font = font))
      val last = rows.last()
      val full = last.index > 0 || last.offset >= last.travel
      if (last.index == 0) {
        assertTrue(last.measured && last.travel > 1f)
        assertEquals(offset, last.offset)
        assertEquals((offset / last.travel).coerceIn(0f, 1f), last.progress, .0001f)
      }
      assertTrue(rows.none { it.moving && it.measured })
      if (full) {
        val delta = rows.zip(reference).maxOf { (row, control) -> kotlin.math.abs(row.compact - control.compact) }
        assertTrue("progresso alla posa $offset", rows.dropWhile { it.moving }.all { it.progress == 1f && it.compact > 0f })
        if (delta > .001f) errors += "$offset px, delta $delta"
      } else {
        assertTrue("anticipo a $offset", rows.filter { it.moving }.all { it.progress == 0f && it.compact == 0f })
      }
      assertTrue("due copie a $offset", rows.none { it.compact > 0f && it.large > 0f })
      assertTrue("intestazioni a $offset", rows.all { it.headings == 1 })
    }
    assertTrue(errors.joinToString(), errors.isEmpty())
  }

  private val offsets = listOf(0, 40, 128, 200, 245, 270, 320, 365, 423, 480, 1080)
  @Test fun normale() = matrix(1f, (offsets + listOf(340, 341)).sorted())
  @Test fun ingrandito() = matrix(2f, (offsets + listOf(348, 349)).sorted())

  @Test fun grigliaVersiESelettore() {
    val reference = travel(Scene("refGriglia", 0, index = 1))
    for (scene in listOf(
      Scene("griglia", 480, grid = true, reverse = true),
      Scene("griglia200", 480, font = 2f, grid = true, rtl = true),
      Scene("ritorno", 480, reverse = true, rtl = true),
      Scene("selettore", 480, selector = true),
    )) {
      val rows = travel(scene)
      assertEquals(0, rows.last().index)
      assertEquals(1f, rows.last().progress, 0f)
      rows.zip(reference).forEach { (row, control) ->
        assertEquals(scene.name, control.compact, row.compact, .001f)
        assertFalse(row.compact > 0f && row.large > 0f)
        assertTrue(row.headings <= 1 && row.clicks <= 1)
      }
      assertEquals(1, rows.last().headings)
      if (scene.selector) assertEquals(1, rows.last().clicks)
    }
    val partial = travel(Scene("grigliaParziale", 200, grid = true))
    assertTrue(partial.filter { it.moving }.all { it.progress == 0f && it.compact == 0f })
    assertTrue(partial.last().progress in .01f.. .99f)
  }

  @Test fun ridotto() {
    val reference = travel(Scene("refRidotto", 0, index = 1, reduced = true))
    val rows = travel(Scene("ridotto", 480, reduced = true))
    assertTrue(rows.last().measured && rows.last().compact == 1f)
    assertTrue(rows.dropWhile { it.moving }.all { it.compact > .9f })
    assertTrue(rows.all { it.progress == 1f })
    rows.zip(reference).forEach { (row, control) ->
      assertEquals(control.compact, row.compact, .001f)
      assertFalse(row.compact > 0f && row.large > 0f)
    }
    val partial = travel(Scene("ridottoParziale", 200, reduced = true))
    assertTrue(partial.all { it.compact == 0f })
  }

  @Test fun primaMisuraVerticale() {
    placeOrigin = false
    enter(Scene("attesa", 480))
    repeat(7) { i ->
      tick()
      val row = frame("senzaOrigine", i)
      assertTrue(row.moving && !row.measured && row.progress == 0f && row.compact == 0f)
    }
    placeOrigin = true
    repeat(2) { tick() }
    val rows = List(25) { tick(); frame("originePosata", it) }
    assertTrue(rows.first().moving && !rows.first().measured && rows.first().compact > 0f)
    assertTrue(rows.all { it.progress == 1f && it.compact > 0f && it.large == 0f })
    assertTrue(rows.last().measured && !rows.last().moving)
  }

  @Test fun ricambioInViaggio() {
    enter(Scene("ricambio", 480))
    repeat(4) { tick() }
    val old = target.morph
    check(!old.isMeasured && target.collapseProgress == 1f)
    heading = "Preferiti"
    repeat(3) { tick() }
    val renamed = target.morph
    assertNotSame(old, renamed)
    assertTrue(!renamed.isMeasured && target.collapseProgress == 1f)
    scale = 2f
    repeat(3) { tick() }
    val resized = target.morph
    assertNotSame(renamed, resized)
    assertTrue(!resized.isMeasured && target.collapseProgress == 1f)
    top = 230
    margin = 28
    repeat(3) { tick() }
    assertSame(resized, target.morph)
    assertEquals(0f, frame("nuovaCima", 0).progress, 0f)
    top = 124
    repeat(3) { tick() }
    assertTrue(pages.isMoving)
    assertTrue(!resized.isMeasured && target.collapseProgress == 1f)
    val rest = List(25) { tick(); frame("ricambio", it) }
    assertTrue(rest.all { it.compact > 0f && it.large == 0f && it.progress == 1f })
    assertTrue(resized.isMeasured && rest.last().headings == 1)
    assertEquals(28 * 2.625f, resized.expandedLeftInScreen, .01f)
  }

  @Test fun rinunciaEPush() {
    enter(Scene("rinuncia", 480))
    repeat(6) { tick() }
    val old = target.morph
    assertFalse(old.isMeasured)
    assertEquals(1f, target.collapseProgress, 0f)
    stack = listOf("Libreria")
    repeat(40) { tick() }
    assertTrue(!pages.isMoving && pages.upper == "Libreria")
    assertTrue(copies().isEmpty())
    stack = listOf("Dettaglio")
    repeat(60) { tick() }
    stack = listOf("Dettaglio", "Home")
    repeat(3) { tick() }
    assertEquals(FluidPageMove.Push, pages.kind)
    assertTrue(!target.morph.isMeasured && target.collapseProgress == 0f)
    repeat(60) { tick() }
    assertTrue(target.morph.isMeasured && target.collapseProgress == 1f)
    assertEquals(1f, frame("push", 0).compact, 0f)
  }

  // AG11 · Il titolo già comparso deve poter completare l'uscita anche quando la prima
  // voce della pagina è così alta che l'indice della lista non è ancora cambiato.
  private fun interruptVisible(index: Int, push: Boolean, grid: Boolean = false): List<Frame> {
    val label = "uscita-$index-$push-$grid"
    enter(Scene(label, if (index == 0) 480 else 0, index = index, grid = grid))
    repeat(3) { tick() }
    var shown = frame(label, 0)
    var ticks = 0
    while (shown.compact < .48f && pages.isMoving && ticks < 24) {
      tick()
      shown = frame(label, ++ticks)
    }
    assertTrue("interruzione fuori fase $label", shown.moving && !shown.measured && shown.compact >= .48f)
    val next = if (push) "Dettaglio" else "Libreria"
    stack = if (push) listOf("Home", next) else listOf(next)
    val rows = listOf(shown) + List(9) { i -> tick(); frame(label, ticks + i + 1) }
    assertTrue("semantica doppia $label", rows.all { it.headings <= 1 && it.clicks <= 1 })
    repeat(45) { tick() }
    assertTrue(!pages.isMoving && pages.upper == next)
    if (!push) assertTrue(copies().isEmpty())
    else if (index == 0) assertEquals(0f, target.collapseProgress, 0f)
    return rows
  }

  private fun compareExit(push: Boolean, grid: Boolean = false) {
    val expected = interruptVisible(1, push, grid)
    val actual = interruptVisible(0, push, grid)
    assertTrue("nessuna uscita di riferimento", expected[1].compact > 0f)
    expected.zip(actual).forEachIndexed { index, (ref, row) ->
      assertEquals("uscita al passo $index", ref.compact, row.compact, .001f)
      assertEquals("riappare il titolo grande al passo $index", 0f, row.large, 0f)
    }
  }

  @Test fun interrompeConAltraScheda() = compareExit(push = false)
  @Test fun interrompeConDettaglio() = compareExit(push = true)
  @Test fun interrompeConGriglia() = compareExit(push = false, grid = true)

  @Test fun arrivoInterrottoDaPush() {
    enter(Scene("interruzione", 480))
    repeat(6) { tick() }
    val arriving = target.morph
    assertFalse(arriving.isMeasured)
    assertEquals(1f, target.collapseProgress, 0f)
    stack = listOf("Home", "Dettaglio")
    repeat(4) { tick() }
    assertEquals(FluidPageMove.Push, pages.kind)
    assertSame(arriving, target.morph)
    assertFalse(arriving.isMeasured)
    // La distanza rimane disponibile per l'uscita, senza misurare la scheda coperta.
    assertEquals(1f, frame("copertura", 0).progress, 0f)
    repeat(60) { tick() }
    assertTrue(pages.upper == "Dettaglio" && !pages.isMoving)
    assertEquals(0f, target.collapseProgress, 0f)
    stack = listOf("Home")
    repeat(4) { tick() }
    assertEquals(0f, frame("ritornoDaCoperta", 0).progress, 0f)
    repeat(60) { tick() }
    assertTrue(target.morph.isMeasured && target.collapseProgress == 1f)
  }

  @Test fun copertaEBack() {
    startAt(Scene("coperta", 480), listOf("Home", "Dettaglio"))
    val drag = checkNotNull(pages.beginDrag(1))
    pages.dragTo(drag, pages.width * .65f)
    repeat(6) { tick() }
    assertEquals(FluidPageMove.Back, pages.kind)
    assertTrue(!target.morph.isMeasured && target.collapseProgress == 0f)
    pages.release(drag, 0f, decided = false)
    repeat(60) { tick() }
    assertTrue(!pages.isMoving && pages.upper == "Dettaglio")
    stack = listOf("Home")
    repeat(4) { tick() }
    assertTrue(!target.morph.isMeasured && target.collapseProgress == 0f)
    repeat(60) { tick() }
    assertTrue(target.morph.isMeasured && target.collapseProgress == 1f)
    assertEquals(1f, frame("pop", 0).compact, 0f)
  }

  /** R40-B1 · D1 · Home non è mai stata ferma davanti: riaprire Dettaglio prima della posa del Pop non deve far saltare il titolo. */
  @Test fun riapreIlDettaglioPrimaDellaPosa() {
    enter(Scene("riapertura", 480))
    repeat(6) { tick() }
    assertFalse(target.morph.isMeasured)
    assertEquals(1f, target.collapseProgress, 0f)
    stack = listOf("Home", "Dettaglio")
    repeat(60) { tick() }
    assertTrue(pages.upper == "Dettaglio" && !pages.isMoving)
    assertFalse(target.morph.isMeasured)
    stack = listOf("Home")
    var ticks = 0
    while (ticks < 15) {
      tick()
      ticks++
      if (pages.kind != FluidPageMove.Pop) break
    }
    assertTrue(
      "ritorno non in corso dopo $ticks tick: kind=${pages.kind} measured=${target.morph.isMeasured}",
      pages.kind == FluidPageMove.Pop && !target.morph.isMeasured,
    )
    val before = frame("primaRiapertura", 0).compact
    assertEquals(0f, before, 0f)
    stack = listOf("Home", "Dettaglio")
    repeat(4) { i ->
      tick()
      val row = frame("riapertura", i)
      assertEquals(FluidPageMove.Push, pages.kind)
      assertTrue(
        "salto alla riapertura al passo $i: compact=${row.compact} before=$before",
        row.compact <= before + .001f,
      )
    }
  }

  /** R40-B1 · D3 · Un gesto indietro avviato durante l'arrivo peer non deve spegnere il titolo in un fotogramma. */
  @Test fun ilGestoIndietroNonSpegneIlTitolo() {
    fun backMidArrival(index: Int): List<Frame> {
      val label = "backArrivo-$index"
      val scene = Scene(label, if (index == 0) 480 else 0, index = index)
      startAt(scene, listOf("Dettaglio", "Libreria"))
      stack = listOf("Dettaglio", "Home")
      tick()
      check(pages.kind == FluidPageMove.Peer)
      repeat(3) { tick() }
      var shown = frame(label, 0)
      var ticks = 0
      while (shown.compact < .48f && pages.isMoving && ticks < 24) {
        tick()
        shown = frame(label, ++ticks)
      }
      assertTrue("interruzione fuori fase $label", shown.moving && !shown.measured && shown.compact > .4f)
      val drag = checkNotNull(pages.beginDrag(1))
      pages.dragTo(drag, pages.width * .2f)
      val rows = List(6) { i -> tick(); frame(label, ticks + i + 1) }
      assertEquals(FluidPageMove.Back, pages.kind)
      pages.release(drag, 0f, decided = false)
      repeat(60) { tick(draw = false) }
      return rows
    }
    val expected = backMidArrival(1)
    val actual = backMidArrival(0)
    assertTrue("partenza sotto soglia: ${expected.first().compact}", expected.first().compact > .4f)
    expected.zip(actual).forEachIndexed { i, (ref, row) ->
      assertEquals("gesto indietro al passo $i", ref.compact, row.compact, .001f)
      assertEquals("riappare il titolo grande al passo $i", 0f, row.large, 0f)
    }
  }

  @Test fun costo() {
    for ((i, y) in listOf(0 to 0, 0 to 128, 0 to 480, 1 to 0)) {
      val rows = travel(Scene("costo$i-$y", y, index = i, count = true))
      repeat(30) { tick(draw = false) }
      fun counters() = listOf(conversions, positions, barPasses, pagePasses, draws, accountDraws)
      val before = counters()
      repeat(45) { tick(draw = false) }
      val after = counters()
      println("AG9 COST index=$i offset=$y prima=$before dopo=$after")
      assertEquals(before, after)
      assertTrue(rows.last().measured)
      val motion = rows.filter { it.moving }
      assertTrue("conversioni ripetute", motion.last().calls <= 2)
      assertTrue(motion.drop(3).all {
        it.calls == motion.last().calls && it.bar == motion.last().bar &&
          it.page == motion.last().page && it.draws == motion.last().draws && it.control == motion.last().control
      })
    }
  }
}

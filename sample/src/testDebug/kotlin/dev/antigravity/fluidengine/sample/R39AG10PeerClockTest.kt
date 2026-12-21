@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.RenderNode
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.node.LayoutNode
import androidx.compose.ui.node.NodeCoordinator
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextLayoutResult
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
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** AG10 · Un solo vsync dopo il vuoto, anche quando il tempo saltato supera l'intero viaggio. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-420dpi", application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39AG10PeerClockTest {
  private val navy = Color(0xff192640)
  private val display = RenderNode("titoli")
  private val warm = FluidGlassDiagnostics.warmUpEnabled
  private var shaders: CV05GroupShaders? = null
  private val alphaField = NodeCoordinator::class.java.getDeclaredField("lastLayerAlpha").apply { isAccessible = true }

  private data class Scene(val hz: Int, val gap: Int = 0, val offset: Int = 480, val at: Int = 190,
    val second: Int = 0, val speed: Float = 1f, val type: String = "normale") {
    val step get() = 1_000_000_000L / hz
    val id get() = "$type-$hz-$offset-$gap-$at-$second-$speed"
  }

  private val clock = BroadcastFrameClock()
  private val scale = object : MotionDurationScale {
    var factor by mutableFloatStateOf(1f)
    override val scaleFactor get() = factor
  }
  private val scope = CoroutineScope(Dispatchers.Main.immediate + clock + scale)
  private val recomposer = Recomposer(scope.coroutineContext)
  private val controller = Robolectric.buildActivity(ComponentActivity::class.java)
  private val main = shadowOf(Looper.getMainLooper())
  private var now = 1_000_000_000L
  private var current by mutableStateOf<Scene?>(null)
  private var stack by mutableStateOf(listOf("Libreria"))
  private var motion = -1f
  private var reduced by mutableStateOf(false)
  private lateinit var pages: FluidPageHostState
  private lateinit var window: View
  private lateinit var root: ViewRootForTest
  private var bars = 0
  private var settled = 0
  private var button = ""
  private var tapped = ""
  private var scrollLabel = ""
  private val oldPlane = FluidPageBarLegacyRow.onPlane

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidGlassDiagnostics.warmUpEnabled = false
    shaders = CV05GroupShaders()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.readerForTesting = { navy }

    FluidPageBarBackdropTrace.onShade = { bars++ }
    scope.launch { recomposer.runRecomposeAndApplyChanges() }
    val activity = controller.setup().get()
    activity.enableEdgeToEdge()
    val content = ComposeView(activity)
    content.setParentCompositionContext(recomposer)
    content.setContent {
      current?.let { scene ->
        key(scene) {
          FluidMotionPolicyProvider {
            FluidTheme(EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false, reducedMotion = reduced)) {
              pages = rememberFluidPageHostState()
              val actual = LocalFluidMotionPolicy.current.durationScale
              val label = LocalFluidLabels.current.scrollToTop
              SideEffect { motion = actual; scrollLabel = label }
              CompositionLocalProvider(
                LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                LocalFluidGlassModel provides if (scene.type == "vetroClassic") FluidGlassModel.Classic else FluidGlassModel.Liquid,
                LocalFluidGlassQuality provides rememberFluidGlassQuality { 1f },
              ) {
                FluidPageHost(stack = stack, state = pages, onBack = {}, pageColor = Color.Transparent,
                  onSettled = { settled++ }, peer = { a, b ->
                    if (a == b || a == "Dettaglio" || b == "Dettaglio") 0 else if (b == "Libreria") 1 else -1
                  },
                ) { Page(it, scene) }
              }
            }
          }
        }
      }
    }
    activity.setContentView(content)
    window = activity.window.decorView
    fun find(view: View): ViewRootForTest? = (view as? ViewRootForTest)
      ?: (view as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { find(group.getChildAt(it)) } }
    root = checkNotNull(find(window))
  }

  @After fun stop() {
    controller.close()
    recomposer.cancel()
    scope.cancel()
    main.idle()
    FluidPageBarLegacyRow.onPlane = oldPlane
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
    if (!home && scene.type == "ricerca") {
      Box(Modifier.fillMaxSize().onPlaced { pages.pagePlaced(name) }) {
        FluidScreen(title = name, toolbar = {
          search(FluidSearchSpec("", {}, FluidSearchPlacement.TopBar, FluidSearchBehavior.AlwaysVisible, "Trova libri"))
        }) { item { Spacer(Modifier.height(1200.dp)) } }
      }
      return
    }
    val legacy = scene.type == "classica" || (!home && scene.type.startsWith("mista"))

    val list = rememberLazyListState(0, if (home || scene.type == "entrambe") scene.offset else 0)
    val collapse = rememberFluidTitleCollapse(name, list, 12.dp, 124.dp)
    val ground = rememberGlassBackdrop()
    val body = rememberGlassBackdrop()
    val bar = rememberCombinedGlassBackdrop(ground, body)
    CompositionLocalProvider(LocalFluidCanvasBackdrop provides ground) {
      Box(Modifier.fillMaxSize().onPlaced { pages.pagePlaced(name) }.fluidTitleCollapseOrigin(collapse)) {
        Box(Modifier.fillMaxSize().glassBackdropSource(ground).background(navy))
        LazyColumn(Modifier.fillMaxSize().glassBackdropSource(body), state = list,
          contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 124.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp)) {
          item {
            Column {
              FluidCollapsingTitle(name, collapse)
              Spacer(Modifier.height(282.dp))
            }
          }
          items(2) { FluidListGroup(glass = true) { repeat(2) { Spacer(Modifier.fillMaxWidth().height(56.dp)) } } }
          item { Spacer(Modifier.height(730.dp)) }
        }
        FluidCollapsingTopBar(name, collapse, bar, modifier = Modifier.align(Alignment.TopCenter),
          onTapTitle = { tapped = name }, actions = {
            Text("Azione $name", Modifier.clickable { button = name })
          }, toolbar = if (legacy) null else ({
            if (home && scene.type == "selettore") title(menu = { emptyList() }, selectorHint = "Cambia pagina")
            if (home && scene.type == "servizio") title(subtitle = "Servizio")
            if (!home) {
              button(id = "nuovo", icon = Icons.Filled.Add, label = "Crea", onClick = {})
              action(id = "lista", icon = Icons.AutoMirrored.Filled.List, label = "Elenco", onClick = {}, menu = { emptyList() })
            }
            item(id = "account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing,
              onClick = { button = name }) {
              Box(Modifier.size(32.dp).testTag("Profilo").background(Color.Blue, CircleShape))
            }
          }))
      }
    }
  }

  private fun tick(step: Long, draw: Boolean = true) {
    now += step
    Snapshot.sendApplyNotifications()
    main.idleFor(Duration.ofNanos(step))
    Snapshot.sendApplyNotifications()
    main.idle()
    clock.sendFrame(now)
    Snapshot.sendApplyNotifications()
    if (draw) {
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

  private fun nodes() = root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false, skipDeactivatedNodes = true)
  private fun SemanticsNode.text(value: String) =
    config.getOrNull(SemanticsProperties.Text)?.any { it.text == value } == true

  private data class Frame(val t: Double, val alpha: Float, val big: Float, val color: Float?, val kind: FluidPageMove,
    val progress: Float, val activity: Boolean, val compositions: Int, val settles: Int,
    val selector: Boolean, val field: Float?, val previous: Float?, val service: Float?)

  private fun read(label: String, origin: Long, name: String = "Home"): Frame {
    val all = nodes()
    val texts = all.filter { it.text(name) }
    val small = texts.singleOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == FluidDockedTitleTag }
    val large = texts.singleOrNull { it !== small }
    val layouts = mutableListOf<TextLayoutResult>()
    small?.config?.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
    val green = layouts.singleOrNull()?.layoutInput?.style?.color?.green
    val account = all.filter { it.config.getOrNull(SemanticsProperties.TestTag) == "Profilo" }
    val actions = all.filter { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Account") == true }
    val search = all.filter { it.text("Trova libri") }
    val legacy = all.filter { it.text("Azione Libreria") }
    val titleClick = small?.config?.contains(SemanticsActions.OnClick) == true
    val enabled = actions.count { SemanticsActions.OnClick in it.config && SemanticsProperties.Disabled !in it.config }
    val previousTitle = all.singleOrNull { it.text("Libreria") &&
      it.config.getOrNull(SemanticsProperties.TestTag) == FluidDockedTitleTag }
    val row = Frame((now - origin) / 1e6, opacity(small), opacity(large), green, pages.kind, pages.progress,
      clock.hasAwaiters, bars, settled, titleClick, search.maxOfOrNull { opacity(it) },
      legacy.maxOfOrNull { opacity(it) }, all.firstOrNull { it.text("Servizio") }?.let { opacity(it) })
    println("AG10 $label t=${row.t} kind=${row.kind} progress=${row.progress} small=${row.alpha} " +
      "large=${row.big} green=$green pending=${row.activity} comp=$bars settled=$settled page=${pages.interactionPage} motion=$motion")
    println("AG10 CONTROLLI $label t=${row.t} account=${account.maxOfOrNull { opacity(it) }} attivi=$enabled " +
      "campo=${row.field} legacy=${row.previous} " +
      "selettore=$titleClick servizio=${row.service} prima=${opacity(previousTitle)}")
    assertTrue(texts.size <= 2 && !(row.alpha > 0f && row.big > 0f))
    return row
  }

  private fun show(scene: Scene) {
    FluidPageBarLegacyRow.onPlane = scene.type != "mistaRiga"
    reduced = scene.type == "ridotto"
    scale.factor = scene.speed
    stack = listOf("Libreria")
    current = scene
    repeat(14) { tick(scene.step) }
    check(!pages.isMoving && pages.upper == "Libreria")
    bars = 0
    settled = 0
  }

  private fun run(scene: Scene): List<Frame> {
    show(scene)
    stack = listOf("Home")
    val origin = now
    val rows = mutableListOf<Frame>()
    val gapAt = (scene.at * 1_000_000L / scene.step).toInt()
    repeat(maxOf(scene.hz * 4 / 5, gapAt + 5) + 6) { i ->
      val delta = when (i) {
        gapAt -> scene.gap
        gapAt + 3 -> scene.second
        else -> 0
      }
      tick(if (delta == 0) scene.step else delta * 1_000_000L)
      rows += read(scene.id, origin)
    }
    val pose = rows.first { it.kind == FluidPageMove.None && it.t > scene.step * 3 / 1e6 }
    val jump = rows.zipWithNext().maxOf { (a, b) -> abs(b.alpha - a.alpha) }
    val steps = rows.count { it.alpha in .1f.. .9f }
    println("AG10 SUMMARY ${scene.id} jump=$jump levels=$steps pose=${pose.t} alpha=${pose.alpha} " +
      "full=${rows.firstOrNull { it.alpha == 1f }?.t} last=${rows.last().alpha} pending=${rows.last().activity} comp=$bars settled=$settled")
    assertTrue(!pages.isMoving && pages.upper == "Home")
    assertEquals(1, settled)
    return rows
  }

  @Test fun rallentamento() {
    val jumps = mutableListOf<Float>()
    for (stall in listOf(0, 127, 286)) {
      val rows = run(Scene(120, stall))
      jumps += rows.zipWithNext().maxOf { (a, b) -> abs(b.alpha - a.alpha) }
      assertEquals(1f, rows.last().alpha, 0f)
    }
    assertTrue("salti $jumps", jumps.all { it < .45f })
  }

  @Test fun controlli() {
    val errors = mutableListOf<String>()
    for (type in listOf("vetroClassic", "classica", "mista", "mistaRiga", "ricerca", "selettore", "servizio")) {
      val rows = run(Scene(60, gap = 127, at = 107, type = type))
      assertEquals(1f, rows.last().alpha, 0f)
      // Il primo disegno dopo il vuoto. Il selettore è già un bersaglio, il campo deve
      // aver ceduto il posto e la riga mista deve aver iniziato a ritirarsi.
      val first = rows.first { it.t > 200 }
      val ok = when (type) {
        "mistaRiga" -> first.previous != null && first.previous < 1f
        "ricerca" -> first.field != null && first.field < .5f && rows.last().field == null
        "selettore" -> first.selector && first.alpha > 0f
        "servizio" -> first.service != null && first.service > 0f
        "mista" -> first.alpha > 0f
        else -> true
      }
      if (!ok) errors += type
    }
    assertTrue("comandi in ritardo $errors", errors.isEmpty())
  }

  @Test fun offset() {
    val errors = mutableListOf<String>()
    for (y in listOf(320, 365, 423, 480, 1080)) {
      for (gap in listOf(127, 286)) {
        val scene = Scene(120, gap, offset = y, type = "offset")
        val rows = run(scene)
        if (rows.count { it.alpha in .1f.. .9f } < 8) errors += scene.id
      }
    }
    assertTrue("livelli insufficienti $errors", errors.isEmpty())
  }

  @Test fun frequenzeEScale() {
    val missing = mutableListOf<String>()
    for (hz in listOf(30, 60, 120)) {
      for (speed in listOf(.5f, 1f, 2f)) {
        val regular = run(Scene(hz, speed = speed, type = "scala"))
        assertEquals(1f, regular.last().alpha, 0f)
        val slow = run(Scene(hz, 286, type = "scala", speed = speed, at = (190 * speed).toInt()))
        assertEquals(1f, slow.last().alpha, 0f)
        if (speed >= 1f && slow.count { it.alpha in .1f.. .9f } < 3) missing += "$hz Hz, scala $speed"
      }
    }
    assertTrue("troppi pochi passi intermedi $missing", missing.isEmpty())
  }

  @Test fun estremi() {
    val late = mutableListOf<Int>()
    for (at in listOf(50, 126, 190, 295, 340, 430)) {
      val rows = run(Scene(120, 286, at = at, type = "singolo"))
      if (rows.zipWithNext().any { (a, b) -> b.alpha - a.alpha > .55f }) late += at
      val twice = run(Scene(120, 127, at = at, second = 286, type = "doppio"))
      if (twice.zipWithNext().any { (a, b) -> b.alpha - a.alpha > .55f }) late += at
      assertEquals(1f, twice.last().alpha, 0f)
    }
    for (scene in listOf(Scene(60, 286, speed = 0f), Scene(60, 286, type = "ridotto"))) {
      val rows = run(scene)
      assertEquals(1f, rows.last().alpha, 0f)
    }
    assertTrue("salto dopo stallo a $late", late.isEmpty())
  }

  private fun idle(scene: Scene, expected: String = "Home") {
    repeat(scene.hz) { tick(scene.step) }
    val start = now
    val before = read("riposo-${scene.id}", start, expected)
    repeat(scene.hz / 2) { tick(scene.step, draw = false) }
    val after = read("riposo-${scene.id}", start, expected)
    assertTrue(pages.upper == expected && !pages.isMoving)
    assertEquals(1f, after.alpha, 0f)
    assertEquals(before.compositions, after.compositions)
    assertEquals(before.settles, after.settles)
    assertFalse("clock ancora attivo in ${scene.id}", after.activity)
  }

  @Test fun entrambeAgganciate() {
    for (gap in listOf(0, 127, 286)) {
      val rows = run(Scene(120, gap, at = 107, type = "entrambe"))
      assertTrue(rows.last().alpha == 1f && rows.last().big == 0f)
      assertTrue(rows.dropWhile { it.kind != FluidPageMove.None }.all { it.alpha > 0f })
    }
  }

  @Test fun rinunciaERientro() {
    for (reverse in listOf(1, 4, 12)) {
      val scene = Scene(120, type = "rinuncia$reverse")
      show(scene)
      stack = listOf("Home")
      val start = now
      repeat(21) { tick(scene.step) }
      tick(286_000_000L)
      val held = read(scene.id, start)
      assertEquals(FluidPageMove.None, held.kind)
      assertTrue(held.alpha > 0f)
      val pin = nodes().single { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Account") == true &&
          SemanticsActions.OnClick in node.config
      }
      assertTrue(opacity(pin) > 0f)
      button = ""
      pin.config[SemanticsActions.OnClick].action!!.invoke()
      assertEquals("Home", button)
      val center = nodes().single { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(scrollLabel) == true &&
          SemanticsActions.OnClick in node.config
      }
      tapped = ""
      center.config[SemanticsActions.OnClick].action!!.invoke()
      assertEquals("Home", tapped)
      stack = listOf("Libreria")
      repeat(reverse) { tick(scene.step); read(scene.id, start) }
      stack = listOf("Home")
      repeat(50) { tick(scene.step); read(scene.id, start) }
      idle(scene)
    }
  }

  @Test fun uscitaDelTitoloA200Ms() {
    // Alla stessa opacità, invertire la scheda o aprire il dettaglio deve lasciar
    // finire la dissolvenza in uscita, anche se la prima voce è ancora a indice zero.
    fun curve(offset: Int, push: Boolean): List<Float> {
      val scene = Scene(120, offset = offset, type = "uscita-$push")
      show(scene)
      stack = listOf("Home")
      val start = now
      repeat(24) { tick(scene.step) }
      val last = read(scene.id, start)
      assertTrue("titolo non ancora visibile", last.kind == FluidPageMove.Peer && last.alpha > .25f)
      stack = if (push) listOf("Home", "Dettaglio") else listOf("Libreria")
      val tail = List(15) { tick(scene.step); read(scene.id, start).alpha }
      // Attesa per isolare la prova successiva. Le opacità sono già fissate ai primi 15 passi.
      repeat(scene.hz) { tick(scene.step, draw = false) }
      assertTrue("posa finale: ${pages.kind} ${pages.upper}", !pages.isMoving &&
        pages.upper == (if (push) "Dettaglio" else "Libreria"))
      return listOf(last.alpha) + tail
    }
    for (push in listOf(false, true)) {
      val expected = curve(1080, push)
      val tested = curve(480, push)
      assertTrue(expected[1] > .25f)
      expected.zip(tested).forEachIndexed { i, (a, b) ->
        assertEquals("opacità a 120 Hz, dettaglio=$push, passo=$i", a, b, .001f)
      }
    }
  }

  @Test fun cambiaInMovimento() {
    val scene = Scene(60, type = "interrotto")
    show(scene)
    stack = listOf("Home")
    val start = now
    repeat(8) { tick(scene.step) }
    tick(127_000_000L)
    check(pages.kind == FluidPageMove.Peer)
    stack = listOf("Home", "Dettaglio")
    repeat(4) { tick(scene.step) }
    assertEquals(FluidPageMove.Push, pages.kind)
    stack = listOf("Home")
    repeat(4) { tick(scene.step) }
    assertEquals(FluidPageMove.Pop, pages.kind)
    stack = listOf("Libreria")
    repeat(4) { tick(scene.step) }
    assertEquals(FluidPageMove.Peer, pages.kind)
    stack = listOf("Home")
    repeat(6) { tick(scene.step) }
    tick(286_000_000L)
    read(scene.id, start)
    idle(scene)
    stack = listOf("Home", "Dettaglio")
    repeat(60) { tick(scene.step) }
    val drag = checkNotNull(pages.beginDrag(1))
    pages.dragTo(drag, pages.width * .6f)
    repeat(5) { tick(scene.step) }
    assertEquals(FluidPageMove.Back, pages.kind)
    pages.release(drag, 0f, decided = false)
    repeat(60) { tick(scene.step) }
    assertTrue(!pages.isMoving && pages.upper == "Dettaglio")
    stack = listOf("Home")
    idle(scene)
  }

  @Test fun riduzioneInCorsa() {
    for (system in listOf(true, false)) {
      val scene = Scene(60, type = "riduzione$system")
      show(scene)
      stack = listOf("Home")
      repeat(10) { tick(scene.step) }
      tick(286_000_000L)
      if (system) scale.factor = 0f else reduced = true
      val start = now
      val steps = List(18) { tick(scene.step); read(scene.id, start) }
      idle(scene)
      assertEquals(0f, motion, 0f)
      // Con scala di sistema zero anche la dissolvenza di Compose si posa subito.
      // L'opzione dell'app invece mantiene la dissolvenza senza spostamento di FluidTopBarTitle.
      val fade = TargetBasedAnimation(FluidMotion.crossFade<Float>(), Float.VectorConverter, steps[2].alpha, 1f)
      steps.drop(2).forEachIndexed { index, frame ->
        val expected = if (system) 1f else fade.getValueFromNanos(index * scene.step)
        assertEquals("riduzione sistema=$system al passo $index", expected, frame.alpha, .005f)
      }
    }
  }
}

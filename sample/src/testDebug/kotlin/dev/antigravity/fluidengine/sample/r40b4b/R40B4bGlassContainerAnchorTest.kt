@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.r40b4b

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlin.math.max
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R40-B4b · CV-20 · Una riga di vetri ancorata alla fine, al centro o in basso cresce verso il lato libero, e i vicini che
 * sullo schermo stanno fermi hanno il **vetro** fermo, in ogni fotogramma.
 *
 * Si guarda dove il vetro si disegna davvero (la superficie posata più la lastra, nella radice), non dove lo dice il piano.
 * «sulla pagina» toglie il movimento che la pagina ha per conto suo: è il vetro meno il nodo di un riferimento fermo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class R40B4bGlassContainerAnchorTest {
  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private var pageX by mutableIntStateOf(0)
  private var pageY by mutableIntStateOf(0)
  private var layerX by mutableFloatStateOf(0f)
  private var pageScale by mutableFloatStateOf(1f)
  private var first by mutableStateOf(false)
  private var second by mutableStateOf(false)
  private var last by mutableStateOf(false)
  private var words by mutableStateOf("Ok")
  private var expanded by mutableStateOf(false)
  private var page: androidx.compose.ui.layout.LayoutCoordinates? = null

  @Before
  fun up() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.trackForTesting = true
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After
  fun down() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  private fun step() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun state() = FluidGlassContainerDiagnostics.trackedForTesting.last()

  private fun driver(s: FluidGlassContainerState) = FluidGlassContainerState::class.java.getDeclaredField("driver")
    .apply { isAccessible = true }.get(s) as FluidGlassPlaneDriver

  @Suppress("UNCHECKED_CAST")
  private fun pieces(s: FluidGlassContainerState) = (FluidGlassContainerState::class.java.getDeclaredField("pieces")
    .apply { isAccessible = true }.get(s) as Collection<FluidGlassPiece>).toList()

  private fun piece(s: FluidGlassContainerState, id: Any) = pieces(s).firstOrNull { it.attributes.id?.id == id }

  /** Dove si disegna il vetro di [id] adesso, nelle coordinate della pagina. Null se non ne ha uno. */
  private fun glass(s: FluidGlassContainerState, id: Any): Rect? {
    val box = s.coordinates?.takeIf { it.isAttached } ?: return null
    fun onPage(bounds: Rect, field: Rect, placed: Rect): Rect {
      val local = bounds.translate(placed.topLeft - field.topLeft)
      return Rect(page!!.localPositionOf(box, local.topLeft), page!!.localPositionOf(box, local.bottomRight))
    }
    val driver = driver(s)
    val frame = driver.frame
    val stage = s.stage
    if (stage != null && frame != null) {
      val flying = frame.pieces.firstOrNull { p ->
        listOf(p.flightId.targetKey, p.flightId.sourceKey).any { (it as? FluidGlassPiece)?.attributes?.id?.id == id }
      }
      val field = flying?.let { f -> stage.fields.firstOrNull { f.flightId in it.flights } }
      if (flying != null && field != null) {
        val placed = s.placedSurfaces.entries.first { it.key.toString() == "FluidGlassStageSlotKey(index=${field.index})" }.value
        return onPage(flying.bounds, field.node, placed)
      }
    }
    val key = piece(s, id) ?: return null
    for (field in s.restFields) {
      if (stage != null && field.key !in stage.resting) continue
      val rest = driver.rest ?: return null
      val inside = field.key === key || rest.clusters.any { c -> fluidGlassRestKey(c) == field.key && c.pieces.any { it.key === key } }
      if (!inside) continue
      val bounds = rest.pieces.firstOrNull { it.key === key }?.bounds ?: driver.origin?.pieces?.firstOrNull { it.key === key }?.bounds
      return onPage(bounds ?: continue, field.node, s.placedSurfaces[field.key] ?: field.node)
    }
    return null
  }

  private fun node(s: FluidGlassContainerState, id: Any): Rect {
    val c = piece(s, id)!!.coordinates!!
    return Rect(page!!.localPositionOf(c, Offset.Zero), page!!.localPositionOf(c, Offset(c.size.width.toFloat(), c.size.height.toFloat())))
  }

  private class Trace(val jump: Float, val away: Float, val journeys: Long, val retargets: Long, val path: String)

  /**
   * [frames] fotogrammi, con [move] prima di ognuno e [change] al quinto: il passo più lungo del vetro di [id] sulla pagina
   * (`jump`) e quanto si allontana dal posto che aveva (`away`).
   */
  private fun trace(name: String, id: Any = "b", frames: Int = 50, move: (Int) -> Unit = {}, change: (Int) -> Unit): Trace {
    val s = state()
    val journeys = FluidGlassContainerDiagnostics.totalJourneys
    val retargets = FluidGlassContainerDiagnostics.totalRetargets
    val start = glass(s, id)!!
    var before = start
    var jump = 0f
    var away = 0f
    val path = StringBuilder()
    for (i in 0 until frames) {
      move(i)
      if (i >= 5) change(i - 5)
      step()
      val now = glass(s, id) ?: error("$name: il vetro di $id manca al fotogramma $i")
      jump = max(jump, (now.center - before.center).getDistance())
      away = max(away, (now.center - start.center).getDistance())
      if (i in 4..14) path.append(" %.0f,%.0f".format(now.center.x, now.center.y))
      before = now
    }
    // La prossima traccia comincia da fermi.
    val travelled = FluidGlassContainerDiagnostics.totalJourneys - journeys
    val restarted = FluidGlassContainerDiagnostics.totalRetargets - retargets
    repeat(25) { step() }
    val out = Trace(jump, away, travelled, restarted, path.toString())
    println("CV20 $name | salto=%.1f lontano=%.1f viaggi=%d ripartenze=%d |%s".format(jump, away, out.journeys, out.retargets, path))
    return out
  }

  private fun assertStill(name: String, trace: Trace) {
    assertTrue("$name: il vicino fermo salta di ${trace.jump} px", trace.jump <= 0.6f)
    assertTrue("$name: il vicino fermo si allontana di ${trace.away} px", trace.away <= 0.6f)
    assertEquals("$name: ripartenze", 0L, trace.retargets)
  }

  private fun scene(reduced: Boolean = false, body: @Composable BoxScope.(FluidGlassNamespace, GlassBackdropState) -> Unit) {
    compose.setContent {
      FluidTheme(remember { EngineSettings() }) {
        val backdrop = rememberGlassBackdrop()
        val ns = rememberFluidGlassNamespace()
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f)) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(Color(0xFFE8EEF5)))
            Box(
              Modifier.fillMaxSize().offset { IntOffset(pageX, pageY) }
                .graphicsLayer { translationX = layerX; scaleX = pageScale; scaleY = pageScale }
                .then(PageProbe { page = it }),
            ) { CompositionLocalProvider(LocalGlassBackdrop provides backdrop) { body(ns, backdrop) } }
          }
        }
      }
    }
    repeat(25) { step() }
  }

  @Composable
  private fun Tondo(id: String, ns: FluidGlassNamespace) =
    FluidGlassIconButton({}, Modifier.fluidGlassId(id, ns)) { FluidIcon(FluidIcons.Search, id) }

  @Composable
  private fun Riga(ns: FluidGlassNamespace) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    if (first) FluidGlassButton("Oggi", {}, Modifier.fluidGlassId("oggi", ns))
    if (second) FluidGlassButton("Due", {}, Modifier.fluidGlassId("due", ns))
    Tondo("a", ns)
    Tondo("b", ns)
    if (last) FluidGlassButton("Fine", {}, Modifier.fluidGlassId("fine", ns))
  }

  private fun riga(align: Alignment, reduced: Boolean = false, modifier: Modifier = Modifier) =
    scene(reduced) { ns, _ -> FluidGlassContainer(Modifier.align(align).then(modifier)) { Riga(ns) } }

  // ---- Il vicino fermo ----

  @Test fun `alla fine, uno entra e poi esce all'inizio`() {
    riga(Alignment.CenterEnd)
    assertStill("entra", trace("fine, entra") { first = true })
    assertStill("esce", trace("fine, esce") { first = false })
  }

  @Test fun `alla fine, due insieme e un cambio a meta' del viaggio`() {
    riga(Alignment.CenterEnd)
    assertStill("due", trace("fine, due insieme") { first = true; second = true })
    val s = state()
    val start = glass(s, "b")!!
    val oggi = ArrayList<Float>()
    for (i in 0 until 60) {
      if (i % 7 == 0 && i < 45) second = !second
      val before = glass(s, "oggi")
      step()
      assertEquals("a meta', fotogramma $i", start.center.x, glass(s, "b")!!.center.x, 0.6f)
      // Anche chi e' in volo continua da dov'e': nessuno scatto nel fotogramma della ripartenza.
      val now = glass(s, "oggi")
      if (before != null && now != null) oggi += abs(now.right - before.right)
    }
    println("CV20 a meta' | passi di oggi=${oggi.map { it.toInt() }}")
    assertTrue("oggi scatta di ${oggi.max()} px", oggi.max() <= 40f)
  }

  @Test fun `in basso, una colonna cresce verso l'alto`() {
    scene { ns, _ ->
      FluidGlassContainer(Modifier.align(Alignment.BottomCenter)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
          if (first) Tondo("oggi", ns)
          Tondo("a", ns)
          Tondo("b", ns)
        }
      }
    }
    assertStill("in basso", trace("in basso, entra sopra") { first = true })
    assertStill("in basso", trace("in basso, esce sopra") { first = false })
  }

  @Test fun `una riga con un peso accanto, e un genitore che fascia`() {
    scene { ns, _ ->
      Row(Modifier.fillMaxWidth()) {
        Spacer(Modifier.weight(1f))
        Box(Modifier.padding(4.dp)) { Box { FluidGlassContainer { Riga(ns) } } }
      }
    }
    assertStill("peso e fasce", trace("peso e fasce") { first = true })
  }

  @Test fun `un vicino che cambia larghezza sul posto`() {
    scene { ns, _ ->
      FluidGlassContainer(Modifier.align(Alignment.CenterEnd)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FluidGlassButton(words, {}, Modifier.fluidGlassId("testo", ns))
          Tondo("b", ns)
        }
      }
    }
    assertStill("testo", trace("il vicino si allarga") { words = "Seleziona tutto" })
  }

  @Test fun `al centro e all'inizio il vicino viaggia piano, senza scatto`() {
    riga(Alignment.Center)
    val entra = trace("centro, entra") { first = true }
    assertTrue("al centro salta di ${entra.jump}", entra.jump <= 14f)
    assertEquals(0L, entra.retargets)
    val esce = trace("centro, esce") { first = false }
    assertTrue("al centro salta di ${esce.jump}", esce.jump <= 14f)
  }

  @Test fun `alla fine, chi entra in fondo sposta i vicini col viaggio e non di colpo`() {
    riga(Alignment.CenterEnd)
    val spinge = trace("fine, entra in fondo") { last = true }
    assertTrue("i vicini saltano di ${spinge.jump}", spinge.jump <= 30f)
    assertEquals("alla fine il vetro sta sul suo nodo", node(state(), "b").center.x, glass(state(), "b")!!.center.x, 0.6f)
  }

  // ---- La pagina che si muove non è un'ancora ----

  @Test fun `la pagina che si e' mossa prima, o si muove adesso, non conta`() {
    pageX = 800
    layerX = -300f
    riga(Alignment.CenterStart)
    for (i in 1..20) { pageX = 800 - 40 * i; layerX = -300f + 15f * i; step() }
    repeat(40) { step() }
    // All'inizio chi entra in fondo non sposta nessuno.
    val ferma = trace("inizio, pagina entrata") { last = true }
    assertTrue("il vicino salta di ${ferma.jump} dopo che la pagina e' entrata", ferma.jump <= 3f)
    val muove = trace("inizio, pagina in moto", move = { pageX = -40 * minOf(it, 12); layerX = 9f * it }) { last = false }
    assertTrue("il vicino salta di ${muove.jump} mentre la pagina si muove", muove.jump <= 3f)
  }

  @Test fun `alla fine su una pagina che si muove`() {
    pageX = -800
    riga(Alignment.CenterEnd)
    for (i in 1..20) { pageX = -800 + 40 * i; step() }
    repeat(40) { step() }
    assertStill("dopo la pagina", trace("fine, pagina entrata") { first = true })
    assertStill("verso destra", trace("fine, pagina +40", move = { pageX = 40 * minOf(it, 12) }) { second = true })
    assertStill("verso sinistra", trace("fine, pagina -40", move = { pageX = 480 - 40 * minOf(it, 12); layerX = -7f * it }) { second = false })
  }

  @Test fun `una lista scorsa prima e durante`() {
    val list = LazyListState()
    scene { ns, _ ->
      LazyColumn(state = list) {
        items(6) { Box(Modifier.fillMaxWidth().padding(20.dp)) { Text("riga $it") } }
        item { Box(Modifier.fillMaxWidth()) { FluidGlassContainer(Modifier.align(Alignment.CenterEnd)) { Riga(ns) } } }
        items(30) { Box(Modifier.fillMaxWidth().padding(20.dp)) { Text("riga $it") } }
      }
    }
    repeat(10) { list.dispatchRawDelta(20f); step() }
    val s = state()
    val right = glass(s, "b")!!.right
    first = true
    for (i in 0 until 40) {
      if (i < 12) list.dispatchRawDelta(8f)
      step()
      val now = glass(s, "b")!!
      assertEquals("fotogramma $i", right, now.right, 0.6f)
      assertEquals("il vetro scorre col suo nodo, fotogramma $i", node(s, "b").center.y, now.center.y, 0.6f)
    }
  }

  @Test fun `la pagina in scala o specchiata`() {
    pageScale = 0.5f
    riga(Alignment.CenterEnd)
    assertStill("scala 0,5", trace("fine, scala 0,5") { first = true })
    pageScale = -1f
    repeat(5) { step() }
    assertStill("specchiata", trace("fine, specchiata") { first = false })
  }

  // ---- Chi sposta il contenitore coi pezzi fermi dentro ----

  @Test fun `una misura animata dall'app porta il vetro col suo contenuto`() {
    // Con l'allineamento della riga Compose tiene fermo il contenuto, e il vetro con lui.
    riga(Alignment.CenterEnd, modifier = Modifier.animateContentSize(alignment = Alignment.CenterEnd))
    assertStill("animateContentSize alla fine", trace("fine, animateContentSize(CenterEnd)") { first = true })
  }

  @Test fun `con animateContentSize di serie il vetro non scatta e arriva sul contenuto`() {
    riga(Alignment.CenterEnd, modifier = Modifier.animateContentSize())
    val t = trace("fine, animateContentSize", frames = 90) { first = true }
    assertTrue("salta di ${t.jump}", t.jump <= 3f)
    assertEquals(node(state(), "b").center.x, glass(state(), "b")!!.center.x, 0.6f)
  }

  /** La ricerca e la capsula prendono la larghezza dal volo del loro vetro: il loro viaggio è uno e finisce. */
  private fun volo(name: String, edge: (Rect) -> Float, change: () -> Unit): Rect {
    val s = state()
    val retargets = FluidGlassContainerDiagnostics.totalRetargets
    val arrivals = FluidGlassContainerDiagnostics.totalArrivals
    fun now(): Rect {
      val key = pieces(s).first()
      val flying = driver(s).frame?.pieces?.firstOrNull { it.flightId.targetKey === key }?.bounds
      val local = flying ?: driver(s).rest!!.pieces.first { it.key === key }.bounds
      val field = s.stage?.fields?.firstOrNull()?.let { f ->
        f.node to s.placedSurfaces.entries.first { it.key.toString() == "FluidGlassStageSlotKey(index=${f.index})" }.value
      } ?: s.restFields.first().let { f -> f.node to (s.placedSurfaces[f.key] ?: f.node) }
      val moved = local.translate(field.second.topLeft - field.first.topLeft)
      return Rect(page!!.localPositionOf(s.coordinates!!, moved.topLeft), page!!.localPositionOf(s.coordinates!!, moved.bottomRight))
    }
    val start = edge(now())
    change()
    var worst = 0f
    var ended = -1
    for (i in 0 until 120) {
      step()
      worst = max(worst, abs(edge(now()) - start))
      if (driver(s).journey != null) ended = i
    }
    println("CV20 $name | bordo fermo entro=%.1f ultimo=%d ripartenze=%d arrivo=%s".format(worst, ended,
      FluidGlassContainerDiagnostics.totalRetargets - retargets, now()))
    assertEquals("$name: ripartenze", 0L, FluidGlassContainerDiagnostics.totalRetargets - retargets)
    assertEquals("$name: arrivi", 1L, FluidGlassContainerDiagnostics.totalArrivals - arrivals)
    assertTrue("$name: il bordo ancorato si muove di $worst px", worst <= 24f)
    return now()
  }

  @Test fun `la ricerca espandibile a destra si apre e si chiude in un viaggio solo`() {
    scene { _, backdrop ->
      Box(Modifier.fillMaxWidth().padding(16.dp).align(Alignment.TopCenter)) {
        FluidSearchField(query = "", onQueryChange = {}, modifier = Modifier.align(Alignment.CenterEnd), backdrop = backdrop,
          expanded = expanded, onExpandedChange = { expanded = it })
      }
    }
    assertEquals("aperta e' larga quanto la riga", 736f, volo("ricerca, apre", Rect::right) { expanded = true }.width, 1f)
    assertEquals("chiusa e' un tondo", 92f, volo("ricerca, chiude", Rect::right) { expanded = false }.width, 1f)
  }

  @Test fun `la ricerca a destra ripensata a meta' tiene il bordo`() {
    scene { _, backdrop ->
      Box(Modifier.fillMaxWidth().padding(16.dp).align(Alignment.TopCenter)) {
        FluidSearchField(query = "", onQueryChange = {}, modifier = Modifier.align(Alignment.CenterEnd), backdrop = backdrop,
          expanded = expanded, onExpandedChange = { expanded = it })
      }
    }
    val s = state()
    expanded = true
    repeat(8) { step() }
    expanded = false
    var worst = 0f
    for (i in 0 until 60) {
      step()
      val flight = driver(s).frame?.pieces?.firstOrNull() ?: continue
      val f = s.stage!!.fields.first()
      val placed = s.placedSurfaces.entries.first { it.key.toString() == "FluidGlassStageSlotKey(index=${f.index})" }.value
      val right = page!!.localPositionOf(s.coordinates!!, flight.bounds.translate(placed.topLeft - f.node.topLeft).bottomRight).x
      worst = max(worst, abs(right - 768f))
    }
    println("CV20 ricerca ripensata | bordo destro entro=$worst")
    assertTrue("il bordo destro si muove di $worst px", worst <= 24f)
  }

  @Test fun `la capsula al centro e a destra viaggia una volta sola`() {
    scene { _, backdrop ->
      Capsula(Modifier.align(Alignment.BottomCenter), backdrop)
    }
    volo("capsula al centro, cresce", { it.center.x }) { first = true }
    volo("capsula al centro, si stringe", { it.center.x }) { first = false }
  }

  @Test fun `la capsula a destra viaggia una volta sola`() {
    scene { _, backdrop -> Capsula(Modifier.align(Alignment.BottomEnd), backdrop) }
    volo("capsula a destra, cresce", Rect::right) { first = true }
    volo("capsula a destra, si stringe", Rect::right) { first = false }
  }

  @Composable
  private fun Capsula(modifier: Modifier, backdrop: GlassBackdropState) = FluidFloatingCapsule(modifier, backdrop) {
    FluidCapsuleAction(FluidIcons.Search, "1", {})
    FluidCapsuleAction(FluidIcons.Edit, "2", {})
    if (first) {
      FluidCapsuleAction(FluidIcons.Search, "3", {})
      FluidCapsuleAction(FluidIcons.Edit, "4", {})
    }
  }

  // ---- Ciò che il contenitore dice di sé resta nelle sue coordinate ----

  @Test fun `sonda, registro, contenuti e volo seguono il contenitore che si e' spostato`() {
    riga(Alignment.CenterEnd)
    val s = state()
    val b = piece(s, "b")!!
    fun local(id: String) = s.coordinates!!.localBoundingBoxOf(piece(s, id)!!.coordinates!!, clipBounds = false)
    first = true
    repeat(3) { step() }
    assertNotNull("in viaggio", s.stage)
    // Il vicino fermo non e' «uno che si sposta»: niente sfocatura del movimento sulla sua icona.
    assertFalse("l'icona ferma non si sfoca", b.content.travel.moves)
    val flying = s.flightOf(b.attributes.id!!)
    if (flying != null) assertEquals("il volo letto da fuori", local("b").left, flying.bounds.left, 0.6f)
    assertTrue("l'icona ferma sta sul suo nodo", b.content.flight.value?.offset?.let { it.getDistance() <= 0.6f } ?: true)
    repeat(60) { step() }
    val record = FluidGlassContainerDiagnostics.lastRest.first { it.id == "b" }
    assertEquals("il registro", local("b").left, record.bounds.left, 0.6f)
    assertEquals("il riposo letto da fuori", local("b").left, s.restBoundsOf(b.attributes.id!!)!!.left, 0.6f)
    val probe = s.probeRegion()!!
    assertEquals("la sonda legge sotto i vetri, a sinistra", local("oggi").left, probe.left, 0.6f)
    assertEquals("la sonda legge sotto i vetri, a destra", local("b").right, probe.right, 0.6f)
  }

  @Test fun `chi esce svanisce dov'era sullo schermo`() {
    first = true
    riga(Alignment.CenterEnd)
    val s = state()
    val was = node(s, "oggi")
    first = false
    repeat(4) {
      step()
      val now = glass(s, "oggi") ?: return@repeat
      assertTrue("fotogramma $it: ${now.center} da ${was.center}", now.center.x >= was.center.x - 1f)
      assertTrue("fotogramma $it: ${now.center} da ${was.center}", now.center.x <= was.center.x + 60f)
    }
  }

  @Test fun `col movimento ridotto il vicino non si muove in nessun fotogramma`() {
    riga(Alignment.CenterEnd, reduced = true)
    val entra = trace("movimento ridotto, entra") { first = true }
    assertStill("entra", entra)
    assertEquals("nessun viaggio", 0L, entra.journeys)
    assertStill("esce", trace("movimento ridotto, esce") { first = false })
  }

  @Test fun `cento cicli interrotti non lasciano deriva`() {
    riga(Alignment.CenterEnd)
    val s = state()
    val start = glass(s, "b")!!
    repeat(100) { first = !first; repeat(3) { step() } }
    first = false
    repeat(80) { step() }
    assertEquals(start.left, glass(s, "b")!!.left, 0.01f)
    assertEquals("nessun viaggio resta aperto", null, driver(s).journey)
  }
}

/** Le coordinate del nodo a cui sta, dopo i modificatori alla sua sinistra. */
private data class PageProbe(val onPlaced: (androidx.compose.ui.layout.LayoutCoordinates) -> Unit) :
  androidx.compose.ui.node.ModifierNodeElement<PageProbeNode>() {
  override fun create() = PageProbeNode(onPlaced)
  override fun update(node: PageProbeNode) { node.placed = onPlaced }
}

private class PageProbeNode(var placed: (androidx.compose.ui.layout.LayoutCoordinates) -> Unit) :
  Modifier.Node(), androidx.compose.ui.node.LayoutAwareModifierNode {
  override fun onPlaced(coordinates: androidx.compose.ui.layout.LayoutCoordinates) = placed(coordinates)
}

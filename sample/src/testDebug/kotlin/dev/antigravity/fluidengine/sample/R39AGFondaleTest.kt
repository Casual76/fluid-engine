@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.foundation.memory.FluidMemoryCategory
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassCaptureClock
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassFrameDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.glassFrameMarker
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.page.LocalFluidPageTransition
import dev.antigravity.fluidengine.ui.page.FluidPageHostState
import dev.antigravity.fluidengine.ui.page.rememberFluidPageHostState
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog
import org.robolectric.util.ReflectionHelpers

/** R39-AG · Il bordo destro del fondale fermo non deve restare dentro le due lastre dopo lo Slide. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-420dpi", application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39AGFondaleTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private lateinit var frameLog: Lazy<Boolean>
  private var previousFrameLog: Any? = null
  private val enabled = FluidGlassDiagnostics.enabled
  private val warm = FluidGlassDiagnostics.warmUpEnabled
  private var time = 1000L

  @Before fun start() {
    frameLog = ReflectionHelpers.getStaticField(GlassFrameDiagnostics::class.java, "enabled\$delegate")
    previousFrameLog = ReflectionHelpers.getField(frameLog, "_value")
    ReflectionHelpers.setField(frameLog, "_value", true)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.enabled = true
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidGlassDiagnostics.warmUpEnabled = false
    GlassCaptureClock.clockForTesting = { time }
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    GlassCaptureClock.clockForTesting = null
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.enabled = enabled
    FluidGlassDiagnostics.warmUpEnabled = warm
    ReflectionHelpers.setField(frameLog, "_value", previousFrameLog)
  }

  private var stack by mutableStateOf(listOf(0))
  private lateinit var host: FluidPageHostState
  private lateinit var list: LazyListState
  private val panes = arrayOfNulls<LayoutCoordinates>(2)
  private var model = FluidGlassModel.Liquid
  private var reduced = false
  private var gradient = false
  private var profile = emptyList<Int>()
  private var stripe = false
  private var vertical = false
  private var horizontalParent = false
  private var horizontalList = false
  private var once by mutableStateOf(true)
  private var alternate by mutableStateOf(false)
  private val insideCenters = IntArray(2)
  private var initialScroll = 0
  private var birthCards = false
  private var nestedCard = false
  private val centers = listOf(.68f, 1.46f)
  private var groundShift by mutableFloatStateOf(0f)
  private var paintings = 0
  private var paneShift by mutableFloatStateOf(0f)
  private var tint by mutableStateOf(Color(0xff6694ce))
  private var available by mutableStateOf(true)
  private var itemKey by mutableIntStateOf(0)
  private var name = "ingresso"
  private val captures = mutableListOf<String>()
  private var draws = 0
  private var denials = 0

  /**
   * Lo stesso artwork su un layer largo quanto la finestra, alla radice e nella pagina. Solo la barra usa
   * il composito. Per il controllo solidale il canvas viaggia insieme alla lista, per quello a due fonti
   * il fondale blu scorre sul rosso a un quarto della corsa e la seconda fonte segue la lista.
   */
  private fun scene(shared: Boolean = false, combined: Boolean = false, cards: Boolean = false, parentOnly: Boolean = false) {
    compose.setContent {
      FluidTheme(remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        host = rememberFluidPageHostState()
        val page = rememberGlassBackdrop()
        val ground = rememberGlassBackdrop()
        val art = rememberGraphicsLayer()
        CompositionLocalProvider(
          LocalFluidGlassModel provides model,
          LocalFluidMotionPolicy provides if (reduced) FluidMotionPolicy(0f) else FluidMotionPolicy.Default,
        ) {
          Box(Modifier.fillMaxSize().glassBackdropSource(page)) {
            val other = if (cards) rememberGlassBackdrop() else null
            if (other != null) Box(Modifier.fillMaxSize().glassBackdropSource(other).background(Color.Green))
            val shift = when {
              stripe -> Modifier.graphicsLayer {
                if (vertical) translationY = groundShift * size.width else translationX = groundShift * size.width
              }
              combined && !birthCards -> Modifier.graphicsLayer { translationX = host.travelPx * .25f }
              else -> Modifier
            }
            Box(Modifier.fillMaxSize().background(Color.Red).then(shift)) {
              Box(Modifier.fillMaxSize().then(if (available) Modifier.glassBackdropSource(ground) else Modifier).drawBehind {
                paintings++
                art.record {
                  if (stripe) {
                    drawRect(Color.White)
                    if (vertical) {
                      for (y in centers) drawRect(Color.Black, Offset(0f, size.width * (y - .08f)),
                        Size(size.width, size.width * .16f))
                    } else drawRect(Color.Black, Offset(size.width * .42f, 0f), Size(size.width * .16f, size.height))
                  } else if (!gradient) drawRect(tint) else {
                    drawRect(Brush.horizontalGradient(listOf(Color(0xff275089), Color(0xfff0cc97))))
                    val band = Size(size.width * .12f, size.height)
                    drawRect(Color.Blue, size = band)
                    drawRect(Color.Red, Offset(size.width - band.width, 0f), band)
                  }
                }
                drawLayer(art)
              })
            }
            FluidPageHost(stack = stack, onBack = { stack = stack.dropLast(1) }, state = host,
              pageColor = if (stripe) Color.Transparent else androidx.compose.material3.MaterialTheme.colorScheme.background,
            ) { key ->
              if (key != 1) Box(Modifier.fillMaxSize().background(Color.Red)) else {
                val bodyGlass = rememberGlassBackdrop()
                val bar = rememberCombinedGlassBackdrop(ground, bodyGlass)
                val canvas = when {
                  other != null && alternate -> other
                  shared -> rememberGlassBackdrop()
                  combined -> {
                    val extra = rememberGlassBackdrop()
                    Box(Modifier.fillMaxSize().glassBackdropSource(extra))
                    rememberCombinedGlassBackdrop(ground, extra)
                  }
                  else -> ground
                }
                val parent = if (parentOnly) Modifier.graphicsLayer {
                  if (vertical && !horizontalParent) translationY = paneShift * size.width else translationX = paneShift * size.width
                } else Modifier
                Box(Modifier.fillMaxSize().then(parent)) {
                  if (!stripe) Box(Modifier.fillMaxSize().then(if (shared) Modifier.glassBackdropSource(canvas) else Modifier)
                    .drawBehind { drawLayer(art) })
                  CompositionLocalProvider(
                    LocalFluidCanvasBackdrop provides canvas,
                    LocalFluidPageTransition provides if (parentOnly) null else host,
                  ) {
                    list = rememberLazyListState(initialFirstVisibleItemScrollOffset = initialScroll)
                    if (horizontalList) {
                      LazyRow(Modifier.fillMaxSize().glassBackdropSource(bodyGlass), state = list) {
                        item { Spacer(Modifier.width(64.dp)) }
                        item {
                          Column(Modifier.fillParentMaxWidth()) {
                            Spacer(Modifier.height(130.dp))
                            repeat(2) { i ->
                              FluidListGroup(Modifier.glassFrameMarker("group$i").onGloballyPositioned { panes[i] = it }, glass = true) {
                                Spacer(Modifier.height(100.dp))
                              }
                              Spacer(Modifier.height(20.dp))
                            }
                          }
                        }
                      }
                    } else LazyColumn(Modifier.fillMaxSize().glassBackdropSource(bodyGlass).padding(horizontal = 20.dp), state = list) {
                      item { Spacer(Modifier.height(130.dp)) }
                      items(2) { i ->
                        ReusableContent(itemKey) {
                          val tag = Modifier.glassFrameMarker("group$i").onGloballyPositioned { panes[i] = it }
                          if (birthCards) {
                            val card: @Composable () -> Unit = {
                              if (i == 0) FluidCard(tag, glass = true) { Spacer(Modifier.height(330.dp)) }
                              else FluidCard(tag, glass = true, sampleOnce = true) { Spacer(Modifier.height(88.dp)) }
                            }
                            if (nestedCard) FluidPageHost(
                              modifier = Modifier.fillMaxWidth().height(if (i == 0) 362.dp else 120.dp),
                              stack = listOf(9), onBack = {}, pageColor = Color.Transparent,
                            ) { card() } else card()
                          } else if (cards) {
                            FluidCard(tag, glass = true, sampleOnce = i == 0 && once, animateContent = false) {
                              Spacer(Modifier.height(80.dp))
                            }
                          } else FluidListGroup(tag, glass = true) {
                            Spacer(Modifier.height(if (vertical) 300.dp else if (i == 0) 409.dp else 88.dp))
                          }
                        }
                        Spacer(Modifier.height(20.dp))
                      }
                      item { Spacer(Modifier.height(600.dp)) }
                    }
                  }
                  Box(Modifier.fillMaxWidth().height(48.dp).glassFrameMarker("bar").glassSurface(
                    state = bar, shape = ContinuousCornerShape(20.dp), tint = GlassDefaults.floatingTint(),
                  ))
                }
              }
            }
          }
        }
      }
    }
    repeat(4) { frame("base") }
  }

  private val render = HardwareRenderer::class.java.getDeclaredMethod("createHardwareBitmap", RenderNode::class.java,
    Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)

  /** Il RenderNode del fotogramma, senza sporcare i figli. Nessun secondo passaggio per leggere i pixel. */
  private fun frame(label: String, ms: Long = 16, inspect: Boolean = false, arrival: Boolean = false): List<Int> {
    val from = ShadowLog.getLogsForTag("FluidGlassFrame").size
    time += ms
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeBy(ms)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    Snapshot.sendApplyNotifications()
    val view = compose.activity.window.decorView
    val display = RenderNode("AG").apply { setPosition(0, 0, view.width, view.height) }
    try {
      val canvas = display.beginRecording()
      try { view.draw(canvas) } finally { display.endRecording() }
      val logs = ShadowLog.getLogsForTag("FluidGlassFrame").drop(from).map { it.msg }
      val records = logs.filter { " kind=capture " in it }.map { it.substringAfter("owner=").substringBefore(" ") }
      val n = logs.count { " kind=draw " in it }
      draws += n
      captures += records
      denials += logs.count { " kind=glassBudgetDenied " in it }
      val at = panes.first()?.takeIf { it.isAttached }?.positionInWindow()?.x
      println("AG $name $label t=$time move=${host.kind} x=${host.travelPx} pane=$at shift=$paneShift draws=$n captures=$records " +
        "denials=$denials models=${FluidGlassDiagnostics.liveSurfaces}")
      if (!inspect && (!arrival || host.isMoving)) return emptyList()
      val hardware = render.invoke(null, display, view.width, view.height) as Bitmap
      val image = hardware.copy(Bitmap.Config.ARGB_8888, false)!!
      hardware.recycle()
      try {
        val file = File("build/r39-ag/$name-$model/$label.png")
        file.parentFile!!.mkdirs()
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (stripe) return stripeError(image, label)
        fun blue(x: Int, y: Int) = image.getPixel(x, y) and 255
        val colors = mutableListOf<Int>()
        val ranges = panes.map { coordinates ->
          val p = checkNotNull(coordinates)
          val y = p.positionInWindow().y.toInt() + p.size.height / 2
          val row = (1..9).map { blue(image.width * it / 10, y) }
          println("AG $name $label y=$y blu=$row margine=${blue(10, y)}")
          if (gradient) {
            for (x in image.width / 10 until image.width * 9 / 10 step 4) {
              val pixel = image.getPixel(x, y)
              for (bit in 0..16 step 8) colors += pixel shr bit and 255
            }
          } else if (!host.isMoving && paneShift == 0f) {
            assertEquals("fuori dalla lastra", (tint.blue * 255f).toInt(), blue(10, y))
            assertTrue("materiale visibile sopra il fondo", row.first() > 210)
          }
          row.max() - row.min()
        }
        profile = colors
        return ranges
      } finally { image.recycle() }
    } finally { display.discardDisplayList() }
  }

  private fun push() {
    stack = listOf(0, 1)
    // La prima posa arriva a viaggio iniziato, come quando serve tempo per comporre la pagina.
    frame("inizio", 80)
    assertTrue(host.isMoving)
    frame("prima", inspect = true)
    assertTrue(host.travelPx in 0.4f * host.width..0.85f * host.width)
    assertEquals(3, FluidGlassDiagnostics.liveSurfaces[model])
  }

  private fun land(pop: Boolean = false): List<Int> {
    repeat(80) {
      // Anche i pixel della pagina che si scopre. Se Skia la rende per la prima volta solo a
      // viaggio finito, in Robolectric il taglio sul fondo uniforme può non comparire.
      val row = frame("viaggio$it", arrival = true, inspect = pop && (it == 2 || it == 10))
      if (!host.isMoving) return row
    }
    error("La pagina non si è fermata")
  }

  private fun uniform(row: List<Int>) {
    assertTrue("$name differenze di blu fra le colonne $row", row.size == 2 && row.all { it <= 4 })
  }

  private fun quiet() {
    frame("dopo")
    val before = draws
    repeat(8) { frame("ferma$it") }
    val row = frame("riposo", inspect = true)
    if (!gradient) uniform(row)
    assertEquals("a riposo", before, draws)
  }

  private fun counts(n: Int) {
    repeat(2) { i -> assertEquals("catture gruppo $i", n, captures.count { it == "group$i" }) }
  }

  /** Centro della banda in mezzi pixel. La misura esterna è nel varco o sul margine sinistro. */
  private fun stripeError(image: Bitmap, label: String): List<Int> {
    fun center(range: IntRange, line: Int): Int {
      fun blue(i: Int) = (if (vertical) image.getPixel(line, i) else image.getPixel(i, line)) and 255
      val low = range.minOf { blue(it) }
      val high = range.maxOf { blue(it) }
      check(high - low > 45) { "banda assente $line ($low..$high)" }
      val mid = (low + high) / 2
      return range.first { blue(it) < mid } + range.last { blue(it) < mid }
    }
    val first = checkNotNull(panes[0])
    return panes.mapIndexed { i, coordinates ->
      val pane = checkNotNull(coordinates)
      val range = if (vertical) {
        ((centers[i] - .28f) * image.width).toInt()..((centers[i] + .28f) * image.width).toInt()
      } else image.width / 5 until image.width * 4 / 5
      val outside = center(range, if (vertical) 10 else first.positionInWindow().y.toInt() + first.size.height + 24)
      val inside = center(range, if (vertical) image.width / 2 else pane.positionInWindow().y.toInt() + pane.size.height / 2)
      insideCenters[i] = inside
      println("AG $name $label gruppo=$i fuori=${outside / 2f} dentro=${inside / 2f} disegniFonte=$paintings")
      kotlin.math.abs(inside - outside)
    }
  }

  @Test fun fasciaDuranteIlMoto() = live(false)
  @Test fun fasciaDuranteIlMotoVerticale() = live(true)

  private fun live(alongY: Boolean) {
    stripe = true
    vertical = alongY
    name = if (vertical) "fasciaY" else "fascia"
    stack = listOf(1)
    scene(parentOnly = true)
    val before = paintings
    val error = mutableListOf<Int>()
    for (source in listOf(false, true)) {
      val limit = if (vertical) .1805f else .185f
      for ((i, x) in listOf(0f, .08f, limit, .11f, 0f, -.07f, -limit, -.11f, 0f).withIndex()) {
        if (source) groundShift = x else paneShift = x
        error += frame(if (source) "fonte$i" else "gruppi$i", inspect = true)
      }
    }
    frame("dopo", 500)
    val count = draws
    repeat(8) { frame("ferma$it") }
    assertEquals("a riposo", count, draws)
    assertEquals("l'opera della sorgente resta registrata", before, paintings)
    assertTrue("scarto in mezzi pixel $error", error.all { it <= 3 })
  }

  @Test fun soloTraslazioneDelGenitore() {
    name = "genitore"
    stack = listOf(1)
    paneShift = -.32f
    scene(parentOnly = true)
    counts(1)
    repeat(34) {
      paneShift = -.32f * (33 - it) / 34f
      frame("passo$it", inspect = it == 16 || it == 33)
    }
    val first = frame("posa", inspect = true)
    val rest = frame("ferma", 500, inspect = true)
    uniform(first)
    uniform(rest)
    quiet()
    // Un campione per posizione più l'eventuale recupero di risoluzione della lastra grande.
    repeat(2) { i -> assertTrue(captures.count { it == "group$i" } in 35..36) }
  }

  @Test fun scorrimentoLista() {
    name = "lista"
    stack = listOf(1)
    scene(parentOnly = true)
    repeat(18) {
      assertTrue(list.dispatchRawDelta(8f) > 0f)
      frame("scorre$it")
    }
    quiet()
    counts(1)
  }

  // R39-AG2 · Dopo una cattura a lista già spostata la sola lista torna all'origine.
  // La lastra deve ritrovare il proprio campione, anche senza un altro spostamento del genitore.
  private fun scroll(px: Int) = assertEquals(px.toFloat(), list.dispatchRawDelta(px.toFloat()), .1f)

  private fun settledFrame(): List<Int> {
    frame("idle1", 127)
    val d = draws
    frame("idle2", 500)
    val end = frame("idle3", 1420, inspect = true)
    assertEquals("ridisegni tardivi", d, draws)
    return end
  }

  private fun cycle(axisX: Boolean, pure: Boolean = false) {
    name = when {
      pure -> "soloLista"
      initialScroll > 0 -> "inizioLista"
      axisX -> "mistoX"
      else -> "mistoY"
    }
    stripe = true
    vertical = true
    horizontalParent = axisX
    stack = listOf(1)
    scene(parentOnly = true)
    val start = frame("zero", inspect = true)
    scroll(32)
    if (!pure) paneShift = .09f
    val outbound = frame("andata", inspect = true)
    scroll(48)
    paneShift = 0f
    val turn = frame("inversione", inspect = true)
    if (initialScroll == 0) scroll(-80) else repeat(8) { i ->
      scroll(-10)
      if (i < 7) frame("ritorno$i")
    }
    val back = frame("zero2", inspect = true)
    val end = settledFrame()
    assertEquals(initialScroll, list.firstVisibleItemScrollOffset)
    assertEquals(1, paintings)
    assertTrue("residuo in mezzi pixel al ritorno $back a riposo $end", (start + back + end).all { it <= 3 })
    counts(if (pure) 1 else 4)
    if (!pure) assertTrue("in moto $outbound $turn", (outbound + turn).all { it <= 3 })
  }

  @Test fun cicloDaListaGiaScorsa() {
    initialScroll = 48
    cycle(axisX = false)
  }

  @Test fun cicloY() = cycle(axisX = false)
  @Test fun cicloX() = cycle(axisX = true)
  @Test fun cicloLista() = cycle(axisX = false, pure = true)

  // R39-AG4 · A parità di posizione fisica può essere cambiata la parte dovuta alla
  // lista. Un pixel dopo la pausa il campione deve ancora viaggiare con la riga.
  private fun compensate(x: Boolean = false, source: Boolean = false, initial: Int = 48, near: Boolean = false) {
    name = "compensa" + (if (x) "X" else "Y") + (if (source) "Fonte" else "Gruppi") + initial + if (near) "Vicino" else ""
    stripe = true
    vertical = !x
    horizontalList = x
    initialScroll = initial
    stack = listOf(1)
    scene(parentOnly = true)
    val start = frame("start", inspect = true)
    scroll(32)
    val shift = (if (near) -47f else -48f) / host.width
    if (source) groundShift = -shift else paneShift = shift
    val outbound = frame("one", inspect = true)
    counts(2)
    scroll(48)
    paneShift = 0f
    groundShift = 0f
    val turn = frame("two", 127, inspect = true)
    counts(if (near) 3 else 2)
    scroll(-10)
    val first = frame("sole", inspect = true)
    val pause = settledFrame()
    val before = insideCenters.copyOf()
    val records = captures.count { it.startsWith("group") }
    scroll(-1)
    val next = frame("next", inspect = true)
    val jumps = insideCenters.indices.map { insideCenters[it] - before[it] }
    scroll(-69)
    val last = frame("last", inspect = true)
    println("AG $name salti in mezzi pixel $jumps")
    assertEquals(initial, list.firstVisibleItemScrollOffset)
    assertTrue("inizio, andata, inversione e ritorno", (start + outbound + turn + last).all { it <= 3 })
    assertTrue("un pixel di lista, salti in mezzi pixel $jumps", jumps.all { it in 1..3 })
    assertTrue("primo passo di sola lista $first, pausa $pause", (first + pause).all { it in 137..143 })
    assertTrue("secondo passo $next", next.all { it in 135..141 })
    assertEquals("nessuna cattura dopo il primo passo di sola lista", records, captures.count { it.startsWith("group") })
    counts(if (near) 4 else 3)
    assertEquals(1, paintings)
  }

  @Test fun compensazioneY() = compensate()
  @Test fun compensazioneFonteY() = compensate(source = true)
  @Test fun compensazioneX() = compensate(x = true)
  @Test fun compensazioneFonteX() = compensate(x = true, source = true, initial = 0)
  @Test fun compensazioneQuasiEsatta() = compensate(near = true)

  @Test fun compensazioneDallaPartenza() {
    name = "compensaPartenza"
    stripe = true
    vertical = true
    initialScroll = 48
    stack = listOf(1)
    scene(parentOnly = true)
    frame("start", inspect = true)
    repeat(2) { step ->
      scroll(48)
      paneShift = 48f / host.width
      val out = frame("one$step", inspect = true)
      scroll(-48)
      paneShift = 0f
      val back = frame("back$step", inspect = true)
      assertTrue((out + back).all { it <= 3 })
      scroll(1)
      frame("sole$step")
      scroll(-1)
      assertTrue(frame("last$step", inspect = true).all { it <= 3 })
    }
    settledFrame()
    counts(1)
  }

  @Test fun compensazioneRiuso() {
    name = "compensaRiuso"
    stripe = true
    vertical = true
    initialScroll = 48
    stack = listOf(1)
    scene(parentOnly = true)
    frame("start", inspect = true)
    scroll(32)
    paneShift = -48f / host.width
    frame("one")
    scroll(48)
    paneShift = 0f
    frame("two", 127)
    counts(2)
    itemKey++
    repeat(3) { frame("nuovo$it") }
    val start = frame("nuovaPosa", inspect = true)
    counts(3)
    scroll(-1)
    val next = frame("next", inspect = true)
    scroll(1)
    val last = frame("last", inspect = true)
    assertTrue((start + next + last).all { it <= 3 })
    settledFrame()
    counts(3)
  }

  private fun edge(mixed: Boolean) {
    name = if (mixed) "bordo" else "bordoSoloLista"
    stack = listOf(1)
    scene(parentOnly = true)
    frame("prima", inspect = true)
    for ((i, shift) in listOf(.025f, .05f, .075f, .05f, .025f, 0f).withIndex()) {
      scroll(96)
      if (mixed) paneShift = shift
      frame("sale$i", inspect = i == 5)
    }
    repeat(6) { i ->
      scroll(-96)
      frame("scende$i", inspect = i == 5)
    }
    settledFrame()
    assertEquals(0, list.firstVisibleItemScrollOffset)
    counts(if (mixed) 8 else 1)
    itemKey++
    repeat(4) { frame("nuovo$it") }
    frame("ref", inspect = true)
    fun blue(label: String): List<Int> {
      val image = android.graphics.BitmapFactory.decodeFile("build/r39-ag/$name-$model/$label.png")
      val row = (420..1290 step 30).map { image.getPixel(540, it) and 255 }
      image.recycle()
      println("AG $name $label blu=$row")
      return row
    }
    val ref = blue("ref")
    for (row in listOf(blue("prima"), blue("scende5"), blue("idle3"))) {
      assertTrue("fascia dopo il ciclo", row.zip(ref) { a, b -> kotlin.math.abs(a - b) }.max() <= 4)
    }
  }

  @Test fun cicloBordo() = edge(mixed = true)
  @Test fun cicloBordoSoloLista() = edge(mixed = false)

  @Test fun soloTinta() {
    name = "tinta"
    stack = listOf(1)
    scene(parentOnly = true)
    uniform(frame("iniziale", inspect = true))
    tint = Color(0xffc478e9)
    uniform(frame("colore", inspect = true))
    quiet()
    counts(1)
  }

  @Test fun ingresso() {
    scene()
    push()
    val first = land()
    uniform(first)
    quiet()
    counts(2)
  }

  @Test fun ingressoClassic() {
    model = FluidGlassModel.Classic
    ingresso()
  }

  @Test @Config(sdk = [31]) fun android12() {
    name = "android12"
    ingressoClassic()
  }

  /** La pagina sotto a riposo sta a un terzo della larghezza fuori dalla finestra. */
  private fun pop(fromBelow: Boolean, stall: Boolean = false, releaseCovered: Boolean = false) {
    gradient = stall || reduced
    stack = if (fromBelow) listOf(1, 2) else listOf(1)
    scene()
    if (!fromBelow) {
      uniform(frame("diretta", inspect = true))
      stack = listOf(1, 2)
      frame("apertura")
      repeat(45) { frame("sopra$it") }
    }
    frame("attesa", 1420)
    assertTrue(!host.isMoving)
    stack = listOf(1)
    frame("ritorno")
    assertTrue(host.isMoving)
    if (stall) frame("stallo", 127)
    val first = land(pop = true)
    val arrival = profile
    val rest = frame("ferma", 500, inspect = true)
    quiet()
    if (gradient) {
      // Solo dopo avere letto la prima posa e il riposo, due lastre nuove alla stessa posizione.
      val settled = profile
      itemKey++
      repeat(3) { frame("nuove$it") }
      frame("riferimento", inspect = true)
      assertTrue(profile.isNotEmpty())
      for (sample in listOf(arrival, settled)) {
        val error = sample.zip(profile) { a, b -> kotlin.math.abs(a - b) }.average()
        println("AG $name errore RGB $error")
        assertTrue("errore RGB $error", error < 1.0)
      }
    } else {
      uniform(first)
      uniform(rest)
    }
    counts(when {
      releaseCovered -> 3 // prima, al risveglio della pagina, a posa
      fromBelow -> if (gradient) 3 else 2 // nel gradiente c'è anche la lastra nuova di riferimento
      else -> 1 // aveva già la cattura giusta prima di essere coperta
    })
  }

  @Test fun popDopoPush() {
    name = "pop"
    pop(fromBelow = false)
  }

  @Test fun popDopoPushConRilascioDellaPaginaCoperta() {
    name = "rilascio"
    ShadowLog.setLoggable("FluidF7Hot", android.util.Log.VERBOSE)
    try {
      FluidGlassResources.get(compose.activity).refresh()
      pop(fromBelow = false, releaseCovered = true)
    } finally {
      ShadowLog.setLoggable("FluidF7Hot", android.util.Log.INFO)
      FluidGlassResources.get(compose.activity).refresh()
    }
  }

  @Test fun popSottopaginaIniziale() {
    name = "sotto"
    pop(fromBelow = true)
  }

  @Test fun popConStallo() {
    name = "stallo"
    pop(fromBelow = true, stall = true)
  }

  @Test fun popMovimentoRidotto() {
    name = "ridotto"
    reduced = true
    pop(fromBelow = true)
  }

  @Test fun fondaleSolidale() {
    name = "solidale"
    scene(shared = true)
    push()
    uniform(land())
    quiet()
    counts(1)
  }

  @Test fun dueFontiGestoInterrottoEInverso() {
    name = "due"
    scene(combined = true)
    push()
    val token = checkNotNull(host.beginDrag(1))
    host.dragTo(token, host.width * .76f)
    frame("indietro", inspect = true)
    host.dragTo(token, host.width * .31f)
    frame("inverso", inspect = true)
    host.release(token, 0f, decided = false)
    uniform(land())
    quiet()
    counts(2)
  }

  @Test fun alternaCampioneFermo() {
    name = "alterna"
    gradient = true
    stack = listOf(1)
    scene(cards = true, parentOnly = true)
    frame("start", inspect = true)
    val ref = profile
    repeat(4) { i ->
      once = !once
      frame("modo$i", inspect = true)
      assertEquals(ref, profile)
    }
    settledFrame()
    counts(1)
  }

  @Test fun alternaDopoSpostamentoECambioFonte() {
    name = "alternaFonte"
    gradient = true
    stack = listOf(1)
    scene(cards = true, parentOnly = true)
    frame("start", inspect = true)
    val ref = profile
    paneShift = .08f
    frame("sposta", inspect = true)
    val held = profile
    once = false
    frame("live", inspect = true)
    assertTrue("la prima card segue la seconda", held.take(held.size / 2) != profile.take(profile.size / 2))
    val live = profile
    counts(2)
    paneShift = 0f
    frame("ritorno", inspect = true)
    assertEquals(ref, profile)
    // La stessa card alle stesse coordinate, già live prima del movimento.
    paneShift = .08f
    frame("riferimento", inspect = true)
    assertEquals(live, profile)
    paneShift = 0f
    frame("torna")
    once = true
    alternate = true
    // Al primo lettore la sorgente su richiesta può non avere ancora una registrazione.
    frame("richiesta", inspect = true)
    if (captures.count { it == "group0" } == 5) {
      assertEquals(ref, profile)
      frame("altra", inspect = true)
    }
    counts(6)
    val n = ref.size / 2
    assertTrue(profile.take(n) != ref.take(n) && profile.drop(n) != ref.drop(n))
    alternate = false
    frame("originale", inspect = true)
    assertEquals(ref, profile)
    settledFrame()
    counts(7)
  }

  @Test fun alternaDuranteIngresso() {
    name = "alternaIngresso"
    once = false
    scene(cards = true)
    push()
    once = true
    frame("singola")
    uniform(land())
    quiet()
    assertEquals(2, captures.count { it == "group0" })
  }

  @Test fun cardConSceltaEsplicita() {
    name = "card"
    scene(cards = true)
    push()
    val row = land()
    assertEquals(1, captures.count { it == "group0" })
    assertTrue(captures.count { it == "group1" } > 2)
    assertTrue("la prima nasce in posa", row[0] <= 4)
    assertTrue("la seconda segue il fondale", row[1] <= 4)
  }

  // R39-AG3 · La prima card usa il default, la seconda true esplicito. La posizione
  // di riposo deve essere giusta già con la sola registrazione ammessa da sampleOnce.
  private fun cardBirth(
    label: String,
    below: Boolean = false,
    shared: Boolean = false,
    reverse: Boolean = false,
    flat: Boolean = false,
  ) {
    name = label
    birthCards = true
    gradient = !flat
    if (below) stack = listOf(1, 2)
    scene(shared = shared, combined = reverse)
    if (below) {
      frame("attesa", 1420)
      stack = listOf(1)
      frame("ritorno")
      if (!reduced && !flat) frame("stallo", 127)
    } else {
      push()
      if (reverse) {
        val token = checkNotNull(host.beginDrag(1))
        host.dragTo(token, host.width * .76f)
        frame("indietro", inspect = true)
        host.dragTo(token, host.width * .31f)
        frame("inverso", inspect = true)
        host.release(token, 0f, decided = false)
      }
    }
    val first = land(pop = below)
    val arrival = profile
    val later = frame("ferma", 2047, inspect = true)
    val rest = profile
    counts(1)
    if (flat) {
      uniform(first)
      uniform(later)
    } else {
      // Il riferimento è composto solo dopo la prima posa e il riposo senza input.
      itemKey++
      repeat(3) { frame("nuove$it") }
      frame("riferimento", inspect = true)
      val n = profile.size / 2
      assertTrue(n > 0)
      val errors = listOf(arrival, rest).flatMap { sample ->
        assertEquals(profile.size, sample.size)
        listOf(0, n).map { offset ->
          (offset until offset + n).map { k -> kotlin.math.abs(sample[k] - profile[k]) }.average()
        }
      }
      println("AG $name errore RGB $errors")
      assertTrue("$name scarto $errors", errors.all { it < 1.0 })
      counts(2)
    }
    quiet()
  }

  @Test fun cardIngresso() = cardBirth("cardIngresso")
  @Test fun cardSotto() = cardBirth("cardSotto", below = true, flat = true)
  @Test fun cardStallo() = cardBirth("cardStallo", below = true)
  @Test fun cardSolidale() = cardBirth("cardSolidale", shared = true)
  @Test fun cardInversione() = cardBirth("cardInversione", reverse = true)

  @Test fun cardHostAnnidato() {
    nestedCard = true
    cardBirth("cardAnnidata")
  }

  @Test @Config(sdk = [31]) fun cardClassic() {
    model = FluidGlassModel.Classic
    cardBirth("cardClassic", below = true, flat = true)
  }

  @Test fun cardRidotto() {
    reduced = true
    cardBirth("cardRidotto", below = true)
  }

  @Test fun cardListaGiaScorsa() {
    initialScroll = 48
    cardBirth("cardLista")
    repeat(18) {
      scroll(8)
      frame("scorre$it")
    }
    scroll(-144)
    frame("origina", inspect = true)
    quiet()
    counts(2)
  }

  @Test fun cardGiaInPosa() {
    name = "cardFerma"
    birthCards = true
    stack = listOf(1)
    scene(parentOnly = true)
    uniform(frame("iniziale", inspect = true))
    repeat(8) {
      paneShift = (it + 1) * .02f
      frame("fuori$it")
    }
    paneShift = 0f
    uniform(frame("torna", inspect = true))
    quiet()
    counts(1)
  }

  @Test fun fonteAssenteAllaPosaERiuso() {
    name = "fonte"
    scene()
    push()
    repeat(18) { frame("prima$it") }
    available = false
    land()
    counts(1)
    available = true
    repeat(3) { frame("torna$it") }
    quiet()
    counts(2)
    itemKey++
    repeat(3) { frame("riuso$it") }
    quiet()
    counts(3)
  }

  @Test fun senzaCreditoPoiConCredito() {
    name = "credito"
    scene()
    val budget = FluidGlassResources.get(compose.activity).also { it.refresh() }.budget
    val glass = budget.usage(FluidMemoryCategory.GLASS)
    checkNotNull(budget.tryReserve(FluidMemoryCategory.GLASS, glass.limitBytes - glass.usedBytes)).use {
      push()
      uniform(land())
      assertTrue(denials > 0)
    }
    val before = captures.count { it == "group0" }
    frame("credito", 1104)
    repeat(3) { frame("ripresa$it") }
    quiet()
    assertTrue(captures.count { it == "group0" } > before)
  }
}

@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.memory.FluidMemoryCategory
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.glass.backdrop.*
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.page.FluidPageHostState
import dev.antigravity.fluidengine.ui.page.rememberFluidPageHostState
import dev.antigravity.fluidengine.ui.theme.*
import java.io.File
import java.time.Duration
import kotlin.math.abs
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
import org.robolectric.shadows.ShadowLog
import org.robolectric.util.ReflectionHelpers

/** R39-AG2 · Impostazioni è già stata vista e rimane composta sotto Sezione. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w460dp-h920dp-420dpi", application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39AG2RientroTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val enabled = FluidGlassDiagnostics.enabled
  private val warm = FluidGlassDiagnostics.warmUpEnabled
  private lateinit var frameLog: Lazy<Boolean>
  private var previous: Any? = null
  private var shaders: CV05GroupShaders? = null
  private var time = 1000L

  @Before fun start() {
    frameLog = ReflectionHelpers.getStaticField(GlassFrameDiagnostics::class.java, "enabled\$delegate")
    previous = ReflectionHelpers.getField(frameLog, "_value")
    ReflectionHelpers.setField(frameLog, "_value", true)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.enabled = true
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidGlassDiagnostics.warmUpEnabled = false
    shaders = CV05GroupShaders()
    GlassCaptureClock.clockForTesting = { time }
    compose.mainClock.autoAdvance = false
    compose.activity.enableEdgeToEdge()
  }

  @After fun stop() {
    display.discardDisplayList()
    shaders?.close()
    GlassCaptureClock.clockForTesting = null
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.enabled = enabled
    FluidGlassDiagnostics.warmUpEnabled = warm
    ReflectionHelpers.setField(frameLog, "_value", previous)
  }

  // Sonda del test. Non aggiunge un livello di disegno alla scena e non ordina catture.
  private class Reader {
    lateinit var node: Any
    lateinit var position: LayoutCoordinates
    val layer: GraphicsLayer get() = ReflectionHelpers.getField(node, "graphicsLayer")
    val recordedX: Float get() {
      val positions = ReflectionHelpers.getField<Any>(node, "recordedSourceOffsets")
      val packed = ReflectionHelpers.getField<LongArray>(positions, "offsets").firstOrNull() ?: return Float.NaN
      return Float.fromBits((packed shr 32).toInt())
    }
    val renderNode: RenderNode get() = ReflectionHelpers.getField(ReflectionHelpers.getField<Any>(layer, "impl"), "renderNode")
    val id get() = if (::node.isInitialized) System.identityHashCode(node) else 0
  }

  private data class Locate(val reader: Reader) : ModifierNodeElement<Locator>() {
    override fun create() = Locator(reader)
    override fun update(node: Locator) = Unit
  }

  private class Locator(val reader: Reader) : Modifier.Node() {
    override fun onAttach() { reader.node = checkNotNull(findNearestAncestor(GlassContainerKey)) }
  }

  private val readers = List(2) { Reader() }
  private val common = Color(0xffb0b0b5)
  private var child by mutableStateOf(false)
  private var cards = false
  private var stall = false
  private var combined = false
  private var shared = false
  private var itemKey by mutableIntStateOf(0)
  private var split = false
  private var name = ""
  private var settled = 0
  private lateinit var host: FluidPageHostState
  private lateinit var window: LayoutCoordinates
  private lateinit var view: View

  @Composable private fun Lab() {
    val canvas = rememberGlassBackdrop()
    val pages = rememberGlassBackdrop()
    val layer = rememberGraphicsLayer()
    val ceiling = rememberFluidGlassQuality { 1f }
    host = rememberFluidPageHostState()
    view = LocalView.current
    CompositionLocalProvider(LocalFluidCanvasBackdrop provides canvas, LocalGlassBackdrop provides pages,
      LocalFluidGlassQuality provides ceiling) {
      Box(Modifier.fillMaxSize().glassBackdropSource(pages)) {
        Box(Modifier.fillMaxSize().glassBackdropSource(canvas).drawWithContent {
          layer.compositingStrategy = CompositingStrategy.Offscreen
          layer.record { this@drawWithContent.drawContent() }
          drawLayer(layer)
        }) {
          Canvas(Modifier.fillMaxSize()) {
            drawRect(common)
            if (split) {
              val w = size.width
              val h = size.height
              drawRect(Brush.horizontalGradient(listOf(Color(0xff65789a), Color(0xffdec5bf), Color(0xff8390ba))),
                Offset(0f, h * .12f), Size(w, h * .88f))
              drawRect(Color(0xffedb392), Offset(0f, h * .12f), Size(w * .075f, h * .88f))
              drawRect(Color(0xff64465f), Offset(w * .91f, h * .12f), Size(w * .09f, h * .88f))
            }
          }
        }
        val stack = if (child) listOf("Impostazioni", "Sezione") else listOf("Impostazioni")
        FluidPageHost(stack = stack, onBack = {}, pageColor = common, onSettled = { settled++ }, state = host) { key ->
          Box(Modifier.fillMaxSize().graphicsLayer { translationX = 0f }.drawWithContent {
            drawRect(common)
            if (!layer.isReleased && layer.size.width > 0) clipRect { drawLayer(layer) }
            drawContent()
          }) {
            if (key == "Impostazioni") {
              if (combined) {
                val local = rememberGlassBackdrop()
                Canvas(Modifier.fillMaxSize().glassBackdropSource(local)) {
                  drawRect(Color(0x88555599), Offset(size.width * .55f, 0f), Size(size.width * .15f, size.height))
                }
                CompositionLocalProvider(LocalFluidCanvasBackdrop provides rememberCombinedGlassBackdrop(canvas, local)) {
                  Groups(canvas)
                }
              } else if (shared) {
                val local = rememberGlassBackdrop()
                Box(Modifier.fillMaxSize().glassBackdropSource(local).drawWithContent { drawLayer(layer) })
                CompositionLocalProvider(LocalFluidCanvasBackdrop provides local) { Groups(canvas) }
              } else Groups(canvas)
            } else Text(key, Modifier.align(Alignment.Center), style = MaterialTheme.typography.displayMedium)
          }
        }
      }
    }
  }

  @Composable private fun Groups(ground: GlassBackdropState) {
    val list = rememberLazyListState()
    val title = "Impostazioni"
    val collapse = rememberFluidTitleCollapse(title, list)
    val body = rememberGlassBackdrop()
    val bar = rememberCombinedGlassBackdrop(ground, body)
    Box(Modifier.fillMaxSize().fluidTitleCollapseOrigin(collapse)) {
      LazyColumn(Modifier.fillMaxSize().glassBackdropSource(body), state = list,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 128.dp, bottom = 20.dp)) {
        item {
          ReusableContent(itemKey) {
            Spacer(Modifier.height(20.dp))
            val first = Modifier.onGloballyPositioned { readers[0].position = it }
            if (cards) FluidCard(first, glass = true) {
              Spacer(Modifier.height(408.dp).then(Locate(readers[0])))
            } else FluidListGroup(first, glass = true) {
              listOf("AirPods", "Account", "Riproduzione", "App", "Orologio", "Informazioni", "Soloist").forEachIndexed { i, label ->
                Row(Modifier.fillMaxWidth().height(if (i == 6) 72.dp else 56.dp).padding(horizontal = 16.dp)
                  .then(if (i == 0) Locate(readers[0]) else Modifier), verticalAlignment = Alignment.CenterVertically) {
                  Text(label, style = MaterialTheme.typography.titleLarge, color = Color(0xff19191e))
                  Spacer(Modifier.weight(1f))
                  Text("›", style = MaterialTheme.typography.headlineSmall, color = Color(0xff696a72))
                }
              }
            }
            Spacer(Modifier.height(20.dp))
            val second = Modifier.onGloballyPositioned { readers[1].position = it }
            if (cards) FluidCard(second, glass = true, sampleOnce = true) {
              Spacer(Modifier.height(88.dp).then(Locate(readers[1])))
            } else FluidListGroup(second, glass = true) {
              Row(Modifier.fillMaxWidth().height(88.dp).padding(horizontal = 16.dp).then(Locate(readers[1])),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).background(Color(0x25000000), CircleShape))
                Spacer(Modifier.width(14.dp))
                Text("Account Pampa", style = MaterialTheme.typography.titleLarge, color = Color(0xff19191e))
              }
            }
          }
          Spacer(Modifier.height(14.dp))
          Text("Cambia sfondo", modifier = Modifier.padding(10.dp), color = Color.Black)
        }
      }
      FluidCollapsingTopBar(title = title, collapse = collapse, backdrop = bar, modifier = Modifier.align(Alignment.TopCenter),
        toolbar = {
          button(id = "nuovo", icon = Icons.Filled.Add, label = "Crea", onClick = {})
          action(id = "lista", icon = Icons.AutoMirrored.Filled.List, label = "Elenco", onClick = {}, menu = { emptyList() })
          item(id = "account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, onClick = {}) {
            Box(Modifier.size(38.dp).background(Brush.linearGradient(listOf(Color(0xff213850), Color(0xffdcad89))), CircleShape))
          }
        })
    }
  }

  private var captures = 0
  private var draws = 0
  private val render = HardwareRenderer::class.java.getDeclaredMethod("createHardwareBitmap", RenderNode::class.java,
    Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
  private val display = RenderNode("AG2")

  // Registriamo il frame solo su invalidazione. Leggere i pixel rigioca quel RenderNode,
  // senza imporre un secondo passaggio di disegno ai figli.
  private fun frame(label: String, ms: Long = 16, inspect: Boolean = false, atRest: Boolean = false): Bitmap? {
    val from = ShadowLog.getLogsForTag("FluidGlassFrame").size
    time += ms
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeBy(ms)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    Snapshot.sendApplyNotifications()
    val decor = compose.activity.window.decorView
    val invalidated = shadowOf(view).wasInvalidated()
    shadowOf(view).clearWasInvalidated()
    if (invalidated || !display.hasDisplayList()) {
      display.setPosition(0, 0, decor.width, decor.height)
      val canvas = display.beginRecording()
      try { decor.draw(canvas) } finally { display.endRecording() }
    }
    if (atRest && !host.isMoving) assertTrue("La posa deve chiedere il proprio disegno", invalidated)
    val logs = ShadowLog.getLogsForTag("FluidGlassFrame").drop(from).map { it.msg }
      .filter { s -> readers.any { " id=${it.id} " in s } }
    draws += logs.count { " kind=draw " in it }
    captures += logs.count { " kind=capture " in it }
    val used = FluidGlassResources.get(compose.activity).budget.usage(FluidMemoryCategory.GLASS).usedBytes
    val at = readers.map { it.position.positionInWindow().x - window.positionInWindow().x }
    println("AG2 $name $label t=$time move=${host.kind} settled=$settled invalid=$invalidated at=$at " +
      "cached=${readers.map { it.recordedX }} list=${readers.map { it.renderNode.hasDisplayList() }} " +
      "draws=$draws captures=$captures used=$used")
    logs.filter { " kind=decide " in it || " kind=capture " in it }.forEach { println("AG2 $label $it") }
    val inFlight = atRest && host.isMoving && !split
    if (!inspect && !inFlight && !(atRest && !host.isMoving)) return null
    val hardware = render.invoke(null, display, decor.width, decor.height) as Bitmap
    val image = hardware.copy(Bitmap.Config.ARGB_8888, false)!!
    hardware.recycle()
    check(image.getPixel(0, 0) ushr 24 != 0) { "Finestra trasparente nel banco $name $label" }
    if (inFlight) {
      try {
        checkBand(image, label)
      } finally {
        if (!inspect) image.recycle()
      }
      if (!inspect) return null
    }
    val file = File("build/r39-ag2/$name/$label.png")
    file.parentFile!!.mkdirs()
    file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return image
  }

  private var measured = 0

  // Il bordo sinistro del canvas campionato a pagina coperta cade a un terzo della pagina
  // che si scopre. Due punti ai suoi lati, sotto le scritte, e un controllo nel varco.
  private fun checkBand(image: Bitmap, label: String) {
    val first = readers[0].position
    val second = readers[1].position
    val left = window.positionInWindow().x.toInt()
    val inset = (window.size.width - first.size.width) / 2
    val edge = (first.positionInWindow().x - left - inset + window.size.width / 3f).toInt()
    if (edge < 40) return
    val delta = minOf(80, edge * 3 / 4)
    val top = first.positionInWindow().y.toInt()
    val bottom = second.positionInWindow().y.toInt()
    val gap = (top + first.size.height + bottom) / 2
    fun red(x: Int, y: Int) = image.getPixel(left + x, y) shr 16 and 255
    val rows = listOf(top + 151, bottom + 35, gap)
    val a = rows.map { red(edge - delta, it) }
    val b = rows.map { red(edge + delta, it) }
    val jumps = a.zip(b) { x, y -> abs(x - y) }
    println("AG2 $name $label bordo=$edge distanza=$delta sx=$a dx=$b salti=$jumps")
    assertTrue("Le due lastre sono visibili", listOf(a, b).all { minOf(it[0], it[1]) > it[2] + 20 })
    assertTrue("$name $label fascia $jumps", jumps.all { it <= 2 })
    measured++
  }

  private fun errors(reference: Bitmap, image: Bitmap): List<Double> {
    val x0 = window.positionInWindow().x.toInt()
    val r = readers[0].position
    val b = readers[1].position
    val top = r.positionInWindow().y.toInt()
    val second = b.positionInWindow().y.toInt()
    val ranges = listOf(top + 50 until top + r.size.height - 50, second + 50 until second + b.size.height - 50,
      top + r.size.height + 12 until second - 12)
    return ranges.map { range ->
      var sum = 0L
      var n = 0
      for (y in range step 4) for (x in x0 + 120 until x0 + window.size.width - 120 step 4) {
        val a = reference.getPixel(x, y)
        val c = image.getPixel(x, y)
        for (shift in 0..16 step 8) {
          sum += abs((a shr shift and 255) - (c shr shift and 255))
          n++
        }
      }
      sum.toDouble() / n
    }
  }

  private fun back2(renderCover: Boolean, gradient: Boolean, solidale: Boolean = false, reuse: Boolean = false) {
    shared = solidale
    split = gradient
    name = when {
      stall -> "stallo"
      combined -> "due"
      cards -> "card"
      solidale -> "solidale"
      reuse -> "riuso"
      !renderCover -> "controllo"
      split -> "split"
      else -> "flat"
    }
    compose.setContent {
      CompositionLocalProvider(LocalDensity provides Density(2.625f, 1f)) {
        FluidTheme(remember { EngineSettings(reducedMotion = false) }) {
          Box(Modifier.fillMaxSize().background(Color(0xff535463)), contentAlignment = Alignment.Center) {
            Box(Modifier.size(411.dp, 891.dp).clipToBounds().onGloballyPositioned { window = it }) { Lab() }
          }
        }
      }
    }
    repeat(5) { frame("base$it") }
    val direct = frame("diretta", 1370, inspect = true)!!
    val initial = readers.map { it.id }
    val layers = readers.map { it.layer }
    println("AG2 $name impianto finestra=${window.positionInWindow()} ${window.size} " +
      "layer=${readers.map { it.renderNode.uniqueId }} id=${readers.map { it.id }}")
    child = true
    frame("apre")
    assertTrue(host.isMoving)
    var i = 0
    while (host.isMoving) {
      frame("push$i", inspect = i == 5)?.recycle()
      check(i++ < 80)
    }
    // Su JVM registrare i comandi e renderli sono fasi distinte. Al rendering di Sezione
    // le display list sotto escono dal grafo. Osserviamo la riesecuzione del blocco originale.
    val replay = mutableListOf<Int>()
    for (r in readers) {
      val original = ReflectionHelpers.getField<DrawScope.() -> Unit>(r.layer, "drawBlock")
      val traced: DrawScope.() -> Unit = {
        replay.add(r.id)
        val before = r.recordedX
        original()
        Snapshot.withoutReadObservation {
          println("AG2 $name ricrea id=${r.id} t=$time move=${host.kind} x=${r.position.positionInWindow().x - window.positionInWindow().x} cache=$before aggiornata=${r.recordedX}")
        }
      }
      ReflectionHelpers.setField(r.layer, "drawBlock", traced)
      check(r.renderNode.hasDisplayList())
    }
    frame("coperta", 1420L - (i + 1) * 16, inspect = renderCover)?.recycle()
    println("AG2 $name dopoRender lista=${readers.map { it.renderNode.hasDisplayList() }}")
    assertTrue(readers.all { it.renderNode.hasDisplayList() != renderCover })
    if (reuse) {
      // A pagina coperta la sorgente può essere sospesa. I nodi riusati cambiano layer.
      itemKey++
      frame("riuso", inspect = true)!!.recycle()
      println("AG2 $name riuso id=${readers.map { it.id }} nuoviLayer=${readers.map { it.renderNode.uniqueId }}")
      assertEquals(initial, readers.map { it.id })
      assertTrue(layers.all { it.isReleased })
    }
    val beforePop = captures
    if (!reuse) assertEquals(2, beforePop)
    child = false
    frame("ritorno")
    assertTrue(host.isMoving)
    i = 0
    var first: Bitmap?
    do {
      first = frame("pop$i", ms = if (stall && i == 3) 127L else 16L, inspect = i == 2 || i == 10, atRest = true)
      if (host.isMoving) {
        first?.recycle()
        if (!reuse) assertEquals("Nessuna cattura durante il viaggio", beforePop, captures)
      }
      check(i++ < 80)
    } while (host.isMoving)
    if (!split) assertTrue("Viaggio troppo breve", measured >= 20)
    val startError = errors(direct, first!!)
    first.recycle()
    val atPose = captures
    frame("composizione")
    frame("ferma")
    val atRest = draws
    val later = frame("riposo", 5450, inspect = true)!!
    val restError = errors(direct, later)
    later.recycle()
    direct.recycle()
    println("AG2 $name errore prima=$startError riposo=$restError catture=$captures stessi=${readers.map { it.layer } == layers}")
    if (!reuse) {
      assertEquals(layers, readers.map { it.layer })
      assertEquals(if (renderCover) initial.sorted() else emptyList(), replay.sorted())
    }
    assertEquals(atPose, captures)
    assertEquals(atRest, draws)
    assertTrue("$name prima=$startError riposo=$restError", (startError + restError).all { it < .5 })
    assertEquals(if (reuse) 6 else 2, captures)
  }

  @Test fun cardAutomaticaEdEsplicita() {
    cards = true
    back2(renderCover = true, gradient = true)
  }

  @Test fun dueSorgenti() {
    combined = true
    back2(renderCover = true, gradient = true)
  }

  @Test fun ritornoPiattoConStallo() {
    stall = true
    back2(renderCover = true, gradient = false)
  }

  @Test fun ritornoPiatto() = back2(renderCover = true, gradient = false)
  @Test fun ritornoGradiente() = back2(renderCover = true, gradient = true)
  @Test fun ricostruzioneSolidale() = back2(renderCover = true, gradient = true, solidale = true)
  @Test fun riusoSottoCoperta() = back2(renderCover = true, gradient = true, reuse = true)
  @Test fun controlloSenzaScarto() = back2(renderCover = false, gradient = true)
}

@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.RenderNode
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassFrameDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveMaterial
import dev.antigravity.fluidengine.ui.glass.field.GlassRecipe
import dev.antigravity.fluidengine.ui.glass.field.GlassProbeReadSide
import dev.antigravity.fluidengine.ui.glass.field.glassProbeStatsOfRegion
import dev.antigravity.fluidengine.ui.glass.field.glassProbeUniformStats
import dev.antigravity.fluidengine.ui.glass.field.glassRecipe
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
import org.robolectric.shadows.ShadowLog
import org.robolectric.util.ReflectionHelpers

/** R39-AG5 · Corpo e inchiostro dei comandi della barra al cambio di fondale fra due pagine alla pari. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-420dpi", application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39AG5PeerShadeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val navy = Color(0xff192640)
  private val white = Color(0xffece9e8)
  private var page by mutableStateOf("Libreria")
  private var replacement by mutableIntStateOf(0)
  private var dark by mutableStateOf(false)
  private var home = navy
  private var catalog = navy
  private var sameCommands = false
  private var reduced = false
  private var empty = false
  private var chrome = false
  private var scrolled = false
  private lateinit var topAmount: State<Float>
  private lateinit var pages: FluidPageHostState
  private lateinit var shade: FluidScrollEdgeShade
  private var publications = 0
  private var control: GlassAdaptiveState? = null
  private var ink = Color.Unspecified
  private var accountX = Float.NaN
  private val librarySink = FluidBarShadeSink()
  private val homeSink = FluidBarShadeSink()
  private val material = GlassAdaptiveMaterial()
  private val recipe = GlassRecipe()
  private val scratch = GlassRecipe()
  private val enabled = FluidGlassDiagnostics.enabled
  private val warm = FluidGlassDiagnostics.warmUpEnabled
  private var shaders: CV05GroupShaders? = null

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidGlassDiagnostics.enabled = true
    FluidGlassDiagnostics.warmUpEnabled = false
    shaders = CV05GroupShaders()
    FluidGlassProbeDiagnostics.resetForTesting()
    // La consegna è controllata. Fino a publish la nuova sonda non ha una lettura.
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = { null }
    FluidPageBarBackdropTrace.onShade = { shade = it; publications++ }
    compose.mainClock.autoAdvance = false
    compose.activity.enableEdgeToEdge()
  }

  @After fun stop() {
    FluidPageBarBackdropTrace.onShade = null
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.enabled = enabled
    FluidGlassDiagnostics.warmUpEnabled = warm
    shaders?.close()
  }

  private fun sink(title: String): FluidBarShadeSink {
    if (title == "Libreria") return librarySink
    return homeSink
  }

  @Composable private fun BarPage(title: String) {
    val library = title == "Libreria"
    val ground = key(if (library) 0 else replacement) { rememberGlassBackdrop() }
    val body = rememberGlassBackdrop()
    val bar = rememberCombinedGlassBackdrop(ground, body)
    val list = rememberLazyListState(initialFirstVisibleItemIndex = if (scrolled && !library) 1 else 0)
    val collapse = rememberFluidTitleCollapse(title, list)
    if (!library) topAmount = collapse.glassIntensity
    CompositionLocalProvider(
      LocalFluidCanvasBackdrop provides ground,
      LocalFluidBarShadeSink provides sink(title),
    ) {
      // Come l'host, segnaliamo la posa reale. Senza l'istante di parete, anche il primo passo
      // usa il clock di Compose. Un disegno lento della VM altrimenti consuma l'intero viaggio.
      Box(Modifier.fillMaxSize().onPlaced { pages.pagePlaced(title) }.fluidTitleCollapseOrigin(collapse)) {
        Box(Modifier.fillMaxSize().glassBackdropSource(ground).background(if (library) catalog else home))
        LazyColumn(Modifier.fillMaxSize().glassBackdropSource(body), state = list,
          contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 124.dp)) {
          if (!empty) items(2) {
            FluidListGroup(glass = true) { repeat(2) { Spacer(Modifier.fillMaxWidth().height(56.dp)) } }
            Spacer(Modifier.height(16.dp))
          }
          item { Spacer(Modifier.height(730.dp)) }
        }
        if (chrome) FluidPageChrome(title, backdrop = bar)
        else FluidCollapsingTopBar(title, collapse, bar, modifier = Modifier.align(Alignment.TopCenter), toolbar = {
          if (library || sameCommands) {
            button(id = "nuovo", icon = Icons.Filled.Add, label = "Crea", onClick = {})
            action(id = "lista", icon = Icons.AutoMirrored.Filled.List, label = "Elenco", onClick = {}, menu = { emptyList() })
          }
          item(id = "account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, onClick = {}) {
            val color = LocalContentColor.current
            val visible = LocalGlassAdaptiveHost.current
            SideEffect {
              ink = color
              control = visible
            }
            Box(Modifier.size(32.dp).onGloballyPositioned { accountX = it.positionInRoot().x }
              .background(Color.Blue, CircleShape))
          }
        })
      }
    }
  }

  private fun show() {
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false, reducedMotion = reduced)) {
        pages = rememberFluidPageHostState()
        CompositionLocalProvider(
          LocalContentColor provides MaterialTheme.colorScheme.onBackground,
          LocalFluidGlassModel provides FluidGlassModel.Liquid,
          LocalFluidGlassQuality provides rememberFluidGlassQuality { 1f },
        ) {
          FluidPageHost(
            stack = listOf(page), onBack = {}, state = pages, pageColor = Color.Transparent,
            peer = { a, b -> if (a == b) 0 else if (b == "Libreria") 1 else -1 },
          ) { BarPage(it) }
        }
      }
    }
    repeat(8) { tick() }
    check(!pages.isMoving && shade.host != null && shade.probe != null)
  }

  private fun tick(ms: Long = 16) {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeBy(ms, ignoreFrameDuration = true)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    Snapshot.sendApplyNotifications()
  }

  private fun publish(color: Color) {
    checkNotNull(shade.probe).publish(SystemClock.uptimeMillis(), glassProbeUniformStats(color))
  }

  private data class Tone(val host: Int, val probe: Int, val measured: Boolean, val reads: Int,
    val own: Boolean, val same: Boolean, val onDark: Boolean,
    val body: Float, val green: Float, val alpha: Float, val color: Color, val x: Float)

  // Stessa decisione e ricetta del controllo ospitato. Il verde è il velo sul fondo
  // uniforme, non una lettura dei pixel finali dello shader (come in R6c3dDunaStepTest).
  private fun tone(label: String, background: Color = navy): Tone {
    // A riposo il comando può ancora mostrare il corpo precedente mentre la sonda
    // vera è vuota. La traccia della barra segue la decisione, l'item vede il vetro.
    val host = if (chrome) checkNotNull(shade.host) else checkNotNull(control)
    val m = host.fill(material)
    val r = glassRecipe(GlassRole.Interactive, 44f, 44f, darkSide = dark, adaptive = m, out = recipe, scratch = scratch)
    val v = r.veilColor
    val g = (v.green * v.alpha + background.green * (1f - v.alpha)) * 255f
    val seen = Tone(System.identityHashCode(host), System.identityHashCode(shade.probe), m.measured, checkNotNull(shade.probe).readings,
      checkNotNull(shade.host).appearance.isMeasured, host === shade.host, host.inkOnDark, m.darkness, g, host.inkAlpha(), ink, accountX)
    println("AG5 $label t=${compose.mainClock.currentTime} page=$page kind=${pages.kind} host=${seen.host} " +
      "propria=${seen.own} stesso=${seen.same} " +
      "progress=${pages.progress} probe=${seen.probe} reads=${seen.reads} measured=${seen.measured} body=${seen.body} green=$g ink=${seen.onDark} " +
      "fade=${seen.alpha} rgb=${seen.color} x=$accountX pub=$publications req=${FluidGlassProbeDiagnostics.totalRequests} " +
      "captures=${FluidGlassDiagnostics.totalCaptures} sink=${librarySink.shade != null}/${homeSink.shade != null}")
    return seen
  }

  private fun settle(label: String, stall: Boolean = false): List<Tone> {
    val frames = mutableListOf<Tone>()
    do {
      tick(if (stall && frames.size == 4) 127L else if (stall && frames.size == 3) 14L else 16L)
      frames += tone(label)
      check(frames.size < 100)
    } while (pages.isMoving || frames.size < 4)
    repeat(3) { tick(); frames += tone(label) }
    return frames
  }

  private fun loop(delays: List<Int>, stallLast: Boolean = false) {
    show()
    publish(catalog)
    repeat(60) { tick() }
    val start = tone("base", catalog)
    assertTrue(start.measured && start.onDark)
    val errors = mutableListOf<String>()
    val x = accountX
    for ((i, wait) in delays.withIndex()) {
      page = "Home"
      val rows = mutableListOf<Tone>()
      var left = wait
      while (left > 0) {
        val step = minOf(left, 16)
        tick(step.toLong())
        left -= step
        rows += tone("andata$i")
      }
      assertEquals(FluidPageMove.Peer, pages.kind)
      page = "Libreria"
      rows += settle("ritorno$i", stallLast && i == delays.lastIndex)
      val gap = rows.maxOf { kotlin.math.abs(it.green - start.green) }
      println("AG5 GIRO $i attesa=$wait salto=$gap senzaMisura=${rows.count { !it.measured }} " +
        "inchiostroErrato=${rows.count { !it.onDark }}")
      assertTrue("il fondale deve cambiare", rows.map { it.host }.distinct().size > 1)
      if (gap >= 1f || rows.any { !it.measured || !it.onDark || it.color.green < .8f }) {
        errors += "$wait ms, scarto verde $gap, passi con lato errato ${rows.count { !it.onDark }}"
      }
      rows.forEach { assertEquals("account", x, it.x, 1f) }
      assertTrue("posa della Libreria", !pages.isMoving && pages.upper == "Libreria")
      publish(catalog)
      repeat(30) { tick() }
    }
    assertTrue(errors.joinToString(), errors.isEmpty())
  }

  @Test fun ritornoRapido() = loop(listOf(128, 100, 150, 120, 142, 178, 219, 128), stallLast = true)

  @Test fun stessiTastiSenzaLista() {
    sameCommands = true
    empty = true
    loop(listOf(128))
  }

  @Test fun temaScuro() {
    dark = true
    loop(listOf(128))
  }

  private fun change(to: String): Tone {
    val old = shade
    page = to
    repeat(8) {
      tick()
      if (shade.host !== old.host) {
        assertEquals(FluidPageMove.Peer, pages.kind)
        assertFalse(checkNotNull(shade.probe).target.measured)
        assertNull(checkNotNull(shade.probe).stats)
        return tone("inizio$to")
      }
    }
    error("manca il cambio di fondale")
  }

  @Test fun primaLetturaAssente() {
    show()
    val start = tone("senza")
    val transient = change("Home")
    assertFalse(start.measured || transient.measured)
    assertFalse(transient.onDark)
    settle("senza")
    assertFalse(tone("ferma").measured)
  }

  @Test fun temaCambiatoInViaggio() {
    show()
    publish(catalog)
    repeat(30) { tick() }
    change("Home")
    dark = true
    repeat(3) { tick() }
    val fresh = tone("nuovoTema")
    assertTrue(shade.darkTheme)
    assertFalse(fresh.measured)
    assertTrue(fresh.onDark)
    settle("attesa")
    page = "Libreria"
    settle("ripresa")
    assertFalse(tone("memoria").measured)
  }

  // R39-AG8 · L'ordine della luce è quello delle due pagine: la sonda legge la
  // partenza per dieci passi, poi la destinazione fino alla fine del viaggio.
  @Test fun automaticoChiaroProgressivo() {
    home = white
    automatic(returnEarly = false, identical = false, progressive = true)
  }

  @Test fun automaticoBluProgressivo() {
    catalog = white
    automatic(returnEarly = false, identical = false, progressive = true)
  }

  @Test fun lettureAutomaticheERiposo() = automatic(returnEarly = true)
  @Test fun arrivoSulBlu() = automatic(returnEarly = false)
  @Test fun arrivoSulBluConMenoComandi() = automatic(returnEarly = false, identical = false)
  @Test fun arrivoSulBluConMovimentoRidotto() {
    reduced = true
    automatic(returnEarly = false, identical = false)
  }
  @Test fun arrivoSulChiaro() {
    home = white
    automatic(returnEarly = false)
  }

  // R39-AG6 · Finestra disegnata e consegne automatiche. A parità di percorso
  // confrontiamo il colore, il numero di comandi e il movimento ridotto.
  private fun automatic(returnEarly: Boolean, identical: Boolean = !returnEarly, progressive: Boolean = false) {
    sameCommands = identical
    val phase = when {
      progressive -> if (home == white) "alChiaro" else "alBlu"
      returnEarly -> "ritorno"
      reduced -> "ridotto"
      home == white -> "chiaro"
      identical -> "blu"
      else -> "profilo"
    }
    var reading = catalog
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = null
    FluidGlassProbeDiagnostics.readerForTesting = { reading }
    val window = compose.activity.window.decorView
    val display = RenderNode("barra")
    fun draw(label: String): Tone {
      tick()
      display.setPosition(0, 0, window.width, window.height)
      val canvas = display.beginRecording()
      try { window.draw(canvas) } finally { display.endRecording() }
      return tone("$label-$phase", reading)
    }
    try {
      show()
      repeat(12) { draw("lettura") }
      repeat(50) { tick() }
      val initial = tone("letta", catalog)
      assertTrue(initial.measured && initial.onDark == (catalog == navy) && initial.reads > 0)
      val rows = mutableListOf<Tone>()
      page = "Home"
      if (!progressive) reading = home
      repeat(8) { rows += draw("automatico") }
      assertEquals(FluidPageMove.Peer, pages.kind)
      if (returnEarly) page = "Libreria"
      repeat(if (progressive) 32 else 30) {
        if (progressive && it == 2) reading = home
        rows += draw("automatico")
      }
      assertFalse(pages.isMoving)
      if (returnEarly) {
        assertTrue(rows.all { it.onDark && it.measured })
      } else {
        val mixed = rows.filter { it.probe != initial.probe && it.probe != rows.last().probe }
        assertEquals(catalog == navy, mixed.first().onDark)
        assertTrue(mixed.last().reads > 0)
        if (progressive) {
          assertTrue(mixed.last().reads >= 2)
          println("AG8 AUTO $phase letture=${mixed.last().reads} latoViaggio=${mixed.last().onDark} " +
            "errati=${(listOf(mixed.last()) + rows.filter { it.probe == rows.last().probe }).count { it.onDark != (home == navy) }}")
        } else {
          assertEquals(home == navy, mixed.last().onDark)
          assertEquals(home == white, mixed.any { it.alpha < .1f })
        }
        assertTrue(rows.last().measured && rows.last().reads > 0)
        assertEquals(home == navy, rows.last().onDark)
        assertEquals(1f, rows.last().alpha, 0f)
      }
      repeat(60) { tick() }
      fun counts() = listOf(publications.toLong(), FluidGlassProbeDiagnostics.totalRequests,
        FluidGlassProbeDiagnostics.totalReadings, FluidGlassDiagnostics.totalCaptures)
      val before = counts()
      repeat(60) { tick() }
      val after = counts()
      println("AG5 RIPOSO caso=$phase prima=$before dopo=$after")
      assertEquals(before, after)
      if (!returnEarly) {
        val arrival = rows.filter { it.probe == rows.last().probe }
        val gap = arrival.maxOf { kotlin.math.abs(it.green - arrival.last().green) }
        val wrong = arrival.count { it.onDark != (home == navy) || (it.color.green > .5f) != it.onDark }
        println("AG6 ARRIVO $phase attesa=${arrival.takeWhile { it.reads == 0 }.size} " +
          "passi=${arrival.size} errati=$wrong scarto=$gap")
        // In modalità ridotta la consegna può precedere la prima composizione misurata.
        if (!reduced) assertEquals(0, arrival.first().reads)
        assertSame(shade.host, control)
        assertEquals("lato del corpo e inchiostro alla posa", 0, wrong)
        assertTrue("salto del verde $gap", gap < 1f)
        assertTrue(arrival.all { it.same == it.own && it.alpha == 1f })
        assertEquals(1, arrival.zipWithNext().count { (a, b) -> a.host != b.host })
        if (home == navy && !progressive) {
          assertTrue(rows.all { it.onDark && it.color.green > .8f && it.alpha == 1f })
        }
      }
    } finally { display.discardDisplayList() }
  }

  private fun arrivalFront() = pages.kind == FluidPageMove.Peer &&
    FluidPageMotion.pageIsFront(pages.frontFraction(), isUpper = true)

  private fun publishAtFront(color: Color) {
    var steps = 0
    while (!arrivalFront()) { tick(); check(pages.isMoving && ++steps < 50) }
    publish(color)
  }

  // R39-AG7 · Senza nemmeno una lettura del viaggio non si distingue un
  // arrivo sullo stesso blu dall'arrivo sul chiaro. In entrambi i casi vale il tema.
  @Test fun primaMisuraTardivaBlu() = firstReading(navy)
  @Test fun primaMisuraTardivaBluDopoViaggioLetto() = firstReading(navy, measureTrip = true)
  @Test fun primaMisuraTardiva() = firstReading(white)
  @Test fun primaMisuraTardivaInversa() {
    catalog = white
    firstReading(navy)
  }

  private fun firstReading(target: Color, measureTrip: Boolean = false) {
    home = target
    show()
    publish(catalog)
    repeat(40) { tick() }
    tone("prima", catalog)
    if (measureTrip) {
      change("Home")
      publishAtFront(home)
    } else page = "Home"
    val trip = settle("viaggio")
    val probe = checkNotNull(shade.probe)
    val waiting = List(138) { tick(); tone("attesa", home) }
    assertFalse(pages.isMoving)
    assertFalse(probe.target.measured)
    assertEquals(0, probe.readings)
    assertNull(probe.stats)
    assertFalse(checkNotNull(shade.host).appearance.isMeasured)
    assertNull(fluidStatusBarLightOver(shade))
    publish(home)
    val after = List(40) { tick(); tone("consegna", home) }
    assertSame(probe, shade.probe)
    assertEquals(1, probe.readings)
    assertEquals(glassProbeUniformStats(home), probe.stats)
    assertSame(shade.host, control)
    assertEquals(home == white, fluidStatusBarLightOver(shade))
    assertTrue(after.all { it.measured && it.onDark == (home == navy) && it.alpha == 1f && (it.color.green > .5f) == it.onDark })
    val cold = trip.takeLast(4) + waiting
    println("AG7 ATTESA misura=$measureTrip daBlu=${catalog == navy} aBlu=${home == navy} passi=${cold.size} " +
      "scuri=${cold.count { it.onDark }} provvisori=${cold.count { !it.same }}")
    assertEquals(142, cold.size)
    if (measureTrip) {
      assertTrue(cold.drop(1).all { !it.same && !it.own && it.measured && it.onDark && it.color.green > .8f && it.alpha == 1f })
      assertEquals(after.first().green, waiting.last().green, .01f)
    } else {
      assertTrue(cold.drop(1).all { it.same && !it.own && !it.measured && !it.onDark && it.color.green < .5f && it.alpha == 1f })
    }
  }

  // La miniatura è preparata con la pagina di partenza davanti ma il lettore
  // la restituisce quando è davanti Home. La fase di consegna non basta.
  @Test fun miniaturaInRitardo() {
    home = white
    empty = true
    show()
    publish(catalog)
    repeat(40) { tick() }
    var taken = -1f
    var delivered = -1f
    val display = RenderNode("presa")
    val window = compose.activity.window.decorView
    fun draw() {
      tick()
      display.setPosition(0, 0, window.width, window.height)
      val canvas = display.beginRecording()
      try { window.draw(canvas) } finally { display.endRecording() }
    }
    repeat(4) { draw() }
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = {
      if (pages.kind != FluidPageMove.Peer || arrivalFront()) null
      else {
        taken = pages.progress
        FluidGlassProbeDiagnostics.thumbnailDelayMillisForTesting = 80L
        val rgba = byteArrayOf(25, 38, 64, -1)
        ByteArray(GlassProbeReadSide * GlassProbeReadSide * 4) { rgba[it % 4] }
      }
    }
    val start = shade.probe
    page = "Home"
    try {
      do {
        draw()
        if (shade.probe !== start && checkNotNull(shade.probe).readings > 0 && delivered < 0f) {
          delivered = pages.progress
        }
      } while (pages.isMoving)
    } finally { display.discardDisplayList() }
    println("AG8 MINIATURA presa=$taken consegna=$delivered letture=${shade.probe?.readings}")
    assertTrue(taken in 0f..0.5f && delivered > .5f)
    assertEquals(1, checkNotNull(shade.probe).readings)
    repeat(20) {
      tick()
      val row = tone("ritardo", home)
      assertTrue(row.same && !row.own && !row.onDark)
    }
  }

  @Test fun dissolvenzaInizialeSenzaAltriDati() {
    reduced = true
    home = white
    show()
    publish(catalog)
    repeat(40) { tick() }
    change("Home")
    publish(navy)
    repeat(3) { tick() }
    check(!arrivalFront() && pages.progress > 0f)
    publish(navy)
    val trip = settle("sfuma")
    val waiting = List(138) { tick(); tone("sfumaAttesa", home) }
    val all = trip.takeLast(4) + waiting
    println("AG8 SFUMA passi=${all.size} scuri=${all.count { it.onDark }} provvisori=${all.count { !it.same }}")
    assertTrue(all.count { !it.same } <= 1)
    assertTrue(waiting.all { it.same && !it.own && !it.onDark && it.alpha == 1f })
    assertNull(fluidStatusBarLightOver(shade))
    publish(home)
    repeat(2) { tick() }
    assertSame(control, shade.host)
  }

  @Test fun soloPartenzaEPoiArrivo() = earlyTrip()
  @Test fun soloPartenzaEPoiArrivoInverso() {
    catalog = white
    dark = true
    earlyTrip()
  }
  @Test fun soloPartenzaEPoiArrivoRidotto() {
    reduced = true
    earlyTrip()
  }

  private fun earlyTrip() {
    home = if (catalog == navy) white else navy
    val toDark = home == navy
    show()
    publish(catalog)
    repeat(40) { tick() }
    page = "H0"
    var travel = 0
    do { tick(); check(++travel < 100) } while (pages.isMoving)
    page = "Libreria"
    settle("ripristino")
    repeat(30) { tick() }
    val failures = mutableListOf<Int>()
    // O9, O10, O11: solo la partenza, poi anche la destinazione a un passo
    // dalla posa o a metà viaggio, sempre dentro la permanenza del filtro.
    for (k in listOf(0, 1, travel / 2)) {
      val source = shade.probe
      page = "H$k"
      var frame = 0
      do {
        tick()
        check(++frame < 100)
        if (frame == 2) {
          assertNotSame(source, shade.probe)
          assertFalse(arrivalFront())
          publish(catalog)
        }
        if (k > 0 && frame == travel - k) {
          assertTrue(arrivalFront())
          publish(home)
        }
      } while (pages.isMoving)
      val trip = checkNotNull(shade.probe)
      assertEquals(if (k == 0) 1 else 2, trip.readings)
      assertEquals(catalog == navy, trip.target.dark)
      val last = tone("ultimo$k", home)
      val waiting = List(20) { tick(); tone("attende$k", home) }
      assertNull(checkNotNull(shade.probe).stats)
      assertNull(fluidStatusBarLightOver(shade))
      publish(home)
      val after = List(20) { tick(); tone("letta$k", home) }
      val errors = (listOf(last) + waiting).count { it.onDark != toDark }
      val jump = kotlin.math.abs(after.first().green - waiting.last().green)
      println("AG8 PRESTO scuro=$toDark ridotto=$reduced k=$k letture=${trip.readings} " +
        "filtrato=${trip.target.dark} ultima=${trip.stats?.luminance} errati=$errors " +
        "verde=${waiting.last().green} salto=$jump provvisori=${waiting.count { !it.same }}")
      if (errors > 1 || jump >= 1f || waiting.any {
          it.onDark != toDark || it.own || it.same != (k == 0) || it.alpha != 1f || (it.color.green > .5f) != toDark
        }) failures += k
      assertTrue(after.all { it.same && it.own && it.onDark == toDark })
      page = "Libreria"
      assertEquals(catalog == navy, settle("torna$k").last().onDark)
      repeat(30) { tick() }
    }
    assertTrue("lettura iniziale trattenuta con k=$failures", failures.isEmpty())
  }

  @Test fun letturaNegliUltimiPassi() = lateTrip(listOf(1, 2, 3, 5, 7, 9, 12, 16))

  @Test fun letturaNegliUltimiPassiInversa() {
    catalog = white
    lateTrip(listOf(1, 5, 9))
  }

  @Test fun letturaNegliUltimiPassiRidotta() {
    reduced = true
    lateTrip(listOf(2, 5))
  }

  private fun lateTrip(offsets: List<Int>) {
    home = if (catalog == navy) white else navy
    val toDark = home == navy
    show()
    publish(catalog)
    repeat(40) { tick() }
    // Misura la durata sullo stesso clock e usa per ogni consegna una pagina mai letta.
    page = "H0"
    var travel = 0
    do { tick(); check(++travel < 100) } while (pages.isMoving)
    page = "Libreria"
    settle("baseBlu")
    repeat(30) { tick() }
    val errors = mutableListOf<Int>()
    for (k in offsets) {
      page = "H$k"
      var frame = 0
      var atFront = false
      do {
        tick()
        check(++frame < 100)
        if (frame == travel - k) {
          assertEquals(FluidPageMove.Peer, pages.kind)
          atFront = arrivalFront()
          publish(home)
          assertEquals(toDark, checkNotNull(shade.probe).target.dark)
        }
      } while (pages.isMoving)
      val last = tone("fine$k", home)
      val wait = List(20) { tick(); tone("ferma$k", home) }
      assertNull(checkNotNull(shade.probe).stats)
      assertNull(fluidStatusBarLightOver(shade))
      publish(home)
      val read = List(20) { tick(); tone("propria$k", home) }
      val wrong = wait.count { it.onDark != toDark || it.body != (if (toDark) 1f else 0f) ||
        (it.color.green > .5f) != toDark || it.alpha != 1f }
      val jump = kotlin.math.abs(read.first().green - wait.last().green)
      println("AG7 ULTIMI k=$k scuro=$toDark ridotto=$reduced viaggio=$travel " +
        "prima=${last.body} attesa=${wait.first().body} errati=$wrong salto=$jump")
      if (wrong > 0 || jump >= 1f) errors += k
      assertTrue(wait.all { !it.own && it.same != atFront && it.reads == 0 })
      assertTrue(read.all { it.same && it.own && it.onDark == toDark && it.alpha == 1f })
      page = "Libreria"
      settle("rientro$k")
      repeat(30) { tick() }
    }
    assertTrue("giro incompleto con k=$errors", errors.isEmpty())
  }

  @Test fun ultimaLetturaFraLeSoglie() = stripDecision(split = false)
  @Test fun ultimaLetturaACavallo() = stripDecision(split = true)

  private fun stripDecision(split: Boolean) {
    show()
    publish(catalog)
    repeat(40) { tick() }
    change("Home")
    publish(navy)
    while (!arrivalFront()) { tick(); check(pages.isMoving) }
    val trip = checkNotNull(shade.probe)
    // La media del campo misto è scura. Per i tre settori della striscia,
    // a cavallo fra chiaro e scuro, la regola del gruppo sceglie il tema.
    val stats = if (split) glassProbeStatsOfRegion(Rect(0f, 0f, 16f, 16f),
      colorAt = { if (it.center.x > 11f) white else navy }) else glassProbeUniformStats(Color(0xff808080))
    assertEquals(split, stats.luminance < trip.filter.darkBelow)
    trip.publish(SystemClock.uptimeMillis(), stats)
    val end = settle("treZone").last()
    println("AG8 ZONE miste=$split media=${stats.luminance} filtrato=${trip.target.dark} " +
      "scuro=${end.onDark} provvisorio=${!end.same}")
    assertTrue(trip.target.dark)
    assertFalse(end.onDark || end.own)
    assertEquals(split, !end.same)
    assertNull(fluidStatusBarLightOver(shade))
    assertNull(checkNotNull(shade.probe).stats)
  }

  @Test fun strisciaScorsaFiltrataInScuro() {
    dark = true
    catalog = white
    scrolledArrival(measureTrip = true, early = true)
  }

  @Test fun strisciaScorsaFiltrata() {
    home = white
    scrolledArrival(measureTrip = true, early = true)
  }

  @Test fun strisciaScorsa() = scrolledArrival(measureTrip = true)
  @Test fun strisciaScorsaSenzaLettura() = scrolledArrival(measureTrip = false)
  @Test fun strisciaScorsaInScuro() {
    dark = true
    home = white
    scrolledArrival(measureTrip = true)
  }

  // Usa i parametri arrivati davvero all'effetto della striscia e il colore
  // del layout del titolo compatto. La traccia onShade osserva la sonda propria.
  private fun scrolledArrival(measureTrip: Boolean, early: Boolean = false) {
    scrolled = true
    val log = ReflectionHelpers.getStaticField<Lazy<Boolean>>(GlassFrameDiagnostics::class.java, "enabled\$delegate")
    val old = ReflectionHelpers.getField<Any>(log, "_value")
    ReflectionHelpers.setField(log, "_value", true)
    val display = RenderNode("striscia")
    val window = compose.activity.window.decorView
    fun draw() {
      display.setPosition(0, 0, window.width, window.height)
      val canvas = display.beginRecording()
      try { window.draw(canvas) } finally { display.endRecording() }
    }
    try {
      show()
      publish(catalog)
      repeat(40) { tick() }
      change("Home")
      if (early) publish(catalog)
      if (measureTrip) publishAtFront(home)
      var frames = 0
      while (pages.isMoving) { tick(); check(++frames < 100) }
      var count = ShadowLog.getLogsForTag("FluidGlassFrame").size
      var strip = ""
      fun stripSide(): Boolean {
        draw()
        val events = ShadowLog.getLogsForTag("FluidGlassFrame")
        // Se l'effetto non si ricostruisce restano gli ultimi parametri disegnati.
        events.drop(count).lastOrNull { " kind=scrollEdge " in it.msg && "top=true" in it.msg }?.let { strip = it.msg }
        count = events.size
        check("amount=1.0 " in strip) { strip }
        if (!dark) return strip.substringAfter("dark=").substringBefore(' ').toFloat() > .5f
        val rgb = strip.substringAfter("veil=#").substringBefore(' ').toLong(16)
        return ((rgb shr 8) and 255) < 128
      }
      var mismatches = 0
      var side = false
      repeat(24) {
        if (it > 0) tick()
        side = stripSide()
        val row = tone("striscia", home)
        if (side != row.onDark || side != (row.color.green > .5f)) mismatches++
      }
      val layouts = mutableListOf<TextLayoutResult>()
      compose.onAllNodesWithText("Home", useUnmergedTree = true).fetchSemanticsNodes().forEach { node ->
        if (SemanticsActions.GetTextLayoutResult in node.config) {
          node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        }
      }
      val title = layouts.first().layoutInput.style.color
      println("AG7 STRISCIA scuro=$dark misura=$measureTrip presto=$early intensita=${topAmount.value} " +
        "titolo=${title.green} comando=${ink.green} lato=$side divergenze=$mismatches effetto=$strip")
      assertEquals(1f, topAmount.value, .001f)
      assertTrue(title != Color.Unspecified)
      assertEquals(side, title.green > .5f)
      assertEquals(0, mismatches)
      assertEquals(if (measureTrip) home == navy else dark, side)
      publish(home)
      repeat(4) { tick(); draw() }
      assertEquals(home == navy, stripSide())
      assertSame(shade.host, control)
      assertEquals(home == navy, tone("scorsaLetta", home).onDark)
    } finally {
      display.discardDisplayList()
      ReflectionHelpers.setField(log, "_value", old)
    }
  }

  @Test fun sostituzioneDelFondalePrimaDellaMisura() {
    show()
    publish(catalog)
    repeat(40) { tick() }
    change("Home")
    publishAtFront(navy)
    settle("senzaMisura")
    val original = checkNotNull(shade.probe)
    assertTrue(tone("aspetto").onDark)
    replacement++
    repeat(4) { tick() }
    val nuova = tone("sorgenteNuova")
    assertNotSame(original, shade.probe)
    assertSame(control, shade.host)
    assertFalse(nuova.measured || nuova.onDark)
    assertNull(fluidStatusBarLightOver(shade))
    original.publish(SystemClock.uptimeMillis(), glassProbeUniformStats(navy))
    repeat(3) { tick() }
    assertNull(checkNotNull(shade.probe).stats)
    assertFalse(tone("scartata").onDark)
  }

  @Test fun cambioDiTemaPrimaDellaMisura() {
    show()
    publish(catalog)
    repeat(40) { tick() }
    change("Home")
    publishAtFront(navy)
    settle("senzaMisura")
    assertTrue(tone("aspetto").onDark)
    dark = true
    repeat(4) { tick() }
    assertTrue(shade.darkTheme)
    assertSame(shade.host, control)
    assertFalse(tone("temaNuovo").measured)
    assertNull(fluidStatusBarLightOver(shade))
    publish(white)
    repeat(4) { tick() }
    assertEquals(true, fluidStatusBarLightOver(shade))
    assertFalse(tone("temaLetto", white).onDark)
  }

  @Test fun sostituzioneACaldo() = replaceDestination(measureTrip = true)
  @Test fun sostituzioneACaldoSenzaLettura() = replaceDestination(measureTrip = false)

  private fun replaceDestination(measureTrip: Boolean) {
    show()
    publish(catalog)
    repeat(40) { tick() }
    page = "Home"
    repeat(4) { tick() }
    assertEquals(FluidPageMove.Peer, pages.kind)
    change("Archivio")
    if (measureTrip) publishAtFront(navy)
    val trip = settle("archivio")
    val probe = checkNotNull(shade.probe)
    assertFalse(probe.target.measured)
    assertNull(probe.stats)
    assertEquals("Archivio", pages.upper)
    if (measureTrip) assertTrue(trip.all { it.onDark && it.color.green > .8f })
    else assertTrue(trip.takeLast(3).all { it.same && !it.own && !it.onDark })
    page = "Libreria"
    val back = settle("rientro")
    assertTrue(back.takeLast(3).all { it.onDark && it.color.green > .8f })
    if (measureTrip) assertTrue(back.all { it.onDark && it.color.green > .8f })
    assertTrue(checkNotNull(shade.probe).target.measured)
    assertEquals(0, back.last().reads)
    // Archivio non ha mai letto. Una nuova visita deve ancora avere la sonda vuota.
    page = "Archivio"
    settle("secondaVisita")
    assertNull(checkNotNull(shade.probe).stats)
    assertNull(fluidStatusBarLightOver(shade))
    publish(white)
    repeat(4) { tick() }
    assertFalse(tone("archivioChiaro", white).onDark)
    page = "Libreria"
    settle("alBlu")
    assertTrue(tone("semeBlu").onDark)
    page = "Archivio"
    val restored = settle("alChiaro").last()
    assertTrue(restored.own && restored.same && !restored.onDark)
    assertEquals(0, restored.reads)
    assertEquals(glassProbeUniformStats(white), checkNotNull(shade.probe).stats)
  }

  @Test fun cambioDiLatoConComandoVisibile() = switchInk(toDark = false)
  @Test fun cambioDiLatoInverso() = switchInk(toDark = true)

  @Test fun movimentoRidotto() {
    reduced = true
    switchInk(toDark = false)
  }

  private fun switchInk(toDark: Boolean) {
    if (toDark) catalog = white else home = white
    sameCommands = true
    show()
    publish(catalog)
    repeat(45) { tick() }
    val first = change("Home")
    val rows = mutableListOf(first)
    val transient = shade.host
    publish(home)
    repeat(16) {
      tick()
      if (shade.host === transient) rows += tone("visibile", home)
    }
    val cross = rows.indexOfFirst { it.onDark == toDark }
    val flips = rows.zipWithNext().count { (a, b) -> a.onDark != b.onDark }
    println("AG5 VISIBILE ridotto=$reduced scuro=$toDark passi=${rows.size} primoCambio=$cross " +
      "cambi=$flips minimo=${rows.minOf { it.alpha }}")
    assertTrue(first.onDark != toDark && first.measured && first.reads == 0)
    assertTrue(rows.last().reads > 0 && rows.last().onDark == toDark)
    assertEquals(1, flips)
    rows.forEach {
      assertEquals(first.x, it.x, 1f)
      if (it.alpha > .1f) assertEquals(it.onDark, it.color.green > .5f)
    }
    if (reduced) {
      assertTrue(cross in 1..2)
      rows.forEach {
        assertEquals(1f, it.alpha, 0f)
        assertEquals(if (it.onDark) 1f else 0f, it.body, 0f)
      }
    } else {
      // La prima misura del composito avvia lo stesso giro dei piccoli. Lo zero della
      // legge è il fotogramma precedente al primo passo del corpo, a cadenza di 16 ms.
      val start = rows.indexOfFirst { it.body != first.body } - 1
      assertTrue(start in 1..3)
      val law = GlassFlipLaw()
      law.snap(first.onDark)
      law.turn(0L, toDark)
      rows.drop(start).forEachIndexed { index, row ->
        val ms = index * 16L
        assertEquals("corpo $ms", law.body(ms), row.body, .001f)
        assertEquals("lato $ms", GlassFlipLaw.inkOnDark(law.ink(ms)), row.onDark)
        assertEquals("inchiostro $ms", GlassFlipLaw.inkAlpha(law.ink(ms)), row.alpha, .001f)
      }
      assertTrue(rows.count { it.alpha < .1f } in 1..2)
      assertTrue(rows.last().alpha > .4f)
    }
    settle("fine")
    publish(home)
    repeat(60) { tick() }
    val end = tone("arrivata", home)
    assertEquals(toDark, end.onDark)
    assertEquals(1f, end.alpha, 0f)
  }

  @Test fun fondiOpposti() {
    chrome = true
    home = white
    show()
    publish(catalog)
    repeat(40) { tick() }
    assertSame(shade, librarySink.shade)
    val library = checkNotNull(shade.probe).stats
    assertNotNull(library)
    val before = tone("partenza")
    val first = change("Home")
    assertNull(librarySink.shade)
    assertNull(homeSink.shade)
    val transition = shade
    val time = compose.mainClock.currentTime
    publish(home)
    val rows = mutableListOf<Tone>()
    while (pages.isMoving) {
      tick()
      if (shade === transition) rows += tone("chiaro", home)
      check(rows.size < 60)
    }
    println("AG5 OPPOSTI tempo=${compose.mainClock.currentTime - time} primoLatoChiaro=${rows.indexOfFirst { !it.onDark }}")
    repeat(4) { tick() }
    assertSame(shade, homeSink.shade)
    val arrival = tone("home", home)
    assertFalse("La misura del viaggio non appartiene a Home", arrival.measured)
    assertNull(fluidStatusBarLightOver(homeSink.shade))
    publish(home)
    repeat(30) { tick() }
    assertEquals(true, fluidStatusBarLightOver(homeSink.shade))
    val reverse = change("Libreria")
    assertNull(homeSink.shade)
    assertNull(librarySink.shade)
    // Anche una lettura chiara del viaggio inverso non deve cambiare la memoria di Libreria.
    publish(home)
    settle("indietro")
    val end = tone("libreria")
    assertTrue(end.onDark && end.measured)
    assertSame(shade, librarySink.shade)
    assertEquals(false, fluidStatusBarLightOver(librarySink.shade))
    assertEquals(library, checkNotNull(shade.probe).stats)
    assertEquals(0, end.reads)
    assertTrue(before.onDark && first.onDark && first.measured)
    assertTrue(reverse.measured && !reverse.onDark)
    assertTrue(rows.isNotEmpty() && rows.last().reads > 0 && !rows.last().onDark)
  }
}

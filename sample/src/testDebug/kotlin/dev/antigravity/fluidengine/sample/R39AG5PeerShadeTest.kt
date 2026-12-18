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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveMaterial
import dev.antigravity.fluidengine.ui.glass.field.GlassRecipe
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

/** R39-AG5 · Corpo e inchiostro dei comandi della barra al cambio di fondale fra due pagine alla pari. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-420dpi", application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39AG5PeerShadeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val navy = Color(0xff192640)
  private val white = Color(0xffece9e8)
  private var page by mutableStateOf("Libreria")
  private var dark by mutableStateOf(false)
  private var home = navy
  private var catalog = navy
  private var sameCommands = false
  private var reduced = false
  private var empty = false
  private var chrome = false
  private lateinit var pages: FluidPageHostState
  private lateinit var shade: FluidScrollEdgeShade
  private var publications = 0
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
    val ground = rememberGlassBackdrop()
    val body = rememberGlassBackdrop()
    val bar = rememberCombinedGlassBackdrop(ground, body)
    val list = rememberLazyListState()
    val collapse = rememberFluidTitleCollapse(title, list)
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
            SideEffect { ink = color }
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

  private data class Tone(val host: Int, val measured: Boolean, val reads: Int, val onDark: Boolean,
    val body: Float, val green: Float, val alpha: Float, val color: Color, val x: Float)

  // Stessa decisione e ricetta del controllo ospitato. Il verde è il velo sul fondo
  // uniforme, non una lettura dei pixel finali dello shader (come in R6c3dDunaStepTest).
  private fun tone(label: String, background: Color = navy): Tone {
    val host = checkNotNull(shade.host)
    val m = host.fill(material)
    val r = glassRecipe(GlassRole.Interactive, 44f, 44f, darkSide = dark, adaptive = m, out = recipe, scratch = scratch)
    val v = r.veilColor
    val g = (v.green * v.alpha + background.green * (1f - v.alpha)) * 255f
    val seen = Tone(System.identityHashCode(host), m.measured, checkNotNull(shade.probe).readings,
      shade.inkOnDark, m.darkness, g, host.inkAlpha(), ink, accountX)
    println("AG5 $label t=${compose.mainClock.currentTime} page=$page kind=${pages.kind} host=${seen.host} " +
      "reads=${seen.reads} measured=${seen.measured} body=${seen.body} green=$g ink=${seen.onDark} " +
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

  @Test fun lettureAutomaticheERiposo() = automatic(returnEarly = true)
  @Test fun arrivoSulBlu() = automatic(returnEarly = false)
  @Test fun arrivoSulChiaro() {
    home = white
    automatic(returnEarly = false)
  }

  // Stesso percorso e stessi comandi nei due arrivi completi. Cambia solo il colore
  // restituito dal lettore. Nel rientro rapido cambiano anche i comandi.
  private fun automatic(returnEarly: Boolean) {
    sameCommands = !returnEarly
    val phase = if (returnEarly) "ritorno" else if (home == white) "chiaro" else "blu"
    var reading = navy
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
      val initial = tone("letta")
      assertTrue(initial.measured && initial.onDark && initial.reads > 0)
      val rows = mutableListOf<Tone>()
      page = "Home"
      reading = home
      repeat(8) { rows += draw("automatico") }
      assertEquals(FluidPageMove.Peer, pages.kind)
      if (returnEarly) page = "Libreria"
      repeat(30) { rows += draw("automatico") }
      assertFalse(pages.isMoving)
      if (returnEarly) {
        assertTrue(rows.all { it.onDark && it.measured })
      } else {
        val mixed = rows.filter { it.host != initial.host && it.host != rows.last().host }
        assertTrue(mixed.first().onDark)
        assertTrue(mixed.last().reads > 0)
        assertEquals(home == navy, mixed.last().onDark)
        assertEquals(home == white, mixed.any { it.alpha < .1f })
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
    } finally { display.discardDisplayList() }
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

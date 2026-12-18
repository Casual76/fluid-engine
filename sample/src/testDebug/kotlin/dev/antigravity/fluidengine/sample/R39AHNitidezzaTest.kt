@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.RenderNode
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.foundation.memory.FluidMemoryCategory
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.fluid.icons.Add
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.FormatListBulleted
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassStateDump
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.NativeGlassFinish
import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics as ResourceOptics
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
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
import org.robolectric.util.ReflectionHelpers

/**
 * R39-AH · Il corpo della coppia e dell'avatar ha il filo nel filtro. Sul banco a 420 dpi, con
 * altri due gruppi sulla pagina e 1,2 MB liberi, il filtro finiva a 228 × 160 su 916 × 643.
 * Sulla parte diritta del bordo il salto di un pixel scendeva da 47 livelli a 6.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h380dp-420dpi", application = CV05S25::class, shadows = [GlassBenchHeap::class])
class R39AHNitidezzaTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val diag = FluidGlassDiagnostics
  private val warm = diag.warmUpEnabled
  private val enabled = diag.enabled
  private lateinit var shaders: CV05GroupShaders
  private val target = RenderNode("AH")
  private lateinit var view: View
  private var taps = 0
  private var screen by mutableStateOf("Libreria")
  private var quality by mutableFloatStateOf(1f)
  private var held: AutoCloseable? = null

  @Before fun start() {
    diag.resetForTesting()
    diag.enabled = true
    diag.forceShaderVerdictsForTesting(true)
    diag.warmUpEnabled = false
    GlassStateDump.activateForTesting(true)
    shaders = CV05GroupShaders()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = R39GlassLegibilityBench::renderThumbnail
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    held?.close()
    target.discardDisplayList()
    shaders.close()
    GlassStateDump.activateForTesting(false)
    FluidGlassProbeDiagnostics.resetForTesting()
    diag.resetForTesting()
    diag.enabled = enabled
    diag.warmUpEnabled = warm
  }

  private fun reserve(room: Long) {
    val budget = FluidGlassResources.get(compose.activity).also { it.refresh() }.budget
    val glass = budget.usage(FluidMemoryCategory.GLASS)
    held = checkNotNull(budget.tryReserve(FluidMemoryCategory.GLASS, glass.limitBytes - glass.usedBytes - room))
  }

  @Composable private fun Avatar() {
    Box(Modifier.size(32.dp).drawBehind {
      drawCircle(Color(0xff174872))
      drawCircle(Color.White, 12f, center - Offset(0f, 12f))
      drawCircle(Color.White, 17f, center + Offset(0f, 18f))
    })
  }

  @Composable private fun Controls(page: GlassBackdropState) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
      FluidGlassButtonGroup(backdrop = page, size = FluidGlassSize.Compact, modifier = Modifier.size(91.43.dp, 45.71.dp)) {
        FluidGlassButtonGroupItem(FluidIcons.Add, "Aggiungi", onClick = {})
        FluidGlassButtonGroupItem(FluidIcons.FormatListBulleted, "Elenco", onClick = {})
      }
      FluidGlassIconButton(onClick = {}, size = 45.71.dp, backdrop = page) { Avatar() }
    }
  }

  private fun scene(groups: Int = 0, fontScale: Float = 1f, model: FluidGlassModel = FluidGlassModel.Liquid) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val level = rememberFluidGlassQuality { quality }
        CompositionLocalProvider(LocalFluidGlassQuality provides level, LocalFluidGlassModel provides model,
          LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
          FluidPageHost(stack = listOf(screen), onBack = {}, peer = { from, to ->
            if (from == to) 0 else if (to == "Libreria") 1 else -1
          }) { title ->
            val ground = rememberGlassBackdrop()
            val body = rememberGlassBackdrop()
            val collapse = rememberFluidTitleCollapse(title, rememberLazyListState())
            Box(Modifier.fillMaxSize()) {
              Box(Modifier.fillMaxSize().glassBackdropSource(ground).background(Color(0xffb0b0b0)))
              Column(Modifier.fillMaxSize().glassBackdropSource(body).padding(top = 120.dp)) {
                repeat(groups) {
                  FluidGlassContainer { Controls(ground) }
                  Spacer(Modifier.height(32.dp))
                }
              }
              FluidCollapsingTopBar(title, collapse, rememberCombinedGlassBackdrop(ground, body), toolbar = {
                if (title == "Libreria") {
                  button("nuova", FluidIcons.Add, "Aggiungi", onClick = { taps++ })
                  action("elenco", FluidIcons.FormatListBulleted, "Elenco") { listOf(FluidContextAction(label = "Elenco") {}) }
                }
                item("account", placement = FluidToolbarPlacement.PinnedTrailing, onClick = {}) { Avatar() }
              })
            }
          }
        }
      }
    }
    repeat(16) { frame() }
  }

  // Si controlla l'uscita realmente registrata. Durante l'ammissione il renderer può provare più scale.
  private fun controls() = ReflectionHelpers.getStaticField<Set<GlassStateDump.Probe>>(GlassStateDump::class.java, "probes")
    .filterIsInstance<GlassStateDump.Actionable>().filter {
      ReflectionHelpers.getField<Boolean>(it, "sampled") && ReflectionHelpers.getField<Any?>(it, "onDrawLight") === NativeGlassFinish
    }

  private fun frame(delay: Long = 8) {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(delay))
    compose.runOnUiThread {
      val view = compose.activity.window.decorView
      target.setPosition(0, 0, view.width, view.height)
      val canvas = target.beginRecording()
      try { view.draw(canvas) } finally { target.endRecording() }
    }
  }

  private fun checkOutput(label: String) {
    val nodes = controls()
    assertTrue("$label senza controlli", nodes.isNotEmpty())
    for (node in nodes) assertEquals(label, 1f, ReflectionHelpers.getField<Float>(node, "recordedScale"), 0f)
  }

  private fun edge(label: String) {
    val bitmap = R39GlassLegibilityBench.capture(compose.activity.window)
    try {
      val row = (0..9).map { bitmap.getPixel(765, it) shr 8 and 255 }
      assertTrue("$label filo e luce $row", row.max() >= 228 && row.zipWithNext().maxOf { it.second - it.first } >= 34)
    } finally { bitmap.recycle() }
  }

  @Test fun ilFiloRestaVisibileAnchePrimaDiRestituireIlCredito() {
    reserve(1_200_000L)
    scene(groups = 2)
    assertEquals(3, controls().size)
    frame(200)
    edge("sotto pressione")
    checkOutput("sotto pressione")
    held!!.close()
    held = null
    frame()
    edge("prima posa")
    frame(98)
    edge("senza tocco")
    frame(1100)
    frame()
    val count = diag.totalCaptures
    repeat(12) { frame() }
    assertEquals("a riposo", count, diag.totalCaptures)
  }

  @Test fun ilTondoVicinoRestaNitidoMentreTengoPremutoIlPiu() = press(3_200_000L, 930)
  @Test fun dopoUnToccoBreveNonRestaIlVetroRidotto() = press(600_000L, 85)
  @Test fun dopoUnaPressioneNonRestaIlVetroRidotto() = press(600_000L, 930)

  private fun press(room: Long, ms: Int) {
    reserve(room)
    scene(groups = 2)
    val finger = MaterialFinger(view)
    val at = Offset(704f, 60f)
    val scales = mutableListOf<Float>()
    fun sample() {
      frame(16)
      scales += controls().minOf { ReflectionHelpers.getField<Float>(it, "recordedScale") }
    }
    val edges = mutableListOf<Int>()
    // Il tondo non si muove. Il fianco inferiore della capsula, invece, scende sotto il dito.
    fun read(label: String, settled: Boolean = false): Int {
      val shot = R39GlassLegibilityBench.capture(compose.activity.window, File("build/ah-press/$room-$ms"), label)
      try {
        fun rim(x: Int) = (0..9).map { shot.getPixel(x, it) shr 8 and 255 }
        fun step(row: List<Int>) = row.zipWithNext().maxOf { it.second - it.first }
        val avatar = step(rim(975))
        // Premendo, la sommità supera y=0. Misura il bordo visibile dal fondo verso il centro.
        val group = step((145 downTo 110).map { shot.getPixel(765, it) shr 8 and 255 })
        edges += avatar
        edges += group
        if (settled) edges += step(rim(765))
        val bottom = (100..210).last { (shot.getPixel(765, it) shr 8 and 255) > 196 }
        println("AH $room $ms $label tondo=$avatar bordoInferiore=$group fondo=$bottom")
        return bottom
      } finally { shot.recycle() }
    }
    val rest = read("posa", settled = true)
    finger.down(at)
    repeat(ms / 16) { sample() }
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis((ms % 16).toLong()))
    val heldBottom = read("premuto")
    finger.up(at)
    repeat(62) { sample() }
    val settled = read("rilasciato", settled = true)
    assertEquals(1, taps)
    // Il credito rimane occupato. Lascia passare anche le riprove del registro senza altro input.
    val count = diag.totalCaptures
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(9_000))
    read("dopo10s", settled = true)
    val extra = diag.totalCaptures - count
    if (room == 3_200_000L) {
      finger.down(at)
      repeat(10) { sample() }
      val outside = Offset(320f, 254f)
      finger.move(outside)
      repeat(18) { sample() }
      val dragged = read("trascinato")
      finger.up(outside)
      repeat(48) { sample() }
      val back = read("ritorno", settled = true)
      assertTrue("il vetro segue il dito ($heldBottom → $dragged)", dragged > heldBottom)
      assertEquals(rest.toFloat(), back.toFloat(), 1f)
      assertEquals("fuori dalla capsula", 1, taps)
    }
    println("AH scale ${scales.groupingBy { it }.eachCount()} catture a riposo $extra")
    assertTrue("il vetro deve crescere ($rest → $heldBottom)", heldBottom > rest)
    assertEquals(rest.toFloat(), settled.toFloat(), 1f)
    assertTrue("bordo del vicino e del gruppo $edges", edges.all { it >= 34 })
    assertTrue("uscite ${scales.distinct()}", scales.all { it == 1f })
    assertEquals("catture a riposo", 0L, extra.toLong())
  }

  @Test fun classicMantieneIlProprioBordo() {
    scene(model = FluidGlassModel.Classic)
    assertTrue(controls().isEmpty())
    fun values(): List<Int> {
      val shot = R39GlassLegibilityBench.capture(compose.activity.window)
      return try { (0..9).map { shot.getPixel(765, it) shr 8 and 255 } } finally { shot.recycle() }
    }
    val start = values()
    assertTrue(start.max() - start.min() > 15)
    quality = .5f
    repeat(4) { frame() }
    quality = 1f
    frame(200)
    assertEquals(start, values())
  }

  @Test fun fraSchede() {
    screen = "Home"
    scene()
    reserve(600_000L)
    screen = "Libreria"
    quality = .5f
    var travel = false
    repeat(58) { i ->
      if (i == 7) compose.mainClock.advanceTimeBy(112)
      if (i == 18) quality = 1f
      frame(if (i == 7) 112 else 8)
      if (controls().isNotEmpty()) checkOutput("viaggio $i")
      travel = travel || controls().any { ReflectionHelpers.getField<Float>(it, "recordedSampleScale") in .01f..0.5f }
    }
    assertTrue("il viaggio riduce il campione", travel)
    checkOutput("arrivo")
    edge("arrivo")
  }

  @Test fun ilCampioneSiRiduceERecuperaSenzaTocco() {
    scene(groups = 2, fontScale = 2f)
    val state = FluidGlassResources.get(compose.activity).renderState(compose.activity.window)
    state.optics = ResourceOptics.Full
    repeat(2) {
      repeat(8) { i ->
        quality = .5f - i * .02f
        frame()
        checkOutput("qualità $quality")
      }
      assertTrue(controls().any { ReflectionHelpers.getField<Float>(it, "recordedSampleScale") == .5f })
      quality = 1f
      frame(98)
      checkOutput("posa")
      assertTrue(controls().all { ReflectionHelpers.getField<Float>(it, "recordedSampleScale") == 0f })
    }
  }

  @Test @Config(application = CV05Phone::class)
  fun ilProfiloLeggeroMantieneLaSagoma() {
    scene(groups = 2)
    checkOutput("A52")
    assertTrue(controls().all { ReflectionHelpers.getField<Float>(it, "recordedSampleScale") in .01f..0.25f })
  }
}

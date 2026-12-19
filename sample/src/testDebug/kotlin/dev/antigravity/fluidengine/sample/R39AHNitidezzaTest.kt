@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Region
import android.graphics.RenderNode
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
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
import dev.antigravity.fluidengine.ui.fluidphysics.FluidFormPresets
import dev.antigravity.fluidengine.ui.fluidphysics.FluidPhysicsState
import dev.antigravity.fluidengine.ui.fluidphysics.fluidPhysicsSurfaceInked
import dev.antigravity.fluidengine.ui.fluidphysics.rememberFluidPhysicsState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassFrameDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassStateDump
import dev.antigravity.fluidengine.ui.glass.backdrop.asAndroidRuntimeShader
import dev.antigravity.fluidengine.ui.glass.backdrop.directWindowTrim
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassBodyFallbackScope
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldGeometry
import dev.antigravity.fluidengine.ui.glass.field.GlassTravelCapture
import dev.antigravity.fluidengine.ui.glass.field.NativeGlassFinish
import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics as ResourceOptics
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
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
import org.robolectric.shadows.ShadowLog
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

  // R39-AH3 · Un ritorno prima che il piano abbia finito l'andata ingrandisce il nodo
  // della barra. A scala 1 il filtro precedente può lasciare fuori l'intero avatar.
  @Test @Config(qualifiers = "it-w411dp-h891dp-420dpi", application = CV05Phone::class)
  fun invertendoIlViaggioIlTondoMantieneIlVetroSuA52() = invert("a52")

  @Test @Config(qualifiers = "it-w411dp-h891dp-420dpi")
  fun invertendoIlViaggioIlTondoMantieneIlVetroSuS25() = invert("s25")

  @Test @Config(qualifiers = "it-w411dp-h891dp-420dpi", application = CV05Phone::class)
  fun ilRientroCopreAncheIlFondaleABande() = invert("bande", stripes = true)

  @Test @Config(qualifiers = "it-w411dp-h891dp-420dpi")
  fun ilFiloDelTondoRestaNitidoAnchePrimaDellaPosa() = invert("filo", sharp = true)

  @Test @Config(qualifiers = "it-w411dp-h891dp-420dpi")
  fun ilRientroABandeNonTrattieneUnSecondoCampione() = invert("filoBande", stripes = true, sharp = true, room = 3_200_000L)

  @Test @Config(qualifiers = "it-w411dp-h891dp-420dpi")
  fun ilRientroConMargineDiGrigliaMantieneIlFilo() = invert("margine", sharp = true, ms = 178)

  private fun invert(
    name: String, stripes: Boolean = false, sharp: Boolean = false, room: Long = 600_000L, ms: Int = 128,
  ) {
    reserve(room)
    compose.setContent {
      FluidTheme(remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(LocalFluidGlassModel provides FluidGlassModel.Liquid,
          LocalFluidGlassQuality provides rememberFluidGlassQuality { quality }) {
          FluidPageHost(stack = listOf(screen), onBack = {}, peer = { from, to ->
            if (from == to) 0 else if (to == "Libreria") 1 else -1
          }) { title ->
            val ground = rememberGlassBackdrop()
            val body = rememberGlassBackdrop()
            val lazy = rememberLazyListState()
            val collapse = rememberFluidTitleCollapse(title, lazy)
            Box(Modifier.fillMaxSize()) {
              Box(Modifier.fillMaxSize().glassBackdropSource(ground).drawBehind {
                drawRect(if (stripes) Color(0xff192640) else Color(0xffb0b0b0))
                if (stripes) {
                  drawRect(Color(0xffffefac), Offset(668f, 0f), Size(116f, size.height))
                  drawCircle(Color(0xff00bcdc), 53f, Offset(824f, 113f))
                  for (x in 500..1060 step 14) drawRect(Color.White.copy(alpha = .45f), Offset(x.toFloat(), 20f), Size(5f, 75f))
                }
              })
              CompositionLocalProvider(LocalFluidCanvasBackdrop provides ground) {
                LazyColumn(Modifier.fillMaxSize().glassBackdropSource(body), state = lazy,
                  contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 124.dp),
                  verticalArrangement = Arrangement.spacedBy(14.dp)) {
                  items(2) { k ->
                    FluidListGroup(glass = true) { repeat(2) { FluidListRow("Gruppo $k riga $it", "Esempio") } }
                  }
                  item { Spacer(Modifier.height(730.dp)) }
                }
              }
              FluidCollapsingTopBar(title, collapse, rememberCombinedGlassBackdrop(ground, body), toolbar = {
                if (title == "Libreria") {
                  button("nuova", FluidIcons.Add, "Aggiungi", onClick = {})
                  action("elenco", FluidIcons.FormatListBulleted, "Elenco") { listOf(FluidContextAction(label = "Elenco") {}) }
                }
                item("account", placement = FluidToolbarPlacement.PinnedTrailing, onClick = {}) { Avatar() }
              })
            }
          }
        }
      }
    }
    val missing = mutableListOf<String>()
    var direct = 0
    fun read(label: String) {
      val shot = R39GlassLegibilityBench.capture(compose.activity.window, File("build/ah3/$name"), label)
      try {
        // Punto sotto la foto, ancora all'interno del vetro. Il fondo è uniforme su questa riga
        // attorno al tondo anche nella variante con bande.
        val green = shot.getPixel(975, 113) shr 8 and 255
        if (sharp && !stripes && (label == "passo24" || label == "passo26")) {
          // A questi passi la foto è già centrata. La luce è in basso, l'ombra a destra.
          val peak = (112..126).maxOf { shot.getPixel(975, it) shr 8 and 255 }
          val side = (1027..1045).map { shot.getPixel(it, 60) shr 8 and 255 }
          val jump = side.zipWithNext().maxOf { it.first - it.second }
          if (peak < 235 || jump < 35) missing += "$label luce $peak, salto $jump"
        }
        val background = if (stripes) 38 else 176
        println("AH3 $name $label verde=$green fondo=$background")
        if (shot.getPixel(975, 113) ushr 24 != 255 || kotlin.math.abs(green - background) < 4) missing += label
      } finally { shot.recycle() }
    }
    repeat(18) { frame(16) }
    read("inizio")
    screen = "Home"
    repeat(ms / 16) { frame(16) }
    val rest = (ms % 16).toLong()
    if (rest > 0) {
      compose.mainClock.advanceTimeBy(rest, ignoreFrameDuration = true)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(rest))
    }
    screen = "Libreria"
    val shots = setOf(2, 6, 9, 12, 16, 20, 24, 26, 27, 40, 55)
    repeat(56) { step ->
      frame(16)
      for (node in controls()) {
        val layer = ReflectionHelpers.getField<GraphicsLayer>(node, "graphicsLayer")
        val body = ReflectionHelpers.getField<GlassBodyFallbackScope>(node, "effectScope").fallbackBody?.inputs?.body ?: continue
        if (!ReflectionHelpers.getField<Boolean>(node, "replay") || layer.renderEffect == null) continue
        if (sharp) {
          val scale = ReflectionHelpers.getField<Float>(node, "recordedScale")
          if (scale != 1f) missing += "passo $step scala $scale"
          val travel = ReflectionHelpers.getField<GlassTravelCapture?>(node, "recordedPipeline")
          val expected = if (ms == 178) IntSize(662, 195) else IntSize(646, 198)
          if (travel?.travelling == true && layer.size == expected) {
            val sample = ReflectionHelpers.getField<GraphicsLayer>(travel, "sample")
            assertEquals("campione ancora vivo", 1, sample.size.width * sample.size.height)
            assertNull(sample.renderEffect)
            assertEquals(CompositingStrategy.Auto, sample.compositingStrategy)
            direct++
          }
        }
        for (i in 0 until body.count) {
          val at = i * GlassFieldGeometry.FloatsPerPiece
          val x = body.rects[at] - layer.topLeft.x
          val y = body.rects[at + 1] - layer.topLeft.y
          val w = body.rects[at + 2]
          val h = body.rects[at + 3]
          if (x < w || y < h || x + w > layer.size.width || y + h > layer.size.height) {
            missing += "passo $step pezzo $i fuori da ${layer.size}"
          }
        }
      }
      if (step in shots) read("passo$step")
    }
    frame(200)
    read("posa")
    checkOutput("arrivo")
    assertTrue("$name vetro scoperto $missing", missing.isEmpty())
    if (sharp) assertTrue("manca il tratto in viaggio senza campione", direct > 0)
  }

  @Test fun ilMargineDiGrigliaRispettaLoStrideELeFrazioni() {
    val region = IntRect(320, 320, 912, 448)
    fun trim(right: Float, bottom: Float) =
      directWindowTrim(region, Rect(334.2f, 333.9f, right, bottom), 35)

    // 672 × 195 × 8, oppure 656 × 198 × 8 se manca spazio sul fondo.
    assertEquals(IntSize(0, 3), trim(902.67f, 437.03f))
    assertEquals(IntSize(0, 3), trim(903.67f, 438.03f))
    assertEquals(IntSize(0, 3), trim(912f, 445f))
    assertEquals(IntSize(6, 0), trim(906f, 445.001f))
    assertEquals(IntSize.Zero, trim(906.001f, 445.001f))
    assertEquals(IntSize.Zero, trim(912f, 448f))

    // AH10 · Il taglio esistente non ha la precedenza sulla copertura.
    fun repeatTrim(right: Float, bottom: Float) = directWindowTrim(
      region, Rect(334.2f, 333.9f, right, bottom), 35, preferColumns = true,
    )
    assertEquals(IntSize(6, 0), repeatTrim(902.67f, 437.03f))
    assertEquals(IntSize(6, 0), repeatTrim(906f, 445f))
    assertEquals(IntSize(0, 3), repeatTrim(906.001f, 445f))
    assertEquals(IntSize.Zero, repeatTrim(906.001f, 445.001f))

    // 512 × 256 × 8 è esattamente il limite. Un pixel in meno a destra
    // non salva un blocco. Una riga intera in meno invece basta.
    val exact = IntRect(0, 0, 512, 256)
    assertEquals(IntSize.Zero, directWindowTrim(exact, Rect(0f, 0f, 511f, 255.001f), 0))
    assertEquals(IntSize(0, 1), directWindowTrim(exact, Rect(0f, 0f, 511f, 255f), 0))
    assertEquals(IntSize.Zero, directWindowTrim(exact.copy(bottom = 255), Rect(0f, 0f, 490f, 245f), 0))
  }

  @Test @Config(qualifiers = "it-w411dp-h891dp-420dpi")
  fun laGrigliaCedeSoloLeRigheNecessarieAlViaggio() = grid(600_000L, IntSize(662, 195))

  @Test @Config(qualifiers = "it-w411dp-h891dp-420dpi")
  fun senzaRigheLibereLaGrigliaCedeSoloLeColonneNecessarie() = grid(1_330_559L, IntSize(656, 198), bottom = 444.75f)

  @Test @Config(qualifiers = "it-w411dp-h891dp-420dpi")
  fun aCreditoEsattoRestanoLaGrigliaInteraEIlCampione() = grid(1_330_560L, IntSize(662, 198))

  @Test @Config(qualifiers = "it-w411dp-h891dp-420dpi")
  fun ilTaglioGiaRegistratoNonOscillaAllaSoglia() = grid(600_000L, IntSize(662, 195), jitter = true)

  // Uscita 662 × 198 più campione 331 × 99. La sagoma viva si deforma anche
  // di frazioni di pixel durante la corsa. La finestra deve restare stabile.
  private fun grid(room: Long, expected: IntSize, bottom: Float = 432f, jitter: Boolean = false) {
    reserve(room)
    val envelope = Rect(200f, 260f, 836f, 432f)
    lateinit var state: FluidPhysicsState
    compose.setContent {
      FluidTheme(remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val page = rememberGlassBackdrop()
        val exported = rememberGlassBackdrop()
        val copy = checkNotNull(exported.layerBackdrop)
        SideEffect { copy.onDemand = false }
        state = rememberFluidPhysicsState(FluidFormPresets.capsule(envelope))
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().glassBackdropSource(page).drawBehind {
            drawRect(Color(0xff192640))
            drawRect(Color(0xffffefac), Offset(730f, 0f), Size(116f, size.height))
          })
          Box(Modifier.size(390.dp, 320.dp).fluidPhysicsSurfaceInked(
            state, page, GlassDefaults.controlTint(), role = GlassRole.Interactive,
            optics = GlassDefaults.buttonOptics(), ink = null, exports = exported,
            planeJourney = true, travelBounds = envelope.copy(bottom = bottom),
          ))
          Box(Modifier.offset(y = 360.dp).size(390.dp, 320.dp).drawBehind { drawLayer(copy.graphicsLayer) })
        }
      }
    }
    repeat(16) { frame(16) }
    val node: Any = controls().single()
    val layer = ReflectionHelpers.getField<GraphicsLayer>(node, "graphicsLayer")
    val travel = ReflectionHelpers.getField<GlassTravelCapture>(node, "recordedPipeline")
    val sample = ReflectionHelpers.getField<GraphicsLayer>(travel, "sample")
    val start = diag.totalCaptures
    repeat(12) { i ->
      state.snapTo(FluidFormPresets.capsule(envelope.copy(left = 240f + i * 4f, right = 832f + i % 2)))
      frame(16)
      assertEquals(1f, ReflectionHelpers.getField<Float>(node, "recordedScale"), 0f)
      assertEquals(35f, ReflectionHelpers.getField<Float>(node, "layerPadding"), 0f)
      assertEquals(IntOffset(189, 253), layer.topLeft)
      assertEquals(expected, layer.size)
      assertNotNull(layer.renderEffect)
      if (expected == IntSize(662, 198)) {
        assertEquals(IntSize(331, 99), sample.size)
        assertNotNull(sample.renderEffect)
        assertEquals(CompositingStrategy.Offscreen, sample.compositingStrategy)
      } else {
        assertEquals(IntSize(1, 1), sample.size)
        assertNull(sample.renderEffect)
        assertEquals(CompositingStrategy.Auto, sample.compositingStrategy)
      }
    }
    assertEquals(start, diag.totalCaptures)
    val photo = R39GlassLegibilityBench.capture(compose.activity.window)
    try {
      for (y in 324..370) for (x in 720..806) {
        assertEquals(photo.getPixel(x, y), photo.getPixel(x, y + 945))
      }
      assertNotEquals(photo.getPixel(600, 346), photo.getPixel(790, 346))
    } finally { photo.recycle() }
    repeat(24) { frame(16) }
    assertEquals(start, diag.totalCaptures)
    if (!jitter) return

    fun pose(right: Float, bottom: Float): IntSize {
      state.snapTo(FluidFormPresets.capsule(envelope.copy(right = right, bottom = bottom)))
      // Un passo per pubblicare la forma e uno per disegnarla.
      repeat(2) { frame(16) }
      assertEquals(1f, ReflectionHelpers.getField<Float>(node, "recordedScale"), 0f)
      assertEquals(IntOffset(189, 253), layer.topLeft)
      assertEquals(35f, ReflectionHelpers.getField<Float>(node, "layerPadding"), 0f)
      return layer.size
    }
    // A 442,501 px servono le tre righe sul fondo. A 442,499 px si possono cedere.
    // In entrambe le pose avanzano sei colonne a destra.
    assertEquals(IntSize(662, 195), pose(838f, 442.499f))
    assertEquals(IntSize(656, 198), pose(838f, 442.501f))
    val once = diag.totalCaptures
    val windows = List(16) { i -> pose(838f, if (i % 2 == 0) 442.499f else 442.501f) }
    assertEquals("non registrare di nuovo il fondale", once, diag.totalCaptures)
    assertTrue("taglio instabile: $windows", windows.all { it == IntSize(656, 198) })
    // La finestra a colonne diventa stretta: se tornano sufficienti le righe, usale.
    assertEquals(IntSize(662, 195), pose(839.501f, 442.499f))
    val end = diag.totalCaptures
    assertEquals(once + 1, end)
    repeat(24) { frame(16) }
    assertEquals(end, diag.totalCaptures)
  }

  // Una stessa superficie entra nella via diretta, cambia origine a parità di misura,
  // poi torna al campione separato. Anche l'export deve tornare al materiale iniziale.
  @Test @Config(qualifiers = "it-w411dp-h891dp-420dpi")
  fun ilViaggioRipristinaIlCampioneQuandoLaFinestraSiRestringe() {
    reserve(600_000L)
    val small = Rect(350f, 260f, 650f, 432f)
    val wide = Rect(200f, 260f, 820f, 432f)
    lateinit var state: FluidPhysicsState
    compose.setContent {
      FluidTheme(remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val page = rememberGlassBackdrop()
        val exported = rememberGlassBackdrop()
        val copy = checkNotNull(exported.layerBackdrop)
        SideEffect { copy.onDemand = false }
        state = rememberFluidPhysicsState(FluidFormPresets.capsule(small))
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().glassBackdropSource(page).drawBehind {
            drawRect(Color(0xff192640))
            drawRect(Color(0xffffefac), Offset(440f, 0f), Size(116f, size.height))
          })
          Box(Modifier.size(390.dp, 320.dp).fluidPhysicsSurfaceInked(
            state, page, GlassDefaults.controlTint(), role = GlassRole.Interactive,
            optics = GlassDefaults.buttonOptics(), ink = null, exports = exported,
            planeJourney = true, travelBounds = small,
          ))
          Box(Modifier.offset(y = 360.dp).size(390.dp, 320.dp).drawBehind { drawLayer(copy.graphicsLayer) })
        }
      }
    }
    repeat(16) { frame(16) }
    val node = controls().single()
    val layer = ReflectionHelpers.getField<GraphicsLayer>(node, "graphicsLayer")
    val travel = ReflectionHelpers.getField<GlassTravelCapture>(node, "recordedPipeline")
    val sample = ReflectionHelpers.getField<GraphicsLayer>(travel, "sample")
    fun read(label: String, direct: Boolean): Int {
      repeat(3) { frame(16) }
      assertSame(label, travel, ReflectionHelpers.getField<Any>(node, "recordedPipeline"))
      assertEquals(label, 1f, ReflectionHelpers.getField<Float>(node, "recordedScale"), 0f)
      assertNotNull(label, layer.renderEffect)
      if (direct) {
        assertEquals(label, 1, sample.size.width * sample.size.height)
        assertNull(label, sample.renderEffect)
        assertEquals(label, CompositingStrategy.Auto, sample.compositingStrategy)
      } else {
        assertTrue(label, sample.size.width > 1)
        assertNotNull(label, sample.renderEffect)
        assertEquals(label, CompositingStrategy.Offscreen, sample.compositingStrategy)
      }
      val image = R39GlassLegibilityBench.capture(compose.activity.window)
      try {
        val original = image.getPixel(500, 346)
        val copy = image.getPixel(500, 1291)
        assertEquals(label, original, copy)
        return copy
      } finally { image.recycle() }
    }
    val first = read("prima", false)
    repeat(2) {
      state.snapTo(FluidFormPresets.capsule(wide))
      read("larga", true)
      val origin = layer.topLeft
      val size = layer.size
      val count = diag.totalCaptures
      state.snapTo(FluidFormPresets.capsule(wide.translate(16f, 0f)))
      read("spostata", true)
      assertEquals(size, layer.size)
      assertEquals(16, layer.topLeft.x - origin.x)
      assertEquals(count + 1, diag.totalCaptures)
      state.snapTo(FluidFormPresets.capsule(small))
      assertEquals(first, read("ritorno", false))
    }
    val settled = diag.totalCaptures
    repeat(12) { frame(16) }
    assertEquals(settled, diag.totalCaptures)

    // La finestra richiesta supera il limite con il margine e la griglia. La vecchia
    // copre ancora la forma. Non perdere il filtro aspettando la lettura del registro.
    state.snapTo(FluidFormPresets.capsule(wide))
    read("di nuovo larga", true)
    val previousSize = layer.size
    val resources = FluidGlassResources.get(compose.activity)
    val now = android.os.SystemClock.elapsedRealtimeNanos()
    ReflectionHelpers.setField(resources, "allocationReadingAtNs", now - 2_000_000_000L)
    state.snapTo(FluidFormPresets.capsule(wide.copy(left = 192f, right = 828f)))
    frame(16)
    assertEquals("AwaitReading", ReflectionHelpers.getField<Any>(node, "lastAdmission").toString())
    assertTrue(ReflectionHelpers.getField<Boolean>(node, "replay"))
    assertEquals(previousSize, layer.size)
    assertNotNull(layer.renderEffect)
    assertEquals(1, sample.size.width * sample.size.height)
    assertNull(sample.renderEffect)
    assertEquals(CompositingStrategy.Auto, sample.compositingStrategy)
    repeat(8) { frame(16) }
    assertTrue(ReflectionHelpers.getField<Boolean>(node, "sampled"))
    assertNotNull(sample.renderEffect)
    assertEquals(CompositingStrategy.Offscreen, sample.compositingStrategy)
  }

  // Un campo in viaggio che deve ritagliare il filtro. Rimane spazio anche per
  // l'ombra esterna sui quattro lati, compresi gli angoli.
  private fun shadowNode(ancestor: Modifier = Modifier, ground: Color = Color(0xff192640)): Any {
    reserve(600_000L)
    val slab = Rect(200f, 260f, 820f, 432f)
    compose.setContent {
      FluidTheme(remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val page = rememberGlassBackdrop()
        val state = rememberFluidPhysicsState(FluidFormPresets.capsule(slab))
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().glassBackdropSource(page).background(ground))
          Box(Modifier.size(390.dp, 320.dp).then(ancestor)) {
            Box(Modifier.fillMaxSize().fluidPhysicsSurfaceInked(
              state, page, GlassDefaults.controlTint(), role = GlassRole.Interactive,
              optics = GlassDefaults.buttonOptics(), ink = null, planeJourney = true, travelBounds = slab,
            ))
          }
        }
      }
    }
    repeat(16) { frame(16) }
    return controls().single()
  }

  // La matrice appartiene al disegno del padre e può cambiare senza che il figlio
  // venga registrato di nuovo. Sui tratti diritti l'ombra deve restare continua.
  @Test fun ilPadreRuotaDopoLaRegistrazioneDelFiglio() = checkParentShadow(0f)

  @Test fun ilPadreDisegnaGiaRuotatoAlPrimoPasso() = checkParentShadow(.001f)

  private fun checkParentShadow(initial: Float) {
    var angle by mutableFloatStateOf(initial)
    var shift by mutableFloatStateOf(if (initial == 0f) 0f else .5f)
    var clipped by mutableStateOf(false)
    var parentDraws = 0
    val node = shadowNode(Modifier.drawWithContent {
      parentDraws++
      drawContext.canvas.save()
      try {
        if (clipped) drawContext.canvas.clipRect(230f, 190f, 770f, 520f)
        drawContext.canvas.translate(shift, shift)
        rotate(angle, Offset(509.3f, 339.7f)) { this@drawWithContent.drawContent() }
      } finally { drawContext.canvas.restore() }
    }.graphicsLayer {}, Color.White)
    val captures = diag.totalCaptures
    val draws = ReflectionHelpers.getField<Int>(node, "debugDraws")
    val before = parentDraws
    for (clip in listOf(false, true)) for (degrees in listOf(initial, .001f, 0f, -.001f, 0f)) {
      clipped = clip
      shift = .5f
      angle = degrees
      repeat(2) { frame(16) }
      assertSame(node, controls().single())
      assertEquals(captures, diag.totalCaptures)
      assertEquals(draws, ReflectionHelpers.getField<Int>(node, "debugDraws"))
      val image = pixels(target)
      try {
        for (x in 330..700) {
          assertEquals("angolo $degrees, x=$x sopra", 0xfff8f8f8.toInt(), image.getPixel(x, 253))
          assertEquals("angolo $degrees, x=$x sotto", 0xfff4f4f4.toInt(), image.getPixel(x, 451))
        }
      } finally { image.recycle() }
    }
    assertTrue("il padre deve ridisegnarsi", parentDraws > before)
  }

  private fun pixels(node: RenderNode): Bitmap {
    val render = android.graphics.HardwareRenderer::class.java.getDeclaredMethod(
      "createHardwareBitmap", RenderNode::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
    )
    val hw = render.invoke(null, node, 1024, 840) as Bitmap
    return try { checkNotNull(hw.copy(Bitmap.Config.ARGB_8888, false)) } finally { hw.recycle() }
  }

  // Il ramo di export registra l'esclusione originale. Si riusano entrambe le liste
  // cambiando solo la matrice del padre. La trama fa emergere gli errori di fase.
  @Test fun laTramaRegistrataCoincideConLEsportazione() {
    val node = shadowNode()
    val body = checkNotNull(ReflectionHelpers.getField<GlassBodyFallbackScope>(node, "effectScope").fallbackBody)
    val method = node.javaClass.getDeclaredMethod("drawBackdropLayer", DrawScope::class.java, Boolean::class.javaPrimitiveType)
    method.isAccessible = true
    val pattern = Bitmap.createBitmap(127, 83, Bitmap.Config.ARGB_8888)
    for (x in 0 until pattern.width) for (y in 0 until pattern.height) {
      pattern.setPixel(x, y, android.graphics.Color.argb(76 + (x * 19 + y * 13) % 103, x * 2, y * 3, (x * 23 + y * 19) % 255))
    }
    val repeat = android.graphics.Shader.TileMode.REPEAT
    val brush = androidx.compose.ui.graphics.ShaderBrush(android.graphics.BitmapShader(pattern, repeat, repeat))
    val original = ReflectionHelpers.getField<Any?>(body, "brush")
    val key = ReflectionHelpers.getField<Any?>(body, "brushShader")
    val captures = diag.totalCaptures
    val children = List(2) { RenderNode("ombra-$it").apply { setPosition(0, 0, 1024, 840) } }
    try {
      ReflectionHelpers.setField(body, "brushShader", body.shader)
      ReflectionHelpers.setField(body, "brush", brush)
      for ((i, child) in children.withIndex()) {
        val canvas = child.beginRecording()
        try {
          assertTrue(canvas.isHardwareAccelerated)
          CanvasDrawScope().draw(Density(2.625f), LayoutDirection.Ltr, Canvas(canvas), Size(1024f, 840f)) {
            method.invoke(node, this, i == 1)
          }
        } finally { child.endRecording() }
      }
      fun replay(child: RenderNode, angle: Float): Bitmap {
        val parent = RenderNode("padre").apply { setPosition(0, 0, 1024, 840) }
        val canvas = parent.beginRecording()
        canvas.translate(.5f, -.5f)
        canvas.rotate(angle, 509.3f, 339.7f)
        canvas.drawRenderNode(child)
        parent.endRecording()
        return try { pixels(parent) } finally { parent.discardDisplayList() }
      }
      for (angle in listOf(0f, .001f, -.001f, .25f, 17.25f, 0f)) {
        val screen = replay(children.first(), angle)
        val export = replay(children.last(), angle)
        try {
          assertNotEquals(0, screen.getPixel(510, 194) ushr 24)
          assertTrue("rigioco a $angle gradi", screen.sameAs(export))
        } finally {
          screen.recycle()
          export.recycle()
        }
      }
      assertEquals(captures, diag.totalCaptures)
    } finally {
      children.forEach { it.discardDisplayList() }
      ReflectionHelpers.setField(body, "brush", original)
      ReflectionHelpers.setField(body, "brushShader", key)
      pattern.recycle()
    }
  }

  @Test fun lOmbraEsternaCopreGliAngoliUnaVoltaSola() {
    val node = shadowNode()
    val layer = ReflectionHelpers.getField<GraphicsLayer>(node, "graphicsLayer")
    val scope = ReflectionHelpers.getField<GlassBodyFallbackScope>(node, "effectScope")
    val body = checkNotNull(scope.fallbackBody)
    val program = checkNotNull(body.shader).asAndroidRuntimeShader()
    val reach = checkNotNull(body.inputs).shadowReach
    val scale = ReflectionHelpers.getField<Float>(node, "layerScale")
    assertEquals(1f, scale, 0f)
    assertTrue(reach > 0f && layer.size.width > 0 && layer.size.height > 0)
    val x = layer.topLeft.x.toFloat()
    val y = layer.topLeft.y.toFloat()
    val r = x + layer.size.width
    val b = y + layer.size.height
    val clips = mutableListOf<Pair<Region.Op, Rect>>()
    var used = 0
    val draws = mutableListOf<Rect>()
    val tint = Paint().apply { color = 0x80000000.toInt() }
    val bitmap = Bitmap.createBitmap(1024, 840, Bitmap.Config.ARGB_8888)
    val canvas = object : android.graphics.Canvas(bitmap) {
      @Suppress("DEPRECATION")
      override fun clipRect(left: Float, top: Float, right: Float, bottom: Float, op: Region.Op): Boolean {
        clips += op to Rect(left, top, right, bottom)
        return super.clipRect(left, top, right, bottom, op)
      }

      override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) {
        if (paint.shader === program) {
          assertTrue("il pennello Compose conserva il dithering", paint.isDither)
          used = clips.size
          draws += Rect(left, top, right, bottom)
          super.drawRect(left, top, right, bottom, tint)
        }
      }
    }
    try {
      val method = node.javaClass.getDeclaredMethod("drawBackdropLayer", DrawScope::class.java, Boolean::class.javaPrimitiveType)
      method.isAccessible = true
      val before = diag.totalCaptures
      // Qui si verificano anche le coordinate dei comandi. Il percorso del nodo su
      // RenderNode è verificato dai due antenati e dalla diagnostica di glassOuterShadow.
      val padding = ReflectionHelpers.getField<Float>(node, "layerPadding")
      CanvasDrawScope().draw(Density(2.625f), LayoutDirection.Ltr, Canvas(canvas), Size(1024f, 840f)) {
        body.drawShadowStrips(this, scale, padding, x, y, r, b, reach)
      }
      assertEquals(before, diag.totalCaptures)
      assertTrue("nessun disegno con lo shader del corpo", draws.isNotEmpty())
      val shadow = clips.take(used)
      assertFalse("ritaglio sottrattivo dell'ombra $shadow", shadow.any { it.first == Region.Op.DIFFERENCE })
      val a = x - 2 * reach
      val c = r + 2 * reach
      val t = y - 2 * reach
      val d = b + 2 * reach
      val expected = listOf(
        Rect(x - reach, y - reach, r + reach, b + reach),
        Rect(a, t, x, y), Rect(x, t, r, y), Rect(r, t, c, y),
        Rect(a, y, x, b), Rect(r, y, c, b),
        Rect(a, b, x, d), Rect(x, b, r, d), Rect(r, b, c, d),
      )
      assertEquals(expected.map { Region.Op.INTERSECT to it }, shadow)
      for (cx in listOf(x - 1, r + 1)) for (cy in listOf(y - 1, b + 1)) {
        assertEquals(128, bitmap.getPixel(cx.toInt(), cy.toInt()) ushr 24)
      }
      assertEquals(8, draws.size)
      assertEquals(1, draws.distinct().size)
      // Sia la tela software, anche in asse, sia l'export usano il ritaglio originale.
      for ((export, rotated) in listOf(false to false, false to true, true to false)) {
        clips.clear()
        draws.clear()
        canvas.save()
        if (rotated) canvas.rotate(17.25f, 509.3f, 339.7f)
        CanvasDrawScope().draw(Density(2.625f), LayoutDirection.Ltr, Canvas(canvas), Size(1024f, 840f)) {
          method.invoke(node, this, export)
        }
        canvas.restore()
        assertEquals(1, draws.size)
        assertEquals(listOf(
          Region.Op.INTERSECT to Rect(x - reach, y - reach, r + reach, b + reach),
          Region.Op.DIFFERENCE to Rect(x, y, r, b),
        ), clips.take(used))
        assertEquals(before, diag.totalCaptures)
      }
    } finally { bitmap.recycle() }
  }

  // La matrice del solo canvas del figlio è ancora l'identità quando cambia il padre.
  @Test fun ilRitaglioSegueLoStratoDelPadreAncheDopoLaPrimaPosa() {
    var angle by mutableFloatStateOf(0f)
    var tilt by mutableFloatStateOf(0f)
    val node = shadowNode(Modifier.graphicsLayer {
      rotationZ = angle
      rotationY = tilt
      translationX = 0.5f
      scaleX = 0.875f
    })
    val flag = ReflectionHelpers.getStaticField<Lazy<Boolean>>(GlassFrameDiagnostics::class.java, "enabled\$delegate")
    val saved = ReflectionHelpers.getField<Any>(flag, "_value")
    try {
      ReflectionHelpers.setField(flag, "_value", true)
      fun change(z: Float, y: Float, strips: Int) {
        val cursor = ShadowLog.getLogsForTag("FluidGlassFrame").size
        angle = z
        tilt = y
        repeat(4) { frame(16) }
        assertSame(node, controls().single())
        val shadows = ShadowLog.getLogsForTag("FluidGlassFrame").drop(cursor)
          .filter { " kind=glassOuterShadow " in it.msg }
        assertEquals("un solo disegno dell'ombra", 1, shadows.size)
        assertTrue(shadows.single().msg, "strips=$strips" in shadows.single().msg)
      }
      change(17.25f, 0f, 0)
      change(0f, 24f, 0)
      change(0f, 0f, 8)
    } finally { ReflectionHelpers.setField(flag, "_value", saved) }
  }
}

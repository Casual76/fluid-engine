@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.graphics.RenderNode
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.aria.FluidAriaMark
import dev.antigravity.fluidengine.aiui.aria.FluidAriaState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.sample.measure.MeasureScenario
import dev.antigravity.fluidengine.sample.measure.ScenarioActions
import dev.antigravity.fluidengine.sample.measure.ScenarioScene
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.glass.backdrop.*
import dev.antigravity.fluidengine.ui.glass.field.*
import dev.antigravity.fluidengine.ui.glass.quality.GlassLowGpuTrial
import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics as ResourceOptics
import dev.antigravity.fluidengine.ui.glass.quality.android.*
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.page.FluidPageTransition
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.LocalRouteMotionSignals
import dev.antigravity.fluidengine.ui.theme.rememberRouteMotionSignals
import java.time.Duration
import kotlin.math.ceil
import kotlin.math.roundToLong
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog
import org.robolectric.util.ReflectionHelpers

/** Stessa memoria del banco F7.26, profilo applicato prima della prima finestra. */
internal open class CV05Phone : Application() {
  open val profile = "a52"
  private var handler: Thread.UncaughtExceptionHandler? = null

  override fun attachBaseContext(base: Context) {
    super.attachBaseContext(base)
    handler = Thread.getDefaultUncaughtExceptionHandler()
    ReflectionHelpers.setStaticField(FluidGlassResources::class.java, "process", null)
    val manager = shadowOf(getSystemService(ActivityManager::class.java)!!)
    manager.setIsLowRamDevice(false)
    manager.setMemoryClass(512)
    manager.setMemoryInfo(ActivityManager.MemoryInfo().apply {
      totalMem = 8L shl 30
      availMem = 4L shl 30
      threshold = 128L shl 20
    })
    GlassVariantSignals.simulation = checkNotNull(GlassSimulation.parse(profile))
  }

  override fun onTerminate() {
    try {
      super.onTerminate()
    } finally {
      GlassVariantSignals.simulation = null
      ReflectionHelpers.setStaticField(FluidGlassResources::class.java, "process", null)
      Thread.setDefaultUncaughtExceptionHandler(handler)
    }
  }
}

internal class CV05S25 : CV05Phone() { override val profile = "s25" }

/**
 * Come GlassCostScenarioTest: Skia sul PC ha un limite ai cicli srotolati, e il programma dei gruppi (otto pezzi) non
 * passa. Nelle prove se ne mette in cache uno con meno giri, i più che il PC accetta. Si toglie alla fine.
 */
internal class CV05GroupShaders : AutoCloseable {
  private val cache = ReflectionHelpers.getStaticField<MutableMap<String, RuntimeShader>>(SharedRuntimeShaders::class.java, "shaders")
  private val inserted = mutableListOf<String>()

  init {
    for (source in listOf(GlassShaderSources.Body8.text, GlassShaderSources.BodyFilms8.text)) {
      for (pieces in 8 downTo 1) {
        try {
          val shader = RuntimeShader(source.replace("i < 8; ++i", "i < $pieces; ++i"))
          if (pieces < 8 && cache.putIfAbsent(source, shader) == null) inserted += source
          break
        } catch (e: IllegalArgumentException) {
          if (pieces == 1 || e.message?.contains("program is too large") != true) throw e
        }
      }
    }
  }

  override fun close() = inserted.forEach { cache.remove(it) }
}

/** Lo stesso A52 col profilo leggero spento: è la base 2eb524ca, al pixel e nei conti. */
internal class CV05Spento : CV05Phone() {
  override fun onCreate() {
    super.onCreate()
    ReflectionHelpers.setField(FluidGlassResources.get(this), "lowGpuTrial", GlassLowGpuTrial(enabled = false))
  }
}

/**
 * Il conto del grafo, non dei tempi della GPU. Una cattura per registrazione riuscita. Una passata per
 * filtro di sfocatura e una per shader, anche quando il RenderNode si riusa. Il RenderEffect installato
 * sul layer è riportato a parte, senza sommarlo di nuovo. A riposo il banco non provoca un disegno.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h860dp-mdpi", application = CV05Phone::class, shadows = [GlassBenchHeap::class])
class R39CV05CostoTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private lateinit var list: LazyListState
  private lateinit var view: View
  private lateinit var layers: Layers
  private var open by mutableStateOf(false)

  @Test fun homeA52() = measure(home = true)
  @Test fun bachecaA52() = measure(home = false)
  @Test @Config(application = CV05S25::class) fun homeS25() = measure(home = true)
  @Test @Config(application = CV05S25::class) fun bachecaS25() = measure(home = false)

  // La Home e la Bacheca del telefono, con il gesto in dp identico al banco mdpi.
  @Test @Config(qualifiers = Phone) fun homeA52Telefono() = measure(home = true)
  @Test @Config(qualifiers = Phone) fun bachecaA52Telefono() = measure(home = false)
  @Test @Config(qualifiers = Phone, application = CV05S25::class) fun homeS25Telefono() = measure(home = true)
  @Test @Config(qualifiers = Phone, application = CV05S25::class) fun bachecaS25Telefono() = measure(home = false)

  @Test @Config(qualifiers = Phone) fun zoomCard() = journey(MeasureScenario.ZoomCard)
  @Test @Config(qualifiers = Phone) fun menuTasto() = journey(MeasureScenario.MenuButton)
  @Test @Config(qualifiers = Phone) fun menuScuro() = journey(MeasureScenario.MenuButton, ThemeMode.DARK)
  @Test @Config(qualifiers = Phone) fun menuAmoled() = journey(MeasureScenario.MenuButton, ThemeMode.AMOLED)
  @Test @Config(qualifiers = Phone) fun barraContesto() = journey(MeasureScenario.BarContext)
  @Test @Config(qualifiers = Phone) fun tastieraContesto() = journey(MeasureScenario.KeyboardBar)
  @Test @Config(qualifiers = Phone) fun menuContestuale() = journey(MeasureScenario.ContextMenu)
  @Test @Config(qualifiers = Tablet) fun zoomCardTablet() = journey(MeasureScenario.ZoomCard)
  @Test @Config(qualifiers = Phone, application = CV05Spento::class) fun zoomCardBase() = journey(MeasureScenario.ZoomCard)
  @Test @Config(qualifiers = Phone, application = CV05Spento::class) fun menuTastoBase() = journey(MeasureScenario.MenuButton)
  @Test @Config(qualifiers = Phone, application = CV05Spento::class) fun barraContestoBase() = journey(MeasureScenario.BarContext)
  @Test @Config(qualifiers = Phone, application = CV05Spento::class) fun tastieraContestoBase() = journey(MeasureScenario.KeyboardBar)
  @Test @Config(qualifiers = Phone, application = CV05Spento::class) fun menuContestualeBase() = journey(MeasureScenario.ContextMenu)
  @Test @Config(qualifiers = Tablet, application = CV05Spento::class) fun zoomCardTabletBase() = journey(MeasureScenario.ZoomCard)

  private companion object {
    const val Phone = "it-w411dp-h914dp-420dpi"
    const val Tablet = "it-w753dp-h1205dp-340dpi"

    /**
     * I viaggi della base, interi: disegni del vetro, passate di shader, pixel lavorati. Le prove «Base» li rimisurano
     * col profilo spento, così la tabella non può invecchiare in silenzio. Il menu che si chiude ha un margine in più:
     * lì la base, a corto di memoria, scende a un quarto dei pixel per lato e il bordo si vede a scalini. Il profilo
     * leggero resta a metà.
     */
    val Base = mapOf(
      "zoom-card apre $Phone" to Travel(89, 555, 44_060_115),
      "zoom-card chiude $Phone" to Travel(53, 247, 38_558_608),
      "zoom-card apre $Tablet" to Travel(95, 555, 51_023_916),
      "zoom-card chiude $Tablet" to Travel(56, 247, 45_217_656),
      "menu-tasto apre $Phone" to Travel(79, 544, 42_665_998),
      "menu-tasto chiude $Phone" to Travel(22, 364, 12_912_984, margin = 1.08f),
      "barra-contesto cambia $Phone" to Travel(8, 349, 27_506_352),
      "barra-contesto torna $Phone" to Travel(8, 350, 28_956_232),
      "tastiera-contesto cambia $Phone" to Travel(7, 599, 73_654_108),
      "tastiera-contesto torna $Phone" to Travel(7, 599, 73_411_934),
      "contestuale apre $Phone" to Travel(57, 453, 51_244_415),
      "contestuale chiude $Phone" to Travel(25, 280, 23_787_878),
    )
  }

  private class Travel(val draws: Int, val shaders: Int, val pixels: Long, val margin: Float = 1f)

  @Composable private fun Scene(home: Boolean) {
    view = LocalView.current
    val context = LocalGraphicsContext.current
    layers = remember(context) { Layers(context) }
    val host = rememberFluidGlassModalHostState()
    val chrome = rememberFluidChromeController()
    val fallback = rememberGlassBackdrop()
    list = rememberLazyListState()
    val ns = rememberFluidGlassNamespace()
    val source = remember(ns) { FluidTransitionSource("compiti", ns) }
    CompositionLocalProvider(LocalFluidGlassModalHostState provides host, LocalGraphicsContext provides layers) {
      ProvideFluidChrome(chrome, 0.dp, remember { FluidScrollToTopBus() }) {
        Box(Modifier.fillMaxSize()) {
          FluidPageHost(if (home && open) listOf(0, 1) else listOf(0), onBack = { open = false },
            pageColor = Color.White, modifier = Modifier.fillMaxSize().fluidChromePages(),
            transition = { FluidPageTransition.Expand }, zoomSource = { source }) { page ->
            if (page == 1) {
              FluidScreen("Compiti", onBack = { open = false }, ambient = FluidAmbient(FluidHeroTone.Secondary)) {
                fluidGlassGroups((1..12).toList()) { FluidListRow("Esercizio $it", "Matematica") }
              }
            } else FluidScreen(
              if (home) "Home" else "Bacheca", listState = list, ambient = FluidAmbient(FluidHeroTone.Primary),
              actions = { FluidGlassIconButton(onClick = {}) { androidx.compose.material3.Icon(FluidIcons.Search, "Cerca") } },
              overlay = { backdrop ->
                if (home) Box(Modifier.align(Alignment.BottomCenter)) {
                  FluidFloatingTabBar(
                    items = listOf("Home", "Registro", "Agenda").map { FluidTabItem(it, it, FluidIcons.Search) },
                    selectedRoute = "Home", onSelect = {}, backdrop = backdrop,
                    scrollConnection = rememberFluidFloatingTabBarScrollConnection(),
                  )
                }
              },
            ) {
              if (home) {
                item {
                  FluidHeroBand(FluidHeroTone.Primary, eyebrow = "Oggi", value = "6", label = "Lezioni",
                    icon = FluidIcons.Search, trailing = { FluidAriaMark(FluidAriaState.Idle) })
                }
                repeat(6) { group ->
                  item {
                    val origin = if (group == 2) Modifier.fluidTransitionSource("compiti", ns, RectangleShape) else Modifier
                    FluidListGroup(modifier = origin, glass = true) {
                      repeat(3) { FluidListRow("Compiti $group · $it", "Matematica e scienze") }
                    }
                  }
                }
              } else {
                item { FluidGlassTabs(listOf("Tutti", "Da leggere"), "Tutti", {}, label = { it }) }
                item {
                  FluidGlassButtonGroup {
                    FluidGlassButtonGroupItem("Filtra", {})
                    FluidGlassButtonGroupItem("Ordina", {})
                  }
                }
                fluidGlassGroups((1..48).toList()) { FluidListRow("Circolare $it", "Uscita didattica") }
              }
            }
          }
          if (!home) FluidGlassSheet(visible = open, onDismissRequest = { open = false },
            detents = setOf(FluidSheetDetent.Medium, FluidSheetDetent.Large), paneTitle = "Circolare") {
            Column(Modifier.fillMaxWidth()) { repeat(6) { FluidListRow("Classe $it", "Orari di uscita") } }
          }
          FluidGlassModalHost(host, chrome.activeBackdrop.value ?: fallback)
        }
      }
    }
  }

  private class Layers(private val base: GraphicsContext) : GraphicsContext by base {
    val live = mutableSetOf<GraphicsLayer>()
    override fun createGraphicsLayer() = base.createGraphicsLayer().also { live.add(it) }
    override fun releaseGraphicsLayer(layer: GraphicsLayer) {
      live.remove(layer)
      base.releaseGraphicsLayer(layer)
    }
  }

  private inner class Cost {
    var captures = 0
    var captured = 0L
    var blurs = 0
    var blurred = 0L
    var shaders = 0
    var shaded = 0L
    var effects = 0
    var filtered = 0L
    var offscreen = 0
    var draws = 0
    var live = 0L
    val total get() = captured + blurred + shaded
    fun shader(area: Long, passes: Int = 1) { shaders += passes; shaded += passes * area }
    fun effect(layer: GraphicsLayer) {
      if (layer.renderEffect != null) { effects++; filtered += layer.size.area }
    }
  }

  private fun <T> Any.field(name: String): T = ReflectionHelpers.getField(this, name)
  private val IntSize.area get() = width.toLong() * height
  private fun changes() = Recomposer.runningRecomposers.value.sumOf { it.changeCount }
  private fun logs() = ShadowLog.getLogsForTag("FluidGlassFrame")
  private val dimensions = Regex("""size=(\d+) x (\d+)""")

  // Ritagli e fili non hanno un costo in pixel confrontabile con una sfocatura: si contano. Il profilo leggero non deve
  // aggiungerne alla base. Il corpo scolpito dallo shader ha già sagoma e filo, la lastra ferma ha già il ritaglio del
  // layer di posa. Resta un filo arrotondato per lastra, al posto delle due passate della luce.
  private class Edges(events: List<String>) {
    private val rim = events.filter { " kind=glassRim " in it }
    val clips = events.count { " kind=glassClip " in it }
    val rims = rim.size
    val curved = rim.count { "generic=true" in it }
    override fun toString() = "ritagli=$clips fili=$rims filiCurvi=$curved"
    fun check(label: String, low: Boolean) {
      assertEquals("$label $this", 0, clips)
      assertEquals("$label $this", 0, curved)
      if (!low) assertEquals("$label $this", 0, rims)
    }
  }

  private fun nodes() = ReflectionHelpers.getStaticField<Set<GlassStateDump.Probe>>(GlassStateDump::class.java, "probes")
    .filterIsInstance<GlassStateDump.Actionable>()

  /**
   * Le lastre leggere ferme si catturano a un quarto per lato. A metà il lavoro resterebbe sotto il tetto di [measure],
   * quindi la scala va guardata da sola. Fuori le superfici con una trasformazione propria, che restano a densità nativa.
   */
  private fun checkStillPanes(name: String) {
    val panes = nodes().filter {
      it.field<Boolean>("simple") && it.field<Boolean>("sampled") && it.field<Any?>("layerBlock") == null &&
        it.field<Any?>("onDrawLight") !== NativeGlassFinish && it.field<Any?>("onDrawBackdrop") !is GlassTravelCapture
    }
    assertTrue("$name: mancano le lastre ferme, ${panes.size}", panes.size >= 2)
    for (pane in panes) {
      val packed = pane.field<Long>("placedLayerSize")
      val placed = IntSize((packed shr 32).toInt(), packed.toInt())
      assertEquals("$name, lastra di $placed", IntSize(placed.width / 4, placed.height / 4), pane.field<GraphicsLayer>("graphicsLayer").size)
    }
  }

  private fun count(name: String, from: Int, changes: Long, idle: Boolean): Cost {
    val cost = Cost()
    val events = logs().drop(from).map { it.msg }
    for (event in events.filter { " kind=capture " in it }) {
      val (width, height) = checkNotNull(dimensions.find(event)) { event }.destructured
      cost.captures++
      // Nel viaggio si registra il fondale sul campione separato, non alla scala della finitura.
      val scale = if (" travel=true " in event) event.substringAfter(" sample=").substringBefore(' ').toFloat() else 1f
      cost.captured += ceil(width.toFloat() * scale).toLong() * ceil(height.toFloat() * scale).toLong()
    }
    val changed = events.filter { m -> listOf(" kind=draw ", " kind=installed ", " kind=capture ").any { it in m } }.joinToString("\n")
    val nodes = nodes()
    val allLayers = layers.live.toMutableSet()
    for (node in nodes) {
      if (!node.field<Boolean>("sampled") || !node.field<Boolean>("replay") || node.field<Boolean>("readsSuspended")) continue
      val output = node.field<GraphicsLayer>("graphicsLayer")
      val sample = node.field<GlassTravelCapture?>("activeSample")?.field<GraphicsLayer>("sample")
      allLayers.add(output)
      if (sample != null) allLayers.add(sample)
      if (idle) continue
      val before = cost.total
      val scope = node.field<BackdropEffectScope>("effectScope")
      val input = (scope as GlassBodyFallbackScope).fallbackBody?.inputs
      val effects = node.field<Any>("effects")
      cost.effect(output)
      if (sample != null) cost.effect(sample)
      if (input != null) {
        if (input.blurPx > 0f && input.mix < 1f) {
          cost.blurs++
          cost.blurred += (sample ?: output).size.area
        }
        cost.shader(output.size.area)
        if (node.field<Any?>("onDrawLight") is GlassLightDraw) {
          val passes = listOf(input.drawsRim, input.drawsGlowing).count { it }
          val visible = node.field<LayoutCoordinates>("lastCoordinates").boundsInWindow()
          cost.shader((visible.width * visible.height).roundToLong(), passes)
        }
      } else if (effects is ScrollEdgeBackdropEffects && output.renderEffect != null) {
        // Il bordo alto fa le due passate AGSL di F8.127. Contarle una volta sola, qui.
        cost.shader(output.size.area, if (effects is BottomEdgeBackdropEffects) 1 else 2)
      } else if (effects.javaClass.simpleName.startsWith("AriaPearl") && output.renderEffect != null) {
        cost.shader(output.size.area)
      }
      // Un nodo fermo si ricompone dalla sua immagine: nei viaggi pesa solo chi cambia in questo fotogramma.
      if (" id=${System.identityHashCode(node)} " in changed) cost.live += cost.total - before
    }
    cost.live += cost.captured
    cost.offscreen = allLayers.count { it.renderEffect != null || it.compositingStrategy == CompositingStrategy.Offscreen }
    val edges = Edges(events)
    edges.check(name, low = compose.activity.application.javaClass == CV05Phone::class.java)
    cost.draws = events.count { " kind=draw " in it }
    println("CV05 $name ${cost.captures} ${cost.captured} ${cost.blurs} ${cost.blurred} ${cost.effects} " +
      "${cost.filtered} ${cost.shaders} ${cost.shaded} ${FluidGlassDiagnostics.liveSurfaces.values.sum()} ${cost.offscreen} " +
      "${changes() - changes} ${cost.draws} ${cost.total} $edges")
    return cost
  }

  private fun journey(scene: MeasureScenario, theme: ThemeMode = ThemeMode.LIGHT) {
    val actions = ScenarioActions()
    lateinit var ui: CoroutineScope
    val previous = glassBodyProbe
    val low = compose.activity.application !is CV05Spento
    var bodies = 0
    var rims = 0
    try {
      glassBodyProbe = { _, input ->
        if (input.lightInBody) {
          bodies++
          if (input.bodyRimWidth > 0f && input.rimDark.alpha > 0f) rims++
        }
      }
      bench(content = {
        FluidTheme(remember { EngineSettings(themeMode = theme, dynamicColorEnabled = false) }) {
          ui = rememberCoroutineScope()
          val chrome = rememberFluidChromeController()
          val host = rememberFluidGlassModalHostState()
          val fallback = rememberGlassBackdrop()
          val context = LocalGraphicsContext.current
          layers = remember(context) { Layers(context) }
          CompositionLocalProvider(LocalFluidGlassModalHostState provides host, LocalGraphicsContext provides layers) {
            ProvideFluidChrome(chrome, 0.dp, remember { FluidScrollToTopBus() }) {
              Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().fluidChromePages()) { ScenarioScene(scene, actions, 0.dp) }
                FluidGlassModalHost(host, chrome.activeBackdrop.value ?: fallback)
              }
            }
          }
        }
      }) { draw ->
        repeat(50) { draw(true) }
        assertTrue("scena pronta", actions.ready)
        val resources = FluidGlassResources.get(compose.activity)
        assertEquals(ResourceOptics.Protected, resources.decision(compose.activity.window).optics)
        for (phase in scene.phases) {
          val label = "${scene.key} ${phase.name} $theme"
          val start = logs().size
          bodies = 0
          rims = 0
          compose.runOnUiThread { ui.launch { checkNotNull(actions.action(phase.name)).invoke() } }
          val frames = List(110) {
            val from = logs().size
            val initial = changes()
            draw(true)
            count("$label $it", from, initial, false)
          }
          assertNull(label, actions.failure)
          val edges = Edges(logs().drop(start).map { it.msg })
          println("CV05-viaggio $label corpi=$bodies filiShader=$rims $edges")
          println("CV05-somme $low $label catture=${frames.sumOf { it.captures }} sfocature=${frames.sumOf { it.blurs }} " +
            "effetti=${frames.sumOf { it.effects }} shader=${frames.sumOf { it.shaders }} layer=${frames.sumOf { it.offscreen }} " +
            "disegni=${frames.sumOf { it.draws }} px=${frames.sumOf { it.live }}")
          edges.check(label, low)
          if (theme == ThemeMode.LIGHT) {
            val metrics = compose.activity.resources.displayMetrics
            val base = Base.getValue("${scene.key} ${phase.name} ${if (metrics.densityDpi == 420) Phone else Tablet}")
            val draws = frames.sumOf { it.draws }
            val shaders = frames.sumOf { it.shaders }
            val pixels = frames.sumOf { it.live }
            if (low) {
              assertTrue("$label disegni $draws su ${base.draws}", draws <= base.draws)
              // Uno in più: il pannello può arrivare un fotogramma prima.
              assertTrue("$label shader $shaders su ${base.shaders}", shaders <= base.shaders + 1)
              assertTrue("$label pixel $pixels su ${base.pixels}", pixels <= base.pixels * base.margin)
            } else {
              assertTrue("$label disegni $draws, tabella ${base.draws}", draws >= base.draws)
              assertTrue("$label shader $shaders, tabella ${base.shaders}", shaders >= base.shaders)
              assertTrue("$label pixel $pixels, tabella ${base.pixels}", pixels >= base.pixels)
            }
          }
          assertTrue("manca il bordo dello shader in $label", rims > 0)
        }
      }
    } finally { glassBodyProbe = previous }
  }

  private fun bench(content: @Composable () -> Unit, run: ((Boolean) -> Unit) -> Unit) {
    val diag = FluidGlassDiagnostics
    val flag = ReflectionHelpers.getStaticField<Lazy<Boolean>>(GlassFrameDiagnostics::class.java, "enabled\$delegate")
    val old = flag.field<Any>("_value")
    val clock = GlassCaptureClock.clockForTesting
    val enabled = diag.enabled
    val warm = diag.warmUpEnabled
    val target = RenderNode("CV05")
    var shaders: CV05GroupShaders? = null
    try {
      ReflectionHelpers.setField(flag, "_value", true)
      diag.resetForTesting()
      GlassStateDump.activateForTesting(true)
      GlassCaptureClock.clockForTesting = { compose.mainClock.currentTime }
      diag.enabled = true
      diag.warmUpEnabled = false
      diag.forceShaderVerdictsForTesting(true)
      shaders = CV05GroupShaders()
      compose.mainClock.autoAdvance = false
      compose.setContent {
        // Robolectric riporta indietro l'orologio tra due prove. Come in BalanceHarness,
        // ogni scena conserva i propri timbri di movimento e la propria scadenza.
        CompositionLocalProvider(LocalRouteMotionSignals provides rememberRouteMotionSignals()) { content() }
      }
      fun frame(draw: Boolean = true) {
        compose.mainClock.advanceTimeByFrame()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        Snapshot.sendApplyNotifications()
        if (draw) compose.runOnUiThread {
          val decor = compose.activity.window.decorView
          target.setPosition(0, 0, decor.width, decor.height)
          val canvas = target.beginRecording()
          try { decor.draw(canvas) } finally { target.endRecording() }
        }
      }
      run(::frame)
    } finally {
      shaders?.close()
      target.discardDisplayList()
      GlassCaptureClock.clockForTesting = clock
      ReflectionHelpers.setField(flag, "_value", old)
      diag.resetForTesting()
      diag.enabled = enabled
      diag.warmUpEnabled = warm
    }
  }

  private fun measure(home: Boolean) {
    val profile = (compose.activity.application as CV05Phone).profile
    val metrics = compose.activity.resources.displayMetrics
    val density = metrics.density
    val phone = metrics.densityDpi == 420
    val name = "${if (phone) "420-" else ""}$profile-${if (home) "Home" else "Bacheca"}"
    bench(content = { FluidTheme(settings = remember { EngineSettings() }) { Scene(home) } }) { draw ->
      fun frame(force: Boolean = true) = draw(force)
      val diag = FluidGlassDiagnostics
      repeat(72) { frame() }
      val resources = FluidGlassResources.get(compose.activity)
      val optics = resources.decision(compose.activity.window).optics
      println("CV05 $name $optics ${diag.liveSurfaces} ${diag.liveLayers}")
      if (profile == "a52") assertEquals(ResourceOptics.Protected, optics)
      assertTrue(diag.totalCaptures > 0)
      if (profile == "a52") checkStillPanes("$name ferma")
      val quiet = logs().size
      val before = changes()
      repeat(12) { frame(false) }
      val rest = count("$name ferma", quiet, before, true)
      assertEquals(0, rest.captures)
      assertEquals(before, changes())
      assertFalse(logs().drop(quiet).any { " kind=draw " in it.msg })
      val finger = MaterialFinger(view)
      var at = Offset(180f, 690f) * density
      finger.down(at)
      frame()
      val scroll = List(12) { index ->
        val start = logs().size
        val initial = changes()
        at -= Offset(0f, 36f) * density
        finger.move(at)
        frame()
        count("$name scorre-$index", start, initial, false)
      }
      assertTrue(list.firstVisibleItemIndex > 0)
      repeat(10) { frame() }
      finger.up(at)
      repeat(60) { frame() }
      val settled = logs().size
      val posed = changes()
      repeat(12) { frame(false) }
      assertEquals(posed, changes())
      assertFalse("alla posa", logs().drop(settled).any { " kind=draw " in it.msg || " kind=capture " in it.msg })
      if (profile == "a52") checkStillPanes("$name alla posa")
      open = true
      repeat(18) { index ->
        val start = logs().size
        val initial = changes()
        frame()
        count("$name apre-$index", start, initial, false)
      }
      assertTrue(scroll.all { it.effects > 0 && it.blurs > 0 && it.shaders > 0 })
      val sum = scroll.sumOf { it.total }
      assertTrue("il vetro ha lavorato", sum > 0)
      // 2eb524ca, con a52s,soc=SM7125 (stessi segnali di a52). Il tetto vale per OGNI passo del dito.
      // Banco del revisore sulla stessa base, 411 × 914 dp a 420 dpi.
      val base = if (phone && home) listOf(5340040, 5524720, 5707456, 5892136, 6074872, 6259552,
        6510320, 6422632, 6422632, 6422632, 6422632, 6422632)
      else if (phone) listOf(5597626, 5782306, 5965042, 6121078, 6240450, 6336072,
        6472434, 6313620, 6313620, 6313620, 6313620, 6313620)
      else if (home) listOf(702574, 755566, 769102, 795022, 820942, 846862,
        855052, 848572, 882124, 869740, 869740, 869740)
      else listOf(755332, 781252, 807172, 828828, 845892, 858422,
        853328, 853328, 853328, 853328, 853328, 853328)
      if (profile == "a52") scroll.forEachIndexed { index, cost ->
        assertTrue("$name passo $index, ${cost.total} su ${base[index]}", 2 * cost.total <= base[index])
      } else {
        assertEquals("$name invariato", base.sum().toLong(), sum)
      }
    }
  }
}

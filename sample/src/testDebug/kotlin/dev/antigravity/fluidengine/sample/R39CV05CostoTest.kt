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
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.glass.backdrop.*
import dev.antigravity.fluidengine.ui.glass.field.*
import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics as ResourceOptics
import dev.antigravity.fluidengine.ui.glass.quality.android.*
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.page.FluidPageTransition
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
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

  private companion object { const val Phone = "it-w411dp-h914dp-420dpi" }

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
    val nodes = ReflectionHelpers.getStaticField<Set<GlassStateDump.Probe>>(GlassStateDump::class.java, "probes")
      .filterIsInstance<GlassStateDump.Actionable>()
    val allLayers = layers.live.toMutableSet()
    for (node in nodes) {
      if (!node.field<Boolean>("sampled") || !node.field<Boolean>("replay") || node.field<Boolean>("readsSuspended")) continue
      val output = node.field<GraphicsLayer>("graphicsLayer")
      val sample = node.field<GlassTravelCapture?>("activeSample")?.field<GraphicsLayer>("sample")
      allLayers.add(output)
      if (sample != null) allLayers.add(sample)
      if (idle) continue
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
    }
    val offscreen = allLayers.count { it.renderEffect != null || it.compositingStrategy == CompositingStrategy.Offscreen }
    val draws = events.count { " kind=draw " in it }
    println("CV05 $name ${cost.captures} ${cost.captured} ${cost.blurs} ${cost.blurred} ${cost.effects} " +
      "${cost.filtered} ${cost.shaders} ${cost.shaded} ${FluidGlassDiagnostics.liveSurfaces.values.sum()} $offscreen " +
      "${changes() - changes} $draws ${cost.total}")
    return cost
  }

  private fun measure(home: Boolean) {
    val diag = FluidGlassDiagnostics
    val flag = ReflectionHelpers.getStaticField<Lazy<Boolean>>(GlassFrameDiagnostics::class.java, "enabled\$delegate")
    val old = flag.field<Any>("_value")
    val clock = GlassCaptureClock.clockForTesting
    val enabled = diag.enabled
    val warm = diag.warmUpEnabled
    val target = RenderNode("CV05")
    val cache = ReflectionHelpers.getStaticField<MutableMap<String, RuntimeShader>>(SharedRuntimeShaders::class.java, "shaders")
    val inserted = mutableListOf<String>()
    val profile = (compose.activity.application as CV05Phone).profile
    val metrics = compose.activity.resources.displayMetrics
    val density = metrics.density
    val phone = metrics.densityDpi == 420
    val name = "${if (phone) "420-" else ""}$profile-${if (home) "Home" else "Bacheca"}"
    try {
      ReflectionHelpers.setField(flag, "_value", true)
      diag.resetForTesting()
      GlassStateDump.activateForTesting(true)
      GlassCaptureClock.clockForTesting = { compose.mainClock.currentTime }
      diag.enabled = true
      diag.warmUpEnabled = false
      diag.forceShaderVerdictsForTesting(true)
      // Come GlassCostScenarioTest, solo per il censimento. Skia sul PC ha un limite ai cicli srotolati.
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
      compose.mainClock.autoAdvance = false
      compose.setContent { FluidTheme(settings = remember { EngineSettings() }) { Scene(home) } }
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
      repeat(72) { frame() }
      val resources = FluidGlassResources.get(compose.activity)
      val optics = resources.decision(compose.activity.window).optics
      println("CV05 $name $optics ${diag.liveSurfaces} ${diag.liveLayers}")
      if (profile == "a52") assertEquals(ResourceOptics.Protected, optics)
      assertTrue(diag.totalCaptures > 0)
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
    } finally {
      inserted.forEach(cache::remove)
      target.discardDisplayList()
      GlassCaptureClock.clockForTesting = clock
      ReflectionHelpers.setField(flag, "_value", old)
      diag.resetForTesting()
      diag.enabled = enabled
      diag.warmUpEnabled = warm
    }
  }
}

@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScrollToTopBus
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.ProvideFluidChrome
import dev.antigravity.fluidengine.ui.fluid.fluidChromePages
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.fluid.rememberFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassContainer
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassStateDump
import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.page.LocalFluidPagePreparing
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39.1 · PS-04 · La scena di Pampa Sounds com'è sul Tab S9: la chrome, la barra, quattro schede vive dentro una pagina di
 * un host, il dito vero. Si scorrono le Impostazioni, il livello scende mentre scorrono, si tocca «Misura», che sta ferma.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h1280dp-xhdpi", application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class, R391Optics::class])
class R391ShellTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val window by lazy { R391Window(compose) }
  private val tabs = listOf("misura", "storico", "suoni", "impostazioni")
  private var selected by mutableStateOf("misura")
  private var bar = Rect.Zero
  private lateinit var finger: MaterialFinger

  private data class Mark(val name: String) : ModifierNodeElement<MarkNode>() {
    override fun create() = MarkNode(name)
    override fun update(node: MarkNode) { node.name = name }
  }

  private class MarkNode(var name: String) : Modifier.Node(), TraversableNode {
    override val traverseKey: Any get() = "R391S"
  }

  private fun dump(on: Boolean) =
    GlassStateDump::class.java.getDeclaredField("active").apply { isAccessible = true }.setBoolean(null, on)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    dump(true)
  }

  @After fun stop() {
    window.close()
    dump(false)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  /** I vetri di ogni scheda: S sospeso, C con la cattura, - sveglio e senza; poi i disegni. */
  @Suppress("UNCHECKED_CAST")
  private fun states(): Map<String, List<String>> {
    val probes = GlassStateDump::class.java.getDeclaredField("probes").apply { isAccessible = true }.get(null) as Set<GlassStateDump.Probe>
    return probes.toList().mapNotNull { probe ->
      val line = probe.describe(System.currentTimeMillis())
      if ("kind=glass" !in line || "draws=0 " in line) return@mapNotNull null
      val mark = (probe as DelegatableNode).takeIf { it.node.isAttached }?.findNearestAncestor("R391S") as? MarkNode
      mark?.let { it.name to (if ("suspended=true" in line) "S" else if ("sampled=true" in line) "C" else "-") +
        Regex("draws=(\\d+)").find(line)!!.groupValues[1] + "#" + Regex("id=(\\d+)").find(line)!!.groupValues[1] }
    }.sortedBy { it.second.substringAfter('#') }.groupBy({ it.first }, { it.second })
  }

  /**
   * Se qualcuno legge ancora il materiale che questo vetro pubblica: allora non si sospende (la striscia in basso, che la
   * sonda del titolo della stessa scheda tiene in lettura quando la barra non sta in un host).
   */
  @Suppress("UNCHECKED_CAST")
  private fun isRead(id: String): Boolean {
    val probes = GlassStateDump::class.java.getDeclaredField("probes").apply { isAccessible = true }.get(null) as Set<GlassStateDump.Probe>
    val material = (probes.first { System.identityHashCode(it).toString() == id } as GlassContainer).publishedMaterial
    return material?.wantsRecording == true
  }

  private var last = ""

  private fun frames(count: Int) = repeat(count) {
    window.step()
    val now = tabs.joinToString(" | ") { tab -> "$tab " + states()[tab].orEmpty().joinToString(" ") { it.substringBefore('#') } }
    if (now.replace(Regex("\\d+"), "") != last.replace(Regex("\\d+"), "")) println("R391S | f${window.frame} scelta=$selected ${window.optics} | $now")
    last = now
  }

  /** Quello che ogni scheda legge dei suoi local: «in preparazione» è vero in una nascosta, falso in quella a vista. */
  private val preparing = mutableMapOf<String, Boolean>()

  @Composable private fun Tab(name: String) {
    preparing[name] = LocalFluidPagePreparing.current
    Box(Modifier.fillMaxSize().then(Mark(name))) {
      FluidScreen(title = name, ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary) }) {
        items(if (name == "impostazioni") 30 else 2) { i ->
          FluidCard(glass = true) {
            Text("$name $i")
            Spacer(Modifier.fillMaxWidth().height(if (name == "impostazioni") 80.dp else 150.dp))
            if (i == 1) FluidSegmentedControl(options = listOf("uno", "due"), selected = "uno", onSelect = {}, label = { it })
          }
        }
      }
    }
  }

  private fun scene(host: Boolean) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      window.view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(LocalFluidGlassModel provides FluidGlassModel.Liquid) {
          val chrome = rememberFluidChromeController()
          val fallback = rememberGlassBackdrop()
          val scroll = rememberFluidFloatingTabBarScrollConnection()
          val top = remember { FluidScrollToTopBus() }
          val backdrop = chrome.activeBackdrop.value ?: fallback
          Box(Modifier.fillMaxSize()) {
            ProvideFluidChrome(controller = chrome, bottomInset = FluidFloatingTabBarDefaults.ContentInset, scrollToTop = top) {
              Box(Modifier.fillMaxSize().fluidChromePages().nestedScroll(scroll)) {
                if (host) FluidPageHost(stack = listOf("radice"), onBack = {}) { FluidTabPages(selected = selected) { Tab(it) } }
                else FluidTabPages(selected = selected) { Tab(it) }
              }
            }
            Box(Modifier.align(Alignment.BottomCenter).padding(horizontal = FluidFloatingTabBarDefaults.HorizontalMargin,
              vertical = FluidFloatingTabBarDefaults.BottomMargin)) {
              FluidFloatingTabBar(selectedTabKey = selected, scrollConnection = scroll, backdrop = backdrop) {
                for (tab in tabs) tab(key = tab, title = { Text(tab) },
                  icon = { FluidIcon(imageVector = FluidIcons.Settings, contentDescription = null) }, onClick = { selected = tab })
              }
            }
          }
        }
      }
    }
    frames(60)
    finger = MaterialFinger(window.view)
    val edge = window.view.height - 150f * window.view.resources.displayMetrics.density
    val nodes = compose.onAllNodes(hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes()
      .map { it.boundsInRoot }.filter { it.top >= edge && it.width > 0f }
    bar = Rect(nodes.minOf { it.left }, nodes.minOf { it.top }, nodes.maxOf { it.right }, nodes.maxOf { it.bottom })
  }

  private fun tap(tab: String) {
    val at = Offset(bar.left + bar.width * (tabs.indexOf(tab) + 0.5f) / tabs.size, bar.center.y)
    finger.down(at)
    frames(3)
    finger.up(at)
    frames(20)
    // Dopo uno scorrimento la barra è raccolta e il tocco la apre soltanto: la scelta arriva allora da qui, come da un tasto.
    selected = tab
    frames(70)
  }

  private fun scroll() {
    val x = window.view.width / 2f
    var y = window.view.height * 0.6f
    finger.down(Offset(x, y))
    frames(1)
    repeat(12) { y -= 60f; finger.move(Offset(x, y)); frames(1) }
    finger.up(Offset(x, y))
  }

  private fun stillTab(host: Boolean) {
    scene(host)
    for (tab in tabs.drop(1)) tap(tab)
    val wrong = mutableListOf<String>()
    var releases = 0
    fun look(what: String) {
      if (preparing != tabs.associateWith { it != selected }) wrong += "$what: con $selected a vista i local sono di un'altra scheda, $preparing"
      for ((tab, glass) in states()) {
        if (tab == selected && glass.any { it.startsWith("S") }) wrong += "$what: $tab è a vista e sospesa, $glass"
        if (tab != selected && window.optics == GlassOptics.Protected) {
          if (glass.any { it.startsWith("S") }) releases++
          val held = glass.filter { !it.startsWith("S") && !isRead(it.substringAfter('#')) }
          if (held.isNotEmpty()) wrong += "$what: $tab è nascosta e tiene la cattura, $held"
        }
      }
    }
    scroll()
    frames(10)
    window.optics = GlassOptics.Protected
    frames(20)
    scroll()
    frames(120)
    look("scorse le impostazioni")
    for (round in 1..2) for (tab in listOf("misura", "storico")) {
      tap(tab)
      look("giro $round")
    }
    assertTrue("nessun vetro si è mai sospeso: la prova non guarda niente", releases > 0)
    assertTrue("la scena ha i suoi vetri, ${states()}", states()["misura"].orEmpty().size >= 3)
    assertEquals("", wrong.joinToString("\n"))
  }

  @Test fun theStillTabAfterTheSettings() = stillTab(host = false)

  @Test fun theSameInsideAHostPage() = stillTab(host = true)
}

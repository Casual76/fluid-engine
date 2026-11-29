package dev.antigravity.fluidengine.sample

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.Animation
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.GridView
import dev.antigravity.fluidengine.ui.fluid.icons.Home
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import org.junit.After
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
 * M5 · La piega della tab bar allo scorrimento, fotogramma per fotogramma, **senza disegno**: col vetro nuovo il palco
 * del piano usa il corpo a più lastre, che sotto Robolectric non compila («program is too large»), e la cattura cade.
 * Qui si leggono i fatti che non hanno bisogno dei pixel: i viaggi del piano (partenze, ripartenze, arrivi), dove stanno
 * i tasti della barra (i nodi cliccabili nella banda in basso) e quanto costa ogni fotogramma in composizione e layout.
 * Lo stesso col vetro di prima (la piega a elementi condivisi dell'engine 3), per confronto. `M5_DIR` per il CSV.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class M5FoldTraceTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private lateinit var connection: FluidFloatingTabBarScrollConnection
  private val out: File? = System.getenv("M5_DIR")?.takeIf { it.isNotBlank() }?.let(::File)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
  }

  private fun scene(liquid: Boolean) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(
          LocalFluidGlassModel provides if (liquid) FluidGlassModel.Liquid else FluidGlassModel.Classic,
          LocalContentColor provides MaterialTheme.colorScheme.onSurface,
        ) {
          val scroll = rememberFluidFloatingTabBarScrollConnection()
          connection = scroll
          val page = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize().nestedScroll(scroll)) {
            LazyColumn(state = rememberLazyListState(), modifier = Modifier.fillMaxSize().glassBackdropSource(page)) {
              items(400) { index ->
                Box(Modifier.fillMaxWidth().height(56.dp).background(if (index % 2 == 0) Color(0xFF7A9E7E) else Color(0xFFF4E9D8))) {
                  Text("Riga $index")
                }
              }
            }
            Box(
              Modifier.align(Alignment.BottomCenter).padding(
                horizontal = FluidFloatingTabBarDefaults.HorizontalMargin,
                vertical = FluidFloatingTabBarDefaults.BottomMargin,
              ),
            ) {
              FluidFloatingTabBar(selectedTabKey = "materiale", scrollConnection = scroll, backdrop = page) {
                listOf(
                  Triple("materiale", "Materiale", FluidIcons.Filled.Home),
                  Triple("fisica", "Fisica", FluidIcons.Filled.Animation),
                  Triple("controlli", "Controlli", FluidIcons.Filled.GridView),
                  Triple("chrome", "Chrome", FluidIcons.Filled.AutoAwesome),
                  Triple("impostazioni", "Impostazioni", FluidIcons.Settings),
                ).forEach { (key, label, icon) ->
                  tab(key = key, title = { Text(label) }, icon = { FluidIcon(imageVector = icon, contentDescription = null) }, onClick = {})
                }
              }
            }
          }
        }
      }
    }
    repeat(50) { frame() }
  }

  /** I tasti della barra adesso: l'unione dei nodi cliccabili nella banda in basso (150 dp). */
  private fun bar(): Rect? {
    val top = view.height - 150f * view.resources.displayMetrics.density
    val nodes = compose.onAllNodes(hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes()
      .map { it.boundsInRoot }.filter { it.top >= top && it.width > 0f }
    if (nodes.isEmpty()) return null
    return Rect(nodes.minOf { it.left }, nodes.minOf { it.top }, nodes.maxOf { it.right }, nodes.maxOf { it.bottom })
  }

  private fun trace(case: String, liquid: Boolean) {
    scene(liquid)
    val finger = MaterialFinger(view)
    val density = view.resources.displayMetrics.density
    // Un giro di riscaldamento (piega e riapertura), poi quello misurato: il primo giro paga la JIT.
    repeat(2) { round ->
      val rows = StringBuilder("fotogramma,ms,ns_fotogramma,ripiegata,viaggi,ripartenze,arrivi,sinistra,destra,alto,basso\n")
      var at = Offset(view.width / 2f, view.height * 0.55f)
      finger.down(at)
      val t0 = compose.mainClock.currentTime
      for (i in 0 until 60) {
        if (i < 56) {
          at = Offset(at.x, at.y - 10f * density)
          finger.move(at)
        } else if (i == 56) finger.up(at)
        val begin = System.nanoTime()
        frame()
        val cost = System.nanoTime() - begin
        val r = bar()
        rows.append(listOf(i, compose.mainClock.currentTime - t0, cost, connection.isInline,
          FluidGlassContainerDiagnostics.totalJourneys, FluidGlassContainerDiagnostics.totalRetargets,
          FluidGlassContainerDiagnostics.totalArrivals,
          r?.left ?: -1f, r?.right ?: -1f, r?.top ?: -1f, r?.bottom ?: -1f).joinToString(",")).append('\n')
      }
      assertTrue("$case: la barra si è ripiegata", connection.isInline)
      out?.let { dir ->
        File(dir, "$case-giro$round.csv").apply { parentFile?.mkdirs() }.writeText(rows.toString())
      }
      // Si riapre: il dito torna giù.
      at = Offset(view.width / 2f, view.height * 0.3f)
      finger.down(at)
      repeat(10) {
        at = Offset(at.x, at.y + 12f * density)
        finger.move(at)
        frame()
      }
      finger.up(at)
      repeat(60) { frame() }
    }
  }

  @Test fun `piega, vetro nuovo, traccia senza disegno`() = trace("traccia-piega-liquid", liquid = true)

  @Test fun `piega, vetro di prima, traccia senza disegno`() = trace("traccia-piega-classic", liquid = false)
}

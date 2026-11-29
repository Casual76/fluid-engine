package dev.antigravity.fluidengine.sample

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * M5b · Il fotogramma del tocco su una scheda, **misurato** nella galleria vera (le pagine vive di M5, la tab bar vera), al
 * PC. Sul Tab S9 quel fotogramma costa 34–64 ms (misura 13–36 ms, ricomposizione 12–19 ms): qui si vede **cosa** si fa,
 * fotogramma per fotogramma dal tocco, con il campionatore dello stack e il tracciatore delle composizioni
 * ([M5bStackSampler], [M5bCompositionTracer]). Prima i giri di riscaldamento (la JIT), poi i tocchi misurati.
 *
 * Con `M5B_DIR` scrive `profilo/<caso>-*.txt`; le asserzioni dicono solo che il tocco ha cambiato scheda.
 */
@OptIn(InternalComposeTracingApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class M5bTapProfileTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out: File? = System.getenv("M5B_DIR")?.takeIf { it.isNotBlank() }?.let { File(it, "profilo") }
  private lateinit var nav: GalleryNav
  private lateinit var view: View
  private lateinit var finger: MaterialFinger

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  @After fun stop() {
    Composer.setTracer(null)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      frame()
      left -= 16
    }
  }

  private fun show(liquid: Boolean, start: String) {
    if (liquid) FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    nav = GalleryNav(listOf(GalleryEntry.Tab(start)))
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        Gallery(settings = EngineSettings(), onSettingsChange = {}, nav = nav, tools = GalleryTools())
      }
    }
    advance(1_500)
    finger = MaterialFinger(view)
  }

  private fun tabCenter(label: String): Offset {
    val band = view.height - 150f * view.resources.displayMetrics.density
    return compose.onAllNodesWithText(label, useUnmergedTree = true).fetchSemanticsNodes()
      .map { it.boundsInRoot }.first { it.width > 0f && it.top >= band }.center
  }

  private class Timing(val compose: Long, val traversal: Long)

  /**
   * Un tocco sulla scheda [label] col dito (giù, un fotogramma, su): il clic arriva al rilascio e la scheda cambia nel
   * fotogramma dopo, `f0`. Per i primi [frames] fotogrammi da lì il tempo della composizione (l'orologio di Compose) e
   * quello del giro della vista (misura, posa, disegno).
   */
  private fun tap(label: String, frames: Int, onFrame: (Int) -> Unit = {}, afterFrame: (Int) -> Unit = {}): List<Timing> {
    val at = tabCenter(label)
    finger.down(at)
    frame()
    finger.up(at)
    val timings = ArrayList<Timing>()
    for (i in 0 until frames) {
      onFrame(i)
      Snapshot.sendApplyNotifications()
      val t0 = System.nanoTime()
      compose.mainClock.advanceTimeByFrame()
      val t1 = System.nanoTime()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
      val t2 = System.nanoTime()
      afterFrame(i)
      timings += Timing(t1 - t0, t2 - t1)
    }
    advance(700)
    return timings
  }

  private fun profile(case: String, liquid: Boolean, a: String, routeA: String, b: String, routeB: String) {
    show(liquid, routeA)
    // Riscaldamento: la prima visita di B (la pagina si compone) e quattro andate e ritorni.
    repeat(5) {
      tap(b, 4)
      tap(a, 4)
    }
    assertEquals(routeA, nav.route)

    // I tempi senza strumenti: otto tocchi, quattro per verso.
    val frames = 6
    val plain = ArrayList<List<Timing>>()
    repeat(4) {
      plain += tap(b, frames)
      plain += tap(a, frames)
    }
    val times = buildString {
      appendLine("$case: tempi al PC per fotogramma dal tocco (ms, composizione + giro della vista), otto tocchi")
      for (i in 0 until frames) {
        val c = plain.map { it[i].compose / 1e6 }.sorted()
        val t = plain.map { it[i].traversal / 1e6 }.sorted()
        appendLine("f$i: composizione mediana %.2f (%.2f–%.2f), giro mediana %.2f (%.2f–%.2f)".format(
          c[c.size / 2], c.first(), c.last(), t[t.size / 2], t.first(), t.last()))
      }
    }
    println(times)

    // Il campionatore: otto tocchi, i fotogrammi da f0 a f2 etichettati.
    val sampler = M5bStackSampler(Thread.currentThread())
    try {
      repeat(4) {
        for (label in listOf(b, a)) {
          tap(label, 4, onFrame = { i -> sampler.tag = if (i < 3) "f$i" else "" }, afterFrame = { sampler.tag = "" })
        }
      }
    } finally {
      sampler.stop()
    }
    val stacks = sampler.report()

    // Il tracciatore: quattro tocchi, i fotogrammi da f0 a f4 (in f3 parte la bolla).
    val tracer = M5bCompositionTracer()
    Composer.setTracer(tracer)
    repeat(2) {
      for (label in listOf(b, a)) {
        tap(label, 6, onFrame = { i -> tracer.tag = if (i < 5) "f$i" else "" }, afterFrame = { tracer.tag = "" })
      }
    }
    Composer.setTracer(null)
    val groups = tracer.report()
    assertEquals(routeA, nav.route)

    out?.let { dir ->
      dir.mkdirs()
      File(dir, "$case-tempi.txt").writeText(times)
      File(dir, "$case-stack.txt").writeText(stacks)
      File(dir, "$case-composable.txt").writeText(groups)
    }
  }

  @Test fun `tocco Impostazioni e Controlli, vetro di prima`() =
    profile("controlli-impostazioni-classic", liquid = false, a = "Controlli", routeA = RouteControls, b = "Impostazioni", routeB = RouteSettings)

  @Test fun `tocco Impostazioni e Controlli, vetro nuovo`() =
    profile("controlli-impostazioni-liquid", liquid = true, a = "Controlli", routeA = RouteControls, b = "Impostazioni", routeB = RouteSettings)

  @Test fun `tocco Materiale e Impostazioni, vetro nuovo`() =
    profile("materiale-impostazioni-liquid", liquid = true, a = "Materiale", routeA = RouteMaterial, b = "Impostazioni", routeB = RouteSettings)
}

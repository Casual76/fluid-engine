@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScrollEdge
import dev.antigravity.fluidengine.ui.fluid.FluidScrollEdgeSide
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassStateDump
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
 * R39 · F8.84 · La prima volta che la striscia in cima compare **sfoca subito**, anche se la pagina è rimasta ferma in cima
 * più di un secondo. La lettura della memoria scade dopo un secondo: se la striscia la trova vecchia, o non si è preparata
 * quando è stata posata, rimanda la cattura e il primo fotogramma esce senza sfocatura.
 *
 * Qui la lettura scade apposta e si guarda lo stato dei vetri: la striscia prende la sua memoria e non aspetta mai una lettura. Non dipende dall'ordine delle prove né dal carico
 * del PC.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class R39ScrollEdgeFirstBlurTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    GlassStateDump.activateForTesting(true)
  }

  @After fun stop() {
    GlassStateDump.activateForTesting(false)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  /** Un fotogramma di Compose: composizione e posa, senza disegno. */
  private fun step() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  /** Un fotogramma, disegnato davvero. */
  private fun frame() {
    step()
    val view = compose.activity.window.decorView
    val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(compose.activity.window, image, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    image.recycle()
    assertEquals(PixelCopy.SUCCESS, result)
  }

  /** I vetri vivi che catturano o hanno catturato: quante volte hanno aspettato la lettura, e la memoria che tengono. */
  private fun glass(): List<Pair<Int, Long>> = GlassStateDump.dump().mapNotNull { line ->
    val waits = Regex("""awaitReading=(\d+)""").find(line) ?: return@mapNotNull null
    waits.groupValues[1].toInt() to (Regex(""" bytes=(\d+)""").find(line)?.groupValues?.get(1)?.toLong() ?: 0L)
  }

  /** Una lunga sosta: la lettura della memoria ha tre secondi, e scade dopo uno. */
  private fun rest() {
    val resources = FluidGlassResources.get(compose.activity)
    ReflectionHelpers.setField(resources, "allocationReadingAtNs", SystemClock.elapsedRealtimeNanos() - 3_000_000_000L)
    assertFalse("la lettura della memoria è scaduta", resources.allocationReadingFresh)
  }

  private fun content(content: @Composable () -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, content = content)
    }
    repeat(8) { frame() }
  }

  /** Il primo disegno della striscia, appena posata, e quelli in cui compare: nessuno esce senza la sua cattura. */
  private fun check(moment: String) {
    val seen = glass()
    assertTrue("$moment, la striscia ha preso più di 1 MiB: $seen", seen.any { it.second > 1L shl 20 })
    assertEquals("$moment, disegni usciti senza sfocatura in attesa della lettura: $seen", 0, seen.sumOf { it.first })
  }

  @Test fun laStrisciaDaSolaNonAspettaLaMemoria() {
    var amount by mutableFloatStateOf(0f)
    var mounted by mutableStateOf(false)
    content {
      val page = rememberGlassBackdrop()
      Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color(0xFF1E5BD8)))
        // Le misure della barra di una pagina vera: 800 × 221 px, sopra il MiB solo contando anche il filtro.
        if (mounted) FluidScrollEdge(page, FluidScrollEdgeSide.Top, height = 46.dp, controlHeight = 46.dp, intensity = { amount })
      }
    }
    rest()
    compose.runOnUiThread { mounted = true }
    repeat(4) { frame() }
    check("appena posata")
    rest()
    for (step in 1..6) {
      compose.runOnUiThread { amount = step / 6f }
      frame()
    }
    check("alla comparsa")
  }

  @Test fun inUnaPaginaVeraFermaInCimaNonAspettaLaMemoria() {
    var page by mutableStateOf(false)
    content {
      if (page) FluidScreen(title = "Posta") {
        items(40) { Box(Modifier.fillMaxWidth().height(72.dp).background(Color(0xFF1E5BD8))) }
      }
    }
    rest()
    compose.runOnUiThread { page = true }
    repeat(40) { frame() }
    rest()
    val list = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)).fetchSemanticsNodes()
      .first { it.boundsInRoot.height > 400f }
    repeat(12) {
      compose.runOnUiThread { list.config[SemanticsActions.ScrollBy].action?.invoke(0f, 40f) }
      frame()
    }
    check("pagina scorsa")
  }

  /** La pagina è pronta ma la finestra non si è ancora disegnata, per esempio sotto la schermata di avvio. */
  @Test fun unaStrisciaPosataEMaiDisegnataSfocaAlPrimoDisegno() {
    var amount by mutableFloatStateOf(0f)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val page = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color(0xFF1E5BD8)))
          FluidScrollEdge(page, FluidScrollEdgeSide.Top, height = 46.dp, controlHeight = 46.dp, intensity = { amount })
        }
      }
    }
    repeat(8) { step() }
    assertEquals("mai disegnata, la striscia non tiene memoria", listOf(0 to 0L), glass())
    rest()
    compose.runOnUiThread { amount = 1f }
    repeat(3) { step() }
    frame()
    check("al primo disegno")
  }
}

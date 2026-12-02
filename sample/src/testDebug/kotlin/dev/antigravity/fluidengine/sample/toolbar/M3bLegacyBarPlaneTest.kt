@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.toolbar

import android.os.Looper
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.navigation.NavHostController
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidBarAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.fluid.icons.Star
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog

/**
 * M3b · La barra delle pagine scritta con le `actions` di sempre (`FluidScreen(actions = …)`, la scena «Pagine» della
 * galleria), dentro un host. Sul tablet di M3 i suoi tasti nascevano e morivano da un puntino (il seme di un pixel
 * dell'engine 3), anche l'indietro toccato: la comparsa di M3 passava solo per la barra dichiarata. La scelta di Alessio
 * del 28/11 vale **in tutte le barre**: chi compare cresce dal suo centro (da ~0,6) senza rimbalzo; chi se ne va da solo
 * va leggermente verso il centro e svanisce; il tasto toccato che se ne va esce come il «play».
 *
 * Come [M3BarAppearDisappearTest]: il palco si legge dal suo registro (`log.tag.FluidGlass` VERBOSE, riga `PALCO`), col
 * vetro vero (verdetti degli shader accettati) e senza disegnare (il corpo del vetro in viaggio non compila in Robolectric).
 * La pagina A ha «Cerca»; B l'indietro, «Condividi» e «Preferito».
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class M3bLegacyBarPlaneTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var diagnosticsWere = false
  private lateinit var nav: NavHostController

  @Before
  fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    diagnosticsWere = FluidGlassDiagnostics.enabled
    FluidGlassDiagnostics.enabled = true
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    ShadowLog.setLoggable("FluidGlass", Log.VERBOSE)
  }

  @After
  fun stop() {
    FluidGlassDiagnostics.enabled = diagnosticsWere
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    ShadowLog.setLoggable("FluidGlass", Log.INFO)
  }

  private fun frame(ms: Long = 16) {
    compose.mainClock.advanceTimeBy(ms)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    Snapshot.sendApplyNotifications()
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      frame()
      left -= 16
    }
  }

  private fun scene() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val controller = rememberFluidNavController()
        nav = controller
        FluidNavHost(navController = controller, startDestination = "a", modifier = Modifier.fillMaxSize()) {
          composable("a") {
            FluidScreen(
              title = "A",
              actions = { FluidBarAction(icon = FluidIcons.Search, contentDescription = "Cerca", onClick = {}) },
            ) {}
          }
          composable("b") {
            FluidScreen(
              title = "B",
              onBack = { controller.popBackStack() },
              actions = {
                FluidBarAction(icon = FluidIcons.Share, contentDescription = "Condividi", onClick = {})
                FluidBarAction(icon = FluidIcons.Filled.Star, contentDescription = "Preferito", onClick = {})
              },
            ) {}
          }
        }
      }
    }
    advance(800)
  }

  /** Le lastre del palco dal registro, una per campo e fotogramma: (t, campo, lastre nel contenitore). */
  private class Stage(val t: Double, val field: Int, val slabs: List<Rect>)

  private val slabPattern = Regex("""\[(-?[\d.E]+),(-?[\d.E]+),(-?[\d.E]+),(-?[\d.E]+) r=""")

  /** Il riquadro del campo nel contenitore (`nodo=Rect.fromLTRB(…)`): le lastre sono nelle sue coordinate. */
  private val nodePattern = Regex("""nodo=Rect\.fromLTRB\((-?[\d.E]+), (-?[\d.E]+), (-?[\d.E]+), (-?[\d.E]+)\)""")

  private fun stageLog(): List<Stage> = ShadowLog.getLogsForTag("FluidGlass").mapNotNull { item ->
    val msg = item.msg ?: return@mapNotNull null
    if (!msg.startsWith("PALCO")) return@mapNotNull null
    val t = Regex("""t=([\d.]+)""").find(msg)!!.groupValues[1].toDouble()
    val field = Regex("""campo=(\d+)""").find(msg)!!.groupValues[1].toInt()
    val node = nodePattern.find(msg)?.destructured?.let { (l, top, _, _) -> l.toFloat() to top.toFloat() } ?: (0f to 0f)
    val slabs = slabPattern.findAll(msg).map { m ->
      val (l, top, r, b) = m.destructured
      Rect(l.toFloat(), top.toFloat(), r.toFloat(), b.toFloat()).translate(node.first, node.second)
    }.toList()
    Stage(t, field, slabs)
  }

  /** `ShadowLog.clear()` azzera anche i livelli: il registro del palco va riacceso subito dopo. */
  private fun clearLog() {
    ShadowLog.clear()
    ShadowLog.setLoggable("FluidGlass", Log.VERBOSE)
  }

  /** Le larghezze nel tempo delle lastre che stanno a sinistra (l'indietro) o a destra (le azioni) di [mid]. */
  private fun widths(stages: List<Stage>, leading: Boolean, mid: Float): List<Pair<Double, Float>> =
    stages.flatMap { s -> s.slabs.map { s.t to it } }
      .filter { (_, slab) -> (slab.center.x < mid) == leading }
      .map { (t, slab) -> t to slab.width }

  @Test fun `il push fa crescere dal centro l'indietro e il tasto nuovo, il tocco sull'indietro lo fa uscire come il play`() {
    scene()
    val mid = compose.activity.window.decorView.width / 2f
    clearLog()
    compose.runOnUiThread { nav.navigate("b") }
    Snapshot.sendApplyNotifications()
    advance(900)
    val push = stageLog()
    val back = widths(push, leading = true, mid = mid)
    assertTrue("il palco dell'indietro che arriva deve esserci (registro: ${push.size} righe, viaggi " +
      "${FluidGlassContainerDiagnostics.totalJourneys}): $back", back.size >= 5)
    val rest = back.last().second
    assertTrue("l'indietro nasce piccolo, da ~0,6 della sua misura: ${back.first().second} su $rest ($back)",
      back.first().second <= rest * 0.7f)
    assertTrue("l'indietro non supera mai la sua misura: $back", back.all { it.second <= rest + 0.5f })
    back.zipWithNext().forEach { (a, b) -> assertTrue("l'indietro cresce senza tornare indietro: $a → $b", b.second >= a.second - 0.25f) }
    // A destra: «Preferito» prende il posto di «Cerca» (lo stesso vetro), «Condividi» è nuovo e cresce dal centro.
    val trailing = widths(push, leading = false, mid = mid)
    val smallest = trailing.minOfOrNull { it.second }
    assertTrue("a destra un tasto nuovo cresce dal centro: $trailing", smallest != null && smallest <= rest * 0.75f)
    assertTrue("a destra niente supera la misura di un tasto: $trailing", trailing.all { it.second <= rest * 1.06f + 0.5f })

    // Il dito vero sull'indietro: giù, tenuto 128 ms, su. Il clic arriva al rilascio e la pagina torna ad A.
    clearLog()
    compose.onNodeWithContentDescription("Indietro").performTouchInput { down(center) }
    Snapshot.sendApplyNotifications()
    advance(128)
    compose.onNodeWithContentDescription("Indietro").performTouchInput { up() }
    Snapshot.sendApplyNotifications()
    advance(900)
    assertEquals("il tocco riporta ad A", "a", nav.currentBackStackEntry?.destination?.route)
    val touched = widths(stageLog(), leading = true, mid = mid)
    assertTrue("il palco dell'indietro toccato deve esserci: $touched", touched.size >= 5)
    val start = touched.first().second
    assertTrue("l'indietro toccato esce come il «play»: il contorno si allarga ($touched)", touched.maxOf { it.second } >= start * 1.05f)
  }
}

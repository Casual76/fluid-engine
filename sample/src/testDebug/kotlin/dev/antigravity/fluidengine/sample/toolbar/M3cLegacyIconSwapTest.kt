@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.toolbar

import android.os.Looper
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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
 * M3c · «Pagine»: l'azione che prende il posto di un'altra (Tab S9, turno A della R10, difetto 1 di M3b). Nella riga di
 * una barra di sempre (M3b) l'identità di un vetro è il suo posto: «Preferito» di B è lo stesso vetro di «Cerca» di A, e
 * il rapporto di M3b diceva «cambia solo l'icona, sfocandosi». Sul tablet l'icona cambiava **di colpo**, nel fotogramma
 * del tocco: il nodo nuovo ereditava l'aspetto nitido del vecchio (la regola di F6B.15 per un tasto rifatto con lo stesso
 * contenuto) e il vecchio spariva.
 *
 * Come [M3bLegacyBarPlaneTest]: col vetro vero (verdetti accettati) e senza disegnare; la parte del contenuto di ogni volo
 * si legge dal registro del palco (`log.tag.FluidGlass` VERBOSE, riga `CONTENUTI`, a ogni partenza del viaggio): al posto
 * all'estremo destro l'azione nuova deve **entrare sfocata** (`Center`, R7 alla sua misura) e la vecchia **uscire**
 * (`Exit`), all'andata e al ritorno.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xhdpi")
class M3cLegacyIconSwapTest {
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

  /** `ShadowLog.clear()` azzera anche i livelli: il registro del palco va riacceso subito dopo. */
  private fun clearLog() {
    ShadowLog.clear()
    ShadowLog.setLoggable("FluidGlass", Log.VERBOSE)
  }

  /** Le righe `CONTENUTI` del registro, in ordine: una per partenza (o ripartenza) del viaggio. */
  private fun contents(): List<String> = ShadowLog.getLogsForTag("FluidGlass").mapNotNull { it.msg }
    .filter { it.startsWith("CONTENUTI") }

  /**
   * La parte del contenuto al posto all'estremo destro alla prima partenza che lo porta: chi entra e chi esce. «-» se chi
   * esce non ha niente da mostrare: in Robolectric i contenuti non si disegnano, e un contenuto mai registrato non resta
   * fra le uscenti (la sua uscita sfocata si vede sul tablet).
   */
  private fun trailingSwap(lines: List<String>): Pair<String, String>? {
    val place = Regex("""\[FluidGlassBarRowPlace\(leading=false, rank=0\) Matched entra=(\S+) esce=(\S+)]""")
    return lines.firstNotNullOfOrNull { line -> place.find(line)?.let { it.groupValues[1] to it.groupValues[2] } }
  }

  @Test fun `l'azione che prende il posto di un'altra entra sfocata mentre la vecchia esce, all'andata e al ritorno`() {
    scene()
    clearLog()
    compose.runOnUiThread { nav.navigate("b") }
    Snapshot.sendApplyNotifications()
    advance(900)
    assertTrue("il viaggio della barra deve partire (registro: ${contents().size} righe)", contents().isNotEmpty())
    val push = trailingSwap(contents())
    assertEquals("A → B, «Cerca» → «Preferito» nello stesso vetro: la nuova entra sfocata alla sua misura (" +
      "${contents().joinToString(" | ")})", "Center", push?.first)
    assertTrue("la vecchia esce con R7, o non c'è niente da far uscire: ${push?.second}", push?.second == "Exit" || push?.second == "-")

    clearLog()
    compose.runOnUiThread { nav.popBackStack() }
    Snapshot.sendApplyNotifications()
    advance(900)
    assertEquals("torna ad A", "a", nav.currentBackStackEntry?.destination?.route)
    val pop = trailingSwap(contents())
    assertEquals("B → A, «Preferito» → «Cerca»: lo stesso (${contents().joinToString(" | ")})", "Center", pop?.first)
    assertTrue("la vecchia esce con R7, o non c'è niente da far uscire: ${pop?.second}", pop?.second == "Exit" || pop?.second == "-")
  }
}

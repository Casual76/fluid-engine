package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassMenuButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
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
 * R36 · M-145a (Pampa Mail, `FluidFileViewerSheet`): un `FluidGlassModalHost` dentro un foglio non parte dall'origine
 * della finestra. Il pannello del menu si risolve in coordinate dell'host, mentre la scelta parla in pixel della radice
 * (la geometria del pannello di vetro e il tocco): senza la traslazione, toccare «Apri con…» sceglieva «Stampa».
 *
 * Un tocco vero (`performTouchInput { click() }`, non `performClick()`, che passa dalla semantica e salta il hit-test del
 * dito) al centro della seconda voce di un menu di quattro, con l'host spostato in basso di 110 dp come in un foglio.
 */
@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h760dp-xhdpi")
class R36M145MenuHitTestTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  @Before
  fun setUp() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After
  fun tearDown() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun stepFrame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun advanceFrames(count: Int) = repeat(count) { stepFrame() }

  private fun openNestedMenu(chosen: MutableList<String>, sheetTop: Int) {
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false)) {
        Column(Modifier.fillMaxSize()) {
          // Il bordo alto del foglio: tutto quello che segue (pagina e host dei modali) parte da qui.
          Spacer(Modifier.fillMaxWidth().height(sheetTop.dp))
          val host = rememberFluidGlassModalHostState()
          val backdrop = rememberGlassBackdrop()
          CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
            Box(Modifier.fillMaxSize()) {
              Box(
                modifier = Modifier
                  .fillMaxSize()
                  .glassBackdropSource(backdrop)
                  .padding(24.dp),
                contentAlignment = Alignment.TopEnd,
              ) {
                FluidGlassMenuButton(
                  text = "Altro",
                  onClick = {},
                  actions = {
                    listOf(
                      FluidContextAction("Condividi") { chosen += "condividi" },
                      FluidContextAction("Apri con…") { chosen += "apri" },
                      FluidContextAction("Stampa") { chosen += "stampa" },
                      FluidContextAction("Elimina") { chosen += "elimina" },
                    )
                  },
                  backdrop = backdrop,
                )
              }
              FluidGlassModalHost(state = host, backdrop = backdrop)
            }
          }
        }
      }
    }
    advanceFrames(8)
    val menuButton = compose.onAllNodesWithText("Altro")
      .fetchSemanticsNodes()
      .first { SemanticsActions.OnLongClick in it.config }
    compose.runOnUiThread { menuButton.config[SemanticsActions.OnLongClick].action?.invoke() }
    // Il menu arriva e si posa: la geometria della scelta e' quella a riposo.
    advanceFrames(40)
    compose.onAllNodesWithText("Apri con…").onFirst().assertIsDisplayed()
  }

  @Test
  fun `M-145a nell'host spostato di 110 dp il tocco sulla seconda voce sceglie la seconda e mai la terza`() {
    val chosen = mutableListOf<String>()
    openNestedMenu(chosen, sheetTop = 110)
    compose.onAllNodesWithText("Apri con…").onFirst().performTouchInput { click() }
    advanceFrames(40)
    assertEquals(listOf("apri"), chosen)
  }

  @Test
  fun `M-145a con l'host alla radice il tocco sceglie la voce toccata come prima`() {
    val chosen = mutableListOf<String>()
    openNestedMenu(chosen, sheetTop = 0)
    compose.onAllNodesWithText("Apri con…").onFirst().performTouchInput { click() }
    advanceFrames(40)
    assertEquals(listOf("apri"), chosen)
  }
}

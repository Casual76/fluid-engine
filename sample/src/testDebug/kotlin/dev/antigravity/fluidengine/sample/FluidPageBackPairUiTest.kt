package dev.antigravity.fluidengine.sample

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.page.FluidPageDismiss
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.page.FluidPageHostState
import dev.antigravity.fluidengine.ui.page.FluidPageMove
import dev.antigravity.fluidengine.ui.page.rememberFluidPageHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * La pila che cambia sotto un gesto indietro già cominciato, sull'host vero: col dito dal bordo, da destra a sinistra, col
 * gesto di sistema, tirando in giù. L'app toglie la cima con `dropLast(1)`, come nell'esempio dell'host: chiamata per una
 * pagina che nel frattempo è diventata la radice, resterebbe senza pagine.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class FluidPageBackPairUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var stack by mutableStateOf(listOf("A", "B"))
  private var backs = 0
  private var handled = 0
  private var guarded by mutableStateOf(false)
  private lateinit var state: FluidPageHostState

  /** Le pagine in composizione adesso. */
  private val composed = mutableSetOf<String>()

  private fun show(direction: LayoutDirection = LayoutDirection.Ltr, dismiss: FluidPageDismiss = FluidPageDismiss.None) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
          state = rememberFluidPageHostState()
          FluidPageHost(
            stack, onBack = { backs++; stack = stack.dropLast(1) }, state = state, dismiss = { dismiss },
          ) { page ->
            DisposableEffect(page) {
              composed += page
              onDispose { composed -= page }
            }
            if (page == "B") BackHandler(guarded) { handled++; stack = listOf("B") }
            Box(Modifier.fillMaxSize()) { Text(page) }
          }
        }
      }
    }
    compose.waitForIdle()
    assertEquals(setOf("A", "B"), composed)
  }

  private fun replace(pages: List<String>) {
    compose.runOnIdle { stack = pages }
    compose.waitForIdle()
  }

  /** Una scrittura dell'app a orologio fermo: chi compone la vede al fotogramma dopo. */
  private fun now(write: () -> Unit) = compose.runOnUiThread {
    write()
    Snapshot.sendApplyNotifications()
  }

  /** Il dito dal bordo d'ingresso, oltre metà schermo, ancora giù. */
  private fun swipe(sign: Int = 1) {
    compose.onRoot().performTouchInput {
      down(Offset(if (sign > 0) 5f else width - 5f, 300f))
      repeat(55) { moveBy(Offset(8f * sign, 0f), delayMillis = 16L) }
    }
    compose.waitForIdle()
    assertTrue("il gesto c'è: ${state.progress}", state.isInteractive && state.progress > 0.5f)
  }

  /** Rilascio lanciato: anche la spinta direbbe di uscire. */
  private fun fling(sign: Int = 1) {
    compose.onRoot().performTouchInput {
      repeat(4) { moveBy(Offset(30f * sign, 0f), delayMillis = 8L) }
      up()
    }
    compose.waitForIdle()
  }

  private fun assertHome(vararg pages: String) {
    assertEquals(pages.toList(), stack)
    assertEquals("onBack", 0, backs)
    assertEquals(FluidPageMove.None, state.kind)
    assertEquals("solo la cima e quella sotto", pages.takeLast(2).toSet(), composed)
    assertFalse(compose.activity.isFinishing)
  }

  @Test fun `il dito rilasciato oltre meta non svuota la pila`() {
    show()
    swipe()
    replace(listOf("B"))
    compose.onRoot().performTouchInput { up() }
    compose.waitForIdle()
    assertHome("B")
  }

  @Test fun `nemmeno lanciando e da destra a sinistra`() {
    show(LayoutDirection.Rtl)
    swipe(sign = -1)
    replace(listOf("B"))
    fling(sign = -1)
    assertHome("B")
  }

  @Test fun `la pagina sostituita sotto annulla e quella nuova e subito al suo posto`() {
    show()
    swipe()
    compose.mainClock.autoAdvance = false
    now { stack = listOf("C", "B") }
    repeat(3) { compose.mainClock.advanceTimeByFrame() }
    assertTrue("sta tornando", state.isMoving && !state.isInteractive)
    assertEquals("quella tolta non è più composta", setOf("B", "C"), composed)
    compose.mainClock.autoAdvance = true
    fling()
    assertHome("C", "B")
  }

  @Test fun `la pila riordinata sotto il dito resta come l ha messa l app`() {
    show()
    swipe()
    replace(listOf("B", "A"))
    assertHome("B", "A")
    fling()
    assertHome("B", "A")
  }

  @Test fun `quello che cambia piu in basso non ferma il dito`() {
    stack = listOf("Z", "A", "B")
    show()
    swipe()
    replace(listOf("A", "B"))
    assertTrue(state.isInteractive)
    fling()
    assertEquals(listOf("A"), stack)
    assertEquals(1, backs)
  }

  @Test fun `la chiusura verso il basso non svuota la pila`() {
    show(dismiss = FluidPageDismiss.Down)
    compose.onRoot().performTouchInput {
      down(Offset(360f, 300f))
      repeat(50) { moveBy(Offset(0f, 14f), delayMillis = 16L) }
    }
    compose.waitForIdle()
    assertTrue("il gesto c'è: ${state.progress}", state.isInteractive && state.progress > 0.4f)
    replace(listOf("B"))
    compose.onRoot().performTouchInput {
      repeat(4) { moveBy(Offset(0f, 30f), delayMillis = 8L) }
      up()
    }
    compose.waitForIdle()
    assertHome("B")
  }

  private val system get() = compose.activity.onBackPressedDispatcher

  private fun event(x: Float, progress: Float) = BackEventCompat(x, 600f, progress, BackEventCompat.EDGE_LEFT)

  private fun systemHold() {
    compose.runOnUiThread {
      system.dispatchOnBackStarted(event(4f, 0f))
      for (x in 1..10) system.dispatchOnBackProgressed(event(x * 45f, x / 12f))
    }
    compose.waitForIdle()
    assertTrue(state.isInteractive && state.progress > 0.5f)
  }

  @Test fun `il gesto di sistema annullato non chiude l app al posto della pagina`() {
    show()
    systemHold()
    replace(listOf("B"))
    compose.runOnIdle {
      assertTrue("il sistema deve poter finire il gesto con noi", system.hasEnabledCallbacks())
      system.dispatchOnBackProgressed(event(600f, 0.9f))
      system.onBackPressed()
    }
    compose.waitForIdle()
    assertHome("B")
    assertFalse("dalla radice l'indietro torna del sistema", system.hasEnabledCallbacks())
    compose.runOnIdle { system.onBackPressed() }
    assertTrue(compose.activity.isFinishing)
    assertEquals(0, backs)
  }

  @Test fun `il gesto di sistema continua con la pagina giusta sotto`() {
    stack = listOf("Z", "A", "B")
    show()
    systemHold()
    replace(listOf("A", "B"))
    compose.runOnIdle { system.onBackPressed() }
    compose.waitForIdle()
    assertEquals(listOf("A"), stack)
    assertEquals(1, backs)
    assertFalse(compose.activity.isFinishing)
  }

  @Test fun `se risponde il gestore della pagina e lei diventa la radice nessuno la toglie`() {
    guarded = true
    show()
    swipe()
    fling()
    assertEquals(1, handled)
    assertHome("B")
  }
}

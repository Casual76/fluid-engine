package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionState
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarScope
import dev.antigravity.fluidengine.ui.fluid.toolbar.selection
import dev.antigravity.fluidengine.ui.page.FluidPageChrome
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.LocalFluidRouteFront
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R36 · E-106 (Pampa Archive): il back della selezione è della pagina **davanti**. Una schermata coperta in
 * `FluidNavHost`, o su una scheda non attiva di `FluidTabPages`, resta composta con la sua selezione aperta
 * (`toolbar = { selection(...) }`): prima il suo gestore restava acceso e rubava il back alla pagina davanti. La rotta
 * lo dice con `LocalFluidRouteFront`; qui lo si dà a mano, per `FluidScreen` e per `FluidPageChrome`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class R36E106SelectionBackFrontTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  /** Chi riceve il back quando la selezione lo lascia passare: la pagina davanti, qui un contatore dell'attività. */
  private fun installFrontPageBack(): IntArray {
    val received = intArrayOf(0)
    compose.runOnUiThread {
      compose.activity.onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
          received[0]++
        }
      })
    }
    return received
  }

  private fun pressBack() {
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    advance(160)
  }

  private fun selectionToolbar(state: FluidSelectionState<Int>): FluidToolbarScope.() -> Unit = {
    selection(state, 1, null, {}) {}
  }

  private fun checkRoute(content: @Composable (FluidToolbarScope.() -> Unit) -> Unit) {
    val received = installFrontPageBack()
    val state = FluidSelectionState<Int>()
    val front: MutableState<Boolean> = mutableStateOf(false)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidRouteFront provides front) {
          content(selectionToolbar(state))
        }
      }
    }
    compose.runOnUiThread {
      state.select(7)
      Snapshot.sendApplyNotifications()
    }
    advance(400)
    assertTrue(state.isActive)

    // Coperta: il back va alla pagina davanti e la selezione dietro resta aperta.
    pressBack()
    assertEquals("la pagina davanti riceve il back", 1, received[0])
    assertTrue("la selezione della pagina coperta resta aperta", state.isActive)

    // Davanti di nuovo: il back esce dalla selezione, e la pagina non lo riceve.
    // La scrittura arriva alla composizione al prossimo fotogramma: con l'orologio fermo la si annuncia e si lasciano
    // passare abbastanza fotogrammi perche' il gestore si riaccenda anche su una macchina carica.
    compose.runOnUiThread {
      front.value = true
      Snapshot.sendApplyNotifications()
    }
    advance(480)
    pressBack()
    assertFalse("davanti, il back esce dalla selezione", state.isActive)
    assertEquals(1, received[0])
  }

  @Test
  fun `E-106 FluidScreen coperta con la selezione aperta non ruba il back`() = checkRoute { toolbar ->
    FluidScreen(title = "Fotografie", toolbar = toolbar) {
      items(6) { Text("Foto $it", Modifier.height(56.dp)) }
    }
  }

  @Test
  fun `E-106 FluidPageChrome coperta con la selezione aperta non ruba il back`() = checkRoute { toolbar ->
    Box(Modifier.fillMaxSize()) {
      FluidPageChrome(title = "Documento", toolbar = toolbar)
    }
  }
}

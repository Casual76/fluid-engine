package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionState
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabRole
import dev.antigravity.fluidengine.ui.fluid.FluidTabSearchActivation
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.History
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.toolbar.selection
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidTheme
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
 * R37.1 · revisione · Guardia: la **selezione sulla prima pagina della ricerca** esce prima del «torna alla scheda di prima»
 * della chrome, anche dopo un giro di schede.
 *
 * Il gestore della selezione (`FluidSelectionBackEffect`) dalla R37.1 entra nella fila quando è composto, come i
 * `BackHandler` di androidx 1.13 (prima entrava a `START`). Tornando sulla ricerca la selezione si compone di nuovo (la
 * scheda nascosta non la tiene) nello stesso passo in cui nasce il «torna alla scheda di prima» della chrome: qui si
 * controlla che Indietro esca dalla selezione e non cambi scheda, col campo in cima alla pagina (tablet) e col tondo della
 * tab bar (telefono). Verde su `c88891c6`, su `369aa584` (la prima versione della R37.1) e dopo la correzione.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w800dp-h1280dp-mdpi")
class R371SearchRootSelectionBackTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var selected by mutableStateOf("recenti")
  private var query by mutableStateOf("")
  private val state = FluidSelectionState<Int>()

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun write(block: () -> Unit) = compose.runOnIdle {
    block()
    Snapshot.sendApplyNotifications()
  }

  @Composable
  private fun TabHost(tab: String) {
    val controller = rememberFluidNavController()
    FluidNavHost(controller, "radice") {
      composable("radice") {
        if (tab == "cerca") {
          FluidScreen(title = "Cerca", toolbar = { selection(state, 1, null, {}) {} }) {
            items(6) { Text("Risultato $it", Modifier.height(56.dp)) }
          }
        } else {
          Text("Radice $tab")
        }
      }
    }
  }

  private fun show(width: Dp) {
    compose.mainClock.autoAdvance = false
    val items = listOf(
      FluidTabItem("recenti", "Recenti", FluidIcons.History),
      FluidTabItem("cerca", "Cerca", FluidIcons.Search, role = FluidTabRole.Search),
    )
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.width(width).fillMaxHeight()) {
          FluidAdaptiveNavigation(
            items, selected, { selected = it.route },
            searchActivation = FluidTabSearchActivation.SearchTabSelection,
            searchBarContent = { m -> FluidSearchField(query, { query = it }, m, autoFocus = false) },
          ) {
            FluidTabPages(selected = selected) { tab -> TabHost(tab) }
          }
        }
      }
    }
    advance(600)
  }

  private fun selectionThenRoundTrip(width: Dp) {
    show(width)
    write { selected = "cerca" }
    advance(800)
    write { state.select(7) }
    advance(600)
    assertTrue(state.isActive)
    write { selected = "recenti" }
    advance(800)
    write { selected = "cerca" }
    advance(800)
    compose.runOnUiThread {
      compose.activity.onBackPressedDispatcher.onBackPressed()
      Snapshot.sendApplyNotifications()
    }
    advance(800)
    assertEquals("si resta in Cerca", "cerca", selected)
    assertFalse("Indietro esce dalla selezione", state.isActive)
  }

  @Test fun `tablet - selezione sulla prima pagina di Cerca, giro di schede, Indietro esce dalla selezione`() =
    selectionThenRoundTrip(800.dp)

  @Test @Config(sdk = [35], qualifiers = "it-w400dp-h800dp-mdpi")
  fun `telefono - selezione sulla prima pagina di Cerca, giro di schede, Indietro esce dalla selezione`() =
    selectionThenRoundTrip(400.dp)
}

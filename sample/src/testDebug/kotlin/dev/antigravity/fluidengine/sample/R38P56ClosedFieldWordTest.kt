@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.icons.Add
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · P-56, la parola nel campo chiuso (Pampa Mail e Pampa Archive). Chiusa la ricerca con una parola dentro, il campo a
 * riposo la deve mostrare. Quando è il **motore** a farne la lente (`FluidSearchBehavior.Automatic` con più di due comandi
 * accanto) la parola non si vedeva: il campo compatto la nascondeva.
 *
 * - `AlwaysVisible` (D-82 di Mail): la parola si vedeva già.
 * - `Automatic` con tre comandi accanto: ora resta un campo, con la parola.
 * - `CollapseToButton`: **resta la lente** (è la scelta dell'app, «la ricerca minimizzata»; `FluidToolbarSearchHostTest`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-port-xhdpi")
class R38P56ClosedFieldWordTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var query by mutableStateOf("")

  private fun show(behavior: FluidSearchBehavior, word: String, buttons: Int = 0) {
    query = word
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(dynamicColorEnabled = false) }) {
        Box(Modifier.width(412.dp)) {
          FluidScreen(title = "Archivio", toolbar = {
            repeat(buttons) { i -> button("b$i", FluidIcons.Add, "Azione $i", {}, placement = FluidToolbarPlacement.Trailing) }
            search(FluidSearchSpec.search(query, { query = it }, prompt = "Cerca", placement = FluidSearchPlacement.TopBar, behavior = behavior))
          }) { item { Box(Modifier.height(600.dp)) } }
        }
      }
    }
    compose.frames(40)
  }

  private fun shown(word: String): Int = compose.onAllNodesWithText(word).fetchSemanticsNodes().size

  @Test fun `il campo sempre visibile e chiuso mostra la parola`() {
    show(FluidSearchBehavior.AlwaysVisible, "fattura")
    assertEquals("la parola nel campo chiuso e sempre visibile", 1, shown("fattura"))
  }

  @Test fun `il campo che il motore fa lente per i troppi tasti mostra ancora la parola`() {
    show(FluidSearchBehavior.Automatic, "fattura", buttons = 3)
    assertEquals("la parola nel campo chiuso dalla posa compatta", 1, shown("fattura"))
  }

  @Test fun `senza parola il campo con tre tasti accanto e' ancora la lente`() {
    show(FluidSearchBehavior.Automatic, "", buttons = 3)
    assertEquals("nessuna parola, nessun testo", 0, compose.onAllNodesWithText("Cerca").fetchSemanticsNodes().size)
  }

  @Test fun `CollapseToButton resta la lente anche con una parola dentro`() {
    show(FluidSearchBehavior.CollapseToButton, "fattura")
    assertEquals("la ricerca minimizzata e' una scelta dell'app", 0, shown("fattura"))
  }
}

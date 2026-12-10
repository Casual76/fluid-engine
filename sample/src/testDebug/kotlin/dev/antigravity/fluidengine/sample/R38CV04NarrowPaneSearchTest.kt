@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · CV-04 (ClasseViva, la ricerca nella barra), il Tab S9 diviso: la finestra è larga 1205 dp (il titolo agganciato ha la
 * precedenza, F8.107), la lista sta in un pannello da 360 dp o da 600 dp.
 *
 * - **360 dp**: in cima, col titolo grande in vista, il campo arriva a 200 dp (non resta il buco di prima: 120 dp e un vuoto
 *   che sembrava un tasto mancante); scorsa la lista, il titolo si aggancia e il campo si accorcia fino a lasciargli il posto.
 * - **600 dp**: D-91 com'era: la riga non cambia mentre si scorre.
 *
 * In nessun caso il campo diventa la lente (D-82 di Mail).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-xhdpi")
class R38CV04NarrowPaneSearchTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var list: LazyListState
  private var query by mutableStateOf("")
  private val density get() = compose.activity.resources.displayMetrics.density

  private fun show(pane: Dp) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(dynamicColorEnabled = false) }) {
        list = rememberLazyListState()
        Box(Modifier.width(pane).fillMaxHeight()) {
          FluidScreen(title = "Posta in arrivo", onBack = {}, listState = list, toolbar = {
            search(FluidSearchSpec.search(query, { query = it }, prompt = "Cerca nella posta", placement = FluidSearchPlacement.TopBar,
              behavior = FluidSearchBehavior.AlwaysVisible))
            item(id = "account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, onClick = {}) {}
          }) { items(40) { Box(Modifier.height(64.dp)) } }
        }
      }
    }
    compose.frames(60)
  }

  /** La larghezza del campo chiuso in dp: il suo nodo cliccabile con la parola «Cerca nella posta». */
  private fun field(): Float {
    val node = compose.onAllNodes(hasText("Cerca nella posta") and hasClickAction()).fetchSemanticsNodes().first()
    return node.boundsInRoot.width / density
  }

  private fun scrollPastTheTitle() {
    compose.runOnIdle { kotlinx.coroutines.runBlocking { list.scrollToItem(3) } }
    compose.frames(80)
  }

  @Test fun `pannello da 360 dp - in cima il campo prende la riga, scorso si accorcia`() {
    show(360.dp)
    val top = field()
    scrollPastTheTitle()
    val scrolled = field()
    println("R38CV04 360 dp: in cima %.1f dp, scorsa %.1f dp".format(top, scrolled))
    assertEquals("in cima il campo prende il posto del titolo fino a 200 dp ($top)", 200f, top, 1f)
    assertTrue("scorsa la lista il campo lascia il posto al titolo ($scrolled contro $top)", scrolled < top - 40f)
    assertTrue("e non scende sotto i 120 dp ($scrolled)", scrolled >= 119f)
  }

  @Test fun `pannello da 360 dp - tornata in cima il campo riprende la riga`() {
    show(360.dp)
    val top = field()
    scrollPastTheTitle()
    compose.runOnIdle { kotlinx.coroutines.runBlocking { list.scrollToItem(0) } }
    compose.frames(80)
    assertEquals("in cima di nuovo la riga intera", top, field(), 1f)
  }

  @Test fun `pannello da 600 dp - D-91, la riga non cambia mentre si scorre`() {
    show(600.dp)
    val top = field()
    scrollPastTheTitle()
    val scrolled = field()
    println("R38CV04 600 dp: in cima %.1f dp, scorsa %.1f dp".format(top, scrolled))
    assertEquals("la riga non cambia mentre si scorre ($top, $scrolled)", top, scrolled, 1f)
    assertTrue("e il campo è lasciato a lato del titolo ($top)", top >= 120f)
  }
}

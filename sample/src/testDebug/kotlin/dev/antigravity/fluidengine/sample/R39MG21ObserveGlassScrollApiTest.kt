package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidObserveGlassScroll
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
 * R39 · MG-21 (MyCloud Gallery), visto da **un'altra app**: [FluidObserveGlassScroll] si chiama da fuori del modulo (se fosse
 * `internal` questo file non compilerebbe) su una griglia da 10.000 celle e su una lista, e il contenuto accanto non si
 * ricompone mentre si scorre. Il segnale al vetro, dentro, è in `R39MG21ObserveGlassScrollTest`
 * del modulo `engine-ui`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class R39MG21ObserveGlassScrollApiTest {
  @get:Rule val compose = createComposeRule()

  @Test fun `una griglia da 10000 celle con FluidObserveGlassScroll scorre senza ricomporre il contenuto accanto`() {
    var contentComposes = 0
    lateinit var grid: LazyGridState
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.fillMaxSize()) {
          grid = rememberLazyGridState()
          FluidObserveGlassScroll(grid)
          SideEffect { contentComposes++ }
          LazyVerticalGrid(GridCells.Fixed(4), state = grid, modifier = Modifier.fillMaxSize().testTag("griglia")) {
            items(10_000) { Text("c$it") }
          }
        }
      }
    }
    compose.waitForIdle()
    val before = contentComposes
    compose.onNodeWithTag("griglia").performTouchInput { swipeUp() }
    compose.waitForIdle()
    assertTrue("la griglia si è mossa: ${grid.firstVisibleItemIndex}", grid.firstVisibleItemIndex > 0)
    assertEquals("il contenuto accanto non si è ricomposto", before, contentComposes)
  }

  @Test fun `FluidObserveGlassScroll vale anche per una lista`() {
    var contentComposes = 0
    lateinit var list: LazyListState
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.fillMaxSize()) {
          list = rememberLazyListState()
          FluidObserveGlassScroll(list)
          SideEffect { contentComposes++ }
          LazyColumn(state = list, modifier = Modifier.fillMaxSize().testTag("lista")) { items(500) { Text("r$it") } }
        }
      }
    }
    compose.waitForIdle()
    val before = contentComposes
    compose.onNodeWithTag("lista").performTouchInput { swipeUp() }
    compose.waitForIdle()
    assertTrue(list.firstVisibleItemIndex > 0)
    assertEquals(before, contentComposes)
  }
}

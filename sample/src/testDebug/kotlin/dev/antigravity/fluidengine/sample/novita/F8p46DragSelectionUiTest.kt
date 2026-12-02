package dev.antigravity.fluidengine.sample.novita

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionState
import dev.antigravity.fluidengine.ui.fluid.fluidDragSelection
import dev.antigravity.fluidengine.ui.fluid.fluidDragSelectionCell
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDragSelectionCells
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p46DragSelectionUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun `la pressione lunga e il trascinamento scelgono le singole celle`() {
    val keys = listOf("a", "b", "c", "d", "e")
    val selection = FluidSelectionState<String>()
    var taps = 0
    compose.setContent {
      val list = rememberLazyListState()
      val cells = rememberFluidDragSelectionCells()
      LazyColumn(
        Modifier.fillMaxWidth().height(420.dp).testTag("griglia")
          .fluidDragSelection(selection, list, cells, keys.size, keyAt = keys::getOrNull),
        state = list,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item { Box(Modifier.fillMaxWidth().height(100.dp)) }
        items(2) { row ->
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(3) { column ->
              val index = row * 3 + column
              val key = keys.getOrNull(index)
              val tile = Modifier.weight(1f).height(90.dp)
              if (key == null) {
                Box(tile)
              } else {
                Box(tile.fluidDragSelectionCell(cells, index).testTag(key).clickable { taps++ })
              }
            }
          }
        }
      }
    }

    val grid = compose.onNodeWithTag("griglia")
    val origin = grid.fetchSemanticsNode().boundsInRoot.topLeft
    fun center(key: String) = compose.onNodeWithTag(key).fetchSemanticsNode().boundsInRoot.center - origin
    val b = center("b")
    val c = center("c")
    val e = center("e")
    val chosen = { keys.filter(selection::isSelected) }

    grid.performTouchInput { down(b) }
    compose.mainClock.advanceTimeBy(450)
    grid.performTouchInput { moveTo(c) }
    compose.runOnIdle { assertEquals(listOf("b", "c"), chosen()) }

    grid.performTouchInput { moveTo(e) }
    compose.runOnIdle { assertEquals(listOf("b", "c", "d", "e"), chosen()) }

    grid.performTouchInput { moveTo(c); up() }
    compose.runOnIdle {
      assertEquals(listOf("b", "c"), chosen())
      assertEquals(0, taps)
      selection.clear()
    }

    // Il secondo dito arriva prima che la pressione lunga prenda il gesto.
    grid.performTouchInput {
      down(0, b)
      down(1, c)
    }
    compose.mainClock.advanceTimeBy(450)
    compose.runOnIdle { assertEquals(emptyList<String>(), chosen()) }
    grid.performTouchInput {
      up(1)
      up(0)
    }
  }
}

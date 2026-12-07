package dev.antigravity.fluidengine.sample

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidDrawer
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDrawerState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h360dp-xhdpi")
class F8p149DrawerTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private lateinit var list: LazyListState
  private lateinit var scope: CoroutineScope

  private fun show(rowCount: Int) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(EngineSettings(dynamicColorEnabled = false)) {
        list = rememberLazyListState()
        scope = rememberCoroutineScope()
        FluidDrawer(
          state = rememberFluidDrawerState(initiallyOpen = true),
          backdrop = null,
          listState = list,
          header = { Text("Scrivi", Modifier.height(48.dp)) },
          footer = { Text("Impostazioni", Modifier.height(48.dp)) },
        ) {
          items(rowCount) {
            Box(Modifier.fillMaxWidth().height(40.dp).background(Color.Red).testTag("row-$it"))
          }
        }
      }
    }
    compose.frames(10)
  }

  @Test fun listLeavesHeaderAndFooterReadableAndSoftensTheCutEdges() {
    show(16)
    val first = compose.onNodeWithTag("row-0").fetchSemanticsNode().boundsInWindow
    assertEquals("La prima riga è intera a riposo", 80f, first.height, 1f)
    val x = first.center.x.toInt()
    val top = first.top.toInt() - 12
    val bottom = top + list.layoutInfo.viewportSize.height
    val initial = compose.windowImage(view)
    assertTrue("La prima riga resta opaca fino al suo bordo", redInk(initial.getPixel(x, first.top.toInt() + 1)))

    compose.runOnIdle { scope.launch { list.scrollToItem(1, 26) } }
    compose.frames(4)
    val scrolled = compose.windowImage(view)
    assertTrue("La parte centrale della prima riga scorsa resta leggibile", redInk(scrolled.getPixel(x, top + 36)))
    assertFalse("Il bordo superiore sfuma verso la testata", redInk(scrolled.getPixel(x, top + 2)))

    val tailOffset = Math.floorMod(42 - (bottom - top - 14), 84)
    compose.runOnIdle { scope.launch { list.scrollToItem(2, tailOffset) } }
    compose.frames(4)
    val beforeEnd = compose.windowImage(view)
    assertTrue("La riga è ancora leggibile all'interno", redInk(beforeEnd.getPixel(x, bottom - 36)))
    assertFalse("Il bordo inferiore sfuma verso il piede", redInk(beforeEnd.getPixel(x, bottom - 2)))

    compose.runOnIdle { scope.launch { list.scrollToItem(15) } }
    compose.frames(4)
    val last = compose.onNodeWithTag("row-15").fetchSemanticsNode().boundsInWindow
    val end = compose.windowImage(view)
    assertTrue("L'ultima riga resta opaca all'estremo", redInk(end.getPixel(x, last.bottom.toInt() - 2)))
    assertFalse("La lista non disegna sopra il piede", redInk(end.getPixel(x, bottom + 2)))
  }

  @Test
  @Config(qualifiers = "w360dp-h800dp-xhdpi")
  fun listThatFitsInPortraitKeepsItsFirstAndLastRowsUnfaded() {
    show(2)
    assertFalse(list.canScrollBackward)
    assertFalse(list.canScrollForward)
    val image = compose.windowImage(view)
    for (index in 0..1) {
      val row = compose.onNodeWithTag("row-$index").fetchSemanticsNode().boundsInWindow
      assertTrue(redInk(image.getPixel(row.center.x.toInt(), row.top.toInt() + 1)))
      assertTrue(redInk(image.getPixel(row.center.x.toInt(), row.bottom.toInt() - 2)))
    }
  }
}

@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidSwipeAction
import dev.antigravity.fluidengine.ui.fluid.FluidSwipeState
import dev.antigravity.fluidengine.ui.fluid.fluidContrastRatio
import dev.antigravity.fluidengine.ui.fluid.fluidSwipeActions
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Menu
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSwipeState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w480dp-h360dp-xhdpi")
class F8p149SwipeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun labelStaysInsideItsPillInLightTheme() = exercise(1f, ThemeMode.LIGHT)
  @Test fun labelStaysInsideItsPillAt200PercentInDarkTheme() = exercise(2f, ThemeMode.DARK)

  private fun exercise(fontScale: Float, theme: ThemeMode) {
    lateinit var view: View
    val states = arrayOfNulls<FluidSwipeState>(2)
    val color = Color(0xFFFF3B30)
    var density = 1f
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      density = LocalDensity.current.density
      CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
        FluidTheme(EngineSettings(themeMode = theme, dynamicColorEnabled = false)) {
          Column {
            listOf("", "Archivia").forEachIndexed { index, label ->
              val state = rememberFluidSwipeState()
              states[index] = state
              Box(Modifier.fillMaxWidth().height(96.dp).testTag("swipe-$index").fluidSwipeActions(
                state = state,
                endAction = FluidSwipeAction(label, FluidIcons.Menu, color) {},
              ))
            }
          }
        }
      }
    }
    compose.frames(8)
    val bounds = (0..1).map { compose.onNodeWithTag("swipe-$it").fetchSemanticsNode().boundsInWindow }
    val right = bounds[0].right.toInt()
    val top = bounds.map { it.top.toInt() }
    val height = bounds[0].height.toInt()
    compose.runOnIdle { states.filterNotNull().forEach { it.beginDrag(); it.dragBy(-38f * density) } }
    compose.frames(18)
    val narrow = compose.windowImage(view)

    compose.runOnIdle { states.filterNotNull().forEach { it.dragBy(-110f * density) } }
    compose.frames(18)
    val wide = compose.windowImage(view)
    compose.runOnIdle { states.filterNotNull().forEach { it.release(0f, cancelled = true) } }
    val closing = List(12) {
      compose.frames(1)
      compose.windowImage(view)
    }

    fun pixels(image: android.graphics.Bitmap): Pair<Int, Int> {
      var outside = 0
      var inside = 0
      for (y in 0 until height) {
        // Only differences in the exposed strip matter. The unlabelled twin provides the fill and icon reference.
        val pill = (right - (162 * density).toInt() until right).filter { x ->
          image.getPixel(x, top[0] + y) == color.toArgb()
        }
        for (x in right - (156 * density).toInt() until right - (9 * density).toInt()) {
          val plain = image.getPixel(x, top[0] + y)
          val labelled = image.getPixel(x, top[1] + y)
          if (plain == labelled) continue
          if (pill.isEmpty() || x !in pill.first()..pill.last()) outside++ else inside++
        }
      }
      return outside to inside
    }

    val poses = listOf(narrow, wide) + closing
    val counts = poses.map(::pixels)
    assertTrue("Differenze fuori dalla pillola nei fotogrammi: $counts", counts.all { it.first == 0 })
    assertTrue("L'etichetta deve comparire quando ha spazio sufficiente", counts[1].second > 0)
    assertTrue("A pillola stretta non compare testo", counts[0].second == 0)
    val center = (right - 74 * density).toInt()
    val inkHasContrast = ((height / 2 - 16)..(height / 2 + 16)).any { y ->
      (center - 12..center + 12).any { x ->
        fluidContrastRatio(Color(wide.getPixel(x, top[0] + y)), color) >= 4.5f
      }
    }
    assertTrue("L'inchiostro del glifo arriva a 4,5:1 sul rosso della capsula", inkHasContrast)
  }
}

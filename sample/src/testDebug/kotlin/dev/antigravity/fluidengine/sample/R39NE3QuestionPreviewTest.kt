@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Region
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import dev.antigravity.fluidengine.aiui.chat.FluidBubbleDefaults
import dev.antigravity.fluidengine.aiui.chat.FluidMessageAction
import dev.antigravity.fluidengine.aiui.chat.FluidUserBubble
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidContextLifts
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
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
@Config(sdk = [35])
class R39NE3QuestionPreviewTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun ilRitaglioSegueLaCodinaAncheSpecchiata() = verify(true)
  @Test fun senzaCodinaRestanoGliAngoliArrotondati() = verify(false)

  private fun verify(tail: Boolean) {
    lateinit var host: FluidGlassModalHostState
    compose.setContent {
      FluidTheme(EngineSettings()) {
        host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          FluidUserBubble(
            "Come stai?", actions = listOf(FluidMessageAction("Copia") {}),
            tail = tail, shape = FluidBubbleDefaults.TailShape,
          )
        }
      }
    }
    val shape = compose.runOnIdle { checkNotNull(FluidContextLifts.of(host.entries.single())?.previewShape) }
    for (direction in LayoutDirection.entries) {
      // Sagoma che il menu usa per ritagliare il contenuto, a 4 px per dp.
      val path = Path().apply { addOutline(shape.createOutline(Size(800f, 240f), direction, Density(4f))) }
      val region = Region().apply { setPath(path.asAndroidPath(), Region(-20, -20, 820, 260)) }
      val end = if (direction == LayoutDirection.Ltr) 792 else 7
      assertTrue(region.contains(400, 120))
      assertFalse(region.contains(799 - end, 239))
      assertTrue("Raccordo della coda $direction", region.contains(end, 239) == tail)
      assertTrue("Punta della coda $direction", region.contains(end, 248) == tail)
    }
  }
}

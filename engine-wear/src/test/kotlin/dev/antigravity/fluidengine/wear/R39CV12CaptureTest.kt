package dev.antigravity.fluidengine.wear

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import dev.antigravity.fluidengine.wear.components.FluidWearListRow
import dev.antigravity.fluidengine.wear.testing.FluidWearCapture
import dev.antigravity.fluidengine.wear.theme.FluidWearTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w192dp-h192dp-round-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R39CV12CaptureTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun checkRound(dp: Int) {
    compose.setContent {
      FluidWearTheme {
        Box(Modifier.fillMaxSize().background(ComposeColor.Blue)) {
          FluidWearListRow("Orario", subtitle = "Matematica")
        }
      }
    }
    compose.waitForIdle()
    val image = FluidWearCapture.round(compose.activity.window)
    assertEquals(dp * 2, image.width)
    assertEquals(image.width, image.height)
    for (x in listOf(0, image.width - 1)) for (y in listOf(0, image.height - 1)) {
      assertEquals(0, Color.alpha(image.getPixel(x, y)))
    }
    assertEquals(Color.BLUE, image.getPixel(dp, dp))
    assertTrue((0 until dp).any { y -> (0 until image.width).any { x -> Color.red(image.getPixel(x, y)) > 150 } })
  }

  @Test fun loScattoTondoDisponibileAlleApp() {
    val method = FluidWearCapture::class.java.getMethod("round", android.view.Window::class.java)
    assertEquals(android.graphics.Bitmap::class.java, method.returnType)
  }

  @Test fun scatto192() = checkRound(192)

  @Test @Config(qualifiers = "w227dp-h227dp-round-xhdpi")
  fun scatto227() = checkRound(227)
}

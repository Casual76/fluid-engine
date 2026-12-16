package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomeContent
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomePage
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w411dp-h914dp-xhdpi")
class R39P86WelcomeInsetsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun ilTastoSiAlzaConLaBarraDeiGesti() = verify(false)
  @Test fun loSpazioGiaRiservatoDalContenitoreSiContaUnaSolaVolta() = verify(true)

  private fun verify(parentInsets: Boolean) {
    compose.setContent {
      FluidTheme(EngineSettings(), systemBars = false) {
        FluidWelcomeContent(
          listOf(FluidWelcomePage("Benvenuto", actionLabel = "Avanti")), {},
          Modifier.fillMaxSize().then(if (parentInsets) Modifier.navigationBarsPadding() else Modifier),
        )
      }
    }
    fun bottom(px: Int): Float {
      compose.runOnUiThread {
        ViewCompat.dispatchApplyWindowInsets(
          compose.activity.window.decorView,
          WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, px))
            .setVisible(WindowInsetsCompat.Type.navigationBars(), px > 0)
            .build(),
        )
      }
      compose.waitForIdle()
      return compose.onNodeWithText("Avanti").fetchSemanticsNode().boundsInWindow.bottom
    }
    val start = bottom(0)
    val bar = (24 * compose.activity.resources.displayMetrics.density).toInt()
    assertEquals(start - bar, bottom(bar), 1f)
    assertEquals(start, bottom(0), 1f)
  }
}

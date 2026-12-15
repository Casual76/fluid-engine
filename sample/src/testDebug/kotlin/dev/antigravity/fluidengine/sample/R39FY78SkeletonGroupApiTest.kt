package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidSkeleton
import dev.antigravity.fluidengine.ui.fluid.FluidSkeletonGroup
import dev.antigravity.fluidengine.ui.fluid.FluidSkeletonRow
import dev.antigravity.fluidengine.ui.fluid.FluidSkeletonDefaults
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · FY-78 (Fluidify), visto da **un'altra app**: [FluidSkeletonGroup] si chiama da fuori del modulo (se fosse `private`
 * questo file non compilerebbe) e dà il suo respiro ai `FluidSkeleton` liberi che ha dentro, accanto a una forma pronta e
 * dentro un altro gruppo. Che il respiro sia **uno** lo conta `R39FY78SkeletonGroupTest` di `engine-ui`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class R39FY78SkeletonGroupApiTest {
  @get:Rule val compose = createComposeRule()

  @Test fun `skeleton liberi dentro un gruppo si disegnano alla loro misura, anche con una forma pronta e un gruppo dentro`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        FluidSkeletonGroup {
          Column {
            FluidSkeleton(Modifier.width(120.dp).testTag("titolo"), height = FluidSkeletonDefaults.TitleHeight)
            FluidSkeleton(Modifier.fillMaxWidth().testTag("riga"))
            FluidSkeletonRow()
            FluidSkeletonGroup { FluidSkeleton(Modifier.width(44.dp).testTag("dentro")) }
          }
        }
      }
    }
    compose.waitForIdle()
    compose.onNodeWithTag("titolo").assertIsDisplayed().assertWidthIsEqualTo(120.dp).assertHeightIsEqualTo(FluidSkeletonDefaults.TitleHeight)
    compose.onNodeWithTag("riga").assertIsDisplayed().assertHeightIsEqualTo(FluidSkeletonDefaults.LineHeight)
    compose.onNodeWithTag("dentro").assertIsDisplayed().assertWidthIsEqualTo(44.dp)
  }
}

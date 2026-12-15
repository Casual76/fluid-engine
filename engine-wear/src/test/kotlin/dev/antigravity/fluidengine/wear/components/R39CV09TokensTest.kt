package dev.antigravity.fluidengine.wear.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.antigravity.fluidengine.ui.theme.FluidToneTile
import dev.antigravity.fluidengine.wear.theme.FluidWearDimens
import dev.antigravity.fluidengine.wear.theme.FluidWearTheme
import dev.antigravity.fluidengine.wear.theme.FluidWearToneTile
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w192dp-h192dp-round-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R39CV09TokensTest {
  @get:Rule val compose = createComposeRule()

  @Test fun pillolaVisibileDa44ConToccoDa48AncheSulMargine() {
    var taps = 0
    compose.setContent {
      FluidWearTheme {
        FluidWearPill({ taps++ }, Modifier.testTag("pill")) {
          Box(Modifier.width(8.dp).fillMaxHeight().testTag("vetro"))
        }
      }
    }
    compose.onNodeWithTag("vetro", useUnmergedTree = true).assertHeightIsEqualTo(44.dp)
    val pill = compose.onNodeWithTag("pill").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
    pill.performTouchInput { click(Offset(width / 2f, 1f)) }
    pill.performTouchInput { click(Offset(width / 2f, height - 1f)) }
    assertEquals(2, taps)
  }

  @Test fun marginiDelCerchioScalanoColDiametro() {
    for (size in listOf(192, 227)) {
      val padding = FluidWearDimens.roundPadding(size.dp)
      assertEquals(size * 0.052f, padding.calculateLeftPadding(LayoutDirection.Ltr).value, 0.001f)
      assertEquals(size * 0.10f, padding.calculateBottomPadding().value, 0.001f)
    }
  }

  @Test fun stessaTintaDiTelefonoInUnaTesseraWear() {
    var phone = Color.Unspecified
    var wear = Color.Unspecified
    compose.setContent {
      FluidWearTheme {
        Column {
          FluidToneTile(FluidTone.Warning) { phone = androidx.compose.material3.LocalContentColor.current }
          FluidWearToneTile(FluidTone.Warning, Modifier.testTag("tono")) {
            wear = androidx.wear.compose.material3.LocalContentColor.current
          }
        }
      }
    }
    compose.onNodeWithTag("tono").assertWidthIsEqualTo(40.dp)
    assertEquals(phone, wear)
  }
}

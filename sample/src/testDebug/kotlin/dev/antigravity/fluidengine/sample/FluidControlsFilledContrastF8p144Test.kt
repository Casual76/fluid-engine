package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.theme.AccentPreset
import dev.antigravity.fluidengine.ui.theme.FluidDefaultBrand
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlin.math.roundToInt
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w840dp-h800dp-mdpi")
class FluidControlsFilledContrastF8p144Test {
  @get:Rule val compose = createComposeRule()

  @Test fun defaultIndigoInLightTheme() = checkButton(ThemeMode.LIGHT)

  @Test fun defaultIndigoInDarkTheme() = checkButton(ThemeMode.DARK, lightInk = false)

  @Test fun aLightAccentUsesDarkInk() {
    val yellow = Color(0xFFFFDC75)
    checkButton(ThemeMode.LIGHT, AccentPreset("giallo", "Giallo", yellow, yellow), lightInk = false)
  }

  @Test fun searchAndScrollToTopHaveSeparateTargets() {
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        FluidPageHost(stack = listOf("cartella"), onBack = {}) {
          FluidScreen(title = "Cartella", toolbar = {
            search(FluidSearchSpec("", {}, FluidSearchPlacement.TopBar,
              FluidSearchBehavior.AlwaysVisible, "Cerca in Cartella"))
          }) {}
        }
      }
    }
    val fields = compose.onAllNodes(hasText("Cerca in Cartella"), useUnmergedTree = true)
      .fetchSemanticsNodes().map { it.boundsInRoot }.filter { it.width > 0f }
    assertTrue("il campo di ricerca deve essere visibile", fields.isNotEmpty())
    val top = compose.onNodeWithContentDescription("Torna all'inizio").fetchSemanticsNode().boundsInRoot
    assertTrue("campo $fields e ritorno in cima $top", fields.none { it.overlaps(top) })
  }

  private fun checkButton(theme: ThemeMode, brand: AccentPreset = FluidDefaultBrand, lightInk: Boolean = true) {
    var ink = Color.Unspecified
    var accent = Color.Unspecified
    var contentPoint = Offset.Zero
    lateinit var root: View
    compose.setContent {
      root = LocalView.current
      FluidTheme(settings = EngineSettings(themeMode = theme), brand = brand) {
        val primary = MaterialTheme.colorScheme.primary
        FluidButton("Apri", onClick = {}, leading = {
          val content = LocalContentColor.current
          Box(Modifier.fillMaxSize().onGloballyPositioned { contentPoint = it.boundsInRoot().center })
          SideEffect {
            ink = content
            accent = primary
          }
        })
      }
    }
    compose.runOnIdle {
      val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
      root.draw(Canvas(bitmap))
      val painted = Color(bitmap.getPixel(contentPoint.x.roundToInt(), contentPoint.y.roundToInt()))
      assertTrue("il campione deve essere sul riempimento: $painted", painted.alpha >= 0.99f)
      val inkLight = ink.luminance()
      val paintLight = painted.luminance()
      val ratio = (maxOf(inkLight, paintLight) + 0.05f) / (minOf(inkLight, paintLight) + 0.05f)
      val measurement = "$theme: inchiostro $ink su $painted (accento $accent), contrasto $ratio"
      println(measurement)
      assertTrue(measurement, ratio >= 4.5f)
      assertTrue("$theme: lato dell'inchiostro $ink rispetto all'accento $accent", (inkLight > accent.luminance()) == lightInk)
    }
  }
}

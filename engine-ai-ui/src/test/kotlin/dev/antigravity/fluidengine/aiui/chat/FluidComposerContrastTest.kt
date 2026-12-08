package dev.antigravity.fluidengine.aiui.chat

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.fluidColorScheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FluidComposerContrastTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun lightPlaceholderMeetsWcagAa() = assertContrast(dark = false)

  @Test fun darkPlaceholderMeetsWcagAa() = assertContrast(dark = true)

  private fun assertContrast(dark: Boolean) {
    val scheme = fluidColorScheme(EngineSettings(), isDark = dark)
    val placeholder = "Write a message"
    compose.setContent {
      MaterialTheme(colorScheme = scheme) {
        FluidComposerField("", {}, placeholder, {})
      }
    }
    val layouts = mutableListOf<TextLayoutResult>()
    compose.onNodeWithText(placeholder, useUnmergedTree = true)
      .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    val foreground = layouts.single().layoutInput.style.color
    for (background in listOf(scheme.surface, scheme.surfaceContainer, scheme.surfaceContainerHigh)) {
      val text = foreground.compositeOver(background).luminance()
      val surface = background.luminance()
      val ratio = (maxOf(text, surface) + 0.05f) / (minOf(text, surface) + 0.05f)
      assertTrue("Placeholder contrast was $ratio on $background (dark=$dark)", ratio >= 4.5f)
    }
  }
}

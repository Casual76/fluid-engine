package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidMetricTile
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.antigravity.fluidengine.ui.theme.fluidToneColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h800dp-xhdpi")
class R39DangerTextTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun chiaro() = verify(ThemeMode.LIGHT)
  @Test fun scuro() = verify(ThemeMode.DARK)
  @Test fun amoled() = verify(ThemeMode.AMOLED)

  private fun verify(mode: ThemeMode) {
    var ink = Color.Unspecified
    var background = Color.Unspecified
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = mode, dynamicColorEnabled = false)) {
        val tone = FluidTone.Danger
        val colors = fluidToneColor(tone)
        ink = colors.onContainer
        background = colors.container
        Column {
          FluidStatusBadge("Errore", tone = tone)
          FluidMetricTile("Anomalie", "12", tone = tone)
          FluidInlineMessage(message = "Controlla la rete", title = "Invio fallito", tone = tone, action = "Riprova", onClick = {})
        }
      }
    }
    for (label in listOf("Errore", "12", "Invio fallito", "Riprova")) {
      val layouts = mutableListOf<TextLayoutResult>()
      compose.onNodeWithText(label, useUnmergedTree = true)
        .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
      val color = layouts.single().layoutInput.style.color
      assertEquals("$mode · $label", ink, color)
      val a = color.luminance()
      val b = background.luminance()
      assertTrue("$mode · $label", (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f) >= 4.5f)
    }
  }
}

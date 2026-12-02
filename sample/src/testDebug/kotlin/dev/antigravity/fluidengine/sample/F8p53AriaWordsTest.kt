package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.aria.FluidAriaMark
import dev.antigravity.fluidengine.aiui.aria.FluidAriaMarkDefaults
import dev.antigravity.fluidengine.aiui.aria.FluidAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAriaStrings
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaStrings
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.53 · K-07.8 della Fluid Keyboard: le parole che TalkBack dice della Perla di Aria avevano valori di serie italiani
 * (`FluidAriaMarkDefaults.Strings`, e le parole di «Chiedi ad Aria»). Ora seguono la lingua del telefono; quelle date
 * dall'app vincono.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class F8p53AriaWordsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Composable
  private fun Pearl(strings: FluidAriaStrings? = null) {
    FluidTheme(settings = remember { EngineSettings() }) {
      Box(Modifier.fillMaxSize()) {
        if (strings == null) {
          FluidAriaMark(FluidAriaState.Thinking, Modifier.testTag("perla"), size = 36.dp, animated = false)
        } else {
          FluidAriaMark(FluidAriaState.Thinking, Modifier.testTag("perla"), size = 36.dp, animated = false, strings = strings)
        }
      }
    }
  }

  private fun spoken(): String? =
    compose.onNodeWithTag("perla").fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()

  @Test
  @Config(qualifiers = "fr-rFR-w400dp-h900dp-xhdpi")
  fun `telefono in francese - TalkBack dice la Perla in inglese`() {
    compose.setContent { Pearl() }
    compose.waitForIdle()
    assertEquals(FluidAriaStrings.english().thinking, spoken())
    // Le parole di serie per chi le prende fuori da una composizione (la tastiera).
    assertEquals(FluidAriaStrings.english(), FluidAriaMarkDefaults.Strings)
  }

  @Test
  @Config(qualifiers = "it-rIT-w400dp-h900dp-xhdpi")
  fun `telefono in italiano - TalkBack dice la Perla in italiano`() {
    compose.setContent { Pearl() }
    compose.waitForIdle()
    assertEquals(FluidAriaStrings().thinking, spoken())
    assertEquals(FluidAriaStrings(), FluidAriaMarkDefaults.Strings)
    // «Chiedi ad Aria» di serie resta tutta italiana, frasi della Perla comprese.
    assertEquals(FluidAriaStrings(), FluidAskAriaStrings().mark)
  }

  @Test
  @Config(qualifiers = "fr-rFR-w400dp-h900dp-xhdpi")
  fun `telefono in francese - le parole date dall'app vincono`() {
    compose.setContent { Pearl(strings = FluidAriaStrings(thinking = "Aria riflette")) }
    compose.waitForIdle()
    assertEquals("Aria riflette", spoken())
  }
}

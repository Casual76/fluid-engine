package dev.antigravity.fluidengine.aiui.aria

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberEmptyGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R40 · E-214 (`engine-ai-ui`) · I bersagli tattili delle azioni di [FluidAskAria] (testata risposta, campo di
 * scrittura, copia, aggiungi, voce/invia/ferma) devono essere almeno 48×48 dp per l'accessibilità Android.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h860dp-xhdpi")
class R40E214AskAriaTouchTargetTest {
  @get:Rule val compose = createComposeRule()

  @Test fun `ActionSize di serie e almeno 48 dp`() {
    assertTrue(
      "FluidAskAriaDefaults.ActionSize deve essere >= 48.dp, trovato ${FluidAskAriaDefaults.ActionSize}",
      FluidAskAriaDefaults.ActionSize >= 48.dp,
    )
  }

  @Test fun `tutti i tasti di azione in FluidAskAria hanno bersaglio almeno 48x48 dp`() {
    val state = FluidAskAriaState(AskAriaPose(FluidAskAriaStage.Open), draft = "")
    var turns by mutableStateOf(
      listOf(
        FluidAskAriaTurn(id = "t1", question = "Prima domanda", state = FluidAriaState.Done, answer = "Prima risposta"),
        FluidAskAriaTurn(id = "t2", question = "Seconda domanda", state = FluidAriaState.Done, answer = "Seconda risposta"),
      ),
    )
    compose.setContent {
      FluidTheme(EngineSettings()) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          Box(Modifier.fillMaxSize()) {
            FluidAskAria(
              state = state,
              turns = turns,
              backdrop = rememberEmptyGlassBackdrop(),
              onSend = {},
              onStop = {},
              onAdd = {},
              onVoice = {},
              onCopy = {},
            )
          }
        }
      }
    }
    compose.waitForIdle()

    // Testata risposta: risposta precedente, riduci, chiudi.
    compose.onNodeWithContentDescription("Risposta precedente")
      .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    compose.onNodeWithTag(FluidAskAriaTags.Reduce)
      .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    compose.onNodeWithTag(FluidAskAriaTags.Close)
      .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    // Azione copia sotto la risposta.
    compose.onNodeWithTag(FluidAskAriaTags.Copy)
      .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    // Riga di scrittura: aggiungi e microfono.
    compose.onNodeWithTag(FluidAskAriaTags.Add)
      .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    compose.onNodeWithTag(FluidAskAriaTags.Voice)
      .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)

    // Con testo nel campo compare Invia.
    compose.runOnIdle { state.draft = "Ciao Aria" }
    compose.waitForIdle()
    compose.onNodeWithTag(FluidAskAriaTags.Send)
      .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)

    // Mentre lavora compare Ferma.
    compose.runOnIdle {
      state.draft = ""
      turns = turns + FluidAskAriaTurn(id = "t3", question = "Terza", state = FluidAriaState.Thinking)
    }
    compose.waitForIdle()
    compose.onNodeWithTag(FluidAskAriaTags.Stop)
      .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
  }
}

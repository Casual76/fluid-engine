package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidPromptAlert
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · E-168 · Il fuoco di un avviso con un campo, quando non è il solo a volerlo: l'app che attiva il campo da sé, e un
 * altro avviso sopra. Con la pagina coperta nelle due varianti.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w600dp-h900dp-xhdpi")
class R39AlertFocusHandoffTest(private val descendants: Boolean) {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private fun field() = compose.onNode(hasSetTextAction())
  private lateinit var input: InputModeManager

  private fun show(keyboard: Boolean = false, body: @Composable () -> Unit) {
    compose.setContent {
      input = LocalInputModeManager.current
      SideEffect { if (keyboard) input.requestInputMode(InputMode.Keyboard) }
      FluidTheme(EngineSettings(), systemBars = false) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(if (descendants) Modifier.fluidGlassModalObscured(descendants = true) else Modifier.fluidGlassModalObscured()) { body() }
            FluidGlassModalHost(host, null)
          }
        }
      }
    }
    compose.waitForIdle()
  }

  private fun appAsksForTheField(inHost: Boolean) {
    show {
      FluidAlert({}, "Rinomina", actions = listOf(FluidAlertAction("OK", {})), inHost = inHost) {
        val requester = remember { FocusRequester() }
        LaunchedEffect(Unit) { requester.requestFocus() }
        FluidTextField("Lago", {}, modifier = Modifier.focusRequester(requester))
      }
    }
    field().assertIsFocused()
  }

  @Test fun ilCampoAttivatoDallAppRestaAttivoNellHost() = appAsksForTheField(true)
  @Test fun ilCampoAttivatoDallAppRestaAttivoNellaFinestra() = appAsksForTheField(false)

  /** Il «Scrivi un nome» nasce già sotto un altro avviso. */
  @Test fun natoSottoUnAvvisoSiApreProntoAScrivereQuandoToccaALui() {
    var top by mutableStateOf(true)
    show {
      FluidPromptAlert("Nome", {}, {}, initialValue = "Lago")
      if (top) FluidAlert({}, "Attenzione", actions = listOf(FluidAlertAction("OK", {})))
    }
    compose.runOnIdle { top = false }
    compose.waitForIdle()
    field().assertIsFocused()
  }

  /** L'altro avviso arriva mentre si scrive, per esempio «Nome già usato». */
  private fun interrupted(keyboard: Boolean, cardTakesFocus: Boolean) {
    var top by mutableStateOf(false)
    show(keyboard) {
      FluidPromptAlert("Nome", {}, {}, initialValue = "Lago")
      if (top) {
        FluidAlert({}, "Nome già usato", actions = listOf(FluidAlertAction("OK", {}))) {
          if (cardTakesFocus) FluidTextField("Altro", {})
        }
      }
    }
    field().assertIsFocused()
    compose.runOnIdle { top = true }
    compose.waitForIdle()
    if (cardTakesFocus) compose.onAllNodes(hasSetTextAction())[0].assertIsNotFocused()
    compose.runOnIdle { top = false }
    compose.waitForIdle()
    field().assertIsFocused()
  }

  @Test fun interrottoDaUnAvvisoConUnCampoTornaProntoAScrivere() = interrupted(keyboard = false, cardTakesFocus = true)
  @Test fun interrottoDaUnAvvisoDiSoliComandiTornaProntoAScrivere() = interrupted(keyboard = false, cardTakesFocus = false)
  @Test fun interrottoConLaTastieraFisicaTornaProntoAScrivere() = interrupted(keyboard = true, cardTakesFocus = true)
  @Test fun interrottoConLaTastieraFisicaDaSoliComandiTornaProntoAScrivere() = interrupted(keyboard = true, cardTakesFocus = false)

  companion object {
    @JvmStatic
    @ParameterizedRobolectricTestRunner.Parameters(name = "figli {0}")
    fun variants(): List<Boolean> = listOf(false, true)
  }
}

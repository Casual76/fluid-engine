package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidSheetPages
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomePage
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomeSheet
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
class R39EscapeBackTest(private val descendants: Boolean) {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private var closed = 0

  private fun show(content: @Composable () -> Unit) {
    compose.setContent {
      val input = LocalInputModeManager.current
      SideEffect { input.requestInputMode(InputMode.Keyboard) }
      FluidTheme(EngineSettings()) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().fluidGlassModalObscured(descendants)) { BasicText("Pagina", Modifier.clickable {}) }
            content()
            FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
  }

  private fun back() {
    compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.waitForIdle()
  }

  private fun escape() {
    compose.onRoot().performKeyInput { pressKey(Key.Escape) }
    compose.waitForIdle()
  }

  @Test fun ilFoglioTornaIndietroDiUnaPaginaPerVolta() {
    var pages by mutableStateOf(listOf("Prima", "Seconda", "Terza"))
    show {
      FluidGlassSheet(visible = true, onDismissRequest = { closed++ }) {
        FluidSheetPages(pages, { pages = pages.dropLast(1) }, Modifier.fillMaxWidth().height(320.dp)) {
          BasicText(it, Modifier.clickable {})
        }
      }
    }
    back()
    assertEquals(2, pages.size)
    escape()
    assertEquals(1, pages.size)
    assertEquals(0, closed)
    escape()
    assertEquals(1, closed)
  }

  @Test fun laBozzaPassaDalGestoreDelFoglio() {
    var confirmations = 0
    show {
      FluidGlassSheet(visible = true, onDismissRequest = { closed++ }) {
        BackHandler { confirmations++ }
        BasicText("Bozza", Modifier.clickable {})
      }
    }
    back()
    assertEquals(1, confirmations)
    escape()
    assertEquals(2, confirmations)
    assertEquals(0, closed)
  }

  @Test fun ilBenvenutoTornaAlPrimoPassoSenzaRisultareVisto() {
    val pages = listOf(FluidWelcomePage("Inizio", actionLabel = "Avanti"), FluidWelcomePage("Fine", actionLabel = "Termina"))
    show { FluidWelcomeSheet(true, { closed++ }, pages) }
    repeat(2) { index ->
      compose.onNodeWithText("Avanti").performClick()
      compose.onNodeWithText("Termina").assertIsDisplayed()
      if (index == 0) back() else escape()
      assertEquals(0, closed)
      compose.onNodeWithText("Avanti").assertIsDisplayed()
    }
  }

  companion object {
    @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "figli {0}")
    fun variants() = listOf(arrayOf<Any>(false), arrayOf<Any>(true))
  }
}

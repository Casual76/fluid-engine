package dev.antigravity.fluidengine.sample

import android.os.Looper
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextRange
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowViewRootImpl

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w600dp-h900dp-xhdpi")
class R39E168AlertFocusTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private fun field() = compose.onNode(hasSetTextAction())
  private val keyboard get() = requireNotNull(compose.activity.getSystemService(InputMethodManager::class.java))

  @Before fun closedKeyboard() {
    compose.runOnIdle { keyboard.hideSoftInputFromWindow(compose.activity.window.decorView.windowToken, 0) }
  }

  @Composable
  private fun Scene(body: @Composable () -> Unit) {
    FluidTheme(EngineSettings(), systemBars = false) {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
        Box(Modifier.fillMaxSize()) {
          body()
          FluidGlassModalHost(host, null)
        }
      }
    }
  }

  private fun defaultAlert(inHost: Boolean) {
    var title by mutableStateOf("Foto")
    lateinit var editorView: View
    val content: @Composable () -> Unit = {
      Scene {
        FluidAlert({}, title, Modifier.testTag("card"), actions = listOf(FluidAlertAction("OK", {})), inHost = inHost) {
          val view = LocalView.current
          SideEffect { editorView = view }
          FluidTextField("Lago", {})
        }
      }
    }
    compose.setContent(content)
    field().assertIsNotFocused()
    compose.onNodeWithTag("card").assertIsFocused()
    assertFalse(shadowOf(keyboard).isSoftInputVisible)
    RuntimeEnvironment.setQualifiers("it-w900dp-h600dp-land-xhdpi")
    compose.activityRule.scenario.recreate()
    compose.setContent(content)
    val window = compose.activity.window.decorView
    assertTrue("ricreata in orizzontale", window.width > window.height)
    // Robolectric dà il fuoco di finestra all'attività. La Dialog ha una radice separata
    // che deve ricevere lo stesso evento da Android prima di poter mostrare l'IME.
    compose.runOnIdle {
      if (!editorView.hasWindowFocus()) {
        Shadow.extract<ShadowViewRootImpl>(editorView.rootView.parent).callWindowFocusChanged(true)
        shadowOf(Looper.getMainLooper()).idle()
      }
      assertTrue("la finestra del campo ha il fuoco", editorView.hasWindowFocus())
    }
    compose.onNodeWithTag("card").assertIsFocused()
    assertFalse(shadowOf(keyboard).isSoftInputVisible)
    field().assertIsNotFocused().performTouchInput { click() }
    field().assertIsFocused()
    compose.waitUntil(5_000) {
      shadowOf(Looper.getMainLooper()).idle()
      shadowOf(keyboard).isSoftInputVisible
    }
    compose.runOnIdle {
      // Robolectric non intercetta Indietro per conto dell’IME. Ne simuliamo la chiusura.
      keyboard.hideSoftInputFromWindow(editorView.windowToken, 0)
      title = "Foto modificata"
    }
    field().assertIsFocused()
    assertFalse(shadowOf(keyboard).isSoftInputVisible)
  }

  @Test fun defaultInHost() = defaultAlert(true)
  @Test fun defaultInSeparateWindow() = defaultAlert(false)

  private fun prompt(inHost: Boolean) {
    var confirmed: String? = null
    compose.setContent {
      Scene {
        val host = if (inHost) LocalFluidGlassModalHostState.current else null
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          FluidPromptAlert("Nome", {}, { confirmed = it }, initialValue = "Lago.jpg", initialSelection = TextRange(0, 4))
        }
      }
    }
    assertEquals(TextRange(0, 4), field().assertIsFocused().fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
    field().performTextReplacement(" ")
    field().performImeAction()
    assertEquals(null, confirmed)
    field().performTextReplacement(" Mare.jpg ")
    field().performImeAction()
    assertEquals("Mare.jpg", confirmed)
  }

  @Test fun promptReadyToWriteInHost() = prompt(true)
  @Test fun promptReadyToWriteInSeparateWindow() = prompt(false)

  private fun oppositeChoices(inHost: Boolean) {
    var second by mutableStateOf(false)
    val content: @Composable () -> Unit = {
      Scene {
        if (second) {
          val host = if (inHost) LocalFluidGlassModalHostState.current else null
          CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
            FluidPromptAlert("Secondo", {}, {}, Modifier.testTag("second"), initialValue = "Mare.jpg",
              initialSelection = TextRange(0, 4), initialFocus = FluidAlertInitialFocus.Card)
          }
        } else {
          FluidAlert({}, "Primo", actions = listOf(FluidAlertAction("OK", {})), inHost = inHost,
            initialFocus = FluidAlertInitialFocus.FirstControl) {
            FluidTextField("Lago", {})
          }
        }
      }
    }
    compose.setContent(content)
    field().assertIsFocused()
    compose.runOnIdle { second = true }
    compose.onNodeWithTag("second").assertIsFocused()
    field().assertIsNotFocused()
    RuntimeEnvironment.setQualifiers("it-w900dp-h600dp-land-xhdpi")
    compose.activityRule.scenario.recreate()
    compose.setContent(content)
    val window = compose.activity.window.decorView
    assertTrue("ricreata in orizzontale", window.width > window.height)
    compose.onNodeWithTag("second").assertIsFocused()
    assertEquals(TextRange(0, 4), field().assertIsNotFocused().fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
    field().performTouchInput { click() }
    field().assertIsFocused()
  }

  @Test fun consecutiveInHost() = oppositeChoices(true)
  @Test fun consecutiveInSeparateWindows() = oppositeChoices(false)

  @Test fun hardwareTabFromCardReachesTheFieldAndAction() {
    var clicked = false
    compose.setContent {
      val input = LocalInputModeManager.current
      SideEffect { input.requestInputMode(InputMode.Keyboard) }
      Scene {
        FluidAlert(item = "Titolo", onDismissRequest = {}, title = { it }, modifier = Modifier.testTag("card"),
          actions = { listOf(FluidAlertAction("OK", { clicked = true })) }) {
          FluidTextField("Lago", {}, showClearButton = false)
        }
      }
    }
    compose.onNodeWithTag("card").assertIsFocused().performKeyInput { pressKey(Key.Tab) }
    field().assertIsFocused().performKeyInput { pressKey(Key.Tab) }
    compose.onNodeWithText("OK").assertIsFocused().performKeyInput { pressKey(Key.Enter) }
    compose.runOnIdle { assertTrue(clicked) }
  }
}

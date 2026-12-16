package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
class R39ModalFocusTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val open = mutableStateOf(false)
  private val alert = mutableStateOf(false)
  private val page = FocusRequester()
  private var escapePassed = false

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  @Composable private fun Stop(name: String, onClick: () -> Unit = {}) {
    BasicText(name, Modifier.testTag(name).size(160.dp, 44.dp).clickable(onClick = onClick))
  }

  private fun show(
    presentation: FluidGlassModalPresentation = FluidGlassModalPresentation.Sheet,
    keyboard: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
  ) {
    compose.setContent {
      val input = LocalInputModeManager.current
      if (keyboard) SideEffect { input.requestInputMode(InputMode.Keyboard) }
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize().onKeyEvent {
            if (it.key == Key.Escape) escapePassed = true
            false
          }) {
            Column(Modifier.fillMaxSize().padding(16.dp).fluidGlassModalObscured()) {
              if (keyboard) repeat(12) { Stop("pagina$it") }
              else BasicTextField("", {}, Modifier.testTag("pagina").size(200.dp, 48.dp).focusRequester(page))
            }
            FluidGlassModalPortal(
              visible = open.value, onDismissRequest = { open.value = false },
              presentation = presentation, paneTitle = "Scelta", content = content,
            )
            if (alert.value) FluidAlert(
              onDismissRequest = { alert.value = false }, title = "Eliminare la bozza?",
              actions = listOf(FluidAlertAction("Annulla", { alert.value = false })),
            )
            FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    compose.runOnIdle { open.value = true }
    compose.waitForIdle()
  }

  private fun tap(tag: String) = compose.onNodeWithTag(tag).performTouchInput { click() }

  private fun clearFocus(presentation: FluidGlassModalPresentation) {
    show(presentation) {
      val manager = LocalFocusManager.current
      BasicTextField("Bozza", {}, Modifier.testTag("campo").size(200.dp, 48.dp))
      Stop("Fine") { manager.clearFocus() }
    }
    tap("campo").assertIsFocused()
    tap("Fine")
    compose.onNodeWithTag("campo").assertIsNotFocused()
  }

  @Test fun fineNelFoglio() = clearFocus(FluidGlassModalPresentation.Sheet)
  @Test fun fineNellaPaginaIntera() = clearFocus(FluidGlassModalPresentation.FullScreen)
  @Test fun fineNelPopoverModale() = clearFocus(FluidGlassModalPresentation.Popover)

  @Test fun cercaLasciaIlCampoDelFoglio() {
    show { FluidSearchField("Posta", {}, autoFocus = false) }
    val field = compose.onNode(hasSetTextAction() and !hasTestTag("pagina"))
    field.performTouchInput { click() }.assertIsFocused()
    field.performImeAction()
    field.assertIsNotFocused()
  }

  @Test fun rispondiChiudeEPortaIlCursoreNellaPaginaNelloStessoTocco() {
    show {
      BasicTextField("Bozza", {}, Modifier.testTag("campo").size(200.dp, 48.dp))
      Stop("Rispondi") {
        open.value = false
        page.requestFocus()
      }
    }
    tap("campo").assertIsFocused()
    tap("Rispondi")
    compose.waitForIdle()
    assertFalse(open.value)
    compose.onNodeWithTag("pagina").assertIsFocused()
  }

  @Test fun escNonVienePresoDalFoglioSottoUnAvviso() {
    show {
      BasicTextField("Bozza", {}, Modifier.testTag("campo").size(200.dp, 48.dp))
      Stop("Elimina") { alert.value = true }
    }
    tap("campo").assertIsFocused()
    tap("Elimina")
    compose.waitForIdle()
    assertTrue(alert.value)
    // Il campo può ancora avere il fuoco mentre l'avviso si apre. Riproduciamo quel momento
    // anche se l'avviso ha già fatto il primo tentativo di prendere il fuoco.
    compose.onNodeWithTag("campo").requestFocus().assertIsFocused()
    compose.onNodeWithTag("campo").performKeyInput { pressKey(Key.Escape) }
    compose.waitForIdle()
    assertTrue("Il foglio non deve consumare Esc destinato al livello superiore", escapePassed)
    assertTrue("La bozza è ancora aperta", open.value)
  }

  @Test fun leFrecceSiMuovonoNelFoglioESiFermanoAiBordi() {
    show(keyboard = true) {
      Stop("uno")
      Stop("due")
    }
    val seen = mutableSetOf<String>()
    for (key in listOf(Key.DirectionDown, Key.DirectionUp, Key.DirectionLeft, Key.DirectionRight)) repeat(4) {
      compose.onRoot().performKeyInput { pressKey(key) }
      val nodes = compose.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes()
      assertTrue("Il fuoco è uscito dalla finestra", nodes.isNotEmpty())
      seen += nodes.mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }
      assertFalse("Le frecce sono arrivate alla pagina sotto · $seen", seen.any { it.startsWith("pagina") })
    }
    assertTrue("Le frecce raggiungono il contenuto · $seen", seen.containsAll(listOf("uno", "due")))
  }
}

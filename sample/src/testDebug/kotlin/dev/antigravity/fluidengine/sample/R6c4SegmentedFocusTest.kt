package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R6 · C4 (w4 opus 2): il segmentato compone le voci tre volte (la copia che la goccia legge, la pista vera, la copia
 * d'accento che legge la lente), e in tutte e tre ogni voce era un `fluidPressable`, cioè un `clickable` che con la tastiera
 * prende il fuoco. `clearAndSetSemantics` e l'alfa a zero toglievano le copie a TalkBack e alla vista, non al fuoco: col
 * tasto Tab un segmentato da tre voci aveva nove fermate, e sei erano su una voce che non si vede (la tinta del fuoco si
 * disegnava dentro un layer ad alfa zero).
 *
 * Qui un tasto prima, il segmentato, un tasto dopo: col Tab dal primo al secondo le fermate in mezzo sono tre, una per voce,
 * e ognuna è la voce che TalkBack legge (la pista vera, con il suo nome).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R6c4SegmentedFocusTest {
  @get:Rule val compose = createComposeRule()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  @OptIn(ExperimentalComposeUiApi::class)
  @Test fun conIlTabUnaFermataPerVoce() {
    var before = false
    var after = false
    compose.setContent {
      val input = LocalInputModeManager.current
      SideEffect { input.requestInputMode(InputMode.Keyboard) }
      FluidTheme(settings = remember { EngineSettings() }) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
          FluidButton("Prima", onClick = {}, modifier = Modifier.testTag(First).onFocusChanged { before = it.isFocused })
          var chosen by remember { mutableIntStateOf(0) }
          FluidSegmentedControl(
            options = Labels.indices.toList(),
            selected = chosen,
            onSelect = { chosen = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Labels[it] },
          )
          FluidButton("Dopo", onClick = {}, modifier = Modifier.onFocusChanged { after = it.isFocused })
        }
      }
    }
    compose.waitForIdle()
    compose.onNodeWithTag(First).requestFocus()
    compose.waitForIdle()
    check(before) { "il primo tasto non ha preso il fuoco" }

    // Avanti col Tab finché il fuoco arriva al tasto dopo: dove sta, ogni volta, nell'albero che legge TalkBack.
    val stops = ArrayList<String>()
    var presses = 0
    while (!after && presses < 16) {
      compose.onRoot().performKeyInput { pressKey(Key.Tab) }
      compose.waitForIdle()
      presses++
      if (after) break
      val focused = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Focused, true)).fetchSemanticsNodes()
      val segment = focused.firstOrNull { it.config.getOrNull(SemanticsProperties.Role) == Role.Tab }
      stops += segment?.config?.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: "invisibile"
    }
    assertEquals("le fermate del Tab fra i due tasti, nell'albero di TalkBack", Labels, stops)

    // TalkBack legge tre voci, una volta sola.
    val tabs = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).fetchSemanticsNodes()
      .mapNotNull { node -> node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } }
    assertEquals("le voci per TalkBack", Labels, tabs)
  }

  private companion object {
    const val First = "segmentato:prima"
    val Labels = listOf("Giorno", "Settimana", "Mese")
  }
}

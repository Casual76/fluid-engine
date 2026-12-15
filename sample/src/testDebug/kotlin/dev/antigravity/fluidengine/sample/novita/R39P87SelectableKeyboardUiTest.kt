package dev.antigravity.fluidengine.sample.novita

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.FluidDetectedTextUiTest
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdown
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · P-87 (PampAI, adozione R38 RC) · `FluidMarkdown(selectable = true)` con la tastiera fisica (`InputMode.Keyboard`).
 *
 * Il `SelectionContainer` di Compose è un punto del fuoco che si prende il fuoco anche senza dire niente (`Focusability.Always`):
 * dentro una scheda toccabile (un `clickable` esterno) la tastiera trovava due fermate, la scheda e il testo, e Invio sul
 * testo non arrivava alla scheda. PampAI usava `selectable = !keyboardNav` come ripiego.
 *
 * Qui una scheda con un testo selezionabile fra due tasti: col Tab dal primo al secondo la **sola** fermata in mezzo è la
 * scheda, e Invio la tocca. Tocco, mouse e Ctrl+C restano quelli di oggi: la selezione col tocco lungo e «Copia» sono nella
 * prova `R38P43SelectableBubbleTest` (che gira insieme a questa, sul `FluidMarkdown` selezionabile delle bolle); il testo
 * che tiene il fuoco dopo un tocco, e quindi riceve Ctrl+C, è qui nell'ultima prova.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R39P87SelectableKeyboardUiTest {
  @get:Rule val compose = createComposeRule()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private var before = false
  private var after = false
  private var clicks = 0
  private var input: InputModeManager? = null

  /**
   * Un tasto, la scheda toccabile con dentro il Markdown (selezionabile o no), un tasto. Con [keyboard] (di serie) la
   * tastiera fisica e' gia' quella in uso e il primo tasto ha il fuoco; senza, e' il dito (`InputMode.Touch`).
   */
  private fun show(selectable: Boolean, keyboard: Boolean = true) {
    compose.setContent {
      val modes = LocalInputModeManager.current
      input = modes
      if (keyboard) SideEffect { modes.requestInputMode(InputMode.Keyboard) }
      FluidTheme(settings = remember { EngineSettings() }) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
          FluidButton("Prima", onClick = {}, modifier = Modifier.testTag(First).onFocusChanged { before = it.isFocused })
          Box(Modifier.testTag(Card).clickable { clicks++ }.padding(8.dp)) {
            FluidMarkdown("Un **testo** che si puo' copiare, dentro una scheda.", selectable = selectable)
          }
          FluidButton("Dopo", onClick = {}, modifier = Modifier.testTag(Last).onFocusChanged { after = it.isFocused })
        }
      }
    }
    compose.waitForIdle()
    if (!keyboard) return
    compose.onNodeWithTag(First).requestFocus()
    compose.waitForIdle()
    check(before) { "il primo tasto non ha preso il fuoco" }
  }

  /** La radice della finestra principale: con la barra della selezione aperta le radici sono piu' d'una. */
  private fun mainRoot() = compose.onAllNodes(isRoot()).onFirst()

  private fun tab() {
    mainRoot().performKeyInput { pressKey(Key.Tab) }
    compose.waitForIdle()
  }

  private fun enter() {
    mainRoot().performKeyInput { pressKey(Key.Enter) }
    compose.waitForIdle()
  }

  /** Dove sta il fuoco adesso: la scheda, il tasto dopo, o «altro» (il testo selezionabile, che non ha un nome). */
  private fun focusedName(): String {
    val nodes = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Focused, true), useUnmergedTree = true)
      .fetchSemanticsNodes()
    val tags = nodes.mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }
    return when {
      Card in tags -> "scheda"
      Last in tags -> "dopo"
      First in tags -> "prima"
      else -> "altro(${nodes.size})"
    }
  }

  /** Le fermate del Tab dal primo al secondo tasto, nell'ordine. */
  private fun stopsBetween(): List<String> {
    val stops = ArrayList<String>()
    var presses = 0
    while (!after && presses < 8) {
      tab()
      presses++
      if (!after) stops += focusedName()
    }
    return stops
  }

  @Test fun `con la tastiera il testo selezionabile non e' una fermata, fra i due tasti c'e' solo la scheda`() {
    show(selectable = true)
    assertEquals(listOf("scheda"), stopsBetween())
  }

  @Test fun `Invio sulla scheda con il testo selezionabile la tocca`() {
    show(selectable = true)
    tab()
    assertEquals("scheda", focusedName())
    enter()
    assertEquals(1, clicks)
  }

  @Test fun `Tab e Invio vanno uguali con il testo non selezionabile, che e' il confronto di partenza`() {
    show(selectable = false)
    assertEquals(listOf("scheda"), stopsBetween())
    compose.onNodeWithTag(First).requestFocus()
    compose.waitForIdle()
    tab()
    enter()
    assertEquals(1, clicks)
  }

  @Test @Config(shadows = [FluidDetectedTextUiTest.MagnifierWithoutSurface::class])
  fun `un testo che ha il fuoco dal tocco lo tiene quando arriva la tastiera, e Ctrl+C si legge su di lui`() {
    show(selectable = true, keyboard = false)
    // Il dito: il tocco lungo sul testo comincia la selezione, e il contenitore prende il fuoco.
    compose.onNode(hasText("Un testo", substring = true), useUnmergedTree = true).performTouchInput { longClick(center) }
    compose.waitForIdle()
    val withFinger = focusedName()
    assertTrue("il contenitore ha il fuoco dopo il tocco lungo: $withFinger", withFinger.startsWith("altro"))
    // Arriva la tastiera fisica: il testo che ha gia' il fuoco non lo perde.
    compose.runOnIdle { input!!.requestInputMode(InputMode.Keyboard) }
    compose.waitForIdle()
    assertEquals(withFinger, focusedName())
    // E il Tab lo lascia, come ogni punto del fuoco: dal testo al tasto dopo.
    tab()
    assertEquals("dopo", focusedName())
  }

  private companion object {
    const val First = "p87:prima"
    const val Card = "p87:scheda"
    const val Last = "p87:dopo"
  }
}

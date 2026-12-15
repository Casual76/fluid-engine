package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.FluidToken
import dev.antigravity.fluidengine.ui.fluid.FluidTokenField
import dev.antigravity.fluidengine.ui.fluid.FluidTokenFieldValue
import dev.antigravity.fluidengine.ui.fluid.FluidTokenSuggestion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · M-155 (Pampa Mail, F6.6): quattro cose del campo a gettoni.
 * 1. TalkBack legge solo il nome del gettone: con due «Anna» non si sa quale. Ora, se l'app lo dà ([FluidToken.detail]),
 *    legge nome **e** indirizzo; senza, solo il nome, come prima.
 * 2. L'app non può rimettere il fuoco nel campo di testo (dopo un indirizzo non valido scritto con la tastiera fisica il
 *    fuoco restava altrove). Ora può: passa un `FocusRequester` ([FluidTokenField] `inputFocusRequester`).
 * 3. Col testo grande il segnaposto si spezzava su più righe accanto ai gettoni. Ora il campo va sulla riga sotto quando il
 *    segnaposto non ci sta accanto; quando ci sta, resta accanto come prima.
 * 4. TalkBack diceva «non selezionato» sui suggerimenti, che non si spuntano. Ora non hanno uno stato di selezione, neanche
 *    quello scelto con le frecce.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h780dp-xhdpi")
class R39M155TokenFieldTest {
  @get:Rule val compose = createComposeRule()

  private var value by mutableStateOf(FluidTokenFieldValue())

  private fun show(
    scale: Float = 1f,
    placeholder: String? = null,
    requester: FocusRequester? = null,
    suggestions: List<FluidTokenSuggestion> = emptyList(),
  ) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, scale), LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            if (requester != null) {
              FluidTokenField(value, { value = it }, { raw, _ -> FluidToken(raw, raw) }, label = Label, placeholder = placeholder,
                suggestions = suggestions, inputFocusRequester = requester)
            } else {
              FluidTokenField(value, { value = it }, { raw, _ -> FluidToken(raw, raw) }, label = Label, placeholder = placeholder,
                suggestions = suggestions)
            }
            FluidTextField("", {}, label = "Oggetto")
          }
        }
      }
    }
    compose.waitForIdle()
  }

  private fun input() = compose.onNode(hasSetTextAction() and hasContentDescription(Label))

  @Test fun `TalkBack legge nome e indirizzo del gettone`() {
    value = FluidTokenFieldValue(listOf(
      FluidToken("a1", "Anna", detail = "anna.rossi@" + "esempio.it"),
      FluidToken("a2", "Anna", detail = "anna.bianchi@" + "esempio.it"),
      FluidToken("l", "Luca"),
    ))
    show()
    val first = compose.onNodeWithContentDescription("Anna, anna.rossi@esempio.it").fetchSemanticsNode()
    val second = compose.onNodeWithContentDescription("Anna, anna.bianchi@esempio.it").fetchSemanticsNode()
    assertTrue("due gettoni distinti", first.id != second.id)
    // Senza indirizzo, solo il nome, come prima.
    assertEquals(listOf("Luca"), compose.onNodeWithContentDescription("Luca").fetchSemanticsNode().config
      .getOrNull(SemanticsProperties.ContentDescription))
    // A vista il gettone mostra solo il nome.
    assertEquals(2, compose.onAllNodesWithText("Anna", useUnmergedTree = true).fetchSemanticsNodes().size)
    assertEquals(0, compose.onAllNodesWithText("anna.rossi@esempio.it", substring = true, useUnmergedTree = true).fetchSemanticsNodes().size)
  }

  @Test fun `l'app mette il fuoco nel campo di testo`() {
    val requester = FocusRequester()
    show(requester = requester)
    // Il fuoco altrove: nel campo «Oggetto».
    compose.onAllNodes(hasSetTextAction())[1].performClick()
    compose.waitForIdle()
    input().assertIsNotFocused()
    compose.runOnIdle { requester.requestFocus() }
    compose.waitForIdle()
    input().assertIsFocused()
  }

  @Test fun `col testo grande il campo va sotto i gettoni quando il segnaposto non ci sta accanto`() {
    value = FluidTokenFieldValue(listOf(FluidToken("a", "Anna")))
    show(scale = 2f, placeholder = Placeholder)
    val token = compose.onNodeWithContentDescription("Anna").fetchSemanticsNode().boundsInRoot
    val field = input().fetchSemanticsNode().boundsInRoot
    val placeholder = placeholderLayout()
    val dp = compose.density.density
    println("R39 M-155 200%: gettone $token, campo $field, segnaposto ${placeholder.lineCount} righe, largo ${placeholder.size.width / dp} dp")
    // La prova ha senso solo se il segnaposto intero non sta accanto al gettone (lo spazio accanto è meno della sua riga).
    val rowRight = field.right.coerceAtLeast(token.right)
    assertTrue("il segnaposto starebbe accanto: la prova non prova niente", token.right + 6f * dp + placeholderOneLine() > rowRight + 1f)
    assertTrue("il campo resta accanto al gettone (campo a ${field.top}, gettone fino a ${token.bottom})", field.top >= token.bottom - 1f)
    assertEquals("il segnaposto si spezza", 1, placeholder.lineCount)
  }

  @Test fun `al 100 per cento il campo resta accanto ai gettoni`() {
    value = FluidTokenFieldValue(listOf(FluidToken("a", "Anna")))
    show(placeholder = Placeholder)
    val token = compose.onNodeWithContentDescription("Anna").fetchSemanticsNode().boundsInRoot
    val field = input().fetchSemanticsNode().boundsInRoot
    println("R39 M-155 100%: gettone $token, campo $field")
    assertEquals("il campo sulla stessa riga del gettone", token.top, field.top, 1f)
    assertTrue("il campo a destra del gettone", field.left >= token.right)
    assertEquals(1, placeholderLayout().lineCount)
  }

  @Test fun `i suggerimenti non si spuntano`() {
    show(suggestions = listOf(
      FluidTokenSuggestion("b", "Bruno Verdi", "bruno@" + "esempio.it"),
      FluidTokenSuggestion("c", "Carla Neri"),
    ))
    input().performClick()
    compose.waitForIdle()
    fun check(phase: String) {
      for (title in listOf("Bruno Verdi", "Carla Neri")) {
        val config = compose.onNodeWithText(title, substring = true).fetchSemanticsNode().config
        val all = config.joinToString { "${it.key.name}=${it.value}" }
        assertFalse("$phase, $title: stato di selezione ($all)", SemanticsProperties.Selected in config)
        assertEquals("$phase, $title: ruolo ($all)", Role.Button, config.getOrNull(SemanticsProperties.Role))
        assertTrue("$phase, $title: si tocca ($all)", SemanticsActions.OnClick in config)
      }
    }
    check("aperti")
    input().performKeyInput { pressKey(Key.DirectionDown) }
    compose.waitForIdle()
    check("con la freccia giù")
  }

  private fun placeholderLayout(): TextLayoutResult {
    val node = compose.onNodeWithText(Placeholder, useUnmergedTree = true).fetchSemanticsNode()
    val results = ArrayList<TextLayoutResult>()
    node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
    return results.single()
  }

  /**
   * La larghezza del segnaposto su una riga, così com'è disegnato: le sue righe messe in fila (a meno degli spazi agli a
   * capo, che la fanno solo un po' più corta).
   */
  private fun placeholderOneLine(): Float {
    val layout = placeholderLayout()
    var width = 0f
    for (line in 0 until layout.lineCount) width += layout.getLineRight(line) - layout.getLineLeft(line)
    return width
  }

  private companion object {
    const val Label = "A"
    /** Parole corte (ciascuna sta accanto al gettone al 200%), la riga intera no. */
    const val Placeholder = "Scrivi un nome"
  }
}

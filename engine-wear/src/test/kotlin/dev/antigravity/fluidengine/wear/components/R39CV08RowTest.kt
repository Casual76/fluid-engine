package dev.antigravity.fluidengine.wear.components

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import dev.antigravity.fluidengine.wear.theme.FluidWearTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w192dp-h192dp-round-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R39CV08RowTest {
  @get:Rule val compose = createComposeRule()

  @Test fun selezioneLeggibileAncheSenzaAzione() {
    compose.setContent { FluidWearTheme { FluidWearListRow("Storia", selected = true) } }
    compose.onNodeWithText("Storia").assertIsSelected()
  }

  @Test fun ilLimiteDiRigheSiApplicaDavvero() {
    val full = "uno\ndue\ntre"
    val single = "A\nB"
    compose.setContent {
      FluidWearTheme {
        androidx.compose.foundation.layout.Column {
          FluidWearListRow("Italiano", subtitle = full, subtitleMaxLines = 2)
          FluidWearListRow("Storia", subtitle = single)
        }
      }
    }
    fun lines(text: String): Int {
      val results = mutableListOf<TextLayoutResult>()
      compose.onNodeWithText(text, useUnmergedTree = true)
        .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
      return results.single().lineCount
    }
    assertEquals(2, lines(full))
    assertEquals(1, lines(single))
  }

  @Test fun dettaglioConToccoEAzioneTalkBack() {
    val detail = "Pagina 63, esercizi 1–3 per lunedì"
    var clicks = 0
    compose.setContent {
      FluidWearTheme { FluidWearListRow("Geografia", detail = detail, onClick = { clicks++ }) }
    }
    val row = compose.onNodeWithText("Geografia")
    row.assertIsNotSelected().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Compresso"))
    compose.onNodeWithText(detail).assertDoesNotExist()
    row.performClick()
    compose.onNodeWithText(detail).assertExists()
    row.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Espanso"))
    row.performSemanticsAction(SemanticsActions.Collapse)
    compose.onNodeWithText(detail).assertDoesNotExist()
    row.performSemanticsAction(SemanticsActions.Expand)
    compose.onNodeWithText(detail).assertExists()
    row.performClick()
    compose.onNodeWithText(detail).assertDoesNotExist()
    assertEquals(2, clicks)
  }

  @Test @Config(qualifiers = "en-w192dp-h192dp-round-xhdpi")
  fun annuncioInIngleseAncheSenzaCallback() {
    compose.setContent { FluidWearTheme { FluidWearListRow("Task", detail = "Read") } }
    compose.onNodeWithText("Task").performClick()
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Expanded"))
  }
}

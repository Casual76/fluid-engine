package dev.antigravity.fluidengine.richtext

import androidx.compose.ui.text.TextRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** R4, Muse W3 27: incollare un HTML senza testo (solo un'immagine) cancellava la selezione. */
class FluidRichTextR4RitTest {

  @Test fun pastingHtmlWithoutTextLeavesTheSelectionAlone() {
    for (html in listOf("<img src=\"https://esempio.it/a.png\">", "<p></p>", "<meta charset=\"utf-8\"><img src=\"x\" alt=\"\">")) {
      val state = FluidRichTextState(FluidRichTextDocument.fromPlainText("il mio testo"), TextRange(3, 6))
      val fragment = FluidRichTextHtml.read(html)
      assertTrue("$html non e' senza testo: «${fragment.text}»", fragment.text.isEmpty())

      state.paste(fragment)

      assertEquals(html, "il mio testo", state.document.text)
      assertEquals(html, TextRange(3, 6), state.selection)
      assertTrue("$html ha lasciato un passo da annullare", !state.canUndo)
    }
  }

  @Test fun pastingHtmlWithTextStillReplacesTheSelection() {
    val state = FluidRichTextState(FluidRichTextDocument.fromPlainText("il mio testo"), TextRange(3, 6))
    state.paste(FluidRichTextHtml.read("<b>tuo</b>"))
    assertEquals("il tuo testo", state.document.text)
    assertTrue(state.document.formatAt(3).bold)
  }
}

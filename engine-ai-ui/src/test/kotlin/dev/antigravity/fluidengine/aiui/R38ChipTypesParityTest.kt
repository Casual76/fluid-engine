package dev.antigravity.fluidengine.aiui

import dev.antigravity.fluidengine.ai.orchestrator.ChipParser
import dev.antigravity.fluidengine.aiui.markdown.FluidAssistantMarkdownOptions
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownOptions
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownParser
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * R38 · Decisione di Alessio, la stessa regola nei due lettori: un `[[...]]` e' un chip solo se comincia con un tipo
 * conosciuto e i due punti (e `promemoria`, senza valore, anche senza). L'elenco di serie sta in `ChipParser.KnownTypes`
 * (`engine-ai`) e, copiato, in `FluidMarkdownOptions.DefaultChipTypes` (`engine-ui`, che non conosce `engine-ai`): questa prova li
 * tiene uguali, e controlla che quello che non e' un tipo conosciuto resti testo in tutti e due.
 */
class R38ChipTypesParityTest {

  @Test
  fun `i tipi di serie dei due lettori sono gli stessi, e quelli senza valore pure`() {
    assertEquals(ChipParser.KnownTypes, FluidMarkdownOptions.DefaultChipTypes)
    assertEquals(ChipParser.ValuelessTypes, FluidMarkdownOptions.DefaultValuelessChipTypes)
    assertEquals(ChipParser.KnownTypes, FluidAssistantMarkdownOptions.chipTypes)
  }

  @Test
  fun `quello che non e un tipo conosciuto resta testo in tutti e due`() {
    for (text in listOf("[[radar]]", "[[1, 2]]", "[[page:voti]]", "[[Idee]]", "[[apri]]", "[[x:y]]", "[[ promemoria]]", "[[nowcast]]", "[[apri:]]", "[[apri:   ]]", "[[url:]]")) {
      assertEquals(text, ChipParser.parse(text).text)
      assertEquals(text, FluidMarkdownParser.plainText(text, options = FluidAssistantMarkdownOptions))
    }
  }

  @Test
  fun `quello che e un tipo conosciuto sparisce in tutti e due`() {
    for (type in ChipParser.KnownTypes) {
      assertEquals("", ChipParser.parse("[[$type:valore]]").text)
      assertEquals("", FluidMarkdownParser.plainText("[[$type:valore]]", options = FluidAssistantMarkdownOptions))
    }
    for (type in ChipParser.ValuelessTypes) {
      assertEquals("", ChipParser.parse("[[$type]]").text)
      assertEquals("", FluidMarkdownParser.plainText("[[$type]]", options = FluidAssistantMarkdownOptions))
    }
  }

  @Test
  fun `con i tipi dell'app, la stessa regola nei due`() {
    val types = ChipParser.KnownTypes + setOf("radar", "page")
    val options = FluidAssistantMarkdownOptions.copy(chipTypes = types)
    for (text in listOf("a [[radar]] b", "a [[page:voti]] b", "a [[radar:Bologna]] b", "a [[nota]] b", "a [[apri]] b", "a [[promemoria]] b")) {
      assertEquals(text, ChipParser.parse(text, types = types).text, FluidMarkdownParser.plainText(text, options = options))
    }
    // Senza dichiararli, i tipi dell'app restano testo in tutti e due.
    for (text in listOf("a [[radar]] b", "a [[page:voti]] b")) {
      assertEquals(text, ChipParser.parse(text).text)
      assertEquals(text, FluidMarkdownParser.plainText(text, options = FluidAssistantMarkdownOptions))
    }
  }
}

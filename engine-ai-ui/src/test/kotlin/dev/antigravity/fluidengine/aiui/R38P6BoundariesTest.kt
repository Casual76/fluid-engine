package dev.antigravity.fluidengine.aiui

import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.ChipParser
import dev.antigravity.fluidengine.aiui.markdown.FluidAssistantMarkdownOptions
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownParser
import dev.antigravity.fluidengine.ui.fluid.FluidMdBlock
import dev.antigravity.fluidengine.ui.fluid.FluidMdInline
import org.junit.Assert.*
import org.junit.Test

class R38P6BoundariesTest {
  private val fence = "```"
  private val inside = "[[apri:X]]"
  private val outside = "[[apri:Y]]"

  private fun code(blocks: List<FluidMdBlock>): List<FluidMdBlock.CodeBlock> = blocks.flatMap {
    when (it) {
      is FluidMdBlock.CodeBlock -> listOf(it)
      is FluidMdBlock.Quote -> code(it.blocks)
      is FluidMdBlock.ListBlock -> it.items.flatMap { row -> code(row.children) }
      else -> emptyList()
    }
  }

  private fun checkFence(source: String, expected: String, closed: Boolean = true) {
    val result = ChipParser.parse(source)
    assertEquals(listOf(AnswerChip("apri", "Y")), result.chips)
    for (text in listOf(source, result.text)) {
      val blocks = FluidMarkdownParser.parse(text, FluidAssistantMarkdownOptions)
      assertEquals(listOf(FluidMdBlock.CodeBlock("py", expected, closed)), code(blocks))
      val plain = FluidMarkdownParser.plainText(text, includeCode = true, options = FluidAssistantMarkdownOptions)
      assertTrue(plain.endsWith("Fine ") || plain.endsWith("Fine"))
      assertFalse(plain.contains(outside))
    }
  }

  @Test fun deepLists() {
    for (indent in listOf("  ", "\t")) for (n in listOf(12, 13, 30, 200)) {
      val opening = (0 until n).joinToString("\n") { indent.repeat(it) + "- " + if (it == n - 1) "${fence}py" else "a" }
      val pad = indent.repeat(n)
      checkFence("$opening\n$pad$inside\n$pad$fence\nFine $outside", inside)
    }
  }

  @Test fun tabsKeepRelativeWhitespace() {
    for (marker in listOf("-\t", "1.\t", "- \t", "1. \t", "- ", "1. ")) {
      val body = "if True:\n\tpass\n\n\t# $inside"
      checkFence("$marker${fence}py\n" + body.prependIndent("\t") + "\n\t$fence\nFine $outside", body)
    }
  }

  @Test fun mixedTabPreservesResidualColumns() {
    for ((marker, pad, residual) in listOf(Triple("- ", "  ", "  "), Triple("1. ", "   ", " "))) {
      val code = "$marker${fence}py\n${pad}if True:\n\tpass # $inside  \n\n\t\tprint(1)   \n$pad$fence\nFine $outside"
      val expected = "if True:\n${residual}pass # $inside  \n\n$residual\tprint(1)   "
      checkFence(code, expected)
      checkFence(code.prependIndent("> "), expected)
      checkFence(code.replace("\n\t", "\n    "), expected)
    }
  }

  @Test fun nonBreakingSpaceDoesNotOpenAQuote() {
    for (prefix in listOf("\t\u00a0", " \u00a0", " \t\u00a0 ")) {
      val raw = "- a `x\n$prefix> $inside`"
      val stored = ChipParser.parse(raw)
      assertTrue(stored.chips.isEmpty())
      for (text in listOf(raw, stored.text)) {
        val plain = FluidMarkdownParser.plainText(text, options = FluidAssistantMarkdownOptions)
        assertTrue("$prefix: $plain", inside in plain)
      }
    }
  }

  @Test fun logicalLines() {
    val raw = "Testo [[apri:una\nriga]] fine"
    assertEquals(raw, ChipParser.parse(raw).text)
    assertEquals(raw.replace('\n',' '), FluidMarkdownParser.plainText(raw, options = FluidAssistantMarkdownOptions))
    val heading = "inizio `\n#\u00a0$inside` fine"
    assertTrue(ChipParser.parse(heading).chips.isEmpty())
    assertTrue(FluidMarkdownParser.plainText(heading, options = FluidAssistantMarkdownOptions).contains(inside))
  }

  @Test fun initialNonBreakingSpaceProtectsLiteralQuoteAfterStorage() {
    for (newline in listOf("\n", "\r\n")) {
      for (prefix in listOf("\u00a0", "\t\u00a0", " \t\u00a0", "\u00a0\t")) {
        for (before in listOf("", "Testo$newline", newline)) {
          val raw = "$before$prefix> a `x$newline$inside`"
          val saved = ChipParser.parse(raw)
          assertTrue(saved.chips.isEmpty())
          assertEquals(saved.text, ChipParser.parse(saved.text).text)
          for (text in listOf(raw, saved.text)) {
            val p = FluidMarkdownParser.parse(text, FluidAssistantMarkdownOptions).single()
            assertTrue(text, p is FluidMdBlock.Paragraph)
            assertEquals(FluidMdInline.Code("x $inside"), (p as FluidMdBlock.Paragraph).inlines.last())
          }
        }
      }
      for (prefix in listOf("", " ", "\t", " \t ")) {
        val raw = "$prefix> a `x$newline$inside`"
        val saved = ChipParser.parse(raw)
        assertEquals(listOf(AnswerChip("apri", "X")), saved.chips)
        for (text in listOf(raw, saved.text)) {
          assertTrue(FluidMarkdownParser.parse(text, FluidAssistantMarkdownOptions).first() is FluidMdBlock.Quote)
          assertFalse(FluidMarkdownParser.plainText(text, options = FluidAssistantMarkdownOptions).contains(inside))
        }
      }
    }
    assertEquals("testo", ChipParser.parse(" \t\u00a0testo  ").text)
    assertEquals("> vero", ChipParser.parse(" \u00a0\n \t> vero").text)
  }

  @Test fun onlySpacesAndTabsIndentQuotesAndListItems() {
    val separators = (Char.MIN_VALUE..Char.MAX_VALUE).filter { it.isWhitespace() && it !in " \t\r\n" }
    for (nl in listOf("\n", "\r\n")) for (space in separators) {
      for (sign in listOf(">", "-", "1.", "12)", "•", "*", "+")) {
        val expected = "$space\t $sign a `x$nl$inside`"
        val raw = " \t\u00a0$nl$nl \t\u202f$expected"
        val parsed = ChipParser.parse(raw)
        assertTrue(parsed.chips.isEmpty())
        assertEquals("U+${space.code.toString(16)} $sign", expected, parsed.text)
        assertEquals(parsed, ChipParser.parse(parsed.text))
        for (text in listOf(raw, parsed.text)) {
          val block = FluidMarkdownParser.parse(text, FluidAssistantMarkdownOptions).single()
          assertEquals("$sign a x $inside", FluidMarkdownParser.plainText(text, options = FluidAssistantMarkdownOptions))
          assertTrue(text, block is FluidMdBlock.Paragraph)
          assertEquals(FluidMdInline.Code("x $inside"), (block as FluidMdBlock.Paragraph).inlines.last())
        }
      }
      for (ordinary in listOf("testo", "-3", "1.25", "12345. altro", "*corsivo*")) {
        assertEquals(ordinary, ChipParser.parse(" \t$space$ordinary  ").text)
      }
    }
  }

  @Test fun blankLinesBeforeRealQuotesAndListsDoNotProtectTheirSigns() {
    for (nl in listOf("\n", "\r\n")) for (sign in listOf(">", "-", "1.")) {
      val margin = "\u2007\t$nl \u00a0\u2009$nl \t"
      val raw = "$margin$sign a `x$nl$inside`"
      val saved = ChipParser.parse(raw)
      assertEquals("$sign a `x$nl`", saved.text)
      assertEquals(listOf(AnswerChip("apri", "X")), saved.chips)
      for (text in listOf(raw, saved.text)) {
        val first = FluidMarkdownParser.parse(text, FluidAssistantMarkdownOptions).first()
        if (sign == ">") assertTrue(first is FluidMdBlock.Quote) else assertTrue(first is FluidMdBlock.ListBlock)
        assertFalse(FluidMarkdownParser.plainText(text, options = FluidAssistantMarkdownOptions).contains(inside))
      }
    }
  }

  @Test fun nestedBlocksKeepTheirPosition() {
    val source = "- prima\n  # Titolo\n  > citazione\n  ${fence}py\n  testo\n  $fence\n- dopo"
    val plain = FluidMarkdownParser.plainText(source, includeCode = true, options = FluidAssistantMarkdownOptions)
    assertEquals(listOf("prima", "Titolo", "citazione", "testo", "dopo"), plain.lines().map { it.trim() })
    val blocks = FluidMarkdownParser.parse("- uno\n  ---\n- due")
    val list = blocks.single() as FluidMdBlock.ListBlock
    assertEquals(listOf(FluidMdBlock.Rule), list.items.first().children)
    assertEquals(2, list.items.size)
  }

  @Test fun indentedQuotes() {
    for (indent in listOf("  ", "\t")) {
      checkFence("- padre\n$indent> ${fence}py\n$indent> $inside\nFine $outside", inside, false)
      checkFence("- padre\n$indent> ${fence}py\n$indent> $inside\n$indent> $fence\nFine $outside", inside)
      for (boundary in listOf("> ", "---\n$indent")) {
        val raw = "- a `x\n$indent$boundary$inside`"
        assertEquals(listOf(AnswerChip("apri", "X")), ChipParser.parse(raw).chips)
        assertFalse(FluidMarkdownParser.plainText(raw, options = FluidAssistantMarkdownOptions).contains(inside))
      }
    }
  }
}

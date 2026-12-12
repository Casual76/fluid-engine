package dev.antigravity.fluidengine.aiui

import dev.antigravity.fluidengine.ai.orchestrator.AiOrchestratorConfig
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.ChipParser
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.aiui.markdown.fluidAssistantMarkdownOptions
import dev.antigravity.fluidengine.aiui.overlay.assistantSentences
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownParser
import dev.antigravity.fluidengine.ui.fluid.FluidMdBlock
import dev.antigravity.fluidengine.ui.fluid.FluidMdInline
import org.junit.Assert.*
import org.junit.Test

class R38P6ListBoundaryTest {
  private val x = "[[apri:X]]"
  private val y = "[[apri:Y]]"
  private val action = AnswerChip("apri", "X")
  private val options = fluidAssistantMarkdownOptions()

  @Test fun oneSpaceKeepsTheTwoBlocksSeparate() {
    for (nl in listOf("\n", "\r\n")) for (tick in listOf("`", "``")) {
      val raw = " - ${tick}x$nl $tick$x$tick"
      val result = ChipParser.parse(raw)
      assertEquals(raw, result.text)
      assertTrue(result.chips.isEmpty())
      val blocks = FluidMarkdownParser.parse(result.text, options)
      assertEquals(2, blocks.size)
      val item = (blocks.first() as FluidMdBlock.ListBlock).items.single()
      assertEquals(listOf(FluidMdInline.Text("${tick}x")), item.inlines)
      assertTrue(item.children.isEmpty())
      assertEquals(listOf(FluidMdInline.Code(x)), (blocks.last() as FluidMdBlock.Paragraph).inlines)
      assertEquals(result, ChipParser.parse(result.text))
    }
  }

  @Test fun aLeadingActionCannotIndentTheFollowingCode() {
    for (nl in listOf("\n", "\r\n")) for (quote in listOf("", "> ", "> > ")) {
      for (lead in listOf("", "Prima.$nl", "  $nl$nl")) for (opening in listOf("`", "``", "")) {
        val tick = opening.ifEmpty { "`" }
        val head = "$quote - esempio ${opening}x"
        for (pad in listOf("", " ")) {
          val raw = "$lead$head$nl$quote$pad$x \t$tick$y$tick."
          val parsed = ChipParser.parse(raw)
          val intro = if (lead.startsWith("Prima")) "Prima.\n" else ""
          val expected = "${intro}esempio ${opening}x\n$y."
          assertEquals(raw, listOf(action), parsed.chips)
          assertEquals(raw, expected, FluidMarkdownParser.plainText(parsed.text, options = options))
          assertEquals(raw, parsed.text, ChipParser.stableText(parsed.text, final = true))
          assertTrue(raw, ChipParser.parse(parsed.text).chips.isEmpty())
          assertFalse(raw, parsed.text.contains("$nl$nl"))
        }
      }
    }
    assertEquals("Prima  dopo", ChipParser.parse("Prima $x dopo").text)
    assertEquals("Prima `a`  dopo", ChipParser.parse("Prima `a` $x dopo").text)
  }

  @Test fun onlyAnExternalLineLosesTheSeparatorAfterItsChip() {
    val code = "`$y`"
    val raw = "  - `prima` e `x\n    ancora\n  $x $x\t$code"
    val saved = ChipParser.parse(raw)
    assertEquals("  - `prima` e `x\n    ancora\n  $code", saved.text)
    assertEquals(listOf(action), saved.chips)
    assertEquals("prima e `x ancora\n$y", FluidMarkdownParser.plainText(saved.text, options = options))
    assertEquals("- elenco\n$code", ChipParser.parse("- elenco\n$x $code").text)
    assertEquals("- elenco\n  $code", ChipParser.parse("- elenco\n $x $code").text)
    assertEquals(">  $code", ChipParser.parse("> $x $code").text)
    assertEquals("Prosa\n\n $code", ChipParser.parse("Prosa\n\n$x $code").text)
  }

  @Test fun indentationIsMeasuredFromTheListSignInColumns() {
    for (nl in listOf("\n", "\r\n")) for (sign in listOf("-", "+", "•", "*", "1.", "12)")) {
      for ((h, k, joins) in listOf(
        Triple("   ", "", false), Triple("   ", " ", false), Triple("   ", "   ", false),
        Triple("   ", "\t", true), Triple("\t", "    ", false), Triple("\t", "\t", false),
        Triple("\t", "     ", true), Triple("", " ", true),
      )) {
        val raw = " \t$nl$h$sign esempio `x$nl$k$x`."
        val saved = ChipParser.parse(raw)
        val expected = if (joins) "esempio x $x." else "esempio `x\n`."
        assertEquals(raw, if (joins) emptyList() else listOf(action), saved.chips)
        for (value in listOf(raw, saved.text, ChipParser.stableText(saved.text, final = true))) {
          assertEquals(raw, expected, FluidMarkdownParser.plainText(value, options = options))
          val blocks = FluidMarkdownParser.parse(value, options)
          assertEquals(raw, if (joins) 1 else 2, blocks.size)
          val item = (blocks.first() as FluidMdBlock.ListBlock).items.single()
          assertEquals(raw, joins, item.inlines.any { it == FluidMdInline.Code("x $x") })
        }
      }
    }
  }

  @Test fun askPreservesIndependentCodeInBothHistoriesAndInSpeech() {
    for (nl in listOf("\n", "\r\n")) for (long in listOf(false, true)) {
      for (tick in listOf("`", "``")) {
        val first = "esempio ${tick}x"
        for ((last, expected, chip) in listOf(
          Triple("$tick$x$tick.", "$x.", null),
          Triple("$x$tick.", "$tick.", action),
          Triple("$x $tick$y$tick.", "$y.", action),
        )) {
          val a = "   - $first$nl   $last"
          val b = " Due. Tre"
          val local = LocalAnswer(listOf(a, b), config = AiOrchestratorConfig(longHistory = long))
          val done = local.ask()
          assertEquals(listOf(a, a + b), local.partials.map { it.partial })
          assertEquals(listOfNotNull(chip), done.chips)
          assertTrue(done.followUps.isEmpty())
          val exchange = local.conversation.exchanges.single()
          assertEquals(listOf(Message.Assistant(a + b)), exchange.messages.filterIsInstance<Message.Assistant>())
          val plain = "$first\n$expected$b"
          for (useB in listOf(false, true)) {
            var offset = 0
            fun send(text: String, end: Boolean, words: List<String>, position: Int) {
              repeat(2) { i ->
                val result = assistantSentences(text, offset, end, options)
                assertEquals(text, if (i == 0) words else emptyList(), result.sentences)
                assertEquals(text, position, result.nextOffset)
                offset = result.nextOffset
              }
            }
            send(local.partials.first().partial, false, listOf(first, expected), plain.length - b.length)
            if (useB) send(local.partials.last().partial, false, listOf("Due."), plain.length - 4)
            send(done.answer, true, if (useB) listOf("Tre") else listOf("Due.", "Tre"), plain.length)
          }
          local.ask("Seconda")
          val replay = local.requests.last().messages.filterIsInstance<Message.Assistant>().single()
          assertEquals(if (long) a + b else done.answer, replay.text)
          assertEquals(exchange, local.conversation.exchanges.first())
          assertEquals(done.answer, ChipParser.stableText(done.answer, final = true))
          for (text in listOf(exchange.answer, replay.text!!, done.answer)) {
            val value = ChipParser.stableText(text, final = true)
            assertEquals(plain, FluidMarkdownParser.plainText(value, options = options))
            val blocks = FluidMarkdownParser.parse(value, options)
            assertEquals(2, blocks.size)
            assertTrue((blocks.first() as FluidMdBlock.ListBlock).items.single().children.isEmpty())
            val code = (blocks.last() as FluidMdBlock.Paragraph).inlines.filterIsInstance<FluidMdInline.Code>()
            assertEquals(if (expected == "$tick.") emptyList() else listOf(expected.dropLast(1)), code.map { it.text })
          }
        }
      }
    }
  }
}

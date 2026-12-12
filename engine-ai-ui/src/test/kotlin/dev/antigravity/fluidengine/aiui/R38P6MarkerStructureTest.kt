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

class R38P6MarkerStructureTest {
  private val x = "[[apri:X]]"
  private val y = "[[apri:Y]]"
  private val z = "[[apri:Z]]"
  private val ax = AnswerChip("apri", "X")
  private val az = AnswerChip("apri", "Z")
  private val tail = " Due. Tre"

  /** Attese indipendenti dai due parser, compresi il primo invio e la posizione a ogni passo. */
  private fun checkTurn(
    source: String,
    first: List<String>,
    code: String?,
    actions: List<AnswerChip> = listOf(ax),
    python: String? = null,
    softBreak: String = " ",
    plain: String = first.joinToString("\n"),
    secondCode: String? = null,
    secondProgram: String? = null,
    number: Int? = null,
    nested: Boolean = false,
  ) {
    val options = fluidAssistantMarkdownOptions().copy(softBreak = softBreak, links = true)
    for (nl in listOf("\n", "\r\n")) for (long in listOf(false, true)) {
      val a = source.replace("\n", nl)
      val raw = a + tail
      val local = LocalAnswer(listOf(a, tail), config = AiOrchestratorConfig(longHistory = long))
      val done = local.ask()
      assertEquals(listOf(a, raw), local.partials.map { it.partial })
      assertEquals(raw, actions, done.chips)
      assertTrue(done.followUps.isEmpty())
      val exchange = local.conversation.exchanges.single()
      assertEquals(listOf(Message.Assistant(raw)), exchange.messages.filterIsInstance<Message.Assistant>())
      val expected = plain + tail
      for (viaB in listOf(false, true)) {
        var offset = 0
        fun send(text: String, end: Boolean, words: List<String>, position: Int) {
          repeat(2) { i ->
            val next = assistantSentences(text, offset, end, options)
            assertEquals(text, if (i == 0) words else emptyList(), next.sentences)
            assertEquals(text, position, next.nextOffset)
            offset = next.nextOffset
          }
        }
        send(local.partials.first().partial, false, first, expected.length - tail.length)
        if (viaB) send(local.partials.last().partial, false, listOf("Due."), expected.length - 4)
        send(done.answer, true, if (viaB) listOf("Tre") else listOf("Due.", "Tre"), expected.length)
      }
      local.ask("Seconda")
      val replay = local.requests.last().messages.filterIsInstance<Message.Assistant>().single()
      assertEquals(if (long) raw else done.answer, replay.text)
      assertEquals(exchange, local.conversation.exchanges.first())
      assertEquals(ChipParser.parse(raw).text, done.answer)
      assertEquals(done.answer, ChipParser.stableText(raw))
      val again = ChipParser.parse(done.answer)
      assertEquals(done.answer, again.text)
      assertTrue(again.chips.isEmpty())
      for (text in listOf(raw, done.answer, replay.text!!)) {
        val stable = ChipParser.stableText(text, final = true)
        assertEquals(done.answer, stable)
        assertEquals(expected, FluidMarkdownParser.plainText(stable, options = options))
        val blocks = ArrayDeque(FluidMarkdownParser.parse(text, options))
        val inlines = mutableListOf<FluidMdInline>()
        val fences = mutableListOf<String>()
        val numbers = mutableListOf<Int>()
        var childNumber = false
        while (blocks.isNotEmpty()) {
          when (val block = blocks.removeFirst()) {
            is FluidMdBlock.ListBlock -> {
              if (block.ordered) numbers += block.start
              block.items.forEach { item ->
                inlines += item.inlines
                if (item.children.any { it is FluidMdBlock.ListBlock && it.ordered && it.start == number }) {
                  childNumber = true
                }
              }
              block.items.asReversed().forEach { item -> item.children.asReversed().forEach(blocks::addFirst) }
            }
            is FluidMdBlock.Quote -> blocks.addAll(block.blocks)
            is FluidMdBlock.Paragraph -> inlines += block.inlines
            is FluidMdBlock.CodeBlock -> fences += block.code
            else -> fail("Blocco inatteso $block")
          }
        }
        if (number != null) assertTrue(text, number in numbers)
        if (nested) assertTrue("Sottovoce $number assente in $text", childNumber)
        assertEquals(text, listOfNotNull(code, secondCode), inlines.filterIsInstance<FluidMdInline.Code>().map { it.text })
        assertEquals(text, listOfNotNull(python, secondProgram), fences)
      }
    }
  }

  @Test fun exposedSignHasNoOriginalListMargin() {
    for (p in listOf("`", "``", "```")) {
      for (separator in listOf("", " ", "\t")) for (indent in listOf(" ", "\t", "     ")) {
        checkTurn("$x$separator- esempio ${p}x\n$indent$y$p.", listOf("esempio x $y."), "x $y")
      }
      checkTurn("$x $z 1. esempio ${p}x\n $y$p.", listOf("esempio x $y."), "x $y", listOf(ax, az))
      checkTurn("$x - esempio ${p}x\n testo$p.", listOf("esempio x testo."), "x testo")
    }
    val raw = "$x - `x\n $y`"
    assertEquals("- `x\n $y`", ChipParser.parse(raw).text)
    val real = " - `x\n `$y`"
    assertEquals(real, ChipParser.parse("$x\n$real").text)
    assertEquals(real, ChipParser.parse("- $x\n$real").text)
  }

  @Test fun exposedItemKeepsTheOriginalSoftBreakInsideQuotesAndAtColumnZero() {
    for (q in listOf("", "> ", "> > ")) for (pad in listOf("", " ", "\t")) {
      for (p in listOf("`", "``", "```")) {
        checkTurn("$q$x \t- esempio ${p}x\n$q$pad$y$p.", listOf("esempio x $y."), "x $y")
      }
    }
  }

  @Test fun removingAnActionCannotTurnTheFirstInlineSpanIntoAFence() {
    for (sign in listOf("-", "•", "1.")) for (tick in listOf("```", "````")) {
      checkTurn("$x $sign ${tick}x\n $y$tick.", listOf("x $y."), "x $y")
    }
  }

  @Test fun droppingOnlyActionsDoesNotJoinIndependentBlocks() {
    for (p in listOf("`", "``")) for (mid in listOf(" - $x", "> $x", "- $x", " - $x\n> $x")) {
      for (indent in listOf("", " ", "\t")) {
        val first = "esempio ${p}x"
        val body = "$p$y$p."
        checkTurn("- $first\n$mid\n$indent$body", listOf(first, "$y."), y)
        checkTurn("- $first\n$mid\n$indent$z $body", listOf(first, "$y."), y, listOf(ax, az))
      }
    }
    assertEquals("- prima\npoi", ChipParser.parse("- prima\n> $x\npoi").text)
    assertEquals("- prima\n- poi", ChipParser.parse("- prima\n- $x\n- poi").text)
    assertEquals("Prima\n  poi", ChipParser.parse("Prima\n- $x\n  poi").text)
  }

  @Test fun aChipAtTheImplicitEndOfAListFenceCannotExtendIt() {
    val fence = "```"
    for (close in listOf("", "\n  $fence")) for (separator in listOf("", " ", "\t")) {
      checkTurn("- ${fence}py\n  pass$close\n$x$separator`$y`.", listOf("$y."), y, python = "pass")
    }
    checkTurn(" - ${fence}py\n   pass\n $x\t`$y`.", listOf("$y."), y, python = "pass")
    checkTurn("- ${fence}py\n  pass\n$x $z \t`$y`.", listOf("$y."), y, listOf(ax, az), "pass")
    for (middle in listOf("> $x", "- $x")) {
      checkTurn("- ${fence}py\n  pass\n$middle\n `$y`.", listOf("$y."), y, python = "pass")
    }
  }

  @Test fun exposedItemKeepsCodeBeginningOnALaterLine() {
    for (p in listOf("`", "``", "```")) for (q in listOf("", "> ")) {
      for (pad in listOf(" ", "\t")) for (end in listOf("", " ")) {
        val src = "$q$x $z\t- nota.\n$q${pad}esempio ${p}x\n$q$end$y$p."
        checkTurn(src, listOf("nota.", "esempio x $y."), "x $y", listOf(ax, az), plain = "nota. esempio x $y.")
      }
      checkTurn("$q$x - nota.\n$q esempio ${p}x\n${q}testo$p.", listOf("nota.", "esempio x testo."),
        "x testo", plain = "nota. esempio x testo.")
    }
  }

  @Test fun numberedTextInAnInlineSpanStaysLiteral() {
    for (p in listOf("`", "``", "```")) for (soft in listOf(" ", "\n")) {
      val body = "x${soft}2. $y"
      val first = if (soft == " ") listOf("esempio x 2.", "$y.") else listOf("esempio x", "2.", "$y.")
      checkTurn("$x - esempio ${p}x\n 2. $y$p.", first, body, softBreak = soft, plain = "esempio $body.")
    }
  }

  @Test fun deletedItemsRememberTheSurvivingMarker() {
    for (p in listOf("`", "``")) for (pad in listOf(" ", "", "\t")) {
      val first = "esempio ${p}x"
      for (mid in listOf(" - $x", "> $z", " - $x\n> $z\n - $x")) {
        checkTurn("$x - $first\n$mid\n$pad$p$y$p.", listOf(first, "$y."), y,
          if (z in mid) listOf(ax, az) else listOf(ax))
      }
    }
  }

  @Test fun removingTheFenceExitKeepsEvenMarkersOutside() {
    val py = "if True:\n    pass"
    val start = "- ```py\n  if True:\n      pass"
    for (close in listOf("", "\n  ```")) for (mid in listOf("- $x", "> $x", "- $x\n> $x")) {
      for (sign in listOf(" - ", "\t> ", "- ", " 1. ")) {
        checkTurn("$start$close\n$mid\n$sign`$y`.", listOf("$y."), y, python = py)
      }
    }
  }

  @Test fun firstCodeInAnExposedItemPreservesSoftBreakAndBackticks() {
    for (soft in listOf("\n", " ")) for (suffix in listOf("", " `a` fine", " ``a`` fine")) {
      val body = "# nota${soft}print(a)$suffix"
      checkTurn("$x - ```# nota\n print(a)$suffix```.", "$body.".split('\n'), body, softBreak = soft)
    }
    // Se entrambe le coppie brevi sono occupate, il segno del paragrafo sorgente
    // può restare letterale. Il lettore e la selezione devono conservarlo una volta sola.
    for (soft in listOf(" ", "\n")) {
      val body = "# nota${soft}print(a) `a` ``b`` fine"
      checkTurn("$x - ```# nota\n print(a) `a` ``b`` fine```.", "- $body.".split('\n'), body, softBreak = soft)
    }
    val same = "```a ` b\n c```."
    assertEquals("- $same", ChipParser.parse("$x - $same").text)
  }

  @Test fun theSurvivingParagraphEndsAtTheRemovedSubitem() {
    for (p in listOf("`", "``")) {
      val first = "esempio ${p}x"
      checkTurn("$x - nota.\n$first\n - $x\n $p$y$p.", listOf("nota.", first, "$y."), y)
      checkTurn("$first\n> $x\n $p$y$p.", listOf(first, "$y."), y)
    }
  }

  @Test fun aNumberInsideTheOriginalParagraphCannotExposeAFence() {
    val code = "```x\n $y```."
    checkTurn("$x - nota.\n 2. $code", listOf("nota.", "2.", "x $y."), "x $y",
      plain = "nota. 2. x $y.")
    checkTurn("$x\n$z 2. $code", listOf("x $y."), "x $y", listOf(ax, az))
  }

  @Test fun anExposedNumberDoesNotInterruptAParagraph() {
    val code = "```# nota\n print(a)```."
    checkTurn("nota.\n$x 2. $code", listOf("nota.", "2.", "# nota", "print(a)."),
      "# nota\nprint(a)", softBreak = "\n", plain = "nota.\n2. # nota\nprint(a).")
    assertTrue(ChipParser.parse("nota.\n$x 2. $code").text.endsWith("2. $code"))
  }

  @Test fun literalMarkerKeepsTheNextNumberedFence() {
    for (q in listOf("", "> ")) for (soft in listOf(" ", "\n")) {
      for (sign in listOf("-", "•", "1.")) for (body in listOf("print(a)", "print(\"$y\")")) {
        val content = "print(a) `a` ``b`` fine"
        val first = "$q$sign $x```# nota\n$q   $content```."
        val code = "# nota$soft$content"
        val speech = if (sign == "1.") listOf("1.") + "$code.".split('\n') else "$sign $code.".split('\n')
        checkTurn("$first\n${q}2. ```py\n$q   $body\n$q   ```\n${q}Fine.",
          speech + "Fine.", code, python = body, softBreak = soft, plain = "$sign $code.\nFine.")
      }
    }
  }

  @Test fun literalMarkerKeepsThePreviousParagraphSeparate() {
    for (q in listOf("", "> ", "> > ")) for (soft in listOf(" ", "\n")) {
      val first = "nota `x"
      val command = "print(a) `a` ``b`` fine $y"
      val code = "# nota$soft$command"
      checkTurn("$q$first\n$q- $x```# nota\n$q   $command```.",
        listOf(first) + "- $code.".split('\n'), code, softBreak = soft)
    }
  }

  @Test fun aRealSubitemEndsTheExposedItem() {
    for (p in listOf("`", "``")) for (q in listOf("", "> ")) for (h in listOf(" ", "\t")) {
      val start = "$q- vera.\n$q $x - nota.\n$q$h"
      val left = "esempio ${p}x"
      val voice = listOf("vera.", "nota.", left)
      for (sign in listOf("2.", "3)", "1.", "-")) {
        checkTurn("$start$sign $left\n$q$h$p$y$p.", voice + "$y.", y)
      }
      checkTurn("${start}2. $left\n$q$p$y$p.", voice + "$y.", y)
      checkTurn("${start}2. $left\n$q$h${p}testo$p.", voice + "testo.", "testo")
      checkTurn("${start}2. $left\n$q$h $y$p.",
        listOf("vera.", "nota.", "esempio x $y."), "x $y")
    }
  }

  @Test fun aDeletedFenceExitKeepsRelativeMarginsAndDelimiter() {
    for (q in listOf("", "> ")) for (mark in listOf("```", "~~~~", "````")) {
      for (pad in listOf(" ", "\t")) for (p in listOf("`", "``")) {
        val start = "$q- ${mark}py\n$q  if True:\n$q      pass"
        val left = "esempio ${p}x"
        val after = "$q$pad- $left\n$q$pad$p$y$p."
        val raw = "$start\n$q- $x\n$after"
        checkTurn(raw, listOf(left, "$y."), y, python = "if True:\n    pass")
        assertEquals("$start\n$q  $mark\n$after", ChipParser.parse(raw).text)
      }
    }
  }

  @Test fun anActionWithoutAMarkerCanBeTheOnlyFenceExit() {
    for (exit in listOf(x, "$x $x", "- $x", "> $x")) for (sign in listOf("- ", "> ", "")) {
      checkTurn("- ```py\n  if True:\n      pass\n$exit\n $sign`$y`.", listOf("$y."), y,
        python = "if True:\n    pass")
    }
    val raw = "1. ~~~~py\n\tif True:\n\t    pass  \n$x\n - `$y`."
    // Il tab comune a entrambe le righe copre quattro colonne intere, anche
    // se il prefisso «1. » ne occupa tre. La chiusura non deve ridurlo.
    checkTurn(raw, listOf("$y."), y, python = "if True:\n    pass  ")
    assertEquals(raw.replace(x, "\t~~~~"), ChipParser.parse(raw).text)
    val continued = "- ```py\n  $x\n  - `$y`."
    assertEquals(continued, ChipParser.parse(continued).text)
    assertTrue(ChipParser.parse(continued).chips.isEmpty())
  }

  @Test fun anInterveningActionDoesNotRemoveTheLiteralItemBoundary() {
    val code = "x `a` ``b`` fine"
    val src = "- $x```x\n  `a` ``b`` fine```."
    val py = "print(a)"
    for (mid in listOf("- $x", "> $x", "- $x\n> $x")) {
      checkTurn("$src\n$mid\n2. ```py\n   $py\n   ```\nFine.",
        listOf("- $code.", "Fine."), code, python = py)
    }
    val raw = "$src\n$src"
    assertEquals("- $code.\n- $code.", FluidMarkdownParser.plainText(ChipParser.parse(raw).text))
  }

  @Test fun aNumberInTheParagraphRemainsLiteralWhenTheChipComesAfterIt() {
    val code = "# nota\nprint(a) `a` ``b`` fine"
    val raw = "nota.\n2. $x```# nota\n print(a) `a` ``b`` fine```."
    checkTurn(raw, listOf("nota.", "2.", "# nota", "print(a) `a` ``b`` fine."), code,
      softBreak = "\n", plain = "nota.\n2. $code.")
    assertEquals(raw.replace(x, ""), ChipParser.parse(raw).text)
  }

  @Test fun aCompactQuoteDoesNotConsumeTheFenceIndent() {
    for (q in listOf(">", ">>", "> >")) for (separator in listOf("", " ")) {
      for (mark in listOf("```", "~~~~~")) for (exit in listOf("- $x", x)) {
        val raw = "$q$separator- ${mark}py\n$q  pass\n$q$exit\n${q}Fine."
        checkTurn(raw, listOf("Fine."), null, python = "pass")
        assertEquals(raw.replace("$q$exit", "$q  $mark"), ChipParser.parse(raw).text)
        val closed = raw.replace("$q$exit", "$q  $mark\n$q$exit")
        checkTurn(closed, listOf("Fine."), null, python = "pass")
      }
    }
  }

  @Test fun aQuotedClosingPreservesColumnsTabsAndEmptyPrograms() {
    for (q in listOf(">", ">>")) for (sign in listOf("- ", "1. ")) {
      val mark = "~~~~"
      val prefix = "$q$sign${mark}py\n"
      val last = "$q- $x\n${q}Fine."
      for (h in listOf(" ".repeat(sign.length), "\t")) {
        val program = "$q ${h}if True:\n$q $h    pass  \n"
        val source = prefix + program + last
        checkTurn(source, listOf("Fine."), null, python = "if True:\n    pass  ")
        assertEquals(prefix + program + "$q $h$mark\n${q}Fine.", ChipParser.parse(source).text)
      }
      val empty = prefix + last
      checkTurn(empty, listOf("Fine."), null, python = "")
      assertEquals(prefix + q + " ".repeat(sign.length + 1) + mark + "\n${q}Fine.", ChipParser.parse(empty).text)
    }
    val two = ">- ```py\n>  pass\n>- $x\n> 2. ~~~~py\n>    print(a)\n>    ~~~~\n> Fine."
    checkTurn(two, listOf("Fine."), null, python = "pass", secondProgram = "print(a)", number = 2)
  }

  @Test fun aLiteralMarkerOnAnItemContinuationStillEndsBeforeTheNextSubitem() {
    for (q in listOf("", "> ", ">> ")) for (soft in listOf(" ", "\n")) {
      val src = "$q- vera.\n$q $x - ```a\n$q  `b` ``c`` d```."
      val code = "a$soft`b` ``c`` d"
      val first = listOf("vera.") + "- $code.".split('\n')
      for (n in listOf(2, 1)) {
        val raw = "$src\n$q $n. ```py\n$q    pass\n$q    ```\n${q}Fine."
        checkTurn(raw, first + "Fine.", code, python = "pass", softBreak = soft, number = n)
      }
      val last = "$q 2. esempio ``x\n$q ``$y``."
      checkTurn("$src\n$last", first + listOf("esempio ``x", "$y."), code,
        softBreak = soft, secondCode = y, number = 2)
    }
  }

  @Test fun aNewItemAtZeroCannotTakeAnIndependentParagraph() {
    for (q in listOf("", "> ", "> > ")) for (h in listOf(" ", "\t", " \t")) {
      for (soft in listOf(" ", "\n")) for (p in listOf("`", "``")) {
        val left = "nota ${p}x"
        val start = "$q$h- vera.\n$q$h $x - $left\n$q"
        val first = listOf("vera.", left)
        for (k in listOf("", " ", h).distinct()) {
          checkTurn("$start$k$p$y$p.", first + "$y.", y, softBreak = soft)
        }
        checkTurn("$start$h $y$p.", listOf("vera.") + "nota x$soft$y.".split('\n'),
          "x$soft$y", softBreak = soft)
        checkTurn("$start$h 2. testo\n$q$h $p$y$p.", first + listOf("testo", "$y."),
          y, softBreak = soft, number = 2)
      }
    }
  }

  @Test fun anInlineContinuationHasItsOwnMarginAfterACompactQuote() {
    for (q in listOf(">", "> ", ">>", "> >")) for (soft in listOf(" ", "\n")) {
      for (ticks in listOf("`", "``", "```")) {
        val start = "$q$x - nota ${ticks}x\n$q"
        val body = "x$soft$y"
        checkTurn("$start$y$ticks.", "nota $body.".split('\n'), body, softBreak = soft)
        val numbered = "x${soft}2. $y"
        val spoken = if (soft == " ") listOf("nota x 2.", "$y.") else listOf("nota x", "2.", "$y.")
        checkTurn("${start}2. $y$ticks.", spoken, numbered, softBreak = soft, plain = "nota $numbered.")
      }
      val first = if (soft == " ") listOf("nota 2.", "x $y.") else listOf("nota", "2.", "x $y.")
      checkTurn("$q$x - nota\n${q}2. `x $y`.", first, "x $y",
        softBreak = soft, plain = "nota${soft}2. x $y.")
    }
  }

  @Test fun anActionOnlyContinuationCannotSwallowTheFollowingProgram() {
    val program = " 2. ```py\n    pass\n    ```\nFine."
    for (q in listOf("", "> ")) for (soft in listOf(" ", "\n")) {
      for (prefix in listOf("", " $x - nota.\n")) {
        val token = if (prefix.isEmpty()) x else z
        val chips = if (prefix.isEmpty()) listOf(ax) else listOf(ax, az)
        val first = if (prefix.isEmpty()) listOf("vera.") else listOf("vera.", "nota.")
        for (middle in listOf(" $token\n segue.", " - $token\n  segue.", " $token\n $token\n segue.")) {
          val raw = "- vera.\n$prefix$middle\n$program".lines().joinToString("\n") { q + it }
          checkTurn(raw, first + listOf("segue.", "Fine."), null, chips, "pass", soft, number = 2)
        }
      }
    }
  }

  @Test fun theFirstSurvivingContinuationKeepsItsOwnRightBoundary() {
    for (q in listOf("", "> ")) for (soft in listOf(" ", "\n")) for (tick in listOf("`", "``")) {
      for (exposed in listOf(false, true)) {
        val lead = if (exposed) "  $x - nota.\n" else ""
        val first = if (exposed) listOf("vera.", "nota.") else listOf("vera.")
        val actions = if (exposed) listOf(ax, az) else listOf(ax)
        val mid = if (exposed) z else x
        val root = " - vera.\n$lead  $mid\n  altro ${tick}x\n"
        fun quoted(s: String) = (root + s).lines().joinToString("\n") { q + it }
        checkTurn(quoted(" $tick$y$tick."), first + listOf("altro ${tick}x", "$y."), y, actions, softBreak = soft)
        checkTurn(quoted("  $y$tick."), first + "altro x$soft$y.".split('\n'), "x$soft$y", actions, softBreak = soft)
      }
    }
  }

  @Test fun aLiteralContinuationRetainsItsParentAndExactlyOneBreak() {
    for (soft in listOf(" ", "\n")) for (q in listOf("", "> ")) {
      val first = "- vera.\n $x - ```a\n  `b` ``c`` d```."
      val sub = " 2. ```py\n    pass\n    ```\nFine."
      val code = "a$soft`b` ``c`` d"
      for (mid in listOf("", " $z\n", " $z\n $z\n")) {
        val raw = "$first\n$mid$sub".lines().joinToString("\n") { q + it }
        checkTurn(raw, listOf("vera.") + "- $code.".split('\n') + "Fine.", code,
          if (mid.isEmpty()) listOf(ax) else listOf(ax, az), "pass", soft, number = 2, nested = true)
      }
    }
  }

  @Test fun aRemovedLineAlreadySeparatesTheNextFence() {
    for (nl in listOf("\n", "\r\n")) {
      val raw = "- vera.\n $x - ```a\n  `b` ``c`` d```.\n $z\n 2. ```py\n    pass  \n    ```\nFine."
        .replace("\n", nl)
      val d = ChipParser.parse(raw).text
      assertTrue(d, d.contains("d```.$nl$nl 2. ```py"))
      assertEquals(d, ChipParser.parse(d).text)
      assertEquals(d, ChipParser.stableText(d, final = true))
      assertTrue(d, d.contains("pass  $nl"))
    }
  }

  @Test fun anExternalParagraphDoesNotBecomeAChildOfTheSurvivingItem() {
    val options = fluidAssistantMarkdownOptions()
    for (prefix in listOf("  $x", "  $x - nota.\n  $z")) {
      val source = " - vera.\n$prefix\n  altro ``x\n ``$y``."
      val d = ChipParser.parse(source).text
      for (t in listOf(source, d)) {
        val blocks = FluidMarkdownParser.parse(t, options)
        assertTrue(t, blocks.last() is FluidMdBlock.Paragraph)
        assertEquals("$y.", FluidMarkdownParser.plain((blocks.last() as FluidMdBlock.Paragraph).inlines))
      }
    }
  }

  @Test fun aStandaloneParagraphAfterABlankNeedsNoListParent() {
    val opts = fluidAssistantMarkdownOptions()
    for (tick in listOf("`", "``")) {
      val source = "- esempio ${tick}x\n\n $tick$y$tick. Due. Tre"
      val blocks = FluidMarkdownParser.parse(source, opts)
      assertEquals(2, blocks.size)
      val paragraph = blocks.last() as FluidMdBlock.Paragraph
      assertEquals(FluidMdInline.Code(y), paragraph.inlines.first())
      assertEquals(source, ChipParser.stableText(source, final = true))
    }
  }

  @Test fun plainMarkdownAndLightweightRenderingKeepTheirParagraphs() {
    val plain = "- madre\n\n  testo\n\n  2. figlia"
    val generic = dev.antigravity.fluidengine.ui.fluid.FluidMarkdownOptions()
    for (options in listOf(generic, fluidAssistantMarkdownOptions().copy(lightweight = true, links = true))) {
      val blocks = FluidMarkdownParser.parse(plain, options)
      assertEquals(3, blocks.size)
      assertTrue(blocks[1] is FluidMdBlock.Paragraph)
      assertTrue((blocks.first() as FluidMdBlock.ListBlock).items.single().children.isEmpty())
    }
    assertEquals("Prima\n  poi", ChipParser.parse("Prima\n- $x\n  poi").text)
  }

  @Test fun removingDifferentKindsOfActionLineKeepsTheNextParagraphIntact() {
    for (q in listOf("", "> ", "> > ")) for (soft in listOf(" ", "\n")) {
      for (ticks in listOf("`", "``")) {
        for (middle in listOf(" $x\n - $z", " $x\n - $z\n  $z", " $x\n> $z", " $x\n>> $z", " $x\n 2. $z")) {
          val raw = "- vera.\n$middle\n testo ${ticks}x\n$y$ticks.".lines().joinToString("\n") { q + it }
          val code = "x$soft$y"
          checkTurn(raw, listOf("vera.") + "testo $code.".split('\n'), code, listOf(ax, az), softBreak = soft)
        }
      }
    }
  }

  @Test fun numberInsideSurvivingCodeIsNotANestedItem() {
    for (soft in listOf(" ", "\n")) {
      val source = "- vera.\n $x\n - $z\n testo ``x\n 2. $y``."
      val expected = listOf("vera.") + "testo x${soft}2.".split('\n') + "$y."
      checkTurn(source, expected, "x${soft}2. $y", listOf(ax, az), softBreak = soft,
        plain = "vera.\ntesto x${soft}2. $y.")
      val opts = fluidAssistantMarkdownOptions().copy(softBreak = soft)
      val blocks = FluidMarkdownParser.parse(ChipParser.parse(source).text, opts)
      assertTrue(blocks.last() is FluidMdBlock.Paragraph)
      assertTrue((blocks.first() as FluidMdBlock.ListBlock).items.single().children.isEmpty())
    }
  }

  @Test fun independentCodeAndRealContinuationSurviveAnActionOnlyChild() {
    for (soft in listOf(" ", "\n")) {
      checkTurn("- vera ``x\n $x\n - $z\n ``$y``.", listOf("vera ``x", "$y."), y, listOf(ax, az), softBreak = soft)
      val code = "x$soft$y"
      for (gap in listOf(" - $z", " $x\n - $z", " $x\n - $z\n  $x")) {
        checkTurn("- vera.\n$gap\n  testo ``x\n  $y``.", listOf("vera.") + "testo $code.".split('\n'),
          code, if (gap.startsWith(" -")) listOf(az) else listOf(ax, az), softBreak = soft)
      }
      checkTurn("$x\n - $z\n testo ``x\n$y``.", "testo $code.".split('\n'), code, listOf(ax, az), softBreak = soft)
    }
  }

  /** Percorso completo sul ramo del numero, anche se il primo antenato cambia tipo. */
  private fun numberPath(text: String): String {
    val blocks = FluidMarkdownParser.parse(text, fluidAssistantMarkdownOptions())
    val numbers = mutableListOf<String>()
    fun visit(rows: List<FluidMdBlock>, path: String) {
      for (block in rows) when (block) {
        is FluidMdBlock.Quote -> visit(block.blocks, "$path>")
        is FluidMdBlock.ListBlock -> block.items.forEachIndexed { index, item ->
          val label = if (block.ordered) (block.start + index).toString() else "*"
          val current = "$path/$label"
          if (label == "2") numbers += current
          visit(item.children, current)
        }
        else -> Unit
      }
    }
    visit(blocks, "")
    return numbers.single()
  }

  @Test fun leadingItemMarginSurvivesBlanksAndRemovedActions() {
    for (nl in listOf("\n", "\r\n")) for (q in listOf("", "> ", "> > ")) {
      for (prefix in listOf("", "\n\n", "$x\n", "Prima.\n")) for (pad in listOf(" ", "\t")) {
        for (mother in listOf(pad, "")) for (gap in listOf("\n", "$pad $x\n")) {
          val raw = ("$prefix$mother- madre.\n$gap$pad testo.\n\n${pad}2. ```py\n$pad   pass\n$pad   ```\nFine.").lines()
            .joinToString(nl) { q + it }
          val d = ChipParser.parse(raw).text
          val path = q.filter { it == '>' } + if (mother.isEmpty()) "/*/2" else "/2"
          for (text in listOf(raw, d, ChipParser.stableText(d, final = true))) {
            assertEquals(text, path, numberPath(text))
          }
          assertEquals(d, ChipParser.parse(d).text)
        }
      }
    }
    assertEquals("prosa", ChipParser.parse("\n  prosa  ").text)
    assertEquals("- sola", ChipParser.parse("  - sola ").text)
  }

  @Test fun aSuppressedParagraphAfterAnImplicitFenceEndsThePreviousList() {
    for (q in listOf("", "> ", "> > ")) for (exit in listOf(x, "- $x")) {
      val source = "- ```py\n  pass\n$exit\n - vera.\n  2. figlia.\nFine.".lines().joinToString("\n") { q + it }
      val expected = q.filter { it == '>' } + if (exit == x) "/*/2" else "/*/*/2"
      val result = ChipParser.parse(source)
      assertEquals(source, expected, numberPath(source))
      assertEquals(result.text, expected, numberPath(result.text))
      assertEquals(result.text, ChipParser.stableText(result.text, final = true))
    }
  }

  @Test fun anActionOnlyQuoteCanEndTheListBeforeANumberedFence() {
    for (q in listOf("", "> ", "> > ")) for (exit in listOf("> $z", " > $z", " - $z")) {
      val source = "- vera.\n $x\n$exit\n 2. ```py\n    if True:\n        pass\n    ```\nFine.".lines()
        .joinToString("\n") { q + it }
      val path = q.filter { it == '>' } + if (exit.startsWith('>')) "/2" else "/*/2"
      val result = ChipParser.parse(source)
      assertEquals(source, path, numberPath(source))
      assertEquals(result.text, path, numberPath(result.text))
      checkTurn(source, listOf("vera.", "Fine."), null, listOf(ax, az), "if True:\n    pass", number = 2)
    }
  }

  // Le parentesi distinguono elenchi diversi anche se la numerazione è consecutiva.
  private fun lists(text: String): String {
    fun visit(blocks: List<FluidMdBlock>): String = buildString {
      for (block in blocks) when (block) {
        is FluidMdBlock.ListBlock -> {
          append('[')
          block.items.forEachIndexed { index, item ->
            if (index > 0) append(',')
            append(if (block.ordered) (block.start + index).toString() else "*")
            append(visit(item.children))
          }
          append(']')
        }
        is FluidMdBlock.Quote -> append(visit(block.blocks))
        else -> Unit
      }
    }
    return visit(FluidMarkdownParser.parse(text, fluidAssistantMarkdownOptions()))
  }

  private fun verifyLists(source: String, structure: String, shared: String) {
    for (nl in listOf("\n", "\r\n")) {
      val raw = source.replace("\n", nl)
      val answer = ChipParser.parse(raw).text
      assertEquals(raw, structure, lists(raw))
      assertEquals(answer, structure, lists(answer))
      assertEquals(shared, FluidMarkdownParser.plainText(answer, includeCode = true, bullets = true,
        options = fluidAssistantMarkdownOptions()))
      assertEquals(answer, ChipParser.stableText(raw))
      assertEquals(answer, ChipParser.stableText(answer, final = true))
      assertEquals(answer, ChipParser.parse(answer).text)
      assertTrue(ChipParser.parse(answer).chips.isEmpty())
      if (nl == "\r\n") assertFalse(answer.replace(nl, "").contains('\n'))
    }
  }

  @Test fun anExternalQuoteSeparatesNumberedListsEvenIfTheyWouldBeConsecutive() {
    for (q in listOf("", "> ", "> > ")) for ((h, k) in listOf("  " to " ", " " to "", "" to "", "" to " ", "\t" to "\t")) {
      for (action in listOf("", "$h $x\n")) for ((first, next) in listOf(7 to 2, 1 to 1, 1 to 2)) {
        val raw = "$h$first. Prima.\n$action$h> $z\n$k$next. Importa.\n$k$next. Esporta."
        verifyLists(raw.lines().joinToString("\n") { q + it }, "[$first][$next,${next+1}]",
          "$first. Prima.\n$next. Importa.\n${next+1}. Esporta.")
      }
    }
  }

  @Test fun aSingleBlankDoesNotRestartAutomaticNumbering() {
    for (gap in listOf("\n", "\n\n")) {
      verifyLists("7. Prima.${gap}2. Importa.${gap}2. Esporta.", "[7,8,9]", "7. Prima.\n8. Importa.\n9. Esporta.")
    }
    verifyLists("7. Prima.\n\n\n2. Importa.\n2. Esporta.", "[7][2,3]", "7. Prima.\n2. Importa.\n3. Esporta.")
    assertEquals("Prima.\n\nPoi.", ChipParser.parse("Prima.\n\n\n\nPoi.").text)
  }

  @Test fun siblingAfterAnInternalBlankKeepsItsOwnLevel() {
    for (gap in listOf("\n", "\n\n")) for (action in listOf("", "  $x\n")) {
      val first = " - Prima.\n$action > $z\n - nuova."
      val shared = "- Prima.\n- nuova.\n- altra."
      verifyLists("$first$gap - altra.", "[*][*,*]", shared)
      verifyLists("$first$gap  - altra.", "[*][*[*]]", shared)
      verifyLists("$first\n  2. figlia.$gap - altra.", "[*][*[2],*]", "- Prima.\n- nuova.\n2. figlia.\n- altra.")
    }
  }

  @Test fun theFirstLineAnchorsTheEntireRemovedQuoteGroup() {
    val first = "- Prima.\n $x\n"
    val program = "\n 2. ~~~py\n    pass  \n    ~~~\n\n 3. ~~~py\n    print(a)\n    ~~~\nFine."
    val shared = "- Prima.\n2. \npass  \n3. \nprint(a)\nFine."
    for (quote in listOf(" > $x\n> $z", " > $z", " >> $x\n> $z")) {
      verifyLists(first + quote + program, "[*[2,3]]", shared)
    }
    for (quote in listOf("> $x\n > $z", "> $z", ">> $x\n > $z")) {
      verifyLists(first + quote + program, "[*][2,3]", shared)
    }
  }

  @Test fun siblingsAfterFenceExitKeepTheirGroupThroughTheBlank() {
    val after = " - nuova.\n  2. ~~~py\n     print(a)\n     ~~~\n\n - altra.\nFine."
    val shared = "- \npass\n- nuova.\n2. \nprint(a)\n- altra.\nFine."
    for (exit in listOf("$x", "   ~~~\n> $z")) {
      verifyLists(" - ~~~py\n   pass\n$exit\n$after", "[*][*[2],*]", shared)
    }
  }

  @Test fun listAfterAnActionOnlyFenceExitCanRestartAtOne() {
    val program = "7. ~~~py\n   pass\n"
    val sequence = " 1. Importa.\n\n 1. Esporta.\nFine."
    val shared = "7. \npass\n1. Importa.\n2. Esporta.\nFine."
    for (exit in listOf(x, "> $z", "   ~~~\n$x", "   ~~~\n> $z")) {
      verifyLists("$program$exit\n$sequence", "[7][1,2]", shared)
    }
  }

  @Test fun quoteBetweenTwoListsCanHaveAnAdjacentBlank() {
    for (gap in listOf("\n> $z", "> $z\n")) {
      verifyLists("7. Prima.\n$gap\n 2. Importa.\n 2. Esporta.",
        "[7][2,3]", "7. Prima.\n2. Importa.\n3. Esporta.")
    }
  }

  @Test fun anExternalQuoteEndsTheRootEvenWhenTheLastItemWasNested() {
    for (q in listOf("", "> ", "> > ")) for (h in listOf("", " ", "\t")) {
      val head = "${h}7. Prima.\n$h  - Dettaglio.\n"
      for (gap in listOf("$h> $z", "$h   $x\n$h> $z", "$h> $x\n$h > $z")) {
        val raw = head + gap + "\n${h}2. Importa.\n${h}2. Esporta."
        verifyLists(raw.lines().joinToString("\n") { q + it }, "[7[*]][2,3]",
          "7. Prima.\n- Dettaglio.\n2. Importa.\n3. Esporta.")
      }
    }
  }

  @Test fun aQuoteInsideTheParentRetainsNumberingWhenReturningFromItsChild() {
    val first = " 7. Prima.\n   - Dettaglio.\n"
    for (gap in listOf("", "  > $z\n", "  > $x\n > $z\n", "\n")) {
      verifyLists(first + gap + " 2. Importa.\n 2. Esporta.", "[7[*],8,9]",
        "7. Prima.\n- Dettaglio.\n8. Importa.\n9. Esporta.")
    }
    verifyLists(first + " > $z\n2. Importa.\n2. Esporta.", "[7[*]][2,3]",
      "7. Prima.\n- Dettaglio.\n2. Importa.\n3. Esporta.")
  }

  @Test fun aReturnCanCrossSeveralListLevels() {
    val start = "7. Prima.\n  - Sezione.\n    3. Dettaglio.\n      - Nota.\n"
    val plain = "7. Prima.\n- Sezione.\n3. Dettaglio.\n- Nota.\n"
    verifyLists(start + "> $z\n2. Importa.\n2. Esporta.", "[7[*[3[*]]]][2,3]",
      plain + "2. Importa.\n3. Esporta.")
    verifyLists(start + "   > $z\n  - Altra.\n7. Ultima.", "[7[*[3[*]],*],8]",
      plain + "- Altra.\n8. Ultima.")
    verifyLists(start + " > $z\n7. Ultima.", "[7[*[3[*]]],8]", plain + "8. Ultima.")
  }

  @Test fun anIndentedActionParagraphKeepsOneUsefulBlankBeforeTheChild() {
    val initial = "1. Prima.\n"
    val shared = "1. Prima.\n- Dettaglio.\n2. Ultima."
    for (gap in listOf("\n   $x\n", "\n   $x\n\n", "   $x\n\n", "\n", "   $x\n", "\n   $x\n\n   $z\n\n")) {
      val source = initial + gap + "   - Dettaglio.\n1. Ultima."
      verifyLists(source, "[1[*],2]", shared)
      if (gap.startsWith("\n")) assertEquals(initial + "\n   - Dettaglio.\n1. Ultima.", ChipParser.parse(source).text)
    }
    verifyLists(initial + "\n   $x\n   1. Dettaglio.\n1. Ultima.", "[1[1],2]",
      "1. Prima.\n1. Dettaglio.\n2. Ultima.")
    verifyLists(initial + "\n\n   - Dettaglio.\n1. Ultima.", "[1][*][1]",
      "1. Prima.\n- Dettaglio.\n1. Ultima.")
  }

  @Test fun anIndentedActionCanPrecedeAChildWithCode() {
    for (gap in listOf("\n   $x\n", "\n   $x\n\n", "\n   $x\n   $z\n")) {
      val raw = "1. Prima.\n$gap   1. ~~~py\n      print('$y')\n      ~~~\n1. Ultima."
      verifyLists(raw, "[1[1],2]", "1. Prima.\n1. \nprint('$y')\n2. Ultima.")
      assertTrue(ChipParser.parse(raw).text.contains("Prima.\n\n   1. ~~~py"))
    }
    val right = "2. ~~~py\n   print('$y')\n   ~~~\n2. Ultima."
    for (gap in listOf("\n\n\n", "\n\n\n\n\n", "\n> $z\n")) {
      verifyLists("7. Prima.$gap$right", "[7][2,3]", "7. Prima.\n2. \nprint('$y')\n3. Ultima.")
    }
  }

  @Test fun aBareActionCanExitAListWithoutAPrecedingBlank() {
    val end = "1. Importa.\n\n1. Esporta."
    for (gap in listOf("$x\n", "\n$x\n", "\n\n", "> $z\n")) {
      verifyLists("7. Prima.\n$gap$end", "[7][1,2]", "7. Prima.\n1. Importa.\n2. Esporta.")
    }
    for (gap in listOf(" $x\n\n", "\n")) {
      verifyLists("7. Prima.\n$gap$end", "[7,8,9]", "7. Prima.\n8. Importa.\n9. Esporta.")
    }
  }

  @Test fun threeListsCanRestartUnderOneSurvivingParent() {
    val source = "7. Prima.\n 1. Uno.\n > $x\n 1. Due.\n > $z\n 1. Tre.\n7. Ultima."
    verifyLists(source, "[7[1][1][1],8]", "7. Prima.\n1. Uno.\n1. Due.\n1. Tre.\n8. Ultima.")
    val same = "7. Prima.\n 1. Uno.\n  > $x\n 1. Due.\n7. Ultima."
    verifyLists(same, "[7[1,2],8]", "7. Prima.\n1. Uno.\n2. Due.\n8. Ultima.")
  }

  @Test fun anInternalBoundaryMustNotMoveAMarkerAcrossItsCode() {
    for (pad in listOf("  ", "    ", "\t")) {
      val source = "7. Prima.\n 1. ~~~py\n${pad}pass  \n${pad}~~~\n > $x\n 1. Due.\n7. Ultima."
      verifyLists(source, "[7[1][1],8]", "7. Prima.\n1. \npass  \n1. Due.\n8. Ultima.")
    }
    val raw = "7. Prima.\n 1. ``esempio\n  $y``.\n > $x\n 1. Due.\n7. Ultima."
    verifyLists(raw, "[7[1][1],8]", "7. Prima.\n1. esempio $y.\n1. Due.\n8. Ultima.")
    assertEquals(listOf(ax), ChipParser.parse(raw).chips)
  }

  @Test fun anActionOnlyItemThenAnExternalQuoteStillEndsTheListOfTheFence() {
    val raw = "- ```py\n  pass\n- $x\n> $z\n - `$y`."
    val done = ChipParser.parse(raw)
    assertEquals(listOf(ax, az), done.chips)
    assertEquals("[*][*]", lists(done.text))
    assertEquals("- \npass\n- $y.", FluidMarkdownParser.plainText(done.text, includeCode = true,
      bullets = true, options = fluidAssistantMarkdownOptions()))
    assertEquals(done.text, ChipParser.parse(done.text).text)
  }

  @Test fun noSurvivingParentMeansNoLeadingListSeparator() {
    val raw = " $x\n - $z\n  $z\n 2. ```py\n    pass\n    ```\nFine."
    val done = ChipParser.parse(raw)
    assertEquals(listOf(ax, az), done.chips)
    assertEquals(" 2. ```py\n    pass\n    ```\nFine.", done.text)
    assertEquals(done.text, ChipParser.stableText(done.text, final = true))
  }
}

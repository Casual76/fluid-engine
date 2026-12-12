package dev.antigravity.fluidengine.aiui

import dev.antigravity.fluidengine.ai.orchestrator.ChipParser
import dev.antigravity.fluidengine.aiui.markdown.fluidAssistantMarkdownOptions
import dev.antigravity.fluidengine.aiui.overlay.FluidSpeaker
import dev.antigravity.fluidengine.aiui.overlay.FluidSentences
import dev.antigravity.fluidengine.aiui.overlay.assistantSentences
import dev.antigravity.fluidengine.aiui.overlay.speakResponse
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownOptions
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownParser
import org.junit.Assert.*
import org.junit.Test

class R38P6SpeechTest {
  @Test fun streamAndStoredAnswerWithoutAudio() {
    for (types in listOf(setOf("radar"), emptySet(), ChipParser.KnownTypes)) for (n in listOf(0, 2)) {
      val options = fluidAssistantMarkdownOptions(types, n)
      val partial = "Uno [[radar:X]]. Due [[apri:Y]]."
      val raw = "$partial [[segue:Ancora]]"
      val result = ChipParser.parse(raw, types = types, followUps = n)
      assertEquals(result.text, FluidMarkdownParser.plainText(raw, options = options).trimEnd())
      assertEquals(if (n > 0) 1 else 0, result.followUps.size)
      val first = assistantSentences(partial, 0, false, options)
      val next = assistantSentences(raw, first.nextOffset, false, options)
      val end = assistantSentences(result.text, next.nextOffset, true, options)
      val spoken = first.sentences + next.sentences + end.sentences
      assertEquals(result.text, spoken.joinToString(" "))
      assertEquals("radar" !in types, spoken.first().contains("[[radar:X]]"))
      assertEquals("apri" !in types, spoken[1].contains("[[apri:Y]]"))
    }
  }

  @Test fun multipleSegmentsNeverMoveTheCursorAcrossWords() {
    val radar = setOf("radar")
    val inputs = listOf(
      Triple(radar, 2, "Uno [[radar:X]]\nDue [[radar:Y]]\nTre. Quattro"),
      Triple(radar, 2, "Uno [[radar:X]]\r\nDue [[radar:Y]]\r\nTre [[radar:Z]]\r\nFine. Quattro"),
      Triple(radar, 0, "Inizio. Uno [[RADAR:Torino. Centro?! Qui!]]. Due. Fine"),
      Triple(radar, 2, "Uno [[radar:Torino. Centro]]. Due. [[segue:Vuoi altro?]]"),
      Triple(emptySet(), 2, "Prima. Seconda. [[segue:Vuoi altro?]]"),
      Triple(ChipParser.KnownTypes, 0, "Apri [[url:https://esempio.it/file?x=1. Fine]]. Due."),
      Triple(radar, 0, "Prima. [[radar:testo ancora aperto. Fine?"),
      Triple(radar, 0, "Prima. [[radar:ancora?]"),
      Triple(radar, 0, "Primo.\n- [[radar:X]]\nSecondo. Terzo"),
      Triple(radar, 0, "Prima. [[radar:incompleto.\nRiga successiva. Fine"),
    )
    for ((types, count, raw) in inputs) {
      val opt = fluidAssistantMarkdownOptions(types, count)
      val saved = ChipParser.parse(raw, followUps = count, types = types).text
      val once = assistantSentences(saved, 0, true, opt)
      for (step in listOf(1, 2, 5, 11, raw.length)) {
        var offset = 0
        val sent = mutableListOf<String>()
        fun emit(input: String, final: Boolean) {
          val next = assistantSentences(input, offset, final, opt)
          sent += next.sentences
          assertEquals("Prefisso $input", once.sentences.take(sent.size), sent)
          offset = next.nextOffset
        }
        for (n in step until raw.length step step) emit(raw.take(n), false)
        emit(raw, false)
        emit(saved, true)
        assertEquals("passo $step, $raw", once.sentences, sent)
        assertEquals(once.nextOffset, offset)
        assertTrue(assistantSentences(saved, offset, true, opt).sentences.isEmpty())
      }
    }
  }

  @Test fun endOfLineMarkersUseTheStoredWhitespace() {
    val opts = fluidAssistantMarkdownOptions(setOf("radar"), 2)
    for (breakText in listOf("\n", "\r\n")) {
      val raw = listOf("Uno [[radar:X]]", "Due [[radar:Y]]", "Tre. Quattro").joinToString(breakText)
      val saved = ChipParser.parse(raw, types = opts.chipTypes).text
      assertEquals(saved, ChipParser.stableText(raw, opts.chipTypes))
      assertEquals(saved, ChipParser.stableText(saved, opts.chipTypes, final = true))
      val spoken = assistantSentences(raw, 0, false, opts)
      assertEquals(listOf("Uno Due Tre."), spoken.sentences)
      assertEquals("Uno Due Tre.".length, spoken.nextOffset)
    }
  }

  @Test fun holdOnlyThePossibleMarker() {
    val opt = fluidAssistantMarkdownOptions(setOf("radar"), 2)
    for (tail in listOf("[[radar:Torino. Centro?", "[[SEGUE:Vuoi altro?", "[[radar:X! ]")) {
      val first = assistantSentences("Prima. Seconda! $tail", 0, false, opt)
      assertEquals(listOf("Prima.", "Seconda!"), first.sentences)
      assertEquals("Prima. Seconda!".length, first.nextOffset)
      val last = assistantSentences("Prima. Seconda! $tail", first.nextOffset, true, opt)
      assertEquals(tail, last.sentences.joinToString(" "))
    }
    for (literal in listOf("[[extra:Torino.", "[[radar:" + "a".repeat(201) + ".", "[[radar:a[b.")) {
      assertEquals(listOf(literal), assistantSentences(literal, 0, false, opt).sentences)
    }
  }

  private val intro = "Ecco le previsioni di oggi."

  @Test fun pendingNumberAndChipNeverEnterSpeech() {
    val first = "$intro\n1. [[radar:Tor"
    val raw = first + "ino]]\nDue. Tre"
    val options = fluidAssistantMarkdownOptions(setOf("radar"), 2)
    val saved = ChipParser.parse(raw, types = setOf("radar"), followUps = 2).text
    val a = assistantSentences(first, 0, false, options)
    assertEquals(listOf(intro), a.sentences)
    assertEquals(intro.length, a.nextOffset)
    val b = assistantSentences(raw, a.nextOffset, false, options)
    assertEquals(listOf("Due."), b.sentences)
    assertEquals(listOf("Tre"), assistantSentences(saved, b.nextOffset, true, options).sentences)
    assertEquals(listOf("Due.", "Tre"), assistantSentences(saved, a.nextOffset, true, options).sentences)
  }

  @Test fun everyStructuralCutMatchesOneReading() {
    val radar = setOf("radar")
    val known = ChipParser.KnownTypes
    val cases = listOf(
      Triple(radar, 2, "$intro\n1. [[radar:Torino]]\nDue. Tre"),
      Triple(radar, 2, "$intro\n1. [[radar:Torino. Centro?]] Due. Tre"),
      Triple(known, 0, "$intro\n1. [[url:https://esempio.it/file?x=3.14]]\nDue. Tre"),
      Triple(known, 0, "$intro\n123. [[apri:Roma]]\nSì. Tre"),
      Triple(emptySet(), 2, "$intro\n1. [[segue:Vuoi altro?]]"),
      Triple(emptySet(), 2, "$intro\n> > 12.  [[segue:Vuoi altro?]]\nDue. Tre"),
      Triple(known, 0, "$intro\n\t> 1.\t[[apri:Roma]]\nDue. Tre"),
      Triple(radar, 0, "1. [[radar:Torino]]\nDue. Tre"),
      Triple(radar, 0, "$intro\n1. Nord\n2. [[radar:X]]\n3. Sud. Fine"),
      Triple(radar, 0, "$intro\n- [[radar:X]]\nDue. Tre"),
      Triple(radar, 0, "$intro\n1. [[radar:Torino. Centro?"),
      Triple(radar, 0, "$intro\n1234. [[radar:Torino."),
      Triple(emptySet(), 0, "$intro\n1. Due. Tre"),
      Triple(emptySet(), 0, "$intro\n> 1. Due. Tre"),
      Triple(emptySet(), 0, "$intro\n12. Due. Tre"),
      Triple(emptySet(), 0, "$intro\n1.25 litri. Fine"),
      Triple(emptySet(), 0, "$intro\n2026."),
      Triple(emptySet(), 0, "$intro\n1.\nDue. Tre"),
      Triple(emptySet(), 0, "Testo normale. Vale 42. Fine"),
      Triple(radar, 0, "$intro\n1. [[radar:" + "x".repeat(199) + ".]]\nDue. Tre"),
    )
    for ((types, count, input) in cases) for (newline in listOf("\n", "\r\n")) {
      val raw = input.replace("\n", newline)
      val opt = fluidAssistantMarkdownOptions(types, count)
      val saved = ChipParser.parse(raw, types = types, followUps = count).text
      val target = FluidMarkdownParser.plainText(saved, options = opt)
      val expected = FluidSentences.next(target, 0, true)
      fun checkRoute(parts: List<String>) {
        var offset = 0
        val sent = mutableListOf<String>()
        fun emit(part: String, final: Boolean) {
          val next = assistantSentences(part, offset, final, opt)
          sent += next.sentences
          assertEquals("part=$part saved=$saved", expected.sentences.take(sent.size), sent)
          assertTrue("part=$part offset=$offset next=${next.nextOffset} target=$target", next.nextOffset in offset..target.length)
          if (part.startsWith(intro)) assertEquals(intro, sent.firstOrNull())
          offset = next.nextOffset
        }
        parts.forEach { emit(it, false) }
        emit(saved, true)
        assertEquals(expected.sentences, sent)
        assertEquals(expected.nextOffset, offset)
        emit(saved, true)
        assertEquals(expected.sentences, sent)
        assertEquals(expected.nextOffset, offset)
      }
      for (end in 0..raw.length) {
        val partial = raw.take(end)
        checkRoute(listOf(partial))
        checkRoute(listOf(partial, raw))
        checkRoute(listOf(partial, partial, raw, raw))
      }
      checkRoute((1..raw.length).map(raw::take))
    }
  }

  @Test fun structuralTailIsLiteralOnlyWhenResolved() {
    val opts = fluidAssistantMarkdownOptions(setOf("radar"), 2)
    for (tail in listOf("1.", "1. ", "\t> 123. ", "1. [", "1. [[radar:Torino.", "> > 2. [[segue:Ancora?]")) {
      val raw = "$intro\n$tail"
      val partial = assistantSentences(raw, 0, false, opts)
      assertEquals(tail, listOf(intro), partial.sentences)
      assertEquals(tail, intro.length, partial.nextOffset)
    }
    assertEquals(listOf(intro), assistantSentences("$intro\n1. ", 0, false, FluidMarkdownOptions()).sentences)
    assertEquals(listOf("1."), assistantSentences("1.", 0, true, opts).sentences)
    assertEquals(listOf("Vale 12."), assistantSentences("Vale 12.", 0, false, opts).sentences)
    assertEquals(listOf("12345."), assistantSentences("12345.", 0, false, opts).sentences)
    assertEquals(listOf("Due."), assistantSentences("1. Due. Tre", 0, false, opts).sentences)
  }

  @Test fun thirdPartyReceivesOriginalPayload() {
    val calls = mutableListOf<Pair<String, Boolean>>()
    val reader = object : FluidSpeaker {
      override fun speakNewSentences(fullText: String, final: Boolean) { calls += fullText to final }
      override fun release() = Unit
      override fun restart() = Unit
      override fun stop() = Unit
    }
    val raw = "Uno [[radar:X]]. Due."
    val options = fluidAssistantMarkdownOptions(setOf("radar"))
    reader.speakResponse(raw, false, options)
    reader.speakResponse("Uno . Due.", true, options)
    assertEquals(listOf(raw to false, "Uno . Due." to true), calls)
  }
}

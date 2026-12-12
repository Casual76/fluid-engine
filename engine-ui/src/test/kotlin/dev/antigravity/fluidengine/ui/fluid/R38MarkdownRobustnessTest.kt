package dev.antigravity.fluidengine.ui.fluid

import kotlin.system.measureTimeMillis
import org.junit.Assert.*
import org.junit.Test

class R38MarkdownRobustnessTest {
  private val options = FluidMarkdownOptions(hideChipMarkers = true)

  @Test fun lines() {
    for (mark in "-*_") assertEquals(FluidMdBlock.Rule, FluidMarkdownParser.parse("$mark ".repeat(100_000)).single())
  }

  @Test fun longHeadings() {
    val title = "Titolo" + " ".repeat(60_000) + "fine"
    val elapsed = measureTimeMillis { assertEquals(title, FluidMarkdownParser.plainText("### $title ##")) }
    assertTrue("Titolo in $elapsed ms", elapsed < 1000)
    assertEquals("a#b", FluidMarkdownParser.plainText("## a#b"))
  }

  @Test fun thousandsOfQuotes() {
    val q = "> ".repeat(5000)
    assertEquals("> letterale", FluidMarkdownParser.plainText("${q}```\n${q}> letterale\n${q}```", true))
    val source = "${q}testo [[apri:x]]\n${q}```\n${q}[[apri:y]]\n${q}```\n> fine"
    assertEquals("testo \n[[apri:y]]\nfine", FluidMarkdownParser.plainText(source, true, options = options))
  }

  @Test fun tabsAreColumnsButNotFourCharacters() {
    val source = "\t- primo\n\t\t1. figlio\n\t- secondo"
    assertEquals("- primo\n1. figlio\n- secondo", FluidMarkdownParser.plainText(source, bullets = true))
  }

  @Test fun lightweightAndInactiveLinks() {
    val light = options.copy(lightweight = true, links = false, softBreak = "\n")
    val raw = "# Titolo\n2*3*4 snake_case a*b\n| A | B |\n|--|--|"
    assertEquals(raw, FluidMarkdownParser.plainText(raw, options = light))
    val disabled = FluidMarkdownParser.inlines("![alt](image) [**x**](url) https://a.it", light)
    assertEquals("alt x https://a.it", FluidMarkdownParser.plain(disabled))
    assertTrue(disabled.none { it is FluidMdInline.Link })
    assertTrue(FluidMarkdownParser.inlines("[x](a(b)c)").single() is FluidMdInline.Link)
  }

  @Test fun unmatchedBrackets() {
    fun checkRun(count: Int) {
      val text = "[[apri:abc ".repeat(count) + "[vero](https://esempio.it)"
      val result = FluidMarkdownParser.inlines(text, options)
      assertEquals("https://esempio.it", (result.last() as FluidMdInline.Link).url)
      assertEquals("[[apri:abc ".repeat(count) + "vero", FluidMarkdownParser.plain(result))
    }
    checkRun(300)
    // Se il prefisso è già quadratico evita di impegnare un worker per minuti sul caso intero.
    assertTrue(measureTimeMillis { checkRun(8000) } < 500)
    val best = (1..3).minOf { measureTimeMillis { checkRun(200_000) } }
    assertTrue("200 mila aperture in $best ms", best < 2000)
  }
}

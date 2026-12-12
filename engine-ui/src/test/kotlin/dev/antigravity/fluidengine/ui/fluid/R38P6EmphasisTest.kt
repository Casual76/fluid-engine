package dev.antigravity.fluidengine.ui.fluid

import kotlin.system.measureNanoTime
import org.junit.Assert.*
import org.junit.Test

class R38P6EmphasisTest {
  @Test fun linkWithTickDoesNotHideTheNextEmphasis() {
    val light = FluidMarkdownOptions(lightweight = true)
    for (mark in listOf("**", "__", "*", "_")) for (link in listOf("[`](url)", "[testo](url/`)")) {
      val source = "x ${mark}a $link ${mark}ok$mark e $link"
      val result = FluidMarkdownParser.inlines(source, light)
      val content = listOf(FluidMdInline.Text("ok"))
      val expected = if (mark.length == 2) FluidMdInline.Bold(content) else FluidMdInline.Italic(content)
      assertTrue("$source → $result", expected in result)
      assertEquals(2, result.filterIsInstance<FluidMdInline.Link>().size)
    }
  }

  @Test fun manyOpenersAndLinks() {
    // Invalidare tutte le ricerche a ogni link farebbe rileggere il suffisso per ogni singola apertura.
    val light = FluidMarkdownOptions(lightweight = true)
    for (n in listOf(1000, 4000, 16000, 64000)) {
      val source = "x" + " **a [`](u)".repeat(n)
      val elapsed = measureNanoTime {
        val result = FluidMarkdownParser.inlines(source, light)
        assertEquals(n, result.count { it is FluidMdInline.Link })
        assertTrue(result.none { it is FluidMdInline.Bold })
      }
      println("Aperture e link $n: ${elapsed / 1_000_000} ms")
      assertTrue(elapsed < 3_000_000_000L)
    }
  }

  @Test fun longRunsInsideWords() {
    val light = FluidMarkdownOptions(lightweight = true)
    for (delimiter in listOf("*", "_")) {
      for (n in listOf(4000, 8000, 16000, 32000, 800000)) {
        val raw = "x" + delimiter.repeat(n) + "y"
        val elapsed = measureNanoTime { assertEquals(raw, FluidMarkdownParser.plainText(raw, options = light)) }
        println("Serie $delimiter $n: ${elapsed / 1_000_000} ms")
        assertTrue("Serie $delimiter $n", elapsed < if (n <= 32000) 250_000_000L else 2_000_000_000L)
      }
    }
  }

  @Test fun unclosedOpeners() {
    val light = FluidMarkdownOptions(lightweight = true, softBreak = "\n")
    for (unit in listOf("a**b", " **a", " *ab", " __a", " _ab")) {
      fun time(n: Int): Long {
        val source = unit.repeat(n).trimStart()
        val ms = measureNanoTime { assertEquals(source, FluidMarkdownParser.plainText(source, options = light)) }
        return ms / 1_000_000
      }
      repeat(2) { time(200) }
      val samples = listOf(1000, 2000, 4000, 8000).map { n -> (1..3).minOf { time(n) } }
      println("Enfasi $unit 4/8/16/32 kB $samples ms")
      assertTrue("Aperture $unit: $samples", samples.last() < 150)
      assertTrue("200 mila aperture $unit", time(200_000) < 2000)
    }
  }
}

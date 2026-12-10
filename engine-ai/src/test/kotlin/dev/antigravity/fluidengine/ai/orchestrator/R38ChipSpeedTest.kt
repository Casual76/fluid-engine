package dev.antigravity.fluidengine.ai.orchestrator

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · `ChipParser` non rallenta con un testo lungo o fatto apposta: 60.000 caratteri sotto i 200 ms (il tetto e' largo, una
 * lettura sana ne impiega pochi). Le espressioni regolari che erano quadratiche (`[^\]]+` fino a una chiusura che non c'e',
 * `[ \t]+\n` dentro una fila di spazi) e le scansioni dei recinti e degli apici devono restare lineari. Si guarda il
 * migliore di tre giri, dopo uno di riscaldamento, per non dipendere da un PC carico.
 */
class R38ChipSpeedTest {

  private fun bestMillis(text: String): Long {
    ChipParser.parse(text, followUps = 3)
    var best = Long.MAX_VALUE
    repeat(3) {
      val t0 = System.nanoTime()
      ChipParser.parse(text, followUps = 3)
      best = minOf(best, (System.nanoTime() - t0) / 1_000_000)
    }
    return best
  }

  private fun assertFast(name: String, text: String) {
    assertTrue("$name: ${text.length} caratteri, servono meno di 200 ms", text.length >= 55_000)
    val ms = bestMillis(text)
    assertTrue("$name: ${ms} ms su ${text.length} caratteri, il tetto e' 200", ms < 200)
  }

  @Test
  fun `tanti marcatori`() {
    assertFast("marcatori in fila", "x [[apri:a]] ".repeat(5000))
    assertFast("seguiti in fondo", "Testo\n\n" + "[[segue:Suggerimento]]\n".repeat(2700))
    assertFast("seguiti sulla stessa riga", "Testo\n\n" + "[[segue:S]] ".repeat(5000))
  }

  @Test
  fun `parentesi aperte che non si chiudono mai`() {
    assertFast("parentesi doppie", "[[ ".repeat(20000))
    assertFast("marcatore senza chiusura", "[[segue:abc ".repeat(5000))
    assertFast("marcatore lunghissimo", "[[segue:" + "a".repeat(60000))
    assertFast("quadre annidate", "[[apri:".repeat(8000))
  }

  @Test
  fun `spazi e righe vuote`() {
    assertFast("spazi non seguiti da un a capo", "a" + " ".repeat(60000) + "b")
    assertFast("spazi e tab alternati", "a" + " \t".repeat(30000) + "b")
    assertFast("righe vuote", "a\n\n\n".repeat(20000))
    assertFast("paragrafi", "a\n\n".repeat(20000))
  }

  @Test
  fun `apici e recinti`() {
    assertFast("apici singoli", "` a ".repeat(15000))
    assertFast("spezzoni", "`a` ".repeat(15000) + "\n\n[[segue:x]]")
    assertFast("recinti aperti e chiusi", "```\n".repeat(15000))
    assertFast("recinti non chiusi", "```x\ncodice\n".repeat(5000))
    assertFast("serie di apici crescenti", (1..300).joinToString(" x ") { "`".repeat(it) } + " ".repeat(10000) + "y".repeat(10000))
  }

  @Test
  fun `citazioni, elenchi e tabelle`() {
    assertFast("citazioni", "> a ` b\n".repeat(8000))
    assertFast("elenchi", "- a ` b\n".repeat(8000))
    assertFast("elenco con recinto", "1. ```\n   x\n   ```\n".repeat(3000))
    assertFast("tabella", "| a | b |\n|---|---|\n" + "| `x | y` |\n".repeat(4700))
  }
}

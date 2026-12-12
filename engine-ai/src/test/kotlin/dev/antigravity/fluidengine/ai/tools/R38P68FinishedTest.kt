package dev.antigravity.fluidengine.ai.tools

import org.junit.Assert.*
import org.junit.Test

class R38P68FinishedTest {
  @Test fun allPhrases() {
    assertEquals("Ho letto la pagina", AiStatusPhrases.finished("Reading the page", "it"))
    assertEquals("Checked grades", AiStatusPhrases.finished("Controllo i voti…", "en"))
    assertEquals("Used Meteo", AiStatusPhrases.finished("Uso Meteo", "en"))
    assertEquals("Titolo libero", AiStatusPhrases.finished("Titolo libero", "en"))
    for (language in listOf("it", "en")) {
      val lines = AiStatusPhrases.toolLines(language) + (0 until AiStatusPhrases.ThinkingCount).map { AiStatusPhrases.thinking(it, language) }
      for (line in lines) {
        val done = AiStatusPhrases.finished(line, language)
        assertNotEquals(line, done)
        assertFalse(done.endsWith("…") || done.endsWith("..."))
      }
    }
  }
}

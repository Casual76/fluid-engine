package dev.antigravity.fluidengine.ai.tools

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.util.Locale

/**
 * F8.86 · Le righe di stato di Aria ([AiStatusPhrases]) seguono la regola dell'engine (F8.53): l'italiano solo per
 * l'italiano, l'inglese per ogni altra lingua, e di serie la lingua del processo. Prima il tedesco o il francese
 * cadevano sull'italiano.
 */
class F8p86StatusLanguageTest {
  private val before = Locale.getDefault()

  @After fun restore() = Locale.setDefault(before)

  @Test fun `tedesco e francese escono in inglese`() {
    listOf("de", "de-DE", "fr", "es-ES", "").forEach { tag ->
      assertEquals(tag, "Reading the weather", AiStatusPhrases.tool("meteo_previsioni", tag).line)
      assertEquals(tag, AiStatusPhrases.thinking(5, "en"), AiStatusPhrases.thinking(5, tag))
      assertEquals(tag, AiStatusPhrases.toolLines("en"), AiStatusPhrases.toolLines(tag))
      assertEquals(tag, "Using Fluid Weather", AiStatusPhrases.tool("cosa_strana", tag, hasApp = true, appName = "Fluid Weather").line)
    }
  }

  @Test fun `l'italiano resta italiano e l'inglese inglese`() {
    listOf("it", "it-IT", "it-CH", "IT").forEach { tag ->
      assertEquals(tag, "Leggo il meteo", AiStatusPhrases.tool("meteo_previsioni", tag).line)
      assertEquals(tag, AiStatusPhrases.thinking(5, "it"), AiStatusPhrases.thinking(5, tag))
    }
    listOf("en", "en-GB").forEach { tag -> assertEquals(tag, "Reading the weather", AiStatusPhrases.tool("meteo_previsioni", tag).line) }
    assertNotEquals(AiStatusPhrases.thinking(5, "it"), AiStatusPhrases.thinking(5, "en"))
  }

  @Test fun `di serie la lingua del processo`() {
    Locale.setDefault(Locale.GERMANY)
    assertEquals("Reading the weather", AiStatusPhrases.tool("meteo_previsioni").line)
    assertEquals(AiStatusPhrases.thinking(2, "en"), AiStatusPhrases.thinking(2))
    Locale.setDefault(Locale.ITALY)
    assertEquals("Leggo il meteo", AiStatusPhrases.tool("meteo_previsioni").line)
    assertEquals(AiStatusPhrases.thinking(2, "it"), AiStatusPhrases.thinking(2))
  }
}

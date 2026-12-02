package dev.antigravity.fluidengine.viewer.data

import dev.antigravity.fluidengine.foundation.FluidLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * F8.53 · Le parole della famiglia «data» seguono la lingua quando l'app non ne dà di sue: la riga all'avvio di F8.49
 * (`FluidDataSettings(strings = FluidDataStrings.english())`) non serve più, e resta valida.
 */
class F8p53DataLanguageTest {

  @Test fun `senza parole dell'app la famiglia usa quelle della lingua`() {
    assertEquals(FluidDataStrings.english(), FluidDataSettings().forLanguage(FluidLanguage.English).strings)
    assertEquals(FluidDataStrings(), FluidDataSettings().forLanguage(FluidLanguage.Italian).strings)
    assertEquals(FluidDataStrings.english(), FluidDataFamily().settings.forLanguage(FluidLanguage.English).strings)
  }

  @Test fun `le parole dell'app vincono, anche quelle italiane di serie`() {
    val italian = FluidDataSettings(strings = FluidDataStrings())
    assertSame(italian, italian.forLanguage(FluidLanguage.English))
    val english = FluidDataSettings(strings = FluidDataStrings.english())
    assertSame(english, english.forLanguage(FluidLanguage.Italian))
  }

  @Test fun `of da le due lingue`() {
    assertEquals(FluidDataStrings(), FluidDataStrings.of(FluidLanguage.Italian))
    assertEquals(FluidDataStrings.english(), FluidDataStrings.of(FluidLanguage.English))
  }
}

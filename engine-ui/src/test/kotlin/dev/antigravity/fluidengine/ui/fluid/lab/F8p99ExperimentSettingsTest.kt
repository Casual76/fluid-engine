package dev.antigravity.fluidengine.ui.fluid.lab

import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.lab.FluidExperiment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.99 (FY-30) · Una funzione sperimentale con una pagina sua: chi la dichiara e chi no, il nome del collegamento nelle
 * due lingue (quello della funzione, o quello di serie del Laboratorio col nome della funzione), e la funzione di prima
 * che resta senza collegamento.
 */
class F8p99ExperimentSettingsTest {
  private val italian = FluidLabLabels.of(FluidLanguage.Italian)
  private val english = FluidLabLabels.of(FluidLanguage.English)

  @Test
  fun `una funzione di prima non ha impostazioni`() {
    val old = FluidExperiment("testi", "Synced lyrics", "The lyrics follow the song.")
    assertFalse(old.hasSettings)
    assertNull(old.settingsLabel(FluidLanguage.Italian))
    assertNull(fluidExperimentSettingsLabel(old, italian, FluidLanguage.Italian))
  }

  @Test
  fun `il nome di serie del Laboratorio, nelle due lingue`() {
    val soloist = FluidExperiment(
      key = "soloist",
      title = "Soloist",
      summary = "Spotify's player.",
      hasSettings = true,
    )
    assertTrue(soloist.hasSettings)
    assertNull("la funzione non dà un nome suo", soloist.settingsLabel(FluidLanguage.Italian))
    assertEquals("Impostazioni di Soloist", fluidExperimentSettingsLabel(soloist, italian, FluidLanguage.Italian))
    assertEquals("Soloist settings", fluidExperimentSettingsLabel(soloist, english, FluidLanguage.English))
  }

  @Test
  fun `il nome della funzione vince, e darlo basta per avere il collegamento`() {
    val soloist = FluidExperiment(
      key = "soloist",
      title = "Soloist",
      summary = "Spotify's player.",
      settingsLabel = "Soloist account and quality",
      settingsLabelItalian = "Account e qualità di Soloist",
    )
    assertTrue(soloist.hasSettings)
    assertEquals("Account e qualità di Soloist", fluidExperimentSettingsLabel(soloist, italian, FluidLanguage.Italian))
    assertEquals("Soloist account and quality", fluidExperimentSettingsLabel(soloist, english, FluidLanguage.English))
    val noItalian = FluidExperiment("x", "X", "x", settingsLabel = "X options")
    assertEquals("senza italiano, quello di serie della funzione", "X options", noItalian.settingsLabel(FluidLanguage.Italian))
  }

  @Test
  fun `con le risorse il collegamento c'e' di serie`() {
    val withRes = FluidExperiment(key = "soloist", titleRes = 1, summaryRes = 2, settingsLabelRes = 3)
    assertTrue(withRes.hasSettings)
    val withoutRes = FluidExperiment(key = "soloist", titleRes = 1, summaryRes = 2)
    assertFalse(withoutRes.hasSettings)
    val defaultName = FluidExperiment(key = "soloist", titleRes = 1, summaryRes = 2, hasSettings = true)
    assertTrue(defaultName.hasSettings)
    assertEquals(0, defaultName.settingsLabelRes)
  }
}

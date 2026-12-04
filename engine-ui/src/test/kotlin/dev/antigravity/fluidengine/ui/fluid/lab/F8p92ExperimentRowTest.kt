package dev.antigravity.fluidengine.ui.fluid.lab

import dev.antigravity.fluidengine.foundation.EngineConfig
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.lab.FluidExperiment
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentApplies
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentRequirement
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabStore
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.92 · Le parti pure della riga di una funzione sperimentale: la conferma solo per accendere e solo se la funzione la
 * chiede, e la riga sotto il nome (riassunto, avviso, spenta da remoto, non disponibile col requisito, «Al prossimo
 * avvio») nelle due lingue. La prova dichiara la lingua di ogni frase che legge.
 */
class F8p92ExperimentRowTest {
  private val today = LocalDate.of(2026, 12, 3)
  private val italian = FluidLabLabels.of(FluidLanguage.Italian)
  private val english = FluidLabLabels.of(FluidLanguage.English)

  private fun soloist(abis: List<String> = listOf("arm64-v8a")) = FluidExperiment(
    key = "soloist",
    title = "Soloist",
    summary = "Spotify's official player inside Fluidify.",
    summaryItalian = "Il player ufficiale di Spotify dentro Fluidify.",
    warning = "May not work on every phone.",
    warningItalian = "Può non funzionare su ogni telefono.",
    requirements = listOf(FluidExperimentRequirement.arm64 { abis }),
    confirmBeforeEnabling = true,
  )

  @Test
  fun `la conferma solo per accendere e solo se la funzione la chiede`() {
    val s = soloist()
    assertTrue(fluidExperimentNeedsConfirmation(s, enabling = true))
    assertFalse("spegnere non chiede mai", fluidExperimentNeedsConfirmation(s, enabling = false))
    assertFalse(fluidExperimentNeedsConfirmation(FluidExperiment("x", "X", "x"), enabling = true))
  }

  @Test
  fun `la riga dice riassunto e avviso nella lingua dell'app`() {
    val s = soloist()
    val lab = FluidLab(listOf(s), FluidLabStore.inMemory(), today)
    assertEquals(
      "Il player ufficiale di Spotify dentro Fluidify.\nPuò non funzionare su ogni telefono.",
      fluidExperimentSubtitle(s, lab.state.value, italian, FluidLanguage.Italian),
    )
    assertEquals(
      "Spotify's official player inside Fluidify.\nMay not work on every phone.",
      fluidExperimentSubtitle(s, lab.state.value, english, FluidLanguage.English),
    )
  }

  @Test
  fun `spenta da remoto e non disponibile lo dicono, senza l'avviso`() {
    val s = soloist()
    val lab = FluidLab(listOf(s), FluidLabStore.inMemory(), today)
    lab.applyRemote(EngineConfig(flags = mapOf("experiment.soloist.off" to true)))
    assertEquals(
      "Il player ufficiale di Spotify dentro Fluidify.\nSpenta per ora dallo sviluppatore",
      fluidExperimentSubtitle(s, lab.state.value, italian, FluidLanguage.Italian),
    )
    val x86 = soloist(abis = listOf("x86_64"))
    val other = FluidLab(listOf(x86), FluidLabStore.inMemory(), today)
    assertEquals(
      "Il player ufficiale di Spotify dentro Fluidify.\nNon disponibile su questo telefono · Solo sui telefoni ARM a 64 bit",
      fluidExperimentSubtitle(x86, other.state.value, italian, FluidLanguage.Italian),
    )
    assertEquals(
      "Spotify's official player inside Fluidify.\nNot available on this phone · Only on 64-bit ARM phones",
      fluidExperimentSubtitle(x86, other.state.value, english, FluidLanguage.English),
    )
  }

  @Test
  fun `una funzione di prima resta come la scriveva il Laboratorio`() {
    val engine = FluidExperiment("motore-db", "Motore nuovo", "Il database nuovo.", applies = FluidExperimentApplies.NextLaunch)
    val lab = FluidLab(listOf(engine), FluidLabStore.inMemory(), today)
    assertEquals("Il database nuovo.", fluidExperimentSubtitle(engine, lab.state.value, italian, FluidLanguage.Italian))
    lab.setEnabled(engine, true)
    assertEquals("Il database nuovo.\nAl prossimo avvio", fluidExperimentSubtitle(engine, lab.state.value, italian, FluidLanguage.Italian))
  }

  @Test
  fun `le parole nuove nelle due lingue`() {
    assertEquals("Funzioni sperimentali", italian.sectionTitle)
    assertEquals("Experimental features", english.sectionTitle)
    assertEquals("Sperimentale", italian.experimentalBadge)
    assertEquals("Experimental", english.experimentalBadge)
    assertEquals("Accendere «Soloist»?", italian.confirmTitle("Soloist"))
    assertEquals("Turn on “Soloist”?", english.confirmTitle("Soloist"))
    assertEquals("Accendi", italian.confirmTurnOn)
    assertEquals("Turn on", english.confirmTurnOn)
  }
}

package dev.antigravity.fluidengine.aiui

import dev.antigravity.fluidengine.ai.orchestrator.ChipParser
import dev.antigravity.fluidengine.aiui.markdown.FluidAssistantMarkdownOptions
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * R39 · P-86 punto 2 (`N-E2`). Il testo che si salva (`ChipParser`, `engine-ai`) e quello che si mostra mentre arriva
 * (`FluidMarkdownParser`, `engine-ui`) tolgono i marcatori con la stessa regola sugli spazi: uno solo a meta' frase, nessuno
 * davanti alla punteggiatura. Se divergono, il parlato e la bolla non dicono piu' la stessa cosa (vedi `R38P6SpeechTest`).
 */
class R39NE2DisplayParityTest {
  private val texts = listOf(
    "Un paragrafo con [[segue:Perché?]] a metà frase",
    "Apri [[apri:Meteo]] subito il meteo.",
    "Prima [[conversazione:Radar]] e dopo",
    "a [[apri:X]] [[apri:Y]] b",
    "Vedi [[segue:[[apri:X]]]] ora",
    "a  [[apri:X]]   b",
    "Guarda il meteo [[apri:Meteo]].",
    "Ciao [[apri:Meteo]], vedi.",
    "(vedi [[apri:Meteo]] sotto [[apri:Radar]])",
    "Davvero [[apri:Meteo]]? Sì [[apri:Radar]]!",
    "Disse «ciao [[apri:Meteo]]».",
    "ciao[[apri:Meteo]]mondo",
    "ciao[[apri:Meteo]] mondo",
    "Due  spazi e [[apri:Meteo]] poi uno",
    "Fine [[apri:Meteo]]",
  )

  @Test
  fun `il testo salvato e quello mostrato tolgono gli spazi allo stesso modo`() {
    for (raw in texts) {
      val saved = ChipParser.parse(raw, followUps = 3).text
      val shown = FluidMarkdownParser.plainText(raw, options = FluidAssistantMarkdownOptions).trimEnd()
      assertEquals(raw, saved, shown)
    }
  }

  @Test
  fun `a meta' frase non resta un doppio spazio che il marcatore ha lasciato`() {
    for (raw in texts.filter { "  " !in it }) {
      assertFalse(raw, ChipParser.parse(raw, followUps = 3).text.contains("  "))
      assertFalse(raw, FluidMarkdownParser.plainText(raw, options = FluidAssistantMarkdownOptions).contains("  "))
    }
  }
}

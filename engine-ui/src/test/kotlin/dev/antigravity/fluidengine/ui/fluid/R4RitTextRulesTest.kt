package dev.antigravity.fluidengine.ui.fluid

import dev.antigravity.fluidengine.foundation.FluidUnitFormat
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** R4, i minori di Muse su W3: l'incolla nel campo con unita' (22) e gli indirizzi riconosciuti nei messaggi (29). */
class R4RitTextRulesTest {
  private val italian = FluidUnitFormat.separators(Locale.ITALY)

  private fun edit(previous: String, incoming: String) =
    fluidUnitEdit(previous, incoming, italian, Locale.ITALY, maxFraction = 2, allowNegative = false)

  @Test fun `incollare sopra un numero lungo uguale non viene rifiutato`() {
    // Otto caratteri sopra otto caratteri: la lunghezza non cresce, ma e' un incolla.
    assertEquals("1234,56", edit("12345,67", "1,234.56"))
    // E anche sopra un numero piu' lungo.
    assertEquals("1234,5", edit("1234567,89", "1.234,5"))
  }

  @Test fun `un tasto resta un tasto`() {
    assertEquals("125", edit("12", "125"))
    assertEquals("12,", edit("12", "12."))
    assertEquals("14", edit("123", "14"))
    assertEquals("12", edit("123", "12"))
    // Oltre i decimali dell'unita' il tasto non entra.
    assertEquals("12,34", edit("12,34", "12,345"))
  }

  private fun addresses(text: String) = detectTextRules(text, Locale.ITALY, LocalDate.of(2026, 11, 27), setOf(FluidDetectedTextKind.Address))
    .map { it.text }

  @Test fun `un intervallo di numeri non fa di una frase un indirizzo`() {
    for (text in listOf(
      "Ho un corso di yoga 18-19, ci vediamo dopo.",
      "Mandalo via posta il 10-12.",
      "Il corso di recupero 3-4 salta.",
    )) {
      assertTrue("$text → ${addresses(text)}", addresses(text).isEmpty())
    }
  }

  @Test fun `i civici veri restano indirizzi`() {
    assertEquals(listOf("via mazzini 12/A"), addresses("Abito in via mazzini 12/A."))
    assertEquals(listOf("corso italia 8/2"), addresses("Sto in corso italia 8/2 al primo piano."))
    assertEquals(listOf("via garibaldi 3-bis"), addresses("Passa in via garibaldi 3-bis."))
    assertEquals(listOf("via garibaldi, 10-12"), addresses("Passa in via garibaldi, 10-12."))
    assertEquals(listOf("via Roma 10-12"), addresses("Passa in via Roma 10-12."))
    assertEquals(listOf("viale dei mille 18-19"), addresses("Sta in viale dei mille 18-19."))
  }
}

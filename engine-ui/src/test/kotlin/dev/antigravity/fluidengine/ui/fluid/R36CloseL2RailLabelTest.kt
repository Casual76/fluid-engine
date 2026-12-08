package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.text.style.TextOverflow
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * R36 · PN-02c (Pampa Notes) · Nel rail una parola sola che non ci sta nemmeno alla taglia del 100% non si spezza a meta'
 * («Registrazio / ni» al 200% in un rail da 76 dp): una riga, coi puntini. Le etichette di piu' parole vanno a capo come
 * prima, e il pavimento del 100% di `FluidWordFit` resta.
 *
 * Le larghezze sono finte e proporzionali come in `F8p79WideScreensRulesTest`: mezza taglia per lettera, in pixel.
 */
class R36CloseL2RailLabelTest {

  private val width: (String, Float) -> Float = { word, sizeSp -> word.length * sizeSp * 0.5f }

  /** La riga di un rail da 76 dp a densita' 1: 76 - 2 x 4 dp di margine. */
  private val labelWidth = 68

  /** La decisione con la taglia che `fluidFitWordSize` sceglie per tutte le schede, come fa il rail. */
  private fun linesAt200(label: String, others: List<String> = emptyList()): FluidRailLabelLines {
    val words = (others + label).flatMap(::fluidWordsOf)
    // labelSmall (11 sp) al 200%: 22 di taglia scritta, 11 il pavimento del 100%.
    val size = fluidFitWordSize(words, 22f, 2f, labelWidth, width)
    return fluidRailLabelLines(label, labelWidth) { word -> width(word, size) }
  }

  @Test
  fun `PN-02c una parola sola che ci sta va a capo come sempre`() {
    // «Raccolte» a 22: 88 px su 68; il rail la porta a ~17 sp e ci sta. Nessun troncamento.
    assertEquals(FluidRailLabelLines.Wrapping, linesAt200("Raccolte"))
    assertEquals(FluidRailLabelLines.Wrapping, linesAt200("Note", others = listOf("Cartelle")))
  }

  @Test
  fun `PN-02c una parola sola che non ci sta nemmeno al 100 per cento resta su una riga coi puntini`() {
    // «Registrazioni»: 13 lettere x 11 (il pavimento) x 0,5 = 71,5 px su 68. Prima: «Registrazio / ni».
    val lines = linesAt200("Registrazioni", others = listOf("Note", "Cartelle"))
    assertEquals(FluidRailLabelLines.SingleWordEllipsis, lines)
    assertEquals(1, lines.maxLines)
    assertEquals(false, lines.softWrap)
    assertEquals(TextOverflow.Ellipsis, lines.overflow)
    // Il pavimento resta: la taglia non scende sotto 11 per far stare la parola.
    assertEquals(11f, fluidFitWordSize(listOf("Note", "Cartelle", "Registrazioni"), 22f, 2f, labelWidth, width), 0.0001f)
  }

  @Test
  fun `PN-02c un'etichetta di piu' parole va a capo come prima anche con una parola troppo larga`() {
    assertEquals(FluidRailLabelLines.Wrapping, linesAt200("Registrazioni vocali"))
    assertEquals(FluidRailLabelLines.Wrapping, linesAt200("Posta in arrivo"))
  }

  @Test
  fun `PN-02c la regola di sempre per i valori vuoti`() {
    assertEquals(FluidRailLabelLines.Wrapping, fluidRailLabelLines("", labelWidth) { 1_000f })
    assertEquals(FluidRailLabelLines.Wrapping, fluidRailLabelLines("   ", labelWidth) { 1_000f })
    // Senza larghezza (il primo passaggio di misura) nessuna decisione: si va a capo come prima.
    assertEquals(FluidRailLabelLines.Wrapping, fluidRailLabelLines("Registrazioni", 0) { 1_000f })
    // Spazi intorno a una parola sola: e' sempre una parola sola.
    assertEquals(FluidRailLabelLines.SingleWordEllipsis, fluidRailLabelLines("  Registrazioni ", labelWidth) { 72f })
    // Al pixel: larga quanto la riga ci sta.
    assertEquals(FluidRailLabelLines.Wrapping, fluidRailLabelLines("Registrazioni", labelWidth) { 68f })
  }

  @Test
  fun `PN-02c la regola di sempre al 100 per cento`() {
    // Al 100% la taglia non cambia; una parola che a 11 sp non ci sta prende i puntini invece di spezzarsi.
    val size = fluidFitWordSize(listOf("Registrazioni"), 11f, 1f, 60, width)
    assertEquals(11f, size, 0f)
    assertEquals(FluidRailLabelLines.SingleWordEllipsis, fluidRailLabelLines("Registrazioni", 60) { width(it, size) })
  }
}

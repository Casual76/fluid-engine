package dev.antigravity.fluidengine.ui.fluid

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * R39 · P-86 punto 2 (`N-E2`), il lato del Markdown. Con `hideChipMarkers` un marcatore tolto a meta' frase non lascia un doppio
 * spazio ne' uno spazio davanti alla punteggiatura: la stessa regola di `ChipParser` (`engine-ai`), perche' il testo mostrato e
 * quello salvato restino uguali (la parita' la prova `R39NE2DisplayParityTest` in `engine-ai-ui`). Dentro il codice in linea non si
 * cambia niente (P-60 della R38).
 */
class R39NE2MarkdownSpacesTest {
  private val chips = FluidMarkdownOptions(hideChipMarkers = true)

  private fun inlines(text: String) = FluidMarkdownParser.inlines(text, chips)

  private fun t(text: String) = FluidMdInline.Text(text)

  private fun code(text: String) = FluidMdInline.Code(text)

  @Test
  fun `a meta' frase resta uno spazio solo`() {
    assertEquals(listOf(t("Un paragrafo con a metà frase")), inlines("Un paragrafo con [[segue:Perché?]] a metà frase"))
    assertEquals(listOf(t("Apri subito il meteo.")), inlines("Apri [[apri:Meteo]] subito il meteo."))
    assertEquals(listOf(t("Prima e dopo")), inlines("Prima [[conversazione:Radar]] e dopo"))
  }

  @Test
  fun `due marcatori vicini e un guscio tolto danno comunque uno spazio solo`() {
    assertEquals(listOf(t("a b")), inlines("a [[apri:X]] [[apri:Y]] b"))
    assertEquals(listOf(t("Vedi ora")), inlines("Vedi [[segue:[[apri:X]]]] ora"))
    // Gli spazi scritti dall'autore prima del marcatore restano: se ne va quello che il marcatore si porta dietro.
    assertEquals(listOf(t("a  b")), inlines("a  [[apri:X]]   b"))
  }

  @Test
  fun `prima della punteggiatura non resta lo spazio`() {
    assertEquals(listOf(t("Guarda il meteo.")), inlines("Guarda il meteo [[apri:Meteo]]."))
    assertEquals(listOf(t("Ciao, vedi.")), inlines("Ciao [[apri:Meteo]], vedi."))
    assertEquals(listOf(t("(vedi sotto)")), inlines("(vedi [[apri:Meteo]] sotto [[apri:Radar]])"))
    assertEquals(listOf(t("Disse «ciao».")), inlines("Disse «ciao [[apri:Meteo]]»."))
  }

  @Test
  fun `senza spazi intorno non si inventa niente, e gli altri spazi restano`() {
    assertEquals(listOf(t("ciaomondo")), inlines("ciao[[apri:Meteo]]mondo"))
    assertEquals(listOf(t("ciao mondo")), inlines("ciao[[apri:Meteo]] mondo"))
    assertEquals(listOf(t("ciao mondo")), inlines("ciao [[apri:Meteo]]mondo"))
    assertEquals(listOf(t("Due  spazi e poi uno")), inlines("Due  spazi e [[apri:Meteo]] poi uno"))
    assertEquals(listOf(t("Due  spazi veri e [[1, 2]] qui")), inlines("Due  spazi veri e [[1, 2]] qui"))
  }

  @Test
  fun `in fondo al testo non si tocca niente, e un marcatore a inizio riga non cambia il rientro`() {
    assertEquals(listOf(t("Fine ")), inlines("Fine [[apri:Meteo]]"))
    assertEquals(listOf(t(" resto")), inlines("[[apri:Meteo]] resto"))
  }

  @Test
  fun `il codice in linea conta come testo e non si tocca`() {
    assertEquals(listOf(t("Usa "), code("x"), t(" ora")), inlines("Usa `x` [[apri:Meteo]] ora"))
    assertEquals(listOf(t("Usa "), code("[[apri:X]]  e"), t(" poi")), inlines("Usa `[[apri:X]]  e` poi"))
    assertEquals(listOf(t("Usa "), code("[[apri:X]]"), t(". Dopo")), inlines("Usa `[[apri:X]]` [[apri:Meteo]]. Dopo"))
  }
}

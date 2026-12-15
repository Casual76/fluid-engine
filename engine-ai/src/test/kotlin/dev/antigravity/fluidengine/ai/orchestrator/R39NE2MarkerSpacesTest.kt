package dev.antigravity.fluidengine.ai.orchestrator

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * R39 · P-86 punto 2 (`N-E2`, PampAI 13/12). Togliere un marcatore `[[…]]` a meta' frase non lascia un doppio spazio
 * (`Un paragrafo con  a meta' frase`), ne' uno spazio davanti alla punteggiatura (`vedi .`).
 *
 * Si toccano solo gli spazi **accanto al marcatore tolto**: quelli del resto del testo restano com'erano, e dentro il
 * codice non si cambia niente (P-60 della R38: i marcatori nel codice restano, con i loro spazi).
 */
class R39NE2MarkerSpacesTest {
  private val fence = "```"

  private fun clean(text: String, followUps: Int = 0) = ChipParser.parse(text, followUps = followUps).text

  @Test fun `a meta' frase resta uno spazio solo`() {
    assertEquals("Un paragrafo con a metà frase", clean("Un paragrafo con [[segue:Perché?]] a metà frase"))
    assertEquals("Apri subito il meteo.", clean("Apri [[apri:Meteo]] subito il meteo."))
    assertEquals("Prima e dopo", clean("Prima [[conversazione:Radar]] e dopo"))
  }

  @Test fun `con i suggerimenti accesi il testo e' lo stesso`() {
    assertEquals("Un paragrafo con a metà frase", clean("Un paragrafo con [[segue:Perché?]] a metà frase", followUps = 3))
  }

  @Test fun `due marcatori vicini e un guscio tolto danno comunque uno spazio solo`() {
    assertEquals("a b", clean("a [[apri:X]] [[apri:Y]] b"))
    assertEquals("Vedi ora", clean("Vedi [[segue:[[apri:X]]]] ora"))
    // Gli spazi scritti dall'autore prima del marcatore restano: se ne va quello che il marcatore si porta dietro.
    assertEquals("a  b", clean("a  [[apri:X]]   b"))
  }

  @Test fun `prima della punteggiatura non resta lo spazio`() {
    assertEquals("Guarda il meteo.", clean("Guarda il meteo [[apri:Meteo]]."))
    assertEquals("Ciao, vedi.", clean("Ciao [[apri:Meteo]], vedi."))
    assertEquals("(vedi sotto)", clean("(vedi [[apri:Meteo]] sotto [[apri:Radar]])"))
    assertEquals("Davvero? Sì!", clean("Davvero [[apri:Meteo]]? Sì [[apri:Radar]]!"))
    assertEquals("Disse «ciao».", clean("Disse «ciao [[apri:Meteo]]»."))
  }

  @Test fun `in fondo alla riga e in fondo al testo`() {
    assertEquals("Prima riga\nSeconda riga", clean("Prima riga [[apri:Meteo]]\nSeconda riga"))
    assertEquals("Fine", clean("Fine [[apri:Meteo]]"))
    assertEquals("Fine.\n\nAltro", clean("Fine. [[apri:Meteo]]\n\nAltro"))
    // Una riga fatta solo di marcatori se ne va com'e' sempre andata (R38): qui non si cambia niente.
    assertEquals("Testo\n\nSeguito", clean("Testo\n[[apri:Meteo]]\nSeguito"))
  }

  @Test fun `senza spazi intorno non si inventa niente, e gli altri spazi restano`() {
    assertEquals("ciaomondo", clean("ciao[[apri:Meteo]]mondo"))
    assertEquals("ciao mondo", clean("ciao[[apri:Meteo]] mondo"))
    assertEquals("ciao mondo", clean("ciao [[apri:Meteo]]mondo"))
    // Due spazi che non c'entrano col marcatore sono del testo: restano.
    assertEquals("Due  spazi veri e [[1, 2]] qui", clean("Due  spazi veri e [[1, 2]] qui"))
    assertEquals("Due  spazi e poi uno", clean("Due  spazi e [[apri:Meteo]] poi uno"))
    assertEquals("Riga con due spazi  e poi", clean("Riga con due spazi  e poi"))
  }

  @Test fun `nelle voci degli elenchi e nelle citazioni`() {
    assertEquals("- Voce con altro\n- Altra", clean("- Voce con [[apri:Meteo]] altro\n- Altra"))
    assertEquals("1. Prima, poi.\n2. Seconda", clean("1. Prima [[apri:Meteo]], poi [[apri:Radar]].\n2. Seconda"))
    assertEquals("> Citato qui dopo", clean("> Citato [[apri:Meteo]] qui [[apri:Radar]] dopo"))
  }

  @Test fun `dopo uno spezzone di codice in linea`() {
    assertEquals("Usa `codice` ancora", clean("Usa `codice` [[apri:Meteo]] ancora"))
    assertEquals("Usa `codice`, poi", clean("Usa `codice` [[apri:Meteo]], poi"))
    assertEquals("Vedi `a` e `b`", clean("Vedi [[apri:Meteo]] `a` e `b`"))
  }

  @Test fun `dentro il codice non si tocca niente`() {
    val inline = "Usa `a  [[apri:Dentro]]  b` e [[apri:Fuori]] ancora"
    assertEquals("Usa `a  [[apri:Dentro]]  b` e ancora", clean(inline))
    val block = "Ecco:\n\n$fence\nx  =  [[apri:Dentro]]  y\n$fence\n\nOra [[apri:Fuori]] basta."
    assertEquals("Ecco:\n\n$fence\nx  =  [[apri:Dentro]]  y\n$fence\n\nOra basta.", clean(block))
    val tilde = "~~~\n  a [[apri:Dentro]] .\n~~~"
    assertEquals(tilde, clean(tilde))
  }

  @Test fun `il testo che arriva a pezzi da' lo stesso risultato`() {
    val full = "Un paragrafo con [[segue:Perché?]] a metà frase, poi [[apri:Meteo]]."
    val expected = clean(full)
    assertEquals("Un paragrafo con a metà frase, poi.", expected)
    // `stableText` e' il testo che si legge mentre arriva: a risposta finita e' quello salvato.
    assertEquals(expected, ChipParser.stableText(full, ChipParser.effectiveTypes(ChipParser.KnownTypes, 0), final = true))
  }
}
